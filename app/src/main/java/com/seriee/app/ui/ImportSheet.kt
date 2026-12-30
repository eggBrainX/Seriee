package com.seriee.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.ImportMode
import com.seriee.app.data.ImportPhase
import com.seriee.app.data.ImportSource

internal fun normalizeImportUsername(raw: String): String = raw.trim()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    onViewLibrary: () -> Unit
) {
    val p = LocalPalette.current
    val state = vm.importState
    val context = LocalContext.current
    var username by rememberSaveable { mutableStateOf("") }
    var localErrorRes by remember { mutableStateOf<Int?>(null) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    var showScreenshotImport by rememberSaveable { mutableStateOf(false) }
    val applying = state.phase == ImportPhase.Applying
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Swipe-to-dismiss is refused while an apply runs: cancel is
        // explicit (and only offered before the commit point), never a
        // silent side effect of closing the sheet (loading audit A6).
        confirmValueChange = { target ->
            target != androidx.compose.material3.SheetValue.Hidden || !applying
        }
    )
    // Applying disables the same controls fetching does.
    val loading = state.phase == ImportPhase.Loading || applying

    fun close() {
        if (applying) return
        vm.dismissImport()
        onDismiss()
    }

    // Begin once per sheet opening: LaunchedEffect(Unit) reruns after
    // rotation/recreation and would wipe an in-progress preview (#365).
    // The saveable flag survives recreation but resets when the sheet
    // leaves composition for good.
    var importStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!importStarted) {
            importStarted = true
            vm.beginImport()
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !loading) {
            // Real display name (lastPathSegment is a numeric doc id on
            // many providers, which hides e.g. Letterboxd "watchlist").
            val name = displayName(context, uri)
                ?: uri.lastPathSegment?.substringAfterLast('/') ?: "import"
            localErrorRes = null
            vm.loadImportFile(context, uri, name)
        }
    }

    if (confirmReplace) {
        val replaceMessage = stringResource(
            R.string.import_replace_confirm_message, vm.items.size
        ) + if (state.preview?.truncated == true) {
            "\n\n" + stringResource(R.string.import_replace_truncated_warning)
        } else ""
        if (p.isNeoBrutalist) {
            NeoBrutalistConfirmDialog(
                title = stringResource(R.string.import_replace_confirm_title),
                message = replaceMessage,
                confirmLabel = stringResource(R.string.import_replace_confirm),
                dismissLabel = stringResource(R.string.cancel),
                confirmColor = NeoBrutalistColors.CoralRed,
                onConfirm = {
                    confirmReplace = false
                    vm.applyImport()
                },
                onDismiss = { confirmReplace = false }
            )
        } else {
            AlertDialog(
                shape = themedMenuShape(p),
                tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                onDismissRequest = { confirmReplace = false },
                title = { Text(stringResource(R.string.import_replace_confirm_title)) },
                text = { Text(replaceMessage) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmReplace = false
                        vm.applyImport()
                    }) {
                        Text(stringResource(R.string.import_replace_confirm), color = p.dangerForeground)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmReplace = false }) {
                        Text(stringResource(R.string.cancel), color = p.muted)
                    }
                },
                containerColor = p.popupContainerColor(),
                titleContentColor = p.text,
                textContentColor = p.muted
            )
        }
    }

    if (showScreenshotImport) {
        ScreenshotImportDialog(
            vm = vm,
            onDismiss = { showScreenshotImport = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = if (p.isGlass) p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f) else p.surface,
        tonalElevation = if (p.isNeoBrutalist) 0.dp else BottomSheetDefaults.Elevation,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
    ) {
        ProvideUiScaleDensity {
        LiquidSheetHost {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    // Landscape side cutout (issue #189).
                    .padding(
                        start = 20.dp + displayCutoutStartPadding(),
                        end = 20.dp + displayCutoutEndPadding()
                    )
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 12.dp))
                            .background(if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.accentSoft)
                            .then(
                                if (p.isNeoBrutalist) {
                                    Modifier.border(2.dp, p.border, RoundedCornerShape(6.dp))
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.CloudDownload,
                            null,
                            tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.accentForeground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.import_title),
                            fontSize = 18.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text
                        )
                        Text(
                            stringResource(R.string.import_subtitle),
                            fontSize = 11.sp,
                            color = p.muted
                        )
                    }
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { close() },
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
                                stringResource(R.string.close),
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { close() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, stringResource(R.string.close), tint = p.muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Read from image: a big themed tile (the old bare
                // text link was easy to miss), on-device OCR of
                // posters/screenshots, batch queue included.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (loading) 0.5f else 1f)
                        .themedSurface(RoundedCornerShape(16.dp), p.chip)
                        .clickable(enabled = !loading, role = Role.Button) {
                            showScreenshotImport = true
                        }
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.ImageSearch,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(28.dp)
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

                // Two rows of two: four labels in one segmented row
                // would clip "MyAnimeList" at larger display sizes.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SegmentedTabs(
                        labels = listOf(
                            stringResource(R.string.import_source_anilist),
                            stringResource(R.string.import_source_mal)
                        ),
                        selected = when (state.source) {
                            ImportSource.AniList -> 0
                            ImportSource.MyAnimeList -> 1
                            else -> -1
                        },
                        modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                        onSelect = {
                            if (loading) return@SegmentedTabs
                            localErrorRes = null
                            vm.setImportSource(
                                if (it == 0) ImportSource.AniList else ImportSource.MyAnimeList
                            )
                        }
                    )
                    SegmentedTabs(
                        labels = listOf(
                            stringResource(R.string.import_source_trakt),
                            stringResource(R.string.import_source_simkl)
                        ),
                        selected = when (state.source) {
                            ImportSource.Trakt -> 0
                            ImportSource.Simkl -> 1
                            else -> -1
                        },
                        modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                        onSelect = {
                            if (loading) return@SegmentedTabs
                            localErrorRes = null
                            vm.setImportSource(
                                if (it == 0) ImportSource.Trakt else ImportSource.Simkl
                            )
                        }
                    )
                    SegmentedTabs(
                        labels = listOf(
                            stringResource(R.string.import_source_letterboxd),
                            stringResource(R.string.import_source_imdb),
                            stringResource(R.string.import_source_mdl)
                        ),
                        selected = when (state.source) {
                            ImportSource.Letterboxd -> 0
                            ImportSource.IMDb -> 1
                            ImportSource.MyDramaList -> 2
                            else -> -1
                        },
                        modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                        onSelect = {
                            if (loading) return@SegmentedTabs
                            localErrorRes = null
                            vm.setImportSource(
                                when (it) {
                                    0 -> ImportSource.Letterboxd
                                    1 -> ImportSource.IMDb
                                    else -> ImportSource.MyDramaList
                                }
                            )
                        }
                    )
                }

                // Merge / replace
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RadioCard(
                        title = stringResource(R.string.import_mode_merge),
                        subtitle = stringResource(R.string.import_mode_merge_desc),
                        selected = state.mode == ImportMode.Merge,
                        modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                        onClick = { if (!loading) vm.setImportMode(ImportMode.Merge) }
                    )
                    RadioCard(
                        title = stringResource(R.string.import_mode_replace),
                        subtitle = stringResource(R.string.import_mode_replace_desc),
                        selected = state.mode == ImportMode.Replace,
                        modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                        onClick = { if (!loading) vm.setImportMode(ImportMode.Replace) }
                    )
                }

                HorizontalDivider(
                    thickness = if (p.isNeoBrutalist) 2.dp else 1.dp,
                    color = p.border
                )

                when (state.phase) {
                    ImportPhase.Done -> ResultBlock(vm, onViewLibrary, { close() })

                    else -> {
                        if (state.source == ImportSource.AniList || state.source == ImportSource.Trakt) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(
                                        if (state.source == ImportSource.Trakt) {
                                            R.string.import_trakt_username
                                        } else {
                                            R.string.import_anilist_username
                                        }
                                    ),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = FontWeight.Bold,
                                    color = p.muted
                                )
                                SField(
                                    value = username,
                                    onChange = {
                                        username = it
                                        localErrorRes = null
                                    },
                                    placeholder = stringResource(R.string.import_anilist_hint),
                                    label = stringResource(
                                        if (state.source == ImportSource.Trakt) {
                                            R.string.import_trakt_username
                                        } else {
                                            R.string.import_anilist_username
                                        }
                                    ),
                                    enabled = !loading,
                                    autoCorrect = false
                                )
                                Text(
                                    stringResource(
                                        if (state.source == ImportSource.Trakt) {
                                            R.string.import_trakt_privacy
                                        } else {
                                            R.string.import_anilist_privacy
                                        }
                                    ),
                                    fontSize = 10.sp,
                                    color = p.muted,
                                    lineHeight = 14.sp
                                )
                            }
                        } else if (state.source == ImportSource.Simkl) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.Info, null, tint = p.muted, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    stringResource(R.string.import_simkl_help),
                                    fontSize = 10.sp,
                                    color = p.muted,
                                    lineHeight = 14.sp
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SecondaryButton(
                                    text = stringResource(
                                        when (state.source) {
                                            ImportSource.Letterboxd -> R.string.import_letterboxd_pick
                                            ImportSource.IMDb -> R.string.import_imdb_pick
                                            ImportSource.MyDramaList -> R.string.import_mdl_pick
                                            else -> R.string.import_mal_pick
                                        }
                                    ),
                                    modifier = Modifier.alpha(if (loading) 0.5f else 1f),
                                    onClick = { if (!loading) filePicker.launch(arrayOf("*/*")) }
                                )
                                if (state.fileName.isNotBlank()) {
                                    Text(
                                        stringResource(R.string.import_mal_selected, state.fileName),
                                        fontSize = 11.sp,
                                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                        fontWeight = FontWeight.Bold,
                                        color = p.successForeground
                                    )
                                }
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Filled.Info, null, tint = p.muted, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        stringResource(
                                            when (state.source) {
                                                ImportSource.Letterboxd -> R.string.import_letterboxd_help
                                                ImportSource.IMDb -> R.string.import_imdb_help
                                                ImportSource.MyDramaList -> R.string.import_mdl_help
                                                else -> R.string.import_mal_help
                                            }
                                        ),
                                        fontSize = 10.sp,
                                        color = p.muted,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = state.phase == ImportPhase.Loading,
                            enter = fadeIn(motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.EaseOutExpo))) +
                                expandVertically(motionSpec(tween(SerieeMotion.standard, easing = SerieeMotion.EaseOutExpo))),
                            exit = fadeOut(motionSpec(tween(SerieeMotion.quick))) +
                                shrinkVertically(motionSpec(tween(SerieeMotion.quick)))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (p.isNeoBrutalist) {
                                    NeoBrutalistIndeterminateProgressBar(
                                        modifier = Modifier.fillMaxWidth(),
                                        fillColor = p.primary,
                                        trackColor = p.chip
                                    )
                                } else if (p.isCyber) {
                                    CyberIndeterminateProgressBar(
                                        modifier = Modifier.fillMaxWidth(),
                                        fillColor = p.primary,
                                        trackColor = p.chip
                                    )
                                } else {
                                    SerieeLinearProgress(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(50)),
                                        color = p.primaryForeground,
                                        trackColor = p.chip
                                    )
                                }
                                Text(
                                    stringResource(R.string.import_loading),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                    color = p.muted
                                )
                            }
                        }

                        if (applying) {
                            // Apply progress (loading audit A6): real
                            // entry percent from the IO apply, a safe
                            // cancel before the commit point, and an
                            // honest no-cancel note after it.
                            LoadingProgressCard {
                                Text(
                                    stringResource(R.string.import_applying),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                                LoadingProgressBar(
                                    fraction = if (state.applyTotal > 0) {
                                        state.applyDone.toFloat() /
                                            state.applyTotal.toFloat()
                                    } else {
                                        null
                                    }
                                )
                                if (state.applyTotal > 0) {
                                    Text(
                                        stringResource(
                                            R.string.import_apply_progress,
                                            state.applyDone * 100 /
                                                state.applyTotal,
                                            state.applyDone,
                                            state.applyTotal
                                        ),
                                        fontSize = 11.sp,
                                        color = p.muted,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        }
                                    )
                                }
                                if (state.applyCommitting) {
                                    Text(
                                        stringResource(
                                            R.string.import_apply_finishing
                                        ),
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                } else {
                                    SecondaryButton(
                                        text = stringResource(R.string.cancel),
                                        onClick = { vm.cancelImportApply() }
                                    )
                                }
                            }
                        }

                        val localError = localErrorRes
                        if (localError != null) {
                            Text(
                                stringResource(localError),
                                fontSize = 11.sp,
                                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                color = p.dangerForeground
                            )
                        }
                        state.error?.let { error ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(if (p.isNeoBrutalist) RoundedCornerShape(2.dp) else CircleShape)
                                        .background(p.danger)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(error.messageRes),
                                    fontSize = 11.sp,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                    color = p.dangerForeground
                                )
                            }
                        }

                        val preview = state.preview
                        if (preview != null) {
                            val previewModifier = if (p.isNeoBrutalist) {
                                Modifier
                                    .fillMaxWidth()
                                    .neoBrutalist(
                                        backgroundColor = NeoBrutalistColors.SkyBlue,
                                        borderColor = p.border,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = 2.dp,
                                        shadowOffset = 4.dp,
                                        cornerRadius = 8.dp
                                    )
                                    .padding(12.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(
                                        shape = SerieeShape.field,
                                        tint = p.card,
                                        blurRadius = 12.dp,
                                        refractionHeight = 8.dp,
                                        refractionAmount = 14.dp,
                                        chromaticAberration = false
                                    )
                                    .padding(12.dp)
                            }
                            Column(
                                previewModifier,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.import_preview_title),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.text
                                )
                                Text(
                                    stringResource(
                                        R.string.import_preview_counts,
                                        preview.total,
                                        preview.seriesCount,
                                        preview.movieCount
                                    ),
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.muted
                                )
                                Text(
                                    // Replace counts are not merge counts:
                                    // say what will actually happen.
                                    if (state.mode == ImportMode.Replace) {
                                        stringResource(
                                            R.string.import_preview_replace_breakdown,
                                            preview.total,
                                            preview.currentCount
                                        )
                                    } else {
                                        stringResource(
                                            R.string.import_preview_breakdown,
                                            preview.newCount,
                                            preview.updatedCount,
                                            preview.unchangedCount
                                        )
                                    },
                                    fontSize = 11.sp,
                                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                                    color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.successForeground
                                )
                                if (preview.truncated) {
                                    Text(
                                        stringResource(R.string.import_preview_truncated),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.dangerForeground
                                    )
                                }
                            }

                            SecondaryButton(
                                enabled = !applying,
                                text = stringResource(
                                    when (state.source) {
                                        ImportSource.MyAnimeList ->
                                            R.string.import_mal_pick_another
                                        ImportSource.AniList,
                                        ImportSource.Trakt,
                                        ImportSource.Simkl ->
                                            R.string.import_fetch_again
                                        else ->
                                            R.string.import_file_pick_another
                                    }
                                ),
                                onClick = {
                                    when (state.source) {
                                        ImportSource.AniList, ImportSource.Trakt -> {
                                            val name = normalizeImportUsername(username)
                                            if (name.isEmpty()) {
                                                localErrorRes = R.string.import_username_required
                                            } else {
                                                localErrorRes = null
                                                username = name
                                                if (state.source == ImportSource.Trakt) {
                                                    vm.fetchTrakt(name)
                                                } else {
                                                    vm.fetchAniList(name)
                                                }
                                            }
                                        }
                                        ImportSource.Simkl -> vm.fetchSimkl()
                                        ImportSource.MyAnimeList,
                                        ImportSource.Letterboxd,
                                        ImportSource.IMDb,
                                        ImportSource.MyDramaList ->
                                            filePicker.launch(arrayOf("*/*"))
                                    }
                                }
                            )
                            SecondaryButton(
                                enabled = !applying,
                                text = stringResource(R.string.import_start_over),
                                onClick = {
                                    localErrorRes = null
                                    vm.setImportSource(state.source)
                                }
                            )
                            PrimaryButton(
                                text = if (applying) {
                                    stringResource(R.string.import_applying)
                                } else {
                                    stringResource(
                                        R.string.import_import_button, preview.total
                                    )
                                },
                                enabled = !applying,
                                gradient = true,
                                onClick = {
                                    if (state.mode == ImportMode.Replace) confirmReplace = true
                                    else vm.applyImport()
                                }
                            )
                        } else {
                            val action = {
                                when (state.source) {
                                    ImportSource.AniList, ImportSource.Trakt -> {
                                        val name = normalizeImportUsername(username)
                                        if (name.isEmpty()) {
                                            localErrorRes = R.string.import_username_required
                                        } else {
                                            localErrorRes = null
                                            username = name
                                            if (state.source == ImportSource.Trakt) {
                                                vm.fetchTrakt(name)
                                            } else {
                                                vm.fetchAniList(name)
                                            }
                                        }
                                    }
                                    ImportSource.Simkl -> {
                                        localErrorRes = null
                                        vm.fetchSimkl()
                                    }
                                    ImportSource.MyAnimeList,
                                    ImportSource.Letterboxd,
                                    ImportSource.IMDb,
                                    ImportSource.MyDramaList -> {
                                        localErrorRes = null
                                        filePicker.launch(arrayOf("*/*"))
                                    }
                                }
                                Unit
                            }
                            PrimaryButton(
                                text = when (state.source) {
                                    ImportSource.MyAnimeList ->
                                        stringResource(R.string.import_mal_pick)
                                    ImportSource.Letterboxd ->
                                        stringResource(R.string.import_letterboxd_pick)
                                    ImportSource.IMDb ->
                                        stringResource(R.string.import_imdb_pick)
                                    ImportSource.MyDramaList ->
                                        stringResource(R.string.import_mdl_pick)
                                    else ->
                                        stringResource(R.string.import_fetch)
                                },
                                enabled = state.phase != ImportPhase.Loading,
                                onClick = action
                            )
                            if (state.phase == ImportPhase.Loading) {
                                SecondaryButton(
                                    text = stringResource(R.string.cancel),
                                    onClick = { close() }
                                )
                            }
                        }
                    }
                }
            }
        }
}
    }
}

@Composable
private fun ResultBlock(
    vm: SerieeViewModel,
    onViewLibrary: () -> Unit,
    onDone: () -> Unit
) {
    val p = LocalPalette.current
    val result = vm.importState.result ?: return
    val resultModifier = if (p.isNeoBrutalist) {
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
            .padding(16.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = SerieeShape.card,
                tint = p.card,
                blurRadius = 12.dp,
                refractionHeight = 8.dp,
                refractionAmount = 14.dp,
                chromaticAberration = false
            )
            .padding(16.dp)
    }
    Column(
        resultModifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else CircleShape)
                    .background(if (p.isNeoBrutalist) NeoBrutalistColors.Mint else p.success.copy(alpha = 0.16f))
                    .then(
                        if (p.isNeoBrutalist) {
                            Modifier.border(2.dp, p.border, RoundedCornerShape(6.dp))
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check,
                    null,
                    tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.successForeground,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.import_result_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.text
            )
        }
        Text(
            stringResource(R.string.import_result_added, result.added),
            fontSize = 12.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
            color = p.text
        )
        Text(
            stringResource(R.string.import_result_updated, result.updated),
            fontSize = 12.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
            color = p.text
        )
        Text(
            stringResource(R.string.import_result_skipped, result.skipped),
            fontSize = 12.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
            color = p.muted
        )
    }
    PrimaryButton(
        text = stringResource(R.string.import_view_library),
        gradient = true,
        onClick = {
            vm.dismissImport()
            onViewLibrary()
        }
    )
    SecondaryButton(
        text = stringResource(R.string.close),
        onClick = onDone
    )
}
