package com.mersad.gold

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** لقطات ميزة التحديث: الكارت في الرئيسية + شكل الإشعار. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class UpdateShotsTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/update-shots")

    private fun seed(tag: String) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE)
        prefs.edit().putString("snap", """
            {"origin":"goldjson","updatedAt":"2026-12-25T13:31:00+02:00","fetchedAt":1766660000000,
             "priceSource":"bullion-live","confirmed":true,"confirmedBy":"gramaty",
             "gold":{"24":{"sell":"6406","buy":"6383"},"21":{"sell":"5605","buy":"5585"},
                     "18":{"sell":"4804","buy":"4787"},"pound":{"sell":"44840","buy":"44680"}},
             "silver":{"999":{"sell":"77"}}}
        """.trimIndent()).putLong("last_fetch", 1766660000000L).commit()
        ctx.getSharedPreferences("mersad_update_v1", Context.MODE_PRIVATE).edit()
            .putString("latest_tag", tag)
            .putString("latest_url", "https://github.com/elsayed-app-support/mersad-gold/releases/tag/$tag")
            .putLong("checked_at", System.currentTimeMillis())
            .remove("dismissed_tag")
            .commit()
    }

    private fun save(bmp: Bitmap, name: String) {
        outDir.mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name ${bmp.width}x${bmp.height}")
    }

    private fun shot(activity: Activity, name: String) {
        val dm = activity.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val decor: View = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        save(bmp, name)
    }

    /** نسخة أحدث من المثبّتة، محسوبة من البيلد — مش رقم مكتوب في الاختبار. */
    private val newerTag: String = run {
        val p = BuildConfig.VERSION_NAME.split(".")
        "v" + (p.getOrNull(0) ?: "1") + "." + (p.getOrNull(1) ?: "0") + "." +
            ((p.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0) + 1)
    }

    @Test
    fun updateCard() {
        seed(newerTag)
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "10-update-card")
    }

    @Test
    fun updateNotification() {
        seed(newerTag)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val checker = com.mersad.gold.update.UpdateChecker(ctx)
        checker.postBadge(checker.newerThanInstalled()!!)
        val mgr = ctx.getSystemService(NotificationManager::class.java)
        val n = shadowOf(mgr).getNotification(com.mersad.gold.update.UpdateChecker.NOTIF_ID)
        val rv = n?.contentView
        if (rv == null) {
            println("NO_CONTENT_VIEW")
            return
        }
        val host = FrameLayout(ctx)
        val view: View = rv.apply(ctx, host)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(
            maxOf(view.measuredWidth, 1),
            maxOf(view.measuredHeight, 1),
            Bitmap.Config.ARGB_8888
        )
        val c = Canvas(bmp)
        c.drawColor(0xFF101010.toInt())
        view.draw(c)
        save(bmp, "11-update-notification")
    }
}
