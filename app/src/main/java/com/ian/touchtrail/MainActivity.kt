package com.ian.touchtrail

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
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
    private lateinit var mainBtn: MaterialButton
    private lateinit var stateText: TextView
    private lateinit var chipText: TextView
    private lateinit var trailText: TextView
    private val pages = ArrayList<View>()
    private val tabs = ArrayList<MaterialButton>()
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

    private val ink = Color.parseColor("#17100E")
    private val red = Color.parseColor("#6E0500")

    private fun label(s: String, sp: Float = 14f, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        text = s; textSize = sp; setTextColor(color)
        if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    private fun round(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun column(pad: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    private fun lp(top: Int = 0, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h).apply { topMargin = dp(top) }

    private fun pill(t: String, bg: Int = Color.WHITE, fg: Int = ink, click: () -> Unit = {}) = MaterialButton(this).apply {
        text = t; isAllCaps = false; cornerRadius = dp(28); minHeight = dp(54)
        backgroundTintList = ColorStateList.valueOf(bg); setTextColor(fg)
        setOnClickListener { click() }
    }

    /** Satu halaman: kepala bergradasi merah-jingga di atas lembar putih. */
    private fun page(head: LinearLayout, body: LinearLayout): View {
        head.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(red, Color.parseColor("#C42A00"), Color.parseColor("#F57C32"))
        ).apply { val r = dp(32).toFloat(); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) }
        val col = column()
        col.addView(head, lp()); col.addView(body, lp())
        col.setPadding(0, 0, 0, dp(96))   // ruang untuk navigasi mengambang
        return ScrollView(this).apply { isFillViewport = true; addView(col) }
    }

    private fun buildUi(): View {
        // ---- beranda ----
        val head = column(20)
        head.addView(label("Touch Trail", 15f, color = Color.WHITE))
        stateText = label("Mati", 52f, color = Color.WHITE)
        head.addView(stateText)
        chipText = label("", 12f, color = Color.WHITE).apply {
            background = round(0x33FFFFFF, 20); setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        head.addView(chipText, LinearLayout.LayoutParams(-2, -2))
        preview = TrailCanvasView(this).apply { selfTouch = true; releaseDelayMs = 700L }
        val card = FrameLayout(this).apply {
            background = round(ink, 24); clipToOutline = true
            addView(preview, FrameLayout.LayoutParams(-1, -1))
            trailText = label("", 13f, color = 0x99FFFFFF.toInt()).apply { setPadding(dp(18), dp(14), dp(18), 0) }
            addView(trailText)
        }
        head.addView(card, lp(20, dp(210)))
        mainBtn = pill("Aktifkan") { toggle() }
        head.addView(mainBtn, lp(16))

        val home = column(20)
        home.addView(label("Status", 20f, true))
        statusText = label("", 13f).apply { background = round(Color.parseColor("#F6F4F3"), 20); setPadding(dp(16), dp(14), dp(16), dp(14)) }
        home.addView(statusText, lp(12))
        overlayBtn = pill("Izinkan tampil di atas aplikasi lain", ink, Color.WHITE) { openOverlaySettings() }
        home.addView(overlayBtn, lp(8))
        shizukuBtn = pill("", ink, Color.WHITE) { shizukuAction() }
        home.addView(shizukuBtn, lp(8))

        // ---- pilih trail ----
        val trailHead = column(20)
        trailHead.addView(label("Pilih trail", 32f, color = Color.WHITE))
        val grid = column(14)
        SpecialTrail.values().toList().chunked(2).forEach { pair ->
            val row = LinearLayout(this)
            for (t in pair) {
                val c = MaterialCardView(this).apply {
                    radius = dp(22).toFloat(); strokeWidth = 0; cardElevation = 0f
                    setContentPadding(dp(14), dp(14), dp(14), dp(14))
                    setOnClickListener { select(t, fromUser = true) }
                }
                val inner = column()
                inner.addView(label(t.title, 16f, true))
                inner.addView(label(t.desc, 11f).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; alpha = 0.6f }, lp(8))
                c.addView(inner)
                row.addView(c, LinearLayout.LayoutParams(0, dp(136), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
                cards[t] = c
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            grid.addView(row)
        }

        // ---- atur ----
        val setHead = column(20)
        setHead.addView(label("Atur jejak", 32f, color = Color.WHITE))
        val col = column(20)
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
        col.addView(prefSwitch("Matikan lingkaran Show taps bawaan saat aktif", Prefs.hideTaps(this)) { Prefs.setHideTaps(this, it) })
        col.addView(prefSwitch("Nyalakan lagi Show taps saat Touch Trail dimatikan", Prefs.restoreTaps(this)) { Prefs.setRestoreTaps(this, it) })
        col.addView(prefSwitch("Suara \"ehe\" saat jari lepas (Paimon Trail)", Prefs.sound(this)) { Prefs.setSound(this, it) })
        col.addView(pill("Buka Opsi Developer", ink, Color.WHITE) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (_: Throwable) { Toast.makeText(this, "Opsi Developer belum aktif", Toast.LENGTH_SHORT).show() }
        }, lp(12))
        col.addView(pill("Tes root", ink, Color.WHITE) {
            Thread {
                val ok = Privileged.rootAvailable()
                runOnUiThread { Toast.makeText(this, if (ok) "Root tersedia" else "Root tidak tersedia", Toast.LENGTH_SHORT).show() }
            }.start()
        }, lp(8))

        // ---- navigasi mengambang ----
        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        listOf(page(head, home), page(trailHead, grid), page(setHead, col)).forEach { pages.add(it); root.addView(it) }
        val nav = LinearLayout(this).apply {
            background = round(Color.parseColor("#F1EEEC"), 36); setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        listOf("Beranda", "Trail", "Atur").forEachIndexed { i, name ->
            val b = pill(name) { showPage(i) }
            tabs.add(b); nav.addView(b, LinearLayout.LayoutParams(dp(96), -2))
        }
        root.addView(nav, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) })
        showPage(0)
        return root
    }

    private fun showPage(n: Int) {
        pages.forEachIndexed { i, v -> v.visibility = if (i == n) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { i, b ->
            b.backgroundTintList = ColorStateList.valueOf(if (i == n) ink else Color.TRANSPARENT)
            b.setTextColor(if (i == n) Color.WHITE else ink)
        }
    }

    private fun toggle() {
        if (TrailService.running) TrailService.stop(this)
        else if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Beri izin \"Tampil di atas aplikasi lain\" dulu", Toast.LENGTH_LONG).show()
            openOverlaySettings()
        } else TrailService.start(this)
        ui.postDelayed({ refresh() }, 600)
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
        for ((k, c) in cards) {
            val on = k == t
            c.setCardBackgroundColor(if (on) ink else Color.parseColor("#F6F4F3"))
            val inner = c.getChildAt(0) as LinearLayout
            for (i in 0 until inner.childCount) (inner.getChildAt(i) as TextView).setTextColor(if (on) Color.WHITE else ink)
        }
        trailText.text = t.title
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

        stateText.text = if (TrailService.running) "Aktif" else "Mati"
        mainBtn.text = if (TrailService.running) "Matikan" else "Aktifkan"
        chipText.text = line
        statusText.text = "Overlay: ${if (overlayOk) "diizinkan" else "belum diizinkan"}\n$line\nPembaca sentuhan: ${TrailService.status}"
    }
}
