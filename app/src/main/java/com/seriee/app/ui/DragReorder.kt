package com.seriee.app.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.seriee.app.data.MediaItem
import com.seriee.app.data.movedOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Long-press drag reorder for lazy lists (issue #440).
 *
 * The drag only starts after a long-press and is vertical-only, so
 * normal scrolling and the horizontal tab pager keep their gestures.
 * While dragging, [order] holds the live visible order; the screen
 * renders it and commits it on drop. Accessibility Move up/down
 * actions commit a single swap immediately, for TalkBack users who
 * cannot drag.
 */
internal class DragReorderState {
    var draggingId by mutableStateOf<String?>(null)
        private set
    var order by mutableStateOf<List<String>?>(null)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set

    /** -1/0/+1: finger held in the top/bottom edge zone (#462). */
    var edgeScrollDirection by mutableIntStateOf(0)
        private set

    fun begin(id: String, currentOrder: List<String>) {
        draggingId = id
        order = currentOrder
        offsetY = 0f
        edgeScrollDirection = 0
    }

    fun reset() {
        draggingId = null
        order = null
        offsetY = 0f
        edgeScrollDirection = 0
    }

    fun updateEdgeScrollDirection(direction: Int) {
        edgeScrollDirection = direction.coerceIn(-1, 1)
    }

    /**
     * Accumulates the drag and swaps with a neighbour once the dragged
     * card's centre passes the neighbour's centre. [itemSizePx] reads
     * laid-out heights by item key; [onSwap] fires per swap (haptics).
     */
    fun dragBy(dy: Float, spacingPx: Float, itemSizePx: (String) -> Int?, onSwap: () -> Unit) {
        val id = draggingId ?: return
        var current = order ?: return
        offsetY += dy
        while (true) {
            val index = current.indexOf(id)
            if (index < 0) break
            val neighbourIndex = when {
                offsetY > 0f -> index + 1
                offsetY < 0f -> index - 1
                else -> break
            }
            if (neighbourIndex !in current.indices) break
            val neighbourSize = (itemSizePx(current[neighbourIndex])
                ?: itemSizePx(id) ?: 0).toFloat()
            if (neighbourSize <= 0f) break
            val step = neighbourSize + spacingPx
            if (kotlin.math.abs(offsetY) < step / 2f) break
            current = movedOrder(current, index, neighbourIndex)
            offsetY -= if (neighbourIndex > index) step else -step
            onSwap()
        }
        order = current
    }
}

/**
 * Edge auto-scroll direction for a drag pointer at [pointerY] within a
 * viewport spanning [viewportStart]..[viewportEnd]: -1 in the top
 * [edgePx] zone, +1 in the bottom one, 0 elsewhere (#462). A viewport
 * no taller than both zones never auto-scrolls.
 */
internal fun dragEdgeScrollDirection(
    pointerY: Float,
    viewportStart: Int,
    viewportEnd: Int,
    edgePx: Float,
): Int {
    if (edgePx <= 0f || viewportEnd - viewportStart <= edgePx * 2) return 0
    return when {
        pointerY < viewportStart + edgePx -> -1
        pointerY > viewportEnd - edgePx -> 1
        else -> 0
    }
}

@Composable
internal fun rememberDragReorderState(): DragReorderState = remember { DragReorderState() }

/**
 * This list with the live drag [order] applied in place (hunt8 H3):
 * slots occupied by ids in [order] are refilled in that order and every
 * other title keeps its exact slot. [order] may be a subset of the list
 * (one Progress section/day group), where a plain sort would yank the
 * whole group to the front of the screen for the length of the drag.
 * When [order] covers the whole list this is exactly that order.
 */
internal fun List<MediaItem>.inDragOrder(order: List<String>?): List<MediaItem> {
    if (order == null) return this
    val byId = associateBy { it.id }
    val ordered = order.distinct().filter { it in byId }
    if (ordered.size < 2) return this
    val orderedSet = ordered.toSet()
    val queue = ArrayDeque(ordered.map { byId.getValue(it) })
    return map { item -> if (item.id in orderedSet) queue.removeFirst() else item }
}

/**
 * Drag + accessibility reorder behaviour for one lazy-list card.
 *
 * [dragEnabled] turns on long-press drag (list layouts);
 * [actionsEnabled] adds Move up/down custom actions (also used by the
 * Library grid, where 2-D dragging is not offered). [currentOrder]
 * supplies the id order at gesture time; [onCommit] receives the new
 * order on drop. Accessibility moves can use a different [moveOrder]
 * (e.g. only the rows actually rendered, excluding members hidden in
 * a collapsed collection, #462); its result goes to [onMoveCommit],
 * which defaults to [onCommit].
 */
@Composable
internal fun Modifier.dragReorderItem(
    state: DragReorderState,
    id: String,
    dragEnabled: Boolean,
    actionsEnabled: Boolean,
    listState: LazyListState,
    spacingPx: Float,
    moveUpLabel: String,
    moveDownLabel: String,
    currentOrder: () -> List<String>,
    onCommit: (List<String>) -> Unit,
    moveOrder: () -> List<String> = currentOrder,
    onMoveCommit: (List<String>) -> Unit = onCommit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val edgePx = with(LocalDensity.current) { 72.dp.toPx() }
    val autoScrollStepPx = with(LocalDensity.current) { 14.dp.toPx() }
    val scope = rememberCoroutineScope()
    // Edge auto-scroll job (#462), owned by the drag gesture below:
    // only the dragged card runs it, never every card in the list.
    val autoScrollJob = remember { mutableStateOf<Job?>(null) }
    val latestOrder by rememberUpdatedState(currentOrder)
    val latestCommit by rememberUpdatedState(onCommit)
    val latestMoveOrder by rememberUpdatedState(moveOrder)
    val latestMoveCommit by rememberUpdatedState(onMoveCommit)
    val dragging = state.draggingId == id

    var modifier = this
    if (actionsEnabled) {
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(moveUpLabel) {
                    val order = latestMoveOrder()
                    val index = order.indexOf(id)
                    if (index > 0) {
                        latestMoveCommit(movedOrder(order, index, index - 1))
                        true
                    } else false
                },
                CustomAccessibilityAction(moveDownLabel) {
                    val order = latestMoveOrder()
                    val index = order.indexOf(id)
                    if (index in 0 until order.lastIndex) {
                        latestMoveCommit(movedOrder(order, index, index + 1))
                        true
                    } else false
                }
            )
        }
    }
    if (dragEnabled) {
        modifier = modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                if (dragging) {
                    translationY = state.offsetY
                    scaleX = 1.02f
                    scaleY = 1.02f
                    alpha = 0.96f
                    shadowElevation = 16f
                }
            }
            .pointerInput(id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        state.begin(id, latestOrder())
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        // Edge auto-scroll (#462): while the finger is
                        // held in an edge zone, scroll the list and feed
                        // the scrolled distance into the drag so swaps
                        // keep happening as new neighbours arrive. Only
                        // the distance actually scrolled is fed in, so
                        // hitting the list end stops swapping instead of
                        // running blind.
                        autoScrollJob.value?.cancel()
                        autoScrollJob.value = scope.launch {
                            while (isActive && state.draggingId == id) {
                                val direction = state.edgeScrollDirection
                                if (direction == 0) {
                                    delay(16)
                                    continue
                                }
                                val scrolled = listState.scrollBy(direction * autoScrollStepPx)
                                if (scrolled != 0f) {
                                    state.dragBy(scrolled, spacingPx, { key ->
                                        listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == key }?.size
                                    }) {
                                        haptic.performHapticFeedback(
                                            HapticFeedbackType.TextHandleMove
                                        )
                                    }
                                }
                                delay(16)
                            }
                        }
                    },
                    onDragEnd = {
                        autoScrollJob.value?.cancel()
                        autoScrollJob.value = null
                        state.order?.let { latestCommit(it) }
                        state.reset()
                    },
                    onDragCancel = {
                        autoScrollJob.value?.cancel()
                        autoScrollJob.value = null
                        state.reset()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        state.dragBy(dragAmount.y, spacingPx, { key ->
                            listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == key }?.size
                        }) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        // Pointer position in viewport coordinates: the
                        // item's layout offset plus the finger position
                        // inside it, shifted by the visual drag offset.
                        val layout = listState.layoutInfo
                        val itemInfo = layout.visibleItemsInfo
                            .firstOrNull { it.key == id }
                        if (itemInfo != null) {
                            state.updateEdgeScrollDirection(
                                dragEdgeScrollDirection(
                                    pointerY = itemInfo.offset + change.position.y + state.offsetY,
                                    viewportStart = layout.viewportStartOffset,
                                    viewportEnd = layout.viewportEndOffset,
                                    edgePx = edgePx,
                                )
                            )
                        }
                    }
                )
            }
    }
    return modifier
}
