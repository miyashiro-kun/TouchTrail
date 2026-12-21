package com.ian.touchtrail

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/**
 * Level musik yang sedang diputar, per pita frekuensi, untuk Equalizer Trail. Membaca campuran keluaran audio
 * (bukan mikrofon). Menyala saat dipakai menggambar, lalu dilepas sendiri setelah menganggur.
 * Hanya dipanggil dari thread utama.
 */
object MusicLevel {
    const val BANDS = 8
    private val edges = intArrayOf(1, 3, 6, 12, 24, 48, 96, 192, 384)
    private val main = Handler(Looper.getMainLooper())
    private val levels = FloatArray(BANDS)
    private var buf = ByteArray(0)
    private var vis: Visualizer? = null
    private var app: Context? = null
    private var lastUse = 0L
    private var lastPoll = 0L
    private var lastSound = 0L
    private var failedAt = 0L
    private var error = ""
    private var playing = false
    private var lastCheck = 0L

    var enabled = false
        set(v) { field = v; if (!v) release() }

    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun init(c: Context) {
        app = c.applicationContext
        enabled = Prefs.musicEq(c) && allowed(c)
    }

    /** 0..1, atau null bila mati, gagal, atau tidak ada suara (trail memakai animasi biasa). */
    fun level(band: Int): Float? {
        if (!enabled) return null
        val now = SystemClock.uptimeMillis()
        lastUse = now
        val v = vis ?: open(now) ?: return simple(band, now)
        if (now - lastPoll >= 30L) {
            lastPoll = now
            try { if (v.getFft(buf) == Visualizer.SUCCESS) read(now) } catch (_: Throwable) { release(); failedAt = now }
        }
        return if (now - lastSound < 1500L) levels[band % BANDS] else null
    }

    /** Cadangan bila Visualizer ditolak HP: hanya tahu ada musik atau tidak, geraknya tidak mengikuti irama. */
    private fun simple(band: Int, now: Long): Float? {
        if (now - lastCheck >= 200L) {
            lastCheck = now
            playing = app?.getSystemService(AudioManager::class.java)?.isMusicActive == true
        }
        return if (playing) 0.25f + 0.7f * abs(sin((now % 100_000L) * 0.006f + band * 1.7f)) else null
    }

    /** Untuk ditampilkan di Pengaturan, supaya ketahuan bila HP tidak bisa membaca audio. */
    fun status(): String {
        if (!enabled) return L.t("Mati")
        level(0)
        return when {
            vis == null -> "${L.t("Irama tidak terbaca, memakai mode sederhana")} ($error)"
            SystemClock.uptimeMillis() - lastSound < 1500L -> L.t("Musik terbaca")
            else -> L.t("Belum ada sinyal musik. Putar musik untuk mengetes.")
        }
    }

    private fun read(now: Long) {
        for (b in 0 until BANDS) {
            var sum = 0f
            var n = 0
            var k = edges[b]
            while (k < edges[b + 1] && 2 * k + 1 < buf.size) {
                sum += hypot(buf[2 * k].toFloat(), buf[2 * k + 1].toFloat()); n++; k++
            }
            val x = if (n == 0) 0f else (ln(1f + sum / n) / ln(65f)).coerceIn(0f, 1f)
            // naik cepat, turun pelan
            levels[b] = if (x > levels[b]) x else levels[b] * 0.8f + x * 0.2f
            if (x > 0.15f) lastSound = now
        }
    }

    private fun open(now: Long): Visualizer? {
        if (failedAt != 0L && now - failedAt < 5000L) return null
        var v: Visualizer? = null
        return try {
            v = Visualizer(0)
            v.setEnabled(false)
            v.setCaptureSize(Visualizer.getCaptureSizeRange()[1])
            buf = ByteArray(v.captureSize)
            v.setEnabled(true)
            vis = v
            main.removeCallbacks(idle)
            main.postDelayed(idle, 3000L)
            v
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
            try { v?.release() } catch (_: Throwable) { }
            failedAt = now
            null
        }
    }

    private val idle: Runnable = object : Runnable {
        override fun run() {
            if (SystemClock.uptimeMillis() - lastUse > 3000L) release() else main.postDelayed(this, 3000L)
        }
    }

    private fun release() {
        main.removeCallbacks(idle)
        try { vis?.release() } catch (_: Throwable) { }
        vis = null
        levels.fill(0f)
        lastSound = 0L
    }
}
