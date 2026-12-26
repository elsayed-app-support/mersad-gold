package com.mersad.gold.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.mersad.gold.R
import com.mersad.gold.domain.PrivacyText

/**
 * سياسة الخصوصية — المصدر الوحيد هو الصفحة المنشورة، والتطبيق بيعرضها زي ما هي.
 * لو الصفحة مش قابلة للتحميل، بيظهر ملخص احتياطي قصير **تحت** الصفحة بيقول إنه احتياطي
 * وبيوجّه للنسخة المنشورة. مفيش نسخة كاملة مكرّرة جوه التطبيق.
 */
class PrivacyActivity : BaseActivity() {

    companion object {
        const val PUBLIC_URL = PrivacyText.PUBLIC_URL
        private const val BUTTON_TEXT = "افتح النسخة المنشورة في المتصفح"
    }

    private var web: WebView? = null
    private var fallback: LinearLayout? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()

        addTitle(body, "سياسة الخصوصية")
        addParagraph(body, "الصفحة المنشورة هي المرجع: " + PUBLIC_URL, col(R.color.text_secondary))

        // الصفحة المنشورة — بتُعرض زي ما هي.
        val w = WebView(this)
        w.settings.javaScriptEnabled = false
        w.webViewClient = object : WebViewClient() {
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                showFallback("مفيش اتصال بالصفحة المنشورة دلوقتي.")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url.isNullOrBlank()) showFallback("الصفحة مفتحتش.")
                fitToContent(view)
            }
        }
        // ارتفاع الويب فيو على قد المحتوى، مش 520dp ثابتة: الشاشة نفسها ScrollView،
        // فتمرير جوّه تمرير كان بيصعّب الوصول للملخص ولزرار النسخة المنشورة على شاشة صغيرة.
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        body.addView(w, lp)
        web = w
        runCatching { w.loadUrl(PUBLIC_URL) }
            .onFailure { showFallback("مش قادر أفتح الصفحة المنشورة.") }

        addButton(body, BUTTON_TEXT) { openPublishedPolicy() }

        // الملخص الاحتياطي — ظاهر دايمًا تحت الصفحة، وقصير، ومكتوب إنه احتياطي.
        fallback = buildFallback(body)
    }

    private fun buildFallback(body: LinearLayout): LinearLayout {
        val card = addCard(body, "نسخة مختصرة احتياطية")
        addParagraph(
            card,
            "دي مش السياسة الكاملة — دي ملخص بيظهر لو الصفحة المنشورة مش ظاهرة. المرجع دايمًا: " + PUBLIC_URL,
            col(R.color.warn_text)
        )
        PrivacyText.sections().forEach { section ->
            val head = TextView(this)
            head.text = section.title
            head.textSize = 12f
            head.setTextColor(col(R.color.gold_dark))
            head.setPadding(0, dp(8), 0, dp(2))
            card.addView(head)
            section.paragraphs.forEach { p ->
                addParagraph(card, p).setTextIsSelectable(true)
            }
        }
        return card
    }

    /** جوّه ScrollView: بنلغي تمرير الويب فيو ونخلي ارتفاعه على قد المحتوى. */
    private fun fitToContent(view: WebView?) {
        val wv = view ?: return
        wv.isVerticalScrollBarEnabled = false
        wv.isNestedScrollingEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.post {
            val h = (wv.contentHeight * resources.displayMetrics.density).toInt()
            if (h > 0 && wv.layoutParams?.height != h) {
                wv.layoutParams = wv.layoutParams.also { it.height = h }
                wv.requestLayout()
            }
        }
    }

    private fun showFallback(reason: String) {
        runOnUiThread {
            val card = fallback ?: return@runOnUiThread
            if (card.childCount == 0) return@runOnUiThread
            val note = TextView(this)
            note.text = reason
            note.textSize = 11f
            note.setTextColor(col(R.color.warn_text))
            note.gravity = Gravity.START
            card.addView(note, 0)
        }
    }

    private fun openPublishedPolicy() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PUBLIC_URL)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "مفيش متصفح متاح لفتح رابط السياسة", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "التطبيق مش مسموح له يفتح المتصفح", Toast.LENGTH_SHORT).show()
        }
    }
}
