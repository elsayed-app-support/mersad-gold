package com.mersad.gold

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mersad.gold.ui.CaptureActivity
import com.mersad.gold.ui.ReviewActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureScreenTest {

    private fun build(): CaptureActivity =
        Robolectric.buildActivity(CaptureActivity::class.java).setup().get()

    private fun all(view: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) all(view.getChildAt(i), out)
        return out
    }

    @Test
    fun `الشاشة فيها تصوير ومعرض واكتب الأرقام`() {
        val activity = build()
        val views = all(activity.window.decorView.findViewById(android.R.id.content))
        val labels = views.filterIsInstance<TextView>().map { it.text?.toString().orEmpty() }
        assertTrue(labels.contains("صوّر الفاتورة"))
        assertTrue(labels.contains("اكتب الأرقام"))
        val descs = views.mapNotNull { it.contentDescription?.toString() }
        assertTrue(descs.contains("اختيار صورة من الجهاز"))
        assertTrue(descs.contains("تصوير"))
    }

    @Test
    fun `اكتب الأرقام بيفتح المراجعة من غير صورة`() {
        val activity = build()
        val views = all(activity.window.decorView.findViewById(android.R.id.content))
        val type = views.filterIsInstance<TextView>().first { it.text?.toString() == "اكتب الأرقام" }
        type.performClick()
        val next = shadowOf(activity).nextStartedActivity
        assertNotNull(next)
        assertEquals(ReviewActivity::class.java.name, next.component?.className)
        assertNull(next.getStringExtra(CaptureActivity.EXTRA_IMAGE_URI))
    }
}
