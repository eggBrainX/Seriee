package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * Issue #363: relative-time bucketing (singular counts feed `<plurals>`
 * selection, 12+ months roll up into years) and the locale-formatted
 * rating badge number.
 */
class RelativeTimeTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `under a minute and future timestamps are just now`() {
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.JUST_NOW, 0), relativeTimeBucket(0))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.JUST_NOW, 0), relativeTimeBucket(59_999))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.JUST_NOW, 0), relativeTimeBucket(-5 * minute))
    }

    @Test
    fun `singular counts stay singular for plural selection`() {
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.MINUTES, 1), relativeTimeBucket(minute))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.HOURS, 1), relativeTimeBucket(hour))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.WEEKS, 1), relativeTimeBucket(7 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.MONTHS, 1), relativeTimeBucket(30 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.YEARS, 1), relativeTimeBucket(360 * day))
    }

    @Test
    fun `bucket boundaries`() {
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.MINUTES, 59), relativeTimeBucket(59 * minute))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.HOURS, 23), relativeTimeBucket(23 * hour))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.YESTERDAY, 1), relativeTimeBucket(day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.DAYS, 2), relativeTimeBucket(2 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.DAYS, 6), relativeTimeBucket(6 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.WEEKS, 4), relativeTimeBucket(29 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.MONTHS, 11), relativeTimeBucket(359 * day))
    }

    @Test
    fun `months roll up into years instead of growing unbounded`() {
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.YEARS, 1), relativeTimeBucket(390 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.YEARS, 2), relativeTimeBucket(720 * day))
        assertEquals(RelativeTimeBucket(RelativeTimeUnit.YEARS, 10), relativeTimeBucket(3600 * day))
    }

    @Test
    fun `rating badge uses the locale decimal separator`() {
        assertEquals("4.0", formatRatingBadge(4, Locale.US))
        assertEquals("4,0", formatRatingBadge(4, Locale.forLanguageTag("id")))
        assertEquals("5.0", formatRatingBadge(5, Locale.US))
    }
}
