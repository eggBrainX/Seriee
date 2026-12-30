package com.seriee.app.data

/**
 * Fine-grained custom theme settings layered on top of the basic accent and
 * background. Every colour is an optional ARGB override: null means "derive it
 * automatically", so untouched tokens keep following the base theme.
 */
data class CustomThemeExtras(
    val text: Long? = null,
    val muted: Long? = null,
    val card: Long? = null,
    val surface: Long? = null,
    val border: Long? = null,
    val success: Long? = null,
    val warning: Long? = null,
    val danger: Long? = null,
    val info: Long? = null,
    val reminder: Long? = null,
    val star: Long? = null,
    /** Absolute path of the picked background image inside app storage. */
    val imagePath: String? = null,
    val imageEnabled: Boolean = false,
    /** 0..0.85 black scrim over the image so text stays readable. */
    val imageDim: Float = 0.35f,
    /** Blur radius in dp (only rendered on Android 12+). */
    val imageBlur: Float = 0f,
    /** Opacity of cards and surfaces while an image is the background. */
    val surfaceOpacity: Float = 0.72f
) {
    /**
     * True only when the backdrop file is actually there and decodable.
     * Prefs can outlive the file (device transfer, prefs-only restore,
     * manual deletion) and a corrupt file renders nothing; either way a
     * dead path must not keep surfaces translucent over a picture that
     * never renders. The bounds decode is cached by path+length+mtime so
     * repeated reads (every palette resolve) only stat the file.
     */
    val hasImage: Boolean
        get() = imageEnabled && !imagePath.isNullOrBlank() &&
            isDecodableBackdropFile(imagePath)

    /**
     * This extras copy as a backup restore may keep it. [imagePath] names a
     * file on the device that made the backup, so it is re-rooted under this
     * device's [themeDir] by file name — and dropped (with the image
     * disabled) when no bundled file was restored there, so a foreign
     * absolute path is never trusted as the backdrop. Call only after the
     * backup's bundled files have been committed into [themeDir], so the
     * existence check sees the restored file.
     */
    fun withRestoredImagePath(themeDir: java.io.File): CustomThemeExtras {
        val path = imagePath ?: return this
        val bundled = java.io.File(themeDir, java.io.File(path).name)
        return if (bundled.isFile) {
            copy(imagePath = bundled.absolutePath)
        } else {
            copy(imagePath = null, imageEnabled = false)
        }
    }

    fun hasColorOverrides(): Boolean = listOf(
        text, muted, card, surface, border, success, warning, danger, info, reminder, star
    ).any { it != null }

    fun toJson(): String = org.json.JSONObject().apply {
        // NaN/Infinity must never reach JSONObject.put (it throws).
        fun finite(v: Float, fallback: Float) =
            if (v.isFinite()) v else fallback
        // Must not be named `put`: a local `put(String, Long?)` would shadow
        // JSONObject.put and call itself forever (StackOverflowError).
        fun putColor(key: String, v: Long?) { if (v != null) put(key, v) }
        putColor("text", text); putColor("muted", muted); putColor("card", card)
        putColor("surface", surface); putColor("border", border); putColor("success", success)
        putColor("warning", warning); putColor("danger", danger); putColor("info", info)
        putColor("reminder", reminder); putColor("star", star)
        imagePath?.let { put("imagePath", it) }
        put("imageEnabled", imageEnabled)
        put("imageDim", finite(imageDim, 0.35f).toDouble())
        put("imageBlur", finite(imageBlur, 0f).toDouble())
        put("surfaceOpacity", finite(surfaceOpacity, 0.72f).toDouble())
    }.toString()

    companion object {
        fun fromJson(raw: String?): CustomThemeExtras {
            if (raw.isNullOrBlank()) return CustomThemeExtras()
            return runCatching {
                // theme_extras.json rides in the same untrusted backup
                // archive as backup.json; cap its nesting before the
                // recursive org.json parse, exactly as parseBackupJson does.
                requireJsonDepthWithinCap(raw)
                val o = org.json.JSONObject(raw)
                // Same alpha guard as theme codes: a restored backup must
                // not resurrect near-invisible text/surfaces either.
                // Per-field tolerance (hunt10 L5): one wrong-typed
                // colour drops that field, not the whole extras
                // object (image path included).
                fun color(key: String): Long? {
                    if (!o.has(key) || o.isNull(key)) return null
                    val raw = when (val v = o.opt(key)) {
                        is Number -> v.toLong()
                        else -> return null
                    }
                    return clampThemeAlpha(
                        raw and 0xFFFFFFFFL, minAlphaForExtra(key)
                    )
                }
                fun tuning(key: String, fallback: Float, range: ClosedFloatingPointRange<Float>): Float {
                    val v = o.optDouble(key, fallback.toDouble())
                    return if (v.isFinite()) v.toFloat().coerceIn(range) else fallback
                }
                val d = CustomThemeExtras()
                CustomThemeExtras(
                    text = color("text"), muted = color("muted"), card = color("card"),
                    surface = color("surface"), border = color("border"),
                    success = color("success"), warning = color("warning"),
                    danger = color("danger"), info = color("info"),
                    reminder = color("reminder"), star = color("star"),
                    imagePath = o.optString("imagePath", "").ifBlank { null },
                    imageEnabled = o.optBoolean("imageEnabled", d.imageEnabled),
                    imageDim = tuning("imageDim", d.imageDim, 0f..0.85f),
                    imageBlur = tuning("imageBlur", d.imageBlur, 0f..25f),
                    surfaceOpacity = tuning("surfaceOpacity", d.surfaceOpacity, 0.25f..1f)
                )
            }.getOrDefault(CustomThemeExtras())
        }
    }
}

/**
 * Portable snapshot of the user's theme, shared as a short text code.
 *
 * Colours are stored as unsigned 32-bit ARGB values so a code survives a
 * copy/paste round-trip through the clipboard without locale issues.
 */
data class ThemePreset(
    val mode: AppThemeMode = AppThemeMode.System,
    val style: AppThemeStyle = AppThemeStyle.Classic,
    val accent: Long = 0xFF3B82F6L,
    val backgroundStart: Long = 0xFF1D4ED8L,
    val backgroundEnd: Long = 0xFF7C2A64L,
    val gradient: Boolean = false,
    val glass: Boolean = false,
    val highContrast: Boolean = false,
    val reduceTransparency: Boolean = false,
    /** Neo-Brutalism tone name (e.g. "Yellow", "Pink"). */
    val neoTone: String = "Yellow",
    /** Metro accent name (e.g. "Cyan", "Crimson"). */
    val metroAccent: String = "Cyan",
    /** Cyber neon accent name (e.g. "Cyan", "Matrix", "Magenta"). */
    val cyberAccent: String = "Cyan",
    /** Colour overrides and image tuning. The image file itself is never part of a code. */
    val extras: CustomThemeExtras = CustomThemeExtras(),
    // Appearance-adjacent settings added after the first codes shipped
    // (hunt4-I). Nullable on purpose: a code that does not carry them
    // (older code, gallery preset) must leave the receiver's own
    // settings untouched instead of silently resetting them.
    val posterAccent: Boolean? = null,
    val animatedPoster: Boolean? = null,
    val dataSaver: Boolean? = null,
    val uiScalePercent: Int? = null,
    val reduceMotion: Boolean? = null
)

/**
 * `seriee-theme:1;mode=Dark;style=Liquid;accent=FFF0559B;bg1=FF1D4ED8;...`
 *
 * Unknown fields are ignored and missing ones fall back to defaults, so older
 * codes keep working when new fields are added. Known fields, however, are
 * validated strictly: a malformed boolean, colour, number or enum/accent
 * name rejects the whole code (decode returns null) instead of silently
 * applying factory defaults the sender never chose.
 */
object ThemePresetCodec {

    private const val PREFIX = "seriee-theme:1"

    /**
     * Hard input cap for [decode]: real codes are well under 1,000 chars,
     * and the paste path runs on the main thread — an unbounded payload
     * would stall it before validation could reject it.
     */
    const val MAX_CODE_LENGTH = 4096

    fun encode(preset: ThemePreset): String {
        val fields = linkedMapOf(
            "mode" to preset.mode.name,
            "style" to preset.style.name,
            "accent" to hex(preset.accent),
            "bg1" to hex(preset.backgroundStart),
            "bg2" to hex(preset.backgroundEnd),
            "gradient" to if (preset.gradient) "1" else "0",
            "glass" to if (preset.glass) "1" else "0",
            "contrast" to if (preset.highContrast) "1" else "0",
            "flat" to if (preset.reduceTransparency) "1" else "0",
            // Validate names on encode too: an invalid stored name
            // containing ;/= must not produce an undecodable code
            // or inject fields (hunt10 L5).
            "neo" to (canonicalName(preset.neoTone, NEO_TONES) ?: "Yellow"),
            "metro" to (canonicalName(preset.metroAccent, METRO_ACCENTS) ?: "Cyan"),
            "cyber" to (canonicalName(preset.cyberAccent, CYBER_ACCENTS) ?: "Cyan")
        )
        preset.posterAccent?.let { fields["pa"] = if (it) "1" else "0" }
        preset.animatedPoster?.let { fields["ap"] = if (it) "1" else "0" }
        preset.dataSaver?.let { fields["ds"] = if (it) "1" else "0" }
        preset.uiScalePercent?.let { fields["scale"] = it.coerceIn(85, 125).toString() }
        preset.reduceMotion?.let { fields["rm"] = if (it) "1" else "0" }
        val x = preset.extras
        listOf(
            "t_text" to x.text, "t_muted" to x.muted, "t_card" to x.card,
            "t_surface" to x.surface, "t_border" to x.border, "t_success" to x.success,
            "t_warning" to x.warning, "t_danger" to x.danger, "t_info" to x.info,
            "t_reminder" to x.reminder, "t_star" to x.star
        ).forEach { (k, v) -> if (v != null) fields[k] = hex(v) }
        fun finite(v: Float, fallback: Float) =
            if (v.isFinite()) v else fallback
        fields["i_dim"] = "%.2f".format(
            java.util.Locale.US, finite(x.imageDim, 0.35f).coerceIn(0f, 0.85f)
        )
        fields["i_blur"] = "%.1f".format(
            java.util.Locale.US, finite(x.imageBlur, 0f).coerceIn(0f, 25f)
        )
        fields["i_op"] = "%.2f".format(
            java.util.Locale.US, finite(x.surfaceOpacity, 0.72f).coerceIn(0.25f, 1f)
        )
        return "$PREFIX;" + fields.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    /**
     * Returns null when the text is not a valid Seriee theme code.
     * Fields the code does not carry fall back to [base] (the
     * receiver's current theme), never factory defaults (hunt9 L10):
     * a sparse code must not reset the core theme it never mentioned.
     */
    fun decode(raw: String?, base: ThemePreset = ThemePreset()): ThemePreset? {
        val text = raw?.trim().orEmpty()
        if (text.length > MAX_CODE_LENGTH) return null
        if (!text.startsWith("seriee-theme:")) return null
        val head = text.substringBefore(';')
        if (head != PREFIX) return null
        val fields = LinkedHashMap<String, String>()
        for (entry in text.split(';').drop(1)) {
            if (entry.isBlank()) continue
            val key = entry.substringBefore('=', "").trim()
            val value = entry.substringAfter('=', "").trim()
            // A segment that is not key=value, an empty key/value, or a
            // repeated key means this is not a code encode() produced.
            if (key.isEmpty() || value.isEmpty() || '=' !in entry) return null
            if (fields.put(key, value) != null) return null
        }
        // `seriee-theme:1;garbage` / only-unknown-fields must not "apply".
        if (fields.keys.none { it in KNOWN_FIELDS }) return null

        val defaults = base
        // Every known field present must parse; one bad value rejects all.
        val mode = fields["mode"]?.let { v ->
            AppThemeMode.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }
                ?: return null
        } ?: defaults.mode
        val style = fields["style"]?.let { v ->
            AppThemeStyle.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }
                ?: return null
        } ?: defaults.style
        // Alpha guard (#326): accent/background are fills and text bases;
        // a shared code carrying alpha 00 would make the UI invisible, so
        // they are clamped fully opaque at parse time.
        val accent = fields["accent"]?.let { parseColor(it, 0xFF) ?: return null }
            ?: defaults.accent
        val backgroundStart = fields["bg1"]?.let { parseColor(it, 0xFF) ?: return null }
            ?: defaults.backgroundStart
        val backgroundEnd = fields["bg2"]?.let { parseColor(it, 0xFF) ?: return null }
            ?: defaults.backgroundEnd
        val gradient = fields["gradient"]?.let { parseBool(it) ?: return null }
            ?: defaults.gradient
        var glass = fields["glass"]?.let { parseBool(it) ?: return null }
            ?: defaults.glass
        val highContrast = fields["contrast"]?.let { parseBool(it) ?: return null }
            ?: defaults.highContrast
        // Glass and high contrast are mutually exclusive surface
        // treatments (the UI setters enforce it); a crafted code carrying
        // both is normalized the way the palette already renders it —
        // high contrast wins — so glass cannot resurface later.
        if (highContrast) glass = false
        val reduceTransparency = fields["flat"]?.let { parseBool(it) ?: return null }
            ?: defaults.reduceTransparency
        val neoTone = fields["neo"]?.let { canonicalName(it, NEO_TONES) ?: return null }
            ?: defaults.neoTone
        val metroAccent = fields["metro"]?.let { canonicalName(it, METRO_ACCENTS) ?: return null }
            ?: defaults.metroAccent
        val cyberAccent = fields["cyber"]?.let { canonicalName(it, CYBER_ACCENTS) ?: return null }
            ?: defaults.cyberAccent
        val posterAccent = fields["pa"]?.let { parseBool(it) ?: return null }
        val animatedPoster = fields["ap"]?.let { parseBool(it) ?: return null }
        val dataSaver = fields["ds"]?.let { parseBool(it) ?: return null }
        val reduceMotion = fields["rm"]?.let { parseBool(it) ?: return null }
        val uiScalePercent = fields["scale"]?.let { v ->
            v.toIntOrNull()?.takeIf { it in 85..125 } ?: return null
        }

        // Optional colour overrides: absent stays null (derive), but a
        // present-but-invalid value rejects the whole code.
        val extraColors = HashMap<String, Long>()
        for (key in EXTRA_COLOR_FIELDS) {
            val v = fields[key] ?: continue
            extraColors[key] = parseColor(v, minAlphaForExtra(key.removePrefix("t_")))
                ?: return null
        }
        val imageDim = fields["i_dim"]?.let { parseFloat(it) ?: return null }
            ?.coerceIn(0f, 0.85f) ?: defaults.extras.imageDim
        val imageBlur = fields["i_blur"]?.let { parseFloat(it) ?: return null }
            ?.coerceIn(0f, 25f) ?: defaults.extras.imageBlur
        val surfaceOpacity = fields["i_op"]?.let { parseFloat(it) ?: return null }
            ?.coerceIn(0.25f, 1f) ?: defaults.extras.surfaceOpacity

        return ThemePreset(
            mode = mode,
            style = style,
            accent = accent,
            backgroundStart = backgroundStart,
            backgroundEnd = backgroundEnd,
            gradient = gradient,
            glass = glass,
            highContrast = highContrast,
            reduceTransparency = reduceTransparency,
            neoTone = neoTone,
            metroAccent = metroAccent,
            cyberAccent = cyberAccent,
            extras = base.extras.copy(
                text = extraColors["t_text"] ?: base.extras.text,
                muted = extraColors["t_muted"] ?: base.extras.muted,
                card = extraColors["t_card"] ?: base.extras.card,
                surface = extraColors["t_surface"] ?: base.extras.surface,
                border = extraColors["t_border"] ?: base.extras.border,
                success = extraColors["t_success"] ?: base.extras.success,
                warning = extraColors["t_warning"] ?: base.extras.warning,
                danger = extraColors["t_danger"] ?: base.extras.danger,
                info = extraColors["t_info"] ?: base.extras.info,
                reminder = extraColors["t_reminder"] ?: base.extras.reminder,
                star = extraColors["t_star"] ?: base.extras.star,
                imageDim = imageDim,
                imageBlur = imageBlur,
                surfaceOpacity = surfaceOpacity
            ),
            posterAccent = posterAccent,
            animatedPoster = animatedPoster,
            dataSaver = dataSaver,
            uiScalePercent = uiScalePercent,
            reduceMotion = reduceMotion
        )
    }

    private fun parseBool(value: String): Boolean? = when (value) {
        "1" -> true
        "0" -> false
        else -> null
    }

    private fun parseFloat(value: String): Float? =
        value.toFloatOrNull()?.takeIf { it.isFinite() }

    /** Case-insensitive accent/tone name, returned in canonical casing. */
    private fun canonicalName(value: String, known: Set<String>): String? =
        known.firstOrNull { it.equals(value, ignoreCase = true) }

    private fun hex(value: Long): String =
        value.toInt().toUInt().toString(16).uppercase().padStart(8, '0')

    /**
     * Strict ARGB colour: exactly 8 hex digits, or 6 (alpha FF implied),
     * with an optional leading '#'. Short, signed or overlong values are
     * rejected instead of being masked into a colour nobody chose.
     * [minAlpha] floors the alpha byte (see [clampThemeAlpha]).
     */
    private fun parseColor(value: String, minAlpha: Int = 0): Long? {
        val hex = value.removePrefix("#")
        if (hex.length != 6 && hex.length != 8) return null
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val rgb = hex.toLong(16)
        val argb = if (hex.length == 6) 0xFF000000L or rgb else rgb
        return clampThemeAlpha(argb, minAlpha)
    }

    private val EXTRA_COLOR_FIELDS = listOf(
        "t_text", "t_muted", "t_card", "t_surface", "t_border", "t_success",
        "t_warning", "t_danger", "t_info", "t_reminder", "t_star"
    )

    private val KNOWN_FIELDS = setOf(
        "mode", "style", "accent", "bg1", "bg2", "gradient", "glass",
        "contrast", "flat", "neo", "metro", "cyber", "i_dim", "i_blur", "i_op",
        "pa", "ap", "ds", "scale", "rm"
    ) + EXTRA_COLOR_FIELDS

    // Accent/tone names mirror the ui enums (NeoTone, MetroAccent,
    // CyberAccent); the data layer cannot import them, so a unit test
    // pins these sets against the enums to catch drift.
    internal val NEO_TONES = setOf(
        "Yellow", "Orange", "Pink", "Purple", "Blue", "Mint"
    )
    internal val METRO_ACCENTS = setOf(
        "Lime", "Green", "Emerald", "Teal", "Cyan", "Cobalt", "Indigo",
        "Violet", "Pink", "Magenta", "Crimson", "Red", "Orange", "Amber",
        "Yellow", "Brown", "Olive", "Steel", "Mauve", "Taupe"
    )
    internal val CYBER_ACCENTS = setOf(
        "Cyan", "Matrix", "Magenta", "Violet", "Amber", "Crimson", "Lime",
        "Azure"
    )
}

/**
 * Alpha floor for a custom-theme token, by extras key. Text tokens must be
 * opaque (near-zero alpha text is simply invisible); card/surface and the
 * signal colours keep a 50% floor so deliberate translucency (glass/photo
 * surfaces) survives while a crafted code/backup cannot erase them.
 * Borders are exempt: a faint hairline is a legitimate choice.
 */
internal fun minAlphaForExtra(key: String): Int = when (key) {
    "text", "muted" -> 0xFF
    "card", "surface", "success", "warning", "danger", "info", "reminder", "star" -> 0x80
    else -> 0
}

/** Raises the alpha byte of an ARGB [value] to at least [minAlpha] (0..255). */
internal fun clampThemeAlpha(value: Long, minAlpha: Int): Long {
    val floor = minAlpha.coerceIn(0, 0xFF).toLong()
    val alpha = (value ushr 24) and 0xFFL
    return if (alpha >= floor) value else (value and 0x00FFFFFFL) or (floor shl 24)
}

/**
 * Single-entry cache for the backdrop decodability check behind
 * [CustomThemeExtras.hasImage]. Keyed by path, length and mtime so a
 * replaced file is revalidated while steady-state reads stay a stat.
 */
private object BackdropFileValidity {
    // Bounded multi-entry cache (hunt10 L5): alternating paths no
    // longer re-decode bounds on every palette resolve. Key includes
    // a header hash so a same-length/same-mtime replacement is
    // revalidated.
    private val cache = LinkedHashMap<String, Boolean>()

    @Synchronized
    fun isDecodable(path: String): Boolean {
        val file = java.io.File(path)
        if (!file.isFile) return false
        val headerHash = runCatching {
            file.inputStream().use { stream ->
                val buf = ByteArray(64)
                var read = 0
                while (read < buf.size) {
                    val n = stream.read(buf, read, buf.size - read)
                    if (n < 0) break
                    read += n
                }
                buf.copyOf(read).contentHashCode()
            }
        }.getOrDefault(0)
        val candidate =
            "$path|${file.length()}|${file.lastModified()}|$headerHash"
        cache[candidate]?.let { return it }
        // Magic bytes first: a corrupt/truncated file is rejected even
        // where a decoder is lenient, and the check stays pure Kotlin.
        val magicOk = hasImageMagic(file)
        val valid = if (!magicOk) {
            false
        } else {
            // Bounds decode confirms the header is not lying. It returns
            // non-positive dimensions for undecodable files on device;
            // only a thrown stub (plain JVM unit tests) falls back to
            // trusting the magic bytes.
            runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                bounds.outWidth > 0 && bounds.outHeight > 0
            }.getOrDefault(true)
        }
        cache[candidate] = valid
        while (cache.size > 8) cache.remove(cache.keys.first())
        return valid
    }
}

internal fun isDecodableBackdropFile(path: String): Boolean =
    BackdropFileValidity.isDecodable(path)

/** True when [file] starts with a known image signature (JPEG/PNG/WebP/GIF/BMP/HEIF-AVIF). */
internal fun hasImageMagic(file: java.io.File): Boolean {
    val header = ByteArray(12)
    // A single read() may return short; loop until full or EOF.
    val read = runCatching {
        file.inputStream().use { stream ->
            var total = 0
            while (total < header.size) {
                val n = stream.read(header, total, header.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
    }.getOrDefault(-1)
    if (read < 3) return false
    fun byteAt(index: Int): Int = header[index].toInt() and 0xFF
    fun ascii(start: Int, text: String): Boolean =
        read >= start + text.length &&
            text.indices.all { header[start + it] == text[it].code.toByte() }
    return when {
        // JPEG
        byteAt(0) == 0xFF && byteAt(1) == 0xD8 && byteAt(2) == 0xFF -> true
        // PNG
        read >= 8 && byteAt(0) == 0x89 && ascii(1, "PNG") -> true
        // WebP: RIFF....WEBP
        ascii(0, "RIFF") && ascii(8, "WEBP") -> true
        // GIF / BMP
        ascii(0, "GIF8") || ascii(0, "BM") -> true
        // HEIF / AVIF family: ....ftyp
        ascii(4, "ftyp") -> true
        else -> false
    }
}
