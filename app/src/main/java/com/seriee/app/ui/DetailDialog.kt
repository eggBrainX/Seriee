package com.seriee.app.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.StickyNote2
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.seriee.app.R
import com.seriee.app.data.AiringRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.PosterLanguage
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.episodeKey
import com.seriee.app.data.seasonKey
import com.seriee.app.debug.AppLogger
import com.seriee.app.reminder.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun DetailDialog(
    item: MediaItem,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleReminder: (() -> Unit)? = null,
    onTestReminder: (() -> Boolean)? = null,
    onUpdateReleaseDate: ((Long) -> Unit)? = null,
    onUpdateRating: ((Int) -> Unit)? = null,
    onSelectEpisode: ((Int, Int) -> Unit)? = null,
    onEpisodeRating: ((Int, Int, Int) -> Unit)? = null,
    onEpisodeNote: ((Int, Int, String) -> Unit)? = null,
    onAddRewatch: (() -> Unit)? = null,
    onRemoveRewatch: (() -> Unit)? = null,
    onToggleList: ((String) -> Unit)? = null,
    onSetCollection: ((String) -> Unit)? = null,
    allCollectionNames: List<String> = emptyList(),
    allListNames: List<String> = emptyList(),
    onToggleNotificationsMuted: (() -> Unit)? = null,
    onSeasonRating: ((Int, Int) -> Unit)? = null,
    onUpdateShareComment: ((String) -> Unit)? = null,
    onUpdateStatus: ((WatchStatus) -> Unit)? = null,
    onUpdateLinkedSeason: ((Int?) -> Unit)? = null,
    animatedPoster: Boolean = true,
    globalPosterLanguage: PosterLanguage = PosterLanguage.Original,
    onUpdatePosterLanguage: ((PosterLanguage?) -> Unit)? = null,
    onRefetchPoster: (() -> Unit)? = null,
    onUpdateOngoing: ((MediaItem) -> Unit)? = null,
    watchHistory: List<com.seriee.app.data.WatchEvent> = emptyList()
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    var confirmDelete by rememberSaveable(item.id) { mutableStateOf(false) }
    // Saveable (keyed per title) so rotation/process death keep the
    // selected season, open editor and drafts instead of resetting the
    // sheet to season 0 with the editor closed (issue #187).
    var selectedSeasonIdx by rememberSaveable(item.id) { mutableIntStateOf(0) }

    // Pair isn't saveable by default; persist it as a two-int list.
    val episodeTargetSaver = listSaver<Pair<Int, Int>?, Int>(
        save = { target -> target?.let { listOf(it.first, it.second) } ?: emptyList() },
        restore = { saved -> if (saved.size == 2) saved[0] to saved[1] else null }
    )
    // Saveable so rotation/process death while the external player is
    // open keeps the armed "Finished watching?" prompt (issue #353).
    var pendingWatchedEpisode by rememberSaveable(item.id, stateSaver = episodeTargetSaver) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    var episodeEditTarget by rememberSaveable(item.id, stateSaver = episodeTargetSaver) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    // Editor drafts hoisted here (not inside the conditional dialog) so
    // they survive recreation with the target, while opening the editor
    // always re-seeds them from the stored values — a cancelled draft
    // never resurrects on the next open.
    var episodeNoteDraft by rememberSaveable(item.id) { mutableStateOf("") }
    var episodeRatingDraft by rememberSaveable(item.id) { mutableIntStateOf(0) }
    fun openEpisodeEditor(seasonNo: Int, epNo: Int) {
        val key = episodeKey(seasonNo, epNo)
        episodeNoteDraft = item.episodeNotes[key] ?: ""
        episodeRatingDraft = item.episodeRatings[key] ?: 0
        episodeEditTarget = seasonNo to epNo
    }
    fun closeEpisodeEditor() {
        episodeEditTarget = null
        episodeNoteDraft = ""
        episodeRatingDraft = 0
    }
    var newListOpen by rememberSaveable(item.id) { mutableStateOf(false) }
    var newListName by rememberSaveable(item.id) { mutableStateOf("") }
    // Vetro P1a: share-card draft state (comment + card mode).
    var shareCommentDraft by rememberSaveable(item.id) { mutableStateOf(item.shareComment) }
    var shareMode by rememberSaveable(item.id) { mutableStateOf(ShareCardMode.Full) }
    var sharePreview by remember { mutableStateOf<PreparedShareCard?>(null) }
    var sharePreparing by remember { mutableStateOf(false) }
    var sharePrepareJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var sharePrepareGeneration by remember { mutableStateOf(0) }
    var shareModeMenuOpen by remember { mutableStateOf(false) }
    var sharePopupOpen by rememberSaveable(item.id) { mutableStateOf(false) }
    var reminderPopupOpen by remember { mutableStateOf(false) }
    var episodeSeasonMenuOpen by remember { mutableStateOf(false) }
    var posterPreviewOpen by rememberSaveable(item.id) { mutableStateOf(false) }
    val posterPreviewLabel = stringResource(R.string.poster_preview_open, item.title)
    val posterPreviewCloseLabel = stringResource(R.string.poster_preview_close)
    // Poster on-screen gate (#453): the sheet scrolls, and an off-screen
    // poster must not keep its infinite transition invalidating frames.
    var posterVisible by remember(item.id) { mutableStateOf(true) }
    // Display size: the bottom sheet (and each DropdownMenu inside it)
    // is a separate window at window density, so MainActivity's scaled
    // LocalDensity is captured here and re-provided inside the sheet
    // content, the drag handle, and every menu below.
    val scaledDensity = LocalDensity.current
    var listPopupOpen by rememberSaveable(item.id) { mutableStateOf(false) }
    var collectionPopupOpen by rememberSaveable(item.id) { mutableStateOf(false) }
    var collectionDraft by rememberSaveable(item.id) { mutableStateOf("") }
    var statusMenuOpen by remember { mutableStateOf(false) }
    var linkedSeasonMenuOpen by remember { mutableStateOf(false) }
    var posterLanguageMenuOpen by remember { mutableStateOf(false) }
    val shareScope = rememberCoroutineScope()
    var launchedExternalPlayer by rememberSaveable(item.id) { mutableStateOf(false) }
    var showWatchedPrompt by rememberSaveable(item.id) { mutableStateOf(false) }

    // Arm the watched prompt for [target], then open the player; a
    // failed open disarms it again so the prompt cannot surface on a
    // later, unrelated resume (issue #353).
    fun launchExternalPlayer(target: Pair<Int, Int>?, uri: String, pkg: String?) {
        if (target != null && onSelectEpisode != null) {
            pendingWatchedEpisode = target
            launchedExternalPlayer = true
        } else {
            pendingWatchedEpisode = null
            launchedExternalPlayer = false
            showWatchedPrompt = false
        }
        if (!openVideoUri(context, uri, pkg)) {
            pendingWatchedEpisode = null
            launchedExternalPlayer = false
            showWatchedPrompt = false
        }
    }
    var resumeTick by remember { mutableIntStateOf(0) }
    // Poster motion (#451) only runs in the foreground; the lifecycle
    // observer below flips this on pause/resume.
    var appResumed by remember { mutableStateOf(true) }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val lifecycle = lifecycleOwner?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                appResumed = false
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                appResumed = true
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
    // Re-read on resume so returning from system settings clears the hint.
    val notificationsEnabled = remember(item.reminderEnabled, resumeTick) {
        ReminderScheduler.notificationsEnabled(context)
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
        dragHandle = {
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                SheetDragHandle()
            }
        }
    ) {
        // boundsInRoot() below reports px in the sheet window, and
        // screenHeightDp is in window dp, so convert with the sheet
        // window's own (unscaled) density here — converting with the
        // scaled activity density overestimated the window height at
        // 125% and the poster animation gate never closed.
        val posterWindowHeightPx = with(LocalDensity.current) {
            LocalConfiguration.current.screenHeightDp.dp.toPx()
        }
        CompositionLocalProvider(LocalDensity provides scaledDensity) {
        LiquidSheetHost {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    // Landscape punch-hole: keep content clear of the
                    // cutout instead of the fixed 20dp alone (#386).
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                    )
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
                            modifier = Modifier.size(48.dp),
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
                                .size(48.dp)
                                .themedSurface(RoundedCornerShape(50), p.chip)
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = p.muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Box(Modifier.fillMaxWidth()) {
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
                    // Poster column: tapping the poster opens a large
                    // preview, and the title's rating lives underneath it
                    // so the title column stays compact.
                    Column(Modifier.width(112.dp)) {
                        // Animated poster (#451): slow ken-burns zoom +
                        // parallax drift inside a clipped frame. Gated
                        // by the Look & Feel toggle, Reduce Motion,
                        // foreground state, and the large preview
                        // (which stays static for inspection).
                        Box(
                            Modifier
                                .size(width = 112.dp, height = 144.dp)
                                .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 12.dp))
                                .onGloballyPositioned { coords ->
                                    val rect = coords.boundsInRoot()
                                    posterVisible =
                                        rect.bottom > 0f && rect.top < posterWindowHeightPx
                                }
                                // Hunt4 H: labelled button for TalkBack.
                                .semantics(mergeDescendants = true) {
                                    contentDescription = posterPreviewLabel
                                }
                                .clickable(role = Role.Button) { posterPreviewOpen = true }
                        ) {
                            Poster(
                                item.poster,
                                Modifier
                                    .fillMaxSize()
                                    .animatedPoster(
                                        PosterMotion.shouldAnimate(
                                            enabled = animatedPoster,
                                            reduceMotion = reduceMotion,
                                            resumed = appResumed,
                                            previewOpen = posterPreviewOpen,
                                            visible = posterVisible
                                        )
                                    )
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        PosterRatingStars(
                            rating = item.rating,
                            onRatingChange = onUpdateRating
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            fontSize = 20.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text,
                            modifier = if (onToggleNotificationsMuted != null) {
                                Modifier.padding(end = 44.dp)
                            } else {
                                Modifier
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                Modifier
                                    .themedSurface(RoundedCornerShape(6.dp), if (p.isNeoBrutalist) NeoBrutalistColors.SkyBlue else headerAccent.copy(alpha = 0.25f))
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
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Normal,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else headerAccent
                                )
                            }
                            if (onUpdateStatus != null) {
                                Box {
                                    Row(
                                        Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable(role = Role.Button) { statusMenuOpen = true },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StatusBadge(item.status)
                                        Icon(
                                            Icons.Filled.ArrowDropDown,
                                            contentDescription = stringResource(R.string.change_status),
                                            tint = p.muted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = statusMenuOpen,
                                        onDismissRequest = { statusMenuOpen = false },
                                        shape = themedMenuShape(p),
                                        containerColor = p.popupContainerColor(),
                                        tonalElevation = 0.dp,
                                        shadowElevation = themedMenuShadow(p),
                                        border = themedMenuBorder(p)
                                    ) {
                                        CompositionLocalProvider(
                                            LocalDensity provides scaledDensity
                                        ) {
                                        WatchStatus.entries.forEach { status ->
                                            DropdownMenuItem(
                                                // Hunt4 H: selected state for TalkBack,
                                                // not just the check icon.
                                                modifier = Modifier.semantics {
                                                    selected = status == item.status
                                                },
                                                text = { Text(stringResource(status.labelRes)) },
                                                onClick = {
                                                    onUpdateStatus(status)
                                                    statusMenuOpen = false
                                                },
                                                leadingIcon = if (status == item.status) {
                                                    {
                                                        Icon(
                                                            Icons.Filled.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                } else {
                                                    null
                                                }
                                            )
                                        }
                                        }
                                    }
                                }
                            } else {
                                StatusBadge(item.status)
                            }
                            if (AiringRules.isOngoing(item)) {
                                Box(
                                    Modifier
                                        .themedSurface(RoundedCornerShape(6.dp), p.info.copy(alpha = 0.22f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.filter_ongoing),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.infoForeground
                                    )
                                }
                            }
                        }
                        // AniList linked season (#388): which local season
                        // the per-season AniList entry represents. Shown
                        // for AniList-linked series; tap to change/clear.
                        if (item.type == MediaType.Series &&
                            item.source.equals("AniList", ignoreCase = true) &&
                            item.sourceId.isNotBlank()
                        ) {
                            Box {
                                Row(
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .themedSurface(RoundedCornerShape(6.dp), p.accentSoft)
                                        .then(
                                            if (onUpdateLinkedSeason != null) {
                                                Modifier.clickable(role = Role.Button) {
                                                    linkedSeasonMenuOpen = true
                                                }
                                            } else Modifier
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (item.linkedSeason != null) {
                                            stringResource(
                                                R.string.anilist_linked_season,
                                                item.linkedSeason
                                            )
                                        } else {
                                            stringResource(R.string.anilist_linked_season_unset)
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.accentForeground
                                    )
                                    if (onUpdateLinkedSeason != null) {
                                        Icon(
                                            Icons.Filled.ArrowDropDown,
                                            contentDescription = stringResource(
                                                R.string.anilist_linked_season_change
                                            ),
                                            tint = p.muted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (onUpdateLinkedSeason != null) {
                                    DropdownMenu(
                                        expanded = linkedSeasonMenuOpen,
                                        onDismissRequest = { linkedSeasonMenuOpen = false },
                                        shape = themedMenuShape(p),
                                        containerColor = p.popupContainerColor(),
                                        tonalElevation = 0.dp,
                                        shadowElevation = themedMenuShadow(p),
                                        border = themedMenuBorder(p)
                                    ) {
                                        CompositionLocalProvider(
                                            LocalDensity provides scaledDensity
                                        ) {
                                        item.effectiveSeasons.forEach { s ->
                                            DropdownMenuItem(
                                                modifier = Modifier.semantics {
                                                    selected = s.number == item.linkedSeason
                                                },
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.anilist_linked_season,
                                                            s.number
                                                        )
                                                    )
                                                },
                                                onClick = {
                                                    onUpdateLinkedSeason(s.number)
                                                    linkedSeasonMenuOpen = false
                                                },
                                                leadingIcon = if (s.number == item.linkedSeason) {
                                                    {
                                                        Icon(
                                                            Icons.Filled.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                } else null
                                            )
                                        }
                                        DropdownMenuItem(
                                            modifier = Modifier.semantics {
                                                selected = item.linkedSeason == null
                                            },
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.anilist_linked_season_unset
                                                    )
                                                )
                                            },
                                            onClick = {
                                                onUpdateLinkedSeason(null)
                                                linkedSeasonMenuOpen = false
                                            },
                                            leadingIcon = if (item.linkedSeason == null) {
                                                {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else null
                                        )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        // Poster language (#439): per-title override or
                        // follow the global preference; changing it (or
                        // the refetch action) re-asks the source.
                        if (item.source.isNotBlank() && item.sourceId.isNotBlank() &&
                            onUpdatePosterLanguage != null
                        ) {
                            Box {
                                Row(
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .themedSurface(RoundedCornerShape(6.dp), p.accentSoft)
                                        .clickable(role = Role.Button) {
                                            posterLanguageMenuOpen = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.poster_language_chip,
                                            stringResource(
                                                (item.posterLanguage ?: globalPosterLanguage).labelRes
                                            )
                                        ),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.accentForeground
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = stringResource(
                                            R.string.poster_language_change
                                        ),
                                        tint = p.muted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = posterLanguageMenuOpen,
                                    onDismissRequest = { posterLanguageMenuOpen = false },
                                    shape = themedMenuShape(p),
                                    containerColor = p.popupContainerColor(),
                                    tonalElevation = 0.dp,
                                    shadowElevation = themedMenuShadow(p),
                                    border = themedMenuBorder(p)
                                ) {
                                    CompositionLocalProvider(
                                        LocalDensity provides scaledDensity
                                    ) {
                                    DropdownMenuItem(
                                        modifier = Modifier.semantics {
                                            selected = item.posterLanguage == null
                                        },
                                        text = {
                                            Text(
                                                stringResource(
                                                    R.string.poster_language_follow_global,
                                                    stringResource(globalPosterLanguage.labelRes)
                                                )
                                            )
                                        },
                                        onClick = {
                                            onUpdatePosterLanguage(null)
                                            posterLanguageMenuOpen = false
                                        },
                                        leadingIcon = if (item.posterLanguage == null) {
                                            {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null
                                    )
                                    PosterLanguage.entries.forEach { option ->
                                        DropdownMenuItem(
                                            modifier = Modifier.semantics {
                                                selected = item.posterLanguage == option
                                            },
                                            text = { Text(stringResource(option.labelRes)) },
                                            onClick = {
                                                onUpdatePosterLanguage(option)
                                                posterLanguageMenuOpen = false
                                            },
                                            leadingIcon = if (item.posterLanguage == option) {
                                                {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                    if (onRefetchPoster != null) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.poster_refetch))
                                            },
                                            onClick = {
                                                onRefetchPoster()
                                                posterLanguageMenuOpen = false
                                            }
                                        )
                                    }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        // The alarm pill is 180dp wide while the title
                        // column can be narrower than that on phones with a
                        // large poster. Keep the pill on its own right-aligned
                        // line; a shared Row used to leave the episode label a
                        // few dp and wrap it one character per line.
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                if (item.type == MediaType.Movie) {
                                    stringResource(if (item.watchedEpisodes > 0) R.string.movie_watched else R.string.movie_not_watched)
                                } else {
                                    stringResource(R.string.episode_colon, item.watchedEpisodes, item.totalEpisodes)
                                },
                                fontSize = 12.sp,
                                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                                color = p.text,
                                maxLines = 1
                            )
                            if (item.type == MediaType.Series) {
                                val active = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                                if (active != null) {
                                    Text(
                                        stringResource(R.string.season_format, active.number),
                                        fontSize = 12.sp,
                                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                        color = p.muted
                                    )
                                }
                            }
                            // Release schedule & reminder entry point: the
                            // Alarm reminder button sits in the empty right
                            // side of the title card and opens the reminder
                            // popup. To save space its label alternates
                            // every 3 seconds between the airing countdown
                            // (shown first) and the button's name.
                            if (showScheduleCard(item)) {
                                val headerNow = rememberNow()
                                val headerUntilText = when {
                                    AiringRules.isOngoing(item) ->
                                        ReminderScheduler.timeUntilRelease(
                                            context, item.nextAirAt, headerNow
                                        )
                                    // Month-year/TBA: label, no countdown
                                    // to an invented day.
                                    com.seriee.app.data.ReleaseSchedules
                                        .exactReleaseDate(item) == null ->
                                        ReminderScheduler.formatScheduleLabel(
                                            context, item
                                        )
                                    else -> ReminderScheduler.timeUntilRelease(
                                        context,
                                        com.seriee.app.data.ReleaseSchedules
                                            .exactReleaseDate(item),
                                        headerNow
                                    )
                                }
                                var showAiringLabel by remember(item.id, headerUntilText) {
                                    mutableStateOf(true)
                                }
                                LaunchedEffect(item.id, headerUntilText, reduceMotion) {
                                    // Reduce Motion (issue #363): no label
                                    // rotation, the pill keeps its static name.
                                    if (!reduceMotion && headerUntilText.isNotBlank()) {
                                        while (true) {
                                            delay(3000)
                                            showAiringLabel = !showAiringLabel
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .widthIn(max = 180.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (item.reminderEnabled) p.reminder
                                            else p.reminder.copy(alpha = 0.15f)
                                        )
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) { reminderPopupOpen = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Alarm,
                                        contentDescription = stringResource(R.string.alarm_reminder_button),
                                        tint = if (item.reminderEnabled) contrastOn(p.reminder) else p.reminderForeground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    AnimatedContent(
                                        targetState = if (!reduceMotion && headerUntilText.isNotBlank() && showAiringLabel) {
                                            headerUntilText
                                        } else {
                                            stringResource(R.string.alarm_reminder_button)
                                        },
                                        transitionSpec = {
                                            fadeIn(motionSpecOrSnap(reduceMotion, tween(300))) togetherWith
                                                fadeOut(motionSpecOrSnap(reduceMotion, tween(300)))
                                        },
                                        label = "alarmReminderLabel"
                                    ) { labelText ->
                                        Text(
                                            labelText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (item.reminderEnabled) contrastOn(p.reminder) else p.reminderForeground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        // Share Card entry point: a compact pill stacked
                        // snugly under the Alarm reminder pill, sharing its
                        // width and right edge. The thought bubble and the
                        // style picker live in the share popup it opens.
                        if (onUpdateShareComment != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .widthIn(max = 180.dp)
                                    .fillMaxWidth()
                                    .themedSurface(RoundedCornerShape(50), p.primary)
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { sharePopupOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = null,
                                    tint = p.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.share_card_share),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.onPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Per-title notification mute lives in the header now: a
                // bell overlaid at the card's top-right corner, with a toast
                // confirming the new state on every tap. It is an overlay so
                // it takes no layout space: the title column spans the card's
                // full width and the Alarm reminder pill's right edge lines
                // up with the Share Card pill's.
                if (onToggleNotificationsMuted != null) {
                    val muteToastText = stringResource(
                        if (item.notificationsMuted) R.string.detail_notifications_on
                        else R.string.detail_notifications_muted
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(32.dp)
                            .themedSurface(RoundedCornerShape(50), p.chip)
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
                            tint = if (item.notificationsMuted) p.muted else p.reminderForeground,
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
                            .themedSurface(RoundedCornerShape(12.dp), p.reminder.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.HourglassTop,
                            contentDescription = null,
                            tint = p.reminderForeground,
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

                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    SectionTitle(stringResource(R.string.description_label))
                    // Long descriptions collapse to 4 lines; a More/Less
                    // toggle appears only when the text actually overflows.
                    var descriptionExpanded by remember(item.id, item.description) { mutableStateOf(false) }
                    var descriptionOverflows by remember(item.id, item.description) { mutableStateOf(false) }
                    Text(
                        item.description,
                        fontSize = 12.sp, color = p.text, lineHeight = 17.sp,
                        maxLines = if (descriptionExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!descriptionExpanded) {
                                descriptionOverflows = result.hasVisualOverflow
                            }
                        }
                    )
                    if (descriptionOverflows || descriptionExpanded) {
                        Text(
                            stringResource(
                                if (descriptionExpanded) R.string.description_less else R.string.description_more
                            ),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.primaryForeground,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) {
                                    descriptionExpanded = !descriptionExpanded
                                }
                                .padding(horizontal = 4.dp, vertical = 12.dp)
                        )
                    }
                }

                // Episodes: a chip header (season progress, Add to list,
                // season switcher) above a paged grid of round buttons for
                // the active season; tapping one jumps progress to that
                // episode via onSelectEpisode. The switcher drives the same
                // selectedSeasonIdx state the rest of the sheet uses. Under
                // the header sits the active season's own star rating, and
                // the grid surfaces stored per-episode data: a star marker
                // for a rated episode, a dot for one with a note.
                // Long-pressing a grid button (or the chip under the grid,
                // for the current episode) opens the per-episode editor
                // with that episode's star row and note field.
                if (item.type == MediaType.Series && seasons.isNotEmpty() && onSelectEpisode != null) {
                    val activeSeason = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                    if (activeSeason != null) {
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DetailHeaderChip(
                                text = stringResource(R.string.episodes_section_title) +
                                    " ${activeSeason.currentEp}/${activeSeason.totalEp.coerceAtLeast(1)}"
                            )
                            if (onToggleList != null) {
                                DetailHeaderChip(
                                    text = stringResource(R.string.add_to_list),
                                    icon = Icons.Filled.PlaylistAdd,
                                    onClick = { listPopupOpen = true }
                                )
                            }
                            if (seasons.size > 1) {
                                Box {
                                    DetailHeaderChip(
                                        text = stringResource(R.string.season_format, activeSeason.number) + " \u25BE",
                                        onClick = { episodeSeasonMenuOpen = true }
                                    )
                                    DropdownMenu(
                                        expanded = episodeSeasonMenuOpen,
                                        onDismissRequest = { episodeSeasonMenuOpen = false },
                                        shape = themedMenuShape(p),
                                        containerColor = p.popupContainerColor(),
                                        tonalElevation = 0.dp,
                                        shadowElevation = themedMenuShadow(p),
                                        border = themedMenuBorder(p)
                                    ) {
                                        CompositionLocalProvider(
                                            LocalDensity provides scaledDensity
                                        ) {
                                        seasons.forEachIndexed { idx, sec ->
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.season_format, sec.number)) },
                                                onClick = {
                                                    selectedSeasonIdx = idx
                                                    episodeSeasonMenuOpen = false
                                                }
                                            )
                                        }
                                        }
                                    }
                                }
                            }
                        }
                        // #115: the active season's own star rating, kept
                        // with the season switcher above. Stored per season
                        // (seasonRatings), independent of the title rating.
                        if (onSeasonRating != null) {
                            Spacer(Modifier.height(6.dp))
                            // Stacked (#165): label + stars + word label in
                            // one Row needs ~415dp and squeezed the fifth
                            // star under 48dp on a 360dp phone. The season
                            // label gets its own line and the rating word
                            // sits under the stars.
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    stringResource(R.string.season_rating_label),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.muted
                                )
                                StarRatingBar(
                                    rating = item.seasonRatings[
                                        seasonKey(activeSeason.number)
                                    ] ?: 0,
                                    onRatingChange = { rating ->
                                        onSeasonRating(activeSeason.number, rating)
                                    },
                                    starSize = 20.dp,
                                    labelBelow = true
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // Paged grid: at most 20 episode buttons at a time,
                        // with a < range / total > pager underneath when the
                        // season runs longer. The page first shown is the one
                        // holding the season's current episode.
                        val episodePageSize = 20
                        val totalEp = activeSeason.totalEp
                        val episodePageCount =
                            ((totalEp + episodePageSize - 1) / episodePageSize).coerceAtLeast(1)
                        var episodePage by remember(item.id, activeSeason.number) {
                            mutableIntStateOf(
                                if (activeSeason.currentEp <= 0) {
                                    0
                                } else {
                                    ((activeSeason.currentEp - 1) / episodePageSize)
                                        .coerceIn(0, episodePageCount - 1)
                                }
                            )
                        }
                        val safeEpisodePage = episodePage.coerceIn(0, episodePageCount - 1)
                        val pageFirstEp = safeEpisodePage * episodePageSize + 1
                        val pageLastEp = minOf(pageFirstEp + episodePageSize - 1, totalEp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val airedInSeason = com.seriee.app.data.OngoingSeasonRules
                                .airedCount(item, activeSeason, System.currentTimeMillis())
                            for (ep in pageFirstEp..pageLastEp) {
                                val unaired = ep > airedInSeason
                                val watched = ep <= activeSeason.currentEp
                                val isCurrent = activeSeason.currentEp > 0 && ep == activeSeason.currentEp
                                // #115: stored per-episode data surfaced on
                                // the button itself — a star for a rated
                                // episode, a dot for one carrying a note.
                                val epKey = episodeKey(activeSeason.number, ep)
                                val epRating = item.episodeRatings[epKey] ?: 0
                                val epHasNote = !item.episodeNotes[epKey].isNullOrBlank()
                                // #199: the star/dot markers are visual
                                // only, so the button itself announces
                                // rating/note state to TalkBack.
                                val episodeDesc = buildString {
                                    append(
                                        stringResource(R.string.detail_episode_desc, ep)
                                    )
                                    if (epRating > 0) {
                                        append(", ")
                                        append(
                                            stringResource(
                                                R.string.detail_episode_rated_desc,
                                                epRating
                                            )
                                        )
                                    }
                                    if (epHasNote) {
                                        append(", ")
                                        append(
                                            stringResource(
                                                R.string.detail_episode_noted_desc
                                            )
                                        )
                                    }
                                    if (unaired) {
                                        append(", ")
                                        append(stringResource(R.string.ongoing_not_aired))
                                    }
                                }
                                // #199: grow the circle with the system
                                // font scale so the number + marker row
                                // cannot clip at large fonts (identical
                                // 40/32dp at font scale 1.0).
                                val fontScale = LocalDensity.current.fontScale
                                    .coerceIn(1f, 1.3f)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size((40f * fontScale).dp)
                                        .then(
                                            if (isCurrent) {
                                                Modifier.border(2.dp, p.primaryForeground, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(
                                                ((if (isCurrent) 32f else 40f) *
                                                    fontScale).dp
                                            )
                                            .themedSurface(CircleShape, if (watched) p.primary else p.chip)
                                            .then(
                                                if (!watched) {
                                                    Modifier.border(1.dp, p.border, CircleShape)
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .combinedClickable(
                                                onLongClickLabel = stringResource(
                                                    R.string.detail_episode_edit_action
                                                ),
                                                onLongClick = if (
                                                    onEpisodeRating != null || onEpisodeNote != null
                                                ) {
                                                    {
                                                        openEpisodeEditor(
                                                            activeSeason.number, ep
                                                        )
                                                    }
                                                } else {
                                                    null
                                                },
                                                onClick = {
                                                    // Progressive reveal: unaired
                                                    // episodes cannot be checked.
                                                    if (!unaired) {
                                                        onSelectEpisode?.invoke(activeSeason.number, ep)
                                                    }
                                                }
                                            )
                                            .semantics {
                                                contentDescription = episodeDesc
                                            }
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                if (unaired && item.spoilerGuardUnaired) "?" else "$ep",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (watched) p.onPrimary else p.muted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            if (epRating > 0 || epHasNote) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    if (epRating > 0) {
                                                        Icon(
                                                            Icons.Filled.Star,
                                                            contentDescription = null,
                                                            tint = if (watched) {
                                                                p.onPrimary
                                                            } else {
                                                                p.starForeground
                                                            },
                                                            modifier = Modifier.size(8.dp)
                                                        )
                                                    }
                                                    if (epHasNote) {
                                                        Box(
                                                            Modifier
                                                                .size(4.dp)
                                                                .clip(CircleShape)
                                                                .background(
                                                                    if (watched) {
                                                                        p.onPrimary
                                                                    } else {
                                                                        p.muted
                                                                    }
                                                                )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (totalEp > episodePageSize) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                EpisodePagerButton(
                                    icon = Icons.Filled.ChevronLeft,
                                    enabled = safeEpisodePage > 0,
                                    onClick = { episodePage = safeEpisodePage - 1 }
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "$pageFirstEp\u2013$pageLastEp / $totalEp",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = p.muted
                                )
                                Spacer(Modifier.width(12.dp))
                                EpisodePagerButton(
                                    icon = Icons.Filled.ChevronRight,
                                    enabled = safeEpisodePage < episodePageCount - 1,
                                    onClick = { episodePage = safeEpisodePage + 1 }
                                )
                            }
                        }
                        // F1 + #115: episode editor entry point for the
                        // season's current episode (tap a grid button first
                        // to make another episode current, or long-press a
                        // grid button to edit that one directly). The chip
                        // label gains a check once that episode has a note,
                        // and the note text itself is shown under the chip
                        // so it can be read without opening the editor.
                        if (onEpisodeNote != null &&
                            activeSeason.currentEp in 1..totalEp.coerceAtLeast(1)
                        ) {
                            val noteEp = activeSeason.currentEp
                            val noteText = item.episodeNotes[
                                episodeKey(activeSeason.number, noteEp)
                            ]
                            val hasNote = !noteText.isNullOrBlank()
                            Spacer(Modifier.height(10.dp))
                            DetailHeaderChip(
                                text = stringResource(
                                    if (hasNote) {
                                        R.string.detail_note_saved
                                    } else {
                                        R.string.detail_note_short
                                    }
                                ) + " • S${activeSeason.number}E$noteEp",
                                icon = Icons.Filled.StickyNote2,
                                onClick = {
                                    openEpisodeEditor(activeSeason.number, noteEp)
                                }
                            )
                            if (hasNote) {
                                Text(
                                    noteText!!,
                                    fontSize = 12.sp,
                                    color = p.muted,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (item.type == MediaType.Series && onUpdateOngoing != null) {
                    OngoingSection(
                        item = item,
                        history = watchHistory,
                        now = System.currentTimeMillis(),
                        onUpdate = onUpdateOngoing,
                        onUpdateStatus = onUpdateStatus,
                    )
                }

                // F6: custom lists membership now lives in the Add to
                // list popup, opened from the chip in the Episodes header.
                // Titles without an episodes section (movies) keep a
                // standalone Add to list chip here so lists stay reachable
                // for them too.
                if (onToggleList != null &&
                    !(item.type == MediaType.Series && seasons.isNotEmpty() && onSelectEpisode != null)
                ) {
                    Spacer(Modifier.height(12.dp))
                    DetailHeaderChip(
                        text = stringResource(R.string.add_to_list),
                        icon = Icons.Filled.PlaylistAdd,
                        onClick = { listPopupOpen = true }
                    )
                }

                // Manual franchise/collection assignment (issue #430).
                // Blank keeps automatic grouping; a name pins this title
                // into that collection in the Library collection view.
                if (onSetCollection != null) {
                    Spacer(Modifier.height(12.dp))
                    DetailHeaderChip(
                        text = stringResource(R.string.detail_collection) + ": " +
                            item.collection.ifBlank {
                                stringResource(R.string.detail_collection_none)
                            },
                        icon = Icons.Filled.Collections,
                        onClick = {
                            collectionDraft = item.collection
                            collectionPopupOpen = true
                        }
                    )
                }

                // F1: rewatch counter for completed titles, with a
                // decrement so an accidental tap can be corrected
                // instead of staying on the Receipt share (issue #353).
                if (item.status == WatchStatus.Completed && onAddRewatch != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.detail_rewatch_count, item.rewatchCount),
                            fontSize = 13.sp,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        if (onRemoveRewatch != null) {
                            TextButton(
                                onClick = onRemoveRewatch,
                                enabled = item.rewatchCount > 0
                            ) {
                                Text(stringResource(R.string.detail_rewatch_remove), fontSize = 13.sp)
                            }
                        }
                        TextButton(onClick = onAddRewatch) {
                            Text(stringResource(R.string.detail_rewatch_add), fontSize = 13.sp)
                        }
                    }
                }

                val pending = pendingWatchedEpisode
                if (showWatchedPrompt && pending != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .themedSurface(RoundedCornerShape(10.dp), p.accent.copy(alpha = 0.14f))
                            .padding(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = p.accentForeground,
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
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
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
                            Icon(Icons.Filled.Public, null, tint = p.primaryForeground, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                item.streamUrl,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.primaryForeground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = p.primaryForeground, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                val hasOffline = seasons.any { it.episodes.isNotEmpty() } || item.videoUri.isNotBlank() || item.videoPath.isNotBlank()
                if (hasOffline) {
                    Spacer(Modifier.height(16.dp))
                    DetailHeaderChip(text = stringResource(R.string.offline_player).uppercase())
                    Spacer(Modifier.height(8.dp))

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
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        onClick = { selectedSeasonIdx = idx },
                                        role = Role.Tab,
                                        selected = isSel,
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
                                            .themedSurface(RoundedCornerShape(100.dp), if (isSel) p.primary else p.chip)
                                            // TalkBack (hunt5): announce as a
                                            // selected tab, 48dp target
                                            // (was ~27dp, no role/selected).
                                            .semantics { selected = isSel }
                                            .clickable(role = Role.Tab) {
                                                selectedSeasonIdx = idx
                                            }
                                            .heightIn(min = 48.dp)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            stringResource(R.string.season_format, s.number),
                                            fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                            color = if (isSel) p.onPrimary else p.muted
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
                            // Start at the current episode instead of E1 —
                            // but only when the sheet opens or the season
                            // changes. Keying this effect on currentEp made
                            // the row re-scroll after every episode change
                            // made from inside this very picker.
                            LaunchedEffect(item.id, season.number) {
                                val targetIdx = (season.currentEp - 1).coerceIn(0, (totalEpSafe - 1).coerceAtLeast(0))
                                epListState.scrollToItem(targetIdx)
                            }
                            Text(
                                stringResource(R.string.select_episode_title),
                                fontSize = 11.sp,
                                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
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
                                                    // Play first, mark only via the
                                                    // on-return prompt: tapping a chip
                                                    // must not advance progress
                                                    // pre-watch (issue #353).
                                                    launchExternalPlayer(
                                                        chipWatchedPromptTarget(season.number, season.currentEp, ep),
                                                        file.uri, null
                                                    )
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
                                                        launchExternalPlayer(
                                                            chipWatchedPromptTarget(season.number, season.currentEp, ep),
                                                            file.uri, null
                                                        )
                                                    } else {
                                                        android.widget.Toast.makeText(context, context.getString(R.string.file_not_picked), android.widget.Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                .padding(horizontal = 11.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                "E$ep",
                                                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                                color = if (isCurrent) p.onPrimary else if (file != null) p.text else p.muted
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
                                color = if (p.isNeoBrutalist) p.text else p.primaryForeground,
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
                            color = if (p.isNeoBrutalist) p.text else p.primaryForeground,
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
                    // After an external player closes, offer to mark the
                    // next episode — only when there is an unwatched
                    // target (not at the last episode or for a watched
                    // movie), and a failed open disarms the prompt
                    // (issue #353).
                    val playerPromptTarget: () -> Pair<Int, Int>? = {
                        if (item.type == MediaType.Movie) {
                            playerWatchedPromptTarget(true, 1, item.currentEp, item.totalEp)
                        } else {
                            val season = seasons.getOrNull(safeSeasonIdx) ?: seasons.firstOrNull()
                            season?.let {
                                playerWatchedPromptTarget(false, it.number, it.currentEp, it.totalEp)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerButton("VLC Player", if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.reminder, Modifier.weight(1f)) {
                            launchExternalPlayer(playerPromptTarget(), playUri, VLC_PACKAGE)
                        }
                        PlayerButton("MX Player", if (p.isNeoBrutalist) NeoBrutalistColors.SkyBlue else p.info, Modifier.weight(1f)) {
                            launchExternalPlayer(playerPromptTarget(), playUri, MX_PACKAGE)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PlayerButton(stringResource(R.string.open_with_other_player), if (p.isNeoBrutalist) NeoBrutalistColors.OffWhite else p.muted, Modifier.fillMaxWidth()) {
                        launchExternalPlayer(playerPromptTarget(), playUri, null)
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
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center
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
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center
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
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { confirmDelete = true }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Delete, null, tint = p.dangerForeground, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.delete), fontSize = 12.sp, color = p.dangerForeground)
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
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClick = onEdit)
                                .padding(horizontal = 20.dp, vertical = 11.dp)
                        ) {
                            Text(stringResource(R.string.edit_details), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.onPrimary)
                        }
                    }
                }
            }
        }
        }
    }

    // F1 + #115: per-episode editor — the episode's star rating and note
    // in one dialog. Opened from the chip under the grid (current episode)
    // or by long-pressing any episode grid button. Both fields are drafts
    // until Save, so Cancel leaves the stored values untouched; tapping
    // the selected star again clears the rating (StarRatingBar semantics,
    // and the ViewModel treats 0 / blank as "remove").
    episodeEditTarget?.let { (seasonNo, epNo) ->
        val key = episodeKey(seasonNo, epNo)
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { closeEpisodeEditor() },
            // Themed like the sibling dialogs (share/reminder/list):
            // palette surface + text colours instead of stock Material,
            // so Neo/Cyber/glass don't fall back to a default dialog.
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = {
                Text(stringResource(R.string.detail_episode_editor_title, seasonNo, epNo))
            },
            text = {
                // Scrolls on short landscape screens (#386).
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (onEpisodeRating != null) {
                        Text(
                            stringResource(R.string.detail_episode_your_rating),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.muted
                        )
                        StarRatingBar(
                            rating = episodeRatingDraft,
                            onRatingChange = { episodeRatingDraft = it },
                            starSize = 28.dp,
                            labelBelow = true
                        )
                    }
                    if (onEpisodeNote != null) {
                        if (onEpisodeRating != null) {
                            Spacer(Modifier.height(12.dp))
                        }
                        OutlinedTextField(
                            value = episodeNoteDraft,
                            onValueChange = { episodeNoteDraft = it },
                            label = { Text(stringResource(R.string.detail_note_label)) },
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = p.primary,
                                unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                                focusedTextColor = p.text,
                                unfocusedTextColor = p.text
                            )
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (onEpisodeRating != null &&
                        episodeRatingDraft != (item.episodeRatings[key] ?: 0)
                    ) {
                        onEpisodeRating(seasonNo, epNo, episodeRatingDraft)
                    }
                    // #199: like the rating, only save the note when it
                    // actually changed — an unchanged Save must not trigger
                    // a full library commit. The ViewModel trims on save,
                    // so compare trimmed text.
                    if (episodeNoteDraft.trim() != (item.episodeNotes[key] ?: "").trim()) {
                        onEpisodeNote?.invoke(seasonNo, epNo, episodeNoteDraft)
                    }
                    closeEpisodeEditor()
                }) { Text(stringResource(R.string.save), color = p.primaryForeground) }
            },
            dismissButton = {
                TextButton(onClick = { closeEpisodeEditor() }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Share-card skeleton (issue #536): visible from the Share Card tap
    // until the rendered preview lands — previously sharePreparing only
    // disabled a button inside the popup that had just closed, so the
    // render looked like a dead tap. Cancel stops the preparation.
    if (sharePreparing && sharePreview == null) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = {
                sharePrepareGeneration++
                sharePrepareJob?.cancel()
                sharePreparing = false
            },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.share_card_preview)) },
            text = {
                ShareCardSkeleton(
                    label = stringResource(R.string.loading_share_card_preparing)
                )
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    sharePrepareGeneration++
                    sharePrepareJob?.cancel()
                    sharePreparing = false
                }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Share-card preview: the exact rendered card + caption before sharing.
    sharePreview?.let { prepared ->
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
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
                    // Keep the preview open on failure so the user can
                    // retry instead of losing the prepared card (#347).
                    if (sharePreparedCard(context, prepared)) {
                        sharePreview = null
                    } else {
                        Toast.makeText(
                            context, R.string.share_card_failed, Toast.LENGTH_LONG
                        ).show()
                    }
                }) { Text(stringResource(R.string.share_card_share)) }
            },
            dismissButton = {
                TextButton(onClick = { sharePreview = null }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Share popup: the thought bubble and the style picker, opened from
    // the Share button in the title card. Save persists the comment draft;
    // Share Card persists it too, closes the popup and prepares the card
    // preview exactly like the old inline section did.
    if (sharePopupOpen && onUpdateShareComment != null) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { sharePopupOpen = false },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.vetro_section_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = shareCommentDraft,
                        onValueChange = { if (it.length <= 52) shareCommentDraft = it },
                        label = { Text(stringResource(R.string.share_card_comment_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.primaryForeground,
                            unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text
                        )
                    )
                    Spacer(Modifier.height(10.dp))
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
                            onDismissRequest = { shareModeMenuOpen = false },
                            shape = themedMenuShape(p),
                            containerColor = p.popupContainerColor(),
                            tonalElevation = 0.dp,
                            shadowElevation = themedMenuShadow(p),
                            border = themedMenuBorder(p)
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateShareComment(shareCommentDraft)
                        val snapshot = item.copy(
                            shareComment = shareCommentDraft.trim().take(52)
                        )
                        sharePopupOpen = false
                        sharePreparing = true
                        val generation = ++sharePrepareGeneration
                        sharePrepareJob = shareScope.launch {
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
                                // The popup already closed, so a log line
                                // alone looks like nothing happened (#347).
                                Toast.makeText(
                                    context, R.string.share_card_failed, Toast.LENGTH_LONG
                                ).show()
                            } finally {
                                // A cancelled preparation finishing late
                                // must not hide a newer one's skeleton.
                                if (generation == sharePrepareGeneration) {
                                    sharePreparing = false
                                }
                            }
                        }
                    },
                    enabled = !sharePreparing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.primary,
                        contentColor = p.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.share_card_share), fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onUpdateShareComment(shareCommentDraft)
                        sharePopupOpen = false
                    }
                ) {
                    Text(stringResource(R.string.save), fontSize = 12.sp)
                }
            }
        )
    }

    // Release schedule & reminder popup: opened from the Alarm
    // reminder button in the title card. It holds the old schedule
    // card's content — alarm state, the release-date row, the alarm
    // and test buttons and the exact-alarm permission hint — minus
    // the airing chip, which now shows in the header under the button.
    if (reminderPopupOpen && showScheduleCard(item)) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { reminderPopupOpen = false },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.schedule_and_reminder)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (item.reminderEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                            contentDescription = null,
                            tint = when {
                                p.isNeoBrutalist -> p.text
                                item.reminderEnabled -> p.reminderForeground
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
                                item.reminderEnabled -> p.reminderForeground
                                else -> p.muted
                            }
                        )
                    }

                    if (AiringRules.isOngoing(item)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(10.dp), p.chip)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.CalendarMonth,
                                contentDescription = stringResource(R.string.calendar),
                                tint = p.reminderForeground,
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
                                        ReminderScheduler.formatScheduleLabel(context, item),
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
                                .themedSurface(RoundedCornerShape(10.dp), p.chip)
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
                                tint = p.reminderForeground,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ReminderScheduler.formatScheduleLabel(context, item),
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
                                tint = p.reminderForeground,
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
                                        .themedSurface(RoundedCornerShape(10.dp), if (item.reminderEnabled) p.chip else p.reminder.copy(alpha = 0.2f))
                                        .clickable(onClick = onToggleReminder)
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (item.reminderEnabled) stringResource(R.string.turn_off_alarm) else stringResource(R.string.turn_on_alarm),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (item.reminderEnabled) p.muted else p.reminderForeground
                                    )
                                }
                            }
                        }
                        if (onTestReminder != null) {
                            if (p.isNeoBrutalist) {
                                NeoBrutalistBox(
                                    onClick = {
                                        val sent = onTestReminder()
                                        android.widget.Toast.makeText(context, context.getString(if (sent) R.string.notification_sent else R.string.notification_send_failed), android.widget.Toast.LENGTH_SHORT).show()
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
                                        .themedSurface(RoundedCornerShape(10.dp), p.primary.copy(alpha = 0.18f))
                                        .clickable {
                                            val sent = onTestReminder()
                                            android.widget.Toast.makeText(context, context.getString(if (sent) R.string.notification_sent else R.string.notification_send_failed), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        stringResource(R.string.test_alarm_now),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.primaryForeground
                                    )
                                }
                            }
                        }
                    }

                    if (item.reminderEnabled && !notificationsEnabled) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(8.dp), p.warning.copy(alpha = 0.16f))
                                .padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = p.warningForeground,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.notifications_disabled_hint),
                                    fontSize = 12.sp,
                                    color = p.text,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 16.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .themedSurface(RoundedCornerShape(8.dp), p.chip)
                                    .clickable(role = Role.Button) {
                                        ReminderScheduler.openNotificationSettings(context)
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    stringResource(R.string.open_notification_settings),
                                    color = p.text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (item.reminderEnabled && !hasExactAlarmPermission) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .themedSurface(RoundedCornerShape(8.dp), p.warning.copy(alpha = 0.16f))
                                .padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = p.warningForeground,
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
                                    .themedSurface(RoundedCornerShape(8.dp), p.chip)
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
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { reminderPopupOpen = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Poster preview: tapping the header poster shows it large; tap
    // the image or the close button (or press back) to dismiss.
    if (posterPreviewOpen) {
        Dialog(onDismissRequest = { posterPreviewOpen = false }) {
            // Cap by height too: in landscape a width-only poster grows
            // past the screen and takes the close button with it (#367).
            val posterMaxHeight =
                (LocalConfiguration.current.screenHeightDp * 0.85f).dp
            Box(
                Modifier
                    .fillMaxWidth(0.92f)
                    .heightIn(max = posterMaxHeight),
                contentAlignment = Alignment.Center
            ) {
                Poster(
                    item.poster,
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = posterMaxHeight)
                        .aspectRatio(0.7f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = posterPreviewCloseLabel
                        }
                        .clickable(role = Role.Button) { posterPreviewOpen = false }
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(48.dp)
                        .themedSurface(RoundedCornerShape(50), p.chip)
                        .semantics(mergeDescendants = true) {
                            contentDescription = posterPreviewCloseLabel
                        }
                        .clickable(role = Role.Button) { posterPreviewOpen = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        tint = p.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    // Add to list popup: one row per custom list, checked when this
    // title belongs to it; tapping toggles membership with the same
    // callback the old My Lists chips used. The "+ New" row hands over
    // to the existing create-list dialog below.
    if (listPopupOpen && onToggleList != null) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { listPopupOpen = false },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.detail_my_lists)) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    (allListNames + item.lists).distinctBy { it.lowercase() }.forEach { name ->
                        val isMember = item.lists.any { it.equals(name, ignoreCase = true) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .heightIn(min = 48.dp)
                                .toggleable(value = isMember, role = Role.Checkbox) { onToggleList?.invoke(name) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text(
                                name,
                                fontSize = 13.sp,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            if (isMember) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = p.primaryForeground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                listPopupOpen = false
                                newListName = ""
                                newListOpen = true
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Text(
                            stringResource(R.string.detail_new_list_short),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.primaryForeground
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { listPopupOpen = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    // Manual collection assignment (issue #430): pick an existing
    // collection, type a new franchise name, or clear back to automatic.
    if (collectionPopupOpen && onSetCollection != null) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = { collectionPopupOpen = false },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.detail_collection)) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = collectionDraft,
                        onValueChange = { collectionDraft = it },
                        label = { Text(stringResource(R.string.detail_collection_hint)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.primary,
                            unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text
                        )
                    )
                    (allCollectionNames + item.collection)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinctBy { it.lowercase() }
                        .forEach { name ->
                            val isCurrent = item.collection.equals(name, ignoreCase = true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onSetCollection.invoke(name)
                                        collectionPopupOpen = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    name,
                                    fontSize = 13.sp,
                                    color = p.text,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = p.primaryForeground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    if (item.collection.isNotBlank()) {
                        TextButton(onClick = {
                            onSetCollection.invoke("")
                            collectionPopupOpen = false
                        }) {
                            Text(
                                stringResource(R.string.detail_collection_clear),
                                color = p.primaryForeground
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = collectionDraft.isNotBlank(),
                    onClick = {
                        onSetCollection.invoke(collectionDraft)
                        collectionPopupOpen = false
                    }
                ) { Text(stringResource(R.string.save), color = p.primaryForeground) }
            },
            dismissButton = {
                TextButton(onClick = { collectionPopupOpen = false }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // F6: create a new custom list and add this title to it.
    if (newListOpen) {
        AlertDialog(
            shape = themedMenuShape(p),
            tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
            onDismissRequest = {
                newListOpen = false
                newListName = ""
            },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.muted,
            title = { Text(stringResource(R.string.detail_new_list_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newListName,
                        onValueChange = { newListName = it },
                        label = { Text(stringResource(R.string.detail_list_name_label)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.primary,
                            unfocusedBorderColor = p.muted.copy(alpha = 0.5f),
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text
                        )
                    )
                    // Creating a list whose name already exists must never
                    // toggle this title OUT of it (issue #278).
                    val trimmedName = newListName.trim()
                    val alreadyMember = trimmedName.isNotEmpty() &&
                        item.lists.any { it.equals(trimmedName, ignoreCase = true) }
                    val listExists = trimmedName.isNotEmpty() &&
                        (allListNames + item.lists).any { it.equals(trimmedName, ignoreCase = true) }
                    if (alreadyMember) {
                        Text(
                            stringResource(R.string.detail_list_already_member),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    } else if (listExists) {
                        Text(
                            stringResource(R.string.detail_list_exists_add),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                }
            },
            confirmButton = {
                val trimmedName = newListName.trim()
                val alreadyMember = trimmedName.isNotEmpty() &&
                    item.lists.any { it.equals(trimmedName, ignoreCase = true) }
                TextButton(
                    enabled = trimmedName.isNotEmpty() && !alreadyMember,
                    onClick = {
                        onToggleList?.invoke(trimmedName)
                        newListOpen = false
                        newListName = ""
                    }
                ) { Text(stringResource(R.string.detail_create), color = p.primaryForeground) }
            },
            dismissButton = {
                TextButton(onClick = {
                    newListOpen = false
                    newListName = ""
                }) { Text(stringResource(R.string.cancel), color = p.muted) }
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
                shape = themedMenuShape(p),
                tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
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
                    }) { Text(stringResource(R.string.delete), color = p.dangerForeground) }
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
        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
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
private fun DetailHeaderChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    // Clickable chips get a 48dp hit height around the 36dp face (#186);
    // display-only chips keep their compact height.
    Box(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(36.dp)
            .themedSurface(RoundedCornerShape(50), p.chip)
            .padding(horizontal = 14.dp)
      ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = p.text,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.text,
            maxLines = 1
        )
      }
    }
}

@Composable
private fun EpisodePagerButton(
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .themedSurface(CircleShape, p.chip)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) p.text else p.muted,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Rating stars for the detail header's poster column. Unlike the shared
 * StarRatingBar, the five stars span exactly the poster's 112.dp width —
 * the first and last stars sit flush with the poster's edges — and the
 * rating label is centred beneath them, using the stars as the centre
 * reference. Star visuals and tap behaviour replicate StarRatingBar.
 */
@Composable
private fun PosterRatingStars(
    rating: Int,
    onRatingChange: ((Int) -> Unit)? = null
) {
    val p = LocalPalette.current
    val labelText = when (rating) {
        5 -> stringResource(R.string.rating_masterpiece)
        4 -> stringResource(R.string.rating_great)
        3 -> stringResource(R.string.rating_good)
        2 -> stringResource(R.string.rating_okay)
        1 -> stringResource(R.string.rating_poor)
        else -> stringResource(R.string.rating_none)
    }
    val labelColor = if (p.isNeoBrutalist) p.text else if (rating > 0) p.star else p.muted

    Column(Modifier.width(112.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (i in 1..5) {
                val isFilled = i <= rating
                val starDescription = stringResource(R.string.rating_content_desc, i, 5)
                // The tap target takes an equal share of the poster's width
                // and the full 48.dp height; the 20x28.dp visual star stays
                // flush with the poster's edges (first star left, last star
                // right), exactly as before.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable(enabled = onRatingChange != null) {
                            if (onRatingChange != null) {
                                onRatingChange(if (rating == i) 0 else i)
                            }
                        }
                        .semantics { contentDescription = starDescription },
                    contentAlignment = when (i) {
                        1 -> Alignment.CenterStart
                        5 -> Alignment.CenterEnd
                        else -> Alignment.Center
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 20.dp, height = 28.dp)
                            .clip(if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else CircleShape)
                            .then(
                                if (p.isNeoBrutalist && isFilled) {
                                    Modifier
                                        .background(NeoBrutalistColors.Yellow)
                                        .border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFilled) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                            tint = if (isFilled) {
                                if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.star
                            } else {
                                p.muted.copy(alpha = 0.45f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = labelText,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontSize = 12.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

