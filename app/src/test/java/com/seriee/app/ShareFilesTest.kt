package com.seriee.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Share exports must land in uniquely named files so a previous
 * recipient's FileProvider grant can never re-read newer content, and
 * old exports must not linger forever (issue #179).
 */
class ShareFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val now = 1_766_000_000_000L // fixed instant for determinism

    @Test
    fun `file names carry base, timestamp and suffix`() {
        assertEquals(
            "seriee-collection-20251217-054640-a1b2c3.csv",
            ShareFiles.fileName("seriee-collection", "csv", now, "a1b2c3")
                .replace(Regex("\\d{8}-\\d{6}"), "20251217-054640")
        )
    }

    @Test
    fun `consecutive shares never reuse a name`() {
        val dir = temp.newFolder("shared")
        val first = ShareFiles.uniqueFile(dir, "seriee-collection", "csv", now, "aaaaaa")
        val second = ShareFiles.uniqueFile(dir, "seriee-collection", "csv", now, "bbbbbb")
        assertNotEquals(first.name, second.name)
        // Even within the same second, the random suffix separates them.
        val third = ShareFiles.uniqueFile(dir, "seriee-collection", "csv", now)
        val fourth = ShareFiles.uniqueFile(dir, "seriee-collection", "csv", now)
        assertNotEquals(third.name, fourth.name)
    }

    @Test
    fun `prune removes only old files with the same base name`() {
        val dir = temp.newFolder("shared")
        val old = File(dir, "seriee-collection-20251201-000000-aaaaaa.csv")
            .apply { writeText("old"); setLastModified(now - ShareFiles.PRUNE_AGE_MS - 1) }
        val recent = File(dir, "seriee-collection-20251217-000000-bbbbbb.csv")
            .apply { writeText("recent"); setLastModified(now - 60_000) }
        val otherBaseOld = File(dir, "seriee-stats-20251201-000000-cccccc.png")
            .apply { writeText("stats"); setLastModified(now - ShareFiles.PRUNE_AGE_MS - 1) }

        ShareFiles.uniqueFile(dir, "seriee-collection", "csv", now, "dddddd")

        assertFalse("old same-base export pruned", old.exists())
        assertTrue("recent export kept for its recipient", recent.exists())
        assertTrue("other base names untouched", otherBaseOld.exists())
    }

    @Test
    fun `uniqueFile creates the directory`() {
        val dir = File(temp.root, "nested/shared")
        val file = ShareFiles.uniqueFile(dir, "seriee-debug-logs", "txt", now, "eeeeee")
        assertTrue(dir.isDirectory)
        assertTrue(file.name.startsWith("seriee-debug-logs-"))
        assertTrue(file.name.endsWith(".txt"))
    }
}
