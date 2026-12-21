package com.ian.touchtrail

import android.content.Context
import android.os.Build
import android.sun.security.x509.*
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.*
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * ADB bawaan: hak shell tanpa Shizuku. Panggil dari thread latar. Dua cara:
 *  - Wireless debugging (Android 11+): pairing dengan kode, tetapi sistem menampilkan notifikasi wireless.
 *  - USB: PC menjalankan `adb tcpip 5555` sekali lewat kabel, lalu aplikasi tersambung ke localhost.
 *    Tidak memakai Wireless debugging, jadi tidak ada notifikasi wireless.
 */
object Adb {
    private lateinit var app: Context
    private var manager: Manager? = null

    fun init(c: Context) { app = c.applicationContext }
    private fun sp() = app.getSharedPreferences("adb", Context.MODE_PRIVATE)
    const val USB_PORT = 5555

    /** Cara yang terakhir berhasil dipakai: true = USB (adb tcpip), false = Wireless debugging. */
    var usbMode: Boolean
        get() = sp().getBoolean("usb", false)
        private set(v) { sp().edit().putBoolean("usb", v).apply() }
    val wirelessPaired: Boolean get() = Build.VERSION.SDK_INT >= 30 && sp().getBoolean("paired", false)
    val usbReady: Boolean get() = sp().getBoolean("usb_ok", false)
    val paired: Boolean get() = if (usbMode) usbReady else wirelessPaired

    @Synchronized
    private fun get(): Manager = manager ?: Manager().also { manager = it }

    fun pair(port: Int, code: String): Boolean {
        val ok = get().pair("127.0.0.1", port, code)
        if (ok) {
            sp().edit().putBoolean("paired", true).apply()
            switchMode(false)
        }
        return ok
    }

    private fun switchMode(usb: Boolean) {
        if (usbMode != usb) {
            usbMode = usb
            // koneksi lama memakai jalur lain; buang supaya connect() memilih jalur yang baru
            try { manager?.disconnect() } catch (_: Throwable) { }
        }
    }

    /**
     * Sambung ke adbd lewat `adb tcpip 5555` di localhost. Dialog "Izinkan debugging" muncul sekali;
     * dicoba beberapa kali supaya sempat disetujui pengguna. Panggil dari thread latar.
     */
    fun connectUsb(): Boolean {
        val m = get()
        try { m.disconnect() } catch (_: Throwable) { }
        var ok = false
        for (i in 0 until 4) {
            try { ok = m.connect("127.0.0.1", USB_PORT) || m.isConnected } catch (t: Throwable) { Privileged.lastError = "ADB USB: ${t.message ?: t}" }
            if (ok) break
            try { Thread.sleep(1500) } catch (_: InterruptedException) { break }
        }
        if (ok) { sp().edit().putBoolean("usb_ok", true).apply(); switchMode(true) }
        return ok
    }

    @Synchronized
    fun connect(): Boolean {
        val m = get()
        if (!m.isConnected) {
            if (usbMode) m.connect("127.0.0.1", USB_PORT) else m.autoConnect(app, 6000)
        }
        return m.isConnected
    }

    fun shell(cmd: String): Process? {
        if (!paired) return null
        return try {
            if (!connect()) throw IOException(if (usbMode) "adb tcpip 5555 mati? Jalankan lagi dari PC" else "Wireless debugging mati?")
            AdbProcess(get().openStream("shell:$cmd"))
        } catch (t: Throwable) {
            Privileged.lastError = "ADB: ${t.message ?: t}"
            try { get().disconnect() } catch (_: Throwable) { }
            null
        }
    }

    private class AdbProcess(private val s: AdbStream) : Process() {
        private val raw = s.openInputStream()
        // AdbStream melempar IOException saat perintah selesai; jadikan akhir aliran biasa
        private val input = object : InputStream() {
            override fun read(): Int = try { raw.read() } catch (_: IOException) { -1 }
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                try { raw.read(b, off, len) } catch (_: IOException) { -1 }
            override fun available(): Int = try { raw.available() } catch (_: IOException) { 0 }
        }
        override fun getInputStream(): InputStream = input
        override fun getOutputStream() = s.openOutputStream()
        override fun getErrorStream(): InputStream = "".byteInputStream()
        override fun waitFor() = 0
        override fun exitValue() = 0
        override fun destroy() { try { s.close() } catch (_: Throwable) { } }
    }

    private class Manager : AbsAdbConnectionManager() {
        private val key: PrivateKey
        private val cert: Certificate

        init {
            setApi(Build.VERSION.SDK_INT)
            val kf = File(app.noBackupFilesDir, "adb.key")
            val cf = File(app.noBackupFilesDir, "adb.crt")
            if (kf.exists() && cf.exists()) {
                key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(kf.readBytes()))
                cert = cf.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            } else {
                val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                key = pair.private
                val name = X500Name("CN=TouchTrail")
                val now = System.currentTimeMillis()
                val info = X509CertInfo()
                info.set("version", CertificateVersion(2))
                info.set("serialNumber", CertificateSerialNumber((now % Int.MAX_VALUE).toInt()))
                info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get("SHA512withRSA")))
                info.set("subject", CertificateSubjectName(name))
                info.set("issuer", CertificateIssuerName(name))
                info.set("key", CertificateX509Key(pair.public))
                info.set("validity", CertificateValidity(Date(now - 86_400_000L), Date(now + 3650L * 86_400_000L)))
                cert = X509CertImpl(info).apply { sign(key, "SHA512withRSA") }
                kf.writeBytes(key.encoded)
                cf.writeBytes(cert.encoded)
            }
        }

        override fun getPrivateKey() = key
        override fun getCertificate() = cert
        override fun getDeviceName() = "TouchTrail"
    }
}
