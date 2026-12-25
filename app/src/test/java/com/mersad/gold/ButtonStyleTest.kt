package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.drawable.RippleDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * قرار المالك: الأساسي = Button.Gold · الثانوي = Button.Outline ·
 * والتدرّج في الرئيسية وشاشة النتيجة بس.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ButtonStyleTest {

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

    private fun button(a: Activity, label: String): Button {
        val b = collect(a.window.decorView, Button::class.java).firstOrNull { it.text.toString() == label }
        assertNotNull("الزرار «$label» مش موجود", b)
        return b!!
    }

    @Test
    fun the_main_action_is_gold() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.ZakatActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val primary = button(a, "احسب الزكاة")
        assertTrue("الإجراء الأساسي لازم MaterialButton — طلع ${primary.javaClass.simpleName}", primary is MaterialButton)
        // ColorStateList ماعندهاش equals — بنقارن اللون الفعلي في حالة الاستخدام.
        val gold = ContextCompat.getColorStateList(ctx, R.color.btn_gold_bg)!!
            .getColorForState(intArrayOf(android.R.attr.state_enabled), 0)
        val actual = (primary as MaterialButton).backgroundTintList!!
            .getColorForState(intArrayOf(android.R.attr.state_enabled), 0)
        assertEquals("الإجراء الأساسي لازم تعبئة ذهبية", gold, actual)
    }

    @Test
    fun the_back_button_is_outlined_not_gold() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val back = collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString() == a.getString(R.string.btn_back) }
        assertNotNull("لازم زرار الرجوع", back)
        assertTrue("الرجوع زرار ثانوي MaterialButton", back is MaterialButton)
        val gold = ContextCompat.getColorStateList(ctx, R.color.btn_gold_bg)!!
            .getColorForState(intArrayOf(android.R.attr.state_enabled), 0)
        val actual = (back as MaterialButton).backgroundTintList!!
            .getColorForState(intArrayOf(android.R.attr.state_enabled), 0)
        assertTrue("الرجوع مش ذهبي", gold != actual)
    }

    @Test
    fun the_home_main_action_uses_the_gradient() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        // الشكل الجديد: الإجراء الأساسي في الرئيسية بقى «صوّر الفاتورة» جوه كارت الهيرو.
        val main = button(a, "صوّر الفاتورة")
        assertTrue("زرار الرئيسية الأساسي زرار عادي بتدرّج", main !is MaterialButton)
        assertTrue("لازم خلفية التدرّج", main.background is RippleDrawable)
    }
}
