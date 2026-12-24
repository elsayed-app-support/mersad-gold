package com.mersad.gold.ui

import com.mersad.gold.R

import androidx.appcompat.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import com.mersad.gold.prices.PriceStore
import com.mersad.gold.prices.Snapshot
import com.mersad.gold.prices.WalletAsset
import com.mersad.gold.prices.WalletMath
import java.math.BigDecimal
import java.math.RoundingMode

/** محفظتي: أصولك محفوظة على الجهاز بس، وبتتقيّم بآخر سعر متاح — وعمر السعر مكتوب جنبه. */
class WalletActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private lateinit var store: PriceStore
    private var snap: Snapshot? = null
    private val karats = listOf("ذهب عيار ٢٤" to (0 to 24), "ذهب عيار ٢١" to (0 to 21), "ذهب عيار ١٨" to (0 to 18), "فضة ٩٩٩" to (1 to 999))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PriceStore(this)
        snap = store.load()
        body = scrollRoot()
        render()
    }

    private fun render() {
        body.removeAllViews()
        addTitle(body, "محفظتي")
        addParagraph(body, "الأصول محفوظة على جهازك بس ومش بتترفع. التقييم بآخر سعر متاح من المصدر، ومكتوب تحت عمره — مش «سعر اللحظة».")
        priceFreshness(body, snap?.fetchedAt)

        val assets = store.wallet()
        if (assets.isEmpty()) {
            addParagraph(body, "مفيش أصول مسجلة. ضيف اللي عندك تحت، وهيتقيّم بآخر سعر متاح.")
            addButton(body, "أضف أصل") { addDialog(assets) }
            return
        }

        val summary = WalletMath.summarize(assets) { priceFor(it) }
        val stale = com.mersad.gold.prices.PriceFreshness.of(snap?.fetchedAt).isStale

        assets.forEach { a ->
            val c = addCard(body)
            val unitPrice = priceFor(a)
            val label = if (a.kind == "gold") "ذهب عيار ${a.karat}" else "فضة ٩٩٩"
            addRow(c, label, a.grams.stripTrailingZeros().toPlainString() + " جم")
            if (unitPrice == null) {
                addRow(c, "القيمة الحالية", "غير متاح — مفيش سعر منشور للعيار ده", col(R.color.warn_text))
            } else {
                val value = a.grams.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP)
                addRow(
                    c,
                    if (stale) "سعر الجرام (سعر قديم)" else "سعر الجرام",
                    show(unitPrice),
                    if (stale) col(R.color.danger) else col(R.color.text_primary)
                )
                addRow(c, "القيمة الحالية", money(value))
                a.cost?.let { cost ->
                    addRow(c, "إجمالي التكلفة", money(cost))
                    val diff = value.subtract(cost)
                    val color = if (diff.signum() >= 0) col(R.color.success) else col(R.color.danger)
                    addRow(c, if (diff.signum() >= 0) "ربح" else "خسارة", money(diff.abs()), color)
                }
            }
            addButton(c, "حذف") {
                store.saveWallet(assets.filter { it.id != a.id })
                render()
            }
        }

        val c = addCard(body, "الإجمالي")
        addRow(c, "قيمة الأصول اللي ليها سعر", money(summary.pricedValue))
        if (summary.totalCost.signum() > 0) {
            addRow(c, "إجمالي التكلفة (كل الأصول)", money(summary.totalCost))
            summary.profitOnPriced?.let { profit ->
                addRow(
                    c,
                    "الفرق عن التكلفة (للأصول المسعّرة)",
                    money(profit),
                    if (profit.signum() >= 0) col(R.color.success) else col(R.color.danger)
                )
            }
        }
        if (summary.partial) {
            addParagraph(
                c,
                "الإجمالي جزئي: " + summary.unpricedCount + " أصل من " + assets.size +
                    " من غير سعر منشور، فمش داخل في القيمة الحالية. والفرق عن التكلفة محسوب على الأصول المسعّرة بس (" +
                    summary.pricedCount + " أصل) — مش على المحفظة كلها.",
                col(R.color.warn_text)
            )
        }
        addButton(body, "أضف أصل") { addDialog(assets) }
        // «سجل الصفقات» اتشال من «المزيد»، والوصول للجوازات المحفوظة بقى من هنا.
        addButton(body, "جوازاتي وسجلي") {
            startActivity(android.content.Intent(this, HistoryActivity::class.java))
        }
    }

    private fun priceFor(a: WalletAsset): BigDecimal? = when {
        a.kind == "gold" -> snap?.gold(a.karat.toString())
        else -> snap?.silver("999")
    }

    private fun addDialog(existing: List<WalletAsset>) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(8))
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, karats.map { it.first })
        box.addView(spinner)
        val grams = EditText(this)
        grams.hint = "الكمية (جرام)"
        grams.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        box.addView(grams)
        val cost = EditText(this)
        cost.hint = "إجمالي تكلفة الشراء (جنيه) — اختياري"
        cost.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        box.addView(cost)

        AlertDialog.Builder(this)
            .setTitle("أضف أصل")
            .setView(box)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ") { _, _ ->
                val g = grams.text.toString().toBigDecimalOrNull()
                if (g == null || g.signum() <= 0) {
                    toastMsg("اكتب كمية أكبر من صفر.")
                    return@setPositiveButton
                }
                val (kind, karat) = karats[spinner.selectedItemPosition].second
                val list = existing + WalletAsset(
                    id = System.currentTimeMillis(),
                    kind = if (kind == 1) "silver" else "gold",
                    karat = karat,
                    grams = g,
                    cost = cost.text.toString().toBigDecimalOrNull()
                )
                store.saveWallet(list)
                render()
            }
            .show()
    }
}
