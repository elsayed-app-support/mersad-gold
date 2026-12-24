package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.graphics.Insets
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * بيتحقق إن شاشات التطبيق بتحترم مساحة أشرطة النظام (insets).
 * ده اختبار منطق — بيحقن قيم insets صناعية ويتأكد إن الـpadding اتظبط.
 * مش بديل عن التجربة على جهاز فيه شريط حالة وشريط تنقل حقيقيين.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class InsetsTest {

    /** الجذر اللي الـinsets بتتطبق عليه: أول ابن لـandroid.R.id.content. */
    private fun contentRoot(activity: android.app.Activity): View {
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        return content.getChildAt(0)
    }

    private fun findScroll(root: View): ScrollView? {
        if (root is ScrollView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findScroll(root.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun applyInsets(activity: android.app.Activity, top: Int, bottom: Int, left: Int, right: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(left, top, right, bottom))
            .build()
        ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, insets)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun home_respectsSystemBars() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        val root = contentRoot(a)
        requireNotNull(findScroll(root)) { "مفيش ScrollView في شاشة الرئيسية" }
        applyInsets(a, top = 63, bottom = 48, left = 0, right = 0)
        assertEquals("paddingTop لازم يساوي ارتفاع شريط الحالة", 63, root.paddingTop)
        assertEquals("paddingBottom لازم يساوي ارتفاع شريط التنقل", 48, root.paddingBottom)
    }

    @Test
    fun prices_respectsSystemBars() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        val root = contentRoot(a)
        requireNotNull(findScroll(root)) { "مفيش ScrollView في شاشة الأسعار" }
        applyInsets(a, top = 63, bottom = 48, left = 12, right = 12)
        assertEquals(63, root.paddingTop)
        assertEquals(48, root.paddingBottom)
        assertEquals(12, root.paddingLeft)
        assertEquals(12, root.paddingRight)
    }

    @Test
    fun privacy_respectsSystemBars() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PrivacyActivity::class.java).setup().get()
        val root = contentRoot(a)
        requireNotNull(findScroll(root)) { "مفيش ScrollView في شاشة الخصوصية" }
        applyInsets(a, top = 63, bottom = 48, left = 0, right = 0)
        assertEquals(63, root.paddingTop)
        assertEquals(48, root.paddingBottom)
    }
}
