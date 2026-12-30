package com.seriee.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.MetadataResult
import com.seriee.app.data.SearchOutcome
import com.seriee.app.data.findLibraryItem
import kotlinx.coroutines.delay

/** Type chips of unified search (issue #601). */
internal enum class UnifiedSearchType { All, Anime, Movie, Series }

/**
 * Which chip a title belongs to. [MediaType] only knows Series/Movie, so
 * Anime is the AniList-sourced slice of both — the same source test the
 * rest of the app uses for AniList linkage. An AniList movie counts as
 * Anime, not Movie, so the chips stay mutually exclusive.
 */
internal fun unifiedSearchTypeOf(
    source: String,
    type: MediaType,
    tags: List<String> = emptyList(),
): UnifiedSearchType = when {
    source.equals("AniList", ignoreCase = true) -> UnifiedSearchType.Anime
    // TMDB/TVMaze/OMDb anime carries Animation/Anime genres
    // (hunt9 #19): classify by tags, not source alone.
    tags.any {
        val tag = it.trim().lowercase(java.util.Locale.ROOT)
        tag == "anime" || tag == "animation"
    } -> UnifiedSearchType.Anime
    type == MediaType.Movie -> UnifiedSearchType.Movie
    else -> UnifiedSearchType.Series
}

internal fun UnifiedSearchType.matches(
    source: String,
    type: MediaType,
    tags: List<String> = emptyList(),
): Boolean =
    this == UnifiedSearchType.All || this == unifiedSearchTypeOf(source, type, tags)

/** Diacritic-folded lowercase: "pokemon" matches "Pokémon". */
internal fun foldSearchText(raw: String): String =
    java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(java.util.Locale.ROOT)

/** The two result sections of unified search, library first. */
internal data class UnifiedSearchResults(
    val library: List<MediaItem>,
    val external: List<MetadataResult>
)

/**
 * Merge one query's library matches with the external metadata results:
 *
 * - Library: title/alt-title substring match (case-insensitive), type
 *   chip applied, exact/prefix matches first, then alphabetical.
 * - External: type chip applied, titles already in the library dropped
 *   (they are in the library section — offering + again would duplicate
 *   them), and the same source title returned twice collapsed to one
 *   row. Source order is kept (AniList, TVMaze, TMDB, OMDb priority
 *   from `MetadataRepository.search`).
 *
 * A blank query matches nothing: the sheet shows its hint instead of
 * the whole library.
 */
internal fun mergeUnifiedSearch(
    query: String,
    libraryItems: List<MediaItem>,
    externalResults: List<MetadataResult>,
    type: UnifiedSearchType
): UnifiedSearchResults {
    val needle = foldSearchText(query.trim())
    if (needle.isEmpty()) return UnifiedSearchResults(emptyList(), emptyList())

    val library = libraryItems
        .filter { item ->
            type.matches(item.source, item.type, item.tags) &&
                (foldSearchText(item.title).contains(needle) ||
                    item.altTitles.any { foldSearchText(it).contains(needle) })
        }
        .sortedWith(
            compareBy<MediaItem> {
                val title = foldSearchText(it.title)
                when {
                    title == needle -> 0
                    title.startsWith(needle) -> 1
                    else -> 2
                }
            }.thenBy { foldSearchText(it.title) }
        )

    val seen = HashSet<String>()
    val external = externalResults.filter { result ->
        type.matches(result.source, result.type, result.tags + result.communityTags) &&
            findLibraryItem(libraryItems, result) == null &&
            seen.add(
                "${result.source.lowercase(java.util.Locale.ROOT)}|${result.sourceId}|" +
                    "${result.type}|${foldSearchText(result.title)}"
            )
    }

    return UnifiedSearchResults(library, external)
}

/**
 * Unified search sheet (issue #601): one field for the library (top
 * section, tap opens the title) and external metadata sources (below,
 * + adds through the existing add-from-metadata flow). Replaces the old
 * Library search field; Discover never had one. Every surface routes
 * through [themedSurface] so the sheet follows the active theme.
 */
@Composable
internal fun UnifiedSearchDialog(
    libraryItems: List<MediaItem>,
    onSearchExternal: suspend (String) -> SearchOutcome,
    onOpenLibraryItem: (MediaItem) -> Unit,
    onAddExternal: (MetadataResult) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(UnifiedSearchType.All) }
    var external by remember { mutableStateOf<List<MetadataResult>>(emptyList()) }
    var externalQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var failedSources by remember { mutableStateOf<List<String>>(emptyList()) }
    // Rows added from this sheet stay visible with a check until the
    // library snapshot catches up and the merge moves them up top.
    var addedKeys by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // Debounced external search; restarting the effect cancels the
    // in-flight request, so a slow answer for an old query can never
    // land under a newer one. Under 2 characters only the (instant,
    // local) library section answers.
    LaunchedEffect(query) {
        val trimmed = query.trim()
        // Clear stale rows + mark loading immediately (hunt9 #19):
        // previous query's results must never show/add under a new one.
        external = emptyList()
        externalQuery = trimmed
        failedSources = emptyList()
        if (trimmed.length < 2) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(400)
        val outcome = onSearchExternal(trimmed)
        if (externalQuery == trimmed) {
            external = outcome.results
            failedSources = outcome.failedSources
            loading = false
        }
    }

    val currentExternal =
        if (externalQuery == query.trim()) external else emptyList()
    val results = remember(query, libraryItems, currentExternal, type) {
        mergeUnifiedSearch(query, libraryItems, currentExternal, type)
    }
    val trimmed = query.trim()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideUiScaleDensity {
            LiquidSheetHost(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            stringResource(R.string.unified_search_title),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .themedSurface(CircleShape, p.chip)
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = p.text,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SField(
                        value = query,
                        onChange = { query = it },
                        placeholder = stringResource(R.string.unified_search_placeholder),
                        filled = true,
                        modifier = Modifier.focusRequester(focusRequester),
                        leading = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailing = if (query.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable(role = Role.Button) { query = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.clear),
                                        modifier = Modifier.size(18.dp),
                                        tint = p.muted
                                    )
                                }
                            }
                        } else null
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(UnifiedSearchType.entries) { option ->
                            val label = stringResource(
                                when (option) {
                                    UnifiedSearchType.All -> R.string.unified_search_type_all
                                    UnifiedSearchType.Anime -> R.string.unified_search_type_anime
                                    UnifiedSearchType.Movie -> R.string.type_movie
                                    UnifiedSearchType.Series -> R.string.type_series
                                }
                            )
                            val selectedChip = option == type
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .themedSurface(
                                        RoundedCornerShape(50.dp),
                                        if (selectedChip) p.primary else p.chip
                                    )
                                    .clickable(role = Role.Tab) { type = option }
                                    .semantics { selected = selectedChip }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedChip) p.onPrimary else p.text
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (trimmed.isEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.unified_search_hint),
                                    fontSize = 13.sp,
                                    color = p.muted,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                        if (results.library.isNotEmpty()) {
                            item {
                                UnifiedSearchSectionHeader(
                                    stringResource(R.string.unified_search_in_library)
                                )
                            }
                            items(results.library, key = { "lib-${it.id}" }) { item ->
                                UnifiedSearchRow(
                                    posterUrl = item.poster,
                                    title = item.title,
                                    subtitle = stringResource(item.status.labelRes) +
                                        if (item.type == MediaType.Movie) "" else
                                            " · ${item.watchedEpisodes}/${item.totalEpisodes}",
                                    onClick = { onOpenLibraryItem(item) }
                                )
                            }
                        }
                        if (trimmed.length >= 2) {
                            item {
                                UnifiedSearchSectionHeader(
                                    stringResource(R.string.unified_search_external)
                                )
                            }
                            if (loading) {
                                item {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    ) {
                                        SerieeCircularProgress(modifier = Modifier.size(22.dp))
                                        Text(
                                            stringResource(R.string.unified_search_loading),
                                            fontSize = 13.sp,
                                            color = p.muted
                                        )
                                    }
                                }
                            } else if (failedSources.isNotEmpty() &&
                                results.external.isEmpty()
                            ) {
                                item {
                                    Text(
                                        stringResource(
                                            R.string.unified_search_failed_sources,
                                            failedSources.joinToString(", ")
                                        ),
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                            } else if (results.external.isEmpty() &&
                                results.library.isEmpty()
                            ) {
                                item {
                                    Text(
                                        stringResource(
                                            R.string.unified_search_no_results, trimmed
                                        ),
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                            }
                            if (failedSources.isNotEmpty() &&
                                results.external.isNotEmpty()
                            ) {
                                item {
                                    Text(
                                        stringResource(
                                            R.string.unified_search_partial_failed,
                                            failedSources.joinToString(", ")
                                        ),
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                            items(
                                results.external,
                                key = {
                                    "ext-${it.source}-${it.sourceId}-${it.type}-${it.title}"
                                }
                            ) { result ->
                                val key =
                                    "${result.source}|${result.sourceId}|${result.type}|${result.title}"
                                val added = key in addedKeys
                                UnifiedSearchRow(
                                    posterUrl = result.posterUrl,
                                    title = result.title,
                                    subtitle = listOf(
                                        stringResource(
                                            when (unifiedSearchTypeOf(
                                                result.source, result.type,
                                                result.tags + result.communityTags
                                            )) {
                                                UnifiedSearchType.Anime ->
                                                    R.string.unified_search_type_anime
                                                UnifiedSearchType.Movie -> R.string.type_movie
                                                else -> R.string.type_series
                                            }
                                        ),
                                        result.year,
                                        result.source
                                    ).filter { it.isNotBlank() }.joinToString(" · "),
                                    trailing = {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .themedSurface(
                                                    CircleShape,
                                                    if (added) p.chip else p.primary
                                                )
                                                .clickable(
                                                    role = Role.Button,
                                                    enabled = !added
                                                ) {
                                                    addedKeys = addedKeys + key
                                                    onAddExternal(result)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                if (added) Icons.Filled.Check
                                                else Icons.Filled.Add,
                                                contentDescription = if (added) {
                                                    stringResource(R.string.unified_search_added)
                                                } else {
                                                    stringResource(
                                                        R.string.unified_search_add,
                                                        result.title
                                                    )
                                                },
                                                tint = if (added) p.muted else p.onPrimary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedSearchSectionHeader(text: String) {
    val p = LocalPalette.current
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.ExtraBold,
        color = p.text,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun UnifiedSearchRow(
    posterUrl: String,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .themedSurface(
                RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp),
                p.card
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Poster(
            url = posterUrl,
            modifier = Modifier
                .width(40.dp)
                .height(56.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = p.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}
