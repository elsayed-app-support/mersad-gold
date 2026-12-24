package com.mersad.gold.ui

import android.os.Bundle
import android.widget.LinearLayout
import com.mersad.gold.R

/** الإعدادات: وضع العرض (فاتح · داكن · حسب النظام). */
class SettingsActivity : BaseActivity() {

    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = scrollRoot()
        render()
    }

    private fun render() {
        body.removeAllViews()
        addTitle(body, "الإعدادات")

        val card = addCard(body, "وضع العرض")
        addParagraph(card, "التطبيق بوضع غامق داكن دايمًا. مفيش اختيار وضع فاتح — الشكل مصمّم غامق، والوضع الفاتح اتشال من الإعدادات.")
        addParagraph(card, "الأسعار والأرقام بتتقرا بنفس الطريقة في كل الأحوال.", col(R.color.text_secondary))

        addButton(body, getString(R.string.btn_back)) { finish() }
    }
}
