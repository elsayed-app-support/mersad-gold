package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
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

/**
 * «قبل الشراء» من الشاشة نفسها: المستخدم بيدخل عرض التاجر ويضغط «قيّم العرض».
 * أهم قاعدة (H1): سعر الجرام خام — المصنعية بتتضاف لوحدها، مش داخلة في سعر الجرام.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class BeforeBuyingScreenTest {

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

    private fun open(): com.mersad.gold.ui.BeforeBuyingActivity {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.BeforeBuyingActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    private fun edits(a: Activity) = collect(a.window.decorView, EditText::class.java)

    private fun rowValue(a: Activity, label: String): String? {
        for (l in collect(a.window.decorView, TextView::class.java).filter { it.text.toString() == label }) {
            val row = l.parent as? android.widget.LinearLayout ?: continue
            if (row.childCount >= 2) (row.getChildAt(1) as? TextView)?.let { return it.text.toString() }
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

    private fun evaluate(a: com.mersad.gold.ui.BeforeBuyingActivity) {
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("قيّم") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun fill(a: Activity, net: String, offered: String, workmanship: String? = null, stated: String? = null) {
        val e = edits(a)
        e[0].setText(net)
        e[1].setText(offered)
        // الفهارس: 0 الوزن · 1 سعر الجرام · 2 المصنعية ج/جم · 3 إجمالي المصنعية · 7 الإجمالي المكتوب
        workmanship?.let { e[3].setText(it) }
        stated?.let { e[7].setText(it) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun the_offered_gram_price_is_raw_and_workmanship_is_added_on_top() {
        val a = open()
        fill(a, "10", "5610", "900")
        evaluate(a)
        assertEquals("56,100 ج.م", rowValue(a, "قيمة الذهب")?.replace('\u00A0', ' '))
        assertEquals("900 ج.م", rowValue(a, "المصنعية")?.replace('\u00A0', ' '))
        val total = rowValue(a, "الإجمالي المحسوب")
        assertTrue("الإجمالي لازم يبقى أكبر من قيمة الذهب لوحده: " + total, total != null && total != "56,100 ج.م" && total != "56,100 ج.م")
    }

    @Test
    fun the_screen_says_out_loud_that_the_gram_price_is_raw() {
        val a = open()
        val text = allText(a)
        assertTrue("لازم يكون مكتوب إن سعر الجرام خام", text.contains("خام"))
        assertTrue("ولازم توضيح إن المصنعية برّه السعر", text.contains("من غير مصنعية"))
    }

    @Test
    fun the_difference_to_what_the_shop_asks_is_shown() {
        val a = open()
        fill(a, "10", "5610", "900", "70000")
        evaluate(a)
        val text = allText(a)
        // القرار: الفرق بالكلام، مفيش إشارة + أو − على أي مبلغ.
        assertTrue("لازم يظهر الفرق بالكلام: " + text,
            text.contains("المطلوب من التاجر أكتر من المحسوب بـ"))
    }

    @Test
    fun karat_18_compares_against_the_published_market_range() {
        val a = open()
        collect(a.window.decorView, Button::class.java).firstOrNull { it.text.toString() == "18" }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        fill(a, "10", "4809", "1500")
        evaluate(a)
        assertTrue("عيار ١٨ لازم يقارن بالنطاق المنشور: " + allText(a),
            rowValue(a, "نطاق السوق المنشور للمصنعية") != null)
    }

    @Test
    fun saving_twice_creates_one_passport_only() {
        val a = open()
        fill(a, "10", "5610", "900")
        evaluate(a)
        val before = InvoiceAnalysisRepository(AppDatabase.get(ctx)).list().size
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("اعتماد") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("اعتماد") }?.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val after = InvoiceAnalysisRepository(AppDatabase.get(ctx)).list().size
        assertEquals("نفس العرض مايتحفظش مرتين", before + 1, after)
    }

    @Test
    fun a_missing_weight_or_price_is_refused_instead_of_guessing() {
        val a = open()
        val e = edits(a)
        e[0].setText("")
        e[1].setText("5610")
        evaluate(a)
        assertTrue("لازم يقول إن الوزن ناقص: " + allText(a), allText(a).contains("اكتب الوزن"))
    }
}
