package com.seriee.app.ui

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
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
import com.seriee.app.data.SpinFilters
import com.seriee.app.data.WatchStatus
import com.seriee.app.data.SPIN_MAX_SEGMENTS
import com.seriee.app.data.decodeSpinState
import com.seriee.app.data.encodeSpinState
import com.seriee.app.data.SpinPersistedState
import com.seriee.app.data.pickSpinWinnerIndex
import com.seriee.app.data.spinPreviewSegments
import com.seriee.app.data.spinTopTags
import com.seriee.app.data.spinCandidates
import com.seriee.app.data.spinTargetRotation
import com.seriee.app.data.spinWheelSegments
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch

/** Saveable [SpinFilters] (status names, tag, type, duration cap, recent flag). */
private val SpinFiltersSaver = mapSaver<SpinFilters>(
    save = { filter ->
        mapOf<String, Any?>(
            "statuses" to filter.statuses.joinToString(",") { status -> status.name },
            "tag" to filter.tag,
            "type" to filter.type?.name,
            "maxDurationMin" to filter.maxDurationMin,
            "excludeRecent" to filter.excludeRecent,
        )
    },
    restore = { saved ->
        SpinFilters(
            statuses = (saved["statuses"] as? String).orEmpty().split(',')
                .mapNotNull { runCatching { WatchStatus.valueOf(it) }.getOrNull() }
                .toSet(),
            tag = saved["tag"] as? String,
            type = (saved["type"] as? String)?.let {
                runCatching { MediaType.valueOf(it) }.getOrNull()
            },
            maxDurationMin = (saved["maxDurationMin"] as? Number)?.toInt()
                ?.takeIf { it in 1..1440 },
            excludeRecent = saved["excludeRecent"] as? Boolean ?: true,
        )
    },
)

private val RecentIdsSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf<String>().apply { addAll(it) } },
)

/**
 * Spin Wheel random pick (issue #418): filter the library, tap Spin, the
 * wheel decelerates onto one title to watch. Selection and landing-angle
 * math live in `data/SpinWheel.kt` (pure, seedable, unit-tested); this
 * dialog only animates the rotation those functions compute, so the title
 * under the pointer is always the title that was picked. Reduce Motion
 * snaps straight to the result.
 */
@Composable
fun SpinWheelDialog(
    items: List<MediaItem>,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // Survive rotation/process death: the shell flag that shows this
    // dialog is saveable, so plain remember state reopened with default
    // filters and lost a mid-spin winner (the spin coroutine is cancelled
    // by recreation). Filters, recent picks, locked segments and the
    // pending winner/target (set when a spin starts) are all saveable;
    // the winner/target let the restore effect below land a spin that
    // was interrupted mid-animation.
    // Filters + recent picks persist to disk (#516), not just across
    // rotation: reopening Spin tomorrow keeps the same pool setup.
    val context = LocalContext.current
    val spinPrefs = remember {
        context.getSharedPreferences("spin_wheel", android.content.Context.MODE_PRIVATE)
    }
    val persisted = remember {
        decodeSpinState(
            runCatching { spinPrefs.getString("state", null) }.getOrNull()
        )
    }
    var filters by rememberSaveable(stateSaver = SpinFiltersSaver) {
        mutableStateOf(persisted?.filters ?: SpinFilters())
    }
    var recentIds by rememberSaveable(stateSaver = RecentIdsSaver) {
        mutableStateOf(
            mutableStateListOf<String>().apply {
                addAll(persisted?.recentIds.orEmpty())
            }
        )
    }
    LaunchedEffect(filters, recentIds.toList()) {
        spinPrefs.edit()
            .putString(
                "state",
                encodeSpinState(SpinPersistedState(filters, recentIds.toList()))
            )
            .apply()
    }
    val candidates = remember(items, filters, recentIds.toList()) {
        spinCandidates(items, filters, recentIds)
    }
    var segmentIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    // Frozen segment snapshot while spinning / showing a result
    // (hunt10 M12): live library writes must not redraw the wheel
    // under the pointer mid-animation.
    var lockedSegments by remember { mutableStateOf<List<MediaItem>?>(null) }
    val liveSegments = segmentIds.distinct()
        .mapNotNull { id -> items.firstOrNull { it.id == id } }
    val segments = lockedSegments ?: liveSegments
    // Saveable so the preview effects below stay locked out after a
    // mid-spin recreation until the restore effect lands the winner.
    var spinning by rememberSaveable { mutableStateOf(false) }
    var resultId by rememberSaveable { mutableStateOf<String?>(null) }
    val result = resultId?.let { rid -> items.firstOrNull { it.id == rid } }
    var pendingWinnerId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTarget by rememberSaveable { mutableStateOf(0f) }
    // The landed rotation is saveable too (#516): segments/result were
    // restored after rotation but the wheel restarted at 0 degrees, so
    // the pointer no longer indicated the winner on the result card.
    var wheelRotation by rememberSaveable { mutableStateOf(0f) }
    val rotation = remember { Animatable(wheelRotation) }

    // Mid-spin recreation cancelled the animation: land on the winner
    // that was already picked when the spin started.
    LaunchedEffect(Unit) {
        val pending = pendingWinnerId
        if (resultId != null) {
            // Completed result restored: point at the winner again.
            rotation.snapTo(wheelRotation)
        } else if (pending != null) {
            wheelRotation = pendingTarget
            rotation.snapTo(pendingTarget)
            resultId = pending
            pendingWinnerId = null
            items.firstOrNull { it.id == pending }?.let { winner ->
                recentIds.remove(winner.id)
                recentIds.add(0, winner.id)
                while (recentIds.size > 10) recentIds.removeAt(recentIds.lastIndex)
            }
            spinning = false
        } else if (spinning) {
            // Spinning was restored but no winner was persisted (the spin
            // coroutine died with the old composition): do not strand the
            // dialog in the spinning state with dismissal blocked.
            spinning = false
        }
    }

    // Preview wheel follows the filters until a spin locks its segments
    // in. A completed result is NOT reset by background library writes
    // (airing refresh etc.) — only a filter change starts over.
    // LaunchedEffect also runs on first composition, where `filters` is
    // the restored value, not a user change: clearing result/pending
    // there erased a restored winner on every rotation. Only react to
    // changes after the first run of this composition.
    var filtersEffectArmed by remember { mutableStateOf(false) }
    LaunchedEffect(filters) {
        if (!filtersEffectArmed) {
            filtersEffectArmed = true
            return@LaunchedEffect
        }
        if (!spinning) {
            lockedSegments = null
            segmentIds = spinPreviewSegments(spinCandidates(items, filters, recentIds)).map { it.id }
            resultId = null
            pendingWinnerId = null
            wheelRotation = 0f
            rotation.snapTo(0f)
        }
    }
    LaunchedEffect(items) {
        if (!spinning && resultId == null) {
            lockedSegments = null
            segmentIds = spinPreviewSegments(spinCandidates(items, filters, recentIds)).map { it.id }
        }
    }

    // Eligible statuses only, trim/case-insensitive grouping (#516).
    val topTags = remember(items) { spinTopTags(items) }

    fun spin() {
        if (spinning || candidates.isEmpty()) return
        val pool = candidates
        val winnerIndex = pickSpinWinnerIndex(pool.size, Random.Default)
        val (wheel, winnerSegment) = spinWheelSegments(pool, winnerIndex, Random.Default)
        segmentIds = wheel.map { it.id }
        lockedSegments = wheel
        resultId = null
        spinning = true
        val target = spinTargetRotation(
            currentRotation = rotation.value,
            segmentCount = wheel.size,
            winnerSegment = winnerSegment,
            extraTurns = 5,
            jitterFraction = Random.Default.nextFloat() * 0.6f - 0.3f
        )
        // Persist the picked winner + landing angle up front: if this
        // composition is recreated mid-animation, the restore effect can
        // still land on exactly this result.
        pendingWinnerId = pool[winnerIndex].id
        pendingTarget = target
        wheelRotation = target
        scope.launch {
            // Normalise accumulated rotation so Float precision does
            // not degrade after many spins.
            rotation.snapTo(rotation.value.mod(360f))
            if (reduceMotion) {
                rotation.snapTo(target)
            } else {
                rotation.animateTo(
                    targetValue = target,
                    animationSpec = tween(
                        durationMillis = 4200,
                        easing = CubicBezierEasing(0.12f, 0.8f, 0.08f, 1f)
                    )
                )
            }
            val winner = pool[winnerIndex]
            resultId = winner.id
            wheelRotation = target.mod(360f)
            pendingWinnerId = null
            recentIds.remove(winner.id)
            recentIds.add(0, winner.id)
            while (recentIds.size > 10) recentIds.removeAt(recentIds.lastIndex)
            spinning = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Dialog(
        onDismissRequest = { if (!spinning) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideUiScaleDensity {
        Surface(
            shape = RoundedCornerShape(if (p.isNeoBrutalist) 12.dp else 24.dp),
            color = p.surface,
            border = if (p.isNeoBrutalist) {
                androidx.compose.foundation.BorderStroke(2.5.dp, p.border)
            } else {
                null
            },
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
        ) {
            LiquidSheetHost {
                Column(
                    modifier = Modifier
                        // Screen-height cap like Settings (#516):
                        // landscape/split-screen could clip the dialog.
                        .heightIn(
                            max = minOf(
                                760.dp,
                                LocalConfiguration.current.screenHeightDp.dp * 0.90f
                            ).coerceAtLeast(200.dp)
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.spin_title),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            Text(
                                stringResource(R.string.spin_subtitle),
                                fontSize = 13.sp,
                                color = p.muted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !spinning, role = Role.Button) { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = p.muted
                            )
                        }
                    }

                    // Status filter (Plan / Watching / On Hold).
                    SpinChipRow {
                        listOf(
                            WatchStatus.PlanToWatch,
                            WatchStatus.Watching,
                            WatchStatus.OnHold
                        ).forEach { status ->
                            FilterChip(
                                enabled = !spinning,
                                label = stringResource(status.labelRes),
                                selected = status in filters.statuses,
                                onClick = {
                                    if (!spinning) {
                                        val next = if (status in filters.statuses) {
                                            filters.statuses - status
                                        } else {
                                            filters.statuses + status
                                        }
                                        // Never leave the pool status-less.
                                        if (next.isNotEmpty()) {
                                            filters = filters.copy(statuses = next)
                                        }
                                    }
                                }
                            )
                        }
                    }
                    // Type filter.
                    SpinChipRow {
                        FilterChip(
                            enabled = !spinning,
                            label = stringResource(R.string.filter_all),
                            selected = filters.type == null,
                            onClick = { if (!spinning) filters = filters.copy(type = null) }
                        )
                        MediaType.entries.forEach { type ->
                            FilterChip(
                                enabled = !spinning,
                                label = stringResource(type.labelRes),
                                selected = filters.type == type,
                                onClick = { if (!spinning) filters = filters.copy(type = type) }
                            )
                        }
                        FilterChip(
                            enabled = !spinning,
                            label = stringResource(R.string.spin_exclude_recent),
                            selected = filters.excludeRecent,
                            onClick = {
                                if (!spinning) {
                                    filters = filters.copy(excludeRecent = !filters.excludeRecent)
                                }
                            }
                        )
                    }
                    // Max episode duration.
                    SpinChipRow {
                        FilterChip(
                            enabled = !spinning,
                            label = stringResource(R.string.spin_duration_any),
                            selected = filters.maxDurationMin == null,
                            onClick = {
                                if (!spinning) filters = filters.copy(maxDurationMin = null)
                            }
                        )
                        listOf(30, 60, 120).forEach { minutes ->
                            FilterChip(
                                enabled = !spinning,
                                label = stringResource(R.string.spin_duration_max, minutes),
                                selected = filters.maxDurationMin == minutes,
                                onClick = {
                                    if (!spinning) {
                                        filters = filters.copy(maxDurationMin = minutes)
                                    }
                                }
                            )
                        }
                    }
                    // Genre/tag filter (top tags in the library).
                    if (topTags.isNotEmpty()) {
                        SpinChipRow {
                            FilterChip(
                                enabled = !spinning,
                                label = stringResource(R.string.spin_tag_any),
                                selected = filters.tag == null,
                                onClick = { if (!spinning) filters = filters.copy(tag = null) }
                            )
                            topTags.forEach { tag ->
                                FilterChip(
                                    enabled = !spinning,
                                    label = tag,
                                    selected = filters.tag.equals(tag, ignoreCase = true),
                                    onClick = {
                                        if (!spinning) {
                                            filters = filters.copy(
                                                tag = if (
                                                    filters.tag?.trim()
                                                        .equals(tag, ignoreCase = true)
                                                ) {
                                                    null
                                                } else {
                                                    tag
                                                }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Text(
                        // Honest label (#516): pool size vs the at most
                        // 12 segments actually drawn on the wheel.
                        stringResource(
                            R.string.spin_pool_count,
                            candidates.size,
                            minOf(candidates.size, SPIN_MAX_SEGMENTS)
                        ),
                        fontSize = 12.sp,
                        color = p.muted
                    )

                    if (segments.isEmpty()) {
                        Text(
                            stringResource(R.string.spin_empty),
                            fontSize = 14.sp,
                            color = p.text,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    } else {
                        SpinWheelCanvas(
                            segments = segments,
                            rotation = rotation.value,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .semantics {
                                    contentDescription = segments.joinToString { it.title }
                                }
                        )
                    }

                    val winner = result
                    if (winner != null && !spinning) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 16.dp))
                                .background(p.card)
                                .then(
                                    if (p.isNeoBrutalist) {
                                        Modifier.border(
                                            2.dp,
                                            p.border,
                                            RoundedCornerShape(8.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(12.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        ) {
                            Poster(
                                url = winner.poster,
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(80.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.spin_result_label),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.accentForeground
                                )
                                Text(
                                    winner.title,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = p.text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    listOfNotNull(
                                        stringResource(winner.type.labelRes),
                                        stringResource(winner.status.labelRes),
                                        winner.episodeDurationMin.takeIf { it > 0 }?.let {
                                            stringResource(R.string.spin_duration_value, it)
                                        },
                                        winner.tags.firstOrNull()
                                    ).joinToString(" • "),
                                    fontSize = 12.sp,
                                    color = p.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(
                                text = stringResource(R.string.spin_open_detail),
                                onClick = { onOpen(winner.id) },
                                modifier = Modifier.weight(1f)
                            )
                            SecondaryButton(
                                text = stringResource(R.string.spin_again),
                                onClick = { spin() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        PrimaryButton(
                            text = stringResource(
                                if (spinning) R.string.spin_spinning else R.string.spin_button
                            ),
                            onClick = { spin() },
                            enabled = !spinning && candidates.isNotEmpty(),
                            gradient = true
                        )
                    }
                }
            }
        }
}
    }
}

@Composable
private fun SpinChipRow(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        content()
    }
}

/**
 * The wheel itself: palette-coloured segments with title text along each
 * radius, a fixed pointer at the top, and a hub in the middle. Segment `i`
 * starts at `rotation - 90 + i * sweep`, matching `data/SpinWheel.kt`.
 */
@Composable
private fun SpinWheelCanvas(
    segments: List<MediaItem>,
    rotation: Float,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val segmentColors = listOf(
        p.primary, p.accent, p.success, p.warning,
        p.info, p.reminder, p.star, p.danger
    )
    val textColor = p.onPrimary
    val borderColor = p.border
    val hubColor = p.surface
    val pointerColor = p.accentForeground
    Canvas(modifier = modifier) {
        val diameter = min(size.width, size.height)
        val radius = diameter / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val topLeft = Offset(center.x - radius, center.y - radius)
        val sweep = 360f / segments.size
        segments.forEachIndexed { index, item ->
            val startAngle = rotation - 90f + index * sweep
            drawArc(
                color = segmentColors[index % segmentColors.size]
                    .copy(alpha = if (index % 2 == 0) 0.95f else 0.72f),
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = true,
                topLeft = topLeft,
                size = Size(diameter, diameter)
            )
            // Title along the segment radius, flipped on the left half so
            // it never reads upside down.
            val midAngle = startAngle + sweep / 2f
            val midRad = Math.toRadians(midAngle.toDouble())
            val flip = cos(midRad) < 0
            with(drawContext.canvas.nativeCanvas) {
                val paint = Paint().apply {
                    isAntiAlias = true
                    color = textColor.toArgb()
                    textSize = radius * 0.085f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textAlign = if (flip) Paint.Align.LEFT else Paint.Align.RIGHT
                }
                val label = if (item.title.length > 18) {
                    item.title.take(17) + "…"
                } else {
                    item.title
                }
                save()
                translate(center.x, center.y)
                rotate(midAngle + if (flip) 180f else 0f)
                drawText(
                    label,
                    if (flip) -radius * 0.92f else radius * 0.92f,
                    paint.textSize * 0.35f,
                    paint
                )
                restore()
            }
        }
        drawCircle(
            color = borderColor,
            radius = radius,
            center = center,
            style = Stroke(width = diameter * 0.012f)
        )
        // Hub.
        drawCircle(color = hubColor, radius = radius * 0.16f, center = center)
        drawCircle(
            color = borderColor,
            radius = radius * 0.16f,
            center = center,
            style = Stroke(width = diameter * 0.01f)
        )
        // Pointer at the top, pointing down into the winning segment.
        val pointer = Path().apply {
            moveTo(center.x - radius * 0.07f, center.y - radius - diameter * 0.01f)
            lineTo(center.x + radius * 0.07f, center.y - radius - diameter * 0.01f)
            lineTo(center.x, center.y - radius * 0.86f)
            close()
        }
        drawPath(pointer, color = pointerColor)
        // Segment separators.
        segments.indices.forEach { index ->
            val angle = Math.toRadians((rotation - 90f + index * sweep).toDouble())
            drawLine(
                color = borderColor.copy(alpha = 0.55f),
                start = center,
                end = Offset(
                    center.x + radius * cos(angle).toFloat(),
                    center.y + radius * sin(angle).toFloat()
                ),
                strokeWidth = diameter * 0.006f
            )
        }
    }
}
