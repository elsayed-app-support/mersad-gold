package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.widget.LinearLayout
import com.mersad.gold.prices.PriceStore
import java.math.BigDecimal

/**
 * التحليلات: سجل سعر يومي محلي، جدول شهري بالجنيه، ومؤشر الذهب العالمي باسمه.
 * التاريخ بيتسجل على الجهاز من يوم التثبيت — مفيش مصدر تاريخي لأسعار مصر.
 */
class AnalyticsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        val store = PriceStore(this)
        addTitle(body, "التحليلات")

        val points = store.history()
        if (points.isEmpty()) {
            addParagraph(body, "مفيش قراءات مسجّلة لسه. كل مرة شاشة الأسعار تعرض سعر جديد بنسجّل قراءة في اليوم، فارجع بعد شوية وهتلاقي حركة السعر.")
        } else {
            val c = addCard(body, "السجل: ${points.size} يوم")
            points.takeLast(14).reversed().forEach { p ->
                addRow(c, p.date.toString(), show(p.p21) + " ج.م/جم (عيار ٢١)")
            }
            addParagraph(c, "عيار ٢١ من قراءات كارت «الذهب اليوم» على جهازك. مفيش نقاط مخترعة ولا استكمال للفجوات.")
        }

        val monthly = store.monthly(points) { it.p21 }
        val m = addCard(body, "الجدول الشهري — عيار ٢١ (جنيه)")
        if (points.size < 2) {
            addParagraph(m, "الجدول الشهري بيبدأ يظهر لما يبقى فيه يومين على الأقل مسجّلين. على تثبيت جديد التحليلات بتبدأ فاضية، وده طبيعي.")
        } else if (monthly.isEmpty()) {
            addParagraph(m, "مفيش بيانات كافية.")
        } else {
            monthly.forEach { row ->
                addRow(
                    m,
                    row.month.toString(),
                    "متوسط " + show(row.avg) + " · آخر " + show(row.last) +
                        " · التغير بين أول وآخر قراءة " + (row.changePct?.let { show(it) + "%" } ?: "—") +
                        " · " + row.days + " يوم رصد"
                )
            }
            addParagraph(
                m,
                "المتوسط محسوب على أيام الرصد المسجّلة بس — مش على الشهر كله. " +
                    "لو «يوم رصد» قليل، الرقم بيعبّر عن الأيام دي مش عن الشهر. " +
                    "والتغير بين أول قراءة وآخر قراءة في الشهر، مش بين شهر وشهر.",
                col(R.color.text_secondary)
            )
        }

        val global = store.monthly(points) { it.usdPerGram }
        val g = addCard(body, "مؤشر الذهب العالمي (دولار/جرام)")
        if (global.isEmpty()) {
            addParagraph(g, "مفيش نقاط عالمية مسجّلة بعد. المؤشر بيتسجل مع كل قراءة سعر من المصدر.")
        } else {
            global.forEach { row ->
                addRow(g, row.month.toString(), "متوسط " + show(row.avg) + " · أدنى " + show(row.min) + " · أعلى " + show(row.max))
            }
        }
        addParagraph(g, "ده مؤشر عالمي بالدولار مش سعر مصر، ومفصول تمامًا عن أسعار «الذهب اليوم» المصرية.")

        addParagraph(body, "الأداء الشهري الحقيقي محتاج وقت: التاريخ بيتبنى على الجهاز من يوم التثبيت، ومفيش مصدر تاريخي لأسعار الذهب المصري.")
    }
}
