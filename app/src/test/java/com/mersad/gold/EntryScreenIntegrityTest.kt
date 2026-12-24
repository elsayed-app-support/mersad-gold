package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.analyzer.InvoiceAnalyzer
import com.mersad.gold.domain.ZakatMath
import com.mersad.gold.ocr.ArabicNumbers
import com.mersad.gold.ui.InvoiceEntryActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * كل اختبار هنا بيدخل من **الشاشة اللي المستخدم بيستخدمها** (محلل الفواتير)،
 * مش من دالة مساعدة موازية. ده اللي كان ناقص: اختبار A7 كان بيختبر المحرك
 * والشاشة كانت بتضرب الوزن في العدد.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class EntryScreenIntegrityTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun bd(v: String) = BigDecimal(v)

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

    private fun edits(a: Activity): List<EditText> = collect(a.window.decorView, EditText::class.java)

    /** يقرا قيمة صف في أي بطاقة: العنوان وبعده القيمة. */
    private fun rowValue(a: Activity, label: String): String? {
        val labels = collect(a.window.decorView, TextView::class.java).filter { it.text.toString() == label }
        for (l in labels) {
            val row = l.parent as? android.widget.LinearLayout ?: continue
            if (row.childCount >= 2) {
                val v = row.getChildAt(1) as? TextView ?: continue
                return v.text.toString()
            }
        }
        return null
    }

    private fun allText(a: Activity): String {
        val sb = StringBuilder()
        fun walk(v: View) {
            if (v is TextView) sb.append(v.text).append(" ⏎ ")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(a.window.decorView)
        return sb.toString()
    }

    private fun clickAnalyze(a: InvoiceEntryActivity) {
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("حلّل") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    // ---------- ١: الوزن المدخل = إجمالي السطر، والعدد بيوصف ----------

    @Test
    fun twelve_grams_with_three_pieces_is_still_twelve_grams() {
        val a = open()
        val e = edits(a)
        e[5].setText("خاتم")
        e[6].setText("12")
        e[10].setText("3")
        e[11].setText("5610")
        e[12].setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        clickAnalyze(a)
        val totalWeight = rowValue(a, "إجمالي الوزن")
        assertEquals("١٢ جم × ٣ قطع لازم تفضل ١٢ جم", "12.00 جم", totalWeight)
        val metal = rowValue(a, "الإجمالي المحسوب")
        assertNotNull(metal)
        // ١٢ × ٥٦١٠ = ٦٧٣٢٠ (+ دمغة + ضريبة) — مش ٣٦ × ٥٦١٠
        assertFalse("الوزن اتضرب في العدد: " + metal, metal!!.startsWith("241") || metal.startsWith("201"))
    }

    // ---------- ٢: السبيكة مش مشغول ----------

    @Test
    fun a_bar_row_is_not_charged_the_worked_hallmark() {
        val a = open()
        val bar = collect(a.window.decorView, Button::class.java).firstOrNull { it.text.toString() == "سبيكة" }
        assertNotNull("لازم يكون فيه اختيار نوع الصنف (سبيكة) في الشاشة", bar)
        bar!!.performClick()
        val e = edits(a)
        e[5].setText("سبيكة ٢٠٠ جم")
        e[6].setText("200")
        e[11].setText("6411")
        shadowOf(Looper.getMainLooper()).idle()
        clickAnalyze(a)
        val hallmark = rowValue(a, "إجمالي الدمغة")
        assertNotNull(hallmark)
        // ٢٠٠ جم سبيكة × ٠٫٠٢ = ٤ ج.م، مش ٢٠٠ × ١٫٥ = ٣٠٠
        assertEquals("4.00 ج.م", hallmark)
    }

    // ---------- ٣: العلامة العشرية العربية ----------

    @Test
    fun an_arabic_decimal_point_is_a_decimal_not_thousands() {
        val parsed = ArabicNumbers.parse("١٫٢٥٠")
        assertEquals("١٫٢٥٠ لازم تبقى ١٫٢٥", 0, bd("1.250").compareTo(parsed.value))
        assertFalse("مش ملتبس — العلامة العربية عشرية صريحة", parsed.ambiguous)
    }

    @Test
    fun the_screen_shows_the_arabic_decimal_weight_as_one_and_a_quarter() {
        val a = open()
        val e = edits(a)
        e[5].setText("خاتم")
        e[6].setText("١٫٢٥٠")
        e[11].setText("5610")
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("الوزن الظاهر: " + allText(a), allText(a).contains("1.25 جم"))
        clickAnalyze(a)
        val totalWeight = rowValue(a, "إجمالي الوزن")
        assertEquals("1.25 جم", totalWeight)
    }

    // ---------- ٣ب: الرقم الملتبس يوصل للواجهة ----------

    @Test
    fun an_ambiguous_number_is_shown_and_blocks_the_total() {
        val a = open()
        val e = edits(a)
        e[5].setText("خاتم")
        e[6].setText("1.250") // ممكن ١٫٢٥ أو ١٢٥٠
        e[11].setText("5610")
        shadowOf(Looper.getMainLooper()).idle()
        val text = allText(a)
        assertTrue("لازم تحذير ملتبس يبان للمستخدم: " + text, text.contains("ملتبس"))
        clickAnalyze(a)
        val total = rowValue(a, "الإجمالي المحسوب")
        assertTrue("الإجمالي لازم يبقى غير متاح مش رقم مخمّن: " + total,
            total == null || total.contains("غير متاح") || total.contains("ملتبس"))
    }

    // ---------- ٦: سطر ناقص الوزن ----------

    @Test
    fun a_row_without_a_weight_is_shown_as_incomplete_and_blocks_the_total() {
        val a = open()
        // صف كامل
        var e = edits(a)
        e[5].setText("خاتم")
        e[6].setText("4")
        e[11].setText("5610")
        e[12].setText("900")
        shadowOf(Looper.getMainLooper()).idle()
        // صف تاني اتكتب اسمه بس
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("صنف جديد") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        e = edits(a)
        e[14].setText("سبيكة بدون وزن")
        shadowOf(Looper.getMainLooper()).idle()
        val text = allText(a)
        assertTrue("السطر الناقص لازم يبان بسطر واضح: " + text, text.contains("سطر ناقص"))
        assertTrue("لازم يذكر اسم السطر الناقص: " + text, text.contains("سبيكة بدون وزن"))
        clickAnalyze(a)
        val total = rowValue(a, "الإجمالي المحسوب")
        assertTrue("مفيش إجمالي نهائي وفيه سطر ناقص: " + total,
            total == null || total.contains("غير متاح") || total.contains("ناقص"))
    }

    // ---------- ٨: حذف كل بياناتي بيمسح اختيار الوضع ----------

    @Test
    fun wiping_all_data_also_resets_the_display_mode() {
        com.mersad.gold.util.ThemePref.set(ctx, com.mersad.gold.util.ThemeMode.DARK)
        assertEquals(com.mersad.gold.util.ThemeMode.DARK, com.mersad.gold.util.ThemePref.get(ctx))
        com.mersad.gold.data.UserDataWipe.wipe(
            com.mersad.gold.data.AppDatabase.get(ctx),
            ctx.getSharedPreferences(com.mersad.gold.data.UserDataWipe.PREFS_NAME, Context.MODE_PRIVATE),
            ctx.filesDir, ctx.cacheDir,
            listOf(ctx.getSharedPreferences(com.mersad.gold.util.ThemePref.PREFS, Context.MODE_PRIVATE))
        )
        assertEquals("اختيار الوضع جزء من بيانات المستخدم",
            com.mersad.gold.util.ThemeMode.SYSTEM, com.mersad.gold.util.ThemePref.get(ctx))
    }

    // ---------- ٤: وضع البيع مع فصوص غير معروفة ----------

    @Test
    fun sell_mode_with_unknown_stones_is_not_marked_complete() {
        val r = InvoiceAnalyzer.analyze(
            ctx,
            listOf(
                InvoiceAnalyzer.ItemInput(
                    name = "خاتم", karat = 21, grossGrams = bd("5"),
                    stonesKnown = false, gramPrice = bd("5610")
                )
            ),
            mode = InvoiceAnalyzer.Mode.SELL
        )
        assertTrue("وضع البيع مع فصوص غير معروفة لازم يبقى محتاج مراجعة مش مكتمل",
            r.status != InvoiceAnalyzer.Status.COMPLETE)
        assertTrue("لازم تحذير فصوص مش واضحة",
            r.items[0].issues.any { it.message.contains("الفصوص مش واضحة") })
    }

    // ---------- ٥: خصم أكبر من قيمة البيع ----------

    @Test
    fun a_discount_bigger_than_the_sale_value_never_produces_a_negative_total() {
        val r = InvoiceAnalyzer.analyze(
            ctx,
            listOf(
                InvoiceAnalyzer.ItemInput(
                    name = "خاتم", karat = 21, grossGrams = bd("1"),
                    stonesKnown = true, stonesGrams = bd("0"),
                    gramPrice = bd("5610"), discount = bd("9000")
                )
            ),
            mode = InvoiceAnalyzer.Mode.SELL
        )
        val item = r.items[0]
        assertTrue("مفيش صافي سالب", item.total == null || item.total.signum() >= 0)
        assertEquals("مش مكتمل", InvoiceAnalyzer.Status.NEEDS_REVIEW, item.status)
        assertTrue("لازم تحذير الخصم", item.issues.any { it.message.contains("الخصم") })
    }

    // ---------- ٧: الزكاة بتقرّب قبل فحص النصاب ----------

    @Test
    fun zakat_compares_the_exact_pure_weight_before_rounding() {
        // ٩٧٫١٤٢٨٥ جم عيار ٢١ = ٨٤٫٩٩٩٩٩ جم خالص — أقل من النصاب، والتقريب بيطلّعه ٨٥٫٠٠٠
        val r = ZakatMath.compute(
            goldGrams = bd("97.14285"), karat = 21,
            goldPricePerGram = bd("5610"), silverGrams = null, silverPricePerGram = null
        )
        assertEquals("مفيش زكاة على وزن أقل من النصاب بفتات", null, r.goldZakat)
        assertTrue("لازم توضيح إنه أقل من النصاب",
            r.notes.any { it.contains("أقل من النصاب") })
    }
}
