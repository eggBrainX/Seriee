package com.seriee.app.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationCancellationTest {

    @Test
    fun `cancellation from a replaced animation does not end the idle coroutine`() = runBlocking {
        var continued = false

        continueAfterAnimationCancellation {
            throw CancellationException("another animation took over")
        }
        continued = true

        assertTrue(continued)
    }
}
