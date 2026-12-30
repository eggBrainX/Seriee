package com.seriee.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.MainActivity
import com.seriee.app.R
import com.seriee.app.data.MediaItem
import com.seriee.app.data.PosterStore
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchEvent
import com.seriee.app.debug.AppLogger
import com.seriee.app.ui.SeriePalette
import java.io.File
import java.util.concurrent.Executors

/** Everything a widget render needs, loaded once per update pass. */
data class WidgetSnapshot(
    val items: List<MediaItem>,
    val history: List<WatchEvent>,
    val palette: SeriePalette,
    val weeklyGoal: Int,
    /** The persisted streak (SerieeRepository.loadStreakDays) — the same
     *  value the app shows, so the Weekly Stats widget cannot drift from it
     *  when history is capped or cleared. */
    val streakDays: Int,
    /** True while the app lock is on: items/history are emptied, and
     *  widgets must not mutate persisted state (e.g. the Random Pick
     *  pick) based on the empty snapshot (issue #290). */
    val locked: Boolean = false,
    /** Title pinned to the Countdown widget; null = automatic, and always
     *  null while locked so the pin cannot leak which title is awaited. */
    val countdownItemId: String? = null,
)

/** Storage reads and RemoteViews work must stay off the main thread. */
internal val widgetExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "seriee-widget").apply { isDaemon = true }
}

internal fun loadWidgetSnapshot(context: Context): WidgetSnapshot {
    val repo = SerieeRepository(context)
    // Issue #102: widgets sit outside the app lock, so a locked app hands
    // them an empty library (see WidgetData.visibleItems).
    val locked = repo.loadAppLock()
    return WidgetSnapshot(
        // Locked widgets render the neutral empty state, so skip loading
        // (and parsing) the whole library/history only to discard it.
        items = if (locked) emptyList() else repo.loadItems(),
        history = if (locked) emptyList() else repo.loadHistory(),
        palette = loadWidgetPalette(context),
        weeklyGoal = repo.loadWeeklyGoal(),
        streakDays = if (locked) 0 else repo.loadStreakDays(),
        locked = locked,
        countdownItemId = if (locked) null else repo.loadCountdownWidgetItemId(),
    )
}

/**
 * Base class for the feature widgets. Mirrors [SerieeWidgetProvider]: updates
 * run on a background executor, the daily alarm is (re)armed through the main
 * provider, and every render starts from a freshly loaded [WidgetSnapshot].
 */
abstract class SerieeWidgetBase : AppWidgetProvider() {

    /**
     * Hunt5 D-M1: renders run on [widgetExecutor], so the broadcast must
     * be held open with goAsync until the render lands — otherwise a
     * cold process can be killed as soon as onReceive returns and the
     * update (and, for feature-only placements, the daily re-arm) is
     * lost. The PendingResult is handed to onUpdate /
     * onAppWidgetOptionsChanged on this same instance; anything not
     * handed off (enable/disable/delete, rejected ids) finishes here.
     */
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

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = consumePending()
        // #336: providers are exported for APPWIDGET_UPDATE, so any app
        // can spoof this broadcast. Only render ids actually placed for
        // this provider, and coalesce bursts (see WidgetUpdateGuard).
        val placed = placedWidgetIds(context, appWidgetManager, javaClass, appWidgetIds)
        if (placed.isEmpty()) {
            pending?.finish()
            return
        }
        // Re-arm synchronously, before any async render: the daily
        // chain must survive even if this process dies right after.
        SerieeWidgetProvider.scheduleRefresh(context)
        val waitMs = WidgetUpdateGuard.acquireOrWaitMs(javaClass.name)
        if (waitMs > 0L) {
            // Hunt5 D-L2: a burst inside the guard window (e.g. a spoof
            // consumed it) must not drop this update — render once the
            // window closes instead of never.
            if (!WidgetUpdateGuard.tryScheduleTrailing(javaClass.name)) {
                pending?.finish(); return
            }
            Handler(Looper.getMainLooper()).postDelayed({
                WidgetUpdateGuard.clearTrailing(javaClass.name)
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
            // Trailing render (hunt5 D-L2): a resize inside the guard
            // window still renders once the window closes.
            if (!WidgetUpdateGuard.tryScheduleTrailing(javaClass.name + "#options")) {
                pending?.finish(); return
            }
            Handler(Looper.getMainLooper()).postDelayed({
                WidgetUpdateGuard.clearTrailing(javaClass.name + "#options")
                WidgetUpdateGuard.noteRun(javaClass.name + "#options")
                enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
            }, waitMs)
            return
        }
        enqueueUpdate(context, appWidgetManager, placed) { pending?.finish() }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        // Spoofed onEnabled with nothing placed must not arm the alarm.
        val placed = runCatching {
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, javaClass)).isNotEmpty()
        }.getOrDefault(false)
        if (placed) SerieeWidgetProvider.scheduleRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // The daily alarm is shared by every widget kind: this only cancels
        // it when no Seriee widget (main or feature) remains placed (#168).
        SerieeWidgetProvider.cancelRefreshIfNoWidgetsPlaced(context)
    }

    protected fun enqueueUpdate(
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
        // Hunt4 H: coalesce bursts (resize steps, repeated broadcasts)
        // per provider class — provider instances are recreated per
        // broadcast, so the queue lives in a static registry. Ids that
        // arrive while a pass runs merge into one follow-up pass with a
        // fresh snapshot instead of queueing a full reload each.
        // Hunt5 D-M1: onComplete (the broadcast's goAsync finish) runs
        // only after the batch carrying these ids has rendered.
        val coalescer = WidgetEnqueueCoalescer.forKey(javaClass.name)
        val first = coalescer.offer(appWidgetIds, onComplete) ?: return
        try {
        widgetExecutor.execute {
            var batch: IntArray? = first
            while (batch != null) {
                runCatching {
                    renderAll(appContext, appWidgetManager, batch, loadWidgetSnapshot(appContext))
                }.onFailure { err ->
                    AppLogger.w("Widget", "Failed to refresh ${javaClass.simpleName}", err)
                }
                val (next, callbacks) = coalescer.nextBatch()
                callbacks.forEach { runCatching { it() } }
                batch = next
            }
        }
        } catch (err: Throwable) {
            // Executor rejected: unstick the coalescer (hunt10 L7).
            val (_, callbacks) = coalescer.nextBatch()
            callbacks.forEach { runCatching { it() } }
            AppLogger.w("Widget", "Widget update enqueue failed", err)
        }
    }

    /**
     * How many [rowDp]-tall rows fit this widget's current height
     * (hunt4 H): the 3-row widgets clipped their last row (and its +1
     * target) at their 110dp minimum height. Unknown height (launcher
     * reports none) keeps the full 3 rows.
     */
    protected fun rowCapacity(
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        rowDp: Int,
    ): Int {
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            .takeIf { it > 0 }
            ?: options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        return widgetRowsForHeight(heightDp, rowDp)
    }

    /**
     * Renders every id from one shared [snapshot]; call on [widgetExecutor].
     * Lets a fan-out load library + history once and share it across all
     * placed widgets instead of re-reading storage per widget.
     */
    internal fun renderAll(
        appContext: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        snapshot: WidgetSnapshot,
    ) {
        for (id in appWidgetIds) {
            // Hunt4 H: one bad id must not cancel its siblings.
            runCatching {
                appWidgetManager.updateAppWidget(id, render(appContext, appWidgetManager, id, snapshot))
            }.recoverCatching { err ->
                // One retry (hunt10 M11): a transient binder/host failure
                // must not freeze the widget on stale (or unblanked) data.
                AppLogger.w("Widget", "Render retry ${javaClass.simpleName} id=$id", err)
                appWidgetManager.updateAppWidget(id, render(appContext, appWidgetManager, id, snapshot))
            }.onFailure { err ->
                AppLogger.w("Widget", "Failed to render ${javaClass.simpleName} id=$id", err)
            }
        }
    }

    protected abstract fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetSnapshot,
    ): RemoteViews

    /**
     * Creates the RemoteViews for [layoutRes], paints the themed surface
     * behind [R.id.widget_surface_bg] and wires the whole surface to open the
     * app. [minW]/[maxW]/[minH]/[maxH] are the dp clamps used to size the
     * painted surface, mirroring the main widget's approach.
     */
    protected fun baseViews(
        context: Context,
        layoutRes: Int,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        palette: SeriePalette,
        minW: Float = 180f,
        maxW: Float = 320f,
        minH: Float = 100f,
        maxH: Float = 260f,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutRes)
        paintSurface(context, views, appWidgetManager, appWidgetId, palette, minW, maxW, minH, maxH)
        views.setOnClickPendingIntent(R.id.widget_surface_bg, openAppPendingIntent(context))
        return views
    }

    /** Shows [emptyId] and hides [contentIds] (or the reverse) for the empty state. */
    protected fun setEmpty(views: RemoteViews, empty: Boolean, emptyId: Int, vararg contentIds: Int) {
        views.setViewVisibility(emptyId, if (empty) View.VISIBLE else View.GONE)
        for (id in contentIds) views.setViewVisibility(id, if (empty) View.GONE else View.VISIBLE)
    }
}

/** Paints the themed root surface of a widget, like the main widget does. */
internal fun paintSurface(
    context: Context,
    views: RemoteViews,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    palette: SeriePalette,
    minW: Float = 180f,
    maxW: Float = 320f,
    minH: Float = 100f,
    maxH: Float = 260f,
) {
    val density = context.resources.displayMetrics.density
    val renderDensity = density.coerceIn(0.85f, 1f)
    fun px(value: Float): Int = (value * renderDensity).toInt().coerceAtLeast(2)
    val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
    val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minW.toInt())
    val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxW.toInt())
    val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minH.toInt())
    val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxH.toInt())
    val widthDp = ((minWidth + maxWidth) / 2f).coerceIn(minW, maxW)
    val heightDp = ((minHeight + maxHeight) / 2f).coerceIn(minH, maxH)
    val style = widgetSurfaceStyle(palette, WidgetSurfaceKind.Root, renderDensity)
    views.setImageViewBitmap(
        R.id.widget_surface_bg,
        widgetSurface(
            widthPx = px(widthDp),
            heightPx = px(heightDp),
            fill = palette.surface.toArgb(),
            border = palette.border.toArgb(),
            borderPx = style.borderPx,
            radiusPx = style.radiusPx,
            shadow = style.shadow,
            shadowOffsetPx = style.shadowOffsetPx,
            chamferPx = style.chamferPx,
        ),
    )
}

/** A palette-tinted rounded card bitmap, used behind rows and buttons. */
internal fun cardBitmap(palette: SeriePalette, widthPx: Int, heightPx: Int, density: Float): Bitmap {
    val style = widgetSurfaceStyle(palette, WidgetSurfaceKind.Card, density)
    return widgetSurface(
        widthPx = widthPx,
        heightPx = heightPx,
        fill = palette.card.toArgb(),
        border = palette.border.toArgb(),
        borderPx = style.borderPx,
        radiusPx = style.radiusPx,
        shadow = style.shadow,
        shadowOffsetPx = style.shadowOffsetPx,
        chamferPx = style.chamferPx,
    )
}

/** A palette-primary button bitmap (the +1 / dice buttons), shaped per style. */
internal fun accentBitmap(palette: SeriePalette, widthPx: Int, heightPx: Int, density: Float): Bitmap {
    val style = widgetSurfaceStyle(palette, WidgetSurfaceKind.Button, density)
    return widgetSurface(
        widthPx = widthPx,
        heightPx = heightPx,
        fill = palette.primary.toArgb(),
        border = palette.border.toArgb(),
        borderPx = style.borderPx,
        radiusPx = style.radiusPx,
        shadow = style.shadow,
        shadowOffsetPx = style.shadowOffsetPx,
        chamferPx = style.chamferPx,
    )
}

internal fun renderDensity(context: Context): Float =
    context.resources.displayMetrics.density.coerceIn(0.85f, 1f)

internal fun dpPx(context: Context, dp: Float): Int =
    (dp * renderDensity(context)).toInt().coerceAtLeast(2)

// ---------------------------------------------------------------------
// PendingIntents
// ---------------------------------------------------------------------

/** Unique per-item data URI so two items can never share a PendingIntent. */
internal fun itemUri(itemId: String): Uri = Uri.parse("seriee://item/${Uri.encode(itemId)}")

internal fun openAppPendingIntent(context: Context, dest: String? = null): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        if (dest != null) {
            putExtra(MainActivity.EXTRA_WIDGET_DEST, dest)
            putExtra(
                MainActivity.EXTRA_LAUNCH_TOKEN,
                SerieeRepository(context).widgetLaunchToken()
            )
            data = Uri.parse("seriee://dest/$dest")
        }
    }
    return PendingIntent.getActivity(
        context,
        dest?.hashCode() ?: 0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun detailPendingIntent(context: Context, itemId: String): PendingIntent {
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

/** Same +1 flow as the main widget: the non-exported [WidgetIncrementReceiver]. */
internal fun incrementPendingIntent(
    context: Context, itemId: String,
    expectedSeason: Int = -1, expectedEpisode: Int = -1,
): PendingIntent {
    val intent = Intent(context, WidgetIncrementReceiver::class.java).apply {
        action = SerieeWidgetProvider.ACTION_INCREMENT
        data = itemUri(itemId)
        putExtra(SerieeWidgetProvider.EXTRA_ITEM_ID, itemId)
        // The episode this row displayed (hunt10 H2): a stale/double tap
        // must not advance a different episode than the user saw.
        putExtra(SerieeWidgetProvider.EXTRA_EXPECTED_SEASON, expectedSeason)
        putExtra(SerieeWidgetProvider.EXTRA_EXPECTED_EPISODE, expectedEpisode)
    }
    return PendingIntent.getBroadcast(
        context,
        itemId.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun incrementPendingIntent(context: Context, item: MediaItem): PendingIntent {
    val next = com.seriee.app.data.EpisodeProgressRules.increment(item)
    return incrementPendingIntent(context, item.id, next?.season ?: -1, next?.episode ?: -1)
}

// ---------------------------------------------------------------------
// Posters
// ---------------------------------------------------------------------

/**
 * The item's poster as a centre-cropped, rounded bitmap of [widthPx] x
 * [heightPx]. Local posters (see PosterStore) are decoded from disk; anything
 * else — remote URLs, missing files, decode failures — falls back to a
 * palette tile with the title's initial, exactly like the in-app placeholder.
 */
internal fun posterBitmap(
    context: Context,
    item: MediaItem,
    palette: SeriePalette,
    widthPx: Int,
    heightPx: Int,
): Bitmap {
    val file = posterFile(context, item)
    if (file != null) {
        runCatching { decodePoster(file, widthPx, heightPx) }.getOrNull()?.let { return it }
    }
    return initialTile(item.title, palette, widthPx, heightPx)
}

private fun posterFile(context: Context, item: MediaItem): File? =
    // Only app-local `posters/...` files that resolve inside the poster
    // store (#334). An absolute path planted by a crafted backup must
    // not surface arbitrary app-readable images on the home screen.
    PosterStore.fileFor(context, item.poster)

private fun decodePoster(file: File, widthPx: Int, heightPx: Int): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Undecodable poster" }
    var sample = 1
    // Cap EACH dimension (hunt10 M8): && let a 30000x200 panorama decode
    // full-size. Sample until both fit ~2x target, bounded iterations.
    while (sample < 64 &&
        (bounds.outWidth / sample > widthPx * 2 || bounds.outHeight / sample > heightPx * 2)
    ) {
        sample *= 2
    }
    val raw = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: throw IllegalStateException("Poster decode failed")
    // BitmapFactory ignores EXIF orientation (Coil applies it in-app), so a
    // gallery poster that skipped the import downscale would show sideways
    // here. Bake the tag into the pixels before cropping.
    val decoded = PosterStore.applyExifOrientation(file, raw)
    // Centre-crop to the target aspect, then clip to rounded corners.
    val scale = maxOf(widthPx.toFloat() / decoded.width, heightPx.toFloat() / decoded.height)
    val srcW = (widthPx / scale).toInt().coerceIn(1, decoded.width)
    val srcH = (heightPx / scale).toInt().coerceIn(1, decoded.height)
    val src = Rect(
        (decoded.width - srcW) / 2,
        (decoded.height - srcH) / 2,
        (decoded.width - srcW) / 2 + srcW,
        (decoded.height - srcH) / 2 + srcH,
    )
    val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val radius = minOf(widthPx, heightPx) * 0.08f
    val clip = Path().apply {
        addRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, Path.Direction.CW)
    }
    canvas.clipPath(clip)
    canvas.drawBitmap(decoded, src, RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
    if (decoded !== raw) decoded.recycle()
    if (raw !== out) raw.recycle()
    return out
}

/** Palette tile with the title's first letter, drawn like a widget surface. */
internal fun initialTile(title: String, palette: SeriePalette, widthPx: Int, heightPx: Int): Bitmap {
    val square = palette.isMetro || palette.isCyber
    val bitmap = widgetSurface(
        widthPx = widthPx,
        heightPx = heightPx,
        fill = palette.card.toArgb(),
        border = palette.border.toArgb(),
        borderPx = if (palette.isMetro) 0f else if (palette.isNeoBrutalist) 2f else 1f,
        radiusPx = if (square) 0f else minOf(widthPx, heightPx) * 0.08f,
        shadow = if (palette.isNeoBrutalist) palette.border.toArgb() else null,
        shadowOffsetPx = if (palette.isNeoBrutalist) 2f else 0f,
        chamferPx = if (palette.isCyber) minOf(widthPx, heightPx) * 0.06f else 0f,
    )
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.primaryForeground.toArgb()
        textAlign = Paint.Align.CENTER
        textSize = heightPx * 0.44f
        isFakeBoldText = true
    }
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val baseline = heightPx / 2f - (paint.descent() + paint.ascent()) / 2f
    canvas.drawText(letter, widthPx / 2f, baseline, paint)
    return bitmap
}

// ---------------------------------------------------------------------
// Refresh fan-out
// ---------------------------------------------------------------------

/**
 * Triggers an update pass on every feature widget that is currently placed,
 * so one data change (or the daily alarm) refreshes all of them at once.
 */
internal object WidgetFanout {

    private val providerClasses: List<Class<out SerieeWidgetBase>> = listOf(
        AiringTodayWidgetProvider::class.java,
        CountdownWidgetProvider::class.java,
        WeeklyStatsWidgetProvider::class.java,
        RandomPickWidgetProvider::class.java,
        ContinueWatchingWidgetProvider::class.java,
        QuickActionsWidgetProvider::class.java,
        CatchUpWidgetProvider::class.java,
        MiniCalendarWidgetProvider::class.java,
        BacklogWidgetProvider::class.java,
        WeeklyGoalWidgetProvider::class.java,
        OnThisDayWidgetProvider::class.java,
        PosterWallWidgetProvider::class.java,
        TonightWidgetProvider::class.java,
    )

    /** Placed-widget count per feature provider, for the shared-alarm check. */
    fun placedWidgetCounts(context: Context): List<Int> {
        val manager = AppWidgetManager.getInstance(context)
        return providerClasses.map { cls ->
            manager.getAppWidgetIds(ComponentName(context, cls)).size
        }
    }

    // Hunt4 H: bursts of data changes coalesce into at most one
    // running pass plus one follow-up, instead of a full snapshot +
    // render of every widget per change.
    private val coalescer = WidgetFanoutCoalescer()

    fun notifyChanged(context: Context, onComplete: (() -> Unit)? = null) {
        if (!coalescer.request(onComplete)) return
        val appContext = context.applicationContext
        try {
        val manager = AppWidgetManager.getInstance(appContext)
        widgetExecutor.execute {
            var owed = true
            while (owed) {
            runCatching {
                // Check placement first: with no feature widget on the
                // launcher (the common case) there is nothing to render,
                // so the full library + history snapshot load is skipped
                // entirely instead of being paid on every edit burst.
                val placed = providerClasses.mapNotNull { cls ->
                    runCatching {
                        val ids = manager.getAppWidgetIds(ComponentName(appContext, cls))
                        if (ids.isEmpty()) null else cls to ids
                    }.onFailure { err ->
                        AppLogger.w("Widget", "Fan-out check failed for ${cls.simpleName}", err)
                    }.getOrNull()
                }
                if (placed.isEmpty()) return@runCatching
                // A feature widget is placed, so the shared daily refresh
                // must stay armed even when the main widget is not.
                SerieeWidgetProvider.scheduleRefresh(appContext)
                // Load the full library + history once and share across every
                // placed widget; no per-widget re-read or concurrent work.
                val snapshot = loadWidgetSnapshot(appContext)
                for ((cls, ids) in placed) {
                    runCatching {
                        cls.getDeclaredConstructor().newInstance()
                            .renderAll(appContext, manager, ids, snapshot)
                    }.onFailure { err ->
                        AppLogger.w("Widget", "Fan-out failed for ${cls.simpleName}", err)
                    }
                }
            }.onFailure { err ->
                AppLogger.w("Widget", "Fan-out failed to load snapshot", err)
            }
            val (again, callbacks) = coalescer.finishBatch()
            callbacks.forEach { runCatching { it() } }
            owed = again
            }
        }
        } catch (err: Throwable) {
            val (_, callbacks) = coalescer.finishBatch()
            callbacks.forEach { runCatching { it() } }
            AppLogger.w("Widget", "Widget fan-out enqueue failed", err)
        }
    }
}

/**
 * Rows of [rowDp] (plus [gapDp] between them) that fit under a
 * [headerDp] header in [heightDp]; at least 1, at most [maxRows].
 * heightDp <= 0 (unknown) yields [maxRows].
 */
internal fun widgetRowsForHeight(
    heightDp: Int,
    rowDp: Int,
    headerDp: Int = 56,
    gapDp: Int = 4,
    maxRows: Int = 3,
): Int {
    if (heightDp <= 0) return maxRows
    val available = heightDp - headerDp
    if (available < rowDp) return 1
    return ((available + gapDp) / (rowDp + gapDp)).coerceIn(1, maxRows)
}

/**
 * Coalesces widget update requests for one provider: the first offer
 * runs now, offers during a pass merge their ids into a single
 * follow-up batch returned by [drain].
 */
internal class WidgetUpdateCoalescer {
    private var running = false
    private val pending = linkedSetOf<Int>()
    // Completion callbacks (goAsync finishes) for the running batch and
    // for ids merged into the follow-up batch respectively.
    private var currentCallbacks = mutableListOf<() -> Unit>()
    private var pendingCallbacks = mutableListOf<() -> Unit>()

    /** Ids to run immediately, or null when merged into the next pass. */
    @Synchronized
    fun offer(ids: IntArray, onComplete: (() -> Unit)? = null): IntArray? {
        if (running) {
            pending.addAll(ids.toList())
            if (onComplete != null) pendingCallbacks += onComplete
            return null
        }
        running = true
        if (onComplete != null) currentCallbacks += onComplete
        return ids
    }

    /**
     * The batch that just finished is done: returns the next merged
     * batch (null when idle, marking the coalescer free) together with
     * the finished batch's completion callbacks.
     */
    @Synchronized
    fun nextBatch(): Pair<IntArray?, List<() -> Unit>> {
        val finished = currentCallbacks
        currentCallbacks = pendingCallbacks
        pendingCallbacks = mutableListOf()
        if (pending.isEmpty()) {
            running = false
            return null to finished
        }
        val next = pending.toIntArray()
        pending.clear()
        return next to finished
    }

    /** Next merged batch, or null when idle (marks the coalescer free). */
    @Synchronized
    fun drain(): IntArray? = nextBatch().first
}

/** Static per-provider coalescers (provider instances are per-broadcast). */
internal object WidgetEnqueueCoalescer {
    private val byKey = mutableMapOf<String, WidgetUpdateCoalescer>()

    @Synchronized
    fun forKey(key: String): WidgetUpdateCoalescer = byKey.getOrPut(key) { WidgetUpdateCoalescer() }
}

/** Boolean dirty-flag coalescer for the all-widget fan-out. */
internal class WidgetFanoutCoalescer {
    private var running = false
    private var dirty = false
    private var currentCallbacks = mutableListOf<() -> Unit>()
    private var pendingCallbacks = mutableListOf<() -> Unit>()

    /** True when the caller should start a pass now. */
    @Synchronized
    fun request(onComplete: (() -> Unit)? = null): Boolean {
        if (running) {
            dirty = true
            if (onComplete != null) pendingCallbacks += onComplete
            return false
        }
        running = true
        if (onComplete != null) currentCallbacks += onComplete
        return true
    }

    /**
     * Ends the current pass: whether another is owed (changes arrived
     * mid-pass), plus the finished pass's completion callbacks.
     */
    @Synchronized
    fun finishBatch(): Pair<Boolean, List<() -> Unit>> {
        val finished = currentCallbacks
        currentCallbacks = pendingCallbacks
        pendingCallbacks = mutableListOf()
        if (dirty) {
            dirty = false
            return true to finished
        }
        running = false
        return false to finished
    }

    /** True when another pass is owed (changes arrived mid-pass). */
    @Synchronized
    fun finish(): Boolean = finishBatch().first
}

/**
 * #336 spoof guards for the exported widget providers. A broadcast
 * claiming APPWIDGET_UPDATE/DELETED/DISABLED can be sent by any app
 * with an explicit intent, so handlers verify against the ids the
 * system actually has placed, and update bursts are coalesced.
 */
internal fun placedWidgetIds(
    context: Context,
    manager: AppWidgetManager,
    providerClass: Class<*>,
    claimedIds: IntArray,
): IntArray {
    val placed = manager.getAppWidgetIds(ComponentName(context, providerClass)).toSet()
    return claimedIds.filter { it in placed }.toIntArray()
}

internal object WidgetUpdateGuard {
    // 30s (hunt10 M1): spoofed APPWIDGET_UPDATE/OPTIONS bursts can force
    // at most 2 renders/min/provider; legitimate data changes go through
    // notifyChanged, which is not guard-limited.
    private const val MIN_INTERVAL_MS = 30_000L
    private val trailingScheduled = mutableSetOf<String>()

    /** True once per window for a trailing render; further spoofs drop. */
    @Synchronized
    fun tryScheduleTrailing(providerName: String): Boolean =
        trailingScheduled.add(providerName)

    @Synchronized
    fun clearTrailing(providerName: String) { trailingScheduled.remove(providerName) }
    private val lastRunMs = mutableMapOf<String, Long>()

    /** True at most once per [MIN_INTERVAL_MS] per provider class. */
    @Synchronized
    fun tryAcquire(providerName: String, nowMs: Long = System.currentTimeMillis()): Boolean =
        acquireOrWaitMs(providerName, nowMs) == 0L

    /**
     * 0 when the caller may run now (recording the run), otherwise how
     * long until the window closes. Hunt5 D-L2: callers schedule a
     * trailing render after that wait instead of dropping the update,
     * so a spoofed broadcast consuming the window cannot suppress a
     * legitimate update/resize until the next notify.
     */
    @Synchronized
    fun acquireOrWaitMs(providerName: String, nowMs: Long = System.currentTimeMillis()): Long {
        val last = lastRunMs[providerName] ?: 0L
        val elapsed = nowMs - last
        // A backwards clock jump (TIME_SET/NTP) would otherwise turn into
        // an hours-long postDelayed while the broadcast's PendingResult is
        // held; a negative elapsed counts as the window being over.
        if (elapsed in 0 until MIN_INTERVAL_MS) return MIN_INTERVAL_MS - elapsed
        lastRunMs[providerName] = nowMs
        return 0L
    }

    /** Records a trailing render so the next window starts from it. */
    @Synchronized
    fun noteRun(providerName: String, nowMs: Long = System.currentTimeMillis()) {
        lastRunMs[providerName] = nowMs
    }
}
