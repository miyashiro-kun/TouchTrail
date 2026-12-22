package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Tujuh topeng bawaan untuk [MaskTrail] (drawable-nodpi). */
object MaskAssets {
    private val RES = intArrayOf(
        R.drawable.mask_0, R.drawable.mask_1, R.drawable.mask_2, R.drawable.mask_3,
        R.drawable.mask_4, R.drawable.mask_5, R.drawable.mask_6
    )
    private var app: Context? = null
    private var cache: List<Bitmap>? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Dimuat sekali, saat jejak topeng pertama kali dibuat. */
    val masks: List<Bitmap>
        get() = cache ?: app?.let { c ->
            RES.toList().mapNotNull { BitmapFactory.decodeResource(c.resources, it) }.also { cache = it }
        } ?: emptyList()
}

/**
 * Topeng keluar satu per satu (bergiliran) di sepanjang goresan, melayang sambil flip 3D dan berputar, lalu pecah
 * seperti kaca. Tiap topeng muncul disertai sedikit konfeti merah putih. Tanpa aura.
 */
class MaskTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L

    private class Mask(
        var x: Float, var y: Float, val vx: Float, val vy: Float,
        val bmp: Bitmap, val w: Float, val h: Float,
        val rot0: Float, val rotV: Float, val flipDir: Float, val life: Float
    ) { var age = 0f }

    private class Confetti(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        val w: Float, val h: Float, val red: Boolean,
        var rot: Float, val rotV: Float, val flipF: Float, val phase: Float, val life: Float
    ) { var age = 0f }

    private class Shatter(val n: Int, bmp: Bitmap) {
        val cx = FloatArray(n); val cy = FloatArray(n)
        val vx = FloatArray(n); val vy = FloatArray(n)
        val ang = FloatArray(n); val om = FloatArray(n)
        val life = FloatArray(n)
        val rel = FloatArray(n * 6); val tex = FloatArray(n * 6); val out = FloatArray(n * 6)
        var age = 0f
        var maxLife = 0f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
    }

    private val masks = ArrayList<Mask>()
    private val confetti = ArrayList<Confetti>()
    private val shatters = ArrayList<Shatter>()

    private var lastX = 0f
    private var lastY = 0f
    private var acc = 0f
    private var gap = 0f
    private var next = Random.nextInt(7)

    private val cam = Camera()
    private val m3 = Matrix()
    private val mat = Matrix()
    private val tmp = FloatArray(2)
    private val dst = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val backPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_ATOP)   // sisi belakang digelapkan
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.6f * d }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        val s = if (first) 0f else hypot(x - lastX, y - lastY)
        lastX = x; lastY = y
        acc += s
        if (first || acc >= gap) {
            acc = 0f
            gap = (90f + rnd() * 40f) * d
            spawn(x, y)
        }
    }

    private fun sgn(): Float = if (Random.nextBoolean()) 1f else -1f

    private fun spawn(x: Float, y: Float) {
        val all = MaskAssets.masks
        if (all.isEmpty() || masks.size >= 9) return
        val bmp = all[next++ % all.size]
        val h = (46f + rnd() * 12f) * d
        val w = h * bmp.width / bmp.height
        val ang = rnd() * 6.2831855f
        val sp = (4f + rnd() * 8f) * d
        masks.add(Mask(x, y, cos(ang) * sp, sin(ang) * sp, bmp, w, h,
            (rnd() * 2f - 1f) * 20f, sgn() * (6f + rnd() * 16f), sgn(), 2.8f + rnd() * 0.3f))
        pop(x, y, w)
    }

    /** Sedikit konfeti merah putih yang menyembur dari topeng, lalu jatuh berputar. */
    private fun pop(x: Float, y: Float, width: Float) {
        for (i in 0 until 18) {
            if (confetti.size >= 180) return
            val a = rnd() * 6.2831855f
            val v = (70f + rnd() * 130f) * d
            confetti.add(Confetti(
                x + (rnd() - 0.5f) * width * 0.4f, y,
                cos(a) * v, sin(a) * v - 70f * d,
                (3f + rnd() * 2.5f) * d, (5f + rnd() * 4f) * d, i % 2 == 0,
                rnd() * 360f, sgn() * (120f + rnd() * 360f), 7f + rnd() * 9f, rnd() * 6.2831855f,
                0.9f + rnd() * 0.6f))
        }
    }

    override fun hasLive(): Boolean = masks.isNotEmpty() || confetti.isNotEmpty() || shatters.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val ds = dt / 1000f

        // konfeti digambar lebih dulu supaya tampak keluar dari balik topeng
        val drag = (1f - 3f * ds).coerceAtLeast(0f)
        var i = 0
        while (i < confetti.size) {
            val p = confetti[i]
            p.age += ds
            if (p.age >= p.life) { confetti.removeAt(i); continue }
            p.vx *= drag
            p.vy = p.vy * drag + 260f * d * ds
            p.x += p.vx * ds
            p.y += p.vy * ds
            p.rot += p.rotV * ds
            drawConfetti(c, p)
            i++
        }

        i = 0
        while (i < masks.size) {
            val m = masks[i]
            m.age += ds
            if (m.age >= m.life) { shatter(m); masks.removeAt(i); continue }
            m.x += m.vx * ds
            m.y += m.vy * ds
            drawMask(c, m)
            i++
        }

        i = 0
        while (i < shatters.size) {
            val sh = shatters[i]
            sh.age += ds
            if (sh.age >= sh.maxLife) { shatters.removeAt(i); continue }
            drawShatter(c, sh, ds)
            i++
        }
    }

    private fun drawConfetti(c: Canvas, p: Confetti) {
        val a = ((1f - p.age / p.life) / 0.35f).coerceIn(0f, 1f)
        val flip = 0.2f + 0.8f * abs(sin(p.age * p.flipF + p.phase))
        c.save()
        c.translate(p.x, p.y)
        c.rotate(p.rot)
        c.scale(flip, 1f)
        fill.color = withAlpha(if (p.red) 0xFFE0202C.toInt() else 0xFFFFFFFF.toInt(), a)
        c.drawRect(-p.w / 2f, -p.h / 2f, p.w / 2f, p.h / 2f, fill)
        if (!p.red) {   // garis tipis supaya konfeti putih tetap terlihat di wallpaper terang
            edge.color = withAlpha(0xFF808080.toInt(), 0.7f * a)
            c.drawRect(-p.w / 2f, -p.h / 2f, p.w / 2f, p.h / 2f, edge)
        }
        c.restore()
    }

    /** Sudut flip: satu putaran penuh selama umur topeng, melambat saat menghadap depan. */
    private fun flipOf(m: Mask): Float {
        val phi = m.flipDir * 6.2831855f * m.age / m.life
        return phi - 0.55f * sin(phi)
    }

    private fun build3d(m: Mask, th: Float) {
        cam.save()
        cam.setLocation(0f, 0f, -(m.h * 3.4f) / 72f)
        cam.rotateX(8f * sin(1.4f * m.age))
        cam.rotateY(th * 57.29578f)
        cam.getMatrix(m3)
        cam.restore()
    }

    private fun drawMask(c: Canvas, m: Mask) {
        val inT = (m.age / 0.35f).coerceIn(0f, 1f)
        val back = 1.70158f
        val sc = 1f + (back + 1f) * (inT - 1f).pow(3) + back * (inT - 1f).pow(2)
        val a = min(inT * 1.4f, 1f)
        val th = flipOf(m)
        val cs = cos(th)
        if (a <= 0.01f || abs(cs) < 0.03f) return
        build3d(m, th)
        c.save()
        c.translate(m.x, m.y)
        c.rotate(m.rot0 + m.rotV * m.age)
        c.scale(sc, sc)
        c.concat(m3)
        dst.set(-m.w / 2f, -m.h / 2f, m.w / 2f, m.h / 2f)
        val paint = if (cs > 0f) bmpPaint else backPaint
        paint.alpha = (255f * a).toInt()
        c.drawBitmap(m.bmp, null, dst, paint)
        c.restore()
    }

    /** Potong topeng jadi kisi segitiga; bagian transparan bitmap tetap tidak terlihat. */
    private fun shatter(m: Mask) {
        val cols = if (shatters.size >= 4) 6 else 8
        val rows = if (shatters.size >= 4) 6 else 10
        val gx = FloatArray((cols + 1) * (rows + 1))
        val gy = FloatArray((cols + 1) * (rows + 1))
        val cw = m.w / cols
        val ch = m.h / rows
        for (j in 0..rows) for (i in 0..cols) {
            var x = -m.w / 2f + i * cw
            var y = -m.h / 2f + j * ch
            if (i in 1 until cols) x += (rnd() - 0.5f) * cw * 0.75f
            if (j in 1 until rows) y += (rnd() - 0.5f) * ch * 0.75f
            gx[j * (cols + 1) + i] = x
            gy[j * (cols + 1) + i] = y
        }
        build3d(m, flipOf(m))
        mat.set(m3)
        mat.postRotate(m.rot0 + m.rotV * m.age)
        mat.postTranslate(m.x, m.y)

        val sh = Shatter(cols * rows * 2, m.bmp)
        val px = FloatArray(3)
        val py = FloatArray(3)
        var q = 0
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = j * (cols + 1) + i
            val b = a + 1
            val c2 = a + cols + 1
            val d2 = c2 + 1
            for (ids in arrayOf(intArrayOf(a, b, d2), intArrayOf(a, d2, c2))) {
                var mx = 0f
                var my = 0f
                for (v in 0..2) {
                    val lx = gx[ids[v]]
                    val ly = gy[ids[v]]
                    sh.tex[q * 6 + v * 2] = (lx + m.w / 2f) / m.w * m.bmp.width
                    sh.tex[q * 6 + v * 2 + 1] = (ly + m.h / 2f) / m.h * m.bmp.height
                    tmp[0] = lx; tmp[1] = ly
                    mat.mapPoints(tmp)
                    px[v] = tmp[0]; py[v] = tmp[1]
                    mx += tmp[0] / 3f; my += tmp[1] / 3f
                }
                for (v in 0..2) { sh.rel[q * 6 + v * 2] = px[v] - mx; sh.rel[q * 6 + v * 2 + 1] = py[v] - my }
                sh.cx[q] = mx; sh.cy[q] = my
                val dx = mx - m.x
                val dy = my - m.y
                val dist = hypot(dx, dy).coerceAtLeast(0.001f)
                val sp = (50f + rnd() * 200f) * d
                sh.vx[q] = dx / dist * sp
                sh.vy[q] = dy / dist * sp
                sh.om[q] = (rnd() * 2f - 1f) * 10f
                sh.life[q] = 0.7f + rnd() * 0.7f
                if (sh.life[q] > sh.maxLife) sh.maxLife = sh.life[q]
                q++
            }
        }
        shatters.add(sh)
    }

    private fun drawShatter(c: Canvas, sh: Shatter, ds: Float) {
        val drag = (1f - 1.2f * ds).coerceAtLeast(0f)
        for (q in 0 until sh.n) {
            val o = q * 6
            if (sh.age >= sh.life[q]) {
                for (v in 0 until 6) sh.out[o + v] = 0f
                continue
            }
            sh.vx[q] *= drag
            sh.vy[q] *= drag
            sh.cx[q] += sh.vx[q] * ds
            sh.cy[q] += sh.vy[q] * ds
            sh.ang[q] += sh.om[q] * ds
            val s = (1f - sh.age / sh.life[q]).pow(0.6f)
            val ca = cos(sh.ang[q]) * s
            val sa = sin(sh.ang[q]) * s
            for (v in 0..2) {
                val rx = sh.rel[o + v * 2]
                val ry = sh.rel[o + v * 2 + 1]
                sh.out[o + v * 2] = sh.cx[q] + rx * ca - ry * sa
                sh.out[o + v * 2 + 1] = sh.cy[q] + rx * sa + ry * ca
            }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, sh.n * 6, sh.out, 0, sh.tex, 0, null, 0, null, 0, 0, sh.paint)
    }
}
