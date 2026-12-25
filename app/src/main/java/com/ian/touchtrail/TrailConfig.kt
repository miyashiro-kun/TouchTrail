package com.ian.touchtrail

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Kustomisasi satu jenis jejak. Semua nilai 1.0 / 0 = bawaan.
 *
 * - [size]   : skala ukuran/ketebalan seluruh efek (partikel, garis, jarak).
 * - [length] : skala panjang/umur jejak. 2.0 = efek bertahan dua kali lebih lama (dan bergerak lebih pelan).
 * - [fade]   : kecepatan memudar setelah jari diangkat. 2.0 = hilang dua kali lebih cepat.
 * - [hue]    : putaran warna 0..359 derajat; 0 = warna asli.
 * - [aura]   : glow dan partikel atribut pada Yu-Gi-Oh! Card Trail.
 * - [clock], [bros], [wing] : ukuran jam, bros, dan sayap pada Firefly.
 */
data class TrailConfig(
    val size: Float = 1f,
    val length: Float = 1f,
    val fade: Float = 1f,
    val hue: Int = 0,
    val aura: Boolean = true,
    val amount: Float = 1f,       // jumlah partikel (Robin, Ji Xuan)
    val speed: Float = 1f,        // kecepatan kepakan (Ji Xuan)
    val clock: Float = 1f,        // ukuran jam (Firefly)
    val bros: Float = 1f,         // ukuran bros saat ketuk (Firefly)
    val wing: Float = 1f          // ukuran sayap (Firefly)
) {
    val isDefault: Boolean get() = this == DEFAULT

    fun encode(): String = String.format(Locale.US, "%.2f,%.2f,%.2f,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f", size, length, fade, hue, if (aura) 1 else 0, amount, speed, clock, bros, wing)

    /** Filter warna pemutar hue; null bila warna bawaan. Dibuat sekali per konfigurasi. */
    val colorFilter: ColorMatrixColorFilter? by lazy {
        if (hue % 360 == 0) null else ColorMatrixColorFilter(ColorMatrix(hueMatrix(hue.toFloat())))
    }

    companion object {
        val DEFAULT = TrailConfig()
        const val MIN = 0.5f
        const val MAX = 2f

        fun decode(s: String?): TrailConfig {
            if (s.isNullOrBlank()) return DEFAULT
            return try {
                val p = s.split(',')
                TrailConfig(
                    p[0].toFloat().coerceIn(MIN, MAX),
                    p[1].toFloat().coerceIn(MIN, MAX),
                    p[2].toFloat().coerceIn(MIN, MAX),
                    (p[3].toInt() % 360 + 360) % 360,
                    p.getOrNull(4) != "0",         // simpanan lama (4 nilai) = aura menyala
                    p.getOrNull(5)?.toFloat()?.coerceIn(0.25f, MAX) ?: 1f,
                    p.getOrNull(6)?.toFloat()?.coerceIn(0.25f, MAX) ?: 1f,
                    p.getOrNull(7)?.toFloat()?.coerceIn(MIN, MAX) ?: 1f,
                    p.getOrNull(8)?.toFloat()?.coerceIn(MIN, MAX) ?: 1f,
                    p.getOrNull(9)?.toFloat()?.coerceIn(MIN, MAX) ?: 1f
                )
            } catch (_: Exception) { DEFAULT }
        }

        /** Matriks putar hue standar (luminans tetap), 4x5 untuk ColorMatrix. */
        private fun hueMatrix(deg: Float): FloatArray {
            val r = Math.toRadians(deg.toDouble())
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            return floatArrayOf(
                0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
                0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
                0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        }
    }
}
