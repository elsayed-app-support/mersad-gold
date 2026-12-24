package com.mersad.gold.data

import android.content.SharedPreferences
import java.io.File

/**
 * C1 — «حذف كل بياناتي» لازم يحذف **كل** حاجة على الجهاز فعلًا.
 *
 * كان بينضف جداول القاعدة وصور الفواتير بس، وبيسيب:
 * - سجل التحليلات وجوازات الصفقة (`analysis_records`) → التحليلات القديمة بتفضل موجودة.
 * - إعدادات الأسعار والمحفظة ومسودة الفاتورة في `mersad_prices_v1` → الأرقام اللي المستخدم مسحها بتفضل.
 * - كاش صور الكاميرا (`cache/camera`) → صور فواتير ممسوحة بتفضل على الجهاز.
 */
object UserDataWipe {

    const val PREFS_NAME = "mersad_prices_v1"

    /** الجداول اللي بتتمسح في [PassportRepository.deleteAllUserData] مش شاملة سجل التحليلات، فبينضاف هنا. */
    private const val ANALYSIS_TABLE = "analysis_records"

    fun wipe(
        db: AppDatabase,
        prefs: SharedPreferences,
        filesDir: File,
        cacheDir: File,
        /** تفضيلات تانية بتتحفظ بره ملف الأسعار — زي اختيار الوضع (فاتح/داكن). */
        extraPrefs: List<SharedPreferences> = emptyList()
    ) {
        PassportRepository(db).deleteAllUserData()
        db.writableDatabase.delete(ANALYSIS_TABLE, null, null)
        prefs.edit().clear().commit()
        extraPrefs.forEach { it.edit().clear().commit() }
        File(filesDir, "invoices").deleteRecursively()
        File(cacheDir, "camera").deleteRecursively()
    }
}
