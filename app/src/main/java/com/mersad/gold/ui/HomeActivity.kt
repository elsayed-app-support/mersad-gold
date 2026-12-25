package com.mersad.gold.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.AuditLogRepository
import com.mersad.gold.data.UserDataWipe
import com.mersad.gold.prices.PriceStore
import com.mersad.gold.prices.PricesRepository
import com.mersad.gold.prices.Snapshot
import com.mersad.gold.util.ImageStore
import java.io.File

/** الرئيسية: شبكة مربعات لكل الأقسام. */
class HomeActivity : BaseActivity() {

    private var bodyRef: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Session.reset()
        val body = scrollRoot()
        bodyRef = body
        render(PriceStore(this).load())
        refreshPrices()
        refreshUpdate()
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
            checker.newerThanInstalled()?.let { if (checker.canNotify()) checker.postBadge(it) }
            return
        }
        Thread {
            val info = checker.checkAndStore() ?: return@Thread
            if (com.mersad.gold.update.UpdateChecker.compare(com.mersad.gold.BuildConfig.VERSION_NAME, info.tag) > 0) {
                checker.postBadge(info)
                runOnUiThread { bodyRef?.let { render(PriceStore(this).load()) } }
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
        // النقطة على الأيقونة بتيجي من إشعار. لو مش مسموح على أندرويد ١٣+،
        // بنشرح ونطلب الإذن هنا — وقت الحاجة بس، مش أول ما التطبيق يفتح.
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

    private fun render(snap: Snapshot?) {
        val body = bodyRef ?: return
        body.removeAllViews()
        // هوية التطبيق أول حاجة: اللوجو واسم التطبيق قبل أي كلام عن المصدر.
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val logo = android.widget.ImageView(this)
        logo.setImageResource(R.mipmap.ic_launcher_round)
        logo.contentDescription = "لوجو مرصد الذهب"
        val lp = LinearLayout.LayoutParams(dp(64), dp(64))
        lp.marginEnd = dp(12)
        header.addView(logo, lp)
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        val appName = TextView(this)
        appName.text = "مرصد الذهب"
        appName.textSize = 24f
        appName.setTypeface(null, android.graphics.Typeface.BOLD)
        appName.setTextColor(col(R.color.gold_dark))
        titles.addView(appName)
        val tag = TextView(this)
        tag.text = "السعر واضح، والصفقة مكشوفة"
        tag.textSize = 13f
        tag.setTextColor(col(R.color.text_secondary))
        titles.addView(tag)
        header.addView(titles)
        body.addView(header)
        addParagraph(body, "تطبيق مرصد الذهب — الأسعار من ملف الأسعار الموحّد بتاع مرصد.", col(R.color.text_secondary))

        updateCard(body)

        val quick = addCard(body)
        if (snap != null) {
            // ملخص بس: أهم رقم كبير، وبعده الفضة والجنيه. مفيش جداول هنا.
            val big = TextView(this)
            big.text = "عيار ٢١"
            big.textSize = 14f
            big.setTextColor(col(R.color.text_secondary))
            quick.addView(big)
            val bigValue = TextView(this)
            bigValue.text = (snap.gold("21")?.let { show(it) } ?: "—") + " ج.م / جم"
            bigValue.textSize = 30f
            bigValue.setTypeface(null, android.graphics.Typeface.BOLD)
            bigValue.setTextColor(col(R.color.text_primary))
            quick.addView(bigValue)

            addDivider(quick)
            addRow(quick, "عيار ٢٤", (snap.gold("24")?.let { show(it) } ?: "—") + " ج.م/جم")
            addRow(quick, "فضة ٩٩٩",
                (snap.silver("999")?.let { show(it) + " ج.م/جم" } ?: "غير متاح"))
            addRow(quick, "جنيه ذهب", (snap.gold("pound")?.let { show(it) } ?: "—") + " ج.م")

            val upd = TextView(this)
            upd.text = "آخر تحديث " + com.mersad.gold.util.DateText.any(snap.updatedAt)
            upd.textSize = 12f
            upd.setTextColor(col(R.color.text_secondary))
            upd.setPadding(0, dp(8), 0, 0)
            quick.addView(upd)

            if (snap.isStale) {
                val st = TextView(this)
                st.text = "الأرقام مش سعر اللحظة — آخر تحديث أقدم من ١٢ ساعة."
                st.textSize = 12f
                st.setTextColor(col(R.color.danger))
                quick.addView(st)
            }
            // الإسناد: اسم الجهة اللي أكّدت الأرقام — بيظهر مع الأرقام نفسها مش مدفون.
            val attr = TextView(this)
            attr.text = snap.attributionLine
            attr.textSize = 12f
            attr.setTextColor(if (snap.confirmed) col(R.color.success) else col(R.color.warn_text))
            attr.setPadding(0, dp(6), 0, 0)
            quick.addView(attr)
            if (!snap.confirmed) {
                val fb = TextView(this)
                fb.text = "غير مؤكد من مصدرين — التفاصيل في تبويب الذهب."
                fb.textSize = 12f
                fb.setTextColor(col(R.color.warn_text))
                quick.addView(fb)
            }
        } else {
            addParagraph(quick, "بنحمّل الأسعار… لو الملف مش رادّ هنقول إنها مش متاحة، ومش هنعرض رقم بديل.")
        }

        // اختصارات: بس اللي مش له زرار في الشريط السفلي — مفيش زرار تحت زرار بيعمل نفس الحاجة.
        // (الذهب والفضة والمزيد موجودين تحت في الشريط، فمش بيتكرروا هنا.)
        addSection(body, "الأقسام")
        val shortcuts = listOf(
            "السبائك" to BarsActivity::class.java,
            "العملات" to CoinsActivity::class.java
        )
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        body.addView(row)
        shortcuts.forEach { (label, target) ->
            val b = Button(this)
            b.text = label
            b.textSize = 15f
            b.isAllCaps = false
            b.gravity = Gravity.CENTER
            b.setOnClickListener { startActivity(Intent(this, target)) }
            val lp = LinearLayout.LayoutParams(0, dp(54), 1f)
            lp.marginEnd = dp(6)
            lp.topMargin = dp(6)
            row.addView(b, lp)
        }
        // محلل الفواتير أهم أداة في التطبيق، فبياخد سطر كامل لوحده.
        addButton(body, "محلل الفواتير", primary = true, gradient = true) { startActivity(Intent(this, InvoiceEntryActivity::class.java)) }

        addSection(body, "أدوات تانية")
        addParagraph(body, "مابيتبعتش أي بيانات شخصية. صور الفواتير وبياناتك بتفضل على جهازك.")
        val src = TextView(this)
        val cached = PriceStore(this).load()
        src.text = "المصدر: " + (cached?.sourceLabel ?: "ملف الأسعار الموحّد")
        src.textSize = 11f
        src.setTextColor(col(R.color.text_hint))
        src.setPadding(0, dp(12), 0, 0)
        body.addView(src)
    }

}
