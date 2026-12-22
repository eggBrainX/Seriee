package com.seriee.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.seriee.app.R
import com.seriee.app.AutomationBusyKind
import com.seriee.app.SerieeViewModel
import com.seriee.app.data.AutomationAction
import com.seriee.app.data.AutomationRule
import java.text.DateFormat
import java.util.Date

/**
 * Automation rules settings (issue #426): master switch, one toggle per
 * rule, a preview of exactly what the enabled rules would change, a
 * run-now button, and the recent run log. Per-rule toggles stay visible
 * but disabled while the master switch is off, so it is always clear
 * that nothing can run.
 */
@Composable
fun AutomationRulesDialog(
    vm: SerieeViewModel,
    onDismiss: () -> Unit,
) {
    val p = LocalPalette.current
    val config = vm.automationConfig
    var preview by remember { mutableStateOf<List<AutomationAction>?>(null) }
    var lastRunCount by remember { mutableStateOf<Int?>(null) }
    // Background pass in flight (issue #536): every control that could
    // change what the pass computes — or queue a second pass — locks
    // until it lands, and a status row says what is happening.
    val busy = vm.automationBusy
    // Restore/migration owns the library (hunt8 A11): toggles and
    // passes lock until it finishes, matching the ViewModel guards.
    val libraryBusy = vm.processStatus != null || vm.migrationBusy
    val controlsEnabled = busy == null && !libraryBusy

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ProvideUiScaleDensity {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(if (p.isNeoBrutalist) 8.dp else 28.dp),
            color = if (p.isGlass) {
                p.surface.copy(alpha = if (p.isLight) 0.92f else 0.88f)
            } else {
                p.surface
            },
            border = BorderStroke(if (p.isNeoBrutalist) 2.5.dp else 1.dp, p.border),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.automation_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Text(
                    stringResource(R.string.automation_desc),
                    fontSize = 12.sp,
                    color = p.muted,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )

                if (libraryBusy) {
                    Text(
                        stringResource(R.string.process_busy),
                        fontSize = 12.sp,
                        color = p.muted,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
                SwitchRow(
                    title = stringResource(R.string.automation_master_title),
                    subtitle = stringResource(R.string.automation_master_desc),
                    checked = config.masterEnabled,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        preview = null
                        vm.setAutomationMasterEnabled(it)
                    },
                )
                HorizontalDivider(color = p.border)

                AutomationRule.entries.forEach { rule ->
                    SwitchRow(
                        title = stringResource(rule.titleRes),
                        subtitle = stringResource(rule.descRes),
                        checked = rule in config.enabledRules,
                        enabled = config.masterEnabled && controlsEnabled,
                        onCheckedChange = {
                            preview = null
                            vm.setAutomationRuleEnabled(rule, it)
                        },
                    )
                }

                HorizontalDivider(color = p.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PrimaryButton(
                        text = stringResource(R.string.automation_preview),
                        onClick = {
                            preview = null
                            vm.previewAutomation { preview = it }
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.automation_run_now),
                        onClick = {
                            preview = null
                            lastRunCount = null
                            vm.runAutomationNow { lastRunCount = it }
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier.weight(1f),
                    )
                }

                busy?.let { kind ->
                    LoadingStatusRow(
                        label = stringResource(
                            if (kind == AutomationBusyKind.Run) {
                                R.string.loading_automation_running
                            } else {
                                R.string.loading_automation_previewing
                            }
                        ),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }

                lastRunCount?.let { count ->
                    Text(
                        stringResource(R.string.automation_run_done, count),
                        fontSize = 12.sp,
                        color = p.muted,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }

                preview?.let { actions ->
                    Text(
                        stringResource(R.string.automation_preview_title, actions.size),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    if (actions.isEmpty()) {
                        Text(
                            stringResource(
                                if (config.masterEnabled) {
                                    R.string.automation_preview_empty
                                } else {
                                    R.string.automation_preview_off
                                }
                            ),
                            fontSize = 12.sp,
                            color = p.muted,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    } else {
                        actions.take(PREVIEW_LIMIT).forEach { action ->
                            Row(Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) {
                                Text(
                                    stringResource(action.rule.titleRes),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = p.text,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    action.itemTitle,
                                    fontSize = 12.sp,
                                    color = p.muted,
                                )
                            }
                        }
                        if (actions.size > PREVIEW_LIMIT) {
                            Text(
                                stringResource(
                                    R.string.automation_preview_more,
                                    actions.size - PREVIEW_LIMIT,
                                ),
                                fontSize = 12.sp,
                                color = p.muted,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }

                val log = vm.automationLog
                if (log.isNotEmpty()) {
                    HorizontalDivider(color = p.border)
                    Text(
                        stringResource(R.string.automation_log_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    log.take(LOG_LIMIT).forEach { entry ->
                        val whenText = remember(entry.atMillis) {
                            DateFormat.getDateTimeInstance(
                                DateFormat.SHORT,
                                DateFormat.SHORT,
                            ).format(Date(entry.atMillis))
                        }
                        Text(
                            stringResource(
                                R.string.automation_log_entry,
                                whenText,
                                entry.actionCount,
                            ),
                            fontSize = 12.sp,
                            color = p.muted,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                        )
                    }
                }

                Spacer(Modifier.padding(top = 8.dp))
                PrimaryButton(
                    text = stringResource(R.string.automation_close),
                    onClick = onDismiss,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
}
    }
}

private const val PREVIEW_LIMIT = 20
private const val LOG_LIMIT = 10
