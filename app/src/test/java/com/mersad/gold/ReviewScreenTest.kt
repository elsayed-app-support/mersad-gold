package com.mersad.gold

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mersad.gold.domain.ReviewFields
import com.mersad.gold.prices.PriceStore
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewScreenTest {

    private fun build(): ReviewActivity =
        Robolectric.buildActivity(ReviewActivity::class.java).setup().get()

    private fun texts(view: View, out: MutableList<String> = mutableListOf()): List<String> {
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) texts(view.getChildAt(i), out)
        return out
    }

    @Test
    fun `من غير صورة كل الحقول بتظهر «—»`() {
        val activity = build()
        val all = texts(activity.window.decorView.findViewById(android.R.id.content))
        assertEquals(ReviewFields.SPECS.size, all.count { it == "—" })
        assertTrue(all.any { it.contains("مفيش صورة") })
    }

    @Test
    fun `الكتابة بتحول الحقل من «—» لقيمة`() {
        val activity = build()
        activity.applyValue("grossWeight", "12.345")
        val all = texts(activity.window.decorView.findViewById(android.R.id.content))
        assertTrue(all.contains("12.345"))
        assertEquals(ReviewFields.SPECS.size - 1, all.count { it == "—" })
    }

    @Test
    fun `مسح القيمة بيرجّعها «—»`() {
        val activity = build()
        activity.applyValue("totalDue", "5000")
        activity.applyValue("totalDue", "")
        val all = texts(activity.window.decorView.findViewById(android.R.id.content))
        assertEquals(ReviewFields.SPECS.size, all.count { it == "—" })
    }

    @Test
    fun `التسليم بيكتب مسودة ويفتح المحلل`() {
        val activity = build()
        activity.applyValue("totalDue", "5000")
        activity.applyValue("merchant", "ذهب النيل")
        val button = findButton(activity.window.decorView.findViewById(android.R.id.content), "كمّل في المحلل")
        assertNotNull(button)
        button!!.performClick()

        val draft = PriceStore(activity).getString("invoice_draft")
        assertNotNull(draft)
        assertTrue(draft!!.contains("ذهب النيل"))
        assertTrue(draft.contains("5000"))

        val next = shadowOf(activity).nextStartedActivity
        assertEquals(InvoiceEntryActivity::class.java.name, next.component?.className)
    }

    private fun findButton(view: View, label: String): View? {
        if (view is TextView && view.text?.toString() == label) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findButton(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }
}
