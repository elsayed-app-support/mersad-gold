package com.mersad.gold.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mersad.gold.BuildConfig
import com.mersad.gold.R
import com.mersad.gold.prices.Http
import org.json.JSONObject

/** نسخة أحدث منشورة على المستودع. */
data class UpdateInfo(val tag: String, val url: String)

/**
 * فحص التحديث من GitHub Releases + الإشعار اللي بيرسم النقطة على أيقونة التطبيق.
 *
 * أندرويد مفيش فيه API بيحط نقطة على الأيقونة: النقطة بترسمها الـlauncher
 * لما يكون فيه إشعار شغّال على قناة `setShowBadge(true)`. عشان كده الإشعار
 * هنا صامت وثابت، وبيتشال لما المستخدم يحدّث فعلاً.
 */
class UpdateChecker(context: Context) {

    companion object {
        const val API_LATEST =
            "https://api.github.com/repos/elsayed-app-support/mersad-gold/releases/latest"

        /** مش بنضرب الشبكة أكتر من مرة كل ١٢ ساعة. */
        const val CHECK_INTERVAL_HOURS = 12L

        const val CHANNEL_ID = "update"
        const val NOTIF_ID = 2001

        /**
         * مقارنة نسختين: بيرجع > ٠ لو `latest` أحدث.
         * بيتعامل مع `v3.0.1` و`3.0.1` و`3.0`.
         */
        fun compare(current: String, latest: String): Int {
            fun parts(s: String): List<Int> =
                s.trim().removePrefix("v").removePrefix("V")
                    .split(".", "-", "+")
                    .map { it.toIntOrNull() ?: 0 }
            val a = parts(current)
            val b = parts(latest)
            val n = maxOf(a.size, b.size)
            for (i in 0 until n) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return y.compareTo(x)
            }
            return 0
        }
    }

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mersad_update_v1", Context.MODE_PRIVATE)

    fun cached(): UpdateInfo? {
        val tag = prefs.getString("latest_tag", null)?.trim().orEmpty()
        if (tag.isEmpty()) return null
        val url = prefs.getString("latest_url", null)?.trim().orEmpty()
            .ifEmpty { "https://github.com/elsayed-app-support/mersad-gold/releases" }
        return UpdateInfo(tag, url)
    }

    fun shouldCheck(now: Long = System.currentTimeMillis()): Boolean {
        val last = prefs.getLong("checked_at", 0L)
        if (last == 0L) return true
        return now - last >= CHECK_INTERVAL_HOURS * 60 * 60 * 1000
    }

    /** بيقيس الشبكة. بيرجع النسخة المنشورة أو null لو مفيش إصدار/فشل. */
    fun checkAndStore(): UpdateInfo? {
        val info = runCatching {
            val o = JSONObject(Http.get(API_LATEST, 15000))
            val tag = o.optString("tag_name").trim()
            if (tag.isEmpty()) return@runCatching null
            val url = o.optString("html_url").trim()
            UpdateInfo(tag, url.ifEmpty { "https://github.com/elsayed-app-support/mersad-gold/releases" })
        }.getOrNull()
        prefs.edit().putLong("checked_at", System.currentTimeMillis()).apply()
        if (info != null) {
            prefs.edit().putString("latest_tag", info.tag).putString("latest_url", info.url).apply()
        }
        return info
    }

    /** النسخة المنشورة لو هي أحدث من المثبّت، وإلا null. */
    fun newerThanInstalled(): UpdateInfo? {
        val info = cached() ?: return null
        return if (compare(BuildConfig.VERSION_NAME, info.tag) > 0) info else null
    }

    fun isDismissed(tag: String): Boolean = prefs.getString("dismissed_tag", null) == tag

    fun dismiss(tag: String) {
        prefs.edit().putString("dismissed_tag", tag).apply()
    }

    // ————— الإشعار + النقطة —————

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = app.getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "تحديثات التطبيق",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "بتظهر لما يكون فيه إصدار أحدث من التطبيق"
            setShowBadge(true)
        }
        mgr.createNotificationChannel(ch)
    }

    fun canNotify(): Boolean =
        NotificationManagerCompat.from(app).areNotificationsEnabled()

    /** بينشر الإشعار الصامت اللي بيرسم النقطة على الأيقونة. */
    fun postBadge(info: UpdateInfo) {
        ensureChannel()
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(Intent.ACTION_VIEW, Uri.parse(info.url)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("برجاء تحديث البرنامج")
            .setContentText("نسخة " + info.tag.removePrefix("v") + " متاحة — اضغط للتحديث")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setNumber(1)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(app).notify(NOTIF_ID, n) }
    }

    fun clearBadge() {
        runCatching { NotificationManagerCompat.from(app).cancel(NOTIF_ID) }
    }
}
