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
import kotlin.math.pow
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
    private val peaks = FloatArray(BANDS)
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
    private var lastHash = 0
    private var changedAt = 0L
    private var gain = 1f

    // jalur cadangan: LevelHelper dengan hak shell (ADB bawaan)
    @Volatile private var remote: Process? = null
    @Volatile private var remoteRun = 0
    @Volatile private var remoteAt = 0L
    @Volatile private var remoteError = ""
    private var remoteStarting = false
    private var remoteTried = 0L

    var enabled = false
        set(v) { field = v; if (!v) release() }

    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun init(c: Context) {
        app = c.applicationContext
        enabled = Prefs.musicEq(c) && allowed(c)
    }

    /** 0..1, atau null bila mati, gagal, atau tidak ada suara (batang jadi titik). */
    fun level(band: Int): Float? {
        val x = measure(band) ?: return null
        // Visualizer bisa terus mengembalikan data terakhir setelah musik dijeda
        return if (musicActive(SystemClock.uptimeMillis())) x * gain else null
    }

    private fun musicActive(now: Long): Boolean {
        if (now - lastCheck >= 200L) {
            lastCheck = now
            val am = app?.getSystemService(AudioManager::class.java)
            playing = am?.isMusicActive == true
            if (am != null) {
                // data Visualizer dinormalisasi (tidak ikut volume), jadi volume media dikalikan di sini
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                gain = (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max).pow(0.7f)
            }
        }
        return playing
    }

    private fun measure(band: Int): Float? {
        if (!enabled) return null
        val now = SystemClock.uptimeMillis()
        lastUse = now
        val v = vis ?: (if (remoteFresh(now)) null else open(now))
        if (v == null) {
            startRemote(now)
            if (!remoteFresh(now)) return simple(band, now)
            return if (now - lastSound < 1500L) levels[band % BANDS] else null
        }
        if (now - lastPoll >= 30L) {
            lastPoll = now
            try { if (v.getFft(buf) == Visualizer.SUCCESS) { if (frozen(buf.contentHashCode(), now)) silence() else read(now) } } catch (_: Throwable) { release(); failedAt = now }
        }
        return if (now - lastSound < 1500L) levels[band % BANDS] else null
    }

    /** Cadangan bila Visualizer ditolak HP: hanya tahu ada musik atau tidak, geraknya tidak mengikuti irama. */
    private fun simple(band: Int, now: Long): Float? {
        return if (musicActive(now)) 0.25f + 0.7f * abs(sin((now % 100_000L) * 0.006f + band * 1.7f)) else null
    }

    /** Untuk ditampilkan di Pengaturan, supaya ketahuan bila HP tidak bisa membaca audio. */
    fun status(): String {
        if (!enabled) return L.t("Mati")
        level(0)
        return when {
            vis == null && !remoteFresh(SystemClock.uptimeMillis()) -> "${L.t("Irama tidak terbaca, memakai mode sederhana")} ($error) $remoteError"
            SystemClock.uptimeMillis() - lastSound < 1500L -> L.t("Musik terbaca")
            else -> L.t("Belum ada sinyal musik. Putar musik untuk mengetes.")
        }
    }

    private fun remoteFresh(now: Long) = remoteAt != 0L && now - remoteAt < 1000L

    private fun startRemote(now: Long) {
        if (remoteStarting || remote != null || (remoteTried != 0L && now - remoteTried < 10_000L)) return
        val apk = app?.applicationInfo?.sourceDir ?: return
        remoteStarting = true
        watchIdle()
        remoteTried = now
        val run = ++remoteRun
        Thread {
            var p: Process? = null
            try {
                p = Privileged.start("CLASSPATH='$apk' app_process /system/bin ${LevelHelper::class.java.name} 2>&1")
                if (p == null) remoteError = Privileged.lastError
                if (p != null && run == remoteRun) {
                    remote = p
                    val reader = p.inputStream.bufferedReader()
                    while (run == remoteRun) {
                        val line = reader.readLine() ?: break
                        if (line.startsWith("L ")) onRemote(run, line) else remoteError = line
                    }
                }
            } catch (t: Throwable) {
                remoteError = t.message ?: t.javaClass.simpleName
            } finally {
                try { p?.destroy() } catch (_: Throwable) { }
                main.post { if (run == remoteRun) { remote = null; remoteStarting = false } }
            }
        }.start()
    }

    private fun onRemote(run: Int, line: String) {
        val x = line.split(' ').drop(1).mapNotNull { it.toIntOrNull() }
        if (x.size != BANDS) return
        main.post {
            if (run != remoteRun) return@post
            val now = SystemClock.uptimeMillis()
            remoteAt = now
            if (frozen(line.hashCode(), now)) { silence(); return@post }
            for (b in 0 until BANDS) smooth(b, x[b] / 100f, now)
        }
    }

    private fun stopRemote() {
        remoteRun++
        val p = remote
        remote = null
        remoteStarting = false
        remoteAt = 0L
        remoteTried = 0L
        // menutup aliran ADB adalah I/O jaringan, jangan di thread utama
        if (p != null) Thread { try { p.destroy() } catch (_: Throwable) { } }.start()
    }

    private fun smooth(b: Int, x: Float, now: Long) {
        // tiap band dibandingkan dengan puncaknya sendiri, supaya treble tidak selalu kalah dari bass
        peaks[b] = maxOf(x, peaks[b] * 0.995f, 0.25f)
        val r = x / peaks[b]
        val y = r * r
        // naik cepat, turun pelan
        levels[b] = if (y > levels[b]) y else levels[b] * 0.8f + y * 0.2f
        if (x > 0.15f) lastSound = now
    }

    /** true bila data sama persis selama 300 ms: audio tidak lagi mengalir. */
    private fun frozen(hash: Int, now: Long): Boolean {
        if (hash != lastHash) { lastHash = hash; changedAt = now }
        return now - changedAt > 300L
    }

    private fun silence() {
        levels.fill(0f)
        lastSound = 0L
    }

    private fun watchIdle() {
        main.removeCallbacks(idle)
        main.postDelayed(idle, 3000L)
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
            smooth(b, x, now)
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
        stopRemote()
        try { vis?.release() } catch (_: Throwable) { }
        vis = null
        levels.fill(0f)
        lastSound = 0L
    }
}
