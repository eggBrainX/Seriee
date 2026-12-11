package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryMalformedSeasonTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)

    @Before
    fun clearPrefs() {
        prefs.edit().clear().commit()
        SettingsStore.get(context).prefs.edit().clear().commit()
    }

    private fun writeStored(raw: String) {
        prefs.edit().putString("seriee_data_v2", raw).commit()
    }

    @Test
    fun `negative season progress and totals from stored json are sanitized`() {
        writeStored(
            """
            [
              {
                "id": "corrupt-season",
                "title": "Corrupt season",
                "type": "Series",
                "status": "Watching",
                "poster": "",
                "seasons": [
                  { "number": 1, "currentEp": -3, "totalEp": -1 }
                ]
              }
            ]
            """.trimIndent(),
        )

        val season = SerieeRepository(context).loadItems().single().effectiveSeasons.single()

        assertEquals(0, season.currentEp)
        assertEquals(1, season.totalEp)
    }

    @Test
    fun `stored item with a malformed nested season is skipped and quarantined`() {
        val raw = """
            [
              {
                "id": "damaged", "title": "Damaged", "type": "Series",
                "status": "Watching", "poster": "",
                "seasons": [
                  { "number": 1, "currentEp": 4, "totalEp": 12 },
                  "not-a-season",
                  { "number": 2, "currentEp": 1, "totalEp": 12 }
                ]
              },
              {
                "id": "healthy", "title": "Healthy", "type": "Series",
                "status": "Watching", "poster": "",
                "seasons": [ { "number": 1, "currentEp": 2, "totalEp": 12 } ]
              }
            ]
        """.trimIndent()
        writeStored(raw)

        val repo = SerieeRepository(context)
        val items = repo.loadItems()

        assertEquals(listOf("healthy"), items.map { it.id })
        assertEquals(1, repo.loadIssue()?.skippedEntries)
        assertEquals(raw, SettingsStore.get(context).prefs.getString("seriee_data_corrupt_backup", null))
        assertNotNull(repo.quarantinedData())
    }

    @Test
    fun `backup restore salvages valid seasons and episodes and counts dropped nested entries`() {
        val parsed = SerieeRepository(context).parseBackupJson(
            """
            {
              "items": [
                {
                  "id": "show", "title": "Show", "type": "Series",
                  "status": "Watching", "poster": "",
                  "seasons": [
                    {
                      "number": 2, "currentEp": 3, "totalEp": 12,
                      "episodes": [
                        { "number": 1, "uri": "content://ep1", "displayName": "E1" },
                        42
                      ]
                    },
                    "not-a-season",
                    { "number": 1, "currentEp": 12, "totalEp": 12 }
                  ]
                }
              ]
            }
            """.trimIndent(),
        )

        val item = parsed.payload.items.single()
        assertEquals(listOf(1, 2), item.seasons.map { it.number })
        assertEquals(
            listOf(EpisodeFile(1, "content://ep1", "E1")),
            item.seasons[1].episodes,
        )
        assertEquals(0, parsed.skippedMalformedItems)
        assertEquals(2, parsed.skippedMalformedSeasonEntries)
    }

    @Test
    fun `duplicate and out-of-order stored seasons are merged and sorted`() {
        writeStored(
            """
            [
              {
                "id": "show", "title": "Show", "type": "Series",
                "status": "Watching", "poster": "",
                "seasons": [
                  {
                    "number": 2, "currentEp": 3, "totalEp": 12,
                    "episodes": [ { "number": 2, "uri": "content://s2e2", "displayName": "S2E2" } ]
                  },
                  {
                    "number": 1, "currentEp": 10, "totalEp": 12,
                    "episodes": [ { "number": 1, "uri": "content://s1e1", "displayName": "S1E1" } ]
                  },
                  {
                    "number": 1, "currentEp": 12, "totalEp": 13,
                    "episodes": [ { "number": 2, "uri": "content://s1e2", "displayName": "S1E2" } ]
                  }
                ]
              }
            ]
            """.trimIndent(),
        )

        val seasons = SerieeRepository(context).loadItems().single().seasons

        assertEquals(listOf(1, 2), seasons.map { it.number })
        assertEquals(12, seasons[0].currentEp)
        assertEquals(13, seasons[0].totalEp)
        assertEquals(listOf(1, 2), seasons[0].episodes.map { it.number })
        assertEquals(3, seasons[1].currentEp)
    }

    @Test
    fun `duplicate stored item ids are counted as skipped and quarantined`() {
        val raw = """
            [
              { "id": "same", "title": "First", "type": "Series", "status": "Watching", "poster": "" },
              { "id": "same", "title": "Second", "type": "Series", "status": "Watching", "poster": "" },
              { "id": "other", "title": "Other", "type": "Series", "status": "Watching", "poster": "" }
            ]
        """.trimIndent()
        writeStored(raw)

        val repo = SerieeRepository(context)
        val items = repo.loadItems()

        assertEquals(listOf("First", "Other"), items.map { it.title })
        assertEquals(1, repo.loadIssue()?.skippedEntries)
        assertEquals(raw, SettingsStore.get(context).prefs.getString("seriee_data_corrupt_backup", null))
    }
}
