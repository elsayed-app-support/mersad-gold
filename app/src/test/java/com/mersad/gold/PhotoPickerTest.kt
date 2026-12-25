package com.mersad.gold

import android.app.Activity
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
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
 * منتقي الصور: «من صورة في الهاتف» كان بيفتح مستندات النظام (ACTION_GET_CONTENT)
 * اللي بتتجاهل الثيم الغامق على أجهزة كتير. المطلوب منتقي الصور الحديث
 * (ACTION_PICK_IMAGES) اللي بيحترم وضع النظام.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class PhotoPickerTest {

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_gallery_button_opens_the_system_photo_picker() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val button = collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString() == "من صورة في الهاتف" }
        assertNotNull("لازم زرار «من صورة في الهاتف»", button)
        button!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val intent = shadowOf(a).nextStartedActivity
        assertNotNull("الزرار لازم يفتح منتقي", intent)
        assertEquals(
            "لازم منتقي الصور الحديث مش مستندات النظام",
            MediaStore.ACTION_PICK_IMAGES,
            intent.action
        )
        assertTrue("منتقي صور بس، مش أي ملف",
            intent.type == null || intent.type?.startsWith("image/") == true)
    }
}
