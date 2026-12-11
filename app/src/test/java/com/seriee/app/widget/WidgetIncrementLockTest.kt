package com.seriee.app.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.data.MediaItem
import com.seriee.app.data.MediaType
import com.seriee.app.data.SerieeRepository
import com.seriee.app.data.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #172: a stale widget RemoteViews must not mutate progress (or toast
 * a title) while the app lock is enabled, even though rendering already
 * redacts in that state (#102).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetIncrementLockTest {

    private fun seed(context: Context): SerieeRepository {
        val repo = SerieeRepository(context)
        repo.saveItems(
            listOf(
                MediaItem(
                    id = "item-1",
                    title = "Arcane",
                    type = MediaType.Series,
                    status = WatchStatus.Watching,
                    poster = "",
                    season = 1,
                    currentEp = 3,
                    totalEp = 9
                )
            )
        )
        return repo
    }

    @Test
    fun incrementIsRefusedWhileAppLockEnabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = seed(context)
        repo.saveAppLock(true)

        val result = SerieeWidgetProvider.incrementFromWidget(context, "item-1")

        assertNull(result)
        assertEquals(3, SerieeRepository(context).loadItems().single().currentEp)
    }

    @Test
    fun incrementWorksWhileAppLockDisabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = seed(context)
        repo.saveAppLock(false)

        val result = SerieeWidgetProvider.incrementFromWidget(context, "item-1")

        assertNotNull(result)
        assertEquals(4, SerieeRepository(context).loadItems().single().currentEp)
    }
}
