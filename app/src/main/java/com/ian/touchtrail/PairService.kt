package com.ian.touchtrail

import android.app.*
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.IBinder
import java.net.NetworkInterface

/** Menunggu kode pairing lewat notifikasi, supaya dialog kode di Opsi Developer tidak tertutup. */
class PairService : Service() {
    private var port = 0
    private var listener: NsdManager.DiscoveryListener? = null
    private val nsd by lazy { getSystemService(NsdManager::class.java) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("pair", L.t("Pairing ADB"), NotificationManager.IMPORTANCE_HIGH))
        val reply = intent?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence("code")?.toString()
        startForeground(2, note(if (reply != null) L.t("Menghubungkan…") else L.t("Buka Wireless debugging > Pair with pairing code"), reply == null))
        if (reply == null) discover() else pair(reply)
        return START_NOT_STICKY
    }

    private fun note(text: String, input: Boolean): Notification {
        val b = Notification.Builder(this, "pair").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(L.t("Hubungkan ADB")).setContentText(text).setOnlyAlertOnce(true)
            .setStyle(Notification.BigTextStyle().bigText(text))
        if (input) {
            // PendingIntent harus mutable agar balasan bisa ditempelkan
            val pi = PendingIntent.getService(this, 0, Intent(this, PairService::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, L.t("Masukkan kode"), pi)
                .addRemoteInput(RemoteInput.Builder("code").setLabel(L.t("Kode 6 digit")).build()).build())
        }
        return b.build()
    }

    private fun show(text: String, input: Boolean) =
        getSystemService(NotificationManager::class.java).notify(2, note(text, input))

    // pengganti API ini baru ada di Android 14, sedangkan aplikasi masih mendukung Android 8.1
    @Suppress("DEPRECATION")
    private fun discover() {
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) {}
                    override fun onServiceResolved(i: NsdServiceInfo) {
                        // hanya perangkat ini, bukan HP lain di Wi-Fi yang sama
                        if (NetworkInterface.getByInetAddress(i.host) != null) {
                            port = i.port
                            show(L.t("Port ditemukan. Masukkan kode 6 digit."), true)
                        }
                    }
                })
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
        }
        listener = l
        nsd.discoverServices("_adb-tls-pairing._tcp", NsdManager.PROTOCOL_DNS_SD, l)
    }

    /** [reply] berisi "kode", atau "port kode" bila port tidak terdeteksi. */
    private fun pair(reply: String) {
        val n = Regex("\\d+").findAll(reply).map { it.value }.toList()
        val p = if (n.size > 1) n[0].toIntOrNull() ?: 0 else port
        val code = n.lastOrNull() ?: ""
        if (p == 0 || code.length != 6) {
            show(L.t("Port belum terdeteksi atau kode salah. Ketik: kode, atau port spasi kode."), true)
            discover(); return
        }
        Thread {
            val error = try { if (Adb.pair(p, code)) null else L.t("Pairing ditolak") } catch (t: Throwable) { t.message ?: t.toString() }
            if (error == null) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                getSystemService(NotificationManager::class.java).notify(3, note(L.t("Berhasil. Kembali ke Touch Trail lalu tekan Terapkan."), false))
                stopSelf()
            } else show("${L.t("Gagal, coba lagi dengan kode baru.")} $error", true)
        }.start()
    }

    override fun onDestroy() {
        listener?.let { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) { } }
        super.onDestroy()
    }
}
