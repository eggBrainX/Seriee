package com.seriee.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.PosterStore
import com.seriee.app.debug.AppLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLoggerTest {

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        AppLogger.init(app)
        AppLogger.clearLogs()
        AppLogger.dismissPendingCrash()
    }

    @Test
    fun crashCapture_tracksStreakAndFormatsLogs() {
        val first = AppLogger.recordCrash("main", IllegalStateException("Boom 1"), commitSync = true)
        assertEquals(1, first.consecutiveCount)
        assertEquals("IllegalStateException", first.exceptionType)
        assertTrue(first.stackTrace.contains("Boom 1"))

        val second = AppLogger.recordCrash("worker", RuntimeException("Boom 2"), commitSync = true)
        assertEquals(2, second.consecutiveCount)

        val logText = AppLogger.formatAllLogs()
        assertTrue(logText.contains("Boom 1"))
        assertTrue(logText.contains("Boom 2"))
        assertTrue(logText.contains("Crash[main]"))
        assertEquals(2, AppLogger.logs.value.size)

        val shareFile = AppLogger.writeShareableLogFile(app)
        assertNotNull(shareFile)
        assertTrue(shareFile!!.exists())
        assertTrue(shareFile.readText().contains("Boom 2"))
        // Share artifacts live in cache so Auto Backup / device transfer can
        // never copy debug logs off the device.
        assertTrue(shareFile.absolutePath.startsWith(app.cacheDir.absolutePath))

        AppLogger.dismissPendingCrash()
        assertNull(AppLogger.pendingCrash.value)

        val afterReset = AppLogger.recordCrash("main", IllegalArgumentException("Boom 3"), commitSync = true)
        assertEquals(1, afterReset.consecutiveCount)
    }

    @Test
    fun pendingCrash_survivesReinit() {
        AppLogger.recordCrash("main", IllegalStateException("Persisted"), commitSync = true)

        AppLogger.init(app)

        val restored = AppLogger.pendingCrash.value
        assertNotNull(restored)
        assertEquals("IllegalStateException", restored!!.exceptionType)
        assertEquals("Persisted", restored.message)
    }

    @Test
    fun regularLogs_areStoredAndExportable() {
        AppLogger.i("Test", "info message")
        AppLogger.w("Test", "warn message")
        AppLogger.e("Test", "error message", IllegalStateException("logged"))

        val levels = AppLogger.logs.value.map { it.level }
        assertEquals(3, levels.size)
        assertEquals(3, levels.toSet().size)

        val logText = AppLogger.formatAllLogs()
        assertTrue(logText.contains("info message"))
        assertTrue(logText.contains("warn message"))
        assertTrue(logText.contains("error message"))
    }

    @Test
    fun storedLogs_loadDeferredAndMergeWithFreshEntries() {
        // Seed a stored log blob as a previous process left it, then
        // re-init: the parse is deferred off the init thread, entries
        // appended in the meantime are buffered, and the first reader
        // that needs the full history sees both, oldest first.
        app.getSharedPreferences("seriee_debug_logs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(
                "logs_json",
                """[{"ts":1000,"lvl":"INFO","tag":"Old","msg":"stored entry","st":""}]"""
            )
            .commit()

        AppLogger.init(app)
        AppLogger.i("Fresh", "fresh entry")

        val logText = AppLogger.formatAllLogs()
        assertTrue(logText.contains("stored entry"))
        assertTrue(logText.contains("fresh entry"))
        assertTrue(logText.indexOf("stored entry") < logText.indexOf("fresh entry"))
        assertEquals(2, AppLogger.logs.value.size)
    }

    @Test
    fun shareArtifacts_useCacheAndRemoveLegacyFilesDirLogs() {
        val legacy = File(app.filesDir, "logs").apply { mkdirs() }
        File(legacy, "seriee-debug-logs.txt").writeText("old")

        val zip = AppLogger.writeBugReportZip(app)

        assertNotNull(zip)
        assertTrue(zip!!.absolutePath.startsWith(app.cacheDir.absolutePath))
        assertFalse(legacy.exists())
    }

    @Test
    fun posterStorePruneUnused_removesOrphanedFiles() {
        val dir = File(app.filesDir, "posters").apply { mkdirs() }
        val active = File(dir, "keep.jpg").apply { writeText("ok") }
        val stale = File(dir, "orphan.jpg").apply { writeText("old") }
        // Prune never touches freshly copied files (issue #158 age gate),
        // so backdate both past it: these are long-settled posters.
        val settled = System.currentTimeMillis() - PosterStore.PRUNE_MIN_AGE_MS - 60_000
        active.setLastModified(settled)
        stale.setLastModified(settled)

        PosterStore.pruneUnused(app, setOf("posters/${active.name}"))

        assertTrue(active.exists())
        assertFalse(stale.exists())

        PosterStore.pruneUnused(app, emptySet())

        assertFalse(active.exists())
    }

    @Test
    fun sanitizeForLog_redactsPathsQueriesAndCredentials() {
        // #339: bug reports are user-shared; device paths and
        // credential-looking values must not ride along.
        val raw = "GET https://api.themoviedb.org/3/search?api_key=SECRET123&query=x failed " +
            "at /storage/emulated/0/Pictures/poster.jpg token=abc123"
        val clean = AppLogger.sanitizeForLog(raw)
        assertFalse(clean.contains("SECRET123"))
        assertFalse(clean.contains("abc123"))
        assertFalse(clean.contains("/storage/emulated"))
        assertTrue(clean.contains("https://api.themoviedb.org/3/search"))
        assertTrue(clean.contains("<path>"))
    }
}
