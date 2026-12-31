package com.seriee.app.ui

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.WindowManager
import android.widget.Toast

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.io.File
import com.seriee.app.R
import com.seriee.app.debug.AppLogger
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.AppLanguage
import com.seriee.app.data.PosterLanguage
import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppLockTimeout
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.StartTab
import com.seriee.app.data.FabStyle
import com.seriee.app.reminder.ReminderScheduler
import com.seriee.app.widget.WidgetData
import kotlinx.coroutines.launch

private enum class MenuPage { Root, Language, Experiments, StartTab }

/** An accent preset plus the name screen readers announce for it. */
internal data class AccentPreset(val color: Color, val labelRes: Int)

/** Accent presets offered by the custom theme. */
internal val accentPresets = listOf(
    AccentPreset(Color(0xFF3B82F6), R.string.theme_accent_blue),
    AccentPreset(Color(0xFFF0559B), R.string.theme_accent_pink),
    AccentPreset(Color(0xFF8B5CF6), R.string.theme_accent_violet),
    AccentPreset(Color(0xFF10B981), R.string.theme_accent_green),
    AccentPreset(Color(0xFFF59E0B), R.string.theme_accent_amber),
    AccentPreset(Color(0xFFEF4444), R.string.theme_accent_red),
    AccentPreset(Color(0xFF06B6D4), R.string.theme_accent_cyan),
    AccentPreset(Color(0xFFF8FAFC), R.string.theme_accent_white)
)

/** A two-stop background gradient plus the name screen readers announce. */
internal data class GradientPreset(val start: Color, val end: Color, val labelRes: Int)

/** Two-stop background gradients for the custom theme. */
internal val gradientPresets = listOf(
    GradientPreset(Color(0xFF1D4ED8), Color(0xFF7C2A64), R.string.theme_gradient_blue_magenta),
    GradientPreset(Color(0xFF0EA5E9), Color(0xFF6366F1), R.string.theme_gradient_sky_indigo),
    GradientPreset(Color(0xFFF0559B), Color(0xFF8B5CF6), R.string.theme_gradient_pink_violet),
    GradientPreset(Color(0xFF10B981), Color(0xFF06B6D4), R.string.theme_gradient_green_cyan),
    GradientPreset(Color(0xFFF59E0B), Color(0xFFEF4444), R.string.theme_gradient_amber_red),
    GradientPreset(Color(0xFF64748B), Color(0xFF0F172A), R.string.theme_gradient_slate_black)
)

/** Compact theme-style grid columns in Look & Feel (device feedback:
 * two-column preview tiles pushed the accent choices a full screen down). */
internal const val LOOKFEEL_THEME_COLUMNS = 3

/** Accent swatches keep a 48dp touch target but pack edge-to-edge. */
internal const val LOOKFEEL_ACCENT_TOUCH_DP = 48

/** Localised TalkBack name for each Cyber neon accent swatch. */
private val CyberAccent.labelRes: Int
    get() = when (this) {
        CyberAccent.Cyan -> R.string.cyber_accent_cyan
        CyberAccent.Matrix -> R.string.cyber_accent_matrix
        CyberAccent.Magenta -> R.string.cyber_accent_magenta
        CyberAccent.Violet -> R.string.cyber_accent_violet
        CyberAccent.Amber -> R.string.cyber_accent_amber
        CyberAccent.Crimson -> R.string.cyber_accent_crimson
        CyberAccent.Lime -> R.string.cyber_accent_lime
        CyberAccent.Azure -> R.string.cyber_accent_azure
    }

private val MetroAccent.labelRes: Int
    get() = when (this) {
        MetroAccent.Lime -> R.string.metro_accent_lime
        MetroAccent.Green -> R.string.metro_accent_green
        MetroAccent.Emerald -> R.string.metro_accent_emerald
        MetroAccent.Teal -> R.string.metro_accent_teal
        MetroAccent.Cyan -> R.string.metro_accent_cyan
        MetroAccent.Cobalt -> R.string.metro_accent_cobalt
        MetroAccent.Indigo -> R.string.metro_accent_indigo
        MetroAccent.Violet -> R.string.metro_accent_violet
        MetroAccent.Pink -> R.string.metro_accent_pink
        MetroAccent.Magenta -> R.string.metro_accent_magenta
        MetroAccent.Crimson -> R.string.metro_accent_crimson
        MetroAccent.Red -> R.string.metro_accent_red
        MetroAccent.Orange -> R.string.metro_accent_orange
        MetroAccent.Amber -> R.string.metro_accent_amber
        MetroAccent.Yellow -> R.string.metro_accent_yellow
        MetroAccent.Brown -> R.string.metro_accent_brown
        MetroAccent.Olive -> R.string.metro_accent_olive
        MetroAccent.Steel -> R.string.metro_accent_steel
        MetroAccent.Mauve -> R.string.metro_accent_mauve
        MetroAccent.Taupe -> R.string.metro_accent_taupe
    }

/** Localised TalkBack name for each Neo-Brutalism tone swatch. */
private val NeoTone.labelRes: Int
    get() = when (this) {
        NeoTone.Yellow -> R.string.theme_tone_yellow
        NeoTone.Orange -> R.string.theme_tone_orange
        NeoTone.Pink -> R.string.theme_tone_pink
        NeoTone.Purple -> R.string.theme_tone_purple
        NeoTone.Blue -> R.string.theme_tone_blue
        NeoTone.Mint -> R.string.theme_tone_mint
    }

/**
 * Look & Feel panel opened from its own top-bar button (#583): the same
 * blurred Dialog presentation as Settings — same backdrop spec, dismiss
 * and back behaviour — instead of the old narrow dropdown list. There is
 * deliberately no search field. [onOpenStudio] launches the full-screen
 * Theme Studio for deep customisation.
 */
@Composable
fun SerieeThemeMenu(
    vm: SerieeViewModel,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current
    val systemDark = isSystemInDarkTheme()
    // Display size: MainActivity scales LocalDensity for the activity
    // composition, but a Dialog is a separate window and its content
    // renders at window density, so the scaled density is captured here
    // and re-provided inside the panel content below. The panel container
    // itself (width, padding, border) is measured in the dialog window
    // too, so its dp values are pre-multiplied by the same factor;
    // screenWidthDp/screenHeightDp are window dp.
    val scaledDensity = LocalDensity.current
    val uiScale = vm.uiScalePercent / 100f
    // maxHeight is applied inside the scaled content, so the screen cap
    // is divided by the scale to keep the physical height at 90% of the
    // screen at every display size.
    val maxHeight = minOf(
        760.dp,
        LocalConfiguration.current.screenHeightDp.dp * 0.90f / uiScale
    ).coerceAtLeast(120.dp)

    // Display-size preview state: while the slider is dragged, only the
    // preview sample inside the page follows the thumb (see UiSizeRow);
    // the ViewModel value — which rescales the whole app — is committed
    // once, when the thumb is released. Reset on every open, so an
    // interrupted drag never leaves a stale preview behind.
    var previewPercent by remember { mutableStateOf(vm.uiScalePercent) }
    // Poster language lives in Look & Feel (#532): a sub-page of the
    // panel instead of a Settings row.
    var showPosterLanguage by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            previewPercent = vm.uiScalePercent
            showPosterLanguage = false
        }
    }

    if (expanded) {
        Dialog(
            onDismissRequest = {
                // Accessibility/keyboard slider adjustment may change the
                // value without ever firing onValueChangeFinished;
                // committing a differing preview on dismiss keeps that
                // path from silently discarding the change.
                if (previewPercent != vm.uiScalePercent) {
                    vm.setUiScalePercent(previewPercent)
                }
                onDismiss()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            // Back presses are delivered to the dialog's own window.
            // Only intercept on the poster-language sub-page (return to
            // the panel); at the root, let the Dialog's own
            // predictive-back handling dismiss via onDismissRequest —
            // the same rule the Settings dialog follows.
            BackHandler(enabled = showPosterLanguage) {
                showPosterLanguage = false
            }
            val backdrop = overflowBackdropSpec(p)
            OverflowPopupBackdrop(backdrop)
            Surface(
                shape = backdrop.shape,
                color = p.overflowContainerColor(backdrop.cardAlpha),
                border = if (p.isNeoBrutalist) {
                    BorderStroke(2.5.dp * uiScale, p.border)
                } else {
                    null
                },
                shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp * uiScale,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    // Same 420dp cap as Settings, pre-multiplied so the
                    // scaled content keeps its layout width; never wider
                    // than the window (split-screen / narrow windows).
                    .widthIn(
                        max = minOf(
                            420.dp * uiScale,
                            LocalConfiguration.current.screenWidthDp.dp - 32.dp
                        ).coerceAtLeast(240.dp)
                    )
                    .fillMaxWidth()
                    .testTag("lookfeel-panel")
            ) {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    AnimatedContent(
                        targetState = showPosterLanguage,
                        label = "lookFeelPage",
                        transitionSpec = {
                            val slideSpec = motionSpecOrSnap(
                                reduceMotion,
                                tween<androidx.compose.ui.unit.IntOffset>(
                                    durationMillis = 220,
                                    easing = SerieeMotion.EaseOutExpo
                                )
                            )
                            val fadeInSpec = motionSpecOrSnap(
                                reduceMotion,
                                tween<Float>(
                                    durationMillis = 190,
                                    easing = SerieeMotion.StandardEasing
                                )
                            )
                            val fadeOutSpec = motionSpecOrSnap(
                                reduceMotion,
                                tween<Float>(
                                    durationMillis = 130,
                                    easing = SerieeMotion.StandardEasing
                                )
                            )
                            val transition = if (targetState) {
                                (slideInHorizontally(slideSpec) { it / 4 } +
                                    fadeIn(fadeInSpec)) togetherWith
                                    (slideOutHorizontally(slideSpec) { -it / 4 } +
                                        fadeOut(fadeOutSpec))
                            } else {
                                (slideInHorizontally(slideSpec) { -it / 4 } +
                                    fadeIn(fadeInSpec)) togetherWith
                                    (slideOutHorizontally(slideSpec) { it / 4 } +
                                        fadeOut(fadeOutSpec))
                            }
                            transition using SizeTransform(
                                clip = true,
                                sizeAnimationSpec = { _, _ ->
                                    motionSpecOrSnap(
                                        reduceMotion,
                                        tween(
                                            durationMillis = 220,
                                            easing = SerieeMotion.EaseOutExpo
                                        )
                                    )
                                }
                            )
                        }
                    ) { posterLanguagePage ->
                        if (posterLanguagePage) {
                            PosterLanguagePage(
                                maxHeight = maxHeight,
                                selected = vm.posterLanguage,
                                onBack = { showPosterLanguage = false },
                                onSelect = vm::setPosterLanguage
                            )
                        } else {
                            ThemePage(
                                vm = vm,
                                systemDark = systemDark,
                                maxHeight = maxHeight,
                                onBack = onDismiss,
                                onCustomize = {
                                    onDismiss()
                                    onOpenStudio()
                                },
                                previewPercent = previewPercent,
                                onPreviewChange = { previewPercent = it },
                                onPreviewFinished = {
                                    vm.setUiScalePercent(previewPercent)
                                },
                                onPosterLanguage = { showPosterLanguage = true }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Backdrop treatment for the overflow popup, following the active theme's character. */
private data class OverflowBackdropSpec(
    val blurRadius: Dp,
    val dimAmount: Float,
    val cardAlpha: Float,
    val shape: Shape
)

private fun overflowBackdropSpec(p: SeriePalette): OverflowBackdropSpec {
    val spec = overflowBackdropSpecForStyle(p)
    // Reduce transparency: no window blur and a fully opaque card, whatever
    // the style would otherwise do. The dim stays — it is a scrim, not a
    // translucent material, and it keeps the menu readable.
    return if (p.reduceTransparency) {
        spec.copy(blurRadius = 0.dp, cardAlpha = 1f)
    } else {
        spec
    }
}

private fun overflowBackdropSpecForStyle(p: SeriePalette): OverflowBackdropSpec = when {
    // Frost: the strongest blur, and the card itself turns translucent so the
    // frosted backdrop shows through it.
    p.isGlass -> OverflowBackdropSpec(
        blurRadius = 28.dp,
        dimAmount = 0.10f,
        cardAlpha = 0.85f,
        shape = RoundedCornerShape(24.dp)
    )
    // Metro is flat by character: no blur, square corners, a plain dim instead.
    p.isMetro -> OverflowBackdropSpec(
        blurRadius = 0.dp,
        dimAmount = 0.45f,
        cardAlpha = 1f,
        shape = RoundedCornerShape(0.dp)
    )
    // Cyber is a solid console panel: no blur, a deep dim, chamfered corners.
    p.isCyber -> OverflowBackdropSpec(
        blurRadius = 0.dp,
        dimAmount = 0.55f,
        cardAlpha = 1f,
        shape = RoundedCornerShape(14.dp)
    )
    // Neo-Brutalism is flat and solid too: no blur, its usual corners and border.
    p.isNeoBrutalist -> OverflowBackdropSpec(
        blurRadius = 0.dp,
        dimAmount = 0.35f,
        cardAlpha = 1f,
        shape = RoundedCornerShape(8.dp)
    )
    p.isLight -> OverflowBackdropSpec(
        blurRadius = 22.dp,
        dimAmount = 0.15f,
        cardAlpha = 1f,
        shape = RoundedCornerShape(24.dp)
    )
    else -> OverflowBackdropSpec(
        blurRadius = 22.dp,
        dimAmount = 0.30f,
        cardAlpha = 1f,
        shape = RoundedCornerShape(24.dp)
    )
}

/**
 * Applies [spec] to the overflow popup's dialog window: on Android 12+ the app
 * content behind the popup is really blurred — whatever screen the popup was
 * opened over — while on older versions the theme's dim is the fallback scrim.
 * The window is transparent so the blur shows around the card, and everything
 * is restored when the popup leaves the composition.
 */
@Composable
private fun OverflowPopupBackdrop(spec: OverflowBackdropSpec) {
    val view = LocalView.current
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { spec.blurRadius.roundToPx() }
    DisposableEffect(view, blurRadiusPx, spec.dimAmount) {
        val window = (view.parent as? DialogWindowProvider)?.window
        var originalDimAmount: Float? = null
        var originalBackground: android.graphics.drawable.Drawable? = null
        if (window != null) {
            originalDimAmount = window.attributes.dimAmount
            originalBackground = window.decorView.getBackground()
            window.setBackgroundDrawable(ColorDrawable(Color.Transparent.toArgb()))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadiusPx > 0) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(blurRadiusPx)
                window.attributes = window.attributes.apply { blurBehindRadius = blurRadiusPx }
            }
            window.setDimAmount(spec.dimAmount)
        }
        onDispose {
            if (window != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    window.setBackgroundBlurRadius(0)
                    window.attributes = window.attributes.apply { blurBehindRadius = 0 }
                    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
                originalDimAmount?.let { window.setDimAmount(it) }
                // Restore the window background we made transparent for blur.
                window.setBackgroundDrawable(originalBackground)
            }
        }
    }
}

/**
 * Root overflow menu with the Language page.
 *
 * Back (system or in-menu arrow) returns to the root page before closing the popup.
 */
@Composable
fun SerieeOverflowMenu(
    vm: SerieeViewModel,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onBackupRestore: () -> Unit,
    onQrMigration: () -> Unit,
    onLibraryHealth: () -> Unit,
    onApiKeys: () -> Unit,
    onCountdownWidget: () -> Unit,
    onImport: () -> Unit,
    onWatchTogether: () -> Unit,
    onSharedList: () -> Unit,
    onFolderScan: () -> Unit,
    onChangelog: () -> Unit,
    onAbout: () -> Unit,
    onCheckUpdates: () -> Unit,
    onAutomation: () -> Unit,
    onContinueReminder: () -> Unit = {},
    onOpenLookAndFeel: () -> Unit = {}
) {
    val p = LocalPalette.current
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(MenuPage.Root) }
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    // Same height cap as the Look & Feel page: on short screens
    // (landscape, split-screen, large font scale) the root page's rows
    // would otherwise clip below the dialog window with no way to reach
    // them, so every page caps at 90% of the screen height and scrolls.
    // Popup content renders at window density, so screenHeightDp is the
    // right basis for the cap.
    val maxHeight = minOf(
        760.dp,
        LocalConfiguration.current.screenHeightDp.dp * 0.90f
    ).coerceAtLeast(120.dp)

    // Reset only on a false->true open (hunt8 D11): the effect also
    // runs on first composition after rotation, which used to wipe
    // the typed search and sub-page. wasExpanded is saveable, so a
    // rotation with Settings open is not a fresh open.
    var wasExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded && !wasExpanded) {
            page = MenuPage.Root
            settingsQuery = ""
        }
        wasExpanded = expanded
    }

    if (expanded) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            // Back presses are delivered to the popup's own window. Only
            // intercept on sub-pages (return to Root); at Root, let the
            // Dialog's own predictive-back handling dismiss via
            // onDismissRequest. Intercepting at Root called onDismiss()
            // mid-gesture, disposing the window while the system progress
            // animator still delivered events to its removed navigation
            // input (crash 2026-12-18).
            BackHandler(enabled = page != MenuPage.Root) {
                page = MenuPage.Root
            }
            val backdrop = overflowBackdropSpec(p)
            OverflowPopupBackdrop(backdrop)
            Surface(
                shape = backdrop.shape,
                // Alpha floor/composite whenever the surface token itself
                // is translucent (custom photo), not only for glass.
                color = p.overflowContainerColor(backdrop.cardAlpha),
                border = if (p.isNeoBrutalist) BorderStroke(2.5.dp, p.border) else null,
                shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
            ) {
                Column(Modifier.padding(vertical = 8.dp)) {
        AnimatedContent(
            targetState = page,
            label = "menuPage",
            transitionSpec = {
                val slideSpec = motionSpecOrSnap(
                    reduceMotion,
                    tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = 220,
                        easing = SerieeMotion.EaseOutExpo
                    )
                )
                val fadeInSpec = motionSpecOrSnap(
                    reduceMotion,
                    tween<Float>(durationMillis = 190, easing = SerieeMotion.StandardEasing)
                )
                val fadeOutSpec = motionSpecOrSnap(
                    reduceMotion,
                    tween<Float>(durationMillis = 130, easing = SerieeMotion.StandardEasing)
                )
                val transition = if (targetState.ordinal > initialState.ordinal) {
                    (slideInHorizontally(slideSpec) { it / 4 } + fadeIn(fadeInSpec)) togetherWith
                        (slideOutHorizontally(slideSpec) { -it / 4 } + fadeOut(fadeOutSpec))
                } else {
                    (slideInHorizontally(slideSpec) { -it / 4 } + fadeIn(fadeInSpec)) togetherWith
                        (slideOutHorizontally(slideSpec) { it / 4 } + fadeOut(fadeOutSpec))
                }
                transition using SizeTransform(
                    clip = true,
                    sizeAnimationSpec = { _, _ ->
                        motionSpecOrSnap(
                            reduceMotion,
                            tween(durationMillis = 220, easing = SerieeMotion.EaseOutExpo)
                        )
                    }
                )
            }
        ) { current ->
            when (current) {
                MenuPage.Root -> Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .verticalScroll(rememberScrollState())
                        .testTag("settings-list")
                ) {
                    // Categorized Settings (Egi, 2026-12-14): the gear
                    // menu used to mix real settings with feature actions
                    // (Spin moved to Progress/Library). Rows keep their
                    // current-value labels; the search field filters by
                    // row title, group header, or keyword.
                    Text(
                        stringResource(R.string.settings_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text,
                        modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp)
                    )
                    OutlinedTextField(
                        value = settingsQuery,
                        onValueChange = { settingsQuery = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                stringResource(R.string.settings_search_hint),
                                fontSize = 13.sp,
                                color = p.muted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = p.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (settingsQuery.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { settingsQuery = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.clear),
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text,
                            focusedBorderColor = p.accentForeground,
                            unfocusedBorderColor = p.border,
                            cursorColor = p.accentForeground
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("settings-search")
                    )
                    val languageMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.language),
                        stringResource(R.string.settings_group_general), "bahasa language locale"
                    )
                    val startTabMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.start_tab_title),
                        stringResource(R.string.settings_group_general), "tab home awal"
                    )
                    val hapticsMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.settings_haptics),
                        stringResource(R.string.settings_group_general), "haptics getaran vibration"
                    )
                    // Countdown / Import / Scan / Watch together moved
                    // to the Library toolbar (#532): no Settings rows
                    // at the root, but search still finds them and
                    // routes to Library (matchingLibraryTools returns
                    // nothing for a blank query).
                    val libraryToolMatches = matchingLibraryTools(
                        settingsQuery,
                        mapOf(
                            LibraryToolAction.CountdownWidget to
                                stringResource(R.string.countdown_widget_title),
                            LibraryToolAction.ImportCollection to
                                stringResource(R.string.import_collection),
                            LibraryToolAction.ScanEpisodeFolder to
                                stringResource(R.string.folder_scan_title),
                            LibraryToolAction.WatchTogether to
                                stringResource(R.string.watch_together_title),
                            LibraryToolAction.ShareList to
                                stringResource(R.string.shared_list_title),
                            LibraryToolAction.LibraryHealth to
                                stringResource(R.string.health_title),
                            LibraryToolAction.ContinueReminder to
                                stringResource(R.string.settings_stale_reminder)
                        )
                    )
                    val countdownMatches =
                        LibraryToolAction.CountdownWidget in libraryToolMatches
                    val importMatches =
                        LibraryToolAction.ImportCollection in libraryToolMatches
                    val folderScanMatches =
                        LibraryToolAction.ScanEpisodeFolder in libraryToolMatches
                    val healthMatches =
                        LibraryToolAction.LibraryHealth in libraryToolMatches
                    val watchTogetherMatches =
                        LibraryToolAction.WatchTogether in libraryToolMatches
                    val sharedListMatches =
                        LibraryToolAction.ShareList in libraryToolMatches
                    val continueReminderMatches =
                        LibraryToolAction.ContinueReminder in libraryToolMatches
                    val backupMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.backup_restore),
                        stringResource(R.string.settings_group_data_backup), "backup restore cadangan pulihkan export import"
                    )
                    val migrationMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.migration_title),
                        stringResource(R.string.settings_group_data_backup), "migrasi migration pindah hp phone qr offline sinkron sync transfer"
                    )
                    val apiKeysMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.api_keys),
                        stringResource(R.string.settings_group_data_backup), "api keys kunci token tmdb omdb"
                    )
                    val appLockMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.app_lock_title),
                        stringResource(R.string.settings_group_data_backup), "app lock kunci biometric sidik jari pin privacy privasi"
                    )
                    val automationMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.automation_title),
                        stringResource(R.string.settings_group_automation), "automation rules aturan otomatis"
                    )
                    val comingSoonPeriodicMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.coming_soon_periodic_title),
                        stringResource(R.string.settings_group_automation),
                        "coming soon tba release date tanggal rilis refetch cek berkala periodic schedule jadwal"
                    )
                    val aiAssistantMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.ai_use_assistant),
                        stringResource(R.string.settings_group_automation),
                        "ai assistant asisten sparkle gemini openai claude chat bot"
                    )
                    val experimentalMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.experimental_features),
                        stringResource(R.string.settings_group_automation), "experimental eksperimen beta lab"
                    )
                    val updatesMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.check_for_updates),
                        stringResource(R.string.settings_group_about), "update pembaruan version versi"
                    )
                    val changelogMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.changelog_title),
                        stringResource(R.string.settings_group_about), "whats new changelog baru"
                    )
                    val reportBugMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.report_bug),
                        stringResource(R.string.settings_group_about), "bug report laporan feedback"
                    )
                    val aboutMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.about_title),
                        stringResource(R.string.settings_group_about), "about tentang version versi"
                    )
                    val updateOptionsMatches = settingsRowMatches(
                        settingsQuery, stringResource(R.string.update_wifi_only_title),
                        stringResource(R.string.settings_group_about),
                        "update pembaruan wifi wi-fi download unduh background latar otomatis"
                    ) || settingsRowMatches(
                        settingsQuery, stringResource(R.string.update_auto_download_title),
                        stringResource(R.string.settings_group_about),
                        "update pembaruan wifi wi-fi download unduh background latar otomatis"
                    )
                    // Look & Feel settings live in the palette menu,
                    // outside Settings (#516): index them here so a
                    // search for "theme/tab/data saver/ukuran" finds a
                    // shortcut row instead of an empty result. Only
                    // shown while searching, to avoid duplicating the
                    // whole Look & Feel page in the root list.
                    val lookAndFeelMatches = buildList {
                        if (settingsQuery.isNotBlank()) {
                            LOOK_AND_FEEL_SETTINGS.forEach { setting ->
                                if (settingsRowMatches(
                                        settingsQuery,
                                        stringResource(setting.titleRes),
                                        stringResource(R.string.settings_group_appearance),
                                        stringResource(R.string.theme),
                                        setting.keywords
                                    )
                                ) {
                                    add(setting)
                                }
                            }
                        }
                    }
                    val showGroupGeneral = languageMatches || startTabMatches || hapticsMatches
                    val showGroupAppearance = countdownMatches ||
                        lookAndFeelMatches.isNotEmpty()
                    val showGroupLibrary = importMatches || folderScanMatches || healthMatches || continueReminderMatches
                    val showGroupSharing = watchTogetherMatches || sharedListMatches
                    val showGroupData = backupMatches || migrationMatches || apiKeysMatches || appLockMatches
                    val showGroupAutomation = automationMatches || experimentalMatches || comingSoonPeriodicMatches || aiAssistantMatches
                    val showGroupAbout = updatesMatches || changelogMatches || reportBugMatches || aboutMatches || updateOptionsMatches
                    val anySettingsVisible = showGroupGeneral || showGroupAppearance || showGroupLibrary ||
                        showGroupSharing || showGroupData || showGroupAutomation || showGroupAbout
                    val onAppLockToggle: (Boolean) -> Unit = { enable ->
                    val availability = AppLock.availability(context)
                    when {
                        enable && availability != AppLock.Availability.Available -> {
                            Toast.makeText(
                                context,
                                if (availability == AppLock.Availability.TemporarilyUnavailable) {
                                    R.string.app_lock_temporarily_unavailable
                                } else if (AppLock.deviceCredentialAllowed) {
                                    R.string.app_lock_unavailable
                                } else {
                                    R.string.app_lock_unavailable_biometric_only
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }

                        // #337: temporarily unavailable must not
                        // fall into the unauthenticated disable
                        // path; only permanently unavailable
                        // (nothing enrolled) may disable without
                        // auth, as the anti-lockout escape.
                        !enable &&
                            availability == AppLock.Availability.TemporarilyUnavailable -> {
                            Toast.makeText(
                                context,
                                R.string.app_lock_temporarily_unavailable,
                                Toast.LENGTH_LONG
                            ).show()
                        }

                        !enable && availability == AppLock.Availability.Available -> {
                            // Turning the lock off must be authorized by the same
                            // KeyStore-backed authentication used to unlock the app.
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity == null) {
                                Toast.makeText(
                                    context,
                                    R.string.app_lock_verification_failed,
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                AppLock.authenticate(
                                    activity = activity,
                                    title = context.getString(R.string.app_lock_disable_title),
                                    subtitle = context.getString(R.string.app_lock_disable_subtitle),
                                    negativeButtonText = context.getString(R.string.cancel),
                                    onSuccess = { vm.setAppLockEnabled(false) },
                                    onError = { message ->
                                        if (message != null) {
                                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                )
                            }
                        }

                        else -> vm.setAppLockEnabled(enable)
                    }
                }
                    if (vm.settingsTilesEnabled) {
                        // Tile grid (Egi, 2026-12-20): Settings as
                        // Windows-Phone-style tiles whose shape follows
                        // the active theme. Same entries, search matches
                        // and actions as the list below; toggles act on
                        // the tile, navigation tiles carry a chevron,
                        // Backup & Restore / Migration span both columns.
                        val onLabel = stringResource(R.string.automation_on)
                        val offLabel = stringResource(R.string.automation_off)
                        val onOff = { on: Boolean -> if (on) onLabel else offLabel }
                        if (showGroupGeneral) {
                            SectionLabel(stringResource(R.string.settings_group_general))
                            SettingsTileGrid(
                                buildList {
                                    if (languageMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Translate,
                                            stringResource(R.string.language),
                                            stringResource(vm.language.labelRes)
                                        ) { page = MenuPage.Language }
                                    )
                                    if (startTabMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Tab,
                                            stringResource(R.string.start_tab_title),
                                            stringResource(vm.startTab.labelRes)
                                        ) { page = MenuPage.StartTab }
                                    )
                                    if (hapticsMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Vibration,
                                            stringResource(R.string.settings_haptics),
                                            onOff(vm.hapticsEnabled),
                                            checked = vm.hapticsEnabled,
                                            onToggle = vm::setHapticsEnabled
                                        )
                                    )
                                }
                            )
                        }
                        if (showGroupAppearance) {
                            SectionLabel(stringResource(R.string.settings_group_appearance))
                            SettingsTileGrid(
                                buildList {
                                    if (countdownMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.HourglassTop,
                                            stringResource(R.string.countdown_widget_title),
                                            vm.items.firstOrNull {
                                                it.id == vm.countdownWidgetItemId
                                            }?.title ?: stringResource(
                                                R.string.countdown_widget_automatic
                                            )
                                        ) { onDismiss(); onCountdownWidget() }
                                    )
                                    lookAndFeelMatches.forEach { setting ->
                                        add(
                                            SettingsTileEntry(
                                                Icons.Filled.Palette,
                                                stringResource(setting.titleRes),
                                                stringResource(R.string.theme)
                                            ) {
                                                onDismiss()
                                                onOpenLookAndFeel()
                                            }
                                        )
                                    }
                                }
                            )
                        }
                        if (showGroupLibrary) {
                            SectionLabel(stringResource(R.string.settings_group_library_tools))
                            SettingsTileGrid(
                                buildList {
                                    if (importMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.CloudDownload,
                                            stringResource(R.string.import_collection)
                                        ) { onDismiss(); onImport() }
                                    )
                                    if (folderScanMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.FolderOpen,
                                            stringResource(R.string.folder_scan_title)
                                        ) { onDismiss(); onFolderScan() }
                                    )
                                    if (healthMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.CheckCircle,
                                            stringResource(R.string.health_title)
                                        ) { onDismiss(); onLibraryHealth() }
                                    )
                                    if (continueReminderMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.NotificationsActive,
                                            stringResource(R.string.settings_stale_reminder),
                                            stringResource(R.string.library_tool_in_library)
                                        ) { onDismiss(); onContinueReminder() }
                                    )
                                }
                            )
                        }
                        if (showGroupSharing) {
                            SectionLabel(stringResource(R.string.settings_group_sharing))
                            SettingsTileGrid(
                                buildList {
                                    if (watchTogetherMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Groups,
                                            stringResource(R.string.watch_together_title)
                                        ) { onDismiss(); onWatchTogether() }
                                    )
                                    if (sharedListMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.QrCode2,
                                            stringResource(R.string.shared_list_title)
                                        ) { onDismiss(); onSharedList() }
                                    )
                                }
                            )
                        }
                        if (showGroupData) {
                            SectionLabel(stringResource(R.string.settings_group_data_backup))
                            SettingsTileGrid(
                                buildList {
                                    if (backupMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Storage,
                                            stringResource(R.string.backup_restore),
                                            wide = true
                                        ) { onDismiss(); onBackupRestore() }
                                    )
                                    if (migrationMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.QrCode2,
                                            stringResource(R.string.migration_title),
                                            wide = true
                                        ) { onDismiss(); onQrMigration() }
                                    )
                                    if (apiKeysMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Key,
                                            stringResource(R.string.api_keys)
                                        ) { onDismiss(); onApiKeys() }
                                    )
                                    if (appLockMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Lock,
                                            stringResource(R.string.app_lock_title),
                                            onOff(vm.appLockEnabled),
                                            checked = vm.appLockEnabled,
                                            onToggle = onAppLockToggle
                                        )
                                    )
                                }
                            )
                            if (appLockMatches && vm.appLockEnabled) {
                                AppLockTimeoutRow(
                                    selected = vm.appLockTimeout,
                                    onSelect = vm::setAppLockTimeout
                                )
                            }
                        }
                        if (showGroupAutomation) {
                            SectionLabel(stringResource(R.string.settings_group_automation))
                            SettingsTileGrid(
                                buildList {
                                    if (automationMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.AutoAwesome,
                                            stringResource(R.string.automation_title),
                                            onOff(vm.automationConfig.masterEnabled)
                                        ) { onDismiss(); onAutomation() }
                                    )
                                    if (aiAssistantMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.AutoAwesome,
                                            stringResource(R.string.ai_use_assistant),
                                            onOff(vm.aiAssistantEnabled),
                                            checked = vm.aiAssistantEnabled,
                                            onToggle = vm::setAiAssistantEnabled
                                        )
                                    )
                                    if (experimentalMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Science,
                                            stringResource(R.string.experimental_features)
                                        ) { page = MenuPage.Experiments }
                                    )
                                    if (comingSoonPeriodicMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Refresh,
                                            stringResource(
                                                R.string.coming_soon_periodic_title
                                            ),
                                            onOff(vm.comingSoonPeriodicCheck),
                                            checked = vm.comingSoonPeriodicCheck,
                                            onToggle = vm::setComingSoonPeriodicCheck
                                        )
                                    )
                                }
                            )
                        }
                        if (showGroupAbout) {
                            SectionLabel(stringResource(R.string.settings_group_about))
                            SettingsTileGrid(
                                buildList {
                                    if (updatesMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.SystemUpdate,
                                            stringResource(R.string.check_for_updates),
                                            // Stay in Settings with a spinner
                                            // until the result toast/dialog
                                            // (issue #536) instead of closing
                                            // into silence.
                                            if (vm.updateCheckRunning) {
                                                stringResource(
                                                    R.string.loading_checking_updates
                                                )
                                            } else {
                                                null
                                            },
                                            loading = vm.updateCheckRunning
                                        ) { onCheckUpdates() }
                                    )
                                    if (updateOptionsMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Wifi,
                                            stringResource(R.string.update_wifi_only_title),
                                            onOff(vm.updateWifiOnly),
                                            checked = vm.updateWifiOnly,
                                            onToggle = vm::setUpdateWifiOnly
                                        )
                                    )
                                    if (updateOptionsMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.SystemUpdate,
                                            stringResource(R.string.update_auto_download_title),
                                            onOff(vm.updateAutoDownload),
                                            checked = vm.updateAutoDownload,
                                            onToggle = vm::setUpdateAutoDownload
                                        )
                                    )
                                    if (changelogMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Campaign,
                                            stringResource(R.string.changelog_title),
                                            if (vm.changelogUnread) {
                                                stringResource(R.string.new_badge)
                                            } else {
                                                null
                                            }
                                        ) { onDismiss(); onChangelog() }
                                    )
                                    if (reportBugMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.BugReport,
                                            stringResource(R.string.report_bug)
                                        ) { onDismiss(); AppLogger.shareBugReport(context) }
                                    )
                                    if (aboutMatches) add(
                                        SettingsTileEntry(
                                            Icons.Filled.Info,
                                            stringResource(R.string.about_title)
                                        ) { onDismiss(); onAbout() }
                                    )
                                }
                            )
                        }
                    }
                    if (!vm.settingsTilesEnabled) {
                    if (showGroupGeneral) {
                        SectionLabel(stringResource(R.string.settings_group_general))
                        if (languageMatches) {
                            SettingRow(
                                icon = Icons.Filled.Translate,
                                title = stringResource(R.string.language),
                                value = stringResource(vm.language.labelRes)
                            ) { page = MenuPage.Language }
                        }
                        if (startTabMatches) {
                            SettingRow(
                                icon = Icons.Filled.Tab,
                                title = stringResource(R.string.start_tab_title),
                                value = stringResource(vm.startTab.labelRes)
                            ) { page = MenuPage.StartTab }
                        }
                        if (hapticsMatches) {
                            SwitchRow(
                                title = stringResource(R.string.settings_haptics),
                                subtitle = stringResource(R.string.settings_haptics_desc),
                                checked = vm.hapticsEnabled,
                                onCheckedChange = vm::setHapticsEnabled
                            )
                        }
                    }
                    if (showGroupAppearance) {
                        SectionLabel(stringResource(R.string.settings_group_appearance))
                        if (countdownMatches) {
                            SettingRow(
                                icon = Icons.Filled.HourglassTop,
                                title = stringResource(R.string.countdown_widget_title),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onCountdownWidget()
                            }
                        }
                        lookAndFeelMatches.forEach { setting ->
                            SettingRow(
                                icon = Icons.Filled.Palette,
                                title = stringResource(setting.titleRes),
                                value = stringResource(R.string.theme)
                            ) {
                                onDismiss()
                                onOpenLookAndFeel()
                            }
                        }
                    }
                    if (showGroupLibrary) {
                        SectionLabel(stringResource(R.string.settings_group_library_tools))
                        if (importMatches) {
                            SettingRow(
                                icon = Icons.Filled.CloudDownload,
                                title = stringResource(R.string.import_collection),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onImport()
                            }
                        }
                        if (folderScanMatches) {
                            SettingRow(
                                icon = Icons.Filled.FolderOpen,
                                title = stringResource(R.string.folder_scan_title),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onFolderScan()
                            }
                        }
                        if (healthMatches) {
                            SettingRow(
                                icon = Icons.Filled.CheckCircle,
                                title = stringResource(R.string.health_title),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onLibraryHealth()
                            }
                        }
                        if (continueReminderMatches) {
                            SettingRow(
                                icon = Icons.Filled.NotificationsActive,
                                title = stringResource(R.string.settings_stale_reminder),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onContinueReminder()
                            }
                        }
                    }
                    if (showGroupSharing) {
                        SectionLabel(stringResource(R.string.settings_group_sharing))
                        if (watchTogetherMatches) {
                            SettingRow(
                                icon = Icons.Filled.Groups,
                                title = stringResource(R.string.watch_together_title),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onWatchTogether()
                            }
                        }
                        if (sharedListMatches) {
                            SettingRow(
                                icon = Icons.Filled.QrCode2,
                                title = stringResource(R.string.shared_list_title),
                                value = stringResource(R.string.library_tool_in_library)
                            ) {
                                onDismiss()
                                onSharedList()
                            }
                        }
                    }
                    if (showGroupData) {
                        SectionLabel(stringResource(R.string.settings_group_data_backup))
                        if (backupMatches) {
                            SettingRow(
                                icon = Icons.Filled.Storage,
                                title = stringResource(R.string.backup_restore)
                            ) {
                                onDismiss()
                                onBackupRestore()
                            }
                        }
                        if (migrationMatches) {
                            SettingRow(
                                icon = Icons.Filled.QrCode2,
                                title = stringResource(R.string.migration_title)
                            ) {
                                onDismiss()
                                onQrMigration()
                            }
                        }
                        if (apiKeysMatches) {
                            SettingRow(
                                icon = Icons.Filled.Key,
                                title = stringResource(R.string.api_keys),
                                tint = if (p.isNeoBrutalist) p.text else p.primaryForeground
                            ) {
                                onDismiss()
                                onApiKeys()
                            }
                        }
                        if (appLockMatches) {
                            SwitchRow(
                                title = stringResource(R.string.app_lock_title),
                                // Device PIN is only offered on API 30+; below that
                                // the copy must not promise it (issue #346).
                                subtitle = stringResource(
                                    if (AppLock.deviceCredentialAllowed) R.string.app_lock_desc
                                    else R.string.app_lock_desc_biometric_only
                                ),
                                checked = vm.appLockEnabled,
                                onCheckedChange = onAppLockToggle,
                                // Only the row click invokes the callback: the Switch must not
                                // fire it a second time and stack two verification prompts.
                                switchHandlesClick = false
                            )
                            if (vm.appLockEnabled) {
                                AppLockTimeoutRow(
                                    selected = vm.appLockTimeout,
                                    onSelect = vm::setAppLockTimeout
                                )
                            }
                        }
                    }
                    if (showGroupAutomation) {
                        SectionLabel(stringResource(R.string.settings_group_automation))
                        if (automationMatches) {
                            SettingRow(
                                icon = Icons.Filled.AutoAwesome,
                                title = stringResource(R.string.automation_title),
                                value = stringResource(
                                    if (vm.automationConfig.masterEnabled) {
                                        R.string.automation_on
                                    } else {
                                        R.string.automation_off
                                    }
                                )
                            ) {
                                onDismiss()
                                onAutomation()
                            }
                        }
                        if (aiAssistantMatches) {
                            SwitchRow(
                                title = stringResource(R.string.ai_use_assistant),
                                subtitle = stringResource(R.string.ai_use_assistant_desc),
                                checked = vm.aiAssistantEnabled,
                                onCheckedChange = vm::setAiAssistantEnabled
                            )
                        }
                        if (experimentalMatches) {
                            SettingRow(
                                icon = Icons.Filled.Science,
                                title = stringResource(R.string.experimental_features)
                            ) { page = MenuPage.Experiments }
                        }
                        if (comingSoonPeriodicMatches) {
                            SwitchRow(
                                title = stringResource(
                                    R.string.coming_soon_periodic_title
                                ),
                                subtitle = stringResource(
                                    R.string.coming_soon_periodic_desc
                                ),
                                checked = vm.comingSoonPeriodicCheck,
                                onCheckedChange = vm::setComingSoonPeriodicCheck
                            )
                        }
                    }
                    if (showGroupAbout) {
                        SectionLabel(stringResource(R.string.settings_group_about))
                        if (updatesMatches) {
                            SettingRow(
                                icon = Icons.Filled.SystemUpdate,
                                title = stringResource(R.string.check_for_updates),
                                value = if (vm.updateCheckRunning) {
                                    stringResource(R.string.loading_checking_updates)
                                } else {
                                    null
                                },
                                loading = vm.updateCheckRunning
                            ) {
                                onCheckUpdates()
                            }
                        }
                        if (updateOptionsMatches) {
                            SwitchRow(
                                title = stringResource(
                                    R.string.update_wifi_only_title
                                ),
                                subtitle = stringResource(
                                    R.string.update_wifi_only_desc
                                ),
                                checked = vm.updateWifiOnly,
                                onCheckedChange = vm::setUpdateWifiOnly
                            )
                            SwitchRow(
                                title = stringResource(
                                    R.string.update_auto_download_title
                                ),
                                subtitle = stringResource(
                                    R.string.update_auto_download_desc
                                ),
                                checked = vm.updateAutoDownload,
                                onCheckedChange = vm::setUpdateAutoDownload
                            )
                        }
                        if (changelogMatches) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onDismiss()
                                        onChangelog()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Campaign, null, tint = if (p.isNeoBrutalist) p.text else p.muted, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(R.string.changelog_title),
                                    fontSize = 14.sp,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
                                    color = p.text,
                                    modifier = Modifier.weight(1f)
                                )
                                if (vm.changelogUnread) {
                                    val badgeShape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 5.dp)
                                    Box(
                                        Modifier
                                            .themedSurface(badgeShape, if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.accent)
                                            .then(
                                                if (p.isNeoBrutalist) Modifier.border(1.5.dp, NeoBrutalistColors.Black, badgeShape)
                                                else Modifier
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            stringResource(R.string.new_badge),
                                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.onAccent
                                        )
                                    }
                                }
                            }
                        }
                        if (reportBugMatches) {
                            SettingRow(
                                icon = Icons.Filled.BugReport,
                                title = stringResource(R.string.report_bug)
                            ) {
                                onDismiss()
                                AppLogger.shareBugReport(context)
                            }
                        }
                        if (aboutMatches) {
                            SettingRow(
                                icon = Icons.Filled.Info,
                                title = stringResource(R.string.about_title)
                            ) {
                                onDismiss()
                                onAbout()
                            }
                        }
                    }
                    }
                    if (!anySettingsVisible) {
                        Text(
                            stringResource(R.string.settings_search_empty),
                            fontSize = 13.sp,
                            color = p.muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                        )
                    }
                }

                MenuPage.StartTab -> StartTabPage(
                    maxHeight = maxHeight,
                    selected = vm.startTab,
                    onBack = { page = MenuPage.Root },
                    onSelect = vm::setStartTab
                )
                MenuPage.Language -> LanguagePage(
                    maxHeight = maxHeight,
                    selected = vm.language,
                    onBack = { page = MenuPage.Root },
                    onLanguage = vm::setLanguage
                )

                MenuPage.Experiments -> ExperimentsPage(
                    maxHeight = maxHeight,
                    vm = vm,
                    onBack = { page = MenuPage.Root }
                )
            }
        }
                }
            }
        }
    }
}

@Composable
internal fun MenuHeader(title: String, onBack: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (p.isNeoBrutalist) {
            NeoBrutalistBox(
                modifier = Modifier.size(48.dp),
                onClick = onBack,
                role = Role.Button,
                backgroundColor = NeoBrutalistColors.OffWhite,
                borderColor = p.border,
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 2.dp,
                shadowOffset = 2.dp,
                cornerRadius = 6.dp,
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = NeoBrutalistColors.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            // 48dp hit area (#386); the visible circle stays 36dp.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .focusRing(p.accentForeground, CircleShape)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = p.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
            color = p.text
        )
    }
    HorizontalDivider(color = p.border, thickness = if (p.isNeoBrutalist) 2.dp else 1.dp)
}

@Composable
internal fun SectionLabel(text: String) {
    val p = LocalPalette.current
    Text(
        text = if (p.isNeoBrutalist || p.isCyber) text.uppercase() else text,
        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        color = if (p.isNeoBrutalist) p.text else p.muted,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemePage(
    vm: SerieeViewModel,
    systemDark: Boolean,
    maxHeight: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onCustomize: () -> Unit,
    previewPercent: Int,
    onPreviewChange: (Int) -> Unit,
    onPreviewFinished: () -> Unit,
    onPosterLanguage: () -> Unit = {}
) {
    val p = LocalPalette.current
    val custom = CustomThemeColors(
        accent = vm.customAccent,
        backgroundStart = vm.customBackgroundStart,
        backgroundEnd = vm.customBackgroundEnd,
        gradient = vm.customGradient,
        glass = vm.customGlass,
        highContrast = vm.customHighContrast,
        extras = vm.customExtras
    )
    val onLabel = stringResource(R.string.automation_on)
    val offLabel = stringResource(R.string.automation_off)
    val onOff = { on: Boolean -> if (on) onLabel else offLabel }
    // Battery-saver AMOLED only replaces Classic in dark mode (#328):
    // elsewhere the tile is inert, so disable it and let its long-press
    // detail say why instead of promising pure black that never arrives.
    val batteryAmoledApplies = vm.themeStyle == AppThemeStyle.Classic && !p.isLight
    // Accordion: the selected style's detail panel (description +
    // accents) opens inline under its tile row; tapping the selected
    // tile or the panel chevron collapses it. Switching style reopens.
    var themePanelExpanded by remember(vm.themeStyle) { mutableStateOf(true) }

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .testTag("lookfeel-list")
    ) {
        MenuHeader(stringResource(R.string.theme), onBack)
        Text(
            stringResource(R.string.lookfeel_long_press_hint),
            fontSize = 11.sp,
            color = p.muted,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
        )

        // ---- Theme --------------------------------------------------
        SectionLabel(stringResource(LookFeelCategory.Theme.labelRes))
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .fillMaxWidth()
                .themedSurface(RoundedCornerShape(24.dp), p.card)
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                val modeSelected = mode == vm.themeMode
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .then(
                            if (modeSelected) {
                                Modifier.themedSurface(
                                    RoundedCornerShape(20.dp),
                                    if (p.isNeoBrutalist) NeoBrutalistColors.Yellow else p.accent
                                )
                            } else {
                                Modifier
                            }
                        )
                        .selectable(
                            selected = modeSelected,
                            role = Role.RadioButton
                        ) { vm.setThemeMode(mode) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(mode.labelRes),
                        fontSize = 13.sp,
                        fontWeight = if (modeSelected) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            modeSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                            modeSelected -> p.onAccent
                            else -> p.muted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Text(
            stringResource(R.string.theme_style),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.text,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp)
        )
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact three-column theme tiles, shaped like the
            // Settings tiles for the active theme, with the existing
            // swatch as the mini preview and an accent border + check
            // on the active style. Accent/secondary colour choices sit
            // directly under this selector (compact swatches), with
            // the selected style's description below them.
            AppThemeStyle.entries.chunked(LOOKFEEL_THEME_COLUMNS)
                .forEachIndexed { rowIndex, rowStyles ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowStyles.forEachIndexed { columnIndex, style ->
                        val index = rowIndex * LOOKFEEL_THEME_COLUMNS + columnIndex
                        val isSelected = style == vm.themeStyle
                        // Material You needs Android 12+ dynamic colour;
                        // pre-12 it silently fell back, so don't offer it
                        // as selectable there (#362).
                        val styleEnabled = style != AppThemeStyle.MaterialYou ||
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        val tileShape = settingsTileShape(p)
                        val selectedBg by animateColorAsState(
                            targetValue = when {
                                !isSelected -> Color.Transparent
                                p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                                p.isMetro -> p.accent
                                else -> p.accentSoft
                            },
                            animationSpec = motionSpec(
                                tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)
                            ),
                            label = "themeTileBg_${style.name}"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 78.dp)
                                .focusRing(p.accentForeground, tileShape)
                                .settingsTileBackground(
                                    p, tileShape, index,
                                    fill = if (isSelected && !p.isMetro) selectedBg else null
                                )
                                .then(
                                    // Neo/Cyber/Glass already carry their
                                    // border+shadow/neon/specular edge from
                                    // liquidGlass; a second border doubled it.
                                    if (p.isNeoBrutalist || p.isCyber || p.isGlass) {
                                        Modifier
                                    } else {
                                        Modifier.border(
                                            BorderStroke(
                                                if (isSelected) 2.dp else 1.dp,
                                                if (isSelected) p.accentForeground else p.border
                                            ),
                                            tileShape
                                        )
                                    }
                                )
                                .semantics(mergeDescendants = true) {}
                                .selectable(
                                    selected = isSelected,
                                    enabled = styleEnabled,
                                    role = Role.RadioButton
                                ) {
                                    if (isSelected) {
                                        themePanelExpanded = !themePanelExpanded
                                    } else {
                                        vm.setThemeStyle(style)
                                        themePanelExpanded = true
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ThemeSwatch(
                                    mode = vm.themeMode,
                                    style = style,
                                    systemDark = systemDark,
                                    custom = custom,
                                    reduceTransparency = vm.reduceTransparency
                                )
                                Spacer(Modifier.weight(1f))
                                if (isSelected) {
                                    Icon(
                                        if (themePanelExpanded) {
                                            Icons.Filled.KeyboardArrowDown
                                        } else {
                                            Icons.Filled.KeyboardArrowUp
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            p.isNeoBrutalist -> NeoBrutalistColors.Black
                                            p.isMetro -> p.onAccent
                                            else -> p.accentForeground
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                stringResource(style.labelRes),
                                fontSize = 12.sp,
                                fontFamily = if (p.isCyber) {
                                    FontFamily.Monospace
                                } else {
                                    FontFamily.Default
                                },
                                fontWeight = if (p.isNeoBrutalist) {
                                    FontWeight.ExtraBold
                                } else {
                                    FontWeight.Bold
                                },
                                color = when {
                                    p.isNeoBrutalist && isSelected ->
                                        NeoBrutalistColors.Black
                                    p.isMetro && index % 2 == 0 -> p.onAccent
                                    p.isMetro -> p.onPrimary
                                    !styleEnabled -> p.muted
                                    else -> p.text
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        }
                    }
                    repeat(LOOKFEEL_THEME_COLUMNS - rowStyles.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                if (vm.themeStyle in rowStyles && themePanelExpanded) {
                    val panelShape = settingsTileShape(p)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .themedSurface(panelShape, p.card)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(vm.themeStyle.labelRes),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Filled.KeyboardArrowUp,
                                contentDescription = stringResource(
                                    R.string.lookfeel_collapse_panel
                                ),
                                tint = p.muted,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clickable { themePanelExpanded = false }
                            )
                        }
            Text(
                stringResource(vm.themeStyle.descriptionRes),
                fontSize = 11.sp,
                color = p.muted,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp)
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                Text(
                    stringResource(R.string.theme_material_you_unavailable),
                    fontSize = 11.sp,
                    color = p.muted,
                    modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                )
            }
            if (vm.themeStyle == AppThemeStyle.Metro) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.theme_metro_accent),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.text
                    )
                    // Twenty accents packed edge-to-edge; each swatch keeps a
                    // 48dp hit area (#186) with a smaller visual square.
                    // FlowRow (max 4 per row) instead of fixed chunked
                    // rows: at the 240dp popup floor, or at 125% display
                    // size in a narrow window, 4 x 48dp + gaps no longer
                    // fits and the last swatch clipped; wrapping keeps
                    // every 48dp touch target reachable.
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                            MetroAccent.entries.forEach { accent ->
                                val accentSelected = accent == vm.metroAccent
                                val accentLabel = stringResource(accent.labelRes)
                              Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    // Colour swatches have no text, so name them for TalkBack.
                                    .semantics { contentDescription = accentLabel }
                                    .selectable(
                                        selected = accentSelected,
                                        role = Role.RadioButton
                                    ) { vm.setMetroAccent(accent) },
                                contentAlignment = Alignment.Center
                              ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(accent.color)
                                        .then(
                                            if (accentSelected) Modifier.border(2.dp, p.text) else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (accentSelected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = contrastOn(accent.color),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                              }
                            }
                    }
                }
            }
            if (vm.themeStyle == AppThemeStyle.NeoBrutalism) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.theme_neo_tone),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        NeoTone.entries.forEach { tone ->
                            val toneSelected = tone == vm.neoTone
                            val toneLabel = stringResource(tone.labelRes)
                            val toneShape = RoundedCornerShape(6.dp)
                          Box(
                            modifier = Modifier
                                .size(48.dp)
                                // Unselected swatches have no visible text, so without
                                // this TalkBack announces a nameless radio button.
                                .semantics { contentDescription = toneLabel }
                                .selectable(
                                    selected = toneSelected,
                                    role = Role.RadioButton
                                ) { vm.setNeoTone(tone) },
                            contentAlignment = Alignment.Center
                          ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .neoBrutalist(
                                        backgroundColor = tone.color,
                                        borderColor = NeoBrutalistColors.Black,
                                        shadowColor = NeoBrutalistColors.Black,
                                        borderWidth = if (toneSelected) 3.dp else 2.dp,
                                        shadowOffset = if (toneSelected) 0.dp else 2.dp,
                                        cornerRadius = 6.dp
                                    )
                                    .clip(toneShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (toneSelected) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = NeoBrutalistColors.Black,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                          }
                        }
                    }
                }
            }
            if (vm.themeStyle == AppThemeStyle.Cyber) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.theme_cyber_accent),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.text
                    )
                    // Eight neons packed edge-to-edge. Each swatch shows its duotone partner as a corner chip.
                    // FlowRow wraps when 4 x 48dp + gaps exceeds the
                    // popup content width (240dp floor / 125% display
                    // size in a narrow window) instead of clipping the
                    // last swatch; the 48dp touch targets stay intact.
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                            CyberAccent.entries.forEach { accent ->
                                val accentSelected = accent == vm.cyberAccent
                                val accentLabel = stringResource(accent.labelRes)
                                val swatchShape = CutCornerShape(
                                    topStart = 8.dp,
                                    topEnd = 0.dp,
                                    bottomEnd = 8.dp,
                                    bottomStart = 0.dp
                                )
                              Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    // Colour swatches have no text, so name them for TalkBack.
                                    .semantics { contentDescription = accentLabel }
                                    .selectable(
                                        selected = accentSelected,
                                        role = Role.RadioButton
                                    ) { vm.setCyberAccent(accent) },
                                contentAlignment = Alignment.Center
                              ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(swatchShape)
                                        .background(accent.color)
                                        .then(
                                            if (accentSelected) Modifier.border(2.dp, p.text, swatchShape) else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .size(width = 12.dp, height = 4.dp)
                                            .background(accent.pair)
                                    )
                                    if (accentSelected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = cyberContrastOn(accent.color),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                              }
                            }
                    }
                }
            }
                        if (vm.themeStyle == AppThemeStyle.Custom) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onCustomize() }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Palette,
                                    contentDescription = null,
                                    tint = p.accentForeground,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.theme_customize),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.text,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = p.muted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        // ---- Display ------------------------------------------------
        SectionLabel(stringResource(LookFeelCategory.Display.labelRes))
        SettingsTileGrid(
            listOf(
                SettingsTileEntry(
                    icon = Icons.Filled.Tab,
                    title = stringResource(R.string.settings_hide_tabs_scrolling),
                    value = onOff(vm.hideTabsWhileScrolling),
                    checked = vm.hideTabsWhileScrolling,
                    onToggle = vm::setHideTabsWhileScrolling,
                    description = stringResource(
                        R.string.settings_hide_tabs_scrolling_desc
                    )
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.GridView,
                    title = stringResource(R.string.settings_layout_tiles),
                    value = onOff(vm.settingsTilesEnabled),
                    checked = vm.settingsTilesEnabled,
                    onToggle = vm::setSettingsTilesEnabled,
                    description = stringResource(R.string.settings_layout_tiles_desc)
                )
            )
        )
        FabStyleRow(
            selected = vm.fabStyle,
            onSelect = vm::setFabStyle
        )

        // ---- Poster -------------------------------------------------
        SectionLabel(stringResource(LookFeelCategory.Poster.labelRes))
        SettingsTileGrid(
            listOf(
                SettingsTileEntry(
                    icon = Icons.Filled.ColorLens,
                    title = stringResource(R.string.settings_poster_accent),
                    value = onOff(vm.posterAccentEnabled),
                    checked = vm.posterAccentEnabled,
                    onToggle = vm::setPosterAccent,
                    description = stringResource(R.string.settings_poster_accent_desc)
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.Movie,
                    title = stringResource(R.string.settings_animated_poster),
                    value = onOff(vm.animatedPoster),
                    checked = vm.animatedPoster,
                    onToggle = vm::setAnimatedPoster,
                    description = stringResource(R.string.settings_animated_poster_desc)
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.Image,
                    title = stringResource(R.string.poster_language),
                    value = stringResource(vm.posterLanguage.labelRes)
                ) { onPosterLanguage() }
            )
        )

        // ---- Background & screen ------------------------------------
        SectionLabel(stringResource(LookFeelCategory.BackgroundScreen.labelRes))
        CustomBackgroundControls(vm)
        UiSizeRow(
            percent = previewPercent,
            committedPercent = vm.uiScalePercent,
            onSelect = onPreviewChange,
            onFinished = onPreviewFinished
        )
        SettingsTileGrid(
            listOf(
                SettingsTileEntry(
                    icon = Icons.Filled.DataSaverOn,
                    title = stringResource(R.string.settings_data_saver),
                    value = onOff(vm.dataSaver),
                    checked = vm.dataSaver,
                    onToggle = vm::setDataSaver,
                    description = if (vm.dataSaver &&
                        vm.posterLanguage != PosterLanguage.Original
                    ) {
                        // Poster-language search spends an extra TMDB
                        // image request per hit even on metered data;
                        // say so where the user turned data saver on
                        // (hunt4-I).
                        stringResource(R.string.settings_data_saver_desc) + "\n" +
                            stringResource(
                                R.string.settings_data_saver_poster_language_note
                            )
                    } else {
                        stringResource(R.string.settings_data_saver_desc)
                    }
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.BatterySaver,
                    title = stringResource(R.string.theme_battery_amoled),
                    value = onOff(vm.batterySaverAmoled),
                    checked = vm.batterySaverAmoled,
                    onToggle = vm::setBatterySaverAmoled,
                    enabled = batteryAmoledApplies,
                    description = stringResource(
                        if (batteryAmoledApplies) {
                            R.string.theme_battery_amoled_desc
                        } else {
                            R.string.theme_battery_amoled_inert_desc
                        }
                    )
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.VisibilityOff,
                    title = stringResource(R.string.settings_hide_status_bar),
                    value = onOff(vm.hideStatusBar),
                    checked = vm.hideStatusBar,
                    onToggle = vm::setHideStatusBar,
                    description = stringResource(R.string.settings_hide_status_bar_desc)
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.Fullscreen,
                    title = stringResource(R.string.settings_hide_nav_bar),
                    value = onOff(vm.hideNavigationBar),
                    checked = vm.hideNavigationBar,
                    onToggle = vm::setHideNavigationBar,
                    description = stringResource(R.string.settings_hide_nav_bar_desc)
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.StayCurrentPortrait,
                    title = stringResource(R.string.settings_keep_screen_on),
                    value = onOff(vm.keepScreenOn),
                    checked = vm.keepScreenOn,
                    onToggle = vm::setKeepScreenOn,
                    description = stringResource(R.string.settings_keep_screen_on_desc)
                )
            )
        )

        // ---- Accessibility ------------------------------------------
        SectionLabel(stringResource(LookFeelCategory.Accessibility.labelRes))
        SettingsTileGrid(
            listOf(
                SettingsTileEntry(
                    icon = Icons.Filled.Opacity,
                    title = stringResource(R.string.theme_reduce_transparency),
                    value = onOff(vm.reduceTransparency),
                    checked = vm.reduceTransparency,
                    onToggle = vm::setReduceTransparency,
                    description = stringResource(
                        R.string.theme_reduce_transparency_desc
                    )
                ),
                SettingsTileEntry(
                    icon = Icons.Filled.Animation,
                    title = stringResource(R.string.settings_reduce_motion),
                    value = onOff(vm.reduceMotion),
                    checked = vm.reduceMotion,
                    onToggle = vm::setReduceMotion,
                    description = stringResource(R.string.settings_reduce_motion_desc)
                )
            )
        )
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Add-button picker: one live preview per [FabStyle] — each preview is
 * the real button at small size, so tapping one plays its tap
 * animation and selects it in the same gesture.
 */
@Composable
private fun FabStyleRow(
    selected: FabStyle,
    onSelect: (FabStyle) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_fab_style),
                fontSize = 13.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
                color = p.text
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(selected.labelRes),
                fontSize = 11.sp,
                color = p.muted
            )
        }
        Spacer(Modifier.height(8.dp))
        // Six fixed 48dp cells need 288dp, but the popup floor is
        // 240dp (208dp of row width after padding) and at 125% display
        // size a narrow window leaves even less scaled width, so the
        // last cells used to clip. Wrap into balanced rows instead:
        // one row of six where it fits, otherwise 3 + 3 (then 2/1 on
        // pathologically narrow widths), keeping every cell at its
        // full 48dp touch target.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 288.dp -> 6
                maxWidth >= 144.dp -> 3
                maxWidth >= 96.dp -> 2
                else -> 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FabStyle.entries.chunked(columns).forEach { rowStyles ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        rowStyles.forEach { style ->
                            FabPreviewCell(
                                style = style,
                                selected = style == selected,
                                onSelect = { onSelect(style) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FabPreviewCell(
    style: FabStyle,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val p = LocalPalette.current
    val styleLabel = stringResource(
        R.string.fab_style_content_desc,
        stringResource(style.labelRes)
    )
    Box(
        Modifier
            // 48dp: six cells must fit the 336dp popup minus row padding
            // (304dp); at 52dp they totalled 312dp and the last cell squeezed.
            .size(48.dp)
            .semantics(mergeDescendants = true) { contentDescription = styleLabel }
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onSelect
            )
            .background(
                if (selected) p.accentSoft else Color.Transparent,
                RoundedCornerShape(14.dp)
            )
            .then(
                if (selected) Modifier.border(2.dp, p.accentForeground, RoundedCornerShape(14.dp))
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        // The cell itself is the accessible radio button (style name +
        // selected state above); the live preview keeps its tap animation
        // but contributes no semantics of its own, so TalkBack never hears
        // a generic "Add" for a style choice.
        Box(Modifier.clearAndSetSemantics {}) {
            SerieeAddButton(
                style = style,
                modifier = Modifier.size(44.dp),
                onClick = onSelect
            )
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = p.accentForeground,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(15.dp)
                    .background(p.surface, CircleShape)
                    .padding(1.dp)
            )
        }
    }
}

/**
 * Display-size slider: 85–125% in 5% steps. While the thumb moves,
 * [onSelect] only updates the preview percent: the sample card below
 * the slider re-renders at that size, and nothing else re-measures.
 * [onFinished] commits the value to the ViewModel on release, and the
 * whole interface rescales once, from MainActivity's root density.
 */
@Composable
private fun UiSizeRow(
    percent: Int,
    committedPercent: Int,
    onSelect: (Int) -> Unit,
    onFinished: () -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_ui_size),
                fontSize = 13.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
                color = p.text,
                modifier = Modifier.weight(1f)
            )
            Text(
                "$percent%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (p.isNeoBrutalist) p.text else p.accentForeground
            )
        }
        // Full description, never truncated (#583).
        Text(
            stringResource(R.string.settings_ui_size_desc),
            fontSize = 10.sp,
            color = p.muted,
            lineHeight = 14.sp
        )
        Slider(
            value = percent.toFloat(),
            onValueChange = { onSelect(it.roundToInt()) },
            onValueChangeFinished = onFinished,
            valueRange = 85f..125f,
            steps = 7,
            colors = if (p.isNeoBrutalist) {
                SliderDefaults.colors(
                    thumbColor = NeoBrutalistColors.Black,
                    activeTrackColor = NeoBrutalistColors.Black,
                    inactiveTrackColor = p.chip
                )
            } else {
                SliderDefaults.colors(
                    thumbColor = p.accentForeground,
                    activeTrackColor = p.accentForeground,
                    inactiveTrackColor = p.chip
                )
            },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Display size"
                stateDescription = "$percent%"
            }
        )
        Spacer(Modifier.height(8.dp))
        // Live preview sample: a miniature card rendered at the preview
        // density. The popup content carries the committed display-size
        // density (re-provided in SerieeThemeMenu), and scaling the
        // whole page to the preview value would resize the slider under
        // the finger, so the preview lives in this fixed-size, clipped
        // sample instead, scaled relative to the committed percent.
        // Only this small subtree re-measures while the thumb moves.
        Box(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .themedSurface(RoundedCornerShape(12.dp), p.chip)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density * (percent / committedPercent.toFloat()),
                    fontScale = baseDensity.fontScale
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 40.dp)
                            .themedSurface(RoundedCornerShape(6.dp), p.accentSoft)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.settings_ui_size_preview),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = p.text,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .themedSurface(RoundedCornerShape(3.dp), p.border)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(0.6f)
                                    .fillMaxHeight()
                                    .background(p.accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One Settings tile: navigation (chevron) or toggle (switch on the tile). */
private data class SettingsTileEntry(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val value: String? = null,
    val wide: Boolean = false,
    val checked: Boolean? = null,
    val onToggle: ((Boolean) -> Unit)? = null,
    // Background action in flight (issue #536): spinner instead of the
    // chevron, tile locked, status announced as a polite live region.
    val loading: Boolean = false,
    // False when the setting cannot take effect in the current state
    // (e.g. AMOLED in battery saver outside Classic dark, #328). The tile
    // still long-presses to its detail so the reason stays reachable.
    val enabled: Boolean = true,
    // Long description shown in a detail dialog on long-press instead of
    // truncating inside the tile (#583). Null keeps the plain tile.
    val description: String? = null,
    // Last so navigation entries can use a trailing lambda for the click.
    val onClick: () -> Unit = {}
)

/** Tile silhouette for the active theme, shared by Settings and Look & Feel tiles. */
private fun settingsTileShape(p: SeriePalette): Shape = when {
    p.isMetro -> RoundedCornerShape(0.dp)
    p.isCyber -> CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)
    p.isNeoBrutalist -> RoundedCornerShape(8.dp)
    p.isGlass -> RoundedCornerShape(24.dp)
    else -> RoundedCornerShape(18.dp)
}

/**
 * Tile fill for the active theme: Metro solid accent/primary squares
 * (alternating by [index] like Windows Phone), Cyber chamfer / Neo hard
 * shadow / glass sheen via [liquidGlass], otherwise a palette card. A
 * custom background photo shows through the glass/card treatments the
 * same way it does behind Settings tiles.
 */
@Composable
private fun Modifier.settingsTileBackground(
    p: SeriePalette,
    shape: Shape,
    index: Int,
    fill: Color? = null
): Modifier = when {
    p.isMetro -> clip(shape).background(fill ?: if (index % 2 == 0) p.accent else p.primary)
    // Selected fill goes INTO the themed surface: painting it over the
    // top afterwards covered the Neo hard shadow / Cyber neon edge.
    p.isCyber || p.isNeoBrutalist || p.isGlass -> liquidGlass(shape = shape, tint = fill)
    else -> clip(shape).background(fill ?: p.card).border(1.dp, p.border, shape)
}

/** Two-column Settings tile grid; wide tiles span both columns. */
@Composable
private fun SettingsTileGrid(entries: List<SettingsTileEntry>) {
    if (entries.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("settings-tiles"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        settingsTileRows(entries.map { if (it.wide) 2 else 1 }).forEach { row ->
            Row(
                // Intrinsic height so both tiles in a row stretch to
                // the taller one when large font grows a tile past
                // its minimum height (hunt7 P3).
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { index ->
                    SettingsTile(
                        entry = entries[index],
                        index = index,
                        modifier = Modifier
                            .weight(if (entries[index].wide) 2f else 1f)
                            .fillMaxHeight()
                    )
                }
                if (row.size == 1 && !entries[row[0]].wide) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * A Settings tile whose shape follows the active theme: Metro gets sharp
 * accent-filled Windows-Phone tiles, Cyber chamfered neon panels (via
 * [liquidGlass]), Neo-Brutalism thick borders with hard shadows (also
 * [liquidGlass]), Glass/Liquid/Frost rounded glass, and every other style
 * a palette card. One merged TalkBack node per tile.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsTile(entry: SettingsTileEntry, index: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape: Shape = settingsTileShape(p)
    // Long-press detail (#583): the full description lives here, never
    // truncated inside the tile.
    var showDetail by remember(entry.title, entry.description) { mutableStateOf(false) }
    val detailLabel = stringResource(R.string.lookfeel_detail_action)
    // Metro tiles are solid accent/primary fills like Windows Phone; the
    // foreground tokens keep text AA on either fill.
    val metroFill = if (index % 2 == 0) p.accent else p.primary
    val baseForeground = if (p.isMetro) {
        if (index % 2 == 0) p.onAccent else p.onPrimary
    } else {
        p.text
    }
    val foreground = if (entry.enabled) baseForeground else baseForeground.copy(alpha = 0.55f)
    val mutedForeground = when {
        !entry.enabled -> p.muted.copy(alpha = 0.6f)
        p.isMetro -> foreground.copy(alpha = 0.85f)
        else -> p.muted
    }
    val toggle = entry.onToggle
    val onLongClick: (() -> Unit)? = if (entry.description != null) {
        { showDetail = true }
    } else {
        null
    }
    val interaction = if (toggle != null && entry.checked != null) {
        if (onLongClick != null) {
            // combinedClickable keeps tap = toggle and long-press =
            // detail; the switch state is announced via toggleableState
            // so TalkBack hears the same node toggleable() would give.
            // A disabled tile still opens its detail (that is where the
            // reason lives), it just does not toggle.
            Modifier
                .semantics(mergeDescendants = true) {
                    toggleableState = if (entry.checked) {
                        ToggleableState.On
                    } else {
                        ToggleableState.Off
                    }
                    if (!entry.enabled) disabled()
                }
                .combinedClickable(
                    enabled = !entry.loading,
                    role = Role.Switch,
                    onLongClickLabel = detailLabel,
                    onLongClick = onLongClick,
                    onClick = { if (entry.enabled) toggle(!entry.checked) }
                )
        } else {
            Modifier
                .semantics(mergeDescendants = true) {}
                .toggleable(
                    value = entry.checked,
                    enabled = entry.enabled && !entry.loading,
                    role = Role.Switch
                ) { toggle(it) }
        }
    } else if (onLongClick != null) {
        Modifier
            .semantics(mergeDescendants = true) {
                if (entry.loading) liveRegion = LiveRegionMode.Polite
                if (!entry.enabled) disabled()
            }
            .combinedClickable(
                enabled = !entry.loading,
                role = Role.Button,
                onLongClickLabel = detailLabel,
                onLongClick = onLongClick,
                onClick = { if (entry.enabled) entry.onClick() }
            )
    } else {
        Modifier
            .semantics(mergeDescendants = true) {
                if (entry.loading) liveRegion = LiveRegionMode.Polite
            }
            .clickable(
                role = Role.Button,
                enabled = entry.enabled && !entry.loading,
                onClick = entry.onClick
            )
    }
    Column(
        modifier = modifier
            // Minimum, not fixed: at font scale 2.0 the title/value
            // need more than 104dp and a fixed height clipped them
            // vertically (hunt7 P3). The tile grows instead.
            .heightIn(min = if (entry.wide) 88.dp else 104.dp)
            .focusRing(p.accentForeground, shape)
            .settingsTileBackground(p, shape, index)
            .then(interaction)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (entry.loading) {
                SerieeCircularProgress(
                    modifier = Modifier.size(22.dp).clearAndSetSemantics {},
                    color = if (p.isMetro) foreground else p.accentForeground,
                    strokeWidth = 2.5.dp
                )
            } else {
                Icon(
                    entry.icon,
                    contentDescription = null,
                    tint = if (p.isMetro || p.isNeoBrutalist) foreground else p.accentForeground,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (toggle != null && entry.checked != null) {
                Switch(
                    checked = entry.checked,
                    enabled = entry.enabled,
                    // Visual only: the tile owns the toggle.
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = if (p.isMetro) metroFill else p.onAccent,
                        checkedTrackColor = if (p.isMetro) foreground else p.accent,
                        uncheckedThumbColor = mutedForeground,
                        uncheckedTrackColor = if (p.isMetro) {
                            foreground.copy(alpha = 0.35f)
                        } else {
                            p.chip
                        },
                        uncheckedBorderColor = if (p.isMetro) foreground else p.border
                    )
                )
            } else if (!entry.loading) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = mutedForeground,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            entry.title,
            fontSize = 14.sp,
            fontFamily = if (p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
            color = foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )
        if (entry.value != null) {
            Text(
                entry.value,
                fontSize = 11.sp,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) {
                    FontFamily.Monospace
                } else {
                    FontFamily.Default
                },
                color = mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (showDetail && entry.description != null) {
        Dialog(onDismissRequest = { showDetail = false }) {
            Surface(
                shape = shape,
                color = p.overflowContainerColor(1f),
                border = if (p.isNeoBrutalist) BorderStroke(2.5.dp, p.border) else null,
                shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth().testTag("lookfeel-tile-detail")
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            entry.icon,
                            contentDescription = null,
                            tint = if (p.isNeoBrutalist) p.text else p.accentForeground,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            entry.title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        if (entry.checked != null) {
                            Text(
                                stringResource(lookFeelTileStatusRes(entry.checked)),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.muted
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        entry.description,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = p.muted
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { showDetail = false },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(
                            stringResource(R.string.close),
                            color = if (p.isNeoBrutalist) p.text else p.accentForeground
                        )
                    }
                }
            }
        }
    }
}

/**
 * Custom background photo for every theme (Egi, 2026-12-20): photo
 * picker (no broad permission), crop-fit rendering behind the app,
 * blur + dim + card-opacity sliders for readability, and reset back
 * to the theme default. The image is copied downscaled into
 * app-private storage; full backups bundle that downscaled copy.
 */
@Composable
private fun CustomBackgroundControls(vm: SerieeViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val extras = vm.customExtras
    // The configured photo can vanish under us (restore with a stale
    // path, file deleted outside the app). Sliders must not pretend
    // it is still active (hunt7 P4).
    val imageMissing = remember(extras.imagePath) {
        extras.imagePath != null && !File(extras.imagePath).isFile
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.setCustomBackgroundImage(context, uri)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            stringResource(R.string.settings_custom_background),
            fontSize = 13.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = p.text
        )
        Text(
            stringResource(R.string.settings_custom_background_desc),
            fontSize = 10.sp,
            color = p.muted,
            lineHeight = 14.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackgroundActionChip(
                label = stringResource(
                    when {
                        vm.backgroundImporting -> R.string.loading_background_importing
                        extras.imagePath == null || imageMissing ->
                            R.string.studio_pick_image
                        else -> R.string.studio_change_image
                    }
                ),
                loading = vm.backgroundImporting
            ) {
                picker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts
                            .PickVisualMedia.ImageOnly
                    )
                )
            }
            // Reset also cancels an in-flight import, so it stays
            // available while importing even before a first image lands.
            if (extras.imagePath != null || vm.backgroundImporting) {
                BackgroundActionChip(
                    label = stringResource(R.string.settings_custom_background_reset)
                ) { vm.removeCustomBackgroundImage() }
            }
        }
        if (imageMissing) {
            Text(
                stringResource(R.string.settings_custom_background_missing),
                fontSize = 11.sp,
                color = p.muted,
                lineHeight = 15.sp
            )
        }
        if (extras.imagePath != null && !imageMissing) {
            BackgroundSlider(
                label = stringResource(
                    R.string.studio_image_dim, (extras.imageDim * 100).roundToInt()
                ),
                valueDescription = "${(extras.imageDim * 100).roundToInt()}%",
                value = extras.imageDim,
                range = 0f..0.85f
            ) { v ->
                vm.updateCustomExtras(switchToCustom = false) { it.copy(imageDim = v) }
            }
            BackgroundSlider(
                label = stringResource(
                    R.string.studio_image_blur, extras.imageBlur.roundToInt()
                ),
                valueDescription = extras.imageBlur.roundToInt().toString(),
                value = extras.imageBlur,
                range = 0f..25f
            ) { v ->
                vm.updateCustomExtras(switchToCustom = false) { it.copy(imageBlur = v) }
            }
            BackgroundSlider(
                label = stringResource(
                    R.string.studio_surface_opacity,
                    (extras.surfaceOpacity * 100).roundToInt()
                ),
                valueDescription = "${(extras.surfaceOpacity * 100).roundToInt()}%",
                value = extras.surfaceOpacity,
                range = 0.25f..1f
            ) { v ->
                vm.updateCustomExtras(switchToCustom = false) {
                    it.copy(surfaceOpacity = v)
                }
            }
            Text(
                stringResource(R.string.studio_image_note),
                fontSize = 10.sp,
                color = p.muted,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun BackgroundActionChip(
    label: String,
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    // Theme shape in both states, so entering the busy state does not
    // change the chip's silhouette: Metro square, Cyber chamfer, Neo 8dp,
    // glass/other pill.
    val shape = themedLoadingShape(p, 999.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .themedSurface(shape, p.chip)
            .border(if (p.isNeoBrutalist) 2.dp else 1.dp, p.border, shape)
            .then(
                if (loading) {
                    Modifier.semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                    }
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, enabled = !loading, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            SerieeCircularProgress(
                modifier = Modifier.size(14.dp).clearAndSetSemantics {},
                color = p.accentForeground,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (loading) p.muted else p.text
        )
    }
}

@Composable
private fun BackgroundSlider(
    label: String,
    valueDescription: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val p = LocalPalette.current
    // Local drag state; persist once on release (a11y M6), not per tick.
    var local by remember(value) { mutableFloatStateOf(value) }
    Column {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Slider(
            value = local.coerceIn(range.start, range.endInclusive),
            onValueChange = { local = it },
            onValueChangeFinished = { onValueChange(local) },
            valueRange = range,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueDescription
            },
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.chip
            )
        )
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    /**
     * Kept for call-site compatibility: the row is now the single toggleable
     * node and the inner Switch never handles clicks, so [onCheckedChange]
     * is always invoked exactly once per tap either way.
     */
    switchHandlesClick: Boolean = true,
    /** Tighter padding and a single-line subtitle; used where many rows must fit one screen. */
    compact: Boolean = false,
    /** False when the setting cannot take effect in the current state (#328). */
    enabled: Boolean = true
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            // One toggleable Switch node for the whole row (#329): merging
            // descendants keeps TalkBack from meeting the row and the inner
            // Switch as two separate controls for the same setting.
            .semantics(mergeDescendants = true) {}
            .toggleable(enabled = enabled, value = checked, role = Role.Switch) { onCheckedChange(it) }
            .padding(horizontal = 16.dp, vertical = if (compact) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
                color = if (enabled) p.text else p.muted
            )
            Text(
                subtitle,
                fontSize = 10.sp,
                color = if (enabled) p.muted else p.muted.copy(alpha = 0.6f),
                lineHeight = 14.sp,
                maxLines = if (compact) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            // Visual only: the row above owns the toggle (see toggleable).
            onCheckedChange = null,
            colors = if (p.isNeoBrutalist) {
                SwitchDefaults.colors(
                    checkedThumbColor = NeoBrutalistColors.Black,
                    checkedTrackColor = NeoBrutalistColors.Yellow,
                    checkedBorderColor = NeoBrutalistColors.Black,
                    uncheckedThumbColor = NeoBrutalistColors.Black,
                    uncheckedTrackColor = p.chip,
                    uncheckedBorderColor = p.border
                )
            } else {
                SwitchDefaults.colors(
                    checkedThumbColor = p.onAccent,
                    checkedTrackColor = p.accent,
                    uncheckedThumbColor = p.muted,
                    uncheckedTrackColor = p.chip,
                    uncheckedBorderColor = p.border
                )
            }
        )
    }
}

/** Preview shapes are built explicitly so a swatch shows its own style's
 * corners, not the active Metro-square / Cyber-chamfer shim. */
private fun PreviewShape(radius: androidx.compose.ui.unit.Dp) =
    androidx.compose.foundation.shape.RoundedCornerShape(radius)

@Composable
private fun ThemeSwatch(
    mode: AppThemeMode,
    style: AppThemeStyle,
    systemDark: Boolean,
    custom: CustomThemeColors,
    reduceTransparency: Boolean = false
) {
    val dark = when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    // Both dynamic schemes (#327): the System swatch is a light/dark split,
    // so its halves must not share whichever scheme matches right now.
    val lightScheme = rememberMaterialYouScheme(style == AppThemeStyle.MaterialYou, false)
    val darkScheme = rememberMaterialYouScheme(style == AppThemeStyle.MaterialYou, true)
    val dynamicScheme = materialYouSchemeForMode(mode, systemDark, lightScheme, darkScheme)
    val palette = previewPalette(
        mode, style, systemDark, custom, dynamicScheme, reduceTransparency
    )
    if (style == AppThemeStyle.NeoBrutalism) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .neoBrutalist(
                    backgroundColor = palette.bg,
                    borderColor = palette.border,
                    shadowColor = palette.border,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                    cornerRadius = 8.dp
                )
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(11.dp)
                    .clip(PreviewShape(3.dp))
                    // palette.primary is the selected Neo tone (#327).
                    .background(palette.primary)
                    .border(1.5.dp, palette.border, PreviewShape(3.dp))
            )
        }
        return
    }
    if (style == AppThemeStyle.Cyber) {
        // A chamfered tile with an accent rail and a duotone corner chip,
        // coloured from the preview palette so Light mode shows the pale
        // blueprint variant (paper + ink accent), not the dark void.
        val tile = CutCornerShape(topStart = 8.dp, topEnd = 0.dp, bottomEnd = 8.dp, bottomStart = 0.dp)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(tile)
                .background(palette.bg)
                .border(1.dp, palette.accent.copy(alpha = 0.9f), tile)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 7.dp, top = 6.dp)
                    .size(width = 12.dp, height = 2.dp)
                    .background(palette.accent)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 4.dp)
                    .size(7.dp)
                    .background(cyberPair(palette))
            )
        }
        return
    }
    if (style == AppThemeStyle.Metro) {
        // Flat accent tiles, outlined so white-on-white stays visible.
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(palette.bg)
                .border(1.dp, LocalPalette.current.muted.copy(alpha = 0.6f))
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(8.dp)
                    .background(MetroColors.accent.copy(alpha = 0.55f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .size(13.dp)
                    .background(MetroColors.accent)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(8.dp)
                    .background(MetroColors.accent.copy(alpha = 0.75f))
            )
        }
        return
    }
    if (style == AppThemeStyle.Custom) {
        // Resolved custom palette (#327): gradient/photo/glass/high-contrast
        // state shows through the actual colours instead of a fixed
        // artist-palette illustration. High contrast resolves to the Neo
        // treatment (isNeoBrutalist), glass/photo thin the card alpha.
        val corner = if (palette.isNeoBrutalist) 4.dp else 9.dp
        val swatchShape = PreviewShape(corner)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(swatchShape)
                .background(
                    palette.gradient?.let { Brush.linearGradient(it) }
                        ?: Brush.linearGradient(listOf(palette.bg, palette.bg))
                )
                .border(
                    if (palette.isNeoBrutalist) 2.dp else 1.dp,
                    if (palette.isNeoBrutalist) palette.border
                    else palette.text.copy(alpha = 0.28f),
                    swatchShape
                )
        ) {
            if (custom.extras.hasImage) {
                // Photo backdrop: sun + ridge over the base colour.
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = palette.star,
                        radius = size.minDimension * 0.11f,
                        center = Offset(size.width * 0.72f, size.height * 0.28f)
                    )
                    val ridge = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, size.height)
                        lineTo(size.width * 0.38f, size.height * 0.45f)
                        lineTo(size.width * 0.62f, size.height * 0.68f)
                        lineTo(size.width * 0.82f, size.height * 0.52f)
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(ridge, color = palette.text.copy(alpha = 0.35f))
                }
            }
            // Card surface at its resolved alpha (glass/photo translucency).
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .size(width = 17.dp, height = 13.dp)
                    .clip(PreviewShape(if (palette.isNeoBrutalist) 3.dp else 4.dp))
                    .background(palette.card)
                    .border(
                        if (palette.isNeoBrutalist) 1.5.dp else 1.dp,
                        if (palette.isNeoBrutalist) palette.border
                        else palette.text.copy(alpha = 0.25f),
                        PreviewShape(if (palette.isNeoBrutalist) 3.dp else 4.dp)
                    )
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 3.dp, top = 3.dp)
                        .size(width = 8.dp, height = 2.5.dp)
                        .clip(PreviewShape(1.5.dp))
                        .background(palette.text.copy(alpha = 0.55f))
                )
            }
            if (palette.isGlass) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.38f), Color.Transparent)
                            )
                        )
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(9.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(palette.accent)
                    .border(
                        1.dp, Color.White.copy(alpha = 0.35f),
                        androidx.compose.foundation.shape.CircleShape
                    )
            )
        }
        return
    }
    val brush = when {
        mode == AppThemeMode.System -> Brush.linearGradient(
            listOf(
                previewPalette(
                    AppThemeMode.Light, style, false, custom, lightScheme, reduceTransparency
                ).bg,
                previewPalette(
                    AppThemeMode.Dark, style, true, custom, darkScheme, reduceTransparency
                ).bg
            )
        )
        palette.gradient != null -> Brush.linearGradient(palette.gradient)
        else -> Brush.linearGradient(listOf(palette.bg, palette.card))
    }
    val outline = if (palette.isLight) palette.text.copy(alpha = 0.28f) else palette.border
    val swatchShape = PreviewShape(9.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(swatchShape)
            .background(brush)
            .border(1.dp, outline, swatchShape)
    ) {
        if (palette.isGlass) {
            // A soft diagonal sheen so the glass styles read as glass.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.38f), Color.Transparent)
                        )
                    )
            )
        }
        // Two little text lines, like a tiny card preview.
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 5.dp, top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                Modifier
                    .size(width = 13.dp, height = 3.5.dp)
                    .clip(PreviewShape(2.dp))
                    .background(palette.text.copy(alpha = 0.30f))
            )
            Box(
                Modifier
                    .size(width = 9.dp, height = 3.5.dp)
                    .clip(PreviewShape(2.dp))
                    .background(palette.text.copy(alpha = 0.30f))
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(9.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.accent)
                .border(
                    1.dp, Color.White.copy(alpha = 0.35f),
                    androidx.compose.foundation.shape.CircleShape
                )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CodeRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    // Background decode in flight (issue #536): spinner replaces the
    // icon, the row locks, and the status is announced politely.
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (loading) {
                    Modifier.semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                    }
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Button, enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            SerieeCircularProgress(
                modifier = Modifier.size(17.dp).clearAndSetSemantics {},
                color = p.accentForeground,
                strokeWidth = 2.dp
            )
        } else {
            Icon(icon, contentDescription = null, tint = if (p.isNeoBrutalist) p.text else p.muted, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = if (enabled && !loading) p.text else p.muted
        )
    }
}

@Composable
internal fun HexColorField(
    label: String,
    color: Color,
    onColorChange: (Color) -> Unit
) {
    val p = LocalPalette.current
    val canonical = color.toHexRgb()
    var text by remember { mutableStateOf(canonical) }
    var lastEmittedRgb by remember { mutableStateOf<String?>(null) }
    // Outside changes (preset pick, reset) refresh the text; our own edits
    // must not, or typing/pasting an 8-digit ARGB value would be truncated
    // back to 6 digits the moment the 6-digit prefix applies (#326).
    LaunchedEffect(canonical) {
        if (canonical != lastEmittedRgb && canonical != text.takeLast(6)) {
            text = canonical
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            fontSize = 10.sp,
            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Bold,
            color = p.muted
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val swatchShape = if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else RoundedCornerShape(9.dp)
            Box(
                Modifier
                    .size(width = 44.dp, height = 34.dp)
                    .clip(swatchShape)
                    .background(color)
                    .border(
                        if (p.isNeoBrutalist) 2.dp else 1.dp,
                        if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.border,
                        swatchShape
                    )
            )
            SField(
                value = text,
                onChange = { raw ->
                    val clean = raw.uppercase()
                        .filter { it in '0'..'9' || it in 'A'..'F' }
                        .take(8)
                    text = clean
                    parseHexColorInput(clean, color.alpha)?.let { parsed ->
                        lastEmittedRgb = parsed.toHexRgb()
                        onColorChange(parsed)
                    }
                },
                modifier = Modifier.weight(1f),
                placeholder = stringResource(R.string.theme_hex_placeholder),
                label = label,
                keyboardType = KeyboardType.Ascii
            )
        }
    }
}

internal fun Color.toHexRgb(): String =
    (toArgb() and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/**
 * Hex field input (#326): 8 digits are ARGB (alpha first, so pasting
 * `80FF0000` gives translucent red, not RGB `80FF00`); 6 digits are RGB and
 * keep the token's current alpha, since hex edits the hue, not the
 * translucency of card/border surfaces. Anything else is still being typed.
 * Alpha floors for text/surface tokens are applied later, at palette
 * resolution, so an ARGB paste can never make text invisible.
 */
internal fun parseHexColorInput(clean: String, currentAlpha: Float): Color? = when {
    clean.length == 8 -> clean.toLongOrNull(16)?.let { Color(it.toInt()) }
    clean.length == 6 -> clean.toLongOrNull(16)?.let {
        Color(0xFF000000L or it).copy(alpha = currentAlpha)
    }
    else -> null
}

@Composable
internal fun ThemePreview(palette: SeriePalette) {
    // Neo treatment follows the previewed palette only (#327): previewing a
    // non-Neo theme while Neo is active (or vice versa) must not borrow it.
    val useNeo = palette.isNeoBrutalist
    val shape = RoundedCornerShape(if (useNeo) 8.dp else 16.dp)
    val previewModifier = if (useNeo) {
        Modifier
            .fillMaxWidth()
            .neoBrutalist(
                backgroundColor = palette.bg,
                borderColor = NeoBrutalistColors.Black,
                shadowColor = NeoBrutalistColors.Black,
                borderWidth = 2.dp,
                shadowOffset = 3.dp,
                cornerRadius = 8.dp
            )
            .padding(12.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                palette.gradient?.let { Brush.linearGradient(it) }
                    ?: Brush.linearGradient(listOf(palette.bg, palette.bg))
            )
            .border(1.dp, palette.border, shape)
            .padding(12.dp)
    }
    Box(modifier = previewModifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(if (useNeo) 6.dp else 7.dp))
                        .background(palette.primary)
                        .then(
                            if (useNeo) {
                                Modifier.border(2.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                            } else {
                                Modifier
                            }
                        )
                )
                Spacer(Modifier.width(8.dp))
                Text("Seriee", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.text)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .themedSurface(RoundedCornerShape(6.dp), if (useNeo) NeoBrutalistColors.SkyBlue else palette.accent.copy(alpha = 0.2f))
                        .then(
                            if (useNeo) {
                                Modifier.border(1.5.dp, NeoBrutalistColors.Black, RoundedCornerShape(6.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        stringResource(R.string.theme_preview_chip),
                        fontSize = 8.sp,
                        fontFamily = if (useNeo || palette.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.Bold,
                        color = if (useNeo) NeoBrutalistColors.Black else palette.accentForeground
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (useNeo) 8.dp else 12.dp))
                    .background(if (palette.isGlass) palette.card.copy(alpha = 0.75f) else palette.card)
                    .border(
                        if (useNeo) 2.dp else 1.dp,
                        if (useNeo) NeoBrutalistColors.Black else palette.border,
                        RoundedCornerShape(if (useNeo) 8.dp else 12.dp)
                    )
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.theme_preview_card_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.text
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (useNeo) 8.dp else 5.dp)
                            .clip(RoundedCornerShape(if (useNeo) 4.dp else 50.dp))
                            .background(palette.chip)
                            .then(
                                if (useNeo) {
                                    Modifier.border(1.5.dp, NeoBrutalistColors.Black, RoundedCornerShape(4.dp))
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.62f)
                                .height(if (useNeo) 8.dp else 5.dp)
                                .clip(RoundedCornerShape(if (useNeo) 4.dp else 50.dp))
                                .background(palette.primary)
                        )
                    }
                }
            }
        }
    }
}


/**
 * Continue-watching reminder settings, opened from the Library Tools
 * dropdown (moved out of Settings). Clear copy: remind if not
 * continued within X days since the last episode watched, with a
 * fictional-title example notification.
 *
 * Themed [Dialog] surface like the Countdown picker (Metro square,
 * Cyber chamfer, Neo thick border, Glass rounded) instead of a
 * default Material AlertDialog that ignored the active theme
 * (hunt7 P5).
 */
@Composable
internal fun ContinueWatchingReminderDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Re-read the notifications permission on resume: returning from
    // system settings must clear (or show) the warning without
    // reopening the dialog (hunt7 P5).
    var resumeTick by remember { mutableStateOf(0) }
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val lifecycle = lifecycleOwner?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val notificationsEnabled = remember(resumeTick) {
        ReminderScheduler.notificationsEnabled(context)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = themedLoadingShape(p, 24.dp),
            color = p.surface,
            border = if (p.isNeoBrutalist) BorderStroke(2.5.dp, p.border) else null,
            shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                Modifier
                    .heightIn(
                        max = minOf(
                            760.dp,
                            LocalConfiguration.current.screenHeightDp.dp * 0.90f
                        ).coerceAtLeast(120.dp)
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp)
            ) {
                Text(
                    stringResource(R.string.settings_stale_reminder),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.continue_reminder_explain),
                    fontSize = 13.sp,
                    color = p.muted,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                SwitchRow(
                    title = stringResource(R.string.settings_stale_reminder),
                    subtitle = stringResource(
                        R.string.settings_stale_reminder_desc,
                        vm.staleWatchingReminderDays
                    ),
                    checked = vm.staleWatchingReminderEnabled,
                    onCheckedChange = vm::setStaleWatchingReminderEnabled
                )
                if (vm.staleWatchingReminderEnabled) {
                    StaleWatchingReminderDaysRow(
                        selected = vm.staleWatchingReminderDays,
                        onSelect = vm::setStaleWatchingReminderDays
                    )
                    if (!notificationsEnabled) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Text(
                                stringResource(
                                    R.string.settings_stale_reminder_notifications_off
                                ),
                                fontSize = 11.sp,
                                color = p.muted,
                                lineHeight = 15.sp
                            )
                            Text(
                                stringResource(R.string.open_notification_settings),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accentForeground,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        ReminderScheduler.openNotificationSettings(context)
                                    }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .themedSurface(themedLoadingShape(p, 16.dp), p.accentSoft)
                        .padding(16.dp)
                ) {
                    Text(
                        stringResource(R.string.continue_reminder_example_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.muted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(
                            R.string.continue_reminder_example_body,
                            vm.staleWatchingReminderDays
                        ),
                        fontSize = 14.sp,
                        color = p.text,
                        lineHeight = 19.sp
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(end = 12.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.close), color = p.accentForeground)
                    }
                }
            }
        }
    }
}

@Composable
private fun StaleWatchingReminderDaysRow(
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            stringResource(R.string.settings_stale_reminder_days),
            fontSize = 13.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = p.text
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.selectableGroup()
        ) {
            listOf(7, 14, 21, 30).forEach { days ->
                val isSelected = days == selected
                val pillShape = themedLoadingShape(p, 10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .background(
                            when {
                                isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                                isSelected -> p.accentSoft
                                else -> Color.Transparent
                            }
                        )
                        .border(
                            BorderStroke(
                                if (p.isNeoBrutalist) 2.dp else 1.dp,
                                when {
                                    p.isNeoBrutalist -> NeoBrutalistColors.Black
                                    isSelected -> p.accentForeground
                                    else -> p.border
                                }
                            ),
                            pillShape
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton
                        ) { onSelect(days) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.settings_stale_reminder_day_option, days),
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                            isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                            else -> p.text
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AppLockTimeoutRow(
    selected: AppLockTimeout,
    onSelect: (AppLockTimeout) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            stringResource(R.string.app_lock_timeout_title),
            fontSize = 13.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Medium,
            color = p.text
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.selectableGroup()
        ) {
            AppLockTimeout.entries.forEach { option ->
                val isSelected = option == selected
                val pillShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .focusRing(p.accentForeground, pillShape)
                        .background(
                            when {
                                isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                                isSelected -> p.accentSoft
                                else -> Color.Transparent
                            }
                        )
                        .border(
                            BorderStroke(
                                if (p.isNeoBrutalist) 2.dp else 1.dp,
                                when {
                                    p.isNeoBrutalist -> NeoBrutalistColors.Black
                                    isSelected -> p.accentForeground
                                    else -> p.border
                                }
                            ),
                            pillShape
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton
                        ) { onSelect(option) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(option.labelRes),
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                            isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                            else -> p.text
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StartTabPage(
    maxHeight: Dp,
    selected: StartTab,
    onBack: () -> Unit,
    onSelect: (StartTab) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
    ) {
        MenuHeader(stringResource(R.string.start_tab_title), onBack)
        StartTab.entries.forEach { option ->
            val isSelected = option == selected
            val rowBg by animateColorAsState(
                targetValue = when {
                    isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                    isSelected -> p.accentSoft
                    else -> Color.Transparent
                },
                animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
                label = "startTabBg_${option.name}"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(rowBg)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton
                    ) { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(option.labelRes),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected || p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                        isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                        else -> p.text
                    },
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.accentForeground,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguagePage(
    maxHeight: Dp,
    selected: AppLanguage,
    onBack: () -> Unit,
    onLanguage: (AppLanguage) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
    ) {
        MenuHeader(stringResource(R.string.language), onBack)
        AppLanguage.entries.forEach { option ->
            val isSelected = option == selected
            val rowBg by animateColorAsState(
                targetValue = when {
                    isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                    isSelected -> p.accentSoft
                    else -> Color.Transparent
                },
                animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
                label = "langBg_${option.name}"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(rowBg)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton
                    ) { onLanguage(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(option.labelRes),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected || p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                        isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                        else -> p.text
                    },
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.accentForeground,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterLanguagePage(
    maxHeight: Dp,
    selected: PosterLanguage,
    onBack: () -> Unit,
    onSelect: (PosterLanguage) -> Unit
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
    ) {
        MenuHeader(stringResource(R.string.poster_language), onBack)
        PosterLanguage.entries.forEach { option ->
            val isSelected = option == selected
            val rowBg by animateColorAsState(
                targetValue = when {
                    isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
                    isSelected -> p.accentSoft
                    else -> Color.Transparent
                },
                animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
                label = "posterLangBg_${option.name}"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(rowBg)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton
                    ) { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(option.labelRes),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected || p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                        isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                        else -> p.text
                    },
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.accentForeground,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExperimentsPage(
    maxHeight: Dp,
    vm: SerieeViewModel,
    onBack: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
    ) {
        MenuHeader(stringResource(R.string.experimental_features), onBack)
        SwitchRow(
            title = stringResource(R.string.experimental_120hz_title),
            subtitle = stringResource(R.string.experimental_120hz_desc),
            checked = vm.experimental120Hz,
            onCheckedChange = vm::setExperimental120Hz
        )
    }
}

/**
 * Countdown widget picker as a dialog, opened from the Library
 * toolbar (and from Settings search, which routes to Library)
 * since #532 moved it out of Settings.
 */
@Composable
internal fun CountdownWidgetDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val maxHeight = minOf(
        760.dp,
        LocalConfiguration.current.screenHeightDp.dp * 0.90f
    ).coerceAtLeast(120.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = when {
                p.isMetro -> androidx.compose.ui.graphics.RectangleShape
                p.isCyber -> CutCornerShape(12.dp)
                p.isNeoBrutalist -> RoundedCornerShape(8.dp)
                else -> RoundedCornerShape(24.dp)
            },
            color = p.surface,
            border = if (p.isNeoBrutalist) BorderStroke(2.5.dp, p.border) else null,
            shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(vertical = 8.dp)) {
                CountdownWidgetPage(
                    maxHeight = maxHeight,
                    vm = vm,
                    onBack = onDismiss
                )
            }
        }
    }
}

/**
 * Picker for the Countdown widget: Automatic (soonest upcoming release) or
 * one pinned awaited film/season. Candidates come from
 * [WidgetData.countdownCandidates]; the pin itself is device-local.
 */
@Composable
private fun CountdownWidgetPage(
    maxHeight: Dp,
    vm: SerieeViewModel,
    onBack: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val candidates = remember(vm.items) {
        WidgetData.countdownCandidates(vm.items, System.currentTimeMillis())
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
    ) {
        MenuHeader(stringResource(R.string.countdown_widget_title), onBack)
        Text(
            stringResource(R.string.countdown_widget_desc),
            fontSize = 12.sp,
            color = p.muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        CountdownPickRow(
            title = stringResource(R.string.countdown_widget_automatic),
            subtitle = null,
            selected = vm.countdownWidgetItemId == null
        ) { vm.setCountdownWidgetItemId(null) }
        if (candidates.isEmpty()) {
            Text(
                stringResource(R.string.countdown_widget_empty),
                fontSize = 12.sp,
                color = p.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        candidates.forEach { candidate ->
            val dateText = android.text.format.DateFormat.getDateFormat(context)
                .format(java.util.Date(candidate.targetAt))
            val season = candidate.item.nextEpisodeSeason
            CountdownPickRow(
                title = candidate.item.title,
                subtitle = if (season != null) {
                    stringResource(R.string.widget_countdown_season, season, dateText)
                } else {
                    dateText
                },
                selected = vm.countdownWidgetItemId == candidate.item.id
            ) { vm.setCountdownWidgetItemId(candidate.item.id) }
        }
    }
}

@Composable
private fun CountdownPickRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val p = LocalPalette.current
    val rowBg by animateColorAsState(
        targetValue = when {
            selected && p.isNeoBrutalist -> NeoBrutalistColors.Yellow
            selected -> p.accentSoft
            else -> Color.Transparent
        },
        animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
        label = "countdownPickBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(rowBg)
            .selectable(selected = selected, role = Role.RadioButton) { onSelect() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = if (selected || p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                    selected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                    else -> p.text
                }
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, color = p.muted)
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.accentForeground,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
