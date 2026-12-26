package com.ian.touchtrail

import android.content.Context
import android.graphics.*
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import kotlin.random.Random
import kotlin.math.*

private const val TAU = (2.0 * PI).toFloat()
private const val PURPLE = 0xFFAA50FF.toInt()
private const val HALO = 0xFFE4E0FF.toInt()

object RobinAssets {
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }
    fun soundVolume(): Float = app?.let { if (Prefs.robinSound(it)) Prefs.robinVolume(it) else 0f } ?: 1f
    private fun load(id: Int): Bitmap? = app?.let { BitmapFactory.decodeResource(it.resources, id) }
    val root by lazy { load(R.drawable.robin_root) }
    val feathers by lazy { // lurus sampai sangat melengkung, pendar sudah menyatu di gambar
        listOf(R.drawable.robin_feather_0, R.drawable.robin_feather_1,
            R.drawable.robin_feather_2, R.drawable.robin_feather_3).map { load(it) }
    }
    val body by lazy { load(R.drawable.robin_body) }
    val wingL by lazy { load(R.drawable.robin_wing_l) }
    val wingR by lazy { load(R.drawable.robin_wing_r) }
    // lambang ketukan: semua lapisan 512x512 dan saling menumpuk
    val tapBase by lazy { load(R.drawable.robin_tap_base) }
    val chainL by lazy { load(R.drawable.robin_tap_chain_l) }
    val chainR by lazy { load(R.drawable.robin_tap_chain_r) }
    val starR by lazy { load(R.drawable.robin_tap_star_r) }
    val starS by lazy { load(R.drawable.robin_tap_star_s) }
}

/** Piano sintetis; nada tiap ketukan berurutan, sama dengan versi PC. */
private object RobinPiano {
    private const val RATE = 44100
    private const val E5 = 659.25f
    private const val C5 = 523.25f
    private const val F5 = 698.46f
    private const val G5 = 783.99f
    private val tune = floatArrayOf(
        E5, E5, E5, C5, E5, F5, F5, E5, C5,
        E5, E5, E5, E5, C5, E5, E5, 493.88f,
        E5, E5, C5, E5, F5, F5, E5, 987.77f, 880f, G5, F5)
    private var step = 0
    private val tracks = HashMap<Float, AudioTrack>() // hanya disentuh di thread suara
    private val handler by lazy { Handler(HandlerThread("robin-piano").apply { start() }.looper) }

    fun prepare() { handler.post { for (f in tune) track(f) } }

    fun next() {
        val volume = RobinAssets.soundVolume()
        if (volume <= 0f) return
        val f = tune[step]
        step = (step + 1) % tune.size
        handler.post {
            val t = track(f) ?: return@post
            try { t.stop(); t.reloadStaticData(); t.setVolume(volume); t.play() } catch (_: Exception) { }
        }
    }

    private fun track(f: Float): AudioTrack? = tracks[f] ?: try {
        val pcm = ShortArray(RATE * 8 / 5) { n ->
            val t = n / RATE.toFloat()
            var sum = 0f
            for ((i, amp) in floatArrayOf(1f, 0.45f, 0.25f, 0.12f, 0.07f).withIndex()) {
                val k = i + 1f
                val hz = f * k * sqrt(1f + 0.0004f * k * k)
                sum += amp * exp(-t * (1.6f + 1.3f * i)) * 0.5f * (sin(TAU * hz * t) + sin(TAU * hz * 1.0015f * t))
            }
            val x = sum * min(t / 0.004f, 1f) * ((1.6f - t) / 0.15f).coerceIn(0f, 1f) * 0.35f
            (x / (1f + abs(x)) * 32767f).toInt().toShort()
        }
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build().also { it.write(pcm, 0, pcm.size); tracks[f] = it }
    } catch (_: Exception) { null }
}

/**
 * Ketuk: lambang dan not emas. Tahan (diam): tongkat dan spiral paranada. Geser: hanya garis melodi
 * yang mengikuti jejak jari, plus bulu dan not. Ketuk berbunyi piano; tahan/geser memutar RobinSong.
 */
class RobinTrail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private val u = d * 0.72f // satuan ukuran, dikecilkan untuk layar HP

    private class Part(val kind: Int, val x: Float, val y: Float, val vx: Float, val vy: Float,
                       val size: Float, val phase: Float, val shape: Int) { var born = -1L }
    private val parts = ArrayList<Part>()

    private var downAt = 0L
    private var downX = 0f
    private var downY = 0f
    private var x = 0f
    private var y = 0f
    private var dropX = 0f
    private var dropY = 0f
    private var moved = false
    private var holding = false
    private var shownAt = -1L
    // kemiringan 3D tongkat: vektor -1..1 searah geseran, beserta posisi jari di frame sebelumnya
    private var leanX = 0f
    private var leanY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var aimX = 0f // arah geseran terakhir, bertahan selama jari ditahan
    private var aimY = 0f
    private val lean = Matrix()
    private val level = FloatArray(MusicLevel.BANDS)
    private val usual = FloatArray(MusicLevel.BANDS)

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val box = RectF()

    private var ribbon: Ribbon? = null

    // geser: jejak jari (x, y, waktu; terbaru di belakang), pengenal gerakan, dan tampil-tidaknya tongkat
    private val trail = ArrayDeque<FloatArray>()
    private val born = ArrayDeque<Long>()
    private var restX = 0f
    private var restY = 0f
    private var movedAt = -1L
    private var spiralFrom = 0L
    private var staffFrom = 0L
    private var vis = 0f // tongkat dan spiral: 0 = tersembunyi (sedang digeser), 1 = tampil

    private var finger = false  // jari asli menempel (bukan contoh di kartu)
    private var singing = false // jari ini sedang memutar lagu
    private var tapped = false

    init { RobinPiano.prepare() }

    override fun onPress() { finger = true }
    override fun onUnpress() { finger = false; singing = false; RobinSong.release(this) }

    /** Hanya ketukan jari asli (bukan contoh di kartu) yang berbunyi piano. */
    override fun onTap() { if (tapped) RobinPiano.next(); tapped = false }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        this.x = x; this.y = y
        if (first) {
            downAt = SystemClock.uptimeMillis(); downX = x; downY = y; dropX = x; dropY = y
            moved = false; holding = true; tapped = false; shownAt = -1L
            restX = x; restY = y; movedAt = -1L; trail.clear(); born.clear()
        } else if (hypot(x - downX, y - downY) > 14f * d) moved = true
    }

    override fun onEnd() {
        if (holding && !moved && shownAt < 0L && SystemClock.uptimeMillis() - downAt < HOLD_MS) {
            tapped = true
            parts.removeAll { it.kind == EMBLEM } // satu lambang saja saat diketuk beruntun
            ribbon = Ribbon(u) // pita baru untuk tiap ketukan
            add(EMBLEM, downX, downY, 0f, 0f, 114f * u) // 40% lebih kecil dari 190
            val count = ((2 + (rnd() * 3).toInt()) * amount).roundToInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val side = i - (count - 1) / 2f
                add(GOLD_NOTE, downX + side * 14f * u, downY - 6f * u, side * 0.05f * u,
                    -(0.08f + 0.08f * rnd()) * u, (4.5f + 2f * rnd()) * u)
            }
            sparks(downX, downY, (12 * amount).roundToInt(), 44f)
        }
        holding = false
    }

    override fun hasLive() = parts.isNotEmpty()

    private fun add(kind: Int, px: Float, py: Float, vx: Float, vy: Float, size: Float) {
        if (parts.size >= 140) parts.removeAt(0)
        parts.add(Part(kind, px, py, vx, vy, size, rnd() * TAU, (rnd() * 3).toInt().coerceAtMost(2)))
    }

    private fun sparks(px: Float, py: Float, count: Int, spread: Float) = repeat(count) {
        val a = rnd() * TAU
        val r = (0.2f + 0.8f * rnd()) * spread * u
        add(SPARK, px + cos(a) * r, py + sin(a) * r, cos(a) * 0.03f * u, sin(a) * 0.03f * u, (3f + 5f * rnd()) * u)
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        // kenali geser: jari menjauh dari titik acuan
        val real = SystemClock.uptimeMillis()
        var before: FloatArray? = null // titik diam terakhir, pangkal jejak baru
        if (holding && hypot(x - restX, y - restY) > 14f * d) {
            before = floatArrayOf(restX, restY)
            restX = x; restY = y; movedAt = real
        }
        val dragging = movedAt >= 0L && real - movedAt < IDLE_MS
        if (shownAt < 0L && holding && head() != null && (moved || real - downAt >= HOLD_MS)) {
            shownAt = now
            leanX = 0f; leanY = 0f; aimX = 0f; aimY = 0f; lastX = x; lastY = y
            if (moved) before = floatArrayOf(downX, downY)
            staffFrom = now; spiralFrom = now + 350L; vis = if (dragging) 0f else 1f
        }
        // lagu baru mulai setelah dipastikan tahan/geser, jadi ketukan hanya berbunyi piano
        if (finger && holding && shownAt >= 0L && !singing) { singing = true; RobinSong.press(this) }
        while (born.isNotEmpty() && now - born.first() > TRAIL_MS) { born.removeFirst(); trail.removeFirst() }
        if (holding && shownAt >= 0L) {
            if (dragging) {
                if (trail.isEmpty()) before?.let { trail.addLast(it); born.addLast(now) }
                val last = trail.lastOrNull()
                if (last == null || hypot(x - last[0], y - last[1]) > 4f * u) {
                    trail.addLast(floatArrayOf(x, y)); born.addLast(now)
                }
                vis = (vis - dt / SWAP_MS).coerceAtLeast(0f)
            } else if (vis < 1f) {
                staffFrom = now; spiralFrom = now; vis = 1f // muncul lagi saat diam
            }
        }
        val alpha = fade(now)
        if (shownAt >= 0L && strokes.isNotEmpty() && alpha > 0f) {
            if (holding && hypot(x - dropX, y - dropY) > 60f * u / amount) { dropX = x; dropY = y; shed() }
            listen(dt)
            follow(dt)
            spiral(c, now, (now - spiralFrom).toFloat(), alpha * vis)
            melodyTrail(c, now, alpha)
            staff(c, now, (now - staffFrom).toFloat(), alpha * vis) // hanya saat diam
        }
        drawParts(c, now)
    }

    private fun shed() {
        val px = x + (rnd() - 0.5f) * 90f * u
        val py = y + (rnd() * 60f - 20f) * u
        add(FEATHER, px, py, (rnd() - 0.5f) * 0.08f * u, (0.01f + 0.04f * rnd()) * u, (14f + 10f * rnd()) * u)
        sparks(px, py, 2, 26f)
        if (rnd() < 0.3f) add(NOTE, x + (rnd() - 0.5f) * 110f * u, y + (rnd() - 0.5f) * 60f * u,
            (rnd() - 0.5f) * 0.1f * u, (rnd() * 0.07f - 0.06f) * u, (3.5f + 1.5f * rnd()) * u)
    }

    /** Condongkan tongkat ke arah geseran; kembali tegak saat jari diam. */
    private fun follow(dt: Long) {
        if (dt <= 0L) return
        val dx = x - lastX // lastX/lastY = titik acuan arah
        val dy = y - lastY
        val moveLen = hypot(dx, dy)
        if (moveLen > 10f * d) { // abaikan getaran kecil jari
            aimX = dx / moveLen; aimY = dy / moveLen
            lastX = x; lastY = y
        }
        val k = min(dt / 120f, 1f)
        leanX += (aimX - leanX) * k
        leanY += (aimY - leanY) * k
    }

    /** Perspektif di sekitar tengah tongkat (194, 215): sisi yang searah geseran menjauh. */
    private fun tilt(): Matrix {
        val len = hypot(leanX, leanY)
        lean.reset()
        if (len < 0.001f) return lean
        val ux = leanX / len
        val uy = leanY / len
        val angle = min(len, 1f) * MAX_TILT
        val co = cos(angle)
        val p = sin(angle) / DEPTH
        lean.setValues(floatArrayOf(
            co * ux * ux + uy * uy, (co - 1f) * ux * uy, 0f,
            (co - 1f) * ux * uy, co * uy * uy + ux * ux, 0f,
            p * ux, p * uy, 1f))
        lean.preTranslate(-194f, -215f)
        lean.postTranslate(194f, 215f)
        lean.postRotate(leanX * ROLL, 194f, 215f) // puncak ikut condong ke kiri/kanan
        return lean
    }

    /** Butuh sakelar musik (Equalizer) menyala; bila mati, not mengalir rata. */
    private fun listen(dt: Long) {
        for (b in level.indices) {
            val heard = (MusicLevel.level(b) ?: 0f).coerceIn(0f, 1f)
            level[b] += (heard - level[b]) * min(dt * if (heard > level[b]) 0.04f else 0.009f, 1f)
            usual[b] += (heard - usual[b]) * min(dt * 0.002f, 1f)
        }
    }

    private fun radius(t: Float) = 34f * u * (250f / 34f).pow(t)
    private fun gap(t: Float) = max(radius(t) * 0.036f, 1.8f * u)
    private fun taper(t: Float): Float {
        val k = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
        return 1f - k * k * (3f - 2f * k)
    }

    private fun spiral(c: Canvas, now: Long, age: Float, alpha: Float) {
        if (age <= 0f || alpha <= 0f) return
        val grown = 1f - (1f - (age / 1000f).coerceAtMost(1f)).pow(3)
        val spin = -(now % (2600.0 * 2 * PI).toLong()) / 2600f
        fun angle(t: Float) = t * 2.5f * TAU + spin

        for (n in 0 until 30) {
            val from = n / 30f
            if (from >= grown) break
            val to = min((n + 1) / 30f, grown)
            val a = alpha * taper((from + to) / 2f / grown)
            if (a <= 0.01f) continue
            path.rewind()
            for (line in -2..2) for (s in 0..8) {
                val t = from + (to - from) * s / 8f
                val r = radius(t) + line * gap(t)
                val px = x + r * cos(angle(t))
                val py = y + r * sin(angle(t))
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            stroke(c, path, HALO, 0.09f * a, 8f * u)
            stroke(c, path, HALO, 0.22f * a, 3.6f * u)
            stroke(c, path, Color.WHITE, 0.95f * a, 1.2f * u)
        }

        for (i in 0 until 30) { // kelap-kelip
            val t = (i * 0.618034f) % 1f
            if (t > grown) continue
            val shine = max(0f, sin((now % 100_000L) / (150f + (i % 7) * 35f) + i * 2.4f)).pow(3)
            val r = radius(t) + ((i * 0.38197f) % 1f - 0.5f) * 9f * gap(t)
            glowing(c, star, x + r * cos(angle(t)), y + r * sin(angle(t)),
                (3f + (i % 4) * 1.4f) * u * (0.4f + 0.6f * shine), 0f, HALO, alpha * shine * max(taper(t / grown), 0.25f))
        }

        val flowing = (14 * amount).roundToInt()
        for (i in 0 until flowing) { // not mengalir, naik turun mengikuti irama
            val t = (i / flowing.toFloat() + (now % 22000L) / 22000f) % 1f
            if (t > grown) continue
            val band = i * MusicLevel.BANDS / flowing
            val hit = hit(band)
            val r = radius(t) + hit * gap(t) * 4.5f
            val edge = min(t / 0.06f, (1f - t) / 0.08f).coerceIn(0f, 1f)
            radiant(c, notes[i % 3], x + r * cos(angle(t)), y + r * sin(angle(t)), gap(t) * 0.95f * (1f + 0.35f * hit),
                Color.WHITE, alpha * edge * max(taper(t / grown), 0.15f))
        }
    }

    /** Level suara satu pita jadi kekuatan loncatan not, 0..1. */
    private fun hit(band: Int) = min(level[band] * 0.45f + max(level[band] - usual[band], 0f) * 2f, 1f)

    /** Garis melodi saat geser: paranada bergelombang di sepanjang jejak, dengan kilau dan not. */
    private fun melodyTrail(c: Canvas, now: Long, alpha: Float) {
        if (trail.isEmpty()) return
        // sampel ulang dari jari ke ekor
        val step = 7f * u
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        xs.add(x); ys.add(y)
        var fx = x
        var fy = y
        var walked = 0f
        var next = step
        for (i in trail.indices.reversed()) {
            val (tx, ty) = trail[i]
            val len = hypot(tx - fx, ty - fy)
            while (len > 0f && next <= walked + len && next <= TRAIL_MAX * u) {
                val k = (next - walked) / len
                xs.add(fx + (tx - fx) * k); ys.add(fy + (ty - fy) * k)
                next += step
            }
            walked += len; fx = tx; fy = ty
        }
        val n = xs.size
        if (n < 3) return
        repeat(4) { // belokan tajam dibulatkan supaya garis tidak saling menyilang
            var px = xs[0]
            var py = ys[0]
            for (i in 1 until n - 1) {
                val cx = xs[i]
                val cy = ys[i]
                xs[i] = px * 0.25f + cx * 0.5f + xs[i + 1] * 0.25f
                ys[i] = py * 0.25f + cy * 0.5f + ys[i + 1] * 0.25f
                px = cx; py = cy
            }
        }
        val nx = FloatArray(n)
        val ny = FloatArray(n)
        for (i in 0 until n) {
            val a = max(i - 2, 0)
            val b = min(i + 2, n - 1)
            val len = max(hypot(xs[b] - xs[a], ys[b] - ys[a]), 0.001f)
            nx[i] = (ys[b] - ys[a]) / len
            ny[i] = -(xs[b] - xs[a]) / len
        }
        val total = (n - 1) * step
        val ends = min(total / (60f * u), 1f)
        val gap = 6.5f * u
        val time = (now % 1_000_000L).toFloat()
        val out = FloatArray(2)
        // titik pada jarak s dari jari, digeser offset tegak lurus jejak
        fun at(s: Float, offset: Float) {
            val f = (s / step).coerceIn(0f, (n - 1).toFloat())
            val i = min(f.toInt(), n - 2)
            val k = f - i
            val o = offset + sin(s / (26f * u) - time / 170f) * 7f * u * min(s / (90f * u), 1f) // gelombang
            out[0] = xs[i] + (xs[i + 1] - xs[i]) * k + (nx[i] + (nx[i + 1] - nx[i]) * k) * o
            out[1] = ys[i] + (ys[i + 1] - ys[i]) * k + (ny[i] + (ny[i + 1] - ny[i]) * k) * o
        }

        val chunks = (n / 3).coerceIn(1, 30)
        for (chunk in 0 until chunks) {
            val from = chunk / chunks.toFloat()
            val to = (chunk + 1) / chunks.toFloat()
            val mid = (from + to) / 2f
            val a = alpha * ends * min(0.3f + mid * total / (60f * u), 1f) * taper(mid)
            if (a <= 0.01f) continue
            val steps = max(ceil((to - from) * total / step).toInt(), 1)
            path.rewind()
            for (line in -2..2) for (s in 0..steps) {
                at((from + (to - from) * s / steps) * total, line * gap)
                if (s == 0) path.moveTo(out[0], out[1]) else path.lineTo(out[0], out[1])
            }
            stroke(c, path, HALO, 0.09f * a, 8f * u)
            stroke(c, path, HALO, 0.22f * a, 3.6f * u)
            stroke(c, path, Color.WHITE, 0.95f * a, 1.2f * u)
        }

        for (i in 0 until 30) { // kelap-kelip
            val t = (i * 0.618034f) % 1f
            val shine = max(0f, sin((now % 100_000L) / (150f + (i % 7) * 35f) + i * 2.4f)).pow(3)
            at(t * total, ((i * 0.38197f) % 1f - 0.5f) * 9f * gap)
            glowing(c, star, out[0], out[1], (3f + (i % 4) * 1.4f) * u * (0.4f + 0.6f * shine), 0f, HALO,
                alpha * ends * shine * max(taper(t), 0.25f))
        }

        // not mengalir dari jari ke ekor; loncatannya mengikuti irama seperti di spiral
        val space = 52f * u
        val flow = (now % 1_000_000L) * 0.07f * u
        val passed = floor(flow / space).toInt()
        var slot = 0
        while (true) {
            val s = slot * space + flow % space
            if (s > total) break
            val id = slot - passed // tetap milik not yang sama selama mengalir
            val hit = hit((id * 7).mod(MusicLevel.BANDS))
            val i = min((s / step).toInt(), n - 1)
            val up = if (ny[i] > 0f) -1f else 1f // loncat ke atas layar
            at(s, up * hit * gap * 4.5f)
            val edge = min(s / (30f * u), (total - s) / (30f * u)).coerceIn(0f, 1f)
            radiant(c, notes[id.mod(3)], out[0], out[1], gap * 0.95f * (1f + 0.35f * hit), Color.WHITE,
                alpha * edge * max(taper(s / total), 0.15f))
            slot++
        }
    }

    private fun popIn(age: Float): Float {
        val k = (age / 240f).coerceIn(0f, 1f)
        return 1f + 2.2f * (k - 1f).pow(3) + 1.2f * (k - 1f).pow(2)
    }

    private fun staff(c: Canvas, now: Long, age: Float, alpha: Float) {
        val a = alpha * (age / 120f).coerceIn(0f, 1f)
        val s = popIn(age) * u * 280f / 696f
        if (a <= 0f || s <= 0f) return
        val cy = y + sin((now % 100_000L) / 420f) * 3f * u

        val r = 90f * u
        fill.shader = RadialGradient(x, cy, r, intArrayOf(0xAAC896FF.toInt(), 0x50C896FF, 0x00C896FF),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        fill.color = Color.BLACK
        fill.alpha = (255 * a).toInt()
        c.drawCircle(x, cy, r, fill)
        fill.shader = null

        val flap = 0.5f - 0.5f * cos((now % 1400L) / 1400f * TAU) // 0 = terangkat, 1 = turun
        c.save()
        c.translate(x - 194f * s, cy - 215f * s)
        c.scale(s, s)
        c.concat(tilt())
        c.saveLayerAlpha(0f, 0f, 400f, 400f, (255 * a).toInt())
        layer(c, RobinAssets.root, 0f, 0f, 0f)
        layer(c, RobinAssets.wingL, -18f * flap, 166f, 292.5f)
        layer(c, RobinAssets.wingR, 22f * flap, 222f, 286.5f)
        layer(c, RobinAssets.body, 0f, 0f, 0f)
        c.restore()
        c.restore()
    }

    private fun layer(c: Canvas, bmp: Bitmap?, turn: Float, px: Float, py: Float) {
        if (bmp == null) return
        c.save()
        c.rotate(turn, px, py)
        box.set(0f, 0f, 400f, 400f)
        c.drawBitmap(bmp, null, box, image)
        c.restore()
    }

    private fun stroke(c: Canvas, p: Path, color: Int, alpha: Float, width: Float) {
        pen.color = color
        pen.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        pen.strokeWidth = width
        c.drawPath(p, pen)
    }

    /** Bentuk bersatuan kecil, digambar dengan dua lapis pendar. */
    private fun glowing(c: Canvas, p: Path, px: Float, py: Float, size: Float, rot: Float, color: Int, alpha: Float) {
        if (size <= 0.05f || alpha <= 0.01f) return
        c.save()
        c.translate(px, py)
        c.rotate(rot)
        c.scale(size, size)
        stroke(c, p, color, 0.14f * alpha, 7f * u / size)
        stroke(c, p, color, 0.32f * alpha, 3f * u / size)
        fill.color = mix(color, Color.WHITE, 0.45f)
        fill.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        c.drawPath(p, fill)
        c.restore()
    }

    /** Not selalu tegak dengan pendar yang lebih kuat. */
    private fun radiant(c: Canvas, p: Path, px: Float, py: Float, size: Float, color: Int, alpha: Float) {
        if (size <= 0.05f || alpha <= 0.01f) return
        c.save()
        c.translate(px, py)
        c.scale(size, size)
        stroke(c, p, color, 0.08f * alpha, 16f * u / size)
        stroke(c, p, color, 0.15f * alpha, 11f * u / size)
        stroke(c, p, color, 0.30f * alpha, 6f * u / size)
        c.restore()
        glowing(c, p, px, py, size, 0f, color, alpha)
    }

    /** Lambang ketukan: diam di tempat; hanya rantai dan bintang gantungnya yang bergoyang. */
    private fun emblem(c: Canvas, px: Float, py: Float, size: Float, t: Float) {
        val alpha = min(t / 80f, (EMBLEM_MS - t) / 350f).coerceIn(0f, 1f)
        val s = popIn(t) * size / 512f
        if (alpha <= 0f || s <= 0f) return
        // pita digambar dulu supaya berada di belakang lambang; selalu menjuntai dari bawah lingkaran
        ribbon?.let {
            c.save()
            c.translate(px, py + 90f * s)
            c.scale(popIn(t), popIn(t))
            it.step(t)
            it.draw(c, alpha)
            c.restore()
        }
        c.save()
        c.translate(px, py)
        c.rotate(EMBLEM_TILT)
        c.translate(-px, -py)
        c.save()
        c.translate(px - 271f * s, py - 246f * s) // (271, 246) = pusat lingkaran pada gambar
        c.scale(s, s)
        c.saveLayerAlpha(0f, 0f, 512f, 512f, (255 * alpha).toInt())
        part(c, RobinAssets.tapBase, null)
        part(c, RobinAssets.chainL, sway(166.25f, 319f, 243.75f, 348f, 0.2f * sin(t / 170f)))
        part(c, RobinAssets.chainR, sway(308.75f, 343f, 360f, 297.25f, 0.2f * sin(t / 170f + 1.7f)))
        part(c, RobinAssets.starR, swing.apply { setRotate(12f * sin(t / 200f), 372.5f, 283f) })
        part(c, RobinAssets.starS, swing.apply { setRotate(12f * sin(t / 200f + 2f), 303.75f, 347.25f) })
        c.restore()
        c.restore()
        c.restore()
    }

    private val swing = Matrix()

    /** Geser sejajar garis antar kedua gantungan (a, b): ujung rantai tetap menempel, bagian tengah berayun. */
    private fun sway(ax: Float, ay: Float, bx: Float, by: Float, k: Float): Matrix {
        val len = hypot(bx - ax, by - ay)
        val ux = (bx - ax) / len
        val uy = (by - ay) / len
        val nx = -uy
        val ny = ux
        val na = nx * ax + ny * ay
        return swing.apply {
            setValues(floatArrayOf(
                1f + k * ux * nx, k * ux * ny, -k * ux * na,
                k * uy * nx, 1f + k * uy * ny, -k * uy * na,
                0f, 0f, 1f))
        }
    }

    private fun part(c: Canvas, bmp: Bitmap?, m: Matrix?) {
        if (bmp == null) return
        c.save()
        if (m != null) c.concat(m)
        c.drawBitmap(bmp, 0f, 0f, image)
        c.restore()
    }

    /** Bulu bergambar: bentuk dipilih acak per bulu, dan sedikit berputar pipih saat melayang. */
    private fun feather(c: Canvas, q: Part, px: Float, py: Float, turn: Float, t: Float, alpha: Float) {
        val bmp = RobinAssets.feathers[(q.phase / TAU * 4f).toInt().coerceIn(0, 3)] ?: return
        val half = q.size * 1.28f
        c.save()
        c.translate(px, py)
        c.rotate(turn)
        c.scale(0.7f + 0.3f * cos(t / 170f + q.phase * 3f), 1f)
        box.set(-half, -half, half, half)
        image.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        c.drawBitmap(bmp, null, box, image)
        image.alpha = 255
        c.restore()
    }

    private fun drawParts(c: Canvas, now: Long) {
        val it = parts.iterator()
        while (it.hasNext()) {
            val q = it.next()
            if (q.born < 0L) q.born = now
            val t = (now - q.born).toFloat()
            val life = when (q.kind) { GOLD_NOTE -> 900f; FEATHER -> 1600f; NOTE -> 1300f; EMBLEM -> EMBLEM_MS; else -> 650f }
            if (t >= life) { it.remove(); continue }
            var px = q.x + q.vx * t
            var py = q.y + q.vy * t
            val fade = 1f - (t / life).pow(3)
            when (q.kind) {
                EMBLEM -> emblem(c, q.x, q.y, q.size, t)
                GOLD_NOTE -> {
                    py += 0.000045f * u * t * t
                    radiant(c, notes[q.shape], px, py, q.size * popIn(t * 1.5f), Color.WHITE, fade)
                }
                NOTE -> {
                    px += sin(t / 200f + q.phase) * 7f * u
                    py += 0.000025f * u * t * t
                    radiant(c, notes[q.shape], px, py, q.size, PURPLE, fade)
                }
                FEATHER -> {
                    px += sin(t / 260f + q.phase) * 16f * u
                    py += 0.000035f * u * t * t
                    val swing = cos(t / 260f + q.phase) * 45f + if (q.phase > PI) 40f else -40f
                    feather(c, q, px, py, swing, t, fade * min(t / 100f, 1f))
                }
                else -> {
                    val twinkle = abs(sin(t / 55f + q.phase))
                    glowing(c, star, px, py + 0.00002f * u * t * t, q.size * (0.35f + 0.65f * twinkle), 0f,
                        Color.WHITE, fade)
                }
            }
        }
    }

    private companion object {
        const val HOLD_MS = 220L
        const val IDLE_MS = 350L   // jari diam selama ini = kembali ke mode tahan
        const val TRAIL_MS = 1100L // umur jejak geser
        const val TRAIL_MAX = 600f // panjang jejak terjauh, dalam satuan u
        const val SWAP_MS = 160f   // lama tongkat dan spiral memudar saat mulai digeser
        const val MAX_TILT = 0.24f // radian, sekitar 14 derajat
        const val ROLL = 7f        // derajat
        const val DEPTH = 700f     // jarak kamera dalam piksel gambar; makin kecil makin terasa 3D
        const val GOLD_NOTE = 0
        const val FEATHER = 1
        const val NOTE = 2
        const val SPARK = 3
        const val EMBLEM = 4
        const val EMBLEM_MS = 1100f
        const val EMBLEM_TILT = 30f // derajat, searah jarum jam

        fun Path.head(px: Float, py: Float) = apply { addOval(px - 1.25f, py - 0.9f, px + 1.25f, py + 0.9f, Path.Direction.CW) }
        fun Path.bar(px: Float, py: Float, w: Float, h: Float) = apply { addRect(px, py, px + w, py + h, Path.Direction.CW) }
        fun Path.shape(vararg p: Float) = apply {
            moveTo(p[0], p[1])
            for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
            close()
        }

        val notes = listOf(
            Path().head(0f, 0f).bar(0.8f, -5f, 0.4f, 5f),
            Path().head(0f, 0f).bar(0.8f, -5f, 0.4f, 5f).shape(1f, -5f, 2f, -3.8f, 3f, -2.8f, 2.7f, -1.4f, 2.4f, -2.8f, 1.2f, -3.6f),
            Path().head(-2f, 0.2f).head(2f, -0.4f).bar(-1.2f, -4.6f, 0.4f, 4.8f).bar(2.8f, -5.2f, 0.4f, 4.8f)
                .shape(-1.2f, -5f, 3.2f, -5.6f, 3.2f, -4.5f, -1.2f, -3.9f))
        val star = Path().shape(0f, -1f, 0.16f, -0.16f, 1f, 0f, 0.16f, 0.16f, 0f, 1f, -0.16f, 0.16f, -1f, 0f, -0.16f, -0.16f)
    }
}

/**
 * Pita kain: rantai titik di garis tengah dengan integrasi Verlet. Titik teratas dijepit di bawah
 * lambang, sisanya jatuh oleh gravitasi dan tertiup angin yang merambat sehingga melengkung dan berkibar.
 * Lebar pita dihitung tegak lurus terhadap rantai. Koordinat relatif terhadap titik jepit.
 */
private class Ribbon(private val u: Float) {
    private val seg = 104f * u / (N - 1)
    // gerak diacak tiap ketukan: arah kibasan, sudut awal, dan pola angin
    private val side = if (Random.nextBoolean()) 1f else -1f
    private val swing = 0.1f + 0.6f * Random.nextFloat()      // radian
    private val breeze = 0.15f + 0.45f * Random.nextFloat()
    private val gust = 0.1f + 0.3f * Random.nextFloat()
    private val period = 90f + 130f * Random.nextFloat()
    private val curl = 0.3f + 0.6f * Random.nextFloat()
    private val phase = TAU * Random.nextFloat()
    // mulai terayun ke sisi berlawanan, sehingga mengibas ke arah angin saat muncul
    private val x = FloatArray(N) { -sin(side * swing) * seg * it }
    private val y = FloatArray(N) { cos(swing) * seg * it }
    private val ox = x.copyOf()
    private val oy = y.copyOf()
    private var time = 0f

    /** Majukan simulasi sampai waktu [t] (ms) dengan langkah tetap. */
    fun step(t: Float) {
        while (time + DT <= t) {
            time += DT
            val g = 0.004f * u * DT * DT
            for (i in 1 until N) {
                val wind = side * (breeze + gust * sin(time / period - i * curl + phase))
                val vx = (x[i] - ox[i]) * 0.94f
                val vy = (y[i] - oy[i]) * 0.94f
                ox[i] = x[i]
                oy[i] = y[i]
                x[i] += vx + g * wind
                y[i] += vy + g
            }
            repeat(6) {
                for (i in 0 until N - 1) link(i, i + 1, seg, 1f)
                for (i in 0 until N - 2) link(i, i + 2, seg * 2f, 0.04f) // tahanan tekuk, lembut
            }
        }
    }

    private fun link(a: Int, b: Int, rest: Float, stiff: Float) {
        val dx = x[b] - x[a]
        val dy = y[b] - y[a]
        val len = hypot(dx, dy)
        if (len < 0.001f) return
        val wa = if (a == 0) 0f else 1f
        val k = stiff * (len - rest) / len / (wa + 1f)
        x[a] += dx * k * wa
        y[a] += dy * k * wa
        x[b] -= dx * k
        y[b] -= dy * k
    }

    private val path = Path()
    private val cloth = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 30f * u, 100f * u,
            intArrayOf(0xFF2A1A63.toInt(), 0xFF4A45B8.toInt(), 0xFF22147A.toInt()), null, Shader.TileMode.CLAMP)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val silver = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Garis menurun pada posisi melintang [f] (0 = tepi kiri, 1 = tepi kanan). */
    private fun column(f: Float, reverse: Boolean, move: Boolean) {
        for (j in 0 until N) {
            val i = if (reverse) N - 1 - j else j
            val a = max(i - 1, 0)
            val b = min(i + 1, N - 1)
            var tx = x[b] - x[a]
            var ty = y[b] - y[a]
            val len = max(hypot(tx, ty), 0.001f)
            tx /= len
            ty /= len
            val side = f - 0.5f
            val across = -side * (16f + 18f * i / (N - 1f)) * u
            val slant = if (i == N - 1) f * 16f * u else 0f // ujung miring
            val px = x[i] + ty * across + tx * slant
            val py = y[i] - tx * across + ty * slant
            if (move && j == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
    }

    fun draw(c: Canvas, alpha: Float) {
        val a = (255 * alpha).toInt()
        path.rewind()
        column(0f, reverse = false, move = true)
        column(1f, reverse = true, move = false)
        path.close()
        cloth.alpha = a
        c.drawPath(path, cloth)
        line.color = 0xFF160A45.toInt()
        line.alpha = a
        line.strokeWidth = 1.6f * u
        c.drawPath(path, line)

        line.color = 0xFFE6CF9A.toInt()
        line.alpha = a
        line.strokeWidth = 1.1f * u
        for (f in floatArrayOf(0.16f, 0.5f, 0.84f)) {
            path.rewind()
            column(f, reverse = false, move = true)
            c.drawPath(path, line)
        }

        // bintang perak delapan ujung, ikut bergerak bersama kain
        path.rewind()
        for (i in 0 until 16) {
            val rad = u * when { i % 2 == 1 -> 2f; i % 4 == 0 -> 9f; else -> 5.5f }
            val ang = i * TAU / 16f
            val px = x[STAR] + rad * sin(ang)
            val py = y[STAR] - rad * cos(ang)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        silver.color = 0xFFE9E6F5.toInt()
        silver.alpha = a
        c.drawPath(path, silver)
    }

    private companion object {
        const val N = 11
        const val STAR = 3
        const val DT = 8f
    }
}
