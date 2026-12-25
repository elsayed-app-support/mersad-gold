package com.mersad.gold.ui

import com.mersad.gold.R

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.prices.Endpoints
import com.mersad.gold.prices.GoldJsonParser
import com.mersad.gold.prices.Http
import com.mersad.gold.prices.PriceStore

/**
 * فحص الأزرار: كل زرار/مسار في التطبيق، وبيقول شغال ولا محتاج خطوة — من جوه التطبيق.
 * كل فحص بيحاول ينفّذ المسار فعلاً (شبكة/قاعدة بيانات/ملفات)، مش بيقول «تمام» من غير محاولة.
 */
class ButtonsCheckActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private lateinit var results: LinearLayout

    private data class Check(val name: String, val run: () -> String) // يرجع تفصيل، ويرمي استثناء لو محتاج خطوة

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        addTitle(body, "فحص الأزرار")
        addParagraph(body, "الفحص بيتنفّذ دلوقتي على الجهاز. اللي مكتوب جنبه «محتاج خطوة» بيقول السبب بالحرف.")
        results = LinearLayout(this)
        results.orientation = LinearLayout.VERTICAL
        body.addView(results)
        addButton(body, "افحص دلوقتي") { run() }
        run()
    }

    private fun checks(): List<Check> = listOf(
        Check("ملف الأسعار الموحّد gold.json") {
            val body = Http.get(Endpoints.GOLD_JSON)
            val snap = GoldJsonParser.parse(body)
            val karats = listOf("24", "22", "21", "18", "14", "pound")
                .filter { snap.gold.containsKey(it) }.size
            "متاح · " + karats + " مؤشر · مصدره " + snap.sourceLabel +
                " · آخر تحديث " + (snap.updatedAt ?: "غير مذكور") +
                (if (snap.confirmed) " · مؤكد" else " · غير مؤكد")
        },
        Check("قاعدة البيانات المحلية") {
            val db = AppDatabase.get(this)
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM sqlite_master", null).use { c ->
                c.moveToFirst()
                c.getInt(0).toString() + " جدول"
            }
        },
        Check("نموذج قراءة العربية (OCR)") {
            val ok = assets.list("tessdata")?.contains("ara.traineddata") == true
            if (!ok) throw IllegalStateException("ملف tessdata/ara.traineddata مش موجود في التطبيق")
            "ara.traineddata موجود"
        },
        Check("محفظتي (قراءة/كتابة)") {
            val store = PriceStore(this)
            store.wallet()
            "مقروءة · " + store.wallet().size + " أصل"
        },
        Check("سجل الأسعار اليومي") {
            val store = PriceStore(this)
            store.history().size.toString() + " يوم مسجّل"
        },
        Check("آخر قراءة أسعار محفوظة") {
            val snap = PriceStore(this).load()
                ?: throw IllegalStateException("مفيش قراءة محفوظة — افتح شاشة أسعار الذهب مرة")
            "محفوظة · مصدرها " + snap.sourceLabel
        },
        Check("شاشة سياسة الخصوصية") { resolve(PrivacyActivity::class.java) },
        Check("شاشة عن التطبيق") { resolve(AboutActivity::class.java) },
        Check("شاشة الأسعار") { resolve(PricesActivity::class.java) },
        Check("شاشة حاسبة الزكاة") { resolve(ZakatActivity::class.java) },
        Check("محلل الفواتير") { resolve(InvoiceEntryActivity::class.java) },
        Check("شاشة جواز الصفقة") { resolve(DealPassportActivity::class.java) },
        Check("سجل التحليلات والجوازات") { resolve(HistoryActivity::class.java) },
        Check("محفظتي (الشاشة)") { resolve(WalletActivity::class.java) },
        Check("التحليلات") { resolve(AnalyticsActivity::class.java) },
        Check("النسخة الاحتياطية") { resolve(BackupActivity::class.java) }
    )

    /**
     * التحقق من تسجيل الشاشة بـgetActivityInfo مش queryIntentActivities:
     * من أندرويد 11 (targetSdk 30+) فلترة الرؤية بتخلي التطبيق مايشوفش
     * شاشاته هو نفسه في نتايج الاستعلام، فكان بيقول «مش مسجّلة» وهي موجودة.
     */
    private fun resolve(cls: Class<*>): String {
        // ComponentName بالكلاس نفسه — قبل كده كان بياخد اسم `java.lang.Class` نفسه،
        // فكل شاشة كانت بتطلع «مش مسجّلة» وهي موجودة.
        val cn = android.content.ComponentName(this, cls)
        val info = try {
            packageManager.getActivityInfo(cn, 0)
        } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
            throw IllegalStateException("الشاشة مش مسجّلة في التطبيق: " + cls.simpleName)
        }
        return if (info.exported) "مسجّلة وتفتح (ظاهرة لباقي التطبيقات)" else "مسجّلة وتفتح"
    }

    private fun run() {
        results.removeAllViews()
        val checks = checks()
        val rows = checks.map { c ->
            val card = addCard(results)
            val title = android.widget.TextView(this)
            title.text = c.name
            title.textSize = 14f
            title.setTypeface(null, android.graphics.Typeface.BOLD)
            card.addView(title)
            val status = android.widget.TextView(this)
            status.text = "… بنفحص"
            status.textSize = 13f
            card.addView(status)
            Triple(c, status, card)
        }
        Thread {
            rows.forEach { (check, statusView, card) ->
                val outcome = runCatching { check.run() }
                runOnUiThread {
                    outcome.onSuccess { detail ->
                        statusView.text = "شغال — " + detail
                        statusView.setTextColor(col(R.color.success))
                    }.onFailure { e ->
                        statusView.text = "محتاج خطوة — " + (e.message ?: "خطأ غير معروف")
                        statusView.setTextColor(col(R.color.danger))
                    }
                }
            }
        }.start()
    }
}
