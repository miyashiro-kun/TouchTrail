package com.ian.touchtrail

import android.content.Context

/** Semua pengaturan Touch Trail. Kustomisasi (ukuran, panjang, pudar, warna) disimpan terpisah per jejak. */
object Prefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("taptrail", Context.MODE_PRIVATE)

    fun trail(c: Context): SpecialTrail = SpecialTrail.fromId(sp(c).getString("trail", null))
    fun setTrail(c: Context, t: SpecialTrail) { sp(c).edit().putString("trail", t.id).apply() }

    fun config(c: Context, t: SpecialTrail): TrailConfig = TrailConfig.decode(sp(c).getString("cfg_" + t.id, null))
    fun setConfig(c: Context, t: SpecialTrail, cfg: TrailConfig) { sp(c).edit().putString("cfg_" + t.id, cfg.encode()).apply() }

    /** Matikan lingkaran Show taps bawaan Android selama Touch Trail aktif. */
    fun hideTaps(c: Context) = sp(c).getBoolean("hide_taps", true)
    fun setHideTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("hide_taps", v).apply() }

    /** Nyalakan lagi Show taps bawaan saat Touch Trail dimatikan (hanya bila tadi kami yang mematikannya). */
    fun restoreTaps(c: Context) = sp(c).getBoolean("restore_taps", true)
    fun setRestoreTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("restore_taps", v).apply() }

    /** Suara \"ehe\" milik Paimon Trail. Bawaan mati karena akan berbunyi di semua aplikasi. */
    fun sound(c: Context) = sp(c).getBoolean("sound", false)
    fun setSound(c: Context, v: Boolean) { sp(c).edit().putBoolean("sound", v).apply() }

    /** true bila Show taps bawaan tadi menyala lalu kami matikan (supaya bisa dikembalikan). */
    fun weDisabledTaps(c: Context) = sp(c).getBoolean("we_disabled_taps", false)
    fun setWeDisabledTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("we_disabled_taps", v).apply() }
}
