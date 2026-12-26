package com.ian.touchtrail

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer

/**
 * Lagu Robin (res/raw/robin.mp3): berbunyi selama layar ditekan, jeda saat dilepas, lalu lanjut dari
 * posisi terakhir pada tekan berikutnya. Beberapa jari sekaligus tetap satu lagu.
 * Hanya dipanggil dari thread utama.
 */
object RobinSong {
    private var app: Context? = null
    private var player: MediaPlayer? = null
    private val holders = HashSet<Any>()

    fun init(c: Context) { app = c.applicationContext }

    fun press(who: Any) {
        val volume = RobinAssets.soundVolume()
        if (volume <= 0f) return
        holders.add(who)
        val p = player ?: create() ?: return
        try { p.setVolume(volume, volume); if (!p.isPlaying) p.start() } catch (_: Exception) { drop() }
    }

    fun release(who: Any) {
        if (!holders.remove(who) || holders.isNotEmpty()) return
        try { player?.let { if (it.isPlaying) it.pause() } } catch (_: Exception) { drop() }
    }

    private fun create(): MediaPlayer? {
        val c = app ?: return null
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        return try {
            MediaPlayer.create(c, R.raw.robin, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE)
                ?.also { it.isLooping = true; player = it }
        } catch (_: Exception) { null }
    }

    private fun drop() {
        try { player?.release() } catch (_: Exception) { }
        player = null
    }
}
