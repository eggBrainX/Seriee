package com.seriee.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Regression guard for #174: debug-log files and restore staging must stay
 * out of Auto Backup (Android 11-) and out of both cloud backup and device
 * transfer (Android 12+), while the library itself remains backable.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRulesTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    /** Map of section name ("" when unsectioned) to "domain/path" excludes. */
    private fun excludes(xmlRes: Int): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        val parser = app.resources.getXml(xmlRes)
        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "cloud-backup", "device-transfer" -> section = parser.name
                        "exclude" -> {
                            val domain = parser.getAttributeValue(null, "domain")
                            val path = parser.getAttributeValue(null, "path")
                            result.getOrPut(section) { mutableSetOf() } += "$domain/$path"
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name == section) section = ""
                }
                event = parser.next()
            }
        } finally {
            parser.close()
        }
        return result
    }

    private fun assertStorageHygiene(excludes: Set<String>, where: String) {
        assertTrue("$where must exclude secrets", "sharedpref/seriee_secrets.xml" in excludes)
        assertTrue(
            "$where must exclude device-local prefs",
            "sharedpref/seriee_device_local.xml" in excludes
        )
        assertTrue("$where must exclude debug log prefs", "sharedpref/seriee_debug_logs.xml" in excludes)
        assertTrue("$where must exclude debug log files", "file/logs/" in excludes)
        assertTrue("$where must exclude restore staging", "file/.restore-staging/" in excludes)
        assertTrue(
            "$where must exclude decrypted-backup temp plaintext",
            "file/.decrypted-backup/" in excludes
        )
    }

    @Test
    fun legacyBackupRules_excludeLogsAndStaging() {
        val sections = excludes(R.xml.backup_rules)
        assertStorageHygiene(sections[""].orEmpty(), "backup_rules.xml")
    }

    @Test
    fun dataExtractionRules_excludeLogsAndStagingFromCloudAndTransfer() {
        val sections = excludes(R.xml.data_extraction_rules)
        assertStorageHygiene(sections["cloud-backup"].orEmpty(), "cloud-backup")
        assertStorageHygiene(sections["device-transfer"].orEmpty(), "device-transfer")
    }
}
