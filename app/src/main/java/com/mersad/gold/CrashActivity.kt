package com.mersad.gold

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** شاشة الأعطال: بتعرض نص الخطأ بدل ما التطبيق يقفل من غير سبب ظاهر. */
class CrashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = (16 * resources.displayMetrics.density).toInt()
        root.setPadding(pad, pad, pad, pad)

        val title = TextView(this)
        title.text = "حصل خطأ غير متوقع"
        title.textSize = 20f
        root.addView(title)

        val note = TextView(this)
        note.text = "التطبيق وقع في مكان مش متوقع. البيانات المحفوظة على جهازك زي ما هي. ابعت الرسالة دي للمطوّر عشان يصلّح السبب."
        note.textSize = 14f
        root.addView(note)

        val trace = TextView(this)
        trace.text = intent.getStringExtra("trace") ?: "مفيش تفاصيل."
        trace.textSize = 12f
        trace.setTextIsSelectable(true)
        root.addView(trace)

        val close = Button(this)
        close.text = "إغلاق التطبيق"
        close.setOnClickListener { finishAffinity() }
        root.addView(close)

        scroll.addView(root)
        setContentView(scroll)

        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v: View, insets: WindowInsetsCompat ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(scroll)
    }
}
