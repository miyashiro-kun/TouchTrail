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

/** Special Trail dari Geez Launcher. */
enum class SpecialTrail(val id: String, val title: String, val desc: String) {
    ASTEROID("asteroid", "Astral Express Trail", "Semburan butiran emas yang menyempit di ujung jari lalu melebar seperti pasir tertiup udara, dengan bara biru yang muncul saat partikel memudar dan asteroid kecil."),
    FLAG("flag", "Sunbringer Flags", "Bendera biru-malam panjang yang berkibar di belakang jarimu, pangkalnya membulat dengan tiga bintang 4 sudut, ujungnya berkobar jadi api bercahaya yang warnanya terus bergeser."),
    PAIMON("paimon", "Paimon Trail", "Partikel rasi bintang ala Paimon: titik biru-putih bercahaya saling terhubung garis tipis di belakang jarimu, dihiasi kilau bintang dan debu cahaya yang melayang lalu padam. Saat jari dilepas terdengar suara \"ehe\"."),
    RASENGAN("rasengan", "Rasengan", "Bola chakra biru berpusar seperti tornado mini dengan inti putih dan cincin pijar di sekelilingnya, titik sentuh jadi pusatnya. Saat digerakkan, bola meninggalkan jejak cahaya seperti rekaman kamera pada bola berpijar."),
    JELLYFISH("jellyfish", "Namida Jelly", "Ubur-ubur bercahaya yang berenang seperti aslinya: lonceng berdenyut menyemburkan jet sehingga badan melesat lalu meluncur, tentakelnya menjuntai dan meliuk di belakang, berbelok pelan sambil naik dan memudar di kegelapan."),
    GOMU("gomu", "Gomu Gomu no Python", "Lengan karet marun kehitaman mengilap ala Gear 4 yang memanjang berkelok-kelok mengikuti goresan jarimu: awal lengan berwarna kulit lalu haki hitam-merah dengan batas api, asap tebal bergaya anime (cel shading) berkobar ke belakang di pangkal, kepalan berpetir haki di ujung jari, angin asap putih berbentuk sabit (cekungnya menghadap tinju) pecah di ujung lengan setiap beberapa jarak lalu terhempas ke belakang dan memudar, lalu menyentak balik seperti karet saat jari dilepas."),
    YUGIOH("yugioh", "Yu-Gi-Oh! Card Trail", "Kartu Yu-Gi-Oh! keluar satu per satu di sepanjang goresanmu dengan kilau kecil, lalu melayang pelan sambil terbalik dan berputar acak. Sisi belakang memakai punggung kartu Duel Monsters, sisi depan gambar kartu acak dari database YGOPRODeck. Tiap kartu beraura sesuai atributnya (angin, api, air, tanah, cahaya, kegelapan, Divine, Spell, Trap) berupa glow lembut dan sedikit partikel. Setelah beberapa saat kartu pecah berkeping-keping."),
    MASK("mask", "Aeon Aha", "Topeng keluar satu per satu di sepanjang goresanmu dengan sedikit konfeti merah putih, melayang sambil terbalik dan berputar, lalu pecah jadi konfeti."),
    LV999("lv999", "LV.999", "Ketuk: angka 999 (sesekali Lv UP) muncul beruntun lalu berkedip naik seperti skor game. Tahan: sayap energi muncul di jari, geser untuk meninggalkan jejak cahaya."),
    KUPU("kupu", "Firefly", "Ketuk: bros pita dengan empat sayap kupu-kupu dan pita panjang berkibar. Tahan diam: jam berapi hitam-ungu. Geser: sayap lemas seperti kain yang tertinggal dan mengayun, dengan kupu-kupu kecil."),
    ROBIN("robin", "Robin", "Ketuk: not emas berkilau dan nada piano. Tahan: lagu berbunyi, tongkat bersayap muncul dengan spiral paranada. Geser: garis melodi mengikuti jari, dengan bulu dan not."),
    JIXUAN("jixuan", "Ji Xuan", "Geser: burung hitam berurat emas mengepak di jarimu, diselimuti aura asap hitam, menjatuhkan jimat emas. Tahan: pusaran hitam emas menyedot jimat ke pusat, lalu muncul jimat besar beraura."),
    KAMEHAMEHA("kamehameha", "Kamehameha", "Sinar Kamehameha bergaya cel shading dengan nyala api biru berujung halus, pita spiral, dan petir biru yang mengikuti goresanmu.");

    /** Buat jejak dengan [cfg]. Ukuran lewat skala densitas; panjang, pudar, warna diterapkan di kelas dasar [Trail]. */
    fun create(baseDensity: Float, cfg: TrailConfig = TrailConfig.DEFAULT): Trail {
        val density = baseDensity * cfg.size
        val trail: Trail = when (this) {
            ASTEROID -> AsteroidTrail(density)
            FLAG -> FlagTrail(density)
            PAIMON -> PaimonTrail(density)
            RASENGAN -> RasenganTrail(density)
            JELLYFISH -> JellyfishTrail(density)
            GOMU -> GomuPythonTrail(density)
            YUGIOH -> YugiohTrail(density)
            MASK -> MaskTrail(density)
            LV999 -> Lv999Trail(density)
            KUPU -> KupuTrail(density)
            ROBIN -> RobinTrail(density)
            JIXUAN -> JiXuanTrail(density)
            KAMEHAMEHA -> KamehamehaTrail(density)
        }
        // Yu-Gi-Oh! dan topeng tidak punya pilihan warna: warnanya selalu asli
        trail.configure(if (this == YUGIOH || this == MASK || this == LV999 || this == KUPU || this == ROBIN || this == JIXUAN) cfg.copy(hue = 0) else cfg)
        return trail
    }

    companion object {
        fun fromId(id: String?): SpecialTrail = values().firstOrNull { it.id == id } ?: ASTEROID
    }
}

/**
 * Dasar semua jejak. Pemakai memanggil [begin]/[add]/[end] saat jari menggambar,
 * [release] ketika gestur selesai (jejak memudar), dan [draw] tiap frame.
 * Selama [isActive] true, pemakai harus terus meminta frame berikutnya.
 */
abstract class Trail(protected val d: Float) {

    protected class Pt(@JvmField val x: Float, @JvmField val y: Float, @JvmField val t: Long)
    protected class Stroke {
        @JvmField val pts = ArrayList<Pt>()
        @JvmField var done = false
    }

    protected val strokes = ArrayList<Stroke>()
    protected var releasedAt = -1L
    protected open val fadeMs: Long = 500L

    // Kustomisasi pengguna (lihat TrailConfig). Panjang jejak diterapkan dengan meregangkan waktu:
    // semua stempel waktu dan umur dikali [ts] (= 1 / panjang), jadi seluruh efek hidup lebih lama/singkat.
    private var cfg = TrailConfig.DEFAULT
    private var ts = 1.0
    private val layerPaint = Paint()

    fun configure(c: TrailConfig) {
        cfg = c
        ts = 1.0 / c.length.coerceIn(TrailConfig.MIN, TrailConfig.MAX)
    }

    private fun mapT(t: Long): Long = if (ts == 1.0) t else Math.round(t * ts)

    /** Durasi pudar setelah jari diangkat, sudah memperhitungkan kecepatan pudar pilihan pengguna. */
    protected fun fadeDur(): Float = fadeMs / cfg.fade.coerceIn(TrailConfig.MIN, TrailConfig.MAX)

    protected val auraEnabled: Boolean get() = cfg.aura
    protected val amount: Float get() = cfg.amount
    protected val speed: Float get() = cfg.speed
    protected val clockSize: Float get() = cfg.clock
    protected val brosSize: Float get() = cfg.bros
    protected val wingSize: Float get() = cfg.wing

    /** Warna kontras terhadap latar (putih di wallpaper gelap, gelap di wallpaper terang). */
    var ink: Int = Color.WHITE

    private var lastNow = 0L

    fun begin(x: Float, y: Float, t: Long) {
        if (releasedAt >= 0L) { strokes.clear(); releasedAt = -1L }
        val tm = mapT(t)
        val s = Stroke()
        s.pts.add(Pt(x, y, tm))
        strokes.add(s)
        onAdd(x, y, tm, true)
    }

    fun add(x: Float, y: Float, t: Long) {
        val s = strokes.lastOrNull() ?: return
        if (s.done) return
        val tm = mapT(t)
        s.pts.add(Pt(x, y, tm))
        onAdd(x, y, tm, false)
    }

    fun end() {
        val s = strokes.lastOrNull()
        if (s != null) s.done = true
        onEnd()
    }

    protected open fun onEnd() {}

    fun release(now: Long) { if (strokes.isNotEmpty()) releasedAt = mapT(now) }

    /** Jari dilepas dari layar setelah satu goresan sah. Jejak tertentu memakainya untuk memutar suara. */
    fun lift() { onLift() }
    protected open fun onLift() {}

    /** Jari asli menempel / terangkat (tidak dipanggil oleh contoh di kartu). */
    fun press() { onPress() }
    protected open fun onPress() {}
    fun unpress() { onUnpress() }
    protected open fun onUnpress() {}

    /** Jari asli diangkat tanpa menggores layar (ketukan). Tidak dipanggil oleh contoh di kartu. */
    fun tap() { onTap() }
    protected open fun onTap() {}

    /** Hapus garis; partikel yang sudah terlanjur muncul dibiarkan padam sendiri. */
    fun clear() { strokes.clear(); releasedAt = -1L }

    fun isActive(): Boolean = strokes.isNotEmpty() || hasLive()

    fun draw(c: Canvas, now: Long) {
        val tn = mapT(now)
        val maxDt = Math.round(50.0 * ts).coerceAtLeast(16L)
        val dt = if (lastNow == 0L) Math.round(16.0 * ts).coerceAtLeast(1L) else (tn - lastNow).coerceIn(0L, maxDt)
        lastNow = tn
        val filter = cfg.colorFilter
        if (filter != null) {
            // putar hue seluruh jejak lewat satu lapisan sementara; hanya dipakai bila warna diubah
            layerPaint.colorFilter = filter
            val save = c.saveLayer(null, layerPaint)
            render(c, tn, dt)
            c.restoreToCount(save)
        } else {
            render(c, tn, dt)
        }
        if (releasedAt >= 0L && fade(tn) <= 0f) { strokes.clear(); releasedAt = -1L }
    }

    protected open fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {}
    protected open fun hasLive(): Boolean = false
    protected abstract fun render(c: Canvas, now: Long, dt: Long)

    /** 1 = penuh, 0 = hilang. */
    protected fun fade(now: Long): Float =
        if (releasedAt < 0L) 1f else (1f - (now - releasedAt) / fadeDur()).coerceIn(0f, 1f)

    /** Telusuri ruas garis yang lebih muda dari [windowMs]; k = 1 (baru) .. 0 (tua). */
    protected fun eachRecent(now: Long, windowMs: Long, block: (Pt, Pt, Float) -> Unit) {
        for (s in strokes) {
            val p = s.pts
            for (i in 1 until p.size) {
                val age = max(0L, now - p[i].t)
                if (age < windowMs) block(p[i - 1], p[i], 1f - age / windowMs.toFloat())
            }
        }
    }

    protected fun head(): Pt? {
        val s = strokes.lastOrNull() ?: return null
        if (s.done || releasedAt >= 0L) return null
        return s.pts.lastOrNull()
    }

    protected fun mix(a: Int, b: Int, t: Float): Int = ColorUtils.blendARGB(a, b, t.coerceIn(0f, 1f))
    protected fun rnd(): Float = Random.nextFloat()
}


// ───────────────────────── 37. Astral Express Trail ─────────────────────────

/** Bentuk batu asteroid kecil: poligon tak beraturan, radius satuan ≈ 1. Dibuat sekali dengan seed tetap. */
private object AsteroidShapes {
    val all: List<Path> by lazy {
        val rng = Random(11)
        List(6) {
            val n = 6 + rng.nextInt(3)
            Path().apply {
                for (i in 0 until n) {
                    val a = i * 2.0 * Math.PI / n + (rng.nextFloat() - 0.5f) * 0.5f
                    val r = 0.6f + rng.nextFloat() * 0.4f
                    val px = (cos(a) * r).toFloat()
                    val py = (sin(a) * r).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
        }
    }
}

/**
 * Jejak kereta di antariksa: semburan butiran emas yang menyempit di ujung jari lalu melebar acak
 * seperti pasir tertiup udara, bara biru yang muncul terlambat saat butiran memudar, dan asteroid kecil
 * yang berputar pelan lalu menjauh dari jalur.
 */
class AsteroidTrail(d: Float) : Trail(d) {
    // fadeMs hanya untuk garis pita. Butiran dan asteroid tidak ikut fade release: mereka padam sendiri
    // menurut umurnya, supaya tetap terlihat lama setelah jari diangkat dan tidak muncul lagi (fade ganda).
    override val fadeMs = 1200L

    private class Rock(var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float,
                       var rot: Float, val rotV: Float, val shape: Int, val life: Float) { var age = 0f }

    private class Grain(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        val spreadX: Float, val spreadY: Float,
        val spreadSpeed: Float,
        val spreadDelay: Float,
        val size: Float,
        val life: Float
    ) { var age = 0f; var blue = false }

    private val rocks = ArrayList<Rock>()
    private val grains = ArrayList<Grain>()
    private var lastX = 0f
    private var lastY = 0f
    private var dirX = 1f
    private var dirY = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    // Dorongan selalu dominan ke belakang arah gerakan; sebaran samping hanya variasi.
    private fun exhaustDirection(side: Float, lateral: Float): Pair<Float, Float> {
        val nx = -dirY
        val ny = dirX
        val bx = -dirX * 0.92f + nx * side * lateral
        val by = -dirY * 0.92f + ny * side * lateral
        val len = hypot(bx, by).coerceAtLeast(0.001f)
        return Pair(bx / len, by / len)
    }

    private fun spawnRock(x: Float, y: Float) {
        if (rocks.size >= 220) return
        val side = if (rnd() < 0.5f) -1f else 1f
        val (vxDir, vyDir) = exhaustDirection(side, 0.25f + rnd() * 0.55f)
        val speed = (18f + rnd() * 58f) * d
        val shapes = AsteroidShapes.all.size
        val rock = Rock(
            x + (rnd() - 0.5f) * 5f * d, y + (rnd() - 0.5f) * 5f * d,
            vxDir * speed, vyDir * speed,
            (1.6f + rnd() * rnd() * 4.4f) * d,
            rnd() * 360f, (rnd() - 0.5f) * 260f,
            (rnd() * shapes).toInt().coerceAtMost(shapes - 1), 2800f + rnd() * 1500f
        )
        rocks.add(rock)
    }

    private fun spawnGrain(x: Float, y: Float) {
        if (grains.size >= 3200) return
        val side = if (rnd() < 0.5f) -1f else 1f
        val lateral = 0.18f + rnd() * 0.72f
        val (sx, sy) = exhaustDirection(side, lateral)
        val back = (12f + rnd() * 30f) * d
        val grain = Grain(
            x + (rnd() - 0.5f) * 1.8f * d,
            y + (rnd() - 0.5f) * 1.8f * d,
            -dirX * back + (rnd() - 0.5f) * 4f * d,
            -dirY * back + (rnd() - 0.5f) * 4f * d,
            sx, sy,
            (15f + rnd() * 42f) * d,
            120f + rnd() * 300f,
            (0.45f + rnd() * 1.65f) * d,
            3600f + rnd() * 1300f
        )
        grains.add(grain)
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y
            // Arah awal netral; arah sebenarnya diperbarui begitu jari mulai bergerak.
            dirX = 0f; dirY = -1f
            repeat(4) { spawnRock(x, y) }
            repeat(8) { spawnGrain(x, y) }
            if (rnd() < 0.8f) spawnGrain(x, y) // sekitar +10% partikel awal
            return
        }
        val dx = x - lastX
        val dy = y - lastY
        val dist = hypot(dx, dy)
        if (dist < 3f * d) return
        val targetX = dx / dist
        val targetY = dy / dist
        dirX = dirX * 0.25f + targetX * 0.75f
        dirY = dirY * 0.25f + targetY * 0.75f
        val nl = hypot(dirX, dirY).coerceAtLeast(0.001f)
        dirX /= nl; dirY /= nl
        val steps = min(18, (dist / (2.5f * d)).toInt()).coerceAtLeast(1)
        for (i in 1..steps) {
            val f = i / steps.toFloat()
            val px = lastX + dx * f
            val py = lastY + dy * f
            repeat(5) { spawnGrain(px, py) }
            if (rnd() < 0.5f) spawnGrain(px, py) // sekitar +10% partikel sepanjang goresan
            if (rnd() < 0.28f) spawnRock(px, py)
        }
        lastX = x; lastY = y
    }

    override fun hasLive() = rocks.isNotEmpty() || grains.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val onDark = ColorUtils.calculateLuminance(ink) > 0.5
        val hot = if (onDark) 0xFFFFF8D5.toInt() else 0xFFFFC02E.toInt()
        val gold = if (onDark) 0xFFFFC52E.toInt() else 0xFFFFA000.toInt()
        val rockBody = if (onDark) 0xFF2E2A52.toInt() else 0xFF3B3560.toInt()
        val rim = if (onDark) 0xFFB39DDB.toInt() else 0xFF7E6BB5.toInt()
        val violetBlue = 0xFF7A6BFF.toInt()
        val releaseProgress = if (releasedAt < 0L) 0f
            else ((now - releasedAt).toFloat() / fadeDur()).coerceIn(0f, 1f)
        val releaseEase = releaseProgress * releaseProgress * (3f - 2f * releaseProgress)
        val globalAlpha = if (releasedAt < 0L) 1f else 1f - releaseEase

        // Garis berbentuk pita meruncing: ungu dan tipis di ujung ekor,
        // lalu makin tebal dan berubah menjadi kuning mendekati ujung jari.
        // Umur tiap ruas tetap dihitung sendiri agar ekor memudar mengikuti laju gerak.
        val lineLifeMs = 900f
        val tailPurple = 0xFF9B55FF.toInt()
        val fingerYellow = 0xFFFFF000.toInt()
        // Saat jari dilepas, bekukan umur relatif tiap ruas pada waktu release.
        // Setelah itu hanya globalAlpha yang memudarkan seluruh sisa garis.
        // Ini mencegah ruas terakhir terkena dua fade sekaligus (umur ruas + release fade),
        // yang sebelumnya membuat ujung trail tampak berkedip tepat sebelum hilang.
        val lineAgeNow = if (releasedAt >= 0L) releasedAt else now
        if (globalAlpha > 0f) {
            for (stroke in strokes) {
                val pts = stroke.pts
                if (pts.size < 2) continue
                // Jangan geser titik awal gradasi mengikuti firstVisible. Pergeseran itu
                // membuat warna/ketebalan seluruh ruas berubah mendadak saat ruas tua kedaluwarsa.
                // Kunci gradasi ke indeks asli stroke agar tetap stabil sepanjang animasi.
                val lastIndex = pts.lastIndex.coerceAtLeast(1).toFloat()
                for (k in 1..pts.lastIndex) {
                    val p = pts[k - 1]
                    val q = pts[k]
                    val age = (lineAgeNow - q.t).coerceAtLeast(0L).toFloat()
                    val life = (1f - age / lineLifeMs).coerceIn(0f, 1f)
                    // Smoothstep di ujung umur mencegah ruas tampak berkedip saat menghilang.
                    val smoothLife = life * life * (3f - 2f * life)
                    val segmentAlpha = smoothLife * globalAlpha
                    if (segmentAlpha <= 0f) continue

                    // 0 = ekor/ungu/runcing, 1 = dekat jari/kuning/tebal.
                    // Nilai along tidak dihitung ulang dari ruas yang masih terlihat.
                    val along = ((k - 0.5f) / lastIndex).coerceIn(0f, 1f)
                    val eased = along * along * (3f - 2f * along)
                    val color = mix(tailPurple, fingerYellow, eased)
                    val width = (0.28f + 3.05f * eased) * d

                    line.strokeWidth = width * 2.15f
                    line.color = withAlpha(color, 0.20f * segmentAlpha)
                    c.drawLine(p.x, p.y, q.x, q.y, line)
                    line.strokeWidth = width
                    line.color = withAlpha(color, 0.96f * segmentAlpha)
                    c.drawLine(p.x, p.y, q.x, q.y, line)
                }
            }
        }

        val sec = dt / 1000f
        var j = grains.size - 1
        while (j >= 0) {
            val g = grains[j]
            g.age += dt
            if (g.age >= g.life) { grains.removeAt(j); j--; continue }

            val spreadProgress = ((g.age - g.spreadDelay) / 520f).coerceIn(0f, 1f)
            val spreadEase = spreadProgress * spreadProgress * (3f - 2f * spreadProgress)
            g.vx += g.spreadX * g.spreadSpeed * spreadEase * sec
            g.vy += g.spreadY * g.spreadSpeed * spreadEase * sec
            val drag = (1f - 0.52f * sec).coerceAtLeast(0f)
            g.vx *= drag; g.vy *= drag
            g.x += g.vx * sec; g.y += g.vy * sec

            val lifeProgress = g.age / g.life
            val fadeStart = 0.58f
            val naturalFade = if (lifeProgress <= fadeStart) 1f
                else (1f - (lifeProgress - fadeStart) / (1f - fadeStart)).coerceIn(0f, 1f).pow(1.35f)
            val alpha = naturalFade
            // Menjelang hilang, warna butiran bergeser halus dari emas ke ungu kebiruan.
            val shiftRaw = ((lifeProgress - 0.5f) / 0.4f).coerceIn(0f, 1f)
            val shift = shiftRaw * shiftRaw * (3f - 2f * shiftRaw)
            val base = mix(gold, hot, 0.38f)
            val col = mix(base, violetBlue, shift)
            if (shift > 0f) {
                fill.color = withAlpha(violetBlue, 0.22f * shift * alpha)
                c.drawCircle(g.x, g.y, g.size * 2.8f, fill)
            }
            fill.color = withAlpha(col, alpha)
            c.drawCircle(g.x, g.y, g.size * (1.15f - 0.25f * lifeProgress), fill)
            j--
        }

        var i = rocks.size - 1
        while (i >= 0) {
            val r = rocks[i]
            r.age += dt
            if (r.age >= r.life) { rocks.removeAt(i); i--; continue }
            val drag = (1f - 0.55f * sec).coerceAtLeast(0f)
            r.vx *= drag; r.vy *= drag
            r.x += r.vx * sec; r.y += r.vy * sec
            r.rot += r.rotV * sec
            val p = r.age / r.life
            val sz = r.size * (r.age / 120f).coerceIn(0f, 1f)
            if (sz < 0.3f) { i--; continue }
            val al = (if (p > 0.66f) ((1f - p) / 0.34f).coerceIn(0f, 1f) else 1f)
            if (p < 0.48f) {
                fill.color = withAlpha(gold, 0.16f * (1f - p / 0.48f) * al)
                c.drawCircle(r.x, r.y, sz * 1.8f, fill)
            }
            val shape = AsteroidShapes.all[r.shape]
            c.save()
            c.translate(r.x, r.y); c.rotate(r.rot); c.scale(sz, sz)
            fill.color = withAlpha(rockBody, al); c.drawPath(shape, fill)
            edge.strokeWidth = 1.1f * d / sz
            edge.color = withAlpha(rim, 0.82f * al); c.drawPath(shape, edge)
            c.restore()
            i--
        }

        val h = head()
        if (h != null && globalAlpha > 0f) {
            fill.color = withAlpha(gold, 0.16f * globalAlpha); c.drawCircle(h.x, h.y, 9f * d, fill)
            fill.color = withAlpha(hot, 0.88f * globalAlpha); c.drawCircle(h.x, h.y, 2.0f * d, fill)
        }
    }
}


// ───────────────────────── 43. Sunbringer Flags ─────────────────────────

/**
 * Bendera biru-malam panjang yang menempel pada "tiang" di ujung jari dan berkibar di belakang goresan.
 * Pangkal (dekat jari) sedikit membulat, di dekatnya ada tiga bintang 4 sudut (besar, sedang, kecil),
 * dan ujungnya berubah jadi kobaran api bercahaya: lidah-lidah tipis yang meliuk, bergradasi
 * indigo → biru → ungu muda → cyan → putih, dengan warna yang terus bergeser.
 */
class FlagTrail(d: Float) : Trail(d) {
    override val fadeMs = 650L

    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val r: Float, val color: Int) { var age = 0f }

    private val n = 48                       // jumlah ruas sepanjang bendera
    private val k = 5                        // jumlah gumpalan plasma di ujung (lebar, saling menimpa)
    private val kf = 4                       // lidah api kecil tambahan di pangkal api (menyela di antara lidah utama)
    private val rootReach = 0.24f            // seberapa jauh (fraksi panjang bendera) lidah api menjulur masuk ke badan navy
    private val rootLen = 0.26f              // panjang pelebaran tiap lidah di pangkalnya (panjang = lembut, bukan runcing)
    private val len = 200f * d
    private val hw = 22f * d                 // setengah lebar bendera
    private val u0 = 0.58f                   // di sini badan mulai terpecah jadi lidah api
    private val tau = 6.2831855f

    /** Pangkal bendera (ujung titik sentuh) berupa persegi panjang bersudut membulat, radius 10dp. */
    private val roundEnv = FloatArray(n) { i ->
        val s = i * len / (n - 1)
        val r = 10f * d
        if (s >= r) 1f else { val q = r - s; ((hw - r + sqrt(r * r - q * q)) / hw).coerceIn(0.1f, 1f) }
    }

    // rantai fisika (ikut jari) dan hasil setelah dikibarkan
    private val px = FloatArray(n)
    private val py = FloatArray(n)
    private val cx = FloatArray(n)
    private val cy = FloatArray(n)
    private val nrx = FloatArray(n)
    private val nry = FloatArray(n)
    private val ws = FloatArray(n)
    private val ends = FloatArray(k)
    private val tipX = FloatArray(k)
    private val tipY = FloatArray(k)
    private val topX = FloatArray(n)
    private val topY = FloatArray(n)
    private val botX = FloatArray(n)
    private val botY = FloatArray(n)

    private var hx = 0f
    private var hy = 0f
    private var ux = -0.98f                  // arah angin: berlawanan dengan gerak jari
    private var uy = 0.2f
    private var tailX = -1f
    private var tailY = 0f
    private var poleSpeed = 0f
    private var fresh = true
    private var bornAt = 0L
    private var sparkAcc = 0f
    private var frontAcc = 0f
    private val sparks = ArrayList<Spark>()

    private val path = Path()
    private val starPath = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    // Tiga bintang (kecil, sedang, besar) berderet dari titik sentuh dan SALING MENYAMBUNG: ujung horizontal
    // bintang yang bersebelahan selalu bersentuhan (jarak pusat = jumlah setengah lebar keduanya, dihitung tiap frame).
    // Bintang terbesar paling dekat jari. Semua ukuran 70% dari sebelumnya (diperkecil 30%).
    private val starFirst = 24f                                          // jarak pusat bintang terbesar dari titik sentuh (dp)
    // Lengan melintang (tinggi) dijaga jauh di bawah setengah lebar bendera, jadi ada celah antara ujung bintang dan tepi bendera.
    private val starArm = floatArrayOf(5.6f, 7.5f, 11.2f)               // setengah tinggi, melintang bendera (dp)
    private val starBn = floatArrayOf(4.6f, 6.4f, 9.9f)                 // setengah panjang, searah bendera (dp)

    // ── gradasi: semua dibuat sekali pada ruang satuan 0..1 (pangkal → ujung), lalu diposisikan tiap frame lewat matriks ──
    private fun argb(a: Int, rgb: Int) = (a shl 24) or (rgb and 0xFFFFFF)
    private fun grad(pos: FloatArray, cols: IntArray) = LinearGradient(0f, 0f, 1f, 0f, cols, pos, Shader.TileMode.CLAMP)

    // Glow lembut: biru gradasi mengikuti warna bendera (navy di pangkal -> biru di ujung). Sengaja redup, tidak cerah.
    private val glowSoft = grad(
        floatArrayOf(0f, 0.45f, 0.70f, 1f),
        intArrayOf(argb(0xFF, 0x1E3A9E), argb(0xFF, 0x1E3A9E), argb(0xFF, 0x2F5BFF), argb(0xFF, 0x4F9CFF)))
    private val glowGrow = floatArrayOf(22f, 17f, 13f, 9f, 6f, 3f)           // ketebalan tiap lapis glow (dp)
    private val glowAlpha = floatArrayOf(0.025f, 0.035f, 0.045f, 0.06f, 0.075f, 0.09f)
    private val navy = grad(
        floatArrayOf(0f, 0.55f, 0.80f, 1f),
        intArrayOf(argb(0xFF, 0x0D1B3E), argb(0xFF, 0x0D1B3E), argb(0xCC, 0x1A237E), argb(0x66, 0x1A237E)))
    private val ring = grad(
        floatArrayOf(0f, 0.48f, 0.68f, 1f),
        intArrayOf(argb(0xFF, 0x304D87), argb(0xFF, 0x304D87), argb(0x00, 0x304D87), argb(0x00, 0x304D87)))
    private val inner = grad(
        floatArrayOf(0f, 0.48f, 0.68f, 1f),
        intArrayOf(argb(0xFF, 0x0F2250), argb(0xFF, 0x0F2250), argb(0x00, 0x0F2250), argb(0x00, 0x0F2250)))
    // Kobaran api biru: empat lapis bersarang (makin ke dalam makin pendek & makin terang).
    // Sambungan dengan badan navy dibuat BLUR: alpha naik pelan dari 0 pada rentang lebar (bukan ujung runcing), dan
    // posisi gradasinya digeser-geser tiap lapis (lihat shift di drawFlag) sehingga pudarnya bergerak.
    private val flame = grad(
        floatArrayOf(0f, 0.34f, 0.60f, 0.78f, 1f),
        intArrayOf(argb(0x00, 0x2538C8), argb(0x00, 0x2538C8), argb(0xD0, 0x2538C8), argb(0xE0, 0x2F5BFF), argb(0xE0, 0x3A78FF)))
    private val flameMid = grad(
        floatArrayOf(0f, 0.40f, 0.64f, 0.82f, 1f),
        intArrayOf(argb(0x00, 0x3C7BFF), argb(0x00, 0x3C7BFF), argb(0xB8, 0x3C7BFF), argb(0xE8, 0x4F9CFF), argb(0xF0, 0x6DB6FF)))
    private val flameCore = grad(
        floatArrayOf(0f, 0.46f, 0.70f, 0.86f, 1f),
        intArrayOf(argb(0x00, 0x7CC8FF), argb(0x00, 0x7CC8FF), argb(0xB0, 0x7CC8FF), argb(0xE8, 0xA8E4FF), argb(0xF0, 0xC8F2FF)))
    private val flameHot = grad(
        floatArrayOf(0f, 0.54f, 0.78f, 1f),
        intArrayOf(argb(0x00, 0xB8F0FF), argb(0x00, 0xB8F0FF), argb(0x90, 0xB8F0FF), argb(0xC0, 0xD6F6FF)))
    private val shM = Matrix()
    private var flagLen = len
    private var flagDeg = 0f
    private var spacingNow = len / (n - 1)   // jarak antar titik rantai saat ini (mengecil sesaat ketika bendera terurai)

    private val sparkColors = intArrayOf(0xFF9CE8FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD1A3FF.toInt(), 0xFF7FA8FF.toInt())

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            fresh = true
            hx = x; hy = y
            for (i in 0 until n) { px[i] = x; py[i] = y }
            poleSpeed = 0f
        }
    }

    override fun hasLive() = sparks.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        val h = strokes.lastOrNull()?.pts?.lastOrNull()
        val sec = dt / 1000f
        if (h != null && a > 0f) {
            if (fresh) { fresh = false; bornAt = now }
            // waktu relatif terhadap awal goresan: uptime mentah (jutaan ms) dalam Float kehilangan presisi sehingga
            // gelombang kibar dan kedipan api melompat-lompat; nilai kecil menjaganya mulus.
            val t = (now - bornAt).toFloat()
            val unf = ((now - bornAt) / 320f).coerceIn(0f, 1f)           // bendera terurai dari tiang
            val ease = 1f - (1f - unf) * (1f - unf)
            spacingNow = len / (n - 1) * (0.04f + 0.96f * ease)
            stepChain(h.x, h.y, sec, spacingNow)
            shape(t)
            drawFlag(c, t, a)
            spawnSparks(sec, a)
        }
        drawSparks(c, sec)
    }

    /** Rantai titik mengikuti jari, lalu pelan-pelan melurus searah angin. */
    private fun stepChain(x: Float, y: Float, sec: Float, spacing: Float) {
        val mx = x - hx
        val my = y - hy
        val mv = hypot(mx, my)
        val inst = if (sec > 0f) mv / sec / d else 0f
        poleSpeed += (inst - poleSpeed) * min(1f, sec * 6f)
        if (mv > 0.8f * d) {
            val blend = min(1f, sec * 7f)
            ux += (-mx / mv - ux) * blend
            uy += (-my / mv - uy) * blend
            val l = hypot(ux, uy)
            if (l > 0.001f) { ux /= l; uy /= l }
        }
        hx = x; hy = y
        px[0] = x; py[0] = y
        val relax = 1f - exp(-2.4f * sec)
        for (i in 1 until n) {
            px[i] += (hx + ux * spacing * i - px[i]) * relax
            py[i] += (hy + uy * spacing * i - py[i]) * relax
            var vx = px[i] - px[i - 1]
            var vy = py[i] - py[i - 1]
            var l = hypot(vx, vy)
            if (l < 0.001f) { vx = ux; vy = uy; l = 1f }
            px[i] = px[i - 1] + vx / l * spacing
            py[i] = py[i - 1] + vy / l * spacing
        }
    }

    /** Liukan lidah api: dua gelombang yang makin kuat ke arah ujung. */
    private fun sway(j: Int, u: Float, t: Float): Float {
        if (u <= u0) return 0f
        val tt = ((u - u0) / (1f - u0)).coerceIn(0f, 1f)
        val w = sin(t * 0.009f + j * 1.9f - u * 8f) + 0.45f * sin(t * 0.014f + j * 3.1f - u * 13f)
        return w * hw * 0.6f * tt.pow(1.2f)
    }

    /** Beri gelombang kibar pada rantai dan hitung panjang tiap lidah api. */
    private fun shape(t: Float) {
        val amp = 0.75f + min(0.8f, poleSpeed / 1100f)
        for (i in 0 until n) {
            val u = i / (n - 1f)
            val i0 = if (i > 0) i - 1 else 0
            val i1 = if (i < n - 1) i + 1 else n - 1
            var tx = px[i1] - px[i0]
            var ty = py[i1] - py[i0]
            val l = hypot(tx, ty)
            if (l < 0.001f) { tx = ux; ty = uy } else { tx /= l; ty /= l }
            val nx = -ty
            val ny = tx
            nrx[i] = nx; nry[i] = ny
            val ph = u * tau * 1.55f - t * 0.0125f
            val w = (sin(ph) + 0.32f * sin(2.3f * ph + 1.3f)) * (1.2f + 15f * u.pow(1.25f)) * d * amp
            cx[i] = px[i] + nx * w
            cy[i] = py[i] + ny * w
            ws[i] = 1f + 0.16f * cos(ph) * min(1f, u * 3f)
        }
        val tl = hypot(px[n - 1] - px[n - 4], py[n - 1] - py[n - 4])
        if (tl > 0.001f) { tailX = (px[n - 1] - px[n - 4]) / tl; tailY = (py[n - 1] - py[n - 4]) / tl }
        for (j in 0 until k) {
            val v = -1f + (2f * j + 1f) / k
            val bias = 1f - v * v                                      // lidah tengah paling panjang
            val flick = 0.5f + 0.5f * sin(t * 0.0075f + j * 2.3f + sin(t * 0.003f + j) * 1.6f)
            val flick2 = 0.5f + 0.5f * sin(t * 0.0123f + j * 1.1f)
            ends[j] = (u0 + (1f - u0) * (0.72f + 0.28f * (0.55f * bias + 0.30f * flick + 0.15f * flick2))).coerceAtMost(1f)
            val i = (ends[j] * (n - 1)).toInt().coerceIn(0, n - 1)
            val u = i / (n - 1f)
            val lat = v * hw * 0.65f + sway(j, u, t)
            tipX[j] = cx[i] + nrx[i] * lat
            tipY[j] = cy[i] + nry[i] * lat
        }
    }

    /**
     * Satu lapis bendera = gabungan [k] pita; tiap pita runcing menjadi lidah api setelah [u0].
     * [scale] < 1 membuat versi lebih kecil (inti api), [grow] > 0 menebalkan (untuk glow).
     * [root] = true: lapis api. Tiap lidah juga RUNCING di pangkalnya dan menjulur ke dalam badan navy dengan panjang
     * yang berkedip terus, jadi sambungan navy-api berupa kobaran bergerigi yang menari, bukan garis lurus.
     */
    private fun buildPass(scale: Float, grow: Float, t: Float, root: Boolean) {
        path.rewind()
        val total = if (root) k + kf else k
        for (j in 0 until total) {
            val filler = j >= k
            val v = if (filler) -0.6f + 0.4f * (j - k) else -1f + (2f * j + 1f) / k
            val fl = 0.5f + 0.5f * sin(t * 0.0068f + j * 2.9f + sin(t * 0.0027f + j * 1.3f) * 1.7f)
            val endU = if (filler) u0 + (1f - u0) * (0.22f + 0.16f * fl) else ends[j]
            val wMul = if (filler) 0.6f else 1f
            val startU = if (root) u0 - rootReach * (if (filler) 0.55f else 1f) * (0.35f + 0.65f * fl) * scale else 0f
            val endS = u0 + (endU - u0) * scale
            val first = (startU * (n - 1)).toInt().coerceIn(0, n - 1)
            val last = min(n - 1, Math.ceil((endS * (n - 1)).toDouble()).toInt())
            var m = 0
            for (i in first..last) {
                val u = i / (n - 1f)
                // plasma: gumpalan lebar yang menggembung setelah u0 lalu menyempit membulat; pusatnya merapat ke tengah
                val tt = if (u <= u0) 0f else ((u - u0) / (endS - u0)).coerceIn(0f, 1f)
                val g = if (u <= u0) 1f else sqrt(1f - tt.pow(1.7f))
                val bu = ((u - u0) / (1f - u0)).coerceIn(0f, 1f)
                // sin(bu * π) di bu = 1 bernilai sedikit NEGATIF (3.1416f > π), dan negatif.pow(0.8f) = NaN. NaN di satu titik
                // membuat seluruh path dibuang oleh Skia. Jaga agar tidak pernah negatif.
                val bulge = if (u <= u0) 1f else 1f + 1.0f * sin(bu * 3.1416f).coerceAtLeast(0f).pow(0.8f)
                val pinch = 1f - 0.35f * bu
                val env = roundEnv[i]
                // peruncingan pangkal lidah api: 0 di ujung runcing -> 1 setelah rootLen
                val rs = if (root) ((u - startU) / rootLen).coerceIn(0f, 1f) else 1f
                val rise = if (root) rs * rs * (3f - 2f * rs) else 1f   // halus, tanpa ujung tajam
                // ujung runcing ikut meliuk (makin kuat di ujung)
                val wag = if (root) sin(t * 0.010f + j * 2.1f - u * 10f) * hw * 0.12f * (1f - rise) * scale else 0f
                val lat = (v * hw * scale * ws[i]) * env * pinch + sway(j, u, t) * scale + wag
                val half = (hw / k * 1.35f * scale * g * ws[i] * bulge * wMul) * env * rise + grow * min(1f, g * 3f)
                val mx = cx[i] + nrx[i] * lat
                val my = cy[i] + nry[i] * lat
                topX[m] = mx + nrx[i] * half; topY[m] = my + nry[i] * half
                botX[m] = mx - nrx[i] * half; botY[m] = my - nry[i] * half
                m++
            }
            if (m < 2) continue
            path.moveTo(topX[0], topY[0])
            for (q in 1 until m) path.lineTo(topX[q], topY[q])
            for (q in m - 1 downTo 0) path.lineTo(botX[q], botY[q])
            path.close()
        }
    }

    /** Gambar satu lapis dengan gradasi [sh]; [shift]/[stretch] menggeser dan meregangkan warna sepanjang bendera. */
    private fun pass(c: Canvas, scale: Float, grow: Float, sh: Shader, alpha: Float, t: Float, shift: Float = 0f, stretch: Float = 1f, root: Boolean = false) {
        buildPass(scale, grow, t, root)
        shM.setScale(flagLen * stretch, 1f)
        shM.postTranslate(shift * flagLen, 0f)
        shM.postRotate(flagDeg)
        shM.postTranslate(cx[0], cy[0])
        sh.setLocalMatrix(shM)
        fill.style = Paint.Style.FILL
        fill.shader = sh
        fill.color = withAlpha(Color.WHITE, alpha)
        c.drawPath(path, fill)
        fill.shader = null
    }

    private fun drawFlag(c: Canvas, t: Float, a: Float) {
        // sumbu gradasi: dari pangkal ke ujung bendera
        val ddx = cx[n - 1] - cx[0]
        val ddy = cy[n - 1] - cy[0]
        flagLen = max(hypot(ddx, ddy), len * 0.55f)
        flagDeg = if (hypot(ddx, ddy) > 1f) (Math.atan2(ddy.toDouble(), ddx.toDouble()) * 57.29578).toFloat()
                  else (Math.atan2(-uy.toDouble(), -ux.toDouble()) * 57.29578).toFloat()

        // tanpa garis tepi / halo ganda: glow lembut berlapis tipis (biru gradasi, redup) di sekeliling bendera
        for (q in glowGrow.indices) pass(c, 1f, glowGrow[q] * d, glowSoft, glowAlpha[q] * a, t)
        pass(c, 1f, 0f, navy, a, t)                                        // badan navy, memudar di bagian api
        val sh1 = 0.05f * sin(t * 0.0016f) + 0.025f * sin(t * 0.0043f + 1f)   // pudar sambungan bergeser-geser
        pass(c, 1f, 0f, flame, 0.95f * a, t, sh1, 1f, true)                // lapis luar: biru tua
        pass(c, 0.80f, 0f, flameMid, 0.92f * a, t, -sh1, 1f, true)         // biru terang
        pass(c, 0.58f, 0f, flameCore, 0.90f * a, t, sh1, 1f, true)         // biru langit
        pass(c, 0.34f, 0f, flameHot, 0.85f * a, t, -sh1, 1f, true)         // inti biru sangat muda

        // cahaya lembut di ujung tiap lidah api
        for (j in 0 until k) {
            fill.color = withAlpha(0xFF8FEFFF.toInt(), 0.20f * a); c.drawCircle(tipX[j], tipY[j], 4.5f * d, fill)
        }

        // ujung titik sentuh: cukup sudut membulat (lihat roundEnv), tanpa tiang atau titik

        // tiga bintang 4 sudut yang MENYATU dengan bendera: digambar di koordinat bendera (sepanjang, selebar), jadi
        // melengkung mengikuti gelombang kibar. Lengan panjang melintang lebar bendera (tegak), lengan pendek searah
        // bendera; ujung pendek bintang bersebelahan selalu bersentuhan. Besar → sedang → kecil dari jari.
        val sPos = FloatArray(3)          // posisi pusat sepanjang bendera (px)
        val sHalf = FloatArray(3)         // setengah panjang searah bendera (px)
        var run = starFirst * d
        for (idx in intArrayOf(2, 1, 0)) {
            val pulse = 1f + 0.07f * sin(t * 0.009f + idx * 1.7f)
            val hs = starBn[idx] * d * pulse
            if (idx != 2) run += sHalf[idx + 1] + hs
            sPos[idx] = run
            sHalf[idx] = hs
        }
        for (idx in 0 until 3) {
            val pulse = 1f + 0.07f * sin(t * 0.009f + idx * 1.7f)
            val lArm = starArm[idx] * d * pulse
            val sArm = sHalf[idx]
            warpStar(sPos[idx], sArm * 1.45f, lArm * 1.55f)
            fill.color = withAlpha(0xFF6FA2FF.toInt(), 0.28f * a); c.drawPath(starPath, fill)
            warpStar(sPos[idx], sArm * 1.2f, lArm * 1.2f)
            fill.color = withAlpha(0xFFA9C8FF.toInt(), 0.40f * a); c.drawPath(starPath, fill)
            warpStar(sPos[idx], sArm, lArm)
            fill.color = withAlpha(Color.WHITE, a); c.drawPath(starPath, fill)
        }
    }

    /** Titik pada bendera: [s] = jarak dari jari sepanjang bendera (px), [b] = jarak melintang dari garis tengah (px, sebelum skala lebar). */
    private fun flagX(s: Float, b: Float): Float {
        val fi = (s / spacingNow).coerceIn(0f, n - 1.001f)
        val i = fi.toInt(); val f = fi - i
        val w = ws[i] + (ws[i + 1] - ws[i]) * f
        val nx = nrx[i] + (nrx[i + 1] - nrx[i]) * f
        return cx[i] + (cx[i + 1] - cx[i]) * f + nx * b * w
    }

    private fun flagY(s: Float, b: Float): Float {
        val fi = (s / spacingNow).coerceIn(0f, n - 1.001f)
        val i = fi.toInt(); val f = fi - i
        val w = ws[i] + (ws[i + 1] - ws[i]) * f
        val ny = nry[i] + (nry[i + 1] - nry[i]) * f
        return cy[i] + (cy[i + 1] - cy[i]) * f + ny * b * w
    }

    /**
     * Bintang 4 sudut berlekuk di koordinat bendera: setengah panjang [sa] searah bendera, [lb] melintang.
     * Tepinya dipecah jadi banyak ruas lalu dipetakan titik demi titik, sehingga ikut melengkung bersama gelombang.
     */
    private fun warpStar(sc: Float, sa: Float, lb: Float) {
        val e = 0f      // titik kontrol tepat di pusat: sisi sangat cekung, ujung runcing
        // titik awal & akhir tiap kurva kuadrat: (0,-lb) → (sa,0) → (0,lb) → (-sa,0) → (0,-lb); kontrol dekat pusat
        val ax = floatArrayOf(0f, sa, 0f, -sa, 0f)
        val bx = floatArrayOf(-lb, 0f, lb, 0f, -lb)
        val cax = floatArrayOf(e * sa, e * sa, -e * sa, -e * sa)
        val cbx = floatArrayOf(-e * lb, e * lb, e * lb, -e * lb)
        starPath.rewind()
        starPath.moveTo(flagX(sc + ax[0], bx[0]), flagY(sc + ax[0], bx[0]))
        val steps = 8
        for (q in 0 until 4) {
            for (k2 in 1..steps) {
                val u = k2 / steps.toFloat()
                val v = 1f - u
                val aa = v * v * ax[q] + 2f * v * u * cax[q] + u * u * ax[q + 1]
                val bb = v * v * bx[q] + 2f * v * u * cbx[q] + u * u * bx[q + 1]
                starPath.lineTo(flagX(sc + aa, bb), flagY(sc + aa, bb))
            }
        }
        starPath.close()
    }

    /** Percikan api kecil (cyan, putih, ungu muda) yang lepas dari ujung lidah api, naik sambil memudar. */
    private fun spawnSparks(sec: Float, a: Float) {
        if (a < 0.25f) return
        sparkAcc += sec * 46f
        while (sparkAcc >= 1f) {
            sparkAcc -= 1f
            if (sparks.size >= 120) break
            val j = (rnd() * k).toInt().coerceIn(0, k - 1)
            val sp = (20f + rnd() * 55f) * d
            sparks.add(Spark(
                tipX[j], tipY[j],
                tailX * sp + (rnd() - 0.5f) * 50f * d,
                tailY * sp + (rnd() - 0.5f) * 50f * d - (14f + rnd() * 34f) * d,
                520f + rnd() * 700f, (0.9f + rnd() * 1.5f) * d,
                sparkColors[(rnd() * sparkColors.size).toInt().coerceIn(0, sparkColors.size - 1)]
            ))
        }
        // Partikel di bagian depan (dekat jari): jauh lebih jarang (~30% dari ekor), lebih kecil, umur lebih pendek.
        // Keluar dari sekitar pangkal bendera lalu TERHEMPAS ANGIN ke belakang (searah ekor), dengan sedikit simpangan acak.
        frontAcc += sec * 14f
        while (frontAcc >= 1f) {
            frontAcc -= 1f
            if (sparks.size >= 120) break
            val s = rnd() * len * 0.22f
            val b = (rnd() - 0.5f) * 2f * hw * 0.9f
            val sp = (30f + rnd() * 60f) * d                 // kecepatan hempasan ke belakang
            val side = (rnd() - 0.5f) * 36f * d              // simpangan acak ke samping
            sparks.add(Spark(
                flagX(s, b), flagY(s, b),
                tailX * sp - tailY * side,
                tailY * sp + tailX * side - (4f + rnd() * 14f) * d,
                420f + rnd() * 560f, (0.7f + rnd() * 1.2f) * d,
                sparkColors[(rnd() * sparkColors.size).toInt().coerceIn(0, sparkColors.size - 1)]
            ))
        }
    }

    private fun drawSparks(c: Canvas, sec: Float) {
        var i = sparks.size - 1
        while (i >= 0) {
            val s = sparks[i]
            s.age += sec * 1000f
            if (s.age >= s.life) { sparks.removeAt(i); i--; continue }
            s.vx *= (1f - 1.2f * sec).coerceAtLeast(0f)
            s.vy *= (1f - 0.6f * sec).coerceAtLeast(0f)
            s.x += s.vx * sec; s.y += s.vy * sec
            val p = s.age / s.life
            val al = 1f - p
            val r = s.r * (1f - 0.5f * p)
            fill.color = withAlpha(s.color, 0.25f * al); c.drawCircle(s.x, s.y, r * 2.8f, fill)
            fill.color = withAlpha(mix(0xFFFFFFFF.toInt(), s.color, p), al); c.drawCircle(s.x, s.y, r, fill)
            i--
        }
    }
}


// ───────────────────────── 45. Paimon Trail ─────────────────────────

/**
 * Partikel rasi bintang ala Paimon (mengikuti contoh PaimonParticles): di sekitar jari muncul secara acak
 * gugusan kecil berisi 2-4 titik cahaya yang saling disambung garis (tidak menyambung satu goresan penuh),
 * ditambah titik-titik tunggal dan kilau silang warna-warni. Semua titik melayang acak dengan pelan, garis
 * ikut memanjang/memendek mengikuti titiknya, lalu memudar. Setelah jari dilepas semuanya memudar bersama
 * (mengikuti pengaturan kecepatan pudar) dan diputar suara dari [PaimonAssets].
 */
class PaimonTrail(d: Float) : Trail(d) {
    override val fadeMs = 1000L

    /** Satu partikel. [prev]/[prev2] hanya dipakai titik rasi: simpul yang disambung garis. */
    private class P(
        val x0: Float, val y0: Float, var vx: Float, var vy: Float,
        val size: Float, val life: Float, val phase: Float, val rot: Float, val tone: Int,
        val prev: P?, val prev2: P?
    ) {
        var age = 0f
        var x = x0
        var y = y0
        val alive: Boolean get() = age < life
    }

    private class Pal(core: Int, blue: Int, line: Int, s0: Int, s1: Int, s2: Int, s3: Int, s4: Int, val glow: Int) {
        val coreF = PorterDuffColorFilter(core, PorterDuff.Mode.SRC_IN)
        val blueF = PorterDuffColorFilter(blue, PorterDuff.Mode.SRC_IN)
        val lineF = PorterDuffColorFilter(line, PorterDuff.Mode.SRC_IN)
        val sparkF = arrayOf(
            PorterDuffColorFilter(s0, PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(s1, PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(s2, PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(s3, PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(s4, PorterDuff.Mode.SRC_IN)
        )
        val dustF = arrayOf(
            PorterDuffColorFilter(0xFF14F55C.toInt(), PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(0xFF1AC0E8.toInt(), PorterDuff.Mode.SRC_IN),
            PorterDuffColorFilter(0xFF0A61FF.toInt(), PorterDuff.Mode.SRC_IN)
        )
    }

    private val palDark = Pal(0xFFF2F8FF.toInt(), 0xFF70BDFF.toInt(), 0xFFDCEBFF.toInt(),
        0xFF66F0FF.toInt(), 0xFFAEE6FF.toInt(), 0xFF7CFFC4.toInt(), 0xFFFF7AD9.toInt(), 0xFF5C8DFF.toInt(), 0xFF6FA3FF.toInt())
    private val palLight = Pal(0xFF2F54C9.toInt(), 0xFF3F6CF0.toInt(), 0xFF3F6CF0.toInt(),
        0xFF1493C2.toInt(), 0xFF3F6CF0.toInt(), 0xFF12A878.toInt(), 0xFFD2379F.toInt(), 0xFF2E5BE8.toInt(), 0xFF5B8CFF.toInt())

    private val dots = ArrayList<P>()
    private val motes = ArrayList<P>()
    private val sparks = ArrayList<P>()
    private val dust = ArrayList<P>()
    private var lastX = 0f
    private var lastY = 0f
    private var hasLast = false
    private var gap = 24f * d
    private var dying = false
    private var gFade = 1f

    /** Pengali kecepatan semua gerak (melayang, kilau, butiran, debu). 1.1 = 10% lebih cepat. */
    private val motionScale = 1.1f

    private val tex = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val rect = RectF()

    override fun onLift() { PaimonAssets.playRelease() }

    private fun newDot(x: Float, y: Float, size: Float, life: Float, prev: P?, prev2: P?): P {
        val ang = rnd() * 6.2832f
        val sp = (3f + rnd() * 9f) * d
        val p = P(x, y, cos(ang) * sp, sin(ang) * sp, size, life, rnd() * 6.2832f, 0f, 0, prev, prev2)
        dots.add(p)
        if (dots.size > 90) dots.removeAt(0)
        return p
    }

    /** Gugusan 2-4 titik yang disambung garis; titik ke-3/4 kadang ikut tersambung ke titik pertama. */
    private fun spawnCluster(x: Float, y: Float) {
        val r = rnd()
        val n = if (r < 0.45f) 2 else if (r < 0.8f) 3 else 4
        val base = 1700f + rnd() * 1100f
        var prev: P? = null
        var first: P? = null
        for (k in 0 until n) {
            val ang = rnd() * 6.2832f
            val dist = (6f + rnd() * 34f) * d
            val big = rnd() < 0.35f
            val size = (if (big) 8f + rnd() * 6f else 3.5f + rnd() * 3.5f) * d
            val branch = if (k >= 2 && rnd() < 0.4f) first else null
            val p = newDot(x + cos(ang) * dist, y + sin(ang) * dist, size, base + rnd() * 400f, prev, branch)
            if (first == null) first = p
            prev = p
        }
    }

    /** Titik tunggal tanpa garis. */
    private fun spawnLone(x: Float, y: Float) {
        val ang = rnd() * 6.2832f
        val dist = (6f + rnd() * 46f) * d
        newDot(x + cos(ang) * dist, y + sin(ang) * dist, (2.5f + rnd() * 4.5f) * d,
            1500f + rnd() * 1500f, null, null)
    }

    private fun spawnAt(x: Float, y: Float) {
        lastX = x; lastY = y; hasLast = true
        gap = (22f + rnd() * 26f) * d
        if (rnd() < 0.55f) spawnCluster(x, y)
        repeat(1 + (rnd() * 2).toInt()) { spawnLone(x, y) }
        repeat(1 + (rnd() * 2).toInt()) { spawnSpark(x, y) }
        if (rnd() < 0.4f) spawnMote(x, y)
    }

    private fun spawnSpark(x: Float, y: Float) {
        if (sparks.size >= 60) return
        val ang = rnd() * 6.2832f
        val dist = (8f + rnd() * 26f) * d
        sparks.add(P(x + cos(ang) * dist, y + sin(ang) * dist,
            (rnd() - 0.5f) * 8f * d, -(1f + rnd() * 6f) * d,
            (8f + rnd() * 10f) * d, 1100f + rnd() * 1100f, rnd() * 6.2832f,
            (rnd() - 0.5f) * 30f, (rnd() * 5f).toInt().coerceAtMost(4), null, null))
    }

    private fun spawnMote(x: Float, y: Float) {
        if (motes.size >= 50) return
        motes.add(P(x + (rnd() - 0.5f) * 40f * d, y + (rnd() - 0.5f) * 40f * d,
            (rnd() - 0.5f) * 5f * d, -(3f + rnd() * 9f) * d,
            (2.6f + rnd() * 2.6f) * d, 1500f + rnd() * 1500f, rnd() * 6.2832f, 0f, 0, null, null))
    }

    private fun spawnDust(x: Float, y: Float) {
        if (dust.size >= 60) return
        val ang = rnd() * 6.2832f
        val sp = (6f + rnd() * 14f) * d
        dust.add(P(x + (rnd() - 0.5f) * 10f * d, y + (rnd() - 0.5f) * 10f * d,
            cos(ang) * sp, sin(ang) * sp - 6f * d,
            (1.6f + rnd() * 2.2f) * d, 500f + rnd() * 300f, rnd() * 6.2832f, 0f,
            (rnd() * 3f).toInt().coerceAtMost(2), null, null))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { dying = false; gFade = 1f; hasLast = false; spawnAt(x, y); return }
        if (!hasLast) { spawnAt(x, y); return }
        if (hypot(x - lastX, y - lastY) >= gap) spawnAt(x, y)
        else if (rnd() < 0.05f) spawnMote(x, y)
    }

    override fun hasLive() = dots.isNotEmpty() || motes.isNotEmpty() || sparks.isNotEmpty() || dust.isNotEmpty()

    /** Selubung hidup: muncul cepat, bertahan, memudar di 45% terakhir umurnya. */
    private fun env(p: P): Float {
        val inn = (p.age / 140f).coerceIn(0f, 1f)
        val out = ((1f - p.age / p.life) / 0.45f).coerceIn(0f, 1f)
        return min(inn, out)
    }

    private fun drawTex(c: Canvas, bmp: android.graphics.Bitmap?, x: Float, y: Float, half: Float,
                        filter: PorterDuffColorFilter, alpha: Float) {
        if (bmp == null || alpha <= 0.01f) return
        tex.colorFilter = filter
        tex.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        rect.set(x - half, y - half, x + half, y + half)
        c.drawBitmap(bmp, null, rect, tex)
    }

    /** Garis tumbuh dari titik lama ke titik baru dalam ~160 ms. */
    private fun grow(p: P): Float {
        val q = 1f - (p.age / 160f).coerceIn(0f, 1f)
        return 1f - q * q
    }

    private fun drawLink(c: Canvas, a: P, b: P, pal: Pal, g: Float) {
        val al = min(env(a), env(b)) * gFade
        if (al <= 0.01f) return
        val ex = a.x + (b.x - a.x) * g
        val ey = a.y + (b.y - a.y) * g
        val dx = ex - a.x
        val dy = ey - a.y
        val len = hypot(dx, dy)
        if (len < 1f) return
        val bmp = PaimonAssets.line
        if (bmp == null) {
            line.strokeWidth = 1.4f * d; line.color = withAlpha(pal.glow, 0.9f * al); c.drawLine(a.x, a.y, ex, ey, line)
            return
        }
        val w = 11f * d
        tex.colorFilter = pal.lineF
        tex.alpha = (al * 0.95f * 255f).toInt()
        c.save()
        c.translate(a.x, a.y)
        c.rotate(Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat())
        rect.set(0f, -w / 2f, len, w / 2f)
        c.drawBitmap(bmp, null, rect, tex)
        c.restore()
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val onDark = ColorUtils.calculateLuminance(ink) > 0.5
        val pal = if (onDark) palDark else palLight
        val sec = dt / 1000f

        // setelah jari dilepas semua partikel memudar bersama; jangan muncul lagi saat strokes dibersihkan
        if (releasedAt >= 0L) { dying = true; gFade = fade(now) }
        if (dying && gFade <= 0f) {
            dots.clear(); motes.clear(); sparks.clear(); dust.clear(); hasLast = false
            return
        }

        // ── perbarui posisi dan umur
        for (list in arrayOf(dots, motes, sparks, dust)) {
            var i = list.size - 1
            while (i >= 0) {
                val p = list[i]
                p.age += dt
                if (p.age >= p.life) { list.removeAt(i); i--; continue }
                if (list === dots) {
                    // melayang acak: kecepatan berubah sedikit demi sedikit, dibatasi agar tetap pelan
                    p.vx += (rnd() - 0.5f) * 70f * d * sec * motionScale
                    p.vy += (rnd() - 0.5f) * 70f * d * sec * motionScale
                    val sp = hypot(p.vx, p.vy)
                    val mx = 16f * d * motionScale
                    if (sp > mx) { p.vx *= mx / sp; p.vy *= mx / sp }
                }
                p.x += p.vx * sec * motionScale; p.y += p.vy * sec * motionScale
                i--
            }
        }

        // ── garis penghubung (di bawah titik)
        for (p in dots) {
            val a = p.prev
            if (a != null && a.alive) drawLink(c, a, p, pal, grow(p))
            val b = p.prev2
            if (b != null && b.alive && p.prev2 !== p.prev) drawLink(c, b, p, pal, grow(p))
        }

        // ── butiran redup
        for (m in motes) {
            val al = env(m) * (0.5f + 0.5f * sin(m.age * 0.008f + m.phase)) * gFade
            if (al <= 0.01f) continue
            if (PaimonAssets.dot == null) {
                fill.color = withAlpha(pal.glow, 0.7f * al); c.drawCircle(m.x, m.y, m.size * 0.5f, fill)
            } else drawTex(c, PaimonAssets.dot, m.x, m.y, m.size / 0.27f / 2f, pal.blueF, 0.8f * al)
        }

        // ── titik rasi: cahaya lembut + tekstur titik berinti terang
        for (p in dots) {
            val al = env(p) * gFade
            if (al <= 0.01f) continue
            val u = (p.age / 240f).coerceIn(0f, 1f)
            val pop = 1f + 2.70158f * (u - 1f) * (u - 1f) * (u - 1f) + 1.70158f * (u - 1f) * (u - 1f)
            val r = p.size * 0.5f * pop * (0.9f + 0.1f * sin(p.age * 0.007f + p.phase))
            fill.color = withAlpha(pal.glow, 0.10f * al); c.drawCircle(p.x, p.y, r * 3.4f, fill)
            fill.color = withAlpha(pal.glow, 0.24f * al); c.drawCircle(p.x, p.y, r * 1.9f, fill)
            if (PaimonAssets.dot == null) {
                fill.color = withAlpha(Color.WHITE, al); c.drawCircle(p.x, p.y, r, fill)
            } else {
                drawTex(c, PaimonAssets.dot, p.x, p.y, r / 0.27f, pal.blueF, 0.95f * al)
                drawTex(c, PaimonAssets.dot, p.x, p.y, r * 0.62f / 0.27f, pal.coreF, al)
            }
        }

        // ── kilau bintang
        for (s in sparks) {
            val e = env(s)
            val tw = 0.55f + 0.45f * sin(s.age * 0.012f + s.phase)
            val al = e * tw * gFade
            if (al <= 0.01f) continue
            val sz = s.size * (0.6f + 0.4f * e)
            val bmp = PaimonAssets.sparkle
            if (bmp == null) {
                fill.color = withAlpha(pal.glow, al); c.drawCircle(s.x, s.y, sz * 0.18f, fill)
            } else {
                c.save()
                c.rotate(s.rot, s.x, s.y)
                drawTex(c, bmp, s.x, s.y, sz, pal.sparkF[s.tone], al)
                c.restore()
            }
        }

        // ── debu hijau-biru di ujung jari
        for (u in dust) {
            val al = env(u) * gFade
            if (al <= 0.01f) continue
            if (PaimonAssets.dot == null) {
                fill.color = withAlpha(pal.glow, al); c.drawCircle(u.x, u.y, u.size * 0.5f, fill)
            } else drawTex(c, PaimonAssets.dot, u.x, u.y, u.size / 0.27f / 2f, pal.dustF[u.tone], al)
        }

        // ── ujung jari: orb berdenyut
        val h = head()
        if (h != null) {
            val pulse = 0.88f + 0.12f * sin(now * 0.012f)
            fill.color = withAlpha(pal.glow, 0.16f); c.drawCircle(h.x, h.y, 16f * d * pulse, fill)
            fill.color = withAlpha(pal.glow, 0.32f); c.drawCircle(h.x, h.y, 8.5f * d * pulse, fill)
            if (PaimonAssets.dot == null) {
                fill.color = withAlpha(Color.WHITE, 0.95f); c.drawCircle(h.x, h.y, 3.4f * d, fill)
            } else drawTex(c, PaimonAssets.dot, h.x, h.y, 3.6f * d / 0.27f, pal.coreF, 0.95f)
            if (rnd() < sec * 18f) spawnDust(h.x, h.y)
            if (rnd() < sec * 4f) spawnSpark(h.x, h.y)
        }
    }
}


// ───────────────────────── 46. Rasengan ─────────────────────────

/**
 * Rasengan ala Naruto: bola chakra biru muda yang berputar seperti tornado mini dengan inti putih, dikelilingi
 * cincin pijar bergerigi halus dan kilau sinar. Titik sentuh jadi pusat bola.
 * Saat digerakkan cepat, bola meninggalkan jejak seperti rekaman kamera pada bola berpijar (long exposure):
 * pita cahaya yang meruncing, berisi untaian heliks yang berputar dan garis arus halus, ditambah percikan chakra
 * yang terhempas ke belakang.
 *
 * Goresan angin di dalam bola berputar ke segala arah (kiri, kanan, atas, bawah, searah dan berlawanan jarum jam)
 * dengan kecepatan [innerSpin] kali lipat.
 *
 * Bila jari ditahan (tidak dilepas): setelah 2 detik, goresan angin biru transparan melengkung dan tersedot masuk
 * ke bola dari sekeliling. Setelah ~4,2 detik muncul empat bilah shuriken putih berpijar (lengkungan tipis) dari
 * balik bola yang sama; bola biru aslinya tetap dipertahankan (tidak berganti warna), angin makin besar dan busur
 * angin mengorbit.
 */
class RasenganTrail(d: Float) : Trail(d) {
    override val fadeMs = 450L

    private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val r: Float, val white: Boolean) { var age = 0f }

    /** Satu goresan arus di permukaan bola: heliks pendek (lintang [lat] berubah pelan sebesar [kappa]) yang berputar. */
    private class Streak(val lat: Float, val kappa: Float, val span: Float, val speed: Float, val off: Float, val tone: Int, val w: Float, val roll: Float, val pitch: Float)

    /** Satu goresan angin yang menyusur spiral ke dalam bola: [u] 0 (jauh) .. 1 (sampai di bola). */
    private class Wind(var phi: Float, var u: Float, var rate: Float, val w: Float, val len: Float)

    private val rad = 21f * d                    // jari-jari bola
    private val tau = 6.2831855f
    private val win = 560f                       // umur jejak pita (ms, sebelum diskalakan panjang jejak)
    private val maxP = 140
    private val innerSpin = 5f                   // pengali kecepatan putar angin di dalam bola (1f = kecepatan lama)

    // ── jadwal tahan-sentuh (detik sejak jari menyentuh)
    private val chargeAt = 2.0f                  // angin mulai tersedot masuk
    private val chargeRamp = 0.8f
    private val morphAt = 4.2f                   // bola berubah jadi shuriken
    private val morphDur = 0.5f

    private fun col(a: Int, rgb: Int) = (a shl 24) or (rgb and 0xFFFFFF)

    // ── gradasi (dibuat sekali di sekitar titik asal; kanvas digeser ke titik sentuh saat menggambar)
    private val haloShader = RadialGradient(0f, 0f, rad * 2.3f,
        intArrayOf(col(0x60, 0x9FD8F5), col(0x60, 0x9FD8F5), col(0x70, 0xA8DDF8), col(0x30, 0x7FC0F0), col(0x12, 0x6BB0EC), col(0x00, 0x6BB0EC)),
        floatArrayOf(0f, 0.40f, 0.48f, 0.64f, 0.84f, 1f), Shader.TileMode.CLAMP)
    private val bodyShader = RadialGradient(0f, 0f, rad,
        intArrayOf(col(0xFF, 0xF4FCFF), col(0xFF, 0xB5DEFF), col(0xFF, 0x78B8F5), col(0xFF, 0x4F94E4), col(0xFF, 0x8CC4FF)),
        floatArrayOf(0f, 0.30f, 0.70f, 0.93f, 1f), Shader.TileMode.CLAMP)
    private val coreShader = RadialGradient(0f, 0f, rad * 0.75f,
        intArrayOf(col(0xFF, 0xFFFFFF), col(0xB0, 0xE8F8FF), col(0x00, 0xBFE6FF)),
        floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
    // pijar bola: luar (cincin cahaya di sekeliling tepi), dalam (kilau dari tengah) dan tepi dalam (rim light)
    private val outerGlowShader = RadialGradient(0f, 0f, rad * 2.0f,
        intArrayOf(col(0x00, 0x9FD8F5), col(0x00, 0x9FD8F5), col(0xC0, 0xBFE8FF), col(0x70, 0x5FB4FF), col(0x28, 0x3D9BFF), col(0x00, 0x3D9BFF)),
        floatArrayOf(0f, 0.46f, 0.52f, 0.64f, 0.82f, 1f), Shader.TileMode.CLAMP)
    private val innerGlowShader = RadialGradient(0f, 0f, rad,
        intArrayOf(col(0xE0, 0xFFFFFF), col(0x80, 0xCFF0FF), col(0x00, 0x9FD8F5)),
        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    private val rimShader = RadialGradient(0f, 0f, rad,
        intArrayOf(col(0x00, 0xFFFFFF), col(0x00, 0xFFFFFF), col(0x55, 0xCFEEFF), col(0xB0, 0xFFFFFF)),
        floatArrayOf(0f, 0.55f, 0.85f, 1f), Shader.TileMode.CLAMP)
    private val clip = Path().apply { addCircle(0f, 0f, rad * 0.985f, Path.Direction.CW) }

    private val streaks: List<Streak> = run {
        val r = Random(11)
        List(32) { i ->
            val lat = r.nextFloat() * 1.7f - 0.85f
            val dir = if (r.nextBoolean()) 1f else -1f          // searah / berlawanan arah
            // sumbu putar tiap goresan sendiri-sendiri: 'roll' memutar sumbu di bidang layar (atas-bawah, kiri-kanan, miring),
            // 'pitch' besar mengarahkan sumbu ke penonton sehingga goresan berputar melingkar searah/berlawanan jarum jam
            val inPlane = i % 3 == 0
            val pitch = if (inPlane) (if (lat >= 0f) 1f else -1f) * (1.05f + r.nextFloat() * 0.35f) else (r.nextFloat() - 0.5f) * 0.6f
            Streak(
                lat = lat,
                kappa = (if (r.nextBoolean()) 1f else -1f) * (0.12f + r.nextFloat() * 0.4f),
                span = 0.9f + r.nextFloat() * 1.1f,
                speed = dir * (1.8f + r.nextFloat() * 3.2f) * innerSpin,
                off = r.nextFloat() * tau,
                tone = if (i % 5 == 0) 2 else if (i % 2 == 0) 0 else 1,
                w = 1.0f + r.nextFloat() * 1.3f,
                roll = r.nextFloat() * 3.1416f,
                pitch = pitch
            )
        }
    }
    private val streakColors = intArrayOf(0xFFFFFFFF.toInt(), 0xFFD6F0FF.toInt(), 0xFF3E86E0.toInt())

    // angin yang tersedot ke bola (dan busur angin yang mengorbit setelah jadi shuriken)
    private val winds: List<Wind> = List(24) { Wind(rnd() * tau, rnd(), 0.65f + rnd() * 0.5f, 2.0f + rnd() * 1.6f, 2.2f + rnd() * 1.8f) }
    private val arcR = FloatArray(7) { 3.2f + 1.3f * rnd() }
    private val arcA = FloatArray(7) { rnd() * tau }
    private val arcS = FloatArray(7) { 1.4f + rnd() * 1.6f }
    private val arcSpan = FloatArray(7) { 0.9f + rnd() * 0.7f }
    private val wpx = FloatArray(12)
    private val wpy = FloatArray(12)
    private val wnx = FloatArray(12)
    private val wny = FloatArray(12)
    private val whw = FloatArray(12)
    private val wap = FloatArray(12)
    private val wct = FloatArray(12)

    // shuriken: satu bintang empat ujung dengan tepi cekung yang menyambung antar ujung.
    // starBody punya lubang bulat di tengah (gap tipis di sekeliling bola), starFull tanpa lubang untuk lapisan pijar.
    private val starBody = buildStar(true)
    private val starFull = buildStar(false)

    // lapisan pita jejak: halo, badan, bagian dalam, inti
    private val layF = floatArrayOf(1.9f, 1f, 0.52f, 0.2f)
    private val layA = floatArrayOf(0.12f, 0.30f, 0.34f, 0.55f)
    private val layC = intArrayOf(0xFF4F96EA.toInt(), 0xFF86C6FF.toInt(), 0xFFCFEEFF.toInt(), 0xFFFFFFFF.toInt())
    private val lineOff = floatArrayOf(-0.6f, 0f, 0.6f)

    // lapisan pijar bilah shuriken (skala, warna, alpha), dari luar ke dalam
    private val glowS = floatArrayOf(1.45f, 1.30f, 1.17f, 1.07f)
    private val glowC = intArrayOf(0xFF3D9BFF.toInt(), 0xFF5FB4FF.toInt(), 0xFF8FD0FF.toInt(), 0xFFB8E4FF.toInt())
    private val glowA = floatArrayOf(0.07f, 0.10f, 0.15f, 0.24f)

    private val rx = FloatArray(maxP)
    private val ry = FloatArray(maxP)
    private val sx = FloatArray(maxP)
    private val sy = FloatArray(maxP)
    private val nx = FloatArray(maxP)
    private val ny = FloatArray(maxP)
    private val hwid = FloatArray(maxP)
    private val kk = FloatArray(maxP)

    private val sparks = ArrayList<Spark>()
    private val rib = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private var clock = 0f                       // detik sejak jejak dibuat (dipakai semua animasi putar)
    private var hold = 0f                        // detik jari menempel tanpa dilepas
    private var charge = 0f                      // 0..1: angin mulai tersedot
    private var morph = 0f                       // 0..1: bola -> shuriken
    private var spinSh = 0f                      // sudut putar shuriken (radian)
    private var hx = 0f
    private var hy = 0f
    private var haveHead = false
    private var dirX = 1f
    private var dirY = 0f
    private var spd = 0f
    private var acc = 0f

    // ── entrance (awal sentuhan): angin memusat -> bola kecil berputar lambat -> membesar dan makin cepat
    private val entPre = 0.35f                   // detik: hanya angin yang memusat, bola belum ada
    private val entGrow = 0.85f                  // detik: bola membesar dari kecil ke ukuran penuh
    private val entTravel = 0.7f                 // detik: lama satu goresan angin menempuh jalur ke pusat
    private val entN = 22
    private val entPhi = FloatArray(entN) { rnd() * tau }
    private val entDelay = FloatArray(entN) { rnd() * 0.45f }
    private val entW = FloatArray(entN) { 1.6f + rnd() * 1.6f }
    private val entLen = FloatArray(entN) { 2.0f + rnd() * 2.0f }
    private var born = 0f                        // detik sejak jari menyentuh
    private var ballK = 0f                       // 0..1 skala bola saat entrance
    private var ballA = 0f                       // 0..1 transparansi bola saat entrance
    private var spinPhase = 0f                   // fase putar angin di dalam bola (kecepatannya naik pelan-pelan)

    /** Bintang shuriken: 4 ujung runcing, tepi antar ujung cekung melengkung (agak berputar), lubang tengah untuk bola + gap. */
    private fun buildStar(hole: Boolean): Path {
        val p = Path()
        val tipR = rad * 2.75f
        val valR = rad * 1.42f
        val skew = 0.12f                         // menggeser lembah supaya ujung sedikit melengkung searah putar
        val bendA = 0.16f                        // kecekungan tepi depan
        val bendB = 0.34f                        // kecekungan tepi belakang (lebih melengkung)
        fun quad(ax: Float, ay: Float, bx: Float, by: Float, bend: Float) {
            val mx = (ax + bx) * 0.5f
            val my = (ay + by) * 0.5f
            val ml = hypot(mx, my).coerceAtLeast(0.001f)
            val len = hypot(bx - ax, by - ay)
            p.quadTo(mx - mx / ml * bend * len, my - my / ml * bend * len, bx, by)
        }
        p.moveTo(tipR, 0f)
        for (k in 0 until 4) {
            val ta = k * 1.5708f
            val tx = tipR * cos(ta)
            val ty = tipR * sin(ta)
            val va = ta + 0.7854f + skew
            val vx = valR * cos(va)
            val vy = valR * sin(va)
            val na = ta + 1.5708f
            val nx2 = tipR * cos(na)
            val ny2 = tipR * sin(na)
            quad(tx, ty, vx, vy, bendA)
            quad(vx, vy, nx2, ny2, bendB)
        }
        p.close()
        if (hole) {
            p.addCircle(0f, 0f, rad * 1.13f, Path.Direction.CW)
            p.fillType = Path.FillType.EVEN_ODD
        }
        return p
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            haveHead = false; spd = 0f
            hold = 0f; charge = 0f; morph = 0f
            born = 0f; spinPhase = 0f; ballK = 0f; ballA = 0f
            for (i in 0 until entN) { entPhi[i] = rnd() * tau; entDelay[i] = rnd() * 0.45f }
            for (w in winds) { w.u = rnd(); w.phi = rnd() * tau }
        }
    }

    override fun hasLive() = sparks.isNotEmpty()

    override fun render(c: Canvas, now: Long, dt: Long) {
        val a = fade(now)
        val sec = dt / 1000f
        clock += sec
        val last = strokes.lastOrNull()?.pts?.lastOrNull()
        if (last != null) born += sec
        val bs = ((born - entPre) / entGrow).coerceIn(0f, 1f)
        val ease = 1f - (1f - bs) * (1f - bs) * (1f - bs)
        ballK = if (born < entPre) 0f else 0.10f + 0.90f * ease
        ballA = (bs * 4f).coerceIn(0f, 1f)
        spinPhase += sec * (0.06f + 0.94f * bs * bs)   // mulai sangat lambat, lalu cepat seperti biasa
        if (last != null && releasedAt < 0L) hold += sec
        charge = ((hold - chargeAt) / chargeRamp).coerceIn(0f, 1f)
        morph = ((hold - morphAt) / morphDur).coerceIn(0f, 1f)
        if (morph > 0f) spinSh += sec * (15f + 7f * morph)
        if (charge > 0f) {
            val sp = 1f + 0.8f * morph
            for (w in winds) {
                if (w.u >= 1f) {
                    if (releasedAt < 0L) { w.phi = rnd() * tau; w.u = 0f; w.rate = 0.65f + rnd() * 0.5f }
                } else w.u += w.rate * sec * sp
            }
        }
        if (a > 0f) drawRibbons(c, now, a)
        if (last != null && a > 0f) {
            if (!haveHead) { haveHead = true; hx = last.x; hy = last.y }
            val mx = last.x - hx
            val my = last.y - hy
            val mv = hypot(mx, my)
            if (sec > 0f) spd += (mv / sec / d - spd) * min(1f, sec * 6f)
            if (mv > 0.5f * d) {
                val blend = min(1f, sec * 8f)
                dirX += (mx / mv - dirX) * blend
                dirY += (my / mv - dirY) * blend
                val l = hypot(dirX, dirY)
                if (l > 0.001f) { dirX /= l; dirY /= l }
            }
            hx = last.x; hy = last.y
            if (releasedAt < 0L && a > 0.5f && ballK > 0.6f) spawn(sec)
        }
        drawSparks(c, sec)
        if (last != null && a > 0f) {
            if (born < entPre + entGrow + 0.2f) drawEntrance(c, a)
            drawHead(c, a)
        }
    }

    /** Entrance: goresan angin menyusur spiral dari jauh dan memusat ke titik sentuh sebelum bola muncul. */
    private fun drawEntrance(c: Canvas, a: Float) {
        fill.shader = null
        val n = 9
        val rMax = rad * 6.5f
        val rEnd = rad * 0.35f
        val rot = born * 2.2f
        c.save()
        c.translate(hx, hy)
        for (i in 0 until entN) {
            val u = ((born - entDelay[i]) / entTravel).coerceIn(0f, 1f)
            if (u <= 0f || u >= 1f) continue
            val rh = rMax - (rMax - rEnd) * u.pow(1.5f)
            val lc = min(rad * entLen[i], rMax - rh)
            if (lc < rad * 0.2f) continue
            val env = min(1f, u * 6f) * min(1f, (1f - u) * 5f)
            val wmax = entW[i] * d
            for (j in 0 until n) {
                val tj = j / (n - 1f)
                val rj = rh + lc * tj
                val th = entPhi[i] + 0.7f * ln(rMax / rj) + rot
                wpx[j] = cos(th) * rj
                wpy[j] = sin(th) * rj
                whw[j] = wmax * (1f - tj).pow(0.8f) * min(1f, 0.25f + tj * 5f)
                wap[j] = 1f - tj * 0.8f
                wct[j] = 1f - tj
            }
            strip(c, n, a * env * 0.95f)
        }
        c.restore()
    }

    /** Pita cahaya di belakang bola, meruncing ke ekor, dengan untaian heliks dan garis arus di dalamnya. */
    private fun drawRibbons(c: Canvas, now: Long, a: Float) {
        fill.shader = null
        for (s in strokes) {
            val p = s.pts
            var m = 0
            var i = p.size - 1
            while (i >= 0 && m < maxP) {
                val q = p[i]
                val age = max(0L, now - q.t).toFloat()
                if (age >= win) break
                if (m == 0 || hypot(q.x - rx[m - 1], q.y - ry[m - 1]) >= 2.5f * d) {
                    rx[m] = q.x; ry[m] = q.y; kk[m] = 1f - age / win
                    m++
                }
                i--
            }
            if (m < 3) continue
            // haluskan, lalu hitung normal dan lebar
            for (j in 0 until m) {
                if (j == 0 || j == m - 1) { sx[j] = rx[j]; sy[j] = ry[j] }
                else {
                    sx[j] = rx[j - 1] * 0.25f + rx[j] * 0.5f + rx[j + 1] * 0.25f
                    sy[j] = ry[j - 1] * 0.25f + ry[j] * 0.5f + ry[j + 1] * 0.25f
                }
            }
            for (j in 0 until m) {
                val j0 = if (j > 0) j - 1 else 0
                val j1 = if (j < m - 1) j + 1 else m - 1
                var tx = sx[j1] - sx[j0]
                var ty = sy[j1] - sy[j0]
                val l = hypot(tx, ty)
                if (l < 0.001f) { tx = 1f; ty = 0f } else { tx /= l; ty /= l }
                nx[j] = -ty; ny[j] = tx
                hwid[j] = rad * 0.92f * (0.25f + 0.75f * ballK) * (0.10f + 0.90f * kk[j].pow(0.9f))
            }
            // badan pita: potongan-potongan beralpha berbeda supaya memudar mulus ke ekor
            val nb = min(14, m - 1)
            for (b in 0 until nb) {
                val i0 = b * (m - 1) / nb
                val i1 = (b + 1) * (m - 1) / nb
                if (i1 <= i0) continue
                val al = a * kk[(i0 + i1) / 2].pow(0.75f)
                for (L in 0 until 4) {
                    val f = layF[L]
                    rib.rewind()
                    rib.moveTo(sx[i0] + nx[i0] * hwid[i0] * f, sy[i0] + ny[i0] * hwid[i0] * f)
                    for (j in i0 + 1..i1) rib.lineTo(sx[j] + nx[j] * hwid[j] * f, sy[j] + ny[j] * hwid[j] * f)
                    for (j in i1 downTo i0) rib.lineTo(sx[j] - nx[j] * hwid[j] * f, sy[j] - ny[j] * hwid[j] * f)
                    rib.close()
                    fill.color = withAlpha(layC[L], layA[L] * al)
                    c.drawPath(rib, fill)
                }
            }
            // garis arus lurus yang halus (bekas putaran saat direkam)
            line.strokeWidth = 1.1f * d
            for (fo in lineOff) {
                for (j in 1 until m) {
                    val x0 = sx[j - 1] + nx[j - 1] * hwid[j - 1] * fo
                    val y0 = sy[j - 1] + ny[j - 1] * hwid[j - 1] * fo
                    val x1 = sx[j] + nx[j] * hwid[j] * fo
                    val y1 = sy[j] + ny[j] * hwid[j] * fo
                    line.color = withAlpha(0xFFE6F6FF.toInt(), 0.30f * kk[j].pow(0.9f) * a)
                    c.drawLine(x0, y0, x1, y1, line)
                }
            }
            // untaian heliks: gelombang yang mengalir dari bola ke ekor
            for (q in 0 until 3) {
                var dist = 0f
                var px = sx[0]
                var py = sy[0]
                for (j in 0 until m) {
                    if (j > 0) dist += hypot(sx[j] - sx[j - 1], sy[j] - sy[j - 1])
                    val off = sin(dist / (7f * d) - clock * 9f + q * 2.094f) * hwid[j] * 0.78f
                    val x = sx[j] + nx[j] * off
                    val y = sy[j] + ny[j] * off
                    if (j > 0) {
                        line.strokeWidth = 1.5f * d
                        line.color = withAlpha(if (q == 1) 0xFFFFFFFF.toInt() else 0xFFCFEEFF.toInt(), 0.62f * kk[j].pow(0.8f) * a)
                        c.drawLine(px, py, x, y, line)
                    }
                    px = x; py = y
                }
            }
        }
    }

    /** Percikan chakra keluar dari sekitar bola, lalu terhempas ke belakang (berlawanan arah gerak). Lebih banyak dan besar saat shuriken. */
    private fun spawn(sec: Float) {
        acc += sec * (34f + 30f * morph)
        while (acc >= 1f) {
            acc -= 1f
            if (sparks.size >= 110) break
            val ang = rnd() * tau
            val rr = rad * (1.0f + rnd() * (0.55f + 1.2f * morph))
            val back = (24f + rnd() * 60f + min(spd, 1500f) * 0.06f) * d * (1f + 0.8f * morph)
            val tang = (rnd() - 0.5f) * 40f * d
            sparks.add(Spark(
                hx + cos(ang) * rr, hy + sin(ang) * rr,
                -dirX * back - sin(ang) * tang + cos(ang) * 8f * d,
                -dirY * back + cos(ang) * tang + sin(ang) * 8f * d - 6f * d * rnd(),
                380f + rnd() * 620f, (0.8f + rnd() * 1.5f) * d * (1f + 0.7f * morph), rnd() < 0.25f
            ))
        }
    }

    private fun drawSparks(c: Canvas, sec: Float) {
        fill.shader = null
        var i = sparks.size - 1
        while (i >= 0) {
            val s = sparks[i]
            s.age += sec * 1000f
            if (s.age >= s.life) { sparks.removeAt(i); i--; continue }
            s.vx *= (1f - 1.1f * sec).coerceAtLeast(0f)
            s.vy *= (1f - 1.1f * sec).coerceAtLeast(0f)
            s.x += s.vx * sec; s.y += s.vy * sec
            val p = s.age / s.life
            val al = min(s.age / 80f, 1f) * (1f - p)
            val r = s.r * (1f - 0.4f * p)
            val colr = if (s.white) 0xFFFFFFFF.toInt() else 0xFFBFE6FF.toInt()
            fill.color = withAlpha(0xFF7FC0F0.toInt(), 0.22f * al); c.drawCircle(s.x, s.y, r * 2.8f, fill)
            fill.color = withAlpha(colr, al); c.drawCircle(s.x, s.y, r, fill)
            i--
        }
    }

    /**
     * Gambar [n] titik (wpx, wpy) sebagai pita: tiap ruas berupa segi empat dengan lebar [whw], alpha [wap] dan
     * warna gradasi [wct] (0 = biru cerah, 1 = putih kebiruan). Dua lapis: selubung lebar transparan + inti.
     */
    private fun strip(c: Canvas, n: Int, al: Float) {
        for (j in 0 until n) {
            val j0 = if (j > 0) j - 1 else 0
            val j1 = if (j < n - 1) j + 1 else n - 1
            var tx = wpx[j1] - wpx[j0]
            var ty = wpy[j1] - wpy[j0]
            val l = hypot(tx, ty)
            if (l < 0.001f) { tx = 1f; ty = 0f } else { tx /= l; ty /= l }
            wnx[j] = -ty; wny[j] = tx
        }
        for (layer in 0 until 2) {
            val f = if (layer == 0) 1.9f else 0.6f
            val la = if (layer == 0) 0.22f else 0.75f
            for (j in 0 until n - 1) {
                val am = (wap[j] + wap[j + 1]) * 0.5f * al * la
                if (am <= 0.01f) continue
                val h0 = whw[j] * f
                val h1 = whw[j + 1] * f
                rib.rewind()
                rib.moveTo(wpx[j] + wnx[j] * h0, wpy[j] + wny[j] * h0)
                rib.lineTo(wpx[j + 1] + wnx[j + 1] * h1, wpy[j + 1] + wny[j + 1] * h1)
                rib.lineTo(wpx[j + 1] - wnx[j + 1] * h1, wpy[j + 1] - wny[j + 1] * h1)
                rib.lineTo(wpx[j] - wnx[j] * h0, wpy[j] - wny[j] * h0)
                rib.close()
                val ct = (wct[j] + wct[j + 1]) * 0.5f
                val colr = if (layer == 0) mix(0xFF3D9BFF.toInt(), 0xFF8FD0FF.toInt(), ct) else mix(0xFF9FDBFF.toInt(), 0xFFFFFFFF.toInt(), ct)
                fill.color = withAlpha(colr, am)
                c.drawPath(rib, fill)
            }
        }
    }

    /** Goresan angin biru transparan yang menyusur spiral dan tersedot ke bola (tebal dan terang di dekat bola). */
    private fun drawWinds(c: Canvas, a: Float) {
        if (charge <= 0f) return
        fill.shader = null
        val n = 9
        val rMax = rad * 7f * (1f + 0.35f * morph)
        val rEnd = rad * 0.95f
        val rot = clock * 0.5f
        val active = min(14 + (8f * morph).toInt(), winds.size)
        for (i in 0 until active) {
            val w = winds[i]
            if (w.u >= 1f) continue
            val u = w.u
            val rh = rMax - (rMax - rEnd) * u.pow(1.7f)
            val lc = min(rad * w.len * (1f + 0.5f * morph), rMax - rh)
            if (lc < rad * 0.2f) continue
            val env = min(1f, u * 6f) * ((rh - rEnd) / (rad * 1.1f)).coerceIn(0f, 1f)
            if (env <= 0.01f) continue
            val wmax = w.w * d * (1f + 0.9f * morph)
            for (j in 0 until n) {
                val tj = j / (n - 1f)
                val rj = rh + lc * tj
                val th = w.phi + 0.7f * ln(rMax / rj) + rot
                wpx[j] = cos(th) * rj
                wpy[j] = sin(th) * rj
                whw[j] = wmax * (1f - tj).pow(0.8f) * min(1f, 0.25f + tj * 5f)
                wap[j] = 1f - tj * 0.8f
                wct[j] = 1f - tj
            }
            strip(c, n, a * charge * env * 0.9f)
        }
    }

    /** Busur angin tipis yang mengorbit shuriken (hanya setelah berubah). */
    private fun drawOrbitArcs(c: Canvas, a: Float) {
        if (morph <= 0f) return
        fill.shader = null
        val n = 8
        for (i in 0 until 7) {
            val rho = rad * arcR[i]
            val a0 = arcA[i] + clock * arcS[i]
            for (j in 0 until n) {
                val tj = j / (n - 1f)
                val ang = a0 + arcSpan[i] * tj
                val env = sin(tj * 3.1416f).coerceAtLeast(0f)
                wpx[j] = cos(ang) * rho
                wpy[j] = sin(ang) * rho
                whw[j] = 3.2f * d * env
                wap[j] = env
                wct[j] = 0.6f
            }
            strip(c, n, a * morph * 0.9f)
        }
    }

    /**
     * Rasengan Shuriken: satu bintang empat ujung bercahaya (tepi cekung menyambung antar ujung) yang muncul dari
     * balik bola; bola biru asli ada di tengahnya dengan gap tipis. Berlapis pijar, jejak putar dan riak cincin.
     */
    private fun drawShuriken(c: Canvas, a: Float) {
        val m = morph
        val u = m - 1f
        val pop = 1f + 2.70158f * u * u * u + 1.70158f * u * u
        val sa = a * min(1f, m * 2.5f)
        // gelombang kejut tipis saat bintang muncul
        if (m < 1f) {
            val fl = 1f - m
            line.strokeWidth = 2f * d
            line.color = withAlpha(0xFFDFF4FF.toInt(), 0.6f * fl * a)
            c.drawCircle(0f, 0f, rad * (1f + 5f * m), line)
        }
        // riak cincin yang terus memancar keluar
        for (i in 0 until 4) {
            val ph = (clock * 0.7f + i * 0.25f) % 1f
            val r = rad * (1.5f + 3.8f * ph)
            line.strokeWidth = (2.2f - 1.2f * ph) * d
            line.color = withAlpha(0xFF8FD0FF.toInt(), 0.34f * (1f - ph) * sa)
            c.drawCircle(0f, 0f, r, line)
        }
        c.save()
        c.scale(pop, pop)
        // pijar besar di belakang bintang: biru di luar, putih di tengah
        fill.shader = haloShader
        fill.color = withAlpha(Color.WHITE, 0.55f * sa)
        c.save(); c.scale(1.5f, 1.5f); c.drawCircle(0f, 0f, rad * 2.3f, fill); c.restore()
        fill.shader = coreShader
        fill.color = withAlpha(Color.WHITE, 0.45f * sa)
        c.save(); c.scale(3.0f, 3.0f); c.drawCircle(0f, 0f, rad * 0.75f, fill); c.restore()
        fill.shader = null
        // jejak putar (3 salinan tertinggal), lalu bintang utama berlapis pijar
        for (g in 3 downTo 0) {
            c.save()
            c.rotate(Math.toDegrees((spinSh - g * 0.26f).toDouble()).toFloat())
            if (g == 0) {
                for (L in 0 until 4) {
                    c.save()
                    val sc = glowS[L]
                    c.scale(sc, sc)
                    fill.color = withAlpha(glowC[L], glowA[L] * sa)
                    c.drawPath(starFull, fill)
                    c.restore()
                }
                fill.color = withAlpha(0xFFCDEBFF.toInt(), 0.85f * sa)
                c.drawPath(starBody, fill)
                c.save(); c.scale(0.82f, 0.82f)
                fill.color = withAlpha(0xFFE6F6FF.toInt(), 0.55f * sa); c.drawPath(starBody, fill)
                c.restore()
                c.save(); c.scale(0.64f, 0.64f)
                fill.color = withAlpha(Color.WHITE, 0.80f * sa); c.drawPath(starBody, fill)
                c.restore()
            } else {
                val ga = when (g) { 1 -> 0.42f; 2 -> 0.22f; else -> 0.10f }
                fill.color = withAlpha(0xFFBFE6FF.toInt(), 0.55f * ga * sa)
                c.drawPath(starBody, fill)
            }
            c.restore()
        }
        c.restore()
    }

    /** Bola Rasengan di titik sentuh: pijar, sinar, angin, cincin bergerigi, badan biru dengan pusaran, inti putih; lalu shuriken. */
    private fun drawHead(c: Canvas, a0: Float) {
        if (ballK <= 0.001f || ballA <= 0.001f) return
        val a = a0 * ballA
        val sc = (0.85f + 0.15f * a) * ballK
        val pulse = 0.9f + (0.1f + 0.12f * charge) * sin(clock * (9f + 8f * charge))
        c.save()
        c.translate(hx, hy)
        c.scale(sc, sc)

        // pijar luar yang lembut (membesar saat mengumpulkan tenaga dan setelah jadi shuriken)
        val hs = 1f + 0.35f * charge + 0.45f * morph
        c.save()
        c.scale(hs, hs)
        fill.shader = haloShader
        fill.color = withAlpha(Color.WHITE, a * (0.85f + 0.15f * pulse))
        c.drawCircle(0f, 0f, rad * 2.3f, fill)
        fill.shader = null
        c.restore()

        // sinar silang tipis (memanjang, memudar ke ujung)
        val rayA = clock * 0.35f + 0.7f
        for (q in 0 until 4) {
            val ang = rayA + q * 1.5708f
            val reach = rad * (if (q % 2 == 0) 3.4f else 2.6f) * (0.85f + 0.15f * sin(clock * 5f + q)) * (1f + 0.6f * morph)
            val ca = cos(ang)
            val sa = sin(ang)
            for (st in 0 until 3) {
                val f = 1f - st / 3f
                val e = rad * 1.1f + (reach - rad * 1.1f) * f
                line.strokeWidth = 1.6f * d
                line.color = withAlpha(0xFFDFF4FF.toInt(), 0.12f * a)
                c.drawLine(ca * rad * 1.1f, sa * rad * 1.1f, ca * e, sa * e, line)
            }
        }

        // cincin garis-garis pendek yang berkilau (seperti pada gambar acuan)
        val nT = 72
        val rot = clock * 0.25f
        line.strokeWidth = 1.3f * d
        for (i in 0 until nT) {
            val ang = i * tau / nT + rot
            val n = 0.5f + 0.5f * sin(i * 2.7f + clock * 3f + sin(i * 1.3f) * 2f)
            val r0 = rad * 1.30f
            val r1 = r0 + rad * (0.10f + 0.22f * n)
            val ca = cos(ang)
            val sa = sin(ang)
            line.color = withAlpha(0xFFCDEBFF.toInt(), (0.12f + 0.38f * n) * a * (1f - 0.5f * morph))
            c.drawLine(ca * r0, sa * r0, ca * r1, sa * r1, line)
        }

        // pijar luar bola: cincin cahaya di sekeliling tepi, makin terang saat mengumpulkan tenaga
        val gk = (0.8f + 0.2f * pulse) * (1f + 0.35f * charge + 0.25f * morph)
        fill.shader = outerGlowShader
        fill.color = withAlpha(Color.WHITE, min(1f, a * gk))
        c.drawCircle(0f, 0f, rad * 2.0f, fill)
        fill.shader = null

        // bilah shuriken muncul dari balik bola; angin tetap tergambar di atas bilah
        if (morph > 0f) drawShuriken(c, a)
        drawWinds(c, a)
        drawOrbitArcs(c, a)

        // badan bola + pusaran angin di dalamnya (dipotong bulat); selalu bola biru yang sama
        run {
            val ab = a
            c.save()
            c.clipPath(clip)
            fill.shader = bodyShader
            fill.color = withAlpha(Color.WHITE, ab)
            c.drawCircle(0f, 0f, rad, fill)
            fill.shader = null

            val tilt = -0.45f + 0.15f * sin(clock * 1.7f)
            val tc = cos(tilt)
            val tsn = sin(tilt)
            val rr = rad * 0.97f
            for (st in streaks) {
                var px = 0f
                var py = 0f
                var pz = 0f
                val cpi = cos(st.pitch)
                val spi = sin(st.pitch)
                val cro = cos(st.roll)
                val sro = sin(st.roll)
                for (k in 0..7) {
                    val u = k / 7f
                    val lam = (st.off + spinPhase * st.speed) % tau + st.span * u
                    val phi = (st.lat + st.kappa * (u - 0.5f) * st.span).coerceIn(-1.25f, 1.25f)
                    val cp = cos(phi)
                    val xs = cp * sin(lam)
                    val ys = sin(phi)
                    val zs = cp * cos(lam)
                    // miringkan sumbu putar goresan ini (pitch ke arah penonton, lalu roll di bidang layar)
                    val y1 = ys * cpi - zs * spi
                    val z = ys * spi + zs * cpi
                    val xl = xs * cro - y1 * sro
                    val yl = xs * sro + y1 * cro
                    val x = (xl * tc - yl * tsn) * rr
                    val y = (xl * tsn + yl * tc) * rr
                    if (k > 0) {
                        val depth = (z + pz) * 0.5f
                        val vis = if (depth > 0f) 0.35f + 0.65f * depth else 0.10f
                        val env = sin((u - 0.07f) * 3.1416f).coerceAtLeast(0f)
                        val strong = if (st.tone == 2) 0.45f else 0.85f
                        line.strokeWidth = st.w * d * 3.2f * (0.6f + 0.4f * max(depth, 0f))
                        line.color = withAlpha(0xFF9FD8FF.toInt(), 0.16f * vis * env * ab)
                        c.drawLine(px, py, x, y, line)
                        line.strokeWidth = st.w * d * (0.6f + 0.4f * max(depth, 0f))
                        line.color = withAlpha(streakColors[st.tone], vis * env * strong * ab)
                        c.drawLine(px, py, x, y, line)
                    }
                    px = x; py = y; pz = z
                }
            }

            // pijar dalam: kilau putih-biru dari tengah, lalu inti putih berdenyut, lalu cahaya tepi dalam
            fill.shader = innerGlowShader
            fill.color = withAlpha(Color.WHITE, ab * (0.55f + 0.25f * pulse + 0.2f * charge))
            c.drawCircle(0f, 0f, rad, fill)
            fill.shader = coreShader
            fill.color = withAlpha(Color.WHITE, ab)
            c.drawCircle(0f, 0f, rad * 0.75f * pulse, fill)
            fill.shader = rimShader
            fill.color = withAlpha(Color.WHITE, ab * (0.8f + 0.2f * pulse))
            c.drawCircle(0f, 0f, rad, fill)
            fill.shader = null
            c.restore()

            // tepi bola
            line.strokeWidth = 1.6f * d
            line.color = withAlpha(0xFFE8F6FF.toInt(), 0.40f * ab)
            c.drawCircle(0f, 0f, rad, line)
            line.strokeWidth = 4f * d
            line.color = withAlpha(0xFFA8DDF8.toInt(), 0.14f * ab)
            c.drawCircle(0f, 0f, rad + 2f * d, line)

            // mode shuriken: garis tepi bola menyala putih dan pijarnya mengisi gap sehingga menyatu dengan bintang
            if (morph > 0f) {
                val mk = ab * morph
                line.strokeWidth = rad * 0.34f
                line.color = withAlpha(0xFFBFE6FF.toInt(), 0.22f * mk)
                c.drawCircle(0f, 0f, rad * 1.08f, line)
                line.strokeWidth = rad * 0.16f
                line.color = withAlpha(0xFFE6F6FF.toInt(), 0.55f * mk)
                c.drawCircle(0f, 0f, rad * 1.06f, line)
                line.strokeWidth = 2.4f * d
                line.color = withAlpha(Color.WHITE, 0.95f * mk)
                c.drawCircle(0f, 0f, rad, line)
            }
        }

        c.restore()
    }
}


// ───────────────────────── 47. Ubur-ubur ─────────────────────────

/**
 * Ubur-ubur bercahaya yang berenang seperti aslinya, memakai sprite dari [JellyAssets] yang dibengkokkan lewat
 * jaring (drawBitmapMesh) tiap frame.
 *
 * Perilaku:
 * - Berenang dengan jet: lonceng berkontraksi cepat (sekitar sepertiga siklus), air terdorong ke belakang dan badan
 *   melesat; lalu lonceng mengembang pelan (sedikit melebihi bentuk awal) dan badan meluncur, melambat oleh gesekan air.
 *   Hasilnya gerak maju-luncur yang khas, bukan kecepatan tetap.
 * - Saat kontraksi tepi lonceng menyempit, puncaknya sedikit memanjang, tentakel terulur lurus ke belakang dan
 *   pendarnya menyala; saat mengembang tentakel mengendur, melebar, dan gelombangnya menjalar dari pangkal ke ujung.
 * - Tentakel menyapu ke sisi luar saat badan berbelok; lonceng sedikit bergoyang mengikuti denyut.
 * - Arah renang berubah pelan, cenderung naik, dan tenggelam sedikit saat lonceng mengembang.
 * - Muncul membesar dari titik sentuh, lalu memudar di akhir hidupnya. Plankton bercahaya kecil berhamburan di jari.
 *
 * Kelima sprite dipakai bergantian (antrean acak); tiap sprite dicerminkan bila itu lebih searah dengan arah renang.
 */
class JellyfishTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L

    private class Jelly(
        val sp: JellyAssets.Sprite, val flip: Boolean, var x: Float, var y: Float, var heading: Float,
        val bell: Float, val period: Float, val thrust: Float, val life: Float, var phase: Float, val seed: Float
    ) {
        var age = 0f
        var speed = 0f
        var turn = 0f       // laju belok (rad/dtk), + = searah jarum jam di layar
        var c = 0f          // kontraksi lonceng: 1 = menguncup penuh, 0 = netral, < 0 = mengembang
        var dying = -1f     // >= 0: sedang memudar cepat karena jatahnya diambil ubur-ubur baru (ms)
    }

    private class Mote(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val r: Float, val warm: Boolean) { var age = 0f }

    private val jellies = ArrayList<Jelly>()
    private val motes = ArrayList<Mote>()
    private var lastX = 0f
    private var lastY = 0f
    private var dist = 0f
    private var moteDist = 0f
    private var nextGap = 50f          // jarak goresan (px) sampai ubur-ubur berikutnya; diacak ulang tiap kali muncul
    private val softCap = 10           // jumlah ubur-ubur 'hidup' sekaligus; yang tertua memudar cepat untuk memberi tempat
    private val hardCap = 16           // batas mutlak (termasuk yang sedang memudar)

    private val pi = 3.1415927f
    private val tau = 6.2831855f
    private val contract = 0.36f                // porsi siklus untuk kontraksi (jet)
    private val drag = 1.6f                     // gesekan air (1/dtk)

    private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val verts = FloatArray(JellyAssets.VERTS * 2)

    /** Pendar halus di belakang tiap ubur-ubur, satu per warna sprite (gradasi dibuat sekali, radius 1). */
    private val glowPaints = HashMap<Int, Paint>()
    private fun glowFor(rgb: Int): Paint = glowPaints.getOrPut(rgb) {
        val r = rgb and 0xFFFFFF
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(0f, 0f, 1f,
                intArrayOf((0xB0 shl 24) or r, (0x48 shl 24) or r, r),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
    }

    private fun angDiff(a: Float, b: Float): Float {
        var x = (a - b) % tau
        if (x > pi) x -= tau
        if (x < -pi) x += tau
        return kotlin.math.abs(x)
    }

    /** Antrean acak: kelima sprite keluar bergantian, tidak ada yang berulang sebelum semuanya muncul. */
    private val bag = ArrayList<Int>()


    private fun spawn(x: Float, y: Float) {
        val sprites = JellyAssets.sprites
        if (sprites.isEmpty() || jellies.size >= hardCap) return
        // Penuh: yang tertua dipudarkan cepat supaya ubur-ubur baru selalu bisa muncul.
        if (jellies.count { it.dying < 0f } >= softCap) jellies.firstOrNull { it.dying < 0f }?.dying = 0f
        val heading = -pi / 2f + (rnd() - 0.5f) * 2.4f
        if (bag.isEmpty()) { bag.addAll(sprites.indices); bag.shuffle() }
        val sp = sprites[bag.removeAt(bag.size - 1)]
        val flip = angDiff(heading, pi - sp.psi) < angDiff(heading, sp.psi)   // cermin bila arahnya lebih pas
        jellies.add(Jelly(sp, flip, x, y, heading,
            (30f + rnd() * 16f) * d * sp.sizeMul,
            1150f + rnd() * 600f,                 // ms per denyut
            230f * d + rnd() * 120f * d,          // daya dorong
            4200f + rnd() * 2200f, rnd() * 0.12f, rnd() * tau))
        for (i in 0 until 5) spawnMote(x, y, 1.6f)
    }

    private fun spawnMote(x: Float, y: Float, spread: Float) {
        if (motes.size >= 44) return
        val a = rnd() * tau
        val sp = (6f + rnd() * 26f) * d * spread
        motes.add(Mote(x + (rnd() - 0.5f) * 8f * d, y + (rnd() - 0.5f) * 8f * d,
            kotlin.math.cos(a) * sp, sin(a) * sp - 8f * d, 900f + rnd() * 1100f, (0.9f + rnd() * 1.3f) * d, rnd() < 0.3f))
    }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) { lastX = x; lastY = y; dist = 0f; moteDist = 0f; nextGap = (36f + rnd() * 50f) * d; spawn(x, y); return }
        val step = hypot(x - lastX, y - lastY)
        dist += step; moteDist += step; lastX = x; lastY = y
        if (dist >= nextGap) { dist = 0f; nextGap = (36f + rnd() * 50f) * d; spawn(x, y) }   // jarak acak 36..86dp
        if (moteDist >= 15f * d) { moteDist = 0f; spawnMote(x, y, 1f) }
    }

    override fun hasLive() = jellies.isNotEmpty() || motes.isNotEmpty()

    /** Denyut lonceng: naik cepat ke 1 (kontraksi), lalu mengembang pelan melewati netral. */
    private fun pulse(ph: Float): Float =
        if (ph < contract) sin(pi * ph / contract) else -0.22f * sin(pi * (ph - contract) / (1f - contract))

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f

        // plankton bercahaya
        var m = motes.size - 1
        while (m >= 0) {
            val o = motes[m]
            o.age += dt
            if (o.age >= o.life) { motes.removeAt(m); m--; continue }
            o.vx *= (1f - 1.2f * sec); o.vy *= (1f - 1.2f * sec)
            o.x += o.vx * sec; o.y += o.vy * sec
            val p = o.age / o.life
            val tw = 0.65f + 0.35f * sin(o.age * 0.012f + o.r * 9f)
            val al = (if (p < 0.15f) p / 0.15f else (1f - p) / 0.85f) * tw
            val col = if (o.warm) 0xFFB9F6FF.toInt() else 0xFF7FD8FF.toInt()
            fill.color = withAlpha(col, 0.28f * al); c.drawCircle(o.x, o.y, o.r * 2.6f, fill)
            fill.color = withAlpha(Color.WHITE, 0.85f * al); c.drawCircle(o.x, o.y, o.r, fill)
            m--
        }

        var i = jellies.size - 1
        while (i >= 0) {
            val j = jellies[i]
            j.age += dt
            if (j.age >= j.life) { jellies.removeAt(i); i--; continue }

            // ── denyut dan dorongan jet
            j.phase += dt / j.period
            if (j.phase >= 1f) j.phase -= 1f
            val ph = j.phase
            val cc = pulse(ph)
            j.c = cc
            if (ph < contract) j.speed += j.thrust * sin(pi * ph / contract) * sec
            j.speed *= exp(-drag * sec)

            // ── arah: berbelok acak pelan, cenderung naik; berbelok sedikit lebih kuat saat jet
            val err = -pi / 2f - j.heading
            j.turn += (((rnd() - 0.5f) * (if (ph < contract) 7f else 2.5f)) + 0.35f * sin(err) - 1.8f * j.turn) * sec
            j.turn = j.turn.coerceIn(-0.9f, 0.9f)
            j.heading += j.turn * sec

            val sink = 7f * d * (1f - cc.coerceIn(0f, 1f))
            j.x += kotlin.math.cos(j.heading) * j.speed * sec + sin(j.age * 0.0013f + j.seed) * 5f * d * sec
            j.y += sin(j.heading) * j.speed * sec + sink * sec

            // ── muncul membesar, memudar di akhir hidup
            val born = (j.age / 380f).coerceIn(0f, 1f)
            val pop = 0.35f + 0.65f * (1f - (1f - born) * (1f - born) * (1f - born))
            val lp = j.age / j.life
            var al = min(born, if (lp > 0.7f) (1f - lp) / 0.3f else 1f)
            if (j.dying >= 0f) {
                j.dying += dt
                if (j.dying >= 500f) { jellies.removeAt(i); i--; continue }
                al *= 1f - j.dying / 500f
            }
            if (al <= 0.01f) { i--; continue }

            drawJelly(c, j, cc, pop, al)
            i--
        }

        val h = head()
        if (h != null) {
            fill.color = withAlpha(0xFF7FD8FF.toInt(), 0.30f); c.drawCircle(h.x, h.y, 7f * d, fill)
            fill.color = withAlpha(Color.WHITE, 0.75f); c.drawCircle(h.x, h.y, 2.6f * d, fill)
        }
    }

    private fun drawJelly(c: Canvas, j: Jelly, cc: Float, pop: Float, al: Float) {
        val sp = j.sp
        val bmp = sp.bmp ?: return
        val k = j.bell * pop / sp.bellW                       // skala sprite -> layar
        val effPsi = if (j.flip) pi - sp.psi else sp.psi
        val rot = j.heading + 0.05f * sin(tau * j.phase + j.seed) - effPsi    // sedikit bergoyang mengikuti denyut
        val cosR = kotlin.math.cos(rot)
        val sinR = sin(rot)
        val flipS = if (j.flip) -1f else 1f

        // pendar di belakang; menyala saat kontraksi (bioluminesens)
        val glow = glowFor(sp.glow)
        glow.alpha = (255f * al * (0.30f + 0.28f * cc.coerceIn(0f, 1f))).toInt()
        c.save()
        c.translate(j.x, j.y)
        val gr = j.bell * pop * 1.15f
        c.scale(gr, gr)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restore()

        // ── bentuk lonceng dan tentakel
        val bw = sp.bellW
        val front = sp.front
        val s = -front
        val widthK = 0.42f * (0.40f - cc)                     // kontraksi: tepi menyempit; mengembang: melebar
        val push = 0.12f * front * cc                         // puncak sedikit memanjang saat menguncup
        val stretch = 1f + 0.10f * cc                         // tentakel terulur saat jet
        val spread = 0.55f - cc                               // tentakel melebar saat mengendur
        val amp = 0.16f * bw * (1f - 0.5f * max(cc, 0f))      // gelombang tentakel mengecil saat terulur
        val sweep = (if (j.flip) j.turn else -j.turn) * 0.40f
        val sw = sweep.coerceIn(-0.6f, 0.6f) * bw           // tentakel menyapu ke sisi luar belokan
        val wph = j.age / j.period + j.seed

        for (n in 0 until JellyAssets.VERTS) {
            val a = sp.va[n]
            val p = sp.vp[n]
            val rim = sp.vrim[n]
            val a2: Float
            val p2: Float
            if (a >= s) {
                a2 = a + push * (a - s) / (2f * front)
                p2 = p * (1f + widthK * rim)
            } else {
                val t = sp.vt[n]
                a2 = s + (a - s) * stretch
                val wave = sin(tau * (1.25f * t - wph)) + 0.35f * sin(tau * (2.6f * t - 1.7f * wph) + 1.3f)
                p2 = p * (1f + widthK * rim) * (1f + 0.22f * t * spread) + amp * sp.vt12[n] * wave + sw * sp.vt16[n]
            }
            val rx = (a2 * sp.hx + p2 * sp.nx) * flipS
            val ry = a2 * sp.hy + p2 * sp.ny
            verts[n * 2] = j.x + k * (rx * cosR - ry * sinR)
            verts[n * 2 + 1] = j.y + k * (rx * sinR + ry * cosR)
        }
        meshPaint.alpha = (255f * al).toInt()
        c.drawBitmapMesh(bmp, JellyAssets.GX, JellyAssets.GY, verts, 0, null, 0, meshPaint)
    }
}


// ───────────────────────── 48. Gomu Gomu no Python ─────────────────────────

/**
 * Gomu Gomu no Python: lengan karet yang memanjang menyusuri goresan jari, berkelok-kelok seperti ular.
 * Awal lengan (sekitar 2%) berwarna kulit, perbatasannya berupa lidah api hitam, dan sisanya lengan haki hitam-merah
 * mengilap (garis tepi hitam, pantulan merah, kilau putih terputus-putus). Di pangkal ada awan asap tebal dan
 * selubung asap bergerigi di kedua sisi lengan (lebar di pangkal, menyempit ke kepalan) yang mengalir ke arah
 * berlawanan gesture seperti api berkobar tapi asap. Di ujung ada kepalan.
 * Petir haoshoku haki (hitam-marun berpinggir merah, tebal di tengah, runcing di ujung) menyambar di sekitar kepalan dan
 * di sekitar lengan. Saat jari dilepas, beberapa petir haki menyambar lalu lengan menyentak balik.
 *
 * Seluruh asap, lengan, dan kepalan memakai CEL SHADING ala anime (setara Blender: Diffuse BSDF -> Shader to RGB ->
 * Color Ramp konstan): pita warna datar bertepi tegas menurut arah cahaya kiri-atas; lengan dan kepalan
 * hitam -> marun -> marun terang -> putih, asap berupa awan bebas/abstrak beranimasi (kontur bergerigi seperti awan kartun, garis bayangan lavender; bukan bola, bukan tentakel). Hanya ada angin sabit dan awan di pangkal lengan
 * (tetesan yang ekornya bergoyang menjauhi gesture); tidak ada asap di sepanjang lengan.
 *
 * Semua digambar lewat kode; tidak ada gambar yang disalin.
 */
class GomuPythonTrail(d: Float) : Trail(d) {
    override val fadeMs = 380L

    private class Puff(var x: Float, var y: Float, var vx: Float, var vy: Float, val life: Float, val r: Float) {
        var age = 0f
        val sq = 0.8f + Random.nextFloat() * 0.5f              // lonjong, bukan bulat
        val rot = Random.nextFloat() * 180f
        val curl = if (Random.nextBoolean()) 1f else -1f       // arah lengkung ujung ekor
        var tail = 0f                                          // panjang ekor (x jari-jari); 0 = gumpalan tanpa ekor
        val dirx: Float
        val diry: Float
        init {
            val l = hypot(vx, vy)
            if (l > 0.001f) { dirx = vx / l; diry = vy / l } else { dirx = 0f; diry = -1f }
        }
    }

    private val puffs = ArrayList<Puff>()
    private var lastX = 0f
    private var lastY = 0f
    private var puffDist = 0f
    private var burstDone = true
    private val tauF = 6.2831855f

    // ── angin pecah (efek menembus kecepatan suara): bulan sabit dari kepulan ASAP putih, CEKUNGNYA menghadap tinju/touch
    //    (searah gesture). Muncul di ujung lengan tiap beberapa jarak (setelah jari mulai digeser), lalu terhempas ke
    //    belakang (berlawanan arah gesture) sambil mengembang, menipis, dan memudar.
    //    Tiap kepulan punya posisi lokal (a, l) = (searah gesture, melintang lengan); a negatif = ke belakang.
    private class Wind(
        var x: Float, var y: Float, val fx: Float, val fy: Float, var vel: Float, val life: Float,
        val pa: FloatArray, val pl: FloatArray, val pr: FloatArray, val pf: FloatArray,
        val pdA: FloatArray, val pdL: FloatArray
    ) { var age = 0f }

    private val winds = ArrayList<Wind>()
    private var wdx = 0f                  // arah gesture (smoothed)
    private var wdy = -1f
    private var windDist = 0f             // jarak tempuh sejak angin terakhir muncul
    private var windGap = 0f              // jarak sampai angin berikutnya (diacak tiap kali)
    private var windMoved = 0f            // total jarak geser sejak sentuhan
    private var windSpeed = 0f            // kecepatan jari (dp/ms), memengaruhi ukuran angin
    private var firstT = 0L
    private var lastT = 0L
    private var armAge = 0f               // detik sejak sentuhan (petir lengan baru muncul pelan-pelan)

    private val maxN = 1500
    private val sx = FloatArray(maxN)
    private val sy = FloatArray(maxN)
    private val tx = FloatArray(maxN)
    private val ty = FloatArray(maxN)
    private val step = 5.5f * d

    private val skin = 0xFF5E1325.toInt()          // marun gelap
    private val skinShade = 0xFF14040A.toInt()     // hampir hitam
    private val skinHi = 0xFFA3243F.toInt()        // marun terang (pita terang pada ramp cel)
    private val outline = 0xFF12030A.toInt()

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    // ── CEL SHADING (setara Blender: Diffuse BSDF -> Shader to RGB -> Color Ramp, interpolasi Constant).
    //    Setiap bentuk dibagi jadi pita warna datar bertepi tegas menurut arah cahaya (kiri-atas): bayangan, dasar, terang, kilau.
    //    Tidak ada gradasi/alpha lembut di badan; asap memudar dengan MENGECIL, bukan menipis.
    private val lightX = -0.62f
    private val lightY = -0.78f
    private val smokeSh = 0xFFA4ACD3.toInt()       // asap: bayangan (abu-abu lavender)
    private val smokeLit = 0xFFFFFFFF.toInt()      // asap: bagian terang (putih)

    // Antrean gumpalan asap. Asap digambar per KELOMPOK (bukan per bola): semua gumpalan kelompok digambar dulu sebagai
    // siluet bayangan, lalu sekali lagi (digeser ke arah cahaya, sedikit lebih kecil) sebagai siluet putih. Karena warnanya
    // datar, gumpalan yang bertumpuk menyatu jadi satu awan berbentuk bebas dengan bayangan bulan sabit di sisi bawah-kanan.
    private val qx = FloatArray(400); private val qy = FloatArray(400)
    private val qrx = FloatArray(400); private val qry = FloatArray(400)
    private val qrot = FloatArray(400); private val qtl = FloatArray(400)
    private val qdx = FloatArray(400); private val qdy = FloatArray(400); private val qcu = FloatArray(400)
    private var qn = 0
    private val rect2 = RectF()
    private var smokeAcc = 0f
    private var curSec = 0f

    // kulit di awal lengan
    private val flesh = 0xFFFFCFAE.toInt()
    private val fleshShade = 0xFFE59A7C.toInt()
    private val fleshHi = 0xFFFFF0E4.toInt()
    private val edge = Path()

    // petir haki hitam-merah di kepalan
    private class Bolt(val px: FloatArray, val py: FloatArray, val life: Float, val w: Float, val dark: Boolean) { var age = 0f }
    private val bolts = ArrayList<Bolt>()
    private var boltAcc = 0f
    private var armBoltAcc = 0f
    private var hasFist = false
    private var fistX = 0f
    private var fistY = 0f
    private var fistDeg = 0f

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y; puffDist = 0f; burstDone = false
            lastT = t; firstT = t; windDist = 0f; windMoved = 0f; windSpeed = 0f
            armBolts.clear()
            windGap = (60f + rnd() * 40f) * d          // angin pertama muncul lebih cepat
            wdx = 0f; wdy = -1f
            armAge = 0f
            return
        }
        val dx = x - lastX
        val dy = y - lastY
        val step = hypot(dx, dy)
        val dtMs = max(1L, t - lastT).toFloat()
        lastT = t
        if (step > 0.6f * d) {
            wdx = wdx * 0.5f + dx / step * 0.5f
            wdy = wdy * 0.5f + dy / step * 0.5f
            val l = hypot(wdx, wdy)
            if (l > 0.001f) { wdx /= l; wdy /= l }
            windSpeed += (step / dtMs / d - windSpeed) * 0.3f
        }
        puffDist += step; lastX = x; lastY = y
        // (tidak ada lagi asap yang ditinggalkan di sepanjang gesture; asap hanya angin sabit + awan di pangkal lengan)

        // angin pecah: baru muncul beberapa saat setelah jari mulai digeser, lalu berulang dengan jarak acak
        windMoved += step
        if (t - firstT >= 220L && windMoved >= 40f * d) {
            windDist += step
            if (windDist >= windGap) {
                windDist = 0f
                windGap = (95f + rnd() * 85f) * d
                spawnWind(x, y)
            }
        }
    }

    /** Angin pecah dari asap: bulan sabit yang cekungnya menghadap tinju (searah gesture), tersusun dari kepulan asap. */
    private fun spawnWind(x: Float, y: Float) {
        if (winds.size >= 6) winds.removeAt(0)
        val sc = 0.8f + 0.45f * (windSpeed / 1.6f).coerceIn(0f, 1f)        // makin cepat makin lebar
        val half = (44f + rnd() * 22f) * d * sc                            // setengah lebar sabit
        val th = 1.1f                                                      // setengah sudut busur (rad)
        val rr = half / sin(th)                                            // jari-jari busur
        val ac = -14f * d + rr                                             // pusat busur: tengah sabit di belakang tinju, ujungnya melengkung maju
        val n = 15
        val pa = FloatArray(n); val pl = FloatArray(n); val pr = FloatArray(n); val pf = FloatArray(n)
        val pdA = FloatArray(n); val pdL = FloatArray(n)
        for (i in 0 until n) {
            val f = 2f * i / (n - 1f) - 1f                                 // -1 (ujung kiri) .. 1 (ujung kanan)
            val ang = th * f
            pa[i] = ac - rr * cos(ang) + (rnd() - 0.5f) * 5f * d
            pl[i] = rr * sin(ang) + (rnd() - 0.5f) * 5f * d
            pf[i] = kotlin.math.abs(f)
            // tebal di tengah, runcing di ujung (bentuk sabit)
            pr[i] = (3f + 8.5f * cos(f * 1.5708f).coerceAtLeast(0f)) * d * (0.8f + 0.4f * rnd())
            pdA[i] = (rnd() - 0.5f) * 22f * d
            pdL[i] = (rnd() - 0.5f) * 22f * d + f * 14f * d                // asap menyebar pelan, sabit makin lebar
        }
        winds.add(Wind(x - wdx * 8f * d, y - wdy * 8f * d, wdx, wdy,
            (110f + rnd() * 80f) * d, 750f + rnd() * 400f, pa, pl, pr, pf, pdA, pdL))
    }

    private fun drawWinds(c: Canvas, dt: Long) {
        val sec = dt / 1000f
        var i = winds.size - 1
        while (i >= 0) {
            val b = winds[i]
            b.age += dt
            if (b.age >= b.life) { winds.removeAt(i); i--; continue }
            // terhempas ke belakang (berlawanan arah gesture), melambat
            b.x -= b.fx * b.vel * sec
            b.y -= b.fy * b.vel * sec
            b.vel *= (1f - 1.6f * sec).coerceAtLeast(0f)
            val p = b.age / b.life
            val al = min(1f, b.age / 90f) * (1f - p).pow(1.2f)
            val reveal = (b.age / 130f).coerceIn(0f, 1f) * 1.25f          // sabit terbentuk dari tengah ke kedua ujung
            val t = b.age / 1000f
            val grow = 1f + 1.0f * p                                        // kepulan mengembang
            val nx = -b.fy
            val ny = b.fx
            val nn = b.pa.size
            for (k in 0 until nn) {
                val pk = ((reveal - b.pf[k]) / 0.25f).coerceIn(0f, 1f)
                val a = b.pa[k] + b.pdA[k] * t
                val l = (b.pl[k] + b.pdL[k] * t) * (1f + 0.3f * p)
                cwx[k] = b.x + b.fx * a + nx * l
                cwy[k] = b.y + b.fy * a + ny * l
                cwr[k] = b.pr[k] * grow * (al * pk).coerceIn(0f, 1f).pow(0.6f)     // memudar dengan mengecil
            }
            buildCrescent(nn, b.fx, b.fy, b.age * 0.001f)
            flushCloud(c, cwx[nn / 2], cwy[nn / 2], cwr[nn / 2], 1f, 0.40f)
            i--
        }
    }

    private fun spawnPuff(x: Float, y: Float, k: Float) {
        if (puffs.size >= 170) return
        val a = rnd() * 6.2831855f
        val sp = (8f + rnd() * 26f) * d * k
        puffs.add(Puff(x + (rnd() - 0.5f) * 8f * d, y + (rnd() - 0.5f) * 8f * d,
            kotlin.math.cos(a) * sp, sin(a) * sp, 700f + rnd() * 700f, (5.5f + rnd() * 4.5f) * d * k)
            .also { it.tail = if (rnd() < 0.35f) 0.6f + rnd() * 0.8f else 0f })
    }

    /** Asap tebal yang mengalir ke belakang (arah ([bx],[by]) = berlawanan arah gesture), seperti api berkobar tapi asap. */
    private fun spawnPlume(x: Float, y: Float, bx: Float, by: Float, sp: Float, size: Float) {
        if (puffs.size >= 170) return
        val sd = (rnd() - 0.5f) * 16f * d
        puffs.add(Puff(x, y, bx * sp - by * sd, by * sp + bx * sd, 600f + rnd() * 600f, size)
            .also { it.tail = 1.4f + rnd() * 1.8f })       // ekor runcing seperti lidah asap
    }

    /** Satu petir bergerigi dari ([x],[y]) ke arah [ang]: tebal di tengah, runcing di kedua ujung. [dark] = petir hitam-marun berpinggir merah. */
    private fun spawnBolt(x: Float, y: Float, ang: Float, len: Float, w: Float, fork: Boolean, dark: Boolean = false, life: Float = 0f) {
        if (bolts.size >= 70) return
        val segs = max(7, min(16, (len / (5f * d)).toInt()))
        val px = FloatArray(segs + 1); val py = FloatArray(segs + 1)
        px[0] = x; py[0] = y
        var a = ang
        val sl = len / segs
        for (k in 1..segs) {
            a += (rnd() - 0.5f) * 1.5f
            val j = (rnd() - 0.5f) * sl * 0.9f
            px[k] = px[k - 1] + kotlin.math.cos(a) * sl - sin(a) * j
            py[k] = py[k - 1] + sin(a) * sl + kotlin.math.cos(a) * j
        }
        bolts.add(Bolt(px, py, if (life > 0f) life else 120f + rnd() * 140f, w, dark))
        if (fork && rnd() < 0.5f) spawnBolt(px[segs / 2], py[segs / 2], ang + (if (rnd() < 0.5f) 0.9f else -0.9f), len * 0.5f, w * 0.7f, false, dark, life)
    }

    /** Bangun poligon petir meruncing (setengah lebar maksimum [half] di tengah). */
    private fun boltPath(b: Bolt, half: Float) {
        val n = b.px.size
        path.reset()
        for (side in 0..1) {
            val sg = if (side == 0) 1f else -1f
            for (q in 0 until n) {
                val k = if (side == 0) q else n - 1 - q
                val a0 = max(0, k - 1); val b0 = min(n - 1, k + 1)
                var dx = b.px[b0] - b.px[a0]; var dy = b.py[b0] - b.py[a0]
                val l = hypot(dx, dy)
                if (l > 0f) { dx /= l; dy /= l }
                val wk = half * sin(Math.PI.toFloat() * k / (n - 1))
                val x = b.px[k] - dy * wk * sg
                val y = b.py[k] + dx * wk * sg
                if (side == 0 && q == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        path.close()
    }

    private fun drawBolts(c: Canvas, dt: Long) {
        var m = bolts.size - 1
        while (m >= 0) {
            val b = bolts[m]
            b.age += dt
            if (b.age >= b.life) { bolts.removeAt(m); m--; continue }
            drawBolt(c, b, 1f - b.age / b.life)
            m--
        }
    }

    /** Gambar satu petir (merah di kepalan, hitam-marun berpinggir merah di lengan). */
    private fun drawBolt(c: Canvas, b: Bolt, al: Float) {
        val h = 2.6f * d * b.w
        boltPath(b, h * 2.0f)
        fill.color = if (b.dark) withAlpha(0xFF8E0A20.toInt(), 0.34f * al) else withAlpha(0xFFFF2A44.toInt(), 0.26f * al)
        c.drawPath(path, fill)
        boltPath(b, h)
        if (b.dark) {
            // haoshoku haki: inti hitam-marun, pinggir merah tipis
            fill.color = withAlpha(0xFF16040A.toInt(), al); c.drawPath(path, fill)
            line.color = withAlpha(0xFFB5122B.toInt(), al); line.strokeWidth = 1.2f * d; c.drawPath(path, line)
        } else {
            fill.color = withAlpha(0xFFE0102C.toInt(), al); c.drawPath(path, fill)
            boltPath(b, h * 0.38f); fill.color = withAlpha(0xFFFF9AA8.toInt(), al); c.drawPath(path, fill)
        }
    }

    // ── petir panjang di sekitar lengan: SELALU berpangkal di tinju (ujung yang menghadap touch) dan menjalar ke belakang
    //    menyusuri lengan (ujung lainnya menghadap berlawanan arah gesture), seolah petir berasal dari ujung.
    //    Titiknya dihitung ulang tiap frame dari bentuk lengan, jadi pangkalnya tetap menempel di tinju walau jari bergerak.
    private class ArmBolt(val side: Float, val base: Float, val jit: FloatArray, val back: Int, val life: Float, val w: Float) { var age = 0f }
    private val armBolts = ArrayList<ArmBolt>()
    private var curN = 0                  // jumlah titik lengan pada frame ini
    private var curR0 = 0f                // jari-jari lengan pada frame ini

    private fun spawnArmBolt() {
        if (armBolts.size >= 8) return
        val segs = ((62f + rnd() * 78f) / 5.5f).toInt().coerceIn(10, 28)      // panjang ±62..140dp, tidak ada yang pendek
        val jit = FloatArray(segs + 1) { (rnd() - 0.5f) * 2.6f * curR0 }      // zig-zag melintang lengan
        armBolts.add(ArmBolt(if (rnd() < 0.5f) 1f else -1f, curR0 * (1.5f + rnd() * 1.8f), jit,
            (rnd() * 3f).toInt(), 240f + rnd() * 160f, 1f))
    }

    private fun drawArmBolts(c: Canvas, dt: Long) {
        if (strokes.isEmpty() || curN < 6) { armBolts.clear(); return }
        var q = armBolts.size - 1
        while (q >= 0) {
            val a = armBolts[q]
            a.age += dt
            if (a.age >= a.life) { armBolts.removeAt(q); q--; continue }
            val i0 = curN - 1 - a.back
            val avail = min(a.jit.size - 1, i0)
            if (avail < 3) { q--; continue }
            val grow = (a.age / 70f).coerceIn(0f, 1f)                          // menjalar dari tinju ke belakang
            val segs = max(3, (avail * grow).toInt())
            val px = FloatArray(segs + 1)
            val py = FloatArray(segs + 1)
            for (k in 0..segs) {
                val i = i0 - k
                val lat = a.side * a.base * (1f + 0.5f * k / avail) + a.jit[k]
                px[k] = sx[i] + tx[i] * lat
                py[k] = sy[i] + ty[i] * lat
            }
            drawBolt(c, Bolt(px, py, a.life, a.w, true), (1f - a.age / a.life).coerceAtLeast(0f))
            q--
        }
    }

    override fun hasLive() = puffs.isNotEmpty() || bolts.isNotEmpty() || winds.isNotEmpty()

    /** Ambil ulang goresan dengan jarak tetap [step] antar titik (titik terakhir tepat di jari); isi sx/sy, kembalikan jumlahnya. */
    private fun resample(p: ArrayList<Pt>): Int {
        val from = max(0, p.size - 2400)
        var cx = p[from].x
        var cy = p[from].y
        sx[0] = cx; sy[0] = cy
        var n = 1
        var acc = 0f
        for (i in from + 1 until p.size) {
            val ex = p[i].x
            val ey = p[i].y
            var dx = ex - cx
            var dy = ey - cy
            var dist = hypot(dx, dy)
            while (dist > 0f && dist >= step - acc && n < maxN - 1) {
                val k = (step - acc) / dist
                cx += dx * k; cy += dy * k
                sx[n] = cx; sy[n] = cy; n++
                dx = ex - cx; dy = ey - cy
                dist = hypot(dx, dy)
                acc = 0f
            }
            acc += dist; cx = ex; cy = ey
        }
        if (hypot(cx - sx[n - 1], cy - sy[n - 1]) > 0.5f && n < maxN) { sx[n] = cx; sy[n] = cy; n++ }
        return n
    }

    private fun smooth(n: Int) {
        if (n < 3) return
        for (pass in 0 until 2) {
            System.arraycopy(sx, 0, tx, 0, n); System.arraycopy(sy, 0, ty, 0, n)
            for (i in 1 until n - 1) {
                sx[i] = (tx[i - 1] + 2f * tx[i] + tx[i + 1]) / 4f
                sy[i] = (ty[i - 1] + 2f * ty[i] + ty[i + 1]) / 4f
            }
        }
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val sec = dt / 1000f
        curSec = sec
        if (releasedAt < 0L && strokes.isNotEmpty()) armAge += sec

        // asap
        var m = puffs.size - 1
        while (m >= 0) {
            val o = puffs[m]
            o.age += dt
            if (o.age >= o.life) { puffs.removeAt(m); m--; continue }
            o.vx *= (1f - 1.4f * sec); o.vy *= (1f - 1.4f * sec)
            o.x += (o.vx + sin(o.age * 0.004f + o.r) * 8f * d) * sec
            o.y += o.vy * sec - 3f * d * sec
            val pr = o.age / o.life
            val grow = 1f + 1.2f * pr                                          // mengembang
            val tail = ((pr - 0.55f) / 0.45f).coerceIn(0f, 1f)
            val vis = min(1f, o.age / 90f) * (1f - tail * tail)               // muncul cepat, lalu mengecil hingga hilang
            val rr = o.r * grow * vis.coerceIn(0f, 1f).pow(0.6f)
            if (rr >= 0.6f * d) queueLump(o.x, o.y, rr * o.sq, rr, o.rot, rr * o.tail * (1f - 0.5f * pr), -o.dirx, -o.diry, o.curl)
            m--
        }
        flushSmoke(c)

        // jari dilepas: petir merah menyambar di sekitar kepalan terakhir
        if (releasedAt >= 0L && !burstDone) {
            val last = strokes.lastOrNull()?.pts?.lastOrNull()
            if (last != null) {
                for (i in 0 until 9) {
                    val a = rnd() * tauF
                    val r = (4f + rnd() * 10f) * d
                    spawnBolt(last.x + kotlin.math.cos(a) * r, last.y + sin(a) * r, a, (50f + rnd() * 80f) * d, 1.5f, true, true, 220f + rnd() * 160f)
                }
            }
            burstDone = true
        }
        val frac = if (releasedAt < 0L) 1f else { val e = 1f - fade(now); 1f - e * e }
        hasFist = false
        for (s in strokes) if (s.pts.isNotEmpty()) drawArm(c, s.pts, frac, now)

        // petir haki merah di sekitar tangan (bukan dari tengah kepalan)
        if (hasFist && releasedAt < 0L) {
            boltAcc += 22f * sec
            val fr = Math.toRadians(fistDeg.toDouble()).toFloat()
            val cx = fistX + kotlin.math.cos(fr) * 6f * d
            val cy = fistY + sin(fr) * 6f * d
            while (boltAcc >= 1f) {
                boltAcc -= 1f
                val a = rnd() * tauF
                val r = (8f + rnd() * 8f) * d
                spawnBolt(cx + kotlin.math.cos(a) * r, cy + sin(a) * r, a + (rnd() - 0.5f) * 0.8f, (14f + rnd() * 18f) * d, 1f, true, true)
            }
        }

        drawWinds(c, dt)
        drawBolts(c, dt)
        drawArmBolts(c, dt)
    }

    private fun drawArm(c: Canvas, p: ArrayList<Pt>, frac: Float, now: Long) {
        var n = resample(p)
        if (frac < 1f) n = max(1, 1 + ((n - 1) * frac).toInt())
        smooth(n)

        val stretch = ((n - 1) * step / (1100f * d)).coerceIn(0f, 1f)
        val r0 = 6.0f * d * (1f - 0.28f * stretch)              // makin panjang, makin tipis (karet meregang)

        // normal tiap titik (disimpan di tx/ty, dipakai selubung asap)
        for (i in 0 until n) {
            val a0 = max(0, i - 1); val b0 = min(n - 1, i + 1)
            var dx = sx[b0] - sx[a0]; var dy = sy[b0] - sy[a0]
            val l = hypot(dx, dy)
            if (l > 0f) { dx /= l; dy /= l }
            tx[i] = -dy; ty[i] = dx
        }

        // arah lengan di pangkal (dan di ujung) untuk awan dan kepalan
        val k0 = min(n - 1, 5)
        val sdeg = if (k0 >= 1) Math.toDegrees(kotlin.math.atan2((sy[k0] - sy[0]).toDouble(), (sx[k0] - sx[0]).toDouble())).toFloat() else -90f
        val ea = max(0, n - 4)
        val fdeg = if (n - 1 > ea) Math.toDegrees(kotlin.math.atan2((sy[n - 1] - sy[ea]).toDouble(), (sx[n - 1] - sx[ea]).toDouble())).toFloat() else sdeg
        val ca = if (releasedAt >= 0L) fade(now) else 1f           // asap memudar bersama lengan yang menyentak balik
        fistX = sx[n - 1]; fistY = sy[n - 1]; fistDeg = fdeg; hasFist = true

        // petir hitam-marun panjang di sekitar lengan (berpangkal di tinju, menjalar ke belakang)
        curN = n; curR0 = r0
        if (releasedAt < 0L && n >= 6) {
            // petir hitam-merah di lengan: tidak langsung muncul (tunda ~0,6 dtk, lalu naik pelan) dan jauh lebih jarang
            val boltRamp = ((armAge - 0.6f) / 1.5f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            armBoltAcc += 4.5f * curSec * boltRamp
            while (armBoltAcc >= 1f) {
                armBoltAcc -= 1f
                spawnArmBolt()
            }
        }

        // lapisan belakang: awan tebal di pangkal, lalu selubung asap bergerigi di kedua sisi lengan
        drawCloud(c, sx[0], sy[0], sdeg, now, ca, false)

        if (n >= 2) {
            val lx = -0.62f; val ly = -0.78f                    // arah cahaya (kiri atas)

            // garis tepi, lalu kulit
            line.color = outline
            for (i in 1 until n) {
                line.strokeWidth = 2f * armR(r0, i, now) + 2.6f * d
                c.drawLine(sx[i - 1], sy[i - 1], sx[i], sy[i], line)
            }
            line.color = skin
            for (i in 1 until n) {
                line.strokeWidth = 2f * armR(r0, i, now)
                c.drawLine(sx[i - 1], sy[i - 1], sx[i], sy[i], line)
            }
            // bayangan hitam (menjauhi cahaya), pantulan merah, dan kilau putih terputus-putus (menghadap cahaya)
            for (pass in 0 until 3) {
                var px = 0f; var py = 0f
                for (i in 0 until n) {
                    val a = max(0, i - 1); val b = min(n - 1, i + 1)
                    var dx = sx[b] - sx[a]; var dy = sy[b] - sy[a]
                    val l = hypot(dx, dy)
                    if (l > 0f) { dx /= l; dy /= l }
                    val nx = -dy; val ny = dx
                    val r = armR(r0, i, now)
                    val side = nx * lx + ny * ly
                    val off = side * (if (pass == 0) -0.50f else if (pass == 1) 0.42f else 0.58f) * r
                    val qx = sx[i] + nx * off
                    val qy = sy[i] + ny * off
                    if (i > 0) {
                        // ramp cel: hitam (bayangan) -> marun (dasar, sudah digambar) -> marun terang -> putih (kilau), semua tegas
                        var on = true
                        when (pass) {
                            0 -> { line.color = skinShade; line.strokeWidth = r * 0.85f }
                            1 -> { line.color = skinHi; line.strokeWidth = r * 0.55f }
                            else -> {
                                // kilau putih terputus-putus, di-threshold supaya tepinya tegas (bukan memudar)
                                on = (0.5f + 0.5f * sin(i * 0.42f + 1.3f)) > 0.55f
                                line.color = Color.WHITE; line.strokeWidth = r * 0.24f
                            }
                        }
                        if (on) c.drawLine(px, py, qx, qy, line)
                    }
                    px = qx; py = qy
                }
            }
        }

        // awal lengan berwarna kulit (~2% panjang lengan), perbatasannya motif api hitam
        if (n >= 2) drawSkinStart(c, n, r0, now)

        // kabut yang menutupi pangkal lengan (lengan "keluar dari kabut")
        drawCloud(c, sx[0], sy[0], sdeg, now, ca, true)

        // kepalan di ujung jari
        drawFist(c, sx[n - 1], sy[n - 1], fdeg)
    }

    /** Masukkan satu gumpalan asap ke antrean: elips ([rx] x [ry], putar [rotDeg]) plus ekor runcing sepanjang [tl] ke arah ([tdx],[tdy]). */
    private fun queueLump(x: Float, y: Float, rx: Float, ry: Float, rotDeg: Float, tl: Float, tdx: Float, tdy: Float, cu: Float) {
        if (qn >= qx.size) return
        qx[qn] = x; qy[qn] = y; qrx[qn] = rx; qry[qn] = ry; qrot[qn] = rotDeg
        qtl[qn] = tl; qdx[qn] = tdx; qdy[qn] = tdy; qcu[qn] = cu
        qn++
    }

    /**
     * Gambar semua gumpalan di antrean sebagai satu awan cel: siluet bayangan lavender, lalu siluet putih yang digeser ke
     * arah cahaya sehingga bayangan tersisa di tepi bawah-kanan (juga di celah antar gumpalan dan di sepanjang ekor).
     */
    private fun flushSmoke(c: Canvas) {
        if (qn == 0) return
        for (pass in 0..1) {
            fill.color = if (pass == 0) smokeSh else smokeLit
            val sc = if (pass == 0) 1f else 0.86f
            for (i in 0 until qn) {
                val r = (qrx[i] + qry[i]) * 0.5f * sc
                val m = if (pass == 0) 0f else 0.20f * (qrx[i] + qry[i]) * 0.5f
                val x = qx[i] + lightX * m
                val y = qy[i] + lightY * m
                c.save(); c.translate(x, y); c.rotate(qrot[i])
                rect.set(-qrx[i] * sc, -qry[i] * sc, qrx[i] * sc, qry[i] * sc)
                c.drawOval(rect, fill)
                c.restore()
                val tl = qtl[i] * (if (pass == 0) 1f else 0.8f)
                if (tl > 0.5f * d) {
                    val dx = qdx[i]; val dy = qdy[i]
                    val px = -dy; val py = dx
                    val cu = qcu[i]
                    path.reset()
                    path.moveTo(x + px * r * 0.92f, y + py * r * 0.92f)
                    path.quadTo(
                        x + dx * (r + tl * 0.55f) + px * (r * 0.55f + cu * tl * 0.25f),
                        y + dy * (r + tl * 0.55f) + py * (r * 0.55f + cu * tl * 0.25f),
                        x + dx * (r + tl) + px * cu * tl * 0.4f, y + dy * (r + tl) + py * cu * tl * 0.4f)
                    path.quadTo(
                        x + dx * (r + tl * 0.45f) - px * r * 0.55f + px * cu * tl * 0.1f,
                        y + dy * (r + tl * 0.45f) - py * r * 0.55f + py * cu * tl * 0.1f,
                        x - px * r * 0.92f, y - py * r * 0.92f)
                    path.close()
                    c.drawPath(path, fill)
                }
            }
        }
        qn = 0
    }

    // awan kabut tempat lengan keluar: posisi tetap (diacak sekali), bergerak pelan seperti berputar
    private val nBack = 8
    private val nFront = 5                // 4 -> 5 gumpalan di atas lengan (+~30%)
    private val backScale = 0.65f         // asap di bawah lengan dikecilkan ~35%
    private val frontBoost = 1.3f         // asap di atas lengan (menutupi ujung lengan) ~30% lebih besar/banyak
    private val cbx = FloatArray(nBack); private val cby = FloatArray(nBack); private val cbr = FloatArray(nBack); private val cbp = FloatArray(nBack)
    private val cfx = FloatArray(nFront); private val cfy = FloatArray(nFront); private val cfr = FloatArray(nFront); private val cfp = FloatArray(nFront)
    init {
        val r = Random(7)
        for (k in 0 until nBack) {
            val a = k * 6.2831855f / nBack + r.nextFloat() * 0.5f
            val dd = 6f + r.nextFloat() * 9f
            cbx[k] = kotlin.math.cos(a) * dd; cby[k] = sin(a) * dd * 0.85f
            cbr[k] = 14f + r.nextFloat() * 9f; cbp[k] = r.nextFloat() * 6.28f
        }
        for (k in 0 until nFront) {
            val a = k * 6.2831855f / nFront + 0.6f + r.nextFloat() * 0.5f
            val dd = 3f + r.nextFloat() * 6f
            cfx[k] = kotlin.math.cos(a) * dd; cfy[k] = sin(a) * dd
            cfr[k] = 7f + r.nextFloat() * 4f; cfp[k] = r.nextFloat() * 6.28f
        }
    }

    // ════════════════ AWAN BEBAS (abstrak) ala referensi anime ════════════════
    // Bukan bola/elips: kontur dibangun dari busur gembung yang bertemu di sudut tajam (cusp) seperti awan kartun, ditambah
    // gelembung-gelembung yang berputar mengitari, lidah asap melengkung berujung kait, dan garis bayangan lavender di
    // dalamnya. Semua parameternya digerakkan waktu, sehingga bentuknya terus berubah (tidak pernah sama dua kali).
    private val bodyP = Array(10) { Path() }
    private val wispP = Array(6) { Path() }
    private val slivP = Array(4) { Path() }
    private var bodyN = 0
    private var wispN = 0
    private var slivN = 0
    private val tpx = FloatArray(16); private val tpy = FloatArray(16)
    private val tpa = FloatArray(17); private val tpr = FloatArray(16)
    private val spx = FloatArray(12); private val spy = FloatArray(12); private val shw = FloatArray(12)
    private val wnx2 = FloatArray(12); private val wny2 = FloatArray(12)
    private val cwx = FloatArray(16); private val cwy = FloatArray(16); private val cwr = FloatArray(16)
    private val kw1 = FloatArray(16); private val kw2 = FloatArray(16)
    private val exA = FloatArray(16); private val eyA = FloatArray(16); private val ixA = FloatArray(16); private val iyA = FloatArray(16)

    /** Kontur awan bulat bergerigi: [n] titik cusp mengelilingi ([cx],[cy]); antar titik berupa busur gembung yang berdenyut. */
    private fun scallop(cx: Float, cy: Float, r: Float, n: Int, phase: Float, t: Float, seed: Float, bump: Float) {
        if (bodyN >= bodyP.size || r < 1f) return
        val p = bodyP[bodyN++]; p.reset()
        val step = tauF / n
        for (i in 0 until n) {
            tpa[i] = phase + i * step + 0.25f * step * sin(seed * 3.1f + i * 1.7f + t * 0.9f)
            tpr[i] = r * (0.80f + 0.20f * sin(seed + i * 2.3f + t * 1.3f))
            tpx[i] = cx + kotlin.math.cos(tpa[i]) * tpr[i]
            tpy[i] = cy + sin(tpa[i]) * tpr[i]
        }
        tpa[n] = tpa[0] + tauF
        p.moveTo(tpx[0], tpy[0])
        for (i in 0 until n) {
            val j = if (i + 1 < n) i + 1 else 0
            val am = (tpa[i] + tpa[i + 1]) * 0.5f
            val rm = (tpr[i] + tpr[j]) * 0.5f * (1f + bump * (0.8f + 0.4f * sin(seed * 1.7f + i * 1.9f + t * 1.6f)))
            p.quadTo(cx + kotlin.math.cos(am) * rm, cy + sin(am) * rm, tpx[j], tpy[j])
        }
        p.close()
    }

    /** Lidah asap melengkung berujung kait: dari ([x],[y]) ke arah ([dx],[dy]) sepanjang [len]; lebar [w] di pangkal meruncing ke ujung. */
    private fun wisp(x: Float, y: Float, dx: Float, dy: Float, len: Float, w: Float, t: Float, seed: Float, hook: Float) {
        if (wispN >= wispP.size || len < 2f * d) return
        val p = wispP[wispN++]; p.reset()
        val px = -dy
        val py = dx
        val m = 9
        for (i in 0..m) {
            val s = i / m.toFloat()
            val sway = sin(t * 3f - s * 4f + seed) * 0.22f * len * s           // gelombang merambat ke ujung
            val curl = hook * len * 0.42f * s * s * s                          // ujungnya melengkung seperti kait
            spx[i] = x + dx * len * s + px * (sway + curl)
            spy[i] = y + dy * len * s + py * (sway + curl)
            shw[i] = w * (1f - s).pow(1.15f)
        }
        for (i in 0..m) {
            val i0 = max(0, i - 1); val i1 = min(m, i + 1)
            var tx = spx[i1] - spx[i0]; var ty = spy[i1] - spy[i0]
            val l = hypot(tx, ty)
            if (l > 0f) { tx /= l; ty /= l }
            wnx2[i] = -ty; wny2[i] = tx
        }
        p.moveTo(spx[0] + wnx2[0] * shw[0], spy[0] + wny2[0] * shw[0])
        for (i in 1..m) p.lineTo(spx[i] + wnx2[i] * shw[i], spy[i] + wny2[i] * shw[i])
        for (i in m downTo 0) p.lineTo(spx[i] - wnx2[i] * shw[i], spy[i] - wny2[i] * shw[i])
        p.close()
    }

    /** Garis bayangan lavender di dalam awan: sabit tipis (runcing di kedua ujung) sepanjang busur radius [rho]. */
    private fun sliver(cx: Float, cy: Float, rho: Float, ang: Float, span: Float, wd: Float) {
        if (slivN >= slivP.size) return
        val p = slivP[slivN++]; p.reset()
        val n = 8
        for (i in 0..n) {
            val u = i / n.toFloat()
            val a = ang + span * (u - 0.5f)
            val h = wd * sin(u * 3.1416f)
            val x = cx + kotlin.math.cos(a) * (rho + h)
            val y = cy + sin(a) * (rho + h)
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        for (i in n downTo 0) {
            val u = i / n.toFloat()
            val a = ang + span * (u - 0.5f)
            val h = wd * sin(u * 3.1416f)
            p.lineTo(cx + kotlin.math.cos(a) * (rho - h), cy + sin(a) * (rho - h))
        }
        p.close()
    }

    /**
     * Susun satu awan bebas di ([cx],[cy]) berjari-jari [r]: badan utama + 3 gelembung yang berputar + satelit kecil +
     * rantai 4 gumpalan kecil ke arah ([bx],[by]) (skala [wispLen]) + 2 garis bayangan di dalam. [wispLen] = 0: tanpa jejak.
     */
    private fun buildCloud(cx: Float, cy: Float, r: Float, t: Float, seed: Float, bx: Float, by: Float, wispLen: Float) {
        scallop(cx, cy, r, 9, seed + t * 0.35f, t, seed, 0.7f)
        for (k in 0..2) {
            val ak = seed * 2f + k * 2.1f + 0.6f * sin(t * (0.7f + 0.2f * k) + k)
            val dist = r * (0.72f + 0.12f * k)
            val rk = r * (0.62f - 0.08f * k)
            scallop(cx + kotlin.math.cos(ak) * dist, cy + sin(ak) * dist, rk, 7 - k, seed + k + t * (0.5f - 0.2f * k), t, seed + k * 1.7f, 0.7f)
        }
        // garis bayangan di sisi yang menjauhi cahaya (kanan-bawah), bergoyang pelan
        for (k in 0..1) {
            sliver(cx, cy, r * (0.50f + 0.12f * k), 0.9f + k * 0.8f + 0.3f * sin(t * 0.8f + k * 2f), 1.1f - 0.25f * k, 0.07f * r)
        }
        if (wispLen > 0f) {
            // jejak asap di belakang (menjauhi gesture): rantai gumpalan bergerigi yang makin kecil dan menyatu dengan badan,
            // bergoyang pelan dan berdenyut. Tanpa lidah/kait, supaya tetap terbaca sebagai asap, bukan tentakel.
            val px = -by
            val py = bx
            val n = 4
            for (k in 1..n) {
                val kf = k.toFloat()
                val sway = sin(t * 1.5f - kf * 0.9f + seed) * r * 0.30f * (kf / n)
                val dist = r * (0.85f + 0.55f * kf) * wispLen * (0.95f + 0.05f * sin(t * 1.2f + kf))
                val rk = r * (0.60f - 0.09f * kf) * (0.92f + 0.10f * sin(t * 2f + kf * 1.7f))
                scallop(cx + bx * dist + px * sway, cy + by * dist + py * sway, rk, 7 - k / 2,
                    seed + kf + t * 0.6f, t, seed + kf * 2.3f, 0.7f)
            }
        }
    }

    /** Sabit angin: sisi luar (cembung, menghadap belakang) bergerigi, sisi dalam halus, kedua ujung runcing. */
    private fun buildCrescent(n: Int, fx: Float, fy: Float, t: Float) {
        if (bodyN >= bodyP.size || n < 3) return
        // normal sisi luar; arah dipilih sekali dari titik tengah supaya konsisten sampai ke ujung
        var s0 = 1f
        for (k in 0 until n) {
            val k0 = max(0, k - 1); val k1 = min(n - 1, k + 1)
            var tx = cwx[k1] - cwx[k0]; var ty = cwy[k1] - cwy[k0]
            val l = hypot(tx, ty)
            if (l > 0f) { tx /= l; ty /= l }
            kw1[k] = -ty; kw2[k] = tx
            if (k == n / 2) s0 = if (kw1[k] * -fx + kw2[k] * -fy >= 0f) 1f else -1f
        }
        for (k in 0 until n) {
            kw1[k] *= s0; kw2[k] *= s0
            exA[k] = cwx[k] + kw1[k] * cwr[k]; eyA[k] = cwy[k] + kw2[k] * cwr[k]
            ixA[k] = cwx[k] - kw1[k] * cwr[k] * 0.9f; iyA[k] = cwy[k] - kw2[k] * cwr[k] * 0.9f
        }
        val p = bodyP[bodyN++]; p.reset()
        p.moveTo(exA[0], eyA[0])
        for (k in 0 until n - 1) {
            val bump = (cwr[k] + cwr[k + 1]) * 0.5f * 0.9f * (0.6f + 0.4f * sin(k * 2.1f + t * 8f))
            p.quadTo((exA[k] + exA[k + 1]) * 0.5f + (kw1[k] + kw1[k + 1]) * 0.5f * bump,
                (eyA[k] + eyA[k + 1]) * 0.5f + (kw2[k] + kw2[k + 1]) * 0.5f * bump, exA[k + 1], eyA[k + 1])
        }
        p.lineTo(ixA[n - 1], iyA[n - 1])
        for (k in n - 1 downTo 1) p.quadTo(ixA[k], iyA[k], (ixA[k] + ixA[k - 1]) * 0.5f, (iyA[k] + iyA[k - 1]) * 0.5f)
        p.lineTo(ixA[0], iyA[0])
        p.close()
    }

    /**
     * Gambar awan yang sudah disusun: siluet bayangan lavender, lalu siluet putih yang digeser ke arah cahaya (dan mengecil
     * sebesar [scl] untuk badan) sehingga bayangan tersisa di tepi bawah-kanan; garis bayangan di dalam digambar terakhir.
     */
    private fun flushCloud(c: Canvas, gx: Float, gy: Float, size: Float, scl: Float, off: Float) {
        fill.color = smokeSh
        for (i in 0 until bodyN) c.drawPath(bodyP[i], fill)
        for (i in 0 until wispN) c.drawPath(wispP[i], fill)
        val m = off * size
        fill.color = smokeLit
        c.save()
        c.translate(gx + lightX * m, gy + lightY * m); c.scale(scl, scl); c.translate(-gx, -gy)
        for (i in 0 until bodyN) c.drawPath(bodyP[i], fill)
        c.restore()
        c.save()
        c.translate(lightX * m * 0.5f, lightY * m * 0.5f)
        for (i in 0 until wispN) c.drawPath(wispP[i], fill)
        c.restore()
        fill.color = smokeSh
        for (i in 0 until slivN) c.drawPath(slivP[i], fill)
        bodyN = 0; wispN = 0; slivN = 0
    }

    /**
     * Awan kabut di titik awal. [front] = false: lapisan di BAWAH lengan; true: lapisan di ATAS lengan yang menutupi ujung
     * (pangkal) lengan. Lapisan bawah punya jejak gumpalan yang bergoyang menjauhi gesture (berlawanan arah lengan).
     */
    private fun drawCloud(c: Canvas, x0: Float, y0: Float, deg: Float, now: Long, a: Float, front: Boolean) {
        val rad = Math.toRadians(deg.toDouble())
        val fx = kotlin.math.cos(rad).toFloat()            // arah lengan di pangkal (searah gesture)
        val fy = sin(rad).toFloat()
        val t = now * 0.001f
        if (!front) {
            val cx = x0 - fx * 5f * d                       // sedikit ke belakang supaya lengan menjulur keluar dari awan
            val cy = y0 - fy * 5f * d
            val sz = (1.6f * a).coerceIn(0f, 1f).pow(0.6f)
            val r = 20f * d * backScale * sz
            buildCloud(cx, cy, r, t, 1.3f, -fx, -fy, 1f)
            flushCloud(c, cx, cy, r, 0.9f, 0.14f)
        } else {
            val sz = (1.3f * a).coerceIn(0f, 1f).pow(0.6f)
            val r = 7f * d * frontBoost * sz
            val cx = x0 + fx * 3f * d                       // sedikit ke depan supaya ujung lengan tertutup
            val cy = y0 + fy * 3f * d
            buildCloud(cx, cy, r, t, 4.1f, -fx, -fy, 0f)
            flushCloud(c, cx, cy, r, 0.9f, 0.14f)
        }
    }

    /**
     * Awal lengan berwarna kulit (2% panjang lengan, minimal ~14 dp supaya tetap terlihat) dengan batas bergerigi:
     * lidah api hitam-marun (statis) menjilat ke dalam kulit. Sisanya lengan haki hitam-merah.
     */
    private fun drawSkinStart(c: Canvas, n: Int, r0: Float, now: Long) {
        val ib = min(n - 1, max(3, Math.ceil((max(0.02f * (n - 1) * step, 14f * d) / step).toDouble()).toInt()))
        val a0 = max(0, ib - 3); val b0 = min(n - 1, ib + 3)
        val bdeg = Math.toDegrees(kotlin.math.atan2((sy[b0] - sy[a0]).toDouble(), (sx[b0] - sx[a0]).toDouble())).toFloat()
        val bx = sx[ib]; val by = sy[ib]
        val full = ib >= n - 1

        c.save()
        if (!full) {
            c.translate(bx, by); c.rotate(bdeg)
            c.clipRect(-1000f * d, -100f * d, 0f, 100f * d)       // kulit berhenti tepat di garis perbatasan
            c.rotate(-bdeg); c.translate(-bx, -by)
        }
        line.color = flesh
        for (i in 1..ib) { line.strokeWidth = 2f * armR(r0, i, now); c.drawLine(sx[i - 1], sy[i - 1], sx[i], sy[i], line) }
        val lx = -0.62f; val ly = -0.78f
        for (pass in 0 until 2) {
            var px = 0f; var py = 0f
            for (i in 0..ib) {
                val r = armR(r0, i, now)
                val side = tx[i] * lx + ty[i] * ly
                val off = side * (if (pass == 0) -0.50f else 0.55f) * r
                val qx = sx[i] + tx[i] * off; val qy = sy[i] + ty[i] * off
                if (i > 0) {
                    if (pass == 0) { line.color = fleshShade; line.strokeWidth = r * 0.8f }
                    else { line.color = fleshHi; line.strokeWidth = r * 0.32f }
                    c.drawLine(px, py, qx, qy, line)
                }
                px = qx; py = qy
            }
        }
        c.restore()
        if (full) return

        // lidah api hitam di perbatasan (kerangka lokal: +x ke arah kepalan, satuan = r0)
        c.save()
        c.translate(bx, by); c.rotate(bdeg); c.scale(r0, r0)
        val nT = 5
        for (k in 0 until nT) {
            val yc = -0.8f + k * 0.4f
            val L = 0.8f + 0.5f * ((k * 7 + 3) % 5) / 4f
            val bend = 0.3f
            val hw = 0.29f
            path.reset()
            path.moveTo(0.5f, yc - hw)
            path.cubicTo(0.0f, yc - hw, -L * 0.45f, yc - hw * 0.2f + bend, -L, yc + bend * 1.6f)
            path.cubicTo(-L * 0.30f, yc + hw * 0.4f, 0.0f, yc + hw, 0.5f, yc + hw)
            path.close()
            fill.color = 0xFF1A050C.toInt(); c.drawPath(path, fill)
        }
        c.restore()
    }

    /** Jari-jari lengan di titik ke-[i]; sedikit bergelombang seperti karet yang bergetar. */
    private fun armR(r0: Float, i: Int, now: Long): Float = r0 * (1f + 0.07f * sin(i * 0.55f - now * 0.012f))

    /**
     * Satu bagian kepalan dengan cel shading: dasar hitam (bayangan), marun bergeser ke arah cahaya (menyisakan bulan sabit
     * bayangan di sisi jauh), pita marun terang yang lebih kecil, lalu garis tepi. Semua datar dan bertepi tegas.
     * ([llx],[lly]) = arah cahaya dalam kerangka kepalan.
     */
    private fun celRRect(c: Canvas, l: Float, t: Float, r: Float, b: Float, rd: Float, llx: Float, lly: Float) {
        rect.set(l, t, r, b)
        path.reset(); path.addRoundRect(rect, rd, rd, Path.Direction.CW)
        val m = min(r - l, b - t)
        c.save()
        c.clipPath(path)
        fill.color = skinShade; c.drawRect(rect, fill)
        c.save(); c.translate(llx * 0.22f * m, lly * 0.22f * m)
        fill.color = skin; c.drawRoundRect(rect, rd, rd, fill)
        c.restore()
        val ins = 0.2f * m
        rect2.set(l + ins, t + ins, r - ins, b - ins)
        c.save(); c.translate(llx * 0.30f * m, lly * 0.30f * m)
        fill.color = skinHi; c.drawRoundRect(rect2, rd * 0.7f, rd * 0.7f, fill)
        c.restore()
        c.restore()
        line.color = outline
        c.drawRoundRect(rect, rd, rd, line)
    }

    private fun drawFist(c: Canvas, x: Float, y: Float, deg: Float) {
        // arah cahaya global diputar balik ke kerangka kepalan supaya bayangannya konsisten dengan lengan
        val rdg = Math.toRadians(deg.toDouble()).toFloat()
        val cs = kotlin.math.cos(rdg)
        val sn = sin(rdg)
        val llx = lightX * cs + lightY * sn
        val lly = -lightX * sn + lightY * cs
        c.save()
        c.translate(x, y); c.rotate(deg); c.scale(d * 1.25f, d * 1.25f)     // kepalan sedikit lebih besar dari lengan
        line.strokeWidth = 1.3f
        // punggung tangan, empat jari yang menggenggam, ibu jari melintang di sisi bawah
        celRRect(c, -1.5f, -8.2f, 12.5f, 8.2f, 4.5f, llx, lly)
        for (k in 0..3) {
            val cy = -6.0f + k * 4.0f
            celRRect(c, 7.5f, cy - 2.2f, 15.5f, cy + 2.2f, 2.2f, llx, lly)
        }
        celRRect(c, 2.5f, 4.6f, 12.0f, 9.4f, 2.4f, llx, lly)
        // kilau putih tegas: buku jari, punggung tangan (di sisi yang menghadap cahaya), ibu jari
        fill.color = Color.WHITE
        for (k in 0..3) {
            val cy = -6.0f + k * 4.0f
            rect.set(11f, cy - 1.7f, 14.2f, cy - 0.4f); c.drawOval(rect, fill)
        }
        val bx = 5.5f + llx * 5.0f
        val by = lly * 5.0f
        rect.set(bx - 2.7f, by - 1.8f, bx + 2.7f, by + 1.8f); c.drawOval(rect, fill)
        rect.set(5.2f, 5.6f, 9.6f, 6.9f); c.drawOval(rect, fill)
        c.restore()
    }
}



// ───────────────────────── 49. Yu-Gi-Oh! Card Trail ─────────────────────────

/**
 * Yu-Gi-Oh! Card Trail: kartu keluar satu per satu di sepanjang goresan jari (berjarak lebar, tidak berdempetan).
 * Tiap kartu muncul dengan kilau kecil, melayang pelan, berputar di bidang layar, dan terbalik (flip) seperti
 * diputar pada sumbu tegak dengan perspektif 3D ([Camera]). Tiap kartu beraura sesuai atributnya (lihat [YugiohAura]). Sebagian kartu (35%) berlapis foil ala kartu rare (lihat [foil]). Setelah beberapa detik kartu PECAH seperti kaca:
 * gambar kartu terpotong jadi serpihan segitiga (234, atau 108 saat banyak kartu pecah bersamaan) yang terlempar dari titik benturan (yang dekat melesat
 * lebih jauh), berputar, melaju ke segala arah, lalu mengecil dan lenyap satu per satu.
 *
 * Sisi belakang: [YugiohAssets.back]; sisi depan: [YugiohAssets.takeFace]. Selama gambar belum siap kartu memakai
 * bingkai polos gambar kode.
 */
class YugiohTrail(d: Float) : Trail(d) {
    override val fadeMs = 300L

    private class Card(
        var x: Float, var y: Float, val vx: Float, val vy: Float,
        val w: Float, val h: Float,
        val rot0: Float, val rotV: Float,                          // putaran bidang layar (derajat, derajat/detik)
        val flip0: Float, val flipV: Float, val wob: Float, val wobF: Float,   // sudut flip (radian) dan ayunannya
        val tiltAmp: Float, val tiltF: Float,                      // goyangan miring (derajat)
        val life: Float,
        val rarity: Int, val seed: Float                            // jenis lapisan foil dan fase kilau
    ) {
        var age = 0f
        var face: Bitmap? = null
        var element = YugiohAura.NONE
        val clip = Path()
        init {
            val r = w * 0.05f
            clip.addRoundRect(-w / 2f, -h / 2f, w / 2f, h / 2f, r, r, Path.Direction.CW)
        }
    }

    private class Spark(var x: Float, var y: Float, val vx: Float, val vy: Float, val life: Float, val size: Float, val col: Int) {
        var age = 0f
    }

    /** Kumpulan serpihan kaca dari satu kartu. Semua serpihan digambar sekaligus lewat satu drawVertices. */
    private class Shatter(val n: Int, val bmp: Bitmap?, solid: Int) {
        val cx = FloatArray(n); val cy = FloatArray(n)          // pusat serpihan (layar)
        val vx = FloatArray(n); val vy = FloatArray(n)
        val ang = FloatArray(n); val om = FloatArray(n)
        val life = FloatArray(n)
        val rel = FloatArray(n * 6)                             // 3 titik sudut relatif ke pusat
        val tex = FloatArray(n * 6)                             // koordinat tekstur (piksel bitmap)
        val out = FloatArray(n * 6)                             // titik sudut hasil per frame
        var age = 0f
        var maxLife = 0f
        // sisa aura kartu yang memudar saat pecah
        var element = YugiohAura.NONE
        var x = 0f; var y = 0f; var w = 0f; var h = 0f
        var rot = 0f; var seed = 0f; var born = 0f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            if (bmp != null) shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) else color = solid
        }
    }

    private val cards = ArrayList<Card>()
    private val sparks = ArrayList<Spark>()
    private val shatters = ArrayList<Shatter>()
    private val maxCards = 10

    private var lastX = 0f
    private var lastY = 0f
    private var acc = 0f
    private var gap = 0f
    private var dirX = 0f
    private var dirY = -1f

    private val aura = YugiohAura(d)
    private val cam = Camera()
    private val m3 = Matrix()
    private val mat = Matrix()
    private val tmp = FloatArray(2)
    private val dst = RectF()
    private val rect2 = RectF()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val sparkCols = intArrayOf(0xFFFFE9A8.toInt(), 0xFFFFFFFF.toInt(), 0xFF9FD8FF.toInt())

    // ───── lapisan rarity (foil) ─────
    // Common 65%; sisanya 35% terbagi: Rare, Super, Ultra, Secret, Gold, Ghost, Starlight, Shatterfoil.
    private companion object {
        const val R_COMMON = 0
        const val R_RARE = 1
        const val R_SUPER = 2
        const val R_ULTRA = 3
        const val R_SECRET = 4
        const val R_GOLD = 5
        const val R_GHOST = 6
        const val R_STAR = 7
        const val R_SHATTER = 8
        val RARITY_W = floatArrayOf(0.08f, 0.08f, 0.07f, 0.05f, 0.03f, 0.02f, 0.01f, 0.01f)   // untuk R_RARE..R_SHATTER
        const val COMMON_P = 0.65f
    }

    private fun pickRarity(): Int {
        var r = rnd()
        if (r < COMMON_P) return R_COMMON
        r -= COMMON_P
        for (i in RARITY_W.indices) {
            r -= RARITY_W[i]
            if (r < 0f) return R_RARE + i
        }
        return R_RARE
    }

    // pita kilau (gradasi dalam satuan: lebar 1 = lebar pita); dipakai lewat transformasi kanvas
    private val rainbowCols = intArrayOf(
        0x00FF5A5A, 0xB0FF5A5A.toInt(), 0xB0FFD84A.toInt(), 0xB04AFF8A.toInt(),
        0xB04AD8FF.toInt(), 0xB08A5AFF.toInt(), 0xB0FF5AE0.toInt(), 0x00FF5AE0
    )
    private val rainbowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(-0.5f, 0f, 0.5f, 0f, rainbowCols, null, Shader.TileMode.CLAMP)
    }
    private val silverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(-0.5f, 0f, 0.5f, 0f,
            intArrayOf(0x00FFFFFF, 0xE0FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
    }
    private val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(-0.5f, 0f, 0.5f, 0f,
            intArrayOf(0x00FFD36B, 0xE6FFE9A0.toInt(), 0x00FFD36B), null, Shader.TileMode.CLAMP)
    }
    private val art = RectF()
    private val nm = RectF()
    private val hsv = FloatArray(3)
    private val facetPath = Path()

    // serpihan facet untuk Shatterfoil (tetap sama untuk semua kartu): kisi 4x6 dengan titik digoyang, 48 segitiga
    private val facetV = FloatArray(48 * 6)
    private val facetPh = FloatArray(48)
    init {
        val rr = Random(7)
        val gx = FloatArray(5 * 7)
        val gy = FloatArray(5 * 7)
        for (j in 0..6) for (i in 0..4) {
            var x = i / 4f
            var y = j / 6f
            if (i in 1..3) x += (rr.nextFloat() - 0.5f) * 0.15f
            if (j in 1..5) y += (rr.nextFloat() - 0.5f) * 0.10f
            gx[j * 5 + i] = x; gy[j * 5 + i] = y
        }
        var q = 0
        for (j in 0 until 6) for (i in 0 until 4) {
            val a0 = j * 5 + i; val b0 = a0 + 1; val c0 = a0 + 5; val d0 = c0 + 1
            val tris = if (rr.nextBoolean()) intArrayOf(a0, b0, d0, a0, d0, c0) else intArrayOf(a0, b0, c0, b0, d0, c0)
            for (t in 0..1) {
                for (v in 0..2) { facetV[q * 6 + v * 2] = gx[tris[t * 3 + v]]; facetV[q * 6 + v * 2 + 1] = gy[tris[t * 3 + v]] }
                facetPh[q] = rr.nextFloat() * 6.2831855f
                q++
            }
        }
    }

    /** Pita kilau diagonal pada [r]; [pos] -0.85..0.85 (fraksi lebar [r]) menentukan posisinya. */
    private fun sheen(c: Canvas, r: RectF, pos: Float, angle: Float, p: Paint, alpha: Float) {
        if (alpha <= 0.01f) return
        val rw = r.width()
        val rh = r.height()
        val bw = rw * 0.6f
        val ext = (rw + rh) * 1.5f / bw
        c.save()
        c.clipRect(r)
        c.translate(r.centerX(), r.centerY())
        c.rotate(angle)
        c.translate(pos * rw, 0f)
        c.scale(bw, bw)
        p.alpha = (255f * alpha).toInt().coerceIn(0, 255)
        c.drawRect(-1.5f, -ext, 1.5f, ext, p)
        c.restore()
    }

    private fun tint(c: Canvas, r: RectF, color: Int, alpha: Float) {
        fill.color = withAlpha(color, alpha.coerceIn(0f, 1f))
        c.drawRect(r, fill)
    }

    /** Garis diagonal halus berwarna pelangi yang bergeser warnanya (pola Secret/Starlight). */
    private fun hatch(c: Canvas, r: RectF, slash: Boolean, hue: Float, alpha: Float) {
        hsv[0] = ((hue % 360f) + 360f) % 360f; hsv[1] = 0.5f; hsv[2] = 1f
        line.color = Color.HSVToColor((255f * alpha).toInt().coerceIn(0, 255), hsv)
        line.strokeWidth = max(0.7f * d, r.width() * 0.008f)
        val sp = r.width() * 0.055f
        val hh = r.height()
        c.save()
        c.clipRect(r)
        var x = r.left - hh
        while (x < r.right) {
            if (slash) c.drawLine(x, r.bottom, x + hh, r.top, line) else c.drawLine(x, r.top, x + hh, r.bottom, line)
            x += sp
        }
        c.restore()
    }

    private fun foil(c: Canvas, k: Card, th: Float, a: Float) {
        if (k.rarity == R_COMMON) return
        val w = dst.width()
        val h = dst.height()
        art.set(dst.left + w * 0.116f, dst.top + h * 0.181f, dst.left + w * 0.884f, dst.top + h * 0.707f)
        nm.set(dst.left + w * 0.06f, dst.top + h * 0.03f, dst.left + w * 0.94f, dst.top + h * 0.105f)
        // kilau bergeser mengikuti putaran/flip kartu seperti pantulan cahaya
        val ph = (((k.seed + k.age * 0.28f + th * 0.32f) % 1f) + 1f) % 1f
        val pos = -0.85f + ph * 1.7f
        val hue = k.seed * 360f + th * 60f + k.age * 90f
        when (k.rarity) {
            R_RARE -> {                                                     // hanya judul berkilau perak
                tint(c, nm, 0xFFFFFFFF.toInt(), 0.16f * a)
                sheen(c, nm, pos, -20f, silverPaint, 0.95f * a)
            }
            R_SUPER -> {                                                    // holofoil di ilustrasi
                sheen(c, art, pos, -28f, rainbowPaint, 0.7f * a)
            }
            R_ULTRA -> {                                                    // judul emas + holofoil
                tint(c, nm, 0xFFFFD36B.toInt(), 0.30f * a)
                sheen(c, nm, pos, -20f, goldPaint, 0.95f * a)
                sheen(c, art, pos, -28f, rainbowPaint, 0.75f * a)
            }
            R_SECRET -> {                                                   // judul perak + garis diagonal berubah warna
                tint(c, nm, 0xFFFFFFFF.toInt(), 0.16f * a)
                sheen(c, nm, pos, -20f, silverPaint, 0.95f * a)
                hatch(c, art, true, hue, 0.30f * a)
                sheen(c, art, pos, -28f, rainbowPaint, 0.35f * a)
            }
            R_GOLD -> {                                                     // aksen dan tepi emas metalik
                tint(c, nm, 0xFFFFD36B.toInt(), 0.30f * a)
                line.color = withAlpha(0xFFE8B84A.toInt(), 0.85f * a)
                line.strokeWidth = w * 0.03f
                c.drawRect(dst.left + w * 0.02f, dst.top + h * 0.015f, dst.right - w * 0.02f, dst.bottom - h * 0.015f, line)
                sheen(c, dst, pos, -25f, goldPaint, 0.8f * a)
            }
            R_GHOST -> {                                                    // ilustrasi pucat keperakan
                tint(c, art, 0xFFFFFFFF.toInt(), 0.34f * a)
                sheen(c, dst, pos, -30f, silverPaint, 0.9f * a)
                sheen(c, art, pos * 0.7f, -30f, rainbowPaint, 0.2f * a)
            }
            R_STAR -> {                                                     // silang pelangi di seluruh kartu
                hatch(c, dst, true, hue, 0.28f * a)
                hatch(c, dst, false, hue + 120f, 0.28f * a)
                sheen(c, dst, pos, -28f, rainbowPaint, 0.6f * a)
            }
            R_SHATTER -> {                                                  // pecahan kaca berkilau bergantian
                for (q in 0 until 48) {
                    val f = max(0f, sin(k.age * 2.2f + th * 1.5f + facetPh[q]))
                    if (f < 0.05f) continue
                    facetPath.reset()
                    facetPath.moveTo(dst.left + facetV[q * 6] * w, dst.top + facetV[q * 6 + 1] * h)
                    facetPath.lineTo(dst.left + facetV[q * 6 + 2] * w, dst.top + facetV[q * 6 + 3] * h)
                    facetPath.lineTo(dst.left + facetV[q * 6 + 4] * w, dst.top + facetV[q * 6 + 5] * h)
                    facetPath.close()
                    fill.color = withAlpha(0xFFDDF3FF.toInt(), 0.30f * f * a)
                    c.drawPath(facetPath, fill)
                }
                sheen(c, dst, pos, -28f, rainbowPaint, 0.4f * a)
            }
        }
    }

    init { YugiohAssets.start() }

    override fun onAdd(x: Float, y: Float, t: Long, first: Boolean) {
        if (first) {
            lastX = x; lastY = y; acc = 0f
            gap = (80f + rnd() * 50f) * d
            dirX = 0f; dirY = -1f
            spawn(x, y)
            return
        }
        val dx = x - lastX
        val dy = y - lastY
        val s = hypot(dx, dy)
        lastX = x; lastY = y
        if (s > 0.5f * d) {
            dirX = dirX * 0.6f + dx / s * 0.4f
            dirY = dirY * 0.6f + dy / s * 0.4f
            val l = hypot(dirX, dirY)
            if (l > 0.001f) { dirX /= l; dirY /= l }
        }
        acc += s
        if (acc >= gap) {
            acc = 0f
            gap = (95f + rnd() * 60f) * d
            spawn(x, y)
        }
    }

    private fun sgn(): Float = if (Random.nextBoolean()) 1f else -1f

    private fun spawn(x: Float, y: Float) {
        if (cards.size >= maxCards) return
        val off = (rnd() * 2f - 1f) * 20f * d
        val px = x - dirY * off
        val py = y + dirX * off
        val ang = rnd() * 6.2831855f
        val sp = (4f + rnd() * 8f) * d
        val w = (40f + rnd() * 20f) * d
        val life = 2.9f + rnd() * 0.2f                    // ±3 detik lalu pecah
        val k = Card(
            px, py, cos(ang) * sp, sin(ang) * sp,
            w, w * 86f / 59f,
            (rnd() * 2f - 1f) * 35f, sgn() * (10f + rnd() * 30f),
            (rnd() * 2f - 1f) * 0.4f, sgn() * 6.2831855f / life, 0f, 0f,   // satu putaran penuh: awal dan akhir menghadap depan
            6f + rnd() * 10f, 0.8f + rnd() * 1.2f,
            life, pickRarity(), rnd()
        )
        takeFace(k)
        cards.add(k)
        burst(px, py, 7, 14f, 40f, 1.6f, 2.2f)
    }

    private fun takeFace(k: Card) {
        val f = YugiohAssets.takeFace() ?: return
        k.face = f.bmp
        k.element = f.element
    }

    private fun burst(x: Float, y: Float, n: Int, v0: Float, vr: Float, s0: Float, sr: Float) {
        for (i in 0 until n) {
            val a = rnd() * 6.2831855f
            val v = (v0 + rnd() * vr) * d
            sparks.add(Spark(x, y, cos(a) * v, sin(a) * v, 0.5f + rnd() * 0.5f, (s0 + rnd() * sr) * d, sparkCols[Random.nextInt(sparkCols.size)]))
        }
    }

    override fun hasLive(): Boolean = cards.isNotEmpty() || sparks.isNotEmpty() || shatters.isNotEmpty()

    /**
     * Sudut flip. Fase [phi] naik rata-rata, lalu dibengkokkan dengan `phi - A*sin(phi)` (A < 1, tetap searah)
     * sehingga flip melambat di sisi depan dan bergegas melewati sisi belakang: gambar kartu tampil ±70% waktu,
     * punggung kartu ±30%. (Rumus lama menambah ayunan acak yang bisa membalik arah putar, sehingga satu kartu
     * bisa "tersangkut" lama di sisi belakang.)
     */
    private fun flipOf(k: Card): Float {
        val phi = k.flip0 + k.flipV * k.age
        return phi - 0.55f * sin(phi)
    }

    override fun render(c: Canvas, now: Long, dt: Long) {
        val ds = dt / 1000f
        var i = 0
        while (i < cards.size) {
            val k = cards[i]
            k.age += ds
            // pecah tepat saat umurnya habis (flip diatur supaya saat itu kartu menghadap depan)
            if (k.age >= k.life) {
                shatter(k)
                cards.removeAt(i)
                continue
            }
            k.x += k.vx * ds
            k.y += k.vy * ds
            drawCard(c, k)
            i++
        }
        i = 0
        while (i < shatters.size) {
            val sh = shatters[i]
            sh.age += ds
            if (sh.age >= sh.maxLife) { shatters.removeAt(i); continue }
            val t = sh.age / 0.55f
            if (auraEnabled && t < 1f) {
                val grow = 1f + 0.5f * t
                aura.draw(c, sh.element, sh.x, sh.y, sh.w * grow, sh.h * grow, sh.rot, 1f, sh.born + sh.age, sh.seed, 1f - t)
            }
            drawShatter(c, sh, ds)
            i++
        }
        i = 0
        while (i < sparks.size) {
            val s = sparks[i]
            s.age += ds
            if (s.age >= s.life) { sparks.removeAt(i); continue }
            s.x += s.vx * ds
            s.y += s.vy * ds
            val p = 1f - s.age / s.life
            val r = s.size * (0.4f + 0.6f * p)
            line.color = withAlpha(s.col, 0.8f * p)
            line.strokeWidth = max(0.8f * d, r * 0.3f)
            c.drawLine(s.x - r * 2f, s.y, s.x + r * 2f, s.y, line)
            c.drawLine(s.x, s.y - r * 2f, s.x, s.y + r * 2f, line)
            i++
        }
    }

    /** Matriks 3D (flip + miring) kartu pada sudut flip [th] ke [m3]. */
    private fun build3d(k: Card, th: Float) {
        cam.save()
        cam.setLocation(0f, 0f, -(k.h * 3.4f) / 72f)
        cam.rotateX(k.tiltAmp * sin(k.tiltF * k.age))
        cam.rotateY(th * 57.29578f)
        cam.getMatrix(m3)
        cam.restore()
    }

    private fun drawCard(c: Canvas, k: Card) {
        // muncul: membesar cepat dengan sedikit melampaui
        val inT = (k.age / 0.35f).coerceIn(0f, 1f)
        val back = 1.70158f
        val sc = 1f + (back + 1f) * (inT - 1f).pow(3) + back * (inT - 1f).pow(2)
        val a = min(inT * 1.4f, 1f)
        if (a <= 0.01f) return

        val th = flipOf(k)
        val cs = cos(th)
        val front = cs > 0f
        if (front && k.face == null) takeFace(k)
        val ac = abs(cs)

        if (auraEnabled) aura.draw(c, k.element, k.x, k.y, k.w * sc, k.h * sc, k.rot0 + k.rotV * k.age, ac, k.age, k.seed, a)

        if (ac < 0.03f) return   // tepat menyamping: kartu setipis kertas

        build3d(k, th)
        c.save()
        c.translate(k.x, k.y)
        c.rotate(k.rot0 + k.rotV * k.age)
        c.scale(sc, sc)
        c.concat(m3)
        if (!front) c.scale(-1f, 1f)           // 3D membalik gambar; balik lagi supaya punggung kartu tidak terbalik
        c.clipPath(k.clip)
        dst.set(-k.w / 2f, -k.h / 2f, k.w / 2f, k.h / 2f)
        val bmp = if (front) k.face else YugiohAssets.back
        if (bmp != null) {
            bmpPaint.alpha = (255f * a).toInt()
            c.drawBitmap(bmp, null, dst, bmpPaint)
        } else {
            drawPlaceholder(c, front, a)
        }
        if (front) foil(c, k, th, a)           // lapisan rare/foil hanya di sisi depan
        // makin miring, makin gelap (kesan cahaya dari depan)
        fill.color = Color.argb((255f * a * (1f - ac) * 0.6f).toInt(), 0, 0, 0)
        c.drawRect(dst, fill)
        c.restore()
    }

    // ───── pecah seperti kaca ─────

    /**
     * Pecahkan kartu [k] pada keadaannya sekarang. Kartu dipotong jadi kisi 9x13 sel dengan titik sudut digoyang
     * acak, tiap sel dibelah dua jadi segitiga (234 serpihan). Posisi awal tiap serpihan dihitung dengan matriks
     * yang sama seperti saat kartu digambar, jadi pecahnya mulus dari tampilan kartu (termasuk miring/3D).
     */
    private fun shatter(k: Card) {
        val th = flipOf(k)
        val front = cos(th) > 0f
        val bmp = if (front) k.face else YugiohAssets.back
        // Setiap kartu HARUS pecah. Bila sedang ramai, serpihannya saja yang dikurangi agar tetap ringan.
        val busy = shatters.size >= 4
        val cols = if (busy) 6 else 9
        val rows = if (busy) 9 else 13
        val gx = FloatArray((cols + 1) * (rows + 1))
        val gy = FloatArray((cols + 1) * (rows + 1))
        val cw = k.w / cols
        val ch = k.h / rows
        for (j in 0..rows) for (i in 0..cols) {
            var x = -k.w / 2f + i * cw
            var y = -k.h / 2f + j * ch
            if (i in 1 until cols) x += (rnd() - 0.5f) * cw * 0.75f
            if (j in 1 until rows) y += (rnd() - 0.5f) * ch * 0.75f
            gx[j * (cols + 1) + i] = x
            gy[j * (cols + 1) + i] = y
        }

        // logis -> layar (kartu tampak belakang dicerminkan dulu, sama seperti saat digambar)
        build3d(k, th)
        mat.set(m3)
        mat.postRotate(k.rot0 + k.rotV * k.age)
        mat.postTranslate(k.x, k.y)
        val mir = if (front) 1f else -1f

        val sh = Shatter(cols * rows * 2, bmp, if (front) 0xFFC9A66B.toInt() else 0xFF8E3B22.toInt())
        // titik benturan acak di tengah kartu
        tmp[0] = (rnd() - 0.5f) * k.w * 0.6f * mir; tmp[1] = (rnd() - 0.5f) * k.h * 0.6f
        mat.mapPoints(tmp)
        val ix = tmp[0]
        val iy = tmp[1]
        val bw = bmp?.width?.toFloat() ?: 0f
        val bh = bmp?.height?.toFloat() ?: 0f

        val px = FloatArray(3)
        val py = FloatArray(3)
        var q = 0
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = j * (cols + 1) + i
            val b = a + 1
            val c2 = a + cols + 1
            val d2 = c2 + 1
            val diag = Random.nextBoolean()
            for (t in 0..1) {
                val i0: Int; val i1: Int; val i2: Int
                if (diag) { if (t == 0) { i0 = a; i1 = b; i2 = d2 } else { i0 = a; i1 = d2; i2 = c2 } }
                else { if (t == 0) { i0 = a; i1 = b; i2 = c2 } else { i0 = b; i1 = d2; i2 = c2 } }
                val ids = intArrayOf(i0, i1, i2)
                var mx = 0f
                var my = 0f
                for (v in 0..2) {
                    val lx = gx[ids[v]]
                    val ly = gy[ids[v]]
                    sh.tex[q * 6 + v * 2] = (lx + k.w / 2f) / k.w * bw
                    sh.tex[q * 6 + v * 2 + 1] = (ly + k.h / 2f) / k.h * bh
                    tmp[0] = lx * mir; tmp[1] = ly
                    mat.mapPoints(tmp)
                    px[v] = tmp[0]; py[v] = tmp[1]
                    mx += tmp[0] / 3f; my += tmp[1] / 3f
                }
                for (v in 0..2) { sh.rel[q * 6 + v * 2] = px[v] - mx; sh.rel[q * 6 + v * 2 + 1] = py[v] - my }
                sh.cx[q] = mx; sh.cy[q] = my
                val dx = mx - ix
                val dy = my - iy
                val dist = hypot(dx, dy)
                val ux = if (dist > 0.001f) dx / dist else cos(rnd() * 6.2831855f)
                val uy = if (dist > 0.001f) dy / dist else sin(rnd() * 6.2831855f)
                val near = (1f - dist / (k.h * 1.1f) * 0.55f).coerceIn(0.3f, 1f)   // dekat benturan melesat lebih jauh
                val sp = (50f + rnd() * 220f) * d * near
                sh.vx[q] = ux * sp + (rnd() - 0.5f) * 30f * d
                sh.vy[q] = uy * sp + (rnd() - 0.5f) * 30f * d
                sh.om[q] = (rnd() * 2f - 1f) * 10f
                sh.life[q] = 0.8f + rnd() * 0.8f
                if (sh.life[q] > sh.maxLife) sh.maxLife = sh.life[q]
                q++
            }
        }
        sh.element = k.element
        sh.x = k.x; sh.y = k.y; sh.w = k.w; sh.h = k.h
        sh.rot = k.rot0 + k.rotV * k.age; sh.seed = k.seed; sh.born = k.age
        shatters.add(sh)
        burst(ix, iy, 14, 40f, 110f, 2f, 2.6f)
    }

    private fun drawShatter(c: Canvas, sh: Shatter, ds: Float) {
        val drag = (1f - 1.2f * ds).coerceAtLeast(0f)
        for (q in 0 until sh.n) {
            val o = q * 6
            val life = sh.life[q]
            if (sh.age >= life) {
                for (v in 0 until 6) sh.out[o + v] = 0f     // segitiga kosong
                continue
            }
            sh.vx[q] *= drag
            sh.vy[q] *= drag
            sh.cx[q] += sh.vx[q] * ds
            sh.cy[q] += sh.vy[q] * ds
            sh.ang[q] += sh.om[q] * ds
            val p = 1f - sh.age / life
            val s = p.pow(0.6f)                              // mengecil sampai lenyap
            val ca = cos(sh.ang[q]) * s
            val sa = sin(sh.ang[q]) * s
            for (v in 0..2) {
                val rx = sh.rel[o + v * 2]
                val ry = sh.rel[o + v * 2 + 1]
                sh.out[o + v * 2] = sh.cx[q] + rx * ca - ry * sa
                sh.out[o + v * 2 + 1] = sh.cy[q] + rx * sa + ry * ca
            }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, sh.n * 6, sh.out, 0,
            if (sh.bmp != null) sh.tex else null, 0, null, 0, null, 0, 0, sh.paint)
    }

    /** Kartu polos saat gambar belum tersedia. */
    private fun drawPlaceholder(c: Canvas, front: Boolean, a: Float) {
        val w = dst.width()
        val h = dst.height()
        if (front) {
            fill.color = withAlpha(0xFFC9A66B.toInt(), a); c.drawRect(dst, fill)
            fill.color = withAlpha(0xFF2B2F4A.toInt(), a)
            c.drawRect(dst.left + w * 0.09f, dst.top + h * 0.20f, dst.right - w * 0.09f, dst.top + h * 0.72f, fill)
            fill.color = withAlpha(0xFFE9D6A6.toInt(), a)
            c.drawRect(dst.left + w * 0.07f, dst.top + h * 0.75f, dst.right - w * 0.07f, dst.bottom - h * 0.05f, fill)
        } else {
            fill.color = withAlpha(0xFF4A2A14.toInt(), a); c.drawRect(dst, fill)
            fill.color = withAlpha(0xFF8E3B22.toInt(), a)
            rect2.set(dst.left + w * 0.12f, dst.top + h * 0.10f, dst.right - w * 0.12f, dst.bottom - h * 0.10f)
            c.drawOval(rect2, fill)
            fill.color = withAlpha(0xFF1B1B3A.toInt(), a)
            c.drawCircle(dst.centerX(), dst.centerY(), w * 0.2f, fill)
        }
    }
}

