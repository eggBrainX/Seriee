package com.seriee.app.ui

import androidx.annotation.StringRes
import com.seriee.app.R

/**
 * Categories of the redesigned Look & Feel panel (#583). The panel mirrors
 * the Settings presentation — a blurred sheet of two-column, theme-shaped
 * tiles — grouped under these headings, with no search field.
 */
internal enum class LookFeelCategory(@StringRes val labelRes: Int) {
    Theme(R.string.lookfeel_category_theme),
    Display(R.string.lookfeel_category_display),
    Poster(R.string.lookfeel_category_poster),
    BackgroundScreen(R.string.lookfeel_category_background_screen),
    Accessibility(R.string.lookfeel_category_accessibility)
}

/**
 * Every control that lives in Look & Feel, mapped to its category. This is
 * the inventory the tile layout is built from: adding a Look & Feel control
 * means adding an entry here, so a control cannot silently drop out of the
 * panel during a layout change.
 */
internal enum class LookFeelSetting(val category: LookFeelCategory) {
    AppearanceMode(LookFeelCategory.Theme),
    ThemeStyle(LookFeelCategory.Theme),
    AccentOptions(LookFeelCategory.Theme),
    CustomStudio(LookFeelCategory.Theme),
    HideTabsWhileScrolling(LookFeelCategory.Display),
    SettingsTiles(LookFeelCategory.Display),
    FabStyle(LookFeelCategory.Display),
    PosterAccent(LookFeelCategory.Poster),
    AnimatedPoster(LookFeelCategory.Poster),
    PosterLanguage(LookFeelCategory.Poster),
    CustomBackground(LookFeelCategory.BackgroundScreen),
    DisplaySize(LookFeelCategory.BackgroundScreen),
    DataSaver(LookFeelCategory.BackgroundScreen),
    BatterySaverAmoled(LookFeelCategory.BackgroundScreen),
    HideStatusBar(LookFeelCategory.BackgroundScreen),
    HideNavigationBar(LookFeelCategory.BackgroundScreen),
    KeepScreenOn(LookFeelCategory.BackgroundScreen),
    ReduceTransparency(LookFeelCategory.Accessibility),
    ReduceMotion(LookFeelCategory.Accessibility)
}

/** The settings shown under [category], in panel order. */
internal fun lookFeelSettingsIn(category: LookFeelCategory): List<LookFeelSetting> =
    LookFeelSetting.entries.filter { it.category == category }

/** On/Off status label shown on a toggle tile. */
@StringRes
internal fun lookFeelTileStatusRes(checked: Boolean): Int =
    if (checked) R.string.automation_on else R.string.automation_off
