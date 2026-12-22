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
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object Lv999Assets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }
    val digits: List<Bitmap?> by lazy {
        listOf(load(R.drawable.lv999_0), load(R.drawable.lv999_1), load(R.drawable.lv999_2))
    }
    val wing: Bitmap? by lazy { load(R.drawable.lv999_wing) }
}

/** Tap: "999" muncul kiri-tengah-kanan, berkedip sambil naik. Tahan/geser: sayap di jari dengan light trail. */
class Lv999Trail(d: Float) : Trail(d) {
    override val fadeMs = 350L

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

    override fun hasLive() = pops.isNotEmpty()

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
        val head = strokes.lastOrNull()?.pts?.lastOrNull() ?: return
        if (shownAt < 0L) {
            if (!holding || (!moved && SystemClock.uptimeMillis() - downAt < HOLD_MS)) return
            shownAt = now
        }
        val bmp = Lv999Assets.wing ?: return
        val alpha = fade(now)
        val k = ((now - shownAt) / 220f).coerceIn(0f, 1f)
        val pop = 1f + 2.2f * (k - 1f).pow(3) + 1.2f * (k - 1f).pow(2)   // memantul sedikit
        val w = 240f * d * pop
        val s = w / SRC_W
        val flap = 1f + 0.035f * sin((now - shownAt) / 130f)

        // light trail: tiap ujung sayap biru mengulang lintasan jari
        for (i in 0 until TIPS.size step 2) for (side in intArrayOf(-1, 1)) {
            val ox = side * (CX - TIPS[i]) * s * flap
            val oy = (TIPS[i + 1] - CY) * s
            eachRecent(now, 420L) { a, b, q ->
                line.color = 0xFF27D9FF.toInt()
                line.alpha = (90 * q * alpha * k).toInt()
                line.strokeWidth = 11f * d * q
                c.drawLine(a.x + ox, a.y + oy, b.x + ox, b.y + oy, line)
                line.color = 0xFFDDFBFF.toInt()
                line.alpha = (230 * q * alpha * k).toInt()
                line.strokeWidth = 2.6f * d * q
                c.drawLine(a.x + ox, a.y + oy, b.x + ox, b.y + oy, line)
            }
        }
        val left = head.x - CX * s * flap
        val top = head.y - CY * s
        rect.set(left, top, left + SRC_W * s * flap, top + SRC_H * s)
        paint.alpha = (255 * alpha * min(1f, k * 2f)).toInt()
        c.drawBitmap(bmp, null, rect, paint)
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
        // ukuran, pusat, dan ujung biru sayap kiri pada 3.png (2618x1472)
        const val SRC_W = 2618f
        const val SRC_H = 1472f
        const val CX = 1288f
        const val CY = 778f
        val TIPS = floatArrayOf(390f, 105f, 500f, 590f, 515f, 1355f)
    }
}
