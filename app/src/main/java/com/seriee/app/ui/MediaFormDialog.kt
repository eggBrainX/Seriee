package com.seriee.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.EpisodeFile
import com.seriee.app.data.ShareQuickAdd
import com.seriee.app.data.ShareQuickAddRequest
import com.seriee.app.data.FetchScheduleRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.MetadataRepository
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.PosterStore
import com.seriee.app.data.pruneEpisodeData
import com.seriee.app.data.Season
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.parseSeasonNumberFromText
import com.seriee.app.reminder.ReminderScheduler
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val EPISODES_PAGE_SIZE = 50
private const val EPISODES_UNPAGED_LIMIT = 100

/**
 * Whether the "Missing only" chip should be offered for a season.
 *
 * The chip is only useful while some episodes are missing, but it must stay
 * visible while the filter is active: filling the last gap (or shrinking the
 * episode count) would otherwise hide the chip and leave the list filtered to
 * nothing with no control to switch back to the full list.
 */
/**
 * Page a go-to-episode target lands on, or null when there is nowhere to
 * go: in missing-only mode a filled episode is not in the list, so the
 * caller must say so instead of silently clearing the field (#367).
 * [target] is clamped to 1..[total] first, matching the field's 6-digit
 * cap (totals may exceed 9999).
 */
internal fun episodeGoToPage(
    target: Int,
    total: Int,
    missingOnly: Boolean,
    missingEpisodes: List<Int>,
    pageSize: Int
): Int? {
    if (total <= 0 || pageSize <= 0) return null
    val clamped = target.coerceIn(1, total)
    return if (missingOnly) {
        val idx = missingEpisodes.indexOf(clamped)
        if (idx >= 0) idx / pageSize else null
    } else {
        (clamped - 1) / pageSize
    }
}

internal fun showMissingOnlyChip(
    hasEpisodes: Boolean,
    missingCount: Int,
    total: Int,
    filterActive: Boolean
): Boolean = hasEpisodes && (filterActive || missingCount in 1..(total - 1))

internal data class SeasonDraft(
    val number: Int,
    val totalEpStr: String,
    val currentEpStr: String,
    val episodes: Map<Int, EpisodeFile> = emptyMap()
)

/**
 * Smallest unused season number (issue #282): deleting S2 from S1/S2/S3
 * and tapping Add Season recreates S2 instead of always appending max+1,
 * which made gaps impossible to refill.
 */
internal fun nextSeasonNumber(existing: Collection<Int>): Int {
    var n = 1
    while (n in existing) n++
    return n
}

/**
 * Validates one season draft's counts (issue #283) instead of silently
 * coercing them on save. Returns an error key, or null when valid:
 * "total" = blank/zero/non-numeric total, "current" = non-numeric,
 * negative, or above-total progress.
 */
internal fun seasonCountError(totalEpStr: String, currentEpStr: String): String? {
    val total = totalEpStr.trim().toIntOrNull()
    if (total == null || total < 1) return "total"
    val current = currentEpStr.trim().toIntOrNull()
    if (current == null || current < 0 || current > total) return "current"
    return null
}

/**
 * Merges fetched season drafts into the local ones by season number
 * (issue #276): fetched seasons update the matching local draft's total
 * while keeping its progress and episode files, and local seasons the
 * source does not mention are preserved instead of being dropped.
 */
internal fun mergeFetchedSeasonDrafts(
    local: List<SeasonDraft>,
    fetched: List<SeasonDraft>
): MutableList<SeasonDraft> {
    val byNumber = local.associateBy { it.number }.toMutableMap()
    for (f in fetched) {
        val existing = byNumber[f.number]
        byNumber[f.number] = if (existing == null) f else f.copy(
            currentEpStr = existing.currentEpStr,
            episodes = existing.episodes
        )
    }
    return byNumber.values.sortedBy { it.number }.toMutableList()
}

/**
 * Drops episode files that can never render (issue #281): numbers below 1
 * (e.g. an S01E00 pick) or above the season total after the total was
 * shrunk. Without this they were saved unreachable and could become the
 * item's first file URI.
 */
internal fun pruneOrphanEpisodes(
    episodes: Map<Int, EpisodeFile>,
    total: Int
): Map<Int, EpisodeFile> = episodes.filterKeys { it in 1..total }

/**
 * Encodes the form signature as one unambiguous string so the *initial*
 * signature can live in saveable state (issue #163): with plain `remember`
 * it was recomputed from the restored dirty fields after rotation/process
 * death, which silently disarmed the discard confirmation. Length-prefixed
 * leaves keep user text containing separators from colliding, and nested
 * lists/maps are encoded recursively so e.g. tags ["a, b"] and ["a", "b"]
 * stay distinct.
 */
internal fun mediaFormSignature(parts: List<Any?>): String {
    val out = StringBuilder()
    fun encode(value: Any?) {
        when (value) {
            null -> out.append("N;")
            is String -> out.append('S').append(value.length).append(':').append(value).append(';')
            is List<*> -> {
                out.append('L').append(value.size).append('[')
                value.forEach(::encode)
                out.append("];")
            }
            is Map<*, *> -> {
                out.append('M').append(value.size).append('{')
                value.entries.sortedBy { it.key.toString() }.forEach { (k, v) ->
                    encode(k)
                    encode(v)
                }
                out.append("};")
            }
            is EpisodeFile -> {
                out.append("E[")
                encode(value.number)
                encode(value.uri)
                encode(value.displayName)
                out.append("];")
            }
            else -> out.append('V').append(value.toString().length).append(':')
                .append(value.toString()).append(';')
        }
    }
    encode(parts)
    return out.toString()
}

/**
 * Saves the season drafts as one JSON string so the whole seasons editor
 * survives configuration changes and process death (issue #90). SeasonDraft
 * holds a Map and is not Bundle-saveable on its own; org.json is the same
 * encoding the library store already uses. Episode rows are stored as
 * [number, uri, displayName] triples.
 */
internal val SeasonDraftsSaver: Saver<MutableList<SeasonDraft>, String> = Saver(
    save = { drafts ->
        val arr = JSONArray()
        for (d in drafts) {
            val eps = JSONArray()
            for ((num, f) in d.episodes) {
                eps.put(JSONArray().put(num).put(f.uri).put(f.displayName))
            }
            arr.put(
                JSONObject()
                    .put("n", d.number)
                    .put("t", d.totalEpStr)
                    .put("c", d.currentEpStr)
                    .put("e", eps)
            )
        }
        arr.toString()
    },
    restore = { raw ->
        val arr = JSONArray(raw)
        val out = mutableListOf<SeasonDraft>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val epsArr = o.optJSONArray("e") ?: JSONArray()
            val eps = LinkedHashMap<Int, EpisodeFile>()
            for (j in 0 until epsArr.length()) {
                val e = epsArr.getJSONArray(j)
                val num = e.getInt(0)
                eps[num] = EpisodeFile(num, e.getString(1), e.getString(2))
            }
            out.add(SeasonDraft(o.getInt("n"), o.getString("t"), o.getString("c"), eps))
        }
        out
    }
)

/**
 * Whether the media-form sheet may hide (predictive back / swipe / scrim).
 * The sheet owns back for its window; this gate is what routes a dirty or
 * busy form to the discard confirmation instead of disposing mid-gesture.
 */
internal fun mediaSheetCanHide(pickerBusy: Boolean, dirty: Boolean): Boolean =
    !pickerBusy && !dirty

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaFormDialog(
    initial: MediaItem?,
    existing: List<MediaItem> = emptyList(),
    // Quick add from a share intent (issue #404): prefill + auto-fetch.
    prefill: ShareQuickAddRequest? = null,
    // Enables the "Read from image" OCR entry above Fetch cover & info.
    vm: com.seriee.app.SerieeViewModel? = null,
    onDismiss: () -> Unit,
    onSave: (MediaItem) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val fetchFailedMsg = stringResource(R.string.fetch_failed)
    val fetchAppliedMsg = stringResource(R.string.fetch_applied)
    val titleRequiredMsg = stringResource(R.string.title_required)
    val reminderNeedsDateMsg = stringResource(R.string.reminder_needs_date)
    val seasonTotalInvalidTemplate = stringResource(R.string.season_total_invalid)
    val seasonCurrentInvalidTemplate = stringResource(R.string.season_current_invalid)
    val duplicateMsg = stringResource(R.string.duplicate_media)
    val folderNoVideosMsg = stringResource(R.string.folder_no_videos)
    val fetchQueryEmptyMsg = stringResource(R.string.fetch_query_empty)
    val scope = rememberCoroutineScope()
    var showOcrImport by rememberSaveable { mutableStateOf(false) }

    var title by rememberSaveable { mutableStateOf(initial?.title ?: prefill?.titleHint ?: "") }
    // Hidden names from the metadata source (romaji / native / synonyms).
    var altTitles by rememberSaveable { mutableStateOf(initial?.altTitles ?: emptyList()) }
    var type by rememberSaveable { mutableStateOf(initial?.type ?: prefill?.typeHint ?: MediaType.Series) }
    var status by rememberSaveable { mutableStateOf(initial?.status ?: WatchStatus.Watching) }
    // URL and local-path posters keep separate state (issue #363) so
    // toggling the source never shows a local path as a URL, and clearing
    // one side cannot lose the other.
    var posterUrl by rememberSaveable {
        mutableStateOf((initial?.poster ?: "").takeUnless { PosterStore.isLocalPath(it) } ?: "")
    }
    var posterLocalPath by rememberSaveable {
        mutableStateOf((initial?.poster ?: "").takeIf { PosterStore.isLocalPath(it) } ?: "")
    }
    var posterIsStorage by rememberSaveable { mutableStateOf(PosterStore.isLocalPath(initial?.poster ?: "")) }
    fun currentPoster(): String = if (posterIsStorage) posterLocalPath else posterUrl
    var description by rememberSaveable { mutableStateOf(initial?.description ?: "") }
    var source by rememberSaveable { mutableStateOf(initial?.source ?: prefill?.source ?: "") }
    var sourceId by rememberSaveable { mutableStateOf(initial?.sourceId ?: prefill?.sourceId ?: "") }
    // Linkage an in-app metadata fetch actually confirmed (set in
    // applyFetch). A quick-add prefill alone never confirms anything:
    // with an empty title hint no fetch runs at all, and a failed or
    // non-matching fetch leaves the shared id unverified, so saving
    // must store it untrusted (see ShareQuickAdd.isLinkageTrusted).
    var fetchConfirmedSource by rememberSaveable { mutableStateOf<String?>(null) }
    var fetchConfirmedSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    // Season the linked AniList entry represents (#388); -1 = unset.
    var linkedSeason by rememberSaveable { mutableIntStateOf(initial?.linkedSeason ?: -1) }
    // A YouTube trailer share keeps its link as the streaming URL (#404).
    var streamUrl by rememberSaveable {
        mutableStateOf(
            initial?.streamUrl
                ?: prefill?.url?.takeIf {
                    it.contains("youtube.com") || it.contains("youtu.be")
                }
                ?: ""
        )
    }
    var videoPath by rememberSaveable { mutableStateOf(initial?.videoPath ?: "") }
    var videoUri by rememberSaveable { mutableStateOf(initial?.videoUri ?: "") }
    var releaseDate by rememberSaveable { mutableStateOf(initial?.releaseDate) }
    // Schedule precision: exact date / month-year / TBA. Month-year
    // and TBA store no timestamp, so nothing downstream can invent
    // a fake day. scheduleTouched marks a hand-picked schedule so
    // refetch must confirm before overwriting it; a fetched or
    // untouched schedule keeps its stored manual flag.
    var schedulePrecision by rememberSaveable {
        mutableStateOf(
            initial?.let {
                com.seriee.app.data.ReleaseSchedules.of(it).precision
            } ?: com.seriee.app.data.SchedulePrecision.Exact
        )
    }
    var releaseYear by rememberSaveable {
        mutableIntStateOf(
            initial?.let {
                com.seriee.app.data.ReleaseSchedules.of(it).year
            } ?: -1
        )
    }
    var releaseMonth by rememberSaveable {
        mutableIntStateOf(
            initial?.let {
                com.seriee.app.data.ReleaseSchedules.of(it).month
            } ?: -1
        )
    }
    var scheduleManual by rememberSaveable {
        mutableStateOf(initial?.scheduleManual ?: false)
    }
    var scheduleTouched by rememberSaveable { mutableStateOf(false) }
    var reminderEnabled by rememberSaveable {
        mutableStateOf(initial?.reminderEnabled ?: (initial?.status == WatchStatus.ComingSoon))
    }
    fun pickExactDate(selected: Long) {
        releaseDate = selected
        schedulePrecision = com.seriee.app.data.SchedulePrecision.Exact
        scheduleTouched = true
        reminderEnabled = true
    }
    // Airing schedule facts from the metadata source (kept in sync on fetch,
    // persisted on save so the Ongoing badge can render even without new data).
    var airing by rememberSaveable { mutableStateOf(initial?.airing ?: false) }
    var airingStarted by rememberSaveable { mutableStateOf(initial?.airingStarted ?: false) }
    var nextEpisode by rememberSaveable { mutableStateOf(initial?.nextEpisode) }
    var nextEpisodeSeason by rememberSaveable { mutableStateOf(initial?.nextEpisodeSeason) }
    var nextAirAt by rememberSaveable { mutableStateOf(initial?.nextAirAt) }
    var airingCheckedAt by rememberSaveable { mutableStateOf(initial?.airingCheckedAt ?: 0L) }
    var episodeDurationMin by rememberSaveable { mutableStateOf(initial?.episodeDurationMin ?: 0) }
    var tags by rememberSaveable { mutableStateOf(initial?.tags ?: emptyList()) }
    // Uncommitted text in the tag field: saveable so rotation keeps it, and
    // committed on save (and part of the dirty signature) instead of dropped.
    var pendingTag by rememberSaveable { mutableStateOf("") }
    var rating by rememberSaveable { mutableStateOf(initial?.rating ?: 0) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    // seasons drafts
    val seasonsDraftState = rememberSaveable(stateSaver = SeasonDraftsSaver) {
        mutableStateOf(
            run {
                val eff = initial?.effectiveSeasons
                if (!eff.isNullOrEmpty() && initial.type == MediaType.Series) {
                    eff.map { s ->
                        val map = mutableMapOf<Int, EpisodeFile>()
                        s.episodes.forEach { map[it.number] = it }
                        SeasonDraft(s.number, s.totalEp.toString(), s.currentEp.toString(), map)
                    }.toMutableList()
                } else mutableListOf(SeasonDraft(1, (initial?.totalEp ?: 12).toString(), (initial?.currentEp ?: 0).toString(), mutableMapOf()))
            }
        )
    }
    var seasonsDraft by seasonsDraftState

    // Per-season episode paging (season number -> state). Keeps 1000+ ep lists cheap.
    val episodePageBySeason = remember { mutableStateMapOf<Int, Int>() }
    val showMissingOnlyBySeason = remember { mutableStateMapOf<Int, Boolean>() }
    val gotoEpBySeason = remember { mutableStateMapOf<Int, String>() }
    // The episode list starts collapsed; a button reveals it (keeps 200+ ep forms short).
    val episodeListOpenBySeason = remember { mutableStateMapOf<Int, Boolean>() }

    // fetch state
    var fetchQuery by rememberSaveable { mutableStateOf(initial?.title ?: prefill?.titleHint ?: "") }
    var fetchResults by remember { mutableStateOf<List<MetadataResult>>(emptyList()) }
    var fetchLoading by remember { mutableStateOf(false) }
    // Sources still answering during a streaming search; named in the
    // loading line so a slow source is visible instead of a bare spinner.
    var fetchPendingSources by remember { mutableStateOf<List<String>>(emptyList()) }
    // Bumped when the query changes, a result is applied, or a new
    // search starts: partial callbacks from a superseded search must
    // never repopulate results the user has moved on from.
    var fetchGeneration by remember { mutableStateOf(0) }
    // The in-flight search itself (hunt7 B8): superseding a search
    // cancels its job, not just its right to publish — otherwise the
    // old sources keep spending data/rate-limit quota until their
    // 15 s timeouts and can 429 the search that replaced them.
    var fetchJob by remember { mutableStateOf<Job?>(null) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }
    val metadataRepo = remember { MetadataRepository() }

    // Keys live in the isolated, non-backed-up preferences file.
    val keysRepo = remember { SerieeRepository(context) }
    val tmdbKey = remember { keysRepo.loadTmdbKey() }
    val omdbKey = remember { keysRepo.loadOmdbKey() }

    fun upsertDraft(idx: Int, updated: SeasonDraft) {
        if (idx in seasonsDraft.indices) {
            val copy = seasonsDraft.toMutableList()
            copy[idx] = updated
            seasonsDraft = copy
        }
    }

    // [persistTreeUri] = tree URI returned by OpenDocumentTree() that owns these descendants.
    // When non-null, the caller must have persisted that tree URI already (see folderPicker)
    // and per-child persist attempts must be skipped: descendants built with
    // buildDocumentUriUsingTree() cannot take individual persistable grants
    // (that call throws and is swallowed, leaving no grant after reboot).
    // When null, [files] came from OpenMultipleDocuments()/OpenDocument() and each URI
    // can and must take its own persistable grant.
    // True while picked files are being resolved/merged (issue #280):
    // Save and dismiss are blocked so the pick cannot be thrown away by
    // saving before the merge lands.
    var pickerBusy by remember { mutableStateOf(false) }
    // Poster copy/normalise in flight (issue #536): Save and dismiss are
    // blocked exactly like pickerBusy, so saving immediately after
    // picking cannot store the old poster and drop the new one when it
    // lands in the closed form.
    var posterBusy by remember { mutableStateOf(false) }
    val formBusy = pickerBusy || posterBusy

    fun mergePicked(files: List<Uri>, targetSeasonIdx: Int = 0, persistTreeUri: Uri? = null) {
        if (files.isEmpty()) return
        pickerBusy = true
        val knownTitles = (listOf(title) + altTitles).filter { it.isNotBlank() }
        // 100s/1000s of files: resolver queries + permission grants are IPC — keep off main thread.
        scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                files.map { uri ->
                    if (persistTreeUri == null) {
                        try {
                            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } catch (_: Exception) {}
                    }
                    val name = displayName(context, uri) ?: uri.lastPathSegment ?: "video"
                    val sx = EpisodeFileParser.parseSeasonEpisode(name)
                    val ep = sx?.second ?: EpisodeFileParser.parseEpisode(name, knownTitles)
                    Triple(uri.toString(), name, sx to ep)
                }
            }.sortedWith(Comparator { a, b -> naturalFileOrder(a.second, b.second) })
            // Apply on main using latest drafts (user may have edited while parsing).
            val newDrafts = seasonsDraft.toMutableList()
            fun ensureIndex(num: Int): Int {
                var idx = newDrafts.indexOfFirst { it.number == num }
                if (idx < 0) {
                    newDrafts.add(SeasonDraft(num, "12", "0"))
                    idx = newDrafts.size - 1
                }
                return idx
            }
            for ((uriStr, name, pair) in parsed) {
                val (sx, epParsed) = pair
                if (sx != null) {
                    val (sNum, eNum) = sx
                    val idx = ensureIndex(sNum)
                    val d = newDrafts[idx]
                    newDrafts[idx] = d.copy(episodes = d.episodes + (eNum to EpisodeFile(eNum, uriStr, name)))
                } else {
                    val idx = newDrafts.getOrNull(targetSeasonIdx)?.let { targetSeasonIdx } ?: ensureIndex(1)
                    val d = newDrafts[idx]
                    // Files whose name carries no usable number fall back to a
                    // natural-sorted sequential slot so `CHFY--01`, `CHFY--02`…
                    // never collide with an already assigned episode.
                    var eNum = epParsed ?: (d.episodes.keys.maxOrNull()?.plus(1) ?: 1)
                    while (d.episodes.containsKey(eNum)) eNum++
                    newDrafts[idx] = d.copy(episodes = d.episodes + (eNum to EpisodeFile(eNum, uriStr, name)))
                }
            }
            seasonsDraft = newDrafts.sortedBy { it.number }.toMutableList()
            pickerBusy = false
        }
    }

    // single file picker (movie / per-episode manual replace target)
    var manualTarget by rememberSaveable { mutableStateOf<Pair<Int, Int>?>(null) } // (seasonIdx, epNum)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            val name = displayName(context, uri) ?: uri.lastPathSegment ?: "video"
            val mt = manualTarget
            if (mt != null && type == MediaType.Series) {
                val (sIdx, epNum) = mt
                if (sIdx in seasonsDraft.indices) {
                    val d = seasonsDraft[sIdx]
                    upsertDraft(sIdx, d.copy(episodes = d.episodes + (epNum to EpisodeFile(epNum, uri.toString(), name))))
                }
            } else {
                videoUri = uri.toString()
                videoPath = name
            }
            manualTarget = null
        }
    }

    var multiPickerTarget by rememberSaveable { mutableStateOf(0) }
    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) mergePicked(uris, multiPickerTarget)
    }

    var folderPickerTarget by rememberSaveable { mutableStateOf(0) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            // Persist the picker-returned tree URI BEFORE enumerating/saving descendants.
            // Descendants built with DocumentsContract.buildDocumentUriUsingTree() cannot
            // take their own persistable grants — persistence comes from the tree grant.
            // Without this, saved episode URIs stop opening after process death / reboot.
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            // Enumerate video files off the main thread (folders can hold 1000+ files).
            val target = folderPickerTarget
            pickerBusy = true
            scope.launch {
                val files = withContext(Dispatchers.IO) {
                    val out = mutableListOf<Uri>()
                    try {
                        val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(uri, android.provider.DocumentsContract.getTreeDocumentId(uri))
                        context.contentResolver.query(children, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
                            while (cursor.moveToNext()) {
                                val docId = if (!cursor.isNull(0)) cursor.getString(0) else null
                                val name = if (!cursor.isNull(1)) cursor.getString(1) else null
                                val mime = if (!cursor.isNull(2)) cursor.getString(2) else null
                                // Some providers serve .mkv as octet-stream.
                                val videoByName = name != null && listOf(
                                    ".mkv", ".mp4", ".m4v", ".avi", ".mov", ".webm", ".ts"
                                ).any { name.endsWith(it, ignoreCase = true) }
                                if (!docId.isNullOrBlank() &&
                                    (mime?.startsWith("video/") == true ||
                                        (mime == "application/octet-stream" && videoByName))
                                ) {
                                    out.add(android.provider.DocumentsContract.buildDocumentUriUsingTree(uri, docId))
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    out
                }
                // Pass the persisted tree URI so mergePicked skips per-child persist attempts.
                if (files.isNotEmpty()) {
                    mergePicked(files, target, persistTreeUri = uri)
                } else {
                    pickerBusy = false
                    Toast.makeText(
                        context,
                        folderNoVideosMsg,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val posterPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !posterBusy) {
            posterBusy = true
            scope.launch {
                try {
                    val id = initial?.id ?: title.trim().hashCode().toString().take(8).ifBlank { "new" }
                    val rel = withContext(Dispatchers.IO) {
                        PosterStore.copyPosterToInternal(context, uri, id)
                    }
                    if (rel != null) {
                        posterLocalPath = rel
                        posterIsStorage = true
                    } else {
                        Toast.makeText(context, context.getString(R.string.poster_copy_failed), Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    posterBusy = false
                }
            }
        }
    }

    fun doFetch() {
        val q = fetchQuery.trim()
        if (q.isBlank()) {
            fetchError = fetchQueryEmptyMsg
            return
        }
        fetchLoading = true
        fetchError = null
        hasSearched = true
        // Streaming search replaces the old list as sources land; the
        // previous query's rows must not stay tappable underneath.
        fetchResults = emptyList()
        fetchPendingSources = buildList {
            add("AniList")
            add("TVMaze")
            if (!tmdbKey.isNullOrBlank()) add("TMDB")
            if (!omdbKey.isNullOrBlank()) add("OMDb")
        }
        val generation = ++fetchGeneration
        fetchJob?.cancel()
        fetchJob = scope.launch {
            val res = try {
                metadataRepo.search(
                    q, tmdbKey, omdbKey,
                    posterLanguage = initial?.posterLanguage ?: keysRepo.loadPosterLanguage(),
                ) { partial, pending ->
                    // Fast sources show immediately; the pending names say
                    // who is still being waited on. Snapshot state is safe
                    // to publish from the completing source's dispatcher,
                    // and snapshots arrive in settling order (hunt7 B7).
                    if (generation == fetchGeneration) {
                        fetchResults = partial
                        fetchPendingSources = pending
                    }
                }
            } catch (e: CancellationException) {
                // Superseded (query edited, result applied, new search):
                // stay cancelled, publish nothing.
                throw e
            }
            withContext(Dispatchers.Main) {
                if (generation == fetchGeneration) {
                    fetchLoading = false
                    fetchPendingSources = emptyList()
                    res.onSuccess { fetchResults = it }
                        .onFailure {
                            fetchResults = emptyList()
                            fetchError = fetchFailedMsg
                        }
                }
            }
        }
    }

    // Applying a fetch result overwrites typed form data (issue #276), so
    // when anything the user already entered would change, ask first with a
    // summary. A pristine form applies immediately as before.
    var pendingFetch by remember { mutableStateOf<MetadataResult?>(null) }

    fun fetchWouldOverwrite(r: MetadataResult): Boolean =
        (title.isNotBlank() && title.trim() != r.title) ||
            type != r.type ||
            (description.isNotBlank() && r.description.isNotBlank() &&
                description.trim() != r.description.trim()) ||
            (tags.isNotEmpty() && r.tags.isNotEmpty() && tags != r.tags) ||
            (currentPoster().isNotBlank() && r.posterUrl.isNotBlank() && currentPoster() != r.posterUrl) ||
            (r.seasonEpisodeCounts.isNotEmpty() && seasonsDraft.any { d ->
                (d.currentEpStr.toIntOrNull() ?: 0) > 0 || d.episodes.isNotEmpty()
            })

    fun applyFetch(r: MetadataResult) {
        // A result can be applied while slower sources are still
        // pending; cancel them so their late partials cannot reopen
        // the list and they stop spending quota (hunt7 B8).
        fetchGeneration++
        fetchJob?.cancel()
        fetchJob = null
        fetchLoading = false
        fetchPendingSources = emptyList()
        title = r.title
        type = r.type
        if (r.posterUrl.isNotBlank()) {
            posterUrl = r.posterUrl
            posterIsStorage = false
        }
        if (r.description.isNotBlank()) description = r.description
        source = r.source
        sourceId = r.sourceId
        // Applying a fetched result is what confirms this linkage for
        // sourceTrusted purposes — including the quick-add auto-apply
        // of the exact source-id match, which lands here too.
        fetchConfirmedSource = r.source
        fetchConfirmedSourceId = r.sourceId
        if (r.altTitles.isNotEmpty()) {
            altTitles = (altTitles + r.altTitles)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
        }
        if (r.tags.isNotEmpty()) tags = r.tags
        // Schedule comes from the pure rule (`FetchScheduleRules`): an upcoming
        // result re-tags the title Coming Soon with the source's future date; an
        // already-airing result repairs a wrongly-tagged item back to Watching.
        val fs = FetchScheduleRules.resolve(status, r, System.currentTimeMillis())
        if (fs.status != null) {
            status = fs.status
            releaseDate = fs.releaseDate
            schedulePrecision = fs.precision
            releaseYear = fs.releaseYear ?: -1
            releaseMonth = fs.releaseMonth ?: -1
            // Source-provided schedule: not manual, refetch may move it.
            scheduleManual = false
            scheduleTouched = false
            reminderEnabled = fs.reminderEnabled ?: false
        }
        airing = r.airing
        airingStarted = r.airingStarted
        nextEpisode = r.nextEpisode
        nextEpisodeSeason = r.nextEpisodeSeason
        nextAirAt = r.nextAirAt ?: if (r.upcoming) r.releaseAt else null
        airingCheckedAt = System.currentTimeMillis()
        if (r.episodeDurationMin > 0) episodeDurationMin = r.episodeDurationMin
        // Season comes from the source result (AniList entry / TMDB season numbers),
        // falling back to parsing the fetched title. This keeps "…Season 4" from
        // saving as a Season 1 card — so Pick Folder targets Season 4.
        val detectedSeason = r.seasonNumbers.firstOrNull()?.takeIf { it > 0 }
            ?: parseSeasonNumberFromText(r.title)
        // Link confirmation (#388): an AniList fetch states which season
        // the entry is; any other source clears the AniList linkage.
        linkedSeason = if (r.source.equals("AniList", ignoreCase = true)) {
            detectedSeason ?: 1
        } else -1
        // Season-scoped result: the source named one explicit season (TMDB
        // filter / single AniList entry), so counts hold just that season.
        if (r.seasonEpisodeCounts.isNotEmpty()) {
            val scopedDrafts = r.seasonEpisodeCounts.mapIndexed { idx, total ->
                val num = r.seasonNumbers.getOrNull(idx)?.takeIf { it > 0 }
                    ?: detectedSeason
                    ?: seasonsDraft.getOrNull(idx)?.number
                    ?: (idx + 1)
                // Match by season number only — never borrow progress/episode
                // files from another season via index fallback.
                val existing = seasonsDraft.firstOrNull { it.number == num }
                SeasonDraft(num, total.toString(), existing?.currentEpStr ?: "0", existing?.episodes ?: emptyMap())
            }
            seasonsDraft = mergeFetchedSeasonDrafts(seasonsDraft, scopedDrafts)
        } else if (detectedSeason != null) {
            val existing = seasonsDraft.firstOrNull { it.number == detectedSeason }
                ?: if (seasonsDraft.size == 1) seasonsDraft.firstOrNull { it.episodes.isEmpty() } else null
            val single = existing?.copy(number = detectedSeason)
                ?: seasonsDraft.singleOrNull()
                    ?.takeIf { it.currentEpStr != "0" || it.episodes.isNotEmpty() }
                    ?.copy(number = detectedSeason)
                ?: SeasonDraft(detectedSeason, "12", "0", emptyMap())
            seasonsDraft = if (seasonsDraft.size > 1) {
                // Same preservation for the no-counts path on multi-season drafts.
                (seasonsDraft.filter { it.number != detectedSeason } + single)
                    .sortedBy { it.number }.toMutableList()
            } else {
                mutableListOf(single)
            }
        }
        if (r.streamCandidates.isNotEmpty()) {
            if (streamUrl.isBlank()) streamUrl = r.streamCandidates.first().url
        }
        fetchResults = emptyList()
        fetchError = null
        Toast.makeText(context, fetchAppliedMsg, Toast.LENGTH_SHORT).show()
    }

    // Quick add (issue #404): run the metadata fetch once on open so
    // the shared link lands as a filled form, and auto-apply the exact
    // source-id match when the search returns it — only while the form
    // is still exactly as prefilled. Edits made during the fetch (or a
    // rotation, which resets plain remember state) must never be
    // overwritten, so the applied flag is saveable and applicability is
    // re-checked against the pristine snapshot captured on open (#276).
    var quickAddAutoApplied by rememberSaveable { mutableStateOf(false) }
    val quickAddPristine = rememberSaveable {
        mutableStateOf(
            listOf(
                title, description, tags.joinToString(","), source, sourceId,
                posterUrl, streamUrl, rating.toString(), status.name, type.name,
            ).joinToString("\u0000")
        )
    }
    fun quickAddFormUntouched(): Boolean =
        listOf(
            title, description, tags.joinToString(","), source, sourceId,
            posterUrl, streamUrl, rating.toString(), status.name, type.name,
        ).joinToString("\u0000") == quickAddPristine.value
    LaunchedEffect(Unit) {
        if (initial == null && prefill != null && prefill.titleHint.isNotBlank()) {
            doFetch()
        }
    }
    LaunchedEffect(fetchResults) {
        val request = prefill ?: return@LaunchedEffect
        if (initial != null || quickAddAutoApplied) return@LaunchedEffect
        if (request.source.isBlank() || request.sourceId.isBlank()) return@LaunchedEffect
        val exact = fetchResults.firstOrNull {
            it.source.equals(request.source, ignoreCase = true) &&
                it.sourceId == request.sourceId
        } ?: return@LaunchedEffect
        quickAddAutoApplied = true
        if (!quickAddFormUntouched()) return@LaunchedEffect
        applyFetch(exact)
    }

    fun normalizedTitle(value: String) = value.trim().replace(Regex("\\s+"), " ").lowercase()

    fun targetSeason(): Int =
        if (type == MediaType.Series) (seasonsDraft.minOfOrNull { it.number } ?: 1) else 1

    // Same title + type + season is one library entry. When both entries carry a
    // metadata source id, different ids mean different titles (remakes, etc.).
    fun isDuplicateOf(other: MediaItem): Boolean {
        if (other.type != type) return false
        if (normalizedTitle(other.title) != normalizedTitle(title)) return false
        if (other.season != targetSeason()) return false
        return if (sourceId.isNotBlank() && other.sourceId.isNotBlank()) {
            other.sourceId == sourceId && other.source.equals(source, ignoreCase = true)
        } else true
    }

    // Discard protection: every exit path (back, X, Cancel, swipe, scrim)
    // asks for confirmation first whenever the form differs from how it was
    // opened, so a stray tap can no longer throw away a filled-in form.
    fun formSignature(): String = mediaFormSignature(
        listOf(
            title, description, type, status, posterUrl, posterLocalPath, posterIsStorage, altTitles, source, sourceId, linkedSeason,
            streamUrl, videoPath, videoUri, releaseDate, schedulePrecision,
            releaseYear, releaseMonth, scheduleManual, scheduleTouched,
            reminderEnabled, tags, pendingTag,
            rating, episodeDurationMin,
            airing, airingStarted, nextEpisode, nextEpisodeSeason, nextAirAt,
            seasonsDraft.map { listOf(it.number, it.totalEpStr, it.currentEpStr, it.episodes) }
        )
    )
    // Saveable (and keyed to the item being edited) so recreation restores the
    // signature captured when the form opened instead of re-deriving it from
    // the restored, possibly dirty fields.
    val initialSignature = rememberSaveable(initial?.id) { formSignature() }
    // Evaluated on demand only (dismiss attempt / swipe-to-hide). Computing
    // it during composition subscribed the whole form to every field and
    // re-encoded all episode files on every keystroke.
    fun isDirtyNow(): Boolean = formSignature() != initialSignature
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var pendingTypeChange by remember { mutableStateOf<MediaType?>(null) }
    var showDuplicateConfirm by remember { mutableStateOf(false) }
    fun requestDismiss() {
        if (formBusy) return
        if (isDirtyNow()) showDiscardConfirm = true else onDismiss()
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            target != SheetValue.Hidden || mediaSheetCanHide(formBusy, isDirtyNow())
        }
    )

        fun performSave(force: Boolean = false) {
            // Belt and braces behind the disabled Save buttons: a save
            // must never race a poster/file import still in flight.
            if (formBusy) return
            error = null
            val countError = if (type == MediaType.Series) {
                seasonsDraft.firstNotNullOfOrNull { d ->
                    seasonCountError(d.totalEpStr, d.currentEpStr)?.let { d.number to it }
                }
            } else null
            if (title.isBlank()) {
                error = titleRequiredMsg
            } else if (!force && existing.any { other ->
                    other.id != initial?.id && isDuplicateOf(other)
                }) {
                showDuplicateConfirm = true
            } else if (countError != null) {
                error = (if (countError.second == "total") seasonTotalInvalidTemplate
                    else seasonCurrentInvalidTemplate).format(countError.first)
            } else if (reminderEnabled &&
                !(schedulePrecision ==
                    com.seriee.app.data.SchedulePrecision.Exact &&
                    releaseDate != null) &&
                !(airing && airingStarted)
            ) {
                error = reminderNeedsDateMsg
            } else {
                val base = initial ?: MediaItem(
                    id = UUID.randomUUID().toString(),
                    title = "",
                    type = type,
                    status = status,
                    poster = ""
                )
                val builtSeasons: List<Season> = if (type == MediaType.Series) {
                    seasonsDraft.sortedBy { it.number }.map { d ->
                        val tot =
                            (d.totalEpStr.toIntOrNull() ?: 1).coerceAtLeast(1)
                        val cur =
                            (d.currentEpStr.toIntOrNull() ?: 0).coerceIn(0, tot)
                        Season(
                            number = d.number,
                            currentEp = cur,
                            totalEp = tot,
                            episodes = d.episodes.values.sortedBy { it.number })
                    }
                } else emptyList()
                val legacyTotal =
                    if (type == MediaType.Movie) 1 else builtSeasons.sumOf { it.totalEp }
                        .coerceAtLeast(1)
                val legacyCurrent =
                    if (type == MediaType.Movie) (initial?.currentEp
                        ?: 0) else builtSeasons.sumOf { it.currentEp }
                        .coerceAtLeast(0)
                val firstFileUri =
                    builtSeasons.flatMap { it.episodes }.firstOrNull()?.uri
                        ?: videoUri
                val firstFilePath = builtSeasons.flatMap { it.episodes }
                    .firstOrNull()?.displayName ?: videoPath
                onSave(
                    base.copy(
                        title = title.trim(),
                        type = type,
                        status = status,
                        poster = currentPoster().trim(),
                        description = description.trim(),
                        source = source,
                        sourceId = sourceId,
                        // Unconfirmed quick-add AniList linkage (empty
                        // title hint / no fetch / no exact match) saves
                        // untrusted until a fetch or list import
                        // confirms it; unchanged linkage keeps the
                        // edited item's stored trust flag.
                        sourceTrusted = ShareQuickAdd.isLinkageTrusted(
                            source = source,
                            sourceId = sourceId,
                            confirmedSource = fetchConfirmedSource,
                            confirmedSourceId = fetchConfirmedSourceId,
                            unchangedFromInitial = initial != null &&
                                initial.source.equals(source, ignoreCase = true) &&
                                initial.sourceId == sourceId,
                            initialTrusted = initial?.sourceTrusted ?: true,
                        ),
                        linkedSeason = linkedSeason.takeIf {
                            it >= 1 && source.equals("AniList", ignoreCase = true) &&
                                type == MediaType.Series &&
                                builtSeasons.any { season -> season.number == it }
                        },
                        season = builtSeasons.firstOrNull()?.number
                            ?: base.season,
                        currentEp = legacyCurrent,
                        totalEp = legacyTotal,
                        seasons = builtSeasons,
                        streamUrl = streamUrl.trim(),
                        videoPath = firstFilePath.trim(),
                        videoUri = firstFileUri,
                        // Keep the schedule when the reminder/status
                        // toggles off instead of silently discarding
                        // it (#283); month-year/TBA persist no date.
                        releaseDate = if (schedulePrecision ==
                            com.seriee.app.data.SchedulePrecision.Exact
                        ) {
                            releaseDate
                        } else {
                            null
                        },
                        // Coming Soon with no exact date picked is
                        // TBA, stored as such (not a dateless Exact).
                        schedulePrecision = if (status ==
                            WatchStatus.ComingSoon &&
                            schedulePrecision ==
                            com.seriee.app.data.SchedulePrecision.Exact &&
                            releaseDate == null
                        ) {
                            com.seriee.app.data.SchedulePrecision.Tba
                        } else {
                            schedulePrecision
                        },
                        releaseYear = releaseYear.takeIf { it > 0 },
                        releaseMonth = if (schedulePrecision ==
                            com.seriee.app.data.SchedulePrecision.MonthYear
                        ) {
                            releaseMonth.takeIf { it in 1..12 }
                        } else {
                            null
                        },
                        scheduleManual = scheduleTouched || scheduleManual,
                        reminderEnabled = reminderEnabled &&
                            ((schedulePrecision ==
                                com.seriee.app.data.SchedulePrecision.Exact &&
                                releaseDate != null) ||
                                (airing && airingStarted)),
                        airing = airing,
                        airingStarted = airingStarted,
                        nextEpisode = nextEpisode,
                        nextEpisodeSeason = nextEpisodeSeason,
                        nextAirAt = nextAirAt,
                        airingCheckedAt = airingCheckedAt,
                        episodeDurationMin = episodeDurationMin,
                        tags = mergePendingTag(tags, pendingTag),
                        rating = rating,
                        altTitles = altTitles
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinctBy { it.lowercase() },
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }


    ModalBottomSheet(
        onDismissRequest = { requestDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = if (p.isGlass) p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f) else p.surface,
        tonalElevation = if (p.isNeoBrutalist) 0.dp else BottomSheetDefaults.Elevation,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { SheetDragHandle() }
    ) {
        LiquidSheetHost {
            // No BackHandler here: ModalBottomSheet owns predictive back
            // for its window and routes dismissal through onDismissRequest
            // + confirmValueChange above. A second handler calling
            // requestDismiss() disposed the sheet mid-gesture while the
            // system progress animator was still delivering events to the
            // removed navigation input (crash 2026-12-18).
            if (showDiscardConfirm) {
                AlertDialog(
                    shape = themedMenuShape(p),
                    containerColor = p.popupContainerColor(),
                    tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                    onDismissRequest = { showDiscardConfirm = false },
                    title = { Text(stringResource(R.string.discard_changes_title)) },
                    text = { Text(stringResource(R.string.discard_changes_message)) },
                    confirmButton = {
                        TextButton(onClick = {
                            showDiscardConfirm = false
                            onDismiss()
                        }) { Text(stringResource(R.string.discard)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDiscardConfirm = false }) {
                            Text(stringResource(R.string.keep_editing))
                        }
                    }
                )
            }
            if (pendingTypeChange != null) {
                AlertDialog(
                    shape = themedMenuShape(p),
                    containerColor = p.popupContainerColor(),
                    tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                    onDismissRequest = { pendingTypeChange = null },
                    title = { Text(stringResource(R.string.type_change_confirm_title)) },
                    text = { Text(stringResource(R.string.type_change_confirm_message)) },
                    confirmButton = {
                        TextButton(onClick = {
                            pendingTypeChange?.let { type = it }
                            pendingTypeChange = null
                        }) { Text(stringResource(R.string.type_change_confirm_button)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingTypeChange = null }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                )
            }
            if (showDuplicateConfirm) {
                AlertDialog(
                    shape = themedMenuShape(p),
                    containerColor = p.popupContainerColor(),
                    tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                    onDismissRequest = { showDuplicateConfirm = false },
                    title = { Text(stringResource(R.string.duplicate_confirm_title)) },
                    text = { Text(stringResource(R.string.duplicate_confirm_message)) },
                    confirmButton = {
                        TextButton(onClick = {
                            showDuplicateConfirm = false
                            performSave(force = true)
                        }) { Text(stringResource(R.string.duplicate_save_anyway)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDuplicateConfirm = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                )
            }
            pendingFetch?.let { r ->
                AlertDialog(
                    shape = themedMenuShape(p),
                    containerColor = p.popupContainerColor(),
                    tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                    onDismissRequest = { pendingFetch = null },
                    title = { Text(stringResource(R.string.fetch_apply_confirm_title)) },
                    text = {
                        val changes = mutableListOf<String>()
                        if (title.isNotBlank() && title.trim() != r.title) {
                            changes += stringResource(R.string.fetch_change_title, title.trim(), r.title)
                        }
                        if (type != r.type) {
                            changes += stringResource(
                                R.string.fetch_change_type,
                                stringResource(type.labelRes), stringResource(r.type.labelRes)
                            )
                        }
                        if (description.isNotBlank() && r.description.isNotBlank() &&
                            description.trim() != r.description.trim()
                        ) {
                            changes += stringResource(R.string.fetch_change_description)
                        }
                        if (tags.isNotEmpty() && r.tags.isNotEmpty() && tags != r.tags) {
                            changes += stringResource(R.string.fetch_change_tags)
                        }
                        if (currentPoster().isNotBlank() && r.posterUrl.isNotBlank() && currentPoster() != r.posterUrl) {
                            changes += stringResource(R.string.fetch_change_poster)
                        }
                        if (r.seasonEpisodeCounts.isNotEmpty() && seasonsDraft.any { d ->
                                (d.currentEpStr.toIntOrNull() ?: 0) > 0 || d.episodes.isNotEmpty()
                            }
                        ) {
                            changes += stringResource(R.string.fetch_change_seasons)
                        }
                        Text(
                            stringResource(
                                R.string.fetch_apply_confirm_message,
                                changes.joinToString("\n") { "• $it" }
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            pendingFetch = null
                            applyFetch(r)
                        }) { Text(stringResource(R.string.fetch_apply_confirm_button)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingFetch = null }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    // Landscape punch-hole clearance (#386).
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (initial == null) stringResource(R.string.add_to_seriee) else stringResource(R.string.edit_media),
                        fontSize = 20.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { requestDismiss() },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.OffWhite,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 2.dp,
                            cornerRadius = 6.dp,
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = NeoBrutalistColors.Black)
                        }
                    } else {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = { requestDismiss() }),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = p.muted)
                        }
                    }
                }

                if (vm != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .themedSurface(RoundedCornerShape(16.dp), p.chip)
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                showOcrImport = true
                            }
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.ImageSearch,
                                contentDescription = null,
                                tint = p.primaryForeground,
                                modifier = Modifier.size(26.dp)
                            )
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(
                                    stringResource(R.string.screenshot_import_open),
                                    color = p.text,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    stringResource(R.string.screenshot_import_open_desc),
                                    color = p.muted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    if (showOcrImport) {
                        ScreenshotImportDialog(
                            vm = vm,
                            onDismiss = { showOcrImport = false }
                        )
                    }
                }

                MediaFormFetchSection(
                    fetchQuery = fetchQuery,
                    onFetchQueryChange = {
                        fetchQuery = it
                        // Results belong to the previous query; editing it
                        // must not leave stale rows applyable (issue #285),
                        // and an in-flight search for it is cancelled, not
                        // just superseded (hunt7 B8).
                        fetchGeneration++
                        fetchJob?.cancel()
                        fetchJob = null
                        fetchLoading = false
                        fetchPendingSources = emptyList()
                        if (fetchResults.isNotEmpty()) fetchResults = emptyList()
                        hasSearched = false
                    },
                    fetchLoading = fetchLoading,
                    fetchPendingSources = fetchPendingSources,
                    fetchError = fetchError,
                    hasSearched = hasSearched,
                    fetchResults = fetchResults,
                    onFetch = { doFetch() },
                    onApplyFetch = { r ->
                        if (!fetchWouldOverwrite(r)) applyFetch(r)
                        else pendingFetch = r
                    }
                )

                MediaFormTitleDescriptionSection(
                    title = title,
                    onTitleChange = {
                        title = it
                        error = null
                        val detected = parseSeasonNumberFromText(it)
                        if (detected != null && type == MediaType.Series && seasonsDraft.size == 1) {
                            val only = seasonsDraft.first()
                            if (only.episodes.isEmpty() && only.number != detected) {
                                seasonsDraft = listOf(only.copy(number = detected)).toMutableList()
                            }
                        }
                    },
                    description = description,
                    onDescriptionChange = { description = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DropdownField(
                        label = stringResource(R.string.type_label),
                        valueLabel = stringResource(type.labelRes),
                        options = MediaType.entries.map { it to stringResource(it.labelRes) },
                        onSelect = { selected ->
                            val losesSeasons = selected == MediaType.Movie &&
                                type == MediaType.Series &&
                                seasonsDraft.any {
                                    seasonsDraft.size > 1 ||
                                        (it.currentEpStr.toIntOrNull() ?: 0) > 0 ||
                                        it.episodes.isNotEmpty()
                                }
                            if (losesSeasons) pendingTypeChange = selected
                            else type = selected
                        },
                        selectedValue = type,
                        modifier = Modifier.weight(1f)
                    )
                    DropdownField(
                        label = stringResource(R.string.status_label),
                        valueLabel = stringResource(status.labelRes),
                        options = WatchStatus.entries.map { it to stringResource(it.labelRes) },
                        selectedValue = status,
                        onSelect = {
                            status = it
                            if (it == WatchStatus.ComingSoon) {
                                // No forced date: Coming Soon may be
                                // exact, month-year, or TBA — the
                                // precision selector below decides.
                                // The reminder arms only for an exact
                                // future date.
                                reminderEnabled = schedulePrecision ==
                                    com.seriee.app.data.SchedulePrecision.Exact &&
                                    (releaseDate ?: 0L) > System.currentTimeMillis()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                val ratingCardModifier = if (p.isNeoBrutalist) {
                    Modifier
                        .fillMaxWidth()
                        .neoBrutalist(
                            backgroundColor = p.card,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp
                        )
                        .padding(12.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(18.dp),
                            tint = p.card,
                            blurRadius = 12.dp,
                            refractionHeight = 8.dp,
                            refractionAmount = 14.dp,
                            chromaticAberration = false
                        )
                        .padding(12.dp)
                }
                Column(
                    modifier = ratingCardModifier,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FieldLabel(stringResource(R.string.rating_label))
                    StarRatingBar(rating = rating, onRatingChange = { rating = it }, starSize = 26.dp)
                }

                TagInputField(tags = tags, onTagsChanged = { tags = it }, input = pendingTag, onInputChanged = { pendingTag = it })

                val showReminderSection = status == WatchStatus.ComingSoon || status == WatchStatus.PlanToWatch ||
                    releaseDate != null || (airing && airingStarted)
                if (showReminderSection) {
                    val reminderCardModifier = if (p.isNeoBrutalist) {
                        Modifier
                            .fillMaxWidth()
                            .neoBrutalist(
                                backgroundColor = if (status == WatchStatus.ComingSoon && p.isLight) NeoBrutalistColors.Cream else p.card,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 2.5.dp,
                                shadowOffset = 4.dp,
                                cornerRadius = 8.dp
                            )
                            .padding(14.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (status == WatchStatus.ComingSoon) p.reminder.copy(
                                    alpha = 0.08f
                                ) else p.card
                            )
                            .border(
                                1.dp,
                                if (status == WatchStatus.ComingSoon) p.reminder.copy(alpha = 0.35f) else p.border,
                                RoundedCornerShape(16.dp)
                            )
                            .padding(14.dp)
                    }
                    Column(
                        modifier = reminderCardModifier,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (reminderEnabled) Icons.Filled.NotificationsActive else Icons.Filled.Alarm,
                                    contentDescription = null,
                                    tint = when {
                                        p.isNeoBrutalist -> p.text
                                        reminderEnabled -> p.reminderForeground
                                        else -> p.muted
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        stringResource(R.string.release_reminder_title),
                                        fontSize = 13.sp,
                                        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                                        color = p.text
                                    )
                                    Text(
                                        if (reminderEnabled) stringResource(R.string.reminder_on_desc) else stringResource(R.string.reminder_off_desc),
                                        fontSize = 11.sp, color = p.muted
                                    )
                                }
                            }
                            val reminderLabel = stringResource(R.string.release_reminder_title)
                            Switch(
                                modifier = Modifier.semantics {
                                    contentDescription = reminderLabel
                                },
                                checked = reminderEnabled,
                                onCheckedChange = {
                                    reminderEnabled = it
                                    val currentRelease = releaseDate
                                    if (it && !(airing && airingStarted) &&
                                        (schedulePrecision !=
                                            com.seriee.app.data.SchedulePrecision.Exact ||
                                            currentRelease == null ||
                                            currentRelease <= System.currentTimeMillis())
                                    ) {
                                        // A reminder needs an exact
                                        // instant: picking one switches
                                        // the precision to Exact.
                                        ReminderScheduler.showDateTimePicker(
                                            context, currentRelease
                                        ) { selected -> pickExactDate(selected) }
                                    }
                                },
                                colors = if (p.isNeoBrutalist) {
                                    SwitchDefaults.colors(
                                        checkedThumbColor = NeoBrutalistColors.Black,
                                        checkedTrackColor = NeoBrutalistColors.Mint,
                                        checkedBorderColor = p.border,
                                        uncheckedThumbColor = p.text,
                                        uncheckedTrackColor = p.chip,
                                        uncheckedBorderColor = p.border
                                    )
                                } else {
                                    SwitchDefaults.colors(checkedThumbColor = contrastOn(p.reminder), checkedTrackColor = p.reminder)
                                }
                            )
                        }
                        if (reminderEnabled || status == WatchStatus.ComingSoon ||
                            schedulePrecision !=
                            com.seriee.app.data.SchedulePrecision.Exact
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    stringResource(R.string.schedule_release_date),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                                    color = p.muted
                                )
                                // Precision selector: exact date,
                                // month-year, or TBA. Month-year/TBA
                                // store no day, so no calendar entry,
                                // countdown, or reminder is invented.
                                Row(
                                    modifier = Modifier.horizontalScroll(
                                        rememberScrollState()
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.seriee.app.data.SchedulePrecision.entries
                                        .forEach { precision ->
                                            PosterSourceChip(
                                                stringResource(precision.labelRes),
                                                selected = schedulePrecision == precision
                                            ) {
                                                schedulePrecision = precision
                                                scheduleTouched = true
                                                when (precision) {
                                                    com.seriee.app.data
                                                        .SchedulePrecision.MonthYear -> {
                                                        val nowDate =
                                                            java.time.LocalDate.now()
                                                        if (releaseYear <= 0) {
                                                            releaseYear = nowDate.year
                                                        }
                                                        if (releaseMonth !in 1..12) {
                                                            releaseMonth =
                                                                nowDate.monthValue
                                                        }
                                                        reminderEnabled = false
                                                    }
                                                    com.seriee.app.data
                                                        .SchedulePrecision.Tba ->
                                                        reminderEnabled = false
                                                    com.seriee.app.data
                                                        .SchedulePrecision.Exact -> Unit
                                                }
                                            }
                                        }
                                }
                                if (schedulePrecision ==
                                    com.seriee.app.data.SchedulePrecision.MonthYear
                                ) {
                                    val monthNames = remember {
                                        (1..12).map { month ->
                                            month to java.time.Month.of(month)
                                                .getDisplayName(
                                                    java.time.format.TextStyle.FULL,
                                                    java.util.Locale.getDefault()
                                                )
                                        }
                                    }
                                    val currentYear = java.time.LocalDate.now().year
                                    val yearOptions = remember(releaseYear) {
                                        ((currentYear - 1)..(currentYear + 6))
                                            .toMutableList()
                                            .apply {
                                                if (releaseYear > 0 &&
                                                    releaseYear !in this
                                                ) {
                                                    add(releaseYear)
                                                    sort()
                                                }
                                            }
                                    }
                                    Row(
                                        horizontalArrangement =
                                            Arrangement.spacedBy(12.dp)
                                    ) {
                                        DropdownField(
                                            label = stringResource(
                                                R.string.schedule_month_label
                                            ),
                                            valueLabel = monthNames
                                                .firstOrNull {
                                                    it.first == releaseMonth
                                                }?.second ?: "",
                                            options = monthNames,
                                            onSelect = {
                                                releaseMonth = it
                                                scheduleTouched = true
                                            },
                                            selectedValue = releaseMonth,
                                            modifier = Modifier.weight(1f)
                                        )
                                        DropdownField(
                                            label = stringResource(
                                                R.string.schedule_year_label
                                            ),
                                            valueLabel = releaseYear
                                                .takeIf { it > 0 }
                                                ?.toString() ?: "",
                                            options = yearOptions.map {
                                                it to it.toString()
                                            },
                                            onSelect = {
                                                releaseYear = it
                                                scheduleTouched = true
                                            },
                                            selectedValue = releaseYear,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Text(
                                        stringResource(
                                            R.string.schedule_month_year_hint
                                        ),
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                }
                                if (schedulePrecision ==
                                    com.seriee.app.data.SchedulePrecision.Tba
                                ) {
                                    Text(
                                        stringResource(R.string.schedule_tba_hint),
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                }
                                if (schedulePrecision ==
                                    com.seriee.app.data.SchedulePrecision.Exact
                                ) {
                                if (p.isNeoBrutalist) {
                                    NeoBrutalistBox(
                                        onClick = {
                                            ReminderScheduler.showDateTimePicker(
                                                context,
                                                releaseDate
                                            ) { selected -> pickExactDate(selected) }
                                        },
                                        role = Role.Button,
                                        backgroundColor = NeoBrutalistColors.Yellow,
                                        borderColor = p.border,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = 2.dp,
                                        shadowOffset = 3.dp,
                                        cornerRadius = 8.dp,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                stringResource(R.string.pick_release_date),
                                                fontSize = 13.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = NeoBrutalistColors.Black
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .themedSurface(RoundedCornerShape(12.dp), p.reminder.copy(alpha = 0.15f))
                                            .border(
                                                1.dp,
                                                p.reminder.copy(alpha = 0.4f),
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                ReminderScheduler.showDateTimePicker(
                                                    context,
                                                    releaseDate
                                                ) { selected ->
                                                    pickExactDate(selected)
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = p.reminderForeground, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.pick_release_date), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.reminderForeground)
                                    }
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(stringResource(R.string.preset), fontSize = 11.sp, color = p.muted)
                                    val now = System.currentTimeMillis()
                                    PresetChip(stringResource(R.string.preset_tomorrow)) { pickExactDate(now + 86400000L) }
                                    PresetChip(stringResource(R.string.preset_3_days)) { pickExactDate(now + 3 * 86400000L) }
                                    PresetChip(stringResource(R.string.preset_1_week)) { pickExactDate(now + 7 * 86400000L) }
                                    PresetChip(stringResource(R.string.preset_1_month)) { pickExactDate(now + 30 * 86400000L) }
                                }
                                if (releaseDate != null) {
                                    if (p.isNeoBrutalist) {
                                        NeoBrutalistBox(
                                            onClick = {
                                                ReminderScheduler.showDateTimePicker(
                                                    context,
                                                    releaseDate
                                                ) { selected -> pickExactDate(selected) }
                                            },
                                            role = Role.Button,
                                            backgroundColor = p.chip,
                                            borderColor = p.border,
                                            shadowColor = NeoBrutalistColors.Black,
                                            borderWidth = 2.dp,
                                            shadowOffset = 3.dp,
                                            cornerRadius = 8.dp,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Filled.EditCalendar, contentDescription = stringResource(R.string.change_date), tint = p.text, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        ReminderScheduler.formatReleaseDate(context, releaseDate),
                                                        fontSize = 12.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        color = p.text
                                                    )
                                                    Text(stringResource(R.string.tap_to_change_release), fontSize = 10.sp, color = p.muted)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(NeoBrutalistColors.Yellow)
                                                        .border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        ReminderScheduler.timeUntilRelease(context, releaseDate),
                                                        fontSize = 10.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = NeoBrutalistColors.Black
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .themedSurface(RoundedCornerShape(10.dp), p.chip)
                                                .clickable {
                                                    ReminderScheduler.showDateTimePicker(
                                                        context,
                                                        releaseDate
                                                    ) { selected -> pickExactDate(selected) }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.EditCalendar, contentDescription = stringResource(R.string.change_date), tint = p.reminderForeground, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(ReminderScheduler.formatReleaseDate(context, releaseDate), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                                Text(stringResource(R.string.tap_to_change_release), fontSize = 10.sp, color = p.muted)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .themedSurface(RoundedCornerShape(6.dp), p.reminder.copy(alpha = 0.2f))
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                            ) {
                                                Text(ReminderScheduler.timeUntilRelease(context, releaseDate), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.reminderForeground)
                                            }
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                }

                // Poster: toggle storage/url
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldLabel(stringResource(if (posterIsStorage) R.string.poster_storage_optional else R.string.poster_url_optional))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosterSourceChip(stringResource(R.string.poster_source_url), selected = !posterIsStorage, enabled = !posterBusy) { posterIsStorage = false }
                        PosterSourceChip(stringResource(R.string.poster_source_storage), selected = posterIsStorage, enabled = !posterBusy) { posterIsStorage = true }
                    }
                    if (!posterIsStorage) {
                        SField(posterUrl, { posterUrl = it }, placeholder = "https://...", label = stringResource(R.string.poster_url_optional), keyboardType = KeyboardType.Uri)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (posterBusy && posterLocalPath.isBlank()) {
                                // Skeleton thumb at the poster's size so
                                // the row does not jump when it lands.
                                Box(
                                    Modifier
                                        .size(width = 56.dp, height = 72.dp)
                                        .loadingSurface(p, themedLoadingShape(p, 12.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                            } else if (posterLocalPath.isNotBlank()) {
                                Poster(posterLocalPath, Modifier.size(width = 56.dp, height = 72.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            if (p.isNeoBrutalist) {
                                NeoBrutalistBox(
                                    onClick = { posterPicker.launch(arrayOf("image/*")) },
                                    enabled = !posterBusy,
                                    role = Role.Button,
                                    backgroundColor = NeoBrutalistColors.SkyBlue,
                                    borderColor = p.border,
                                    shadowColor = NeoBrutalistColors.Black,
                                    borderWidth = 2.dp,
                                    shadowOffset = 3.dp,
                                    cornerRadius = 8.dp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        stringResource(
                                            if (posterBusy) {
                                                R.string.loading_poster_importing
                                            } else {
                                                R.string.pick_image
                                            }
                                        ),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NeoBrutalistColors.Black
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .themedSurface(themedLoadingShape(p, 12.dp), p.chip)
                                        .border(
                                            1.dp, p.border, themedLoadingShape(p, 12.dp)
                                        )
                                        .clickable(enabled = !posterBusy) {
                                            posterPicker.launch(arrayOf("image/*"))
                                        }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (posterBusy) {
                                            SerieeCircularProgress(
                                                modifier = Modifier.size(14.dp),
                                                color = p.accentForeground,
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            stringResource(
                                                if (posterBusy) {
                                                    R.string.loading_poster_importing
                                                } else {
                                                    R.string.pick_image
                                                }
                                            ),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (posterBusy) p.muted else p.text
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (type == MediaType.Series) {
                    MediaFormSeasonsSection(
                        seasonsDraftState = seasonsDraftState,
                        upsertDraft = { idx, updated -> upsertDraft(idx, updated) },
                        episodePageBySeason = episodePageBySeason,
                        showMissingOnlyBySeason = showMissingOnlyBySeason,
                        gotoEpBySeason = gotoEpBySeason,
                        episodeListOpenBySeason = episodeListOpenBySeason,
                        onPickFolder = { sIdx ->
                            folderPickerTarget = sIdx
                            folderPicker.launch(null)
                        },
                        onPickFiles = { sIdx ->
                            multiPickerTarget = sIdx
                            multiPicker.launch(arrayOf("video/*"))
                        },
                        onPickEpisodeFile = { sIdx, ep ->
                            manualTarget = sIdx to ep
                            picker.launch(arrayOf("video/*"))
                        },
                        onClearEpisodeFile = { sIdx, ep ->
                            val d = seasonsDraft.getOrNull(sIdx)
                            if (d != null) upsertDraft(sIdx, d.copy(episodes = d.episodes - ep))
                        }
                    )
                }

                Column {
                    FieldLabel(stringResource(R.string.streaming_link_optional))
                    SField(streamUrl, { streamUrl = it }, placeholder = "https://www.netflix.com/title/...", label = stringResource(R.string.streaming_link_optional), keyboardType = KeyboardType.Uri)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.preset), fontSize = 11.sp, color = p.muted)
                        PresetChip("Netflix") { streamUrl = "https://www.netflix.com" }
                        PresetChip("Bilibili") { streamUrl = "https://www.bilibili.tv" }
                        PresetChip("YouTube") { streamUrl = "https://www.youtube.com" }
                    }
                }

                if (type == MediaType.Movie) {
                    Column {
                        FieldLabel(stringResource(R.string.offline_file_optional))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SField(videoPath, { videoPath = it }, placeholder = stringResource(R.string.video_name_placeholder), label = stringResource(R.string.offline_file_optional), modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            if (p.isNeoBrutalist) {
                                NeoBrutalistBox(
                                    onClick = {
                                        manualTarget = null; picker.launch(arrayOf("video/*"))
                                    },
                                    role = Role.Button,
                                    backgroundColor = NeoBrutalistColors.SkyBlue,
                                    borderColor = p.border,
                                    shadowColor = NeoBrutalistColors.Black,
                                    borderWidth = 2.dp,
                                    shadowOffset = 3.dp,
                                    cornerRadius = 8.dp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.FolderOpen, null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            stringResource(R.string.pick_file),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = NeoBrutalistColors.Black
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .themedSurface(RoundedCornerShape(12.dp), p.chip)
                                        .clickable {
                                            manualTarget = null; picker.launch(arrayOf("video/*"))
                                        }
                                        .padding(horizontal = 12.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.FolderOpen, null, tint = p.primaryForeground, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.pick_file), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                }
                            }
                        }
                        if (videoUri.isNotBlank() || videoPath.isNotBlank()) {
                            TextButton(onClick = {
                                videoUri = ""
                                videoPath = ""
                            }) {
                                Text(
                                    stringResource(R.string.clear_file),
                                    color = p.dangerForeground,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                error?.let { Text(it, color = p.dangerForeground, fontSize = 12.sp, fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal) }

                if (formBusy) {
                    LoadingStatusRow(
                        label = stringResource(
                            if (posterBusy) {
                                R.string.loading_poster_importing
                            } else {
                                R.string.picker_merging
                            }
                        )
                    )
                }

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { requestDismiss() },
                            enabled = !formBusy,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.OffWhite,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Text(
                                stringResource(R.string.cancel),
                                color = NeoBrutalistColors.Black,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        NeoBrutalistBox(
                            onClick = { performSave() },
                            enabled = !formBusy,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.Yellow,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                        ) {
                            Text(
                                stringResource(R.string.save),
                                color = NeoBrutalistColors.Black,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .liquidGlass(
                                    shape = CircleShape,
                                    tint = p.chip,
                                    blurRadius = 12.dp,
                                    refractionHeight = 8.dp,
                                    refractionAmount = 14.dp,
                                    chromaticAberration = false
                                )
                                .clickable(enabled = !formBusy, onClick = { requestDismiss() })
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        ) { Text(stringResource(R.string.cancel), color = p.text.copy(alpha = 0.8f), fontSize = 14.sp) }

                        Box(
                            Modifier
                                .liquidGlass(
                                    shape = CircleShape,
                                    tint = p.primary.copy(alpha = if (p.isGlass) 0.82f else 1f),
                                    blurRadius = 12.dp,
                                    refractionHeight = 8.dp,
                                    refractionAmount = 16.dp,
                                    chromaticAberration = false
                                )
                                .clickable(enabled = !formBusy, onClick = { performSave() })
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                        ) { Text(stringResource(R.string.save), color = p.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaFormFetchSection(
    fetchQuery: String,
    onFetchQueryChange: (String) -> Unit,
    fetchLoading: Boolean,
    fetchPendingSources: List<String> = emptyList(),
    fetchError: String?,
    hasSearched: Boolean,
    fetchResults: List<MetadataResult>,
    onFetch: () -> Unit,
    onApplyFetch: (MetadataResult) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Fetch metadata
    val fetchCardModifier = if (p.isNeoBrutalist) {
        Modifier
            .fillMaxWidth()
            .neoBrutalist(
                backgroundColor = p.card,
                borderColor = p.border,
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 2.5.dp,
                shadowOffset = 4.dp,
                cornerRadius = 8.dp
            )
            .padding(14.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(20.dp),
                tint = p.card,
                blurRadius = 12.dp,
                refractionHeight = 8.dp,
                refractionAmount = 14.dp,
                chromaticAberration = false
            )
            .padding(14.dp)
    }
    Column(
        modifier = fetchCardModifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FieldLabel(stringResource(R.string.fetch_metadata_title))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SField(fetchQuery, { onFetchQueryChange(it) }, placeholder = stringResource(R.string.fetch_search_hint), label = stringResource(R.string.fetch_metadata_title), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (p.isNeoBrutalist) {
                NeoBrutalistBox(
                    onClick = { onFetch() },
                    enabled = !fetchLoading,
                    role = Role.Button,
                    backgroundColor = NeoBrutalistColors.Yellow,
                    borderColor = p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.5.dp,
                    shadowOffset = 3.dp,
                    cornerRadius = 8.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (fetchLoading) {
                        SerieeCircularProgress(color = NeoBrutalistColors.Black, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.fetch_search_button), tint = NeoBrutalistColors.Black, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .themedSurface(RoundedCornerShape(12.dp), p.primary)
                        .clickable(enabled = !fetchLoading) { onFetch() }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (fetchLoading) SerieeCircularProgress(color = p.onPrimary, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.fetch_search_button), tint = p.onPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (fetchLoading) {
            Text(
                if (fetchPendingSources.isNotEmpty()) {
                    stringResource(
                        R.string.fetch_searching_sources,
                        fetchPendingSources.joinToString(", ")
                    )
                } else {
                    stringResource(R.string.fetch_loading)
                },
                fontSize = 11.sp,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                color = p.muted,
                // Announce pending-source changes to TalkBack without
                // moving focus away from results already on screen.
                modifier = Modifier.semantics {
                    liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                }
            )
            // Theme-form loading bar (Neo thick border, Cyber neon
            // cells, Metro accent square, Glass rounded) — frozen
            // under Reduce Motion like every variant it dispatches to.
            SerieeThemedLinearProgress(modifier = Modifier.fillMaxWidth())
        }
        fetchError?.let {
            Text(it, color = p.dangerForeground, fontSize = 12.sp, fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal)
        }
        if (hasSearched && !fetchLoading && fetchError == null && fetchResults.isEmpty()) {
            Text(stringResource(R.string.fetch_no_results), fontSize = 12.sp, color = p.muted)
        }
        fetchResults.forEach { r ->
            val resultSeason = r.seasonNumbers.firstOrNull()?.takeIf { it > 0 }
                ?: parseSeasonNumberFromText(r.title)
            val seasonLabel = if (r.type == MediaType.Series && resultSeason != null && resultSeason > 1)
                " · " + stringResource(R.string.season_format, resultSeason) else ""
            val now = System.currentTimeMillis()
            val airLabel = metAiringSuffix(r, now)?.let { " · " + formatAiringSuffix(context, it) } ?: ""

            if (p.isNeoBrutalist) {
                NeoBrutalistBox(
                    onClick = { onApplyFetch(r) },
                    role = Role.Button,
                    backgroundColor = p.chip,
                    borderColor = p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                    cornerRadius = 8.dp,
                    contentPadding = PaddingValues(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Poster(r.posterUrl, Modifier.size(width = 44.dp, height = 58.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text, maxLines = 1)
                            Text(
                                ("${r.source} ${r.year}".trim() + seasonLabel + airLabel),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = p.muted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NeoBrutalistColors.SkyBlue)
                                .border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                r.source,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .themedSurface(RoundedCornerShape(12.dp), p.chip)
                        .clickable { onApplyFetch(r) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Poster(r.posterUrl, Modifier.size(width = 44.dp, height = 58.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1)
                        Text(("${r.source} ${r.year}".trim() + seasonLabel + airLabel), fontSize = 11.sp, color = p.muted)
                    }
                    Box(
                        modifier = Modifier
                            .themedSurface(RoundedCornerShape(6.dp), p.primary.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text(r.source, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.primaryForeground) }
                }
            }
        }
        // stream candidates from last fetch are applied directly; user can edit streamUrl below
    }
}

@Composable
private fun MediaFormTitleDescriptionSection(
    title: String,
    onTitleChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit
) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            FieldLabel(stringResource(R.string.title_label))
            SField(title, onTitleChange, placeholder = stringResource(R.string.title_placeholder), label = stringResource(R.string.title_label))
        }

        // Description
        Column {
            FieldLabel(stringResource(R.string.description_label))
            if (p.isNeoBrutalist) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neoBrutalist(
                            backgroundColor = p.surface,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp
                        )
                ) {
                    val descriptionLabel = stringResource(R.string.description_label)
                    TextField(
                        value = description,
                        onValueChange = onDescriptionChange,
                        modifier = Modifier.fillMaxWidth()
                            .semantics { contentDescription = descriptionLabel },
                        minLines = 2,
                        placeholder = { Text("", fontSize = 14.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            cursorColor = p.text,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                }
            } else {
                val descriptionLabel = stringResource(R.string.description_label)
                OutlinedTextField(
                    value = description,
                    onValueChange = onDescriptionChange,
                    modifier = Modifier.fillMaxWidth()
                        .semantics { contentDescription = descriptionLabel },
                    minLines = 2,
                    placeholder = { Text("", fontSize = 14.sp) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = p.text,
                        unfocusedTextColor = p.text,
                        focusedContainerColor = p.bg,
                        unfocusedContainerColor = p.bg,
                        cursorColor = p.primaryForeground,
                        focusedBorderColor = p.primaryForeground,
                        unfocusedBorderColor = p.border
                    )
                )
            }
        }
    }
}

@Composable
private fun MediaFormSeasonsSection(
    seasonsDraftState: MutableState<MutableList<SeasonDraft>>,
    upsertDraft: (Int, SeasonDraft) -> Unit,
    episodePageBySeason: SnapshotStateMap<Int, Int>,
    showMissingOnlyBySeason: SnapshotStateMap<Int, Boolean>,
    gotoEpBySeason: SnapshotStateMap<Int, String>,
    episodeListOpenBySeason: SnapshotStateMap<Int, Boolean>,
    onPickFolder: (Int) -> Unit,
    onPickFiles: (Int) -> Unit,
    onPickEpisodeFile: (Int, Int) -> Unit,
    onClearEpisodeFile: (Int, Int) -> Unit
) {
    val p = LocalPalette.current
    var seasonsDraft by seasonsDraftState
    var pendingRemoveSeason by remember { mutableStateOf<Int?>(null) }
    pendingRemoveSeason?.let { num ->
        AlertDialog(
            shape = themedMenuShape(p),
            containerColor = p.popupContainerColor(),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { pendingRemoveSeason = null },
            title = { Text(stringResource(R.string.remove_season_confirm_title, num)) },
            text = { Text(stringResource(R.string.remove_season_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    seasonsDraft = seasonsDraft.filter { it.number != num }.toMutableList()
                    pendingRemoveSeason = null
                }) { Text(stringResource(R.string.remove_season, num)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveSeason = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
    // Multi-season editor
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.seasons),
                fontSize = 12.sp,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                color = p.muted,
                modifier = Modifier.weight(1f)
            )
            if (p.isNeoBrutalist) {
                NeoBrutalistBox(
                    onClick = {
                        val nextNum = nextSeasonNumber(seasonsDraft.map { it.number })
                        seasonsDraft = (seasonsDraft + SeasonDraft(
                            nextNum,
                            "12",
                            "0"
                        )).sortedBy { it.number }.toMutableList()
                    },
                    role = Role.Button,
                    backgroundColor = NeoBrutalistColors.Mint,
                    borderColor = p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                    cornerRadius = 6.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        stringResource(R.string.add_season),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoBrutalistColors.Black
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .themedSurface(RoundedCornerShape(8.dp), p.chip)
                        .clickable {
                            val nextNum = nextSeasonNumber(seasonsDraft.map { it.number })
                            seasonsDraft = (seasonsDraft + SeasonDraft(
                                nextNum,
                                "12",
                                "0"
                            )).sortedBy { it.number }.toMutableList()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) { Text(stringResource(R.string.add_season), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.text) }
            }
        }

        seasonsDraft.forEachIndexed { sIdx, draft ->
            val seasonCardModifier = if (p.isNeoBrutalist) {
                Modifier
                    .fillMaxWidth()
                    .neoBrutalist(
                        backgroundColor = p.card,
                        borderColor = p.border,
                        shadowColor = NeoBrutalistColors.Black,
                        borderWidth = 2.5.dp,
                        shadowOffset = 4.dp,
                        cornerRadius = 8.dp
                    )
                    .padding(12.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(18.dp),
                        tint = p.card,
                        blurRadius = 12.dp,
                        refractionHeight = 8.dp,
                        refractionAmount = 14.dp,
                        chromaticAberration = false
                    )
                    .padding(12.dp)
            }
            Column(
                modifier = seasonCardModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.season_number_label, draft.number),
                        fontSize = 13.sp,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    if (seasonsDraft.size > 1) {
                        if (p.isNeoBrutalist) {
                            NeoBrutalistBox(
                                onClick = { pendingRemoveSeason = draft.number },
                                role = Role.Button,
                                backgroundColor = NeoBrutalistColors.CoralRed,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 1.5.dp,
                                shadowOffset = 2.dp,
                                cornerRadius = 6.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.remove_season, draft.number),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .themedSurface(RoundedCornerShape(6.dp), p.danger.copy(alpha = 0.15f))
                                    .clickable { pendingRemoveSeason = draft.number }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text(stringResource(R.string.remove_season, draft.number), fontSize = 10.sp, color = p.dangerForeground) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        FieldLabel(stringResource(R.string.current_episode))
                        SField(draft.currentEpStr, { v ->
                            upsertDraft(sIdx, draft.copy(currentEpStr = v.filter(Char::isDigit).take(6)))
                        }, label = stringResource(R.string.current_episode), keyboardType = KeyboardType.Number)
                    }
                    Column(Modifier.weight(1f)) {
                        FieldLabel(stringResource(R.string.total_episodes))
                        SField(draft.totalEpStr, { v ->
                            upsertDraft(sIdx, draft.copy(totalEpStr = v.filter(Char::isDigit).take(6)))
                        }, label = stringResource(R.string.total_episodes), keyboardType = KeyboardType.Number)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = {
                                onPickFolder(sIdx)
                            },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.SkyBlue,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                stringResource(R.string.pick_folder),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                        NeoBrutalistBox(
                            onClick = {
                                onPickFiles(sIdx)
                            },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.Mint,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                stringResource(R.string.pick_files),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .themedSurface(RoundedCornerShape(10.dp), p.chip)
                                .clickable {
                                    onPickFolder(sIdx)
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(stringResource(R.string.pick_folder), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.text) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .themedSurface(RoundedCornerShape(10.dp), p.chip)
                                .clickable {
                                    onPickFiles(sIdx)
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(stringResource(R.string.pick_files), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.text) }
                    }
                }
                // Episode list — paged for long shows (e.g. 1000+ eps), direct for small ones.
                val total = (draft.totalEpStr.toIntOrNull() ?: 1).coerceAtLeast(1)
                val pickedCount = remember(draft.episodes, total) {
                    draft.episodes.count { it.key in 1..total }
                }
                val missingCount = total - pickedCount
                val showMissingOnly = showMissingOnlyBySeason[draft.number] == true
                val visibleTotal = if (showMissingOnly) missingCount else total
                val isPaged = visibleTotal > EPISODES_UNPAGED_LIMIT

                // Summary + missing-only filter (lets user fix gaps without scrolling 1000 rows)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.episode_picked_summary, pickedCount, total),
                        fontSize = 11.sp,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    if (showMissingOnlyChip(draft.episodes.isNotEmpty(), missingCount, total, showMissingOnly)) {
                        val chipSelected = showMissingOnly
                        if (p.isNeoBrutalist) {
                            NeoBrutalistBox(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = {
                                    showMissingOnlyBySeason[draft.number] =
                                        !chipSelected
                                    episodePageBySeason[draft.number] = 0
                                    episodeListOpenBySeason[draft.number] = true
                                },
                                role = Role.Checkbox,
                                selected = chipSelected,
                                backgroundColor = if (chipSelected) NeoBrutalistColors.Yellow else p.chip,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 1.5.dp,
                                shadowOffset = 2.dp,
                                cornerRadius = 6.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.episode_missing_only),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (chipSelected) NeoBrutalistColors.Black else p.text
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .themedSurface(RoundedCornerShape(100.dp), if (chipSelected) p.primary else p.chip)
                                    .border(
                                        1.dp,
                                        if (chipSelected) p.primary else p.border,
                                        RoundedCornerShape(100.dp)
                                    )
                                    .heightIn(min = 48.dp)
                                    .toggleable(value = chipSelected, role = Role.Checkbox) {
                                        showMissingOnlyBySeason[draft.number] =
                                            !chipSelected
                                        episodePageBySeason[draft.number] = 0
                                        episodeListOpenBySeason[draft.number] = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.episode_missing_only),
                                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (chipSelected) p.onPrimary else p.muted
                                )
                            }
                        }
                    }
                }
                if (missingCount > 0 && draft.episodes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.episode_not_matched),
                        fontSize = 10.sp, color = p.muted
                    )
                }

                val listOpen = episodeListOpenBySeason[draft.number] == true
                EpisodeListToggle(
                    open = listOpen,
                    label = if (listOpen) stringResource(R.string.episode_list_hide)
                    else stringResource(R.string.episode_list_show, visibleTotal),
                    onClick = { episodeListOpenBySeason[draft.number] = !listOpen }
                )

                val missingEps = if (showMissingOnly) {
                    remember(draft.episodes, total) {
                        (1..total).filter { it !in draft.episodes }
                    }
                } else emptyList()

                val pageCount = if (visibleTotal <= 0) 1 else (visibleTotal + EPISODES_PAGE_SIZE - 1) / EPISODES_PAGE_SIZE
                val rawPage = episodePageBySeason[draft.number] ?: 0
                val safePage = rawPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))

                val pageEps: List<Int> = if (isPaged) {
                    if (showMissingOnly) {
                        val from = (safePage * EPISODES_PAGE_SIZE).coerceIn(0, missingEps.size)
                        val to = (from + EPISODES_PAGE_SIZE).coerceAtMost(missingEps.size)
                        if (from >= to) emptyList() else missingEps.subList(from, to)
                    } else {
                        val from = safePage * EPISODES_PAGE_SIZE + 1
                        val to = (from + EPISODES_PAGE_SIZE - 1).coerceAtMost(total)
                        (from..to).toList()
                    }
                } else {
                    if (showMissingOnly) missingEps else (1..total).toList()
                }

                if (listOpen) {
                    if (isPaged) {
                        val gotoText = gotoEpBySeason[draft.number] ?: ""
                        val gotoContext = LocalContext.current
                        // Resolved via stringResource (configuration-aware,
                        // lint-clean) for the currently typed target.
                        val gotoFilledMessage = stringResource(
                            R.string.episode_go_to_filled,
                            gotoText.toIntOrNull()?.coerceIn(1, total) ?: 0
                        )
                        val goToPage: () -> Unit = {
                            val target = gotoText.toIntOrNull()
                            if (target != null) {
                                val destPage = episodeGoToPage(
                                    target, total, showMissingOnly,
                                    missingEps, EPISODES_PAGE_SIZE
                                )
                                if (destPage != null) {
                                    episodePageBySeason[draft.number] = destPage
                                    gotoEpBySeason[draft.number] = ""
                                } else {
                                    // Missing-only + filled episode: keep the
                                    // typed number and explain, instead of
                                    // clearing it with no navigation (#367).
                                    Toast.makeText(
                                        gotoContext,
                                        gotoFilledMessage,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                        // Pager controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EpisodePagerButton(
                                label = stringResource(R.string.episode_prev),
                                enabled = safePage > 0
                            ) { episodePageBySeason[draft.number] = (safePage - 1).coerceAtLeast(0) }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (pageEps.isEmpty()) stringResource(R.string.episode_page_empty, visibleTotal)
                                    else stringResource(
                                        R.string.episode_page_range,
                                        pageEps.first(), pageEps.last(), visibleTotal
                                    ),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text
                                )
                                Text(
                                    stringResource(R.string.episode_page_label, safePage + 1, pageCount),
                                    fontSize = 9.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    color = p.muted
                                )
                            }
                            EpisodePagerButton(
                                label = stringResource(R.string.episode_next),
                                enabled = safePage < pageCount - 1
                            ) { episodePageBySeason[draft.number] = (safePage + 1).coerceAtMost((pageCount - 1).coerceAtLeast(0)) }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SField(
                                value = gotoText,
                                onChange = { gotoEpBySeason[draft.number] = it.filter(Char::isDigit).take(6) },
                                placeholder = stringResource(R.string.episode_go_to_hint),
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f)
                            )
                            if (p.isNeoBrutalist) {
                                NeoBrutalistBox(
                                    onClick = goToPage,
                                    enabled = gotoText.isNotBlank(),
                                    role = Role.Button,
                                    backgroundColor = if (gotoText.isNotBlank()) NeoBrutalistColors.Yellow else p.chip,
                                    borderColor = p.border,
                                    shadowColor = NeoBrutalistColors.Black,
                                    borderWidth = 2.dp,
                                    shadowOffset = 3.dp,
                                    cornerRadius = 8.dp,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        stringResource(R.string.episode_go),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NeoBrutalistColors.Black
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .themedSurface(RoundedCornerShape(10.dp), p.primary)
                                        .clickable(
                                            enabled = gotoText.isNotBlank(),
                                            onClick = goToPage
                                        )
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(stringResource(R.string.episode_go), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.onPrimary)
                                }
                            }
                        }
                    }

                    if (pageEps.isEmpty() && showMissingOnly) {
                        Text(stringResource(R.string.episode_all_picked), fontSize = 11.sp, color = p.successForeground)
                    } else {
                        // Only the visible page is composed — 50 rows max even for 1000+ ep shows.
                        pageEps.forEach { ep ->
                            EpisodeAssignRow(
                                ep = ep,
                                file = draft.episodes[ep],
                                onPick = {
                                    onPickEpisodeFile(sIdx, ep)
                                },
                                onClear = {
                                    onClearEpisodeFile(sIdx, ep)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            onClick = onClick,
            role = Role.Button,
            backgroundColor = p.chip,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 1.5.dp,
            shadowOffset = 2.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                label,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = p.text
            )
        }
    } else {
        Box(
            Modifier
                .themedSurface(RoundedCornerShape(6.dp), p.chip)
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) { Text(label, fontSize = 11.sp, color = p.text) }
    }
}

@Composable
private fun EpisodeListToggle(open: Boolean, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val icon = if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            role = Role.Button,
            backgroundColor = if (open) NeoBrutalistColors.Yellow else NeoBrutalistColors.OffWhite,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeoBrutalistColors.Black,
                    modifier = Modifier.weight(1f)
                )
                Icon(icon, contentDescription = null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(20.dp))
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .themedSurface(RoundedCornerShape(10.dp), p.chip)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.text,
                modifier = Modifier.weight(1f)
            )
            Icon(icon, contentDescription = null, tint = p.muted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EpisodePagerButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            onClick = onClick,
            enabled = enabled,
            role = Role.Button,
            backgroundColor = if (enabled) NeoBrutalistColors.OffWhite else p.chip,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = if (enabled) 2.dp else 0.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (enabled) NeoBrutalistColors.Black else p.muted
            )
        }
    } else {
        Box(
            modifier = Modifier
                .themedSurface(RoundedCornerShape(8.dp), if (enabled) p.chip else p.chip.copy(alpha = 0.5f))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) p.text else p.muted
            )
        }
    }
}

@Composable
private fun EpisodeAssignRow(ep: Int, file: EpisodeFile?, onPick: () -> Unit, onClear: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 8.dp))
            .background(p.chip)
            .then(
                if (p.isNeoBrutalist) {
                    Modifier.border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "E$ep",
            fontSize = 11.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.ExtraBold,
            color = p.text,
            modifier = Modifier.width(48.dp)
        )
        Text(
            file?.displayName ?: stringResource(R.string.episode_missing),
            fontSize = 11.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            color = if (file != null) p.successForeground else p.muted,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (file != null) {
            Text(
                stringResource(R.string.episode_picked_ok),
                fontSize = 9.sp,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.successForeground,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        if (file != null) {
            val clearDesc = stringResource(R.string.clear_episode_file, ep)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onClear)
                    .semantics { contentDescription = clearDesc }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    tint = p.dangerForeground,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        val assignLabel = stringResource(
            if (file != null) R.string.episode_replace_file else R.string.episode_assign_file, ep
        )
        if (p.isNeoBrutalist) {
            NeoBrutalistBox(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = assignLabel },
                onClick = onPick,
                role = Role.Button,
                backgroundColor = if (file != null) NeoBrutalistColors.Mint else NeoBrutalistColors.Yellow,
                borderColor = p.border,
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 1.5.dp,
                shadowOffset = 2.dp,
                cornerRadius = 6.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    if (file != null) "✓" else "+",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeoBrutalistColors.Black
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (file != null) p.success.copy(alpha = 0.15f) else p.primary.copy(
                            alpha = 0.15f
                        )
                    )
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = assignLabel
                    }
                    .clickable(role = Role.Button, onClick = onPick)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) { Text(if (file != null) "✓" else "+", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (file != null) p.successForeground else p.primaryForeground) }
        }
    }
}

@Composable
private fun PosterSourceChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = onClick,
            enabled = enabled,
            role = Role.RadioButton,
            selected = selected,
            backgroundColor = if (selected) NeoBrutalistColors.Yellow else p.chip,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = if (selected) 2.dp else 1.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                label,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = if (selected) NeoBrutalistColors.Black else p.text
            )
        }
    } else {
        Box(
            modifier = Modifier
                .themedSurface(RoundedCornerShape(100.dp), if (selected) p.primary else p.chip)
                .border(
                    1.dp,
                    if (selected) p.primary else p.border,
                    RoundedCornerShape(100.dp)
                )
                .heightIn(min = 48.dp)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (selected) p.onPrimary else p.muted) }
    }
}
