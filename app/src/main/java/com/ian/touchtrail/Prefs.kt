package com.ian.touchtrail

import android.content.Context

/** Semua pengaturan Touch Trail. Kustomisasi (ukuran, panjang, pudar, warna) disimpan terpisah per jejak. */
object Prefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("taptrail", Context.MODE_PRIVATE)

    fun trail(c: Context): SpecialTrail = SpecialTrail.fromId(sp(c).getString("trail", null))
    fun setTrail(c: Context, t: SpecialTrail) { sp(c).edit().putString("trail", t.id).apply() }

    /** Sumber jejak aktif: true = Geez Trail (tab Geez Trail), false = Special Trail (tab Trail). */
    fun useGeez(c: Context) = sp(c).getBoolean("use_geez", false)
    fun setUseGeez(c: Context, v: Boolean) { sp(c).edit().putBoolean("use_geez", v).apply() }

    fun geez(c: Context): GeezTrail = GeezTrail.fromId(sp(c).getString("geez", null))
    fun setGeez(c: Context, t: GeezTrail) { sp(c).edit().putString("geez", t.id).apply() }

    /** Trail untuk jari ke-2 dan seterusnya; jari pertama memakai [geez]. */
    fun geezExtra(c: Context): List<GeezTrail> =
        sp(c).getString("geez_extra", "")!!.split(',').filter { it.isNotEmpty() }.map { GeezTrail.fromId(it) }
    fun setGeezExtra(c: Context, l: List<GeezTrail>) { sp(c).edit().putString("geez_extra", l.joinToString(",") { it.id }).apply() }

    /** Satu pengaturan (hue, panjang, pudar) dipakai bersama oleh semua Geez Trail. */
    fun geezConfig(c: Context): TrailConfig = TrailConfig.decode(sp(c).getString("cfg_geez_all", null))
    fun setGeezConfig(c: Context, cfg: TrailConfig) { sp(c).edit().putString("cfg_geez_all", cfg.encode()).apply() }

    fun config(c: Context, t: SpecialTrail): TrailConfig = TrailConfig.decode(sp(c).getString("cfg_" + t.id, null))
    fun setConfig(c: Context, t: SpecialTrail, cfg: TrailConfig) { sp(c).edit().putString("cfg_" + t.id, cfg.encode()).apply() }

    /** Matikan lingkaran Show taps bawaan Android selama Touch Trail aktif. */
    fun hideTaps(c: Context) = sp(c).getBoolean("hide_taps", true)
    fun setHideTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("hide_taps", v).apply() }

    /** Nyalakan lagi Show taps bawaan saat Touch Trail dimatikan (hanya bila tadi kami yang mematikannya). */
    fun restoreTaps(c: Context) = sp(c).getBoolean("restore_taps", true)
    fun setRestoreTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("restore_taps", v).apply() }

    /** Trail pekat penuh: longgarkan batas opasitas overlay Android 12+. Bawaan mati. */
    fun solid(c: Context) = sp(c).getBoolean("solid", false)
    fun setSolid(c: Context, v: Boolean) { sp(c).edit().putBoolean("solid", v).apply() }

    /** Nilai sistem sebelum kami ubah ("null" = belum diset); null = tidak sedang kami ubah. */
    fun opacityOrig(c: Context): String? = sp(c).getString("opacity_orig", null)
    fun setOpacityOrig(c: Context, v: String?) { sp(c).edit().putString("opacity_orig", v).apply() }

    /** Suara \"ehe\" milik Paimon Trail. Bawaan mati karena akan berbunyi di semua aplikasi. */
    fun sound(c: Context) = sp(c).getBoolean("sound", false)
    fun setSound(c: Context, v: Boolean) { sp(c).edit().putBoolean("sound", v).apply() }

    /** Equalizer Trail mengikuti musik yang sedang diputar. Butuh izin RECORD_AUDIO. */
    fun musicEq(c: Context) = sp(c).getBoolean("music_eq", false)
    fun setMusicEq(c: Context, v: Boolean) { sp(c).edit().putBoolean("music_eq", v).apply() }

    /** Piano Robin saat ketuk dan lagu saat tahan, serta volumenya (0..1). */
    fun robinSound(c: Context) = sp(c).getBoolean("robin_sound", true)
    fun setRobinSound(c: Context, v: Boolean) { sp(c).edit().putBoolean("robin_sound", v).apply() }
    fun robinVolume(c: Context) = sp(c).getFloat("robin_volume", 1f)
    fun setRobinVolume(c: Context, v: Float) { sp(c).edit().putFloat("robin_volume", v).apply() }

    /** true selama pengguna ingin trail menyala; dipakai untuk menghidupkan lagi setelah proses dimatikan sistem. */
    fun keepOn(c: Context) = sp(c).getBoolean("keep_on", false)
    fun setKeepOn(c: Context, v: Boolean) { sp(c).edit().putBoolean("keep_on", v).apply() }

    /** true bila layanan aksesibilitas kami yang menyalakan. */
    fun weEnabledA11y(c: Context) = sp(c).getBoolean("we_enabled_a11y", false)
    fun setWeEnabledA11y(c: Context, v: Boolean) { sp(c).edit().putBoolean("we_enabled_a11y", v).apply() }

    /** true bila Show taps bawaan tadi menyala lalu kami matikan (supaya bisa dikembalikan). */
    fun weDisabledTaps(c: Context) = sp(c).getBoolean("we_disabled_taps", false)
    fun setWeDisabledTaps(c: Context, v: Boolean) { sp(c).edit().putBoolean("we_disabled_taps", v).apply() }
}
