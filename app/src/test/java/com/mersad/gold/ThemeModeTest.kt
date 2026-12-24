package com.mersad.gold

import android.content.Context
import android.widget.RadioButton
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.ui.SettingsActivity
import com.mersad.gold.util.ThemeMode
import com.mersad.gold.util.ThemePref
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import android.view.View
import android.view.ViewGroup

/** وضع العرض: الافتراضي «حسب النظام»، والاختيار بيتحفظ ويتطبّق على التطبيق كله. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ThemeModeTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        ctx.getSharedPreferences("mersad_theme_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun default_is_follow_system() {
        assertEquals(ThemeMode.SYSTEM, ThemePref.get(ctx))
        assertEquals("حسب النظام", ThemeMode.SYSTEM.label)
    }

    @Test
    fun choosing_dark_persists_and_switches_the_whole_app() {
        ThemePref.set(ctx, ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, ThemePref.get(ctx))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
    }

    @Test
    fun choosing_light_persists_and_switches_the_whole_app() {
        ThemePref.set(ctx, ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, ThemePref.get(ctx))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode())
    }

    @Test
    fun back_to_system_follows_the_device_again() {
        ThemePref.set(ctx, ThemeMode.DARK)
        ThemePref.set(ctx, ThemeMode.SYSTEM)
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode())
    }

    private fun radios(root: View): List<RadioButton> {
        val out = ArrayList<RadioButton>()
        fun walk(v: View) {
            if (v is RadioButton) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    /** الشاشة فيها التلاتة، والافتراضي «حسب النظام» مختار. */
    @Test
    fun settings_screen_offers_three_modes_with_system_selected() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val rs = radios(a.window.decorView)
        assertEquals(listOf("حسب النظام", "فاتح", "داكن"), rs.map { it.text.toString() })
        val checked = rs.filter { it.isChecked }
        assertEquals(1, checked.size)
        assertEquals("حسب النظام", checked[0].text.toString())
    }

    /** الضغط على «داكن» بيحفظ الاختيار وبيطبّقه فورًا. */
    @Test
    fun tapping_dark_on_the_settings_screen_applies_it() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val dark = radios(a.window.decorView).firstOrNull { it.text.toString() == "داكن" }
        assertNotNull(dark)
        dark!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(ThemeMode.DARK, ThemePref.get(ctx))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
        // الشاشة بتعيد الرسم، فالاختيار الجديد بيبان مختار.
        val checked = radios(a.window.decorView).filter { it.isChecked }
        assertEquals(1, checked.size)
        assertEquals("داكن", checked[0].text.toString())
    }

    /** الإعدادات متاحة من «المزيد» — مش مخفية. */
    @Test
    fun settings_is_reachable_from_more() {
        val more = Robolectric.buildActivity(com.mersad.gold.ui.MoreActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val buttons = ArrayList<android.widget.Button>()
        fun walk(v: View) {
            if (v is android.widget.Button) buttons.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(more.window.decorView)
        assertTrue(buttons.any { it.text.toString().contains("الإعدادات") })
    }
}
