package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import kotlinx.coroutines.runBlocking

class UpdatePolicyTest {

    private val zone = ZoneId.of("Asia/Jakarta")

    @Test
    fun `automatic check runs at most once per local day`() {
        val morning = java.time.LocalDateTime.of(2026, 12, 27, 7, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val evening = java.time.LocalDateTime.of(2026, 12, 27, 21, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val nextMorning = java.time.LocalDateTime.of(2026, 12, 28, 6, 30)
            .atZone(zone).toInstant().toEpochMilli()
        assertTrue(UpdatePolicy.autoCheckDue(0L, morning, zone))
        assertFalse(UpdatePolicy.autoCheckDue(morning, evening, zone))
        assertTrue(UpdatePolicy.autoCheckDue(evening, nextMorning, zone))
    }

    @Test
    fun `later snoozes until tomorrow and skip suppresses one version`() {
        val now = java.time.LocalDateTime.of(2026, 12, 27, 21, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val until = UpdatePolicy.laterUntilMs(now, zone)
        assertFalse(
            UpdatePolicy.autoOfferAllowed("0.8.4", "", until, now)
        )
        assertTrue(
            UpdatePolicy.autoOfferAllowed("0.8.4", "", until, until)
        )
        assertFalse(
            UpdatePolicy.autoOfferAllowed("0.8.4", "0.8.4", 0L, now)
        )
        // A newer release than the skipped one is offered again.
        assertTrue(
            UpdatePolicy.autoOfferAllowed("0.8.5", "0.8.4", 0L, now)
        )
    }

    @Test
    fun `wifi only and data saver gate downloads`() {
        assertTrue(
            UpdatePolicy.downloadAllowed(
                wifiOnly = true, dataSaver = false,
                unmetered = true, automatic = true
            )
        )
        assertFalse(
            UpdatePolicy.downloadAllowed(
                wifiOnly = true, dataSaver = false,
                unmetered = false, automatic = false
            )
        )
        assertFalse(
            UpdatePolicy.downloadAllowed(
                wifiOnly = false, dataSaver = true,
                unmetered = false, automatic = true
            )
        )
        assertTrue(
            UpdatePolicy.downloadAllowed(
                wifiOnly = false, dataSaver = true,
                unmetered = false, automatic = false
            )
        )
    }

    @Test
    fun `notes summarize into new and fixes groups`() {
        val notes = """
            Seriee 0.8.4
            Signed release built from commit abc.
            What's new
            - Added: detail episode and offline player in one menu
            - New: ten Progress view styles
            - Bug fixes: components follow the theme
            - Fixed restore rejecting itself
            - Minor polish
        """.trimIndent()
        val groups = UpdatePolicy.summarizeNotes(notes)
        assertEquals(3, groups.size)
        assertEquals(UpdateNoteGroup.Kind.New, groups[0].kind)
        assertEquals(2, groups[0].items.size)
        assertEquals(UpdateNoteGroup.Kind.Fixes, groups[1].kind)
        assertEquals(2, groups[1].items.size)
        assertEquals(UpdateNoteGroup.Kind.Other, groups[2].kind)
    }

    @Test
    fun `section headings steer summary classification`() {
        val notes = """
            Added
            - Episode grid
            Fixed
            - Restore loop
        """.trimIndent()
        val groups = UpdatePolicy.summarizeNotes(notes)
        assertEquals(
            listOf("Episode grid"),
            groups.first { it.kind == UpdateNoteGroup.Kind.New }.items
        )
        assertEquals(
            listOf("Restore loop"),
            groups.first { it.kind == UpdateNoteGroup.Kind.Fixes }.items
        )
    }

    @Test
    fun `eta needs progress and remaining bytes`() {
        assertNull(UpdatePolicy.etaSeconds(0, 100, 1000))
        assertNull(UpdatePolicy.etaSeconds(100, 100, 1000))
        assertEquals(9L, UpdatePolicy.etaSeconds(10, 100, 1000))
    }

    @Test
    fun `sha256 sums parse by asset name`() {
        val digest = "a".repeat(64)
        val sums = "$digest  Seriee-v0.8.4-arm64-v8a.apk\n" +
            "${"b".repeat(64)} *./Seriee-v0.8.4-universal.apk\n"
        assertEquals(digest, expectedSha256(sums, "Seriee-v0.8.4-arm64-v8a.apk"))
        assertEquals(
            "b".repeat(64),
            expectedSha256(sums, "Seriee-v0.8.4-universal.apk")
        )
        assertNull(expectedSha256(sums, "missing.apk"))
        assertNull(expectedSha256("not a sums file", "Seriee.apk"))
    }

    @Test
    fun `sha256 hex matches known digest`() {
        val dir = Files.createTempDirectory("seriee-update").toFile()
        try {
            val file = File(dir, "a.bin").apply { writeText("abc") }
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                sha256Hex(file)
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `copy resumes from an initial offset`() = runBlocking {
        val rest = ByteArray(60) { 3 }
        val out = ByteArrayOutputStream()
        val updates = mutableListOf<Long>()
        val copied = copyWithProgress(
            input = rest.inputStream(),
            output = out,
            total = 100,
            maxBytes = 1_000,
            initialDone = 40,
        ) { done, _ -> updates += done }
        assertEquals(100L, copied)
        assertEquals(60, out.size())
        assertEquals(100L, updates.last())
    }

    @Test
    fun `release parse carries apk size name and checksum url`() {
        val info = UpdateChecker.parseRelease(
            """{"tag_name":"v0.8.4","html_url":"https://github.com/eggBrainX/Seriee/releases/tag/v0.8.4",
                "assets":[
                  {"name":"Seriee-v0.8.4-arm64-v8a.apk","size":12582912,
                   "browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.4/Seriee-v0.8.4-arm64-v8a.apk"},
                  {"name":"SHA256SUMS.txt","size":512,
                   "browser_download_url":"https://github.com/eggBrainX/Seriee/releases/download/v0.8.4/SHA256SUMS.txt"}]}""",
            deviceAbis = listOf("arm64-v8a")
        )
        assertEquals("Seriee-v0.8.4-arm64-v8a.apk", info?.apkName)
        assertEquals(12582912L, info?.apkSizeBytes)
        assertEquals(
            "https://github.com/eggBrainX/Seriee/releases/download/v0.8.4/SHA256SUMS.txt",
            info?.checksumUrl
        )
    }
}
