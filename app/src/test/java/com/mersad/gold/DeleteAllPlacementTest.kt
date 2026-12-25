package com.mersad.gold

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * قرار المالك: «حذف كل بياناتي» تتنقل من الرئيسية لـ«المزيد».
 * الزر إجراء تدميري، مكانه مش أول شاشة بيشوفها المستخدم.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class DeleteAllPlacementTest {

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun hasDeleteButton(a: Activity): Boolean =
        collect(a.window.decorView, Button::class.java).any { it.text.toString() == "حذف كل بياناتي" }

    @Test
    fun the_delete_button_lives_in_more_not_on_home() {
        val more: Activity = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("«حذف كل بياناتي» لازم تكون في «المزيد»", hasDeleteButton(more))

        val home: Activity = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("«حذف كل بياناتي» مش مكانها الرئيسية", hasDeleteButton(home))
    }
}
