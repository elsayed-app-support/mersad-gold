package com.mersad.gold

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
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

/**
 * شاشة الكاميرا (capture-spec §٢ و§٣): عناصر التحكم، وشاشة الإذن المرفوض
 * بالطريق البديل اللي المواصفة بتطلبها.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureScreenTest {

    private fun build(): CaptureActivity {
        val intent = Intent(ApplicationProvider.getApplicationContext(), CaptureActivity::class.java)
        return Robolectric.buildActivity(CaptureActivity::class.java, intent).setup().get()
    }

    private fun all(view: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) all(view.getChildAt(i), out)
        return out
    }

    private fun labels(activity: CaptureActivity): List<String> =
        all(activity.window.decorView.findViewById(android.R.id.content))
            .filterIsInstance<TextView>().map { it.text?.toString().orEmpty() }

    @Test
    fun `من غير إذن الشاشة بتشرح وبتدي طريق بديل`() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .denyPermissions(android.Manifest.permission.CAMERA)
        val activity = build()
        val labels = labels(activity)
        assertTrue(labels.contains("الكاميرا مقفولة"))
        assertTrue(labels.contains("افتح الإعدادات"))
        assertTrue(labels.contains("اختار صورة من المعرض"))
        assertTrue(labels.contains("اكتب الأرقام بنفسك"))
    }

    @Test
    fun `اكتب الأرقام بنفسك بيفتح المراجعة من غير صورة`() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .denyPermissions(android.Manifest.permission.CAMERA)
        val activity = build()
        val link = all(activity.window.decorView.findViewById(android.R.id.content))
            .filterIsInstance<TextView>().first { it.text?.toString() == "اكتب الأرقام بنفسك" }
        link.performClick()
        val next = shadowOf(activity).nextStartedActivity
        assertNotNull(next)
        assertEquals(ReviewActivity::class.java.name, next.component?.className)
        assertNull(next.getStringExtra(CaptureActivity.EXTRA_IMAGE_URI))
    }

    @Test
    fun `من غير كاميرا الشاشة بتدي المعرض والكتابة`() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.CAMERA)
        val activity = build()
        val labels = labels(activity)
        // مفيش كاميرا في بيئة الاختبار → المواصفة §٣-ب: المعرض + الكتابة، مش رسالة مسدودة.
        assertTrue(labels.contains("مفيش كاميرا على الجهاز"))
        assertTrue(labels.contains("اختار صورة من المعرض"))
        assertTrue(labels.contains("اكتب الأرقام بنفسك"))
    }
}
