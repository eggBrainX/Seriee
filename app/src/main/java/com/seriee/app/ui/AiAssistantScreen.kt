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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.seriee.app.data.buildAiSystemPrompt
import com.seriee.app.data.parseAiPlan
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

internal enum class AiTab { Chat, Plan, History }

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
fun AiAssistantDialog(vm: SerieeViewModel, onDismiss: () -> Unit) {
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

    fun saveConfig(updated: AiConfig) {
        config = updated
        vm.saveAiConfig(updated)
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || busy) return
        messages += AiChatMessage(true, text)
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
                        systemPrompt = buildAiSystemPrompt(snapshotConfig, snapshotItems),
                        userMessage = text
                    )
                }
            }
            busy = false
            reply.onSuccess { raw ->
                val plan = parseAiPlan(raw)
                messages += AiChatMessage(false, plan.message)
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
                            AiTab.History -> AiHistorySection(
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
                        AiChatInput(busy = busy, onSend = ::send)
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

>>>>>>> 22a722c8 (fix(ai): tab tap closes setup panel, stable typing layout)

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
