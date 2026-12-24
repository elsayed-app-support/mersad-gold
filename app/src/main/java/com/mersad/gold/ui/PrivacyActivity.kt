package com.mersad.gold.ui

import android.os.Bundle
import com.mersad.gold.domain.PrivacyText

/** سياسة الخصوصية جوه التطبيق. نفس النص اللي في النسخة المنشورة على لينك عام. */
class PrivacyActivity : BaseActivity() {

    companion object {
        /** النسخة المنشورة — لينك عام يفتح من غير تسجيل دخول، ده اللي بيتحط في المتجر. */
        const val PUBLIC_URL = "https://drive.google.com/file/d/10h64TCgVCs45iF0Awua3lkxDNw7xK8MT/view"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = scrollRoot()
        addTitle(body, "سياسة الخصوصية")
        addParagraph(body, PrivacyText.LAST_UPDATED)

        PrivacyText.sections().forEach { section ->
            val card = addCard(body, section.title)
            section.paragraphs.forEach { text ->
                val tv = addParagraph(card, text)
                // البريد لازم يتنسخ بالضغط الطويل — نص عادي قابل للتحديد، مش لينك مخفي.
                tv.setTextIsSelectable(true)
            }
        }

        addButton(body, "افتح النسخة المنشورة من السياسة") { openUrl(PUBLIC_URL) }
    }
}
