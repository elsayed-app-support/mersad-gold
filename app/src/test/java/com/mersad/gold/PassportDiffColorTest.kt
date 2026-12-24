package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * جواز الصفقة: الفرق بين المحسوب والمكتوب بيتلوّن بنفس قاعدة بقية الشاشات —
 * الجملة ثانوية والمبلغ بس عليه اللون. البناء في الـdomain، والتلوين في الرندر.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class PassportDiffColorTest {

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

    private fun openPassport(stated: String): Activity {
        fun bd(v: String) = BigDecimal(v)
        val result = com.mersad.gold.analyzer.InvoiceAnalyzer.analyze(
            ctx,
            listOf(
                com.mersad.gold.analyzer.InvoiceAnalyzer.ItemInput(
                    name = "خاتم نصف جنيه", karat = 21, grossGrams = bd("4"),
                    stonesKnown = true, stonesGrams = bd("0"),
                    gramPrice = bd("5610"), workmanshipTotal = bd("1200")
                )
            ),
            statedInvoiceTotal = bd(stated)
        )
        val passport = com.mersad.gold.domain.DealPassportBuilder.build(
            com.mersad.gold.analyzer.InvoiceAnalyzer.Mode.BUY,
            result,
            com.mersad.gold.domain.PassportMeta(merchantName = "مجوهرات النور"),
            createdAt = "2026-12-25 01:00"
        )
        val id = InvoiceAnalysisRepository(AppDatabase.get(ctx)).save(
            "BUY", "COMPLETE", null,
            """{"passport":${org.json.JSONObject.quote(passport.serialize())}}"""
        )
        return Robolectric.buildActivity(
            com.mersad.gold.ui.DealPassportActivity::class.java,
            android.content.Intent(ctx, com.mersad.gold.ui.DealPassportActivity::class.java).putExtra("recordId", id)
        ).setup().get().also { shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun diffRow(a: Activity): TextView? =
        collect(a.window.decorView, TextView::class.java)
            .firstOrNull { it.text.toString().contains("الفرق بين المحسوب والمكتوب") }

    @Test
    fun the_passport_difference_sentence_is_secondary_and_the_amount_is_colored() {
        // المكتوب أعلى من المحسوب → التاجر بيطلب أكتر → أحمر.
        val row = diffRow(openPassport("26000"))
        assertTrue("لازم صف الفرق في الجواز", row != null)
        val text = row!!.text as Spanned
        assertEquals("الجملة نفسها لازم تكون ثانوية",
            ContextCompat.getColor(ctx, R.color.text_secondary), row.currentTextColor)
        val spans = text.getSpans(0, text.length, ForegroundColorSpan::class.java)
        assertTrue("المبلغ لازم يكون ملوّن لوحده", spans.isNotEmpty())
        assertEquals("التاجر بيطلب أكتر → danger",
            ContextCompat.getColor(ctx, R.color.state_danger), spans.first().foregroundColor)
        val colored = text.substring(text.getSpanStart(spans.first()), text.getSpanEnd(spans.first()))
        assertTrue("الملوّن هو المبلغ بس، مش الجملة: $colored", colored.matches(Regex(""".*[\d,]+\.\d{2}.*""")))
        assertTrue("الجملة مفيش فيها إشارة + أو −", !text.contains("+") && !text.contains("−"))
    }

    @Test
    fun when_the_computed_is_higher_the_amount_is_green() {
        val row = diffRow(openPassport("10000"))
        assertTrue("لازم صف الفرق في الجواز", row != null)
        val text = row!!.text as Spanned
        val spans = text.getSpans(0, text.length, ForegroundColorSpan::class.java)
        assertTrue("المبلغ لازم يكون ملوّن", spans.isNotEmpty())
        assertEquals("المحسوب أعلى → ok",
            ContextCompat.getColor(ctx, R.color.state_ok), spans.first().foregroundColor)
    }
}
