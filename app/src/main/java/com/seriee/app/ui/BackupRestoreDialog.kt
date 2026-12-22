@file:Suppress("SpellCheckingInspection", "SpellCheckingInspection", "SpellCheckingInspection")

package com.seriee.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.data.AutoBackupInterval
import com.seriee.app.data.AutoBackupRules
import com.seriee.app.data.PdfCatalogScope
import com.seriee.app.data.PdfExportProgress
import com.seriee.app.data.pdfScopeOptions
import com.seriee.app.SerieeViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Secondary action in the backup sheet, drawn as a real button instead of a
 * bare text link: a chip-tinted pill with centred primary text (a bordered
 * Neo-Brutalist box on that theme). Callers give it fillMaxWidth for a
 * full-width centred button, or weight(1f) inside a Row for an even split.
 */
@Composable
private fun BackupActionButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    if (p.isNeoBrutalist) {
        NeoBrutalistBox(
            onClick = onClick,
            enabled = enabled,
            role = Role.Button,
            backgroundColor = NeoBrutalistColors.PureWhite,
            borderColor = p.border,
            shadowColor = NeoBrutalistColors.Black,
            borderWidth = 2.5.dp,
            shadowOffset = 4.dp,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
            modifier = modifier
        ) {
            Text(
                text,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = NeoBrutalistColors.Black
            )
        }
    } else {
        Row(
            modifier = modifier
                .alpha(if (enabled) 1f else 0.45f)
                .clip(RoundedCornerShape(12.dp))
                .background(p.chip)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 12.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.primaryForeground
            )
        }
    }
}


/**
 * Password + confirmation fields for optional backup encryption
 * (issue #405). State is plain `remember` at the call site — secrets
 * never enter saved-instance-state.
 */
@Composable
private fun BackupPasswordFields(
    password: String,
    onPasswordChange: (String) -> Unit,
    confirm: String,
    onConfirmChange: (String) -> Unit
) {
    val p = LocalPalette.current
    SField(
        value = password,
        onChange = onPasswordChange,
        placeholder = stringResource(R.string.backup_password_label),
        label = stringResource(R.string.backup_password_label),
        keyboardType = KeyboardType.Password,
        visualTransformation = PasswordVisualTransformation()
    )
    SField(
        value = confirm,
        onChange = onConfirmChange,
        placeholder = stringResource(R.string.backup_password_confirm_label),
        label = stringResource(R.string.backup_password_confirm_label),
        keyboardType = KeyboardType.Password,
        visualTransformation = PasswordVisualTransformation()
    )
    when {
        password.isNotEmpty() && password.length < MIN_BACKUP_PASSWORD_LENGTH -> Text(
            stringResource(R.string.backup_password_too_short),
            fontSize = 12.sp,
            color = p.dangerForeground
        )
        confirm.isNotEmpty() && confirm != password -> Text(
            stringResource(R.string.backup_password_mismatch),
            fontSize = 12.sp,
            color = p.dangerForeground
        )
    }
}

/** Minimum length for a newly set backup password (restore accepts any). */
private const val MIN_BACKUP_PASSWORD_LENGTH = 8

private fun backupPasswordValid(enabled: Boolean, password: String, confirm: String): Boolean =
    !enabled || (password.length >= MIN_BACKUP_PASSWORD_LENGTH && password == confirm)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Configuration-aware resources for toasts shown from coroutines.
    val resources = LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    // Held by the ViewModel: survives rotation (#187) but is reset on
    // every sheet open, so Replace never stays selected across sessions
    // (issue #291).
    val replaceMode = vm.restoreReplaceMode
    // One export/share at a time (#362): a double-tap used to launch two
    // document pickers / share sheets. Set before launching, cleared when
    // the picker returns (including cancel) or the share finishes.
    var exportBusy by remember { mutableStateOf(false) }
    // Holder-owned process status (issue #535): survives this sheet
    // closing; while set, backup actions stay disabled and the status
    // card (or the global banner, when closed) shows steps/percent.
    val processStatus = vm.processStatus
    val backupBusy = exportBusy || processStatus != null
    // Pending replace-restore awaiting confirmation: picked file + the
    // incoming title count read from it (issue #291).
    var pendingReplaceUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingReplaceCount by rememberSaveable { mutableStateOf<Int?>(null) }
    // Read via stringResource (configuration-aware) for use in click lambdas.
    val streakResetDoneText = stringResource(R.string.streak_reset_done)
    val chooseFolderFirstText = stringResource(R.string.auto_backup_choose_folder_first)

    var confirmResetStreak by rememberSaveable { mutableStateOf(false) }

    // PDF catalog scope picker (issue #454): Export/Share first ask what
    // the catalog covers (whole library, one status, one custom list).
    // pdfScopeAction is "export" or "share" while the picker is open;
    // pdfPendingScope carries the chosen scope into the SAF launcher.
    var pdfScopeAction by remember { mutableStateOf<String?>(null) }
    var pdfPendingScope by remember { mutableStateOf<PdfCatalogScope>(PdfCatalogScope.All) }
    // PDF render job + page/title progress (loading audit A14): cancel
    // is explicit, and dismissing the sheet no longer silently kills
    // a render the user is watching.
    var pdfJob by remember { mutableStateOf<Job?>(null) }
    var pdfProgress by remember { mutableStateOf<PdfExportProgress?>(null) }
    val pdfCancelledText = stringResource(R.string.pdf_export_cancelled)

    // Optional export password (issue #405): plain remember only, so the
    // secret never lands in saved-instance-state. The pending flag is
    // saveable so a rotation while the document picker is open cannot
    // silently write a plain file under an .enc name.
    var exportPasswordEnabled by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var exportPasswordConfirm by remember { mutableStateOf("") }
    var pendingExportEncrypted by rememberSaveable { mutableStateOf(false) }
    val exportPasswordValid =
        backupPasswordValid(exportPasswordEnabled, exportPassword, exportPasswordConfirm)

    // Encrypted restore awaiting its password, plus the password kept
    // (in memory only) across the replace-count preview so the user
    // types it once.
    var pendingPasswordUri by remember { mutableStateOf<String?>(null) }
    var pendingPasswordReplace by remember { mutableStateOf(false) }
    var restorePassword by remember { mutableStateOf("") }
    var pendingRestorePassword by remember { mutableStateOf<CharArray?>(null) }

    // Auto-backup password dialog.
    var showAutoPasswordDialog by remember { mutableStateOf(false) }
    var autoPassword by remember { mutableStateOf("") }
    var autoPasswordConfirm by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.refreshAutoBackupPasswordState() }

    if (confirmResetStreak) {
        AlertDialog(
            onDismissRequest = { confirmResetStreak = false },
            containerColor = p.surface,
            title = { Text(stringResource(R.string.reset_streak_confirm), color = p.text) },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetStreak = false
                    vm.resetStreak()
                    Toast.makeText(context, context.getString(R.string.streak_reset_done), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.reset_streak), color = p.dangerForeground) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetStreak = false }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Export handlers. With the optional password on (issue #405) the
    // file is an encrypted container: octet-stream MIME + .enc suffix,
    // so SAF does not append a plain extension to the chosen name.
    fun handleExport(uri: android.net.Uri?, full: Boolean) {
        if (uri == null) {
            exportBusy = false
            pendingExportEncrypted = false
            return
        }
        val encrypted = pendingExportEncrypted
        pendingExportEncrypted = false
        if (encrypted && exportPassword.isEmpty()) {
            // Rotation cleared the in-memory password while the picker
            // was open: never write plain data under an .enc name.
            exportBusy = false
            Toast.makeText(
                context,
                resources.getString(R.string.backup_password_retry),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val password = if (encrypted) exportPassword.toCharArray() else null
        // Holder-owned job: closing the sheet no longer cancels the
        // export; the global banner keeps it visible (issue #535).
        exportBusy = false
        vm.startBackupExport(context, uri, full, password) { result ->
            result.onSuccess { count ->
                Toast.makeText(
                    context,
                    context.getString(
                        if (full) R.string.backup_success_zip else R.string.backup_success,
                        count
                    ),
                    Toast.LENGTH_LONG
                ).show()
                onDismiss()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.backup_failed, err.localizedMessage ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> handleExport(uri, full = false) }

    val exportEncryptedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> handleExport(uri, full = false) }

    // Full backup launcher (.zip: data + images in one file)
    val exportZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> handleExport(uri, full = true) }

    val exportZipEncryptedLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> handleExport(uri, full = true) }

    fun launchExport(full: Boolean) {
        exportBusy = true
        pendingExportEncrypted = exportPasswordEnabled
        // Locale.US: backup names keep ASCII digits in every locale.
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = if (full) "seriee_backup_all_$timeStamp" else "seriee_backup_$timeStamp"
        val plainName = if (full) "$base.zip" else "$base.json"
        when {
            exportPasswordEnabled && full ->
                exportZipEncryptedLauncher.launch("$plainName.enc")
            exportPasswordEnabled -> exportEncryptedLauncher.launch("$plainName.enc")
            full -> exportZipLauncher.launch(plainName)
            else -> exportLauncher.launch(plainName)
        }
    }

    // Vetro P3d: export the collection as a PDF document. Rendering
    // reports page/title progress and the job is cancellable from the
    // sheet (loading audit A14).
    val pdfExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) exportBusy = false
        if (uri != null) {
            pdfProgress = null
            pdfJob = coroutineScope.launch {
                try {
                    writeCollectionPdf(
                        context, uri, vm.items, pdfPendingScope
                    ) { progress -> pdfProgress = progress }
                        .onSuccess { count ->
                            Toast.makeText(context, context.getString(R.string.pdf_export_success, count), Toast.LENGTH_LONG).show()
                        }.onFailure { err ->
                            Toast.makeText(context, context.getString(R.string.pdf_export_failed, err.localizedMessage ?: ""), Toast.LENGTH_LONG).show()
                        }
                } catch (error: CancellationException) {
                    Toast.makeText(context, pdfCancelledText, Toast.LENGTH_LONG).show()
                    throw error
                } finally {
                    exportBusy = false
                    pdfProgress = null
                    pdfJob = null
                }
            }
        }
    }

    // PDF catalog scope picker (issue #454).
    pdfScopeAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pdfScopeAction = null },
            containerColor = p.surface,
            title = { Text(stringResource(R.string.pdf_scope_title), color = p.text) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    pdfScopeOptions(vm.items).forEach { (scope, count) ->
                        val label = when (scope) {
                            PdfCatalogScope.All -> stringResource(R.string.pdf_scope_all)
                            is PdfCatalogScope.Status -> stringResource(scope.status.labelRes)
                            is PdfCatalogScope.CustomList -> scope.name
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    pdfScopeAction = null
                                    exportBusy = true
                                    if (action == "export") {
                                        pdfPendingScope = scope
                                        val timeStamp = SimpleDateFormat(
                                            "yyyyMMdd_HHmmss", Locale.getDefault()
                                        ).format(Date())
                                        pdfExportLauncher.launch(
                                            "seriee_collection_$timeStamp.pdf"
                                        )
                                    } else {
                                        val items = vm.items
                                        pdfProgress = null
                                        pdfJob = coroutineScope.launch {
                                            try {
                                                shareCollectionPdf(
                                                    context, items, scope
                                                ) { progress ->
                                                    pdfProgress = progress
                                                }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        resources.getString(
                                                            R.string.pdf_export_failed,
                                                            err.localizedMessage ?: ""
                                                        ),
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            } catch (error: CancellationException) {
                                                Toast.makeText(
                                                    context, pdfCancelledText,
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                throw error
                                            } finally {
                                                exportBusy = false
                                                pdfProgress = null
                                                pdfJob = null
                                            }
                                        }
                                    }
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                label,
                                fontSize = 14.sp,
                                color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                stringResource(R.string.pdf_item_count, count),
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pdfScopeAction = null }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Issue #118: export the collection as a CSV spreadsheet. Building and
    // writing run on Dispatchers.IO inside writeCollectionCsv (issue #196);
    // the launcher callback itself stays on the main thread.
    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) exportBusy = false
        if (uri != null) {
            val items = vm.items
            coroutineScope.launch {
                try {
                writeCollectionCsv(context, uri, items).onSuccess { count ->
                    Toast.makeText(context, context.getString(R.string.csv_export_success, count), Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(context, context.getString(R.string.csv_export_failed, err.localizedMessage ?: ""), Toast.LENGTH_LONG).show()
                }
                } finally { exportBusy = false }
            }
        }
    }

    // F2: folder picker for automatic backups
    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            // Honest failure (issue #294): without the persistable grant the
            // folder is unusable after restart, so do not save it, do not
            // enable, and do not toast success.
            val granted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (!granted) {
                Toast.makeText(context, context.getString(R.string.auto_backup_folder_permission_failed), Toast.LENGTH_LONG).show()
            } else {
                vm.setAutoBackupFolder(uri.toString())
                vm.updateAutoBackupEnabled(true)
                Toast.makeText(context, context.getString(R.string.auto_backup_enabled_toast), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Captured in composition so the async result callback does not query
    // resources through LocalContext (lint LocalContextGetResourceValueCall);
    // sentinel counts are swapped for the real ones in the callback.
    val mergeConflictSummaryTemplate = stringResource(
        R.string.restore_merge_conflict_summary, 111111, 222222
    )

    fun runImport(
        uri: android.net.Uri,
        replace: Boolean,
        password: CharArray? = null
    ) {
        vm.importBackup(context, uri, replace = replace, password = password) { result ->
            result.onSuccess { outcome ->
                val base = if (outcome.skippedTotal > 0) {
                    context.getString(R.string.restore_success_with_skipped, outcome.restoredCount, outcome.skippedTotal)
                } else {
                    context.getString(R.string.restore_success, outcome.restoredCount)
                }
                // Merge conflict summary (#387): say when deletions were
                // honoured, and when values from a pre-tombstone backup
                // were kept because a deletion could not be proven.
                val withConflicts = if (outcome.deletionsKept > 0 || outcome.ambiguousKept > 0) {
                    base + " " + mergeConflictSummaryTemplate
                        .replace("111111", outcome.deletionsKept.toString())
                        .replace("222222", outcome.ambiguousKept.toString())
                } else base
                // Data landed but a post-commit step (theme/settings)
                // failed: success, with the warning said out loud.
                val message = if (vm.restorePostCommitWarning) {
                    withConflicts + " " + context.getString(
                        R.string.restore_success_with_warning
                    )
                } else withConflicts
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                onDismiss()
            }.onFailure { err ->
                Toast.makeText(context, context.getString(R.string.restore_failed, err.localizedMessage ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    // Import launcher. Merge runs straight away; Replace first reads the
    // incoming title count and asks for confirmation (issue #291) — a
    // wrong tap in the picker must never wipe the library unannounced.
    // Encrypted backups (issue #405) ask for their password first, in
    // both modes; the password is kept in memory only across the
    // replace preview so it is typed once.
    fun proceedImport(uri: android.net.Uri, replace: Boolean) {
        if (!replace) {
            runImport(uri, replace = false, password = pendingRestorePassword?.copyOf())
            pendingRestorePassword?.fill('\u0000')
            pendingRestorePassword = null
        } else {
            // Holder-owned preview with busy status + cancel (audit
            // A2); success lands in vm.pendingReplacePreview so it
            // survives the sheet closing during the preview.
            vm.startPreviewBackupTitleCount(
                context, uri, pendingRestorePassword?.copyOf()
            ) { err ->
                pendingRestorePassword?.fill('\u0000')
                pendingRestorePassword = null
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.restore_failed, err.localizedMessage ?: ""
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.startEncryptedCheck(context, uri) { encrypted ->
                if (encrypted) {
                    restorePassword = ""
                    pendingPasswordReplace = replaceMode
                    pendingPasswordUri = uri.toString()
                } else {
                    proceedImport(uri, replace = replaceMode)
                }
            }
        }
    }

    // Consume a finished Replace preview (also after reopening the
    // sheet while it was running) into the confirmation dialog state.
    val pendingPreview = vm.pendingReplacePreview
    LaunchedEffect(pendingPreview) {
        if (pendingPreview != null) {
            vm.consumePendingReplacePreview()?.let { (uri, count) ->
                pendingReplaceUri = uri
                pendingReplaceCount = count
            }
        }
    }

    fun sectionCardModifier(): Modifier = if (p.isNeoBrutalist) {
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
    }

    ModalBottomSheet(
        // While a PDF renders, dismissal is refused: the explicit
        // Cancel button is the way out, not a silent swipe (A14).
        onDismissRequest = { if (pdfJob == null) onDismiss() },
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target ->
                target != androidx.compose.material3.SheetValue.Hidden ||
                    pdfJob == null
            }
        ),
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
                                Icons.Filled.Storage,
                                contentDescription = null,
                                tint = NeoBrutalistColors.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Filled.Storage,
                            contentDescription = null,
                            tint = p.primaryForeground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.backup_restore),
                        fontSize = 20.sp,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = onDismiss,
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
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = p.muted)
                        }
                    }
                }

                // Info banner
                val bannerModifier = if (p.isNeoBrutalist) {
                    Modifier
                        .fillMaxWidth()
                        .neoBrutalist(
                            backgroundColor = NeoBrutalistColors.SkyBlue,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.dp,
                            shadowOffset = 3.dp,
                            cornerRadius = 8.dp
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.chip)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                }
                Row(
                    modifier = bannerModifier,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.current_data, vm.items.size),
                        fontSize = 12.sp,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (vm.streakDays > 0) stringResource(R.string.streak_days, vm.streakDays)
                        else stringResource(R.string.best_streak, vm.bestStreak),
                        fontSize = 11.sp,
                        fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.Normal,
                        color = if (p.isNeoBrutalist) NeoBrutalistColors.Black else p.muted
                    )
                    if (vm.streakDays > 0 || vm.bestStreak > 0) {
                        Spacer(Modifier.width(8.dp))
                        if (p.isNeoBrutalist) {
                            NeoBrutalistBox(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = { confirmResetStreak = true },
                                role = Role.Button,
                                backgroundColor = NeoBrutalistColors.CoralRed,
                                borderColor = p.border,
                                shadowColor = NeoBrutalistColors.Black,
                                borderWidth = 1.5.dp,
                                shadowOffset = 2.dp,
                                cornerRadius = 6.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    stringResource(R.string.reset_streak),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        } else {
                            Text(
                                stringResource(R.string.reset_streak),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.dangerForeground,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { confirmResetStreak = true }
                                    .padding(horizontal = 8.dp, vertical = 12.dp)
                            )
                        }
                    }
                }

                // Shared process status (issue #535): steps, percent
                // when a total is known, safe cancel.
                processStatus?.let { status ->
                    ProcessStatusCard(
                        state = status,
                        onCancel = { vm.cancelProcess() },
                    )
                }

                // Section 1: Backup / Export
                Column(
                    modifier = sectionCardModifier(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.FileDownload,
                            contentDescription = null,
                            tint = if (p.isNeoBrutalist) p.text else p.primaryForeground,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.backup_to_json_title),
                            fontSize = 15.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text
                        )
                    }

                    Text(
                        stringResource(R.string.backup_to_json_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )

                    // Optional password encryption (issue #405): applies
                    // to both the JSON and the full ZIP backup below.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.backup_password_title),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        val passwordLabel = stringResource(R.string.backup_password_title)
                        Switch(
                            checked = exportPasswordEnabled,
                            onCheckedChange = { exportPasswordEnabled = it },
                            modifier = Modifier.semantics {
                                contentDescription = passwordLabel
                            }
                        )
                    }
                    if (exportPasswordEnabled) {
                        Text(
                            stringResource(R.string.backup_password_desc),
                            fontSize = 12.sp,
                            color = p.muted,
                            lineHeight = 17.sp
                        )
                        BackupPasswordFields(
                            password = exportPassword,
                            onPasswordChange = { exportPassword = it },
                            confirm = exportPasswordConfirm,
                            onConfirmChange = { exportPasswordConfirm = it }
                        )
                    }

                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = { launchExport(full = false) },
                            enabled = !backupBusy && exportPasswordValid,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.Yellow,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.FileDownload,
                                    contentDescription = null,
                                    tint = NeoBrutalistColors.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.save_backup_file),
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.primary)
                                .alpha(if (backupBusy || !exportPasswordValid) 0.45f else 1f)
                                .clickable(
                                    enabled = !backupBusy && exportPasswordValid,
                                    role = Role.Button
                                ) { launchExport(full = false) }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.FileDownload,
                                contentDescription = null,
                                tint = p.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.save_backup_file),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.onPrimary
                            )
                        }
                    }
                    // Full backup (.zip): same data plus all images, in one file.
                    Text(
                        stringResource(R.string.backup_full_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    BackupActionButton(
                        text = stringResource(R.string.backup_all_button),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !backupBusy && exportPasswordValid
                    ) { launchExport(full = true) }
                    // Vetro P3d: PDF export of the collection, beside JSON backup.
                    Text(
                        stringResource(R.string.export_pdf_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackupActionButton(
                            text = stringResource(R.string.export_pdf_button),
                            modifier = Modifier.weight(1f),
                            enabled = !backupBusy
                        ) {
                            pdfScopeAction = "export"
                        }
                        BackupActionButton(
                            text = stringResource(R.string.share_pdf_button),
                            modifier = Modifier.weight(1f),
                            enabled = !backupBusy
                        ) {
                            pdfScopeAction = "share"
                        }
                    }
                    if (pdfJob != null) {
                        val progress = pdfProgress
                        LoadingProgressCard {
                            Text(
                                stringResource(R.string.pdf_exporting),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                            LoadingProgressBar(
                                fraction = progress?.fraction
                            )
                            Text(
                                if (progress == null ||
                                    progress.pagesTotal == 0
                                ) {
                                    stringResource(
                                        R.string.pdf_export_preparing
                                    )
                                } else {
                                    stringResource(
                                        R.string.pdf_export_progress,
                                        progress.pagesDone,
                                        progress.pagesTotal,
                                        progress.titlesDone,
                                        progress.titlesTotal,
                                        progress.percent
                                    )
                                },
                                fontSize = 11.sp,
                                color = p.muted,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                            BackupActionButton(
                                text = stringResource(R.string.cancel),
                                modifier = Modifier.fillMaxWidth()
                            ) { pdfJob?.cancel() }
                        }
                    }
                    // Issue #118: CSV export of the collection, beside the PDF export.
                    Text(
                        stringResource(R.string.export_csv_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackupActionButton(
                            text = stringResource(R.string.export_csv_button),
                            modifier = Modifier.weight(1f),
                            enabled = !backupBusy
                        ) {
                            exportBusy = true
                            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                            csvExportLauncher.launch("seriee_collection_$timeStamp.csv")
                        }
                        BackupActionButton(
                            text = stringResource(R.string.share_csv_button),
                            modifier = Modifier.weight(1f),
                            enabled = !backupBusy
                        ) {
                            // File rendering is on Dispatchers.IO inside
                            // shareCollectionCsv (issue #196).
                            exportBusy = true
                            val items = vm.items
                            coroutineScope.launch {
                                try {
                                    shareCollectionCsv(context, items).onFailure { err ->
                                        Toast.makeText(context, resources.getString(R.string.csv_export_failed, err.localizedMessage ?: ""), Toast.LENGTH_LONG).show()
                                    }
                                } finally { exportBusy = false }
                            }
                        }
                    }
                }

                // F2: Automatic backup
                Column(
                    modifier = sectionCardModifier(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.auto_backup_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.weight(1f)
                        )
                        val autoBackupLabel = stringResource(R.string.auto_backup_title)
                        Switch(
                            checked = vm.autoBackupEnabled,
                            onCheckedChange = { wanted ->
                                if (wanted && vm.autoBackupFolderUri.isBlank()) {
                                    // No folder yet: picking one is the
                                    // enable step (issue #294).
                                    Toast.makeText(context, chooseFolderFirstText, Toast.LENGTH_SHORT).show()
                                    autoBackupFolderLauncher.launch(null)
                                } else {
                                    vm.updateAutoBackupEnabled(wanted)
                                }
                            },
                            modifier = Modifier.semantics { contentDescription = autoBackupLabel }
                        )
                    }
                    Text(
                        stringResource(R.string.auto_backup_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    val folderName = androidx.compose.runtime.remember(vm.autoBackupFolderUri) {
                        if (vm.autoBackupFolderUri.isBlank()) null
                        else runCatching {
                            androidx.documentfile.provider.DocumentFile.fromTreeUri(
                                context, android.net.Uri.parse(vm.autoBackupFolderUri)
                            )?.name
                        }.getOrNull()
                    }
                    Text(
                        when {
                            vm.autoBackupFolderUri.isBlank() ->
                                stringResource(R.string.auto_backup_folder_unset)
                            folderName != null ->
                                stringResource(R.string.auto_backup_folder_named, folderName)
                            else -> stringResource(R.string.auto_backup_folder_set)
                        },
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    if (vm.autoBackupJsonOnlyFallback) {
                        Text(
                            stringResource(R.string.auto_backup_json_only_fallback),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.dangerForeground,
                            lineHeight = 17.sp
                        )
                    }
                    if (AutoBackupRules.shouldSurfaceFailure(vm.autoBackupFailureCount)) {
                        Text(
                            stringResource(R.string.auto_backup_failing),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.dangerForeground,
                            lineHeight = 17.sp
                        )
                    }
                    BackupActionButton(
                        text = stringResource(R.string.auto_backup_pick_folder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        autoBackupFolderLauncher.launch(null)
                    }
                    if (vm.autoBackupFolderUri.isNotBlank()) {
                        BackupActionButton(
                            text = stringResource(R.string.auto_backup_detach_folder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            runCatching {
                                context.contentResolver.releasePersistableUriPermission(
                                    android.net.Uri.parse(vm.autoBackupFolderUri),
                                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                )
                            }
                            vm.clearAutoBackupFolder()
                        }
                    }
                    // Optional auto-backup encryption (issue #405).
                    Text(
                        stringResource(R.string.auto_backup_password_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    Text(
                        stringResource(
                            if (vm.autoBackupPasswordSet) {
                                R.string.auto_backup_password_desc_on
                            } else {
                                R.string.auto_backup_password_desc_off
                            }
                        ),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackupActionButton(
                            text = stringResource(
                                if (vm.autoBackupPasswordSet) {
                                    R.string.auto_backup_password_change
                                } else {
                                    R.string.auto_backup_password_set
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            autoPassword = ""
                            autoPasswordConfirm = ""
                            showAutoPasswordDialog = true
                        }
                        if (vm.autoBackupPasswordSet) {
                            BackupActionButton(
                                text = stringResource(R.string.auto_backup_password_remove),
                                modifier = Modifier.weight(1f)
                            ) {
                                vm.setAutoBackupPassword(null)
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.auto_backup_password_removed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    if (vm.autoBackupEnabled) {
                        Text(
                            stringResource(R.string.auto_backup_interval_title),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AutoBackupInterval.entries.forEach { option ->
                                val isSelected = option == vm.autoBackupInterval
                                val chipShape = RoundedCornerShape(10.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(chipShape)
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
                                            chipShape
                                        )
                                        .selectable(
                                            selected = isSelected,
                                            role = Role.RadioButton
                                        ) { vm.updateAutoBackupInterval(option) }
                                        .heightIn(min = 48.dp)
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        stringResource(option.labelRes),
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isSelected && p.isNeoBrutalist -> NeoBrutalistColors.Black
                                            isSelected -> p.foregroundOnTint(p.accent, p.accentSoft.alpha)
                                            else -> p.text
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Restore / Import
                Column(
                    modifier = sectionCardModifier(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.FileUpload,
                            contentDescription = null,
                            tint = if (p.isNeoBrutalist) p.text else p.successForeground,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.restore_from_json),
                            fontSize = 15.sp,
                            fontWeight = if (p.isNeoBrutalist) FontWeight.ExtraBold else FontWeight.Bold,
                            color = p.text
                        )
                    }

                    Text(
                        stringResource(R.string.restore_description),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )

                    // Mode Selection: Merge vs Replace
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 10.dp))
                            .background(p.chip)
                            .then(
                                if (p.isNeoBrutalist) {
                                    Modifier.border(2.dp, p.border, RoundedCornerShape(8.dp))
                                } else {
                                    Modifier
                                }
                            )
                            .selectableGroup()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            stringResource(R.string.restore_method),
                            fontSize = 11.sp,
                            fontFamily = if (p.isNeoBrutalist || p.isCyber) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (p.isNeoBrutalist) {
                                        Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (!replaceMode) NeoBrutalistColors.Yellow else p.surface)
                                            .border(2.dp, p.border, RoundedCornerShape(6.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .heightIn(min = 48.dp)
                                .selectable(selected = !replaceMode, role = Role.RadioButton) { vm.setRestoreReplaceMode(false) }
                                .padding(horizontal = if (p.isNeoBrutalist) 8.dp else 0.dp, vertical = if (p.isNeoBrutalist) 8.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (!replaceMode) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = when {
                                    p.isNeoBrutalist && !replaceMode -> NeoBrutalistColors.Black
                                    !replaceMode -> p.primaryForeground
                                    else -> p.muted
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    stringResource(R.string.merge_data),
                                    fontSize = 12.sp,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (p.isNeoBrutalist && !replaceMode) NeoBrutalistColors.Black else p.text
                                )
                                Text(
                                    stringResource(R.string.merge_data_desc),
                                    fontSize = 10.sp,
                                    color = if (p.isNeoBrutalist && !replaceMode) NeoBrutalistColors.Black else p.muted
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (p.isNeoBrutalist) {
                                        Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (replaceMode) NeoBrutalistColors.CoralRed else p.surface)
                                            .border(2.dp, p.border, RoundedCornerShape(6.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .heightIn(min = 48.dp)
                                .selectable(selected = replaceMode, role = Role.RadioButton) { vm.setRestoreReplaceMode(true) }
                                .padding(horizontal = if (p.isNeoBrutalist) 8.dp else 0.dp, vertical = if (p.isNeoBrutalist) 8.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (replaceMode) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = when {
                                    p.isNeoBrutalist && replaceMode -> NeoBrutalistColors.Black
                                    replaceMode -> p.warningForeground
                                    else -> p.muted
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    stringResource(R.string.replace_data),
                                    fontSize = 12.sp,
                                    fontWeight = if (p.isNeoBrutalist) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (p.isNeoBrutalist && replaceMode) NeoBrutalistColors.Black else p.text
                                )
                                Text(
                                    stringResource(R.string.replace_data_desc),
                                    fontSize = 10.sp,
                                    color = if (p.isNeoBrutalist && replaceMode) NeoBrutalistColors.Black else p.muted
                                )
                            }
                        }
                    }

                    // The status card also lives here, next to the pick
                    // button: the sheet-top copy is off-screen when the
                    // user is scrolled to Restore, which made a running
                    // (or stuck) process invisible exactly where the
                    // "another restore is running" error appeared.
                    processStatus?.let { status ->
                        ProcessStatusCard(
                            state = status,
                            onCancel = { vm.cancelProcess() },
                        )
                    }

                    if (p.isNeoBrutalist) {
                        NeoBrutalistBox(
                            onClick = {
                                importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                            },
                            enabled = !backupBusy,
                            role = Role.Button,
                            backgroundColor = NeoBrutalistColors.Mint,
                            borderColor = p.border,
                            shadowColor = NeoBrutalistColors.Black,
                            borderWidth = 2.5.dp,
                            shadowOffset = 4.dp,
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.FileUpload,
                                    contentDescription = null,
                                    tint = NeoBrutalistColors.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.pick_backup_file),
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoBrutalistColors.Black
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.success)
                                .clickable(enabled = !backupBusy) {
                                    importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.FileUpload,
                                contentDescription = null,
                                tint = contrastOn(p.success),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.pick_backup_file),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = contrastOn(p.success)
                            )
                        }
                    }
                }

            }
        }
}
    }

    val pendingUri = pendingReplaceUri
    val pendingCount = pendingReplaceCount
    if (pendingUri != null && pendingCount != null) {
        AlertDialog(
            onDismissRequest = {
                pendingReplaceUri = null
                pendingReplaceCount = null
                pendingRestorePassword?.fill('\u0000')
                pendingRestorePassword = null
            },
            title = { Text(stringResource(R.string.restore_replace_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.restore_replace_confirm_message,
                        vm.items.size,
                        pendingCount
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingReplaceUri = null
                    pendingReplaceCount = null
                    runImport(
                        android.net.Uri.parse(pendingUri),
                        replace = true,
                        password = pendingRestorePassword?.copyOf()
                    )
                    pendingRestorePassword?.fill('\u0000')
                    pendingRestorePassword = null
                }) {
                    Text(
                        stringResource(R.string.restore_replace_confirm),
                        color = p.dangerForeground
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingReplaceUri = null
                    pendingReplaceCount = null
                    pendingRestorePassword?.fill('\u0000')
                    pendingRestorePassword = null
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Password prompt for an encrypted restore (issue #405).
    val passwordUri = pendingPasswordUri
    if (passwordUri != null) {
        AlertDialog(
            onDismissRequest = {
                pendingPasswordUri = null
                restorePassword = ""
            },
            containerColor = p.surface,
            title = {
                Text(
                    stringResource(R.string.backup_password_restore_title),
                    color = p.text
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.backup_password_restore_desc),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    SField(
                        value = restorePassword,
                        onChange = { restorePassword = it },
                        placeholder = stringResource(R.string.backup_password_label),
                        label = stringResource(R.string.backup_password_label),
                        keyboardType = KeyboardType.Password,
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = restorePassword.isNotEmpty(),
                    onClick = {
                        pendingRestorePassword = restorePassword.toCharArray()
                        restorePassword = ""
                        pendingPasswordUri = null
                        proceedImport(
                            android.net.Uri.parse(passwordUri),
                            replace = pendingPasswordReplace
                        )
                    }
                ) {
                    Text(
                        stringResource(R.string.backup_password_restore_confirm),
                        color = p.primaryForeground
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingPasswordUri = null
                    restorePassword = ""
                }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }

    // Set/change the auto-backup password (issue #405).
    if (showAutoPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showAutoPasswordDialog = false },
            containerColor = p.surface,
            title = {
                Text(
                    stringResource(R.string.auto_backup_password_title),
                    color = p.text
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.auto_backup_password_desc_off),
                        fontSize = 12.sp,
                        color = p.muted,
                        lineHeight = 17.sp
                    )
                    BackupPasswordFields(
                        password = autoPassword,
                        onPasswordChange = { autoPassword = it },
                        confirm = autoPasswordConfirm,
                        onConfirmChange = { autoPasswordConfirm = it }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = backupPasswordValid(true, autoPassword, autoPasswordConfirm),
                    onClick = {
                        vm.setAutoBackupPassword(autoPassword)
                        autoPassword = ""
                        autoPasswordConfirm = ""
                        showAutoPasswordDialog = false
                        Toast.makeText(
                            context,
                            resources.getString(R.string.auto_backup_password_saved),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(
                        stringResource(R.string.auto_backup_password_set),
                        color = p.primaryForeground
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoPasswordDialog = false }) {
                    Text(stringResource(R.string.cancel), color = p.muted)
                }
            }
        )
    }
}
