package com.seriee.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A clock that ticks while composed and re-reads immediately on resume, so
 * memoized countdown strings cannot stay frozen on a card left on screen.
 */
@Composable
fun rememberNow(intervalMs: Long = 60_000L): Long {
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val lifecycle = lifecycleOwner?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    return produceState(System.currentTimeMillis(), intervalMs, resumeTick) {
        value = System.currentTimeMillis()
        while (true) {
            delay(intervalMs)
            value = System.currentTimeMillis()
        }
    }.value
}

/** The local calendar day containing [nowMs] in [zone]. */
internal fun todayAt(nowMs: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

/**
 * "Today" following the shared ticking clock: rolls over at local midnight
 * and follows timezone changes (the zone is re-read on every tick/resume)
 * instead of freezing on the day the screen was first composed. Mirrors
 * the Calendar fix for issue #106; see issue #188.
 */
@Composable
fun rememberToday(): LocalDate {
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    return remember(now, zone) { todayAt(now, zone) }
}
