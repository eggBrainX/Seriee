package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogConsistencyTest {
    // The catalog lives in src/androidTest/assets, so it is packaged in the
    // test APK (instrumentation context), not in the app under test's assets
    // (targetContext). Reading from targetContext would need a duplicate copy
    // under src/main/assets, which the design forbids.
    private fun readCatalog(): String =
        InstrumentationRegistry.getInstrumentation()
            .context.assets.open("case-catalog.json")
            .bufferedReader().use { it.readText() }

    @Test fun catalogIdsMatchKotlinConstants() {
        val json = readCatalog()
        assertEquals(CaseIds.ALL_IDS, CaseIds.parseCatalog(json))
    }

    @Test fun networkCasesAreNotDefaultEnabled() {
        val json = readCatalog()
        assertFalse(CaseIds.parseCatalog(json).any { it == "import.anilist_username" } &&
            CaseIds.defaultEnabled(json).contains("import.anilist_username"))
    }
}
