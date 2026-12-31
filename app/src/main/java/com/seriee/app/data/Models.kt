package com.seriee.app.data

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.seriee.app.R

enum class MediaType(@StringRes val labelRes: Int) {
    Series(R.string.type_series),
    Movie(R.string.type_movie)
}

enum class WatchStatus(@StringRes val labelRes: Int) {
    Watching(R.string.status_watching),
    Completed(R.string.status_completed),
    PlanToWatch(R.string.status_plan_to_watch),
    ComingSoon(R.string.status_coming_soon),
    OnHold(R.string.status_on_hold),
    Dropped(R.string.status_dropped)
}

/**
 * Library presentation modes (#532). Declaration order is the cycle
 * order of the Library toolbar view button: tapping it advances to
 * [next], long-press opens a picker with all six.
 */
enum class LibraryViewMode(@StringRes val labelRes: Int) {
    Grid3(R.string.library_view_grid3),
    Grid2(R.string.library_view_grid2),
    List(R.string.list),
    Compact(R.string.library_view_compact),
    Banner(R.string.library_view_banner),
    Shelf(R.string.library_view_shelf);

    /** Poster-grid modes (the rest render as a single column). */
    val isGrid: Boolean get() = this == Grid3 || this == Grid2

    fun next(): LibraryViewMode = entries[(ordinal + 1) % entries.size]

    companion object {
        /**
         * Resolve the persisted mode. A stored name wins; an absent or
         * unknown name (first run after upgrading, or a downgrade that
         * wrote only the legacy boolean) falls back to the old grid/list
         * preference: grid -> [Grid3] (the old adaptive grid showed
         * about three columns on phones), list -> [List].
         */
        fun resolve(storedName: String?, legacyGridView: Boolean): LibraryViewMode =
            entries.firstOrNull { it.name == storedName }
                ?: if (legacyGridView) Grid3 else List
    }
}

/**
 * How the app picks light or dark surfaces.
 *
 * Appearance and [AppThemeStyle] are independent axes: every style ships both
 * a light and a dark variant.
 */
/** Which tab the app opens on. [page] is the pager index, -1 for LastUsed. */
enum class StartTab(@StringRes val labelRes: Int, val page: Int) {
    LastUsed(R.string.start_tab_last_used, -1),
    Progress(R.string.nav_progress, 0),
    Library(R.string.nav_library, 1),
    Insights(R.string.nav_insights, 2),
    // No Calendar entry since issue #601: Calendar is a top-bar overlay,
    // not a tab. A stored "Calendar" falls back to LastUsed in fromName.
    Discover(R.string.nav_discover, 3);

    companion object {
        fun fromName(name: String?): StartTab =
            entries.firstOrNull { it.name == name } ?: LastUsed
    }
}

/** Which add (+) button the bottom bar shows; chosen in Look & Feel. */
enum class FabStyle(@StringRes val labelRes: Int) {
    Cat(R.string.fab_style_cat),
    Classic(R.string.fab_style_classic),
    Clapper(R.string.fab_style_clapper),
    Spin(R.string.fab_style_spin),
    Neon(R.string.fab_style_neon),
    Coin(R.string.fab_style_coin);

    companion object {
        fun fromName(name: String?): FabStyle =
            entries.firstOrNull { it.name == name } ?: Cat
    }
}

/** How long the app may stay backgrounded before the biometric lock re-engages. */
enum class AppLockTimeout(@StringRes val labelRes: Int, val millis: Long) {
    Immediately(R.string.app_lock_timeout_immediately, 0L),
    ThirtySeconds(R.string.app_lock_timeout_30s, 30_000L),
    OneMinute(R.string.app_lock_timeout_1m, 60_000L),
    FiveMinutes(R.string.app_lock_timeout_5m, 300_000L);

    companion object {
        fun fromName(name: String?): AppLockTimeout =
            entries.firstOrNull { it.name == name } ?: ThirtySeconds
    }
}

/** Cadence of the automatic backup, checked once per app start. */
enum class AutoBackupInterval(@StringRes val labelRes: Int, val millis: Long) {
    Daily(R.string.auto_backup_daily, 24L * 60 * 60 * 1000),
    Weekly(R.string.auto_backup_weekly, 7L * 24 * 60 * 60 * 1000);

    companion object {
        fun fromName(name: String?): AutoBackupInterval =
            entries.firstOrNull { it.name == name } ?: Daily
    }
}

enum class AppThemeMode(@StringRes val labelRes: Int) {
    System(R.string.theme_mode_system),
    Light(R.string.theme_mode_light),
    Dark(R.string.theme_mode_dark);

    companion object {
        fun fromName(name: String?): AppThemeMode =
            entries.firstOrNull { it.name == name } ?: System
    }
}

/** Visual treatment applied on top of the chosen appearance. */
enum class AppThemeStyle(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int
) {
    Classic(R.string.theme_style_classic, R.string.theme_style_classic_desc),
    Amoled(R.string.theme_style_amoled, R.string.theme_style_amoled_desc),
    Frost(R.string.theme_style_frost, R.string.theme_style_frost_desc),
    Liquid(R.string.theme_style_liquid, R.string.theme_style_liquid_desc),
    MaterialYou(R.string.theme_style_material_you, R.string.theme_style_material_you_desc),
    NeoBrutalism(R.string.theme_style_neo_brutalism, R.string.theme_style_neo_brutalism_desc),
    Metro(R.string.theme_style_metro, R.string.theme_style_metro_desc),
    Cyber(R.string.theme_style_cyber, R.string.theme_style_cyber_desc),
    // Keep Custom last: the theme chooser follows enum order and places the
    // transparency toggles directly after the style list.
    Custom(R.string.theme_style_custom, R.string.theme_style_custom_desc);

    companion object {
        fun fromName(name: String?): AppThemeStyle =
            entries.firstOrNull { it.name == name } ?: Classic
    }
}

/**
 * Maps the flat [AppTheme] list used up to 0.4.1 onto the appearance/style pair.
 * Kept pure so it can be unit-tested and reused for theme codes.
 */
object LegacyThemeMap {
    fun migrate(name: String?): Pair<AppThemeMode, AppThemeStyle> = when (name) {
        "FollowSystem" -> AppThemeMode.System to AppThemeStyle.Classic
        "Dark" -> AppThemeMode.Dark to AppThemeStyle.Classic
        "Amoled" -> AppThemeMode.Dark to AppThemeStyle.Amoled
        "Glass" -> AppThemeMode.Dark to AppThemeStyle.Frost
        "LiquidGlass" -> AppThemeMode.Dark to AppThemeStyle.Liquid
        "Light" -> AppThemeMode.Light to AppThemeStyle.Classic
        "Custom" -> AppThemeMode.Dark to AppThemeStyle.Custom
        else -> AppThemeMode.Dark to AppThemeStyle.Classic
    }
}

/**
 * Preferred language for poster artwork (issue #439). [Original] keeps the
 * source's primary poster (the pre-feature behaviour); the others ask
 * sources that publish language variants (TMDB's images endpoint) for that
 * language first and fall back to the primary poster. AniList, TVMaze and
 * OMDb expose a single cover, so they always fall back.
 */
enum class PosterLanguage(@StringRes val labelRes: Int, val tmdbCode: String?) {
    Original(R.string.poster_language_original, null),
    English(R.string.language_english, "en"),
    Japanese(R.string.poster_language_japanese, "ja"),
    Indonesian(R.string.language_indonesian, "id");

    companion object {
        fun fromName(name: String?): PosterLanguage =
            entries.firstOrNull { it.name == name } ?: Original

        /** Null = no per-title override (follow the global preference). */
        fun fromNameOrNull(name: String?): PosterLanguage? =
            entries.firstOrNull { it.name == name }
    }
}

enum class AppLanguage(@StringRes val labelRes: Int, val tag: String) {
    System(R.string.language_system, ""),
    English(R.string.language_english, "en"),
    Indonesian(R.string.language_indonesian, "in");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag == (tag ?: "") } ?: System
    }
}

@Immutable
data class EpisodeFile(
    val number: Int,
    val uri: String,
    val displayName: String
)

/**
 * Returns [raw] when it is a `content://` URI that is safe to hand to an
 * external video player, or null otherwise. Picked episode files always
 * arrive as SAF `content://` URIs, so any other scheme (`file://`,
 * `https://`, `intent:`, …) can only come from imported data and must never
 * reach an ACTION_VIEW intent. Seriee's own FileProvider authority is also
 * rejected: a crafted backup must not be able to aim the player (and its
 * read grant) at app-private shared files such as debug logs or exports.
 * Pure string parsing so it is unit-testable without android.net.Uri.
 */
internal fun sanitizeVideoUriString(raw: String): String? {
    val trimmed = raw.trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0) return null
    if (!trimmed.substring(0, schemeEnd).equals("content", ignoreCase = true)) return null
    val authority = trimmed.substring(schemeEnd + 3)
        .substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@').substringBefore(':')
        .lowercase()
    if (authority.isEmpty()) return null
    if (authority == "com.seriee.app.fileprovider" ||
        (authority.startsWith("com.seriee.app.") && authority.endsWith(".fileprovider"))
    ) return null
    return trimmed
}

enum class ReminderTiming { AtRelease, OneHourBefore, MorningOf, DayBefore }

@Immutable
data class Season(
    val number: Int,
    val currentEp: Int = 0,
    val totalEp: Int = 1,
    val episodes: List<EpisodeFile> = emptyList()
)

/**
 * Canonical season list used at decode/import boundaries (issues #156, #193):
 * seasons are sorted by number and duplicates are merged instead of being
 * left for progress code to interpret by list position. Merging keeps the
 * furthest progress and largest total, and unions episode files. Season and
 * episode numbers are coerced to the positive range the rest of the app
 * assumes; negative progress/totals are clamped to zero. A zero total is
 * preserved: in-memory it marks a season with nothing to advance into, and
 * the JSON decoder applies its own at-least-one repair before this runs.
 */
internal fun normalizeSeasons(seasons: List<Season>): List<Season> =
    seasons
        .groupBy { it.number.coerceAtLeast(1) }
        .entries
        .sortedBy { it.key }
        .map { (number, duplicates) ->
            val total = duplicates.maxOf { it.totalEp }.coerceAtLeast(0)
            Season(
                number = number,
                // Invariant (issue #370): watched never exceeds a known
                // total. A zero total means "not known yet" in memory and
                // keeps its progress; the parser coerces stored totals to
                // at least 1, so parsed data is always clamped.
                currentEp = duplicates.maxOf { it.currentEp }.coerceAtLeast(0)
                    .let { if (total > 0) it.coerceAtMost(total) else it },
                totalEp = total,
                episodes = duplicates
                    .flatMap { it.episodes }
                    .map { it.copy(number = it.number.coerceAtLeast(1)) }
                    .distinct()
                    .sortedWith(compareBy<EpisodeFile> { it.number }.thenBy { it.uri }.thenBy { it.displayName })
                    // One file per episode number: duplicates with a
                    // different URI/name made playback choice ambiguous.
                    .distinctBy { it.number }
            )
        }

@Immutable
data class MediaItem(
    val id: String,
    val title: String,
    val type: MediaType,
    val status: WatchStatus,
    val poster: String,
    val season: Int = 1,
    val currentEp: Int = 0,
    val totalEp: Int = 1,
    val pinned: Boolean = false,
    val streamUrl: String = "",
    val videoPath: String = "",
    val videoUri: String = "",
    val releaseDate: Long? = null,
    val reminderEnabled: Boolean = false,
    val tags: List<String> = emptyList(),
    val rating: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val seasons: List<Season> = emptyList(),
    val description: String = "",
    val source: String = "",
    val sourceId: String = "",
    /**
     * Whether the [source]/[sourceId] linkage was established in-app (metadata
     * fetch, AniList/MAL list import) rather than arriving inside a backup
     * file. Untrusted linkage must never drive outbound writes (AniList
     * progress push): a crafted backup could otherwise point the push at
     * arbitrary media IDs on the user's account. Re-importing the list from
     * the source re-confirms the linkage and restores trust. Defaults to
     * true so libraries stored before this field existed keep syncing.
     */
    val sourceTrusted: Boolean = true,
    /**
     * Alternate names from the metadata source (romaji / native / synonyms).
     * Never shown in the UI; used to recognise episode files whose name carries
     * a translated or romanised show title.
     */
    val altTitles: List<String> = emptyList(),
    /** Source says the show is still airing. */
    val airing: Boolean = false,
    /** At least one episode has aired (a finished/cancelled show also sets this). */
    val airingStarted: Boolean = false,
    /** Next episode number, when the source knows it. */
    val nextEpisode: Int? = null,
    /** Season the next episode belongs to (e.g. 3 for "The Apothecary Diaries Season 3"). */
    val nextEpisodeSeason: Int? = null,
    /** Epoch millis of the next airing episode. */
    val nextAirAt: Long? = null,
    /** Number of the most recently *aired* episode (not user progress), when known. */
    val lastAiredEpisode: Int? = null,
    /** Season the most recently aired episode belongs to. */
    val lastAiredEpisodeSeason: Int? = null,
    /** Epoch millis when the most recently aired episode aired. */
    val lastAiredAt: Long? = null,
    /** When the airing fields were last refreshed from a metadata source. */
    val airingCheckedAt: Long = 0L,
    /** Per-episode star ratings, keyed by episodeKey(season, episode). Values 1..5. */
    val episodeRatings: Map<String, Int> = emptyMap(),
    /** Per-episode free-text notes, keyed by episodeKey(season, episode). */
    val episodeNotes: Map<String, String> = emptyMap(),
    /** How many times this title has been rewatched after completion. */
    val rewatchCount: Int = 0,
    /** User-defined custom lists this title belongs to (separate from tags). */
    val lists: List<String> = emptyList(),
    /**
     * Position of this title inside each custom list, keyed by the
     * lowercased list name (list names match case-insensitively
     * everywhere else). Set by the list editor's drag order; absent
     * for lists built before ordering existed, which keep library
     * order after the positioned titles.
     */
    val listPositions: Map<String, Int> = emptyMap(),
    /** Real per-episode duration in minutes from metadata; 0 = unknown (Insights falls back to an estimate). */
    val episodeDurationMin: Int = 0,
    /** Vetro: short "thought bubble" comment shown on this title's share card (max 52 chars). */
    val shareComment: String = "",
    /** Vetro: when true, this title is excluded from reminders and the notification centre. */
    val notificationsMuted: Boolean = false,
    /** Vetro: per-season star ratings, keyed by seasonKey(season). Values 1..5. */
    val seasonRatings: Map<String, Int> = emptyMap(),
    /**
     * Deletion tombstones (issue #387): field/value key -> epoch millis
     * when the user deliberately cleared it. Merge-restore honours a
     * tombstone newer than the backup copy's last edit instead of
     * resurrecting the deleted rating/tag/note. Absent in backups from
     * before this field existed; those merge as before.
     */
    val deletedFields: Map<String, Long> = emptyMap(),
    /**
     * Which local season the linked AniList entry represents (AniList
     * entries are per-season). Set on AniList list import and in-app
     * metadata fetch, changeable in the title detail; null = unset, and
     * the progress push falls back to the active season (pre-#388
     * libraries). Only meaningful when [source] is AniList.
     */
    val linkedSeason: Int? = null,
    /**
     * Per-title poster language override (issue #439); null follows the
     * global preference. Only affects poster refetch/search results —
     * changing it never rewrites the stored poster by itself.
     */
    val posterLanguage: PosterLanguage? = null,
    /**
     * Manual franchise/collection assignment for the Library collection
     * view (issue #430). Blank = no manual collection; the grouping
     * heuristic may still place the title with its franchise siblings.
     */
    val collection: String = "",
    /** When the episode reminder fires relative to the air time. */
    val reminderTiming: ReminderTiming = ReminderTiming.AtRelease,
    /** Season the reminder follows; null = the active (airing) season. */
    val reminderSeason: Int? = null,
    /** Keep reminding for the next season's premiere after this one ends. */
    val followNextSeason: Boolean = false,
    /** Manual weekly schedule override: ISO day-of-week 1=Mon..7=Sun. */
    val scheduleOverrideDay: Int? = null,
    /** Manual weekly schedule override: minute of day 0..1439. */
    val scheduleOverrideMinute: Int? = null,
    /** Hide unaired-episode details until they air. */
    val spoilerGuardUnaired: Boolean = true,
    /**
     * How precisely the release moment is known. Only
     * [SchedulePrecision.Exact] carries [releaseDate]; month-year and
     * TBA titles store no timestamp at all, so calendar, reminder and
     * countdown surfaces can never invent a fake day for them.
     * Defaults to Exact so pre-feature rows keep their meaning (a
     * Coming Soon row without a date reads as TBA — see
     * [ReleaseSchedules.of]).
     */
    val schedulePrecision: SchedulePrecision = SchedulePrecision.Exact,
    /** Release year for month-year/TBA schedules; null when unknown. */
    val releaseYear: Int? = null,
    /** Release month 1..12 for month-year schedules; null otherwise. */
    val releaseMonth: Int? = null,
    /**
     * The user set this schedule by hand. Batch/periodic refetch must
     * never overwrite a manual schedule without confirmation.
     */
    val scheduleManual: Boolean = false,
    /** When a schedule refetch last checked this title; 0 = never. */
    val scheduleCheckedAt: Long = 0L,
    /**
     * The user explicitly turned this title's reminder off. Distinct
     * from [reminderEnabled] being false merely because a TBA /
     * month-year schedule has no instant to arm yet: a refetch that
     * finds an exact date arms the reminder only when this is false,
     * so an explicit opt-out is never silently undone (hunt9 #5).
     */
    val reminderOptOut: Boolean = false
) {
    val effectiveSeasons: List<Season>
        get() = if (seasons.isNotEmpty()) seasons else {
            val legacyEpisodes = if (videoUri.isNotBlank()) {
                listOf(EpisodeFile(number = currentEp.coerceAtLeast(1), uri = videoUri, displayName = videoPath.ifBlank { "video" }))
            } else emptyList()
            listOf(
                Season(
                    number = season.coerceAtLeast(1),
                    currentEp = currentEp,
                    totalEp = totalEp.coerceAtLeast(1),
                    episodes = legacyEpisodes
                )
            )
        }

    val totalEpisodes: Int
        get() = if (type == MediaType.Movie) 1 else effectiveSeasons.sumOf { it.totalEp.coerceAtLeast(1) }

    val watchedEpisodes: Int
        get() = if (type == MediaType.Movie) (if (currentEp > 0) 1 else 0) else effectiveSeasons.sumOf { it.currentEp.coerceIn(0, it.totalEp.coerceAtLeast(1)) }

    val percent: Int
        // Clamped (issue #372): merged/crafted progress must never read
        // past 100% in the UI, share cards or CSV export.
        get() = if (totalEpisodes <= 0) 0
        else Math.round(watchedEpisodes * 100f / totalEpisodes).coerceIn(0, 100)

    val fraction: Float
        get() = if (totalEpisodes <= 0) 0f else (watchedEpisodes.toFloat() / totalEpisodes).coerceIn(0f, 1f)
}

/** Stable map key for per-episode data (ratings/notes): "S{season}E{episode}". */
fun episodeKey(season: Int, episode: Int): String = "S${season}E${episode}"

/** Stable map key for per-season data (ratings): "S{season}". */
fun seasonKey(season: Int): String = "S${season}"

/** Max length of one per-episode note; enforced on save and at parse. */
const val MAX_EPISODE_NOTE_CHARS = 2_000

private val EPISODE_KEY_REGEX = Regex("""S(\d{1,6})E(\d{1,7})""")
private val SEASON_KEY_REGEX = Regex("""S(\d{1,6})""")

/** Parses an episodeKey back to (season, episode), null when malformed
 *  or out of range. Leading zeros are accepted and canonicalised by
 *  re-emitting [episodeKey]. */
fun parseEpisodeKey(key: String): Pair<Int, Int>? {
    val match = EPISODE_KEY_REGEX.matchEntire(key.trim()) ?: return null
    val season = match.groupValues[1].toIntOrNull()?.takeIf { it >= 1 } ?: return null
    val episode = match.groupValues[2].toIntOrNull()?.takeIf { it >= 1 } ?: return null
    return season to episode
}

/** Parses a seasonKey back to the season number, null when malformed. */
fun parseSeasonKey(key: String): Int? =
    SEASON_KEY_REGEX.matchEntire(key.trim())?.groupValues?.get(1)
        ?.toIntOrNull()?.takeIf { it >= 1 }

/**
 * Drops per-episode/season ratings and notes that no longer belong to a
 * tracked season (season deleted/renumbered in the form, or a season
 * total shrunk below the rated episode), instead of leaving them
 * orphaned — or attached to the wrong episode after a renumber.
 * Movies keep only the S1E1 / S1 entries.
 */
fun MediaItem.pruneEpisodeData(): MediaItem {
    val totals: Map<Int, Int> = if (type == MediaType.Movie) {
        mapOf(1 to 1)
    } else {
        effectiveSeasons.associate { it.number.coerceAtLeast(1) to it.totalEp.coerceAtLeast(1) }
    }
    fun episodeAllowed(key: String): Boolean {
        val (season, episode) = parseEpisodeKey(key) ?: return false
        val total = totals[season] ?: return false
        return episode <= total
    }
    val ratings = episodeRatings.filterKeys(::episodeAllowed)
    val notes = episodeNotes.filterKeys(::episodeAllowed)
    val seasonRatings = seasonRatings.filterKeys { key ->
        parseSeasonKey(key)?.let { it in totals } == true
    }
    if (ratings == episodeRatings && notes == episodeNotes &&
        seasonRatings == this.seasonRatings
    ) return this
    return copy(
        episodeRatings = ratings,
        episodeNotes = notes,
        seasonRatings = seasonRatings
    )
}
