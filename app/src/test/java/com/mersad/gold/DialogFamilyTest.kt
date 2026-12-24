package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * «الأسطح النظامية»: كل الحوارات على عائلة واحدة (androidx.appcompat) عشان تطلع
 * بنفس الشكل على الثيم الغامق. كل اختبار بيفتح الحوار من الشاشة الحقيقية.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class DialogFamilyTest {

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

    private fun latestDialog(why: String): android.app.Dialog {
        val d = ShadowDialog.getLatestDialog()
        assertTrue("$why: مفيش حوار اتفتح", d != null)
        return d!!
    }

    private fun assertAppCompat(d: android.app.Dialog, why: String) {
        assertTrue("$why: العائلة لازم تكون androidx.appcompat — طلعت ${d.javaClass.name}",
            d is androidx.appcompat.app.AlertDialog)
    }

    @Test
    fun the_number_pad_dialog_is_appcompat() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.InvoiceEntryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val stated = collect(a.window.decorView, EditText::class.java)
            .firstOrNull { it.hint?.toString()?.contains("الإجمالي المكتوب") == true }
        assertTrue("لازم حقل الإجمالي المكتوب", stated != null)
        stated!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertAppCompat(latestDialog("لوحة الأرقام"), "لوحة الأرقام")
    }

    @Test
    fun the_wallet_add_dialog_is_appcompat() {
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.WalletActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val add = collect(a.window.decorView, Button::class.java).firstOrNull { it.text.toString() == "أضف أصل" }
        assertTrue("لازم زرار «أضف أصل»", add != null)
        add!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertAppCompat(latestDialog("حوار إضافة أصل"), "حوار إضافة أصل")
    }

    @Test
    fun the_saved_analysis_dialog_is_appcompat() {
        InvoiceAnalysisRepository(AppDatabase.get(ctx))
            .save("BUY", "COMPLETE", "23646", """{"schema":"mersad-analysis-snapshot/v2","passport":"V|1"}""")
        val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.HistoryActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val open = collect(a.window.decorView, Button::class.java)
            .firstOrNull { it.text.toString().contains("عرض لقطة التحليل") }
        assertTrue("لازم زرار عرض اللقطة بعد حفظ تحليل", open != null)
        open!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertAppCompat(latestDialog("لقطة التحليل المحفوظة"), "لقطة التحليل المحفوظة")
    }
}
