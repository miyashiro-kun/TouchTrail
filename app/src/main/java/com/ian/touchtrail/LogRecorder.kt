package com.ian.touchtrail

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Merekam logcat milik aplikasi ini ke berkas (maks. sekitar 400 KB). Tidak membaca log aplikasi lain. */
object LogRecorder {
    const val TAG = "TouchTrail"
    private const val MAX = 200_000L
    private var proc: Process? = null

    private fun file(c: Context) = File(c.filesDir, "log.txt")
    private fun old(c: Context) = File(c.filesDir, "log.old.txt")
    private fun sp(c: Context) = c.getSharedPreferences("log", Context.MODE_PRIVATE)

    fun enabled(c: Context) = sp(c).getBoolean("on", false)

    fun setEnabled(c: Context, on: Boolean) {
        sp(c).edit().putBoolean("on", on).apply()
        if (on) start(c) else stop()
    }

    @Synchronized
    fun write(c: Context, text: String) {
        try {
            val f = file(c)
            if (f.length() > MAX) { old(c).delete(); f.renameTo(old(c)) }
            file(c).appendText(text + "\n")
        } catch (_: Throwable) { }
    }

    fun start(c: Context) {
        if (!enabled(c) || proc != null) return
        val app = c.applicationContext
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        write(app, "\n=== $time | versi ${BuildConfig.VERSION_NAME} | Android ${Build.VERSION.RELEASE} | ${Build.MANUFACTURER} ${Build.MODEL} ===")
        // alasan proses sebelumnya berhenti (termasuk bila dimatikan sistem tanpa exception)
        if (Build.VERSION.SDK_INT >= 30) app.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()
            ?.let { write(app, "Proses sebelumnya berhenti: reason=${it.reason} status=${it.status} ${it.description ?: ""}") }
        try {
            val p = ProcessBuilder("logcat", "-v", "time", "-T", "1").redirectErrorStream(true).start()
            proc = p
            Thread {
                try { p.inputStream.bufferedReader().forEachLine { write(app, it) } } catch (_: Throwable) { }
            }.apply { isDaemon = true }.start()
        } catch (e: Throwable) { write(app, "logcat gagal: $e") }
        Log.i(TAG, "Rekaman log dimulai")
    }

    private fun stop() {
        try { proc?.destroy() } catch (_: Throwable) { }
        proc = null
    }

    /** Bagian terakhir log, cukup kecil untuk disalin atau dibagikan. */
    @Synchronized
    fun read(c: Context): String =
        listOf(old(c), file(c)).filter { it.exists() }.joinToString("") { it.readText() }.takeLast(60_000)

    @Synchronized
    fun clear(c: Context) { file(c).delete(); old(c).delete() }
}
