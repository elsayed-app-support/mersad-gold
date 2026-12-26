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

    /** بيكتب اللقطة في الكاش **وبيرجّع نص الملف** عشان الاختبار يثبّت مصدر البيانات. */
    private fun seed(updatedAt: String, withHalfQuarter: Boolean = true): String {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val pieces = if (withHalfQuarter)
            ",\n               \"half\":{\"sell\":22520,\"label\":\"نصف جنيه\"},\n               \"quarter\":{\"sell\":11260,\"label\":\"ربع جنيه\"}"
        else ""
        val snap = """
            {"origin":"goldjson","updatedAt":"$updatedAt","fetchedAt":${System.currentTimeMillis()},
             "priceSource":"bullion-live","confirmed":true,
             "gold":{
               "24":{"sell":"6411","buy":"6388","label":"عيار 24"},
               "21":{"sell":"5610","buy":"5590","label":"عيار 21"},
               "18":{"sell":"4809","buy":"4792","label":"عيار 18"},
               "pound":{"sell":"44880","buy":"44720","label":"جنيه ذهب"}$pieces,
               "ounce":{"label":"الأونصة (دولار)","usdOz":"3638.83"}},
             "silver":{}}
        """.trimIndent()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", snap)
            .putLong("last_fetch", System.currentTimeMillis())
            .commit()
        return snap
    }

    /**
     * تثبيت مصدر البيانات: الشاشة بتجيب الملف الحيّ في الخلفية، فلو سيبناه مفتوح
     * الاختبار بيتغير حسب الشبكة (وده اللي كسر CI). هنا الملف اللي إحنا حاطّينه بس.
     */
    private fun withFeed(body: String, block: () -> Unit) {
        com.mersad.gold.prices.Http.override = { url ->
            if (url.contains("gold.json")) body else throw IllegalStateException("مفيش شبكة في الاختبار")
        }
        try {
            block()
        } finally {
            com.mersad.gold.prices.Http.override = null
        }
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
        // في الشبكة المدخل بلاطة قابلة للضغط، والنص جواها.
        var tile: View? = silver
        while (tile != null && !tile.isClickable) tile = tile.parent as? View
        assertNotNull("بلاطة «الفضة» مش قابلة للضغط", tile)
        tile!!.performClick()
        val next = shadowOf(a).nextStartedActivity
        assertNotNull("الضغط على «الفضة» مفتحش شاشة", next)
        assertEquals("الفضة فتحت حاجة تانية",
            com.mersad.gold.ui.SilverActivity::class.java.name, next.component?.className)
    }

    @Test
    fun prices_table_shows_the_three_pieces_with_unit_subline() {
        val feed = seed(freshStamp(), withHalfQuarter = true)
        withFeed(feed) {
            val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            val t = texts(a.window.decorView)
            assertTrue("صف الجنيه مش موجود", t.contains("جنيه ذهب"))
            assertTrue("صف نصف الجنيه مش موجود", t.contains("نصف جنيه"))
            assertTrue("صف ربع الجنيه مش موجود", t.contains("ربع جنيه"))
            assertEquals("سطر «للقطعة» لازم يظهر تحت التلات قطع بس، لقيت " +
                t.count { it == "للقطعة" }, 3, t.count { it == "للقطعة" })
            // النصف والربع بقوا منشورين في الملف، فلازم يظهروا بالرقم المنشور مش «—».
            assertTrue("نصف الجنيه لازم يظهر بالرقم المنشور 22,520: $t", t.any { it.contains("22,520") })
            assertTrue("ربع الجنيه لازم يظهر بالرقم المنشور 11,260: $t", t.any { it.contains("11,260") })
            assertTrue("مفيش قطع المفروض تظهر «—» وهي منشورة", t.none { it == "—" })
            assertTrue("عنوان الوحدة مش موجود", t.any { it.contains("ج.م / جرام") })
        }
    }

    @Test
    fun a_piece_the_source_does_not_publish_shows_a_dash() {
        val feed = seed(freshStamp(), withHalfQuarter = false)
        withFeed(feed) {
            val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            val t = texts(a.window.decorView)
            // النصف والربع مش منشورين في الملف ده، فالمفروض «—» مش رقم محسوب.
            assertTrue("النصف/الربع لازم يظهروا «—» لما المصدر مش ناشرهم: $t", t.count { it == "—" } >= 2)
        }
    }

    @Test
    fun prices_screen_warns_when_the_file_is_older_than_twelve_hours() {
        val feed = seed("2026-12-20T10:00:00+02:00")
        withFeed(feed) {
            val controller = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).create()
            val a = controller.get()
            val t = texts(a.window.decorView)
            assertTrue("مفيش تحذير إن الملف قديم: $t", t.any { it.contains("أقدم من ١٢ ساعة") })
            controller.destroy()
        }
    }
}
