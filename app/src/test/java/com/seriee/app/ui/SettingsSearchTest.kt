package com.seriee.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(settingsRowMatches("", "Language"))
        assertTrue(settingsRowMatches("   ", "Language", "General"))
    }

    @Test
    fun matchesTitleCaseInsensitively() {
        assertTrue(settingsRowMatches("lang", "Language", "General"))
        assertTrue(settingsRowMatches("POSTER", "Poster language", "Appearance"))
        assertFalse(settingsRowMatches("poster", "Language", "General"))
    }

    @Test
    fun groupHeaderMatchShowsWholeGroup() {
        assertTrue(settingsRowMatches("sharing", "Watch together", "Sharing"))
        assertTrue(settingsRowMatches("data backup", "API Keys", "Data & Backup"))
    }

    @Test
    fun everyTokenMustMatchSomewhere() {
        assertTrue(settingsRowMatches("api keys", "API Keys", "Data & Backup"))
        assertTrue(settingsRowMatches("backup restore", "Backup & Restore", "Data & Backup"))
        assertFalse(settingsRowMatches("api language", "API Keys", "Data & Backup"))
    }

    @Test
    fun keywordsAreSearchable() {
        assertTrue(settingsRowMatches("qr", "Share a list", "Sharing", "qr code export"))
        assertFalse(settingsRowMatches("csv", "Share a list", "Sharing", "qr code export"))
    }
}
