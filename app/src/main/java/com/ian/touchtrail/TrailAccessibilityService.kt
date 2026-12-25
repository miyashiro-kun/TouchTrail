package com.ian.touchtrail

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Hanya dipakai untuk memasang overlay TYPE_ACCESSIBILITY_OVERLAY: jendela ini berada di atas SystemUI
 * (status bar, panel notifikasi) dan tidak disembunyikan oleh aplikasi Setelan. Tidak membaca isi layar.
 */
class TrailAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: TrailAccessibilityService? = null
            private set

        /** Dipanggil saat layanan tersambung atau terputus, supaya overlay dipasang ulang. */
        var onChange: (() -> Unit)? = null

        private const val KEY = "enabled_accessibility_services"

        /** Nyalakan/matikan layanan ini lewat shell tanpa mengganggu layanan lain. Panggil dari thread latar. */
        fun setEnabled(c: Context, on: Boolean): Boolean {
            val me = ComponentName(c, TrailAccessibilityService::class.java)
            val raw = Privileged.run("settings get secure $KEY")?.trim() ?: return false
            // output kosong = perintah gagal; "null" = belum ada layanan apa pun
            if (raw.isEmpty() && !on) return false
            val list = raw.split(':').filter { it.isNotEmpty() && it != "null" }
            val others = list.filter { ComponentName.unflattenFromString(it) != me }
            if (on == (others.size != list.size)) return false   // sudah sesuai
            val next = if (on) others + me.flattenToString() else others
            val cmd = if (next.isEmpty()) "settings delete secure $KEY"
                else "settings put secure $KEY '${next.joinToString(":")}'"
            if (Privileged.run(cmd) == null) return false
            if (on) Privileged.run("settings put secure accessibility_enabled 1")
            return true
        }
    }

    override fun onServiceConnected() {
        instance = this
        onChange?.invoke()
        // Sistem menyambungkan ulang layanan ini setelah proses dimatikan: hidupkan lagi trail-nya.
        if (Prefs.keepOn(this) && !TrailService.running) {
            try { TrailService.start(this) } catch (_: Throwable) { }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        onChange?.invoke()
        return false
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
