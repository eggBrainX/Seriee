package com.seriee.app.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.JournalEntry
import com.seriee.app.data.JournalFilter
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchJournal
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Watch journal (issue #414): episode notes, episode/season ratings and
 * watch events merged into one searchable, day-grouped diary. Opened
 * from Insights; the export shares the currently filtered entries as
 * Markdown text.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchJournalView(
    items: List<MediaItem>,
    history: List<WatchEvent>,
    padding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (MediaItem) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    val locale = LocalConfiguration.current.primaryLocale()
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(JournalFilter.All.name) }
    val filter = JournalFilter.entries.firstOrNull { it.name == filterName }
        ?: JournalFilter.All

    val all = remember(items, history) { WatchJournal.build(items, history) }
    val filtered = remember(all, query, filter) {
        WatchJournal.filter(all, query, filter)
    }
    val groups = remember(filtered, zone) { WatchJournal.groupByDay(filtered, zone) }
    val byId = remember(items) { items.associateBy { it.id } }
    val today = remember(now, zone) { todayAt(now, zone) }
    val dayFormatter = remember(locale) {
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale)
    }

    // Captured in composition for the share intent (lint: no resource
    // reads through LocalContext inside callbacks).
    val exportHeading = stringResource(R.string.journal_title)
    val exportChooser = stringResource(R.string.journal_export)
    val seasonTemplate = stringResource(R.string.journal_season, 0)
    val movieLabel = stringResource(R.string.type_movie)
    val watchedTemplate = pluralStringResource(R.plurals.journal_watched_count, 1, 1)
    val exportScope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = p.text
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.journal_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text
                )
                Text(
                    pluralStringResource(
                        R.plurals.journal_entry_count,
                        filtered.size,
                        filtered.size
                    ),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
            IconButton(
                onClick = {
                    // Build + write off the main thread and share a file:
                    // a large journal as EXTRA_TEXT blows the ~1MB Binder
                    // limit and the chooser launch throws.
                    val snapshot = filtered
                    exportScope.launch {
                        val file = withContext(Dispatchers.Default) {
                            runCatching {
                                val markdown = WatchJournal.toMarkdown(
                                    entries = snapshot,
                                    zone = zone,
                                    locale = locale,
                                    heading = exportHeading,
                                    watchedLabel = { count ->
                                        watchedTemplate.replace("1", count.toString())
                                    },
                                    seasonLabel = { season ->
                                        seasonTemplate.replace("0", season.toString())
                                    },
                                    movieLabel = movieLabel
                                )
                                ShareFiles.uniqueFile(
                                    File(context.cacheDir, "shared"), "seriee-journal", "md",
                                ).apply { writeText(markdown) }
                            }.getOrNull()
                        }
                        if (file != null) {
                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.fileprovider", file,
                            )
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/markdown"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, exportHeading)
                                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(com.seriee.app.shareChooser(send, exportChooser))
                            }
                        }
                    }
                },
                enabled = filtered.isNotEmpty()
            ) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = stringResource(R.string.journal_export),
                    tint = if (filtered.isEmpty()) p.muted else p.text
                )
            }
        }

        Column(
            Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SField(
                value = query,
                onChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = stringResource(R.string.journal_search_placeholder),
                leading = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = p.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    label = stringResource(R.string.journal_filter_all),
                    selected = filter == JournalFilter.All,
                    onClick = { filterName = JournalFilter.All.name }
                )
                FilterChip(
                    label = stringResource(R.string.journal_filter_notes),
                    selected = filter == JournalFilter.Notes,
                    onClick = { filterName = JournalFilter.Notes.name }
                )
                FilterChip(
                    label = stringResource(R.string.journal_filter_ratings),
                    selected = filter == JournalFilter.Ratings,
                    onClick = { filterName = JournalFilter.Ratings.name }
                )
                FilterChip(
                    label = stringResource(R.string.journal_filter_watched),
                    selected = filter == JournalFilter.Watched,
                    onClick = { filterName = JournalFilter.Watched.name }
                )
            }
        }

        if (groups.isEmpty()) {
            EmptyState(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = stringResource(R.string.journal_title),
                hint = stringResource(
                    if (all.isEmpty()) R.string.journal_empty else R.string.journal_no_results
                ),
                modifier = Modifier.padding(top = 40.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                groups.forEach { group ->
                    stickyHeader(key = "journal-day-${group.date}", contentType = "day") {
                        Box(
                            Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(50),
                                    tint = p.surface,
                                    lens = true
                                )
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = when (group.date) {
                                    today -> stringResource(R.string.insights_history_today)
                                    today.minusDays(1) -> stringResource(R.string.time_yesterday)
                                    else -> dayFormatter.format(group.date)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.muted
                            )
                        }
                    }
                    items(
                        group.entries,
                        key = { it.key },
                        contentType = { "journal-entry" }
                    ) { entry ->
                        JournalEntryRow(
                            entry = entry,
                            item = byId[entry.itemId],
                            onOpen = onOpen
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalEntryRow(
    entry: JournalEntry,
    item: MediaItem?,
    onOpen: (MediaItem) -> Unit
) {
    val p = LocalPalette.current
    val meta = buildList {
        when {
            entry.type == MediaType.Movie -> add(stringResource(R.string.type_movie))
            entry.episode != null -> add(
                stringResource(
                    R.string.insights_event_season_episode,
                    entry.season ?: 1,
                    entry.episode
                )
            )
            entry.season != null -> add(stringResource(R.string.journal_season, entry.season))
        }
        if (entry.hasRating) add(WatchJournal.stars(entry.rating))
        if (entry.isWatched && !entry.hasNote && !entry.hasRating) {
            add(
                pluralStringResource(
                    R.plurals.journal_watched_count,
                    entry.watchedCount,
                    entry.watchedCount
                )
            )
        }
    }.joinToString(" · ")

    SerieeSurface(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(
                    if (item != null) {
                        Modifier.clickable(role = Role.Button) { onOpen(item) }
                    } else Modifier
                )
                .padding(8.dp)
                .then(
                    if (item != null) Modifier.semantics(mergeDescendants = true) {}
                    else Modifier
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Poster(
                url = entry.poster,
                modifier = Modifier.size(width = 40.dp, height = 54.dp),
                shape = RoundedCornerShape(10.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    entry.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (meta.isNotEmpty()) {
                    Text(meta, fontSize = 11.sp, color = p.primaryForeground)
                }
                if (entry.hasNote) {
                    Text(
                        entry.note,
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
