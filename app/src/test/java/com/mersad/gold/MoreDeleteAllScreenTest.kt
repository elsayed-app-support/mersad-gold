package com.mersad.gold

import android.content.Context
import android.database.DatabaseUtils
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.InvoiceAnalysisRepository
import com.mersad.gold.data.Schema
import com.mersad.gold.data.UserDataWipe
import com.mersad.gold.ui.MoreActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File

/**
 * اختبارات واجهة حذف البيانات.
 *
 * الاختبارات تنشئ MoreActivity الحقيقية وتتعامل مع أزرارها وحوارها.
 * لا تستدعي UserDataWipe مباشرة لتنفيذ الحذف.
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [34])
class MoreDeleteAllScreenTest {

    private val context: Context =
        ApplicationProvider.getApplicationContext()

    private lateinit var db: AppDatabase

    private lateinit var prefs:
        android.content.SharedPreferences

    private lateinit var invoicesDir: File

    private lateinit var cameraDir: File

    @Before
    fun prepare() {
        db = AppDatabase.get(context)

        prefs = context.getSharedPreferences(
            UserDataWipe.PREFS_NAME,
            Context.MODE_PRIVATE
        )

        invoicesDir = File(context.filesDir, "invoices")
        cameraDir = File(context.cacheDir, "camera")

        // تنظيف آثار الاختبارات السابقة.
        UserDataWipe.wipe(
            db,
            prefs,
            context.filesDir,
            context.cacheDir
        )

        // تجهيز بيانات حقيقية للاختبار.
        prefs.edit()
            .putString("wallet", "20")
            .putString("invoice_draft", "draft")
            .putLong("last_fetch", 123456L)
            .commit()

        invoicesDir.mkdirs()
        File(invoicesDir, "invoice_test.jpg").writeText("invoice")

        cameraDir.mkdirs()
        File(cameraDir, "camera_test.jpg").writeText("camera")

        // إضافة سجل تاجر.
        val values = android.content.ContentValues().apply {
            put("name", "تاجر الاختبار")
            put("created_at", "2026-12-25")
        }

        db.writableDatabase.insertOrThrow(
            "merchants",
            null,
            values
        )

        // إضافة سجل تحليل فعلي.
        InvoiceAnalysisRepository(db).save(
            "BUY",
            "COMPLETE",
            "10000",
            """{"test":true}"""
        )

        assertTrue(prefs.all.isNotEmpty())
        assertTrue(invoicesDir.exists())
        assertTrue(cameraDir.exists())
    }

    /**
     * بناء الشاشة الحقيقية.
     */
    private fun launchMore(): MoreActivity {
        return Robolectric
            .buildActivity(MoreActivity::class.java)
            .setup()
            .get()
    }

    /**
     * البحث عن زر حقيقي داخل شجرة واجهة الشاشة.
     */
    private fun findButton(
        root: View,
        label: String
    ): Button? {

        if (root is Button && root.text.toString() == label) {
            return root
       
 }

        if (root !is ViewGroup) {
            return null
        }

        for (index in 0 until root.childCount) {
            val result = findButton(
                root.getChildAt(index),
                label
            )

            if (result != null) {
                return result
            }
        }

        return null
    }

    /**
     * الضغط على زر حذف البيانات الموجود في الشاشة.
     */
    private fun pressDeleteButton(
        activity: MoreActivity
    ): Button {

        val button = findButton(
            activity.window.decorView,
            "حذف كل بياناتي"
        )

        assertNotNull(
            "زر حذف كل بياناتي غير موجود في شاشة المزيد",
            button
        )

        return button!!
    }

    /**
     * استخراج حوار التأكيد الذي أنشأته الشاشة.
     */
    private fun currentDialog(): AlertDialog {

        // الحوار بقى androidx.appcompat — ShadowAlertDialog بيرصد android.app بس.
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as? AlertDialog

        assertNotNull(
            "لم يظهر حوار تأكيد الحذف",
            dialog
        )

        return dialog!!
    }

    /**
     * تأكيد الحذف من الحوار الحقيقي.
     */
    private fun confirmFromScreen(
        activity: MoreActivity
    ) {
        pressDeleteButton(activity).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = currentDialog()

        assertTrue(
            "الحوار يجب أن يوضح أن الحذف نهائي",
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).text
                .toString().contains("حذف")
        )

        assertTrue(
            "الحوار يجب أن يوضح عدم وجود نسخة سيرفر",
            dialog.findViewById<android.widget.TextView>(
                android.R.id.message
            )?.text?.contains(
                "لا توجد نسخة احتياطية على السيرفر"
            ) == true
        )

        dialog.getButton(
            AlertDialog.BUTTON_POSITIVE
        ).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        // زرار الحوار بيبعت رسالة للـHandler — لازم الـlooper يلف قبل ما نتأكد.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    /**
     * التأكد من أن جميع الجداول المعرفة في Schema فارغة.
     */
    private fun assertAllTablesEmpty() {

        assertTrue(
            "قائمة الجداول يجب ألا تكون فارغة",
            Schema.TABLE_NAMES.isNotEmpty()
        )

        Schema.TABLE_NAMES.forEach { table ->

            val count = DatabaseUtils.longForQuery(
                db.readableDatabase,
                "SELECT COUNT(*) FROM \"$table\"",
                null
            )

            assertEquals(
                "الجدول $table لم يتم تفريغه",
                0L,
                count
            )
        }
    }

    /**
     * الاختبار الأول:
     * فتح شاشة المزيد، الضغط على الزر، تأكيد الحذف،
     * والتحقق من اختفاء جميع البيانات المحلية.
     */
    @Test
    fun delete_button_on_real_more_screen_clears_everything() {

        val activity = launchMore()

        // الضغط على الزر الحقيقي والحصول على الحوار.
        pressDeleteButton(activity).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = currentDialog()

        assertTrue(
            dialog.isShowing
        )

        val message = dialog.findViewById<android.widget.TextView>(
            android.R.id.message
        )?.text?.toString() ?: ""

        // التأكد من ذكر كل جدول في التحذير.
        Schema.TABLE_NAMES.forEach { table ->
            assertTrue(
                "اسم الجدول $table غير موجود في رسالة التأكيد",
                message.contains(table)
            )
        }

        assertTrue(
            message.contains("لا توجد نسخة احتياطية على السيرفر")
        )

        assertTrue(
            message.contains("نهائي")
        )

        // تنفيذ الحذف عن طريق زر الحوار الحقيقي.
        dialog.getButton(
            AlertDialog.BUTTON_POSITIVE
        ).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        // كل جداول Schema.
        assertAllTablesEmpty()

        // الإعدادات.
        assertTrue(
            "SharedPreferences لم يتم تفريغها",
            prefs.all.isEmpty()
        )

        // صور الفواتير.
        assertFalse(
            "مجلد صور الفواتير ما زال موجودًا",
            invoicesDir.exists()
        )

        // كاش الكاميرا.
        assertFalse(
            "مجلد كاش الكاميرا ما زال موجودًا",
            cameraDir.exists()
        )
    }

    /**
     * الاختبار الثاني:
     * إلغاء العملية يجب ألا يحذف أي بيانات.
     */
    @Test
    fun cancel_button_keeps_all_user_data() {

        val activity = launchMore()

        pressDeleteButton(activity).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = currentDialog()

        assertTrue(dialog.isShowing)

        dialog.getButton(
            AlertDialog.BUTTON_NEGATIVE
        ).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        // بيانات التاجر لم تتغير.
        val merchantCount = DatabaseUtils.longForQuery(
            db.readableDatabase,
            "SELECT COUNT(*) FROM merchants",
            null
        )

        assertEquals(
            1L,
            merchantCount
        )

        // سجل التحليل موجود.
        val analysisCount = DatabaseUtils.longForQuery(
            db.readableDatabase,
            "SELECT COUNT(*) FROM analysis_records",
            null
        )

        assertTrue(
            analysisCount > 0L
        
)

        // الإعدادات لم تتغير.
        assertTrue(
            prefs.all.isNotEmpty()
        )

        // الصور لم تُحذف.
        assertTrue(
            invoicesDir.exists()
        )

        assertTrue(
            cameraDir.exists()
        )
    }

    /**
     * الاختبار الثالث:
     * تنفيذ الحذف مرتين متتاليتين من الشاشة.
     */
    @Test
    fun deleting_twice_from_real_screen_does_not_crash() {

        // العملية الأولى.
        val firstActivity = launchMore()

        confirmFromScreen(firstActivity)

        assertAllTablesEmpty()

        assertTrue(
            prefs.all.isEmpty()
        )

        assertFalse(invoicesDir.exists())
        assertFalse(cameraDir.exists())

        // فتح شاشة حقيقية جديدة بعد التنظيف.
        val secondActivity = launchMore()

        // العملية الثانية.
        confirmFromScreen(secondActivity)

        // التأكد من أن التكرار لم يعِد بيانات أو يتسبب في انهيار.
        assertAllTablesEmpty()

        assertTrue(
            prefs.all.isEmpty()
        )

        assertFalse(invoicesDir.exists())
        assertFalse(cameraDir.exists())
    }
}
