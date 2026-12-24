package com.ian.touchtrail

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Membaca sentuhan layar dari semua aplikasi lewat `getevent -l` (hak shell/root, lihat [Privileged]),
 * lalu menerjemahkannya ke koordinat piksel layar. Semua jari diikuti, masing-masing dengan id sendiri.
 *
 * [onTouch] dipanggil di thread utama dengan ACTION_DOWN / ACTION_MOVE / ACTION_UP / ACTION_CANCEL;
 * id -1 pada ACTION_CANCEL berarti semua jari.
 */
class TouchReader(
    private val ctx: Context,
    private val onTouch: (action: Int, id: Int, x: Float, y: Float) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private class Axis(val min: Int, val max: Int)

    /** Satu perangkat input beserta jangkauan koordinat mentahnya. */
    private class Info(val path: String) {
        var name = ""
        var direct = false
        var mtX: Axis? = null; var mtY: Axis? = null
        var lgX: Axis? = null; var lgY: Axis? = null
        val usable get() = (mtX != null && mtY != null) || (lgX != null && lgY != null)
    }

    private class Dev(val info: Info, val base: Int) {
        var slot = 0
        val tid = IntArray(MAX_SLOTS) { -1 }      // tracking id terbaru per slot, -1 = tidak menyentuh
        val shown = IntArray(MAX_SLOTS) { -1 }    // tracking id yang sudah dikirim DOWN
        val sx = IntArray(MAX_SLOTS)
        val sy = IntArray(MAX_SLOTS)
        val lastX = IntArray(MAX_SLOTS)
        val lastY = IntArray(MAX_SLOTS)
        var mtSeen = false
        var btn = false
        var btnSawUp = false                      // penanda baru saja menerima BTN_TOUCH UP
        var lgDown = false
        var lx = 0; var ly = 0

        fun resetSlots() {
            slot = 0
            tid.fill(-1)
            shown.fill(-1)
            btn = false
            btnSawUp = false
            lgDown = false
        }
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopped = false
    @Volatile private var proc: Process? = null
    private var thread: Thread? = null

    // ukuran dan rotasi layar, disegarkan tiap sentuhan baru
    private var sw = 1080f; private var sh = 2400f; private var rot = 0

    fun start() {
        stopped = false
        thread = Thread({ loop() }, "taptrail-reader").also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        stopped = true
        try { proc?.destroy() } catch (_: Throwable) { }
        thread?.interrupt()
    }

    private fun status(s: String) { main.post { onStatus(s) } }

    private fun loop() {
        var backoff = 1500L
        var devs: List<Info> = emptyList()
        var lost = ""
        while (!stopped) {
            if (devs.isEmpty()) devs = detect()
            if (devs.isEmpty()) {
                status("Layar sentuh tidak terbaca. $why $lost")
                if (!sleepMs(backoff)) return
                backoff = (backoff * 2).coerceAtMost(12000L)
                continue
            }
            val p = Privileged.start("getevent -l " + devs.joinToString(" ") { it.path } + " 2>&1")
            if (p == null) {
                status("Tidak bisa menjalankan getevent. ${Privileged.lastError} $lost")
                if (!sleepMs(backoff)) return
                backoff = (backoff * 2).coerceAtMost(12000L)
                continue
            }
            proc = p
            status("Aktif: membaca " + devs.joinToString { it.path.substringAfterLast('/') })
            val began = SystemClock.uptimeMillis()
            lastOther = ""
            val error = try { read(p, devs); "" } catch (t: Throwable) { t.toString() }
            main.post { onTouch(MotionEvent.ACTION_CANCEL, -1, 0f, 0f) }
            try { p.destroy() } catch (_: Throwable) { }
            if (!stopped) {
                val via = if (Privileged.shizukuGranted()) "Shizuku." else if (Adb.paired) "ADB." else "root."
                lost = "Terputus: $via $error $lastOther"
                status("$lost Mencoba lagi...")
                if (SystemClock.uptimeMillis() - began < 2000L) {
                    devs = emptyList()
                    backoff = (backoff * 2).coerceAtMost(12000L)
                } else backoff = 1500L
                if (!sleepMs(backoff)) return
            }
        }
    }

    private fun sleepMs(ms: Long): Boolean = try { Thread.sleep(ms); !stopped } catch (_: InterruptedException) { false }

    // ───── deteksi layar sentuh ─────

    private val axisRe = Regex("""(ABS_MT_POSITION_X|ABS_MT_POSITION_Y|ABS_X|ABS_Y)\s*:\s*value\s+-?\d+,\s*min\s+(-?\d+),\s*max\s+(-?\d+)""")

    private var why = ""

    private fun detect(): List<Info> {
        val text = Privileged.run("getevent -lp")
        if (text == null) {
            why = "getevent gagal dijalankan. ${Privileged.lastError}"
            return emptyList()
        }
        val all = ArrayList<Info>()
        var cur: Info? = null
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.startsWith("add device")) {
                cur = Info(t.substringAfter(':').trim()).also { all.add(it) }
                continue
            }
            val c = cur ?: continue
            if (t.startsWith("name:")) c.name = t.substringAfter(':').trim().trim('"')
            if (t.contains("INPUT_PROP_DIRECT")) c.direct = true
            val m = axisRe.find(t) ?: continue
            val ax = Axis(m.groupValues[2].toInt(), m.groupValues[3].toInt())
            when (m.groupValues[1]) {
                "ABS_MT_POSITION_X" -> c.mtX = ax
                "ABS_MT_POSITION_Y" -> c.mtY = ax
                "ABS_X" -> c.lgX = ax
                "ABS_Y" -> c.lgY = ax
            }
        }
        why = if (all.isEmpty()) "getevent tidak menampilkan perangkat apa pun."
            else "Tidak ada layar sentuh di antara: " + all.joinToString { it.name }
        val usable = all.filter { it.usable && it.path.startsWith("/dev/") }
        val direct = usable.filter { it.direct }
        if (direct.isNotEmpty()) return direct
        val skip = Regex("(?i)pen|stylus|mouse|touchpad|keyboard|uinput|virtual")
        return usable.filter { it.mtX != null && !skip.containsMatchIn(it.name) }
    }

    // ───── pembacaan getevent ─────

    private val lineRe = Regex("""^(?:\[\s*[\d.]+\]\s*)?(?:(/dev/\S+?):\s+)?(EV_[A-Z]+)\s+(\S+)\s+(\S+)\s*$""")

    private var lastOther = ""

    private fun read(p: Process, infos: List<Info>) {
        val byPath = infos.mapIndexed { i, info -> info.path to Dev(info, i * MAX_SLOTS) }.toMap()
        val single = if (infos.size == 1) byPath.values.first() else null
        val br = BufferedReader(InputStreamReader(p.inputStream), 8192)
        while (!stopped) {
            val line = br.readLine() ?: break
            val m = lineRe.find(line)
            if (m == null) { if (line.isNotBlank()) lastOther = line.take(120); continue }
            val dev = (m.groups[1]?.value?.let { byPath[it] }) ?: single ?: continue
            handle(dev, m.groupValues[2], m.groupValues[3], m.groupValues[4])
        }
    }

    private fun hex(s: String): Int = try {
        val clean = s.trim()
        if (clean == "-1" || clean.equals("ffffffff", ignoreCase = true)) -1
        else clean.toLong(16).toInt()
    } catch (_: Throwable) { 0 }

    private fun handle(d: Dev, type: String, code: String, value: String) {
        when (type) {
            "EV_ABS" -> when (code) {
                "ABS_MT_SLOT" -> d.slot = hex(value).coerceIn(0, MAX_SLOTS - 1)
                "ABS_MT_TRACKING_ID" -> {
                    d.mtSeen = true
                    d.tid[d.slot] = hex(value)
                }
                "ABS_MT_POSITION_X" -> d.sx[d.slot] = hex(value)
                "ABS_MT_POSITION_Y" -> d.sy[d.slot] = hex(value)
                "ABS_X" -> d.lx = hex(value)
                "ABS_Y" -> d.ly = hex(value)
            }
            "EV_KEY" -> if (code == "BTN_TOUCH") {
                val isDown = value == "DOWN" || value == "00000001"
                if (d.btn && !isDown) d.btnSawUp = true
                d.btn = isDown
            }
            "EV_SYN" -> when (code) {
                "SYN_DROPPED" -> {
                    // Buffer kernel sempat penuh / ada event terlewat saat multi-touch:
                    // bersihkan semua slot agar tidak ada tap-hold nyangkut selamanya.
                    d.resetSlots()
                    main.post { onTouch(MotionEvent.ACTION_CANCEL, -1, 0f, 0f) }
                }
                "SYN_REPORT" -> flush(d)
            }
        }
    }

    private fun flush(d: Dev) {
        if (d.mtSeen) {
            // Pengaman: jika kernel mengirim BTN_TOUCH UP (semua jari sudah lepas),
            // paksa lepas semua slot yang masih nyangkut.
            if (d.btnSawUp) {
                d.btnSawUp = false
                for (s in 0 until MAX_SLOTS) {
                    if (d.shown[s] != -1) {
                        emit(MotionEvent.ACTION_UP, d.base + s, d, d.lastX[s], d.lastY[s], true)
                    }
                    d.tid[s] = -1
                    d.shown[s] = -1
                }
                return
            }

            for (s in 0 until MAX_SLOTS) {
                val now = d.tid[s]
                val before = d.shown[s]
                val id = d.base + s
                // jari diangkat (atau slot langsung dipakai jari baru)
                if (before != -1 && before != now) emit(MotionEvent.ACTION_UP, id, d, d.lastX[s], d.lastY[s], true)
                if (now != -1 && before != now) {
                    refreshDisplay()
                    d.lastX[s] = d.sx[s]; d.lastY[s] = d.sy[s]
                    emit(MotionEvent.ACTION_DOWN, id, d, d.sx[s], d.sy[s], true)
                } else if (now != -1 && (d.sx[s] != d.lastX[s] || d.sy[s] != d.lastY[s])) {
                    d.lastX[s] = d.sx[s]; d.lastY[s] = d.sy[s]
                    emit(MotionEvent.ACTION_MOVE, id, d, d.sx[s], d.sy[s], true)
                }
                d.shown[s] = now
            }
        } else {
            val moved = d.lx != d.lastX[0] || d.ly != d.lastY[0]
            if (d.btn && !d.lgDown) {
                d.lgDown = true; refreshDisplay()
                d.lastX[0] = d.lx; d.lastY[0] = d.ly
                emit(MotionEvent.ACTION_DOWN, d.base, d, d.lx, d.ly, false)
            } else if (d.btn && moved) {
                d.lastX[0] = d.lx; d.lastY[0] = d.ly
                emit(MotionEvent.ACTION_MOVE, d.base, d, d.lx, d.ly, false)
            } else if (!d.btn && d.lgDown) {
                d.lgDown = false
                emit(MotionEvent.ACTION_UP, d.base, d, d.lastX[0], d.lastY[0], false)
            }
            d.btnSawUp = false
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshDisplay() {
        try {
            val dpy = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
            val dm = DisplayMetrics()
            dpy.getRealMetrics(dm)
            sw = dm.widthPixels.toFloat(); sh = dm.heightPixels.toFloat(); rot = dpy.rotation
        } catch (_: Throwable) { }
    }

    /** Koordinat mentah panel (orientasi alami) -> piksel layar sesuai rotasi saat ini. */
    private fun emit(action: Int, id: Int, d: Dev, rx: Int, ry: Int, mt: Boolean) {
        val ax = (if (mt) d.info.mtX else d.info.lgX) ?: return
        val ay = (if (mt) d.info.mtY else d.info.lgY) ?: return
        val nx = ((rx - ax.min).toFloat() / (ax.max - ax.min).coerceAtLeast(1)).coerceIn(0f, 1f)
        val ny = ((ry - ay.min).toFloat() / (ay.max - ay.min).coerceAtLeast(1)).coerceIn(0f, 1f)
        val x: Float; val y: Float
        when (rot) {
            1 -> { x = ny * sw; y = (1f - nx) * sh }
            2 -> { x = (1f - nx) * sw; y = (1f - ny) * sh }
            3 -> { x = (1f - ny) * sw; y = nx * sh }
            else -> { x = nx * sw; y = ny * sh }
        }
        main.post { onTouch(action, id, x, y) }
    }

    private companion object { const val MAX_SLOTS = 16 }
}
