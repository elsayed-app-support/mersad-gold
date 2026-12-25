package com.mersad.gold.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.BuildConfig
import com.mersad.gold.R
import com.mersad.gold.domain.AboutUsText
import com.mersad.gold.util.DateText

/**
 * «من نحن»: وصف التطبيق بنفس نص الليستنج، وفي الآخر الإصدار ولينك السياسة والإيميل.
 */
class AboutUsActivity : BaseActivity() {

    override fun activeTab(): String = "more"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "من نحن")

        // هوية التطبيق بنفس لغة الرئيسية: الشعار والاسم والوصف المختصر.
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.mipmap.ic_launcher_round)
        logo.contentDescription = "لوجو مرصد الذهب"
        val lpLogo = LinearLayout.LayoutParams(dp(56), dp(56))
        lpLogo.marginEnd = dp(12)
        head.addView(logo, lpLogo)
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = "مرصد الذهب"
        name.textSize = 20f
        name.setTypeface(null, android.graphics.Typeface.BOLD)
        name.setTextColor(col(R.color.gold_dark))
        titles.addView(name)
        val tag = TextView(this)
        tag.text = "السعر واضح، والصفقة مكشوفة"
        tag.textSize = 12f
        tag.setTextColor(col(R.color.text_secondary))
        titles.addView(tag)
        head.addView(titles)
        body.addView(head)

        addParagraph(body, AboutUsText.LEAD, col(R.color.text_primary))

        AboutUsText.SECTIONS.forEach { (title, lines) ->
            val card = addCard(body, title)
            lines.forEach { addParagraph(card, it, col(R.color.text_secondary)) }
        }

        // التذييل: الإصدار، السياسة، والإيميل.
        val foot = addCard(body, "التطبيق")
        addRow(foot, "الإصدار", DateText.ltr(BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"))
        addRow(foot, "اسم الحزمة", DateText.ltr(BuildConfig.APPLICATION_ID))
        addParagraph(foot, "البريد: " + AboutUsText.SUPPORT_EMAIL, col(R.color.text_secondary))
        addButton(foot, "سياسة الخصوصية") {
            startActivity(Intent(this, PrivacyActivity::class.java))
        }
        addButton(foot, "الصفحة المنشورة للسياسة") { openUrl(AboutUsText.POLICY_URL) }
        addButton(foot, "راسلنا") {
            startActivity(
                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + AboutUsText.SUPPORT_EMAIL))
            )
        }
    }
}
