package com.mersad.gold

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mersad.gold.prices.PriceStore
import com.mersad.gold.ui.CaptureActivity
import com.mersad.gold.ui.InvoiceEntryActivity
import com.mersad.gold.ui.ReviewActivity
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
 * شاشة المراجعة (capture-spec §٤ · §٥): «—» لغير المقروء، البانر الثابت،
 * عدّاد الناقص، وتسليم للمحلل بمسودة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewScreenTest {

    private fun build(rawText: String? = null, withImage: Boolean = false): ReviewActivity {
        val intent = Intent(androidx.test.core.app.ApplicationProvider.getApplicationContext(), ReviewActivity::class.java)
        rawText?.let { intent.putExtra(CaptureActivity.EXTRA_RAW_TEXT, it) }
        if (withImage) intent.putExtra(CaptureActivity.EXTRA_IMAGE_URI, "file:///tmp/invoice.jpg")
        return Robolectric.buildActivity(ReviewActivity::class.java, intent).setup().get()
    }

    private fun texts(view: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) texts(view.getChildAt(i), out)
        return out
    }

    private fun all(activity: ReviewActivity) =
        texts(activity.window.decorView.findViewById(android.R.id.content))

    @Test
    fun `ستة صفوف من الفاتورة وكلها «—» من غير قراءة`() {
        val activity = build()
        val all = all(activity)
        // الصنف · العيار · الوزن · المصنعية · الدمغة · الضريبة
        listOf("الصنف", "العيار", "الوزن", "المصنعية", "الدمغة", "الضريبة").forEach {
            assertTrue(it, all.contains(it))
        }
        assertTrue(all.count { it == "—" } >= 6)
        // صفوف التطبيق موجودة
        assertTrue(all.any { it.contains("الإجمالي المطلوب للمقارنة") })
        assertTrue(all.any { it.contains("سعر الجرام") })
    }

    @Test
    fun `البانر وسطر الخصوصية ثابتين`() {
        val activity = build()
        val all = all(activity)
        assertTrue(all.any { it.startsWith("قراءة أولية من الصورة") })
        assertTrue(all.any { it.contains("مفيش حاجة بتترفع") })
    }

    @Test
    fun `القراءة بتملى الحقول المقروءة بس`() {
        val activity = build(rawText = "خاتم عيار 21 الوزن 4.15 جم")
        val all = all(activity)
        assertTrue(all.any { it == "عيار 21" })
        assertTrue(all.any { it.contains("جم") && it.startsWith("4") })
        // الدمغة والضريبة مش في النص → «—»
        assertTrue(all.count { it == "—" } >= 2)
    }

    @Test
    fun `عدّاد الناقص بيظهر لما فيه صورة وفيه ناقص`() {
        val activity = build(rawText = "خاتم عيار 21 الوزن 4 جم", withImage = true)
        assertTrue(all(activity).any { it.contains("ناقصة") })
    }

    @Test
    fun `الكتابة بتغيّر القيمة`() {
        val activity = build()
        activity.applyValue("weight", "4.15")
        assertTrue(all(activity).any { it == "4.15 جم" })
        activity.applyValue("weight", "")
        assertTrue(all(activity).count { it == "—" } >= 6)
    }

    @Test
    fun `التسليم بيكتب مسودة ويفتح المحلل`() {
        val activity = build()
        activity.applyValue("weight", "4")
        activity.applyValue("karat", "21")
        activity.applyValue("workmanship", "600")
        val button = findText(activity.window.decorView.findViewById(android.R.id.content), "كمّل التحليل")
        assertNotNull(button)
        button!!.performClick()

        val draft = PriceStore(activity).getString("invoice_draft")
        assertNotNull(draft)
        assertTrue(draft!!.contains("\"grams\":\"4\""))
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(InvoiceEntryActivity::class.java.name, next.component?.className)
    }

    @Test
    fun `المحلل بيقرا المسودة اللي شاشة المراجعة كتبتها`() {
        val review = build()
        review.applyValue("weight", "4")
        review.applyValue("karat", "21")
        review.applyValue("workmanship", "600")
        review.applyValue("item", "خاتم نصف جنيه")
        findText(review.window.decorView.findViewById(android.R.id.content), "كمّل التحليل")!!.performClick()

        val entry = Robolectric.buildActivity(InvoiceEntryActivity::class.java).setup().get()
        val texts = texts(entry.window.decorView.findViewById(android.R.id.content))
        // restoreDraft بيملا الصفوف والبيانات الوصفية من المسودة نفسها.
        assertTrue(texts.toString(), texts.any { it.contains("خاتم نصف جنيه") })
        assertTrue(texts.toString(), texts.any { it.contains("600") })
    }

    @Test
    fun `المحلل بيقف لو العيار مش محدد بدل ما يفترض 21`() {
        val draft = "{\"rows\":[{\"name\":\"\",\"karat\":0,\"grams\":\"4\",\"millis\":\"\"," +
            "\"count\":\"\",\"price\":\"\",\"work\":\"\",\"discount\":\"\",\"stonesGrams\":\"\"," +
            "\"stonesMillis\":\"\",\"stonesKnown\":false,\"cashbackPackaging\":\"\"}]," +
            "\"stated\":\"\",\"mode\":\"BUY\",\"metaMerchant\":\"\",\"metaInvoiceNo\":\"\"," +
            "\"metaInvoiceDate\":\"\",\"metaNotes\":\"\"}"
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        PriceStore(app).putString("invoice_draft", draft)
        val entry = Robolectric.buildActivity(InvoiceEntryActivity::class.java).setup().get()
        val texts = texts(entry.window.decorView.findViewById(android.R.id.content))
        assertTrue(texts.toString(), texts.any { it.contains("حدّد العيار") })
    }

    private fun findText(view: View, label: String): View? {
        if (view is TextView && view.text?.toString() == label) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findText(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }
}
