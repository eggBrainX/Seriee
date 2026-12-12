package com.seriee.app.ui

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.seriee.app.data.safeGetInt
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Biometric app lock helpers: fingerprint / face with the device PIN,
 * pattern or password as fallback, via AndroidX BiometricPrompt.
 *
 * The prompt is bound to a [BiometricPrompt.CryptoObject] backed by an
 * AndroidKeyStore AES key that requires per-use user authentication. A
 * successful callback is only accepted after the authenticated key actually
 * performs a cryptographic operation, so a caller cannot unlock the app by
 * simply invoking the success callback.
 */
object AppLock {

    private const val KEY_ALIAS = "seriee_app_lock_key"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val CRYPTO_PREFS = "seriee_app_lock_crypto"
    private const val KEY_API_BUCKET = "key_api_bucket"

    /** Fixed plaintext used to prove that the authenticated key can be used. */
    private val AUTH_PROBE = "seriee-app-lock".toByteArray()

    /**
     * Authenticators usable together with a [BiometricPrompt.CryptoObject].
     * Android only supports a crypto object with device credential on API 30+;
     * older releases must use strong biometrics only.
     */
    private val authenticators: Int
        get() = authenticatorsFor(Build.VERSION.SDK_INT)

    internal fun authenticatorsFor(sdkInt: Int): Int =
        if (deviceCredentialAllowed(sdkInt)) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        }

    /**
     * Whether the device PIN/pattern/password may be offered alongside the
     * crypto object. Only API 30+ supports that combination, so UI copy must
     * not promise a device PIN below it (issue #346).
     */
    internal fun deviceCredentialAllowed(sdkInt: Int): Boolean =
        sdkInt >= Build.VERSION_CODES.R

    val deviceCredentialAllowed: Boolean
        get() = deviceCredentialAllowed(Build.VERSION.SDK_INT)

    /**
     * One prompt at a time, process-wide (issue #346): rapid Unlock taps, a
     * tap while the gate's auto-prompt is up, or repeated disable-switch taps
     * must not stack BiometricPrompts. Released by the prompt's terminal
     * callback (success or error); a failed biometric attempt keeps the
     * prompt open and does not release it.
     */
    private val promptInFlight = AtomicBoolean(false)

    internal fun tryBeginPrompt(): Boolean = promptInFlight.compareAndSet(false, true)

    internal fun endPrompt() {
        promptInFlight.set(false)
    }

    internal fun isPromptInFlight(): Boolean = promptInFlight.get()

    /**
     * Whether the lock gate can prompt, and if not, whether that is
     * permanent. Only [PermanentlyUnavailable] (no biometric hardware, or
     * nothing enrolled / no device credential) may fail open so the user is
     * never trapped; transient failures (hardware busy/unavailable, a
     * required security update, …) must keep the gate locked with a retry.
     */
    enum class Availability { Available, PermanentlyUnavailable, TemporarilyUnavailable }

    fun availability(context: Context): Availability =
        classify(BiometricManager.from(context).canAuthenticate(authenticators))

    internal fun classify(canAuthenticateResult: Int): Availability = when (canAuthenticateResult) {
        BiometricManager.BIOMETRIC_SUCCESS -> Availability.Available
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Availability.PermanentlyUnavailable
        else -> Availability.TemporarilyUnavailable
    }

    /** True when the device can actually prompt (a biometric enrolled or a device credential set). */
    fun isAvailable(context: Context): Boolean =
        availability(context) == Availability.Available

    /**
     * Shows the prompt unless one is already in flight. Returns false when
     * the call was dropped because a prompt is already showing (the caller
     * should simply wait for that prompt's callback).
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onSuccess: () -> Unit,
        onError: (CharSequence?) -> Unit
    ): Boolean {
        if (!tryBeginPrompt()) return false
        val cipher = try {
            createCipher(activity)
        } catch (e: Exception) {
            endPrompt()
            onError(e.message)
            return true
        }

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    endPrompt()
                    val authenticatedCipher = result.cryptoObject?.cipher
                    if (authenticatedCipher == null) {
                        onError(null)
                        return
                    }
                    try {
                        // Only unlock once the authenticated key has actually been used.
                        authenticatedCipher.doFinal(AUTH_PROBE)
                        onSuccess()
                    } catch (e: Exception) {
                        onError(e.message)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    endPrompt()
                    val dismissed = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    onError(if (dismissed) null else errString)
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .apply {
                // A negative button is required for biometric-only prompts and forbidden
                // when device credential is part of the allowed authenticators.
                if (!deviceCredentialAllowed) setNegativeButtonText(negativeButtonText)
            }
            .build()

        try {
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            endPrompt()
            onError(e.message)
        }
        return true
    }

    private fun createCipher(context: Context): Cipher {
        // A key made before API 30 only allows biometric auth. After an OS upgrade the
        // gate also allows device credential, so such a key must be replaced or a
        // PIN-only user could never authenticate.
        if (keyApiBucket(context) != currentApiBucket()) {
            deleteKey()
            markKeyApiBucket(context)
        }
        return try {
            initCipher(getOrCreateKey())
        } catch (e: KeyPermanentlyInvalidatedException) {
            regenerateKey()
        } catch (e: UnrecoverableKeyException) {
            regenerateKey()
        } catch (e: InvalidKeyException) {
            if (e.cause is KeyPermanentlyInvalidatedException) regenerateKey() else throw e
        }
    }

    private fun regenerateKey(): Cipher {
        deleteKey()
        return initCipher(generateKey())
    }

    private fun currentApiBucket(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 30 else 26

    private fun keyApiBucket(context: Context): Int =
        context.getSharedPreferences(CRYPTO_PREFS, Context.MODE_PRIVATE)
            .safeGetInt(KEY_API_BUCKET, -1)

    private fun markKeyApiBucket(context: Context) {
        context.getSharedPreferences(CRYPTO_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_API_BUCKET, currentApiBucket())
            .apply()
    }

    private fun initCipher(key: SecretKey): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key)
        }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        return existing ?: generateKey()
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(
                        0,
                        KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    setUserAuthenticationValidityDurationSeconds(-1)
                }
            }
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun deleteKey() {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }
}
