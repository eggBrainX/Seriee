package com.seriee.app

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.Process
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.seriee.app.data.SerieeRepository
import com.seriee.app.debug.AppLogger
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.CyberState
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.ui.MetroState
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.NeoState
import com.seriee.app.ui.NeoTone
import okhttp3.OkHttpClient
import kotlin.system.exitProcess

class SerieeApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this)
        // Data saver (#18): start observing connectivity once, process-wide.
        com.seriee.app.data.UnmeteredNetwork.ensureRegistered(this)
        // Accent/host seeding runs from the first repository construction
        // (see SerieeRepository.ensureSeeded), whoever performs it.
        SerieeRepository.onFirstRepository = { repo ->
            // Widgets resolve palettes without a ViewModel, so load the Neo tone here.
            NeoBrutalistColors.setTone(NeoTone.fromName(repo.loadNeoTone()))
            // Metro needs its accent and square-corner switch before the first frame is drawn.
            MetroColors.setAccent(MetroAccent.fromName(repo.loadMetroAccent()))
            MetroState.active = repo.loadThemeStyle() == AppThemeStyle.Metro
            // Cyber likewise: neon accent and chamfer switch before the first frame.
            CyberColors.setAccent(CyberAccent.fromName(repo.loadCyberAccent()))
            CyberState.active = repo.loadThemeStyle() == AppThemeStyle.Cyber
            NeoState.active = repo.loadThemeStyle() == AppThemeStyle.NeoBrutalism
            // Poster hosts the user approved by entering a URL in the
            // form, so the Coil host allowlist honours them from the
            // first poster load.
            PosterHostPolicy.seedUserApprovedHosts(repo.loadApprovedPosterHosts())
        }
        // Warm the one shared repository (settings snapshot + Room open)
        // on a background thread instead of blocking onCreate: the
        // DataStore snapshot read is the most expensive synchronous
        // startup step left, and it now overlaps activity creation
        // behind the splash. Anything that needs the repository sooner
        // (window background, ViewModel theme/lock state, a widget
        // receiver) simply waits for this same load — never a second
        // one — so first-frame palette and app-lock state stay exactly
        // as correct as before.
        if (isUnitTestRuntime()) {
            // Unit tests seed storage directly and expect Application
            // init to be complete when it returns; the warm thread would
            // race that seeding. It is a performance overlap only, so
            // under Robolectric it runs inline exactly as before.
            recoverInterruptedRestoreAtStartup()
            runCatching { SerieeRepository.shared(this) }
        } else {
            Thread({
                recoverInterruptedRestoreAtStartup()
                runCatching { SerieeRepository.shared(this) }
            }, "seriee-startup-warm").apply { isDaemon = true }.start()
        }
        installUncaughtExceptionHandler()
        AppLogger.i("App", "SerieeApplication initialized (v${BuildConfig.VERSION_NAME})")
    }

    /**
     * App-wide Coil loader. Poster CDNs (AniList, TMDb) are immutable per URL,
     * so ignoring their cache headers avoids re-downloading posters that
     * Coil already has on disk; the caches keep scrolling back and forth
     * through a large library from hitting the decoder or network. Sizes are
     * deliberately moderate (25% of heap, 100 MB disk): posters decode at
     * card size, and on low-RAM devices a 30%-of-heap bitmap cache mainly
     * adds GC pressure without improving hit rate.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(0.25).build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Coil's fetcher does not enforce the network security
            // config, so the loader's client refuses cleartext poster
            // URLs and non-allowlisted poster hosts itself (see
            // HttpsOnlyInterceptor and PosterHostPolicy). The client is one
            // shared instance (see imageHttpClient): Coil's lazy
            // callFactory lambda overload may run per request, which
            // would build a fresh client — and a fresh connection
            // pool — for every poster load.
            .callFactory(imageHttpClient)
            .respectCacheHeaders(false)
            .build()

    private fun installUncaughtExceptionHandler() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val isMainThread = thread === Looper.getMainLooper().thread
            val report = runCatching {
                AppLogger.recordCrash(
                    threadName = thread.name,
                    throwable = throwable,
                    commitSync = isMainThread,
                )
            }.getOrNull()

            if (isMainThread) {
                // A second crash in a row means the user's custom appearance is a
                // likely culprit: restore the shipped defaults before relaunching.
                if ((report?.consecutiveCount ?: 1) >= SAFE_MODE_CRASH_STREAK) {
                    runCatching { SerieeRepository.shared(this).resetAppearanceToDefaults() }
                }

                // A deterministic startup crash would relaunch forever because the
                // in-app error dialog can never compose. After a few attempts in a
                // short window, hand the crash back to the platform.
                if (!AppLogger.allowCrashRelaunch()) {
                    previousHandler?.uncaughtException(thread, throwable)
                        ?: terminate()
                    return@setDefaultUncaughtExceptionHandler
                }

                // On main UI thread exceptions the Looper can no longer pump frames in the broken task,
                // so relaunch MainActivity in a clean task to immediately present the user-friendly error dialog
                // instead of an abrupt OS force-close popup.
                val launched = runCatching {
                    val intent = Intent(this, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                        putExtra(EXTRA_SHOW_CRASH_DIALOG, true)
                    }
                    startActivity(intent)
                }.isSuccess

                if (launched) {
                    terminate()
                } else {
                    previousHandler?.uncaughtException(thread, throwable)
                }
            } else if (throwable is VirtualMachineError || throwable is LinkageError) {
                // The JVM state is no longer trustworthy; let the platform handle it.
                previousHandler?.uncaughtException(thread, throwable)
            }
            // Recoverable background exceptions are captured in AppLogger.pendingCrash
            // so the active UI displays the user-friendly CrashErrorDialog without force closing.
        }
    }

    private fun terminate(): Nothing {
        Process.killProcess(Process.myPid())
        exitProcess(1)
    }

    /**
     * Rolls back a restore that died mid-commit before anything reads
     * poster/theme files or exports them. This used to wait for the
     * next restore, so a half-committed file state could live for days
     * and ride into exports/auto-backups. A recovery failure preserves
     * the journal (originals are never silently deleted) and the next
     * restore retries it, exactly as before.
     */
    private fun recoverInterruptedRestoreAtStartup() {
        runCatching {
            com.seriee.app.data.recoverInterruptedRestore(
                filesDir,
                java.io.File(filesDir, ".restore-staging")
            )
        }.onFailure {
            AppLogger.i("App", "Interrupted-restore recovery deferred: ${it.message}")
        }
    }

    companion object {
        const val EXTRA_SHOW_CRASH_DIALOG = "com.seriee.app.EXTRA_SHOW_CRASH_DIALOG"
        private const val SAFE_MODE_CRASH_STREAK = 2

        /** True under Robolectric unit tests; the class is absent from the APK. */
        private fun isUnitTestRuntime(): Boolean =
            runCatching { Class.forName("org.robolectric.Robolectric") }.isSuccess

        /**
         * The single OkHttp client behind every Coil loader this
         * process builds, created once on first use. The cleartext
         * policy is unchanged: [HttpsOnlyInterceptor] is registered
         * exactly once, as a network interceptor, so every network
         * hop — including redirect downgrades — is still refused
         * before any bytes move. Internal so tests can assert the
         * loader really is handed this shared instance.
         */
        internal val imageHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .addNetworkInterceptor(HttpsOnlyInterceptor)
                .build()
        }
    }
}
