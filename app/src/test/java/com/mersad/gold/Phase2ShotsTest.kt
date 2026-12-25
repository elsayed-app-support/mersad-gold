package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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

/** لقطات المرحلة ٢: الرئيسية الجديدة + «من نحن». */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class Phase2ShotsTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/p2-shots")

    private fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit().putString("snap", """
            {"origin":"goldjson","updatedAt":"2026-12-25T13:31:00+02:00","fetchedAt":1766660000000,
             "priceSource":"bullion-live","confirmed":true,"confirmedBy":"gramaty",
             "gold":{"24":{"sell":"6406","buy":"6383"},"21":{"sell":"5605","buy":"5585"},
                     "18":{"sell":"4804","buy":"4787"},"pound":{"sell":"44840","buy":"44680"}},
             "silver":{"999":{"sell":"77"}}}
        """.trimIndent()).putLong("last_fetch", 1766660000000L).commit()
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
        outDir.mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name ${w}x${h}")
    }

    @Test
    fun home() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "20-home-v2")
    }

    @Test
    fun aboutUs() {
        seed()
        val a = Robolectric.buildActivity(com.mersad.gold.ui.AboutUsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shot(a, "21-about-us")
    }
}
