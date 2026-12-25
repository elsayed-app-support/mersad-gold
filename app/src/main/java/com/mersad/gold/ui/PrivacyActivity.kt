package com.mersad.gold.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.mersad.gold.domain.PrivacyText

class PrivacyActivity : BaseActivity() {

    companion object {
        /**
         * Official public privacy policy.
         * This URL is used in the app and should also be used in Google Play.
         */
        const val PUBLIC_URL =
            "https://elsayedabosama1-cmyk.github.io/policies/mersad-gold.html"

        private const val BUTTON_TEXT =
            "افتح النسخة المنشورة من السياسة"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val body = scrollRoot()

        addTitle(body, "سياسة الخصوصية")
        addParagraph(body, PrivacyText.LAST_UPDATED)

        PrivacyText.sections().forEach { section ->
            val card = addCard(body, section.title)

            section.paragraphs.forEach { paragraph ->
                // النص قابل للتحديد والنسخ — البريد جوّه الفقرات، والمستخدم محتاج ينسخه.
                addParagraph(card, paragraph).setTextIsSelectable(true)
            }
        }

        addButton(body, BUTTON_TEXT) {
            openPublishedPolicy()
        }
    }

    /**
     * Opening the browser does not require the device to be online.
     * If no application can handle ACTION_VIEW, the screen remains usable.
     */
    private fun openPublishedPolicy() {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(PUBLIC_URL)
        )

        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "مفيش متصفح متاح لفتح رابط السياسة",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: SecurityException) {
            Toast.makeText(
                this,
                "تعذر فتح رابط السياسة",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}


