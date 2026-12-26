package com.mersad.gold

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.ui.CaptureActivity
import com.mersad.gold.ui.ReviewActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * شاشة الكاميرا (capture-spec §٢ و§٣): طلب الإذن عند الفتح، وحالات المنح/الرفض،
 * وشاشة «مفيش كاميرا».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureScreenTest {

    private fun build(): CaptureActivity {
        val intent = Intent(ApplicationProvider.getApplicationContext(), CaptureActivity::class.java)
        return Robolectric.buildActivity(CaptureActivity::class.java, intent).setup().get()
    }

    private fun denyPermission() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .denyPermissions(android.Manifest.permission.CAMERA)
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
    fun `أول فتحة بتطلب الإذن من النظام ومش بتقول الكاميرا مقفولة`() {
        denyPermission()
        val activity = build()
        assertTrue("لازم يكون فيه طلب إذن حقيقي", activity.permissionRequested)
        // قبل رد المستخدم مفيش حكم مسبق على الشاشة
        assertFalse(labels(activity).any { it.contains("مقفول") || it.contains("متقفّل") })
    }

    @Test
    fun `الرفض الدائم بيعرض الإعدادات والطريق البديل`() {
        denyPermission()
        val activity = build()
        activity.onPermissionResult(false)
        val labels = labels(activity)
        assertTrue(labels.toString(), labels.contains("إذن الكاميرا متقفّل"))
        assertTrue(labels.toString(), labels.contains("افتح الإعدادات"))
        assertTrue(labels.toString(), labels.contains("اختار صورة من المعرض"))
        assertTrue(labels.toString(), labels.contains("اكتب الأرقام بنفسك"))
    }

    @Test
    fun `اكتب الأرقام بنفسك بيفتح المراجعة من غير صورة`() {
        denyPermission()
        val activity = build()
        activity.onPermissionResult(false)
        val link = all(activity.window.decorView.findViewById(android.R.id.content))
            .filterIsInstance<TextView>().first { it.text?.toString() == "اكتب الأرقام بنفسك" }
        link.performClick()
        val next = shadowOf(activity).nextStartedActivity
        assertNotNull(next)
        assertEquals(ReviewActivity::class.java.name, next.component?.className)
        assertNull(next.getStringExtra(CaptureActivity.EXTRA_IMAGE_URI))
    }

    @Test
    fun `المنح بيمشي لكاميرا ولو مفيش كاميرا بيدي المعرض والكتابة`() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.CAMERA)
        val activity = build()
        activity.onPermissionResult(true)
        val labels = labels(activity)
        assertTrue(labels.toString(), labels.contains("مفيش كاميرا على الجهاز"))
        assertTrue(labels.toString(), labels.contains("اختار صورة من المعرض"))
        assertTrue(labels.toString(), labels.contains("اكتب الأرقام بنفسك"))
    }
}
