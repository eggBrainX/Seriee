package com.seriee.app

import com.seriee.app.data.resolveBackupDestination
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchivePathTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `zip entry cannot escape files directory to sibling with matching prefix`() {
        val filesDir = temporaryFolder.newFolder("files")
        val escapeFile = File(temporaryFolder.root, "files-escape/probe")
        val entryName = "files/../files-escape/probe"
        val resolvedOutsidePath = File(filesDir, entryName.removePrefix("files/")).canonicalFile

        assertEquals(escapeFile.canonicalPath, resolvedOutsidePath.path)
        assertNull(resolveBackupDestination(filesDir, entryName))
        assertFalse(escapeFile.exists())
    }

    @Test
    fun `valid archive file resolves inside files directory`() {
        val filesDir = temporaryFolder.newFolder("files")
        val destination = resolveBackupDestination(filesDir, "files/posters/poster.webp")

        assertNotNull(destination)
        assertEquals(File(filesDir, "posters/poster.webp").canonicalPath, destination?.canonicalPath)
    }
}
