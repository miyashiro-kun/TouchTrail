package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

object Lv999Assets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }
    val digits: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_0), load(R.drawable.lv999_1), load(R.drawable.lv999_2))
    }
    val blades: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_blade0), load(R.drawable.lv999_blade1), load(R.drawable.lv999_blade2))
    }
    val glows: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_glow0), load(R.drawable.lv999_glow1), load(R.drawable.lv999_glow2))
    }
}

/** Tap: "999" muncul kiri-tengah-kanan, berkedip sambil naik. Tahan/geser: sayap di jari dengan light trail. */
class Lv999Trail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private class Ghost(val x: Float, val y: Float, val t: Long)
    private class Cube(val x: Float, val y: Float, val vx: Float, val vy: Float,
                       val size: Float, val phase: Float, val u: Float, val born: Long)
    private val history = ArrayDeque<Ghost>()
    private val cubes = ArrayList<Cube>()
    private val corner = FloatArray(16)
    private var lastSpawn = 0L

    private class Pop(val x: Float, val y: Float) { var born = -1L }
    private val pops = ArrayList<Pop>()

    private var downAt = 0L
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var holding = false
    private var shownAt = -1L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val flash = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(-1, PorterDuff.Mode.SRC_ATOP)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            downAt = SystemClock.uptimeMillis(); downX = x; downY = y
            moved = false; holding = true; shownAt = -1L
        } else if (hypot(x - downX, y - downY) > 14f * d) moved = true
    }

    override fun onEnd() {
        if (holding && !moved && shownAt < 0L && SystemClock.uptimeMillis() - downAt < HOLD_MS) {
            pops.add(Pop(downX, downY))
            if (pops.size > 6) pops.removeAt(0)
        }
        holding = false
    }

    override fun hasLive() = pops.isNotEmpty() || cubes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        drawWings(c, now)
        val it = pops.iterator()
        while (it.hasNext()) {
            val p = it.next()
            if (p.born < 0L) p.born = now
            val age = (now - p.born).toFloat()
            if (age >= LIFE) it.remove() else drawPop(c, p, age)
        }
    }

    private fun drawWings(c: Canvas, now: Long) {
        drawCubes(c, now)
        val head = strokes.lastOrNull()?.pts?.lastOrNull() ?: return
        if (shownAt < 0L) {
            if (!holding || (!moved && SystemClock.uptimeMillis() - downAt < HOLD_MS)) return
            shownAt = now; history.clear(); lastSpawn = now
        }
        val age = (now - shownAt).toFloat()
        val k = (age / 220f).coerceIn(0f, 1f)
        val pop = 1f + 2.2f * (k - 1f).pow(3) + 1.2f * (k - 1f).pow(2)
        val alpha = fade(now) * min(1f, k * 2f)
        val s = 240f * d * pop / SRC_W

        // jejak: seluruh bagian sayap yang bercahaya tertinggal di lintasan jari
        history.addLast(Ghost(head.x, head.y, now))
        while (history.isNotEmpty() && now - history.first().t > TRAIL_MS) history.removeFirst()
        var lx = head.x
        var ly = head.y
        for (i in history.indices.reversed()) {
            val g = history[i]
            if (hypot(g.x - lx, g.y - ly) < 16f * d) continue
            lx = g.x; ly = g.y
            val q = 1f - (now - g.t) / TRAIL_MS
            drawWing(c, g.x, g.y, s, age, 0.45f * q * alpha, false)
        }
        drawWing(c, head.x, head.y, s, age, alpha, true)

        // kubus baru lahir di bilah, lalu terdorong menjauhi pusat sayap
        if (holding && now - lastSpawn >= 45L && cubes.size < MAX_CUBES) {
            lastSpawn = now
            repeat(2) { spawnCube(head.x, head.y, s, age, now) }
        }
    }

    /** Sudut putar bilah (derajat): dari pose netral turun ke bawah, sedikit melewati lalu diam. */
    private fun angle(i: Int, age: Float): Float {
        val k = ((age - 120f - i * 70f) / 420f).coerceIn(0f, 1f)
        val e = 1f + 2.7f * (k - 1f).pow(3) + 1.7f * (k - 1f).pow(2)
        return SWING[i] * e + 1.2f * sin(age / 420f + i) * k
    }

    private fun drawWing(c: Canvas, x: Float, y: Float, s: Float, age: Float, alpha: Float, solid: Boolean) {
        for (side in 0..1) {
            c.save()
            c.translate(x, y)
            c.scale(if (side == 0) s else -s, s)
            c.translate(-CX, -CY)
            for (i in 2 downTo 0) {
                c.save()
                c.rotate(-angle(i, age), PIVOT[i * 2], PIVOT[i * 2 + 1])
                Lv999Assets.glows[i]?.let {
                    val o = i * 4
                    rect.set(GLOW[o], GLOW[o + 1], GLOW[o] + GLOW[o + 2], GLOW[o + 1] + GLOW[o + 3])
                    val pulse = 0.85f + 0.15f * sin(age / 140f + i)
                    paint.alpha = (255 * alpha * pulse).toInt()
                    c.drawBitmap(it, null, rect, paint)
                }
                if (solid) Lv999Assets.blades[i]?.let {
                    val o = i * 4
                    rect.set(BLADE[o], BLADE[o + 1], BLADE[o] + BLADE[o + 2], BLADE[o + 1] + BLADE[o + 3])
                    paint.alpha = (255 * alpha).toInt()
                    c.drawBitmap(it, null, rect, paint)
                }
                c.restore()
            }
            c.restore()
        }
    }

    private fun spawnCube(x: Float, y: Float, s: Float, age: Float, now: Long) {
        val i = Random.nextInt(3)
        val u = 0.3f + 0.7f * Random.nextFloat()          // 0 = pangkal, 1 = ujung
        val px = PIVOT[i * 2]
        val py = PIVOT[i * 2 + 1]
        val dx = (TIP[i * 2] - px) * u
        val dy = (TIP[i * 2 + 1] - py) * u
        val r = -angle(i, age) * (Math.PI.toFloat() / 180f)
        var ox = (px + dx * cos(r) - dy * sin(r) - CX) * s
        val oy = (py + dx * sin(r) + dy * cos(r) - CY) * s
        if (Random.nextBoolean()) ox = -ox
        val len = hypot(ox, oy).coerceAtLeast(1f)
        val v = (45f + 75f * Random.nextFloat()) * d / 1000f   // piksel per ms
        cubes.add(Cube(x + ox, y + oy, ox / len * v, oy / len * v + 0.02f * d,
            (2.5f + 4f * Random.nextFloat()) * d, Random.nextFloat() * 6.28f, u, now))
    }

    private fun drawCubes(c: Canvas, now: Long) {
        val it = cubes.iterator()
        while (it.hasNext()) {
            val q = it.next()
            val t = (now - q.born).toFloat()
            if (t >= CUBE_MS) { it.remove(); continue }
            val life = 1f - t / CUBE_MS
            val x = q.x + q.vx * t
            val y = q.y + q.vy * t
            val spin = q.phase + t / 260f
            val h = q.size * (0.6f + 0.4f * life)
            for (n in 0..7) {                                // 8 titik sudut diputar 3D
                val vx = if (n and 1 == 0) -h else h
                val vy = if (n and 2 == 0) -h else h
                val vz = if (n and 4 == 0) -h else h
                val rx = vx * cos(spin) + vz * sin(spin)
                val rz = vz * cos(spin) - vx * sin(spin)
                corner[n * 2] = x + rx
                corner[n * 2 + 1] = y + vy * cos(0.55f) - rz * sin(0.55f)
            }
            for (e in EDGES.indices step 2) {
                val a = EDGES[e] * 2
                val b = EDGES[e + 1] * 2
                // gradasi: pangkal ungu-pink, ujung biru-cyan
                val mix = (q.u + if (EDGES[e] and 2 == 0) -0.3f else 0.3f).coerceIn(0f, 1f)
                line.color = blend(0xFFD45CFF.toInt(), 0xFF27D9FF.toInt(), mix)
                line.alpha = (90 * life).toInt()
                line.strokeWidth = 4.5f * d
                c.drawLine(corner[a], corner[a + 1], corner[b], corner[b + 1], line)
                line.alpha = (255 * life).toInt()
                line.strokeWidth = 1.2f * d
                c.drawLine(corner[a], corner[a + 1], corner[b], corner[b + 1], line)
            }
        }
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        fun ch(sh: Int) = (((a shr sh) and 255) * (1 - f) + ((b shr sh) and 255) * f).toInt() shl sh
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    private fun drawPop(c: Canvas, p: Pop, age: Float) {
        val s = 170f * d / 1976f                       // koordinat tata letak dari komposisi 2048 px
        val up = ((age - 250f) / 600f).coerceIn(0f, 1f)
        val rise = 40f * d * (1f - (1f - up) * (1f - up))
        val out = ((LIFE - age) / 180f).coerceIn(0f, 1f)
        val blinking = age > 280f && age < 700f
        val phase = ((age - 280f) / 70f).toInt() % 2    // 3 kali kedip
        val originX = p.x - 1024f * s
        val originY = p.y - 966f * s - 56f * d - rise   // di atas jari supaya tidak tertutup
        for (i in 0..2) {                              // kiri -> tengah -> kanan; kanan paling depan
            val bmp = Lv999Assets.digits[i] ?: continue
            val k = ((age - i * 75f) / 110f).coerceIn(0f, 1f)
            if (k <= 0f) continue
            val scale = 1f + 0.8f * (1f - k) * (1f - k) + 0.12f * sin(k * Math.PI.toFloat())
            val b = i * 4
            val w = LAYOUT[b + 2] * s * scale
            val h = LAYOUT[b + 3] * s * scale
            val mx = originX + (LAYOUT[b] + LAYOUT[b + 2] / 2f) * s
            val my = originY + (LAYOUT[b + 1] + LAYOUT[b + 3] / 2f) * s
            rect.set(mx - w / 2, my - h / 2, mx + w / 2, my + h / 2)
            paint.alpha = (255 * k * out).toInt()
            c.drawBitmap(bmp, null, rect, paint)
            if (blinking && phase == 0) {
                flash.alpha = (170 * out).toInt()
                c.drawBitmap(bmp, null, rect, flash)
            }
        }
    }

    private companion object {
        const val HOLD_MS = 220L
        const val LIFE = 950f
        /** x, y, lebar, tinggi tiap angka pada komposisi 2.png. */
        val LAYOUT = floatArrayOf(36f, 956f, 540f, 620f, 496f, 620f, 736f, 920f, 940f, 356f, 1072f, 1080f)
        const val TRAIL_MS = 320f
        const val CUBE_MS = 750f
        const val MAX_CUBES = 60
        // koordinat pada komposisi 2618x1472 (sayap kiri; kanan dicerminkan)
        const val SRC_W = 2618f
        const val CX = 1288f
        const val CY = 778f
        val PIVOT = floatArrayOf(1130f, 665f, 1040f, 790f, 1165f, 815f)
        val TIP = floatArrayOf(390f, 110f, 340f, 815f, 510f, 1355f)
        val SWING = floatArrayOf(23f, 22f, 19f)
        val BLADE = floatArrayOf(169f, 68f, 1056f, 675f, 325f, 655f, 763f, 399f, 502f, 803f, 737f, 643f)
        val GLOW = floatArrayOf(-52f, 36f, 1256f, 1280f, 80f, 696f, 1028f, 912f, 272f, 844f, 896f, 1136f)
        val EDGES = intArrayOf(0,1, 2,3, 4,5, 6,7, 0,2, 1,3, 4,6, 5,7, 0,4, 1,5, 2,6, 3,7)
    }
}
