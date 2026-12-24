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
    fun choosing_a_mode_does_not_flip_the_theme_any_more() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        ThemePref.set(ctx, ThemeMode.DARK)
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode())
        assertEquals(ThemeMode.DARK, ThemePref.get(ctx))
    }

    @Test
    fun choosing_light_also_does_not_flip_the_theme() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        ThemePref.set(ctx, ThemeMode.LIGHT)
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode())
    }

    @Test
    fun back_to_system_follows_the_device_again() {
        ThemePref.set(ctx, ThemeMode.DARK)
        ThemePref.set(ctx, ThemeMode.SYSTEM)
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode())
    }

    private fun collectText(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is android.widget.TextView) out.add(v.text.toString())
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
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
    fun the_settings_screen_no_longer_offers_a_mode_switch() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("مفيش اختيار وضع في الإعدادات", 0, radios(a.window.decorView).size)
        assertTrue("الشاشة بتوضح إن التطبيق غامق دايمًا",
            collectText(a.window.decorView).any { it.contains("غامق") })
    }

    /** الضغط على «داكن» بيحفظ الاختيار وبيطبّقه فورًا. */
    @Test
    fun the_theme_is_dark_only_in_the_resource_set() {
        val night = android.content.res.Configuration(ctx.resources.configuration).apply {
            uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val nightCtx = ctx.createConfigurationContext(night)
        assertEquals(
            androidx.core.content.ContextCompat.getColor(ctx, R.color.paper),
            androidx.core.content.ContextCompat.getColor(nightCtx, R.color.paper)
        )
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
