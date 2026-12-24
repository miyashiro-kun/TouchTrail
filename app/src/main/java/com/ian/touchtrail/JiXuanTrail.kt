package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Gambar Ji Xuan. Burung berupa satu gambar yang dikepakkan lewat mesh. Aura dan emas setengah ukuran. */
object JiXuanAssets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }
    val bird by lazy { load(R.drawable.jixuan_bird_single) }
    /** Empat frame lidah api (2 x 2), tiap frame seukuran kanvas burung (480 x 460). */
    val auras by lazy {
        load(R.drawable.jixuan_aura)?.let { sheet ->
            val w = sheet.width / 2
            val h = sheet.height / 2
            List(4) { Bitmap.createBitmap(sheet, it % 2 * w, it / 2 * h, w, h) }
        }
    }
    val gold by lazy { load(R.drawable.jixuan_gold_single) }
    val talisman by lazy { load(R.drawable.jixuan_talisman) }
    val talismanAura by lazy { load(R.drawable.jixuan_talisman_aura) }
    val talismanBig by lazy { load(R.drawable.jixuan_talisman_big) }
    val wind by lazy { load(R.drawable.jixuan_wind) }
}

/** Geser: burung hitam berurat emas mengepak di jari, menjatuhkan kertas jimat emas.
 *  Tahan: pusaran hitam emas menyedot jimat ke pusat, lalu muncul satu jimat besar beraura. */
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

    private var holding = false
    private var downAt = 0L
    private var holdAge = -1f   // ms; -1 = pusaran tidak aktif
    private var holdLeft = 1f   // memudar bila jari mulai digeser
    private var spawnIn = 0f
    private class Sucked(val angle: Float, val size: Float) { var age = 0f }
    private val sucked = ArrayList<Sucked>()
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val ribbon = Path()
    private val seed = FloatArray(3) // bentuk spiral, diacak tiap hold
    private val bigBox = RectF(-36f, -92f, 36f, 92f)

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
    private var cycle = 0f
    private val verts = FloatArray((COLS + 1) * (ROWS + 1) * 2)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        this.x = x; this.y = y
        if (first) {
            startX = x; startY = y; shownAt = -1L
            holding = true; downAt = SystemClock.uptimeMillis()
            holdAge = -1f; holdLeft = 1f; spawnIn = 0f; sucked.clear()
            for (i in seed.indices) seed[i] = rnd() * 6.2832f
        } else if (hypot(x - startX, y - startY) > 14f * d) holding = false
    }

    override fun onEnd() { holding = false }

    override fun hasLive() = papers.isNotEmpty()

    private fun between(a: Float, b: Float) = a + (b - a) * rnd()

    /** Jatuhkan kertas berjarak rata di sepanjang geseran, juga saat geserannya cepat. */
    private fun shed() {
        val gap = 110f * d / amount
        for (i in 0 until 12) {
            val len = hypot(x - dropX, y - dropY)
            if (len < gap) return
            val ux = (x - dropX) / len
            val uy = (y - dropY) / len
            dropX += ux * gap
            dropY += uy * gap
            if (papers.size >= (14 * amount).toInt().coerceAtLeast(3)) papers.removeAt(0)
            // tersentak berlawanan arah geseran
            val bx = -ux * 90f
            val by = -uy * 90f
            papers.add(Paper(dropX + between(-10f, 10f) * d, dropY + between(-10f, 10f) * d,
                (bx + between(-55f, 55f)) * d, (by + between(-55f, 40f)) * d, between(1200f, 1800f),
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
        if (strokes.isNotEmpty()) drawHold(c, now, dt)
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

        flap(dt)
        fun wave(ms: Float) = sin((now % 1_000_000L) / ms * 2f * PI.toFloat())
        val s = 190f * d / 440f // bentang sayap 190 dp
        // lidah api berganti tiap 90 ms; bentuk sayapnya ikut mesh yang sama dengan burung
        val frame = (now / 90L % 4L).toInt()
        sprite(c, JiXuanAssets.auras?.get((frame + 2) % 4), 3f * wave(900f) * d, s * (1.07f + 0.03f * wave(700f)), 0.5f * alpha)
        sprite(c, JiXuanAssets.auras?.get(frame), 0f, s * (1f + 0.02f * wave(520f)), alpha)
        sprite(c, JiXuanAssets.bird, 0f, s, alpha)
        sprite(c, JiXuanAssets.gold, 0f, s, alpha * (0.5f + 0.2f * wave(1100f)))
    }

    private fun drawHold(c: Canvas, now: Long, dt: Long) {
        if (holdAge < 0f) {
            if (!holding || head() == null || SystemClock.uptimeMillis() - downAt < HOLD_MS) return
            holdAge = 0f
        }
        holdAge += dt
        if (shownAt >= 0L) holdLeft = (holdLeft - dt / 250f).coerceAtLeast(0f)
        val alpha = fade(now) * holdLeft * (holdAge / 250f).coerceAtMost(1f)
        if (alpha <= 0f) return
        val born = ((holdAge - EMERGE_MS) / 400f).coerceIn(0f, 1f) // 0..1 kemunculan jimat besar
        c.save()
        c.translate(startX, startY)

        // satu lengkungan spiral cair: lima garis seperti paranada Robin, emas dibalut glow hitam
        val t = holdAge / 1000f
        val unit = d * (1f - 0.12f * born)
        for (arm in 0 until ARMS) strand(c, t, arm, 0, unit, 18f, DARK, alpha)
        for (arm in 0 until ARMS) for (l in -1..1) strand(c, t, arm, l, unit, 4.5f, DARK, alpha)
        for (arm in 0 until ARMS) for (l in -1..1) strand(c, t, arm, l, unit, if (l == 0) 3f else 1.4f, GOLD, alpha)
        for (arm in 0 until ARMS) strand(c, t, arm, 0, unit, 1f, SHINE, alpha)

        // jimat tersedot: mendekat ke pusat sambil menyusut
        spawnIn -= dt
        if (spawnIn <= 0f && holdAge < EMERGE_MS - SUCK_MS / 2) {
            spawnIn = 220f / amount
            sucked.add(Sucked(rnd() * 6.2832f, 0.8f + 0.4f * rnd()))
        }
        sucked.removeAll { it.age += dt; it.age >= SUCK_MS }
        for (q in sucked) {
            val f = q.age / SUCK_MS
            val r = 130f * d * (1f - f * f)
            val a = q.angle + f * 4.5f
            val s = 56f * d * q.size * (1f - 0.9f * f) / 150f
            c.save()
            c.translate(cos(a) * r, sin(a) * r)
            c.rotate(Math.toDegrees(a.toDouble()).toFloat() + 20f)
            c.scale(s, s)
            paper.set(0, 0, 80, 150)
            image.alpha = (255 * alpha * (f * 6f).coerceAtMost(1f)).toInt()
            JiXuanAssets.talisman?.let { c.drawBitmap(it, paper, box, image) }
            c.restore()
        }

        if (born > 0f) drawBig(c, born, alpha)
        c.restore()
    }

    /** Jimat besar di pusat, beraura asap hitam emas yang sama dengan jejak geser. */
    private fun drawBig(c: Canvas, born: Float, alpha: Float) {
        val t = holdAge / 1000f
        val pop = 1f - (1f - born) * (1f - born) + 0.15f * sin(born * 3.1416f)
        c.save()
        c.translate(0f, sin(t * 3f) * 4f * d)
        c.scale(pop * d, pop * d)
        val step = (t * 20f).toInt()
        for (k in 0 until 8) { // lidah aura naik di kedua sisi
            val side = if (k % 2 == 0) -1f else 1f
            val n = (step + k * 3) % 16
            gale.set(n % 4 * 200, n / 4 * 100, (n % 4 + 1) * 200, (n / 4 + 1) * 100)
            c.save()
            c.translate(side * 30f, 70f - (k / 2) * 42f)
            c.rotate(90f + side * 14f) // ekor angin menjulur ke atas
            c.scale(0.55f, 0.6f)
            image.alpha = (255 * alpha * born).toInt()
            JiXuanAssets.wind?.let { c.drawBitmap(it, gale, tail, image) }
            c.restore()
        }
        image.alpha = (255 * alpha * born).toInt()
        JiXuanAssets.talismanBig?.let { c.drawBitmap(it, null, bigBox, image) }
        c.restore()
    }

    /** Satu garis spiral 1,15 putaran; jari-jari, sudut, dan jarak antar garis bergelombang acak. */
    private fun strand(c: Canvas, t: Float, arm: Int, line: Int, unit: Float, width: Float, color: Int, alpha: Float) {
        val s1 = seed[0] + arm * 2.3f // tiap lengan punya gelombang sendiri
        val s2 = seed[1] + arm * 4.1f
        val s3 = seed[2] + arm * 1.7f
        val turn = arm * 6.2832f / ARMS
        ribbonPaint.color = color
        for (n in 0 until 24) {
            val mid = (n + 0.5f) / 24f
            val k = ((mid - 0.5f) / 0.5f).coerceIn(0f, 1f) // ekor luar memudar
            val thin = (1f - k * k * (3f - 2f * k)) * (mid / 0.12f).coerceAtMost(1f) // ujung meruncing, tetap pekat
            if (thin <= 0.05f) continue
            ribbonPaint.strokeWidth = width * thin * d
            ribbon.rewind()
            for (j in 0..6) {
                val f = (n + j / 6f) / 24f
                val angle = turn + f * 7.2257f - t * 2.4f + 0.22f * sin(f * 5f + t * 1.6f + s3)
                var r = 26f * (155f / 26f).pow(f) * (1f + 0.17f * sin(f * 7f - t * 2.1f + s1) + 0.09f * sin(f * 13f + t * 3.2f + s2))
                r += line * 5.5f * (0.4f + f) * (1f + 0.6f * sin(f * 9f - t * 2.7f + line * 0.8f + s2))
                val x = cos(angle) * r * unit
                val y = sin(angle) * r * unit
                if (j == 0) ribbon.moveTo(x, y) else ribbon.lineTo(x, y)
            }
            ribbonPaint.alpha = (255 * alpha).toInt()
            c.drawPath(ribbon, ribbonPaint)
        }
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

    /** Tekuk gambar: ujung sayap bergerak paling jauh dan sedikit terlambat, ekor ikut berayun. */
    private fun flap(dt: Long) {
        // fase dijumlahkan per frame, jadi kecepatan bisa diatur tanpa loncatan
        cycle = (cycle + dt * speed / FLAP_MS) % 1f
        var p = cycle * 6.2832f
        p += 0.35f * sin(p) // kepakan turun lebih cepat daripada naik
        val up = sin(p)
        val late = sin(p - 0.9f)
        // sudut ayun dalam radian: naik sedikit, turun jauh sampai di bawah badan
        val root = -0.36f + 0.66f * up
        val tip = -0.25f + 0.45f * late
        var i = 0
        for (row in 0..ROWS) for (col in 0..COLS) {
            val x = col * 480f / COLS
            val y = row * 460f / ROWS
            val dx = x - 240f
            val side = if (dx < 0f) -1f else 1f
            val tail = ((y - 205f) / 40f).coerceIn(0f, 1f) * ((80f - abs(dx)) / 40f).coerceIn(0f, 1f)
            val ax = abs(dx) - 22f // jarak dari bahu
            val ay = 165f - y      // positif = di atas bahu
            val u = (ax / 200f).coerceIn(0f, 1f)
            val w = (ax / 55f).coerceIn(0f, 1f) * (1f - tail)
            val a = (root + tip * u) * w
            val rx = ax * cos(a) - ay * sin(a)
            val ry = ax * sin(a) + ay * cos(a)
            val v = ((y - 215f) / 110f).coerceIn(0f, 1f) * tail
            verts[i++] = (if (ax > 0f) 240f + side * (22f + rx) else x) + 8f * sin(p - 2f) * v * v
            verts[i++] = (if (ax > 0f) 165f - ry else y) + 9f * up
        }
    }

    private fun sprite(c: Canvas, bitmap: Bitmap?, shift: Float, s: Float, alpha: Float) {
        if (bitmap == null) return
        image.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        c.save()
        c.translate(x + shift, y)
        c.rotate(heading)
        c.scale(s, s)
        c.translate(-240f, -185f) // titik tengah badan
        c.drawBitmapMesh(bitmap, COLS, ROWS, verts, 0, null, 0, image)
        c.restore()
    }

    private companion object {
        const val HOLD_MS = 220L
        const val ARMS = 3
        val DARK = 0xFF0A0702.toInt()
        val GOLD = 0xFFEEB026.toInt()
        val SHINE = 0xFFFFF0B4.toInt()
        const val SUCK_MS = 800f
        const val EMERGE_MS = 1600f
        const val FLAP_MS = 1200L // satu kepakan
        const val COLS = 32
        const val ROWS = 20
    }
}
