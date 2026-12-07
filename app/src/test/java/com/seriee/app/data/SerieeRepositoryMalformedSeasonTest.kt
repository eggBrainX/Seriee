package com.seriee.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SerieeRepositoryMalformedSeasonTest {

    @Test
    fun `negative season progress and totals from stored json are sanitized`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("seriee", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(
            "seriee_data_v2",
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
        ).commit()

        val season = SerieeRepository(context).loadItems().single().effectiveSeasons.single()

        assertEquals(0, season.currentEp)
        assertEquals(1, season.totalEp)
    }
}
