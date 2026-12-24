package com.mersad.gold.ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import com.mersad.gold.R
import com.mersad.gold.util.ThemeMode
import com.mersad.gold.util.ThemePref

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
        addParagraph(card, "الداكن بيغيّر كل الشاشات، ومصمّم للقراءة بالليل مش مجرد عكس الألوان.")
        val group = RadioGroup(this)
        group.orientation = RadioGroup.VERTICAL
        val current = ThemePref.get(this)
        ThemeMode.values().forEach { mode ->
            val rb = RadioButton(this)
            rb.text = mode.label
            rb.id = android.view.View.generateViewId()
            rb.isChecked = mode == current
            rb.setTextColor(col(R.color.text_primary))
            rb.setOnClickListener {
                ThemePref.set(this, mode)
                toastMsg("اتغيّر الوضع: " + mode.label)
                render()
            }
            group.addView(rb)
        }
        card.addView(group)

        addParagraph(body, "الحالي: " + current.label, col(R.color.text_secondary))
        addButton(body, getString(R.string.btn_back)) { finish() }
    }
}
