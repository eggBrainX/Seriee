package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Issues #282/#283: season gap refill and count validation. */
class MediaFormValidationTest {

    @Test
    fun `add season refills the smallest gap`() {
        assertEquals(1, nextSeasonNumber(emptyList()))
        assertEquals(2, nextSeasonNumber(listOf(1, 3)))
        assertEquals(4, nextSeasonNumber(listOf(1, 2, 3)))
        assertEquals(1, nextSeasonNumber(listOf(2, 3)))
    }

    @Test
    fun `invalid totals are reported instead of coerced`() {
        assertEquals("total", seasonCountError("", "0"))
        assertEquals("total", seasonCountError("0", "0"))
        assertEquals("total", seasonCountError("abc", "0"))
    }

    @Test
    fun `progress above total is reported`() {
        assertEquals("current", seasonCountError("12", "13"))
        assertEquals("current", seasonCountError("12", ""))
        assertNull(seasonCountError("12", "12"))
        assertNull(seasonCountError("12", "0"))
    }
}
