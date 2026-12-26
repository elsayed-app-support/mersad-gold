package com.mersad.gold

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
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
 * الشكل الحالي لـgold.json: bars["1g"].price … — الشاشة لازم تقرا الحقل ده وتعرض
 * أرقام حقيقية، والأوزان اللي الشركة مش ناشرة لها سعر تفضل «—».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-480dpi")
class BarsLiveShapeTest {

    private val outDir = File(System.getProperty("shot.dir") ?: "/tmp/bars-shots")

    private val feed = """
    {"updated":1798233900613,"updatedAt":"2026-12-26T12:17:16+02:00","price_source":"bullion-live",
     "gold24":6434,"gold21":5630,"gold18":4826,"goldPound":45000,
     "goldHalfPound":22500,"goldQuarterPound":11250,"usdPerGram21":104.22,"confirmed":true,
     "published_only":true,
     "bars":{
       "1g":{"price":6571.0,"price_type":"final","karat":24,"making_total":142.0,"cashback_per_gram":8.0,"resale":6414.0},
       "2.5g":{"price":16352.5,"karat":24},
       "5g":{"price":32580.0,"karat":24},
       "10g":{"price":65130.0,"karat":24},
       "20g":{"price":null,"karat":24},
       "31.1g":{"price":null,"karat":24},
       "50g":{"price":null,"karat":24},
       "100g":{"price":null,"karat":24},
       "250g":{"price":null,"karat":24},
       "500g":{"price":null,"karat":24},
       "1000g":{"price":null,"karat":24}
     },
     "bullion_products":{"company":"BTC","note":"السعر هنا سعر منتج شركة BTC نفسه: سعر جرام العيار المنشور + مصنعية الشركة + الكاش باك المنشور. مش سعر سوق عام للوزن."}}
    """

    private fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val snap = com.mersad.gold.prices.GoldJsonParser.parse(feed, System.currentTimeMillis())
        val o = org.json.JSONObject()
        o.put("origin", snap.origin); o.put("updatedAt", snap.updatedAt ?: "")
        o.put("fetchedAt", System.currentTimeMillis()); o.put("confirmed", snap.confirmed)
        val g = org.json.JSONObject()
        snap.gold.forEach { (k, q) -> g.put(k, org.json.JSONObject().put("sell", q.sell?.toPlainString() ?: "").put("label", q.label)) }
        o.put("gold", g)
        val b = org.json.JSONObject()
        snap.bars.forEach { (k, bar) ->
            b.put(k, org.json.JSONObject().put("price_from", bar.priceFrom?.toPlainString() ?: "").put("label", bar.label))
        }
        o.put("bars", b)
        o.put("bullionNote", snap.bullionNote ?: "")
        ctx.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE).edit()
            .putString("snap", o.toString()).putLong("last_fetch", System.currentTimeMillis()).commit()
    }

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString() ?: "")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    @Test
    fun the_bars_screen_shows_the_published_prices_from_the_live_shape() {
        seed()
        com.mersad.gold.prices.Http.override = { url ->
            if (url.contains("gold.json")) feed else throw IllegalStateException("no net")
        }
        try {
            val a: Activity = Robolectric.buildActivity(com.mersad.gold.ui.BarsActivity::class.java).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            val t = texts(a.window.decorView)
            assertTrue("سعر ١ جم مش ظاهر: $t", t.any { it.contains("6,571") })
            assertTrue("سعر ١٠ جم مش ظاهر: $t", t.any { it.contains("65,130") })
            assertTrue("الوزن غير المنشور لازم «—»", t.count { it == "—" } >= 3)
            assertTrue("ملاحظة منتج BTC مش ظاهرة: $t", t.any { it.contains("سعر منتج") })

            val dm = a.resources.displayMetrics
            val decor = a.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
            shadowOf(Looper.getMainLooper()).idle()
            val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(bmp))
            outDir.mkdirs()
            FileOutputStream(File(outDir, "bars-live.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            com.mersad.gold.prices.Http.override = null
        }
    }
}
