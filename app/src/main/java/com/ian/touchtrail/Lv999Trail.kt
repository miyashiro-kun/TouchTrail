package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Path
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.atan2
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
    val letters: List<Bitmap?> by lazy {   // L, v, U, P
        listOf(load(R.drawable.lvup_0), load(R.drawable.lvup_1), load(R.drawable.lvup_2), load(R.drawable.lvup_3))
    }
    val blades: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_blade0), load(R.drawable.lv999_blade1), load(R.drawable.lv999_blade2))
    }
    val gaps: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_gap0), load(R.drawable.lv999_gap1), load(R.drawable.lv999_gap2))
    }
    val glows: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_glow0), load(R.drawable.lv999_glow1), load(R.drawable.lv999_glow2))
    }
}

/** Tap: "999" (dominan) atau "Lv UP" muncul, berkedip sambil naik. Tahan/geser: sayap di jari dengan light trail. */
class Lv999Trail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private class Ghost(val x: Float, val y: Float, val t: Long, val heading: Float)
    private var heading = 0f          // derajat: 0 = atas, 90 = kanan, -90 = kiri, 180 = bawah
    private var target = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var movedAt = 0L
    private var lastFrame = 0L
    private class Cube(val x: Float, val y: Float, val vx: Float, val vy: Float,
                       val size: Float, val phase: Float, val u: Float, val born: Long)
    private val history = ArrayDeque<Ghost>()
    private val cubes = ArrayList<Cube>()
    private val corner = FloatArray(16)
    private var lastSpawn = 0L

    private class Pop(val x: Float, val y: Float, val lvUp: Boolean) { var born = -1L }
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
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eraser = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val face = Path()
    private val depth = FloatArray(8)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            downAt = SystemClock.uptimeMillis(); downX = x; downY = y
            moved = false; holding = true; shownAt = -1L
        } else if (hypot(x - downX, y - downY) > 14f * d) moved = true
    }

    override fun onEnd() {
        if (holding && !moved && shownAt < 0L && SystemClock.uptimeMillis() - downAt < HOLD_MS) {
            pops.add(Pop(downX, downY, Random.nextFloat() < LVUP_CHANCE))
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
        val head = strokes.lastOrNull()?.pts?.lastOrNull()
        if (head == null) { drawCubes(c, now); return }
        if (shownAt < 0L) {
            if (!holding || (!moved && SystemClock.uptimeMillis() - downAt < HOLD_MS)) {
                drawCubes(c, now); return
            }
            shownAt = now; history.clear(); lastSpawn = now
            heading = 0f; target = 0f; lastFrame = now; movedAt = now
            anchorX = downX; anchorY = downY
        }
        val age = (now - shownAt).toFloat()
        val k = (age / 220f).coerceIn(0f, 1f)
        val pop = 1f + 2.2f * (k - 1f).pow(3) + 1.2f * (k - 1f).pow(2)
        val alpha = fade(now) * min(1f, k * 2f)
        val s = 320f * d * pop / SRC_W

        // jejak: seluruh bagian sayap yang bercahaya tertinggal di lintasan jari
        steer(head.x, head.y, now)
        history.addLast(Ghost(head.x, head.y, now, heading))
        while (history.isNotEmpty() && now - history.first().t > TRAIL_MS) history.removeFirst()
        // urutan lapisan: light trail -> celah transparan -> kubus -> sayap
        val layer = c.saveLayer(null, null)
        var lx = head.x
        var ly = head.y
        for (i in history.indices.reversed()) {
            val g = history[i]
            if (hypot(g.x - lx, g.y - ly) < 16f * d) continue
            lx = g.x; ly = g.y
            val q = 1f - (now - g.t) / TRAIL_MS
            drawWing(c, g.x, g.y, g.heading, s, age, 0.45f * q * alpha, GLOW_PASS)
        }
        drawWing(c, head.x, head.y, heading, s, age, alpha, GLOW_PASS)
        drawWing(c, head.x, head.y, heading, s, age, alpha, GAP_PASS)
        c.restoreToCount(layer)
        drawCubes(c, now)
        drawWing(c, head.x, head.y, heading, s, age, alpha, BLADE_PASS)

        // kubus baru lahir di bilah, lalu terdorong menjauhi pusat sayap
        if (holding && now - lastSpawn >= 45L && cubes.size < MAX_CUBES) {
            lastSpawn = now
            repeat(2) { spawnCube(head.x, head.y, s, age, now) }
        }
    }

    /** Arahkan sayap ke arah geseran; diam sebentar = kembali tegak. */
    private fun steer(x: Float, y: Float, now: Long) {
        val dx = x - anchorX
        val dy = y - anchorY
        if (hypot(dx, dy) > 10f * d) {
            target = atan2(dx, -dy) * (180f / Math.PI.toFloat())
            anchorX = x; anchorY = y; movedAt = now
        } else if (holding && now - movedAt > 350L) target = 0f
        val diff = ((target - heading) % 360f + 540f) % 360f - 180f   // putaran terpendek
        val step = ((now - lastFrame) / 110f).coerceIn(0f, 1f)
        heading = (heading + diff * step) % 360f
        lastFrame = now
    }

    /** Sudut putar bilah (derajat): dari pose netral turun ke bawah, sedikit melewati lalu diam. */
    private fun angle(i: Int, age: Float): Float {
        val k = ((age - 120f - i * 70f) / 420f).coerceIn(0f, 1f)
        val e = 1f + 2.7f * (k - 1f).pow(3) + 1.7f * (k - 1f).pow(2)
        return SWING[i] * e + 1.2f * sin(age / 420f + i) * k
    }

    private fun drawWing(c: Canvas, x: Float, y: Float, rot: Float, s: Float, age: Float, alpha: Float, pass: Int) {
        for (side in 0..1) {
            c.save()
            c.translate(x, y)
            c.rotate(rot)
            c.scale(if (side == 0) s else -s, s)
            c.translate(-CX, -CY)
            for (i in 2 downTo 0) {
                c.save()
                c.rotate(-angle(i, age), PIVOT[i * 2], PIVOT[i * 2 + 1])
                val o = i * 4
                if (pass == GLOW_PASS) Lv999Assets.glows[i]?.let {
                    rect.set(GLOW[o], GLOW[o + 1], GLOW[o] + GLOW[o + 2], GLOW[o + 1] + GLOW[o + 3])
                    paint.alpha = (255 * alpha * (0.85f + 0.15f * sin(age / 140f + i))).toInt()
                    c.drawBitmap(it, null, rect, paint)
                }
                if (pass == GAP_PASS) Lv999Assets.gaps[i]?.let {
                    rect.set(BLADE[o] - 160f, BLADE[o + 1] - 160f,
                        BLADE[o] + BLADE[o + 2] + 160f, BLADE[o + 1] + BLADE[o + 3] + 160f)
                    eraser.alpha = (230 * alpha).toInt()
                    c.drawBitmap(it, null, rect, eraser)
                }
                if (pass == BLADE_PASS) Lv999Assets.blades[i]?.let {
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
        var oy = (py + dx * sin(r) + dy * cos(r) - CY) * s
        if (Random.nextBoolean()) ox = -ox
        val h = heading * (Math.PI.toFloat() / 180f)      // ikut arah sayap
        val hx = ox * cos(h) - oy * sin(h)
        oy = ox * sin(h) + oy * cos(h)
        ox = hx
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
                depth[n] = vy * sin(0.55f) + rz * cos(0.55f)
            }
            // warna gradasi: pangkal ungu-pink, ujung biru-cyan
            val base = blend(0xFFD45CFF.toInt(), 0xFF27D9FF.toInt(), q.u)
            for (f in 0 until 6) {
                val o = f * 4
                var z = 0f
                for (j in 0..3) z += depth[FACES[o + j]]
                if (z >= 0f) continue                        // sisi belakang tidak digambar
                face.rewind()
                for (j in 0..3) {
                    val n = FACES[o + j] * 2
                    if (j == 0) face.moveTo(corner[n], corner[n + 1]) else face.lineTo(corner[n], corner[n + 1])
                }
                face.close()
                line.color = base                            // halo glow
                line.alpha = (45 * life).toInt()
                line.strokeWidth = 8f * d
                c.drawPath(face, line)
                line.alpha = (90 * life).toInt()
                line.strokeWidth = 4f * d
                c.drawPath(face, line)
                fill.color = blend(base, -1, SHADE[f])
                fill.alpha = (255 * life).toInt()
                c.drawPath(face, fill)
                line.color = blend(base, -1, 0.75f)          // tepi terang
                line.alpha = (220 * life).toInt()
                line.strokeWidth = 0.8f * d
                c.drawPath(face, line)
            }
        }
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        fun ch(sh: Int) = (((a shr sh) and 255) * (1 - f) + ((b shr sh) and 255) * f).toInt() shl sh
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    private fun drawPop(c: Canvas, p: Pop, age: Float) {
        val s = 170f * d / 1976f                       // koordinat tata letak dari komposisi 2048 px
        val out = ((LIFE - age) / 180f).coerceIn(0f, 1f)
        if (p.lvUp) { drawLvUp(c, p, age, out); return }
        val originX = p.x - 1024f * s
        val originY = p.y - 966f * s - 56f * d   // di atas jari supaya tidak tertutup
        for (i in 0..2) {                              // kiri -> tengah -> kanan; kanan paling depan
            val bmp = Lv999Assets.digits[i] ?: continue
            val b = i * 4
            drawSprite(c, bmp, originX + (LAYOUT[b] + LAYOUT[b + 2] / 2f) * s,
                originY + (LAYOUT[b + 1] + LAYOUT[b + 3] / 2f) * s,
                LAYOUT[b + 2] * s, LAYOUT[b + 3] * s, age - i * 75f, age, out)
        }
    }

    /** "Lv UP" huruf demi huruf, di posisi dan dengan animasi yang sama seperti 999. */
    private fun drawLvUp(c: Canvas, p: Pop, age: Float, out: Float) {
        val u = 190f * d / 1344f                       // piksel gambar Lv UP
        for (i in 0..3) {
            val bmp = Lv999Assets.letters[i] ?: continue
            val b = i * 4
            drawSprite(c, bmp, p.x + (LVUP[b] + LVUP[b + 2] / 2f - 672f) * u,
                p.y - 56f * d + (LVUP[b + 1] + LVUP[b + 3] / 2f - 381f) * u,
                LVUP[b + 2] * u, LVUP[b + 3] * u, age - i * 75f, age, out)
        }
    }

    /** Muncul, geser naik, dan berkedip (ukuran tetap). own = umur sejak sprite ini muncul. */
    private fun drawSprite(c: Canvas, bmp: Bitmap, mx: Float, baseY: Float, bw: Float, bh: Float,
                           own: Float, age: Float, out: Float) {
        val k = (own / 110f).coerceIn(0f, 1f)
        if (k <= 0f) return
        // langsung naik sejak muncul, dengan waktunya sendiri
        val up = (own / 700f).coerceIn(0f, 1f)
        val my = baseY - 44f * d * (1f - (1f - up) * (1f - up))
        rect.set(mx - bw / 2, my - bh / 2, mx + bw / 2, my + bh / 2)
        paint.alpha = (255 * k * out).toInt()
        c.drawBitmap(bmp, null, rect, paint)
        val blinking = age > 280f && age < 700f
        if (blinking && ((age - 280f) / 70f).toInt() % 2 == 0) {   // 3 kali kedip
            flash.alpha = (170 * out).toInt()
            c.drawBitmap(bmp, null, rect, flash)
        }
    }

    private companion object {
        const val HOLD_MS = 220L
        const val LIFE = 950f
        /** x, y, lebar, tinggi tiap angka pada komposisi 2.png. */
        val LAYOUT = floatArrayOf(36f, 956f, 540f, 620f, 496f, 620f, 736f, 920f, 940f, 356f, 1072f, 1080f)
        /** x, y, lebar, tinggi huruf L, v, U, P pada komposisi Lv UP 1344x756. */
        val LVUP = floatArrayOf(0f, 358f, 343f, 364f, 239f, 268f, 345f, 372f,
            589f, 41f, 448f, 550f, 871f, 113f, 472f, 541f)
        const val LVUP_CHANCE = 0.25f     // sisanya (75%) keluar 999
        const val TRAIL_MS = 320f
        const val CUBE_MS = 750f
        const val MAX_CUBES = 60
        // koordinat pada komposisi 2618x1472 (sayap kiri; kanan dicerminkan)
        const val SRC_W = 2618f
        const val CX = 1288f
        const val CY = 778f
        val PIVOT = floatArrayOf(1130f, 665f, 1040f, 790f, 1165f, 815f)
        val TIP = floatArrayOf(390f, 110f, 340f, 815f, 510f, 1355f)
        val SWING = floatArrayOf(31f, 30f, 26f)
        val BLADE = floatArrayOf(169f, 68f, 1056f, 675f, 325f, 655f, 763f, 399f, 502f, 803f, 737f, 643f)
        val GLOW = floatArrayOf(-52f, 36f, 1256f, 1280f, 80f, 696f, 1028f, 912f, 272f, 844f, 896f, 1136f)
        const val GLOW_PASS = 0
        const val GAP_PASS = 1
        const val BLADE_PASS = 2
        // sisi: kiri, kanan, atas, bawah, depan, belakang
        val FACES = intArrayOf(0,2,6,4, 1,3,7,5, 0,1,5,4, 2,3,7,6, 0,1,3,2, 4,5,7,6)
        val SHADE = floatArrayOf(0.1f, 0f, 0.55f, 0f, 0.3f, 0.2f)
    }
}
