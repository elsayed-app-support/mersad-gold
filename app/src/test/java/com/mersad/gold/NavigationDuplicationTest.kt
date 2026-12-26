package com.mersad.gold

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * مفيش زرار بيعمل نفس حاجة زرار تاني على نفس الشاشة.
 * العيب اللي العميل لاقاه: «الأقسام» في الرئيسية كان فيها الذهب والفضة والمزيد،
 * وهم نفسهم موجودين في الشريط السفلي تحتها.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class NavigationDuplicationTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun buttons(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is Button) v.text?.toString()?.let { out.add(it) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_home_shortcuts_do_not_repeat_the_bottom_bar() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val labels = buttons(a.window.decorView)
        listOf("الذهب", "الفضة", "الرئيسية", "محفظتي", "المزيد").forEach { tab ->
            assertFalse("زرار «$tab» مكرر — هو أصلاً في الشريط السفلي. الأزرار: $labels", labels.contains(tab))
        }
    }

    @Test
    fun the_home_shortcuts_keep_what_has_no_bottom_tab() {
        // الرئيسية v2 مابقاش فيها اختصارات: الإجراء الأساسي هو التحليل.
        // السبائك والعملات مالهمش تاب في الدوك، فمدخلهم بقى «المزيد» —
        // القاعدة نفسها: مفيش شاشة بتفضل بلا مدخل.
        val home = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("الإجراء الأساسي في الرئيسية لازم يفضل",
            buttons(home.window.decorView).contains("صوّر الفاتورة"))
        val more = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        // المداخل بقت بلاطات في شبكة (نص + أيقونة) مش أزرار.
        val labels = texts(more.window.decorView)
        listOf("السبائك", "العملات", "الفضة").forEach { keep ->
            assertTrue("«$keep» لازم يكون ليه مدخل في «المزيد»: $labels", labels.contains(keep))
        }
    }

    @Test
    fun the_more_screen_has_no_duplicate_or_repeated_entries() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val labels = buttons(a.window.decorView)
        assertEquals("في زرار متكرر في «المزيد»: $labels", labels.size, labels.toSet().size)
        // «الفضة» اتشالت من القايمة دي بعد ما الدوك بقى ٤ تابات (أسعار/سجل/محفظتي/المزيد)
        // بلا تاب فضة — فمدخلها الوحيد بقى «المزيد» بقرار المالك (٢٥ ديسمبر).
        // السبائك والعملات اتنقلوا لـ«المزيد» بعد الرئيسية v2 (مابقاش لهم اختصار هناك)،
        // فمش بقوا تكرار. اللي لسه ممنوع: أي حاجة ليها تاب في الدوك أو الإجراء الأساسي.
        listOf("الذهب", "المزيد", "محلل الفواتير", "صوّر الفاتورة").forEach { notHere ->
            assertFalse("«$notHere» متكرر في «المزيد»: $labels", labels.contains(notHere))
        }
    }
}
