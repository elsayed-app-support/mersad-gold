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

    /** جداول المسار القديم — بتتمسح مع بيانات المستخدم زي أي حاجة تانية على الجهاز. */
    private val LEGACY_TABLES = listOf(
        "deal_passports", "local_market_comparisons", "workmanship_calculations",
        "transactions", "invoice_adjustments", "extracted_invoice_fields",
        "invoice_items", "invoices", "gold_reference_prices", "merchants", "audit_logs"
    )

    fun wipe(
        db: AppDatabase,
        prefs: SharedPreferences,
        filesDir: File,
        cacheDir: File,
        /** تفضيلات تانية بتتحفظ بره ملف الأسعار — زي اختيار الوضع (فاتح/داكن). */
        extraPrefs: List<SharedPreferences> = emptyList()
    ) {
        // المسار القديم اتشال، فالمسح بقى مباشر على نفس الجداول بأسمائها.
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            LEGACY_TABLES.forEach { w.delete(it, null, null) }
            w.delete(ANALYSIS_TABLE, null, null)
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        prefs.edit().clear().commit()
        extraPrefs.forEach { it.edit().clear().commit() }
        File(filesDir, "invoices").deleteRecursively()
        File(cacheDir, "camera").deleteRecursively()
    }
}
