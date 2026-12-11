package com.seriee.app.ui

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Reduce Motion gate (issue #183): every animation spec routed
 * through [motionSpecOrSnap] / `motionSpec` collapses to a snap while the
 * setting is on, and passes through untouched while it is off. The
 * composable wrapper only reads [LocalReduceMotion] and delegates here, so
 * this pure seam is the contract the whole UI relies on.
 */
class ReduceMotionSpecTest {

    @Test
    fun `reduce motion on collapses springs and tweens to snap`() {
        assertTrue(motionSpecOrSnap(true, SerieeMotion.SmoothSpring) is SnapSpec)
        assertTrue(motionSpecOrSnap(true, SerieeMotion.PressSpring) is SnapSpec)
        assertTrue(motionSpecOrSnap(true, SerieeMotion.enterTween<Float>()) is SnapSpec)
        assertTrue(motionSpecOrSnap(true, tween<Float>(durationMillis = 14_000)) is SnapSpec)
        assertTrue(motionSpecOrSnap(true, spring<Float>()) is SnapSpec)
    }

    @Test
    fun `reduce motion off passes the original spec through`() {
        val spring = SerieeMotion.SleekSpring
        val tween = SerieeMotion.exitTween<Float>()
        assertSame(spring, motionSpecOrSnap(false, spring))
        assertSame(tween, motionSpecOrSnap(false, tween))
    }
}
