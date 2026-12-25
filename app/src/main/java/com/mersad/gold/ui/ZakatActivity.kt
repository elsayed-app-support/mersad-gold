package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import com.mersad.gold.domain.ZakatMath
import com.mersad.gold.prices.PriceStore

/**
 * حاسبة الزكاة: الذهب والفضة كل واحد بنصابه، والاتنين بيتجمعوا.
 * بتشتغل بالفضة لوحدها كمان، وبتقول عمر السعر اللي حسبت بيه.
 */
class ZakatActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private val karats = listOf("عيار ٢٤" to 24, "عيار ٢١" to 21, "عيار ١٨" to 18)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "حاسبة الزكاة")
        val snap = PriceStore(this).load()
        priceFreshness(body, snap?.fetchedAt)

        val c = addCard(body, "ذهبك وفضتك")
        val weight = field(c, "وزن الذهب بالجرام (سيبه فاضي لو مفيش)")
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, com.mersad.gold.R.layout.item_dropdown, karats.map { it.first })
        c.addView(spinner)
        val silverGrams = field(c, "وزن الفضة بالجرام (٩٩٩)")
        val out = LinearLayout(this)
        out.orientation = LinearLayout.VERTICAL
        c.addView(out)

        addButton(c, "احسب الزكاة", primary = true) {
            out.removeAllViews()
            val goldGrams = weight.text.toString().toBigDecimalOrNull()
            val silver = silverGrams.text.toString().toBigDecimalOrNull()
            val karat = karats[spinner.selectedItemPosition].second
            if ((goldGrams == null || goldGrams.signum() <= 0) && (silver == null || silver.signum() <= 0)) {
                addParagraph(out, "اكتب وزن ذهب أو وزن فضة — الحاسبة بتشتغل بالفضة لوحدها كمان.", col(R.color.danger))
                return@addButton
            }

            val r = ZakatMath.compute(
                goldGrams = goldGrams?.takeIf { it.signum() > 0 },
                karat = karat,
                goldPricePerGram = snap?.gold(karat.toString()),
                silverGrams = silver?.takeIf { it.signum() > 0 },
                silverPricePerGram = snap?.silver("999")
            )

            r.pureGoldGrams?.let { addRow(out, "الذهب الخالص", it.stripTrailingZeros().toPlainString() + " جم") }
            r.goldValue?.let { addRow(out, "قيمة الذهب", money(it)) }
            r.goldZakat?.let { addRow(out, "زكاة الذهب (٢٫٥٪)", money(it)) }
            r.silverValue?.let { addRow(out, "قيمة الفضة", money(it)) }
            r.silverZakat?.let { addRow(out, "زكاة الفضة (٢٫٥٪)", money(it)) }

            if (r.hasAnyNumber) {
                addDivider(out)
                addRow(out, "إجمالي الزكاة", money(r.total))
            }
            r.notes.forEach { addParagraph(out, "• " + it, col(R.color.warn_text)) }
            addParagraph(
                out,
                "نصاب الذهب ٨٥ جم خالص (عيار ٢٤) — يعني حوالي ٩٧٫١٥ جم من عيار ٢١ — و٥٩٥ جم للفضة، والزكاة ٢٫٥٪. " +
                    "قيمة الذهب بتتحسب على وزنه بعياره × سعر جرام نفس العيار. " +
                    "الحاسبة بتحسب الذهب والفضة بس — مش أموال ولا عروض تجارة ولا ديون. ده تقدير حسابي مش فتوى.",
                col(R.color.text_secondary)
            )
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
