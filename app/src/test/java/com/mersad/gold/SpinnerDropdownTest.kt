package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * القائمة المنسدلة للـSpinner كانت بتترسم بتخطيط النظام (فاتح) جوه ثيم غامق.
 * كل اختبار بيفتح الشاشة الحقيقية ويقرا شكل صف القائمة نفسه.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class SpinnerDropdownTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun assertDropdownIsOurs(spinner: Spinner, why: String) {
        val row = spinner.adapter.getDropDownView(0, null, spinner)
        val tv = row as? TextView
        assertTrue("$why: صف القائمة لازم يكون TextView بتخطيطنا", tv != null)
        assertEquals("$why: لون نص الصف لازم text_primary",
            ContextCompat.getColor(ctx, R.color.text_primary), tv!!.currentTextColor)
        assertTrue("$why: الصف لازم يكون له خلفية (مش شفاف على قائمة النظام)", tv.background != null)
    }

    @Test
    fun the_zakat_spinner_dropdown_uses_our_dark_row() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.ZakatActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val spinners = collect(a.window.decorView, Spinner::class.java)
        assertTrue("لازم Spinner في الزكاة", spinners.isNotEmpty())
        assertDropdownIsOurs(spinners.first(), "زكاة")
    }

    @Test
    fun the_wallet_spinner_dropdown_uses_our_dark_row() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.WalletActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, android.widget.Button::class.java)
            .firstOrNull { it.text.toString() == "أضف أصل" }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("لازم حوار إضافة أصل", dialog != null)
        val spinners = collect(dialog!!.window!!.decorView, Spinner::class.java)
        assertTrue("لازم Spinner في الحوار", spinners.isNotEmpty())
        assertDropdownIsOurs(spinners.first(), "محفظتي")
    }
}
