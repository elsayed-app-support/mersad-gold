package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.ArrayAdapter
import com.mersad.gold.prices.PriceStore
import java.math.BigDecimal
import java.math.RoundingMode

/** حاسبة المصنعية: وزن + عيار + مصنعية/جم + رسوم − خصم. كل الأرقام من سعر المصدر المنشور. */
class CalculatorActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private val karats = listOf("عيار ٢٤" to 24, "عيار ٢١" to 21, "عيار ١٨" to 18)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "حاسبة الذهب")
        val snap = PriceStore(this).load()
        priceFreshness(body, snap?.fetchedAt)

        val c = addCard(body, "وزن × عيار + مصنعية ورسوم")
        val weight = field(c, "الوزن بالجرام")
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, com.mersad.gold.R.layout.item_dropdown, karats.map { it.first })
        c.addView(spinner)
        val wm = field(c, "المصنعية للجرام (جنيه)")
        val fees = field(c, "رسوم أو ضرائب إضافية (جنيه)")
        val discount = field(c, "خصم (جنيه)")
        val out = LinearLayout(this)
        out.orientation = LinearLayout.VERTICAL
        c.addView(out)

        addButton(c, "احسب التكلفة") {
            out.removeAllViews()
            val g = weight.text.toString().toBigDecimalOrNull()
            val karat = karats[spinner.selectedItemPosition].second
            val price = snap?.gold(karat.toString())
            if (g == null || g.signum() <= 0) {
                addParagraph(out, "اكتب وزن صحيح بالجرام.", col(R.color.danger)); return@addButton
            }
            if (price == null) {
                addParagraph(out, "السعر مش متاح دلوقتي لعيار $karat — مفيش حساب برقم تقديري.", col(R.color.danger))
                addParagraph(out, "افتح شاشة الأسعار عشان السعر يتسجل، وبعدها الحاسبة تشتغل.")
                return@addButton
            }
            val goldValue = g.multiply(price).setScale(2, RoundingMode.HALF_UP)
            val wmVal = (wm.text.toString().toBigDecimalOrNull() ?: BigDecimal.ZERO).multiply(g).setScale(2, RoundingMode.HALF_UP)
            val feesVal = fees.text.toString().toBigDecimalOrNull() ?: BigDecimal.ZERO
            val discVal = discount.text.toString().toBigDecimalOrNull() ?: BigDecimal.ZERO
            val total = goldValue.add(wmVal).add(feesVal).subtract(discVal).setScale(2, RoundingMode.HALF_UP)
            val perGram = total.divide(g, 2, RoundingMode.HALF_UP)
            addRow(out, "قيمة الذهب", money(goldValue))
            addRow(out, "المصنعية", money(wmVal))
            // نفس المرجع الموحّد: ٥٪ من سعر الجرام.
            addWorkmanshipRange(out, price, wm.text.toString().toBigDecimalOrNull(), null, g)
            addRow(out, "رسوم/ضرائب", money(feesVal))
            if (discVal.signum() > 0) addRow(out, "خصم", money(discVal))
            addRow(out, "الإجمالي", money(total))
            addRow(out, "تكلفة الجرام النهائية", money(perGram))
            addParagraph(out, "سعر الجرام المستخدم: " + money(price) + " (عيار $karat) — من آخر قراءة منشورة، مش سعر اللحظة.")
        }

        if (snap == null) {
            addParagraph(body, "السعر مش متاح دلوقتي: مفيش سعر محفوظ من ملف الأسعار الموحّد على الجهاز. افتح شاشة أسعار الذهب مرة، وبعدها الحاسبة تشتغل.", col(R.color.danger))
        }
    }

    private fun field(parent: LinearLayout, hint: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        parent.addView(e)
        return e
    }
}
