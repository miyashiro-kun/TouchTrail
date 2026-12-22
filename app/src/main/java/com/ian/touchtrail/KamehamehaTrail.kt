package com.ian.touchtrail

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kamehameha bergaya cel shading: nyala api berujung bulat halus, kecil di pangkal dan besar di ujung jari, dihubungkan sinar
 * mengikuti goresan, dililit dua pita spiral, dengan petir kecil dan butiran cahaya. Saat jari diangkat, pangkal melesat
 * menyusul ujung sambil memudar. Sinar hanya memuat goresan [WINDOW_MS] terakhir, jadi jari yang diam
 * menyisakan satu bola yang "mengisi tenaga".
 */
class KamehamehaTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L

    private companion object {
        const val WINDOW_MS = 900L
        // palet cel shading: empat nada datar, dari luar ke inti
        const val DEEP = 0xFF1A4BDB.toInt()
        const val BLUE = 0xFF2A7BFF.toInt()
        const val CYAN = 0xFF66E0FF.toInt()
        const val CORE = 0xFFFFFFFF.toInt()
        const val NOSE = 1.05f         // tonjolan ujung depan
        val BURST = intArrayOf(DEEP, BLUE, CYAN, CORE)
        val SCALE = floatArrayOf(1f, 0.8f, 0.62f, 0.45f)
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Pendar luar (radius 1, digambar dengan skala kanvas). */
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x802A7BFF.toInt(), 0x302A7BFF, 0x002A7BFF),
            floatArrayOf(0.3f, 0.65f, 1f), Shader.TileMode.CLAMP)
    }
    private val edge = FloatArray(1600)

    // titik sinar berjarak sama (dipakai ulang tiap frame)
    private val cap = 400
    private val px = FloatArray(cap)
    private val py = FloatArray(cap)
    private var count = 0

    private fun hash(v: Float): Float { val s = sin(v * 12.9898f) * 43758.547f; return s - floor(s) }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val f = fade(now)
        if (f <= 0f) return
        val time = (now % 100_000L) / 1000f
        for (s in strokes) {
            val last = s.pts.lastOrNull() ?: continue
            if (s.done && releasedAt < 0L && now - last.t > WINDOW_MS) continue
            sample(s, if (releasedAt >= 0L) releasedAt else now)
            // setelah dilepas, pangkal menyusul ujung
            val from = ((count - 1) * (1f - f)).toInt().coerceIn(0, count - 1)
            val a = sqrt(f)
            val n = count - from
            val hx = px[count - 1]; val hy = py[count - 1]
            val tx = px[from]; val ty = py[from]
            val long = n > 1 && (count - 1 - from) * 6f * d > 40f * d
            if (long) {
                // pita belakang dulu, lalu sinar, lalu pita depan, supaya terlihat melilit
                ribbon(c, from, time, 3.14159f, DEEP, a)
                beam(c, from, time, a)
                ribbon(c, from, time, 0f, BLUE, a)
                sparks(c, from, time, a)
                val j = min(from + 4, count - 1)
                burst(c, tx, ty, atan2(ty - py[j], tx - px[j]), 22f * d, time, 7f, a)     // pangkal: kecil
            }
            val i = max(from, count - 6)
            val ang = if (hypot(hx - px[i], hy - py[i]) > d) atan2(hy - py[i], hx - px[i]) else -1.5707964f
            burst(c, hx, hy, ang, 36f * d, time, 1f, a)                                   // ujung: besar
        }
    }

    /** Ambil ulang goresan tiap 6 dp (hanya bagian yang masih muda), lalu haluskan. Indeks 0 = pangkal. */
    private fun sample(s: Stroke, now: Long) {
        val p = s.pts
        var first = p.size - 1
        while (first > 0 && now - p[first - 1].t <= WINDOW_MS) first--
        val step = 6f * d
        var x = p[p.size - 1].x
        var y = p[p.size - 1].y
        px[0] = x; py[0] = y; count = 1
        var i = p.size - 2
        while (i >= first && count < cap) {
            val q = p[i]
            var dist = hypot(q.x - x, q.y - y)
            while (dist >= step && count < cap) {
                x += (q.x - x) / dist * step
                y += (q.y - y) / dist * step
                px[count] = x; py[count] = y; count++
                dist -= step
            }
            i--
        }
        // dibalik supaya pangkal di depan
        var l = 0; var r = count - 1
        while (l < r) {
            var t = px[l]; px[l] = px[r]; px[r] = t
            t = py[l]; py[l] = py[r]; py[r] = t
            l++; r--
        }
        repeat(3) {
            for (k in 1 until count - 1) {
                px[k] = (px[k - 1] + px[k] * 2f + px[k + 1]) / 4f
                py[k] = (py[k - 1] + py[k] * 2f + py[k + 1]) / 4f
            }
        }
    }

    /**
     * Pita terisi sepanjang sinar. Tiap titik diberi geseran tengah [off] dan setengah lebar [half] (px);
     * argumennya indeks titik.
     */
    private inline fun band(c: Canvas, from: Int, color: Int, a: Float, off: (Int) -> Float, half: (Int) -> Float) {
        var m = 0
        for (i in from until count) {
            val j = max(i - 1, 0)
            val k = min(i + 1, count - 1)
            val dx = px[k] - px[j]; val dy = py[k] - py[j]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            val nx = -dy / len; val ny = dx / len
            val o = off(i); val h = half(i)
            edge[m * 4] = px[i] + nx * (o + h); edge[m * 4 + 1] = py[i] + ny * (o + h)
            edge[m * 4 + 2] = px[i] + nx * (o - h); edge[m * 4 + 3] = py[i] + ny * (o - h)
            m++
        }
        path.reset()
        path.moveTo(edge[0], edge[1])
        for (q in 1 until m) path.lineTo(edge[q * 4], edge[q * 4 + 1])
        for (q in m - 1 downTo 0) path.lineTo(edge[q * 4 + 2], edge[q * 4 + 3])
        path.close()
        fill.color = withAlpha(color, a)
        c.drawPath(path, fill)
    }

    private fun beam(c: Canvas, from: Int, time: Float, a: Float) {
        val frame = floor(time * 14f)
        path.reset()
        path.moveTo(px[from], py[from])
        for (i in from + 1 until count) path.lineTo(px[i], py[i])
        line.strokeWidth = 36f * d; line.color = withAlpha(BLUE, 0.22f * a)
        c.drawPath(path, line)
        // tepi tiap lapisan bergerigi dan berubah per frame
        val widths = floatArrayOf(12f, 9.5f, 6.5f)
        val colors = intArrayOf(BLUE, CYAN, CORE)
        for (l in 0..2) band(c, from, colors[l], a, { 0f },
            { i -> (widths[l] + (hash(i * 1.7f + frame * 5.3f + l) - 0.5f) * 5f) * d })
        // lidah biru yang mengalir di dalam sinar
        line.strokeWidth = 2f * d; line.color = withAlpha(CYAN, a)
        for (i in from until count - 4) {
            val flow = i - (time * 40f).toInt()
            if (Math.floorMod(flow, 9) != 0) continue
            val v = (hash(flow * 0.37f) - 0.5f) * 9f * d
            c.drawLine(px[i], py[i] + v, px[i + 3], py[i + 3] + v * 0.4f, line)
        }
    }

    /** Pita spiral lebar; lebarnya mengecil saat "berputar ke samping". */
    private fun ribbon(c: Canvas, from: Int, time: Float, phase: Float, color: Int, a: Float) {
        val span = (count - 1 - from).coerceAtLeast(1)
        fun env(i: Int) = (min(i - from, count - 1 - i) / min(8f, span / 2f)).coerceIn(0f, 1f)
        fun angle(i: Int) = i * 0.24f - time * 10f + phase
        band(c, from, color, a, { i -> sin(angle(i)) * 25f * d * env(i) },
            { i -> (1f + 6f * abs(cos(angle(i) * 0.5f + 0.6f))) * env(i) * d })
        // garis terang di tengah pita: nada kedua cel shading
        band(c, from, if (color == DEEP) BLUE else CYAN, a, { i -> sin(angle(i)) * 25f * d * env(i) },
            { i -> 1.8f * abs(cos(angle(i) * 0.5f + 0.6f)) * env(i) * d })
    }

    /** Petir zigzag kecil dan butiran cahaya di sekitar sinar. */
    private fun sparks(c: Canvas, from: Int, time: Float, a: Float) {
        val frame = floor(time * 14f)
        line.strokeWidth = 1.3f * d
        for (i in from + 2 until count - 3) {
            val r = hash(i * 7.31f + frame * 3.17f)
            if (r > 0.12f) continue
            val side = if (r > 0.06f) 1f else -1f
            var x = px[i]
            var y = py[i] + side * (17f + 130f * (r % 0.06f)) * d
            line.color = withAlpha(CYAN, a)
            for (v in 1..4) {
                val nx = x + (hash(r * 50f + v) - 0.3f) * 9f * d
                val ny = y + (hash(r * 90f + v) - 0.5f) * 12f * d
                c.drawLine(x, y, nx, ny, line)
                x = nx; y = ny
            }
        }
        fill.color = withAlpha(CORE, a)
        for (i in from until count step 2) {
            val life = hash(i * 0.91f) + time * 2.2f
            val p = life - floor(life)
            val v = (hash(i * 4.7f + floor(life)) - 0.5f) * 70f * d
            c.drawCircle(px[i], py[i] + v, 1.6f * d * (1f - p), fill)
        }
    }

    /**
     * Nyala energi radius [r] di ([x], [y]), sisi luarnya menghadap [ang].
     */
    private fun burst(c: Canvas, x: Float, y: Float, ang: Float, r: Float, time: Float, seed: Float, a: Float) {
        c.save()
        c.translate(x, y)
        c.rotate(ang * 57.29578f)          // sumbu +x = sisi luar

        c.save()
        c.scale(r * 2.6f, r * 2.6f)
        halo.alpha = (255f * a).toInt()
        c.drawCircle(0f, 0f, 1f, halo)
        c.restore()

        // empat lapis warna datar: depan bulat halus, lidah api menjilat ke belakang
        val pulse = 1f + 0.035f * sin(time * 22f + seed)
        for (l in BURST.indices) {
            val k = r * SCALE[l] * pulse
            c.save()
            c.translate((r * pulse - k) * NOSE, 0f)      // semua lapis menempel di sisi depan
            flames(k, seed + l * 13f, time)
            fill.color = withAlpha(BURST[l], a)
            c.drawPath(path, fill)
            c.restore()
        }
        c.restore()
    }

    /**
     * Siluet api: setengah lingkaran mulus di depan (+x), lidah api melengkung ke belakang. Sisi atas dan bawah
     * memakai angka acak berbeda sehingga tidak simetris, dan tiap lidah bergoyang sendiri-sendiri.
     */
    private fun flames(r: Float, seed: Float, time: Float) {
        val n = 4
        val half = r * 0.92f
        fun vx(i: Int) = -r * 1.1f * i / n
        fun vy(i: Int) = half * (1f - 0.55f * (i.toFloat() / n) * (i.toFloat() / n))
        path.reset()
        path.moveTo(0f, -half)
        for (side in intArrayOf(-1, 1)) {
            for (q in 0 until n) {
                val i = if (side < 0) q else n - 1 - q       // atas: depan ke belakang; bawah: sebaliknya
                val h = hash(seed + i * 5.3f + side * 2.7f)
                val phase = h * 6.2831855f
                val len = r * (0.45f + 1.3f * h) * (1f + 0.22f * sin(time * 11f + phase))
                val alpha = 0.06f + 0.26f * hash(seed * 1.9f + i * 3.1f + side)
                val wave = sin(time * 9f + phase * 2f) * 0.1f * r
                val x0 = vx(i); val y0 = side * vy(i)         // lembah depan
                val x1 = vx(i + 1); val y1 = side * vy(i + 1) // lembah belakang
                val tx = (x0 + x1) / 2f - len * cos(alpha)
                val ty = (y0 + y1) / 2f + side * (len * sin(alpha) + wave)
                val ax = x0 - 0.1f * len; val ay = y0 + side * 0.24f * len     // perut luar lidah
                val bx = tx + 0.45f * len; val by = ty + side * 0.04f * len
                val cx = tx + 0.4f * len; val cy = ty - side * 0.14f * len     // lekuk dalam
                val ex = x1 - 0.05f * len; val ey = y1 + side * 0.09f * len
                if (side < 0) {
                    path.cubicTo(ax, ay, bx, by, tx, ty)
                    path.cubicTo(cx, cy, ex, ey, x1, y1)
                } else {
                    path.cubicTo(ex, ey, cx, cy, tx, ty)
                    path.cubicTo(bx, by, ax, ay, x0, y0)
                }
            }
            if (side < 0) {
                // lidah ekor di tengah, meliuk
                val tail = r * (1.9f + 0.6f * hash(seed))
                val sway = sin(time * 8f + seed) * 0.28f * r
                path.cubicTo(-r * 1.6f, -r * 0.5f, -tail * 0.8f, sway - r * 0.1f, -tail, sway)
                path.cubicTo(-tail * 0.75f, sway + r * 0.25f, -r * 1.5f, r * 0.2f, vx(n), vy(n))
            }
        }
        path.arcTo(-r * NOSE, -half, r * NOSE, half, 90f, -180f, false)
        path.close()
    }
}
