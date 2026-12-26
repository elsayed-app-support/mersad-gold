package com.mersad.gold

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * زر المسح الناتئ في الدوك: لازم يبان كامل فوق حافة الشريط وميتقصّش، والأيقونة جواه
 * كاملة. بنصوّر تلات مقاسات شاشة + تكبير للزر.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DockFabShotsTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/dock-shots")

    private fun draw(a: Activity, name: String): Bitmap {
        val dm = a.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val decor: View = a.window.decorView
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
        return bmp
    }

    private fun fab(a: Activity): View? {
        fun walk(v: View): View? {
            if (v.id == R.id.dockFab) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))?.let { return it }
            return null
        }
        return walk(a.window.decorView)
    }

    /** الزر لازم يطلع فوق أعلى الشريط بمسافة موجبة، ومقصوصش من فوق. */
    private fun assertFabFullyVisible(a: Activity, label: String) {
        val dockFab = fab(a)
        assertTrue("$label: مفيش زر ناتئ", dockFab != null)
        val bar = a.window.decorView.findViewById<View>(R.id.dockBar)
        assertTrue("$label: مفيش شريط", bar != null)
        val fabLoc = IntArray(2).also { dockFab!!.getLocationInWindow(it) }
        val barLoc = IntArray(2).also { bar!!.getLocationInWindow(it) }
        assertTrue("$label: الزر مش طالع فوق الشريط (fab=${fabLoc[1]} bar=${barLoc[1]})",
            fabLoc[1] < barLoc[1])
        // الزر نفسه لازم يبان كامل: أوله جوه الشاشة مش سالب.
        assertTrue("$label: الزر مقصوص من فوق (y=${fabLoc[1]})", fabLoc[1] >= 0)
        val parent = dockFab!!.parent as ViewGroup
        assertTrue("$label: الأب بيقصّ الزر", !parent.clipChildren)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h480dp-320dpi")
    fun small_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertFabFullyVisible(a, "صغير")
        draw(a, "dock-small")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
    fun medium_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertFabFullyVisible(a, "متوسط")
        val bmp = draw(a, "dock-medium")
        // تكبير الزر: قصّ حوالي الزر ونكبّره.
        val f = fab(a)!!
        val loc = IntArray(2).also { f.getLocationInWindow(it) }
        val pad = 40
        val x = (loc[0] - pad).coerceAtLeast(0)
        val y = (loc[1] - pad).coerceAtLeast(0)
        val w = (f.width + pad * 2).coerceAtMost(bmp.width - x)
        val h = (f.height + pad * 2).coerceAtMost(bmp.height - y)
        val crop = Bitmap.createBitmap(bmp, x, y, w, h)
        val big = Bitmap.createScaledBitmap(crop, w * 3, h * 3, true)
        FileOutputStream(File(outDir, "dock-fab-zoom.png")).use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
    fun large_screen() {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.PricesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertFabFullyVisible(a, "كبير")
        draw(a, "dock-large")
    }
}
