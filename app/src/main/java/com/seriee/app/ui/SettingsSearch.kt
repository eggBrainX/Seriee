package com.seriee.app.ui

import androidx.annotation.StringRes
import com.seriee.app.R

/**
 * Pure matching for the categorized Settings search field.
 *
 * A blank query matches everything. Otherwise every whitespace-separated
 * token of the query must appear (case-insensitively) in at least one of
 * the supplied texts — the row title, its group header, or extra keywords —
 * so "backup api" can find rows across groups while "data backup" finds
 * the whole Data & Backup group via its header.
 */
internal fun settingsRowMatches(query: String, vararg texts: String): Boolean {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val haystacks = texts.map { it.lowercase() }
    return tokens.all { token -> haystacks.any { it.contains(token) } }
}

/** One Look & Feel setting that Settings search can find (#516). */
internal data class LookAndFeelSetting(
    @StringRes val titleRes: Int,
    val keywords: String,
)

/**
 * Look & Feel (palette menu) settings indexed by Settings search.
 * These live outside the Settings dialog, so search used to return
 * nothing for "theme", "hide tabs", "data saver" or "display size";
 * a match shows a shortcut row that opens Look & Feel. Keywords cover
 * English and Indonesian terms regardless of the UI language.
 */
internal val LOOK_AND_FEEL_SETTINGS: List<LookAndFeelSetting> = listOf(
    LookAndFeelSetting(R.string.theme, "look feel tema theme appearance tampilan palette warna color dark light gelap terang mode gaya style"),
    LookAndFeelSetting(R.string.theme_style, "tema theme gaya style classic frost liquid metro cyber neo brutalism material you amoled kaca glass"),
    LookAndFeelSetting(R.string.theme_customize, "custom kustom warna color accent aksen gradient gradien studio"),
    LookAndFeelSetting(R.string.settings_hide_tabs_scrolling, "tab hide sembunyikan scroll gulir bar navigasi"),
    LookAndFeelSetting(R.string.settings_data_saver, "data saver hemat kuota metered wifi mobile seluler"),
    LookAndFeelSetting(R.string.settings_ui_size, "ukuran display size scale skala font besar kecil zoom"),
    LookAndFeelSetting(R.string.settings_reduce_motion, "motion animasi animation kurangi reduce gerak aksesibilitas accessibility"),
    LookAndFeelSetting(R.string.theme_reduce_transparency, "transparency transparansi blur kaca glass aksesibilitas accessibility"),
    LookAndFeelSetting(R.string.settings_poster_accent, "poster accent aksen warna cover tampilan"),
    LookAndFeelSetting(R.string.settings_animated_poster, "poster animated animasi bergerak cover"),
    LookAndFeelSetting(R.string.theme_battery_amoled, "amoled battery baterai hitam black saver hemat"),
    LookAndFeelSetting(R.string.settings_hide_status_bar, "status bar sembunyikan hide jam notifikasi"),
    LookAndFeelSetting(R.string.settings_hide_nav_bar, "navigation nav bar sembunyikan hide tombol"),
    LookAndFeelSetting(R.string.settings_keep_screen_on, "screen layar menyala on awake tidur sleep"),
    LookAndFeelSetting(R.string.settings_custom_background, "background latar wallpaper foto photo gambar image galeri gallery blur dim opacity"),
    LookAndFeelSetting(R.string.settings_layout_tiles, "settings tile tiles kotak grid list daftar layout tampilan pengaturan windows phone"),
    LookAndFeelSetting(R.string.settings_fab_style, "fab add button tombol tambah plus kucing cat"),
    // Poster language moved from Settings into Look & Feel (#532).
    LookAndFeelSetting(R.string.poster_language, "poster language bahasa cover artwork look feel palette palet"),
)

/**
 * Packs Settings tiles into two-column rows. A span-2 (wide) tile always
 * takes its own row; span-1 tiles pair up, and a lone span-1 tile before a
 * wide tile stays alone so the wide tile is never squeezed. Returns rows
 * of indices into [spans].
 */
internal fun settingsTileRows(spans: List<Int>): List<List<Int>> {
    val rows = mutableListOf<List<Int>>()
    var pending: Int? = null
    spans.forEachIndexed { index, span ->
        if (span >= 2) {
            pending?.let { rows.add(listOf(it)); pending = null }
            rows.add(listOf(index))
        } else if (pending == null) {
            pending = index
        } else {
            rows.add(listOf(pending!!, index))
            pending = null
        }
    }
    pending?.let { rows.add(listOf(it)) }
    return rows
}

/**
 * Library tools that moved from Settings to the Library toolbar
 * (#532): Countdown widget, Import collection, Scan episode folder
 * and Watch together. They no longer appear as Settings rows, but
 * Settings search still indexes them; a match shows a shortcut row
 * that opens the Library tab and triggers the tool there.
 */
internal enum class LibraryToolAction {
    CountdownWidget,
    ImportCollection,
    ScanEpisodeFolder,
    WatchTogether,
    ShareList,
    LibraryHealth,
    ContinueReminder
}

internal data class LibraryToolSetting(
    val action: LibraryToolAction,
    @StringRes val titleRes: Int,
    val keywords: String,
)

internal val LIBRARY_TOOL_SETTINGS: List<LibraryToolSetting> = listOf(
    LibraryToolSetting(
        LibraryToolAction.CountdownWidget,
        R.string.countdown_widget_title,
        "widget countdown hitung mundur rilis release appearance tampilan library toolbar"
    ),
    LibraryToolSetting(
        LibraryToolAction.ImportCollection,
        R.string.import_collection,
        "import impor collection koleksi csv anilist trakt library tools alat perpustakaan toolbar"
    ),
    LibraryToolSetting(
        LibraryToolAction.ScanEpisodeFolder,
        R.string.folder_scan_title,
        "folder scan pindai episode file saf library tools alat perpustakaan toolbar"
    ),
    LibraryToolSetting(
        LibraryToolAction.WatchTogether,
        R.string.watch_together_title,
        "watch together nonton bareng sync sinkron sharing berbagi library toolbar"
    ),
    // Share a list merged into the Library Share button (#532).
    LibraryToolSetting(
        LibraryToolAction.ShareList,
        R.string.shared_list_title,
        "share list daftar qr file sharing berbagi library toolbar bagikan"
    ),
    // Library health moved to the Library toolbar (#532).
    // Continue-watching reminder moved to the Library Tools dropdown.
    LibraryToolSetting(
        LibraryToolAction.ContinueReminder,
        R.string.settings_stale_reminder,
        "continue watching reminder pengingat lanjut nonton menonton notification notifikasi stale library toolbar tools"
    ),
    LibraryToolSetting(
        LibraryToolAction.LibraryHealth,
        R.string.health_title,
        "library health kesehatan duplicate duplikat repair perbaiki library tools alat perpustakaan toolbar"
    ),
)

/**
 * Which moved Library tools Settings search should show for [query],
 * given their already-resolved [titles]. A blank query returns none:
 * the tools live in the Library toolbar now, so the Settings root
 * must not duplicate them — only an actual search surfaces the
 * shortcut rows that route back to Library.
 */
internal fun matchingLibraryTools(
    query: String,
    titles: Map<LibraryToolAction, String>,
): List<LibraryToolAction> {
    if (query.isBlank()) return emptyList()
    return LIBRARY_TOOL_SETTINGS
        .filter { setting ->
            settingsRowMatches(query, titles[setting.action].orEmpty(), setting.keywords)
        }
        .map { it.action }
}
