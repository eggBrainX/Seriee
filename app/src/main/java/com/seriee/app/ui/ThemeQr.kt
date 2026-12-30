package com.seriee.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.UseCase
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.GalleryTheme
import com.seriee.app.data.ThemeGallery
import com.seriee.app.data.ThemePreset
import com.seriee.app.data.ThemePresetCodec
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Theme gallery + QR share/import (issue #421).
 *
 * QR payloads are exactly the existing `seriee-theme:1;...` text code —
 * no new format, no network, and the strict [ThemePresetCodec] remains
 * the only gate: a QR carrying anything else is rejected before the
 * preview, let alone the apply. Encoding/decoding is ZXing core;
 * the live scanner is CameraX, and the CAMERA permission is requested
 * only when the user taps Scan (paste / pick-image need no permission).
 */

// ------------------------------------------------------------------ codec

/** Encodes [code] as a QR bitmap, or null when it cannot be encoded. */
internal fun themeQrBitmap(code: String, sizePx: Int = 1024): Bitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 2,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(matrix.width * matrix.height)
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            pixels[y * matrix.width + x] =
                if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}.getOrNull()

/**
 * Extracts a valid Seriee theme code from arbitrary scanned/pasted text.
 * The whole payload must decode, or contain one whitespace-delimited
 * token that does (share text wraps the code in prose). Anything else —
 * URLs, Wi-Fi payloads, other apps' QR codes — returns null.
 */
internal fun extractThemeCode(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    // Cap before splitting/decoding: paste runs on the main thread, and
    // share-prose wrapping never needs more than a few KB around the code.
    if (text.length > ThemePresetCodec.MAX_CODE_LENGTH) return null
    if (ThemePresetCodec.decode(text) != null) return text
    return text.split(Regex("\\s+"))
        .firstOrNull { ThemePresetCodec.decode(it) != null }
}

private val decodeHints = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true,
    DecodeHintType.CHARACTER_SET to "UTF-8"
)

/** Decodes one luminance source; tries the inverted image too. */
internal fun decodeQr(source: LuminanceSource): String? {
    val reader = MultiFormatReader()
    for (candidate in listOf(source, source.invert())) {
        val text = runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(candidate)), decodeHints).text
        }.getOrNull()
        if (text != null) return text
        reader.reset()
    }
    return null
}

/** Decodes a QR from an in-memory bitmap (picked image / tests). */
internal fun decodeThemeQrBitmap(bitmap: Bitmap): String? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
    return extractThemeCode(decodeQr(source))
}

/** Decodes a QR from a picked image URI; bounds-capped, off the main thread by caller. */
internal fun decodeThemeQrUri(context: Context, uri: Uri): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    try {
        decodeThemeQrBitmap(bitmap)
    } finally {
        bitmap.recycle()
    }
}.getOrNull()

/** Palette a preset would produce, for previews (no global state touched). */
@Composable
internal fun presetPreviewPalette(preset: ThemePreset): SeriePalette =
    resolvePalette(
        mode = preset.mode,
        style = preset.style,
        systemDark = isSystemInDarkTheme(),
        custom = CustomThemeColors(
            accent = Color(preset.accent.toInt()),
            backgroundStart = Color(preset.backgroundStart.toInt()),
            backgroundEnd = Color(preset.backgroundEnd.toInt()),
            gradient = preset.gradient,
            glass = preset.glass,
            highContrast = preset.highContrast,
            extras = preset.extras
        ),
        reduceTransparency = preset.reduceTransparency
    )

// ---------------------------------------------------------------- gallery

/**
 * Built-in curated gallery: live preview per entry, Apply goes through
 * the same preview-and-confirm import path as a scanned code, Copy
 * puts the entry's code on the clipboard.
 */
@Composable
internal fun ThemeGalleryDialog(
    onApplyCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    var copiedId by remember { mutableStateOf<String?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize()) {
            SerieeBackground(p)
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.theme_gallery_title),
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.text
                    )
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = p.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        stringResource(R.string.theme_gallery_hint),
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    ThemeGallery.themes.forEach { entry ->
                        GalleryCard(
                            entry = entry,
                            copied = copiedId == entry.id,
                            onApply = { onApplyCode(entry.code) },
                            onCopy = {
                                clipboard.setText(AnnotatedString(entry.code))
                                copiedId = entry.id
                            }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun GalleryCard(
    entry: GalleryTheme,
    copied: Boolean,
    onApply: () -> Unit,
    onCopy: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .themedSurface(shape, p.card)
            .border(if (p.isNeoBrutalist) 2.dp else 1.dp, p.border, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            galleryThemeName(entry.id),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = p.text
        )
        ThemePreview(presetPreviewPalette(entry.preset))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GalleryAction(
                label = stringResource(R.string.theme_gallery_apply),
                primary = true,
                onClick = onApply
            )
            GalleryAction(
                label = stringResource(
                    if (copied) R.string.theme_code_copied else R.string.theme_gallery_copy
                ),
                primary = false,
                onClick = onCopy
            )
        }
    }
}

@Composable
private fun GalleryAction(label: String, primary: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(if (p.isNeoBrutalist) 6.dp else 10.dp)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .themedSurface(shape, if (primary) p.primary else p.chip)
            .then(if (p.isNeoBrutalist) Modifier.border(2.dp, p.border, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) p.onPrimary else p.text
        )
    }
}

/** Localized gallery entry name; ids are pinned by ThemeGalleryTest. */
@Composable
internal fun galleryThemeName(id: String): String = stringResource(
    when (id) {
        "midnight_sakura" -> R.string.theme_gallery_midnight_sakura
        "ocean_depth" -> R.string.theme_gallery_ocean_depth
        "forest_mist" -> R.string.theme_gallery_forest_mist
        "sunset_ember" -> R.string.theme_gallery_sunset_ember
        "lavender_haze" -> R.string.theme_gallery_lavender_haze
        "mono_ink" -> R.string.theme_gallery_mono_ink
        "citrus_pop" -> R.string.theme_gallery_citrus_pop
        "rose_quartz" -> R.string.theme_gallery_rose_quartz
        "deep_space" -> R.string.theme_gallery_deep_space
        "matcha_cream" -> R.string.theme_gallery_matcha_cream
        else -> R.string.theme_gallery_title
    }
)

// ------------------------------------------------------------- share QR

/**
 * Shows the current theme as a QR code; Share sends the QR image with
 * the code text attached, Copy copies just the text. The image is a
 * plain black-on-white QR (maximum scan reliability in any theme).
 */
@Composable
internal fun ThemeShareQrDialog(code: String, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val bitmap = remember(code) { themeQrBitmap(code) }
    var copied by remember { mutableStateOf(false) }
    val shareTitle = stringResource(R.string.theme_qr_share_title)
    val shareText = stringResource(R.string.theme_qr_share_text, code)
    AlertDialog(
        shape = themedMenuShape(p),
        containerColor = p.popupContainerColor(),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.theme_qr_share_title)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.theme_qr_image_desc),
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp)
                    )
                }
                Text(
                    stringResource(R.string.theme_qr_share_hint),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = bitmap != null,
                onClick = {
                    val bmp = bitmap ?: return@TextButton
                    scope.launch {
                        val uri = withContext(Dispatchers.IO) {
                            runCatching {
                                val file = ShareFiles.uniqueFile(
                                    File(context.cacheDir, "shared"),
                                    "seriee-theme-qr",
                                    "png"
                                )
                                file.outputStream().use {
                                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                                }
                                FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                            }.getOrNull()
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            if (uri != null) {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                clipData = android.content.ClipData.newUri(
                                    context.contentResolver, shareTitle, uri
                                )
                            } else {
                                type = "text/plain"
                            }
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        runCatching {
                            context.startActivity(com.seriee.app.shareChooser(intent, shareTitle))
                        }
                    }
                }
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.theme_qr_share_action))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                }) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (copied) R.string.theme_code_copied
                            else R.string.theme_gallery_copy
                        )
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    )
}

// ---------------------------------------------------------- import preview

/**
 * Preview-and-confirm gate shared by every import path (gallery,
 * scan, image, paste): nothing is applied until the user confirms
 * against this preview of the decoded preset.
 */
@Composable
internal fun ThemeImportPreviewDialog(
    preset: ThemePreset,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    AlertDialog(
        shape = themedMenuShape(p),
        containerColor = p.popupContainerColor(),
        tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.theme_import_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemePreview(presetPreviewPalette(preset))
                Text(
                    stringResource(
                        R.string.theme_import_preview_summary,
                        preset.style.name,
                        preset.mode.name
                    ),
                    fontSize = 12.sp,
                    color = p.muted
                )
                Text(
                    stringResource(
                        if (preset.style != com.seriee.app.data.AppThemeStyle.Custom) {
                            R.string.studio_paste_confirm_body_style
                        } else {
                            R.string.theme_import_preview_body
                        },
                        preset.style.name
                    ),
                    fontSize = 12.sp,
                    color = p.muted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.theme_gallery_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

// ---------------------------------------------------------------- scanner

/**
 * Live QR scanner. The CAMERA permission is requested here, only when
 * the user has tapped Scan; denial leaves the paste / pick-image
 * fallbacks in Theme Studio fully usable. A decoded payload that is
 * not a Seriee theme code keeps scanning (with a hint) instead of
 * closing or applying anything.
 */
@Composable
internal fun ThemeQrScanDialog(
    onCode: (String) -> Unit,
    onDismiss: () -> Unit,
    titleRes: Int = R.string.theme_qr_scan_title,
    hintRes: Int = R.string.theme_qr_scan_hint,
    invalidRes: Int = R.string.theme_qr_not_seriee,
    extract: (String) -> String? = ::extractThemeCode
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var denied by remember { mutableStateOf(false) }
    var invalidSeen by remember { mutableStateOf(false) }
    var invalidSeenCount by remember { mutableStateOf(0) }
    // Camera bind state (issue #536): Preparing until CameraX binds,
    // Failed (with retry) if the provider/bind errors — previously a
    // black screen with a "point the camera" hint covered all three.
    var cameraState by remember { mutableStateOf(QrCameraState.Preparing) }
    var cameraAttempt by remember { mutableStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        granted = ok
        denied = !ok
    }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    // Preparing must not spin forever (hunt7 B): if the provider/bind
    // never completes, fall into Failed so the retry button appears.
    // A late bind callback for this attempt can still move it to
    // Scanning; retry starts a fresh attempt with a fresh timeout.
    LaunchedEffect(granted, cameraAttempt) {
        if (!granted) return@LaunchedEffect
        delay(QR_CAMERA_PREPARE_TIMEOUT_MS)
        if (cameraState == QrCameraState.Preparing) {
            cameraState = QrCameraState.Failed
        }
    }
    // The foreign-QR hint expires instead of sticking for the whole
    // session after the code leaves the frame (hunt7 B).
    // Keyed on the count, not the boolean (hunt8 C15): a second
    // foreign code while the hint shows restarts the expiry.
    LaunchedEffect(invalidSeenCount) {
        if (invalidSeenCount == 0) return@LaunchedEffect
        delay(QR_INVALID_HINT_MS)
        invalidSeen = false
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (granted) {
                key(cameraAttempt) {
                    QrCameraPreview(
                        onState = { cameraState = it },
                        onPayload = { payload ->
                        val code = extract(payload)
                        if (code != null) {
                            onCode(code)
                            true
                        } else {
                            // Foreign QR: show the hint and KEEP
                            // scanning (#462) — returning false leaves
                            // the scanner armed for the next code.
                            invalidSeen = true
                            invalidSeenCount++
                            false
                        }
                        }
                    )
                }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(titleRes),
                        modifier = Modifier.weight(1f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                // Viewfinder frame, with the preparing state inside it
                // so a not-yet-bound camera never looks like a dead one.
                Box(
                    Modifier
                        .size(260.dp)
                        .align(Alignment.CenterHorizontally)
                        .border(2.dp, Color.White.copy(alpha = 0.85f), themedLoadingShape(p, 20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (granted && cameraState == QrCameraState.Preparing) {
                        val preparingLabel =
                            stringResource(R.string.loading_camera_preparing)
                        Column(
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                contentDescription = preparingLabel
                                liveRegion = LiveRegionMode.Polite
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SerieeCircularProgress(
                                modifier = Modifier.size(32.dp).clearAndSetSemantics {},
                                color = Color.White,
                                strokeWidth = 3.dp
                            )
                            Text(
                                preparingLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(
                        when {
                            denied -> R.string.theme_qr_camera_denied
                            granted && cameraState == QrCameraState.Failed ->
                                R.string.loading_camera_failed
                            granted && cameraState == QrCameraState.Preparing ->
                                R.string.loading_camera_preparing
                            invalidSeen -> invalidRes
                            granted -> hintRes
                            else -> R.string.theme_qr_camera_ask
                        }
                    ),
                    fontSize = 13.sp,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                if (denied || (granted && cameraState == QrCameraState.Failed)) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = 48.dp)
                            .themedSurface(RoundedCornerShape(10.dp), p.primary)
                            .clickable(role = Role.Button) {
                                if (denied) {
                                    val activity = context as? android.app.Activity
                                    val canAsk = activity?.shouldShowRequestPermissionRationale(
                                        Manifest.permission.CAMERA
                                    ) == true
                                    if (canAsk) {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    } else {
                                        // Permanent denial: Settings deep link (L6).
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.provider.Settings
                                                        .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    android.net.Uri.parse(
                                                        "package:${context.packageName}"
                                                    ),
                                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                } else {
                                    cameraState = QrCameraState.Preparing
                                    cameraAttempt++
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(
                                if (denied) {
                                    R.string.theme_qr_camera_retry
                                } else {
                                    R.string.loading_camera_retry
                                }
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.onPrimary
                        )
                    }
                }
            }
        }
    }
}

private enum class QrCameraState { Preparing, Scanning, Failed }

/** Preparing-camera timeout before the scanner offers retry. */
internal const val QR_CAMERA_PREPARE_TIMEOUT_MS = 10_000L

/** How long the "not a Seriee code" hint stays after a foreign QR. */
internal const val QR_INVALID_HINT_MS = 4_000L

@Composable
private fun QrCameraPreview(
    onState: (QrCameraState) -> Unit,
    onPayload: (String) -> Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    // Only an ACCEPTED payload stops the scanner (#462): a foreign QR
    // used to set delivered=true before the theme-code check, killing
    // the scanner for the rest of the dialog despite the hint.
    var delivered by remember { mutableStateOf(false) }
    var lastRejected by remember { mutableStateOf<String?>(null) }
    var lastRejectedAtMs by remember { mutableStateOf(0L) }
    // CameraX handles for disposal: bound use cases must be unbound
    // when the dialog leaves composition, and a provider future that
    // resolves after disposal must not bind a camera with no UI.
    val camera = remember { QrCameraHandles() }
    DisposableEffect(Unit) {
        onDispose {
            camera.disposed = true
            camera.analysis?.clearAnalyzer()
            val provider = camera.provider
            val useCases = camera.useCases
            if (provider != null && useCases.isNotEmpty()) {
                runCatching { provider.unbind(*useCases.toTypedArray()) }
            }
            executor.shutdown()
        }
    }
    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val provider = runCatching { future.get() }.getOrNull()
                if (provider == null) {
                    if (!camera.disposed) onState(QrCameraState.Failed)
                    return@addListener
                }
                if (camera.disposed) return@addListener
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(
                        androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                androidx.camera.core.resolutionselector.ResolutionStrategy(
                                    android.util.Size(1280, 720),
                                    androidx.camera.core.resolutionselector.ResolutionStrategy
                                        .FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                )
                            ).build()
                    )
                    .build()
                camera.provider = provider
                camera.analysis = analysis
                camera.useCases = listOf(preview, analysis)
                var lastDecodeAtMs = 0L
                analysis.setAnalyzer(executor) { proxy ->
                    try {
                        val nowMs = System.currentTimeMillis()
                        if (!delivered && nowMs - lastDecodeAtMs >= 100L) {
                            lastDecodeAtMs = nowMs
                            val payload = decodeImageProxy(proxy)
                            if (payload != null &&
                                (payload != lastRejected ||
                                    System.currentTimeMillis() - lastRejectedAtMs >
                                        QR_INVALID_HINT_MS)
                            ) {
                                // Analyzer thread -> main for the callback.
                                ContextCompat.getMainExecutor(ctx).execute {
                                    if (!delivered && !camera.disposed) {
                                        if (onPayload(payload)) {
                                            delivered = true
                                        } else {
                                            lastRejected = payload
                                            lastRejectedAtMs =
                                                System.currentTimeMillis()
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        proxy.close()
                    }
                }
                val bound = runCatching {
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }.isSuccess
                if (!camera.disposed) {
                    onState(
                        if (bound) QrCameraState.Scanning else QrCameraState.Failed
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

/** Mutable CameraX handles shared between bind callback and disposal. */
private class QrCameraHandles {
    @Volatile var disposed: Boolean = false
    var provider: ProcessCameraProvider? = null
    var analysis: ImageAnalysis? = null
    var useCases: List<UseCase> = emptyList()
}

/** Decodes one camera frame (Y plane), trying the frame rotation too. */
private fun decodeImageProxy(proxy: ImageProxy): String? {
    val plane = proxy.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val width = proxy.width
    val height = proxy.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val data = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        buffer.get(data, 0, minOf(data.size, buffer.remaining()))
    } else {
        val row = ByteArray(rowStride)
        for (y in 0 until height) {
            val pos = y * rowStride
            if (pos >= buffer.limit()) break
            buffer.position(pos)
            val len = minOf(rowStride, buffer.remaining())
            buffer.get(row, 0, len)
            for (x in 0 until width) {
                val idx = x * pixelStride
                if (idx < len) data[y * width + x] = row[idx]
            }
        }
    }
    var source: LuminanceSource = PlanarYUVLuminanceSource(
        data, width, height, 0, 0, width, height, false
    )
    decodeQr(source)?.let { return it }
    // Camera frames are usually rotated 90/270 degrees vs the preview;
    // ZXing is rotation-tolerant for QR, but a rotated retry is cheap
    // insurance for dense codes.
    val rotation = proxy.imageInfo.rotationDegrees
    if (rotation == 90 || rotation == 270) {
        runCatching {
            source = source.rotateCounterClockwise()
            decodeQr(source)
        }.getOrNull()?.let { return it }
    }
    return null
}
