package com.ian.touchtrail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.SoundPool

/**
 * Aset untuk [PaimonTrail]: tiga tekstur partikel (titik, garis penghubung, kilau bintang) yang digambar
 * lewat kode (tanpa file gambar) sebagai topeng alfa putih, dan suara yang diputar saat jari dilepas.
 * Dipanggil sekali dari [TapApp.onCreate].
 */
object PaimonAssets {
    @Volatile var dot: Bitmap? = null; private set
    @Volatile var line: Bitmap? = null; private set
    @Volatile var sparkle: Bitmap? = null; private set

    /** Volume suara lepas jari (0..1); 0.4 = 60% lebih pelan dari volume penuh. */
    private const val VOLUME = 0.4f

    /** Suara "ehe" saat jari lepas; diatur dari pengaturan Touch Trail (bawaan mati). */
    @Volatile var soundOn = false

    private var pool: SoundPool? = null
    private var soundId = 0
    private var loaded = false
    private var streamId = 0

    fun init(ctx: Context) {
        if (pool != null) return
        val app = ctx.applicationContext
        dot = makeDot()
        line = makeLine()
        sparkle = makeSparkle()

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val sp = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attrs).build()
        sp.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
        soundId = sp.load(app, R.raw.ehe, 1)
        pool = sp
    }

    /** Putar suara pelepasan jari; suara sebelumnya dihentikan supaya tidak bertumpuk. */
    fun playRelease() {
        if (!soundOn) return
        val sp = pool ?: return
        if (!loaded) return
        if (streamId != 0) sp.stop(streamId)
        streamId = sp.play(soundId, VOLUME, VOLUME, 1, 0, 1f)
    }

    private val clear = Color.argb(0, 255, 255, 255)

    /** Titik: cakram padat (diameter 27% lebar) dengan tepi lembut dan halo samar. */
    private fun makeDot(): Bitmap {
        val n = 128
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val h = n / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            h, h, h,
            intArrayOf(Color.argb(235, 255, 255, 255), Color.argb(235, 255, 255, 255),
                Color.argb(40, 255, 255, 255), clear),
            floatArrayOf(0f, 0.25f, 0.34f, 1f), Shader.TileMode.CLAMP
        )
        Canvas(bmp).drawRect(0f, 0f, n.toFloat(), n.toFloat(), p)
        return bmp
    }

    /** Garis: pita horizontal dengan inti terang tipis di tengah dan pendar ke atas-bawah. */
    private fun makeLine(): Bitmap {
        val w = 256
        val hgt = 128
        val bmp = Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, hgt.toFloat(),
            intArrayOf(clear, Color.argb(70, 255, 255, 255), Color.argb(255, 255, 255, 255),
                Color.argb(255, 255, 255, 255), Color.argb(70, 255, 255, 255), clear),
            floatArrayOf(0f, 0.3f, 0.46f, 0.54f, 0.7f, 1f), Shader.TileMode.CLAMP
        )
        Canvas(bmp).drawRect(0f, 0f, w.toFloat(), hgt.toFloat(), p)
        return bmp
    }

    /** Kilau: bintang 4 sudut ramping yang memudar ke ujung, dengan titik terang di tengah. */
    private fun makeSparkle(): Bitmap {
        val n = 256
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val h = n / 2f
        val arm = h * 0.8f
        val k = h * 0.035f
        val star = Path().apply {
            moveTo(h, h - arm)
            quadTo(h + k, h - k, h + arm, h)
            quadTo(h + k, h + k, h, h + arm)
            quadTo(h - k, h + k, h - arm, h)
            quadTo(h - k, h - k, h, h - arm)
            close()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            h, h, arm,
            intArrayOf(Color.argb(255, 255, 255, 255), Color.argb(150, 255, 255, 255), clear),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )
        c.drawPath(star, p)
        val g = Paint(Paint.ANTI_ALIAS_FLAG)
        g.shader = RadialGradient(
            h, h, h * 0.22f,
            intArrayOf(Color.argb(255, 255, 255, 255), clear), null, Shader.TileMode.CLAMP
        )
        c.drawCircle(h, h, h * 0.22f, g)
        return bmp
    }
}
