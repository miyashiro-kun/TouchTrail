package com.ian.touchtrail

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import rikka.shizuku.Shizuku
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private val cards = LinkedHashMap<SpecialTrail, MaterialCardView>()

    private lateinit var preview: TrailCanvasView
    private lateinit var mainSwitch: MaterialSwitch
    private lateinit var statusText: TextView
    private lateinit var overlayBtn: MaterialButton
    private lateinit var shizukuBtn: MaterialButton
    private lateinit var sizeS: Slider
    private lateinit var lengthS: Slider
    private lateinit var fadeS: Slider
    private lateinit var hueS: Slider
    private lateinit var auraSwitch: MaterialSwitch
    private lateinit var hueBox: View
    private lateinit var auraBox: View

    private var selected = SpecialTrail.ASTEROID
    private var cfg = TrailConfig.DEFAULT
    private var syncing = false
    private var shizukuAction: () -> Unit = {}

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> ui.post { refresh() } }

    private val poll = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1000) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = Prefs.trail(this)
        cfg = Prefs.config(this, selected)
        setContentView(buildUi())
        try { Shizuku.addRequestPermissionResultListener(permListener) } catch (_: Throwable) { }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        select(selected, fromUser = false)
    }

    override fun onResume() { super.onResume(); ui.post(poll) }
    override fun onPause() { ui.removeCallbacks(poll); super.onPause() }

    override fun onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(permListener) } catch (_: Throwable) { }
        super.onDestroy()
    }

    // ───── UI ─────

    private fun label(s: String, sp: Float = 14f, bold: Boolean = false): TextView = TextView(this).apply {
        text = s; textSize = sp
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun gap(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
        }

        col.addView(label("Touch Trail", 26f, true))
        col.addView(label("Mengganti lingkaran \"Show taps\" di Opsi Developer dengan Special Trail dari Geez Launcher."))
        col.addView(gap(16))

        // ---- aktifkan ----
        mainSwitch = MaterialSwitch(this).apply { text = "Aktifkan Touch Trail" }
        mainSwitch.setOnCheckedChangeListener { _, on ->
            if (syncing) return@setOnCheckedChangeListener
            if (on) {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, "Beri izin \"Tampil di atas aplikasi lain\" dulu", Toast.LENGTH_LONG).show()
                    syncing = true; mainSwitch.isChecked = false; syncing = false
                    openOverlaySettings()
                } else TrailService.start(this)
            } else TrailService.stop(this)
            ui.postDelayed({ refresh() }, 600)
        }
        col.addView(mainSwitch)
        statusText = label("", 13f)
        col.addView(statusText)

        overlayBtn = MaterialButton(this).apply {
            text = "Izinkan tampil di atas aplikasi lain"
            setOnClickListener { openOverlaySettings() }
        }
        col.addView(overlayBtn)
        shizukuBtn = MaterialButton(this).apply { setOnClickListener { shizukuAction() } }
        col.addView(shizukuBtn)
        col.addView(MaterialButton(this).apply {
            text = "Tes root"
            setOnClickListener {
                Thread {
                    val ok = Privileged.rootAvailable()
                    runOnUiThread { Toast.makeText(this@MainActivity, if (ok) "Root tersedia" else "Root tidak tersedia", Toast.LENGTH_SHORT).show() }
                }.start()
            }
        })
        col.addView(gap(20))

        // ---- pratinjau ----
        col.addView(label("Pratinjau (coba gambar di sini)", 16f, true))
        preview = TrailCanvasView(this).apply { selfTouch = true; releaseDelayMs = 700L }
        val box = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#101018"))
            addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        col.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)))
        col.addView(gap(16))

        // ---- pilih jejak ----
        col.addView(label("Special Trail", 16f, true))
        for (t in SpecialTrail.values()) {
            val card = MaterialCardView(this).apply {
                isCheckable = true
                isClickable = true
                setContentPadding(dp(14), dp(12), dp(14), dp(12))
                setOnClickListener { select(t, fromUser = true) }
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(label(t.title, 15f, true))
            inner.addView(label(t.desc, 12f).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END })
            card.addView(inner)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            col.addView(card, lp)
            cards[t] = card
        }
        col.addView(gap(16))

        // ---- kustomisasi ----
        col.addView(label("Kustomisasi", 16f, true))
        sizeS = addSlider(col, "Ukuran", 0.5f, 2f, 0.05f, cfg.size, { "%.2fx".format(it) }) { updateCfg(cfg.copy(size = it)) }
        lengthS = addSlider(col, "Panjang", 0.5f, 2f, 0.05f, cfg.length, { "%.2fx".format(it) }) { updateCfg(cfg.copy(length = it)) }
        fadeS = addSlider(col, "Kecepatan pudar", 0.5f, 2f, 0.05f, cfg.fade, { "%.2fx".format(it) }) { updateCfg(cfg.copy(fade = it)) }
        hueS = addSlider(col, "Warna (putar hue)", 0f, 359f, 1f, cfg.hue.toFloat(), { "${it.roundToInt()}\u00B0" }) { updateCfg(cfg.copy(hue = it.roundToInt())) }
        hueBox = hueS.parent as View
        auraSwitch = MaterialSwitch(this).apply {
            text = "Aura atribut kartu (Yu-Gi-Oh!)"
            setOnCheckedChangeListener { _, on -> if (!syncing) { updateCfg(cfg.copy(aura = on)); TrailService.reload(this@MainActivity) } }
        }
        auraBox = auraSwitch
        col.addView(auraSwitch)
        col.addView(gap(16))

        // ---- opsi ----
        col.addView(label("Opsi", 16f, true))
        col.addView(prefSwitch("Matikan lingkaran Show taps bawaan saat aktif", Prefs.hideTaps(this)) { Prefs.setHideTaps(this, it) })
        col.addView(prefSwitch("Nyalakan lagi Show taps saat Touch Trail dimatikan", Prefs.restoreTaps(this)) { Prefs.setRestoreTaps(this, it) })
        col.addView(prefSwitch("Suara \"ehe\" saat jari lepas (Paimon Trail)", Prefs.sound(this)) { Prefs.setSound(this, it) })
        col.addView(MaterialButton(this).apply {
            text = "Buka Opsi Developer"
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                catch (_: Throwable) { Toast.makeText(this@MainActivity, "Opsi Developer belum aktif", Toast.LENGTH_SHORT).show() }
            }
        })

        return ScrollView(this).apply { addView(col) }
    }

    private fun prefSwitch(text: String, init: Boolean, onChange: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        this.text = text
        isChecked = init
        setOnCheckedChangeListener { _, on -> onChange(on); TrailService.reload(this@MainActivity) }
    }

    private fun snap(v: Float, from: Float, step: Float) = from + ((v - from) / step).roundToInt() * step

    private fun addSlider(
        parent: LinearLayout, title: String, from: Float, to: Float, step: Float, value: Float,
        fmt: (Float) -> String, onChange: (Float) -> Unit
    ): Slider {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = label("$title: ${fmt(value)}", 13f)
        val s = Slider(this)
        s.valueFrom = from; s.valueTo = to; s.stepSize = step
        s.value = snap(value, from, step).coerceIn(from, to)
        s.addOnChangeListener { _, v, fromUser ->
            head.text = "$title: ${fmt(v)}"
            if (fromUser) onChange(v)
        }
        s.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) { TrailService.reload(this@MainActivity) }
        })
        box.addView(head); box.addView(s)
        parent.addView(box)
        return s
    }

    // ───── logika ─────

    private fun select(t: SpecialTrail, fromUser: Boolean) {
        selected = t
        Prefs.setTrail(this, t)
        cfg = Prefs.config(this, t)
        for ((k, c) in cards) c.isChecked = (k == t)
        syncing = true
        sizeS.value = snap(cfg.size, 0.5f, 0.05f).coerceIn(0.5f, 2f)
        lengthS.value = snap(cfg.length, 0.5f, 0.05f).coerceIn(0.5f, 2f)
        fadeS.value = snap(cfg.fade, 0.5f, 0.05f).coerceIn(0.5f, 2f)
        hueS.value = cfg.hue.toFloat().coerceIn(0f, 359f)
        auraSwitch.isChecked = cfg.aura
        syncing = false
        val ygo = t == SpecialTrail.YUGIOH
        hueBox.visibility = if (ygo) View.GONE else View.VISIBLE   // kartu Yu-Gi-Oh! selalu berwarna asli
        auraBox.visibility = if (ygo) View.VISIBLE else View.GONE
        preview.setTrail(t, cfg)
        if (fromUser) TrailService.reload(this)
    }

    private fun updateCfg(c: TrailConfig) {
        cfg = c
        Prefs.setConfig(this, selected, c)
        preview.setTrail(selected, c)
    }

    private fun openOverlaySettings() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        overlayBtn.visibility = if (overlayOk) View.GONE else View.VISIBLE

        val installed = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api") != null
        val running = Privileged.shizukuRunning()
        val granted = Privileged.shizukuGranted()
        val line = when {
            granted -> "Shizuku: siap"
            running -> "Shizuku: berjalan, belum diberi izin"
            installed -> "Shizuku: terpasang, belum dijalankan"
            else -> "Shizuku: belum terpasang"
        }
        when {
            granted -> shizukuBtn.visibility = View.GONE
            running -> {
                shizukuBtn.visibility = View.VISIBLE; shizukuBtn.text = "Beri izin Shizuku"
                shizukuAction = { try { Shizuku.requestPermission(100) } catch (_: Throwable) { } }
            }
            installed -> {
                shizukuBtn.visibility = View.VISIBLE; shizukuBtn.text = "Buka Shizuku"
                shizukuAction = { packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { startActivity(it) } }
            }
            else -> {
                shizukuBtn.visibility = View.VISIBLE; shizukuBtn.text = "Unduh Shizuku"
                shizukuAction = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
            }
        }

        syncing = true
        mainSwitch.isChecked = TrailService.running
        syncing = false
        statusText.text = "Overlay: ${if (overlayOk) "diizinkan" else "belum diizinkan"}\n$line\nPembaca sentuhan: ${TrailService.status}"
    }
}
