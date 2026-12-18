package com.seriee.app.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.QrMigration
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MigrationStep {
    Choose, Receive, ReceiveApply, Scan, SendConfirm, Transferring, Done, Failed
}

/** Socket/file handles so cancel + dispose can stop blocking IO. */
private class MigrationSession {
    @Volatile var server: ServerSocket? = null
    @Volatile var client: Socket? = null
    @Volatile var tempFile: File? = null
    @Volatile var cancelled: Boolean = false

    fun closeSockets() {
        runCatching { server?.close() }
        runCatching { client?.close() }
        server = null
        client = null
    }

    fun cleanup() {
        closeSockets()
        tempFile?.delete()
        tempFile = null
    }
}

private fun formatMigrationSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * Offline phone-to-phone migration (issue #503): receiver shows a QR
 * pairing code, sender scans it, both compare the 6-digit code, and the
 * existing password-encrypted full backup travels over the local
 * network. Merge/replace reuses the normal restore path, so tombstones,
 * settings snapshot and staging safety all behave exactly like a file
 * restore. API keys stay in the device SecretStore, as with backups.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrMigrationDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember { MigrationSession() }

    var step by remember { mutableStateOf(MigrationStep.Choose) }
    var pairing by remember { mutableStateOf<QrMigration.Pairing?>(null) }
    var scanned by remember { mutableStateOf<QrMigration.Pairing?>(null) }
    var receiveGeneration by remember { mutableIntStateOf(0) }
    var receivedBytes by remember { mutableStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var transferringIsSend by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var applyMode by remember { mutableStateOf(QrMigration.ApplyMode.Merge) }
    var applying by remember { mutableStateOf(false) }
    // Secrets: plain remember only, never saved-instance-state.
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var applyPassword by remember { mutableStateOf("") }
    var transferJob by remember { mutableStateOf<Job?>(null) }

    val failedText = stringResource(R.string.migration_failed)
    val expiredText = stringResource(R.string.migration_expired)
    val noNetworkText = stringResource(R.string.migration_no_network)
    val cancelledText = stringResource(R.string.migration_cancelled)

    fun fail(message: String) {
        errorText = message
        step = MigrationStep.Failed
    }

    fun cancelAndDismiss() {
        session.cancelled = true
        transferJob?.cancel()
        session.cleanup()
        onDismiss()
    }

    DisposableEffect(Unit) {
        onDispose {
            session.cancelled = true
            session.cleanup()
        }
    }

    // Receiver listener: one pairing per generation, regenerated on ask.
    LaunchedEffect(step, receiveGeneration) {
        if (step != MigrationStep.Receive) return@LaunchedEffect
        pairing = null
        progress = 0f
        val job = scope.launch(Dispatchers.IO) {
            var keepReceived = false
            try {
                val host = QrMigration.localAddress()
                    ?: throw QrMigration.MigrationException(noNetworkText)
                val server = ServerSocket(0)
                session.server = server
                val fresh = QrMigration.newPairing(
                    host, server.localPort, System.currentTimeMillis()
                )
                withContext(Dispatchers.Main) { pairing = fresh }
                server.soTimeout = QrMigration.PAIRING_TTL_MS.toInt()
                val destination = File.createTempFile(
                    "seriee-migration-", ".enc", context.cacheDir
                )
                session.tempFile = destination
                var lastPercent = -1
                val received = QrMigration.receivePayload(
                    server,
                    QrMigration.PairingGate(fresh.token, fresh.expiresAtMs),
                    destination
                ) { done, total ->
                    val percent = if (total > 0) {
                        (done * 100 / total).toInt()
                    } else 0
                    if (percent != lastPercent) {
                        lastPercent = percent
                        progress = percent / 100f
                    }
                }
                keepReceived = true
                withContext(Dispatchers.Main) {
                    receivedBytes = received
                    applyMode = QrMigration.ApplyMode.Merge
                    applyPassword = ""
                    step = MigrationStep.ReceiveApply
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: SocketTimeoutException) {
                if (!session.cancelled) {
                    withContext(Dispatchers.Main) { fail(expiredText) }
                }
            } catch (error: Throwable) {
                if (!session.cancelled) {
                    withContext(Dispatchers.Main) {
                        fail(error.message?.takeIf { it == noNetworkText }
                            ?: failedText)
                    }
                }
            } finally {
                runCatching { session.server?.close() }
                session.server = null
                // A failed or timed-out transfer leaves a useless partial
                // encrypted file; only a completed one is kept for apply.
                if (!keepReceived) {
                    session.tempFile?.delete()
                    session.tempFile = null
                }
            }
        }
        transferJob = job
    }

    fun startSend() {
        val target = scanned ?: return
        if (QrMigration.checkPassword(password, confirm) !=
            QrMigration.PasswordCheck.Ok
        ) return
        session.cancelled = false
        transferringIsSend = true
        progress = 0f
        step = MigrationStep.Transferring
        val sendPassword = password.toCharArray()
        password = ""
        confirm = ""
        transferJob = scope.launch {
            val temp = File.createTempFile(
                "seriee-migration-send-", ".enc", context.cacheDir
            )
            session.tempFile = temp
            try {
                val exported = vm.exportFullBackup(
                    context, Uri.fromFile(temp), sendPassword
                )
                exported.getOrThrow()
                withContext(Dispatchers.IO) {
                    var lastPercent = -1
                    QrMigration.sendPayload(
                        target, temp,
                        onSocket = { session.client = it }
                    ) { done, total ->
                        val percent = if (total > 0) {
                            (done * 100 / total).toInt()
                        } else 0
                        if (percent != lastPercent) {
                            lastPercent = percent
                            progress = percent / 100f
                        }
                    }
                }
                step = MigrationStep.Done
            } catch (error: CancellationException) {
                if (!session.cancelled) throw error
                fail(cancelledText)
            } catch (error: Throwable) {
                if (session.cancelled) fail(cancelledText) else fail(failedText)
            } finally {
                sendPassword.fill('\u0000')
                session.cleanup()
            }
        }
    }

    fun applyReceived() {
        val file = session.tempFile ?: return
        if (applyPassword.isEmpty() || applying) return
        applying = true
        errorText = null
        vm.importBackup(
            context,
            Uri.fromFile(file),
            applyMode.replace,
            applyPassword.toCharArray()
        ) { result ->
            applying = false
            applyPassword = ""
            result.fold(
                onSuccess = {
                    session.cleanup()
                    step = MigrationStep.Done
                },
                onFailure = { error ->
                    errorText = error.localizedMessage ?: failedText
                }
            )
        }
    }

    if (step == MigrationStep.Scan) {
        ThemeQrScanDialog(
            titleRes = R.string.migration_scan_title,
            hintRes = R.string.migration_scan_hint,
            invalidRes = R.string.migration_scan_invalid,
            extract = { raw ->
                QrMigration.decode(raw, System.currentTimeMillis())
                    ?.encode()
            },
            onCode = { code ->
                scanned = QrMigration.decode(code, System.currentTimeMillis())
                password = ""
                confirm = ""
                step = if (scanned != null) {
                    MigrationStep.SendConfirm
                } else {
                    MigrationStep.Failed
                }
                if (scanned == null) errorText = expiredText
            },
            onDismiss = { step = MigrationStep.Choose }
        )
        return
    }

    ModalBottomSheet(
        onDismissRequest = ::cancelAndDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(
            topStart = if (p.isNeoBrutalist) 8.dp else 28.dp,
            topEnd = if (p.isNeoBrutalist) 8.dp else 28.dp
        ),
        containerColor = if (p.isGlass) {
            p.surface.copy(alpha = if (p.isLight) 0.90f else 0.84f)
        } else {
            p.surface
        },
        tonalElevation = if (p.isNeoBrutalist) 0.dp
            else BottomSheetDefaults.Elevation,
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    stringResource(R.string.migration_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.text
                )
                Text(
                    stringResource(R.string.migration_desc),
                    fontSize = 13.sp,
                    color = p.muted
                )

                when (step) {
                    MigrationStep.Choose -> {
                        PrimaryButton(
                            text = stringResource(R.string.migration_receive),
                            onClick = {
                                session.cancelled = false
                                receiveGeneration++
                                step = MigrationStep.Receive
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            stringResource(R.string.migration_receive_desc),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                        SecondaryButton(
                            text = stringResource(R.string.migration_send),
                            onClick = { step = MigrationStep.Scan },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            stringResource(R.string.migration_send_desc),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                        Text(
                            stringResource(R.string.migration_excludes_keys),
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }

                    MigrationStep.Receive -> {
                        val current = pairing
                        if (current == null) {
                            Text(
                                stringResource(R.string.migration_waiting),
                                fontSize = 14.sp,
                                color = p.muted,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        } else {
                            val qr = remember(current) {
                                themeQrBitmap(current.encode())
                            }
                            if (qr != null) {
                                val qrDescription = stringResource(
                                    R.string.migration_qr_description
                                )
                                Image(
                                    bitmap = qr.asImageBitmap(),
                                    contentDescription = qrDescription,
                                    modifier = Modifier
                                        .size(240.dp)
                                        .align(Alignment.CenterHorizontally)
                                        .background(Color.White, RoundedCornerShape(16.dp))
                                        .padding(12.dp)
                                )
                            }
                            Text(
                                stringResource(R.string.migration_qr_hint),
                                fontSize = 13.sp,
                                color = p.muted
                            )
                            MigrationCodeBlock(current.confirmationCode())
                            if (progress > 0f) {
                                MigrationProgress(progress)
                            } else {
                                Text(
                                    stringResource(R.string.migration_waiting),
                                    fontSize = 13.sp,
                                    color = p.muted,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SecondaryButton(
                                text = stringResource(R.string.migration_new_code),
                                onClick = {
                                    session.closeSockets()
                                    session.tempFile?.delete()
                                    session.tempFile = null
                                    receiveGeneration++
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SecondaryButton(
                                text = stringResource(R.string.cancel),
                                onClick = {
                                    session.cancelled = true
                                    transferJob?.cancel()
                                    session.cleanup()
                                    step = MigrationStep.Choose
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    MigrationStep.SendConfirm -> {
                        val target = scanned
                        if (target != null) {
                            MigrationCodeBlock(target.confirmationCode())
                        }
                        Text(
                            stringResource(R.string.migration_includes),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        Text(
                            stringResource(R.string.migration_password_desc),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        SField(
                            value = password,
                            onChange = { password = it },
                            placeholder = stringResource(
                                R.string.backup_password_label
                            ),
                            label = stringResource(R.string.backup_password_label),
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        SField(
                            value = confirm,
                            onChange = { confirm = it },
                            placeholder = stringResource(
                                R.string.backup_password_confirm_label
                            ),
                            label = stringResource(
                                R.string.backup_password_confirm_label
                            ),
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        when (QrMigration.checkPassword(password, confirm)) {
                            QrMigration.PasswordCheck.TooShort ->
                                if (password.isNotEmpty()) Text(
                                    stringResource(
                                        R.string.backup_password_too_short
                                    ),
                                    fontSize = 12.sp,
                                    color = p.dangerForeground
                                )
                            QrMigration.PasswordCheck.Mismatch ->
                                if (confirm.isNotEmpty()) Text(
                                    stringResource(
                                        R.string.backup_password_mismatch
                                    ),
                                    fontSize = 12.sp,
                                    color = p.dangerForeground
                                )
                            QrMigration.PasswordCheck.Ok -> Unit
                        }
                        PrimaryButton(
                            text = stringResource(R.string.migration_send_now),
                            onClick = ::startSend,
                            enabled = QrMigration.checkPassword(
                                password, confirm
                            ) == QrMigration.PasswordCheck.Ok,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = { step = MigrationStep.Choose },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    MigrationStep.Transferring -> {
                        Text(
                            stringResource(
                                if (transferringIsSend) {
                                    R.string.migration_sending
                                } else {
                                    R.string.migration_receiving
                                }
                            ),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                        MigrationProgress(progress)
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                session.cancelled = true
                                transferJob?.cancel()
                                session.cleanup()
                                fail(cancelledText)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    MigrationStep.ReceiveApply -> {
                        Text(
                            stringResource(R.string.migration_received_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                        Text(
                            stringResource(
                                R.string.migration_received_desc,
                                formatMigrationSize(receivedBytes)
                            ),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        SField(
                            value = applyPassword,
                            onChange = { applyPassword = it },
                            placeholder = stringResource(
                                R.string.backup_password_label
                            ),
                            label = stringResource(R.string.backup_password_label),
                            keyboardType = KeyboardType.Password,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        if (errorText != null) {
                            Text(
                                errorText.orEmpty(),
                                fontSize = 13.sp,
                                color = p.dangerForeground,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        }
                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioCard(
                                title = stringResource(R.string.migration_merge),
                                subtitle = stringResource(
                                    R.string.migration_merge_desc
                                ),
                                selected = applyMode ==
                                    QrMigration.ApplyMode.Merge,
                                onClick = {
                                    applyMode = QrMigration.ApplyMode.Merge
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            RadioCard(
                                title = stringResource(R.string.migration_replace),
                                subtitle = stringResource(
                                    R.string.migration_replace_desc
                                ),
                                selected = applyMode ==
                                    QrMigration.ApplyMode.Replace,
                                onClick = {
                                    applyMode = QrMigration.ApplyMode.Replace
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        PrimaryButton(
                            text = stringResource(
                                if (applying) R.string.migration_applying
                                else R.string.migration_apply
                            ),
                            onClick = ::applyReceived,
                            enabled = applyPassword.isNotEmpty() && !applying,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                session.cleanup()
                                step = MigrationStep.Choose
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    MigrationStep.Done -> {
                        Text(
                            stringResource(R.string.migration_done),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                        Text(
                            stringResource(R.string.migration_done_desc),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        PrimaryButton(
                            text = stringResource(R.string.close),
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Scan renders as its own full-screen dialog above.
                    MigrationStep.Scan -> Unit

                    MigrationStep.Failed -> {
                        Text(
                            errorText ?: failedText,
                            fontSize = 14.sp,
                            color = p.dangerForeground,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                        PrimaryButton(
                            text = stringResource(R.string.migration_retry),
                            onClick = {
                                session.cleanup()
                                session.cancelled = false
                                errorText = null
                                step = MigrationStep.Choose
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        SecondaryButton(
                            text = stringResource(R.string.close),
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
}
    }
}

@Composable
private fun MigrationCodeBlock(code: String) {
    val p = LocalPalette.current
    val description = stringResource(R.string.migration_code_label, code)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.card, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(R.string.migration_code_same),
            fontSize = 12.sp,
            color = p.muted
        )
        Text(
            code,
            fontSize = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.text
        )
    }
}

@Composable
private fun MigrationProgress(progress: Float) {
    val p = LocalPalette.current
    val percent = (progress * 100).toInt().coerceIn(0, 100)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = p.primary,
            trackColor = p.chip
        )
        Text(
            stringResource(R.string.migration_progress, percent),
            fontSize = 13.sp,
            color = p.muted,
            modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
            }
        )
    }
}
