package com.seriee.app.data

import androidx.annotation.StringRes
import com.seriee.app.R

enum class ImportSource { AniList, MyAnimeList, Trakt, Simkl, Letterboxd, IMDb, MyDramaList }

enum class ImportMode { Merge, Replace }

enum class ImportPhase { Idle, Loading, Preview, Applying, Done, Error }

enum class ImportError(@StringRes val messageRes: Int) {
    UserNotFound(R.string.import_error_user_not_found),
    ListPrivateOrEmpty(R.string.import_error_private_or_empty),
    RateLimited(R.string.import_error_rate_limited),
    Network(R.string.import_error_network),
    Parse(R.string.import_error_parse),
    FileInvalid(R.string.import_error_file_invalid),
    Cancelled(R.string.import_error_cancelled),
    NoEntries(R.string.import_no_entries),
    MissingCredentials(R.string.import_error_missing_credentials),
    InvalidCredentials(R.string.import_error_invalid_credentials),
    Unknown(R.string.import_error_unknown),

    /** A restore/export/auto-backup process owns the library right now. */
    ProcessBusy(R.string.import_error_process_busy),

    /** The library changed while the import was applying (hunt9 M7). */
    LibraryChanged(R.string.import_error_library_changed)
}

class ImportException(val error: ImportError, cause: Throwable? = null) :
    Exception(error.name, cause)

/** One row from AniList's public `mediaList` collection. */
data class AniListEntry(
    val id: Long,
    val title: String,
    val format: String,
    val totalEpisodes: Int,
    val progress: Int,
    val score10: Double,
    val status: String,
    val poster: String,
    val genres: List<String>,
    val description: String,
    val notes: String,
    /** AniList `repeat`: completed rewatches of this entry. */
    val repeatCount: Int = 0
)

/** One `<anime>` row from a MyAnimeList XML export. */
data class MalEntry(
    val id: String,
    val title: String,
    val type: String,
    val totalEpisodes: Int,
    val watchedEpisodes: Int,
    val score: Int,
    val status: String,
    val image: String,
    val tags: List<String>,
    val comments: String
)

/** Result of an AniList list fetch; [truncated] when the page cap cut
 *  the list short and more entries exist on the server. */
data class AniListFetchResult(
    val entries: List<AniListEntry>,
    val truncated: Boolean
)

/** One title from a Trakt public profile (watched, watchlist, or rated). */
data class TraktEntry(
    val id: Long,
    val title: String,
    val movie: Boolean,
    val year: Int,
    /** Episodes watched across regular seasons (specials excluded). */
    val progress: Int,
    /** Aired episodes Trakt knows about; 0 when unknown. */
    val totalEpisodes: Int,
    val score10: Double,
    /** watching / completed / plantowatch, derived by the client. */
    val status: String,
    val genres: List<String>,
    val description: String,
    val rewatchCount: Int = 0
)

/** One title from a Simkl library (`/sync/all-items`). */
data class SimklEntry(
    val id: Long,
    val title: String,
    val movie: Boolean,
    val year: Int,
    val progress: Int,
    val totalEpisodes: Int,
    val score10: Double,
    /** watching / plantowatch / hold / completed / dropped. */
    val status: String,
    val poster: String
)

/** Imported rows plus whether a cap/partial fetch cut the source short. */
data class ImportFetchResult<T>(
    val entries: List<T>,
    val truncated: Boolean = false
)

data class ImportPreview(
    val entries: List<MediaItem>,
    val total: Int,
    val newCount: Int,
    val updatedCount: Int,
    val unchangedCount: Int,
    val seriesCount: Int,
    val movieCount: Int,
    /** The source list had more entries than the fetch cap; the preview
     *  only covers part of it and the UI must say so. */
    val truncated: Boolean = false,
    /** Library size when the preview was computed; Replace preview and
     *  confirmation count what will be removed against this. */
    val currentCount: Int = 0
)

data class ImportResult(
    val added: Int,
    val updated: Int,
    val skipped: Int
) {
    val total: Int get() = added + updated + skipped
}

data class ImportUiState(
    val phase: ImportPhase = ImportPhase.Idle,
    val source: ImportSource = ImportSource.AniList,
    val mode: ImportMode = ImportMode.Merge,
    val fileName: String = "",
    val preview: ImportPreview? = null,
    val result: ImportResult? = null,
    val error: ImportError? = null,
    /** Entries processed by the in-flight apply (phase Applying). */
    val applyDone: Int = 0,
    /** Entries the in-flight apply will process, reminders included. */
    val applyTotal: Int = 0,
    /**
     * True once the apply has passed its commit point: cancelling is no
     * longer safe and the UI must not offer it. Before that point a
     * cancel leaves the library untouched and returns to the preview.
     */
    val applyCommitting: Boolean = false
)
