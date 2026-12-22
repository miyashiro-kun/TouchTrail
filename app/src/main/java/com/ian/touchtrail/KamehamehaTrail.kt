package com.ian.touchtrail

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kamehameha: bola energi di pangkal dan di ujung jari, dihubungkan sinar mengikuti goresan, dililit dua petir.
 * Serabut tiap bola berawal dari sisi luarnya lalu menyapu ke arah sinar. Saat jari diangkat, pangkal melesat
 * menyusul ujung sambil memudar. Sinar hanya memuat goresan [WINDOW_MS] terakhir, jadi jari yang diam
 * menyisakan satu bola yang "mengisi tenaga".
 */
class KamehamehaTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L

    private companion object {
        const val WINDOW_MS = 900L
        const val BLUE = 0xFFA8D4F5.toInt()
        const val CORE = 0xFFE4ECF5.toInt()
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Gradasi radius 1, digambar dengan skala kanvas. */
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x90A8D4F5.toInt(), 0x40A8D4F5, 0x00A8D4F5),
            floatArrayOf(0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
    }
    private val ball = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(CORE, CORE, BLUE),
            floatArrayOf(0f, 0.68f, 1f), Shader.TileMode.CLAMP)
    }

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
                beam(c, from, a)
                lightning(c, from, time, 0f, a)
                lightning(c, from, time, 3.14159f, a)
                val j = min(from + 4, count - 1)
                orb(c, tx, ty, atan2(ty - py[j], tx - px[j]), 24f * d, 0.45f, time, 7f, a)
            }
            val i = max(from, count - 6)
            val ang = if (hypot(hx - px[i], hy - py[i]) > d) atan2(hy - py[i], hx - px[i]) else -1.5707964f
            orb(c, hx, hy, ang, 22f * d, 1f, time, 1f, a)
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

    private fun beam(c: Canvas, from: Int, a: Float) {
        path.reset()
        path.moveTo(px[from], py[from])
        for (i in from + 1 until count) path.lineTo(px[i], py[i])
        stroke(c, 30f, BLUE, 0.10f * a)
        stroke(c, 18f, BLUE, 0.22f * a)
        stroke(c, 11f, BLUE, a)
        stroke(c, 7f, CORE, a)
        stroke(c, 1.2f, BLUE, 0.8f * a)          // serat tipis di tengah
    }

    private fun stroke(c: Canvas, w: Float, color: Int, a: Float) {
        line.strokeWidth = w * d
        line.color = withAlpha(color, a)
        c.drawPath(path, line)
    }

    /** Pita petir bergerigi yang melilit sinar. */
    private fun lightning(c: Canvas, from: Int, time: Float, phase: Float, a: Float) {
        val frame = floor(time * 14f)
        var lx = px[from]; var ly = py[from]
        for (i in from + 1 until count) {
            val j = max(i - 1, 0)
            val k = min(i + 1, count - 1)
            val dx = px[k] - px[j]; val dy = py[k] - py[j]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            // meruncing di dekat kedua bola
            val env = (min(i - from, count - 1 - i) / 6f).coerceIn(0f, 1f)
            val jag = (hash(i * 3.1f + frame * 7.7f + phase) - 0.5f) * 9f
            val off = (sin(i * 0.33f - time * 11f + phase) * 14f + jag) * env * d
            val x = px[i] - dy / len * off
            val y = py[i] + dx / len * off
            val w = (0.6f + 3.4f * hash(i * 0.71f + frame + phase)) * env + 0.4f
            line.strokeWidth = w * d
            line.color = withAlpha(BLUE, 0.95f * a)
            c.drawLine(lx, ly, x, y, line)
            lx = x; ly = y
        }
    }

    /**
     * Bola energi radius [r] di ([x], [y]). Sisi luarnya menghadap [ang]; [wild] mengatur panjang serabut
     * (1 = bola depan, kecil = bola pangkal).
     */
    private fun orb(c: Canvas, x: Float, y: Float, ang: Float, r: Float, wild: Float, time: Float, seed: Float, a: Float) {
        val frame = floor(time * 14f)
        val pulse = 1f + 0.035f * sin(time * 22f + seed)
        c.save()
        c.translate(x, y)
        c.rotate(ang * 57.29578f)          // sumbu +x = sisi luar

        c.save()
        c.scale(r * 2.1f * pulse, r * 2.1f * pulse)
        halo.alpha = (255f * a).toInt()
        c.drawCircle(0f, 0f, 1f, halo)
        c.restore()

        c.save()
        c.scale(r * pulse, r * pulse)
        ball.alpha = (255f * a).toInt()
        c.drawCircle(0f, 0f, 1f, ball)
        c.restore()

        // corak biru di permukaan, mengalir dari sisi luar
        fill.color = withAlpha(BLUE, 0.9f * a)
        for (i in 0 until 7) {
            val v = (i - 3) / 3.6f
            val len = r * (0.35f + 0.6f * hash(seed + i + frame * 1.3f))
            val x0 = r * sqrt(1f - v * v) * 0.97f
            c.drawOval(x0 - len, v * r - r * 0.05f, x0, v * r + r * 0.05f, fill)
        }

        // serabut meruncing yang melengkung ke belakang, di kedua sisi
        for (i in 0 until 14) {
            val side = if (i % 2 == 0) 1f else -1f
            val k = (i / 2) / 6f                                   // 0 = dekat sumbu, 1 = paling melebar
            val h = r * (0.55f + 1.35f * k * (0.4f + 0.6f * wild)) * side
            val jitter = 0.75f + 0.5f * hash(seed * 5f + i + frame * 2.1f)
            val back = r * (0.6f + (1.9f - 0.7f * k) * wild) * jitter
            val sx = r * (1.04f - 0.12f * k)
            val sy = side * r * 0.08f * (1f + 4f * k)
            val ex = sx - back
            val ey = h * (0.75f + 0.25f * jitter)
            val t = r * (0.05f + 0.07f * hash(seed + i * 9f)) * side
            val mx = sx - back * 0.2f
            path.reset()
            path.moveTo(sx, sy)
            path.quadTo(mx, h + t, ex, ey)
            path.quadTo(mx, h - t, sx, sy)
            path.close()
            fill.color = withAlpha(if (i % 5 == 2) CORE else BLUE, a)
            c.drawPath(path, fill)
        }
        c.restore()
    }
}
