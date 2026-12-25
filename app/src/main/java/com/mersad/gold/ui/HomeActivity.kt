package com.mersad.gold.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.prices.PriceStore
import com.mersad.gold.prices.PricesRepository
import com.mersad.gold.prices.Snapshot
import com.mersad.gold.util.DateText

/**
 * الرئيسية v2 — زي مواصفة `home-spec`:
 * هيدر 44dp · كارت هيرو بدايرة مسح · «آخر تحليل» · «قبل ما تشتري» · «أسعار استرشادية للمقارنة» · سطر المصدر.
 */
class HomeActivity : BaseActivity() {

    private var bodyRef: LinearLayout? = null
    private var scanRing: View? = null
    private var ringAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Session.reset()
        val body = scrollRoot()
        bodyRef = body
        render(PriceStore(this).load())
        refreshPrices()
        refreshUpdate()
    }

    override fun onResume() {
        super.onResume()
        startRing()
    }

    override fun onPause() {
        stopRing()
        super.onPause()
    }

    /** الدايرة بتلف ١٢ ثانية للدورة، وبتقف لما الشاشة مش ظاهرة أو الأنيميشن مقفول. */
    private fun startRing() {
        val ring = scanRing ?: return
        val scale = android.provider.Settings.Global.getFloat(
            contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        if (scale == 0f) {
            ring.rotation = 0f
            return
        }
        if (ringAnimator?.isRunning == true) return
        ringAnimator = ObjectAnimator.ofFloat(ring, View.ROTATION, 0f, 360f).apply {
            duration = 12000
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopRing() {
        ringAnimator?.cancel()
        ringAnimator = null
    }

    /** الرئيسية بتجيب الأسعار بنفسها أول ما التطبيق يفتح — من نفس مصدر شاشة الأسعار. */
    private fun refreshPrices() {
        Thread {
            val result = runCatching { PricesRepository(this).load() }.getOrNull()
            val snap = result?.snapshot ?: return@Thread
            runOnUiThread { bodyRef?.let { render(snap) } }
        }.start()
    }

    /** فحص التحديث: مرة كل ١٢ ساعة، في الخلفية، ومش بيعطّل الشاشة. */
    private fun refreshUpdate() {
        val checker = com.mersad.gold.update.UpdateChecker(this)
        if (!checker.shouldCheck()) {
            val newer = checker.newerThanInstalled()
            if (newer == null) checker.clearBadge()
            else if (checker.canNotify()) checker.postBadge(newer)
            return
        }
        Thread {
            val info = checker.checkAndStore() ?: return@Thread
            if (com.mersad.gold.update.UpdateChecker.compare(com.mersad.gold.BuildConfig.VERSION_NAME, info.tag) > 0) {
                checker.postBadge(info)
                runOnUiThread { bodyRef?.let { render(PriceStore(this).load()) } }
            } else {
                // النسخة المثبتة هي الأحدث — النقطة بتتشال بعد التحديث.
                checker.clearBadge()
            }
        }.start()
    }

    /**
     * كارت «تحديث متاح» فوق كارت الأسعار.
     * «لاحقًا» بيقفل الكارت للنسخة دي بس — الإشعار (النقطة) بيفضل لحد ما يحدّث فعلاً.
     */
    private fun updateCard(body: LinearLayout) {
        val checker = com.mersad.gold.update.UpdateChecker(this)
        val info = checker.newerThanInstalled() ?: return
        if (checker.isDismissed(info.tag)) return
        val c = addCard(body, "تحديث متاح")
        addParagraph(
            c,
            "برجاء تحديث البرنامج — نسخة " + info.tag.removePrefix("v") + " متاحة.",
            col(R.color.gold_dark)
        )
        addButton(c, "تحديث", primary = true) { openUrl(info.url) }
        addButton(c, "لاحقًا") {
            checker.dismiss(info.tag)
            (c.parent as? android.view.ViewGroup)?.removeView(c)
        }
        if (checker.canNotify()) {
            checker.postBadge(info)
        } else if (android.os.Build.VERSION.SDK_INT >= 33) {
            addParagraph(c, "فعّل التنبيه عشان تعرف أول ما ينزل تحديث — من غير إذن الإشعارات مفيش نقطة على الأيقونة.", col(R.color.text_secondary))
            addButton(c, "فعّل التنبيه") {
                androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    2001
                )
            }
        }
    }

    // ————— البناء —————

    private fun render(snap: Snapshot?) {
        val body = bodyRef ?: return
        body.removeAllViews()
        header(snap)
        updateCard(body)
        hero()
        lastAnalysis()
        beforeBuy()
        todayPrices(snap)
        sourceLine(snap)
    }

    /** هيدر 44dp: الشعار والاسم يمين، وتشيب آخر تحديث يسار. */
    private fun header(snap: Snapshot?) {
        val body = bodyRef ?: return
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(44)

        val right = LinearLayout(this)
        right.orientation = LinearLayout.HORIZONTAL
        right.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.mipmap.ic_launcher_round)
        logo.contentDescription = "لوجو مرصد الذهب"
        val lpLogo = LinearLayout.LayoutParams(dp(32), dp(32))
        lpLogo.marginEnd = dp(8)
        right.addView(logo, lpLogo)
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = "مرصد الذهب"
        name.textSize = 15.5f
        name.setTypeface(null, android.graphics.Typeface.BOLD)
        name.setTextColor(col(R.color.gold_dark))
        titles.addView(name)
        val tag = TextView(this)
        tag.text = "افهم فاتورتك قبل ما تدفع"
        tag.textSize = 10f
        tag.setTextColor(col(R.color.text_secondary))
        titles.addView(tag)
        right.addView(titles)
        row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val chip = TextView(this)
        chip.text = if (snap == null) "بيحدّث…" else "آخر تحديث " + DateText.time(snap.updatedAt)
        chip.textSize = 10f
        chip.setTextColor(if (snap?.isStale == true) col(R.color.state_warn) else col(R.color.text_secondary))
        chip.setBackgroundResource(R.drawable.bg_card)
        chip.setPadding(dp(8), dp(4), dp(8), dp(4))
        row.addView(chip)
        body.addView(row)
    }

    /** كارت الهيرو: دايرة المسح + العنوان + الزرّين + سطر الثقة. */
    private fun hero() {
        val body = bodyRef ?: return
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setBackgroundResource(R.drawable.bg_hero)
        card.setPadding(dp(18), dp(18), dp(18), dp(15))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        body.addView(card, lp)

        // الدايرة: إطار متقطع 94dp بيلف، وجواه دايرة 78dp والأيقونة 34dp.
        val ring = FrameLayout(this)
        ring.setBackgroundResource(R.drawable.bg_scan_ring_dashed)
        scanRing = ring
        val circle = FrameLayout(this)
        circle.setBackgroundResource(R.drawable.bg_scan_circle)
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.scan_line)
        icon.contentDescription = "امسح فاتورة"
        val lpIcon = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
        circle.addView(icon, lpIcon)
        val lpCircle = FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER)
        ring.addView(circle, lpCircle)
        ring.setOnClickListener { openCapture() }
        card.addView(ring, FrameLayout.LayoutParams(dp(94), dp(94)))

        val title = TextView(this)
        title.text = "حلّل فاتورتك"
        title.textSize = 26f
        title.setTypeface(null, android.graphics.Typeface.BOLD)
        title.setTextColor(col(R.color.gold_100))
        title.gravity = Gravity.CENTER
        val lpTitle = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpTitle.topMargin = dp(13)
        card.addView(title, lpTitle)

        val desc = TextView(this)
        desc.text = "صوّر الفاتورة أو اكتب أرقامها، والتطبيق يقولك قيمة الذهب والمصنعية والفرق قبل ما تدفع."
        desc.textSize = 12f
        desc.setTextColor(col(R.color.text_secondary))
        desc.gravity = Gravity.CENTER
        desc.setLineSpacing(0f, 1.7f)
        desc.setPadding(dp(10), dp(6), dp(10), 0)
        card.addView(desc)

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val lpButtons = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        lpButtons.topMargin = dp(13)
        card.addView(buttons, lpButtons)

        val shoot = Button(this)
        shoot.text = "صوّر الفاتورة"
        shoot.textSize = 14.5f
        shoot.isAllCaps = false
        shoot.setTextColor(col(R.color.on_gold))
        shoot.setBackgroundResource(R.drawable.bg_button_gold_ripple)
        shoot.setOnClickListener { openCapture() }
        buttons.addView(shoot, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f))

        val type = Button(this)
        type.text = "اكتب الأرقام"
        type.textSize = 13f
        type.isAllCaps = false
        type.setTextColor(col(R.color.gold_100))
        type.setBackgroundResource(R.drawable.bg_button_outline)
        type.setOnClickListener { openManualEntry() }
        val lpType = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        lpType.marginStart = dp(9)
        buttons.addView(type, lpType)

        val trust = TextView(this)
        trust.text = "🔒 الصورة والتحليل على جهازك — مفيش رفع لأي مكان"
        trust.textSize = 10.5f
        trust.setTextColor(col(R.color.text_muted))
        trust.gravity = Gravity.CENTER
        val lpTrust = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lpTrust.topMargin = dp(10)
        card.addView(trust, lpTrust)
    }

    /** «صوّر الفاتورة» بيفتح شاشة التصوير الجديدة (كاميرا داخل التطبيق + قراءة + مراجعة). */
    private fun openCapture() {
        startActivity(Intent(this, CaptureActivity::class.java))
    }

    /** المسار القديم: إدخال الأرقام بإيدك — لسه شغال زي ما هو. */
    private fun openManualEntry() {
        startActivity(Intent(this, InvoiceEntryActivity::class.java))
    }

    /** عنوان قسم + رابط اختياري على الشمال. */
    private fun sectionHeader(title: String, link: String? = null, onClick: (() -> Unit)? = null) {
        val body = bodyRef ?: return
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(15), 0, dp(7))
        val t = TextView(this)
        t.text = title
        t.textSize = 13f
        t.setTypeface(null, android.graphics.Typeface.BOLD)
        t.setTextColor(col(R.color.text_primary))
        row.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (link != null && onClick != null) {
            val l = TextView(this)
            l.text = link
            l.textSize = 10.5f
            l.setTextColor(col(R.color.gold_text))
            l.setOnClickListener { onClick() }
            row.addView(l)
        }
        body.addView(row)
    }

    /** «آخر تحليل»: آخر سجل محفوظ، أو حالة فاضية بتودّي على التصوير. */
    private fun lastAnalysis() {
        sectionHeader("آخر تحليل", "السجل ←") {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        val record = runCatching {
            InvoiceAnalysisRepository(AppDatabase.get(this)).list(1).firstOrNull()
        }.getOrNull()
        val card = addCard(bodyRef!!)
        if (record == null) {
            addParagraph(card, "لسه مفيش تحليل محفوظ.", col(R.color.text_secondary))
            addButton(card, "صوّر أول فاتورة") { openCapture() }
            return
        }
        val mode = if (record.mode == "BUY") "شراء" else "بيع"
        addRow(card, "العملية", mode)
        addRow(card, "الحالة", record.status)
        if (!record.total.isNullOrBlank()) addRow(card, "الإجمالي", show(java.math.BigDecimal(record.total)) + " ج.م")
        val whenText = DateText.any(record.createdAt)
        addParagraph(card, "تحليل محفوظ من " + whenText, col(R.color.text_tertiary))
    }

    /** «قبل ما تشتري»: صف واحد بيودّي على تقييم عرض التاجر من غير فاتورة. */
    private fun beforeBuy() {
        sectionHeader("قبل ما تشتري")
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(56)
        row.setBackgroundResource(R.drawable.bg_card)
        row.setPadding(dp(14), dp(11), dp(14), dp(11))
        row.setOnClickListener { startActivity(Intent(this, BeforeBuyingActivity::class.java)) }
        val t = TextView(this)
        t.text = "من غير فاتورة — قيّم عرض التاجر"
        t.textSize = 13f
        t.setTextColor(col(R.color.text_primary))
        row.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val chev = ImageView(this)
        chev.setImageResource(R.drawable.chevron_left)
        row.addView(chev, LinearLayout.LayoutParams(dp(16), dp(16)))
        bodyRef!!.addView(row)
    }

    /** «أسعار استرشادية للمقارنة»: ٣ تشيبس (٢٤ · ٢١ · ١٨) + سطر المصدر. */
    private fun todayPrices(snap: Snapshot?) {
        sectionHeader("أسعار استرشادية للمقارنة")
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        bodyRef!!.addView(row)
        listOf("24" to "عيار ٢٤", "21" to "عيار ٢١", "18" to "عيار ١٨").forEachIndexed { i, (k, label) ->
            val chip = LinearLayout(this)
            chip.orientation = LinearLayout.VERTICAL
            chip.gravity = Gravity.CENTER
            chip.setBackgroundResource(R.drawable.bg_chip_price)
            val value = TextView(this)
            value.text = snap?.gold(k)?.let { show(it) } ?: "—"
            value.textSize = 15f
            value.setTypeface(null, android.graphics.Typeface.BOLD)
            value.setTextColor(col(R.color.text_primary))
            value.gravity = Gravity.CENTER
            chip.addView(value)
            val name = TextView(this)
            name.text = label
            name.textSize = 10f
            name.setTextColor(col(R.color.text_secondary))
            name.gravity = Gravity.CENTER
            chip.addView(name)
            val lp = LinearLayout.LayoutParams(0, dp(62), 1f)
            if (i > 0) lp.marginStart = dp(8)
            row.addView(chip, lp)
        }
        if (snap == null) {
            addParagraph(bodyRef!!, "مفيش سعر متاح دلوقتي.", col(R.color.warn_text))
            addButton(bodyRef!!, "حاول تاني") { refreshPrices() }
        }
    }

    private fun sourceLine(snap: Snapshot?) {
        val body = bodyRef ?: return
        val src = TextView(this)
        src.text = "المصدر: " + (snap?.sourceLabel ?: "ملف الأسعار الموحّد")
        src.textSize = 10.5f
        src.setTextColor(col(R.color.text_muted))
        src.setPadding(0, dp(8), 0, 0)
        body.addView(src)
        // الإسناد مع الأرقام نفسها — قرار المالك: «مؤكد/غير مؤكد» مايتخباش.
        if (snap != null) {
            val attr = TextView(this)
            attr.text = snap.attributionLine
            attr.textSize = 10.5f
            attr.setTextColor(if (snap.confirmed) col(R.color.success) else col(R.color.state_warn))
            body.addView(attr)
            if (!snap.confirmed) {
                val why = TextView(this)
                why.text = "غير مؤكد من مصدرين — " + (snap.unconfirmedReason ?: "الملف مبيقولش السبب")
                why.textSize = 10.5f
                why.setTextColor(col(R.color.state_warn))
                body.addView(why)
            }
        }
        if (snap != null && snap.isStale) {
            val st = TextView(this)
            st.text = "آخر تحديث أقدم من ١٢ ساعة — الأرقام مش سعر اللحظة."
            st.textSize = 10.5f
            st.setTextColor(col(R.color.state_warn))
            body.addView(st)
        }
    }
}
