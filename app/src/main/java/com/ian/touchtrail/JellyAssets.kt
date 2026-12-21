package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Aset untuk [JellyfishTrail]: lima sprite ubur-ubur (satu per sudut renang) dan geometrinya.
 *
 * Tiap sprite digambar lewat jaring (mesh) supaya bisa dibengkokkan: lonceng menyempit saat berkontraksi dan
 * tentakel meliuk seperti gelombang. Karena itu tiap sprite perlu tahu di mana pusat lonceng, ke arah mana ia
 * berenang, sampai mana loncengnya, dan sampai mana ujung tentakelnya. Semua nilai ini diukur dari kanal alfa
 * gambar (sumbu renang = arah dari tentakel ke lonceng).
 *
 * Nama file mengikuti sudut renangnya (derajat matematika, 0 = kanan, berlawanan jarum jam):
 * jelly_0d, jelly_70d, jelly_120d_small, jelly_170d, jelly_190d.
 */
object JellyAssets {
    const val GX = 14
    const val GY = 14
    const val VERTS = (GX + 1) * (GY + 1)

    class Sprite(
        val res: Int,
        /** Arah renang pada koordinat gambar (y ke bawah), radian. */
        val psi: Float,
        /** Pusat lonceng, dalam piksel sprite. */
        val cx: Float, val cy: Float,
        /** Jarak pusat lonceng ke puncak lonceng (positif) dan ke ujung tentakel (negatif), sepanjang sumbu renang. */
        val front: Float, val tail: Float,
        /** Lebar lonceng (piksel sprite). */
        val bellW: Float,
        /** Warna pendar di belakang sprite (RGB). */
        val glow: Int,
        /** Pengali ukuran (ubur-ubur kecil lebih kecil dari yang besar). */
        val sizeMul: Float,
        /** Bobot saat memilih sprite. */
        val weight: Float
    ) {
        @Volatile var bmp: Bitmap? = null

        val hx = cos(psi); val hy = sin(psi)          // sumbu renang
        val nx = -hy; val ny = hx                     // sumbu tegak lurus

        // Nilai tetap per titik jaring, dihitung sekali ketika bitmap sudah dimuat.
        val va = FloatArray(VERTS)      // posisi sepanjang sumbu renang (relatif pusat lonceng)
        val vp = FloatArray(VERTS)      // posisi tegak lurus sumbu
        val vt = FloatArray(VERTS)      // kedalaman zona tentakel: 0 (pangkal) .. 1 (ujung)
        val vt12 = FloatArray(VERTS)    // vt^1.2
        val vt16 = FloatArray(VERTS)    // vt^1.6
        val vrim = FloatArray(VERTS)    // bobot tepi lonceng: 1 di tepi bawah, 0 di puncak

        fun prepare(b: Bitmap) {
            val w = b.width.toFloat()
            val h = b.height.toFloat()
            val s = -front                               // batas lonceng / tentakel
            for (j in 0..GY) for (i in 0..GX) {
                val k = j * (GX + 1) + i
                val rx = i * w / GX - cx
                val ry = j * h / GY - cy
                val a = rx * hx + ry * hy
                val p = rx * nx + ry * ny
                va[k] = a; vp[k] = p
                if (a < s) {
                    val t = ((s - a) / (s - tail)).coerceIn(0f, 1f)
                    vt[k] = t; vt12[k] = t.pow(1.2f); vt16[k] = t.pow(1.6f)
                    vrim[k] = (1f - (s - a) / (0.8f * front)).coerceIn(0f, 1f)
                } else {
                    vt[k] = 0f; vt12[k] = 0f; vt16[k] = 0f
                    vrim[k] = ((front - a) / (2f * front)).coerceIn(0f, 1f).pow(0.8f)
                }
            }
            bmp = b
        }
    }

    @Volatile var sprites: List<Sprite> = emptyList(); private set

    fun init(ctx: Context) {
        if (sprites.isNotEmpty()) return
        val res = ctx.applicationContext.resources
        val list = listOf(
            Sprite(R.drawable.jelly_0d, 0.0000f, 307.4f, 148.8f, 107.6f, -306.4f, 218.0f, 0xFF3D7BFF.toInt(), 1.00f, 1.0f),
            Sprite(R.drawable.jelly_170d, -2.9671f, 109.4f, 180.5f, 106.1f, -301.9f, 208.5f, 0xFF2FA8FF.toInt(), 1.00f, 1.0f),
            Sprite(R.drawable.jelly_190d, -3.3161f, 108.4f, 204.4f, 106.0f, -301.7f, 214.0f, 0xFF2F8CFF.toInt(), 1.00f, 1.0f),
            Sprite(R.drawable.jelly_70d, -1.2217f, 212.1f, 125.1f, 119.6f, -340.3f, 238.4f, 0xFF6FE3FF.toInt(), 1.05f, 1.0f),
            Sprite(R.drawable.jelly_120d_small, -2.0944f, 81.0f, 91.7f, 85.3f, -242.7f, 124.2f, 0xFF9FB4FF.toInt(), 0.62f, 0.55f)
        )
        val ok = ArrayList<Sprite>()
        val opts = BitmapFactory.Options().apply { inScaled = false }
        for (sp in list) {
            val b = try { BitmapFactory.decodeResource(res, sp.res, opts) } catch (_: Throwable) { null } ?: continue
            sp.prepare(b)
            ok.add(sp)
        }
        sprites = ok
    }
}
