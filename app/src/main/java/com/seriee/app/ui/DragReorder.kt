package com.seriee.app.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.seriee.app.data.MediaItem
import com.seriee.app.data.movedOrder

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

    fun begin(id: String, currentOrder: List<String>) {
        draggingId = id
        order = currentOrder
        offsetY = 0f
    }

    fun reset() {
        draggingId = null
        order = null
        offsetY = 0f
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

@Composable
internal fun rememberDragReorderState(): DragReorderState = remember { DragReorderState() }

/** This list re-sorted into [order]; unknown ids keep their relative place at the end. */
internal fun List<MediaItem>.inDragOrder(order: List<String>?): List<MediaItem> {
    if (order == null) return this
    val rank = order.withIndex().associate { (i, id) -> id to i }
    return sortedBy { rank[it.id] ?: Int.MAX_VALUE }
}

/**
 * Drag + accessibility reorder behaviour for one lazy-list card.
 *
 * [dragEnabled] turns on long-press drag (list layouts);
 * [actionsEnabled] adds Move up/down custom actions (also used by the
 * Library grid, where 2-D dragging is not offered). [currentOrder]
 * supplies the visible id order at gesture/action time; [onCommit]
 * receives the new visible order on drop or accessibility move.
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
    onCommit: (List<String>) -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val latestOrder by rememberUpdatedState(currentOrder)
    val latestCommit by rememberUpdatedState(onCommit)
    val dragging = state.draggingId == id

    var modifier = this
    if (actionsEnabled) {
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(moveUpLabel) {
                    val order = latestOrder()
                    val index = order.indexOf(id)
                    if (index > 0) {
                        latestCommit(movedOrder(order, index, index - 1))
                        true
                    } else false
                },
                CustomAccessibilityAction(moveDownLabel) {
                    val order = latestOrder()
                    val index = order.indexOf(id)
                    if (index in 0 until order.lastIndex) {
                        latestCommit(movedOrder(order, index, index + 1))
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
                    },
                    onDragEnd = {
                        state.order?.let { latestCommit(it) }
                        state.reset()
                    },
                    onDragCancel = { state.reset() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        state.dragBy(dragAmount.y, spacingPx, { key ->
                            listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == key }?.size
                        }) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                )
            }
    }
    return modifier
}
