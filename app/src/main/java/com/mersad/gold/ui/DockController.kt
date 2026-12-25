package com.mersad.gold.ui

import android.content.Intent
import androidx.core.content.ContextCompat
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.mersad.gold.R

/**
 * الدوك المشترك بين الشاشات الخمس.
 *
 * التابات: الأسعار · السجل · [مسح] · محفظتي · المزيد — والرئيسية مش تاب،
 * زر المسح الناتئ هو اللي بيرجّعها.
 */
class DockController(
    private val activity: BaseActivity,
    private val root: View,
    private val currentTab: String,
    private val onScan: () -> Unit
) {

    private class Item(val key: String, val label: String, val icon: Int, val target: Class<*>)

    private val items = listOf(
        Item("prices", "الأسعار", R.drawable.chart_column, PricesActivity::class.java),
        Item("history", "السجل", R.drawable.clock_arrow_down, HistoryActivity::class.java),
        Item("wallet", "محفظتي", R.drawable.wallet, WalletActivity::class.java),
        Item("more", "المزيد", R.drawable.ellipsis, MoreActivity::class.java)
    )

    fun bind() {
        val tabs = root.findViewById<LinearLayout>(R.id.dockTabs)
        tabs.removeAllViews()
        // خمس خانات: التالتة فاضية مكان الزر الناتئ.
        items.forEachIndexed { index, item ->
            if (index == 2) tabs.addView(spacer())
            tabs.addView(tabView(item))
        }

        val fab = root.findViewById<View>(R.id.dockFab)
        fab.setOnClickListener { onScan() }
        fab.setOnLongClickListener { onScan(); true }
        if (currentTab == "home") {
            fab.setBackgroundResource(R.drawable.bg_fab_ring)
        }
    }

    private fun col(res: Int): Int = ContextCompat.getColor(activity, res)

    private fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

    private fun spacer(): View {
        val v = View(activity)
        v.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        return v
    }

    private fun tabView(item: Item): View {
        val active = item.key == currentTab
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)

        val icon = ImageView(activity)
        icon.setImageResource(item.icon)
        icon.setColorFilter(col(if (active) R.color.gold_text else R.color.text_secondary))
        box.addView(icon, LinearLayout.LayoutParams(dp(22), dp(22)))

        val label = TextView(activity)
        label.text = item.label
        label.contentDescription = "تبويب " + item.label
        label.textSize = 10.5f
        label.gravity = Gravity.CENTER
        label.setTextColor(col(if (active) R.color.gold_text else R.color.text_secondary))
        if (active) label.setTypeface(null, Typeface.BOLD)
        box.addView(label)

        box.setOnClickListener {
            if (active) return@setOnClickListener
            val i = Intent(activity, item.target)
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            activity.startActivity(i)
        }
        return box
    }
}
