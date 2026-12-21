package com.ian.touchtrail

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * Android tidak mengizinkan aplikasi biasa membaca sentuhan di aplikasi lain. Satu-satunya jalan tanpa
 * mengubah sistem adalah membaca /dev/input lewat `getevent`, dan itu butuh hak shell atau root:
 *  - Shizuku (hak shell, tanpa root; dijalankan lewat Wireless debugging atau adb), atau
 *  - root (su).
 */
object Privileged {

    /** Penyebab kegagalan terakhir, ditampilkan di status. */
    @Volatile var lastError = ""

    fun shizukuRunning(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }

    fun shizukuGranted(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    /** Jalankan [cmd]. Urutan: Shizuku, ADB bawaan, lalu su. Null bila tidak ada yang tersedia. */
    fun start(cmd: String): Process? {
        if (shizukuGranted()) {
            try {
                // newProcess bersifat private di Shizuku API 13+, tetapi masih bisa dipanggil lewat refleksi.
                val m = Shizuku::class.java.getDeclaredMethod(
                    "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
                )
                m.isAccessible = true
                val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as? Process
                if (p != null) return p
            } catch (t: Throwable) { lastError = "Shizuku: ${t.cause ?: t}" }
        }
        Adb.shell(cmd)?.let { return it }
        return try { Runtime.getRuntime().exec(arrayOf("su", "-c", cmd)) } catch (_: Throwable) { null }
    }

    /** Jalankan [cmd], tunggu selesai, kembalikan stdout. Panggil dari thread latar. */
    fun run(cmd: String): String? {
        val p = start("$cmd 2>/dev/null") ?: return null
        return try {
            val out = p.inputStream.bufferedReader().readText()
            // Jangan pakai waitFor(timeout): pada proses Shizuku ia bisa melempar exception
            // bila proses belum benar-benar selesai, sehingga output yang sudah terbaca ikut terbuang.
            try { p.waitFor() } catch (_: Throwable) { }
            out
        } catch (t: Throwable) {
            lastError = t.toString(); null
        } finally { try { p.destroy() } catch (_: Throwable) { } }
    }

    /** Panggil dari thread latar. */
    fun rootAvailable(): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(6, TimeUnit.SECONDS)
        out.contains("uid=0")
    } catch (_: Throwable) { false }
}
