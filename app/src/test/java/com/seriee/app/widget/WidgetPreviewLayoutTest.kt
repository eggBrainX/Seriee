package com.seriee.app.widget

import android.view.LayoutInflater
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import com.seriee.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Launchers inflate `android:previewLayout` through [android.appwidget.AppWidgetHostView],
 * which only allows classes annotated with [RemoteViews.RemoteView] (or descendants of an
 * allowed class). A plain `<View>`, or any other non-RemoteView class, makes the whole preview
 * fail and the picker shows "Couldn't add widget." instead of the sample.
 *
 * This inflates every `*_preview` layout with the same filter the launcher uses, so a preview
 * that would break in the picker fails the build instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetPreviewLayoutTest {

    @Test
    fun everyWidgetPreviewInflatesWithOnlyRemoteViewClasses() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val previewLayouts = R.layout::class.java.fields
            .filter { it.name.endsWith("_preview") }
            .associate { it.name to it.getInt(null) }

        assertTrue("No widget preview layouts found", previewLayouts.isNotEmpty())

        previewLayouts.forEach { (name, layoutRes) ->
            val inflater = LayoutInflater.from(context).cloneInContext(context)
            // Same filter AppWidgetHostView installs before inflating a widget
            // preview: annotation-only, with no assignability fallback.
            inflater.setFilter { clazz ->
                clazz.isAnnotationPresent(RemoteViews.RemoteView::class.java)
            }
            try {
                inflater.inflate(layoutRes, null, false)
            } catch (e: Exception) {
                throw AssertionError(
                    "$name cannot be shown in the widget picker: ${e.message}",
                    e,
                )
            }
        }
    }
}
