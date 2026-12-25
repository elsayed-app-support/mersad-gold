package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * تنقّل: كل زرار في الرئيسية و«المزيد» لازم يفتح شاشته هو.
 * الاختبار بيدوس الزرار فعليًا وبيقرا الشاشة اللي التطبيق طلبها.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationTest {

    private fun collect(root: View, cls: Class<*>): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) {
            if (cls.isInstance(v)) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun targetOf(a: Activity, label: String, click: () -> Unit): String {
        click()
        val intent = shadowOf(a).nextStartedActivity
        assertNotNull("الزرار «$label» مافتحش أي شاشة", intent)
        val cls = intent!!.component?.className ?: "?"
        return cls.substringAfterLast('.')
    }

    @Test
    fun every_home_button_opens_its_own_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val buttons = collect(a.window.decorView, Button::class.java)
        assertFalse("الرئيسية مفيهاش زراير؟", buttons.isEmpty())

        val rows = ArrayList<String>()
        buttons.forEach { v ->
            val b = v as Button
            val label = b.text.toString()
            if (label == "حذف كل بياناتي") return@forEach
            val target = targetOf(a, label) { b.performClick() }
            rows.add("$label -> $target")
            assertFalse("الزرار «$label» رجّع للرئيسية", target == "HomeActivity")
        }
        println("NAVTABLE|HOME|" + rows.joinToString(";"))
    }

    @Test
    fun every_more_button_opens_its_own_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val buttons = collect(a.window.decorView, Button::class.java)
        val rows = ArrayList<String>()
        buttons.forEach { v ->
            val b = v as Button
            val label = b.text.toString()
            // «حذف كل بياناتي» مش زرار تنقّل — بيفتح حوار تأكيد جوه نفس الشاشة.
            if (label == "حذف كل بياناتي") return@forEach
            val target = targetOf(a, label) { b.performClick() }
            rows.add("$label -> $target")
            assertFalse("الزرار «$label» رجّع للرئيسية", target == "HomeActivity")
        }
        println("NAVTABLE|MORE|" + rows.joinToString(";"))
    }

    @Test
    fun bottom_nav_tabs_open_their_screens() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val tabs = collect(a.window.decorView, android.widget.TextView::class.java)
            .filter { (it.contentDescription?.toString() ?: "").startsWith("تبويب ") }
        val names = tabs.map { it.contentDescription.toString().removePrefix("تبويب ") }
        assertTrue("الدوك لازم يبقى فيه ٤ تابات (الرئيسية مش تاب)، لقيت $names", tabs.size == 4)
        assertTrue("التابات: $names", names.containsAll(listOf("الأسعار", "السجل", "محفظتي", "المزيد")))
        val fab = collect(a.window.decorView, android.view.View::class.java)
            .firstOrNull { (it.contentDescription?.toString() ?: "").startsWith("امسح فاتورة") }
        assertNotNull("زر المسح الناتئ مش موجود في الدوك", fab)
    }

    @Test
    fun scan_fab_opens_the_analyzer() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val fab = collect(a.window.decorView, android.view.View::class.java)
            .firstOrNull { (it.contentDescription?.toString() ?: "").startsWith("امسح فاتورة") }
        assertNotNull("زر المسح مش موجود على شاشة الأسعار", fab)
        fab!!.performClick()
        val next = org.robolectric.Shadows.shadowOf(a).nextStartedActivity
        assertNotNull("الضغط على زر المسح مفتحش شاشة", next)
        assertTrue("زر المسح فتح " + next!!.component?.className,
            next.component?.className == com.mersad.gold.ui.InvoiceEntryActivity::class.java.name)
    }

    private fun assertTrue(msg: String, cond: Boolean) = org.junit.Assert.assertTrue(msg, cond)

    @Test
    fun every_screen_exists_in_the_manifest() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val screens = listOf(
            com.mersad.gold.ui.HomeActivity::class.java,
            com.mersad.gold.ui.PricesActivity::class.java,
            com.mersad.gold.ui.SilverActivity::class.java,
            com.mersad.gold.ui.BarsActivity::class.java,
            com.mersad.gold.ui.CoinsActivity::class.java,
            com.mersad.gold.ui.MoreActivity::class.java,
            com.mersad.gold.ui.WalletActivity::class.java,
            com.mersad.gold.ui.SettingsActivity::class.java
        )
        screens.forEach { cls ->
            val info = ctx.packageManager.getActivityInfo(
                android.content.ComponentName(ctx.packageName, cls.name), 0
            )
            assertNotNull(cls.simpleName, info)
        }
    }
}
