package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Hunt round 5 package B: restore/import data guards. */
class Hunt5RestoreTest {

    private fun item(
        id: String,
        title: String,
        updatedAt: Long = 0L,
        releaseDate: Long? = null,
        source: String = "",
        sourceId: String = "",
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = WatchStatus.Watching,
        poster = "",
        updatedAt = updatedAt,
        releaseDate = releaseDate,
        source = source,
        sourceId = sourceId,
    )

    @Test
    fun csvTruncatedFieldDoesNotDropFinalRow() {
        val longField = "x".repeat(5_000)
        val result = FileImportParsers.parseCsvResult(
            "title,year\n$longField,2020\nFinal Row,2024"
        )
        assertTrue(result.truncated)
        assertEquals(listOf("Final Row", "2024"), result.entries.last())
    }

    @Test
    fun historyRestoreCountsOnlyImportedLoss() {
        val now = 1_800_000_000_000L
        fun event(id: String, ep: Int, at: Long) = WatchEvent(
            itemId = id, title = "T", type = MediaType.Series,
            season = 1, episode = ep, watchedAt = at,
        )
        // A full local history crowds out every older imported event.
        val current = (0 until WatchHistoryRules.MAX_EVENTS).map {
            event("local", it, now - it * 1_000L)
        }
        val imported = listOf(event("old", 1, now - 86_400_000L))
        val outcome = WatchHistoryRules.restoreOutcome(current, imported, replace = false, now = now)
        assertEquals(1, outcome.skipped)
        // Absent imported history: local retention trim is not restore loss.
        val noImport = WatchHistoryRules.restoreOutcome(current, null, replace = false, now = now)
        assertEquals(0, noImport.skipped)
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            // ZipOutputStream refuses exact duplicate names; tests that
            // need them build raw archives elsewhere. Here names differ.
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun previewRejectsUnsafeFilesEntryOverUnknownCap() {
        val json = """{"version":4,"items":[]}"""
        val archive = zipOf(
            "backup.json" to json.toByteArray(),
            // Unsafe shape: restore caps this as unknown (1 MB), so a
            // 2 MB entry must fail preview too, not ride the 50 MB cap.
            "files/evil/../../x.bin" to ByteArray(2 * 1024 * 1024),
        )
        try {
            readBackupJsonForPreview(ByteArrayInputStream(archive))
            fail("Expected preview to reject unsafe oversized entry")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun previewRejectsDuplicateNormalizedEntries() {
        val json = """{"version":4,"items":[]}"""
        val archive = zipOf(
            "backup.json" to json.toByteArray(),
            "files/posters/A.jpg" to ByteArray(8),
            "files/posters/a.jpg" to ByteArray(8),
        )
        try {
            readBackupJsonForPreview(ByteArrayInputStream(archive))
            fail("Expected preview to reject duplicate normalized entries")
        } catch (_: BackupArchiveException) {
            // expected
        }
    }

    @Test
    fun sharedListMatchRespectsYearAndAmbiguity() {
        val cal = java.util.Calendar.getInstance()
        fun yearMillis(year: Int): Long = cal.apply {
            clear(); set(year, 0, 1)
        }.timeInMillis
        val existing = listOf(
            item("old", "Remake", releaseDate = yearMillis(1990)),
            item("new", "Remake", releaseDate = yearMillis(2024)),
        )
        val payload = SharedList.Payload(
            "Picks",
            listOf(SharedList.Entry("Remake", MediaType.Series, year = 2024)),
        )
        val plan = SharedList.plan(payload, existing)
        assertEquals(1, plan.existingTitles.size)
        assertEquals(0, plan.newTitles.size)
        // Without a year the match is ambiguous: it must not guess.
        val ambiguous = SharedList.plan(
            SharedList.Payload("Picks", listOf(SharedList.Entry("Remake", MediaType.Series))),
            existing,
        )
        assertEquals(1, ambiguous.newTitles.size)
        // "A B" is not "AB".
        val spaced = SharedList.plan(
            SharedList.Payload("Picks", listOf(SharedList.Entry("A B", MediaType.Series))),
            listOf(item("ab", "AB")),
        )
        assertEquals(1, spaced.newTitles.size)
    }

    @Test
    fun watchTogetherIdOnlyMatchNeedsTitleAgreement() {
        val local = listOf(item("anilist-1", "Real Title"))
        val crafted = WatchTogetherSync.TitleSync(
            id = "anilist-1", source = "", sourceId = "", title = "Other Title",
            type = MediaType.Series, status = WatchStatus.Completed, rating = 5,
            rewatchCount = 0, updatedAt = 10L,
            seasons = listOf(WatchTogetherSync.SeasonProgress(1, 12, 12)),
            episodeRatings = emptyMap(), seasonRatings = emptyMap(),
        )
        assertNull(WatchTogetherSync.match(local, crafted))
        assertEquals(
            "anilist-1",
            WatchTogetherSync.match(local, crafted.copy(title = "Real Title"))?.id,
        )
    }

    @Test
    fun watchTogetherAdoptsPartnerSeasonAndRatingClear() {
        val local = item("a", "Show", updatedAt = 1_000L).copy(
            rating = 4,
            seasons = listOf(Season(1, 12, 12)),
            currentEp = 12, totalEp = 12,
            episodeRatings = mapOf("S1E1" to 5),
        )
        val incoming = WatchTogetherSync.TitleSync(
            id = "a", source = "", sourceId = "", title = "Show",
            type = MediaType.Series, status = WatchStatus.Watching, rating = 0,
            rewatchCount = 0, updatedAt = System.currentTimeMillis(),
            seasons = listOf(
                WatchTogetherSync.SeasonProgress(1, 12, 12),
                WatchTogetherSync.SeasonProgress(2, 3, 10),
            ),
            episodeRatings = emptyMap(), seasonRatings = emptyMap(),
        )
        val merged = WatchTogetherSync.merge(local, incoming, incoming.updatedAt)
        assertEquals(listOf(1, 2), merged.seasons.map { it.number })
        assertEquals(3, merged.seasons[1].currentEp)
        assertEquals(0, merged.rating)
        assertTrue(merged.episodeRatings.isEmpty())
        assertEquals(WatchStatus.Watching, merged.status)
    }

    @Test
    fun packetKeepsRecentlyChangedTitlesWhenTruncating() {
        val items = (0 until WatchTogetherSync.MAX_TITLES + 5).map { i ->
            item("id$i", "Title $i", updatedAt = i.toLong())
        }
        val packet = WatchTogetherSync.packetFrom(items, exportedAt = 0L)
        assertEquals(WatchTogetherSync.MAX_TITLES, packet.titles.size)
        assertEquals("id${WatchTogetherSync.MAX_TITLES + 4}", packet.titles.first().id)
        assertTrue(packet.titles.none { it.id == "id0" })
    }

    @Test
    fun importPreviewCarriesCurrentCountForReplace() {
        val preview = ImportMapper.preview(
            imported = listOf(item("n", "New")),
            existing = listOf(item("a", "A"), item("b", "B")),
        )
        assertEquals(2, preview.currentCount)
    }
}
