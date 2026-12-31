package com.seriee.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.PowerManager
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.SerieeRepository
import com.seriee.app.ui.CyberAccent
import com.seriee.app.ui.CyberColors
import com.seriee.app.ui.CustomThemeColors
import com.seriee.app.ui.MetroAccent
import com.seriee.app.ui.MetroColors
import com.seriee.app.ui.NeoBrutalistColors
import com.seriee.app.ui.NeoTone
import com.seriee.app.ui.SeriePalette
import com.seriee.app.ui.effectiveThemeStyle
import com.seriee.app.ui.applyPosterAccent
import com.seriee.app.ui.resolvePalette

/**
 * Widget-only appearance helpers.
 *
 * RemoteViews cannot tint shape drawables, so surfaces are painted into small
 * bitmaps with the same palette the app is currently using. That keeps the
 * widget in sync with every style: Classic, AMOLED, glass, custom and
 * Neo-Brutalism (including its hard offset shadow).
 */

/** Resolves the palette the home-screen widget should mirror. */
private val paletteLock = Any()

internal fun loadWidgetPalette(context: Context): SeriePalette =
    synchronized(paletteLock) { loadWidgetPaletteLocked(context) }

private fun loadWidgetPaletteLocked(context: Context): SeriePalette {
    val repo = SerieeRepository(context)
    val mode = repo.loadThemeMode()
    val style = repo.loadThemeStyle()
    val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val dark = when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    // Mirror the app exactly (#325): Custom extras (token overrides, photo
    // surface opacity) and the battery-saver AMOLED switch both feed the
    // same resolvePalette the app uses.
    val powerSave = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.isPowerSaveMode == true
    val effectiveStyle = effectiveThemeStyle(
        style = style,
        dark = dark,
        batterySaverAmoled = repo.loadBatterySaverAmoled(),
        powerSave = powerSave,
    )
    val dynamicScheme = if (effectiveStyle == AppThemeStyle.MaterialYou && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }
    // Mirror the stored Metro/Cyber/Neo accent (hunt5): the accent lives
    // in snapshot-state singletons whose only other initialisation is the
    // app ViewModel, so a cold-process widget update (reboot, force-stop,
    // periodic refresh) resolved the default Cyan/Cyan/Yellow instead of
    // the user's pick until the app was opened again.
    applyStoredWidgetAccents(
        metroAccentName = repo.loadMetroAccent(),
        cyberAccentName = repo.loadCyberAccent(),
        neoToneName = repo.loadNeoTone(),
    )
    // Mirror the poster-following accent the app is showing (hunt4-I):
    // the open detail's colour is persisted for exactly this, and the
    // Metro/Cyber singletons get the same override the app applies.
    val posterAccent = if (repo.loadPosterAccent()) {
        repo.loadPosterAccentColor()?.let { Color(it) }
    } else {
        null
    }
    com.seriee.app.ui.MetroColors.setPosterOverride(
        if (effectiveStyle == AppThemeStyle.Metro) posterAccent else null
    )
    com.seriee.app.ui.CyberColors.setPosterOverride(
        if (effectiveStyle == AppThemeStyle.Cyber) posterAccent else null
    )
    return applyPosterAccent(resolvePalette(
        mode = mode,
        style = effectiveStyle,
        systemDark = systemDark,
        custom = CustomThemeColors(
            accent = Color(repo.loadCustomAccent()),
            backgroundStart = Color(repo.loadCustomBackgroundStart()),
            backgroundEnd = Color(repo.loadCustomBackgroundEnd()),
            gradient = repo.loadCustomGradient(),
            glass = repo.loadCustomGlass(),
            highContrast = repo.loadCustomHighContrast(),
            extras = repo.loadCustomExtras(),
        ),
        dynamicScheme = dynamicScheme,
        reduceTransparency = repo.loadReduceTransparency(),
    ), posterAccent)
}

/**
 * Pushes the persisted Metro/Cyber/Neo accent choices into their
 * singletons so [resolvePalette] sees the user's pick in a cold process.
 * Split out of [loadWidgetPalette] so it is unit-testable without a
 * Context/repository.
 */
internal fun applyStoredWidgetAccents(
    metroAccentName: String?,
    cyberAccentName: String?,
    neoToneName: String?,
) {
    MetroColors.setAccent(MetroAccent.fromName(metroAccentName))
    CyberColors.setAccent(CyberAccent.fromName(cyberAccentName))
    NeoBrutalistColors.setTone(NeoTone.fromName(neoToneName))
}

/** Which widget surface a bitmap backs; drives radius/border/shadow. */
internal enum class WidgetSurfaceKind { Root, Card, Button }

/** Shape treatment for one widget surface, in px at the render density. */
internal data class WidgetSurfaceStyle(
    val radiusPx: Float,
    /** Cyber cut-corner size (top-start + bottom-end); 0 = no chamfer. */
    val chamferPx: Float,
    val borderPx: Float,
    val shadow: Int?,
    val shadowOffsetPx: Float,
)

/**
 * Widget shapes follow the app style (#329): Metro is square with no
 * outline, Cyber is chamfered with a neon edge, Neo keeps its hard offset
 * shadow — in the palette border colour, so Neo dark gets the cream
 * shadow/border the app uses instead of invisible black-on-dark — and
 * every other style keeps the rounded treatment.
 */
internal fun widgetSurfaceStyle(
    palette: SeriePalette,
    kind: WidgetSurfaceKind,
    density: Float,
): WidgetSurfaceStyle {
    val baseRadiusDp = when (kind) {
        WidgetSurfaceKind.Root -> 16f
        WidgetSurfaceKind.Card -> 10f
        WidgetSurfaceKind.Button -> 8f
    }
    val neo = palette.isNeoBrutalist
    val radiusDp = when {
        palette.isMetro || palette.isCyber -> 0f
        neo -> if (kind == WidgetSurfaceKind.Button) 6f else 8f
        else -> baseRadiusDp
    }
    // Same cut as the app's cyberChamfer(): 55% of the corner size, 3–14dp.
    val chamferDp = if (palette.isCyber) (baseRadiusDp * 0.55f).coerceIn(3f, 14f) else 0f
    val borderDp = when {
        palette.isMetro -> 0f
        neo -> if (kind == WidgetSurfaceKind.Root) 2.5f else 2f
        kind == WidgetSurfaceKind.Button -> if (palette.isCyber) 1f else 0f
        else -> 1f
    }
    return WidgetSurfaceStyle(
        radiusPx = radiusDp * density,
        chamferPx = chamferDp * density,
        borderPx = borderDp * density,
        shadow = if (neo) palette.border.toArgb() else null,
        shadowOffsetPx = if (neo) (if (kind == WidgetSurfaceKind.Root) 3f else 2f) * density else 0f,
    )
}

/**
 * Draws a surface into a bitmap so it can be used as a RemoteViews image
 * background. [shadow] adds the hard bottom-right offset used by
 * Neo-Brutalism; translucent [fill] values keep glass surfaces see-through;
 * [chamferPx] cuts the top-start and bottom-end corners (Cyber) instead of
 * rounding them.
 */
internal fun widgetSurface(
    widthPx: Int,
    heightPx: Int,
    fill: Int,
    border: Int?,
    borderPx: Float,
    radiusPx: Float,
    shadow: Int? = null,
    shadowOffsetPx: Float = 0f,
    chamferPx: Float = 0f,
): Bitmap {
    val width = widthPx.coerceAtLeast(2)
    val height = heightPx.coerceAtLeast(2)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val offset = if (shadow != null) shadowOffsetPx else 0f
    val right = width - offset
    val bottom = height - offset

    fun surfacePath(left: Float, top: Float, rightEdge: Float, bottomEdge: Float): Path {
        val path = Path()
        if (chamferPx > 0f) {
            val cut = chamferPx.coerceAtMost(minOf(rightEdge - left, bottomEdge - top) / 2f)
            path.moveTo(left + cut, top)
            path.lineTo(rightEdge, top)
            path.lineTo(rightEdge, bottomEdge - cut)
            path.lineTo(rightEdge - cut, bottomEdge)
            path.lineTo(left, bottomEdge)
            path.lineTo(left, top + cut)
            path.close()
        } else {
            path.addRoundRect(
                RectF(left, top, rightEdge, bottomEdge),
                radiusPx,
                radiusPx,
                Path.Direction.CW,
            )
        }
        return path
    }

    if (shadow != null && offset > 0f) {
        paint.color = shadow
        canvas.drawPath(surfacePath(offset, offset, width.toFloat(), height.toFloat()), paint)
    }

    paint.color = fill
    canvas.drawPath(surfacePath(0f, 0f, right, bottom), paint)

    if (border != null && borderPx > 0f) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = borderPx
        paint.color = border
        val inset = borderPx / 2f
        canvas.drawPath(surfacePath(inset, inset, right - inset, bottom - inset), paint)
    }
    return bitmap
}
