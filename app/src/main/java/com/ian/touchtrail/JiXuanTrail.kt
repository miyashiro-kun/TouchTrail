package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Gambar Ji Xuan: lembar 4x3, sama dengan versi PC. Aura dan emas disimpan setengah ukuran. */
object JiXuanAssets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }
    val bird by lazy { load(R.drawable.jixuan_bird) }
    val aura by lazy { load(R.drawable.jixuan_aura) }
    val gold by lazy { load(R.drawable.jixuan_gold) }
    val talisman by lazy { load(R.drawable.jixuan_talisman) }
    val talismanAura by lazy { load(R.drawable.jixuan_talisman_aura) }
    val wind by lazy { load(R.drawable.jixuan_wind) }
}

/** Geser: burung hitam berurat emas mengepak di jari, menjatuhkan kertas jimat hitam. */
class JiXuanTrail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private var x = 0f
    private var y = 0f
    private var startX = 0f
    private var startY = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var shownAt = -1L
    private var movedAt = 0L
    private var heading = 0f // derajat: 0 = atas, 90 = kanan
    private var target = 0f
    private var dropX = 0f
    private var dropY = 0f

    /** Umur [age] dan [life] dalam milidetik; kecepatan dalam piksel per detik. */
    private class Paper(val x: Float, val y: Float, val vx: Float, val vy: Float, val life: Float,
                        val size: Float, val angle: Float, val spin: Float, val phase: Float) {
        var age = 0f
        var lean = Math.toDegrees(atan2(vy, vx).toDouble()).toFloat() // arah ekor angin
    }
    private val papers = ArrayList<Paper>()
    private val box = RectF(-40f, -75f, 40f, 75f)
    private val paper = Rect()
    private val gale = Rect()
    private val tail = RectF(-140f, -50f, 60f, 50f)
    private val halo = RectF(-60f, -112.5f, 60f, 112.5f) // aura 1,5x lebih luas

    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF(0f, 0f, 480f, 460f)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        this.x = x; this.y = y
        if (first) { startX = x; startY = y; shownAt = -1L }
    }

    override fun hasLive() = papers.isNotEmpty()

    private fun between(a: Float, b: Float) = a + (b - a) * rnd()

    /** Jatuhkan kertas berjarak rata di sepanjang geseran, juga saat geserannya cepat. */
    private fun shed() {
        val gap = 40f * d
        for (i in 0 until 24) {
            val len = hypot(x - dropX, y - dropY)
            if (len < gap) return
            val ux = (x - dropX) / len
            val uy = (y - dropY) / len
            dropX += ux * gap
            dropY += uy * gap
            if (papers.size >= 40) papers.removeAt(0)
            // tersentak berlawanan arah geseran
            val bx = -ux * 90f
            val by = -uy * 90f
            papers.add(Paper(dropX + between(-10f, 10f) * d, dropY + between(-10f, 10f) * d,
                (bx + between(-55f, 55f)) * d, (by + between(-55f, 40f)) * d, between(1700f, 2500f),
                between(0.65f, 1.05f), between(-35f, 35f), between(-120f, 120f), between(0f, 6.28f)))
        }
    }

    private fun drawPapers(c: Canvas, dt: Long) {
        val iterator = papers.iterator()
        while (iterator.hasNext()) {
            val q = iterator.next()
            q.age += dt
            if (q.age >= q.life) { iterator.remove(); continue }
            val t = q.age / 1000f
            val alpha = minOf(q.age / 100f, (q.life - q.age) / 600f).coerceIn(0f, 1f)
            // sentakan awal cepat teredam, lalu terbawa angin, naik turun, dan jatuh pelan
            val push = (1f - exp(-2.5f * t)) / 2.5f
            val gust = sin(t * 2.7f + q.phase) * 12f + sin(t * 5.3f + q.phase * 2f) * 4f
            val lift = sin(t * 3.9f + q.phase * 1.7f) * 8f
            val s = 26f * d * q.size / 112f // tinggi kertas 26 dp, kira-kira sebesar kepala burung
            val flip = 0.75f + 0.25f * abs(cos(t * 4.2f + q.phase))
            // pose lengkungan bergulir terus, jadi kertasnya mengibas
            val pose = (t * 17f + q.phase / 6.2832f * 16f).toInt() % 16
            paper.set(pose % 8 * 80, pose / 8 * 150, (pose % 8 + 1) * 80, (pose / 8 + 1) * 150)
            val px = q.x + q.vx * push + (22f * t * t + gust) * d
            val py = q.y + q.vy * push + (13f * t * t + 11f * t + lift) * d
            // ekor angin berbelok bertahap ke arah hanyutan (tanpa goyangan gust), maksimal 90 derajat/detik
            val slow = exp(-2.5f * t)
            val vx = q.vx * slow + 44f * t * d
            val vy = q.vy * slow + (26f * t + 11f) * d
            val sec = dt / 1000f
            val diff = ((Math.toDegrees(atan2(vy, vx).toDouble()).toFloat() - q.lean) % 360f + 540f) % 360f - 180f
            q.lean += (diff * (sec / 0.35f).coerceAtMost(1f)).coerceIn(-90f * sec, 90f * sec)
            val step = (t * 20f + q.phase * 3f).toInt() % 16
            gale.set(step % 4 * 200, step / 4 * 100, (step % 4 + 1) * 200, (step / 4 + 1) * 100)
            c.save()
            c.translate(px, py)
            c.rotate(q.lean)
            c.scale(0.25f * d * q.size, 0.39f * d * q.size) // ekor dibuat pendek
            image.alpha = (255 * alpha).toInt()
            JiXuanAssets.wind?.let { c.drawBitmap(it, gale, tail, image) }
            c.restore()
            c.save()
            c.translate(px, py)
            c.rotate(q.angle + q.spin * t + sin(t * 3.3f + q.phase) * 35f)
            c.scale(s * flip, s)
            image.alpha = (140 * alpha * (0.8f + 0.2f * sin(q.age / 90f + q.phase))).toInt()
            JiXuanAssets.talismanAura?.let { c.drawBitmap(it, paper, halo, image) }
            image.alpha = (255 * alpha).toInt()
            JiXuanAssets.talisman?.let { c.drawBitmap(it, paper, box, image) }
            c.restore()
        }
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        // kertas digambar dulu (di belakang burung) dan tetap jatuh setelah jari lepas
        if (head() != null && shownAt >= 0L) shed()
        drawPapers(c, dt)
        if (strokes.isNotEmpty()) drawBird(c, now, dt)
    }

    private fun drawBird(c: Canvas, now: Long, dt: Long) {
        // baru muncul setelah benar-benar digeser
        if (shownAt < 0L) {
            if (head() == null || hypot(x - startX, y - startY) <= 14f * d) return
            shownAt = now; movedAt = now
            target = degrees(x - startX, y - startY); heading = target
            anchorX = x; anchorY = y
            dropX = startX; dropY = startY
            shed()
        }
        val alpha = fade(now) * ((now - shownAt) / 140f).coerceIn(0f, 1f)
        if (head() != null) steer(now, dt)
        if (alpha <= 0f) return

        var t = now % FLAP_MS
        var frame = 0
        for ((index, ms) in FLAP) {
            if (t < ms) { frame = index; break }
            t -= ms
        }
        fun wave(ms: Float) = sin((now % 1_000_000L) / ms * 2f * PI.toFloat())
        val s = 190f * d / 440f // bentang sayap 190 dp
        sprite(c, JiXuanAssets.aura, frame, 3f * wave(900f) * d, s * (1.07f + 0.03f * wave(700f)), 0.5f * alpha)
        sprite(c, JiXuanAssets.aura, frame, 0f, s * (1f + 0.02f * wave(520f)), alpha)
        sprite(c, JiXuanAssets.bird, frame, 0f, s, alpha)
        sprite(c, JiXuanAssets.gold, frame, 0f, s, alpha * (0.5f + 0.2f * wave(1100f)))
    }

    private fun degrees(dx: Float, dy: Float) = Math.toDegrees(atan2(dx, -dy).toDouble()).toFloat()

    /** Arahkan burung ke arah geseran; diam sebentar = kembali tegak. */
    private fun steer(now: Long, dt: Long) {
        val dx = x - anchorX
        val dy = y - anchorY
        if (hypot(dx, dy) > 10f * d) {
            target = degrees(dx, dy); anchorX = x; anchorY = y; movedAt = now
        } else if (now - movedAt > 350L) target = 0f
        val diff = ((target - heading) % 360f + 540f) % 360f - 180f // putaran terpendek
        heading = (heading + diff * (dt / 110f).coerceIn(0f, 1f)) % 360f
    }

    private fun sprite(c: Canvas, sheet: Bitmap?, frame: Int, shift: Float, s: Float, alpha: Float) {
        if (sheet == null) return
        val w = sheet.width / 4
        val h = sheet.height / 3
        src.set(frame % 4 * w, frame / 4 * h, (frame % 4 + 1) * w, (frame / 4 + 1) * h)
        image.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        c.save()
        c.translate(x + shift, y)
        c.rotate(heading)
        c.scale(s, s)
        c.translate(-240f, -185f) // titik tengah badan
        c.drawBitmap(sheet, src, dst, image)
        c.restore()
    }

    private companion object {
        /** Urutan kepakan: frame di lembar (mulai 0) ke lama tampil (ms); sama dengan versi PC. */
        val FLAP = listOf(0 to 95L, 1 to 75L, 2 to 70L, 5 to 75L, 6 to 80L, 8 to 100L, 9 to 75L, 10 to 85L)
        val FLAP_MS = FLAP.sumOf { it.second }
    }
}
