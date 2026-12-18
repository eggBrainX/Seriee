package com.seriee.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.AniListSyncClient
import com.seriee.app.data.AutomationRules
import com.seriee.app.data.EpisodeIncrement
import com.seriee.app.data.EpisodeProgressRules
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.data.WatchHistoryRules
import com.seriee.app.data.WatchStatus
import com.seriee.app.debug.AppLogger
import com.seriee.app.reminder.ReminderScheduler
import com.seriee.app.reminder.StaleWatchingReminderScheduler
import com.seriee.app.ui.SeriePalette
import com.seriee.app.ui.airingSuffix
import java.util.Calendar
import java.util.concurrent.Executors

class SerieeWidgetProvider : AppWidgetProvider() {

    // Hunt5 D-M1: hold the broadcast open with goAsync until the async
    // render lands, exactly as in SerieeWidgetBase.
    private var activePending: BroadcastReceiver.PendingResult? = null

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        activePending = pending
        try {
            super.onReceive(context, intent)
        } finally {
            if (activePending === pending) {
                activePending = null
                pending.finish()
            }
        }
    }

    private fun consumePending(): BroadcastReceiver.PendingResult? {
        val pending = activePending
        activePending = null
        return pending
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = consumePending()
        // #336: exported for APPWIDGET_UPDATE — verify placed ids and
        // coalesce spoofed bursts, as in SerieeWidgetBase.
        val placed = placedWidgetIds(context, appWidgetManager, javaClass, appWidgetIds)
        if (placed.isEmpty()) {
            pending?.finish()
            return
        }
        scheduleRefresh(context)
        val waitMs = WidgetUpdateGuard.acquireOrWaitMs(javaClass.name)
        if (waitMs > 0L) {
            // Trailing render instead of a dropped update (hunt5 D-L2).
            Handler(Looper.getMainLooper()).postDelayed({
                WidgetUpdateGuard.noteRun(javaClass.name)
                enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
            }, waitMs)
            return
        }
        enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pending = consumePending()
        // Exported like onUpdate: a spoofed OPTIONS_CHANGED for an
        // unplaced id must not trigger a render, and bursts coalesce.
        // A distinct guard key keeps a real resize from being dropped
        // just because an update ran within the guard window.
        val placed = placedWidgetIds(context, appWidgetManager, javaClass, intArrayOf(appWidgetId))
        if (placed.isEmpty()) {
            pending?.finish()
            return
        }
        val waitMs = WidgetUpdateGuard.acquireOrWaitMs(javaClass.name + "#options")
        if (waitMs > 0L) {
            Handler(Looper.getMainLooper()).postDelayed({
                WidgetUpdateGuard.noteRun(javaClass.name + "#options")
                enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
            }, waitMs)
            return
        }
        enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // The daily alarm is shared with every feature widget: only cancel
        // it when no Seriee widget of any kind remains placed (#168).
        cancelRefreshIfNoWidgetsPlaced(context)
    }

    /** Result of a +1 tap, used to give the user immediate feedback. */
    data class IncrementResult(
        val title: String,
        val season: Int,
        val episode: Int,
        val movie: Boolean,
        val finished: Boolean,
    )

    companion object {
        const val ACTION_INCREMENT = "com.seriee.app.widget.ACTION_INCREMENT"
        const val ACTION_REFRESH = "com.seriee.app.widget.ACTION_REFRESH"
        const val EXTRA_ITEM_ID = "extra_item_id"

        /** Storage reads and RemoteViews work must stay off the main thread. */
        private val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "seriee-widget").apply { isDaemon = true }
        }

        /** AniList pushes run here so network waits never block a tap. */
        private val aniListExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "seriee-widget-anilist").apply { isDaemon = true }
        }

        /**
         * Hunt5 D-L5: a widget/tile +1 changes the same facts the
         * in-app steppers do, so it reconciles the same background
         * state instead of waiting for the next cold start: the
         * airing reminder for this title (cancelled when completed),
         * the stale-reminder sweep, and one automation pass.
         * Best-effort: a failure here must not undo the increment.
         */
        private fun reconcileAfterIncrement(
            context: Context,
            repo: SerieeRepository,
            updated: MediaItem,
        ) {
            runCatching { ReminderScheduler.scheduleReminder(context, updated) }
                .onFailure { err -> AppLogger.w("Widget", "Reminder reconcile failed", err) }
            runCatching {
                StaleWatchingReminderScheduler.scheduleAll(
                    context, repo.loadItems(), repo.loadHistory(),
                    enabled = repo.loadStaleWatchingReminderEnabled(),
                    days = repo.loadStaleWatchingReminderDays(),
                    sent = repo.loadStaleWatchingReminderSent(),
                    saveSent = repo::saveStaleWatchingReminderSent,
                )
            }.onFailure { err -> AppLogger.w("Widget", "Stale reconcile failed", err) }
            runCatching {
                val config = repo.loadAutomationConfig()
                if (!config.masterEnabled || config.enabledRules.isEmpty()) return@runCatching
                var result: com.seriee.app.data.AutomationRunResult? = null
                repo.updateItems { current ->
                    val run = AutomationRules.applyTracked(
                        current, config, System.currentTimeMillis(),
                    )
                    result = run
                    if (run.actions.isEmpty()) null else run.items
                }
                val run = result ?: return@runCatching
                // Items are durable (updateItems is synchronous) before
                // the acted records persist (hunt5 D-L7 ordering).
                if (run.config != config) repo.saveAutomationConfig(run.config)
                if (run.actions.isNotEmpty()) {
                    val changedIds = run.actions.map { it.itemId }.toSet()
                    val token = repo.loadAniListToken()
                    run.items.filter { it.id in changedIds }.forEach { changed ->
                        aniListExecutor.execute {
                            runCatching { AniListSyncClient.pushItem(token, changed) }
                        }
                    }
                    // Automation may have moved a status (finale ->
                    // On Hold): re-reconcile this title's reminder.
                    run.items.firstOrNull { it.id == updated.id }?.let { after ->
                        ReminderScheduler.scheduleReminder(context, after)
                    }
                }
            }.onFailure { err -> AppLogger.w("Widget", "Automation reconcile failed", err) }
        }

        fun notifyChanged(context: Context, onComplete: (() -> Unit)? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SerieeWidgetProvider::class.java))
            // Hunt5 D-M1: onComplete fires only after BOTH the main
            // render and the feature fan-out have landed, so a
            // broadcast caller can hold goAsync until then.
            val remaining = java.util.concurrent.atomic.AtomicInteger(2)
            val partDone: () -> Unit = {
                if (remaining.decrementAndGet() == 0) onComplete?.invoke()
            }
            if (ids.isNotEmpty()) {
                // Keep the shared daily refresh armed while a widget is
                // placed. With nothing placed there is no alarm to keep:
                // arming one anyway (e.g. from BootReceiver) would wake
                // the app daily forever for a widget that does not exist.
                scheduleRefresh(context)
                enqueueUpdate(context, manager, ids, partDone)
            } else {
                // Feature-only placement: re-arm synchronously here
                // instead of inside the async fan-out, so the daily
                // chain survives this process dying right after the
                // broadcast (hunt5 D-M1).
                val featurePlaced = runCatching {
                    WidgetFanout.placedWidgetCounts(context).any { it > 0 }
                }.getOrDefault(false)
                if (featurePlaced) scheduleRefresh(context)
                partDone()
            }
            // A data change refreshes every placed feature widget too.
            WidgetFanout.notifyChanged(context, partDone)
        }

        /**
         * Applies a single +1 from the widget. Called by [WidgetIncrementReceiver],
         * which is not exported, so no other app can change watch progress.
         */
        fun incrementFromWidget(context: Context, itemId: String): IncrementResult? =
            runCatching {
                val repo = SerieeRepository(context)
                // Issue #172: rendering redacts while the app lock is on
                // (#102), but a stale RemoteViews could still deliver this
                // +1 tap. Never mutate progress or toast a title while
                // locked; the refresh below re-renders the redacted state.
                if (repo.loadAppLock()) return@runCatching null
                // Atomic load-modify-save (#169): the transform runs against
                // the newest snapshot under the repository write lock, so a
                // ViewModel commit landing mid-increment is applied first
                // and preserved instead of being overwritten by a stale list.
                var applied: Pair<MediaItem, EpisodeIncrement>? = null
                repo.updateItems { items ->
                    val target = items.firstOrNull { it.id == itemId }
                        ?: return@updateItems null
                    // Only active, released titles can advance from the widget.
                    if (target.status != WatchStatus.Watching) return@updateItems null
                    val increment = EpisodeProgressRules.increment(target)
                        ?: return@updateItems null
                    applied = increment.item to increment
                    items.map { if (it.id == itemId) increment.item else it }
                }
                val (updated, increment) = applied ?: return@runCatching null
                val now = updated.updatedAt
                repo.recordWatchToday()
                repo.updateHistory { events ->
                    WatchHistoryRules.append(
                        events,
                        WatchEvent(
                            updated.id,
                            updated.title,
                            updated.type,
                            increment.season,
                            increment.episode,
                            count = 1,
                            watchedAt = now,
                        ),
                        now,
                    )
                }
                // Hunt5 D-L5: reconcile reminders/automation with the
                // new progress now (finishing via widget must cancel
                // the airing alarm, not leave a ghost), and push to
                // AniList off this path — its network timeouts must not
                // hold the broadcast's goAsync window or delay the
                // toast/refresh. pushItem applies the trust and
                // stale-season guards; a lost push is retried by the
                // next in-app sync.
                reconcileAfterIncrement(context, repo, updated)
                val token = repo.loadAniListToken()
                aniListExecutor.execute {
                    runCatching { AniListSyncClient.pushItem(token, updated) }
                        .onFailure { err ->
                            AppLogger.w("Widget", "AniList push after increment failed", err)
                        }
                }
                IncrementResult(
                    title = updated.title,
                    season = increment.season,
                    episode = increment.episode,
                    movie = updated.type == MediaType.Movie,
                    finished = updated.status == WatchStatus.Completed,
                )
            }.onFailure { err ->
                AppLogger.w("Widget", "Failed to increment episode from widget", err)
            }.getOrNull()

        /**
         * Keeps relative dates and status changes fresh even if the app is
         * closed. One-shot to the next local midnight, re-armed by
         * [WidgetRefreshReceiver] when it fires: a fixed 24 h repeating
         * interval drifts an hour after DST transitions and never
         * re-anchors on timezone changes. RTC_WAKEUP +
         * setAndAllowWhileIdle keeps the inexact alarm from being deferred
         * for hours in doze without needing exact-alarm permission.
         */
        /**
         * Midnight target this process already armed. Re-arming the same
         * target (every data change used to) is a redundant AlarmManager
         * round-trip; the target only changes when midnight passes or
         * the clock/timezone moves, both of which produce a new value.
         * Process death resets it, so the first call after a restart
         * always re-arms.
         */
        @Volatile
        private var scheduledRefreshTarget: Long = 0L

        /**
         * Next countdown-widget target noted by rendering (0 = none).
         * When it falls before midnight the shared refresh arms there
         * instead, so the hours readout flips when the release passes.
         */
        @Volatile
        internal var nextCountdownTargetAt: Long = 0L

        internal fun noteCountdownTarget(atMillis: Long) {
            // Keep the earliest future target when several countdown
            // widgets are placed; a stale (past) note is replaced.
            val current = nextCountdownTargetAt
            nextCountdownTargetAt = when {
                atMillis <= 0L -> atMillis
                current <= System.currentTimeMillis() -> atMillis
                else -> minOf(current, atMillis)
            }
        }

        fun scheduleRefresh(context: Context) {
            val now = System.currentTimeMillis()
            val target = WidgetRefreshSchedule.nextRefreshMillis(now, nextCountdownTargetAt)
            if (target == scheduledRefreshTarget) return
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    target,
                    refreshPendingIntent(context),
                )
                scheduledRefreshTarget = target
            }.onFailure { err ->
                AppLogger.w("Widget", "Could not schedule widget refresh", err)
            }
        }

        fun cancelRefresh(context: Context) {
            scheduledRefreshTarget = 0L
            nextCountdownTargetAt = 0L
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching { alarmManager.cancel(refreshPendingIntent(context)) }
        }

        /**
         * The shared daily alarm may only be cancelled once every Seriee
         * widget provider reports zero placed widgets.
         */
        internal fun shouldCancelRefresh(placedWidgetCounts: Collection<Int>): Boolean =
            placedWidgetCounts.all { it <= 0 }

        /**
         * Cancels the shared daily refresh alarm only when neither the main
         * widget nor any feature widget remains placed. Called from every
         * provider's `onDisabled`, so removing the last widget of any kind
         * disarms the alarm while removing one kind leaves the others'
         * midnight refresh intact (#168). If the placed-widget query fails,
         * the alarm is kept: a redundant daily wakeup is harmless, a
         * silently frozen widget is not.
         */
        /** Placed counts for [main, feature...], or null when unknown. */
        internal fun placedWidgetCounts(context: Context): List<Int>? =
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                buildList {
                    add(
                        manager.getAppWidgetIds(
                            ComponentName(context, SerieeWidgetProvider::class.java)
                        ).size
                    )
                    addAll(WidgetFanout.placedWidgetCounts(context))
                }
            }.onFailure { err ->
                AppLogger.w("Widget", "Could not check placed widgets", err)
            }.getOrNull()

        /** True when any Seriee widget (main or feature) is placed. */
        internal fun hasAnyWidgetPlaced(context: Context): Boolean =
            placedWidgetCounts(context)?.any { it > 0 } ?: false

        fun cancelRefreshIfNoWidgetsPlaced(context: Context) {
            val placedCounts = placedWidgetCounts(context) ?: return
            if (shouldCancelRefresh(placedCounts)) {
                cancelRefresh(context)
            }
        }

        private fun refreshPendingIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, WidgetRefreshReceiver::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun enqueueUpdate(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            onComplete: (() -> Unit)? = null,
        ) {
            if (appWidgetIds.isEmpty()) {
                onComplete?.invoke()
                return
            }
            val appContext = context.applicationContext
            // Hunt4 H: coalesce bursts like the feature widgets; ids
            // arriving mid-pass merge into one follow-up pass.
            // Hunt5 D-M1: onComplete runs after the carrying batch.
            val coalescer = WidgetEnqueueCoalescer.forKey(SerieeWidgetProvider::class.java.name)
            val first = coalescer.offer(appWidgetIds, onComplete) ?: return
            executor.execute {
                var batch: IntArray? = first
                while (batch != null) {
                    runCatching {
                        // Issue #102: same app-lock redaction as the shared
                        // snapshot — a locked app shows the widget's empty state.
                        val repo = SerieeRepository(appContext)
                        val items = WidgetData.visibleItems(repo.loadItems(), repo.loadAppLock())
                        val palette = loadWidgetPalette(appContext)
                        for (id in batch) {
                            // One bad id must not cancel its siblings.
                            runCatching {
                                updateWidget(appContext, appWidgetManager, id, items, palette)
                            }.onFailure { err ->
                                AppLogger.w("Widget", "Failed to render widget id=$id", err)
                            }
                        }
                    }.onFailure { err ->
                        AppLogger.w("Widget", "Failed to refresh widget", err)
                    }
                    val (next, callbacks) = coalescer.nextBatch()
                    callbacks.forEach { runCatching { it() } }
                    batch = next
                }
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            items: List<MediaItem>,
            palette: SeriePalette,
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_seriee)
            val openPi = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_header, openPi)

            val density = context.resources.displayMetrics.density
            applyTheme(views, palette, appWidgetManager, appWidgetId, density)

            val watching = items
                .filter { it.status == WatchStatus.Watching }
                .sortedWith(
                    compareByDescending<MediaItem> { it.pinned }
                        .thenByDescending { it.updatedAt }
                )
            // The subtitle reports every Watching title; only the rows are
            // capped at three. Counting the truncated list pinned the
            // subtitle at "3" no matter how large the library grew.
            val watchingCount = watching.size
            val active = watching.take(3)

            val rowIds = intArrayOf(R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2)
            val titleIds = intArrayOf(R.id.widget_item_title_0, R.id.widget_item_title_1, R.id.widget_item_title_2)
            val subIds = intArrayOf(R.id.widget_item_sub_0, R.id.widget_item_sub_1, R.id.widget_item_sub_2)
            val btnIds = intArrayOf(R.id.widget_item_inc_0, R.id.widget_item_inc_1, R.id.widget_item_inc_2)

            if (active.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_empty, openPi)
                views.setViewVisibility(R.id.widget_subtitle, View.GONE)
                for (rId in rowIds) views.setViewVisibility(rId, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                views.setViewVisibility(R.id.widget_subtitle, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_subtitle,
                    context.getString(R.string.widget_watching_count, watchingCount),
                )
                for (i in rowIds.indices) {
                    if (i < active.size) {
                        val item = active[i]
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setTextViewText(titleIds[i], item.title)
                        val subText = subtitleFor(context, item)
                        views.setTextViewText(subIds[i], subText)
                        views.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, item.id))
                        views.setContentDescription(
                            rowIds[i],
                            context.getString(R.string.widget_row_description, item.title, subText),
                        )

                        val canIncrement = EpisodeProgressRules.canIncrement(item)
                        views.setViewVisibility(btnIds[i], if (canIncrement) View.VISIBLE else View.GONE)
                        if (canIncrement) {
                            views.setOnClickPendingIntent(btnIds[i], incrementPendingIntent(context, item.id))
                            views.setContentDescription(
                                btnIds[i],
                                context.getString(R.string.widget_increment_description, item.title),
                            )
                        } else {
                            views.setOnClickPendingIntent(btnIds[i], null)
                            views.setContentDescription(btnIds[i], null)
                        }
                    } else {
                        views.setViewVisibility(rowIds[i], View.GONE)
                        views.setContentDescription(rowIds[i], null)
                    }
                }
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun subtitleFor(context: Context, item: MediaItem): String {
            val base = when {
                item.type == MediaType.Movie -> context.getString(R.string.type_movie)
                item.seasons.isNotEmpty() -> context.getString(
                    R.string.widget_series_progress,
                    item.season,
                    item.watchedEpisodes,
                    item.totalEpisodes,
                )
                else -> context.getString(R.string.episode_progress, item.watchedEpisodes, item.totalEpisodes)
            }
            val suffix = airingSuffix(context, item, System.currentTimeMillis())
            return if (suffix != null) "$base · $suffix" else base
        }

        /**
         * Paints every surface with the resolved palette. RemoteViews cannot
         * tint shape drawables, so rounded cards are rasterised to bitmaps.
         */
        private fun applyTheme(
            views: RemoteViews,
            palette: SeriePalette,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            density: Float,
        ) {
            // RemoteViews travel over a binder transaction (~1 MB), so surfaces
            // are rendered at a modest resolution and scaled up by the launcher.
            val renderDensity = density.coerceIn(1f, 1.25f)
            fun dp(value: Float): Float = value * renderDensity
            fun px(value: Float): Int = dp(value).toInt().coerceAtLeast(2)

            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 300)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 170)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220)
            val widthDp = ((minWidth + maxWidth) / 2f).coerceIn(180f, 320f)
            val heightDp = ((minHeight + maxHeight) / 2f).coerceIn(140f, 260f)
            val widthPx = px(widthDp)
            val heightPx = px(heightDp)

            val rootStyle = widgetSurfaceStyle(palette, WidgetSurfaceKind.Root, renderDensity)
            views.setImageViewBitmap(
                R.id.widget_surface_bg,
                widgetSurface(
                    widthPx = widthPx,
                    heightPx = heightPx,
                    fill = palette.surface.toArgb(),
                    border = palette.border.toArgb(),
                    borderPx = rootStyle.borderPx,
                    radiusPx = rootStyle.radiusPx,
                    shadow = rootStyle.shadow,
                    shadowOffsetPx = rootStyle.shadowOffsetPx,
                    chamferPx = rootStyle.chamferPx,
                ),
            )

            val cardStyle = widgetSurfaceStyle(palette, WidgetSurfaceKind.Card, renderDensity)
            val rowWidth = (widthPx - dp(20f)).toInt().coerceAtLeast(120)
            val rowBitmap = widgetSurface(
                widthPx = rowWidth,
                heightPx = px(48f),
                fill = palette.card.toArgb(),
                border = palette.border.toArgb(),
                borderPx = cardStyle.borderPx,
                radiusPx = cardStyle.radiusPx,
                shadow = cardStyle.shadow,
                shadowOffsetPx = cardStyle.shadowOffsetPx,
                chamferPx = cardStyle.chamferPx,
            )
            val buttonStyle = widgetSurfaceStyle(palette, WidgetSurfaceKind.Button, renderDensity)
            val buttonBitmap = widgetSurface(
                widthPx = px(44f),
                heightPx = px(44f),
                fill = palette.primary.toArgb(),
                border = palette.border.toArgb(),
                borderPx = buttonStyle.borderPx,
                radiusPx = buttonStyle.radiusPx,
                shadow = buttonStyle.shadow,
                shadowOffsetPx = buttonStyle.shadowOffsetPx,
                chamferPx = buttonStyle.chamferPx,
            )

            val rowBgs = intArrayOf(R.id.widget_row_bg_0, R.id.widget_row_bg_1, R.id.widget_row_bg_2)
            val incBgs = intArrayOf(R.id.widget_item_inc_bg_0, R.id.widget_item_inc_bg_1, R.id.widget_item_inc_bg_2)
            val incTexts = intArrayOf(R.id.widget_item_inc_text_0, R.id.widget_item_inc_text_1, R.id.widget_item_inc_text_2)
            val titles = intArrayOf(R.id.widget_item_title_0, R.id.widget_item_title_1, R.id.widget_item_title_2)
            val subs = intArrayOf(R.id.widget_item_sub_0, R.id.widget_item_sub_1, R.id.widget_item_sub_2)

            for (i in rowBgs.indices) {
                views.setImageViewBitmap(rowBgs[i], rowBitmap)
                views.setImageViewBitmap(incBgs[i], buttonBitmap)
                views.setTextColor(titles[i], palette.text.toArgb())
                views.setTextColor(subs[i], palette.muted.toArgb())
                views.setTextColor(incTexts[i], palette.onPrimary.toArgb())
            }
            views.setTextColor(R.id.widget_title, palette.text.toArgb())
            views.setTextColor(R.id.widget_subtitle, palette.muted.toArgb())
            views.setTextColor(R.id.widget_empty, palette.muted.toArgb())
        }

        private fun detailPendingIntent(context: Context, itemId: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = itemUri(itemId)
                putExtra(
                    MainActivity.EXTRA_LAUNCH_TOKEN,
                    SerieeRepository(context).widgetLaunchToken()
                )
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            return PendingIntent.getActivity(
                context,
                itemId.hashCode() + 101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun incrementPendingIntent(context: Context, itemId: String): PendingIntent {
            val intent = Intent(context, WidgetIncrementReceiver::class.java).apply {
                action = ACTION_INCREMENT
                data = itemUri(itemId)
                putExtra(EXTRA_ITEM_ID, itemId)
            }
            return PendingIntent.getBroadcast(
                context,
                itemId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** Unique per-item data URI so two items can never share a PendingIntent. */
        private fun itemUri(itemId: String): Uri =
            Uri.parse("seriee://item/${Uri.encode(itemId)}")
    }
}

/**
 * Handles the widget's +1 button. Not exported, so only the explicit
 * PendingIntent created by [SerieeWidgetProvider] can reach it.
 */
class WidgetIncrementReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SerieeWidgetProvider.ACTION_INCREMENT) return
        val itemId = intent.getStringExtra(SerieeWidgetProvider.EXTRA_ITEM_ID) ?: return
        val pending = goAsync()
        executor.execute {
            try {
                val result = SerieeWidgetProvider.incrementFromWidget(context, itemId)
                SerieeWidgetProvider.notifyChanged(context)
                if (result != null) {
                    val message = when {
                        result.finished -> context.getString(R.string.widget_finished, result.title)
                        result.movie -> context.getString(R.string.widget_movie_watched, result.title)
                        else -> context.getString(
                            R.string.widget_episode_watched,
                            result.title,
                            result.season,
                            result.episode,
                        )
                    }
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** Storage and RemoteViews work must stay off the broadcast main thread. */
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "seriee-widget").apply { isDaemon = true }
        }
    }
}

/**
 * Daily refresh so relative progress never goes stale while the app is
 * closed. The alarm is one-shot, so firing re-arms the next midnight;
 * clock/timezone changes re-anchor it immediately instead of leaving a
 * stale trigger behind.
 */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SerieeWidgetProvider.ACTION_REFRESH,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED -> {
                // notifyChanged re-arms the next midnight only when a
                // widget is actually placed, so a clock change after the
                // last widget was removed cannot resurrect the alarm.
                // Hunt5 D-M1: hold the broadcast open until the render
                // fan-out lands; a cold process killed on return would
                // otherwise lose both render and re-arm.
                val pending = goAsync()
                SerieeWidgetProvider.notifyChanged(context) { pending.finish() }
            }
        }
    }
}

/** Next local midnight after [nowMillis]; pure so DST behaviour is testable. */
internal object WidgetRefreshSchedule {

    /**
     * When the shared widget alarm should fire next (hunt4 H): the
     * earliest of next midnight, the countdown target, and — while the
     * countdown is under a day away — the next hour boundary, so the
     * "hours left" readout actually ticks instead of going stale until
     * midnight. Pure for tests.
     */
    fun nextRefreshMillis(
        nowMillis: Long,
        countdownTargetAt: Long,
        calendar: Calendar = Calendar.getInstance(),
    ): Long {
        var target = nextMidnightMillis(nowMillis, calendar)
        if (countdownTargetAt > nowMillis) {
            if (countdownTargetAt < target) target = countdownTargetAt
            if (countdownTargetAt - nowMillis <= 24L * 60 * 60 * 1000) {
                val nextHour = (nowMillis / 3_600_000L + 1) * 3_600_000L
                if (nextHour in (nowMillis + 1) until target) target = nextHour
            }
        }
        return target
    }

    fun nextMidnightMillis(nowMillis: Long, calendar: Calendar = Calendar.getInstance()): Long {
        calendar.timeInMillis = nowMillis
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        return calendar.timeInMillis
    }
}
