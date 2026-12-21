package com.ian.touchtrail

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * Glow lembut dan sedikit partikel di belakang kartu [YugiohTrail], warnanya mengikuti `attribute` kartu
 * (Spell dan Trap mengikuti `frameType`).
 */
class YugiohAura(private val d: Float) {
    companion object {
        const val NONE = 0
        private val NAMES = arrayOf("", "DARK", "LIGHT", "EARTH", "WATER", "FIRE", "WIND", "DIVINE", "SPELL", "TRAP")
        private val GLOW = intArrayOf(0, 0x8E3DFF, 0xFFF3A0, 0xC98A3D, 0x2E9BFF, 0xFF5A1F, 0x4DFF9E, 0xFFC928, 0x18C9A8, 0xE83E9C)
        private val DOT = intArrayOf(0, 0xB060FF, 0xFFFBE0, 0xD2A064, 0x8FD6FF, 0xFF9A2E, 0xB8FFD8, 0xFFE066, 0x6CFFDC, 0xFF80C8)
        private const val COUNT = 5              // jumlah partikel per kartu
        private const val STRENGTH = 0.75f       // kepekatan glow: kecilkan bila masih terlalu terang

        fun elementOf(name: String): Int = max(NONE, NAMES.indexOf(name.trim().uppercase()))
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()

    /** Glow radius 1 per elemen; digambar dengan skala kanvas. */
    private val glows = Array(NAMES.size) { e ->
        val rgb = GLOW[e]
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(0f, 0f, 1f,
                intArrayOf((0xB0 shl 24) or rgb, (0x70 shl 24) or rgb, rgb),     // warna terakhir: alpha 0
                floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
        }
    }

    /**
     * Gambar glow di belakang kartu berpusat ([x], [y]) berukuran [w] x [h].
     * [rot] = putaran kartu (derajat), [squeeze] = lebar tampak saat flip (0..1), [a] = kepekatan.
     */
    fun draw(c: Canvas, elem: Int, x: Float, y: Float, w: Float, h: Float, rot: Float, squeeze: Float,
             age: Float, seed: Float, a: Float) {
        if (elem <= NONE || elem >= NAMES.size || a <= 0.01f) return
        val pulse = 1f + 0.04f * sin(age * 3f + seed * 6.2831855f)     // denyut halus
        c.save()
        c.translate(x, y)
        c.rotate(rot)
        c.scale(w * 0.86f * (0.55f + 0.45f * squeeze) * pulse, h * 0.73f * pulse)
        val glow = glows[elem]
        glow.alpha = (255f * a * STRENGTH).toInt().coerceIn(0, 255)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restore()

        // partikel tegak terhadap layar, supaya api tetap naik dan air tetap jatuh walau kartu berputar
        c.save()
        c.translate(x, y)
        particles(c, elem, w * 0.68f, h * 0.6f, age, seed, a)
        c.restore()
    }

    private fun frac(v: Float): Float = v - floor(v)
    /** Angka acak tetap 0..1 untuk partikel ke-[i]. */
    private fun rand(seed: Float, i: Int): Float = frac(sin(seed * 91.7f + i * 12.9898f) * 43758.547f)

    // ───── bentuk dasar partikel (radius 1, dibuat sekali) ─────

    /** Kerlip bintang empat ujung dengan sisi melengkung ke dalam. */
    private val sparkle = Path().apply {
        moveTo(0f, -1f)
        quadTo(0.11f, -0.11f, 1f, 0f); quadTo(0.11f, 0.11f, 0f, 1f)
        quadTo(-0.11f, 0.11f, -1f, 0f); quadTo(-0.11f, -0.11f, 0f, -1f)
        close()
    }
    /** Bintang lima sudut. */
    private val star = Path().apply {
        for (v in 0 until 10) {
            val t = -1.5707964f + v * 0.62831855f
            val r = if (v % 2 == 0) 1f else 0.44f
            if (v == 0) moveTo(cos(t) * r, sin(t) * r) else lineTo(cos(t) * r, sin(t) * r)
        }
        close()
    }
    /** Lidah api dengan ujung meliuk. */
    private val flame = Path().apply {
        moveTo(0.15f, -1.7f)
        cubicTo(0.05f, -0.9f, 0.95f, -0.5f, 0.8f, 0.25f)
        cubicTo(0.7f, 0.85f, 0.3f, 1f, 0f, 1f)
        cubicTo(-0.5f, 1f, -0.85f, 0.65f, -0.8f, 0.15f)
        cubicTo(-0.75f, -0.3f, -0.4f, -0.4f, -0.4f, -0.85f)
        cubicTo(-0.15f, -0.65f, -0.05f, -0.4f, 0f, -0.25f)
        cubicTo(0.25f, -0.7f, 0f, -1.2f, 0.15f, -1.7f)
        close()
    }
    /** Tetes air. */
    private val drop = Path().apply {
        moveTo(0f, -1.5f)
        cubicTo(0.25f, -0.85f, 0.85f, -0.35f, 0.85f, 0.2f)
        cubicTo(0.85f, 0.7f, 0.47f, 1.05f, 0f, 1.05f)
        cubicTo(-0.47f, 1.05f, -0.85f, 0.7f, -0.85f, 0.2f)
        cubicTo(-0.85f, -0.35f, -0.25f, -0.85f, 0f, -1.5f)
        close()
    }
    /** Daun runcing. */
    private val leaf = Path().apply {
        moveTo(-1f, 0f); quadTo(0f, -0.8f, 1f, 0f); quadTo(0f, 0.8f, -1f, 0f); close()
    }
    /** Hembusan angin: pita melengkung yang meruncing di kedua ujung. */
    private val gust = Path().apply {
        moveTo(-1.8f, 0.25f)
        cubicTo(-0.8f, -0.75f, 0.8f, -0.85f, 1.8f, 0.1f)
        cubicTo(0.7f, -0.4f, -0.7f, -0.35f, -1.8f, 0.25f)
        close()
    }
    /** Bongkah batu, sisi terang, dan sisi gelap. */
    private val rock = polygon(-1f, -0.2f, -0.45f, -0.9f, 0.5f, -0.8f, 1f, -0.05f, 0.6f, 0.75f, -0.4f, 0.85f)
    private val rockLit = polygon(-1f, -0.2f, -0.45f, -0.9f, 0.5f, -0.8f, 0.1f, -0.2f)
    private val rockShade = polygon(1f, -0.05f, 0.6f, 0.75f, -0.4f, 0.85f, 0.1f, -0.2f)

    private fun polygon(vararg p: Float) = Path().apply {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        close()
    }

    private fun argb(a: Float, rgb: Int): Int = ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (rgb and 0xFFFFFF)

    /** Gambar [shape] di ([x], [y]) dengan radius [size] dan putaran [rot] derajat. */
    private fun shape(c: Canvas, shape: Path, x: Float, y: Float, size: Float, rot: Float, color: Int) {
        c.save()
        c.translate(x, y)
        c.rotate(rot)
        c.scale(size, size)
        fill.color = color
        c.drawPath(shape, fill)
        c.restore()
    }

    /** Pendar kecil di sekitar satu partikel. */
    private fun halo(c: Canvas, elem: Int, x: Float, y: Float, r: Float, a: Float) {
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        val p = glows[elem]
        p.alpha = (255f * a).toInt().coerceIn(0, 255)
        c.drawCircle(0f, 0f, 1f, p)
        c.restore()
    }

    /** Petir bercabang dari ([x], [y]) ke arah [ang]; bentuknya ditentukan [key]. */
    private fun bolt(c: Canvas, x: Float, y: Float, ang: Float, len: Float, seed: Float, key: Int, color: Int, a: Float) {
        val ux = cos(ang); val uy = sin(ang)
        path.reset()
        path.moveTo(x, y)
        var bx = x; var by = y
        for (v in 1..5) {
            val along = len * v / 5f
            val off = (rand(seed, key + v) - 0.5f) * len * 0.45f
            val nx = x + ux * along - uy * off
            val ny = y + uy * along + ux * off
            path.lineTo(nx, ny)
            if (v == 2) { bx = nx; by = ny }
        }
        // cabang
        val side = if (rand(seed, key + 9) > 0.5f) 0.8f else -0.8f
        path.moveTo(bx, by)
        path.lineTo(bx + cos(ang + side) * len * 0.22f, by + sin(ang + side) * len * 0.22f)
        path.lineTo(bx + cos(ang + side * 0.4f) * len * 0.45f, by + sin(ang + side * 0.4f) * len * 0.45f)

        line.color = argb(0.4f * a, color); line.strokeWidth = 3.6f * d
        c.drawPath(path, line)
        line.color = argb(a, 0xFFFFFF); line.strokeWidth = 1f * d
        c.drawPath(path, line)
    }

    /** Sedikit partikel per kartu. Posisinya dihitung dari umur kartu, tidak ada yang disimpan per frame. */
    private fun particles(c: Canvas, elem: Int, rx: Float, ry: Float, age: Float, seed: Float, a: Float) {
        val rgb = DOT[elem]
        for (i in 0 until COUNT) {
            val r1 = rand(seed, i)
            val r2 = rand(seed, i + 20)
            val p = frac(age * (0.5f + 0.3f * r1) + r2)              // siklus hidup 0..1
            val fade = a * sin(p * 3.14159f).coerceAtLeast(0f)
            val t = r1 * 6.2831855f + age * 1.6f                     // sudut orbit
            val side = if (i % 2 == 0) 1f else -1f
            val sideX = side * rx * (0.85f + 0.3f * r2)
            val size = (3.6f + 2.4f * r2) * d
            when (elem) {
                6 -> {                                               // WIND: hembusan dan daun
                    val x = cos(t) * rx * 1.1f
                    val y = sin(t) * ry * 0.45f + (r2 - 0.5f) * ry * 1.4f
                    val dir = if (sin(t) > 0f) 180f else 0f
                    shape(c, gust, x, y, size * 1.7f, dir + cos(t) * 20f, argb(0.75f * a, rgb))
                    if (i % 2 == 0) {
                        val lx = cos(t - 0.7f) * rx * 1.15f
                        val ly = y + sin(age * 5f + i) * 4f * d
                        shape(c, leaf, lx, ly, size, t * 140f, argb(a, 0x6FD66F))
                        line.color = argb(0.8f * a, 0x2E8B45); line.strokeWidth = 0.6f * d
                        val cr = cos(t * 2.443f) * size; val sr = sin(t * 2.443f) * size
                        c.drawLine(lx - cr, ly - sr, lx + cr, ly + sr, line)
                    }
                }
                5 -> {                                               // FIRE: lidah api tiga lapis
                    val x = sideX + sin(age * 7f + i) * 2.5f * d
                    val y = ry * (0.85f - 1.6f * p)
                    val s1 = size * 1.25f * (1f - 0.55f * p)
                    val lean = sin(age * 9f + i * 2f) * 12f
                    halo(c, elem, x, y, s1 * 2.2f, 0.7f * fade)
                    shape(c, flame, x, y, s1, lean, argb(0.95f * fade, 0xF0421C))
                    shape(c, flame, x, y + s1 * 0.25f, s1 * 0.68f, lean, argb(fade, 0xFF9A1F))
                    shape(c, flame, x, y + s1 * 0.45f, s1 * 0.36f, lean, argb(fade, 0xFFF3A0))
                    // bara kecil yang lepas
                    fill.color = argb(fade, 0xFFD25A)
                    c.drawCircle(x + side * 5f * d * p, y - s1 * 2.4f, 0.9f * d, fill)
                }
                4 -> {                                               // WATER: tetes air berkilau
                    val x = sideX + sin(age * 3f + i) * 3f * d
                    val y = ry * (-0.9f + 1.8f * p * (0.4f + 0.6f * p))      // jatuh, makin lama makin cepat
                    val tilt = sin(age * 3f + i) * 14f
                    shape(c, drop, x, y, size, tilt, argb(0.75f * fade, 0x2E9BFF))
                    shape(c, drop, x, y + size * 0.15f, size * 0.66f, tilt, argb(0.7f * fade, rgb))
                    shape(c, leaf, x - size * 0.3f, y - size * 0.05f, size * 0.36f, -60f, argb(fade, 0xFFFFFF))
                    fill.color = argb(0.8f * fade, 0xD8F4FF)
                    c.drawCircle(x + side * size * 1.1f, y - size * 1.6f, size * 0.2f, fill)
                }
                3 -> {                                               // EARTH: batu bersisi terang dan gelap
                    val x = cos(t * 0.6f) * rx * 1.08f
                    val y = sin(t * 0.6f) * ry * 0.95f
                    val rot = t * 60f
                    shape(c, rock, x, y, size, rot, argb(a, 0x9A6B3C))
                    shape(c, rockLit, x, y, size, rot, argb(a, 0xD9AE74))
                    shape(c, rockShade, x, y, size, rot, argb(a, 0x5E3D22))
                    for (j in 1..2) shape(c, rock, x - cos(t * 0.6f + j) * size * 1.6f,
                        y + size * 0.7f * j, size * 0.22f, rot * j, argb(0.8f * a, rgb))
                }
                1 -> {                                               // DARK: gumpalan asap berekor
                    for (j in 3 downTo 0) {
                        val q = p - j * 0.05f
                        val k = 1.35f - 0.55f * q
                        val x = cos(t + q * 2.6f) * rx * k
                        val y = sin(t + q * 2.6f) * ry * k
                        halo(c, elem, x, y, size * (1.9f - 0.3f * j), fade * (1f - 0.22f * j))
                        if (j == 0) shape(c, sparkle, x, y, size * 0.8f, t * 90f, argb(fade, 0xE6C8FF))
                    }
                }
                8 -> {                                               // SPELL: heksagram rune
                    val x = cos(t) * rx * 1.08f
                    val y = sin(t) * ry * 0.95f
                    halo(c, elem, x, y, size * 2f, 0.8f * a)
                    line.color = argb(a, rgb); line.strokeWidth = 0.9f * d
                    for (tri in 0..1) {
                        path.reset()
                        for (v in 0..2) {
                            val u = age * 2f + v * 2.0943952f + tri * 1.0471976f
                            if (v == 0) path.moveTo(x + cos(u) * size, y + sin(u) * size)
                            else path.lineTo(x + cos(u) * size, y + sin(u) * size)
                        }
                        path.close()
                        c.drawPath(path, line)
                    }
                    shape(c, sparkle, x, y, size * 0.55f, 0f, argb(a, 0xFFFFFF))
                }
                9 -> {                                               // TRAP: petir bercabang yang berkedip
                    val step = (age * 12f).toInt()
                    if (rand(seed, step + i * 31) > 0.3f) {
                        val ang = i * 6.2831855f / COUNT + r1 + (rand(seed, step + i) - 0.5f) * 0.5f
                        val x = cos(ang) * rx * 0.75f
                        val y = sin(ang) * ry * 0.75f
                        halo(c, elem, x, y, size * 1.8f, 0.8f * a)
                        bolt(c, x, y, ang, size * 4f, seed, step * 13 + i * 101, rgb, a)
                    }
                }
                else -> {                                            // LIGHT: kerlip; DIVINE: bintang lima sudut
                    val x = sideX
                    val y = (r1 * 2f - 1f) * ry - p * 8f * d
                    val s2 = size * 1.7f * sin(p * 3.14159f).coerceAtLeast(0f)
                    halo(c, elem, x, y, s2 * 1.5f, 0.85f * fade)
                    if (elem == 7) {
                        shape(c, star, x, y, s2 * 0.8f, age * 60f + i * 30f, argb(fade, rgb))
                        shape(c, star, x, y, s2 * 0.4f, age * 60f + i * 30f, argb(fade, 0xFFFFFF))
                    } else {
                        shape(c, sparkle, x, y, s2, 0f, argb(fade, rgb))
                        shape(c, sparkle, x, y, s2 * 0.55f, 45f, argb(fade, 0xFFFFFF))
                    }
                }
            }
        }
    }
}
