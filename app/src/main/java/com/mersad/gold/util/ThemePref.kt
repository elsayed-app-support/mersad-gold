package com.mersad.gold.util

import android.content.Context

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

    const val PREFS = "mersad_theme_v1"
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

    /**
     * مابيعملش حاجة دلوقتي — **بقصد**.
     * التطبيق بقى بوضع غامق داكن ثابت (`Theme.Material3.Dark`)، فقلب الوضع بالـAppCompatDelegate
     * بقى بلا أثر بصري وممكن يلبّس شاشات النظام. سايبينها دالة فاضية عشان أي تفضيل قديم محفوظ
     * على جهاز مستخدم مايقلبش حاجة، وعشان النداءات الموجودة تفضل شغالة من غير كسر.
     */
    fun apply(context: Context) {
        // no-op بقصد — شوف التعليق فوق.
    }
}
