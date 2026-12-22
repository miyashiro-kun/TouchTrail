package com.ian.touchtrail

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/** Mencatat penyebab aplikasi tertutup, supaya bisa dibaca di HP tanpa logcat. */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "crash.txt")

    private fun header() = "Versi ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n\n"

    fun install(c: Context) {
        val app = c.applicationContext
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { file(app).writeText(header() + e.stackTraceToString().take(4000)) } catch (_: Throwable) { }
            if (LogRecorder.enabled(app)) LogRecorder.write(app, "CRASH di thread ${t.name}\n" + e.stackTraceToString())
            next?.uncaughtException(t, e)
        }
    }

    /** Laporan yang belum pernah ditampilkan, atau null. */
    fun take(c: Context): String? {
        val sp = c.getSharedPreferences("crash", Context.MODE_PRIVATE)
        val seen = sp.getLong("seen", 0L)
        sp.edit().putLong("seen", System.currentTimeMillis()).apply()
        val f = file(c)
        if (f.exists()) return f.readText().also { f.delete() }
        // tidak ada exception Java: tanyakan ke sistem (Android 11+) mengapa proses terakhir berhenti
        if (Build.VERSION.SDK_INT < 30 || seen == 0L) return null
        val x = c.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
        val crashed = x.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || x.reason == ApplicationExitInfo.REASON_CRASH ||
            x.reason == ApplicationExitInfo.REASON_SIGNALED || x.reason == ApplicationExitInfo.REASON_ANR
        return if (x.timestamp > seen && crashed) header() + "reason=${x.reason} status=${x.status}\n${x.description}" else null
    }
}
