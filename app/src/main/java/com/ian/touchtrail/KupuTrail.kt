package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

object KupuAssets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }

    /** pita kiri/kanan, kupu bawah kiri/kanan, kupu atas kiri/kanan, bros */
    val tap: List<Bitmap?> by lazy {
        listOf(load(R.drawable.kupu_tap_ribbon_l), load(R.drawable.kupu_tap_ribbon_r),
            load(R.drawable.kupu_tap_low_l), load(R.drawable.kupu_tap_low_r),
            load(R.drawable.kupu_tap_up_l), load(R.drawable.kupu_tap_up_r), load(R.drawable.kupu_tap_body))
    }
    val core: Bitmap? by lazy { load(R.drawable.kupu_tap_core) }
    val aura: Bitmap? by lazy { load(R.drawable.kupu_tap_halo) }
    val face: Bitmap? by lazy { load(R.drawable.kupu_clock) }
    val handDark: Bitmap? by lazy { load(R.drawable.kupu_hand_dark) }
    val handWhite: Bitmap? by lazy { load(R.drawable.kupu_hand_white) }
    val handGlow: Bitmap? by lazy { load(R.drawable.kupu_hand_glow) }
    val purpleDark: Bitmap? by lazy { load(R.drawable.kupu_hand_purple_dark) }
    val purpleWhite: Bitmap? by lazy { load(R.drawable.kupu_hand_purple_white) }
    val blades: List<Bitmap?> by lazy {
        listOf(load(R.drawable.kupu_blade0), load(R.drawable.kupu_blade1), load(R.drawable.kupu_blade2))
    }
    val glows: List<Bitmap?> by lazy {
        listOf(load(R.drawable.kupu_glow0), load(R.drawable.kupu_glow1), load(R.drawable.kupu_glow2))
    }
    val gaps: List<Bitmap?> by lazy {
        listOf(load(R.drawable.kupu_gap0), load(R.drawable.kupu_gap1), load(R.drawable.kupu_gap2))
    }
}

/** Derau untuk api: dipakai jam Firefly dan pusaran Ji Xuan. */
internal object FireNoise {
    private const val N = 256

    /** Derau halus yang tersambung di tepinya (fbm 4 oktaf), nilai 0..1. */
    private val map by lazy {
        val out = FloatArray(N * N)
        for ((cells, gain) in listOf(8 to 0.5f, 16 to 0.27f, 32 to 0.15f, 64 to 0.08f)) {
            val grid = FloatArray(cells * cells) { Random.nextFloat() }
            val step = N / cells
            fun at(x: Int, y: Int) = grid[(y % cells) * cells + x % cells]
            fun ease(k: Float) = k * k * (3f - 2f * k)
            for (i in out.indices) {
                val x = i % N
                val y = i / N
                val gx = x / step
                val gy = y / step
                val fx = ease((x % step).toFloat() / step)
                val fy = ease((y % step).toFloat() / step)
                val top = at(gx, gy) + (at(gx + 1, gy) - at(gx, gy)) * fx
                val bottom = at(gx, gy + 1) + (at(gx + 1, gy + 1) - at(gx, gy + 1)) * fx
                out[i] += (top + (bottom - top) * fy) * gain
            }
        }
        out
    }

    fun sample(x: Float, y: Float): Float {
        val x0 = floor(x)
        val y0 = floor(y)
        val fx = x - x0
        val fy = y - y0
        val ix = x0.toInt()
        val iy = y0.toInt()
        val row0 = (iy and 255) * N
        val row1 = ((iy + 1) and 255) * N
        val a = ix and 255
        val b = (ix + 1) and 255
        val top = map[row0 + a] + (map[row0 + b] - map[row0 + a]) * fx
        val bottom = map[row1 + a] + (map[row1 + b] - map[row1 + a]) * fx
        return top + (bottom - top) * fy
    }
}

/**
 * Firefly (sama dengan versi PC).
 * Ketuk: bros pita muncul, empat pita kupu-kupu mengepak, dua pita panjang berkibar.
 * Tahan diam: jam di tengah pusaran api hitam-ungu dengan dua jarum.
 * Geser: sayap yang lemas seperti kain (pangkal menempel, ujung tertinggal lalu mengayun),
 * aura hijau-putih, dan kupu-kupu sewarna sayap.
 */
class KupuTrail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private class Ghost(val x: Float, val y: Float, val t: Long, val heading: Float)
    private class Fly(val x: Float, val y: Float, val vx: Float, val vy: Float,
                      val size: Float, val phase: Float, val born: Long, val facing: Float, val tint: Int)
    private class Tap(val x: Float, val y: Float) { var born = -1L }
    private class Clock(var x: Float, var y: Float, val shown: Long) { var released = -1L } // shown: waktu asli

    private val history = ArrayDeque<Ghost>()
    private val flies = ArrayList<Fly>()
    private val taps = ArrayList<Tap>()
    private var clock: Clock? = null

    private var holding = false
    private var moved = false
    private var downAt = 0L
    private var downX = 0f
    private var downY = 0f
    private var shownAt = -1L
    private var heading = 0f          // derajat: 0 = atas, 90 = kanan
    private var target = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var movedAt = 0L
    private var lastSpawn = 0L

    // kain: [sisi][helai][titik], disusun dalam satu larik
    private val knot = FloatArray(18)     // simpangan tegak lurus helai (satuan sayap)
    private val speedQ = FloatArray(18)   // kecepatan simpangan per detik
    private val rest = FloatArray(36)     // posisi layar titik kain tanpa lentur
    private val before = FloatArray(36)
    private var hasRest = false
    private var gust = 0f
    private var flutter = 0f

    private val verts = FloatArray((MESH + 1) * (MESH + 1) * 2)
    private val shades = IntArray((MESH + 1) * (MESH + 1))
    private val ribbon = FloatArray((RIBBON + 1) * 4)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val eraser = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val screen = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    private val rect = RectF()

    // kupu-kupu kecil: digambar dalam satuan ukurannya, jadi gradasi cukup dibuat sekali
    private val wingsPath = Path()
    private val bodyPath = Path().apply {
        moveTo(-0.45f, -1f); lineTo(0f, -0.4f); lineTo(0.45f, -1f)
        moveTo(0f, -0.45f); lineTo(0f, 0.55f)
    }
    private val tintShaders = TINTS.map {
        RadialGradient(0f, 0f, 1.6f, intArrayOf(it[0], it[1], it[2]), floatArrayOf(0f, 0.38f, 0.85f), Shader.TileMode.CLAMP)
    }
    private val haloShaders = TINTS.map {
        RadialGradient(0f, 0f, 1f, intArrayOf(it[1], it[1] and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flyFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flyEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.08f; strokeMiter = 8f }
    private val flyBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.18f; strokeCap = Paint.Cap.ROUND
    }

    // api jam, dibuat saat pertama kali dipakai
    private val firePixels by lazy { IntArray(FIRE * FIRE) }
    private val fireBitmap by lazy { Bitmap.createBitmap(FIRE, FIRE, Bitmap.Config.ARGB_8888) }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            downAt = SystemClock.uptimeMillis(); downX = x; downY = y
            holding = true; moved = false; shownAt = -1L; clock = null
            history.clear()
        } else if (hypot(x - downX, y - downY) > 14f * d) moved = true
    }

    override fun onEnd() {
        if (holding && !moved && clock == null && SystemClock.uptimeMillis() - downAt < HOLD_MS) {
            taps.add(Tap(downX, downY))
            if (taps.size > 4) taps.removeAt(0)
        }
        holding = false
    }

    override fun hasLive() = taps.isNotEmpty() || flies.isNotEmpty() || clock != null

    override fun render(c: Canvas, now: Long, dt: Long) {
        val real = SystemClock.uptimeMillis()
        val head = strokes.lastOrNull()?.pts?.lastOrNull()

        // tahan diam = jam
        if (holding && !moved && head != null && real - downAt >= HOLD_MS) {
            val k = clock ?: Clock(head.x, head.y, real).also { clock = it }
            k.x = head.x; k.y = head.y
        }
        clock?.let { k ->
            if ((!holding || moved || head == null) && k.released < 0L) k.released = now
            if (k.released >= 0L && now - k.released >= CLOCK_FADE_MS) clock = null
        }

        // geser = sayap
        if (moved && head != null) drawWings(c, head.x, head.y, now, dt)
        drawFlies(c, now)
        clock?.let { drawClock(c, it, now, real) }
        val it = taps.iterator()
        while (it.hasNext()) {
            val p = it.next()
            if (p.born < 0L) p.born = now
            val age = (now - p.born).toFloat()
            if (age >= TAP_MS) it.remove() else drawTap(c, p, age)
        }
    }

    // ── Sayap ──

    private fun wingScale(age: Float) = WING_DP * d * wingSize * back(age / 220f, 1.2f) / WING_SPAN

    private fun drawWings(c: Canvas, x: Float, y: Float, now: Long, dt: Long) {
        if (shownAt < 0L) {
            if (!holding) return
            shownAt = now; history.clear(); lastSpawn = now
            heading = 0f; target = 0f; movedAt = now
            anchorX = downX; anchorY = downY
            knot.fill(0f); speedQ.fill(0f); hasRest = false; gust = 0f
        }
        val age = (now - shownAt).toFloat()
        val alpha = fade(now) * min(1f, age / 220f * 2f)
        val s = wingScale(age)

        steer(x, y, now, dt.toFloat())
        weave(x, y, age, dt.toFloat())
        history.addLast(Ghost(x, y, now, heading))
        while (history.isNotEmpty() && now - history.first().t > TRAIL_MS) history.removeFirst()

        // urutan lapisan: aura -> celah transparan -> sayap
        val layer = c.saveLayer(null, null)
        var lx = x
        var ly = y
        var ghosts = 0
        for (i in history.indices.reversed()) {
            if (ghosts == MAX_GHOSTS) break
            val g = history[i]
            if (hypot(g.x - lx, g.y - ly) < 16f * d) continue
            lx = g.x; ly = g.y; ghosts++
            val q = (1f - (now - g.t) / TRAIL_MS).coerceAtLeast(0f)
            drawWing(c, g.x, g.y, g.heading, s, age, 0.42f * q * alpha, GLOW_PASS)
        }
        drawWing(c, x, y, heading, s, age, alpha, GLOW_PASS)
        drawWing(c, x, y, heading, s, age, alpha, GAP_PASS)
        c.restoreToCount(layer)
        drawWing(c, x, y, heading, s, age, alpha, BLADE_PASS)

        if (holding && now - lastSpawn >= 70L && flies.size < MAX_FLIES) {
            lastSpawn = now
            spawnFly(x, y, age, now)
        }
    }

    /** Arahkan sayap ke arah geseran; diam sebentar = kembali tegak. */
    private fun steer(x: Float, y: Float, now: Long, dt: Float) {
        val dx = x - anchorX
        val dy = y - anchorY
        if (hypot(dx, dy) > 10f * d) {
            target = atan2(dx, -dy) * DEG
            anchorX = x; anchorY = y; movedAt = now
        } else if (holding && now - movedAt > 350L) target = 0f
        val diff = ((target - heading) % 360f + 540f) % 360f - 180f   // putaran terpendek
        heading = (heading + diff * (dt / 110f).coerceIn(0f, 1f)) % 360f
    }

    /**
     * Kain diseret udara: tiap titik ditarik berlawanan dengan arah geraknya sendiri
     * (geser maupun putar), lewat pegas kurang redam supaya terlambat lalu mengayun.
     */
    private fun weave(x: Float, y: Float, age: Float, dt: Float) {
        val scale = wingScale(age)
        if (dt <= 0f || scale <= 0f) return
        val h = heading / DEG
        val hs = sin(h)
        val hc = cos(h)
        val normal = FloatArray(12)
        for (side in 0..1) {
            val mirror = if (side == 0) 1f else -1f
            for (i in 0..2) {
                val px = PIVOT[i * 2]
                val py = PIVOT[i * 2 + 1]
                val f = flap(i, age) / DEG
                val ax = TIP[i * 2] - px
                val ay = TIP[i * 2 + 1] - py
                val dx = ax * cos(f) - ay * sin(f)
                val dy = ax * sin(f) + ay * cos(f)
                val len = hypot(dx, dy)
                val nx = mirror * -dy / len
                val ny = dx / len
                normal[side * 6 + i * 2] = nx * hc - ny * hs
                normal[side * 6 + i * 2 + 1] = nx * hs + ny * hc
                for (n in 0..2) {
                    val u = NODES[n]
                    val lx = mirror * (px + dx * u - CX) * scale
                    val ly = (py + dy * u - CY) * scale
                    val o = (side * 9 + i * 3 + n) * 2
                    rest[o] = x + lx * hc - ly * hs
                    rest[o + 1] = y + lx * hs + ly * hc
                }
            }
        }
        if (!hasRest) { rest.copyInto(before); hasRest = true }
        val ease = smooth(age / 350f)
        var fastest = 0f
        for (j in 0 until 18) {
            val o = j * 2
            val vx = (rest[o] - before[o]) / dt          // piksel per ms
            val vy = (rest[o + 1] - before[o + 1]) / dt
            fastest = maxOf(fastest, hypot(vx, vy) / d)
            val ni = (j / 3) * 2
            val across = (vx * normal[ni] + vy * normal[ni + 1]) / scale
            val n = j % 3
            val goal = -BEND * tanh(across * PULL / BEND) * NODES[n].pow(1.3f) * ease
            val k = SPRING[n]
            var left = min(dt / 1000f, 0.1f)
            while (left > 0f) {
                val step = min(left, 0.008f)
                left -= step
                speedQ[j] += ((goal - knot[j]) * k * k - speedQ[j] * 2f * 0.32f * k) * step
                knot[j] = (knot[j] + speedQ[j] * step).coerceIn(-1.25f * BEND, 1.25f * BEND)
            }
        }
        rest.copyInto(before)
        // kencang = gelombang cepat naik, pelan-pelan reda
        val goal = min(1f, fastest / 1.1f)
        gust += (goal - gust) * min(1f, dt / if (goal > gust) 120f else 420f)
        flutter += dt * (1f + 1.1f * gust)
    }

    /** Turun dari pose terangkat, sedikit melewati lalu diam (bernapas pelan). Derajat. */
    private fun flap(i: Int, age: Float): Float {
        val k = ((age - 120f - i * 70f) / 420f).coerceIn(0f, 1f)
        return SWING[i] * (1f - back(k, 1.7f)) - 1.2f * sin(age / 420f + i) * k
    }

    /** Lengkung halus (Catmull-Rom) lewat pangkal dan tiga titik kain. */
    private fun curve(o: Int, s: Float): Float {
        val a = knot[o]
        val b = knot[o + 1]
        val c = knot[o + 2]
        val x = min(s, 1f) * 3f
        val i = min(x.toInt(), 2)
        val t = x - i
        val p0 = when (i) { 0 -> -a; 1 -> 0f; else -> a }
        val p1 = when (i) { 0 -> 0f; 1 -> a; else -> b }
        val p2 = when (i) { 0 -> a; 1 -> b; else -> c }
        val p3 = when (i) { 0 -> b; 1 -> c; else -> 2f * c - b }
        return 0.5f * (2f * p1 + (p2 - p0) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t * t +
            (3f * p1 - p0 - 3f * p2 + p3) * t * t * t)
    }

    /**
     * Gambar [bmp] yang menempati persegi BLADE helai ke-[i] (diperlebar [grow]) sebagai kain:
     * titik-titik jaring digeser tegak lurus sumbu helai, jadi gambarnya tidak pernah terlipat.
     */
    private fun drape(c: Canvas, bmp: Bitmap, side: Int, i: Int, grow: Float, age: Float, p: Paint, lit: Boolean) {
        val o = i * 4
        val left = BLADE[o] - grow
        val top = BLADE[o + 1] - grow
        val w = BLADE[o + 2] + 2f * grow
        val h = BLADE[o + 3] + 2f * grow
        val px = PIVOT[i * 2]
        val py = PIVOT[i * 2 + 1]
        var ax = TIP[i * 2] - px
        var ay = TIP[i * 2 + 1] - py
        val len = hypot(ax, ay)
        ax /= len; ay /= len
        val amp = WAVE[i] * smooth(age / 500f) * (0.75f + 0.9f * gust)
        val phase = i * 1.9f + side * 0.8f
        val first = (side * 3 + i) * 3
        var v = 0
        for (row in 0..MESH) for (col in 0..MESH) {
            val x = left + w * col / MESH
            val y = top + h * row / MESH
            val s = (((x - px) * ax + (y - py) * ay) / len).coerceIn(0f, 1.2f)
            val slow = flutter / 230f - s * 4.4f + phase
            val fast = flutter / 137f - s * 8.5f + phase * 2.3f
            val shift = s * sqrt(s) * amp * (sin(slow) + 0.38f * sin(fast)) + curve(first, s)
            verts[v * 2] = x - ay * shift
            verts[v * 2 + 1] = y + ax * shift
            if (lit) {
                // warna titik jaring hanya bisa menggelapkan: lekukan dalam dibuat redup
                val fold = 0.75f * cos(slow) + 0.25f * cos(fast)
                val g = (255f * (1f - 0.24f * min(s, 1f) * (1f - fold) / 2f)).toInt().coerceIn(0, 255)
                shades[v] = Color.rgb(g, g, g)
            }
            v++
        }
        c.drawBitmapMesh(bmp, MESH, MESH, verts, 0, if (lit) shades else null, 0, p)
    }

    private fun drawWing(c: Canvas, x: Float, y: Float, rot: Float, s: Float, age: Float, alpha: Float, pass: Int) {
        if (s <= 0f || alpha <= 0f) return
        for (side in 0..1) {
            c.save()
            c.translate(x, y)
            c.rotate(rot)
            c.scale(if (side == 0) s else -s, s)
            c.translate(-CX, -CY)
            for (i in 2 downTo 0) {
                c.save()
                c.rotate(flap(i, age), PIVOT[i * 2], PIVOT[i * 2 + 1])
                when (pass) {
                    GLOW_PASS -> KupuAssets.glows[i]?.let {
                        paint.alpha = alphaOf(alpha * (0.85f + 0.15f * sin(age / 140f + i)))
                        drape(c, it, side, i, 110f, age, paint, false)
                    }
                    GAP_PASS -> KupuAssets.gaps[i]?.let {
                        eraser.alpha = alphaOf(0.85f * alpha)
                        drape(c, it, side, i, 40f, age, eraser, false)
                    }
                    else -> KupuAssets.blades[i]?.let {
                        paint.alpha = alphaOf(alpha)
                        drape(c, it, side, i, 0f, age, paint, true)
                    }
                }
                c.restore()
            }
            c.restore()
        }
    }

    // ── Kupu-kupu kecil ──

    private fun spawnFly(x: Float, y: Float, age: Float, now: Long) {
        val s = wingScale(age)
        val i = Random.nextInt(3)
        val u = 0.3f + 0.7f * Random.nextFloat()          // 0 = pangkal, 1 = ujung
        var ox = (PIVOT[i * 2] + (TIP[i * 2] - PIVOT[i * 2]) * u - CX) * s
        var oy = (PIVOT[i * 2 + 1] + (TIP[i * 2 + 1] - PIVOT[i * 2 + 1]) * u - CY) * s
        if (Random.nextBoolean()) ox = -ox
        val h = heading / DEG                              // ikut arah sayap
        val hx = ox * cos(h) - oy * sin(h)
        oy = ox * sin(h) + oy * cos(h)
        ox = hx
        val len = hypot(ox, oy).coerceAtLeast(1f)
        val v = (35f + 55f * Random.nextFloat()) * d / 1000f   // piksel per ms
        val vx = ox / len * v
        val vy = oy / len * v - 0.02f * d
        val facing = atan2(vx, -vy) * DEG + (Random.nextFloat() * 60f - 30f)
        flies.add(Fly(x + ox, y + oy, vx, vy, (6f + 5f * Random.nextFloat()) * d,
            Random.nextFloat() * TAU, now, facing, Random.nextInt(3)))
    }

    private fun drawFlies(c: Canvas, now: Long) {
        val it = flies.iterator()
        while (it.hasNext()) {
            val f = it.next()
            val t = (now - f.born).toFloat()
            if (t >= FLY_MS) { it.remove(); continue }
            val life = 1f - t / FLY_MS
            val alpha = min(1f, life * 1.8f) * min(1f, t / 80f)
            val glide = t * (1f - 0.35f * t / FLY_MS)      // lintasan lurus yang melambat halus
            val x = f.x + f.vx * glide
            val y = f.y + f.vy * glide
            val r = f.size * (0.7f + 0.3f * life)

            c.save()
            c.translate(x, y)
            c.scale(r, r)
            halo.shader = haloShaders[f.tint]
            halo.alpha = alphaOf(0.51f * alpha)
            c.drawCircle(0f, 0f, 2.4f, halo)

            val open = 0.45f + 0.55f * abs(cos(t / 55f + f.phase))   // kepakan
            wingsPath.rewind()
            for (n in 0..1) {
                val w = if (n == 0) -open else open
                // garis lurus semua: sayap depan runcing ke atas, sayap belakang runcing ke bawah
                wingsPath.moveTo(0f, -0.1f); wingsPath.lineTo(1.55f * w, -1.15f)
                wingsPath.lineTo(1.2f * w, 0f); wingsPath.lineTo(0f, 0.1f); wingsPath.close()
                wingsPath.moveTo(0f, 0.1f); wingsPath.lineTo(1.1f * w, 0.2f)
                wingsPath.lineTo(0.8f * w, 1.25f); wingsPath.lineTo(0f, 0.45f); wingsPath.close()
            }
            c.rotate(f.facing)
            flyFill.shader = tintShaders[f.tint]
            flyFill.alpha = alphaOf(alpha)
            c.drawPath(wingsPath, flyFill)
            flyEdge.color = Color.argb(alphaOf(0.8f * alpha), 190, 244, 244)
            c.drawPath(wingsPath, flyEdge)
            flyBody.color = Color.argb(alphaOf(alpha), 236, 232, 240)
            c.drawPath(bodyPath, flyBody)
            c.restore()
        }
    }

    // ── Jam ──

    private fun sprite(c: Canvas, bmp: Bitmap?, l: Float, t: Float, w: Float, h: Float, alpha: Float, p: Paint = paint) {
        if (bmp == null) return
        rect.set(l, t, l + w, t + h)
        p.alpha = alphaOf(alpha)
        c.drawBitmap(bmp, null, rect, p)
    }

    private fun drawClock(c: Canvas, k: Clock, now: Long, real: Long) {
        val t = (real - k.shown).toFloat()
        val fade = if (k.released < 0L) 1f else (1f - (now - k.released) / CLOCK_FADE_MS).coerceIn(0f, 1f)
        val pop = back(t / 320f, 1.4f)
        val dc = d * clockSize
        val u = 330f * dc / 694f                       // piksel layar per piksel jam.webp
        // pusaran api di belakang jam, lalu lapisan tipis di depannya supaya cincinnya terselimuti
        paintFire(t / 1000f)
        val side = 500f * dc * (0.7f + 0.3f * pop)
        val burn = fade * (t / 260f).coerceIn(0f, 1f)
        sprite(c, fireBitmap, k.x - side / 2f, k.y - side / 2f, side, side, burn)
        c.save()
        c.translate(k.x, k.y)
        c.scale(u * (0.6f + 0.4f * pop), u * (0.6f + 0.4f * pop))
        c.rotate(-35f * (1f - pop))
        sprite(c, KupuAssets.face, -339f, -344f, 694f, 686f, fade * min(1f, t / 160f))
        c.restore()
        sprite(c, fireBitmap, k.x - side / 2f, k.y - side / 2f, side, side, 0.38f * burn, screen)

        // jarum menyusul setelah jam
        val q = ((t - HANDS_AT) / 230f).coerceIn(0f, 1f)
        if (q <= 0f) return
        val alpha = fade * min(1f, q * 2f)
        val grow = back(q, 1.7f)
        // 196 = panjang jarum di layar jam, 860 = panjangnya di jarum.webp
        fun hand(angle: Float, ox: Float, oy: Float, draw: () -> Unit) {
            c.save()
            c.translate(k.x, k.y)
            c.scale(u, u)
            c.rotate(angle)
            c.scale(196f / 860f, 196f / 860f * grow)
            c.translate(ox, oy)
            draw()
            c.restore()
        }
        val dark = handAngle(t)
        val pulse = alpha * (0.85f + 0.15f * sin(t / 180f))
        // glow ungu di lapisan paling bawah, supaya tidak menutupi jarum mana pun
        hand(dark, -255f, -860f) { sprite(c, KupuAssets.purpleDark, -130f, -130f, 770f, 1280f, pulse) }
        hand(0f, -252f, -861f) {
            sprite(c, KupuAssets.purpleWhite, -130f, -130f, 735f, 1279f, pulse)
            sprite(c, KupuAssets.handGlow, -90f, -90f, 655f, 1199f, pulse)
            sprite(c, KupuAssets.handWhite, 0f, 0f, 475f, 1019f, alpha)
        }
        hand(dark, -255f, -860f) { sprite(c, KupuAssets.handDark, 0f, 0f, 510f, 1020f, alpha) }
    }

    /** Sudut jarum hitam (derajat, searah jarum jam dari angka 12). */
    private fun handAngle(t: Float): Float {
        if (t < SPIN_AT) {
            // ke kiri, ke angka 9: ease in-out kubik
            val k = ((t - WIND_AT) / WIND_MS).coerceIn(0f, 1f)
            val e = if (k < 0.5f) 4f * k * k * k else 1f - (2f - 2f * k).pow(3) / 2f
            return -90f * e
        }
        // terus ke kiri sampai 12: mulai pelan, lalu lewat sedikit
        val k = ((t - SPIN_AT) / SPIN_MS).coerceIn(0f, 1f)
        return -90f - 270f * back(k.pow(1.5f), 1.35f)
    }

    // jari-jari dan arah tiap piksel api tidak berubah, jadi dihitung sekali
    private val polar by lazy {
        val half = FIRE / 2f
        FloatArray(FIRE * FIRE * 2).also { a ->
            for (i in 0 until FIRE * FIRE) {
                val x = (i % FIRE + 0.5f - half) / half
                val y = (i / FIRE + 0.5f - half) / half
                a[i * 2] = hypot(x, y)
                a[i * 2 + 1] = atan2(y, x) / TAU       // -0.5..0.5
            }
        }
    }

    /** Api hitam-ungu yang berpusar. Jari-jari 1.0 = tepi kanvas, cincin jam sekitar 0.6. */
    private fun paintFire(time: Float) {
        for (i in firePixels.indices) {
            firePixels[i] = 0
            val r = polar[i * 2]
            if (r < 0.36f || r >= 1f) continue
            val turn = polar[i * 2 + 1]
            // lidah api: derau dipelintir menurut jari-jari, berputar, dan menjalar ke luar
            val a = FireNoise.sample((turn + r * 0.55f) * 512f - time * 70f, r * 150f - time * 55f)
            val b = FireNoise.sample((turn + r * 0.9f) * 768f - time * 125f, r * 230f - time * 90f + 90f)
            val flame = a * 0.65f + b * 0.35f
            val reach = 0.66f + (flame - 0.5f) * 0.9f
            val body = smooth((r - 0.36f) / 0.2f) * smooth((reach + 0.17f - r) / 0.3f) * smooth((1f - r) / 0.1f)
            val alpha = min(1f, body * (0.75f + 1.3f * smooth((flame - 0.3f) / 0.4f)))
            if (alpha <= 0.004f) continue
            // hitam -> ungu tua -> ungu terang -> lembayung nyaris putih di inti lidah
            val heat = smooth((flame - 0.4f) / 0.34f) * (1f - 0.35f * smooth((r - 0.7f) / 0.3f))
            val k = heat * 2.999f
            val n = k.toInt()
            val f = k - n
            fun ch(j: Int) = (FIRE_STOPS[n * 3 + j] + (FIRE_STOPS[n * 3 + 3 + j] - FIRE_STOPS[n * 3 + j]) * f).toInt()
            firePixels[i] = Color.argb((alpha * 255f).toInt(), ch(0), ch(1), ch(2))
        }
        fireBitmap.setPixels(firePixels, 0, FIRE, 0, 0, FIRE, FIRE)
    }

    // ── Ketukan ──

    private fun drawTap(c: Canvas, p: Tap, age: Float) {
        val alpha = min(1f, age / 90f) * ((TAP_MS - age) / 320f).coerceIn(0f, 1f)
        val pop = back(age / 260f, 2f)
        val u = 300f * d * brosSize / 1100f * (0.55f + 0.45f * pop)   // piksel layar per piksel tap.webp
        c.save()
        c.translate(p.x, p.y)
        c.scale(u, u)
        c.translate(-432f, -270f)                       // bros berada di jari

        ribbonCloth(c, KupuAssets.tap[0], 370f, age, 0f, alpha)
        ribbonCloth(c, KupuAssets.tap[1], 740f, age, 1.7f, alpha)

        // empat pita kupu-kupu: membuka, lalu mengepak makin pelan
        val open = back((age - 40f) / 380f, 1.8f)
        val beat = sin(age / 75f) * exp(-age / 600f) + 0.18f * sin(age / 230f)
        val lowBeat = sin((age - 70f) / 75f) * exp(-age / 600f) + 0.18f * sin((age - 180f) / 230f)
        val low = -20f * (1f - open) + 5f * lowBeat
        val up = 30f * (1f - open) + 8f * beat
        fun wing(i: Int, angle: Float, px: Float, py: Float) {
            c.save()
            c.rotate(angle, px, py)
            sprite(c, KupuAssets.tap[i], 0f, 0f, 864f, 1152f, alpha)
            c.restore()
        }
        wing(2, low, 400f, 300f)
        wing(3, -low, 464f, 300f)
        wing(4, up, 405f, 212f)
        wing(5, -up, 459f, 212f)
        // lubang bros menyala: pendaran, inti kuning-putih, bros, lalu silau tipis di atas cincin emas
        val glow = smooth(age / 160f)
        val shine = glow * (0.92f + 0.08f * sin(age / 90f))
        sprite(c, KupuAssets.aura, 0f, 0f, 864f, 1152f, alpha * shine)
        sprite(c, KupuAssets.core, 0f, 0f, 864f, 1152f, alpha * glow)
        sprite(c, KupuAssets.tap[6], 0f, 0f, 864f, 1152f, alpha)
        sprite(c, KupuAssets.aura, 0f, 0f, 864f, 1152f, 0.55f * alpha * shine, screen)
        c.restore()
    }

    /** Pita panjang sebagai kain: pangkal (y 370) diam, makin ke ujung makin bebas. */
    private fun ribbonCloth(c: Canvas, bmp: Bitmap?, len: Float, age: Float, phase: Float, alpha: Float) {
        if (bmp == null) return
        val strength = 0.4f + 0.6f * exp(-age / 650f)
        for (row in 0..RIBBON) {
            val y = 1152f * row / RIBBON
            val s = ((y - 370f) / len).coerceIn(0f, 1f)
            val dx = 30f * s.pow(1.4f) * sin(age / 135f - s * 3.6f + phase) * strength
            val o = row * 4
            ribbon[o] = dx; ribbon[o + 1] = y
            ribbon[o + 2] = 864f + dx; ribbon[o + 3] = y
        }
        paint.alpha = alphaOf(alpha)
        c.drawBitmapMesh(bmp, 1, RIBBON, ribbon, 0, null, 0, paint)
    }

    private fun alphaOf(a: Float) = (a.coerceIn(0f, 1f) * 255f).toInt()

    private fun smooth(v: Float): Float {
        val k = v.coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }

    /** 0 -> 1 dengan sedikit melewati tujuan; s makin besar, makin jauh lewatnya. */
    private fun back(v: Float, s: Float): Float {
        val k = v.coerceIn(0f, 1f) - 1f
        return 1f + (s + 1f) * k * k * k + s * k * k
    }

    private companion object {
        const val DEG = (180.0 / Math.PI).toFloat()
        const val TAU = (2.0 * Math.PI).toFloat()
        const val HOLD_MS = 220L
        const val TAP_MS = 1500f
        const val CLOCK_FADE_MS = 220f
        const val TRAIL_MS = 480f
        const val MAX_GHOSTS = 14
        const val FLY_MS = 900f
        const val MAX_FLIES = 40

        // urutan jarum (milidetik sejak jam muncul)
        const val HANDS_AT = 220f
        const val WIND_AT = 1350f
        const val WIND_MS = 400f
        const val SPIN_AT = WIND_AT + WIND_MS + 120f
        const val SPIN_MS = 900f

        const val FIRE = 200
        val FIRE_STOPS = floatArrayOf(8f, 0f, 18f, 62f, 8f, 150f, 142f, 60f, 255f, 228f, 200f, 255f)

        // sayap: koordinat pada sayap.webp (sisi kiri; kanan dicerminkan)
        const val WING_DP = 270f
        const val WING_SPAN = 828f
        const val CX = 586f
        const val CY = 330f
        val BLADE = floatArrayOf(188f, 233f, 319f, 206f, 177f, 235f, 336f, 588f, 390f, 260f, 177f, 290f)
        val PIVOT = floatArrayOf(500f, 242f, 490f, 258f, 562f, 268f)
        val TIP = floatArrayOf(200f, 425f, 200f, 800f, 400f, 535f)
        val SWING = floatArrayOf(22f, 11f, 10f)

        // kain
        val WAVE = floatArrayOf(32f, 48f, 27f)
        const val BEND = 165f
        const val PULL = 85f
        val NODES = floatArrayOf(0.34f, 0.67f, 1f)
        val SPRING = floatArrayOf(21f, 15f, 10.5f)
        const val MESH = 16
        const val RIBBON = 32
        const val GLOW_PASS = 0
        const val GAP_PASS = 1
        const val BLADE_PASS = 2

        /** Warna kupu-kupu kecil: pangkal, tengah, ujung. */
        val TINTS = listOf(
            intArrayOf(0xFFF5EBF0.toInt(), 0xFF5FE1E1.toInt(), 0xFF0F508C.toInt()),
            intArrayOf(0xFFFFD2E4.toInt(), 0xFFB4B4E1.toInt(), 0xFF2891C3.toInt()),
            intArrayOf(0xFFE8FFFA.toInt(), 0xFF3CEEE8.toInt(), 0xFF1473A5.toInt())
        )
    }
}
