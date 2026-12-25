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

    // أسماء الجداول بتيجي من Schema.DDL نفسها — مفيش قايمة مكتوبة باليد هنا،
    // فأي جدول جديد يدخل في الحذف تلقائيًا.

    fun wipe(
        db: AppDatabase,
        prefs: SharedPreferences,
        filesDir: File,
        cacheDir: File,
        /** تفضيلات تانية بتتحفظ بره ملف الأسعار — زي اختيار الوضع (فاتح/داكن). */
        extraPrefs: List<SharedPreferences> = emptyList()
    ) {
        val w = db.writableDatabase
        // الفحص مؤجّل **قبل** ما نبدأ المعاملة — جوه المعاملة الـPRAGMA بيرمي استثناء
        // وكان بيخلّي الحذف كله يتوقف من غير ما حد ياخد باله.
        w.execSQL("PRAGMA defer_foreign_keys = ON")
        w.beginTransaction()
        try {
            // ترتيب معاكس لتعريف الجداول لتقليل تعارض المفاتيح الأجنبية.
            Schema.TABLE_NAMES.asReversed().forEach { table -> w.delete(table, null, null) }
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
