package com.seriee.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.seriee.app.data.AiAuditEntry
import com.seriee.app.data.AiClient
import com.seriee.app.data.AiConfig
import com.seriee.app.data.AiException
import com.seriee.app.data.AiPlan
import com.seriee.app.data.AiProvider
import com.seriee.app.data.AiAttachment
import com.seriee.app.data.AiSafetyMode
import com.seriee.app.data.AiScreenContext
import com.seriee.app.data.aiProviderSupports
import com.seriee.app.data.auditLibrary
import com.seriee.app.data.automationFromWords
import com.seriee.app.data.buildAiSystemPrompt
import com.seriee.app.data.dataHealthReport
import com.seriee.app.data.designThemePlan
import com.seriee.app.data.explainedRecommendations
import com.seriee.app.data.parseAiPlan
import com.seriee.app.data.smartImportPlan
import com.seriee.app.data.statsInsights
import com.seriee.app.data.watchPlannerPlan
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Full-screen AI assistant (issue #611), opened from the sparkle
 * button right of the bell. Chat / Plan / History tabs per the
 * approved mockup. The model only ever proposes a structured plan;
 * applying it is a separate, explicit tap, destructive or mass plans
 * need a second confirmation tap, and every applied plan can be
 * undone from History. All surfaces route through the themed tokens.
 */
private data class AiChatMessage(val fromUser: Boolean, val text: String)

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

@Composable
fun AiAssistantDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
    screenContext: AiScreenContext = AiScreenContext()
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(vm.loadAiConfig()) }
    var hasKey by remember { mutableStateOf(vm.loadAiApiKey().isNotBlank()) }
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
    val messages = remember { mutableStateListOf(AiChatMessage(false, welcome)) }
    var busy by remember { mutableStateOf(false) }
    var pendingPlan by remember { mutableStateOf<AiPlan?>(null) }
    var confirmArmed by remember { mutableStateOf(false) }
    var audit by remember { mutableStateOf(vm.loadAiAudit()) }
    val setupNeeded = stringResource(R.string.ai_setup_needed)
    val errorTemplate = stringResource(R.string.ai_error)
    val appliedTemplate = stringResource(R.string.ai_plan_applied)
    val skippedTemplate = stringResource(R.string.ai_plan_skipped)
    val mediaTooBig = stringResource(R.string.ai_media_too_big)
    val mediaUnsupported = stringResource(R.string.ai_media_unsupported)
    val context = LocalContext.current
    var attachment by remember { mutableStateOf<AiAttachment?>(null) }
    var memories by remember { mutableStateOf(vm.loadAiMemories()) }
    var scheduled by remember { mutableStateOf(vm.loadAiScheduledTasks()) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        onDispose { tts?.shutdown() }
    }
    fun speak(text: String) {
        if (!config.voiceReply) return
        val engine = tts ?: TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "ai")
            }
        }.also { tts = it }
        engine.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "ai")
    }

    fun saveConfig(updated: AiConfig) {
        config = updated
        vm.saveAiConfig(updated)
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || busy) return
        val attached = attachment
        attachment = null
        messages += AiChatMessage(
            true,
            text + if (attached != null) {
                "\n[${attached.displayName.ifBlank { attached.mimeType }}]"
            } else ""
        )
        if (attached != null &&
            !aiProviderSupports(config.provider, attached.kind)
        ) {
            messages += AiChatMessage(
                false,
                mediaUnsupported.format(config.provider.label, attached.kind.name)
            )
            return
        }
        if (!config.enabled || !hasKey || !config.privacyAck) {
            messages += AiChatMessage(false, setupNeeded)
            applyUiState(AiUiState(tab = AiTab.Chat, showSetup = true))
            return
        }
        busy = true
        val snapshotConfig = config
        val snapshotItems = vm.items
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                runCatching {
                    AiClient.chat(
                        config = snapshotConfig,
                        apiKey = vm.loadAiApiKey(),
                        systemPrompt = buildAiSystemPrompt(
                            snapshotConfig, snapshotItems,
                            screenContext, memories
                        ),
                        userMessage = text,
                        attachment = attached
                    )
                }
            }
            busy = false
            reply.onSuccess { raw ->
                val plan = parseAiPlan(raw)
                messages += AiChatMessage(false, plan.message)
                speak(plan.message)
                if (plan.actions.isNotEmpty()) {
                    pendingPlan = plan
                    confirmArmed = false
                    selectTab(AiTab.Plan)
                }
            }.onFailure { error ->
                val code = (error as? AiException)?.message ?: "network"
                messages += AiChatMessage(false, errorTemplate.format(code))
            }
        }
    }

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val mime = resolver.getType(uri) ?: "image/jpeg"
                    val bytes = resolver.openInputStream(uri)?.use {
                        it.readBytes()
                    } ?: error("unreadable")
                    if (bytes.size > AiAttachment.MAX_BYTES) {
                        error("too-big")
                    }
                    AiAttachment(
                        mimeType = mime,
                        base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                        displayName = uri.lastPathSegment.orEmpty()
                    )
                }
            }
            loaded.onSuccess { attachment = it }
                .onFailure {
                    messages += AiChatMessage(false, mediaTooBig)
                }
        }
    }
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) send(spoken)
        }
    }
    fun showLocalPlan(plan: AiPlan) {
        messages += AiChatMessage(false, plan.message)
        speak(plan.message)
        if (plan.actions.isNotEmpty()) {
            pendingPlan = plan
            confirmArmed = false
            selectTab(AiTab.Plan)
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
                        // IME + nav bar as one union inset: the input bar
                        // rides the keyboard in a single stable relayout
                        // instead of the dialog window resizing under the
                        // content every keyboard animation frame (the
                        // typing shake Egi reported).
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
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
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
                            // The panel owns the content area while open;
                            // it no longer stacks above the tab content
                            // and pushes the chat/input around. Any tab
                            // tap closes it (selectTab), gear toggles it.
                            AiSetupSection(
                                config = config,
                                hasKey = hasKey,
                                onConfig = ::saveConfig,
                                onSaveKey = { key ->
                                    vm.saveAiApiKey(key)
                                    hasKey = key.isNotBlank()
                                },
                                loadKey = { vm.loadAiApiKey() }
                            )
                        } else when (uiState.tab) {
                            AiTab.Plan -> AiPlanSection(
                                plan = pendingPlan,
                                items = vm.items,
                                confirmArmed = confirmArmed,
                                onApprove = {
                                    val plan = pendingPlan ?: return@AiPlanSection
                                    if (plan.needsExtraConfirm && !confirmArmed) {
                                        confirmArmed = true
                                        return@AiPlanSection
                                    }
                                    val result = vm.applyAiPlan(plan, config)
                                    pendingPlan = null
                                    confirmArmed = false
                                    audit = vm.loadAiAudit()
                                    messages += AiChatMessage(
                                        false,
                                        appliedTemplate.format(
                                            result.applied.joinToString("; ")
                                        ) + if (result.skipped.isNotEmpty()) {
                                            "\n" + skippedTemplate.format(
                                                result.skipped.joinToString("; ")
                                            )
                                        } else ""
                                    )
                                    selectTab(AiTab.History)
                                },
                                onReject = {
                                    pendingPlan = null
                                    confirmArmed = false
                                    selectTab(AiTab.Chat)
                                }
                            )
                            AiTab.Tools -> AiToolsSection(
                                vm = vm,
                                memories = memories,
                                scheduled = scheduled,
                                onLocalPlan = ::showLocalPlan,
                                onPrompt = { prompt ->
                                    selectTab(AiTab.Chat)
                                    send(prompt)
                                },
                                onDeleteMemory = { entry ->
                                    memories = memories.filterNot { it.id == entry.id }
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
                                    scheduled = scheduled.filterNot { it.id == task.id }
                                    vm.saveAiScheduledTasks(scheduled)
                                },
                                onRunDue = { task ->
                                    scheduled = scheduled.map {
                                        if (it.id == task.id) {
                                            it.copy(
                                                lastRunMillis =
                                                    System.currentTimeMillis()
                                            )
                                        } else it
                                    }
                                    vm.saveAiScheduledTasks(scheduled)
                                    selectTab(AiTab.Chat)
                                    send(task.text)
                                }
                            )
                            AiTab.History -> AiHistorySection(
>>>>>>> bb7d70d8 (feat(ai): mastery pack — media, audit, planner, theme, voice, memory, safety modes (#620))

                                audit = audit,
                                onUndo = { entry ->
                                    vm.undoAiAudit(entry)
                                    audit = vm.loadAiAudit()
                                }
                            )
                            else -> {
                                val listState = rememberLazyListState()
                                LaunchedEffect(messages.size, busy) {
                                    val last = messages.size - 1 + if (busy) 1 else 0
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
                                        // Append-only list: identity key keeps
                                        // bubbles stable across recompositions
                                        // while typing in the input bar.
                                        System.identityHashCode(message)
                                    }
                                ) { message ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (message.fromUser) {
                                            Arrangement.End
                                        } else Arrangement.Start
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.85f)
                                                .themedSurface(
                                                    SerieeShape.card,
                                                    if (message.fromUser) p.primary else p.card
                                                )
                                                .padding(12.dp)
                                        ) {
                                            Text(
                                                message.text,
                                                fontSize = 15.sp,
                                                color = if (message.fromUser) {
                                                    p.onPrimary
                                                } else p.text
                                            )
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            FilterChip(
                                label = stringResource(R.string.ai_attach_media),
                                selected = attachment != null,
                                onClick = {
                                    mediaLauncher.launch(
                                        arrayOf("image/*", "video/*", "audio/*")
                                    )
                                }
                            )
                            FilterChip(
                                label = stringResource(R.string.ai_voice_command),
                                selected = false,
                                onClick = {
                                    val intent = Intent(
                                        RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                                    ).apply {
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                        )
                                    }
                                    runCatching { voiceLauncher.launch(intent) }
                                }
                            )
                            if (attachment != null) {
                                FilterChip(
                                    label = attachment!!.displayName
                                        .ifBlank { attachment!!.mimeType } + " ✕",
                                    selected = true,
                                    onClick = { attachment = null }
                                )
                            }
                        }
                            AiChatInput(busy = busy, onSend = ::send)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Chat input with its own draft state: keystrokes recompose only this
 * row, never the header, tabs or message list above it.
 */
@Composable
private fun AiChatInput(busy: Boolean, onSend: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            SField(
                value = draft,
                onChange = { draft = it },
                placeholder = stringResource(R.string.ai_chat_hint),
                label = stringResource(R.string.ai_chat_hint)
            )
        }
        IconPillButton(
            icon = Icons.AutoMirrored.Filled.Send,
            contentDescription = stringResource(R.string.ai_send),
            onClick = {
                val text = draft
                draft = ""
                onSend(text)
            },
            enabled = !busy && draft.isNotBlank()
        )
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSetupSection(
    config: AiConfig,
    hasKey: Boolean,
    onConfig: (AiConfig) -> Unit,
    onSaveKey: (String) -> Unit,
    loadKey: () -> String
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var keyDraft by remember { mutableStateOf("") }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var connectionStatus by remember { mutableStateOf<String?>(null) }
    var connectionBusy by remember { mutableStateOf(false) }
    val testOkTemplate = stringResource(R.string.ai_test_ok)
    val testFailTemplate = stringResource(R.string.ai_test_failed)
    val modelsLoadedTemplate = stringResource(R.string.ai_models_loaded)

    fun runConnectionAction(test: Boolean) {
        if (connectionBusy) return
        connectionBusy = true
        connectionStatus = null
        val snapshot = config
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val key = loadKey()
                    if (test) AiClient.testConnection(snapshot, key)
                    else AiClient.listModels(snapshot, key).also { fetchedModels = it }.size
                }
            }
            connectionBusy = false
            connectionStatus = result.fold(
                onSuccess = { count ->
                    if (test) testOkTemplate.format(snapshot.effectiveModel, count)
                    else modelsLoadedTemplate.format(count)
                },
                onFailure = { e ->
                    testFailTemplate.format((e as? AiException)?.message ?: "network")
                }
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
                    onClick = {
                        fetchedModels = emptyList()
                        connectionStatus = null
                        onConfig(config.copy(provider = provider, model = ""))
                    }
                )
            }
        }
        FieldLabel(stringResource(R.string.ai_model))
        SField(
            value = config.model,
            onChange = { onConfig(config.copy(model = it)) },
            placeholder = config.provider.defaultModel,
            label = stringResource(R.string.ai_model)
        )
        val modelChoices = (config.provider.suggestedModels + fetchedModels).distinct()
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_fetch_models),
                selected = false,
                enabled = hasKey && !connectionBusy,
                onClick = { runConnectionAction(test = false) }
            )
            FilterChip(
                label = stringResource(R.string.ai_test_connection),
                selected = false,
                enabled = hasKey && !connectionBusy,
                onClick = { runConnectionAction(test = true) }
            )
        }
        connectionStatus?.let { status ->
            Text(status, fontSize = 13.sp, color = p.muted)
        }
        if (config.provider == AiProvider.Custom) {
            FieldLabel(stringResource(R.string.ai_endpoint))
            SField(
                value = config.endpoint,
                onChange = { onConfig(config.copy(endpoint = it)) },
                placeholder = "https://…/v1",
                label = stringResource(R.string.ai_endpoint),
                keyboardType = KeyboardType.Uri
            )
        }
        FieldLabel(stringResource(R.string.ai_api_key))
        SField(
            value = keyDraft,
            onChange = { keyDraft = it },
            placeholder = if (hasKey) "••••••••" else stringResource(R.string.ai_api_key),
            label = stringResource(R.string.ai_api_key),
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation()
        )
        Text(
            stringResource(R.string.ai_api_key_hint),
            fontSize = 12.sp,
            color = p.muted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_save_key),
                selected = false,
                enabled = keyDraft.isNotBlank(),
                onClick = {
                    onSaveKey(keyDraft.trim())
                    keyDraft = ""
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_scope_share),
                selected = config.shareLibrary,
                onClick = { onConfig(config.copy(shareLibrary = !config.shareLibrary)) }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_add),
                selected = config.allowAdd,
                onClick = { onConfig(config.copy(allowAdd = !config.allowAdd)) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_scope_edit),
                selected = config.allowEdit,
                onClick = { onConfig(config.copy(allowEdit = !config.allowEdit)) }
            )
            FilterChip(
                label = stringResource(R.string.ai_scope_delete),
                selected = config.allowDelete,
                onClick = { onConfig(config.copy(allowDelete = !config.allowDelete)) }
            )
        }
        FieldLabel(stringResource(R.string.ai_safety_mode))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            onClick = { onConfig(config.copy(privacyAck = !config.privacyAck)) }
        )
    }
}

@Composable
private fun AiPlanSection(
    plan: AiPlan?,
    items: List<com.seriee.app.data.MediaItem>,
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
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (plan.message.isNotBlank()) {
            Text(plan.message, fontSize = 15.sp, color = p.text)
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
                Text(
                    "$verb — ${action.describe(items)}",
                    fontSize = 15.sp,
                    color = if (action.isDestructive) p.danger else p.text
                )
            }
        }
        PrimaryButton(
            text = stringResource(
                if (plan.needsExtraConfirm && confirmArmed) {
                    R.string.ai_plan_approve_confirm
                } else R.string.ai_plan_approve
            ),
            onClick = onApprove
        )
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
    onUndo: (AiAuditEntry) -> Unit
) {
    val p = LocalPalette.current
    if (audit.isEmpty()) {
        Text(
            stringResource(R.string.ai_history_empty),
            fontSize = 15.sp,
            color = p.muted,
            modifier = Modifier.padding(8.dp)
        )
        return
    }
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
                    DateFormat.getDateTimeInstance().format(Date(entry.atMillis)),
                    fontSize = 12.sp,
                    color = p.muted
                )
                Text(entry.summary, fontSize = 15.sp, color = p.text)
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


@Composable
private fun AiToolsSection(
    vm: SerieeViewModel,
    memories: List<com.seriee.app.data.AiMemoryEntry>,
    scheduled: List<com.seriee.app.data.AiScheduledTask>,
    onLocalPlan: (AiPlan) -> Unit,
    onPrompt: (String) -> Unit,
    onDeleteMemory: (com.seriee.app.data.AiMemoryEntry) -> Unit,
    onToggleTask: (com.seriee.app.data.AiScheduledTask) -> Unit,
    onDeleteTask: (com.seriee.app.data.AiScheduledTask) -> Unit,
    onRunDue: (com.seriee.app.data.AiScheduledTask) -> Unit
) {
    val p = LocalPalette.current
    var importText by rememberSaveable { mutableStateOf("") }
    var themeText by rememberSaveable { mutableStateOf("") }
    var automationText by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.ai_tools_hint),
            fontSize = 13.sp,
            color = p.muted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_tool_audit),
                selected = false,
                onClick = { onLocalPlan(auditLibrary(vm.items).second) }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_recommend),
                selected = false,
                onClick = { onLocalPlan(explainedRecommendations(vm.items)) }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_planner),
                selected = false,
                onClick = { onLocalPlan(watchPlannerPlan(vm.items)) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_tool_stats),
                selected = false,
                onClick = {
                    onLocalPlan(AiPlan(message = statsInsights(vm.items)))
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_health),
                selected = false,
                onClick = {
                    onLocalPlan(
                        AiPlan(
                            message = dataHealthReport(
                                items = vm.items,
                                lastBackupMillis = vm.loadLastBackupAt(),
                                nowMillis = System.currentTimeMillis(),
                                autoBackupEnabled = vm.autoBackupEnabled
                            )
                        )
                    )
                }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                label = stringResource(R.string.ai_tool_recap),
                selected = false,
                onClick = {
                    onPrompt(
                        "Recap what I have watched so far for the title in " +
                            "context (or my current Watching titles), with " +
                            "NO spoilers beyond my progress."
                    )
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_translate),
                selected = false,
                onClick = {
                    onPrompt(
                        "Translate the title and synopsis of the title in " +
                            "context into my language; keep names intact."
                    )
                }
            )
            FilterChip(
                label = stringResource(R.string.ai_tool_media_detail),
                selected = false,
                onClick = {
                    onPrompt(
                        "Identify the attached media and propose its full " +
                            "detail info (title, type, status, tags, " +
                            "episodes, description) as an add action."
                    )
                }
            )
        }
        FieldLabel(stringResource(R.string.ai_tool_import))
        SField(
            value = importText,
            onChange = { importText = it },
            placeholder = stringResource(R.string.ai_tool_import_hint),
            label = stringResource(R.string.ai_tool_import)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_import_run),
            selected = false,
            enabled = importText.isNotBlank(),
            onClick = { onLocalPlan(smartImportPlan(importText)) }
        )
        FieldLabel(stringResource(R.string.ai_tool_theme))
        SField(
            value = themeText,
            onChange = { themeText = it },
            placeholder = stringResource(R.string.ai_tool_theme_hint),
            label = stringResource(R.string.ai_tool_theme)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_theme_run),
            selected = false,
            enabled = themeText.isNotBlank(),
            onClick = { onLocalPlan(designThemePlan(themeText)) }
        )
        FieldLabel(stringResource(R.string.ai_tool_automation))
        SField(
            value = automationText,
            onChange = { automationText = it },
            placeholder = stringResource(R.string.ai_tool_automation_hint),
            label = stringResource(R.string.ai_tool_automation)
        )
        FilterChip(
            label = stringResource(R.string.ai_tool_automation_run),
            selected = false,
            enabled = automationText.isNotBlank(),
            onClick = { onLocalPlan(automationFromWords(automationText)) }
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
                Text(
                    entry.text,
                    fontSize = 14.sp,
                    color = p.text,
                    modifier = Modifier.weight(1f)
                )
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
                Text(task.text, fontSize = 14.sp, color = p.text)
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        label = stringResource(R.string.ai_scheduled_run),
                        selected = false,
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
