package com.seriee.app.ui

import androidx.compose.foundation.pager.PagerState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hunt5 theme/UI fixes: API-key drafts survive rotation in process
 * memory only, and the SharedList sheet flag round-trips the shell
 * saver (rotation/process death no longer closes it).
 */
class Hunt5ThemeUiTest {

    @After
    fun clearDrafts() {
        ApiKeyDrafts.clearAll()
    }

    @Test
    fun `api key draft is restored for the same saved value`() {
        ApiKeyDrafts.put("tmdb", savedKey = "old", input = "new-key")
        assertEquals("new-key", ApiKeyDrafts.draftFor("tmdb", savedKey = "old"))
        // A save/clear elsewhere changes the saved value: stale draft dies.
        assertNull(ApiKeyDrafts.draftFor("tmdb", savedKey = "new-key"))
        assertNull(ApiKeyDrafts.draftFor("omdb", savedKey = "old"))
    }

    @Test
    fun `api key draft clears when edited back or wiped`() {
        ApiKeyDrafts.put("tmdb", savedKey = "old", input = "draft")
        ApiKeyDrafts.put("tmdb", savedKey = "old", input = " old ")
        assertNull(ApiKeyDrafts.draftFor("tmdb", savedKey = "old"))

        ApiKeyDrafts.put("tmdb", savedKey = "", input = "draft")
        ApiKeyDrafts.clear("tmdb")
        assertNull(ApiKeyDrafts.draftFor("tmdb", savedKey = ""))

        ApiKeyDrafts.put("tmdb", savedKey = "", input = "draft")
        ApiKeyDrafts.clearAll()
        assertNull(ApiKeyDrafts.draftFor("tmdb", savedKey = ""))
    }

    @Test
    fun `shared list flag restores from the shell saver`() {
        val saver = SerieeShellCoordinator.saver(
            PagerState(currentPage = 0) { 5 },
            CoroutineScope(Dispatchers.Unconfined),
            CoroutineExceptionHandler { _, _ -> },
        )
        // 16 entries: showSharedList appended at index 15 (hunt5).
        val saved = listOf<Any>(
            1, false, "", "", false, false, false, false,
            false, false, false, false, false, false, false, true,
        )
        val restored = saver.restore(saved)
        assertTrue(restored!!.showSharedList)
        assertEquals(1, restored.tab)
    }

    @Test
    fun `shell saver tolerates pre-hunt5 saved state without shared list`() {
        val pagerState = PagerState(currentPage = 0) { 5 }
        val saver = SerieeShellCoordinator.saver(
            pagerState,
            CoroutineScope(Dispatchers.Unconfined),
            CoroutineExceptionHandler { _, _ -> },
        )
        // 15 entries: the shape saved before showSharedList was appended.
        val legacy = listOf<Any>(
            2, false, "", "", false, false, false, false,
            false, false, false, false, false, false, false,
        )
        val restored = saver.restore(legacy)
        assertEquals(2, restored!!.tab)
        assertTrue(!restored.showSharedList)
    }
}
