package com.mersad.gold

import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * «برجاء تحديث البرنامج»: كارت في أول الرئيسية + إشعار صامت بيرسم النقطة على الأيقونة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateNoticeTest {

    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    /**
     * النسخ بتتقرا من البيلد نفسه، مش مكتوبة في الاختبار: أي رفع إصدار جاي
     * مش هيكسر الاختبارات دي تاني.
     */
    private val installed: String = BuildConfig.VERSION_NAME
    private val sameTag: String = "v" + installed
    private val newerTag: String = "v" + bumpPatch(installed, 1)
    private val newestTag: String = "v" + bumpPatch(installed, 2)

    private fun bumpPatch(v: String, by: Int): String {
        val p = v.split(".")
        val major = p.getOrNull(0) ?: "1"
        val minor = p.getOrNull(1) ?: "0"
        val patch = (p.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0) + by
        return major + "." + minor + "." + patch
    }

    /** بنحط نسخة منشورة في الـprefs من غير شبكة. */
    private fun seedRelease(tag: String, url: String = "https://github.com/elsayed-app-support/mersad-gold/releases/tag/$tag") {
        ctx().getSharedPreferences("mersad_update_v1", Context.MODE_PRIVATE).edit()
            .putString("latest_tag", tag)
            .putString("latest_url", url)
            .putLong("checked_at", System.currentTimeMillis())
            .remove("dismissed_tag")
            .commit()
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

    private fun buttons(root: View): List<Button> {
        val out = ArrayList<Button>()
        fun walk(v: View) {
            if (v is Button) out.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun home(): com.mersad.gold.ui.HomeActivity {
        val a = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun version_compare_handles_v_prefix_and_short_versions() {
        val cmp = { a: String, b: String -> com.mersad.gold.update.UpdateChecker.compare(a, b) }
        assertTrue("v3.0.1 لازم يبقى أحدث من 3.0.0", cmp("3.0.0", "v3.0.1") > 0)
        assertEquals("نفس النسخة = صفر", 0, cmp("3.0.0", "v3.0.0"))
        assertEquals("3.0 = 3.0.0", 0, cmp("3.0.0", "3.0"))
        assertTrue("v3.1 لازم يبقى أحدث", cmp("3.0.0", "v3.1") > 0)
        assertTrue("v4.0.0 لازم يبقى أحدث", cmp("3.0.0", "v4.0.0") > 0)
        assertTrue("النسخة الأقدم مش تحديث", cmp("3.0.1", "v3.0.0") <= 0)
    }

    @Test
    fun the_card_appears_on_home_when_a_newer_release_exists() {
        seedRelease(newerTag)
        val a = home()
        val t = texts(a.window.decorView)
        assertTrue("مفيش كارت «تحديث متاح»: $t", t.contains("تحديث متاح"))
        assertTrue("مفيش سطر «برجاء تحديث البرنامج»: $t",
            t.any { it.contains("برجاء تحديث البرنامج") && it.contains(newerTag.removePrefix("v")) })
        assertTrue("مفيش زرار «تحديث»", buttons(a.window.decorView).any { it.text?.toString() == "تحديث" })
        assertTrue("مفيش زرار «لاحقًا»", buttons(a.window.decorView).any { it.text?.toString() == "لاحقًا" })
    }

    @Test
    fun no_card_when_the_installed_version_is_the_latest() {
        seedRelease(sameTag)
        val a = home()
        val t = texts(a.window.decorView)
        assertTrue("الكارت ظهر والنسخة هي نفسها: $t", !t.contains("تحديث متاح"))
    }

    @Test
    fun later_dismisses_the_card_for_that_version_only() {
        seedRelease(newerTag)
        val a = home()
        buttons(a.window.decorView).firstOrNull { it.text?.toString() == "لاحقًا" }!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("الكارت لسه ظاهر بعد «لاحقًا»",
            !texts(a.window.decorView).contains("تحديث متاح"))
        // نسخة أحدث تانية لازم ترجّع الكارت.
        val a2 = Robolectric.buildActivity(com.mersad.gold.ui.HomeActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("النسخة " + newerTag + " مقفولة صح", !texts(a2.window.decorView).contains("تحديث متاح"))
        seedRelease(newestTag)
        val a3 = home()
        assertTrue("النسخة " + newestTag + " لازم ترجّع الكارت",
            texts(a3.window.decorView).contains("تحديث متاح"))
    }

    @Test
    fun the_badge_notification_is_posted_on_a_channel_that_draws_dots() {
        seedRelease(newerTag)
        val c = com.mersad.gold.update.UpdateChecker(ctx())
        val info = c.newerThanInstalled()
        assertNotNull("مفيش نسخة أحدث متعرّفة", info)
        c.postBadge(info!!)
        val mgr = ctx().getSystemService(NotificationManager::class.java)
        val posted = shadowOf(mgr).getNotification(com.mersad.gold.update.UpdateChecker.NOTIF_ID)
        assertNotNull("الإشعار مش متنشر — من غيره مفيش نقطة على الأيقونة", posted)
        assertEquals("برجاء تحديث البرنامج", posted!!.extras.getString("android.title"))
        // القناة لازم تكون شارات مفعّلة، وإلا الـlauncher مش هيرسم نقطة.
        val ch = mgr.getNotificationChannel(com.mersad.gold.update.UpdateChecker.CHANNEL_ID)
        assertNotNull("قناة الإشعارات مش متعملة", ch)
        assertTrue("القناة مش بتسمح بالشارات — مفيش نقطة", ch.canShowBadge())
        assertNull("الإشعار المفروض يكون صامت", posted.sound)
    }

    @Test
    fun clearing_the_badge_happens_when_there_is_no_newer_version() {
        seedRelease(sameTag)
        val c = com.mersad.gold.update.UpdateChecker(ctx())
        assertNull("مفيش تحديث، المفروض مفيش إشعار", c.newerThanInstalled())
    }
}
