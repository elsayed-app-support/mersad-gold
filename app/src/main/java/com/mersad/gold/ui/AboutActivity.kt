package com.mersad.gold.ui

import com.mersad.gold.R

import android.os.Bundle
import com.mersad.gold.BuildConfig
import com.mersad.gold.prices.Endpoints
import com.mersad.gold.prices.Http
import com.mersad.gold.prices.PriceStore
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** عن التطبيق: الإصدار، آخر فحص تحديث، لينك السورس، ولينك التحديث. */
class AboutActivity : BaseActivity() {

    companion object {
        // مصدر واحد للروابط: Endpoints في prices/Prices.kt.
        const val SOURCE_URL = com.mersad.gold.prices.Endpoints.REPO_WEB
        const val RELEASES_URL = com.mersad.gold.prices.Endpoints.RELEASES
        const val API_LATEST = com.mersad.gold.prices.Endpoints.GITHUB_API_LATEST
    }

    private lateinit var body: android.widget.LinearLayout
    private lateinit var store: PriceStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PriceStore(this)
        body = scrollRoot()
        render()
    }

    private fun render() {
        body.removeAllViews()
        addTitle(body, "عن التطبيق")
        val c = addCard(body)
        addRow(c, "الاسم", "مرصد الذهب")
        addRow(c, "الإصدار", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")")
        addRow(c, "اسم الحزمة", "com.mersad.gold")
        val last = store.getString("last_update_check")
        addRow(c, "آخر فحص تحديث", last ?: "لسه مفيش فحص")

        // المصدر بيُقرا من البيانات اللي التطبيق عارضها، مش نص ثابت:
        // price_source لو موجود في الرد، وإلا نوع المسار (أساسي/احتياطي).
        val snap = store.load()
        if (snap == null) {
            addRow(c, "المصدر", "لسه مفيش قراءة أسعار على الجهاز")
        } else {
            addRow(c, "المصدر", snap.sourceLabel)
            addRow(c, "آخر تحديث للسعر", snap.updatedAt ?: "غير مذكور")
            if (!snap.confirmed && snap.unconfirmedReason != null) {
                val note = android.widget.TextView(this)
                note.text = snap.unconfirmedReason
                note.textSize = 12f
                note.setTextColor(col(R.color.warn_text))
                c.addView(note)
            }
        }

        addButton(c, "افحص آخر إصدار") { check() }
        addButton(c, "لينك السورس على جيت هب") { openUrl(SOURCE_URL) }
        addButton(c, "لينك التحديث") { openUrl(RELEASES_URL) }
        addButton(c, "سياسة الخصوصية") { startActivity(android.content.Intent(this, PrivacyActivity::class.java)) }

        addParagraph(body, "الأسعار بتتقرأ من ملف الأسعار الموحّد بتاع مرصد، ومفيش أي قراءة مباشرة من مصادر تانية. لو الملف مش متاح، التطبيق بيعرض آخر نسخة محفوظة وموسومة إنها قديمة، ومبيحسبش رقم بديل.")
        addParagraph(body, "التطبيق مش بيبعت أي بيانات شخصية. صور الفواتير ومحفظتك بيفضلوا على جهازك.")
    }

    private fun check() {
        val c = addCard(body, "نتيجة الفحص")
        addParagraph(c, "بنفحص…")
        Thread {
            val result = runCatching {
                val bodyText = Http.get(API_LATEST, 15000)
                val o = JSONObject(bodyText)
                o.optString("tag_name").ifBlank { "مفيش إصدارات منشورة" }
            }.getOrElse { e ->
                if ((e.message ?: "").contains("404")) "مفيش إصدارات منشورة على المستودع"
                else "تعذّر الفحص: " + (e.message ?: "خطأ غير معروف")
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            store.putString("last_update_check", stamp)
            runOnUiThread {
                c.removeAllViews()
                addParagraph(c, "آخر إصدار على المستودع: " + result)
                addParagraph(c, "وقت الفحص: " + stamp)
                addParagraph(c, "الإصدار المثبّت عندك: " + BuildConfig.VERSION_NAME)
            }
        }.start()
    }
}
