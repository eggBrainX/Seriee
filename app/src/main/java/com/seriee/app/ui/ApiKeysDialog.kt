package com.seriee.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel

/**
 * Standalone sheet for the optional metadata API keys (TMDB and OMDb).
 *
 * These used to live at the bottom of [BackupRestoreDialog]; they now have
 * their own entry in the overflow menu so they are easier to find.
 */
internal fun sanitizeApiKeyInput(raw: String): String = raw.filterNot { it.isWhitespace() }

/**
 * Unsaved API-key drafts across rotation (hunt5).
 *
 * Deliberately process memory only — never saved-instance-state (#271:
 * a draft secret must not sit in a Bundle or resurrect after process
 * death). Rotation recreates the activity inside the same process, so
 * the draft survives it; dismissing the sheet (or the app lock clearing
 * it) wipes the holder, and process death wipes it by construction.
 * Each draft remembers the saved value it diverged from, so a save/clear
 * from elsewhere invalidates a stale draft instead of reviving it.
 */
internal object ApiKeyDrafts {
    private val drafts = mutableMapOf<String, Pair<String, String>>()

    fun draftFor(sectionId: String, savedKey: String): String? =
        drafts[sectionId]?.takeIf { it.first == savedKey }?.second

    fun put(sectionId: String, savedKey: String, input: String) {
        if (sanitizeApiKeyInput(input) == savedKey) {
            drafts.remove(sectionId)
        } else {
            drafts[sectionId] = savedKey to input
        }
    }

    fun clear(sectionId: String) {
        drafts.remove(sectionId)
    }

    fun clearAll() {
        drafts.clear()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeysDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Captured in composition for the Toast callbacks below
    // (LocalContextGetResourceValueCall).
    val traktSavedToast = stringResource(R.string.trakt_client_id_saved)
    val traktClearedToast = stringResource(R.string.trakt_client_id_cleared)
    val simklClientSavedToast = stringResource(R.string.simkl_client_id_saved)
    val simklClientClearedToast = stringResource(R.string.simkl_client_id_cleared)
    val simklTokenSavedToast = stringResource(R.string.simkl_token_saved)
    val simklTokenClearedToast = stringResource(R.string.simkl_token_cleared)
    var dirtySections by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Wipe drafts when the sheet really goes away (dismiss, app lock);
    // a configuration-change recreate (rotation) keeps them (hunt5).
    DisposableEffect(context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                ApiKeyDrafts.clearAll()
            }
        }
    }
    var confirmDiscard by remember { mutableStateOf(false) }
    fun requestDismiss() {
        if (dirtySections.isEmpty()) onDismiss() else confirmDiscard = true
    }
    if (confirmDiscard) {
        if (p.isNeoBrutalist) {
            NeoBrutalistConfirmDialog(
                title = stringResource(R.string.api_key_discard_title),
                message = stringResource(R.string.api_key_discard_message),
                confirmLabel = stringResource(R.string.api_key_discard_confirm),
                dismissLabel = stringResource(R.string.cancel),
                confirmColor = NeoBrutalistColors.CoralRed,
                onConfirm = { confirmDiscard = false; onDismiss() },
                onDismiss = { confirmDiscard = false }
            )
        } else {
            AlertDialog(
                tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                onDismissRequest = { confirmDiscard = false },
                title = { Text(stringResource(R.string.api_key_discard_title)) },
                text = { Text(stringResource(R.string.api_key_discard_message)) },
                confirmButton = {
                    TextButton(onClick = { confirmDiscard = false; onDismiss() }) {
                        Text(stringResource(R.string.api_key_discard_confirm), color = p.dangerForeground)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDiscard = false }) {
                        Text(stringResource(R.string.cancel), color = p.muted)
                    }
                },
                containerColor = p.popupContainerColor(),
                titleContentColor = p.text,
                textContentColor = p.muted
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = { requestDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = if (p.isGlass) p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f) else p.surface,
        tonalElevation = if (p.isNeoBrutalist) 0.dp else BottomSheetDefaults.Elevation,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = { ProvideUiScaleDensity { SheetDragHandle() } }
    ) {
        ProvideUiScaleDensity {
        LiquidSheetHost {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (p.isNeoBrutalist) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(NeoBrutalistColors.Yellow)
                                .border(2.dp, p.border, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Key,
                                contentDescription = null,
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Filled.Key,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.api_keys),
                        fontSize = 20.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { requestDismiss() },
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.OffWhite,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 2.dp,
                            cornerRadius = 6.dp,
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = NeoBrutalistColors.Black)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = { requestDismiss() }),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = p.muted)
                        }
                    }
                }

                Text(
                    stringResource(R.string.api_keys_desc),
                    fontSize = 12.sp,
                    color = p.muted,
                    lineHeight = 17.sp
                )

                // The encrypted store could not be created on this device
                // and SecretStore fell back to plaintext (anti-lockout).
                // Say so instead of silently storing keys unencrypted.
                if (vm.secretStorePlaintextFallback) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .themedSurface(RoundedCornerShape(12.dp), p.chip)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            stringResource(R.string.api_keys_plaintext_warning),
                            fontSize = 12.sp,
                            color = p.text,
                            lineHeight = 17.sp
                        )
                    }
                }

                ApiKeySection(
                    title = stringResource(R.string.tmdb_api_key_title),
                    draftKey = "tmdb_api_key_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "tmdb_api_key_title" else dirtySections - "tmdb_api_key_title"
                    },
                    hint = stringResource(R.string.tmdb_api_key_hint),
                    savedKey = vm.tmdbKey,
                    saveLabel = stringResource(R.string.tmdb_api_key_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setTmdbKey(it)
                        Toast.makeText(context, context.getString(R.string.tmdb_api_key_saved), Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setTmdbKey("")
                        Toast.makeText(context, context.getString(R.string.tmdb_api_key_cleared), Toast.LENGTH_SHORT).show()
                    }
                )

                ApiKeySection(
                    title = stringResource(R.string.anilist_token_title),
                    draftKey = "anilist_token_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "anilist_token_title" else dirtySections - "anilist_token_title"
                    },
                    hint = stringResource(R.string.anilist_token_hint),
                    savedKey = vm.anilistToken,
                    saveLabel = stringResource(R.string.anilist_token_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setAniListToken(it)
                        Toast.makeText(context, context.getString(R.string.anilist_token_saved), Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setAniListToken("")
                        Toast.makeText(context, context.getString(R.string.anilist_token_cleared), Toast.LENGTH_SHORT).show()
                    }
                )

                ApiKeySection(
                    title = stringResource(R.string.omdb_api_key_title),
                    draftKey = "omdb_api_key_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "omdb_api_key_title" else dirtySections - "omdb_api_key_title"
                    },
                    hint = stringResource(R.string.omdb_api_key_hint),
                    savedKey = vm.omdbKey,
                    saveLabel = stringResource(R.string.omdb_api_key_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setOmdbKey(it)
                        Toast.makeText(context, context.getString(R.string.omdb_api_key_saved), Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setOmdbKey("")
                        Toast.makeText(context, context.getString(R.string.omdb_api_key_cleared), Toast.LENGTH_SHORT).show()
                    }
                )

                ApiKeySection(
                    title = stringResource(R.string.trakt_client_id_title),
                    draftKey = "trakt_client_id_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "trakt_client_id_title" else dirtySections - "trakt_client_id_title"
                    },
                    hint = stringResource(R.string.trakt_client_id_hint),
                    savedKey = vm.traktClientId,
                    saveLabel = stringResource(R.string.trakt_client_id_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setTraktClientId(it)
                        Toast.makeText(context, traktSavedToast, Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setTraktClientId("")
                        Toast.makeText(context, traktClearedToast, Toast.LENGTH_SHORT).show()
                    }
                )

                ApiKeySection(
                    title = stringResource(R.string.simkl_client_id_title),
                    draftKey = "simkl_client_id_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "simkl_client_id_title" else dirtySections - "simkl_client_id_title"
                    },
                    hint = stringResource(R.string.simkl_client_id_hint),
                    savedKey = vm.simklClientId,
                    saveLabel = stringResource(R.string.simkl_client_id_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setSimklClientId(it)
                        Toast.makeText(context, simklClientSavedToast, Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setSimklClientId("")
                        Toast.makeText(context, simklClientClearedToast, Toast.LENGTH_SHORT).show()
                    }
                )

                ApiKeySection(
                    title = stringResource(R.string.simkl_token_title),
                    draftKey = "simkl_token_title",
                    onDirtyChange = { dirty ->
                        dirtySections = if (dirty) dirtySections + "simkl_token_title" else dirtySections - "simkl_token_title"
                    },
                    hint = stringResource(R.string.simkl_token_hint),
                    savedKey = vm.simklToken,
                    saveLabel = stringResource(R.string.simkl_token_save),
                    placeholder = stringResource(R.string.api_key_placeholder),
                    onSave = {
                        vm.setSimklToken(it)
                        Toast.makeText(context, simklTokenSavedToast, Toast.LENGTH_SHORT).show()
                    },
                    onClear = {
                        vm.setSimklToken("")
                        Toast.makeText(context, simklTokenClearedToast, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
}
    }
}

@Composable
private fun ApiKeySection(
    title: String,
    draftKey: String,
    onDirtyChange: (Boolean) -> Unit,
    hint: String,
    savedKey: String,
    saveLabel: String,
    placeholder: String,
    onSave: (String) -> Unit,
    onClear: () -> Unit
) {
    val p = LocalPalette.current
    // Keyed on savedKey so saving/clearing resets the field to the stored
    // value. Deliberately NOT saveable: a draft secret and its revealed
    // state must not sit in saved-instance-state or resurrect after the
    // sheet is dismissed (issue #271); unsaved edits are guarded by the
    // discard confirmation instead. Rotation is covered by the
    // process-memory ApiKeyDrafts holder (hunt5), seeded here.
    var input by remember(savedKey) {
        mutableStateOf(ApiKeyDrafts.draftFor(draftKey, savedKey) ?: savedKey)
    }
    var revealed by remember(savedKey) { mutableStateOf(savedKey.isBlank()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val saved = savedKey.isNotBlank()
    val sanitized = sanitizeApiKeyInput(input)
    val dirty = sanitized != savedKey
    val saveEnabled = sanitized.isNotEmpty() && dirty
    LaunchedEffect(dirty) { onDirtyChange(dirty) }
    val deleteLabel = stringResource(R.string.api_key_delete_for, title)
    if (confirmDelete) {
        if (p.isNeoBrutalist) {
            NeoBrutalistConfirmDialog(
                title = stringResource(R.string.api_key_delete_title, title),
                message = stringResource(R.string.api_key_delete_message, title),
                confirmLabel = stringResource(R.string.delete),
                dismissLabel = stringResource(R.string.cancel),
                confirmColor = NeoBrutalistColors.CoralRed,
                onConfirm = {
                    confirmDelete = false
                    ApiKeyDrafts.clear(draftKey)
                        onClear()
                    input = ""
                    revealed = true
                },
                onDismiss = { confirmDelete = false }
            )
        } else {
            AlertDialog(
                shape = themedMenuShape(p),
                tonalElevation = if (p.isNeoBrutalist || p.isMetro) 0.dp else 6.dp,
                onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.api_key_delete_title, title)) },
                text = { Text(stringResource(R.string.api_key_delete_message, title)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        ApiKeyDrafts.clear(draftKey)
                        onClear()
                        input = ""
                        revealed = true
                    }) {
                        Text(stringResource(R.string.delete), color = p.dangerForeground)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) {
                        Text(stringResource(R.string.cancel), color = p.muted)
                    }
                },
                containerColor = p.popupContainerColor(),
                titleContentColor = p.text,
                textContentColor = p.muted
            )
        }
    }

    Column(
        modifier = if (p.isNeoBrutalist) {
            Modifier
                .fillMaxWidth()
                .neoBrutalist(
                    backgroundColor = p.card,
                    borderColor = p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.5.dp,
                    shadowOffset = 4.dp,
                    cornerRadius = 8.dp
                )
                .padding(16.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .liquidGlass(
                    shape = RoundedCornerShape(20.dp),
                    tint = p.card,
                    blurRadius = 12.dp,
                    refractionHeight = 8.dp,
                    refractionAmount = 14.dp,
                    chromaticAberration = false
                )
                .padding(16.dp)
        },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
            color = p.text
        )
        Text(hint, fontSize = 12.sp, color = p.muted)

        SField(
            value = input,
            onChange = {
                input = it
                ApiKeyDrafts.put(draftKey, savedKey, it)
                // Reveal while typing so the user can verify, hide again on save.
                if (!revealed && saved && it != savedKey) revealed = true
            },
            placeholder = if (saved && !revealed) "••••••••••••••••••••" else placeholder,
            label = title,
            // Password keyboard even while revealed: keeps the secret out
            // of IME learning/suggestions (SField also drops autocorrect).
            keyboardType = KeyboardType.Password,
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailing = {
                if (p.isNeoBrutalist) {
                    NeoBrutalistBox(
                        onClick = { revealed = !revealed },
                        role = Role.Button,
                        backgroundColor = NeoBrutalistColors.OffWhite,
                        borderColor = p.border,
                        shadowColor = NeoBrutalistColors.Black,
                        borderWidth = 1.5.dp,
                        shadowOffset = 2.dp,
                        cornerRadius = 6.dp,
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (revealed) R.string.api_key_hide_for else R.string.api_key_show_for,
                                title
                            ),
                            tint = NeoBrutalistColors.Black,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { revealed = !revealed },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (revealed) R.string.api_key_hide_for else R.string.api_key_show_for,
                                title
                            ),
                            tint = p.muted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        )

        if (saved) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Storage,
                    contentDescription = null,
                    tint = p.successForeground,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = stringResource(
                        if (revealed) R.string.api_key_visible else R.string.api_key_saved_hint
                    ),
                    fontSize = 11.sp,
                    fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                    color = p.muted
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.isNeoBrutalist) {
                NeoBrutalistBox(
                    modifier = Modifier.alpha(if (saveEnabled) 1f else 0.5f),
                    onClick = {
                        if (saveEnabled) {
                            ApiKeyDrafts.clear(draftKey)
                            onSave(sanitized)
                            input = sanitized
                            revealed = false
                        }
                    },
                    role = Role.Button,
                    backgroundColor = NeoBrutalistColors.Yellow,
                    borderColor = p.border,
                    shadowColor = NeoBrutalistColors.Black,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                    cornerRadius = 6.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(
                        saveLabel,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoBrutalistColors.Black
                    )
                }
                if (saved) {
                    NeoBrutalistBox(
                        modifier = Modifier.semantics {
                            contentDescription = deleteLabel
                        },
                        onClick = { confirmDelete = true },
                        role = Role.Button,
                        backgroundColor = NeoBrutalistColors.CoralRed,
                        borderColor = p.border,
                        shadowColor = NeoBrutalistColors.Black,
                        borderWidth = 2.dp,
                        shadowOffset = 3.dp,
                        cornerRadius = 6.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            stringResource(R.string.delete),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeoBrutalistColors.Black
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .alpha(if (saveEnabled) 1f else 0.5f)
                        .themedSurface(RoundedCornerShape(10.dp), p.primary)
                        .clickable(role = Role.Button) {
                            if (saveEnabled) {
                                ApiKeyDrafts.clear(draftKey)
                                onSave(sanitized)
                                input = sanitized
                                revealed = false
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(saveLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.onPrimary)
                }
                if (saved) {
                    Box(
                        modifier = Modifier
                            .themedSurface(RoundedCornerShape(10.dp), p.chip)
                            .semantics { contentDescription = deleteLabel }
                            .clickable(role = Role.Button) { confirmDelete = true }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(stringResource(R.string.delete), fontSize = 12.sp, color = p.muted)
                    }
                }
            }
        }
    }
}
