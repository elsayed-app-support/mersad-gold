package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.ui.InvoiceEntryActivity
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
 * قرار المالك: المختار = تعبئة ذهبية + نص غامق (on_gold) · غير المختار = إطار رفيع + نص ثانوي.
 * والفرق بين مبلغين يتكتب بالكلام — مفيش إشارة + ولا − في التطبيق.
 * كل الاختبارات دي بتدخل من شاشة المحلل الحقيقية.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ChoiceAndDiffTextTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun open(): InvoiceEntryActivity {
        val a = Robolectric.buildActivity(InvoiceEntryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    private fun <T : View> collect(root: View, cls: Class<T>): List<T> {
        val out = ArrayList<T>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(cls.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun buttons(a: Activity) = collect(a.window.decorView, Button::class.java)
    private fun texts(a: Activity) = collect(a.window.decorView, TextView::class.java).map { it.text.toString() }

    /** `getTypeface()` بيرجع null لما الوزن بيتحدد بالـstyle — الوزن الفعلي في الـPaint. */
    private fun weightOf(b: Button): Int = b.paint.typeface?.style ?: Typeface.NORMAL

    private fun assertSelected(b: Button, why: String) {
        assertEquals("$why: لون النص لازم on_gold", ContextCompat.getColor(ctx, R.color.on_gold), b.currentTextColor)
        assertEquals("$why: النص لازم غامق", Typeface.BOLD, weightOf(b))
    }

    private fun assertUnselected(b: Button, why: String) {
        assertEquals("$why: لون النص لازم ثانوي", ContextCompat.getColor(ctx, R.color.text_secondary), b.currentTextColor)
        assertFalse("$why: النص مش غامق", weightOf(b) == Typeface.BOLD)
    }

    @Test
    fun the_chosen_karat_is_visible_at_a_glance() {
        val a = open()
        val karat = buttons(a).filter { it.text.toString() in listOf("24", "21", "18") }
        assertEquals("لازم ٣ أزرار عيار", 3, karat.size)
        val chosen = karat.first { it.text.toString() == "21" }
        assertSelected(chosen, "العيار المختار ٢١")
        karat.filter { it !== chosen }.forEach { assertUnselected(it, "العيار غير المختار") }
    }

    @Test
    fun the_chosen_kind_is_visible_at_a_glance() {
        val a = open()
        val kind = buttons(a).filter { it.text.toString() in listOf("مشغول", "سبيكة", "عملة") }
        assertEquals("لازم ٣ أزرار نوع", 3, kind.size)
        val chosen = kind.first { it.text.toString() == "مشغول" }
        assertSelected(chosen, "النوع المختار")
        kind.filter { it !== chosen }.forEach { assertUnselected(it, "النوع غير المختار") }
    }

    @Test
    fun the_chosen_box_state_is_visible_at_a_glance() {
        val a = open()
        val withBox = buttons(a).first { it.text.toString() == "مع العلبة" }
        val withoutBox = buttons(a).first { it.text.toString() == "بدون العلبة" }
        withBox.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(withBox, "مع العلبة بعد الاختيار")
        assertUnselected(withoutBox, "بدون العلبة")

        withoutBox.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(withoutBox, "بدون العلبة بعد الاختيار")
        assertUnselected(withBox, "مع العلبة")
    }

    @Test
    fun the_chosen_mode_is_visible_at_a_glance() {
        val a = open()
        val buy = buttons(a).first { it.text.toString() == "شراء من محل" }
        val sell = buttons(a).first { it.text.toString() == "بيع للمحل" }
        assertSelected(buy, "وضع الشراء الافتراضي")
        assertUnselected(sell, "وضع البيع")
        sell.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(sell, "وضع البيع بعد الاختيار")
        assertUnselected(buy, "وضع الشراء")
    }

    /** يملأ صنف ويضغط «حلّل الفاتورة» ويرجع كل النصوص الظاهرة. */
    private fun analyzeWith(statedTotal: String): List<String> {
        val a = open()
        val edits = collect(a.window.decorView, EditText::class.java)
        edits.getOrNull(4)?.setText(statedTotal)
        edits.getOrNull(5)?.setText("خاتم")
        edits.getOrNull(6)?.setText("18")
        edits.getOrNull(7)?.setText("500")
        edits.getOrNull(10)?.setText("1")
        edits.getOrNull(11)?.setText("5610")
        edits.getOrNull(12)?.setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        buttons(a).firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return texts(a)
    }

    @Test
    fun the_difference_is_written_in_words_when_the_invoice_is_higher() {
        val shown = analyzeWith("119520")
        val diffLine = shown.firstOrNull { it.contains("أكتر من المحسوب") }
        assertTrue("لازم جملة بالكلام تقول المكتوب أكتر من المحسوب — الظاهر: $shown", diffLine != null)
        assertTrue("الجملة لازم فيها المبلغ", diffLine!!.contains("14,681.25"))
    }

    @Test
    fun the_difference_is_written_in_words_when_the_invoice_is_lower() {
        val shown = analyzeWith("90000")
        val diffLine = shown.firstOrNull { it.contains("المحسوب أكتر من المكتوب") }
        assertTrue("لازم جملة تقول المحسوب أكتر من المكتوب — الظاهر: $shown", diffLine != null)
    }

    @Test
    fun no_amount_in_the_result_carries_a_plus_or_minus_sign() {
        val shown = analyzeWith("119520")
        val bad = shown.filter { t ->
            Regex("""(^|\s)[+−-]\s?\d""").containsMatchIn(t) || Regex("""\d\s?[+−-](\s|$|ج)""").containsMatchIn(t)
        }
        assertTrue("ممنوع إشارة + أو − على أي مبلغ: $bad", bad.isEmpty())
    }

    @Test
    fun the_notes_field_has_a_title_not_a_placeholder() {
        val a = open()
        val labels = collect(a.window.decorView, TextView::class.java).map { it.text.toString() }
        assertTrue("لازم عنوان ظاهر اسمه «ملاحظات»", labels.contains("ملاحظات"))
        val notesAsHint = collect(a.window.decorView, EditText::class.java)
            .any { it.hint?.toString() == "ملاحظات" }
        assertFalse("«ملاحظات» مش placeholder جوه الحقل", notesAsHint)
    }

    @Test
    fun the_chosen_karat_in_before_buying_is_visible_too() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val karat = buttons(a).filter { it.text.toString() in listOf("24", "21", "18") }
        assertEquals("لازم ٣ أزرار عيار في «قبل الشراء»", 3, karat.size)
        val chosen = karat.first { it.text.toString() == "21" }
        assertSelected(chosen, "العيار المختار ٢١ في قبل الشراء")
        karat.filter { it !== chosen }.forEach { assertUnselected(it, "العيار غير المختار") }
        val eighteen = karat.first { it.text.toString() == "18" }
        eighteen.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(eighteen, "العيار ١٨ بعد الاختيار")
        assertUnselected(chosen, "العيار ٢١ بعد ما اتنقل الاختيار")
    }

    @Test
    fun the_box_state_starts_on_an_explicit_undecided_chip() {
        val a = open()
        val none = buttons(a).first { it.text.toString() == "مش محدد" }
        val withBox = buttons(a).first { it.text.toString() == "مع العلبة" }
        assertSelected(none, "«مش محدد» هو الافتراضي الظاهر")
        assertUnselected(withBox, "مع العلبة")
        withBox.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(withBox, "مع العلبة بعد الاختيار")
        assertUnselected(none, "«مش محدد» بعد ما اتنقل الاختيار")
        none.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertSelected(none, "الرجوع لـ«مش محدد»")
    }

    @Test
    fun money_drops_the_zeros_when_the_amount_has_no_fraction() {
        val shown = analyzeWith("119520").map { it.replace('\u00A0', ' ') }
        assertTrue("مبلغ صحيح لازم يطلع «103,785 ج.م» — الظاهر: $shown",
            shown.any { it.contains("103,785 ج.م") })
        assertFalse("ممنوع «103,785.00» على الشاشة", shown.any { it.contains("103,785.00") })
        assertTrue("الكسر الحقيقي لازم يفضل «104,838.75 ج.م»",
            shown.any { it.contains("104,838.75 ج.م") })
    }
}
