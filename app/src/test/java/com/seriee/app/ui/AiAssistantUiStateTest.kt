package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI assistant tab / setup-panel rules (Egi device report 2026-12-30):
 * tapping Chat / Plan / History returns to that tab and closes the
 * Provider & key panel; only the gear toggles the panel.
 */
class AiAssistantUiStateTest {

    @Test
    fun tabTapClosesSetupPanel() {
        val open = AiUiState(tab = AiTab.Chat, showSetup = true)
        assertEquals(AiUiState(AiTab.Chat, false), open.selectTab(AiTab.Chat))
        assertEquals(AiUiState(AiTab.Plan, false), open.selectTab(AiTab.Plan))
        assertEquals(AiUiState(AiTab.History, false), open.selectTab(AiTab.History))
    }

    @Test
    fun gearTogglesSetupWithoutChangingTab() {
        val chat = AiUiState(tab = AiTab.Plan, showSetup = false)
        assertEquals(AiUiState(AiTab.Plan, true), chat.toggleSetup())
        assertEquals(chat, chat.toggleSetup().toggleSetup())
    }

    @Test
    fun chatInputOnlyOnChatTabWithPanelClosed() {
        assertTrue(AiUiState(AiTab.Chat, showSetup = false).showChatInput)
        assertFalse(AiUiState(AiTab.Chat, showSetup = true).showChatInput)
        assertFalse(AiUiState(AiTab.Plan, showSetup = false).showChatInput)
        assertFalse(AiUiState(AiTab.History, showSetup = false).showChatInput)
    }
}
