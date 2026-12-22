package com.ian.touchtrail

import android.media.audiofx.Visualizer
import android.os.Looper
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Dijalankan lewat `app_process` dengan hak shell (bukan bagian dari proses aplikasi).
 * Mencetak "L b0 .. b7" (0..100) tiap 30 ms, atau "E pesan" bila gagal.
 * Berhenti sendiri saat aliran keluarannya ditutup.
 */
object LevelHelper {
    @JvmStatic
    fun main(args: Array<String>) {
        var v: Visualizer? = null
        try {
            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()
            val vis = Visualizer(0).also { v = it }
            vis.setEnabled(false)
            vis.setCaptureSize(Visualizer.getCaptureSizeRange()[1])
            val buf = ByteArray(vis.captureSize)
            vis.setEnabled(true)
            val edges = intArrayOf(1, 3, 6, 12, 24, 48, 96, 192, 384)
            while (!System.out.checkError()) {
                if (vis.getFft(buf) != Visualizer.SUCCESS) throw IllegalStateException("getFft gagal")
                val line = StringBuilder("L")
                for (b in 0 until MusicLevel.BANDS) {
                    var sum = 0f
                    var n = 0
                    var k = edges[b]
                    while (k < edges[b + 1] && 2 * k + 1 < buf.size) {
                        sum += hypot(buf[2 * k].toFloat(), buf[2 * k + 1].toFloat()); n++; k++
                    }
                    val x = if (n == 0) 0f else (ln(1f + sum / n) / ln(65f)).coerceIn(0f, 1f)
                    line.append(' ').append((x * 100).toInt())
                }
                println(line)
                Thread.sleep(30)
            }
        } catch (e: Throwable) {
            println("E ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { v?.release() } catch (_: Throwable) { }
        }
    }
}
