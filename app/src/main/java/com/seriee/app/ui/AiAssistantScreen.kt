package com.seriee.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.seriee.app.R
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.AiAction
import com.seriee.app.data.AiAttachment
import com.seriee.app.data.AiAuditEntry
import com.seriee.app.data.AiChatTurn
import com.seriee.app.data.AiClient
import com.seriee.app.data.AiConfig
import com.seriee.app.data.AiException
import com.seriee.app.data.AiPlan
import com.seriee.app.data.AiProvider
import com.seriee.app.data.AiSafetyMode
import com.seriee.app.data.AiScreenContext
import com.seriee.app.data.ThemePresetCodec
import com.seriee.app.data.aiMimeAllowed
import com.seriee.app.data.aiProviderSupports
import com.seriee.app.data.aiThemeSwatches
import com.seriee.app.data.auditLibrary
import com.seriee.app.data.automationFromWords
import com.seriee.app.data.buildAiSystemPrompt
import com.seriee.app.data.dataHealthReport
import com.seriee.app.data.designThemePlan
import com.seriee.app.data.explainedRecommendations
import com.seriee.app.data.parseAiPlan
import com.seriee.app.data.readBoundedBytes
import com.seriee.app.data.smartImportPlan
import com.seriee.app.data.statsInsights
import com.seriee.app.data.watchPlannerPlan
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen AI assistant (issue #611, hunt9), opened from the
 * sparkle button right of the bell. Chat / Plan / Tools / History.
 * Session state (messages, busy, pending/queued plan, attachment,
 * draft) lives in the ViewModel so rotation or closing the dialog
 * loses nothing and a request is never sent twice (M9). The plan
 * preview shows every field old -> new before approval (H2);
 * read-only/suggest-only plans cannot be applied (M2). All surfaces
 * route through the themed tokens.
 */
private data class AiChatMessage(
    val fromUser: Boolean,
    val text: String,
    val id: Long = nextAiMessageId(),
)

private val aiMessageCounter = java.util.concurrent.atomic.AtomicLong(0)
private fun nextAiMessageId(): Long = aiMessageCounter.incrementAndGet()


internal enum class AiTab { Chat, Plan, History, Tools }

/**
 * Tab / setup visibility rules (Egi device report 2026-12-30): tapping
 * Chat / Plan / History always returns to that tab and closes the
 * Provider & key panel; only the gear toggles the panel. Kept pure so
 * the rule is unit-tested instead of living in click lambdas.
 */
internal data class AiUiState(val tab: AiTab, val showSetup: Boolean) {
    fun selectTab(next: AiTab): AiUiState = AiUiState(tab = next, showSetup = false)
    fun toggleSetup(): AiUiState = copy(showSetup = !showSetup)
    /** Chat input only shows on the Chat tab with the panel closed. */
    val showChatInput: Boolean get() = tab == AiTab.Chat && !showSetup
}

/** Localised text for AiClient error codes (hunt9 L7). */
@Composable
private fun aiErrorText(code: String): String = when {
    code == "missing-key" -> stringResource(R.string.ai_error_missing_key)
    code == "missing-model" -> stringResource(R.string.ai_error_missing_model)
    code == "endpoint-not-https" -> stringResource(R.string.ai_error_endpoint)
    code == "empty-reply" -> stringResource(R.string.ai_error_empty_reply)
    code == "empty-model-list" -> stringResource(R.string.ai_error_empty_models)
    code.startsWith("model-not-found") -> stringResource(
        R.string.ai_error_model_not_found,
        code.substringAfter(": ").trim()
    )
    code.startsWith("redirect-refused") ->
        stringResource(R.string.ai_error_redirect)
    code == "response-too-large" -> stringResource(R.string.ai_error_too_large)
    code == "blocked-safety" -> stringResource(R.string.ai_error_blocked)
    code == "reply-truncated" -> stringResource(R.string.ai_error_truncated)
    code == "media-unsupported-mime" ->
        stringResource(R.string.ai_error_media_mime)
    code == "network" -> stringResource(R.string.ai_error_network)
    else -> code
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    screenContext: AiScreenContext = AiScreenContext()
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(vm.loadAiConfig()) }
    var hasKey by remember {
        mutableStateOf(vm.loadAiApiKey(config.provider).isNotBlank())
    }
    var tabName by rememberSaveable { mutableStateOf(AiTab.Chat.name) }
    var showSetup by rememberSaveable { mutableStateOf(!config.enabled || !hasKey) }
    val uiState = AiUiState(
        tab = AiTab.entries.firstOrNull { it.name == tabName } ?: AiTab.Chat,
        showSetup = showSetup
    )
    fun applyUiState(next: AiUiState) {
        tabName = next.tab.name
        showSetup = next.showSetup
    }
    fun selectTab(next: AiTab) = applyUiState(uiState.selectTab(next))
    val welcome = stringResource(R.string.ai_welcome)
    val messages = vm.aiMessages
    LaunchedEffect(Unit) {
        if (messages.isEmpty()) {
            messages += SerieeViewModel.AiChatMessage(false, welcome)
        }
        // A background scheduled check may have parked a plan (M4).
        val parked = vm.loadAiScheduledReply()
        if (parked.isNotBlank()) {
            vm.clearAiScheduledReply()
            val plan = parseAiPlan(parked)
            if (plan.actions.any { it.isMutating }) {
                messages += SerieeViewModel.AiChatMessage(
                    false, plan.message
                )
                vm.offerAiPlan(plan)
            }
        }
    }
    val busy = vm.aiBusy
    val pendingPlan = vm.aiPendingPlan
    var audit by remember { mutableStateOf(vm.loadAiAudit()) }
    val setupNeeded = stringResource(R.string.ai_setup_needed)
    val errorTemplate = stringResource(R.string.ai_error)
    val appliedTemplate = stringResource(R.string.ai_plan_applied)
    val skippedTemplate = stringResource(R.string.ai_plan_skipped)
    val queuedText = stringResource(R.string.ai_plan_queued)
    val undoDoneText = stringResource(R.string.ai_undo_done)
    val undoNotesTemplate = stringResource(R.string.ai_undo_notes)
    val mediaTooBig = stringResource(R.string.ai_media_too_big)
    val mediaUnsupported = stringResource(R.string.ai_media_unsupported)
    val context = LocalContext.current
    val attachment = vm.aiAttachment
    var memories by remember { mutableStateOf(vm.loadAiMemories()) }
    var scheduled by remember { mutableStateOf(vm.loadAiScheduledTasks()) }

    // TTS (hunt9 L1): speak once, only after init succeeds; latest
    // text wins; toggling spoken replies off stops playback.
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsPending by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            tts?.stop()
            tts?.shutdown()
        }
    }
    LaunchedEffect(config.voiceReply) {
        if (!config.voiceReply) {
            tts?.stop()
            ttsPending = null
        }
    }
    fun speak(text: String) {
        if (!config.voiceReply) return
        val clipped = text.take(500)
        val engine = tts
        if (engine != null && ttsReady) {
            engine.speak(clipped, TextToSpeech.QUEUE_FLUSH, null, "ai")
            return
        }
        ttsPending = clipped
        if (engine == null) {
            var created: TextToSpeech? = null
            created = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    created?.language = Locale.getDefault()
                    ttsReady = true
                    ttsPending?.let { pendingText ->
                        created?.speak(
                            pendingText, TextToSpeech.QUEUE_FLUSH, null, "ai"
                        )
                    }
                    ttsPending = null
                } else {
                    // Init failed: drop the engine so a later reply
                    // retries instead of staying silent forever.
                    created?.shutdown()
                    if (tts === created) tts = null
                    ttsReady = false
                    ttsPending = null
                }
            }
            tts = created
        }
    }

    fun saveConfig(updated: AiConfig) {
        val providerChanged = updated.provider != config.provider
        config = updated
        vm.saveAiConfig(updated)
        if (providerChanged) {
            hasKey = vm.loadAiApiKey(updated.provider).isNotBlank()
            vm.setAiFetchedModels(emptyList())
            vm.setAiConnectionStatus(null)
            vm.setAiKeyDraft("")
        }
    }

    val sendErrorTexts = listOf(
        "missing-key", "missing-model", "endpoint-not-https",
        "empty-reply", "empty-model-list", "response-too-large",
        "blocked-safety", "reply-truncated", "media-unsupported-mime",
        "network"
    ).associateWith { aiErrorText(it) }
    val sendRedirectText = stringResource(R.string.ai_error_redirect)
    val sendModelNotFound = stringResource(R.string.ai_error_model_not_found)
    fun localiseSendError(code: String): String = when {
        code.startsWith("redirect-refused") -> sendRedirectText
        code.startsWith("model-not-found") ->
            sendModelNotFound.format(code.substringAfter(": ").trim())
        else -> sendErrorTexts[code] ?: code
    }
    /**
     * Sends one turn. Returns true only when a request actually
     * started; failures keep the attachment so the user can retry
     * after fixing setup/provider (hunt9 M8). [onSuccess] runs only
     * after a successful reply (scheduled Run-now, M4).
     */
    fun send(rawText: String, onSuccess: (() -> Unit)? = null): Boolean {
        val text = rawText.trim().take(4_000)
        if (text.isEmpty() || vm.aiBusy || vm.aiAttachmentLoading) return false
        val attached = vm.aiAttachment
        if (attached != null &&
            (!aiProviderSupports(config.provider, attached.kind) ||
                !aiMimeAllowed(config.provider, attached))
        ) {
            messages += SerieeViewModel.AiChatMessage(
                false,
                mediaUnsupported.format(config.provider.label, attached.kind.name)
            )
            return false
        }
        if (!config.enabled || !hasKey || !config.privacyAck) {
            messages += SerieeViewModel.AiChatMessage(false, setupNeeded)
            applyUiState(AiUiState(tab = AiTab.Chat, showSetup = true))
            return false
        }
        vm.setAiAttachment(null)
        val history = messages.takeLast(10).map {
            AiChatTurn(it.fromUser, it.text)
        }
        messages += SerieeViewModel.AiChatMessage(
            true,
            text + if (attached != null) {
                "\n[${attached.displayName.ifBlank { attached.mimeType }}]"
            } else ""
        )
        vm.setAiBusy(true)
        val snapshotConfig = config
        val snapshotItems = vm.items
        val snapshotMemories = memories
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                runCatching {
                    AiClient.chat(
                        config = snapshotConfig,
                        apiKey = vm.loadAiApiKey(snapshotConfig.provider),
                        systemPrompt = buildAiSystemPrompt(
                            snapshotConfig, snapshotItems,
                            screenContext, snapshotMemories
                        ),
                        userMessage = text,
                        attachment = attached,
                        history = history
                    )
                }
            }
            vm.setAiBusy(false)
            reply.onSuccess { raw ->
                onSuccess?.invoke()
                val plan = parseAiPlan(raw)
                messages += SerieeViewModel.AiChatMessage(false, plan.message)
                speak(plan.message)
                if (plan.actions.isNotEmpty()) {
                    if (vm.offerAiPlan(plan)) {
                        messages += SerieeViewModel.AiChatMessage(
                            false, queuedText
                        )
                    } else {
                        selectTab(AiTab.Plan)
                    }
                }
            }.onFailure { error ->
                val code = (error as? AiException)?.message ?: "network"
                messages += SerieeViewModel.AiChatMessage(
                    false, errorTemplate.format(localiseSendError(code))
                )
                // Give the attachment back for a retry (M8).
                if (attached != null && vm.aiAttachment == null) {
                    vm.setAiAttachment(attached)
                }
            }
        }
        return true
    }

    var attachmentGeneration by remember { mutableStateOf(0) }
    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val generation = ++attachmentGeneration
        vm.setAiAttachmentLoading(true)
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val mime = resolver.getType(uri) ?: "image/jpeg"
                    // Declared size first, then a bounded streaming
                    // read that aborts past the cap (hunt9 H5).
                    var declaredSize = -1L
                    var displayName = uri.lastPathSegment.orEmpty()
                    resolver.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val sizeIndex = cursor.getColumnIndex(
                                OpenableColumns.SIZE
                            )
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                                declaredSize = cursor.getLong(sizeIndex)
                            }
                            val nameIndex = cursor.getColumnIndex(
                                OpenableColumns.DISPLAY_NAME
                            )
                            if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                                displayName = cursor.getString(nameIndex)
                                    ?: displayName
                            }
                        }
                    }
                    if (declaredSize > AiAttachment.MAX_BYTES) {
                        error("too-big")
                    }
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        readBoundedBytes(input, AiAttachment.MAX_BYTES)
                    } ?: error("too-big")
                    AiAttachment(
                        mimeType = mime,
                        base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                        displayName = displayName,
                        byteCount = bytes.size
                    )
                }
            }
            // A slower earlier pick never overwrites a later one (M8).
            if (generation == attachmentGeneration) {
                vm.setAiAttachmentLoading(false)
                loaded.onSuccess { vm.setAiAttachment(it) }
                    .onFailure {
                        messages += SerieeViewModel.AiChatMessage(
                            false, mediaTooBig
                        )
                    }
            }
        }
    }

    val voiceReviewTemplate = stringResource(R.string.ai_voice_review)
    val voiceFailedText = stringResource(R.string.ai_voice_failed)
    val voicePrompt = stringResource(R.string.ai_voice_prompt)
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = if (result.resultCode == Activity.RESULT_OK) {
            result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
        } else {
            null
        }
        if (!spoken.isNullOrBlank()) {
            // Review before sending (hunt9 L2): fill the draft.
            vm.setAiDraft(spoken.take(4_000))
            messages += SerieeViewModel.AiChatMessage(
                false, voiceReviewTemplate.format(spoken)
            )
            selectTab(AiTab.Chat)
        } else {
            messages += SerieeViewModel.AiChatMessage(false, voiceFailedText)
        }
    }

    fun showLocalPlan(plan: AiPlan) {
        messages += SerieeViewModel.AiChatMessage(false, plan.message)
        speak(plan.message)
        if (plan.actions.isNotEmpty()) {
            if (vm.offerAiPlan(plan)) {
                messages += SerieeViewModel.AiChatMessage(false, queuedText)
            } else {
                selectTab(AiTab.Plan)
            }
        } else {
            selectTab(AiTab.Chat)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideUiScaleDensity {
            LiquidSheetHost(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .windowInsetsPadding(
                            WindowInsets.ime.union(WindowInsets.navigationBars)
                        )
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconPillButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            onClick = onDismiss
                        )
                        Column(
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                        ) {
                            Text(
                                stringResource(R.string.ai_assistant_title),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            Text(
                                "${config.provider.label} · ${config.effectiveModel}",
                                fontSize = 13.sp,
                                color = p.muted
                            )
                        }
                        IconPillButton(
                            icon = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.ai_setup_title),
                            onClick = { applyUiState(uiState.toggleSetup()) }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            label = stringResource(R.string.ai_tab_chat),
                            selected = uiState.tab == AiTab.Chat && !showSetup,
                            onClick = { selectTab(AiTab.Chat) }
                        )
                        FilterChip(
                            label = stringResource(R.string.ai_tab_plan) +
                                if (pendingPlan != null) " •" else "",
                            selected = uiState.tab == AiTab.Plan && !showSetup,
                            onClick = { selectTab(AiTab.Plan) }
                        )
                        FilterChip(
                            label = stringResource(R.string.ai_tab_tools),
                            selected = uiState.tab == AiTab.Tools && !showSetup,
                            onClick = {
                                memories = vm.loadAiMemories()
                                scheduled = vm.loadAiScheduledTasks()
                                selectTab(AiTab.Tools)
                            }
                        )
                        FilterChip(
                            label = stringResource(R.string.ai_tab_history),
                            selected = uiState.tab == AiTab.History && !showSetup,
                            onClick = {
                                audit = vm.loadAiAudit()
                                selectTab(AiTab.History)
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (showSetup) {
                            AiSetupSection(
                                vm = vm,
                                config = config,
                                hasKey = hasKey,
                                onConfig = ::saveConfig,
                                onSaveKey = { key ->
                                    vm.saveAiApiKey(config.provider, key)
                                    hasKey = key.isNotBlank()
                                },
                                loadKey = { vm.loadAiApiKey(config.provider) }
                            )
                        } else when (uiState.tab) {
                            AiTab.Plan -> AiPlanSection(
                                plan = pendingPlan,
                                items = vm.items,
                                config = config,
                                vm = vm,
                                confirmArmed = vm.aiConfirmArmed,
                                onApprove = {
                                    val plan = pendingPlan
                                        ?: return@AiPlanSection
                                    if (config.safetyMode !=
                                        AiSafetyMode.EditWithApproval
                                    ) {
                                        return@AiPlanSection
                                    }
                                    if (!config.enabled || !config.privacyAck) {
                                        messages +=
                                            SerieeViewModel.AiChatMessage(
                                                false, setupNeeded
                                            )
                                        applyUiState(
                                            AiUiState(AiTab.Chat, showSetup = true)
                                        )
                                        return@AiPlanSection
                                    }
                                    if (plan.needsExtraConfirm &&
                                        !vm.aiConfirmArmed
                                    ) {
                                        vm.setAiConfirmArmed(true)
                                        return@AiPlanSection
                                    }
                                    val result = vm.applyAiPlan(plan, config)
                                    vm.consumeAiPendingPlan()
                                    audit = vm.loadAiAudit()
                                    memories = vm.loadAiMemories()
                                    scheduled = vm.loadAiScheduledTasks()
                                    val summary = buildString {
                                        if (result.applied.isNotEmpty()) {
                                            append(
                                                appliedTemplate.format(
                                                    result.applied
                                                        .joinToString("; ")
                                                )
                                            )
                                        }
                                        if (result.skipped.isNotEmpty()) {
                                            if (isNotEmpty()) append("\n")
                                            append(
                                                skippedTemplate.format(
                                                    result.skipped
                                                        .joinToString("; ")
                                                )
                                            )
                                        }
                                        if (isEmpty()) {
                                            append(
                                                skippedTemplate.format(
                                                    plan.actions.joinToString(
                                                        "; "
                                                    ) { it.describe(vm.items) }
                                                )
                                            )
                                        }
                                    }
                                    messages += SerieeViewModel.AiChatMessage(
                                        false, summary
                                    )
                                    selectTab(
                                        if (result.applied.isNotEmpty()) {
                                            AiTab.History
                                        } else {
                                            AiTab.Chat
                                        }
                                    )
                                },
                                onReject = {
                                    vm.consumeAiPendingPlan()
                                    selectTab(AiTab.Chat)
                                }
                            )
                            AiTab.Tools -> AiToolsSection(
                                vm = vm,
                                config = config,
                                screenContext = screenContext,
                                memories = memories,
                                scheduled = scheduled,
                                hasAttachment = attachment != null,
                                onLocalPlan = ::showLocalPlan,
                                onPrompt = { prompt ->
                                    selectTab(AiTab.Chat)
                                    send(prompt)
                                },
                                onDeleteMemory = { entry ->
                                    memories = memories.filterNot {
                                        it.id == entry.id
                                    }
                                    vm.saveAiMemories(memories)
                                },
                                onToggleTask = { task ->
                                    scheduled = scheduled.map {
                                        if (it.id == task.id) {
                                            it.copy(enabled = !it.enabled)
                                        } else it
                                    }
                                    vm.saveAiScheduledTasks(scheduled)
                                },
                                onDeleteTask = { task ->
                                    scheduled = scheduled.filterNot {
                                        it.id == task.id
                                    }
                                    vm.saveAiScheduledTasks(scheduled)
                                    com.seriee.app.reminder.AiScheduledAlarm
                                        .cancel(context, task.id)
                                },
                                onRunDue = { task ->
                                    if (!task.enabled) {
                                        return@AiToolsSection
                                    }
                                    selectTab(AiTab.Chat)
                                    // Mark run only after success (M4).
                                    send(task.text) {
                                        val now = System.currentTimeMillis()
                                        scheduled = vm.loadAiScheduledTasks()
                                            .map {
                                                if (it.id == task.id) {
                                                    it.copy(lastRunMillis = now)
                                                } else it
                                            }
                                        vm.saveAiScheduledTasks(scheduled)
                                    }
                                }
                            )
                            AiTab.History -> AiHistorySection(
                                audit = audit,
                                onUndo = { entry ->
                                    val notes = vm.undoAiAudit(entry)
                                    audit = vm.loadAiAudit()
                                    memories = vm.loadAiMemories()
                                    scheduled = vm.loadAiScheduledTasks()
                                    messages += SerieeViewModel.AiChatMessage(
                                        false,
                                        if (notes.isEmpty()) {
                                            undoDoneText
                                        } else {
                                            undoNotesTemplate.format(
                                                notes.joinToString("; ")
                                            )
                                        }
                                    )
                                },
                                onClear = {
                                    vm.clearAiAudit()
                                    audit = emptyList()
                                }
                            )
                            else -> {
                                val listState = rememberLazyListState()
                                LaunchedEffect(messages.size, busy) {
                                    val last = messages.size - 1 +
                                        if (busy) 1 else 0
                                    if (last >= 0) listState.scrollToItem(last)
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(
                                        messages,
                                        key = { message ->
                                            // Append-only list: stable
                                            // monotonic ids keep bubbles
                                            // stable across recompositions
                                            // while typing in the input bar.
                                            message.id
                                        }
                                    ) { message ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement =
                                                if (message.fromUser) {
                                                    Arrangement.End
                                                } else {
                                                    Arrangement.Start
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.85f)
                                                    .themedSurface(
                                                        SerieeShape.card,
                                                        if (message.fromUser) {
                                                            p.primary
                                                        } else {
                                                            p.card
                                                        }
                                                    )
                                                    .padding(12.dp)
                                            ) {
                                                SelectionContainer {
                                                    Text(
                                                        message.text,
                                                        fontSize = 15.sp,
                                                        color =
                                                            if (message.fromUser) {
                                                                p.onPrimary
                                                            } else {
                                                                p.text
                                                            }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (busy) {
                                        item(key = "thinking") {
                                            Text(
                                                stringResource(R.string.ai_thinking),
                                                fontSize = 14.sp,
                                                color = p.muted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.showChatInput) {
                        Column {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                FilterChip(
                                    label = if (vm.aiAttachmentLoading) {
                                        stringResource(
                                            R.string.ai_attachment_loading
                                        )
                                    } else {
                                        stringResource(R.string.ai_attach_media)
                                    },
                                    selected = attachment != null,
                                    enabled = !vm.aiAttachmentLoading,
                                    onClick = {
                                        mediaLauncher.launch(
                                            arrayOf(
                                                "image/*", "video/*", "audio/*"
                                            )
                                        )
                                    }
                                )
                                FilterChip(
                                    label = stringResource(
                                        R.string.ai_voice_command
                                    ),
                                    selected = false,
                                    onClick = {
                                        val intent = Intent(
                                            RecognizerIntent
                                                .ACTION_RECOGNIZE_SPEECH
                                        ).apply {
                                            putExtra(
                                                RecognizerIntent
                                                    .EXTRA_LANGUAGE_MODEL,
                                                RecognizerIntent
                                                    .LANGUAGE_MODEL_FREE_FORM
                                            )
                                            putExtra(
                                                RecognizerIntent.EXTRA_LANGUAGE,
                                                Locale.getDefault().toLanguageTag()
                                            )
                                            putExtra(
                                                RecognizerIntent.EXTRA_PROMPT,
                                                voicePrompt
                                            )
                                        }
                                        val launched = runCatching {
                                            voiceLauncher.launch(intent)
                                        }.isSuccess
                                        if (!launched) {
                                            messages +=
                                                SerieeViewModel.AiChatMessage(
                                                    false, voiceFailedText
                                                )
                                        }
                                    }
                                )
                                if (attachment != null) {
                                    FilterChip(
                                        label = attachment.displayName
                                            .ifBlank { attachment.mimeType } +
                                            " ✕",
                                        selected = true,
                                        onClick = { vm.setAiAttachment(null) }
                                    )
                                }
                            }
                            AiChatInput(
                                busy = busy || vm.aiAttachmentLoading,
                                draft = vm.aiDraft,
                                onDraft = { vm.setAiDraft(it) },
                                onSend = { text ->
                                    if (send(text)) vm.setAiDraft("")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiChatInput(
    busy: Boolean,
    draft: String,
    onDraft: (String) -> Unit,
    onSend: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            SField(
                value = draft,
                onChange = { onDraft(it.take(4_000)) },
                placeholder = stringResource(R.string.ai_chat_hint),
                label = stringResource(R.string.ai_chat_hint)
            )
        }
        IconPillButton(
            icon = Icons.AutoMirrored.Filled.Send,
            contentDescription = stringResource(R.string.ai_send),
            onClick = { onSend(draft) },
            enabled = !busy && draft.isNotBlank()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSetupSection(
    vm: SerieeViewModel,
    config: AiConfig,
    hasKey: Boolean,
    onConfig: (AiConfig) -> Unit,
    onSaveKey: (String) -> Unit,
    loadKey: () -> String
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val keyDraft = vm.aiKeyDraft
    val fetchedModels = vm.aiFetchedModels
    val connectionStatus = vm.aiConnectionStatus
    var connectionBusy by remember { mutableStateOf(false) }
    val testOkTemplate = stringResource(R.string.ai_test_ok)
    val testFailTemplate = stringResource(R.string.ai_test_failed)
    val modelsLoadedTemplate = stringResource(R.string.ai_models_loaded)
    // Localised error texts captured for the IO callback (L7).
    val errorTexts = listOf(
        "missing-key", "missing-model", "endpoint-not-https",
        "empty-reply", "empty-model-list", "response-too-large",
        "blocked-safety", "reply-truncated", "media-unsupported-mime",
        "network"
    ).associateWith { aiErrorText(it) }
    val redirectText = stringResource(R.string.ai_error_redirect)
    val modelNotFoundTemplate = stringResource(R.string.ai_error_model_not_found)
    fun localise(code: String): String = when {
        code.startsWith("redirect-refused") -> redirectText
        code.startsWith("model-not-found") ->
            modelNotFoundTemplate.format(code.substringAfter(": ").trim())
        else -> errorTexts[code] ?: code
    }

    fun runConnectionAction(test: Boolean) {
        if (connectionBusy) return
        // Test/fetch use the draft key when present, so what is
        // tested is what the user just typed (hunt9 L6).
        val draftKey = keyDraft.trim()
        if (draftKey.isBlank() && !hasKey) return
        connectionBusy = true
        vm.setAiConnectionStatus(null)
        val snapshot = config
        val keySnapshot = draftKey
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val key = keySnapshot.ifBlank { loadKey() }
                    if (test) {
                        AiClient.testConnection(snapshot, key) to
                            emptyList<String>()
                    } else {
                        val models = AiClient.listModels(snapshot, key)
                        models.size to models
                    }
                }
            }
            connectionBusy = false
            // Ignore a result for a provider/endpoint/key the user
            // has since moved away from (L6).
            if (config.provider != snapshot.provider ||
                config.effectiveEndpoint != snapshot.effectiveEndpoint
            ) {
                return@launch
            }
            vm.setAiConnectionStatus(
                result.fold(
                    onSuccess = { (count, models) ->
                        if (!test) vm.setAiFetchedModels(models)
                        if (test) {
                            testOkTemplate.format(snapshot.effectiveModel, count)
                        } else {
                            modelsLoadedTemplate.format(count)
                        }
                    },
                    onFailure = { e ->
                        testFailTemplate.format(
                            localise(
                                (e as? AiException)?.message ?: "network"
                            )
                        )
                    }
                )
            )
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .themedSurface(SerieeShape.card, p.card)
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.ai_setup_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = p.text
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_enabled),
                selected = config.enabled,
                onClick = { onConfig(config.copy(enabled = !config.enabled)) }
            )
        }
        FieldLabel(stringResource(R.string.ai_provider))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiProvider.entries.forEach { provider ->
                FilterChip(
                    label = provider.label,
                    selected = config.provider == provider,
                    onClick = { onConfig(config.switchProvider(provider)) }
                )
            }
        }
        Text(
            stringResource(R.string.ai_provider_key_hint),
            fontSize = 12.sp,
            color = p.muted
        )
        FieldLabel(stringResource(R.string.ai_model))
        SField(
            value = config.model,
            onChange = { onConfig(config.copy(model = it.take(200))) },
            placeholder = config.provider.defaultModel,
            label = stringResource(R.string.ai_model)
        )
        val modelChoices = (config.provider.suggestedModels + fetchedModels)
            .distinct()
        if (modelChoices.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modelChoices.forEach { model ->
                    FilterChip(
                        label = model,
                        selected = config.effectiveModel == model,
                        onClick = { onConfig(config.copy(model = model)) }
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_fetch_models),
                selected = false,
                enabled = (hasKey || keyDraft.isNotBlank()) && !connectionBusy,
                onClick = { runConnectionAction(test = false) }
            )
            FilterChip(
                label = stringResource(R.string.ai_test_connection),
                selected = false,
                enabled = (hasKey || keyDraft.isNotBlank()) && !connectionBusy,
                onClick = { runConnectionAction(test = true) }
            )
        }
        connectionStatus?.let { status ->
            SelectionContainer {
                Text(status, fontSize = 13.sp, color = p.muted)
            }
        }
        if (config.provider == AiProvider.Custom) {
            FieldLabel(stringResource(R.string.ai_endpoint))
            SField(
                value = config.endpoint,
                onChange = { onConfig(config.copy(endpoint = it.take(500))) },
                placeholder = "https://…/v1",
                label = stringResource(R.string.ai_endpoint),
                keyboardType = KeyboardType.Uri
            )
        }
        FieldLabel(stringResource(R.string.ai_api_key))
        SField(
            value = keyDraft,
            onChange = { vm.setAiKeyDraft(it) },
            placeholder = if (hasKey) "••••••••"
            else stringResource(R.string.ai_api_key),
            label = stringResource(R.string.ai_api_key),
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation()
        )
        Text(
            stringResource(R.string.ai_api_key_hint),
            fontSize = 12.sp,
            color = p.muted
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_save_key),
                selected = false,
                enabled = keyDraft.isNotBlank(),
                onClick = {
                    onSaveKey(keyDraft.trim())
                    vm.setAiKeyDraft("")
                }
            )
            if (hasKey) {
                FilterChip(
                    label = stringResource(R.string.ai_clear_key),
                    selected = false,
                    onClick = { onSaveKey("") }
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_scope_share),
                selected = config.shareLibrary,
                onClick = {
                    onConfig(config.copy(shareLibrary = !config.shareLibrary))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_add),
                selected = config.allowAdd,
                onClick = { onConfig(config.copy(allowAdd = !config.allowAdd)) }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_edit),
                selected = config.allowEdit,
                onClick = { onConfig(config.copy(allowEdit = !config.allowEdit)) }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_delete),
                selected = config.allowDelete,
                onClick = {
                    onConfig(config.copy(allowDelete = !config.allowDelete))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_theme),
                selected = config.allowTheme,
                onClick = {
                    onConfig(config.copy(allowTheme = !config.allowTheme))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_automation),
                selected = config.allowAutomation,
                onClick = {
                    onConfig(
                        config.copy(allowAutomation = !config.allowAutomation)
                    )
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_remember),
                selected = config.allowRemember,
                onClick = {
                    onConfig(config.copy(allowRemember = !config.allowRemember))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_schedule),
                selected = config.allowSchedule,
                onClick = {
                    onConfig(config.copy(allowSchedule = !config.allowSchedule))
                }
            )
        }
        FieldLabel(stringResource(R.string.ai_safety_mode))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_safety_read),
                selected = config.safetyMode == AiSafetyMode.ReadOnly,
                onClick = {
                    onConfig(config.copy(safetyMode = AiSafetyMode.ReadOnly))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_safety_suggest),
                selected = config.safetyMode == AiSafetyMode.SuggestOnly,
                onClick = {
                    onConfig(config.copy(safetyMode = AiSafetyMode.SuggestOnly))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_safety_edit),
                selected = config.safetyMode == AiSafetyMode.EditWithApproval,
                onClick = {
                    onConfig(
                        config.copy(safetyMode = AiSafetyMode.EditWithApproval)
                    )
                }
            )
        }
        FilterChip(
            label = stringResource(R.string.ai_voice_reply),
            selected = config.voiceReply,
            onClick = { onConfig(config.copy(voiceReply = !config.voiceReply)) }
        )
        Text(
            stringResource(R.string.ai_privacy_title),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = p.text
        )
        Text(
            stringResource(R.string.ai_privacy_body),
            fontSize = 13.sp,
            color = p.muted
        )
        FilterChip(
            label = stringResource(R.string.ai_privacy_ack),
            selected = config.privacyAck,
            onClick = { onConfig(config.withPrivacyAck(!config.privacyAck)) }
        )
    }
}

@Composable
private fun AiPlanSection(
    plan: AiPlan?,
    items: List<com.seriee.app.data.MediaItem>,
    config: AiConfig,
    vm: SerieeViewModel,
    confirmArmed: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val p = LocalPalette.current
    if (plan == null) {
        Text(
            stringResource(R.string.ai_plan_empty),
            fontSize = 15.sp,
            color = p.muted,
            modifier = Modifier.padding(8.dp)
        )
        return
    }
    val canApply = config.safetyMode == AiSafetyMode.EditWithApproval &&
        plan.actions.any { it.isMutating }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (plan.message.isNotBlank()) {
            SelectionContainer {
                Text(plan.message, fontSize = 15.sp, color = p.text)
            }
        }
        if (config.safetyMode != AiSafetyMode.EditWithApproval &&
            plan.actions.any { it.isMutating }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .themedSurface(SerieeShape.card, p.chip)
                    .padding(12.dp)
            ) {
                Text(
                    stringResource(
                        if (config.safetyMode == AiSafetyMode.ReadOnly) {
                            R.string.ai_plan_readonly_note
                        } else {
                            R.string.ai_plan_suggest_note
                        }
                    ),
                    fontSize = 14.sp,
                    color = p.text
                )
            }
        }
        if (plan.needsExtraConfirm) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .themedSurface(SerieeShape.card, p.chip)
                    .padding(12.dp)
            ) {
                Text(
                    stringResource(R.string.ai_plan_destructive),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.danger
                )
            }
        }
        plan.actions.forEach { action ->
            val verb = stringResource(
                when (action) {
                    is AiAction.Add -> R.string.ai_action_add
                    is AiAction.Edit -> R.string.ai_action_edit
                    is AiAction.Delete -> R.string.ai_action_delete
                    is AiAction.Suggest -> R.string.ai_action_suggest
                    is AiAction.ListTitles -> R.string.ai_action_list
                    is AiAction.Theme -> R.string.ai_action_theme
                    is AiAction.Automation -> R.string.ai_action_automation
                    is AiAction.Remember -> R.string.ai_action_remember
                    is AiAction.Schedule -> R.string.ai_action_schedule
                }
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .themedSurface(SerieeShape.card, p.card)
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelectionContainer {
                        Text(
                            "$verb — ${action.describe(items)}",
                            fontSize = 15.sp,
                            color = if (action.isDestructive) p.danger else p.text
                        )
                    }
                    if (action is AiAction.Theme) {
                        // Swatches in the theme's own colours, framed
                        // by the active theme's card (hunt9 M13).
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            aiThemeSwatches(action.code).forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            Color(argb.toInt()),
                                            SerieeShape.card
                                        )
                                )
                            }
                        }
                    }
                    if (action is AiAction.Automation && action.enabled) {
                        // Full impact: master switch + every rule that
                        // will be active after approval (hunt9 M3).
                        val automation = vm.automationConfig
                        val rule = com.seriee.app.data.AutomationRule
                            .fromName(action.rule)
                        val activeAfter = (automation.enabledRules +
                            listOfNotNull(rule)).joinToString(", ") { it.name }
                        SelectionContainer {
                            Text(
                                "Master switch: " +
                                    (if (automation.masterEnabled) {
                                        "already on"
                                    } else {
                                        "will be turned ON"
                                    }) +
                                    "\nRules active after approval: " +
                                    activeAfter.ifBlank { "(none)" },
                                fontSize = 13.sp,
                                color = p.muted
                            )
                        }
                    }
                }
            }
        }
        if (canApply) {
            PrimaryButton(
                text = stringResource(
                    if (plan.needsExtraConfirm && confirmArmed) {
                        R.string.ai_plan_approve_confirm
                    } else {
                        R.string.ai_plan_approve
                    }
                ),
                onClick = onApprove
            )
        }
        FilterChip(
            label = stringResource(R.string.ai_plan_reject),
            selected = false,
            onClick = onReject
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AiHistorySection(
    audit: List<AiAuditEntry>,
    onUndo: (AiAuditEntry) -> Unit,
    onClear: () -> Unit
) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            stringResource(R.string.ai_history_retention),
            fontSize = 12.sp,
            color = p.muted
        )
        if (audit.isEmpty()) {
            Text(
                stringResource(R.string.ai_history_empty),
                fontSize = 15.sp,
                color = p.muted,
                modifier = Modifier.padding(8.dp)
            )
            return@Column
        }
        FilterChip(
            label = stringResource(R.string.ai_history_clear),
            selected = false,
            onClick = onClear
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(audit, key = { it.id }) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .themedSurface(SerieeShape.card, p.card)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        DateFormat.getDateTimeInstance()
                            .format(Date(entry.atMillis)),
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    SelectionContainer {
                        Text(entry.summary, fontSize = 15.sp, color = p.text)
                    }
                    if (entry.undone) {
                        Text(
                            stringResource(R.string.ai_undone),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                    } else {
                        FilterChip(
                            label = stringResource(R.string.ai_undo),
                            selected = false,
                            onClick = { onUndo(entry) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiToolsSection(
    vm: SerieeViewModel,
    config: AiConfig,
    screenContext: AiScreenContext,
    memories: List<com.seriee.app.data.AiMemoryEntry>,
    scheduled: List<com.seriee.app.data.AiScheduledTask>,
    hasAttachment: Boolean,
    onLocalPlan: (AiPlan) -> Unit,
    onPrompt: (String) -> Unit,
    onDeleteMemory: (com.seriee.app.data.AiMemoryEntry) -> Unit,
    onToggleTask: (com.seriee.app.data.AiScheduledTask) -> Unit,
    onDeleteTask: (com.seriee.app.data.AiScheduledTask) -> Unit,
    onRunDue: (com.seriee.app.data.AiScheduledTask) -> Unit
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var importText by rememberSaveable { mutableStateOf("") }
    var themeText by rememberSaveable { mutableStateOf("") }
    var automationText by rememberSaveable { mutableStateOf("") }
    var toolBusy by remember { mutableStateOf(false) }
    val mediaDetailNeedsAttachment =
        stringResource(R.string.ai_media_detail_needs_attachment)

    // Local tools run off the main thread (hunt9 M15); a second tap
    // while one runs is ignored instead of queueing duplicate plans.
    fun runLocal(block: () -> AiPlan) {
        if (toolBusy) return
        toolBusy = true
        scope.launch {
            val plan = withContext(Dispatchers.Default) {
                runCatching { block() }.getOrElse {
                    AiPlan(message = "That tool failed on this library; nothing was changed.")
                }
            }
            toolBusy = false
            onLocalPlan(plan)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.ai_tools_hint),
            fontSize = 13.sp,
            color = p.muted
        )
        if (toolBusy) {
            Text(
                stringResource(R.string.ai_tools_busy),
                fontSize = 13.sp,
                color = p.muted
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_tool_audit),
                selected = false,
                enabled = !toolBusy,
                onClick = { runLocal { auditLibrary(vm.items).second } }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_recommend),
                selected = false,
                enabled = !toolBusy,
                onClick = { runLocal { explainedRecommendations(vm.items) } }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_planner),
                selected = false,
                enabled = !toolBusy,
                onClick = { runLocal { watchPlannerPlan(vm.items) } }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_stats),
                selected = false,
                enabled = !toolBusy,
                onClick = {
                    runLocal { AiPlan(message = statsInsights(vm.items)) }
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_health),
                selected = false,
                enabled = !toolBusy,
                onClick = {
                    runLocal {
                        AiPlan(
                            message = dataHealthReport(
                                items = vm.items,
                                lastBackupMillis = vm.loadLastBackupAt(),
                                nowMillis = System.currentTimeMillis(),
                                autoBackupEnabled = vm.autoBackupEnabled,
                                aiAuditCount = vm.loadAiAudit().size,
                                aiMemoryCount = vm.loadAiMemories().size,
                                aiScheduledCount =
                                    vm.loadAiScheduledTasks().size
                            )
                        )
                    }
                }
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                label = stringResource(R.string.ai_tool_recap),
                selected = false,
                onClick = {
                    onPrompt(
                        if (screenContext.detailTitle.isNotBlank()) {
                            "Recap what I have watched so far for " +
                                "\"${screenContext.detailTitle}\", with " +
                                "NO spoilers beyond my progress."
                        } else {
                            "Recap what I have watched so far for my " +
                                "current Watching titles, with NO " +
                                "spoilers beyond my progress."
                        }
                    )
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_translate),
                selected = false,
                onClick = {
                    onPrompt(
                        if (screenContext.detailTitle.isNotBlank()) {
                            "Translate the title and synopsis of " +
                                "\"${screenContext.detailTitle}\" into " +
                                "my language; keep names intact."
                        } else {
                            "Translate the title and synopsis of the " +
                                "title in context into my language; " +
                                "keep names intact."
                        }
                    )
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_media_detail),
                selected = false,
                onClick = {
                    if (!hasAttachment) {
                        onLocalPlan(
                            AiPlan(message = mediaDetailNeedsAttachment)
                        )
                    } else {
                        onPrompt(
                            "Identify the attached media and propose its " +
                                "full detail info (title, type, status, " +
                                "tags, episodes, description) as an " +
                                "add action."
                        )
                    }
                }
            )
        }
        FieldLabel(stringResource(R.string.ai_tool_import))
        SField(
            value = importText,
            onChange = { importText = it.take(50_000) },
            placeholder = stringResource(R.string.ai_tool_import_hint),
            label = stringResource(R.string.ai_tool_import)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_import_run),
            selected = false,
            enabled = importText.isNotBlank() && !toolBusy,
            onClick = { runLocal { smartImportPlan(importText) } }
        )
        FieldLabel(stringResource(R.string.ai_tool_theme))
        SField(
            value = themeText,
            onChange = { themeText = it.take(500) },
            placeholder = stringResource(R.string.ai_tool_theme_hint),
            label = stringResource(R.string.ai_tool_theme)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_theme_run),
            selected = false,
            enabled = themeText.isNotBlank() && !toolBusy,
            onClick = {
                runLocal {
                    // Build on the current theme so accessibility
                    // settings and extras survive (hunt9 M13).
                    designThemePlan(
                        themeText,
                        ThemePresetCodec.decode(vm.themeCode())
                    )
                }
            }
        )
        FieldLabel(stringResource(R.string.ai_tool_automation))
        SField(
            value = automationText,
            onChange = { automationText = it.take(500) },
            placeholder = stringResource(R.string.ai_tool_automation_hint),
            label = stringResource(R.string.ai_tool_automation)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_automation_run),
            selected = false,
            enabled = automationText.isNotBlank() && !toolBusy,
            onClick = { runLocal { automationFromWords(automationText) } }
        )
        Text(
            stringResource(R.string.ai_memory_title),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = p.text
        )
        if (memories.isEmpty()) {
            Text(
                stringResource(R.string.ai_memory_empty),
                fontSize = 13.sp,
                color = p.muted
            )
        }
        memories.forEach { entry ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        entry.text,
                        fontSize = 14.sp,
                        color = p.text
                    )
                }
                FilterChip(
                    label = stringResource(R.string.ai_delete),
                    selected = false,
                    onClick = { onDeleteMemory(entry) }
                )
            }
        }
        Text(
            stringResource(R.string.ai_scheduled_title),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = p.text
        )
        if (scheduled.isEmpty()) {
            Text(
                stringResource(R.string.ai_scheduled_empty),
                fontSize = 13.sp,
                color = p.muted
            )
        }
        scheduled.forEach { task ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .themedSurface(SerieeShape.card, p.card)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectionContainer {
                    Text(task.text, fontSize = 14.sp, color = p.text)
                }
                Text(
                    stringResource(
                        R.string.ai_scheduled_every,
                        task.intervalDays
                    ) + if (task.isDue(System.currentTimeMillis())) {
                        " · " + stringResource(R.string.ai_scheduled_due)
                    } else "",
                    fontSize = 12.sp,
                    color = p.muted
                )
                if (task.lastResult.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            stringResource(
                                R.string.ai_scheduled_last_result,
                                task.lastResult
                            ),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        label = stringResource(R.string.ai_scheduled_run),
                        selected = false,
                        enabled = task.enabled,
                        onClick = { onRunDue(task) }
                    )
                    FilterChip(
                        label = stringResource(
                            if (task.enabled) R.string.ai_disable
                            else R.string.ai_enable
                        ),
                        selected = task.enabled,
                        onClick = { onToggleTask(task) }
                    )
                    FilterChip(
                        label = stringResource(R.string.ai_delete),
                        selected = false,
                        onClick = { onDeleteTask(task) }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
