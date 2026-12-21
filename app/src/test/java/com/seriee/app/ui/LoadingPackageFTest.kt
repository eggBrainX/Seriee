package com.seriee.app.ui

import com.seriee.app.data.AppThemeMode
import com.seriee.app.data.AppThemeStyle
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.WatchStatus
import com.seriee.app.restoreDeletedItem
import com.seriee.app.runStartupLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/**
 * Loading package F: background-computation cache keys, palette
 * contrast for the new loading/banner/poster surfaces, the startup
 * load failure contract, and delete-undo restoration.
 */
class LoadingPackageFTest {

    private fun item(id: String) = MediaItem(
        id = id, title = "Title $id", type = MediaType.Series,
        status = WatchStatus.Watching, poster = "", currentEp = 1, totalEp = 12,
    )

    @Test
    fun `computation key uses list identity and scalar value`() {
        val list = listOf(item("1"))
        val sameContents = listOf(item("1"))
        val day = LocalDate.of(2026, 12, 21)
        assertEquals(
            ComputationKey(listOf(list, day, true)),
            ComputationKey(listOf(list, LocalDate.of(2026, 12, 21), true))
        )
        // A new snapshot with equal contents is a new input: it must
        // miss, or a commit could be served the pre-edit result.
        assertFalse(
            ComputationKey(listOf(list, day)) == ComputationKey(listOf(sameContents, day))
        )
        assertFalse(
            ComputationKey(listOf(list, day)) ==
                ComputationKey(listOf(list, day.plusDays(1)))
        )
    }

    @Test
    fun `computation cache keeps only the newest entry per slot`() {
        ComputationCache.clearForTest()
        val listA = listOf(item("1"))
        val listB = listOf(item("2"))
        val keyA = ComputationKey(listOf(listA))
        val keyB = ComputationKey(listOf(listB))
        ComputationCache.put("test-slot", keyA, "a")
        assertEquals(true to "a", ComputationCache.get("test-slot", keyA))
        ComputationCache.put("test-slot", keyB, "b")
        assertEquals(false to null, ComputationCache.get("test-slot", keyA))
        assertEquals(true to "b", ComputationCache.get("test-slot", keyB))
        ComputationCache.clearForTest()
    }

    @Test
    fun `new loading and banner surfaces keep AA palette contrast`() {
        for (style in AppThemeStyle.entries) {
            for (mode in listOf(AppThemeMode.Light, AppThemeMode.Dark)) {
                val p = resolvePalette(mode, style)
                val backgrounds = p.foregroundBackgrounds()
                // Banner title/description, loading labels, deferred
                // poster label, warning glyph, spinner accent.
                for ((label, fg) in listOf(
                    "text" to p.text,
                    "muted" to p.muted,
                    "dangerForeground" to p.dangerForeground,
                    "accentForeground" to p.accentForeground,
                )) {
                    backgrounds.forEach { bg ->
                        val ratio = contrastRatio(fg, bg)
                        assertTrue(
                            "$style/$mode $label: $ratio < 4.5",
                            ratio >= 4.5f
                        )
                    }
                }
                // Retry button fill text.
                assertTrue(
                    "$style/$mode onAccent",
                    contrastRatio(p.onAccent, p.accent) >= 4.5f
                )
            }
        }
    }

    @Test
    fun `loading shape follows the active theme`() {
        fun shape(style: AppThemeStyle) =
            themedLoadingShape(resolvePalette(AppThemeMode.Dark, style))
        // Metro square accent tile, Cyber chamfer, Neo small radius,
        // Glass/Liquid/Frost rounded glass.
        assertEquals(RoundedCornerShape(0.dp), shape(AppThemeStyle.Metro))
        assertTrue(shape(AppThemeStyle.Cyber) is androidx.compose.foundation.shape.CutCornerShape)
        assertEquals(RoundedCornerShape(8.dp), shape(AppThemeStyle.NeoBrutalism))
        assertEquals(RoundedCornerShape(24.dp), shape(AppThemeStyle.Frost))
        assertEquals(RoundedCornerShape(24.dp), shape(AppThemeStyle.Liquid))
        // Metro loading text rides the accent fill; others use palette text.
        val metro = resolvePalette(AppThemeMode.Dark, AppThemeStyle.Metro)
        assertEquals(metro.onAccent, themedLoadingForeground(metro))
        assertTrue(
            contrastRatio(themedLoadingForeground(metro), metro.accent) >= 4.5f
        )
    }

    @Test
    fun `startup load failure routes to onFailure and retry can succeed`() = runBlocking {
        var attempts = 0
        var failed = false
        var loaded: String? = null
        // First attempt throws (the old code left isLoaded false and
        // the splash up forever); the retry succeeds.
        repeat(2) {
            runStartupLoad(
                load = {
                    attempts++
                    if (attempts == 1) throw IllegalStateException("read failed")
                    "library"
                },
                onSuccess = { loaded = it },
                onFailure = { failed = true }
            )
        }
        assertTrue(failed)
        assertEquals("library", loaded)
        assertEquals(2, attempts)
    }

    @Test
    fun `startup load cancellation is not a failure`() = runBlocking {
        var failed = false
        try {
            runStartupLoad(
                load = { throw CancellationException("scope gone") },
                onSuccess = { fail("must not succeed") },
                onFailure = { failed = true }
            )
            fail("cancellation must propagate")
        } catch (expected: CancellationException) {
            // expected
        }
        assertFalse(failed)
    }

    @Test
    fun `undo delete restores at the former index and clamps`() {
        val a = item("a"); val b = item("b"); val c = item("c")
        assertEquals(listOf(a, b, c), restoreDeletedItem(listOf(a, c), b, 1))
        assertEquals(listOf(a, b), restoreDeletedItem(listOf(a), b, 99))
        assertEquals(listOf(b, a), restoreDeletedItem(listOf(a), b, -3))
        // Already present (double undo / re-add): no duplicate.
        assertEquals(listOf(a, b), restoreDeletedItem(listOf(a, b), b, 0))
    }
}
