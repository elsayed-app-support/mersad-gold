package com.mersad.gold

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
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
 * «المزيد» بقت شبكة بلاطات: عمودين، أيقونة + اسم، ارتفاع موحّد، والبنود الثمانية
 * بنفس الترتيب. والباقي لسه متاح تحت الشبكة عشان مفيش شاشة تبقى مش متاحة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class MoreGridTest {

    private val order = listOf(
        "الفضة", "السبائك", "العملات", "حاسبة الذهب",
        "كاميرا الفاتورة", "حاسبة الزكاة", "التحليلات", "قبل الشراء"
    )

    private fun all(v: View, out: MutableList<View> = ArrayList()): List<View> {
        out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) all(v.getChildAt(i), out)
        return out
    }

    private fun more(): android.app.Activity {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun the_eight_tiles_are_in_a_two_column_grid_in_the_same_order() {
        val a = more()
        val views = all(a.window.decorView)
        val grid = views.filterIsInstance<GridLayout>().firstOrNull()
        assertNotNull("مفيش شبكة في «المزيد»", grid)
        assertEquals("الشبكة لازم تكون عمودين", 2, grid!!.columnCount)
        assertEquals("عدد البلاطات لازم ٨", 8, grid.childCount)

        val labels = (0 until grid.childCount).map { i ->
            val tile = grid.getChildAt(i)
            all(tile).filterIsInstance<TextView>().firstOrNull { it.text.toString().isNotBlank() }?.text.toString()
        }
        assertEquals("ترتيب البلاطات اتغير", order, labels)

        // كل بلاطة فيها أيقونة.
        (0 until grid.childCount).forEach { i ->
            assertTrue("بلاطة من غير أيقونة: " + labels[i],
                all(grid.getChildAt(i)).filterIsInstance<ImageView>().isNotEmpty())
        }
    }

    @Test
    fun each_tile_has_a_comfortable_touch_target() {
        val a = more()
        val grid = all(a.window.decorView).filterIsInstance<GridLayout>().first()
        (0 until grid.childCount).forEach { i ->
            val tile = grid.getChildAt(i)
            assertTrue("مساحة اللمس صغيرة في البلاطة " + i + ": " + tile.minimumHeight,
                tile.minimumHeight >= 48 * a.resources.displayMetrics.density)
        }
    }

    @Test
    fun the_other_screens_are_still_reachable_below_the_grid() {
        val a = more()
        val texts = all(a.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        listOf("الإعدادات", "من نحن", "سياسة الخصوصية", "نسخة احتياطية", "أسعار مرجعية تاريخية", "عن التطبيق")
            .forEach { assertTrue("مدخل «$it» اختفى من «المزيد»", texts.contains(it)) }
    }

    @Test
    fun tapping_a_tile_opens_its_screen() {
        val a = more()
        val grid = all(a.window.decorView).filterIsInstance<GridLayout>().first()
        grid.getChildAt(1).performClick() // السبائك
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("البلاطة مفتحتش شاشة", next)
        assertEquals("بلاطة «السبائك» فتحت شاشة تانية",
            com.mersad.gold.ui.BarsActivity::class.java.name, next!!.component?.className)
    }
}
