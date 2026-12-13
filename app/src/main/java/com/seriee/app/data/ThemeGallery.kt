package com.seriee.app.data

/**
 * One curated entry of the built-in theme gallery (issue #421).
 *
 * [id] is stable and also names the string resources
 * (`theme_gallery_<id>`), so renaming an id is a strings change too.
 * Every entry is a plain [ThemePreset]: applying one goes through the
 * exact same strict codec + apply path as a pasted/scanned code, so a
 * gallery theme can never smuggle in a value a shared code could not.
 */
data class GalleryTheme(
    val id: String,
    val preset: ThemePreset
) {
    /** The shareable text code for this entry. */
    val code: String get() = ThemePresetCodec.encode(preset)
}

/**
 * Curated starting points for the Custom theme. All entries use the
 * Custom style so the gallery preview (resolved from the preset alone)
 * is exactly what applying produces — Neo/Metro/Cyber accent singletons
 * are global state a preset preview cannot faithfully reproduce.
 * Backdrop photos are never part of a preset; entries that look good
 * over a photo only carry the image tuning (dim/blur/opacity).
 */
object ThemeGallery {

    val themes: List<GalleryTheme> = listOf(
        GalleryTheme(
            id = "midnight_sakura",
            preset = ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Custom,
                accent = 0xFFF472B6,
                backgroundStart = 0xFF1B1035,
                backgroundEnd = 0xFF3B1140,
                gradient = true,
                glass = true,
                extras = CustomThemeExtras(
                    card = 0xE62A1B47,
                    surface = 0xE6221538,
                    border = 0xFF4C2A5E,
                    star = 0xFFFBBF24
                )
            )
        ),
        GalleryTheme(
            id = "ocean_depth",
            preset = ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Custom,
                accent = 0xFF22D3EE,
                backgroundStart = 0xFF04263B,
                backgroundEnd = 0xFF0B3B54,
                gradient = true,
                glass = true,
                extras = CustomThemeExtras(
                    card = 0xE60A3247,
                    surface = 0xE6072A3D,
                    border = 0xFF14506E,
                    info = 0xFF38BDF8
                )
            )
        ),
        GalleryTheme(
            id = "forest_mist",
            preset = ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Custom,
                accent = 0xFF4ADE80,
                backgroundStart = 0xFF0C2118,
                backgroundEnd = 0xFF173B2A,
                gradient = true,
                extras = CustomThemeExtras(
                    card = 0xFF142E21,
                    surface = 0xFF10261B,
                    border = 0xFF26503B,
                    success = 0xFF4ADE80
                )
            )
        ),
        GalleryTheme(
            id = "sunset_ember",
            preset = ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Custom,
                accent = 0xFFFB923C,
                backgroundStart = 0xFF2B1206,
                backgroundEnd = 0xFF571F0E,
                gradient = true,
                extras = CustomThemeExtras(
                    card = 0xFF3A1C0D,
                    surface = 0xFF301709,
                    border = 0xFF6B3A1E,
                    reminder = 0xFFFDBA74,
                    star = 0xFFFACC15
                )
            )
        ),
        GalleryTheme(
            id = "lavender_haze",
            preset = ThemePreset(
                mode = AppThemeMode.Light,
                style = AppThemeStyle.Custom,
                accent = 0xFF8B5CF6,
                backgroundStart = 0xFFF1EAFE,
                backgroundEnd = 0xFFE3D7FC,
                gradient = true,
                extras = CustomThemeExtras(
                    text = 0xFF2E1065,
                    muted = 0xFF6D5A9E,
                    card = 0xFFFFFFFF,
                    surface = 0xFFF7F2FF,
                    border = 0xFFD6C6F5
                )
            )
        ),
        GalleryTheme(
            id = "mono_ink",
            preset = ThemePreset(
                mode = AppThemeMode.Light,
                style = AppThemeStyle.Custom,
                accent = 0xFF111827,
                backgroundStart = 0xFFF8FAFC,
                backgroundEnd = 0xFFE2E8F0,
                gradient = false,
                highContrast = true,
                extras = CustomThemeExtras(
                    text = 0xFF0B1220,
                    muted = 0xFF475569,
                    card = 0xFFFFFFFF,
                    surface = 0xFFF1F5F9,
                    border = 0xFF94A3B8
                )
            )
        ),
        GalleryTheme(
            id = "citrus_pop",
            preset = ThemePreset(
                mode = AppThemeMode.Light,
                style = AppThemeStyle.Custom,
                accent = 0xFFF59E0B,
                backgroundStart = 0xFFFFF7E0,
                backgroundEnd = 0xFFFFE9B8,
                gradient = true,
                extras = CustomThemeExtras(
                    text = 0xFF451A03,
                    muted = 0xFF92400E,
                    card = 0xFFFFFFFF,
                    surface = 0xFFFFFBEB,
                    border = 0xFFFCD34D,
                    star = 0xFFF59E0B
                )
            )
        ),
        GalleryTheme(
            id = "rose_quartz",
            preset = ThemePreset(
                mode = AppThemeMode.Light,
                style = AppThemeStyle.Custom,
                accent = 0xFFF43F5E,
                backgroundStart = 0xFFFFF1F2,
                backgroundEnd = 0xFFFFE4E6,
                gradient = true,
                glass = true,
                extras = CustomThemeExtras(
                    text = 0xFF4C0519,
                    muted = 0xFF9F1239,
                    card = 0xE6FFFFFF,
                    surface = 0xE6FFF5F6,
                    border = 0xFFFECDD3
                )
            )
        ),
        GalleryTheme(
            id = "deep_space",
            preset = ThemePreset(
                mode = AppThemeMode.Dark,
                style = AppThemeStyle.Custom,
                accent = 0xFF818CF8,
                backgroundStart = 0xFF050816,
                backgroundEnd = 0xFF111133,
                gradient = true,
                extras = CustomThemeExtras(
                    card = 0xFF10142E,
                    surface = 0xFF0B0F24,
                    border = 0xFF2A3066,
                    info = 0xFF93C5FD
                )
            )
        ),
        GalleryTheme(
            id = "matcha_cream",
            preset = ThemePreset(
                mode = AppThemeMode.Light,
                style = AppThemeStyle.Custom,
                accent = 0xFF65A30D,
                backgroundStart = 0xFFF7FEE7,
                backgroundEnd = 0xFFECFCCB,
                gradient = true,
                extras = CustomThemeExtras(
                    text = 0xFF1A2E05,
                    muted = 0xFF4D7C0F,
                    card = 0xFFFFFFFF,
                    surface = 0xFFF9FDEE,
                    border = 0xFFD9F99D,
                    success = 0xFF65A30D
                )
            )
        )
    )
}
