package com.ian.touchtrail

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Path
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random


/** Jejak biasa dari Geez Launcher (di luar tujuh Special Trail). Warna, panjang, dan pudar memakai satu pengaturan bersama. */
enum class GeezTrail(val id: String, private val idTitle: String, val desc: String) {
    SUMI("sumi", "Tinta Sumi", "Kuas tinta hitam ala kaligrafi Jepang: tebal saat digores pelan, tipis dan kering saat cepat."),
    RIPPLE("ripple", "Riak Air", "Riak melebar di sepanjang goresan, seperti menulis di permukaan air."),
    NEON("neon", "Cahaya Neon", "Garis bercahaya lembut dengan titik terang di ujung jari."),
    EMBER("ember", "Bara Api", "Percikan bara menyala yang naik, berubah warna, lalu padam."),
    SPARKLE("sparkle", "Kilau Bintang", "Taburan bintang kecil yang berkelip dan berputar pelan."),
    AURORA("aurora", "Aurora", "Pita warna pelangi yang mengalir dan memudar di belakang jari."),
    COMET("comet", "Komet", "Kepala terang dengan ekor biru yang meruncing dan debu bintang."),
    BUBBLE("bubble", "Gelembung", "Gelembung sabun melayang naik sambil bergoyang, lalu pecah."),
    LIGHTNING("lightning", "Petir", "Sambaran listrik ungu yang berkedip, kadang bercabang."),
    SAKURA("sakura", "Sakura", "Bunga dan kelopak sakura berbagai bentuk berguguran pelan mengikuti goresan."),
    FIREFLY("firefly", "Kunang-kunang", "Titik cahaya kuning kehijauan yang berdenyut dan melayang acak."),
    HEART("heart", "Hati", "Hati warna-warni yang melayang naik, membesar, lalu menghilang."),
    PIXEL("pixel", "Piksel", "Kotak piksel retro berwarna yang menempel di kisi dan padam bertahap."),
    MATRIX("matrix", "Hujan Digital", "Huruf hijau ala Matrix yang jatuh dari titik goresan."),
    SMOKE("smoke", "Asap", "Kepulan asap lembut yang membesar, naik, dan menipis."),
    SNOW("snow", "Salju", "Kepingan salju enam sisi yang berguguran pelan sambil berputar."),
    FIREWORK("firework", "Kembang Api", "Ledakan percikan warna-warni di sepanjang goresan, lalu jatuh tertarik gravitasi."),
    CONFETTI("confetti", "Konfeti", "Kertas warna-warni yang berhamburan, berputar, dan jatuh."),
    GLITCH("glitch", "Glitch", "Garis merah-hijau-biru yang bergeser dan berkedip seperti layar rusak."),
    HELIX("helix", "DNA Heliks", "Dua untai berpilin dengan anak tangga di sepanjang goresan."),
    CONSTELLATION("constellation", "Rasi Bintang", "Bintang kecil yang saling terhubung garis tipis seperti peta langit."),
    PAW("paw", "Jejak Kaki", "Tapak kaki kucing bergantian kiri-kanan mengikuti arah gerakan."),
    SPLATTER("splatter", "Cipratan Cat", "Bercak cat berwarna cerah lengkap dengan tetesan di sekitarnya."),
    CIRCUIT("circuit", "Sirkuit", "Jalur papan sirkuit bersudut siku dengan titik sambungan bercahaya."),
    RAIN("rain", "Hujan", "Tetesan hujan jatuh dari titik goresan lalu pecah jadi riak kecil."),
    ICE("ice", "Kristal Es", "Pecahan kristal es biru bening yang berkilau dan melayang pelan."),
    ORBIT("orbit", "Orbit Planet", "Matahari kecil di ujung jari dengan tiga planet yang mengorbit."),
    VORTEX("vortex", "Pusaran", "Debu warna yang berputar melingkar dan melebar dari titik goresan."),
    WATERCOLOR("watercolor", "Cat Air", "Noda cat air pastel yang melebar dan berganti warna."),
    CHALK("chalk", "Kapur", "Goresan kapur kasar bertekstur dengan serbuk yang berjatuhan."),
    EQUALIZER("equalizer", "Equalizer", "Batang musik warna-warni yang naik-turun mengikuti irama."),
    CRACK("crack", "Kaca Retak", "Retakan kaca bercabang yang merambat dari titik sentuh."),
    RIBBON("ribbon", "Pita Satin", "Pita dua sisi yang memilin saat bergerak."),
    BUTTERFLY("butterfly", "Kupu-kupu", "Kupu-kupu berwarna lembut yang mengepak dan terbang menjauh."),
    HEX("hex", "Sarang Lebah", "Sel segi enam yang menyala saat disentuh lalu padam."),
    WATERFLOW("waterflow", "Aliran Air", "Aliran air biru yang melebar di belakang jari, lengkap dengan riak lengkung dan percikan."),
    LAVA("lava", "Lava Cair", "Gumpalan lava pijar yang menetes, mendingin dari kuning ke merah, lalu mengerak jadi batu gelap."),
    GEAR("gear", "Roda Gigi", "Roda gigi kuningan berbagai ukuran yang berputar saling berlawanan di sepanjang goresan."),
    NOTE("note", "Not Musik", "Not balok warna-warni melayang naik di atas lima garis paranada yang mengikuti jarimu."),
    ECG("ecg", "Detak Jantung", "Garis monitor jantung hijau dengan lonjakan denyut yang menjalar mengikuti goresan."),
    SERPENT("serpent", "Ular Sisik", "Seekor ular bersisik hijau yang meliuk mengikuti jarimu, lengkap dengan mata dan lidah bercabang."),
    SLASH("slash", "Tebasan Bilah", "Garis energi pedang yang meruncing dengan bulan sabit tebasan melesat searah gerakanmu, lalu menipis dan lenyap bersama serpihan cahaya.");

    /** Judul sesuai bahasa terpilih. */
    val title: String get() = L.t(idTitle)

    fun create(baseDensity: Float, cfg: TrailConfig = TrailConfig.DEFAULT): Trail {
        val density = baseDensity * cfg.size
        val trail: Trail = when (this) {
            SUMI -> SumiTrail(density)
            RIPPLE -> RippleTrail(density)
            NEON -> NeonTrail(density)
            EMBER -> EmberTrail(density)
            SPARKLE -> SparkleTrail(density)
            AURORA -> AuroraTrail(density)
            COMET -> CometTrail(density)
            BUBBLE -> BubbleTrail(density)
            LIGHTNING -> LightningTrail(density)
            SAKURA -> SakuraTrail(density)
            FIREFLY -> FireflyTrail(density)
            HEART -> HeartTrail(density)
            PIXEL -> PixelTrail(density)
            MATRIX -> MatrixTrail(density)
            SMOKE -> SmokeTrail(density)
            SNOW -> SnowTrail(density)
            FIREWORK -> FireworkTrail(density)
            CONFETTI -> ConfettiTrail(density)
            GLITCH -> GlitchTrail(density)
            HELIX -> HelixTrail(density)
            CONSTELLATION -> ConstellationTrail(density)
            PAW -> PawTrail(density)
            SPLATTER -> SplatterTrail(density)
            CIRCUIT -> CircuitTrail(density)
            RAIN -> RainTrail(density)
            ICE -> IceTrail(density)
            ORBIT -> OrbitTrail(density)
            VORTEX -> VortexTrail(density)
            WATERCOLOR -> WatercolorTrail(density)
            CHALK -> ChalkTrail(density)
            EQUALIZER -> EqualizerTrail(density)
            CRACK -> CrackTrail(density)
            RIBBON -> RibbonTrail(density)
            BUTTERFLY -> ButterflyTrail(density)
            HEX -> HexTrail(density)
            WATERFLOW -> WaterFlowTrail(density)
            LAVA -> LavaTrail(density)
            GEAR -> GearTrail(density)
            NOTE -> NoteTrail(density)
            ECG -> EcgTrail(density)
            SERPENT -> SerpentTrail(density)
            SLASH -> SlashTrail(density)
        }
        trail.configure(cfg)
        return trail
    }

    companion object {
        fun fromId(id: String?): GeezTrail = values().firstOrNull { it.id == id } ?: NEON
    }
}

// ───────────────────────── 1. Cahaya Neon ─────────────────────────

class NeonTrail(d: Float) : Trail(d) {
    private val path = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        path.reset()
        for (s in strokes) {
            val p = s.pts
            if (p.size < 2) continue
            path.moveTo(p[0].x, p[0].y)
            for (i in 1 until p.size) {
                val l = p[i - 1]
                val q = p[i]
                path.quadTo(l.x, l.y, (l.x + q.x) / 2f, (l.y + q.y) / 2f)
            }
            path.lineTo(p.last().x, p.last().y)
        }
        line.strokeWidth = 20f * d; line.color = withAlpha(ink, 0.10f * a); c.drawPath(path, line)
        line.strokeWidth = 11f * d; line.color = withAlpha(ink, 0.22f * a); c.drawPath(path, line)
        line.strokeWidth = 3.6f * d; line.color = withAlpha(ink, a); c.drawPath(path, line)
        val h = head()
        if (h != null) {
            dot.color = withAlpha(ink, 0.25f); c.drawCircle(h.x, h.y, 13f * d, dot)
            dot.color = withAlpha(ink, 0.9f); c.drawCircle(h.x, h.y, 5f * d, dot)
        }
    }
}

// ───────────────────────── 2. Tinta Sumi ─────────────────────────

class SumiTrail(d: Float) : Trail(d) {
    override val fadeMs = 1100L
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0B0D.toInt() }
    private var buf = FloatArray(3 * 1024)
    private var cnt = 0

    private fun push(x: Float, y: Float, r: Float) {
        if ((cnt + 1) * 3 > buf.size) buf = buf.copyOf(buf.size * 2)
        val o = cnt * 3
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = r
        cnt++
    }

    private fun build(s: Stroke) {
        val p = s.pts
        val n = p.size
        if (n < 2) return
        // haluskan sedikit supaya goresan tidak bergerigi
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        for (i in 0 until n) {
            val a = p[max(i - 1, 0)]
            val b = p[i]
            val c = p[min(i + 1, n - 1)]
            xs[i] = a.x * 0.25f + b.x * 0.5f + c.x * 0.25f
            ys[i] = a.y * 0.25f + b.y * 0.5f + c.y * 0.25f
        }
        // lebar kuas: pelan = tebal, cepat = tipis
        val maxW = 15f * d
        val minW = 3.2f * d
        val ws = FloatArray(n)
        var w = maxW * 0.55f
        for (i in 0 until n) {
            var v = 0f
            if (i > 0) {
                val dtMs = max(1L, p[i].t - p[i - 1].t).toFloat()
                v = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) / dtMs / d   // dp per ms
            }
            val k = (v / 2f).coerceIn(0f, 1f)
            val target = maxW - (maxW - minW) * k
            w += (target - w) * 0.12f
            ws[i] = w
        }
        // awal goresan: kuas menyentuh kertas
        val head = min(n, 7)
        for (i in 0 until head) ws[i] = ws[i] * (0.4f + 0.6f * (i / head.toFloat()))
        // akhir goresan: kuas diangkat (tome/hane)
        if (s.done) {
            val m = min(n, 14)
            for (j in 0 until m) ws[n - 1 - j] = ws[n - 1 - j] * (0.15f + 0.85f * (j / m.toFloat()))
        }
        for (i in 1 until n) {
            val dx = xs[i] - xs[i - 1]
            val dy = ys[i] - ys[i - 1]
            val seg = hypot(dx, dy)
            val r0 = ws[i - 1] / 2f
            val r1 = ws[i] / 2f
            val step = max(0.9f * d, min(r0, r1) * 0.55f)
            val k = max(1, ceil(seg / step).toInt())
            for (j in 0 until k) {
                val t = j / k.toFloat()
                push(xs[i - 1] + dx * t, ys[i - 1] + dy * t, r0 + (r1 - r0) * t)
            }
        }
        push(xs[n - 1], ys[n - 1], ws[n - 1] / 2f)
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val fa = fade(now)
        if (fa <= 0f) return
        cnt = 0
        for (s in strokes) build(s)
        // tepi tinta meresap (kontras di wallpaper gelap maupun terang)
        halo.color = withAlpha(ink, 0.20f * fa)
        for (i in 0 until cnt) c.drawCircle(buf[i * 3], buf[i * 3 + 1], buf[i * 3 + 2] * 1.3f, halo)
        body.alpha = (255 * fa).toInt()
        for (i in 0 until cnt) c.drawCircle(buf[i * 3], buf[i * 3 + 1], buf[i * 3 + 2], body)
    }
}

// ───────────────────────── 3. Riak Air ─────────────────────────

class RippleTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Ripple(val x: Float, val y: Float, val born: Long, val maxR: Float)

    private val ripples = ArrayList<Ripple>()
    private var lastX = 0f
    private var lastY = 0f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 15f * d) {
            ripples.add(Ripple(x, y, t, (30f + rnd() * 14f) * d))
            if (ripples.size > 70) ripples.removeAt(0)
            lastX = x; lastY = y
        }
    }

    override fun hasLive(): Boolean = ripples.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val water = if (ColorUtils.calculateLuminance(ink) > 0.5) 0xFFA5E8FF.toInt() else 0xFF1976D2.toInt()
        val life = 1300f
        var i = ripples.size - 1
        while (i >= 0) {
            val r = ripples[i]
            val age = max(0L, now - r.born) / life
            if (age >= 1f) { ripples.removeAt(i); i--; continue }
            for (k in 0..2) {
                val p = ((age - k * 0.13f) / 0.61f).coerceIn(0f, 1f)
                if (p <= 0f) continue
                val eased = 1f - (1f - p).pow(3)
                val rad = r.maxR * eased * (1f - k * 0.22f)
                val al = (1f - p).pow(1.5f) * (0.85f - k * 0.22f)
                if (k == 0) {
                    fill.color = withAlpha(water, 0.10f * (1f - p))
                    c.drawCircle(r.x, r.y, rad, fill)
                }
                ring.strokeWidth = ((2.6f - k * 0.5f) * (1f - p * 0.6f) + 0.6f) * d
                ring.color = withAlpha(water, al)
                c.drawCircle(r.x, r.y, rad, ring)
            }
            i--
        }
        val h = head()
        if (h != null) {
            fill.color = withAlpha(water, 0.35f); c.drawCircle(h.x, h.y, 9f * d, fill)
            fill.color = withAlpha(water, 0.9f); c.drawCircle(h.x, h.y, 4f * d, fill)
        }
    }
}

// ───────────────────────── 4. Bara Api ─────────────────────────

class EmberTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Ember(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val size: Float) {
        var age = 0f
    }

    private val embers = ArrayList<Ember>()
    private var lastX = 0f
    private var lastY = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun spawn(x: Float, y: Float) {
        if (embers.size >= 450) return
        embers.add(Ember(
            x + (rnd() - 0.5f) * 6f * d, y + (rnd() - 0.5f) * 6f * d,
            (rnd() - 0.5f) * 60f * d, -(25f + rnd() * 110f) * d,
            450f + rnd() * 800f, (1.4f + rnd() * 3.6f) * d
        ))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y
            for (i in 0 until 4) spawn(x, y)
            return
        }
        val dist = hypot(x - lastX, y - lastY)
        val steps = (dist / (5f * d)).toInt()
        if (steps > 0) {
            for (i in 1..steps) {
                val f = i / (steps + 1f)
                spawn(lastX + (x - lastX) * f, lastY + (y - lastY) * f)
            }
            lastX = x; lastY = y
        }
    }

    override fun hasLive(): Boolean = embers.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        // inti api: garis panas yang cepat mendingin
        eachRecent(now, 380L) { a, b, k ->
            line.strokeWidth = (1.5f + 4.5f * k) * d
            line.color = withAlpha(mix(0xFFE8341C.toInt(), 0xFFFFF3B0.toInt(), k), k)
            c.drawLine(a.x, a.y, b.x, b.y, line)
        }
        val h = head()
        if (h != null) {
            spawn(h.x, h.y)
            dot.color = withAlpha(0xFFFFB74D.toInt(), 0.35f); c.drawCircle(h.x, h.y, 11f * d, dot)
            dot.color = withAlpha(0xFFFFF8E1.toInt(), 0.95f); c.drawCircle(h.x, h.y, 4f * d, dot)
        }
        val sec = dt / 1000f
        var i = embers.size - 1
        while (i >= 0) {
            val e = embers[i]
            e.age += dt
            if (e.age >= e.life) { embers.removeAt(i); i--; continue }
            e.x += e.vx * sec
            e.y += e.vy * sec
            e.vx += (rnd() - 0.5f) * 400f * d * sec
            e.vy *= (1f - 0.6f * sec)
            val p = e.age / e.life
            val col = if (p < 0.5f) mix(0xFFFFF176.toInt(), 0xFFFF9100.toInt(), p * 2f)
            else mix(0xFFFF9100.toInt(), 0xFFD32F2F.toInt(), (p - 0.5f) * 2f)
            val al = (1f - p).pow(0.8f)
            val r = e.size * (1f - 0.65f * p)
            dot.color = withAlpha(col, al * 0.22f); c.drawCircle(e.x, e.y, r * 2.6f, dot)
            dot.color = withAlpha(col, al); c.drawCircle(e.x, e.y, r, dot)
            i--
        }
    }
}

// ───────────────────────── 5. Kilau Bintang ─────────────────────────

class SparkleTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Spark(
        var x: Float, var y: Float, val size: Float, val life: Float,
        var rot: Float, val rotV: Float, val vx: Float, val vy: Float, val color: Int, val phase: Float
    ) { var age = 0f }

    private val sparks = ArrayList<Spark>()
    private var lastX = 0f
    private var lastY = 0f
    private val palette = intArrayOf(
        0xFFFFD54F.toInt(), 0xFFFF80AB.toInt(), 0xFF80D8FF.toInt(),
        0xFFFFFFFF.toInt(), 0xFFB388FF.toInt(), 0xFF69F0AE.toInt()
    )
    private val star = Path().apply {
        for (i in 0 until 8) {
            val ang = Math.toRadians((i * 45 - 90).toDouble())
            val r = if (i % 2 == 0) 1f else 0.26f
            val px = (kotlin.math.cos(ang) * r).toFloat()
            val py = (kotlin.math.sin(ang) * r).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private fun spawn(x: Float, y: Float) {
        if (sparks.size >= 260) return
        sparks.add(Spark(
            x + (rnd() - 0.5f) * 18f * d, y + (rnd() - 0.5f) * 18f * d,
            (5f + rnd() * 8f) * d, 600f + rnd() * 600f,
            rnd() * 90f, (rnd() - 0.5f) * 180f,
            (rnd() - 0.5f) * 20f * d, (8f + rnd() * 30f) * d,
            palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)], rnd() * 6.28f
        ))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y
            for (i in 0 until 3) spawn(x, y)
            return
        }
        val dist = hypot(x - lastX, y - lastY)
        val steps = (dist / (10f * d)).toInt()
        if (steps > 0) {
            for (i in 1..steps) {
                val f = i / (steps + 1f)
                spawn(lastX + (x - lastX) * f, lastY + (y - lastY) * f)
            }
            lastX = x; lastY = y
        }
    }

    override fun hasLive(): Boolean = sparks.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        // benang cahaya tipis penghubung
        eachRecent(now, 450L) { a, b, k ->
            line.strokeWidth = (0.8f + 2f * k) * d
            line.color = withAlpha(0xFFFFC107.toInt(), 0.55f * k)
            c.drawLine(a.x, a.y, b.x, b.y, line)
        }
        val h = head()
        if (h != null && rnd() < 0.5f) spawn(h.x, h.y)
        val sec = dt / 1000f
        val pi = 3.14159265f
        var i = sparks.size - 1
        while (i >= 0) {
            val s = sparks[i]
            s.age += dt
            if (s.age >= s.life) { sparks.removeAt(i); i--; continue }
            s.x += s.vx * sec
            s.y += s.vy * sec
            s.rot += s.rotV * sec
            val p = s.age / s.life
            val sc = sin(pi * p).coerceAtLeast(0f).pow(0.6f)
            val tw = (0.72f + 0.28f * sin(s.age * 0.02f + s.phase)).coerceIn(0f, 1f)
            val r = s.size * sc
            fill.color = withAlpha(s.color, 0.18f * tw)
            c.drawCircle(s.x, s.y, r * 1.15f, fill)
            fill.color = withAlpha(s.color, tw)
            c.save()
            c.translate(s.x, s.y)
            c.rotate(s.rot)
            c.scale(r, r)
            c.drawPath(star, fill)
            c.restore()
            i--
        }
    }
}

// ───────────────────────── 6. Aurora ─────────────────────────

class AuroraTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L
    private val hsv = floatArrayOf(0f, 0.6f, 1f)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        eachRecent(now, 1000L) { p, q, k ->
            hsv[0] = (k * 300f + 20f) % 360f
            val col = Color.HSVToColor(hsv)
            line.strokeWidth = (8f + 24f * k) * d; line.color = withAlpha(col, 0.16f * k * a)
            c.drawLine(p.x, p.y, q.x, q.y, line)
            line.strokeWidth = (2f + 6f * k) * d; line.color = withAlpha(col, 0.95f * k * a)
            c.drawLine(p.x, p.y, q.x, q.y, line)
        }
        val h = head()
        if (h != null) {
            dot.color = withAlpha(Color.WHITE, 0.3f); c.drawCircle(h.x, h.y, 12f * d, dot)
            dot.color = withAlpha(Color.WHITE, 0.95f); c.drawCircle(h.x, h.y, 4.5f * d, dot)
        }
    }
}

// ───────────────────────── 7. Komet ─────────────────────────

class CometTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L
    private class Dust(var x: Float, var y: Float, val vx: Float, val vy: Float, val life: Float, val size: Float) { var age = 0f }
    private val dust = ArrayList<Dust>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (dust.size < 200 && rnd() < 0.7f)
            dust.add(Dust(x, y, (rnd() - 0.5f) * 40f * d, (rnd() - 0.5f) * 40f * d, 500f + rnd() * 500f, (1f + rnd() * 1.8f) * d))
    }

    override fun hasLive() = dust.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a > 0f) {
            eachRecent(now, 700L) { p, q, k ->
                val col = mix(0xFF4FC3F7.toInt(), Color.WHITE, k)
                line.strokeWidth = (3f + 16f * k) * d; line.color = withAlpha(col, 0.18f * k * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
                line.strokeWidth = (0.8f + 7f * k) * d; line.color = withAlpha(col, k * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
            }
            val h = head()
            if (h != null) {
                dot.color = withAlpha(0xFF81D4FA.toInt(), 0.3f); c.drawCircle(h.x, h.y, 17f * d, dot)
                dot.color = Color.WHITE; c.drawCircle(h.x, h.y, 6f * d, dot)
            }
        }
        val sec = dt / 1000f
        var i = dust.size - 1
        while (i >= 0) {
            val s = dust[i]
            s.age += dt
            if (s.age >= s.life) { dust.removeAt(i); i--; continue }
            s.x += s.vx * sec; s.y += s.vy * sec
            val p = s.age / s.life
            dot.color = withAlpha(mix(Color.WHITE, 0xFF4FC3F7.toInt(), p), (1f - p) * 0.9f)
            c.drawCircle(s.x, s.y, s.size * (1f - 0.5f * p), dot)
            i--
        }
    }
}

// ───────────────────────── 8. Gelembung ─────────────────────────

class BubbleTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Bub(val x: Float, var y: Float, val r: Float, val vy: Float, val phase: Float, val life: Float) { var age = 0f }
    private val bubbles = ArrayList<Bub>()
    private var lastX = 0f
    private var lastY = 0f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun spawn(x: Float, y: Float) {
        if (bubbles.size >= 120) return
        bubbles.add(Bub(x + (rnd() - 0.5f) * 10f * d, y, (4f + rnd() * 8f) * d, -(25f + rnd() * 50f) * d, rnd() * 6.28f, 1100f + rnd() * 900f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 14f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = bubbles.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val tint = mix(ink, 0xFF4FC3F7.toInt(), 0.6f)
        val sec = dt / 1000f
        var i = bubbles.size - 1
        while (i >= 0) {
            val b = bubbles[i]
            b.age += dt
            if (b.age >= b.life) { bubbles.removeAt(i); i--; continue }
            b.y += b.vy * sec
            val p = b.age / b.life
            val cx = b.x + sin(b.age * 0.004f + b.phase) * 7f * d
            val pop = ((p - 0.88f) / 0.12f).coerceIn(0f, 1f)   // pecah di akhir
            val r = b.r * (1f + 0.6f * pop)
            val al = 1f - pop
            fill.color = withAlpha(tint, 0.12f * al); c.drawCircle(cx, b.y, r, fill)
            ring.strokeWidth = (1.6f - pop) * d; ring.color = withAlpha(tint, 0.85f * al)
            c.drawCircle(cx, b.y, r, ring)
            if (pop == 0f) { fill.color = withAlpha(Color.WHITE, 0.8f); c.drawCircle(cx - r * 0.35f, b.y - r * 0.35f, r * 0.22f, fill) }
            i--
        }
        val h = head()
        if (h != null) { fill.color = withAlpha(tint, 0.5f); c.drawCircle(h.x, h.y, 5f * d, fill) }
    }
}

// ───────────────────────── 9. Petir ─────────────────────────

class LightningTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private val path = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun bolt(ax: Float, ay: Float, bx: Float, by: Float, jitter: Float) {
        val dx = bx - ax
        val dy = by - ay
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len
        path.moveTo(ax, ay)
        for (m in 1..2) {
            val t = m / 3f
            val o = (rnd() - 0.5f) * jitter
            path.lineTo(ax + dx * t + nx * o, ay + dy * t + ny * o)
        }
        path.lineTo(bx, by)
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        path.reset()
        eachRecent(now, 320L) { p, q, _ -> bolt(p.x, p.y, q.x, q.y, 16f * d) }
        val h = head()
        if (h != null && rnd() < 0.35f) {
            val ang = rnd() * 6.28f
            val len = (18f + rnd() * 28f) * d
            bolt(h.x, h.y, h.x + kotlin.math.cos(ang) * len, h.y + sin(ang) * len, 10f * d)
        }
        line.strokeWidth = 14f * d; line.color = withAlpha(0xFF7C4DFF.toInt(), 0.18f * a); c.drawPath(path, line)
        line.strokeWidth = 6f * d; line.color = withAlpha(0xFFB388FF.toInt(), 0.45f * a); c.drawPath(path, line)
        line.strokeWidth = 2.2f * d; line.color = withAlpha(Color.WHITE, a); c.drawPath(path, line)
        if (h != null) {
            dot.color = withAlpha(0xFFB388FF.toInt(), 0.4f); c.drawCircle(h.x, h.y, 13f * d, dot)
            dot.color = Color.WHITE; c.drawCircle(h.x, h.y, 4f * d, dot)
        }
    }
}

// ───────────────────────── 10. Sakura ─────────────────────────

/** Enam bentuk bunga/kelopak sakura (radius satuan ≈ 1, titik pusat di 0,0). */
private object SakuraShapes {
    val all: List<Path> by lazy { listOf(starFlower(), splitFlower(), petalHeart(), petalCurve(), puffyFlower(), scallopFlower()) }

    private fun polar(f: (Float) -> Float): Path {
        val p = Path()
        val n = 90
        for (i in 0 until n) {
            val t = (i * 2.0 * Math.PI / n).toFloat()
            val r = f(t)
            val x = sin(t) * r
            val y = -kotlin.math.cos(t) * r          // t = 0 menghadap atas
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    /** 5 kelopak ramping, ujung membulat. */
    private fun starFlower() = polar { t ->
        0.34f + 0.66f * Math.pow(kotlin.math.abs(kotlin.math.cos(2.5f * t)).toDouble(), 0.6).toFloat()
    }

    /** 5 kelopak terpisah yang bertemu di tengah. */
    private fun splitFlower(): Path {
        val p = Path()
        val petal = Path().apply { addOval(android.graphics.RectF(-0.3f, -1f, 0.3f, 0.05f), Path.Direction.CW) }
        val m = android.graphics.Matrix()
        for (i in 0 until 5) {
            m.reset(); m.setRotate(i * 72f)
            val q = Path(petal); q.transform(m); p.addPath(q)
        }
        return p
    }

    /** Satu kelopak berlekuk di ujung (mirip hati). */
    private fun petalHeart() = Path().apply {
        moveTo(0f, -0.62f)
        cubicTo(0.25f, -1f, 0.9f, -0.9f, 0.82f, -0.15f)
        cubicTo(0.75f, 0.45f, 0.35f, 0.85f, 0f, 1f)
        cubicTo(-0.35f, 0.85f, -0.75f, 0.45f, -0.82f, -0.15f)
        cubicTo(-0.9f, -0.9f, -0.25f, -1f, 0f, -0.62f)
        close()
    }

    /** Satu kelopak melengkung, tidak simetris. */
    private fun petalCurve() = Path().apply {
        moveTo(-0.65f, 0.95f)
        cubicTo(-0.95f, 0.25f, -0.5f, -0.7f, 0.3f, -1f)
        cubicTo(0.85f, -0.7f, 0.95f, -0.15f, 0.55f, 0.35f)
        cubicTo(0.25f, 0.75f, -0.25f, 0.98f, -0.65f, 0.95f)
        close()
    }

    /** Bunga tebal dengan 5 kelopak bulat. */
    private fun puffyFlower() = Path().apply {
        for (i in 0 until 5) {
            val a = Math.toRadians((i * 72 - 90).toDouble())
            addCircle((kotlin.math.cos(a) * 0.52).toFloat(), (sin(a) * 0.52).toFloat(), 0.44f, Path.Direction.CW)
        }
        addCircle(0f, 0f, 0.55f, Path.Direction.CW)
    }

    /** Bunga bulat bergerigi lembut. */
    private fun scallopFlower() = polar { t -> 0.8f + 0.2f * kotlin.math.cos(5f * t) }
}

class SakuraTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Petal(var x: Float, var y: Float, val size: Float, val vy: Float, val sway: Float, val phase: Float,
                         var rot: Float, val rotV: Float, val life: Float, val shape: Int, val color: Int) { var age = 0f }
    private val petals = ArrayList<Petal>()
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pinks = intArrayOf(0xFFFF8FB3.toInt(), 0xFFFF9DBB.toInt(), 0xFFF8BBD0.toInt(), 0xFFFF7BA7.toInt())

    private fun spawn(x: Float, y: Float) {
        if (petals.size >= 140) return
        val sh = SakuraShapes.all.size
        petals.add(Petal(x + (rnd() - 0.5f) * 12f * d, y + (rnd() - 0.5f) * 12f * d, (5f + rnd() * 6f) * d,
            (30f + rnd() * 60f) * d, (15f + rnd() * 30f) * d, rnd() * 6.28f, rnd() * 360f, (rnd() - 0.5f) * 240f,
            1300f + rnd() * 1100f, (rnd() * sh).toInt().coerceAtMost(sh - 1), pinks[(rnd() * pinks.size).toInt().coerceAtMost(pinks.size - 1)]))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 14f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = petals.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        eachRecent(now, 350L) { p, q, k ->
            line.strokeWidth = (0.8f + 2f * k) * d
            line.color = withAlpha(0xFFF48FB1.toInt(), 0.5f * k)
            c.drawLine(p.x, p.y, q.x, q.y, line)
        }
        val sec = dt / 1000f
        var i = petals.size - 1
        while (i >= 0) {
            val s = petals[i]
            s.age += dt
            if (s.age >= s.life) { petals.removeAt(i); i--; continue }
            s.y += s.vy * sec
            s.x += sin(s.age * 0.003f + s.phase) * s.sway * sec
            s.rot += s.rotV * sec
            val p = s.age / s.life
            val al = if (p > 0.7f) (1f - p) / 0.3f else 1f
            val flip = 0.55f + 0.45f * kotlin.math.abs(sin(s.age * 0.004f + s.phase))   // berputar 3D
            c.save()
            c.translate(s.x, s.y); c.rotate(s.rot); c.scale(s.size * flip, s.size)
            fill.color = withAlpha(s.color, al)
            c.drawPath(SakuraShapes.all[s.shape], fill)
            c.restore()
            i--
        }
    }
}

// ───────────────────────── 11. Kunang-kunang ─────────────────────────

class FireflyTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Fly(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val size: Float, val phase: Float) { var age = 0f }
    private val flies = ArrayList<Fly>()
    private var lastX = 0f
    private var lastY = 0f
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun spawn(x: Float, y: Float) {
        if (flies.size >= 90) return
        flies.add(Fly(x + (rnd() - 0.5f) * 16f * d, y + (rnd() - 0.5f) * 16f * d, (rnd() - 0.5f) * 30f * d, (rnd() - 0.5f) * 30f * d,
            1200f + rnd() * 1300f, (1.8f + rnd() * 2.2f) * d, rnd() * 6.28f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 16f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = flies.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        var i = flies.size - 1
        while (i >= 0) {
            val f = flies[i]
            f.age += dt
            if (f.age >= f.life) { flies.removeAt(i); i--; continue }
            f.vx += (rnd() - 0.5f) * 220f * d * sec; f.vy += (rnd() - 0.5f) * 220f * d * sec
            f.vx *= 0.98f; f.vy *= 0.98f
            f.x += f.vx * sec; f.y += f.vy * sec
            val p = f.age / f.life
            val env = sin(3.14159f * p).coerceAtLeast(0f)
            val pulse = 0.55f + 0.45f * sin(f.age * 0.008f + f.phase)
            val a = env * pulse
            dot.color = withAlpha(0xFFC6FF00.toInt(), 0.10f * a); c.drawCircle(f.x, f.y, f.size * 5f, dot)
            dot.color = withAlpha(0xFFEEFF41.toInt(), 0.25f * a); c.drawCircle(f.x, f.y, f.size * 2.4f, dot)
            dot.color = withAlpha(0xFFFFFF8D.toInt(), a); c.drawCircle(f.x, f.y, f.size, dot)
            i--
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(0xFFEEFF41.toInt(), 0.5f); c.drawCircle(h.x, h.y, 5f * d, dot) }
    }
}

// ───────────────────────── 12. Hati ─────────────────────────

class HeartTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Heart(var x: Float, var y: Float, val size: Float, val vy: Float, val sway: Float, val phase: Float,
                         val tilt: Float, val life: Float, val color: Int) { var age = 0f }
    private val hearts = ArrayList<Heart>()
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val palette = intArrayOf(0xFFFF5252.toInt(), 0xFFFF4081.toInt(), 0xFFF06292.toInt(), 0xFFE040FB.toInt(), 0xFFFF80AB.toInt())
    private val shape = Path().apply {
        moveTo(0f, 0.95f)
        cubicTo(-1.35f, 0.05f, -0.95f, -0.95f, 0f, -0.4f)
        cubicTo(0.95f, -0.95f, 1.35f, 0.05f, 0f, 0.95f)
        close()
    }

    private fun spawn(x: Float, y: Float) {
        if (hearts.size >= 90) return
        hearts.add(Heart(x + (rnd() - 0.5f) * 10f * d, y, (5f + rnd() * 7f) * d, -(30f + rnd() * 50f) * d,
            (8f + rnd() * 14f) * d, rnd() * 6.28f, (rnd() - 0.5f) * 40f, 1100f + rnd() * 900f,
            palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 18f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = hearts.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        var i = hearts.size - 1
        while (i >= 0) {
            val h = hearts[i]
            h.age += dt
            if (h.age >= h.life) { hearts.removeAt(i); i--; continue }
            h.y += h.vy * sec
            val p = h.age / h.life
            val x = h.x + sin(h.age * 0.004f + h.phase) * h.sway
            val grow = (p / 0.2f).coerceIn(0f, 1f)
            val al = if (p > 0.65f) (1f - p) / 0.35f else 1f
            c.save()
            c.translate(x, h.y); c.rotate(h.tilt); c.scale(h.size * grow, h.size * grow)
            fill.color = withAlpha(h.color, al); c.drawPath(shape, fill)
            c.restore()
            i--
        }
        val hd = head()
        if (hd != null) { fill.color = withAlpha(0xFFFF4081.toInt(), 0.6f); c.drawCircle(hd.x, hd.y, 4.5f * d, fill) }
    }
}

// ───────────────────────── 13. Piksel ─────────────────────────

class PixelTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Px(val cx: Int, val cy: Int, val born: Long, val color: Int)
    private val pixels = ArrayList<Px>()
    private val cell = 9f * d
    private val hsv = floatArrayOf(0f, 0.75f, 1f)
    private val fill = Paint()
    private var lastCx = Int.MIN_VALUE
    private var lastCy = Int.MIN_VALUE
    private var hue = 0f

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        val cx = (x / cell).toInt()
        val cy = (y / cell).toInt()
        if (cx == lastCx && cy == lastCy) return
        lastCx = cx; lastCy = cy
        hue = (hue + 9f) % 360f
        hsv[0] = hue
        pixels.add(Px(cx, cy, t, Color.HSVToColor(hsv)))
        if (pixels.size > 220) pixels.removeAt(0)
    }

    override fun hasLive() = pixels.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val life = 900f
        var i = pixels.size - 1
        while (i >= 0) {
            val p = pixels[i]
            val age = max(0L, now - p.born) / life
            if (age >= 1f) { pixels.removeAt(i); i--; continue }
            // pudar bertahap ala retro (4 tingkat), mengecil di akhir
            val step = (1f - age) * 4f
            val al = ceil(step) / 4f
            val inset = if (age > 0.75f) cell * 0.22f else cell * 0.08f
            fill.color = withAlpha(p.color, al)
            c.drawRect(p.cx * cell + inset, p.cy * cell + inset, (p.cx + 1) * cell - inset, (p.cy + 1) * cell - inset, fill)
            i--
        }
        val h = head()
        if (h != null) {
            val cx = (h.x / cell).toInt(); val cy = (h.y / cell).toInt()
            fill.color = withAlpha(Color.WHITE, 0.9f)
            c.drawRect(cx * cell, cy * cell, (cx + 1) * cell, (cy + 1) * cell, fill)
        }
    }
}

// ───────────────────────── 14. Hujan Digital ─────────────────────────

class MatrixTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Drop(val x: Float, var y: Float, val vy: Float, val life: Float) {
        var age = 0f
        var lastSwap = 0f
        val chars = CharArray(7) { GLYPHS[(Math.random() * GLYPHS.length).toInt()] }
    }
    private companion object { const val GLYPHS = "0123456789ABCDEFXZ<>=+*" }

    private val drops = ArrayList<Drop>()
    private var lastX = 0f
    private var lastY = 0f
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER; textSize = 14f * d
    }

    private fun spawn(x: Float, y: Float) {
        if (drops.size >= 60) return
        drops.add(Drop(x, y, (140f + rnd() * 160f) * d, 800f + rnd() * 700f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 13f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = drops.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        val step = txt.textSize * 1.05f
        var i = drops.size - 1
        while (i >= 0) {
            val dr = drops[i]
            dr.age += dt
            if (dr.age >= dr.life) { drops.removeAt(i); i--; continue }
            dr.y += dr.vy * sec
            if (dr.age - dr.lastSwap > 90f) {
                dr.lastSwap = dr.age
                dr.chars[(rnd() * dr.chars.size).toInt().coerceAtMost(dr.chars.size - 1)] = GLYPHS[(rnd() * GLYPHS.length).toInt().coerceAtMost(GLYPHS.length - 1)]
            }
            val env = (1f - dr.age / dr.life).coerceIn(0f, 1f)
            for (k in dr.chars.indices) {
                val a = (1f - k / dr.chars.size.toFloat()) * env
                txt.color = if (k == 0) withAlpha(0xFFE8FFE8.toInt(), a) else withAlpha(0xFF00E676.toInt(), a * 0.9f)
                c.drawText(dr.chars, k, 1, dr.x, dr.y - k * step, txt)
            }
            i--
        }
        val h = head()
        if (h != null) { txt.color = withAlpha(0xFF00E676.toInt(), 0.9f); c.drawText("█", h.x, h.y + 5f * d, txt) }
    }
}

// ───────────────────────── 15. Asap ─────────────────────────

class SmokeTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Puff(var x: Float, var y: Float, val vx: Float, val vy: Float, val r0: Float, val life: Float) { var age = 0f }
    private val puffs = ArrayList<Puff>()
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun spawn(x: Float, y: Float) {
        if (puffs.size >= 150) return
        puffs.add(Puff(x + (rnd() - 0.5f) * 8f * d, y + (rnd() - 0.5f) * 8f * d, (rnd() - 0.5f) * 30f * d,
            -(14f + rnd() * 30f) * d, (6f + rnd() * 6f) * d, 1100f + rnd() * 900f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 7f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = puffs.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        val tone = mix(ink, 0xFF9E9E9E.toInt(), 0.55f)
        var i = puffs.size - 1
        while (i >= 0) {
            val p = puffs[i]
            p.age += dt
            if (p.age >= p.life) { puffs.removeAt(i); i--; continue }
            p.x += p.vx * sec; p.y += p.vy * sec
            val t = p.age / p.life
            val r = p.r0 * (1f + 2.6f * t)
            val a = (1f - t) * (1f - t)
            fill.color = withAlpha(tone, 0.20f * a); c.drawCircle(p.x, p.y, r, fill)
            fill.color = withAlpha(tone, 0.20f * a); c.drawCircle(p.x - r * 0.15f, p.y - r * 0.15f, r * 0.6f, fill)
            i--
        }
    }
}

// ───────────────────────── 16. Salju ─────────────────────────

class SnowTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Flake(var x: Float, var y: Float, val size: Float, val vy: Float, val sway: Float, val phase: Float,
                         var rot: Float, val rotV: Float, val life: Float) { var age = 0f }
    private val flakes = ArrayList<Flake>()
    private var lastX = 0f
    private var lastY = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Pola 6 lengan + 2 cabang tiap lengan, radius satuan. */
    private val arms = FloatArray(6 * 3 * 4).also { a ->
        var i = 0
        for (k in 0 until 6) {
            val ang = Math.toRadians(k * 60.0)
            val cx = Math.cos(ang).toFloat(); val cy = Math.sin(ang).toFloat()
            a[i++] = 0f; a[i++] = 0f; a[i++] = cx; a[i++] = cy
            val bx = cx * 0.55f; val by = cy * 0.55f
            for (sgn in intArrayOf(-1, 1)) {
                val b = ang + Math.toRadians(50.0 * sgn)
                a[i++] = bx; a[i++] = by
                a[i++] = bx + Math.cos(b).toFloat() * 0.32f; a[i++] = by + Math.sin(b).toFloat() * 0.32f
            }
        }
    }

    private fun spawn(x: Float, y: Float) {
        if (flakes.size >= 80) return
        flakes.add(Flake(x + (rnd() - 0.5f) * 14f * d, y + (rnd() - 0.5f) * 14f * d, (3f + rnd() * 6f) * d,
            (22f + rnd() * 40f) * d, (10f + rnd() * 22f) * d, rnd() * 6.28f, rnd() * 60f, (rnd() - 0.5f) * 90f, 1500f + rnd() * 1300f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 11f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = flakes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val tone = mix(ink, 0xFF81D4FA.toInt(), 0.45f)
        val sec = dt / 1000f
        var i = flakes.size - 1
        while (i >= 0) {
            val f = flakes[i]
            f.age += dt
            if (f.age >= f.life) { flakes.removeAt(i); i--; continue }
            f.y += f.vy * sec
            f.x += sin(f.age * 0.002f + f.phase) * f.sway * sec
            f.rot += f.rotV * sec
            val p = f.age / f.life
            val al = if (p > 0.7f) (1f - p) / 0.3f else 1f
            if (f.size < 5.5f * d) {
                dot.color = withAlpha(tone, al * 0.9f); c.drawCircle(f.x, f.y, f.size * 0.5f, dot)
            } else {
                c.save(); c.translate(f.x, f.y); c.rotate(f.rot); c.scale(f.size, f.size)
                line.strokeWidth = 1.3f * d / f.size; line.color = withAlpha(tone, al)
                c.drawLines(arms, line)
                c.restore()
            }
            i--
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(tone, 0.6f); c.drawCircle(h.x, h.y, 3.5f * d, dot) }
    }
}

// ───────────────────────── 17. Kembang Api ─────────────────────────

class FireworkTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val color: Int) {
        var age = 0f; var px = x; var py = y
    }
    private class Flash(val x: Float, val y: Float, val color: Int) { var age = 0f }
    private val sparks = ArrayList<Spark>()
    private val flashes = ArrayList<Flash>()
    private val palette = intArrayOf(0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt(), 0xFFE040FB.toInt(), 0xFFFFAB40.toInt())
    private var lastX = 0f
    private var lastY = 0f
    private var dist = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun burst(x: Float, y: Float) {
        if (sparks.size > 360) return
        val col = palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]
        val n = 16
        for (i in 0 until n) {
            val a = (i * 6.2832f / n) + rnd() * 0.3f
            val sp = (70f + rnd() * 100f) * d
            sparks.add(Spark(x, y, kotlin.math.cos(a) * sp, sin(a) * sp, 650f + rnd() * 450f, col))
        }
        flashes.add(Flash(x, y, col))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; dist = 0f; burst(x, y); return }
        dist += hypot(x - lastX, y - lastY); lastX = x; lastY = y
        if (dist >= 75f * d) { dist = 0f; burst(x, y) }
    }

    override fun hasLive() = sparks.isNotEmpty() || flashes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        var j = flashes.size - 1
        while (j >= 0) {
            val f = flashes[j]
            f.age += dt
            if (f.age >= 220f) { flashes.removeAt(j); j--; continue }
            val p = f.age / 220f
            dot.color = withAlpha(f.color, (1f - p) * 0.45f); c.drawCircle(f.x, f.y, (6f + 20f * p) * d, dot)
            j--
        }
        var i = sparks.size - 1
        while (i >= 0) {
            val s = sparks[i]
            s.age += dt
            if (s.age >= s.life) { sparks.removeAt(i); i--; continue }
            s.px = s.x; s.py = s.y
            s.vy += 150f * d * sec
            s.vx *= 0.985f; s.vy *= 0.985f
            s.x += s.vx * sec; s.y += s.vy * sec
            val p = s.age / s.life
            line.strokeWidth = 2f * d * (1f - 0.5f * p); line.color = withAlpha(s.color, (1f - p) * 0.9f)
            c.drawLine(s.px, s.py, s.x, s.y, line)
            dot.color = withAlpha(Color.WHITE, (1f - p) * 0.9f); c.drawCircle(s.x, s.y, 1.2f * d, dot)
            i--
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(Color.WHITE, 0.85f); c.drawCircle(h.x, h.y, 3.5f * d, dot) }
    }
}

// ───────────────────────── 18. Konfeti ─────────────────────────

class ConfettiTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Piece(var x: Float, var y: Float, var vx: Float, var vy: Float, val w: Float, val h: Float,
                         var rot: Float, val rotV: Float, val flip: Float, val life: Float, val color: Int) { var age = 0f }
    private val pieces = ArrayList<Piece>()
    private val palette = intArrayOf(0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt(), 0xFFE040FB.toInt(), 0xFFFF80AB.toInt())
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun spawn(x: Float, y: Float) {
        if (pieces.size >= 130) return
        pieces.add(Piece(x, y, (rnd() - 0.5f) * 140f * d, -(60f + rnd() * 120f) * d, (3f + rnd() * 3f) * d, (5f + rnd() * 5f) * d,
            rnd() * 360f, (rnd() - 0.5f) * 540f, rnd() * 6.28f, 1400f + rnd() * 900f,
            palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 9f * d) { spawn(x, y); spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = pieces.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        var i = pieces.size - 1
        while (i >= 0) {
            val p = pieces[i]
            p.age += dt
            if (p.age >= p.life) { pieces.removeAt(i); i--; continue }
            p.vy += 260f * d * sec; p.vx *= 0.99f; p.vy *= 0.992f
            p.x += p.vx * sec; p.y += p.vy * sec; p.rot += p.rotV * sec
            val q = p.age / p.life
            val al = if (q > 0.7f) (1f - q) / 0.3f else 1f
            val sy = kotlin.math.abs(kotlin.math.cos(p.age * 0.008f + p.flip))
            c.save(); c.translate(p.x, p.y); c.rotate(p.rot); c.scale(1f, 0.25f + 0.75f * sy)
            fill.color = withAlpha(p.color, al)
            c.drawRect(-p.w / 2f, -p.h / 2f, p.w / 2f, p.h / 2f, fill)
            c.restore()
            i--
        }
    }
}

// ───────────────────────── 19. Glitch ─────────────────────────

class GlitchTrail(d: Float) : Trail(d) {
    override val fadeMs = 200L
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE; strokeWidth = 2.6f * d }
    private val bar = Paint()
    private val cols = intArrayOf(0xFFFF1744.toInt(), 0xFF00E676.toInt(), 0xFF00B0FF.toInt())

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        val jit = (now / 50L) % 7L
        eachRecent(now, 450L) { p, q, k ->
            val shift = if (rnd() < 0.10f) (if (rnd() < 0.5f) -1f else 1f) * (10f + rnd() * 16f) * d else 0f
            for (ch in 0 until 3) {
                val off = (ch - 1) * (2.5f + (jit % 3)) * d
                line.color = withAlpha(cols[ch], 0.8f * k * a)
                c.drawLine(p.x + off + shift, p.y, q.x + off + shift, q.y, line)
            }
        }
        val h = head()
        if (h != null) {
            for (ch in 0 until 3) { bar.color = withAlpha(cols[ch], 0.9f); c.drawRect(h.x - 5f * d + (ch - 1) * 3f * d, h.y - 5f * d, h.x + 5f * d + (ch - 1) * 3f * d, h.y + 5f * d, bar) }
            // balok sobekan acak
            if (rnd() < 0.45f) {
                bar.color = withAlpha(cols[(rnd() * 3).toInt().coerceAtMost(2)], 0.85f)
                val w = (20f + rnd() * 50f) * d
                val y = h.y + (rnd() - 0.5f) * 40f * d
                c.drawRect(h.x - w * rnd(), y, h.x + w * rnd(), y + 2f * d, bar)
            }
        }
    }
}

// ───────────────────────── 20. DNA Heliks ─────────────────────────

class HelixTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val c1 = 0xFF40C4FF.toInt()
    private val c2 = 0xFFFF4081.toInt()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        eachRecent(now, 900L) { p, q, k ->
            val dx = q.x - p.x
            val dy = q.y - p.y
            val len = hypot(dx, dy)
            if (len < 0.5f) return@eachRecent
            val nx = -dy / len
            val ny = dx / len
            val amp = (5f + 8f * k) * d
            val ap = amp * sin((p.t % 100000L) * 0.014f)
            val aq = amp * sin((q.t % 100000L) * 0.014f)
            line.strokeWidth = 2.2f * d
            line.color = withAlpha(c1, 0.95f * k * a)
            c.drawLine(p.x + nx * ap, p.y + ny * ap, q.x + nx * aq, q.y + ny * aq, line)
            line.color = withAlpha(c2, 0.95f * k * a)
            c.drawLine(p.x - nx * ap, p.y - ny * ap, q.x - nx * aq, q.y - ny * aq, line)
            line.strokeWidth = 1.2f * d; line.color = withAlpha(Color.WHITE, 0.35f * k * a)
            c.drawLine(q.x + nx * aq, q.y + ny * aq, q.x - nx * aq, q.y - ny * aq, line)
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(Color.WHITE, 0.9f); c.drawCircle(h.x, h.y, 3.5f * d, dot) }
    }
}

// ───────────────────────── 21. Rasi Bintang ─────────────────────────

class ConstellationTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private class Star(val x: Float, val y: Float, val born: Long, val size: Float, val phase: Float)
    private val stars = ArrayList<Star>()
    private var lastX = 0f
    private var lastY = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 1.1f * d }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val life = 1500L
    private val reach = 90f * d

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 17f * d) return
        lastX = x; lastY = y
        stars.add(Star(x + (rnd() - 0.5f) * 10f * d, y + (rnd() - 0.5f) * 10f * d, t, (1.4f + rnd() * 1.8f) * d, rnd() * 6.28f))
        if (stars.size > 80) stars.removeAt(0)
    }

    override fun hasLive() = stars.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        stars.removeAll { now - it.born >= life }
        val tone = mix(ink, 0xFFB3E5FC.toInt(), 0.5f)
        val n = stars.size
        for (i in 0 until n) {
            val a = stars[i]
            val ai = 1f - (now - a.born) / life.toFloat()
            for (j in i + 1 until n) {
                val b = stars[j]
                val dist = hypot(a.x - b.x, a.y - b.y)
                if (dist > reach) continue
                val aj = 1f - (now - b.born) / life.toFloat()
                line.color = withAlpha(tone, (1f - dist / reach) * min(ai, aj) * 0.8f)
                c.drawLine(a.x, a.y, b.x, b.y, line)
            }
        }
        for (s in stars) {
            val al = 1f - (now - s.born) / life.toFloat()
            val tw = 0.7f + 0.3f * sin(now * 0.008f + s.phase)
            dot.color = withAlpha(tone, 0.18f * al * tw); c.drawCircle(s.x, s.y, s.size * 3.2f, dot)
            dot.color = withAlpha(Color.WHITE, al * tw); c.drawCircle(s.x, s.y, s.size, dot)
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(Color.WHITE, 0.9f); c.drawCircle(h.x, h.y, 3.2f * d, dot) }
    }
}

// ───────────────────────── 22. Jejak Kaki ─────────────────────────

class PawTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Print(val x: Float, val y: Float, val rot: Float, val born: Long)
    private val prints = ArrayList<Print>()
    private var prevX = 0f
    private var prevY = 0f
    private var dist = 0f
    private var side = 1f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = android.graphics.RectF(-5.5f, -2.5f, 5.5f, 6.5f)
    private val life = 1700L

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { prevX = x; prevY = y; dist = 0f; return }
        dist += hypot(x - prevX, y - prevY)
        val dx = x - prevX
        val dy = y - prevY
        prevX = x; prevY = y
        if (dist >= 36f * d) {
            dist = 0f
            val h = kotlin.math.atan2(dy, dx)
            val ox = -sin(h) * 7f * d * side
            val oy = kotlin.math.cos(h) * 7f * d * side
            side = -side
            prints.add(Print(x + ox, y + oy, Math.toDegrees(h.toDouble()).toFloat() + 90f, born = t))
            if (prints.size > 40) prints.removeAt(0)
        }
    }

    override fun hasLive() = prints.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        prints.removeAll { now - it.born >= life }
        val tone = mix(ink, 0xFFBCAAA4.toInt(), 0.4f)
        for (p in prints) {
            val age = (now - p.born).toFloat()
            val pop = (age / 160f).coerceIn(0f, 1f)
            val al = if (age > life * 0.5f) (1f - (age - life * 0.5f) / (life * 0.5f)) else 1f
            c.save(); c.translate(p.x, p.y); c.rotate(p.rot); c.scale(d * pop, d * pop)
            fill.color = withAlpha(tone, al * 0.95f)
            c.drawOval(rect, fill)
            c.drawCircle(-6.5f, -5.5f, 2.6f, fill); c.drawCircle(-2.4f, -9.5f, 2.8f, fill)
            c.drawCircle(2.4f, -9.5f, 2.8f, fill); c.drawCircle(6.5f, -5.5f, 2.6f, fill)
            c.restore()
        }
    }
}

// ───────────────────────── 23. Cipratan Cat ─────────────────────────

class SplatterTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Blob(val x: Float, val y: Float, val r: Float, val color: Int, val born: Long, val drops: FloatArray)
    private val blobs = ArrayList<Blob>()
    private val palette = intArrayOf(0xFFFF1744.toInt(), 0xFFFFC400.toInt(), 0xFF00E676.toInt(), 0xFF00B0FF.toInt(), 0xFFD500F9.toInt(), 0xFFFF9100.toInt())
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val life = 1800L

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 24f * d) return
        lastX = x; lastY = y
        val r = (5f + rnd() * 6f) * d
        val n = 5 + (rnd() * 4).toInt()
        val dr = FloatArray(n * 3)
        for (i in 0 until n) {
            val a = rnd() * 6.2832f
            val dd = r * (1.4f + rnd() * 1.6f)
            dr[i * 3] = kotlin.math.cos(a) * dd; dr[i * 3 + 1] = sin(a) * dd; dr[i * 3 + 2] = r * (0.12f + rnd() * 0.22f)
        }
        blobs.add(Blob(x, y, r, palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)], t, dr))
        if (blobs.size > 45) blobs.removeAt(0)
    }

    override fun hasLive() = blobs.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        blobs.removeAll { now - it.born >= life }
        for (b in blobs) {
            val age = (now - b.born).toFloat()
            val pop = (age / 130f).coerceIn(0f, 1f)
            val s = pop * (1f + 0.18f * (1f - pop))
            val al = if (age > life - 500f) (life - age) / 500f else 1f
            fill.color = withAlpha(b.color, al)
            c.drawCircle(b.x, b.y, b.r * s, fill)
            c.drawCircle(b.x + b.r * 0.35f, b.y + b.r * 0.2f, b.r * 0.7f * s, fill)
            var i = 0
            while (i < b.drops.size) {
                c.drawCircle(b.x + b.drops[i] * pop, b.y + b.drops[i + 1] * pop, b.drops[i + 2] * pop, fill)
                i += 3
            }
        }
    }
}

// ───────────────────────── 24. Sirkuit ─────────────────────────

class CircuitTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Node(val x: Float, val y: Float, val px: Float, val py: Float, val link: Boolean, val born: Long, val tint: Int)
    private val nodes = ArrayList<Node>()
    private var lastX = 0f
    private var lastY = 0f
    private var n = 0
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val life = 1500L
    private val tints = intArrayOf(0xFF00E5FF.toInt(), 0xFF69F0AE.toInt())

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 24f * d) return
        nodes.add(Node(x, y, lastX, lastY, !first, t, tints[n++ % 2]))
        lastX = x; lastY = y
        if (nodes.size > 70) nodes.removeAt(0)
    }

    override fun hasLive() = nodes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        nodes.removeAll { now - it.born >= life }
        for (nd in nodes) {
            val al = 1f - (now - nd.born) / life.toFloat()
            if (nd.link) {
                path.reset(); path.moveTo(nd.px, nd.py)
                if (kotlin.math.abs(nd.x - nd.px) >= kotlin.math.abs(nd.y - nd.py)) path.lineTo(nd.x, nd.py) else path.lineTo(nd.px, nd.y)
                path.lineTo(nd.x, nd.y)
                line.strokeWidth = 6f * d; line.color = withAlpha(nd.tint, 0.15f * al); c.drawPath(path, line)
                line.strokeWidth = 1.8f * d; line.color = withAlpha(nd.tint, 0.95f * al); c.drawPath(path, line)
            }
            line.strokeWidth = 1.6f * d; line.color = withAlpha(nd.tint, al); c.drawCircle(nd.x, nd.y, 3.8f * d, line)
            dot.color = withAlpha(Color.WHITE, al); c.drawCircle(nd.x, nd.y, 1.4f * d, dot)
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(0xFF00E5FF.toInt(), 0.5f); c.drawCircle(h.x, h.y, 6f * d, dot) }
    }
}

// ───────────────────────── 25. Hujan ─────────────────────────

class RainTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Drop(val x: Float, var y: Float, val endY: Float, val vy: Float, val len: Float)
    private class Splash(val x: Float, val y: Float) { var age = 0f }
    private val drops = ArrayList<Drop>()
    private val splashes = ArrayList<Splash>()
    private var lastX = 0f
    private var lastY = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val rect = android.graphics.RectF()

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 11f * d) return
        lastX = x; lastY = y
        if (drops.size < 90)
            drops.add(Drop(x + (rnd() - 0.5f) * 10f * d, y, y + (70f + rnd() * 110f) * d, (520f + rnd() * 280f) * d, (12f + rnd() * 12f) * d))
    }

    override fun hasLive() = drops.isNotEmpty() || splashes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val tone = mix(ink, 0xFF4FC3F7.toInt(), 0.6f)
        val sec = dt / 1000f
        var i = drops.size - 1
        while (i >= 0) {
            val dr = drops[i]
            dr.y += dr.vy * sec
            if (dr.y >= dr.endY) {
                splashes.add(Splash(dr.x, dr.endY)); drops.removeAt(i); i--; continue
            }
            line.strokeWidth = 1.6f * d; line.color = withAlpha(tone, 0.85f)
            c.drawLine(dr.x, dr.y - dr.len, dr.x, dr.y, line)
            i--
        }
        var j = splashes.size - 1
        while (j >= 0) {
            val s = splashes[j]
            s.age += dt
            if (s.age >= 450f) { splashes.removeAt(j); j--; continue }
            val p = s.age / 450f
            val r = (3f + 13f * p) * d
            rect.set(s.x - r, s.y - r * 0.38f, s.x + r, s.y + r * 0.38f)
            line.strokeWidth = 1.3f * d; line.color = withAlpha(tone, (1f - p) * 0.85f); c.drawOval(rect, line)
            if (p > 0.25f) {
                val r2 = r * 0.55f
                rect.set(s.x - r2, s.y - r2 * 0.38f, s.x + r2, s.y + r2 * 0.38f)
                line.color = withAlpha(tone, (1f - p) * 0.6f); c.drawOval(rect, line)
            }
            j--
        }
    }
}

/** Angka acak deterministik 0..1 dari dua bilangan (agar tekstur tidak berkedip tiap frame). */
private fun hash01(a: Long, b: Int): Float {
    val x = ((a * 73856093L) xor (b * 19349663L)) and 0xFFFFL
    return x / 65535f
}

// ───────────────────────── 26. Kristal Es ─────────────────────────

class IceTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Shard(var x: Float, var y: Float, val size: Float, var rot: Float, val rotV: Float,
                         val vx: Float, val vy: Float, val phase: Float, val life: Float) { var age = 0f }
    private val shards = ArrayList<Shard>()
    private var lastX = 0f
    private var lastY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val kite = Path().apply { moveTo(0f, -1.7f); lineTo(0.55f, -0.1f); lineTo(0f, 1f); lineTo(-0.55f, -0.1f); close() }
    private val facet = Path().apply { moveTo(0f, -1.7f); lineTo(0f, 1f); moveTo(-0.55f, -0.1f); lineTo(0.55f, -0.1f) }

    private fun spawn(x: Float, y: Float) {
        if (shards.size >= 70) return
        shards.add(Shard(x + (rnd() - 0.5f) * 14f * d, y + (rnd() - 0.5f) * 14f * d, (4f + rnd() * 6f) * d,
            rnd() * 360f, (rnd() - 0.5f) * 80f, (rnd() - 0.5f) * 14f * d, (6f + rnd() * 18f) * d, rnd() * 6.28f, 1300f + rnd() * 1000f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 13f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = shards.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        eachRecent(now, 350L) { p, q, k ->
            line.strokeWidth = (1f + 2.5f * k) * d; line.color = withAlpha(0xFF81D4FA.toInt(), 0.55f * k)
            c.drawLine(p.x, p.y, q.x, q.y, line)
        }
        val sec = dt / 1000f
        var i = shards.size - 1
        while (i >= 0) {
            val s = shards[i]
            s.age += dt
            if (s.age >= s.life) { shards.removeAt(i); i--; continue }
            s.x += s.vx * sec; s.y += s.vy * sec; s.rot += s.rotV * sec
            val p = s.age / s.life
            val pop = (s.age / 140f).coerceIn(0f, 1f)
            val al = if (p > 0.7f) (1f - p) / 0.3f else 1f
            val glint = (0.5f + 0.5f * sin(s.age * 0.01f + s.phase)).pow(3f)
            c.save(); c.translate(s.x, s.y); c.rotate(s.rot); c.scale(s.size * pop, s.size * pop)
            fill.color = withAlpha(0xFF4FC3F7.toInt(), 0.5f * al); c.drawPath(kite, fill)
            edge.strokeWidth = 1.3f * d / s.size; edge.color = withAlpha(Color.WHITE, 0.9f * al); c.drawPath(kite, edge)
            edge.strokeWidth = 0.8f * d / s.size; edge.color = withAlpha(Color.WHITE, 0.4f * al); c.drawPath(facet, edge)
            c.restore()
            if (glint > 0.6f) {
                fill.color = withAlpha(Color.WHITE, (glint - 0.6f) * 2.2f * al)
                c.drawCircle(s.x, s.y, s.size * 0.5f, fill)
            }
            i--
        }
    }
}

// ───────────────────────── 27. Orbit Planet ─────────────────────────

class OrbitTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radii = floatArrayOf(15f, 26f, 38f)
    private val speeds = floatArrayOf(0.0062f, -0.0043f, 0.0031f)
    private val sizes = floatArrayOf(3f, 4.2f, 2.6f)
    private val colors = intArrayOf(0xFF40C4FF.toInt(), 0xFFFF9100.toInt(), 0xFFE040FB.toInt())

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        val pt = strokes.lastOrNull()?.pts?.lastOrNull() ?: return
        eachRecent(now, 600L) { p, q, k ->
            line.strokeWidth = 1.2f * d; line.color = withAlpha(ink, 0.3f * k * a)
            c.drawLine(p.x, p.y, q.x, q.y, line)
        }
        for (i in 0 until 3) {
            val r = radii[i] * d
            line.strokeWidth = 1f * d; line.color = withAlpha(ink, 0.18f * a)
            c.drawCircle(pt.x, pt.y, r, line)
            val ang = now * speeds[i] + i * 2.1f
            val dir = if (speeds[i] > 0f) 1f else -1f
            for (j in 6 downTo 1) {          // ekor planet
                val aj = ang - dir * j * 0.13f
                dot.color = withAlpha(colors[i], 0.55f * (1f - j / 7f) * a)
                c.drawCircle(pt.x + kotlin.math.cos(aj) * r, pt.y + sin(aj) * r, sizes[i] * d * (1f - j * 0.09f), dot)
            }
            dot.color = withAlpha(colors[i], a)
            c.drawCircle(pt.x + kotlin.math.cos(ang) * r, pt.y + sin(ang) * r, sizes[i] * d, dot)
        }
        dot.color = withAlpha(0xFFFFD54F.toInt(), 0.25f * a); c.drawCircle(pt.x, pt.y, 14f * d, dot)
        dot.color = withAlpha(0xFFFFE082.toInt(), a); c.drawCircle(pt.x, pt.y, 5.5f * d, dot)
    }
}

// ───────────────────────── 28. Pusaran ─────────────────────────

class VortexTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Mote(val ox: Float, val oy: Float, val a0: Float, val spin: Float, val rMax: Float, val size: Float, val life: Float) { var age = 0f }
    private val motes = ArrayList<Mote>()
    private var lastX = 0f
    private var lastY = 0f
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 7f * d) return
        lastX = x; lastY = y
        if (motes.size > 230) return
        for (k in 0 until 2)
            motes.add(Mote(x, y, rnd() * 6.28f, (if (rnd() < 0.5f) -1f else 1f) * (0.004f + rnd() * 0.005f),
                (14f + rnd() * 20f) * d, (1.3f + rnd() * 1.8f) * d, 800f + rnd() * 600f))
    }

    override fun hasLive() = motes.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        var i = motes.size - 1
        while (i >= 0) {
            val m = motes[i]
            m.age += dt
            if (m.age >= m.life) { motes.removeAt(i); i--; continue }
            val p = m.age / m.life
            val r = m.rMax * (p.pow(0.7f))
            val ang = m.a0 + m.age * m.spin * 3.2f
            val x = m.ox + kotlin.math.cos(ang) * r
            val y = m.oy + sin(ang) * r
            val col = mix(0xFF40C4FF.toInt(), 0xFFE040FB.toInt(), p)
            dot.color = withAlpha(col, (1f - p) * 0.25f); c.drawCircle(x, y, m.size * 2.6f, dot)
            dot.color = withAlpha(mix(col, Color.WHITE, 0.4f), (1f - p) * 0.95f); c.drawCircle(x, y, m.size * (1f - 0.4f * p), dot)
            i--
        }
        val h = head()
        if (h != null) { dot.color = withAlpha(0xFF40C4FF.toInt(), 0.6f); c.drawCircle(h.x, h.y, 4.5f * d, dot) }
    }
}

// ───────────────────────── 29. Cat Air ─────────────────────────

class WatercolorTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Blot(val x: Float, val y: Float, val r0: Float, val color: Int, val born: Long)
    private val blots = ArrayList<Blot>()
    private var lastX = 0f
    private var lastY = 0f
    private var hue = 190f
    private val hsv = floatArrayOf(0f, 0.5f, 1f)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val life = 1900L

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 9f * d) return
        lastX = x; lastY = y
        hue = (hue + 5f) % 360f
        hsv[0] = hue
        blots.add(Blot(x + (rnd() - 0.5f) * 8f * d, y + (rnd() - 0.5f) * 8f * d, (9f + rnd() * 7f) * d, Color.HSVToColor(hsv), t))
        if (blots.size > 120) blots.removeAt(0)
    }

    override fun hasLive() = blots.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        blots.removeAll { now - it.born >= life }
        for (b in blots) {
            val p = (now - b.born) / life.toFloat()
            val r = b.r0 * (1f + 1.3f * (1f - (1f - p) * (1f - p)))   // melebar lalu melambat
            val al = if (p > 0.6f) (1f - p) / 0.4f else 1f
            fill.color = withAlpha(b.color, 0.17f * al); c.drawCircle(b.x, b.y, r, fill)
            ring.strokeWidth = 1.4f * d; ring.color = withAlpha(mix(b.color, Color.BLACK, 0.25f), 0.28f * al)   // tepi pigmen
            c.drawCircle(b.x, b.y, r, ring)
        }
    }
}

// ───────────────────────── 30. Kapur ─────────────────────────

class ChalkTrail(d: Float) : Trail(d) {
    override val fadeMs = 400L
    private class Dust(var x: Float, var y: Float, val vy: Float, val size: Float, val life: Float) { var age = 0f }
    private val dust = ArrayList<Dust>()
    private var lastX = 0f
    private var lastY = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 12f * d) return
        lastX = x; lastY = y
        if (dust.size < 70) dust.add(Dust(x + (rnd() - 0.5f) * 8f * d, y + 2f * d, (18f + rnd() * 34f) * d, (0.8f + rnd() * 1.2f) * d, 700f + rnd() * 700f))
    }

    override fun hasLive() = dust.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        val tone = mix(ink, 0xFFF5F5DC.toInt(), 0.35f)
        if (a > 0f) eachRecent(now, 1800L) { p, q, k ->
            val dx = q.x - p.x
            val dy = q.y - p.y
            val len = hypot(dx, dy)
            if (len < 0.3f) return@eachRecent
            val nx = -dy / len
            val ny = dx / len
            val al = k.pow(0.6f) * a
            for (j in 0 until 3) {                    // tiga serat kapur sejajar
                val off = (hash01(p.t, j) - 0.5f) * 5f * d
                line.strokeWidth = (1.2f + hash01(q.t, j + 7) * 1.8f) * d
                line.color = withAlpha(tone, (0.35f + 0.5f * hash01(p.t, j + 3)) * al)
                c.drawLine(p.x + nx * off, p.y + ny * off, q.x + nx * off, q.y + ny * off, line)
            }
            for (j in 0 until 2) {                    // bintik kasar
                val off = (hash01(q.t, j + 11) - 0.5f) * 9f * d
                dot.color = withAlpha(tone, 0.6f * al)
                c.drawCircle(q.x + nx * off, q.y + ny * off, 0.8f * d, dot)
            }
        }
        val sec = dt / 1000f
        var i = dust.size - 1
        while (i >= 0) {
            val s = dust[i]
            s.age += dt
            if (s.age >= s.life) { dust.removeAt(i); i--; continue }
            s.y += s.vy * sec
            dot.color = withAlpha(tone, (1f - s.age / s.life) * 0.8f); c.drawCircle(s.x, s.y, s.size, dot)
            i--
        }
    }
}

// ───────────────────────── 31. Equalizer ─────────────────────────

class EqualizerTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Bar(val x: Float, val y: Float, val born: Long, val amp: Float, val phase: Float, val hue: Float, val band: Int)
    private val bars = ArrayList<Bar>()
    private var lastX = 0f
    private var lastY = 0f
    private var n = 0
    private val hsv = floatArrayOf(0f, 0.8f, 1f)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 4f * d }
    private val life = 1300L

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (!first && hypot(x - lastX, y - lastY) < 11f * d) return
        lastX = x; lastY = y
        bars.add(Bar(x, y, t, (22f + rnd() * 26f) * d, rnd() * 6.28f, (n * 14f) % 360f, bandOf(n)))
        n++
        if (bars.size > 60) bars.removeAt(0)
    }

    /** Bolak-balik bass → treble → bass, tanpa lompatan saat berulang. */
    private fun bandOf(i: Int): Int {
        val k = i % (2 * MusicLevel.BANDS - 2)
        return if (k < MusicLevel.BANDS) k else 2 * MusicLevel.BANDS - 2 - k
    }

    override fun hasLive() = bars.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        bars.removeAll { now - it.born >= life }
        for (b in bars) {
            val age = (now - b.born).toFloat()
            val p = age / life
            val pop = (age / 120f).coerceIn(0f, 1f)
            val al = if (p > 0.6f) (1f - p) / 0.4f else 1f
            // bila mengikuti musik dan tidak ada sinyal, batang jadi titik
            val music = if (MusicLevel.enabled) MusicLevel.level(b.band) ?: 0f else null
            val h = pop * if (music != null) (0.1f + 96f * music) * d
                else b.amp * (0.35f + 0.65f * kotlin.math.abs(sin(age * 0.012f + b.phase)))
            hsv[0] = b.hue
            line.color = withAlpha(Color.HSVToColor(hsv), al)
            c.drawLine(b.x, b.y - h / 2f, b.x, b.y + h / 2f, line)
        }
    }
}

// ───────────────────────── 32. Kaca Retak ─────────────────────────

class CrackTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Crack(val x: Float, val y: Float, val segs: FloatArray, val born: Long)
    private val cracks = ArrayList<Crack>()
    private var lastX = 0f
    private var lastY = 0f
    private var dist = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val life = 1800L

    private fun branch(out: ArrayList<Float>, x0: Float, y0: Float, ang0: Float, len: Float, depth: Int) {
        var x = x0; var y = y0; var a = ang0
        val seg = len / 4f
        for (i in 0 until 4) {
            a += (rnd() - 0.5f) * 0.9f
            val nx = x + kotlin.math.cos(a) * seg
            val ny = y + sin(a) * seg
            out.add(x); out.add(y); out.add(nx); out.add(ny)
            if (depth < 2 && rnd() < 0.35f) branch(out, nx, ny, a + (if (rnd() < 0.5f) -1f else 1f) * (0.6f + rnd() * 0.5f), len * 0.6f, depth + 1)
            x = nx; y = ny
        }
    }

    private fun crack(x: Float, y: Float, t: Long) {
        val out = ArrayList<Float>()
        val n = 4 + (rnd() * 3).toInt()
        for (i in 0 until n) branch(out, x, y, (i * 6.2832f / n) + (rnd() - 0.5f) * 0.7f, (14f + rnd() * 16f) * d, 0)
        cracks.add(Crack(x, y, out.toFloatArray(), t))
        if (cracks.size > 24) cracks.removeAt(0)
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; dist = 0f; crack(x, y, t); return }
        dist += hypot(x - lastX, y - lastY); lastX = x; lastY = y
        if (dist >= 42f * d) { dist = 0f; crack(x, y, t) }
    }

    override fun hasLive() = cracks.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        cracks.removeAll { now - it.born >= life }
        val light = androidx.core.graphics.ColorUtils.calculateLuminance(ink) > 0.5
        val main = if (light) Color.WHITE else Color.BLACK
        val shadow = if (light) Color.BLACK else Color.WHITE
        for (cr in cracks) {
            val age = (now - cr.born).toFloat()
            val al = if (age > life - 600f) (life - age) / 600f else 1f
            val total = cr.segs.size / 4
            val visible = ((age / 220f).coerceIn(0f, 1f) * total).toInt().coerceAtLeast(1)
            // cincin benturan
            line.strokeWidth = 1.2f * d; line.color = withAlpha(main, 0.35f * al)
            c.drawCircle(cr.x, cr.y, 3.5f * d, line)
            line.strokeWidth = 2.4f * d; line.color = withAlpha(shadow, 0.35f * al)
            c.save(); c.translate(0.9f * d, 0.9f * d); c.drawLines(cr.segs, 0, visible * 4, line); c.restore()
            line.strokeWidth = 1.3f * d; line.color = withAlpha(main, 0.95f * al)
            c.drawLines(cr.segs, 0, visible * 4, line)
        }
    }
}

// ───────────────────────── 33. Pita Satin ─────────────────────────

class RibbonTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val front = 0xFFFF4081.toInt()
    private val back = 0xFF880E4F.toInt()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        eachRecent(now, 1100L) { p, q, k ->
            val dx = q.x - p.x
            val dy = q.y - p.y
            val len = hypot(dx, dy)
            if (len < 0.5f) return@eachRecent
            val nx = -dy / len
            val ny = dx / len
            val cp = kotlin.math.cos((p.t % 100000L) * 0.011f)
            val cq = kotlin.math.cos((q.t % 100000L) * 0.011f)
            val wmax = (3f + 8f * k) * d
            val wp = wmax * kotlin.math.abs(cp).coerceAtLeast(0.08f)
            val wq = wmax * kotlin.math.abs(cq).coerceAtLeast(0.08f)
            path.reset()
            path.moveTo(p.x + nx * wp, p.y + ny * wp)
            path.lineTo(q.x + nx * wq, q.y + ny * wq)
            path.lineTo(q.x - nx * wq, q.y - ny * wq)
            path.lineTo(p.x - nx * wp, p.y - ny * wp)
            path.close()
            val face = if ((cp + cq) >= 0f) front else back
            fill.color = withAlpha(mix(face, Color.WHITE, 0.18f * kotlin.math.abs(cp + cq).coerceAtMost(1f)), 0.95f * k.pow(0.5f) * a)
            c.drawPath(path, fill)
        }
    }
}

// ───────────────────────── 34. Kupu-kupu ─────────────────────────

class ButterflyTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Fly(var x: Float, var y: Float, var heading: Float, val speed: Float, val size: Float,
                       val wing: Float, val life: Float, val color: Int) { var age = 0f }
    private val flies = ArrayList<Fly>()
    private var lastX = 0f
    private var lastY = 0f
    private var dist = 0f
    private val palette = intArrayOf(0xFFFF80AB.toInt(), 0xFF80D8FF.toInt(), 0xFFFFD180.toInt(), 0xFFB388FF.toInt(), 0xFFA7FFEB.toInt())
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val upper = android.graphics.RectF(0.02f, -1.05f, 1.15f, 0.08f)
    private val lower = android.graphics.RectF(0.02f, 0.02f, 0.85f, 0.85f)

    private fun spawn(x: Float, y: Float) {
        if (flies.size >= 20) return
        flies.add(Fly(x, y, -1.57f + (rnd() - 0.5f) * 2f, (35f + rnd() * 40f) * d, (7f + rnd() * 5f) * d,
            0.012f + rnd() * 0.006f, 2600f + rnd() * 1400f, palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; dist = 0f; spawn(x, y); return }
        dist += hypot(x - lastX, y - lastY); lastX = x; lastY = y
        if (dist >= 44f * d) { dist = 0f; spawn(x, y) }
    }

    override fun hasLive() = flies.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        var i = flies.size - 1
        while (i >= 0) {
            val f = flies[i]
            f.age += dt
            if (f.age >= f.life) { flies.removeAt(i); i--; continue }
            f.heading += (rnd() - 0.5f) * 3.2f * sec * 2f - 0.4f * sin(f.heading + 1.57f) * sec   // melenggok, cenderung naik
            f.x += kotlin.math.cos(f.heading) * f.speed * sec
            f.y += sin(f.heading) * f.speed * sec
            val p = f.age / f.life
            val al = if (p > 0.75f) (1f - p) / 0.25f else 1f
            val pop = (f.age / 200f).coerceIn(0f, 1f)
            val flap = 0.2f + 0.8f * kotlin.math.abs(sin(f.age * f.wing))
            c.save()
            c.translate(f.x, f.y); c.rotate(Math.toDegrees(f.heading.toDouble()).toFloat() + 90f)
            c.scale(f.size * pop, f.size * pop)
            for (side in intArrayOf(-1, 1)) {
                c.save(); c.scale(side * flap, 1f)
                fill.color = withAlpha(f.color, 0.9f * al); c.drawOval(upper, fill); c.drawOval(lower, fill)
                fill.color = withAlpha(Color.WHITE, 0.45f * al); c.drawCircle(0.6f, -0.5f, 0.14f, fill); c.drawCircle(0.45f, 0.45f, 0.1f, fill)
                c.restore()
            }
            body.strokeWidth = 0.16f; body.color = withAlpha(0xFF37474F.toInt(), al)
            c.drawLine(0f, -0.55f, 0f, 0.75f, body)
            c.restore()
            i--
        }
        val h = head()
        if (h != null) { fill.color = withAlpha(Color.WHITE, 0.55f); c.drawCircle(h.x, h.y, 3.5f * d, fill) }
    }
}

// ───────────────────────── 35. Sarang Lebah ─────────────────────────

class HexTrail(d: Float) : Trail(d) {
    override val fadeMs = 250L
    private class Hex(val cx: Float, val cy: Float, var born: Long, val hue: Float)
    private val cells = HashMap<Long, Hex>()
    private val r = 15f * d
    private val dx = r * 1.7320508f
    private val dy = r * 1.5f
    private val hsv = floatArrayOf(0f, 0.7f, 1f)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val life = 1400L

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        val row = Math.round(y / dy)
        val odd = (row and 1) == 1
        val col = Math.round((x - if (odd) dx / 2f else 0f) / dx)
        val key = row.toLong() * 100000L + col
        val e = cells[key]
        if (e != null) e.born = t
        else {
            val hue = (180f + (col + row) * 9f).mod(360f)
            cells[key] = Hex(col * dx + if (odd) dx / 2f else 0f, row * dy, t, hue)
            if (cells.size > 130) cells.entries.minByOrNull { it.value.born }?.let { cells.remove(it.key) }
        }
    }

    override fun hasLive() = cells.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        cells.entries.removeAll { now - it.value.born >= life }
        for (h in cells.values) {
            val p = (now - h.born) / life.toFloat()
            val al = (1f - p) * (1f - p)
            hsv[0] = h.hue
            val col = Color.HSVToColor(hsv)
            path.reset()
            for (i in 0 until 6) {
                val ang = Math.toRadians(60.0 * i - 30.0)
                val px = h.cx + (kotlin.math.cos(ang) * (r - 1.5f * d)).toFloat()
                val py = h.cy + (sin(ang) * (r - 1.5f * d)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            fill.color = withAlpha(col, 0.28f * al); c.drawPath(path, fill)
            edge.strokeWidth = 1.5f * d; edge.color = withAlpha(mix(col, Color.WHITE, 0.4f), 0.95f * al)
            c.drawPath(path, edge)
        }
    }
}

// ───────────────────────── 36. Aliran Air ─────────────────────────

/**
 * Aliran air: ujung jari sempit, makin ke belakang makin lebar. Badan air biru muda tembus pandang
 * dengan garis tepi biru tua, kilau putih yang bergelombang, lengkung riak melintang, dan percikan kecil.
 */
class WaterFlowTrail(d: Float) : Trail(d) {
    override val fadeMs = 600L
    private val life = 1500L
    private val maxPts = 480

    private class Drop(var x: Float, var y: Float, var vx: Float, var vy: Float, val born: Long, val r: Float)

    private val drops = ArrayList<Drop>()
    private var lastX = 0f
    private var lastY = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth = 1.2f * d }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private val lx = FloatArray(maxPts); private val ly = FloatArray(maxPts)
    private val rx = FloatArray(maxPts); private val ry = FloatArray(maxPts)
    private val kk = FloatArray(maxPts); private val hw = FloatArray(maxPts)
    private val dxs = FloatArray(maxPts); private val dys = FloatArray(maxPts)

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; return }
        val dx = x - lastX
        val dy = y - lastY
        val len = hypot(dx, dy)
        if (len < 14f * d) return
        lastX = x; lastY = y
        if (rnd() < 0.55f && drops.size < 40) {
            val side = if (rnd() < 0.5f) 1f else -1f
            val nx = -dy / len * side
            val ny = dx / len * side
            val sp = (40f + rnd() * 90f) * d
            drops.add(Drop(x, y, nx * sp - dx / len * 25f * d, ny * sp - dy / len * 25f * d - 50f * d, t, (1.6f + rnd() * 2.2f) * d))
        }
    }

    override fun hasLive(): Boolean = drops.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        val onDark = ColorUtils.calculateLuminance(ink) > 0.5      // wallpaper gelap
        val body = if (onDark) 0xFF63B8E8.toInt() else 0xFF7FC4E6.toInt()
        val edge = if (onDark) 0xFF9AD8F5.toInt() else 0xFF2F6F9F.toInt()
        val shine = Color.WHITE

        if (a > 0f) for (s in strokes) {
            val p = s.pts
            var start = p.size
            while (start > 0 && now - p[start - 1].t < life) start--
            val n = min(p.size - start, maxPts)
            start = p.size - n
            if (n < 2) continue

            var nx = 0f; var ny = -1f; var ddx = 1f; var ddy = 0f
            for (i in 0 until n) {
                val q = p[start + i]
                val p0 = p[max(start, start + i - 3)]
                val p1 = p[min(p.size - 1, start + i + 3)]
                val dx = p1.x - p0.x
                val dy = p1.y - p0.y
                val len = hypot(dx, dy)
                if (len > 0.5f) { ddx = dx / len; ddy = dy / len; nx = -ddy; ny = ddx }
                val k = (1f - (now - q.t) / life.toFloat()).coerceIn(0f, 1f)
                val wob = 1f + 0.12f * sin((start + i) * 0.4f - now * 0.005f)
                val half = (1.2f + 19f * (1f - k).pow(0.75f)) * d * wob / 2f
                kk[i] = k; hw[i] = half; dxs[i] = ddx; dys[i] = ddy
                lx[i] = q.x + nx * half; ly[i] = q.y + ny * half
                rx[i] = q.x - nx * half; ry[i] = q.y - ny * half
            }

            // badan air
            for (i in 1 until n) {
                val k = (kk[i] + kk[i - 1]) / 2f
                fill.color = withAlpha(body, 0.42f * k.pow(0.6f) * a)
                path.reset()
                path.moveTo(lx[i - 1], ly[i - 1]); path.lineTo(lx[i], ly[i])
                path.lineTo(rx[i], ry[i]); path.lineTo(rx[i - 1], ry[i - 1]); path.close()
                c.drawPath(path, fill)
            }
            // garis tepi
            line.strokeWidth = 1.7f * d
            for (i in 1 until n) {
                val k = (kk[i] + kk[i - 1]) / 2f
                line.color = withAlpha(edge, 0.9f * k.pow(0.5f) * a)
                c.drawLine(lx[i - 1], ly[i - 1], lx[i], ly[i], line)
                c.drawLine(rx[i - 1], ry[i - 1], rx[i], ry[i], line)
            }
            // kilau putih bergelombang di dalam badan air
            line.strokeWidth = 1.4f * d
            for (i in 1 until n) {
                if (hw[i] < 3.5f * d) continue
                val k = (kk[i] + kk[i - 1]) / 2f
                val o1 = 0.42f + 0.12f * sin((start + i) * 0.3f - now * 0.006f)
                val o2 = 0.30f + 0.10f * sin((start + i) * 0.25f - now * 0.005f + 2f)
                val mx0 = (lx[i - 1] + rx[i - 1]) / 2f; val my0 = (ly[i - 1] + ry[i - 1]) / 2f
                val mx1 = (lx[i] + rx[i]) / 2f; val my1 = (ly[i] + ry[i]) / 2f
                line.color = withAlpha(shine, 0.75f * k * a)
                c.drawLine(mx0 + (lx[i - 1] - mx0) * o1, my0 + (ly[i - 1] - my0) * o1,
                    mx1 + (lx[i] - mx1) * o1, my1 + (ly[i] - my1) * o1, line)
                line.color = withAlpha(shine, 0.45f * k * a)
                c.drawLine(mx0 - (lx[i - 1] - mx0) * o2, my0 - (ly[i - 1] - my0) * o2,
                    mx1 - (lx[i] - mx1) * o2, my1 - (ly[i] - my1) * o2, line)
            }
            // lengkung riak melintang (posisi tetap menurut indeks titik agar tidak berkedip)
            line.strokeWidth = 1.3f * d
            for (i in 0 until n) {
                if ((start + i) % 11 != 0 || hw[i] < 5f * d) continue
                val k = kk[i]
                val mx = (lx[i] + rx[i]) / 2f; val my = (ly[i] + ry[i]) / 2f
                val bulge = hw[i] * 0.9f
                path.reset()
                path.moveTo(lx[i] * 0.85f + mx * 0.15f, ly[i] * 0.85f + my * 0.15f)
                path.quadTo(mx - dxs[i] * bulge, my - dys[i] * bulge,
                    rx[i] * 0.85f + mx * 0.15f, ry[i] * 0.85f + my * 0.15f)
                line.color = withAlpha(shine, 0.65f * k.pow(0.8f) * a)
                c.drawPath(path, line)
            }
            // ujung jari
            val h = head()
            if (h != null) {
                dot.color = withAlpha(body, 0.45f); c.drawCircle(h.x, h.y, 8f * d, dot)
                dot.color = withAlpha(shine, 0.9f); c.drawCircle(h.x, h.y, 2.6f * d, dot)
            }
        }

        // percikan
        var i = drops.size - 1
        while (i >= 0) {
            val dr = drops[i]
            val age = (now - dr.born) / 700f
            if (age >= 1f) { drops.removeAt(i); i--; continue }
            dr.x += dr.vx * dt / 1000f
            dr.y += dr.vy * dt / 1000f
            dr.vy += 260f * d * dt / 1000f
            val al = (1f - age).pow(0.7f)
            dot.color = withAlpha(body, 0.7f * al); c.drawCircle(dr.x, dr.y, dr.r, dot)
            line.strokeWidth = 1.1f * d; line.color = withAlpha(edge, 0.9f * al)
            val oldStyle = dot.style
            dot.style = Paint.Style.STROKE; dot.strokeWidth = 1.1f * d; dot.color = withAlpha(edge, 0.9f * al)
            c.drawCircle(dr.x, dr.y, dr.r, dot)
            dot.style = oldStyle
            i--
        }
    }
}

// ───────────────────────── 38. Lava Cair ─────────────────────────

/** Gumpalan lava: lahir kuning pijar, mendingin ke oranye dan merah, lalu mengerak gelap sambil menetes. */
class LavaTrail(d: Float) : Trail(d) {
    override val fadeMs = 400L
    private class Glob(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float, val life: Float) { var age = 0f }

    private val globs = ArrayList<Glob>()
    private var lastX = 0f
    private var lastY = 0f
    private val yellow = 0xFFFFEB3B.toInt()
    private val orange = 0xFFFF9800.toInt()
    private val red = 0xFFD84315.toInt()
    private val crust = 0xFF4E342E.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private fun spawn(x: Float, y: Float) {
        if (globs.size >= 170) return
        globs.add(Glob(
            x + (rnd() - 0.5f) * 6f * d, y + (rnd() - 0.5f) * 4f * d,
            (rnd() - 0.5f) * 40f * d, (rnd() - 0.7f) * 30f * d,
            (2.4f + rnd() * 3.6f) * d, 700f + rnd() * 900f
        ))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y
            for (i in 0 until 3) spawn(x, y)
            return
        }
        val dx = x - lastX
        val dy = y - lastY
        val dist = hypot(dx, dy)
        if (dist < 8f * d) return
        val steps = min(4, (dist / (8f * d)).toInt()).coerceAtLeast(1)
        for (i in 1..steps) {
            val f = i / steps.toFloat()
            spawn(lastX + dx * f, lastY + dy * f)
            if (rnd() < 0.5f) spawn(lastX + dx * f, lastY + dy * f)
        }
        lastX = x; lastY = y
    }

    override fun hasLive() = globs.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a > 0f) {
            // alur lava yang baru digores: sangat panas, cepat mendingin
            eachRecent(now, 550L) { p, q, k ->
                val col = mix(0xFF8E2D12.toInt(), 0xFFFFC107.toInt(), k)
                line.strokeWidth = (2f + 8f * k) * d
                line.color = withAlpha(col, 0.28f * k * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
                line.strokeWidth = (1f + 4f * k) * d
                line.color = withAlpha(mix(col, 0xFFFFF59D.toInt(), 0.5f), 0.95f * k.pow(0.6f) * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
            }
        }
        val sec = dt / 1000f
        var i = globs.size - 1
        while (i >= 0) {
            val g = globs[i]
            g.age += dt
            if (g.age >= g.life) { globs.removeAt(i); i--; continue }
            g.vy += 140f * d * sec                       // menetes
            g.vx *= (1f - 0.5f * sec).coerceAtLeast(0f)
            g.x += g.vx * sec; g.y += g.vy * sec
            val p = g.age / g.life
            val heat = (1f - p * 1.2f).coerceIn(0f, 1f)
            val col = when {
                heat > 0.66f -> mix(orange, yellow, (heat - 0.66f) / 0.34f)
                heat > 0.30f -> mix(red, orange, (heat - 0.30f) / 0.36f)
                else -> mix(crust, red, heat / 0.30f)
            }
            val al = if (p > 0.7f) (1f - p) / 0.3f else 1f
            val r = g.r * (1f - 0.25f * p)
            fill.color = withAlpha(col, 0.18f * al * heat); c.drawCircle(g.x, g.y, r * 2.6f, fill)
            fill.color = withAlpha(col, al); c.drawCircle(g.x, g.y, r, fill)
            if (heat > 0.05f) {                          // inti pijar yang mengecil saat kerak terbentuk
                fill.color = withAlpha(0xFFFFE082.toInt(), heat * 0.9f * al)
                c.drawCircle(g.x, g.y, r * (0.25f + 0.3f * heat), fill)
            }
            i--
        }
        val h = head()
        if (h != null) {
            fill.color = withAlpha(orange, 0.35f); c.drawCircle(h.x, h.y, 11f * d, fill)
            fill.color = withAlpha(0xFFFFF59D.toInt(), 0.95f); c.drawCircle(h.x, h.y, 4f * d, fill)
        }
    }
}

// ───────────────────────── 39. Roda Gigi ─────────────────────────

/** Roda gigi dengan 6 sampai 10 gigi dan lubang tengah (radius satuan ≈ 1). */
private object GearShapes {
    val all: List<Path> by lazy { (6..10).map { gear(it) } }

    private fun gear(n: Int): Path {
        val p = Path()
        p.fillType = Path.FillType.EVEN_ODD
        val step = 2.0 * Math.PI / n
        val offs = doubleArrayOf(-0.30, -0.17, 0.17, 0.30)
        val rads = floatArrayOf(0.8f, 1f, 1f, 0.8f)
        var first = true
        for (i in 0 until n) {
            for (j in 0 until 4) {
                val ang = (i + offs[j]) * step
                val x = (cos(ang) * rads[j]).toFloat()
                val y = (sin(ang) * rads[j]).toFloat()
                if (first) { p.moveTo(x, y); first = false } else p.lineTo(x, y)
            }
        }
        p.close()
        p.addCircle(0f, 0f, 0.32f, Path.Direction.CW)
        return p
    }
}

class GearTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L
    private class Gear(val x: Float, val y: Float, val size: Float, var rot: Float, val rotV: Float,
                       val shape: Int, val life: Float, val color: Int) { var age = 0f }

    private val gears = ArrayList<Gear>()
    private var lastX = 0f
    private var lastY = 0f
    private var dist = 0f
    private var flip = 1f
    private val palette = intArrayOf(0xFFD4A017.toInt(), 0xFFCD7F32.toInt(), 0xFFB0BEC5.toInt(), 0xFFFFD54F.toInt())
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private fun spawn(x: Float, y: Float) {
        if (gears.size >= 45) return
        flip = -flip                                     // roda gigi bertetangga berputar berlawanan
        val shapes = GearShapes.all.size
        gears.add(Gear(
            x + (rnd() - 0.5f) * 4f * d, y + (rnd() - 0.5f) * 4f * d,
            (5f + rnd() * 7f) * d, rnd() * 360f, flip * (60f + rnd() * 90f),
            (rnd() * shapes).toInt().coerceAtMost(shapes - 1), 1300f + rnd() * 800f,
            palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]
        ))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; dist = 0f; spawn(x, y); return }
        dist += hypot(x - lastX, y - lastY)
        lastX = x; lastY = y
        if (dist >= 24f * d) { dist = 0f; spawn(x, y) }
    }

    override fun hasLive() = gears.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        // rantai tipis penghubung
        eachRecent(now, 500L) { p, q, k ->
            line.strokeWidth = (0.8f + 1.6f * k) * d
            line.color = withAlpha(0xFFB8860B.toInt(), 0.6f * k)
            c.drawLine(p.x, p.y, q.x, q.y, line)
        }
        val sec = dt / 1000f
        var i = gears.size - 1
        while (i >= 0) {
            val g = gears[i]
            g.age += dt
            if (g.age >= g.life) { gears.removeAt(i); i--; continue }
            g.rot += g.rotV * sec
            val p = g.age / g.life
            val u = (g.age / 200f).coerceIn(0f, 1f)
            val sz = g.size * u * (1f + 0.2f * (1f - u))
            if (sz < 0.3f) { i--; continue }
            val al = if (p > 0.7f) (1f - p) / 0.3f else 1f
            val shape = GearShapes.all[g.shape]
            c.save()
            c.translate(g.x, g.y); c.rotate(g.rot); c.scale(sz, sz)
            fill.color = withAlpha(g.color, 0.95f * al); c.drawPath(shape, fill)
            edge.strokeWidth = 1.1f * d / sz
            edge.color = withAlpha(0xFF4E342E.toInt(), 0.85f * al); c.drawPath(shape, edge)
            c.restore()
            i--
        }
        val h = head()
        if (h != null) { fill.color = withAlpha(0xFFFFD54F.toInt(), 0.7f); c.drawCircle(h.x, h.y, 3.5f * d, fill) }
    }
}

// ───────────────────────── 40. Not Musik ─────────────────────────

class NoteTrail(d: Float) : Trail(d) {
    override val fadeMs = 350L
    private class Note(var x: Float, var y: Float, val size: Float, val vy: Float, val sway: Float, val phase: Float,
                       val tilt: Float, val kind: Int, val life: Float, val color: Int) { var age = 0f }

    private val notes = ArrayList<Note>()
    private var lastX = 0f
    private var lastY = 0f
    private val palette = intArrayOf(0xFFFF80AB.toInt(), 0xFF82B1FF.toInt(), 0xFFB9F6CA.toInt(), 0xFFFFD180.toInt(), 0xFFEA80FC.toInt())
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val headRect = android.graphics.RectF(-0.6f, -0.42f, 0.6f, 0.42f)
    private val flag = Path().apply { moveTo(0.52f, -2.2f); cubicTo(0.95f, -1.8f, 1.45f, -1.5f, 1.15f, -0.8f) }
    private val beam = Path().apply {
        moveTo(0.44f, -2.25f); lineTo(2.3f, -2.0f); lineTo(2.3f, -1.65f); lineTo(0.44f, -1.9f); close()
    }

    private fun spawn(x: Float, y: Float) {
        if (notes.size >= 60) return
        notes.add(Note(
            x + (rnd() - 0.5f) * 10f * d, y, (5f + rnd() * 4f) * d, -(28f + rnd() * 45f) * d,
            (8f + rnd() * 14f) * d, rnd() * 6.28f, (rnd() - 0.5f) * 50f,
            (rnd() * 3).toInt().coerceAtMost(2), 1300f + rnd() * 900f,
            palette[(rnd() * palette.size).toInt().coerceAtMost(palette.size - 1)]
        ))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first || hypot(x - lastX, y - lastY) >= 20f * d) { spawn(x, y); lastX = x; lastY = y }
    }

    override fun hasLive() = notes.isNotEmpty()

    private fun drawHead(c: Canvas, cx: Float, cy: Float) {
        c.save(); c.translate(cx, cy); c.rotate(-22f); c.drawOval(headRect, fill); c.restore()
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        // lima garis paranada yang mengikuti goresan
        val tone = mix(ink, 0xFFB39DDB.toInt(), 0.4f)
        eachRecent(now, 600L) { p, q, k ->
            val dx = q.x - p.x
            val dy = q.y - p.y
            val len = hypot(dx, dy)
            if (len < 0.3f) return@eachRecent
            val nx = -dy / len
            val ny = dx / len
            line.strokeWidth = 0.9f * d
            line.color = withAlpha(tone, 0.55f * k)
            for (j in -2..2) {
                val off = j * 2.6f * d
                c.drawLine(p.x + nx * off, p.y + ny * off, q.x + nx * off, q.y + ny * off, line)
            }
        }
        val sec = dt / 1000f
        var i = notes.size - 1
        while (i >= 0) {
            val n = notes[i]
            n.age += dt
            if (n.age >= n.life) { notes.removeAt(i); i--; continue }
            n.y += n.vy * sec
            val p = n.age / n.life
            val x = n.x + sin(n.age * 0.004f + n.phase) * n.sway
            val grow = (p / 0.15f).coerceIn(0f, 1f)
            val al = if (p > 0.65f) (1f - p) / 0.35f else 1f
            val sz = n.size * grow
            if (sz < 0.3f) { i--; continue }
            fill.color = withAlpha(n.color, 0.12f * al); c.drawCircle(x, n.y, sz * 1.8f, fill)
            fill.color = withAlpha(n.color, al)
            line.color = withAlpha(n.color, al)
            line.strokeWidth = 0.17f
            c.save()
            c.translate(x, n.y); c.rotate(n.tilt); c.scale(sz, sz)
            drawHead(c, 0f, 0f)
            c.drawLine(0.52f, -0.1f, 0.52f, -2.2f, line)
            when (n.kind) {
                0 -> c.drawPath(flag, line)
                1 -> {
                    drawHead(c, 1.7f, 0.3f)
                    c.drawLine(2.22f, 0.2f, 2.22f, -2.0f, line)
                    c.drawPath(beam, fill)
                }
            }
            c.restore()
            i--
        }
        val h = head()
        if (h != null) { fill.color = withAlpha(tone, 0.8f); c.drawCircle(h.x, h.y, 3.5f * d, fill) }
    }
}

// ───────────────────────── 41. Detak Jantung ─────────────────────────

/**
 * Goresan jadi garis monitor jantung (EKG): jalur disampel tiap 1,5dp lalu digeser tegak lurus oleh
 * gelombang P-QRS-T. Fasenya mengikuti panjang goresan dari titik awal, jadi lonjakan menempel di
 * garis dan tidak bergeser-geser saat jari bergerak.
 */
class EcgTrail(d: Float) : Trail(d) {
    override val fadeMs = 400L
    private val window = 1300L
    private val step = 1.5f * d
    private val period = 84f * d
    private val amp = 20f * d
    private var cum = FloatArray(1024)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun g(u: Float, m: Float, w: Float): Float {
        val z = (u - m) / w
        return exp(-0.5f * z * z)
    }

    /** Bentuk satu denyut: gelombang P kecil, Q turun, R lonjakan, S turun, lalu gelombang T. */
    private fun wave(s: Float): Float {
        val u = (s % period) / period
        return 0.16f * g(u, 0.20f, 0.035f) - 0.20f * g(u, 0.355f, 0.014f) + 1f * g(u, 0.39f, 0.018f) -
            0.32f * g(u, 0.425f, 0.017f) + 0.26f * g(u, 0.64f, 0.06f)
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        val onDark = ColorUtils.calculateLuminance(ink) > 0.5
        val green = if (onDark) 0xFF00E676.toInt() else 0xFF00A152.toInt()
        for (s in strokes) {
            val p = s.pts
            val n = p.size
            if (n < 2) continue
            if (cum.size < n) cum = cum.copyOf(max(n, cum.size * 2))
            cum[0] = 0f
            for (i in 1 until n) cum[i] = cum[i - 1] + hypot(p[i].x - p[i - 1].x, p[i].y - p[i - 1].y)
            var first = -1
            for (i in 0 until n) if (now - p[i].t < window) { first = i; break }
            if (first < 0) continue
            var nextS = ceil(cum[first] / step) * step
            var px = 0f
            var py = 0f
            var have = false
            for (i in max(first + 1, 1) until n) {
                val a0 = p[i - 1]
                val b0 = p[i]
                val segLen = cum[i] - cum[i - 1]
                if (segLen < 0.01f) continue
                val nx = -(b0.y - a0.y) / segLen
                val ny = (b0.x - a0.x) / segLen
                while (nextS <= cum[i]) {
                    val t = ((nextS - cum[i - 1]) / segLen).coerceIn(0f, 1f)
                    val tm = a0.t + ((b0.t - a0.t) * t).toLong()
                    val k = (1f - (now - tm) / window.toFloat()).coerceIn(0f, 1f)
                    val w = wave(nextS) * (0.55f + 0.45f * k)
                    val x = a0.x + (b0.x - a0.x) * t + nx * w * amp
                    val y = a0.y + (b0.y - a0.y) * t + ny * w * amp
                    if (have && k > 0f) {
                        val col = mix(green, ink, kotlin.math.abs(w) * 0.55f)   // puncak lonjakan lebih terang
                        line.strokeWidth = 6f * d
                        line.color = withAlpha(green, 0.16f * k * a)
                        c.drawLine(px, py, x, y, line)
                        line.strokeWidth = 2f * d
                        line.color = withAlpha(col, 0.95f * k.pow(0.5f) * a)
                        c.drawLine(px, py, x, y, line)
                    }
                    px = x; py = y; have = true
                    nextS += step
                }
            }
        }
        val h = head()
        if (h != null) {
            val pulse = 0.6f + 0.4f * sin(now * 0.012f)
            dot.color = withAlpha(green, 0.25f * pulse); c.drawCircle(h.x, h.y, 11f * d, dot)
            dot.color = withAlpha(green, 0.95f); c.drawCircle(h.x, h.y, 3.6f * d, dot)
        }
    }
}

// ───────────────────────── 42. Ular Sisik ─────────────────────────

/** Ular bersisik: badan dari lingkaran-lingkaran di sepanjang goresan terakhir, mengecil ke ekor. */
class SerpentTrail(d: Float) : Trail(d) {
    override val fadeMs = 450L
    private val maxSeg = 56
    private val spacing = 6.5f * d
    private val bx = FloatArray(maxSeg)
    private val by = FloatArray(maxSeg)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dark = 0xFF1B5E20.toInt()
    private val light = 0xFF9CCC65.toInt()
    private val outline = 0xFF0D2B10.toInt()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        if (a <= 0f) return
        for (s in strokes) {
            val p = s.pts
            if (p.size < 2) continue
            // telusuri goresan dari ujung ke belakang, ambil satu titik tiap [spacing]
            var cx = p[p.size - 1].x
            var cy = p[p.size - 1].y
            bx[0] = cx; by[0] = cy
            var m = 1
            var need = spacing
            var i = p.size - 2
            while (i >= 0 && m < maxSeg) {
                val tx = p[i].x
                val ty = p[i].y
                var dd = hypot(tx - cx, ty - cy)
                while (dd >= need && m < maxSeg) {
                    val f = need / dd
                    cx += (tx - cx) * f; cy += (ty - cy) * f
                    bx[m] = cx; by[m] = cy; m++
                    need = spacing
                    dd = hypot(tx - cx, ty - cy)
                }
                need -= dd
                cx = tx; cy = ty
                i--
            }
            // gambar dari ekor ke kepala; garis tepi tiap ruas memberi kesan sisik
            for (idx in m - 1 downTo 0) {
                val t = if (m > 1) idx / (m - 1f) else 0f
                var r = (0.9f + 4.6f * (1f - t.pow(1.5f))) * d
                if (idx == 0) r *= 1.15f
                fill.color = withAlpha(outline, a); c.drawCircle(bx[idx], by[idx], r + 1.1f * d, fill)
                val band = 0.5f + 0.5f * sin(idx * 0.85f)
                fill.color = withAlpha(mix(dark, light, 0.35f + 0.5f * band), a)
                c.drawCircle(bx[idx], by[idx], r, fill)
                if (idx % 4 == 0 && idx > 0) {                // corak belah ketupat di punggung
                    fill.color = withAlpha(dark, 0.8f * a); c.drawCircle(bx[idx], by[idx], r * 0.45f, fill)
                }
            }
            if (m < 3) continue
            // arah kepala
            var dx = bx[0] - bx[2]
            var dy = by[0] - by[2]
            val dl = hypot(dx, dy)
            if (dl < 0.01f) continue
            dx /= dl; dy /= dl
            val nx = -dy
            val ny = dx
            val hr = 5.5f * d * 1.15f
            // lidah bercabang yang menjulur keluar-masuk
            val flick = sin(now * 0.018f)
            if (flick > 0f) {
                val tl = hr + (3f + 6f * flick) * d
                val tx = bx[0] + dx * tl
                val ty = by[0] + dy * tl
                line.strokeWidth = 1.4f * d; line.color = withAlpha(0xFFE53935.toInt(), a)
                c.drawLine(bx[0] + dx * hr, by[0] + dy * hr, tx, ty, line)
                val c5 = 0.8776f
                val s5 = 0.4794f
                val fl = 3.5f * d
                c.drawLine(tx, ty, tx + (dx * c5 - dy * s5) * fl, ty + (dx * s5 + dy * c5) * fl, line)
                c.drawLine(tx, ty, tx + (dx * c5 + dy * s5) * fl, ty + (-dx * s5 + dy * c5) * fl, line)
            }
            // mata
            for (side in intArrayOf(-1, 1)) {
                val ex = bx[0] + dx * hr * 0.25f + nx * hr * 0.55f * side
                val ey = by[0] + dy * hr * 0.25f + ny * hr * 0.55f * side
                fill.color = withAlpha(0xFFFFEB3B.toInt(), a); c.drawCircle(ex, ey, hr * 0.28f, fill)
                fill.color = withAlpha(Color.BLACK, a); c.drawCircle(ex, ey, hr * 0.13f, fill)
            }
        }
    }
}

// ───────────────────────── 44. Tebasan Bilah ─────────────────────────

/**
 * Tebasan pedang ala anime: garis energi putih-biru yang meruncing, dengan bulan sabit tebasan
 * yang melesat ke arah gerak jari lalu menipis dan lenyap, ditambah serpihan kecil yang terpental.
 */
class SlashTrail(d: Float) : Trail(d) {
    override val fadeMs = 380L

    private class Slash(
        var x: Float, var y: Float, val dx: Float, val dy: Float,
        var speed: Float, val size: Float, val life: Float, val color: Int
    ) { var age = 0f }

    private class Shard(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val color: Int) { var age = 0f }

    private val slashes = ArrayList<Slash>()
    private val shards = ArrayList<Shard>()
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val palette = intArrayOf(0xFF4DD0E1.toInt(), 0xFF448AFF.toInt(), 0xFF7C4DFF.toInt(), 0xFF80DEEA.toInt())

    private var lastX = 0f
    private var lastY = 0f
    private var sdx = 1f
    private var sdy = 0f
    private var acc = 0f

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; acc = 0f; return }
        val dx = x - lastX
        val dy = y - lastY
        val dist = hypot(dx, dy)
        if (dist < 0.5f * d) return
        sdx = sdx * 0.6f + dx / dist * 0.4f
        sdy = sdy * 0.6f + dy / dist * 0.4f
        val sl = hypot(sdx, sdy)
        if (sl > 0.001f) { sdx /= sl; sdy /= sl }
        lastX = x; lastY = y
        acc += dist
        if (acc >= 52f * d && slashes.size < 14) {
            acc = 0f
            val col = palette[(rnd() * palette.size).toInt().coerceIn(0, palette.size - 1)]
            slashes.add(Slash(x, y, sdx, sdy, (220f + rnd() * 160f) * d, (15f + rnd() * 13f) * d, 360f + rnd() * 200f, col))
            val nx = -sdy
            val ny = sdx
            for (i in 0 until 3) {
                if (shards.size >= 40) break
                val side = if (rnd() < 0.5f) -1f else 1f
                val sp = (90f + rnd() * 150f) * d
                shards.add(Shard(
                    x, y,
                    (nx * side * 0.8f + sdx * 0.5f) * sp + (rnd() - 0.5f) * 30f * d,
                    (ny * side * 0.8f + sdy * 0.5f) * sp + (rnd() - 0.5f) * 30f * d,
                    260f + rnd() * 340f, if (rnd() < 0.5f) Color.WHITE else palette[0]
                ))
            }
        }
    }

    override fun hasLive() = slashes.isNotEmpty() || shards.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        val sec = dt / 1000f

        // garis energi: tebal di ujung jari, meruncing tajam ke belakang
        if (a > 0f) {
            eachRecent(now, 330L) { p, q, k ->
                line.strokeWidth = (1f + 9f * k) * d
                line.color = withAlpha(palette[1], 0.22f * k * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
                line.strokeWidth = (0.6f + 3.2f * k) * d
                line.color = withAlpha(mix(palette[0], Color.WHITE, 0.6f + 0.4f * k), k.pow(0.5f) * a)
                c.drawLine(p.x, p.y, q.x, q.y, line)
            }
        }

        // bulan sabit tebasan
        var i = slashes.size - 1
        while (i >= 0) {
            val s = slashes[i]
            s.age += dt
            if (s.age >= s.life) { slashes.removeAt(i); i--; continue }
            s.x += s.dx * s.speed * sec; s.y += s.dy * s.speed * sec
            s.speed *= (1f - 3.2f * sec).coerceAtLeast(0f)
            val p = s.age / s.life
            val al = (1f - p).pow(0.8f) * (if (p < 0.08f) p / 0.08f else 1f)
            val sz = s.size * (0.7f + 0.6f * (1f - (1f - p) * (1f - p)))
            val nx = -s.dy
            val ny = s.dx
            // ujung sabit sedikit ke belakang supaya terlihat melesat maju
            val bx = s.x - s.dx * 0.3f * sz
            val by = s.y - s.dy * 0.3f * sz
            val ax = bx + nx * sz; val ay = by + ny * sz
            val ex = bx - nx * sz; val ey = by - ny * sz
            val h1 = 1.1f * sz
            val h2 = sz * (0.4f + 0.6f * p)                 // makin menipis seiring waktu
            // cahaya luar
            crescent(ax, ay, ex, ey, bx + s.dx * h1 * 1.3f, by + s.dy * h1 * 1.3f, bx + s.dx * h2 * 0.8f, by + s.dy * h2 * 0.8f)
            fill.color = withAlpha(s.color, 0.22f * al); c.drawPath(path, fill)
            // badan berwarna
            crescent(ax, ay, ex, ey, bx + s.dx * h1, by + s.dy * h1, bx + s.dx * h2, by + s.dy * h2)
            fill.color = withAlpha(s.color, 0.75f * al); c.drawPath(path, fill)
            // tepi putih panas
            val edge = h1 * 0.72f
            crescent(ax, ay, ex, ey, bx + s.dx * h1, by + s.dy * h1, bx + s.dx * edge, by + s.dy * edge)
            fill.color = withAlpha(Color.WHITE, 0.95f * al); c.drawPath(path, fill)
            i--
        }

        // serpihan
        var q = shards.size - 1
        while (q >= 0) {
            val s = shards[q]
            s.age += dt
            if (s.age >= s.life) { shards.removeAt(q); q--; continue }
            s.vx *= (1f - 3f * sec).coerceAtLeast(0f)
            s.vy *= (1f - 3f * sec).coerceAtLeast(0f)
            s.x += s.vx * sec; s.y += s.vy * sec
            val al = 1f - s.age / s.life
            line.strokeWidth = 1.5f * d
            line.color = withAlpha(s.color, al)
            c.drawLine(s.x, s.y, s.x - s.vx * 0.05f, s.y - s.vy * 0.05f, line)
            q--
        }

        // ujung jari: berlian kecil bercahaya
        val h = head()
        if (h != null) {
            fill.color = withAlpha(palette[0], 0.28f); c.drawCircle(h.x, h.y, 10f * d, fill)
            fill.color = withAlpha(Color.WHITE, 0.95f); c.drawCircle(h.x, h.y, 3.2f * d, fill)
            line.strokeWidth = 1.2f * d
            line.color = withAlpha(Color.WHITE, 0.8f)
            c.drawLine(h.x - 9f * d, h.y, h.x + 9f * d, h.y, line)
            c.drawLine(h.x, h.y - 9f * d, h.x, h.y + 9f * d, line)
        }
    }

    /** Bulan sabit: dua kurva kuadrat dari ujung A ke ujung B, lengkung luar [ox,oy] dan lengkung dalam [ix,iy]. */
    private fun crescent(ax: Float, ay: Float, bx: Float, by: Float, ox: Float, oy: Float, ix: Float, iy: Float) {
        path.rewind()
        path.moveTo(ax, ay)
        path.quadTo(ox, oy, bx, by)
        path.quadTo(ix, iy, ax, ay)
        path.close()
    }
}
