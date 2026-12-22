package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
 * jadi konfeti. Tiap topeng muncul disertai sedikit konfeti merah putih. Tanpa aura.
 */
class MaskTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L

    private companion object {
        const val MESH_X = 10
        const val MESH_Y = 8
    }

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
        val flip = FloatArray(n)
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

    private val verts = FloatArray((MESH_X + 1) * (MESH_Y + 1) * 2)
    private val mat = Matrix()
    private val tmp = FloatArray(2)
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
    private fun pop(x: Float, y: Float, width: Float, n: Int = 18) {
        for (i in 0 until n) {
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

    /**
     * Titik ([u], [v]) topeng (-1..1) pada permukaan melengkung, diputar [th] pada sumbu tegak, dimiringkan,
     * lalu diproyeksikan dengan perspektif. Hasil (relatif pusat topeng) ditaruh di [tmp].
     */
    private fun project(m: Mask, th: Float, u: Float, v: Float) {
        val x0 = u * m.w / 2f
        val y0 = v * m.h / 2f
        val z0 = m.w * 0.34f * (1f - u * u) + m.h * 0.05f * (1f - v * v)     // tengah menonjol
        val x = x0 * cos(th) + z0 * sin(th)
        val z1 = -x0 * sin(th) + z0 * cos(th)
        val tilt = 0.14f * sin(1.4f * m.age)
        val y = y0 * cos(tilt) - z1 * sin(tilt)
        val z = y0 * sin(tilt) + z1 * cos(tilt)
        val persp = m.h * 3.4f / (m.h * 3.4f - z)
        tmp[0] = x * persp
        tmp[1] = y * persp
    }

    private fun drawMask(c: Canvas, m: Mask) {
        val inT = (m.age / 0.35f).coerceIn(0f, 1f)
        val back = 1.70158f
        val sc = 1f + (back + 1f) * (inT - 1f).pow(3) + back * (inT - 1f).pow(2)
        val a = min(inT * 1.4f, 1f)
        if (a <= 0.01f) return
        val th = flipOf(m)
        var k = 0
        for (j in 0..MESH_Y) for (i in 0..MESH_X) {
            project(m, th, i * 2f / MESH_X - 1f, j * 2f / MESH_Y - 1f)
            verts[k++] = tmp[0]
            verts[k++] = tmp[1]
        }
        c.save()
        c.translate(m.x, m.y)
        c.rotate(m.rot0 + m.rotV * m.age)
        c.scale(sc, sc)
        val paint = if (cos(th) > 0f) bmpPaint else backPaint
        paint.alpha = (255f * a).toInt()
        c.drawBitmapMesh(m.bmp, MESH_X, MESH_Y, verts, 0, null, 0, paint)
        c.restore()
    }

    /**
     * Topeng pecah jadi potongan konfeti persegi bermotif topeng: menyembur, lalu jatuh sambil berputar dan
     * berbalik. Tiap potongan = dua segitiga (6 titik berurutan di [Shatter]) yang bergerak bersama.
     */
    private fun shatter(m: Mask) {
        val busy = shatters.size >= 4
        val cols = if (busy) 5 else 7
        val rows = if (busy) 7 else 9
        val cw = m.w / cols
        val ch = m.h / rows
        val th = flipOf(m)
        mat.setRotate(m.rot0 + m.rotV * m.age)
        mat.postTranslate(m.x, m.y)

        val sh = Shatter(cols * rows * 2, m.bmp)
        val corner = intArrayOf(0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1)   // dua segitiga satu kotak
        var q = 0
        for (j in 0 until rows) for (i in 0 until cols) {
            val left = -m.w / 2f + i * cw
            val top = -m.h / 2f + j * ch
            project(m, th, (left + cw / 2f) / m.w * 2f, (top + ch / 2f) / m.h * 2f)
            mat.mapPoints(tmp)
            val mx = tmp[0]
            val my = tmp[1]
            val dist = hypot(mx - m.x, my - m.y).coerceAtLeast(0.001f)
            val sp = (60f + rnd() * 190f) * d
            val vx = (mx - m.x) / dist * sp + (rnd() - 0.5f) * 60f * d
            val vy = (my - m.y) / dist * sp - (40f + rnd() * 90f) * d
            val om = (rnd() * 2f - 1f) * 7f
            val life = 1f + rnd() * 0.8f
            for (v in 0 until 6) {
                val lx = left + corner[v * 2] * cw
                val ly = top + corner[v * 2 + 1] * ch
                val o = q * 6 + v * 2                                 // v 3..5 masuk ke segitiga berikutnya
                sh.tex[o] = (lx + m.w / 2f) / m.w * m.bmp.width
                sh.tex[o + 1] = (ly + m.h / 2f) / m.h * m.bmp.height
                project(m, th, lx / m.w * 2f, ly / m.h * 2f)
                mat.mapPoints(tmp)
                sh.rel[o] = tmp[0] - mx
                sh.rel[o + 1] = tmp[1] - my
            }
            for (t in q..q + 1) {
                sh.cx[t] = mx; sh.cy[t] = my
                sh.vx[t] = vx; sh.vy[t] = vy
                sh.om[t] = om; sh.life[t] = life
            }
            sh.flip[q] = 6f + rnd() * 9f
            sh.flip[q + 1] = sh.flip[q]
            if (life > sh.maxLife) sh.maxLife = life
            q += 2
        }
        shatters.add(sh)
        pop(m.x, m.y, m.w, 10)          // sedikit konfeti merah putih ikut menyembur
    }

    private fun drawShatter(c: Canvas, sh: Shatter, ds: Float) {
        val drag = (1f - 3f * ds).coerceAtLeast(0f)
        for (q in 0 until sh.n) {
            val o = q * 6
            if (sh.age >= sh.life[q]) {
                for (v in 0 until 6) sh.out[o + v] = 0f
                continue
            }
            sh.vx[q] *= drag
            sh.vy[q] = sh.vy[q] * drag + 260f * d * ds
            sh.cx[q] += sh.vx[q] * ds
            sh.cy[q] += sh.vy[q] * ds
            sh.ang[q] += sh.om[q] * ds
            // penuh dulu, baru mengecil di 35% umur terakhir
            val s = ((1f - sh.age / sh.life[q]) / 0.35f).coerceIn(0f, 1f)
            val flip = cos(sh.age * sh.flip[q])                    // berbalik seperti kertas
            val ca = cos(sh.ang[q]) * s
            val sa = sin(sh.ang[q]) * s
            for (v in 0..2) {
                val rx = sh.rel[o + v * 2] * flip
                val ry = sh.rel[o + v * 2 + 1]
                sh.out[o + v * 2] = sh.cx[q] + rx * ca - ry * sa
                sh.out[o + v * 2 + 1] = sh.cy[q] + rx * sa + ry * ca
            }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, sh.n * 6, sh.out, 0, sh.tex, 0, null, 0, null, 0, 0, sh.paint)
    }
}
