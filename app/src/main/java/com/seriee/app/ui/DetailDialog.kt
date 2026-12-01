package com.seriee.app.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.seriee.app.R
import com.seriee.app.data.AiringRules
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.Season
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.episodeKey
import com.seriee.app.data.seasonKey
import com.seriee.app.debug.AppLogger
import com.seriee.app.reminder.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailDialog(
    item: MediaItem,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleReminder: (() -> Unit)? = null,
    onTestReminder: (() -> Unit)? = null,
    onUpdateReleaseDate: ((Long) -> Unit)? = null,
    onUpdateRating: ((Int) -> Unit)? = null,
    onSelectEpisode: ((Int, Int) -> Unit)? = null,
    onEpisodeRating: ((Int, Int, Int) -> Unit)? = null,
    onEpisodeNote: ((Int, Int, String) -> Unit)? = null,
    onAddRewatch: (() -> Unit)? = null,
    onToggleList: ((String) -> Unit)? = null,
    allListNames: List<String> = emptyList(),
    onToggleNotificationsMuted: (() -> Unit)? = null,
    onSeasonRating: ((Int, Int) -> Unit)? = null,
    onUpdateShareComment: ((String) -> Unit)? = null
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var selectedSeasonIdx by remember { mutableIntStateOf(0) }
    var jumpPickerSeason by remember { mutableStateOf<Season?>(null) }

    var pendingWatchedEpisode by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var noteEditTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var newListOpen by remember { mutableStateOf(false) }
    // Vetro P1a: share-card draft state (comment + card mode).
    var shareCommentDraft by remember(item.id) { mutableStateOf(item.shareComment) }
    var shareMode by remember { mutableStateOf(ShareCardMode.Full) }
    var sharePreview by remember { mutableStateOf<PreparedShareCard?>(null) }
    var sharePreparing by remember { mutableStateOf(false) }
    var shareModeMenuOpen by remember { mutableStateOf(false) }
    val shareScope = rememberCoroutineScope()
    var launchedExternalPlayer by remember { mutableStateOf(false) }
    var showWatchedPrompt by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val lifecycle = lifecycleOwner?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                if (launchedExternalPlayer && pendingWatchedEpisode != null) {
                    launchedExternalPlayer = false
                    showWatchedPrompt = true
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    val hasExactAlarmPermission = remember(item.reminderEnabled, resumeTick) {
        ReminderScheduler.canScheduleExactAlarms(context)
    }

    // Artwork-driven accent (frosted-glass apps like BitChord tint the UI from
    // the artwork): extract the poster's dominant colour and let it glow
    // behind the header and tint the type chip. Falls back to the theme
    // primary while loading, for blank posters, or when extraction fails.
    var artworkAccent by remember(item.id, item.poster) { mutableStateOf<Color?>(null) }
    LaunchedEffect(item.poster) {
        artworkAccent = if (item.poster.isNotBlank()) accentFromPoster(context, item.poster) else null
    }
    val headerAccent = artworkAccent ?: p.primary

    val seasons = item.effectiveSeasons
    LaunchedEffect(seasons.size) {
        if (selectedSeasonIdx >= seasons.size) selectedSeasonIdx = 0
    }
    val safeSeasonIdx = selectedSeasonIdx.coerceIn(0, (seasons.size - 1).coerceAtLeast(0))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = onDismiss,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.OffWhite,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 2.dp,
                            cornerRadius = 6.dp,
                            modifier = Modifier.size(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(p.chip)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = p.muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        headerAccent.copy(alpha = if (p.isLight) 0.18f else 0.28f),
                                        headerAccent.copy(alpha = 0f)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                ),
                                cornerRadius = if (p.isMetro) CornerRadius.Zero else CornerRadius(20.dp.toPx())
                            )
                        }
                        .padding(10.dp)
                ) {
                    Poster(item.poster, Modifier.size(width = 112.dp, height = 144.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            fontSize = 20.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (p.isNeoBrutalist) NeoBrutalistColors.SkyBlue else headerAccent.copy(alpha = 0.25f))
                                    .then(
                                        if (p.isNeoBrutalist) {
                                            Modifier.border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    stringResource(item.type.labelRes),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Normal,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else headerAccent
                                )
                            }
                            StatusBadge(item.status)
                            if (AiringRules.isOngoing(item)) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(p.info.copy(alpha = 0.22f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.filter_ongoing),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.info
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (item.type == MediaType.Movie) {
                                stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
                            } else {
                                stringResource(R.string.episode_colon, item.watchedEpisodes, item.totalEpisodes)
                            },
                            fontSize = 12.sp,
                            fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                            color = p.text
                        )
                        if (item.type == MediaType.Series) {
                            val active = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                            if (active != null) {
                                Text(
                                    stringResource(R.string.season_format, active.number),
                                    fontSize = 12.sp,
                                    fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                    color = p.muted
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        StarRatingBar(
                            rating = item.rating,
                            onRatingChange = onUpdateRating,
                            starSize = 16.dp,
                            showLabel = true,
                            labelBelow = true
                        )
                    }
                    // Per-title notification mute lives in the header now: a
                    // bell at the top-right corner, with a toast confirming
                    // the new state on every tap.
                    if (onToggleNotificationsMuted != null) {
                        Spacer(Modifier.width(8.dp))
                        val muteToastText = stringResource(
                            if (item.notificationsMuted) R.string.detail_notifications_on
                            else R.string.detail_notifications_muted
                        )
                        Box(
                            Modifier
                                .align(Alignment.Top)
                                .size(32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(p.chip)
                                .clickable {
                                    Toast.makeText(context, muteToastText, Toast.LENGTH_SHORT).show()
                                    onToggleNotificationsMuted()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (item.notificationsMuted) Icons.Filled.NotificationsOff else Icons.Filled.NotificationsActive,
                                contentDescription = stringResource(
                                    if (item.notificationsMuted) R.string.detail_notifications_muted
                                    else R.string.detail_notifications_on
                                ),
                                tint = if (item.notificationsMuted) p.muted else p.reminder,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Vetro P2b: countdown block to the next episode.
                if (AiringRules.isOngoing(item) && item.nextAirAt != null) {
                    val countdownNow = rememberNow()
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.reminder.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.HourglassTop,
                            contentDescription = null,
                            tint = p.reminder,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.countdown_next_episode),
                                fontSize = 11.sp,
                                color = p.muted
                            )
                            Text(
                                ReminderScheduler.countdownDetailedText(context, item.nextAirAt, countdownNow),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text
                            )
                            Text(
                                listOfNotNull(
                                    item.nextEpisode?.let { "E$it" },
                                    ReminderScheduler.formatReleaseDate(context, item.nextAirAt)
                                ).joinToString(" • "),
                                fontSize = 11.sp,
                                color = p.muted
                            )
                        }
                    }
                }

                // Middle band: tags, episode ratings, rewatch and lists on the
                // left; when the Sharing section also has content, it moves
                // into the empty space beside them (two columns) instead of
                // stretching the sheet below everything else.
                val hasSharingSection = onUpdateShareComment != null
                val bandSeason = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                val hasBandLeft = item.tags.isNotEmpty() ||
                    (item.type == MediaType.Series && onEpisodeRating != null &&
                        bandSeason != null && bandSeason.currentEp > 0) ||
                    (item.status == WatchStatus.Completed && onAddRewatch != null) ||
                    onToggleList != null
                val twoColumnBand = hasSharingSection && hasBandLeft

                val bandLeft: @Composable (Boolean) -> Unit = { narrow ->
                    if (item.tags.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item.tags.forEach { tag ->
                                GenreTagBadge(tag)
                            }
                        }
                    }

                    // F1: per-episode ratings & notes for the selected season.
                    if (item.type == MediaType.Series && onEpisodeRating != null) {
                        val activeSeason = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                        if (activeSeason != null && activeSeason.currentEp > 0) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.detail_episode_rating_title, activeSeason.number),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text
                            )
                            Spacer(Modifier.height(4.dp))
                            var ratedOnly by remember(item.id, activeSeason.number) { mutableStateOf(false) }
                            val ratedEpisodes = (1..activeSeason.currentEp).filter { ep ->
                                (item.episodeRatings[episodeKey(activeSeason.number, ep)] ?: 0) > 0
                            }.toSet()
                            val displayedEpisodes = EpisodeProgressRules.visibleEpisodes(
                                activeSeason.currentEp, ratedEpisodes, ratedOnly
                            )
                            var jumpText by remember(item.id, activeSeason.number) { mutableStateOf("") }
                            var pendingJumpEpisode by remember(item.id, activeSeason.number) {
                                mutableStateOf<Int?>(null)
                            }
                            // Start on the most recent episode: that is the one
                            // most likely to be (re)rated.
                            val ratingListState = remember(item.id, activeSeason.number) {
                                LazyListState(
                                    firstVisibleItemIndex = (displayedEpisodes.size - 1).coerceAtLeast(0)
                                )
                            }
                            LaunchedEffect(displayedEpisodes, pendingJumpEpisode) {
                                val target = pendingJumpEpisode
                                if (target != null) {
                                    val index = displayedEpisodes.indexOf(target)
                                    if (index >= 0) {
                                        ratingListState.animateScrollToItem(index)
                                        pendingJumpEpisode = null
                                    }
                                }
                            }
                            val jumpField: @Composable () -> Unit = {
                                OutlinedTextField(
                                    value = jumpText,
                                    onValueChange = { jumpText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(stringResource(R.string.episode_jump_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            val target = jumpText.toIntOrNull()
                                                ?.coerceIn(1, activeSeason.currentEp)
                                            if (target != null) {
                                                // A jump target hidden by the filter
                                                // turns the filter off, then scrolls
                                                // once the full list is back.
                                                if (ratedOnly && target !in ratedEpisodes) {
                                                    ratedOnly = false
                                                }
                                                pendingJumpEpisode = target
                                            }
                                        }
                                    ),
                                    modifier = Modifier.width(132.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = p.primary,
                                        unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                                        focusedTextColor = p.text,
                                        unfocusedTextColor = p.text
                                    )
                                )
                            }
                            val ratedOnlyChip: @Composable () -> Unit = {
                                FilterChip(
                                    label = stringResource(R.string.episode_rated_only),
                                    selected = ratedOnly,
                                    onClick = { ratedOnly = !ratedOnly }
                                )
                            }
                            if (narrow) {
                                // Narrow column: stack the controls so neither
                                // the field nor the chip gets clipped.
                                jumpField()
                                Spacer(Modifier.height(4.dp))
                                ratedOnlyChip()
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    jumpField()
                                    Spacer(Modifier.width(8.dp))
                                    ratedOnlyChip()
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            if (ratedOnly && displayedEpisodes.isEmpty()) {
                                Text(
                                    stringResource(R.string.episode_none_rated),
                                    fontSize = 12.sp,
                                    color = p.muted
                                )
                            } else {
                                LazyColumn(
                                    state = ratingListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 264.dp)
                                ) {
                                    items(displayedEpisodes, key = { it }) { ep ->
                                        val key = episodeKey(activeSeason.number, ep)
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "E$ep",
                                                    fontSize = 12.sp,
                                                    color = p.muted,
                                                    modifier = Modifier.width(if (narrow) 28.dp else 34.dp)
                                                )
                                                StarRatingBar(
                                                    rating = item.episodeRatings[key] ?: 0,
                                                    onRatingChange = { r -> onEpisodeRating(activeSeason.number, ep, r) },
                                                    starSize = if (narrow) 16.dp else 18.dp,
                                                    showLabel = false
                                                )
                                                if (onEpisodeNote != null) {
                                                    TextButton(onClick = { noteEditTarget = activeSeason.number to ep }) {
                                                        Text(
                                                            stringResource(
                                                                if (item.episodeNotes[key].isNullOrBlank()) R.string.detail_note_short
                                                                else R.string.detail_note_saved
                                                            ),
                                                            fontSize = 12.sp
                                                        )
                                                    }
                                                }
                                            }
                                            item.episodeNotes[key]?.takeIf { it.isNotBlank() }?.let { note ->
                                                Text(note, fontSize = 12.sp, color = p.muted, modifier = Modifier.padding(start = if (narrow) 28.dp else 34.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // F1: rewatch counter for completed titles.
                    if (item.status == WatchStatus.Completed && onAddRewatch != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.detail_rewatch_count, item.rewatchCount),
                                fontSize = 13.sp,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onAddRewatch) {
                                Text(stringResource(R.string.detail_rewatch_add), fontSize = 13.sp)
                            }
                        }
                    }

                    // F6: custom lists membership.
                    if (onToggleList != null && (allListNames.isNotEmpty() || item.lists.isNotEmpty())) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.detail_my_lists), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            (allListNames + item.lists).distinctBy { it.lowercase() }.forEach { name ->
                                FilterChip(
                                    label = name,
                                    selected = item.lists.any { it.equals(name, ignoreCase = true) },
                                    onClick = { onToggleList(name) }
                                )
                            }
                            TextButton(onClick = { newListOpen = true }) {
                                Text(stringResource(R.string.detail_new_list_short), fontSize = 13.sp)
                            }
                        }
                    } else if (onToggleList != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.detail_my_lists),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { newListOpen = true }) {
                                Text(stringResource(R.string.detail_create_list), fontSize = 13.sp)
                            }
                        }
                    }

                }

                // Vetro P1a: share card. In the narrow (two-column) layout
                // the section title is skipped so the thought-bubble box
                // starts level with the genre tags, and the Save / Share
                // Card row stacks vertically so both actions fit the
                // column width.
                val bandSharing: @Composable (Boolean) -> Unit = { narrow ->
                    if (!narrow) {
                        SectionTitle(stringResource(R.string.vetro_section_title))
                    }

                    if (onUpdateShareComment != null) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = shareCommentDraft,
                            onValueChange = { if (it.length <= 52) shareCommentDraft = it },
                            label = { Text(stringResource(R.string.share_card_comment_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = p.primary,
                                unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                                focusedTextColor = p.text,
                                unfocusedTextColor = p.text
                            )
                        )
                        // The style label can get long ("Gaya: Pencapaian") in
                        // Indonesian, so it gets its own full-width row instead
                        // of competing with Save / Share on one line.
                        Column {
                            Box {
                                OutlinedButton(
                                    onClick = { shareModeMenuOpen = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        stringResource(R.string.share_card_style) + ": " +
                                            stringResource(shareMode.labelRes) + " \u25BE",
                                        fontSize = 12.sp
                                    )
                                }
                                DropdownMenu(
                                    expanded = shareModeMenuOpen,
                                    onDismissRequest = { shareModeMenuOpen = false }
                                ) {
                                    ShareCardMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(mode.labelRes)) },
                                            onClick = {
                                                shareMode = mode
                                                shareModeMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (narrow) {
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        onUpdateShareComment(shareCommentDraft)
                                        val snapshot = item.copy(
                                            shareComment = shareCommentDraft.trim().take(52)
                                        )
                                        sharePreparing = true
                                        shareScope.launch {
                                            try {
                                                sharePreview = prepareShareCard(
                                                    context, snapshot, "", shareMode
                                                )
                                            } catch (t: Exception) {
                                                if (t is CancellationException) throw t
                                                AppLogger.w(
                                                    "ShareCard",
                                                    "Could not prepare the share card",
                                                    t
                                                )
                                            } finally {
                                                sharePreparing = false
                                            }
                                        }
                                    },
                                    enabled = !sharePreparing,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = p.primary,
                                        contentColor = p.onAccent
                                    )
                                ) {
                                    Text(stringResource(R.string.share_card_share), fontSize = 12.sp)
                                }
                                TextButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onUpdateShareComment(shareCommentDraft) }
                                ) {
                                    Text(stringResource(R.string.save), fontSize = 12.sp)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = { onUpdateShareComment(shareCommentDraft) }
                                    ) {
                                        Text(stringResource(R.string.save), fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            onUpdateShareComment(shareCommentDraft)
                                            val snapshot = item.copy(
                                                shareComment = shareCommentDraft.trim().take(52)
                                            )
                                            sharePreparing = true
                                            shareScope.launch {
                                                try {
                                                    sharePreview = prepareShareCard(
                                                        context, snapshot, "", shareMode
                                                    )
                                                } catch (t: Exception) {
                                                    if (t is CancellationException) throw t
                                                    AppLogger.w(
                                                        "ShareCard",
                                                        "Could not prepare the share card",
                                                        t
                                                    )
                                                } finally {
                                                    sharePreparing = false
                                                }
                                            }
                                        },
                                        enabled = !sharePreparing,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = p.primary,
                                            contentColor = p.onAccent
                                        )
                                    ) {
                                        Text(stringResource(R.string.share_card_share), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (twoColumnBand) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(Modifier.weight(1.35f)) { bandLeft(true) }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) { bandSharing(true) }
                    }
                } else {
                    bandLeft(false)
                    if (hasSharingSection) {
                        Spacer(Modifier.height(16.dp))
                        bandSharing(false)
                    }
                }

                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    SectionTitle(stringResource(R.string.description_label))
                    Text(
                        item.description,
                        fontSize = 12.sp, color = p.text, lineHeight = 17.sp
                    )
                }

                val pending = pendingWatchedEpisode
                if (showWatchedPrompt && pending != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.accent.copy(alpha = 0.14f))
                            .padding(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.watched_prompt_title, pending.first, pending.second),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                onSelectEpisode?.invoke(pending.first, pending.second)
                                showWatchedPrompt = false
                                pendingWatchedEpisode = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.accent,
                                contentColor = p.onAccent
                            )
                        ) {
                            Text(
                                stringResource(R.string.watched_prompt_action),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    showWatchedPrompt = false
                                    pendingWatchedEpisode = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = p.muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (showScheduleCard(item)) {
                    val scheduleNow = rememberNow()
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.schedule_and_reminder))
                    val scheduleCardModifier = if (p.isNeoBrutalist) {
                        Modifier
                            .fillMaxWidth()
                            .neoBrutalist(
                                backgroundColor = if (p.isLight) NeoBrutalistColors.Cream else p.card,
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
                                tint = p.reminder.copy(alpha = if (p.isGlass) 0.14f else 0.08f),
                                blurRadius = 12.dp,
                                refractionHeight = 8.dp,
                                refractionAmount = 14.dp,
                                chromaticAberration = false,
                                withBorder = false
                            )
                            .border(1.dp, p.reminder.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    }
                    Column(
                        modifier = scheduleCardModifier,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.reminderEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                                    contentDescription = null,
                                    tint = when {
                                        p.isNeoBrutalist -> p.text
                                        item.reminderEnabled -> p.reminder
                                        else -> p.muted
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (item.reminderEnabled) stringResource(R.string.reminder_alarm_on) else stringResource(R.string.reminder_alarm_off),
                                    fontSize = 13.sp,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                                    color = when {
                                        p.isNeoBrutalist -> p.text
                                        item.reminderEnabled -> p.reminder
                                        else -> p.muted
                                    }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.reminder.copy(alpha = 0.2f))
                                    .then(
                                        if (p.isNeoBrutalist) {
                                            Modifier.border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    ReminderScheduler.timeUntilRelease(
                                        context,
                                        if (AiringRules.isOngoing(item)) item.nextAirAt else item.releaseDate,
                                        scheduleNow
                                    ),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.reminder
                                )
                            }
                        }

                        if (AiringRules.isOngoing(item)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.chip)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.CalendarMonth,
                                    contentDescription = stringResource(R.string.calendar),
                                    tint = p.reminder,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (item.nextAirAt != null) ReminderScheduler.formatReleaseDate(context, item.nextAirAt)
                                        else stringResource(R.string.airing_date_tba),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.text
                                    )
                                    Text(
                                        if (item.nextAirAt != null && item.nextEpisode != null) {
                                            stringResource(R.string.airing_episode_from_schedule, item.nextEpisode)
                                        } else {
                                            stringResource(R.string.airing_alarm_when_known)
                                        },
                                        fontSize = 10.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        } else if (p.isNeoBrutalist) {
                            NeoBrutalistBox(
                                onClick = {
                                    ReminderScheduler.showDateTimePicker(context, item.releaseDate) { newDate ->
                                        onUpdateReleaseDate?.invoke(newDate)
                                    }
                                },
                                role = Role.Button,
                                backgroundColor = p.chip,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 2.dp,
                                shadowOffset = 3.dp,
                                cornerRadius = 8.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.CalendarMonth,
                                        contentDescription = stringResource(R.string.calendar),
                                        tint = p.text,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            ReminderScheduler.formatReleaseDate(context, item.releaseDate),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = p.text
                                        )
                                        Text(
                                            stringResource(R.string.tap_to_change_release_calendar),
                                            fontSize = 10.sp,
                                            color = p.muted
                                        )
                                    }
                                    Icon(
                                        Icons.Filled.EditCalendar,
                                        contentDescription = stringResource(R.string.change_date),
                                        tint = p.text,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.chip)
                                    .clickable {
                                        ReminderScheduler.showDateTimePicker(context, item.releaseDate) { newDate ->
                                            onUpdateReleaseDate?.invoke(newDate)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.CalendarMonth,
                                    contentDescription = stringResource(R.string.calendar),
                                    tint = p.reminder,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        ReminderScheduler.formatReleaseDate(context, item.releaseDate),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.text
                                    )
                                    Text(
                                        stringResource(R.string.tap_to_change_release_calendar),
                                        fontSize = 10.sp,
                                        color = p.muted
                                    )
                                }
                                Icon(
                                    Icons.Filled.EditCalendar,
                                    contentDescription = stringResource(R.string.change_date),
                                    tint = p.reminder,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (onToggleReminder != null) {
                                if (p.isNeoBrutalist) {
                                    NeoBrutalistBox(
                                        onClick = onToggleReminder,
                                        role = Role.Button,
                                        backgroundColor = if (item.reminderEnabled) NeoBrutalistColors.OffWhite else NeoBrutalistColors.Pink,
                                        borderColor = p.border,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = 2.dp,
                                        shadowOffset = 3.dp,
                                        cornerRadius = 6.dp,
                                        contentPadding = PaddingValues(vertical = 9.dp, horizontal = 8.dp),
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            if (item.reminderEnabled) stringResource(R.string.turn_off_alarm) else stringResource(R.string.turn_on_alarm),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = NeoBrutalistColors.Black
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (item.reminderEnabled) p.chip else p.reminder.copy(alpha = 0.2f))
                                            .clickable(onClick = onToggleReminder)
                                            .padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (item.reminderEnabled) stringResource(R.string.turn_off_alarm) else stringResource(R.string.turn_on_alarm),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (item.reminderEnabled) p.muted else p.reminder
                                        )
                                    }
                                }
                            }
                            if (onTestReminder != null) {
                                if (p.isNeoBrutalist) {
                                    NeoBrutalistBox(
                                        onClick = {
                                            onTestReminder()
                                            android.widget.Toast.makeText(context, context.getString(R.string.notification_sent), android.widget.Toast.LENGTH_SHORT).show()
                                        },
                                        role = Role.Button,
                                        backgroundColor = NeoBrutalistColors.Yellow,
                                        borderColor = p.border,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = 2.dp,
                                        shadowOffset = 3.dp,
                                        cornerRadius = 6.dp,
                                        contentPadding = PaddingValues(vertical = 9.dp, horizontal = 8.dp),
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            stringResource(R.string.test_alarm_now),
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = NeoBrutalistColors.Black
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.primary.copy(alpha = 0.18f))
                                            .clickable {
                                                onTestReminder()
                                                android.widget.Toast.makeText(context, context.getString(R.string.notification_sent), android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            stringResource(R.string.test_alarm_now),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = p.primary
                                        )
                                    }
                                }
                            }
                        }

                        if (item.reminderEnabled && !hasExactAlarmPermission) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(p.warning.copy(alpha = 0.16f))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.WarningAmber,
                                        contentDescription = null,
                                        tint = p.warning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.exact_alarm_disabled_hint),
                                        fontSize = 12.sp,
                                        color = p.text,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 16.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(p.chip)
                                        .clickable { ReminderScheduler.openExactAlarmSettings(context) }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        stringResource(R.string.enable_exact_alarm),
                                        color = p.text,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                if (item.streamUrl.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.streaming_online))
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { openUrl(context, item.streamUrl) },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.SkyBlue,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Public, null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    item.streamUrl,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = NeoBrutalistColors.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(16.dp))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlass(
                                    shape = RoundedCornerShape(16.dp),
                                    tint = p.primary.copy(alpha = if (p.isGlass) 0.22f else 0.2f),
                                    blurRadius = 12.dp,
                                    refractionHeight = 8.dp,
                                    refractionAmount = 14.dp,
                                    chromaticAberration = false
                                )
                                .clickable { openUrl(context, item.streamUrl) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Public, null, tint = p.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                item.streamUrl,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = p.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (item.type == MediaType.Series && seasons.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.seasons))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        seasons.forEach { sec ->
                            val total = sec.totalEp.coerceAtLeast(1)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.chip.copy(alpha = 0.35f))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(R.string.season_format, sec.number),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.text,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${sec.currentEp}/$total",
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = p.muted
                                    )
                                }
                                GradientProgressBar(
                                    fraction = sec.currentEp.toFloat() / total,
                                    height = 6.dp
                                )
                                // Vetro P3c: rate the whole season.
                                if (onSeasonRating != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.season_rating_label),
                                            fontSize = 12.sp,
                                            color = p.muted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StarRatingBar(
                                            rating = item.seasonRatings[seasonKey(sec.number)] ?: 0,
                                            onRatingChange = { r -> onSeasonRating(sec.number, r) },
                                            starSize = 18.dp,
                                            showLabel = false
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SeasonActionButton(
                                        label = stringResource(R.string.jump_to_episode),
                                        icon = Icons.Filled.FastForward,
                                        modifier = Modifier.weight(1f),
                                        onClick = { jumpPickerSeason = sec }
                                    )
                                    SeasonActionButton(
                                        label = stringResource(R.string.mark_season_complete),
                                        icon = Icons.Filled.DoneAll,
                                        enabled = sec.currentEp < sec.totalEp,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onSelectEpisode?.invoke(sec.number, sec.totalEp) }
                                    )
                                }
                            }
                        }
                    }
                }

                val hasOffline = seasons.any { it.episodes.isNotEmpty() } || item.videoUri.isNotBlank() || item.videoPath.isNotBlank()
                if (hasOffline) {
                    Spacer(Modifier.height(16.dp))
                    SectionTitle(stringResource(R.string.offline_player))

                    if (item.type == MediaType.Series && seasons.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            seasons.forEachIndexed { idx, s ->
                                val isSel = idx == safeSeasonIdx
                                if (p.isNeoBrutalist) {
                                    NeoBrutalistBox(
                                        onClick = { selectedSeasonIdx = idx },
                                        role = Role.Tab,
                                        backgroundColor = if (isSel) NeoBrutalistColors.Yellow else p.chip,
                                        borderColor = p.border,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = 2.dp,
                                        shadowOffset = 2.dp,
                                        cornerRadius = 6.dp,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            stringResource(R.string.season_format, s.number),
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSel) NeoBrutalistColors.Black else p.text
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(100.dp))
                                            .background(if (isSel) p.primary else p.chip)
                                            .clickable { selectedSeasonIdx = idx }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            stringResource(R.string.season_format, s.number),
                                            fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                            color = if (isSel) p.onAccent else p.muted
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    if (item.type == MediaType.Series) {
                        val season = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                        if (season != null) {
                            // Map lookup avoids O(n^2) find-in-loop for 1000+ ep shows.
                            val episodeByNumber = remember(season.episodes) {
                                season.episodes.associateBy { it.number }
                            }
                            val totalEpSafe = season.totalEp.coerceAtLeast(1)
                            val epListState = rememberLazyListState()
                            // Start at current episode instead of E1.
                            LaunchedEffect(season.number, season.currentEp, totalEpSafe) {
                                val targetIdx = (season.currentEp - 1).coerceIn(0, (totalEpSafe - 1).coerceAtLeast(0))
                                epListState.scrollToItem(targetIdx)
                            }
                            Text(
                                stringResource(R.string.select_episode_title),
                                fontSize = 11.sp,
                                fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
                                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                                color = p.muted
                            )
                            Spacer(Modifier.height(6.dp))
                            // LazyRow composes only visible chips — smooth for 100+ / 1000+ episodes.
                            LazyRow(
                                state = epListState,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(count = totalEpSafe, key = { "ep$it" }, contentType = { 0 }) { idx ->
                                    val ep = idx + 1
                                    val file = episodeByNumber[ep]
                                    val isCurrent = ep == season.currentEp
                                    if (p.isNeoBrutalist) {
                                        NeoBrutalistBox(
                                            onClick = {
                                                if (file != null) {
                                                    onSelectEpisode?.invoke(season.number, ep)
                                                    openVideoUri(context, file.uri, null)
                                                } else {
                                                    android.widget.Toast.makeText(context, context.getString(R.string.file_not_picked), android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            role = Role.Button,
                                            backgroundColor = when {
                                                isCurrent -> NeoBrutalistColors.Yellow
                                                file != null -> NeoBrutalistColors.Mint
                                                else -> p.chip
                                            },
                                            borderColor = p.border,
                                            shadowColor = NeoBrutalistColors.Black,
                                            borderWidth = 2.dp,
                                            shadowOffset = 2.dp,
                                            cornerRadius = 6.dp,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                "E$ep",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = when {
                                                    isCurrent || file != null -> NeoBrutalistColors.Black
                                                    else -> p.muted
                                                }
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    when {
                                                        isCurrent -> p.primary
                                                        file != null -> p.chip
                                                        else -> p.chip.copy(alpha = 0.5f)
                                                    }
                                                )
                                                .clickable {
                                                    if (file != null) {
                                                        onSelectEpisode?.invoke(season.number, ep)
                                                        openVideoUri(context, file.uri, null)
                                                    } else {
                                                        android.widget.Toast.makeText(context, context.getString(R.string.file_not_picked), android.widget.Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                .padding(horizontal = 11.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                "E$ep",
                                                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                                color = if (isCurrent) p.onAccent else if (file != null) p.text else p.muted
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val currentFile = episodeByNumber[season.currentEp]
                            Text(
                                "S${season.number}E${season.currentEp} — ${currentFile?.displayName ?: stringResource(R.string.episode_missing)}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                color = if (p.isNeoBrutalist) p.text else p.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    } else {
                        Text(
                            stringResource(R.string.file_label, item.videoPath.ifBlank { "video" }),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                            color = if (p.isNeoBrutalist) p.text else p.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    // Player buttons operate on currently displayed episode (series) or single file (movie)
                    val playUri = if (item.type == MediaType.Series) {
                        val season = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                        season?.episodes?.find { it.number == season.currentEp }?.uri ?: item.videoUri
                    } else item.videoUri
                    // After an external player closes, offer to mark the next episode.
                    val markNextOnReturn: () -> Unit = {
                        val target = if (item.type == MediaType.Movie) {
                            1 to 1
                        } else {
                            val season = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                            season?.let {
                                it.number to (it.currentEp + 1).coerceAtMost(it.totalEp.coerceAtLeast(1))
                            }
                        }
                        if (target != null && onSelectEpisode != null) {
                            pendingWatchedEpisode = target
                            launchedExternalPlayer = true
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerButton("VLC Player", if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.reminder, Modifier.weight(1f)) {
                            markNextOnReturn()
                            openVideoUri(context, playUri, VLC_PACKAGE)
                        }
                        PlayerButton("MX Player", if (p.isNeoBrutalist) NeoBrutalistColors.SkyBlue else p.info, Modifier.weight(1f)) {
                            markNextOnReturn()
                            openVideoUri(context, playUri, MX_PACKAGE)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PlayerButton(stringResource(R.string.open_with_other_player), if (p.isNeoBrutalist) NeoBrutalistColors.OffWhite else p.muted, Modifier.fillMaxWidth()) {
                        markNextOnReturn()
                        openVideoUri(context, playUri, null)
                    }
                }

                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { confirmDelete = true },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.CoralRed,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Delete, null, tint = NeoBrutalistColors.Black, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.delete),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        }
                        NeoBrutalistBox(
                            onClick = onEdit,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.Yellow,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp)
                        ) {
                            Text(
                                stringResource(R.string.edit_details),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoBrutalistColors.Black
                            )
                        }
                    } else {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { confirmDelete = true }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Delete, null, tint = p.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.delete), fontSize = 12.sp, color = p.danger)
                        }
                        Box(
                            Modifier
                                .liquidGlass(
                                    shape = CircleShape,
                                    tint = p.primary.copy(alpha = if (p.isGlass) 0.80f else 1f),
                                    blurRadius = 12.dp,
                                    refractionHeight = 8.dp,
                                    refractionAmount = 16.dp,
                                    chromaticAberration = false
                                )
                                .clickable(onClick = onEdit)
                                .padding(horizontal = 20.dp, vertical = 11.dp)
                        ) {
                            Text(stringResource(R.string.edit_details), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.onAccent)
                        }
                    }
                }
            }
        }
    }

    jumpPickerSeason?.let { sec ->
        JumpToEpisodeDialog(
            season = sec,
            onDismiss = { jumpPickerSeason = null },
            onSelectEpisode = { targetEp ->
                onSelectEpisode?.invoke(sec.number, targetEp)
                jumpPickerSeason = null
            }
        )
    }

    // F1: episode note editor.
    noteEditTarget?.let { (seasonNo, epNo) ->
        val key = episodeKey(seasonNo, epNo)
        var noteText by remember(noteEditTarget) { mutableStateOf(item.episodeNotes[key] ?: "") }
        AlertDialog(
            onDismissRequest = { noteEditTarget = null },
            title = { Text(stringResource(R.string.detail_note_dialog_title, seasonNo, epNo)) },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.detail_note_label)) },
                    minLines = 2
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onEpisodeNote?.invoke(seasonNo, epNo, noteText)
                    noteEditTarget = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { noteEditTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // Share-card preview: the exact rendered card + caption before sharing.
    sharePreview?.let { prepared ->
        AlertDialog(
            onDismissRequest = { sharePreview = null },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.share_card_preview)) },
            text = {
                // The card is tall, so the preview scrolls on short screens
                // (landscape) instead of pushing the caption out of reach.
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Image(
                        bitmap = prepared.bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.share_card_preview),
                        modifier = Modifier.fillMaxWidth().aspectRatio(
                            prepared.bitmap.width.toFloat() / prepared.bitmap.height.toFloat()
                        ),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(prepared.caption, fontSize = 12.sp, color = p.muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    sharePreparedCard(context, prepared)
                    sharePreview = null
                }) { Text(stringResource(R.string.share_card_share)) }
            },
            dismissButton = {
                TextButton(onClick = { sharePreview = null }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // F6: create a new custom list and add this title to it.
    if (newListOpen) {
        var listName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newListOpen = false },
            title = { Text(stringResource(R.string.detail_new_list_title)) },
            text = {
                OutlinedTextField(
                    value = listName,
                    onValueChange = { listName = it },
                    label = { Text(stringResource(R.string.detail_list_name_label)) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (listName.isNotBlank()) onToggleList?.invoke(listName.trim())
                    newListOpen = false
                }) { Text(stringResource(R.string.detail_create)) }
            },
            dismissButton = {
                TextButton(onClick = { newListOpen = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (confirmDelete) {
        if (p.isNeoBrutalist) {
            NeoBrutalistConfirmDialog(
                title = stringResource(R.string.delete_media_title),
                message = stringResource(R.string.delete_media_message, item.title),
                confirmLabel = stringResource(R.string.delete),
                dismissLabel = stringResource(R.string.cancel),
                confirmColor = NeoBrutalistColors.CoralRed,
                onConfirm = {
                    confirmDelete = false
                    onDelete()
                },
                onDismiss = { confirmDelete = false }
            )
        } else {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                containerColor = p.surface,
                titleContentColor = p.text,
                textContentColor = p.muted,
                title = { Text(stringResource(R.string.delete_media_title)) },
                text = { Text(stringResource(R.string.delete_media_message, item.title)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        onDelete()
                    }) { Text(stringResource(R.string.delete), color = p.danger) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel), color = p.muted) }
                }
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val p = LocalPalette.current
    Text(
        text.uppercase(),
        fontSize = 11.sp,
        fontFamily = if (p.isNeoBrutalist) FontFamily.Monospace else FontFamily.Default,
        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
        color = if (p.isNeoBrutalist) p.text else p.muted,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun PlayerButton(label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            onClick = onClick,
            role = Role.Button,
            backgroundColor = color,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(vertical = 11.dp, horizontal = 10.dp),
            contentAlignment = Alignment.Center,
            modifier = modifier
        ) {
            Text(
                label,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = NeoBrutalistColors.Black
            )
        }
    } else {
        Box(
            modifier = modifier
                .liquidGlass(
                    shape = CircleShape,
                    tint = color.copy(alpha = if (p.isGlass) 0.22f else 0.18f),
                    blurRadius = 12.dp,
                    refractionHeight = 8.dp,
                    refractionAmount = 14.dp,
                    chromaticAberration = false
                )
                .clickable(onClick = onClick)
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
private fun SeasonActionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) p.surface else p.chip)
            .border(1.2.dp, p.border.copy(alpha = if (enabled) 1f else 0.4f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) p.accent else p.muted,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) p.text else p.muted,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JumpToEpisodeDialog(
    season: Season,
    onDismiss: () -> Unit,
    onSelectEpisode: (Int) -> Unit
) {
    val p = LocalPalette.current
    var inputText by remember(season.number, season.currentEp) {
        mutableStateOf(season.currentEp.toString())
    }
    val total = season.totalEp.coerceAtLeast(1)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(p.surface)
                .border(if (p.isNeoBrutalist) 2.dp else 1.dp, p.border, RoundedCornerShape(14.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "${stringResource(R.string.jump_to_episode)} · ${stringResource(R.string.season_format, season.number)}",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text
            )

            if (total <= 40) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (ep in 0..total) {
                        val selected = ep == season.currentEp
                        val watched = ep in 1..season.currentEp
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 44.dp, height = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        selected -> p.accent
                                        watched -> p.accent.copy(alpha = 0.2f)
                                        else -> p.chip
                                    }
                                )
                                .border(
                                    1.2.dp,
                                    if (selected) p.border else p.border.copy(alpha = 0.4f),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectEpisode(ep) }
                        ) {
                            Text(
                                text = "$ep",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (selected) p.onAccent else p.text
                            )
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { v -> inputText = v.filter { it.isDigit() }.take(4) },
                    label = { Text("0 – $total", fontSize = 12.sp, color = p.muted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = p.accent,
                        unfocusedBorderColor = p.border,
                        focusedTextColor = p.text,
                        unfocusedTextColor = p.text
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, total / 4, total / 2, (total * 3) / 4, total).distinct().forEach { milestone ->
                        FilterChip(
                            label = "E$milestone",
                            selected = season.currentEp == milestone,
                            onClick = { onSelectEpisode(milestone) }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(p.chip)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.cancel),
                        color = p.text,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (total > 40) {
                    Button(
                        onClick = {
                            val parsed = (inputText.toIntOrNull() ?: season.currentEp).coerceIn(0, total)
                            onSelectEpisode(parsed)
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.accent,
                            contentColor = p.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.save), fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
