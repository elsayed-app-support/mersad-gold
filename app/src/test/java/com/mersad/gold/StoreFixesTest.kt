package com.mersad.gold

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

/**
 * إصلاحات المتجر: لينكات «عن التطبيق»، مدخل الفضة في «المزيد»،
 * وجدول الأسعار بالقطع التلاتة (جنيه · نصف · ربع) ووحدته.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreFixesTest {

    private fun all(root: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) all(root.getChildAt(i), out)
        return out
    }

    private fun texts(root: View): List<String> =
        all(root).filterIsInstance<TextView>().map { it.text?.toString() ?: "" }

    private fun seed(updatedAt: String) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val snap = """
            {"origin":"goldjson","updatedAt":"$updatedAt","fetchedAt":${System.currentTimeMillis()},
             "priceSource":"bullion-live","confirmed":true,
             "gold":{
               "24":{"sell":"6411","buy":"6388","label":"عيار 24"},
               "21":{"sell":"5610","buy":"5590","label":"عيار 21"},
               "18":{"sell":"4809","buy":"4792","label":"عيار 18"},
               "pound":{"sell":"44880","buy":"44720","label":"جنيه ذهب"},
               "ounce":{"label":"الأونصة (دولار)","usdOz":"3638.83"}},
             "silver":{"999":{"sell":"77","label":"فضة ٩٩٩"}}}
        """.trimIndent()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", snap)
            .putLong("last_fetch", System.currentTimeMillis())
            .commit()
    }

    private fun freshStamp(): String = java.time.OffsetDateTime.now().toString()

    @Test
    fun about_links_point_to_the_real_repo() {
        val links = listOf(
            com.mersad.gold.ui.AboutActivity.SOURCE_URL,
            com.mersad.gold.ui.AboutActivity.RELEASES_URL,
            com.mersad.gold.ui.AboutActivity.API_LATEST
        )
        links.forEach {
            assertTrue("لينك مش على الريبو الحقيقي: $it", it.contains("elsayed-app-support/mersad-gold"))
            assertTrue("لسه فيه دومين قديم: $it", !it.contains("elsayedabosama1-cmyk"))
        }
    }

    @Test
    fun more_screen_has_a_silver_entry() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val silver = all(a.window.decorView).filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == "الفضة" }
        assertNotNull("مفيش مدخل «الفضة» في شاشة المزيد", silver)
        silver!!.performClick()
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("الضغط على «الفضة» مفتحش شاشة", next)
        assertEquals("الفضة فتحت حاجة تانية",
            com.mersad.gold.ui.SilverActivity::class.java.name, next.component?.className)
    }

    @Test
    fun prices_table_shows_the_three_pieces_with_unit_subline() {
        seed(freshStamp())
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val t = texts(a.window.decorView)
        assertTrue("صف الجنيه مش موجود", t.contains("جنيه ذهب"))
        assertTrue("صف نصف الجنيه مش موجود", t.contains("نصف جنيه"))
        assertTrue("صف ربع الجنيه مش موجود", t.contains("ربع جنيه"))
        assertEquals("سطر «للقطعة» لازم يظهر تحت التلات قطع بس، لقيت " +
            t.count { it == "للقطعة" }, 3, t.count { it == "للقطعة" })
        // الملف مش بينشر النصف والربع، فلازم «—» مش رقم محسوب.
        assertTrue("النصف/الربع لازم يظهروا «—»", t.count { it == "—" } >= 2)
        assertTrue("عنوان الوحدة مش موجود", t.any { it.contains("ج.م / جرام") })
    }

    @Test
    fun prices_screen_warns_when_the_file_is_older_than_twelve_hours() {
        seed("2026-12-20T10:00:00+02:00")
        // الشاشة بتعرض النسخة المحفوظة أول حاجة قبل ما تجيب الملف، فبنقيس
        // الرسم الأول (المحفوظ) قبل ما طلب الشبكة يرجّع نسخة جديدة.
        val controller = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).create()
        val a = controller.get()
        val t = texts(a.window.decorView)
        assertTrue("مفيش تحذير إن الملف قديم: $t", t.any { it.contains("أقدم من ١٢ ساعة") })
        controller.destroy()
    }
}
