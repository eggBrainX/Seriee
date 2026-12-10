package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `plain versions compare numerically`() {
        assertEquals(0, UpdateChecker.compareVersions("0.6.1", "0.6.1"))
        assertTrue(UpdateChecker.compareVersions("0.6.2", "0.6.1") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1", "0.6.2") < 0)
        assertTrue(UpdateChecker.compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("1.0", "0.9.9") > 0)
        assertEquals(0, UpdateChecker.compareVersions("1.0.0+build5", "1.0.0"))
    }

    @Test
    fun `prerelease is older than the same release`() {
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta", "0.6.1") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1", "0.6.1-beta") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.2-beta", "0.6.1") > 0)
    }

    @Test
    fun `prerelease identifiers compare in order`() {
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta.2", "0.6.1-beta.1") > 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-beta", "0.6.1-beta.1") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-alpha", "0.6.1-beta") < 0)
        assertTrue(UpdateChecker.compareVersions("0.6.1-1", "0.6.1-alpha") < 0)
        assertEquals(0, UpdateChecker.compareVersions("0.6.1-rc.1", "0.6.1-rc.1"))
    }
}
