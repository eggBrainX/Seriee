package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(settingsRowMatches("", "Language"))
        assertTrue(settingsRowMatches("   ", "Language", "General"))
    }

    @Test
    fun matchesTitleCaseInsensitively() {
        assertTrue(settingsRowMatches("lang", "Language", "General"))
        assertTrue(settingsRowMatches("POSTER", "Poster language", "Appearance"))
        assertFalse(settingsRowMatches("poster", "Language", "General"))
    }

    @Test
    fun groupHeaderMatchShowsWholeGroup() {
        assertTrue(settingsRowMatches("sharing", "Watch together", "Sharing"))
        assertTrue(settingsRowMatches("data backup", "API Keys", "Data & Backup"))
    }

    @Test
    fun everyTokenMustMatchSomewhere() {
        assertTrue(settingsRowMatches("api keys", "API Keys", "Data & Backup"))
        assertTrue(settingsRowMatches("backup restore", "Backup & Restore", "Data & Backup"))
        assertFalse(settingsRowMatches("api language", "API Keys", "Data & Backup"))
    }

    @Test
    fun lookAndFeelSettingsAreIndexed() {
        // #516: theme/tab/data saver/ukuran used to find nothing.
        fun finds(query: String) = LOOK_AND_FEEL_SETTINGS.any {
            settingsRowMatches(query, "", "Appearance", "Look & Feel", it.keywords)
        }
        assertTrue(finds("tema"))
        assertTrue(finds("theme"))
        assertTrue(finds("tab"))
        assertTrue(finds("data saver"))
        assertTrue(finds("hemat data"))
        assertTrue(finds("ukuran"))
        assertTrue(finds("display size"))
        assertTrue(finds("reduce motion"))
        assertTrue(finds("amoled"))
        // Poster language moved into Look & Feel (#532).
        assertTrue(finds("poster language"))
        assertTrue(finds("bahasa poster"))
        assertFalse(finds("backup"))
    }

    @Test
    fun settingsTilesLayoutIsIndexed() {
        fun finds(query: String) = LOOK_AND_FEEL_SETTINGS.any {
            settingsRowMatches(query, "", "Appearance", "Look & Feel", it.keywords)
        }
        assertTrue(finds("tile"))
        assertTrue(finds("kotak"))
        assertTrue(finds("daftar"))
    }

    @Test
    fun tileRowsPackTwoColumnsWithWideTilesAlone() {
        assertEquals(emptyList<List<Int>>(), settingsTileRows(emptyList()))
        assertEquals(listOf(listOf(0, 1), listOf(2)), settingsTileRows(listOf(1, 1, 1)))
        assertEquals(
            listOf(listOf(0, 1), listOf(2), listOf(3, 4)),
            settingsTileRows(listOf(1, 1, 2, 1, 1))
        )
        // A lone tile before a wide tile is not squeezed beside it.
        assertEquals(listOf(listOf(0), listOf(1)), settingsTileRows(listOf(1, 2)))
    }

    @Test
    fun keywordsAreSearchable() {
        assertTrue(settingsRowMatches("qr", "Share a list", "Sharing", "qr code export"))
        assertFalse(settingsRowMatches("csv", "Share a list", "Sharing", "qr code export"))
    }

    @Test
    fun movedLibraryToolsAreHiddenAtSettingsRoot() {
        // #532: Countdown / Import / Scan / Watch together live in the
        // Library toolbar now, so a blank query (the Settings root)
        // must not duplicate them as rows.
        assertEquals(emptyList<LibraryToolAction>(), matchingLibraryTools("", toolTitles))
        assertEquals(emptyList<LibraryToolAction>(), matchingLibraryTools("   ", toolTitles))
    }

    @Test
    fun settingsSearchRoutesToMovedLibraryTools() {
        assertEquals(
            listOf(LibraryToolAction.CountdownWidget),
            matchingLibraryTools("countdown", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.CountdownWidget),
            matchingLibraryTools("hitung mundur", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ImportCollection),
            matchingLibraryTools("import collection", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ImportCollection),
            matchingLibraryTools("impor koleksi", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ScanEpisodeFolder),
            matchingLibraryTools("scan episode folder", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ScanEpisodeFolder),
            matchingLibraryTools("pindai folder", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.WatchTogether),
            matchingLibraryTools("watch together", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.WatchTogether),
            matchingLibraryTools("nonton bareng", toolTitles)
        )
    }

    @Test
    fun settingsSearchRoutesToShareListAndLibraryHealth() {
        assertEquals(
            listOf(LibraryToolAction.ShareList),
            matchingLibraryTools("share a list", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ShareList),
            matchingLibraryTools("bagikan daftar", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.LibraryHealth),
            matchingLibraryTools("library health", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.LibraryHealth),
            matchingLibraryTools("kesehatan library", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ContinueReminder),
            matchingLibraryTools("continue watching reminder", toolTitles)
        )
        assertEquals(
            listOf(LibraryToolAction.ContinueReminder),
            matchingLibraryTools("pengingat lanjut nonton", toolTitles)
        )
    }

    @Test
    fun libraryToolsGroupSearchFindsImportAndScan() {
        // The old "Library Tools" group header still finds its tools.
        assertEquals(
            listOf(
                LibraryToolAction.ImportCollection,
                LibraryToolAction.ScanEpisodeFolder,
                LibraryToolAction.ContinueReminder,
                LibraryToolAction.LibraryHealth
            ),
            matchingLibraryTools("library tools", toolTitles)
        )
        assertEquals(
            emptyList<LibraryToolAction>(),
            matchingLibraryTools("backup", toolTitles)
        )
    }

    private val toolTitles = mapOf(
        LibraryToolAction.CountdownWidget to "Countdown widget",
        LibraryToolAction.ImportCollection to "Import collection",
        LibraryToolAction.ScanEpisodeFolder to "Scan episode folder",
        LibraryToolAction.WatchTogether to "Watch together",
        LibraryToolAction.ShareList to "Share a list",
        LibraryToolAction.LibraryHealth to "Library health",
        LibraryToolAction.ContinueReminder to "Continue-watching reminder"
    )
}
