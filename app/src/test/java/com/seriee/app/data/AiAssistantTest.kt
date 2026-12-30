package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI assistant plan logic (issue #611): parsing, scope enforcement,
 * apply/undo and prompt privacy. Fictional titles only.
 */
class AiAssistantTest {

    private fun item(
        id: String,
        title: String,
        status: WatchStatus = WatchStatus.Watching,
        rating: Int = 0,
        currentEp: Int = 3,
        totalEp: Int = 12
    ) = MediaItem(
        id = id,
        title = title,
        type = MediaType.Series,
        status = status,
        poster = "",
        currentEp = currentEp,
        totalEp = totalEp,
        rating = rating,
        seasons = listOf(Season(number = 1, currentEp = currentEp, totalEp = totalEp))
    )

    private val library = listOf(
        item("a", "Moon Harbor", rating = 5),
        item("b", "Paper Moon Cafe")
    )

    @Test
    fun parsesStructuredPlanAndDropsUnknownActions() {
        val plan = parseAiPlan(
            """
            Sure!
            {"message":"Here is the plan","actions":[
              {"kind":"add","title":"Clockwork Garden","type":"Movie","status":"PlanToWatch","tags":["Drama"],"rating":9,"totalEp":1},
              {"kind":"edit","id":"a","rating":4},
              {"kind":"teleport","id":"a"},
              {"kind":"delete","id":"b"},
              {"kind":"suggest","text":"Try a weekend list"},
              {"kind":"list","status":"Watching"}
            ]}
            """.trimIndent()
        )
        assertEquals("Here is the plan", plan.message)
        assertEquals(5, plan.actions.size)
        val add = plan.actions[0] as AiAction.Add
        assertEquals("Clockwork Garden", add.title)
        assertEquals(MediaType.Movie, add.type)
        assertEquals(5, add.rating) // clamped
        assertTrue(plan.needsExtraConfirm) // contains a delete
    }

    @Test
    fun plainTextReplyNeverMutates() {
        val plan = parseAiPlan("You might like Moon Harbor.")
        assertEquals("You might like Moon Harbor.", plan.message)
        assertTrue(plan.actions.isEmpty())
        assertFalse(plan.needsExtraConfirm)
    }

    @Test
    fun applyEnforcesScopesAndSkipsDuplicates() {
        var nextId = 0
        val plan = AiPlan(
            message = "",
            actions = listOf(
                AiAction.Add(title = "Clockwork Garden"),
                AiAction.Add(title = "moon harbor"), // duplicate, case-insensitive
                AiAction.Edit(id = "a", rating = 4),
                AiAction.Delete(id = "b"), // delete scope off by default
                AiAction.Edit(id = "missing", rating = 1)
            )
        )
        val result = applyAiPlan(
            items = library,
            plan = plan,
            config = AiConfig(allowDelete = false),
            nowMillis = 1_000L,
            newId = { "new-${nextId++}" }
        )
        assertEquals(3, result.items.size)
        assertTrue(result.items.any { it.title == "Clockwork Garden" })
        assertEquals(4, result.items.first { it.id == "a" }.rating)
        assertTrue(result.items.any { it.id == "b" }) // not deleted
        assertEquals(3, result.skipped.size)
        assertEquals(1, result.audit.addedIds.size)
        assertEquals(1, result.audit.before.size) // only the edit snapshot
    }

    @Test
    fun editDistributesProgressAcrossSeasons() {
        val multi = MediaItem(
            id = "m",
            title = "Two Seasons",
            type = MediaType.Series,
            status = WatchStatus.Watching,
            poster = "",
            currentEp = 15,
            totalEp = 24,
            rating = 4,
            seasons = listOf(
                Season(number = 1, currentEp = 12, totalEp = 12),
                Season(number = 2, currentEp = 3, totalEp = 12)
            )
        )
        val edited = applyAiPlan(
            items = listOf(multi),
            plan = AiPlan(
                message = "",
                actions = listOf(AiAction.Edit(id = "m", currentEp = 20))
            ),
            config = AiConfig(),
            nowMillis = 2_000L,
            newId = { "unused" }
        ).items.single()
        // Watched distributes in order: S1 stays full, S2 absorbs the rest.
        assertEquals(12, edited.effectiveSeasons[0].currentEp)
        assertEquals(8, edited.effectiveSeasons[1].currentEp)
        assertEquals(20, edited.watchedEpisodes)
        assertEquals(24, edited.totalEpisodes)

        val retotalled = applyAiPlan(
            items = listOf(multi),
            plan = AiPlan(
                message = "",
                actions = listOf(AiAction.Edit(id = "m", totalEp = 30))
            ),
            config = AiConfig(),
            nowMillis = 2_000L,
            newId = { "unused" }
        ).items.single()
        // Total delta lands on the last season; progress untouched.
        assertEquals(12, retotalled.effectiveSeasons[0].totalEp)
        assertEquals(18, retotalled.effectiveSeasons[1].totalEp)
        assertEquals(15, retotalled.watchedEpisodes)
        assertEquals(30, retotalled.totalEpisodes)
    }

    @Test
    fun undoRestoresEditedAndDeletedAndRemovesAdded() {
        var nextId = 0
        val plan = AiPlan(
            message = "",
            actions = listOf(
                AiAction.Add(title = "Clockwork Garden"),
                AiAction.Edit(id = "a", rating = 1, currentEp = 9),
                AiAction.Delete(id = "b")
            )
        )
        val result = applyAiPlan(
            items = library,
            plan = plan,
            config = AiConfig(allowDelete = true),
            nowMillis = 2_000L,
            newId = { "new-${nextId++}" }
        )
        assertEquals(2, result.items.size)
        val restored = undoAiPlan(result.items, result.audit)
        assertEquals(listOf("a", "b"), restored.map { it.id })
        assertEquals(5, restored.first { it.id == "a" }.rating)
        assertEquals(3, restored.first { it.id == "a" }.currentEp)
    }

    @Test
    fun promptSharesSnapshotOnlyWhenAllowedAndNeverNotes() {
        val withNotes = library[0].copy(
            episodeNotes = mapOf("1-1" to "private note"),
            videoPath = "/secret/path.mkv"
        )
        val shared = buildAiSystemPrompt(
            AiConfig(shareLibrary = true, allowDelete = false),
            listOf(withNotes)
        )
        assertTrue(shared.contains("Moon Harbor"))
        assertFalse(shared.contains("private note"))
        assertFalse(shared.contains("/secret/path.mkv"))
        assertTrue(shared.contains("add, edit/fix, suggest, list")) // delete scope off

        val unshared = buildAiSystemPrompt(
            AiConfig(shareLibrary = false),
            listOf(withNotes)
        )
        assertFalse(unshared.contains("Moon Harbor"))
    }

    @Test
    fun endpointMustBeHttpsExceptLoopback() {
        assertTrue(AiClient.isEndpointAllowed("https://api.openai.com/v1"))
        assertTrue(AiClient.isEndpointAllowed("http://127.0.0.1:11434/v1"))
        assertTrue(AiClient.isEndpointAllowed("http://localhost:11434/v1"))
        assertFalse(AiClient.isEndpointAllowed("http://example.com/v1"))
        assertFalse(AiClient.isEndpointAllowed("not a url"))
    }

    @Test
    fun extractsReplyPerProvider() {
        assertEquals(
            "hello",
            AiClient.extractReply(
                AiProvider.OpenAi,
                """{"choices":[{"message":{"content":"hello"}}]}"""
            )
        )
        assertEquals(
            "hello",
            AiClient.extractReply(
                AiProvider.Claude,
                """{"content":[{"type":"text","text":"hello"}]}"""
            )
        )
        assertEquals(
            "hello",
            AiClient.extractReply(
                AiProvider.Gemini,
                """{"candidates":[{"content":{"parts":[{"text":"hel"},{"text":"lo"}]}}]}"""
            )
        )
        assertEquals(null, AiClient.extractReply(AiProvider.OpenAi, "{}"))
    }

    @Test
    fun geminiDefaultAndPickerModels() {
        assertEquals("gemini-helium", AiProvider.Gemini.defaultModel)
        assertEquals("gemini-helium", AiConfig().effectiveModel)
        assertTrue("gemini-3.1-flash-lite" in AiProvider.Gemini.suggestedModels)
        assertTrue("gemini-4-carbon" in AiProvider.Gemini.suggestedModels)
    }

    @Test
    fun providerErrorSurfacesMessageAndRedactsKey() {
        val body = """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key. AIzaSyDUMMYKEY1234567890","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}"""
        val msg = AiClient.providerErrorMessage(400, body, "AIzaSyDUMMYKEY1234567890")
        assertTrue(msg.startsWith("http-400: API key not valid"))
        assertTrue("API_KEY_INVALID" in msg)
        assertFalse("AIzaSyDUMMY" in msg)
        assertEquals("http-500", AiClient.providerErrorMessage(500, "not json", "k"))
        assertEquals(
            "http-401: Incorrect API key provided",
            AiClient.providerErrorMessage(
                401,
                """{"error":{"message":"Incorrect API key provided","type":"invalid_request_error"}}""",
                "sk-dummy"
            ).substringBefore(" (")
        )
    }

    @Test
    fun parsesModelListsPerProvider() {
        assertEquals(
            listOf("gemini-helium", "gemini-3.1-flash-lite"),
            AiClient.parseModelIds(
                AiProvider.Gemini,
                """{"models":[
                  {"name":"models/gemini-helium","supportedGenerationMethods":["generateContent"]},
                  {"name":"models/text-embedding","supportedGenerationMethods":["embedContent"]},
                  {"name":"models/gemini-3.1-flash-lite","supportedGenerationMethods":["generateContent","countTokens"]}
                ]}"""
            )
        )
        assertEquals(
            listOf("gpt-4o-mini"),
            AiClient.parseModelIds(
                AiProvider.OpenAi,
                """{"data":[{"id":"gpt-4o-mini"},{"id":"gpt-4o-mini"}]}"""
            )
        )
        assertEquals(emptyList<String>(), AiClient.parseModelIds(AiProvider.Claude, "{}"))
    }
}
