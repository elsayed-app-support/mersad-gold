package com.mersad.gold

import android.app.Application
import android.content.Intent

/** هاندلر أعطال عام: أي خطأ غير متوقع يفتح شاشة أعطال منفصلة بدل ما التطبيق يقفل في نص الشغل. */
class MersadApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // وضع العرض بيتحدد قبل أي شاشة تفتح.
        com.mersad.gold.util.ThemePref.apply(this)
        // ترحيل جوازات الصفقة القديمة — في الخلفية، مرة واحدة، ومن غير ما يمسح أي سجل.
        Thread {
            runCatching { com.mersad.gold.data.LegacyPassportMigration.migrate(com.mersad.gold.data.AppDatabase.get(this)) }
        }.start()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val intent = Intent(this, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra("trace", error.stackTraceToString())
                    putExtra("where", thread?.name ?: "main")
                }
                startActivity(intent)
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, error)
            }
            android.os.Process.killProcess(android.os.Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }
}
