package com.mersad.gold.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * وضع العرض: فاتح · داكن · حسب النظام (الافتراضي).
 *
 * ليه مفتاح صريح مش «حسب النظام» بس: كتير من الناس سايبين النظام فاتح،
 * فلو الوضع الداكن كان مربوط بالنظام بس، كان هيبقى موجود ومحدش بيشوفه.
 */
enum class ThemeMode(val label: String) {
    SYSTEM("حسب النظام"),
    LIGHT("فاتح"),
    DARK("داكن")
}

object ThemePref {

    private const val PREFS = "mersad_theme_v1"
    private const val KEY = "mode"

    fun get(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, ThemeMode.SYSTEM.name)
        return ThemeMode.values().firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun set(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
        apply(context)
    }

    /** بينفّذ الاختيار على مستوى التطبيق كله. */
    fun apply(context: Context) {
        val nightMode = when (get(context)) {
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }
}
