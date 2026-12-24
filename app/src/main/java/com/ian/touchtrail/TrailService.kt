package com.ian.touchtrail

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Pengganti lingkaran "Show taps": overlay layar penuh yang tidak bisa disentuh ([TrailCanvasView]),
 * diumpani sentuhan sistem dari [TouchReader]. Lingkaran bawaan dimatikan lewat `settings put system show_touches 0`.
 */
class TrailService : Service() {

    companion object {
        const val ACTION_STOP = "com.ian.touchtrail.STOP"
        const val ACTION_RELOAD = "com.ian.touchtrail.RELOAD"
        private const val CHANNEL = "taptrail"
        private const val NOTIF_ID = 1
        private const val OPACITY_KEY = "maximum_obscuring_opacity_for_touch"
        private val opacityThread = Executors.newSingleThreadExecutor()

        @Volatile var running = false
        @Volatile var status = "Mati"

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, TrailService::class.java))
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, TrailService::class.java)) }

        /** Terapkan ulang pengaturan ke layanan yang sedang jalan. */
        fun reload(ctx: Context) {
            if (running) ctx.startService(Intent(ctx, TrailService::class.java).setAction(ACTION_RELOAD))
        }
    }

    private lateinit var wm: WindowManager
    private var view: TrailCanvasView? = null
    private var reader: TouchReader? = null
    private var viewWm: WindowManager? = null   // WindowManager yang memasang [view]
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_RELOAD -> { if (view != null) { goForeground(); applyPrefs() }; return START_STICKY }
        }
        goForeground()
        if (!Settings.canDrawOverlays(this)) {
            status = "Izin \"Tampil di atas aplikasi lain\" belum diberikan"
            stopSelf()
            return START_NOT_STICKY
        }
        if (view == null) {
            if (!addOverlay()) { stopSelf(); return START_NOT_STICKY }
            running = true
            TrailTileService.refresh(this)
            status = "Memulai..."
            val v = view!!
            TrailAccessibilityService.onChange = { mainHandler.post { readdOverlay() } }
            enableAccessibility()
            reader = TouchReader(this, { a, id, x, y -> v.pointer(a, id, x, y) }, { s -> status = s }).also { it.start() }
        }
        applyPrefs()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        status = "Mati"
        TrailTileService.refresh(this)
        reader?.stop(); reader = null
        TrailAccessibilityService.onChange = null
        removeOverlay()
        view = null
        disableAccessibility()
        setSolid(false)
        if (Prefs.restoreTaps(this)) setSystemTaps(on = true, onlyIfWeDisabled = true)
        super.onDestroy()
    }

    // ───── overlay ─────

    private fun overlayParams(): WindowManager.LayoutParams {
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.title = "TouchTrail"
        if (Build.VERSION.SDK_INT >= 30) lp.fitInsetsTypes = 0   // tutupi juga area status & navigation bar
        if (Build.VERSION.SDK_INT >= 30) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        return lp
    }

    private fun addOverlay(): Boolean {
        val v = TrailCanvasView(this)
        return attach(v).also { if (it) view = v }
    }

    /** Pakai overlay aksesibilitas bila tersambung; bila gagal, kembali ke overlay aplikasi biasa. */
    private fun attach(v: TrailCanvasView): Boolean {
        TrailAccessibilityService.instance?.let { service ->
            try {
                val awm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val lp = overlayParams()
                lp.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                awm.addView(v, lp)
                viewWm = awm
                return true
            } catch (_: Throwable) { }
        }
        return try { wm.addView(v, overlayParams()); viewWm = wm; true } catch (t: Throwable) {
            status = "Gagal membuat overlay: ${t.message}"; false
        }
    }

    private fun removeOverlay() {
        val v = view ?: return
        try { viewWm?.removeViewImmediate(v) } catch (_: Throwable) { }
        viewWm = null
    }

    // ───── layanan aksesibilitas ─────

    private fun enableAccessibility() {
        val app = applicationContext
        opacityThread.execute {
            try {
                if (TrailAccessibilityService.setEnabled(app, true)) {
                    Prefs.setWeEnabledA11y(app, true)
                } else if (TrailAccessibilityService.instance == null) {
                    // Layanan sudah tercatat aktif di settings tetapi instance masih null (sering terjadi
                    // setelah update/install ulang APK). Paksa off -> on supaya sistem memicu onServiceConnected().
                    TrailAccessibilityService.setEnabled(app, false)
                    Thread.sleep(300L)
                    if (TrailAccessibilityService.setEnabled(app, true)) {
                        Prefs.setWeEnabledA11y(app, true)
                    }
                }
            } catch (_: Throwable) { }
        }
    }

    /** Matikan lagi hanya bila tadi kami yang menyalakannya. */
    private fun disableAccessibility() {
        val app = applicationContext
        opacityThread.execute {
            try {
                if (Prefs.weEnabledA11y(app) && TrailAccessibilityService.setEnabled(app, false))
                    Prefs.setWeEnabledA11y(app, false)
            } catch (_: Throwable) { }
        }
    }

    private fun applyPrefs() {
        view?.setActive(this)
        PaimonAssets.soundOn = Prefs.sound(this)
        setSystemTaps(on = !Prefs.hideTaps(this), onlyIfWeDisabled = true)
        setSolid(Prefs.solid(this))
    }

    // ───── trail pekat penuh ─────

    /** Ubah batas opasitas sistem, lalu pasang ulang overlay supaya batas baru dipakai. */
    private fun setSolid(on: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        val app = applicationContext
        opacityThread.execute {
            try {
                val saved = Prefs.opacityOrig(app)
                if (on) {
                    val now = Privileged.run("settings get global $OPACITY_KEY")?.trim()
                    if (now.isNullOrEmpty() || now.toFloatOrNull() == 1f) return@execute
                    if (saved == null) Prefs.setOpacityOrig(app, now)
                    Privileged.run("settings put global $OPACITY_KEY 1.0")
                } else {
                    if (saved == null) return@execute
                    val cmd = if (saved.toFloatOrNull() == null) "settings delete global $OPACITY_KEY"
                        else "settings put global $OPACITY_KEY ${saved.toFloat()}"
                    if (Privileged.run(cmd) == null) return@execute
                    Prefs.setOpacityOrig(app, null)
                }
                mainHandler.postDelayed({ readdOverlay() }, 300L)
            } catch (_: Throwable) { }
        }
    }

    private fun readdOverlay() {
        val v = view ?: return
        removeOverlay()
        attach(v)
    }

    // ───── lingkaran Show taps bawaan ─────

    /**
     * Nyalakan/matikan "show_touches". Perintah memakai Shizuku/root (sama seperti pembaca sentuhan), jadi tidak
     * butuh izin WRITE_SECURE_SETTINGS. [onlyIfWeDisabled]: saat menyalakan, hanya bila kami yang mematikannya tadi.
     */
    private fun setSystemTaps(on: Boolean, onlyIfWeDisabled: Boolean) {
        val app = applicationContext
        Thread {
            try {
                val current = Settings.System.getInt(app.contentResolver, "show_touches", 0) == 1
                if (!on && current) {
                    Prefs.setWeDisabledTaps(app, true)
                    Privileged.run("settings put system show_touches 0")
                } else if (on && !current && (!onlyIfWeDisabled || Prefs.weDisabledTaps(app))) {
                    Privileged.run("settings put system show_touches 1")
                    Prefs.setWeDisabledTaps(app, false)
                } else if (on && current) {
                    Prefs.setWeDisabledTaps(app, false)
                }
            } catch (_: Throwable) { }
        }.start()
    }

    // ───── notifikasi ─────

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Touch Trail", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TrailService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(L.t("Touch Trail aktif"))
            .setContentText(L.t("Jejak sentuhan menggantikan lingkaran Show taps"))
            .setContentIntent(open)
            .addAction(0, "Matikan", stop)
            .setOngoing(true)
            .build()
        // Android 11+: audio di latar belakang hanya terbaca bila layanan bertipe microphone
        val music = Build.VERSION.SDK_INT >= 30 && MusicLevel.enabled
        val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        if (Build.VERSION.SDK_INT < 30) startForeground(NOTIF_ID, n)
        else try {
            startForeground(NOTIF_ID, n, if (music) base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else base)
        } catch (_: Exception) {
            // sistem menolak tipe microphone (mis. dimulai dari latar belakang): tetap jalan tanpa musik
            startForeground(NOTIF_ID, n, base)
        }
    }
}
