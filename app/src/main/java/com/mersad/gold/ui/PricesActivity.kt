package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.prices.ComputedPricing
import com.mersad.gold.prices.Endpoints
import com.mersad.gold.prices.PricesRepository
import com.mersad.gold.prices.PricesResult
import com.mersad.gold.prices.Snapshot

/**
 * شاشة الأسعار — من ملف الأسعار الموحّد gold.json بس، مفيش قراءة مباشرة من أي مصدر تاني.
 * بتعرض كل العيارات اللي الملف بينشرها (٢٤ · ٢٢ · ٢١ · ١٨ · ١٤) والجنيه.
 * لو الملف قال confirmed=false، سبب عدم التأكيد بيتعرض بالحرف زي ما هو.
 * لو آخر تحديث أقدم من ١٢ ساعة، الشاشة بتقول إن الأرقام مش سعر اللحظة.
 */
class PricesActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "أسعار الذهب في مصر")
        load()
    }

    private fun load() {
        if (loading) return
        loading = true
        val cached = PricesRepository(this).cached()
        body.removeAllViews()
        addTitle(body, "أسعار الذهب في مصر")
        if (cached != null) {
            render(PricesResult(cached, emptyList(), emptyList(), null, fromCache = true), partial = true)
        }
        val hint = TextView(this)
        hint.text = if (cached == null) "بنحمّل الأسعار…" else "بنحدّث الأسعار…"
        hint.textSize = 13f
        hint.setTextColor(col(R.color.gold_dark))
        body.addView(hint)

        Thread {
            val result = PricesRepository(this).load()
            runOnUiThread {
                loading = false
                body.removeAllViews()
                addTitle(body, "أسعار الذهب في مصر")
                render(result, partial = false)
            }
        }.start()
    }

    private fun render(result: PricesResult, partial: Boolean) {
        val snap = result.snapshot
        if (snap == null) {
            val c = addCard(body, "الأسعار مش متاحة دلوقتي")
            addParagraph(c, "السبب: " + (result.error ?: "المصدر مش رادّ"))
            addParagraph(c, "مفيش رقم بديل بيتعرض ومفيش رقم محسوب. لما الملف يرجع، الأسعار هتظهر لوحدها.")
            addButton(body, "تحديث") { load() }
            return
        }

        statusLine(snap, result)

        // أقدم من ١٢ ساعة = مش سعر اللحظة
        if (snap.isStale) {
            val w = addCard(body, "الأرقام مش سعر اللحظة")
            addParagraph(w, "آخر تحديث في الملف: " + (com.mersad.gold.util.DateText.any(snap.updatedAt).ifBlank { "غير معروف" }) +
                " — أقدم من ١٢ ساعة. اللي تحت هو آخر أرقام منشورة، مش سعر دلوقتي.", col(R.color.danger))
        }
        // confirmed=false: السبب زي ما الملف كتبه بالحرف
        if (!snap.confirmed) {
            val u = addCard(body, "الأرقام غير مؤكدة من مصدرين")
            addParagraph(u, snap.unconfirmedReason ?: "الملف بيقول إن الأرقام مش مؤكدة، ومكتبش السبب.", col(R.color.warn_text))
        }
        if (partial) {
            addParagraph(body, "دي آخر قراءة محفوظة على الجهاز، وبنحدّثها دلوقتي.", col(R.color.warn_text))
        }
        if (result.error != null) {
            addParagraph(body, result.error, col(R.color.warn_text))
        }

        goldSection(snap)
        addParagraph(body, "سعر الجرام بالجنيه المصري — بيع / شراء. اللي الملف مش ناشره بيتعرض «—».")
        computedSection(snap)
        addParagraph(body, "الأسعار استرشادية ومش نصيحة مالية، ومبتشملش المصنعية.")
        addButton(body, "تحديث") { load() }
        footer(snap)
    }

    /** حالة الأسعار بس — مفيش اسم مصدر ولا لوجو في أعلى الشاشة. */
    private fun statusLine(snap: Snapshot, result: PricesResult) {
        val c = addCard(body)
        val upd = TextView(this)
        upd.text = "آخر تحديث " + (com.mersad.gold.util.DateText.any(snap.updatedAt).ifBlank { "غير مذكور" })
        upd.textSize = 13f
        upd.setTextColor(col(R.color.text_secondary))
        c.addView(upd)

        // الإسناد مع الأرقام: مين أكّد السعر.
        val attr = TextView(this)
        attr.text = snap.attributionLine
        attr.textSize = 12f
        attr.setTextColor(if (snap.confirmed) col(R.color.success) else col(R.color.warn_text))
        c.addView(attr)

        val flag = TextView(this)
        if (!snap.confirmed) {
            flag.text = "غير مؤكد — الأرقام مش من مصدرين"
            flag.setTextColor(col(R.color.warn_text))
        } else {
            flag.text = "مؤكد من مصدرين"
            flag.setTextColor(col(R.color.success))
        }
        flag.textSize = 13f
        c.addView(flag)

        if (result.fromCache) {
            addParagraph(c, "الأسعار دي محفوظة على الجهاز من آخر قراءة ناجحة.", col(R.color.warn_text))
        }
    }

    /** الفوتر: اسم المصدر ولينكه، صغير وتحت خالص — للمصداقية مش للدعاية. */
    private fun footer(snap: Snapshot) {
        addDivider(body)
        val tv = TextView(this)
        tv.text = "المصدر: " + snap.sourceLabel
        tv.textSize = 11f
        tv.setTextColor(col(R.color.text_hint))
        body.addView(tv)

        val link = TextView(this)
        link.text = "افتح ملف الأسعار"
        link.textSize = 11f
        link.setTextColor(col(R.color.text_hint))
        link.setPadding(0, dp(4), 0, 0)
        link.setOnClickListener { openUrl(Endpoints.GOLD_JSON) }
        body.addView(link)
    }

    /**
     * السبائك والعملات: أرقام محسوبة من سعر الجرام، في قسم منفصل بلافتة واضحة.
     * القاعدة: مفيش رقم محسوب يتخلط مع سعر السوق المنشور.
     */
    private fun computedSection(snap: Snapshot) {
        val c = addCard(body, "سبائك وعملات — أرقام محسوبة")
        val warn = TextView(this)
        warn.text = "الأرقام دي محسوبة: سعر الجرام × الوزن. مش سعر سوق ومش سعر محل — المصنعية والدمغجة مش جوّاها."
        warn.textSize = 13f
        warn.setTextColor(col(R.color.warn_text))
        c.addView(warn)

        val bars = ComputedPricing.bars(snap.gold("24"))
        val coins = ComputedPricing.coins(snap.gold("21"))
        addDivider(c)
        addRow(c, "السبائك (محسوب)", "عيار ٢٤")
        bars.forEach { item ->
            addRow(c, item.label, (item.price?.let { show(it) } ?: "—") + " ج.م")
        }
        addDivider(c)
        addRow(c, "العملات (محسوب)", "عيار ٢١")
        coins.forEach { item ->
            addRow(c, item.label, (item.price?.let { show(it) } ?: "—") + " ج.م")
        }
        addParagraph(c, "لو سعر الجرام مش منشور، الحساب بيوقف ويظهر «—» بدل رقم تقديري.")
    }

    private fun goldSection(snap: Snapshot) {
        val c = addCard(body, "الجرام — بيع / شراء")
        // ٢٤ · ٢١ · ١٨ بس (قرار المالك: مصر مش بتتعامل بعيار ٢٢، و١٤ و١٢ و٩ مش مطلوبين).
        val names = listOf(
            "24" to "عيار ٢٤",
            "21" to "عيار ٢١",
            "18" to "عيار ١٨",
            "pound" to "جنيه ذهب"
        )
        var any = false
        names.forEach { (k, label) ->
            val q = snap.gold[k] ?: return@forEach
            val sell = q.sell?.let { show(it) } ?: "—"
            val buy = q.buy?.let { show(it) } ?: "—"
            addRow(c, label, sell + " / " + buy)
            any = true
        }
        if (!any) addRow(c, "الأسعار", "—")

        // المؤشر العالمي: بالدولار صريح، مش سعر مصر
        val ounce = snap.gold["ounce"]?.usdPerOunce
        if (ounce != null) {
            addDivider(c)
            addRow(c, "الأونصة عالميًا (دولار)", "$" + show(ounce))
            addParagraph(c, "ده سعر عالمي بالدولار — مش سعر الجرام في مصر، ومش داخل في أي حساب فوق.")
        }
    }
}
