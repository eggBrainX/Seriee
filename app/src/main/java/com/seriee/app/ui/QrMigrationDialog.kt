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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.seriee.app.data.MigrationSendPhase
import com.seriee.app.data.QrMigration
import com.seriee.app.data.TransferProgress
import com.seriee.app.data.TransferRateTracker
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class MigrationStep {
    Choose, Receive, ReceiveApply, Scan, SendConfirm, Transferring, Done, Failed
}

/**
 * One migration attempt's handles. Every generation (new QR code, send,
 * retry) gets its own session, so a stale job can only ever close or
 * delete its own sockets/files — never the current generation's — and
 * its callbacks are ignored once it is no longer current. Cancel
 * closes the listener AND the accepted peer socket, so blocking IO
 * stops immediately instead of running to completion behind the UI.
 */
internal class MigrationSession {
    @Volatile var server: ServerSocket? = null
    @Volatile var accepted: Socket? = null
    @Volatile var client: Socket? = null
    @Volatile var tempFile: File? = null
    @Volatile var cancelled: Boolean = false
    @Volatile var applying: Boolean = false
    @Volatile var confirmLatch: CountDownLatch? = null
    @Volatile var enteredCode: String? = null

    fun closeSockets() {
        runCatching { server?.close() }
        runCatching { accepted?.close() }
        runCatching { client?.close() }
        // Release a receiver job blocked waiting for the typed code.
        confirmLatch?.countDown()
    }

    fun requestCancel() {
        cancelled = true
        enteredCode = null
        closeSockets()
    }

    /**
     * Deletes this session's temp file. While an apply is reading it,
     * deletion is deferred to the apply callback — the file is never
     * pulled from under [SerieeViewModel.importBackup].
     */
    fun cleanupFiles() {
        if (applying) return
        tempFile?.delete()
        tempFile = null
    }
}

internal class MigrationSessionHolder {
    @Volatile var current: MigrationSession? = null

    fun newSession(): MigrationSession {
        current?.requestCancel()
        return MigrationSession().also { current = it }
    }

    fun isCurrent(session: MigrationSession): Boolean =
        current === session && !session.cancelled
}

/**
 * Migration session state owned by the ViewModel (hunt7 B): the whole
 * flow used to live in the dialog composition, so rotating the phone
 * or the app-lock gate disposing the sheet cancelled the transfer
 * session and dropped a committed apply's result. State and jobs now
 * survive both; only an explicit cancel/dismiss ends a session.
 * Secrets stay in memory only, never saved-instance-state.
 */
internal class MigrationUiState(
    val scope: kotlinx.coroutines.CoroutineScope,
) {
    val sessions = MigrationSessionHolder()

    var step by mutableStateOf(MigrationStep.Choose)
    var pairing by mutableStateOf<QrMigration.Pairing?>(null)
    var scanned by mutableStateOf<QrMigration.Pairing?>(null)
    var receiveGeneration by mutableIntStateOf(0)
    var receivedBytes by mutableStateOf(0L)
    var progress by mutableFloatStateOf(0f)
    var transferringIsSend by mutableStateOf(true)
    var sendPhase by mutableStateOf(MigrationSendPhase.Exporting)
    var sendTransfer by mutableStateOf<TransferProgress?>(null)
    var errorText by mutableStateOf<String?>(null)
    var applyMode by mutableStateOf(QrMigration.ApplyMode.Merge)
    var applying by mutableStateOf(false)
    var password by mutableStateOf("")
    var confirm by mutableStateOf("")
    var applyPassword by mutableStateOf("")
    var transferJob by mutableStateOf<Job?>(null)
    var awaitingConfirm by mutableStateOf(false)
    var confirmAttempt by mutableIntStateOf(1)
    var enteredCode by mutableStateOf("")
    var senderCode by mutableStateOf<String?>(null)
    var confirmRejected by mutableStateOf(false)
    var retryWaiting by mutableStateOf(false)
    var sendRetryUntilMs by mutableStateOf(0L)
    var failedWasSend by mutableStateOf(false)
    var nowTickMs by mutableStateOf(System.currentTimeMillis())

    /**
     * Receiver generation whose listener job already started: the
     * dialog's LaunchedEffect re-runs after rotation/recomposition,
     * and must not restart (and thereby cancel) the live listener.
     */
    var receiverStartedGeneration: Int = -1

    /** True while a transfer/apply owns the library and its files. */
    val busy: Boolean
        get() = applying || transferJob?.isActive == true ||
            step == MigrationStep.Receive ||
            step == MigrationStep.ReceiveApply ||
            step == MigrationStep.Transferring

    /**
     * An apply callback landed for [session]: always clear the
     * applying flags, even when a newer session superseded this one
     * (hunt8 C7). Clearing only on the current-session path left
     * [applying] stuck true forever — sheet undismissable,
     * [busy] (and backup blocking) permanent until process death.
     * No newer apply can be running instead: applyReceived refuses
     * to start while [applying] is true, and only this callback
     * clears it. Returns true when [session] is still current and
     * the result should be shown.
     */
    fun finishApply(session: MigrationSession): Boolean {
        session.applying = false
        applying = false
        return sessions.current === session
    }

    /** Back to a clean Choose after an explicit close. */
    fun resetToChoose() {
        step = MigrationStep.Choose
        pairing = null
        scanned = null
        progress = 0f
        errorText = null
        password = ""
        confirm = ""
        applyPassword = ""
        senderCode = null
        awaitingConfirm = false
        retryWaiting = false
        confirmRejected = false
        failedWasSend = false
        sendRetryUntilMs = 0L
        // Hunt8 C14: no stale secrets/state after close.
        enteredCode = ""
        confirmAttempt = 1
        transferJob = null
        applying = false
        receiverStartedGeneration = -1
        receivedBytes = 0L
        transferringIsSend = true
        sendPhase = MigrationSendPhase.Exporting
        sendTransfer = null
        applyMode = QrMigration.ApplyMode.Merge
    }
}

private fun formatMigrationCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs + 999) / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun formatMigrationSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** Rough time-left as m:ss (or h:mm:ss past an hour) for the ETA line. */
private fun formatMigrationEta(etaSeconds: Long): String {
    val seconds = etaSeconds.coerceAtLeast(0L)
    return if (seconds >= 3600) {
        "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    } else {
        "%d:%02d".format(seconds / 60, seconds % 60)
    }
}

/**
 * Offline phone-to-phone migration (issue #503): receiver shows a QR
 * pairing code, sender scans it, the receiving phone's operator types
 * the 6-digit session code shown on the sender, and the existing
 * password-encrypted full backup travels over the local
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
    // Session state + job scope live in the ViewModel (hunt7 B), so
    // rotation and the app-lock gate recompose this sheet over the
    // same live session instead of cancelling it.
    val m = vm.migrationState
    val scope = m.scope
    val sessions = m.sessions

    var step by m::step
    var pairing by m::pairing
    var scanned by m::scanned
    var receiveGeneration by m::receiveGeneration
    var receivedBytes by m::receivedBytes
    var progress by m::progress
    var transferringIsSend by m::transferringIsSend
    // Sender phase + transfer detail (loading audit A8): the export and
    // encrypt phases are indeterminate, only Sending has a real percent.
    var sendPhase by m::sendPhase
    var sendTransfer by m::sendTransfer
    var errorText by m::errorText
    var applyMode by m::applyMode
    var applying by m::applying
    var password by m::password
    var confirm by m::confirm
    var applyPassword by m::applyPassword
    var transferJob by m::transferJob
    var awaitingConfirm by m::awaitingConfirm
    var confirmAttempt by m::confirmAttempt
    var enteredCode by m::enteredCode
    var senderCode by m::senderCode
    var confirmRejected by m::confirmRejected
    var retryWaiting by m::retryWaiting
    var sendRetryUntilMs by m::sendRetryUntilMs
    var failedWasSend by m::failedWasSend
    var nowTickMs by m::nowTickMs

    val failedText = stringResource(R.string.migration_failed)
    val expiredText = stringResource(R.string.migration_expired)
    val noNetworkText = stringResource(R.string.migration_no_network)
    val cancelledText = stringResource(R.string.migration_cancelled)
    val busyText = stringResource(R.string.process_busy)

    fun fail(message: String) {
        errorText = message
        step = MigrationStep.Failed
    }

    fun cancelAndDismiss() {
        // An apply in flight owns the received file until its callback;
        // the sheet cannot be dismissed out from under it.
        if (applying) return
        sessions.current?.requestCancel()
        transferJob?.cancel()
        sessions.current?.cleanupFiles()
        m.resetToChoose()
        onDismiss()
    }

    fun closeAndReset() {
        // Done/Failed close also ends the session (hunt8 C14).
        if (!applying) {
            sessions.current?.requestCancel()
            sessions.current?.cleanupFiles()
            transferJob?.cancel()
        }
        m.resetToChoose()
        onDismiss()
    }

    // No DisposableEffect cancel (hunt7 B): leaving composition now
    // means rotation or the app-lock gate, neither of which may kill
    // the session. Explicit cancel/dismiss above is the only exit.

    // 1s tick for the pairing countdowns while they are on screen.
    LaunchedEffect(step) {
        if (step != MigrationStep.Receive &&
            step != MigrationStep.SendConfirm
        ) return@LaunchedEffect
        while (true) {
            nowTickMs = System.currentTimeMillis()
            delay(1000)
        }
    }

    // Receiver listener: one pairing per generation, regenerated on ask.
    LaunchedEffect(step, receiveGeneration) {
        if (step != MigrationStep.Receive) return@LaunchedEffect
        // Rotation/app-lock recomposes the sheet and re-runs this
        // effect over the same live listener: never restart it.
        if (m.receiverStartedGeneration == receiveGeneration) {
            return@LaunchedEffect
        }
        m.receiverStartedGeneration = receiveGeneration
        pairing = null
        progress = 0f
        awaitingConfirm = false
        retryWaiting = false
        enteredCode = ""
        val session = sessions.newSession()
        val job = scope.launch(Dispatchers.IO) {
            var keepReceived = false
            try {
                val host = QrMigration.localAddress()
                    ?: throw QrMigration.MigrationException(noNetworkText)
                // Bind only the advertised address — never wildcard, so
                // cellular/VPN interfaces do not expose the listener.
                val server = ServerSocket(0, 8, InetAddress.getByName(host))
                session.server = server
                if (session.cancelled) {
                    runCatching { server.close() }
                    return@launch
                }
                val fresh = QrMigration.newPairing(
                    host, server.localPort, System.currentTimeMillis()
                )
                withContext(Dispatchers.Main) {
                    if (sessions.isCurrent(session)) pairing = fresh
                }
                val destination = File.createTempFile(
                    "seriee-migration-", ".enc", context.cacheDir
                )
                session.tempFile = destination
                var lastPercent = -1
                val received = QrMigration.receivePayload(
                    server,
                    fresh,
                    QrMigration.PairingGate(fresh.expiresAtMs),
                    destination,
                    onAcceptedSocket = { socket ->
                        session.accepted = socket
                        if (session.cancelled) {
                            runCatching { socket.close() }
                        }
                    },
                    confirmCode = { attempt ->
                        // Block this IO job until the operator types the
                        // code shown on the sending phone (or cancels).
                        if (session.cancelled) null else run {
                        val latch = CountDownLatch(1)
                        session.enteredCode = null
                        session.confirmLatch = latch
                        if (session.cancelled) latch.countDown()
                        if (sessions.isCurrent(session)) {
                            confirmAttempt = attempt
                            enteredCode = ""
                            awaitingConfirm = true
                            retryWaiting = false
                        }
                        val answered = latch.await(
                            QrMigration.CONFIRM_TIMEOUT_MS,
                            TimeUnit.MILLISECONDS
                        )
                        if (!answered || session.cancelled) {
                            null
                        } else {
                            session.enteredCode
                        }
                        }
                    },
                    onConfirmed = {
                        if (sessions.isCurrent(session)) {
                            awaitingConfirm = false
                            progress = 0f
                        }
                    },
                    onWaitingForRetry = {
                        if (sessions.isCurrent(session)) {
                            awaitingConfirm = false
                            retryWaiting = true
                            progress = 0f
                            lastPercent = -1
                        }
                    }
                ) { done, total ->
                    val percent = if (total > 0) {
                        (done * 100 / total).toInt()
                    } else 0
                    if (percent != lastPercent &&
                        sessions.isCurrent(session)
                    ) {
                        lastPercent = percent
                        progress = percent / 100f
                    }
                }
                keepReceived = true
                withContext(Dispatchers.Main) {
                    if (sessions.isCurrent(session)) {
                        receivedBytes = received
                        applyMode = QrMigration.ApplyMode.Merge
                        applyPassword = ""
                        awaitingConfirm = false
                        step = MigrationStep.ReceiveApply
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: QrMigration.MigrationExpiredException) {
                if (sessions.isCurrent(session)) {
                    withContext(Dispatchers.Main) {
                        if (sessions.isCurrent(session)) fail(expiredText)
                    }
                }
            } catch (error: SocketTimeoutException) {
                if (sessions.isCurrent(session)) {
                    withContext(Dispatchers.Main) {
                        if (sessions.isCurrent(session)) fail(expiredText)
                    }
                }
            } catch (error: Throwable) {
                if (sessions.isCurrent(session)) {
                    withContext(Dispatchers.Main) {
                        if (sessions.isCurrent(session)) {
                            fail(
                                error.message?.takeIf { it == noNetworkText }
                                    ?: failedText
                            )
                        }
                    }
                }
            } finally {
                runCatching { session.server?.close() }
                runCatching { session.accepted?.close() }
                // Only this generation's file, and only when the
                // transfer did not complete for the apply step.
                if (!keepReceived) session.cleanupFiles()
            }
        }
        transferJob = job
    }

    fun startSend() {
        // A previous send still unwinding (cancel during export) must
        // finish before a retry exports the library a second time.
        if (transferJob?.isActive == true) return
        // Never archive the library while a restore/export/catalog
        // process is rewriting it (hunt7 B).
        if (vm.guardedProcessRunning) {
            failedWasSend = true
            fail(busyText)
            return
        }
        val target = scanned ?: return
        if (QrMigration.checkPassword(password, confirm) !=
            QrMigration.PasswordCheck.Ok
        ) return
        val now = System.currentTimeMillis()
        val retryAllowed = now < sendRetryUntilMs
        if (now >= target.expiresAtMs && !retryAllowed) {
            failedWasSend = true
            fail(expiredText)
            return
        }
        val session = sessions.newSession()
        transferringIsSend = true
        progress = 0f
        sendPhase = MigrationSendPhase.Exporting
        sendTransfer = null
        senderCode = null
        confirmRejected = false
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
                    context, Uri.fromFile(temp), sendPassword,
                    markAsUserBackup = false
                ) { phase ->
                    if (sessions.isCurrent(session)) sendPhase = phase
                }
                exported.getOrThrow()
                // The pairing may have expired while the (possibly
                // large) backup was exporting; do not connect with a
                // dead code unless an authenticated retry window is open.
                if (System.currentTimeMillis() >= target.expiresAtMs &&
                    System.currentTimeMillis() >= sendRetryUntilMs
                ) {
                    throw QrMigration.MigrationExpiredException()
                }
                if (session.cancelled) throw CancellationException()
                if (sessions.isCurrent(session)) {
                    sendPhase = MigrationSendPhase.Connecting
                }
                withContext(Dispatchers.IO) {
                    var lastPercent = -1
                    val rateTracker = TransferRateTracker()
                    QrMigration.sendPayload(
                        target, temp,
                        allowExpiredRetry = retryAllowed,
                        onSocket = { socket ->
                            session.client = socket
                            if (session.cancelled) {
                                runCatching { socket.close() }
                            }
                        },
                        onConfirmationCode = { code ->
                            if (sessions.isCurrent(session)) {
                                senderCode = code
                            }
                        },
                        onConfirmationRejected = {
                            if (sessions.isCurrent(session)) {
                                confirmRejected = true
                            }
                        }
                    ) { done, total ->
                        val sample = rateTracker.sample(
                            done, total, System.currentTimeMillis()
                        )
                        if (sample.percent != lastPercent &&
                            sessions.isCurrent(session)
                        ) {
                            lastPercent = sample.percent
                            progress = sample.fraction
                            sendPhase = MigrationSendPhase.Sending
                            sendTransfer = sample
                        }
                    }
                }
                if (sessions.isCurrent(session)) step = MigrationStep.Done
            } catch (error: CancellationException) {
                if (!session.cancelled) throw error
                if (sessions.current === session) fail(cancelledText)
            } catch (error: QrMigration.MigrationExpiredException) {
                if (sessions.isCurrent(session)) {
                    failedWasSend = true
                    fail(expiredText)
                }
            } catch (error: Throwable) {
                if (session.cancelled) {
                    if (sessions.current === session) fail(cancelledText)
                } else if (sessions.isCurrent(session)) {
                    // An authenticated failure leaves the receiver
                    // listening for a same-code retry; mirror its window.
                    if ((error as? QrMigration.MigrationException)
                            ?.authenticated == true
                    ) {
                        sendRetryUntilMs = System.currentTimeMillis() +
                            QrMigration.RETRY_WINDOW_MS
                    }
                    failedWasSend = true
                    fail(failedText)
                }
            } finally {
                sendPassword.fill('\u0000')
                runCatching { session.client?.close() }
                session.cleanupFiles()
            }
        }
    }

    fun applyReceived() {
        val session = sessions.current ?: return
        val file = session.tempFile ?: return
        if (applyPassword.isEmpty() || applying || session.cancelled) return
        if (vm.guardedProcessRunning) {
            errorText = busyText
            return
        }
        applying = true
        session.applying = true
        errorText = null
        vm.importBackup(
            context,
            Uri.fromFile(file),
            applyMode.replace,
            applyPassword.toCharArray(),
            reportNotice = false,
            fromMigration = true,
        ) { result ->
            // Only a superseded session's result is dropped, but the
            // applying flags clear either way (hunt8 C7) or the sheet
            // can never be dismissed again. A committed apply always
            // reports Done/error (hunt7 B), even if the sheet was
            // rotated/locked away meanwhile — the state lives in the
            // ViewModel and is waiting when the sheet recomposes.
            if (!m.finishApply(session)) {
                session.cleanupFiles()
                return@importBackup
            }
            applyPassword = ""
            result.fold(
                onSuccess = {
                    session.cleanupFiles()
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
                sendRetryUntilMs = 0L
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
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            // Swipe-to-dismiss is refused while an apply is running.
            confirmValueChange = { target ->
                target != SheetValue.Hidden || !applying
            }
        ),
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
                        when {
                            awaitingConfirm -> {
                                // Sender proved the pairing; the operator
                                // of THIS phone types the code shown on
                                // the sending phone before data moves.
                                Text(
                                    stringResource(
                                        R.string.migration_enter_code_title
                                    ),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.text,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                                Text(
                                    stringResource(
                                        R.string.migration_enter_code_desc
                                    ),
                                    fontSize = 13.sp,
                                    color = p.muted
                                )
                                if (confirmAttempt > 1) {
                                    Text(
                                        stringResource(
                                            R.string.migration_code_wrong
                                        ),
                                        fontSize = 13.sp,
                                        color = p.dangerForeground,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        }
                                    )
                                }
                                SField(
                                    value = enteredCode,
                                    onChange = { value ->
                                        enteredCode = value
                                            .filter { it.isDigit() }
                                            .take(6)
                                    },
                                    placeholder = stringResource(
                                        R.string.migration_enter_code_label
                                    ),
                                    label = stringResource(
                                        R.string.migration_enter_code_label
                                    ),
                                    keyboardType = KeyboardType.NumberPassword
                                )
                                PrimaryButton(
                                    text = stringResource(
                                        R.string.migration_confirm_code
                                    ),
                                    onClick = {
                                        val session = sessions.current
                                        session?.enteredCode = enteredCode
                                        session?.confirmLatch?.countDown()
                                    },
                                    enabled = enteredCode.length == 6,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            current == null -> {
                                Text(
                                    stringResource(R.string.migration_waiting),
                                    fontSize = 14.sp,
                                    color = p.muted,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                            }
                            else -> {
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
                                            .background(
                                                Color.White,
                                                RoundedCornerShape(16.dp)
                                            )
                                            .padding(12.dp)
                                    )
                                }
                                Text(
                                    stringResource(R.string.migration_qr_hint),
                                    fontSize = 13.sp,
                                    color = p.muted
                                )
                                val remainingMs =
                                    (current.expiresAtMs - nowTickMs)
                                        .coerceAtLeast(0L)
                                Text(
                                    stringResource(
                                        R.string.migration_expires_in,
                                        formatMigrationCountdown(remainingMs)
                                    ),
                                    fontSize = 13.sp,
                                    color = p.muted
                                )
                                if (retryWaiting) {
                                    Text(
                                        stringResource(
                                            R.string.migration_retry_waiting
                                        ),
                                        fontSize = 13.sp,
                                        color = p.dangerForeground,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        }
                                    )
                                }
                                if (progress > 0f) {
                                    MigrationProgress(progress)
                                } else {
                                    Text(
                                        stringResource(
                                            R.string.migration_waiting
                                        ),
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        }
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SecondaryButton(
                                text = stringResource(R.string.migration_new_code),
                                onClick = {
                                    // Cancel the old generation fully
                                    // (listener + accepted peer + code
                                    // latch); its job cleans only its
                                    // own file and cannot touch the new
                                    // generation's state.
                                    sessions.current?.requestCancel()
                                    // A transfer that just completed has no
                                    // further use once the user asks for a
                                    // new code; deletion is deferred while
                                    // an apply is reading the file.
                                    sessions.current?.cleanupFiles()
                                    transferJob?.cancel()
                                    awaitingConfirm = false
                                    retryWaiting = false
                                    pairing = null
                                    receiveGeneration++
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SecondaryButton(
                                text = stringResource(R.string.cancel),
                                onClick = {
                                    sessions.current?.requestCancel()
                                    transferJob?.cancel()
                                    sessions.current?.cleanupFiles()
                                    awaitingConfirm = false
                                    step = MigrationStep.Choose
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    MigrationStep.SendConfirm -> {
                        val target = scanned
                        if (target != null) {
                            val deadlineMs = maxOf(
                                target.expiresAtMs, sendRetryUntilMs
                            )
                            val remainingMs = (deadlineMs - nowTickMs)
                                .coerceAtLeast(0L)
                            Text(
                                if (remainingMs > 0) {
                                    stringResource(
                                        R.string.migration_expires_in,
                                        formatMigrationCountdown(remainingMs)
                                    )
                                } else {
                                    stringResource(R.string.migration_expired)
                                },
                                fontSize = 13.sp,
                                color = if (remainingMs > 0) {
                                    p.muted
                                } else {
                                    p.dangerForeground
                                },
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        }
                        if (target != null) {
                            Text(
                                stringResource(
                                    R.string.migration_target_host,
                                    target.host, target.port
                                ),
                                fontSize = 13.sp,
                                color = p.muted
                            )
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
                            ) == QrMigration.PasswordCheck.Ok &&
                                scanned != null &&
                                nowTickMs < maxOf(
                                    scanned!!.expiresAtMs, sendRetryUntilMs
                                ),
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
                                if (!transferringIsSend) {
                                    R.string.migration_receiving
                                } else when (sendPhase) {
                                    MigrationSendPhase.Exporting ->
                                        R.string.migration_phase_exporting
                                    MigrationSendPhase.Encrypting ->
                                        R.string.migration_phase_encrypting
                                    MigrationSendPhase.Connecting ->
                                        R.string.migration_phase_connecting
                                    MigrationSendPhase.Sending ->
                                        R.string.migration_phase_sending
                                }
                            ),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                        val codeToShow = senderCode
                        if (transferringIsSend && codeToShow != null) {
                            MigrationCodeBlock(codeToShow)
                            Text(
                                stringResource(
                                    R.string.migration_waiting_confirm
                                ),
                                fontSize = 13.sp,
                                color = p.muted,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                            if (confirmRejected) {
                                Text(
                                    stringResource(
                                        R.string.migration_code_rejected
                                    ),
                                    fontSize = 13.sp,
                                    color = p.dangerForeground,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                            }
                        }
                        if (transferringIsSend) {
                            MigrationSendProgress(sendPhase, sendTransfer)
                        } else {
                            MigrationProgress(progress)
                        }
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                // Close the peer socket so blocking IO
                                // stops now; the job's own finally
                                // deletes only its temp file and its
                                // callbacks cannot overwrite this step.
                                sessions.current?.requestCancel()
                                transferJob?.cancel()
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
                            enabled = !applying,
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
                                    if (!applying) {
                                        applyMode = QrMigration.ApplyMode.Merge
                                    }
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
                                    if (!applying) {
                                        applyMode =
                                            QrMigration.ApplyMode.Replace
                                    }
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
                        if (applying) {
                            Text(
                                stringResource(
                                    R.string.migration_applying_no_cancel
                                ),
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                        SecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                if (!applying) {
                                    sessions.current?.requestCancel()
                                    sessions.current?.cleanupFiles()
                                    step = MigrationStep.Choose
                                }
                            },
                            enabled = !applying,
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
                            onClick = ::closeAndReset,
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
                        val canRetrySend = failedWasSend &&
                            scanned != null &&
                            System.currentTimeMillis() < maxOf(
                                scanned!!.expiresAtMs, sendRetryUntilMs
                            )
                        PrimaryButton(
                            text = stringResource(
                                if (canRetrySend) {
                                    R.string.migration_retry_send
                                } else {
                                    R.string.migration_retry
                                }
                            ),
                            onClick = {
                                errorText = null
                                if (canRetrySend) {
                                    // Receiver is still listening for
                                    // this pairing; re-enter the
                                    // password and send again.
                                    password = ""
                                    confirm = ""
                                    step = MigrationStep.SendConfirm
                                } else {
                                    sessions.current?.cleanupFiles()
                                    step = MigrationStep.Choose
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        SecondaryButton(
                            text = stringResource(R.string.close),
                            onClick = ::closeAndReset,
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
            .themedSurface(RoundedCornerShape(16.dp), p.card)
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

/**
 * Sender progress (loading audit A8): export/encrypt/connect are
 * indeterminate with a phase label — never a stuck determinate 0% —
 * and only the actual transfer shows percent, MB sent of total, and
 * speed/ETA once the rate is measurable.
 */
@Composable
private fun MigrationSendProgress(
    phase: MigrationSendPhase,
    transfer: TransferProgress?
) {
    val p = LocalPalette.current
    val sending = phase == MigrationSendPhase.Sending && transfer != null
    LoadingProgressCard {
        LoadingStepRow(
            currentStep = phase.ordinal,
            stepCount = MigrationSendPhase.entries.size
        )
        LoadingProgressBar(
            fraction = if (sending) transfer?.fraction else null
        )
        if (sending && transfer != null) {
            Text(
                stringResource(
                    R.string.migration_sent_of,
                    formatMigrationSize(transfer.doneBytes),
                    formatMigrationSize(transfer.totalBytes)
                ) + " · " + stringResource(
                    R.string.migration_progress, transfer.percent
                ),
                fontSize = 13.sp,
                color = p.muted,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                }
            )
            val rate = transfer.bytesPerSecond
            val eta = transfer.etaSeconds
            if (rate != null && eta != null) {
                Text(
                    stringResource(
                        R.string.migration_speed_eta,
                        formatMigrationSize(rate.toLong()),
                        formatMigrationEta(eta)
                    ),
                    fontSize = 13.sp,
                    color = p.muted
                )
            }
        }
    }
}

@Composable
private fun MigrationProgress(progress: Float) {
    val p = LocalPalette.current
    val percent = (progress * 100).toInt().coerceIn(0, 100)
    LoadingProgressCard {
        LoadingProgressBar(fraction = progress.coerceIn(0f, 1f))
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
