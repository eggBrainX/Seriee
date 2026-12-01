package com.seriee.app.ui

import org.json.JSONArray

/**
 * Kotlin side of the single canonical case catalog (see
 * `app/src/androidTest/assets/case-catalog.json`). Every id below is copied
 * verbatim from the "Shared coverage catalog" table in the approved design;
 * [CatalogConsistencyTest] fails if the two sides drift apart.
 */
object CaseIds {
    const val ONBOARDING_FIRST_RUN = "onboarding.first_run"
    const val ONBOARDING_SKIP_PERSISTS = "onboarding.skip_persists"
    const val PROGRESS_ADD_TITLE = "progress.add_title"
    const val PROGRESS_ADVANCE_EPISODE = "progress.advance_episode"
    const val PROGRESS_COMPLETE_LAST_EPISODE = "progress.complete_last_episode"
    const val PROGRESS_STREAK = "progress.streak"
    const val LIBRARY_SEARCH = "library.search"
    const val LIBRARY_FILTER_STATUS = "library.filter_status"
    const val LIBRARY_SORT = "library.sort"
    const val LIBRARY_GRID_LIST = "library.grid_list"
    const val LIBRARY_FAVORITE = "library.favorite"
    const val MEDIA_ADD = "media.add"
    const val MEDIA_EDIT = "media.edit"
    const val MEDIA_DELETE = "media.delete"
    const val MEDIA_DUPLICATE_GUARD = "media.duplicate_guard"
    const val INSIGHTS_METRICS = "insights.metrics"
    const val INSIGHTS_CLEAR_HISTORY_KEEPS_LIBRARY = "insights.clear_history_keeps_library"
    const val REMINDER_CREATE_PRESET = "reminder.create_preset"
    const val REMINDER_TEST_ALARM = "reminder.test_alarm"
    const val REMINDER_SKIP_PAST = "reminder.skip_past"
    const val BACKUP_EXPORT = "backup.export"
    const val BACKUP_IMPORT_MERGE = "backup.import_merge"
    const val BACKUP_IMPORT_REPLACE = "backup.import_replace"
    const val IMPORT_MAL_XML = "import.mal_xml"
    const val IMPORT_ANILIST_USERNAME = "import.anilist_username"
    const val THEMES_APPEARANCE = "themes.appearance"
    const val THEMES_STYLE_VARIANTS = "themes.style_variants"
    const val THEMES_THEME_STUDIO_BASICS = "themes.theme_studio_basics"
    const val LANGUAGE_SWITCH = "language.switch"
    const val ABOUT_CHANGELOG = "about.changelog"
    const val ABOUT_REPORT_BUG = "about.report_bug"
    const val SHARE_CARD_MODES = "share_card.modes"
    const val APPLOCK_ENABLE_DISABLE = "applock.enable_disable"
    const val APPLOCK_PROMPT_ON_RESUME = "applock.prompt_on_resume"
    const val WIDGET_ADD_AND_REFRESH = "widget.add_and_refresh"
    const val DISCOVER_SEARCH = "discover.search"
    const val CALENDAR_VIEW_AND_JUMP = "calendar.view_and_jump"
    const val PDF_EXPORT = "pdf.export"

    val ALL_IDS: Set<String> = setOf(
        ONBOARDING_FIRST_RUN,
        ONBOARDING_SKIP_PERSISTS,
        PROGRESS_ADD_TITLE,
        PROGRESS_ADVANCE_EPISODE,
        PROGRESS_COMPLETE_LAST_EPISODE,
        PROGRESS_STREAK,
        LIBRARY_SEARCH,
        LIBRARY_FILTER_STATUS,
        LIBRARY_SORT,
        LIBRARY_GRID_LIST,
        LIBRARY_FAVORITE,
        MEDIA_ADD,
        MEDIA_EDIT,
        MEDIA_DELETE,
        MEDIA_DUPLICATE_GUARD,
        INSIGHTS_METRICS,
        INSIGHTS_CLEAR_HISTORY_KEEPS_LIBRARY,
        REMINDER_CREATE_PRESET,
        REMINDER_TEST_ALARM,
        REMINDER_SKIP_PAST,
        BACKUP_EXPORT,
        BACKUP_IMPORT_MERGE,
        BACKUP_IMPORT_REPLACE,
        IMPORT_MAL_XML,
        IMPORT_ANILIST_USERNAME,
        THEMES_APPEARANCE,
        THEMES_STYLE_VARIANTS,
        THEMES_THEME_STUDIO_BASICS,
        LANGUAGE_SWITCH,
        ABOUT_CHANGELOG,
        ABOUT_REPORT_BUG,
        SHARE_CARD_MODES,
        APPLOCK_ENABLE_DISABLE,
        APPLOCK_PROMPT_ON_RESUME,
        WIDGET_ADD_AND_REFRESH,
        DISCOVER_SEARCH,
        CALENDAR_VIEW_AND_JUMP,
        PDF_EXPORT,
    )

    /** Every case id present in the catalog JSON. */
    fun parseCatalog(json: String): Set<String> {
        val array = JSONArray(json)
        val ids = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            ids.add(array.getJSONObject(i).getString("id"))
        }
        return ids
    }

    /** Case ids whose `default_enabled` flag is true in the catalog JSON. */
    fun defaultEnabled(json: String): Set<String> {
        val array = JSONArray(json)
        val ids = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val entry = array.getJSONObject(i)
            if (entry.getBoolean("default_enabled")) {
                ids.add(entry.getString("id"))
            }
        }
        return ids
    }
}
