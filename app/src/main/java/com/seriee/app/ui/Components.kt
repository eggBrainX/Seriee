package com.seriee.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.seriee.app.data.UnmeteredNetwork
import com.seriee.app.R

@Composable
fun Poster(
    url: String,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    /**
     * Data saver (#18): when true (Discover), a metered network defers
     * the poster network fetch — Coil serves memory/disk cache only.
     */
    deferOnMetered: Boolean = false,
) {
    val p = LocalPalette.current
    val dataSaver = LocalDataSaver.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val effectiveShape = if (p.isNeoBrutalist) RoundedCornerShape(8.dp) else shape
    val borderMod = when {
        p.isNeoBrutalist -> Modifier.border(2.dp, p.border, effectiveShape)
        // Cyber: a thin neon frame, so posters read as framed screens.
        p.isCyber -> Modifier.border(1.dp, p.accent.copy(alpha = if (p.isLight) 0.8f else 0.45f), effectiveShape)
        else -> Modifier
    }
    // Only two poster forms are ever rendered (#334): remote http(s)
    // URLs (host-checked by the Coil interceptor) and app-local
    // `posters/...` files that resolve inside the poster store.
    // Anything else — content://, file://, absolute paths,
    // `posters/../../...` traversal from a crafted backup/import —
    // renders the placeholder instead of reaching Coil's mappers.
    // Observable connectivity: re-evaluates when the network changes
    // instead of sampling isUnmeteredNetwork() once at composition.
    // Hunt4 H: only posters that actually defer subscribe to network
    // state; every other poster collects a constant flow, so a
    // connectivity change no longer recomposes the whole grid.
    val unmeteredFlow = remember(deferOnMetered) {
        if (deferOnMetered) UnmeteredNetwork.unmetered
        else kotlinx.coroutines.flow.flowOf(true)
    }
    // Seed with the StateFlow's current value so a deferred poster
    // never starts a metered fetch before the first emission lands.
    val initialUnmetered = remember(deferOnMetered) {
        if (deferOnMetered) UnmeteredNetwork.unmetered.value else true
    }
    val unmetered by unmeteredFlow.collectAsState(initial = initialUnmetered)
    val deferred = deferOnMetered && com.seriee.app.data.DataSaverPolicy
        .discoverImagesDeferred(dataSaver, unmetered)
    val model: Any? = remember(url, dataSaver, deferred) {
        when {
            // Data saver requests the smaller CDN variant; local files
            // are already on disk and cost no data. While deferred the
            // ORIGINAL url stays the model: Coil's cache key is the URL,
            // so the rewritten variant would miss posters cached at
            // full size. The disabled network policy still prevents
            // any fetch; only the decode-size cap applies.
            com.seriee.app.data.PosterStore.isRemoteUrl(url) ->
                if (deferred) url
                else com.seriee.app.data.DataSaverPolicy.posterUrl(url, dataSaver)
            com.seriee.app.data.PosterStore.isLocalPath(url) ->
                com.seriee.app.data.PosterStore.fileFor(context, url)
            else -> null
        }
    }
    if (model != null) {
        val request = remember(model, dataSaver, deferred) {
            coil.request.ImageRequest.Builder(context)
                .data(model)
                .apply {
                    if (dataSaver) {
                        size(
                            com.seriee.app.data.DataSaverPolicy.POSTER_MAX_WIDTH_PX,
                            com.seriee.app.data.DataSaverPolicy.POSTER_MAX_HEIGHT_PX
                        )
                    }
                    if (deferred) {
                        // Cache-only: existing memory/disk entries still
                        // show; a miss renders the placeholder instead of
                        // spending mobile data. Caches are never cleared.
                        networkCachePolicy(coil.request.CachePolicy.DISABLED)
                    }
                }
                // No crossfade: in the Library grid every poster a fling
                // composes would otherwise run a 120 ms alpha animation
                // (extra layer per entering card). Posters appear as soon
                // as they decode; the chip background is the placeholder.
                .crossfade(false)
                .allowHardware(true)
                .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                .build()
        }
        // Hunt4 H: a 404 / decode failure shows the same placeholder
        // icon as a missing poster instead of an empty box.
        var loadFailed by remember(url, deferred) { mutableStateOf(false) }
        var loadSucceeded by remember(url, deferred) { mutableStateOf(false) }
        // Data-saver deferral (cache miss on a metered network) is its
        // own state, distinct from "no poster" and from a load error:
        // a cloud-off glyph plus, where the poster is wide enough, a
        // short label — never the plain empty box.
        val posterDeferred = deferred && loadFailed && !loadSucceeded
        val deferredText = stringResource(R.string.poster_deferred_data_saver)
        BoxWithConstraints(
            modifier = modifier
                .clip(
                    // Deferred label follows the theme shape too:
                    // Metro square, Cyber chamfer; other themes keep
                    // the poster's own shape.
                    if (posterDeferred && (p.isMetro || p.isCyber)) {
                        themedLoadingShape(p)
                    } else effectiveShape
                )
                .background(if (posterDeferred && p.isMetro) p.accent else p.chip)
                .then(borderMod)
                .semantics {
                    if (posterDeferred) stateDescription = deferredText
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loadFailed = false; loadSucceeded = true },
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
            if (posterDeferred) {
                val posterWidth = maxWidth
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudOff,
                        contentDescription = deferredText,
                        tint = when {
                            p.isMetro -> p.onAccent
                            p.isNeoBrutalist -> p.text
                            else -> p.muted
                        },
                        modifier = Modifier.size(24.dp)
                    )
                    if (posterWidth >= 72.dp) {
                        Text(
                            deferredText,
                            color = if (p.isMetro) p.onAccent else p.muted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (loadFailed) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = if (p.isNeoBrutalist) p.text else p.muted.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .clip(effectiveShape)
                .background(p.chip)
                .then(borderMod),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = if (p.isNeoBrutalist) p.text else p.muted.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
      // 48dp hit height around the unchanged chip face (#186).
      Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .focusRing(p.border, RoundedCornerShape(8.dp))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
      ) {
        NeoBrutalistBox(
            backgroundColor = if (selected) NeoBrutalistColors.Yellow else p.surface,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (selected) NeoBrutalistColors.Black else p.text
            )
        }
      }
        return
    }
    val shape = CircleShape
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = motionSpec(SerieeMotion.SnappySpring),
        label = "chipScale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            // Liquid light: selected chip is a soft light-slate glass pill
            // with dark text, matching the nav bar's active pill.
            selected && p.isLiquidGlass && p.isLight -> Color(0xFFDCE6F2)
            selected -> p.primary.copy(alpha = if (p.isGlass) 0.86f else 1f)
            p.isGlass && p.isLight -> Color.White.copy(alpha = 0.56f)
            p.isGlass -> Color.White.copy(alpha = 0.12f)
            else -> p.chip
        },
        animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            selected && p.isLiquidGlass && p.isLight -> p.text
            selected -> p.onPrimary
            else -> p.text.copy(alpha = 0.84f)
        },
        animationSpec = motionSpec(tween(SerieeMotion.quick, easing = SerieeMotion.StandardEasing)),
        label = "chipText"
    )
    val borderColor = when {
        selected && p.isGlass -> Color.White.copy(alpha = 0.55f)
        p.isGlass && p.isLight -> Color.White.copy(alpha = 0.72f)
        p.isGlass -> Color.White.copy(alpha = 0.22f)
        selected -> Color.Transparent
        else -> p.border
    }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .focusRing(p.accentForeground, CircleShape)
            .selectable(
                selected = selected,
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
      Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(if (p.isGlass) 0.75.dp else 1.dp, borderColor, shape)
                } else Modifier
            )
            .padding(horizontal = 13.dp, vertical = 7.dp)
      ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
      }
    }
}

@Composable
fun FieldLabel(text: String) {
    val p = LocalPalette.current
    Text(
        text = if (p.isNeoBrutalist) text.uppercase() else text,
        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
        fontSize = 12.sp,
        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.SemiBold,
        color = if (p.isNeoBrutalist) p.text else p.muted,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

/** [label] names the field for TalkBack; when blank the placeholder is
 * used. Call sites with a visible [FieldLabel] above pass the same text so
 * the label is programmatically tied to the field (#200). */
@Composable
fun SField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    filled: Boolean = false,
    enabled: Boolean = true,
    autoCorrect: Boolean? = null,
    isError: Boolean = false
) {
    // Secret fields must not feed the IME's learned dictionary or
    // suggestion strip: password keyboards get no autocorrect and no
    // auto-capitalization, whatever the visual masking state is.
    val keyboardOptions = KeyboardOptions(
        keyboardType = keyboardType,
        capitalization = if (keyboardType == KeyboardType.Password || autoCorrect == false) {
            KeyboardCapitalization.None
        } else {
            KeyboardCapitalization.Unspecified
        },
        autoCorrect = autoCorrect ?: (keyboardType != KeyboardType.Password)
    )
    val p = LocalPalette.current
    val fieldLabel = label.ifBlank { placeholder }
    val labelModifier = if (fieldLabel.isNotBlank()) {
        Modifier.semantics { contentDescription = fieldLabel }
    } else Modifier
    if (p.isNeoBrutalist) {
        val neoShape = RoundedCornerShape(8.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .neoBrutalist(
                    backgroundColor = p.surface,
                    borderColor = if (isError) p.dangerForeground else p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.5.dp,
                    shadowOffset = 4.dp,
                    cornerRadius = 8.dp
                )
        ) {
            TextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                isError = isError,
                modifier = Modifier.fillMaxWidth().then(labelModifier),
                singleLine = true,
                placeholder = {
                    Text(
                        placeholder,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.muted,
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                },
                leadingIcon = leading,
                trailingIcon = trailing,
                visualTransformation = visualTransformation,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text
                ),
                shape = neoShape,
                keyboardOptions = keyboardOptions,
                colors = TextFieldDefaults.colors(
                    focusedTextColor = p.text,
                    unfocusedTextColor = p.text,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    cursorColor = p.text,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedPlaceholderColor = p.muted,
                    unfocusedPlaceholderColor = p.muted,
                    focusedLeadingIconColor = p.text,
                    unfocusedLeadingIconColor = p.text,
                    focusedTrailingIconColor = p.text,
                    unfocusedTrailingIconColor = p.text
                )
            )
        }
        return
    }
    if (filled) {
        val pillShape = CircleShape
        Box(
            modifier = modifier
                .fillMaxWidth()
                .liquidGlass(
                    shape = pillShape,
                    tint = if (p.isGlass) {
                        if (p.isLight) Color.White.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.10f)
                    } else p.chip,
                    blurRadius = 12.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 16.dp,
                    chromaticAberration = false,
                    lens = true
                )
        ) {
            TextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                isError = isError,
                modifier = Modifier.fillMaxWidth().then(labelModifier),
                singleLine = true,
                placeholder = {
                    Text(
                        placeholder,
                        fontSize = 14.sp,
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                },
                leadingIcon = leading,
                trailingIcon = trailing,
                visualTransformation = visualTransformation,
                textStyle = TextStyle(fontSize = 14.sp),
                shape = pillShape,
                keyboardOptions = keyboardOptions,
                colors = TextFieldDefaults.colors(
                    focusedTextColor = p.text,
                    unfocusedTextColor = p.text,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    cursorColor = p.primaryForeground,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedPlaceholderColor = p.muted,
                    unfocusedPlaceholderColor = p.muted,
                    focusedLeadingIconColor = p.muted,
                    unfocusedLeadingIconColor = p.muted,
                    focusedTrailingIconColor = p.muted,
                    unfocusedTrailingIconColor = p.muted
                )
            )
        }
        return
    }
    val fieldShape = RoundedCornerShape(16.dp)
    val glassModifier = if (p.isGlass) {
        Modifier.liquidGlass(
            shape = fieldShape,
            tint = if (p.isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
            blurRadius = 10.dp,
            refractionHeight = 8.dp,
            refractionAmount = 12.dp,
            chromaticAberration = false,
            withBorder = false
        )
    } else Modifier
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
                enabled = enabled,
        isError = isError,
        modifier = modifier.fillMaxWidth().then(glassModifier).then(labelModifier),
        singleLine = true,
        placeholder = {
            Text(
                placeholder,
                fontSize = 14.sp,
                modifier = Modifier.clearAndSetSemantics { }
            )
        },
        leadingIcon = leading,
        trailingIcon = trailing,
        visualTransformation = visualTransformation,
        textStyle = TextStyle(fontSize = 14.sp),
        shape = fieldShape,
        keyboardOptions = keyboardOptions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = p.text,
            unfocusedTextColor = p.text,
            focusedContainerColor = if (p.isGlass) Color.Transparent else p.bg,
            unfocusedContainerColor = if (p.isGlass) Color.Transparent else p.bg,
            cursorColor = p.primaryForeground,
            focusedBorderColor = p.primaryForeground,
            unfocusedBorderColor = p.border,
            errorBorderColor = p.dangerForeground,
            errorCursorColor = p.dangerForeground,
            focusedPlaceholderColor = p.muted,
            unfocusedPlaceholderColor = p.muted,
            focusedLeadingIconColor = p.muted,
            unfocusedLeadingIconColor = p.muted
        )
    )
}

/**
 * Select control used by the filter headers.
 *
 * @param label Optional visible label rendered above the field.
 * @param accessibleLabel Name announced before the current value, for headers
 * that stay visually unlabeled to save vertical space. Without it TalkBack
 * reads a bare value such as "Watching (12)".
 * @param dense Tighter padding and 12sp text, for fields that share a row with
 * siblings. The value is always a single ellipsized line, so a long label can
 * never change the row's height.
 */
@Composable
fun <T> DropdownField(
    label: String,
    valueLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    selectedValue: T? = null,
    modifier: Modifier = Modifier,
    accessibleLabel: String? = null,
    dense: Boolean = false,
    enabled: Boolean = true,
    isError: Boolean = false
) {
    val p = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val fieldShape = if (p.isNeoBrutalist) {
        RoundedCornerShape(8.dp)
    } else {
        RoundedCornerShape(if (dense) 14.dp else 16.dp)
    }
    val spokenLabel = when {
        !accessibleLabel.isNullOrBlank() -> "$accessibleLabel: $valueLabel"
        label.isNotBlank() -> "$label: $valueLabel"
        else -> valueLabel
    }
    val expandedState = stringResource(
        if (expanded) R.string.dropdown_expanded else R.string.dropdown_collapsed
    )
    val densePadding = PaddingValues(start = 10.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
    // Display size: the DropdownMenu popup is a separate window at
    // window density, so MainActivity's scaled LocalDensity is captured
    // here and re-provided inside the menu content.
    val scaledDensity = LocalDensity.current
    Column(modifier) {
        if (label.isNotEmpty()) FieldLabel(label)
        Box {
            if (p.isNeoBrutalist) {
                NeoBrutalistBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = spokenLabel
                            stateDescription = expandedState
                        },
                    onClick = { expanded = true },
                    enabled = enabled,
                    role = Role.DropdownList,
                    backgroundColor = p.surface,
                    borderColor = if (isError) p.dangerForeground else p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.5.dp,
                    shadowOffset = if (dense) 3.dp else 4.dp,
                    cornerRadius = 8.dp,
                    contentPadding = if (dense) densePadding else PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = valueLabel,
                            color = p.text,
                            fontSize = if (dense) 12.sp else 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            tint = p.text,
                            modifier = Modifier.size(if (dense) 20.dp else 24.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .liquidGlass(
                            shape = fieldShape,
                            tint = if (p.isGlass) {
                                if (p.isLight) Color.White.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.10f)
                            } else if (p.isMetro) p.card else p.bg,
                            blurRadius = 10.dp,
                            refractionHeight = 8.dp,
                            refractionAmount = 12.dp,
                            chromaticAberration = false
                        )
                        .semantics(mergeDescendants = true) {
                            contentDescription = spokenLabel
                            stateDescription = expandedState
                        }
                        .focusRing(
                            if (isError) p.dangerForeground else p.accentForeground,
                            fieldShape
                        )
                        .clickable(role = Role.DropdownList, enabled = enabled) { expanded = true }
                        .padding(if (dense) densePadding else PaddingValues(horizontal = 14.dp, vertical = 13.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = valueLabel,
                        color = if (enabled) p.text else p.muted,
                        fontSize = if (dense) 12.sp else 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = p.muted,
                        modifier = Modifier.size(if (dense) 20.dp else 24.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = if (p.isNeoBrutalist) RoundedCornerShape(8.dp) else RoundedCornerShape(20.dp),
                containerColor = p.popupContainerColor(),
                tonalElevation = 0.dp,
                shadowElevation = if (p.isNeoBrutalist) 0.dp else 8.dp,
                border = if (p.isNeoBrutalist) BorderStroke(2.5.dp, p.border) else null
            ) {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                options.forEach { option ->
                    val isSelected = selectedValue != null && option.first == selectedValue
                    DropdownMenuItem(
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            selected = isSelected
                        },
                        text = {
                            Text(
                                option.second,
                                color = p.text,
                                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        onClick = {
                            onSelect(option.first)
                            expanded = false
                        }
                    )
                }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarRatingBar(
    rating: Int,
    onRatingChange: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    maxStars: Int = 5,
    starSize: Dp = 24.dp,
    showLabel: Boolean = true,
    labelBelow: Boolean = false
) {
    val p = LocalPalette.current
    val starColor = accessibleForeground(p.star, p.foregroundBackgrounds(), minRatio = 3f)
    val labelText = when (rating) {
        5 -> stringResource(R.string.rating_masterpiece)
        4 -> stringResource(R.string.rating_great)
        3 -> stringResource(R.string.rating_good)
        2 -> stringResource(R.string.rating_okay)
        1 -> stringResource(R.string.rating_poor)
        else -> stringResource(R.string.rating_none)
    }
    val labelColor = if (p.isNeoBrutalist) p.text else if (rating > 0) p.starForeground else p.muted

    // Width-aware (#165): the five 48dp touch boxes need 256dp with the
    // usual 4dp gaps (240dp with none), and the word label needs ~90dp
    // more. In a narrow sheet/dialog the label drops below the stars
    // instead of squeezing the fifth star under 48dp, the gaps close up,
    // and as a last resort the stars wrap — a touch box never shrinks.
    BoxWithConstraints(modifier = modifier) {
        val starsWidth = (maxStars * 48 + (maxStars - 1) * 4).dp
        val labelInline = showLabel && !labelBelow &&
            maxWidth >= starsWidth + 90.dp
        val starSpacing = if (maxWidth >= starsWidth) 4.dp else 0.dp
    val ratingDescription = stringResource(R.string.rating_content_desc, rating, maxStars)
    Column(
        modifier = if (onRatingChange == null) {
            Modifier.clearAndSetSemantics { contentDescription = ratingDescription }
        } else {
            Modifier.selectableGroup()
        }
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(starSpacing),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            for (i in 1..maxStars) {
                val isFilled = i <= rating
                val icon = if (isFilled) Icons.Filled.Star else Icons.Filled.StarBorder
                val starDescription = if (rating == i) {
                    stringResource(R.string.rating_selected_clear, i, maxStars)
                } else {
                    stringResource(R.string.rating_content_desc, i, maxStars)
                }
                val tint = if (isFilled) {
                    if (p.isNeoBrutalist) NeoBrutalistColors.Black else starColor
                } else {
                    p.muted.copy(alpha = 0.45f)
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (onRatingChange != null) {
                                Modifier.selectable(
                                    selected = rating == i,
                                    role = Role.RadioButton
                                ) {
                                    onRatingChange(if (rating == i) 0 else i)
                                }
                            } else Modifier
                        )
                        .semantics { contentDescription = starDescription },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(starSize + 8.dp)
                            .clip(if (p.isNeoBrutalist) RoundedCornerShape(6.dp) else CircleShape)
                            .then(
                                if (p.isNeoBrutalist && isFilled) {
                                    Modifier
                                        .background(NeoBrutalistColors.Yellow)
                                        .border(1.5.dp, p.border, RoundedCornerShape(6.dp))
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(starSize)
                        )
                    }
                }
            }
            if (labelInline) {
                Spacer(Modifier.width(6.dp))
                Text(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    text = labelText,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontSize = 12.sp,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = labelColor,
                    maxLines = 1
                )
            }
        }
        if (showLabel && !labelInline) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = labelText,
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 12.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1
            )
        }
    }
    }
}

/**
 * Rating badge number with the locale's decimal separator (issue #363):
 * "4.0" in English, "4,0" in Indonesian, instead of a hardcoded dot.
 */
internal fun formatRatingBadge(rating: Int, locale: java.util.Locale): String =
    java.text.NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(rating)

@Composable
fun StarRatingBadge(
    rating: Int,
    modifier: Modifier = Modifier
) {
    if (rating <= 0) return
    val p = LocalPalette.current
    val ratingLabel = stringResource(R.string.rating_content_desc, rating, 5)
    val ratingText = formatRatingBadge(rating, LocalConfiguration.current.primaryLocale())
    if (p.isNeoBrutalist) {
        val shape = RoundedCornerShape(6.dp)
      Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = ratingLabel },
        contentAlignment = Alignment.Center
      ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(NeoBrutalistColors.Yellow)
                .border(1.5.dp, NeoBrutalistColors.Black, shape)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = null,
                    tint = NeoBrutalistColors.Black,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = ratingText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeoBrutalistColors.Black
                )
            }
        }
      }
        return
    }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = ratingLabel },
        contentAlignment = Alignment.Center
    ) {
      Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = if (p.isGlass) 0.56f else 0.65f))
            .then(
                if (p.isGlass) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                else Modifier
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                tint = p.star,
                modifier = Modifier.size(11.dp)
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = ratingText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
      }
    }
}

@Composable
fun GenreTagBadge(
    tag: String,
    modifier: Modifier = Modifier,
    color: Color? = null
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        val shape = RoundedCornerShape(6.dp)
        val fill = color ?: NeoBrutalistColors.SkyBlue
        Box(
            modifier = modifier
                .clip(shape)
                .background(fill)
                .border(1.5.dp, NeoBrutalistColors.Black, shape)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = tag,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NeoBrutalistColors.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val accent = color ?: p.primary
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = if (p.isGlass) 0.18f else 0.14f))
            .then(
                if (p.isGlass) Modifier.border(0.5.dp, accent.copy(alpha = 0.32f), CircleShape)
                else Modifier
            )
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = tag,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.foregroundOnTint(accent, if (p.isGlass) 0.18f else 0.14f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Merges a not-yet-committed tag typed into [TagInputField] into [tags],
 * applying the same cleanup and case-insensitive de-duplication as the
 * field's own Add action. Returns [tags] unchanged when [raw] is blank or
 * already present, so callers can commit pending text on save without
 * silently dropping it (issue #163).
 */
internal fun mergePendingTag(tags: List<String>, raw: String): List<String> {
    // Commas separate tags (issue #285): pasting "Action, Drama, Comedy"
    // adds three tags instead of one "Action Drama Comedy".
    val parts = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
    if (parts.isEmpty()) return tags
    val out = tags.toMutableList()
    for (part in parts) {
        if (!out.any { it.equals(part, ignoreCase = true) }) out += part
    }
    return if (out.size == tags.size) tags else out
}

@Composable
fun TagInputField(
    tags: List<String>,
    onTagsChanged: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    // Hoisted so the caller can keep the uncommitted text in saveable state
    // (survives rotation) and commit it on save instead of dropping it.
    input: String = "",
    onInputChanged: (String) -> Unit = {}
) {
    val p = LocalPalette.current

    // Canonical tag value first (stored in metadata), localized label second.
    val popularGenres = listOf(
        "Action" to R.string.popular_genre_action,
        "Sci-Fi" to R.string.popular_genre_scifi,
        "Drama" to R.string.popular_genre_drama,
        "Comedy" to R.string.popular_genre_comedy,
        "Fantasy" to R.string.popular_genre_fantasy,
        "Anime" to R.string.popular_genre_anime,
        "Horror" to R.string.popular_genre_horror,
        "Romance" to R.string.popular_genre_romance,
        "Thriller" to R.string.popular_genre_thriller,
        "Adventure" to R.string.popular_genre_adventure,
        "Mystery" to R.string.popular_genre_mystery
    )

    var tagHint by remember { mutableStateOf<String?>(null) }
    val duplicateHint = stringResource(R.string.tag_already_added)
    fun addTag(raw: String) {
        val merged = mergePendingTag(tags, raw)
        if (merged !== tags) {
            onTagsChanged(merged)
            tagHint = null
        } else if (raw.isNotBlank()) {
            tagHint = duplicateHint
        }
        onInputChanged("")
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(stringResource(R.string.genre_tag_label))
        tagHint?.let {
            Text(it, fontSize = 11.sp, color = p.muted)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val fieldShape = if (p.isNeoBrutalist) RoundedCornerShape(8.dp) else RoundedCornerShape(12.dp)
            val containerModifier = if (p.isNeoBrutalist) {
                Modifier
                    .weight(1f)
                    .neoBrutalist(
                        backgroundColor = p.surface,
                        borderColor = p.border,
                        shadowColor = NeoBrutalistColors.Black,
                        borderWidth = 2.5.dp,
                        shadowOffset = 4.dp,
                        cornerRadius = 8.dp
                    )
            } else Modifier.weight(1f)

            if (p.isNeoBrutalist) {
                Box(modifier = containerModifier) {
                    val genreLabel = stringResource(R.string.genre_tag_label)
                    TextField(
                        value = input,
                        onValueChange = { newVal ->
                            if (newVal.endsWith(",") || newVal.endsWith("\n")) addTag(newVal)
                            else onInputChanged(newVal)
                        },
                        modifier = Modifier.fillMaxWidth()
                            .semantics { contentDescription = genreLabel },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.genre_placeholder), fontSize = 13.sp, color = p.muted) },
                        leadingIcon = {
                            Icon(Icons.Filled.LocalOffer, contentDescription = null, tint = p.text, modifier = Modifier.size(16.dp))
                        },
                        trailingIcon = if (input.isNotBlank()) {
                            {
                                NeoBrutalistBox(
                                    onClick = { addTag(input) },
                                    role = Role.Button,
                                    contentAlignment = Alignment.Center,
                                    backgroundColor = NeoBrutalistColors.Mint,
                                    borderColor = p.border,
                                    shadowColor = NeoBrutalistColors.Black,
                                    borderWidth = 2.dp,
                                    shadowOffset = 2.dp,
                                    cornerRadius = 6.dp,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                    modifier = Modifier.padding(end = 6.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.add),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NeoBrutalistColors.Black
                                    )
                                }
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addTag(input) }),
                        textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text),
                        shape = fieldShape,
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = p.text,
                            unfocusedTextColor = p.text,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            cursorColor = p.text,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                }
            } else {
                val genreLabel = stringResource(R.string.genre_tag_label)
                OutlinedTextField(
                    value = input,
                    onValueChange = { newVal ->
                        if (newVal.endsWith(",") || newVal.endsWith("\n")) {
                            addTag(newVal)
                        } else {
                            onInputChanged(newVal)
                        }
                    },
                    modifier = containerModifier
                        .semantics { contentDescription = genreLabel },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.genre_placeholder), fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.LocalOffer,
                            contentDescription = null,
                            tint = p.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    trailingIcon = if (input.isNotBlank()) {
                        {
                            Box(
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(p.primary)
                                    .clickable(role = Role.Button) { addTag(input) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(stringResource(R.string.add), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.onPrimary)
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addTag(input) }),
                    textStyle = TextStyle(fontSize = 13.sp),
                    shape = fieldShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = p.text,
                        unfocusedTextColor = p.text,
                        focusedContainerColor = p.bg,
                        unfocusedContainerColor = p.bg,
                        cursorColor = p.primaryForeground,
                        focusedBorderColor = p.primaryForeground,
                        unfocusedBorderColor = p.border,
                        focusedPlaceholderColor = p.muted,
                        unfocusedPlaceholderColor = p.muted
                    )
                )
            }
        }

        if (tags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tags.forEach { tag ->
                    if (p.isNeoBrutalist) {
                      Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button) { onTagsChanged(tags - tag) },
                        contentAlignment = Alignment.Center
                      ) {
                        NeoBrutalistBox(
                            backgroundColor = NeoBrutalistColors.Pink,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 2.dp,
                            cornerRadius = 6.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    tag,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.remove_tag, tag),
                                    tint = NeoBrutalistColors.Black,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                      }
                    } else {
                      Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button) { onTagsChanged(tags - tag) },
                        contentAlignment = Alignment.Center
                      ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(p.primary.copy(alpha = 0.2f))
                                .border(1.dp, p.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    tag,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.primaryForeground
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.remove_tag, tag),
                                    tint = p.primaryForeground,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                      }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.popular_genres),
                fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                fontSize = 10.sp,
                fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                color = p.muted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                popularGenres.forEach { (genre, labelRes) ->
                    val label = stringResource(labelRes)
                    val isSelected = tags.any { it.equals(genre, ignoreCase = true) }
                    if (p.isNeoBrutalist) {
                      Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .toggleable(value = isSelected, role = Role.Checkbox) {
                                if (isSelected) {
                                    onTagsChanged(tags.filterNot { it.equals(genre, ignoreCase = true) })
                                } else {
                                    onTagsChanged(tags + genre)
                                }
                            },
                        contentAlignment = Alignment.Center
                      ) {
                        NeoBrutalistBox(
                            backgroundColor = if (isSelected) NeoBrutalistColors.Yellow else p.surface,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 2.dp,
                            cornerRadius = 6.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!isSelected) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = p.text,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                }
                                Text(
                                    label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = if (isSelected) NeoBrutalistColors.Black else p.text,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                      }
                    } else {
                      Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .toggleable(value = isSelected, role = Role.Checkbox) {
                                if (isSelected) {
                                    onTagsChanged(tags.filterNot { it.equals(genre, ignoreCase = true) })
                                } else {
                                    onTagsChanged(tags + genre)
                                }
                            },
                        contentAlignment = Alignment.Center
                      ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) p.primary else p.chip)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!isSelected) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = p.muted,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                }
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    color = if (isSelected) p.onPrimary else p.muted,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                      }
                    }
                }
            }
        }
    }
}
