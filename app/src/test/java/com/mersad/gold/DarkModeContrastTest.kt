package com.mersad.gold

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * الوضع الداكن مش «قلب ألوان»: كل دور لوني بيتصمم لوحده، وكل لون نص لازم يتقرأ
 * على الخلفية اللي بيظهر عليها. الاختبار بيحسب نسبة التباين (WCAG) في الوضعين
 * وبيفشل لو لون بقى غير مقروء — ده اللي بيحمي «سعر قديم» و«غير مؤكد» و«الربح».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class DarkModeContrastTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun color(id: Int): Int = androidx.core.content.ContextCompat.getColor(ctx, id)

    private fun channel(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    private fun luminance(c: Int): Double =
        0.2126 * channel((c shr 16) and 0xFF) +
            0.7152 * channel((c shr 8) and 0xFF) +
            0.0722 * channel(c and 0xFF)

    private fun contrast(fg: Int, bg: Int): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        val hi = maxOf(a, b)
        val lo = minOf(a, b)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** نص أساسي وثانوي ولون تحذير على كل خلفية بيظهروا عليها. */
    private fun assertTextIsReadable(tag: String) {
        val paper = color(R.color.paper)
        val surface = color(R.color.surface)
        val surfaceAlt = color(R.color.surface_alt)

        fun atLeast(fgName: String, fg: Int, bgName: String, bg: Int, need: Double) {
            val r = contrast(fg, bg)
            assertTrue(
                tag + ": " + fgName + " على " + bgName + " تباينه " + String.format("%.2f", r) +
                    " وأقل مسموح " + need,
                r >= need
            )
        }

        atLeast("text_primary", color(R.color.text_primary), "paper", paper, 7.0)
        atLeast("text_primary", color(R.color.text_primary), "surface", surface, 7.0)
        atLeast("text_primary", color(R.color.text_primary), "surface_alt", surfaceAlt, 7.0)
        atLeast("text_secondary", color(R.color.text_secondary), "paper", paper, 4.5)
        atLeast("text_secondary", color(R.color.text_secondary), "surface", surface, 4.5)
        atLeast("text_hint", color(R.color.text_hint), "paper", paper, 3.0)
        atLeast("danger", color(R.color.danger), "paper", paper, 4.5)
        atLeast("danger", color(R.color.danger), "surface", surface, 4.5)
        atLeast("warn_text", color(R.color.warn_text), "paper", paper, 4.5)
        atLeast("warn_text", color(R.color.warn_text), "surface_alt", surfaceAlt, 4.5)
        atLeast("success", color(R.color.success), "paper", paper, 4.5)
        atLeast("success", color(R.color.success), "surface", surface, 4.5)
        atLeast("gold_dark", color(R.color.gold_dark), "paper", paper, 4.5)
        atLeast("gold_dark", color(R.color.gold_dark), "surface", surface, 4.5)
    }

    @Test
    fun light_mode_text_is_readable() {
        assertTextIsReadable("فاتح")
        assertTrue("خلفية الفاتح لازم تبقى فاتحة", luminance(color(R.color.paper)) > 0.8)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun dark_mode_text_is_readable() {
        assertTextIsReadable("داكن")
        assertTrue("خلفية الداكن لازم تبقى غامقة", luminance(color(R.color.paper)) < 0.05)
    }

    /** «سعر قديم» أحمر و«غير مؤكد» برتقالي: لازم يفضلوا متمايزين عن النص العادي في الداكن كمان. */
    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun dark_warning_colors_stay_distinct_from_normal_text() {
        val primary = color(R.color.text_primary)
        val danger = color(R.color.danger)
        val warn = color(R.color.warn_text)
        assertTrue("الأحمر لازم يبان مختلف عن النص العادي", contrast(danger, primary) > 1.3)
        assertTrue("البرتقالي لازم يبان مختلف عن النص العادي", contrast(warn, primary) > 1.3)
        assertTrue("الأحمر والبرتقالي لازم يختلفوا عن بعض", danger != warn)
    }

    /** كل دور لوني لازم يكون متصمم للداكن، مش قيم الفاتح مسيبة زي ما هي. */
    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun every_semantic_role_is_redesigned_for_dark() {
        val roles = mapOf(
            "gold" to R.color.gold, "gold_dark" to R.color.gold_dark, "gold_light" to R.color.gold_light,
            "ink" to R.color.ink, "paper" to R.color.paper, "ok" to R.color.ok, "warn" to R.color.warn,
            "bad" to R.color.bad, "text_primary" to R.color.text_primary,
            "text_secondary" to R.color.text_secondary, "text_hint" to R.color.text_hint,
            "danger" to R.color.danger, "warn_text" to R.color.warn_text, "success" to R.color.success,
            "surface" to R.color.surface, "surface_alt" to R.color.surface_alt, "divider" to R.color.divider
        )
        val night = android.content.res.Configuration(ctx.resources.configuration)
        night.uiMode = (night.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val nightCtx = ctx.createConfigurationContext(night)
        val day = android.content.res.Configuration(ctx.resources.configuration)
        day.uiMode = (day.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
            android.content.res.Configuration.UI_MODE_NIGHT_NO
        val dayCtx = ctx.createConfigurationContext(day)

        val notRedesigned = roles.filter { (_, id) ->
            androidx.core.content.ContextCompat.getColor(nightCtx, id) ==
                androidx.core.content.ContextCompat.getColor(dayCtx, id)
        }.keys
        assertTrue("أدوار لسه بنفس قيمة الفاتح في الداكن: " + notRedesigned, notRedesigned.isEmpty())
    }

    /** ألوان الخلفية في الداكن دافئة زي هوية الذهب، مش أسود صافي ولا رمادي أزرق. */
    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-420dpi")
    fun dark_backgrounds_are_warm_not_pure_black() {
        val paper = color(R.color.paper)
        val r = (paper shr 16) and 0xFF
        val g = (paper shr 8) and 0xFF
        val b = paper and 0xFF
        assertTrue("الخلفية مش سوداء صافية", r + g + b > 0)
        assertTrue("الخلفية دافئة: أحمر > أزرق", r > b)
        assertTrue("مش رمادي مزرق", b < r)
    }
}
