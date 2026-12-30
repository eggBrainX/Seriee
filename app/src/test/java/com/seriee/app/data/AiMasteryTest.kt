package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AI mastery pack: pure logic, fictional titles only. */
class AiMasteryTest {

    private fun item(
        id: String,
        title: String,
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        currentEp: Int = 3,
        totalEp: Int = 12,
        tags: List<String> = listOf("Drama"),
        poster: String = "https://example.invalid/p.jpg",
        description: String = "Fictional."
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = poster,
        currentEp = currentEp,
        totalEp = totalEp,
        rating = rating,
        tags = tags,
        description = description,
        seasons = listOf(Season(number = 1, currentEp = currentEp, totalEp = totalEp))
    )

    @Test
    fun mediaCapabilityIsHonestPerProvider() {
        assertTrue(aiProviderSupports(AiProvider.Gemini, AiAttachment.Kind.Video))
        assertTrue(aiProviderSupports(AiProvider.Gemini, AiAttachment.Kind.Audio))
        assertTrue(aiProviderSupports(AiProvider.Claude, AiAttachment.Kind.Image))
        assertFalse(aiProviderSupports(AiProvider.Claude, AiAttachment.Kind.Video))
        assertFalse(aiProviderSupports(AiProvider.OpenAi, AiAttachment.Kind.Audio))
        assertFalse(aiProviderSupports(AiProvider.Custom, AiAttachment.Kind.Other))
    }

    @Test
    fun auditFindsDuplicatesAndProgressFixes() {
        val items = listOf(
            item("a", "Moon Harbor", currentEp = 8, rating = 4),
            item("b", "moon harbor!", currentEp = 2, rating = 5),
            item("c", "Paper Moon Cafe", status = WatchStatus.Completed, currentEp = 3),
            item("d", "Clockwork Garden", poster = "", description = "", tags = emptyList())
        )
        val (findings, plan) = auditLibrary(items)
        assertTrue(findings.any { it.kind == "duplicate" })
        assertTrue(findings.any { it.kind == "poster" })
        assertTrue(plan.actions.any { it is AiAction.Delete && it.id == "b" })
        assertTrue(plan.actions.any {
            it is AiAction.Edit && it.id == "a" && it.rating == 5
        })
        assertTrue(plan.actions.any {
            it is AiAction.Edit && it.id == "c" && it.status == WatchStatus.Watching
        })
    }

    @Test
    fun auditDoesNotFlagPerSeasonEntriesAsDuplicates() {
        val season1 = item("s1", "Moon Harbor", currentEp = 12).copy(
            seasons = listOf(Season(number = 1, currentEp = 12, totalEp = 12))
        )
        val season2 = item("s2", "Moon Harbor", currentEp = 3).copy(
            seasons = listOf(Season(number = 2, currentEp = 3, totalEp = 12))
        )
        val (findings, plan) = auditLibrary(listOf(season1, season2))
        assertFalse(findings.any { it.kind == "duplicate" })
        assertFalse(plan.actions.any { it is AiAction.Delete })
    }

    @Test
    fun smartImportParsesCsvAndMessyLists() {
        val plan = smartImportPlan(
            """
            title,status,rating,episodes
            Moon Harbor,Watching,5,12
            1. Paper Moon Cafe (2024)
            - Clockwork Garden - ep 24
            Moon Harbor
            """.trimIndent()
        )
        val adds = plan.actions.filterIsInstance<AiAction.Add>()
        assertEquals(3, adds.size)
        assertEquals(WatchStatus.Watching, adds[0].status)
        assertEquals(5, adds[0].rating)
        assertEquals("Paper Moon Cafe", adds[1].title)
        assertEquals(24, adds[2].totalEp)
    }

    @Test
    fun recommendationsExplainFromRatings() {
        val items = listOf(
            item("a", "Moon Harbor", rating = 5, tags = listOf("Drama", "Romance")),
            item(
                "b", "Paper Moon Cafe",
                status = WatchStatus.PlanToWatch, tags = listOf("Drama")
            ),
            item(
                "c", "Clockwork Garden",
                status = WatchStatus.PlanToWatch, tags = listOf("Mecha")
            )
        )
        val plan = explainedRecommendations(items)
        assertEquals(1, plan.actions.size)
        val text = (plan.actions[0] as AiAction.Suggest).text
        assertTrue(text.contains("Paper Moon Cafe"))
        assertTrue(text.contains("Moon Harbor"))
    }

    @Test
    fun plannerSpreadsEpisodesAndEnablesReminders() {
        val items = listOf(item("a", "Moon Harbor", currentEp = 10, totalEp = 12))
        val plan = watchPlannerPlan(items, episodesPerDay = 1, days = 7)
        assertTrue(plan.actions.any {
            it is AiAction.Suggest && it.text.contains("Day 1")
        })
        assertTrue(plan.actions.any {
            it is AiAction.Edit && it.reminderEnabled == true
        })
    }

    @Test
    fun themeDesignerProducesValidCode() {
        val plan = designThemePlan("cyber pink dark")
        val theme = plan.actions.single() as AiAction.Theme
        val preset = ThemePresetCodec.decode(theme.code)
        assertEquals(AppThemeStyle.Cyber, preset?.style)
        assertEquals("Magenta", preset?.cyberAccent)
    }

    @Test
    fun automationFromWordsMapsAndRefusesUnknown() {
        val pin = automationFromWords("pin new episodes please")
        assertEquals(
            AutomationRule.NewEpisodePin.name,
            (pin.actions.single() as AiAction.Automation).rule
        )
        val off = automationFromWords("turn off favorites")
        assertFalse((off.actions.single() as AiAction.Automation).enabled)
        assertTrue(automationFromWords("make coffee").actions.isEmpty())
    }

    @Test
    fun statsAndHealthReport() {
        val items = listOf(item("a", "Moon Harbor", rating = 5))
        assertTrue(statsInsights(items).contains("1 titles"))
        val health = dataHealthReport(
            items, lastBackupMillis = 0, nowMillis = 1_000_000,
            autoBackupEnabled = false
        )
        assertTrue(health.contains("No backup"))
        val ok = dataHealthReport(
            items, lastBackupMillis = 999_000, nowMillis = 1_000_000,
            autoBackupEnabled = true
        )
        assertTrue(ok.contains("everything looks fine"))
    }

    @Test
    fun safetyModesBlockMutationsAtApply() {
        val items = listOf(item("a", "Moon Harbor"))
        val plan = AiPlan(
            message = "",
            actions = listOf(
                AiAction.Add(title = "Clockwork Garden"),
                AiAction.Edit(id = "a", rating = 5),
                AiAction.Theme(designThemePlan("cyber pink").actions
                    .filterIsInstance<AiAction.Theme>().single().code),
                AiAction.Suggest("hello")
            )
        )
        for (mode in listOf(AiSafetyMode.ReadOnly, AiSafetyMode.SuggestOnly)) {
            val result = applyAiPlan(
                items, plan, AiConfig(safetyMode = mode),
                nowMillis = 1L, newId = { "x" }
            )
            assertEquals(items, result.items)
            assertEquals(3, result.skipped.size)
        }
        val applied = applyAiPlan(
            items, plan, AiConfig(), nowMillis = 1L, newId = { "x" }
        )
        assertEquals(2, applied.items.size)
    }

    @Test
    fun parsesNewActionKindsAndRejectsBadTheme() {
        val plan = parseAiPlan(
            """
            {"message":"ok","actions":[
              {"kind":"automation","rule":"NewEpisodePin","enabled":true},
              {"kind":"remember","text":"likes slice of life"},
              {"kind":"schedule","text":"check health","intervalDays":7},
              {"kind":"theme","code":"not-a-theme"},
              {"kind":"edit","id":"a","reminderEnabled":true,"pinned":true}
            ]}
            """.trimIndent()
        )
        assertEquals(4, plan.actions.size)
        assertTrue(plan.actions.any { it is AiAction.Automation })
        assertTrue(plan.actions.any { it is AiAction.Remember })
        assertTrue(plan.actions.any { it is AiAction.Schedule })
        val edit = plan.actions.filterIsInstance<AiAction.Edit>().single()
        assertEquals(true, edit.reminderEnabled)
        assertEquals(true, edit.pinned)
    }

    @Test
    fun scheduledTaskDueLogic() {
        val task = AiScheduledTask(
            id = "t", text = "check", intervalDays = 7, lastRunMillis = 0
        )
        assertFalse(task.isDue(6 * AiScheduledTask.DAY_MS))
        assertTrue(task.isDue(7 * AiScheduledTask.DAY_MS))
        assertFalse(task.copy(enabled = false).isDue(30 * AiScheduledTask.DAY_MS))
    }

    @Test
    fun promptCarriesContextAndMemoryButNoSecrets() {
        val prompt = buildAiSystemPrompt(
            AiConfig(),
            listOf(item("a", "Moon Harbor")),
            AiScreenContext(tab = "Library", detailTitle = "Moon Harbor", detailId = "a"),
            listOf(AiMemoryEntry("m", "likes slice of life", 0L))
        )
        assertTrue(prompt.contains("Library tab"))
        assertTrue(prompt.contains("likes slice of life"))
        assertTrue(prompt.contains("EditWithApproval"))
    }
}
