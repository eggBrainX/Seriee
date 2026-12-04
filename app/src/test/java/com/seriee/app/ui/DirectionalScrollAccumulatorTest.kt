package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for per-direction scroll accumulation used by scroll-driven UI. */
class DirectionalScrollAccumulatorTest {

    @Test
    fun consecutiveDeltasInSameDirectionAccumulate() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-10f)
        acc.add(-15f)
        assertEquals(-25f, acc.accumulated, 0f)
    }

    @Test
    fun upwardMovementResetsDownwardAccumulationOnDirectionReversal() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-30f)
        acc.add(10f)
        assertEquals(10f, acc.accumulated, 0f)
    }

    @Test
    fun partialDownwardMovementDoesNotCountTowardNextDownwardThresholdAfterUpwardGesture() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-30f)
        acc.add(10f)
        assertEquals(-26f, acc.add(-26f), 0f)
    }

    @Test
    fun downwardMovementResetsUpwardAccumulationOnDirectionReversal() {
        val acc = DirectionalScrollAccumulator()
        acc.add(30f)
        acc.add(-10f)
        assertEquals(-10f, acc.accumulated, 0f)
    }

    @Test
    fun downwardMovementDoesNotDelayUpwardThresholdAfterUpwardReversalStarts() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-40f)
        acc.add(10f)
        assertEquals(10f, acc.accumulated, 0f)
        acc.add(14f)
        assertEquals(24f, acc.accumulated, 0f)
    }

    @Test
    fun zeroDeltaLeavesAccumulatedUnchanged() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-20f)
        acc.add(0f)
        assertEquals(-20f, acc.accumulated, 0f)
    }

    @Test
    fun resetClearsAccumulated() {
        val acc = DirectionalScrollAccumulator()
        acc.add(-50f)
        acc.reset()
        assertEquals(0f, acc.accumulated, 0f)
    }
}
