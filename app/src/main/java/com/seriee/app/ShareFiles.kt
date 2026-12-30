package com.seriee.app

import android.content.Intent
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Files handed to other apps through the share sheet (CSV/PDF exports,
 * share cards, debug logs, bug reports).
 *
 * Every share gets a **unique** file name — timestamp plus a random
 * suffix. With the old fixed names (`seriee-collection.csv`, …) a
 * recipient who kept the FileProvider grant could re-read the same URI
 * after a later export overwrote the file and receive newer content
 * than what was shared with them. A unique name makes each grant point
 * at exactly the bytes that were shared.
 *
 * Older files with the same base name are pruned once they are more
 * than [PRUNE_AGE_MS] old, so exports do not linger on-device forever
 * while a recipient still has a reasonable window to read theirs.
 */
/** Chooser with grant flag on the chooser itself (a11y L7). */
internal fun shareChooser(intent: Intent, title: CharSequence?): Intent =
    Intent.createChooser(intent, title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

internal object ShareFiles {

    /** How long a shared file is kept before a later share prunes it. */
    internal const val PRUNE_AGE_MS = 24L * 60 * 60 * 1000

    private val random = SecureRandom()

    /**
     * A fresh, uniquely named file inside [dir] (created if needed),
     * e.g. `seriee-collection-20261210-215030-a1b2c3.csv`. Same-base
     * files older than [PRUNE_AGE_MS] are deleted first.
     */
    fun uniqueFile(
        dir: File,
        baseName: String,
        extension: String,
        nowMs: Long = System.currentTimeMillis(),
        suffix: String = randomSuffix()
    ): File {
        dir.mkdirs()
        pruneOld(dir, baseName, nowMs)
        return File(dir, fileName(baseName, extension, nowMs, suffix))
    }

    internal fun fileName(
        baseName: String,
        extension: String,
        nowMs: Long,
        suffix: String
    ): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
        return "$baseName-$stamp-$suffix.$extension"
    }

    /** Deletes same-base files older than [PRUNE_AGE_MS]; keeps the rest. */
    internal fun pruneOld(dir: File, baseName: String, nowMs: Long) {
        val cutoff = nowMs - PRUNE_AGE_MS
        dir.listFiles { file ->
            file.isFile &&
                file.name.startsWith("$baseName-") &&
                file.lastModified() < cutoff
        }?.forEach { it.delete() }
    }

    private fun randomSuffix(): String {
        val bytes = ByteArray(3)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
