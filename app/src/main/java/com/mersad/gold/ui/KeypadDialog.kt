package com.mersad.gold.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mersad.gold.R

/**
 * لوحة الأرقام المشتركة لشاشة المراجعة: ١-٩ · ٠ · عشري · رجوع · مسح · تم.
 *
 * نفس شكل لوحة المحلل (`InvoiceEntryActivity.openKeypad`) بالتوكنز نفسها،
 * بس مستقلّة عنه — عشان مسار التصوير الجديد ما يلمسش المحلل.
 * الأرقام باللاتيني (قاعدة المالك)، والنص اللي بيتعرض في الشاشة بيتحرّر كامل قبل «تم».
 */
object KeypadDialog {

    fun show(
        activity: Activity,
        title: String,
        initial: String?,
        allowEmpty: Boolean = true,
        onValue: (String) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        fun col(id: Int) = ContextCompat.getColor(activity, id)

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        panel.addView(TextView(activity).apply {
            text = title
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(col(R.color.text_primary))
        })

        val value = TextView(activity).apply {
            text = initial?.takeIf { it.isNotBlank() } ?: ""
            textSize = 30f
            gravity = Gravity.END
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(col(R.color.gold_text))
            setTypeface(null, Typeface.BOLD)
            minHeight = dp(52)
        }
        panel.addView(value)

        val dialog = AlertDialog.Builder(activity).setView(panel).create()

        fun type(ch: String) {
            val cur = value.text.toString()
            value.text = when {
                ch == "C" -> ""
                ch == "<" -> if (cur.length <= 1) "" else cur.dropLast(1)
                ch == "." -> when {
                    cur.contains(".") -> cur
                    cur.isEmpty() -> "0."
                    else -> "$cur."
                }
                cur == "0" -> ch
                else -> cur + ch
            }
        }

        fun key(text: String, onClick: () -> Unit): Button = Button(activity).apply {
            this.text = text
            textSize = 22f
            isAllCaps = false
            setBackgroundResource(R.drawable.bg_keypad_key)
            setTextColor(col(R.color.text_primary))
            setOnClickListener { onClick() }
        }

        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "<")
        ).forEach { line ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            line.forEach { k ->
                row.addView(key(k) { type(k) }, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            panel.addView(row)
        }

        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(key("مسح") { type("C") }, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        })
        actions.addView(key("تم") {
            val out = value.text.toString().trim()
            if (out.isEmpty() && !allowEmpty) return@key
            onValue(out)
            dialog.dismiss()
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        })
        panel.addView(actions)

        dialog.show()
    }

    /** حقل نصي (اسم محل، رقم فاتورة، تاريخ): حوار إدخال عادي بدل لوحة الأرقام. */
    fun showText(
        activity: Activity,
        title: String,
        initial: String?,
        onValue: (String) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        val input = EditText(activity).apply {
            setText(initial.orEmpty())
            setHint(title)
            setSingleLine(true)
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
        }
        val holder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * density).toInt(), (14 * density).toInt(), (14 * density).toInt(), 0)
            addView(input, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(holder)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("تم") { _, _ -> onValue(input.text.toString().trim()) }
            .show()
    }
}
