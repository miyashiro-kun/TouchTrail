package com.ian.touchtrail

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.carousel.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.slider.Slider
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.*

class MainActivity : AppCompatActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private val trails = SpecialTrail.values()
    private lateinit var carousel: RecyclerView
    private val snap = CarouselSnapHelper()
    private lateinit var counter: TextView
    private lateinit var offBtn: MaterialButton
    private val pages = ArrayList<View>()
    private val tabs = ArrayList<MaterialButton>()
    private var pickFor: SpecialTrail? = null
    private var demoStep = 0

    private val white = -1
    private val blue = 0xFF2F4BFF.toInt()
    private val orange = 0xFFFF7A3D.toInt()

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val t = pickFor ?: return@registerForActivityResult
        if (uri != null) Thread {
            try {
                val tmp = File(filesDir, "card.tmp")
                contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                tmp.renameTo(image(t))
                runOnUiThread { carousel.adapter?.notifyDataSetChanged() }
            } catch (_: Exception) { runOnUiThread { toast("Gambar gagal dibuka") } }
        }.start()
    }

    private val poll = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1000) }
    }

    /** Goresan contoh di kartu yang sedang di tengah. */
    private val demo = object : Runnable {
        override fun run() {
            val h = centered()
            if (h != null && pages[0].visibility == View.VISIBLE) {
                val c = h.canvas
                val n = demoStep % 90
                val p = n / 55f
                val x = c.width * (0.15f + 0.7f * p)
                val y = c.height * (0.22f + 0.09f * sin(p * 2 * PI).toFloat())
                when {
                    n == 0 -> c.demo(MotionEvent.ACTION_DOWN, x, y)
                    n < 55 -> c.demo(MotionEvent.ACTION_MOVE, x, y)
                    n == 55 -> c.demo(MotionEvent.ACTION_CANCEL, x, y) // tanpa suara
                }
                counter.text = "${h.bindingAdapterPosition + 1} / ${trails.size}"
                demoStep++
            }
            ui.postDelayed(this, 16)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun image(t: SpecialTrail) = File(filesDir, "card_${t.id}")
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun open(url: String) = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    private fun text(s: String, sp: Float, color: Int = white, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = sp; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun lp(top: Int = 0, h: Int = -2) = LinearLayout.LayoutParams(-1, h).apply { topMargin = dp(top) }
    private fun glass(r: Int, color: Int = 0x26FFFFFF) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); setStroke(dp(1), 0x33FFFFFF)
    }
    private fun button(s: String, bg: Int = blue, click: () -> Unit) = MaterialButton(this).apply {
        text = s; isAllCaps = false; cornerRadius = dp(28); minHeight = dp(52)
        backgroundTintList = ColorStateList.valueOf(bg); setTextColor(white)
        setOnClickListener { click() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickFor = SpecialTrail.values().firstOrNull { it.id == savedInstanceState?.getString("pick") }
        setContentView(buildUi())
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("pick", pickFor?.id) }
    override fun onResume() { super.onResume(); ui.post(poll); ui.post(demo) }
    override fun onPause() { ui.removeCallbacksAndMessages(null); super.onPause() }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF2A6BE6.toInt(), 0xFF2257D6.toInt(), 0xFF3A5BB8.toInt()))
        }

        // ── halaman Trail ──
        val home = column().apply { setPadding(0, dp(16), 0, dp(92)) }
        val head = LinearLayout(this).apply { setPadding(dp(24), 0, dp(20), 0); gravity = Gravity.CENTER_VERTICAL }
        val titles = column()
        titles.addView(text("Custom Tap Trail", 27f, bold = true))
        titles.addView(text("Ganti show tap mu", 24f, 0x99FFFFFF.toInt()))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        offBtn = button("Matikan", 0x33FFFFFF) { TrailService.stop(this); ui.postDelayed({ refresh() }, 400) }
        head.addView(offBtn)
        home.addView(head, lp())
        carousel = RecyclerView(this).apply {
            clipToPadding = false
            layoutManager = CarouselLayoutManager(HeroCarouselStrategy()).apply {
                carouselAlignment = CarouselLayoutManager.ALIGNMENT_CENTER
            }
            adapter = Cards()
        }
        snap.attachToRecyclerView(carousel)
        carousel.scrollToPosition(Prefs.trail(this).ordinal)
        home.addView(carousel, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(16) })
        counter = text("", 12f, 0xB3FFFFFF.toInt()).apply { gravity = Gravity.CENTER }
        home.addView(counter, lp(8))

        // ── halaman Pengaturan ──
        val col = column().apply { setPadding(dp(20), dp(20), dp(20), dp(100)) }
        col.addView(text("Pengaturan", 27f, bold = true))
        val sw = column().apply { background = glass(24); setPadding(dp(18), dp(8), dp(18), dp(8)) }
        fun toggle(s: String, init: Boolean, set: (Boolean) -> Unit) = sw.addView(MaterialSwitch(this).apply {
            text = s; setTextColor(white); isChecked = init; minHeight = dp(64)
            setOnCheckedChangeListener { _, on -> set(on); TrailService.reload(this@MainActivity) }
        }, lp())
        toggle("Matikan lingkaran Show taps bawaan saat aktif", Prefs.hideTaps(this)) { Prefs.setHideTaps(this, it) }
        toggle("Nyalakan lagi Show taps saat Touch Trail dimatikan", Prefs.restoreTaps(this)) { Prefs.setRestoreTaps(this, it) }
        toggle("Suara \"ehe\" saat jari lepas (Paimon Trail)", Prefs.sound(this)) { Prefs.setSound(this, it) }
        col.addView(sw, lp(16))
        fun item(s: String, click: () -> Unit) = col.addView(button(s, 0x40000000, click), lp(10))
        item("Hubungkan ADB (tanpa Shizuku)") { pairAdb() }
        item("Buka Opsi Developer") {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (_: Exception) { toast("Opsi Developer belum aktif") }
        }
        item("Tes root") {
            Thread { val ok = Privileged.rootAvailable()
                runOnUiThread { toast(if (ok) "Root tersedia" else "Root tidak tersedia") } }.start()
        }
        item("Cek update") { checkUpdate() }
        item("Tentang") {
            dialog("Tentang", "Custom Tap Trail ${BuildConfig.VERSION_NAME}\nPengganti Show taps dengan jejak sentuhan. Jejak berasal dari Geez Launcher.\nLisensi GPL-3.0.")
        }
        item("Kredit library") {
            dialog("Kredit library", "AndroidX Core, AppCompat, RecyclerView (Apache 2.0)\nMaterial Components for Android (Apache 2.0)\nKotlin (Apache 2.0)\nShizuku API oleh RikkaApps (MIT)\nlibadb-android dan sun-security-android oleh Muntashir Al-Islam\nConscrypt (Apache 2.0)\nData kartu: YGOPRODeck\nGambar belakang kartu: Yugipedia/Fandom")
        }
        val settings = ScrollView(this).apply { addView(col) }

        // ── navigasi ──
        val nav = LinearLayout(this).apply { background = glass(40); setPadding(dp(6), dp(4), dp(6), dp(4)) }
        listOf("Trail" to R.drawable.ic_trail, "Pengaturan" to R.drawable.ic_settings).forEachIndexed { i, (name, ic) ->
            val b = button(name, 0) { show(i) }.apply { setIconResource(ic) }
            tabs.add(b); nav.addView(b, LinearLayout.LayoutParams(dp(148), -2))
        }
        listOf(home, settings).forEach { pages.add(it); root.addView(it) }
        root.addView(nav, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) })
        show(0)
        return root
    }

    private fun show(n: Int) {
        pages.forEachIndexed { i, v -> v.visibility = if (i == n) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { i, b -> b.backgroundTintList = ColorStateList.valueOf(if (i == n) 0x40FFFFFF else 0) }
    }

    private fun dialog(title: String, msg: String) {
        MaterialAlertDialogBuilder(this).setTitle(title).setMessage(msg).setPositiveButton("Tutup", null).show()
    }

    // ── kartu carousel ──
    private inner class Card(val box: MaskableFrameLayout) : RecyclerView.ViewHolder(box) {
        lateinit var trail: SpecialTrail
        val img = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val canvas = TrailCanvasView(this@MainActivity).apply { releaseDelayMs = 300L }
        val status = button("", orange) {}.apply { textSize = 12f }
        val name = text("", 21f, bold = true)
        val hint = text("Tahan kartu untuk ganti gambar", 12f, 0xB3FFFFFF.toInt())
        val panel = column()
        val size = slider("Ukuran", 0.5f, 2f, 0.05f) { c, v -> c.copy(size = v) }
        val hue = slider("Hue", 0f, 359f, 1f) { c, v -> c.copy(hue = v.roundToInt()) }
        val length = slider("Panjang", 0.5f, 2f, 0.05f) { c, v -> c.copy(length = v) }
        val fade = slider("Waktu pudar", 0.5f, 2f, 0.05f) { c, v -> c.copy(fade = v) }
        val aura = MaterialSwitch(this@MainActivity).apply { text = "Aura atribut kartu"; setTextColor(white) }
        val applyBtn: MaterialButton = button("Terapkan") { applyTrail(trail) }

        init {
            box.addView(img, FrameLayout.LayoutParams(-1, -1))
            box.addView(canvas, FrameLayout.LayoutParams(-1, -1))
            panel.setPadding(dp(16), dp(40), dp(16), dp(14))
            panel.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00102050, 0xD9102050.toInt(), 0xF2102050.toInt()))
            panel.addView(name); panel.addView(hint)
            listOf(size, hue, length, fade).forEach { panel.addView(it.parent as View, lp()) }
            panel.addView(aura, 4, lp())
            panel.addView(applyBtn, lp(6))
            box.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            box.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
            box.setOnLongClickListener { pickImage(trail); true }
            aura.setOnCheckedChangeListener { b, on -> if (b.isPressed) { save { it.copy(aura = on) }; reloadIfActive() } }
        }

        private fun slider(title: String, from: Float, to: Float, step: Float, change: (TrailConfig, Float) -> TrailConfig): Slider {
            val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            val s = Slider(this@MainActivity).apply { valueFrom = from; valueTo = to; stepSize = step; value = from }
            row.addView(text(title, 12f), LinearLayout.LayoutParams(dp(80), -2))
            row.addView(s, LinearLayout.LayoutParams(0, -2, 1f))
            s.addOnChangeListener { _, v, user -> if (user) save { change(it, v) } }
            s.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {}
                override fun onStopTrackingTouch(slider: Slider) { reloadIfActive() }
            })
            return s
        }

        private fun save(f: (TrailConfig) -> TrailConfig) {
            val c = f(Prefs.config(this@MainActivity, trail))
            Prefs.setConfig(this@MainActivity, trail, c)
            canvas.setTrail(trail, c)
        }
        private fun reloadIfActive() { if (trail == Prefs.trail(this@MainActivity)) TrailService.reload(this@MainActivity) }

        fun bind(t: SpecialTrail) {
            trail = t
            val c = Prefs.config(this@MainActivity, t)
            fun put(s: Slider, v: Float) {
                s.value = (s.valueFrom + ((v - s.valueFrom) / s.stepSize).roundToInt() * s.stepSize).coerceIn(s.valueFrom, s.valueTo)
            }
            put(size, c.size); put(hue, c.hue.toFloat()); put(length, c.length); put(fade, c.fade)
            val ygo = t == SpecialTrail.YUGIOH
            (hue.parent as View).visibility = if (ygo) View.GONE else View.VISIBLE
            aura.visibility = if (ygo) View.VISIBLE else View.GONE
            aura.isChecked = c.aura
            name.text = t.title
            val base = floatArrayOf((t.ordinal * 51f + 200f) % 360f, 0.6f, 0.45f)
            img.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(android.graphics.Color.HSVToColor(base), 0xFF0B1638.toInt()))
            img.setImageDrawable(null)
            val f = image(t)
            if (f.exists()) try {
                if (Build.VERSION.SDK_INT >= 28)
                    img.setImageDrawable(ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { d, info, _ ->
                        d.setTargetSampleSize(max(1, info.size.width / 1080))
                    })
                else img.setImageBitmap(BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 }))
            } catch (_: Exception) { }
            canvas.setTrail(t, c)
            showStatus(this)
        }
    }

    private inner class Cards : RecyclerView.Adapter<Card>() {
        override fun getItemCount() = trails.size
        override fun onCreateViewHolder(p: ViewGroup, type: Int) = Card(MaskableFrameLayout(p.context).apply {
            layoutParams = RecyclerView.LayoutParams((resources.displayMetrics.widthPixels * 0.82f).toInt(), -1)
            shapeAppearanceModel = ShapeAppearanceModel().withCornerSize(dp(28).toFloat())
        })
        override fun onBindViewHolder(h: Card, i: Int) = h.bind(trails[i])
    }

    private fun centered(): Card? {
        val v = carousel.layoutManager?.let { snap.findSnapView(it) } ?: return null
        return carousel.getChildViewHolder(v) as? Card
    }

    private fun pickImage(t: SpecialTrail) {
        pickFor = t
        if (!image(t).exists()) return picker.launch("image/*")
        MaterialAlertDialogBuilder(this).setTitle("Gambar kartu")
            .setItems(arrayOf("Pilih gambar lain", "Hapus gambar")) { _, i ->
                if (i == 0) picker.launch("image/*") else { image(t).delete(); carousel.adapter?.notifyDataSetChanged() }
            }.show()
    }

    private fun applyTrail(t: SpecialTrail) {
        Prefs.setTrail(this, t)
        if (!Settings.canDrawOverlays(this)) { toast("Beri izin tampil di atas aplikasi lain dulu"); openOverlay() }
        else if (TrailService.running) TrailService.reload(this) else TrailService.start(this)
        ui.postDelayed({ refresh() }, 600)
    }

    private fun pairAdb() {
        if (Build.VERSION.SDK_INT < 30) return toast("Butuh Android 11 ke atas")
        if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
            return toast("Izinkan notifikasi Touch Trail dulu")
        startForegroundService(Intent(this, PairService::class.java))
        toast("Nyalakan Wireless debugging, lalu pilih Pair with pairing code")
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        catch (_: Exception) { toast("Aktifkan Opsi Developer dulu") }
    }

    private fun openOverlay() =
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    private fun refresh() {
        offBtn.visibility = if (TrailService.running) View.VISIBLE else View.GONE
        for (i in 0 until carousel.childCount) (carousel.getChildViewHolder(carousel.getChildAt(i)) as? Card)?.let { showStatus(it) }
    }

    private fun showStatus(h: Card) {
        val shizuku = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        val (s, action) = when {
            !Settings.canDrawOverlays(this) -> "Izinkan tampil di atas app" to { openOverlay() }
            Privileged.shizukuGranted() ->
                (if (TrailService.running) "Trail: ${TrailService.status}" else "Siap, tekan Terapkan") to {}
            Privileged.shizukuRunning() -> "Beri izin Shizuku" to {
                try { Shizuku.requestPermission(100) } catch (_: Throwable) { }
            }
            Adb.paired -> (if (TrailService.running) "Trail: ${TrailService.status}" else "ADB siap, tekan Terapkan") to {}
            Build.VERSION.SDK_INT >= 30 -> "Hubungkan ADB" to { pairAdb() }
            shizuku != null -> "Buka Shizuku" to { startActivity(shizuku) }
            else -> "Unduh Shizuku" to { open("https://shizuku.rikka.app/download/") }
        }
        h.status.text = s
        h.status.setOnClickListener { action() }
        h.applyBtn.text = if (TrailService.running && h.trail == Prefs.trail(this)) "Diterapkan ✓" else "Terapkan"
    }

    private fun checkUpdate() {
        val repo = BuildConfig.REPO
        if (repo.isEmpty()) return toast("Cek update hanya aktif di APK dari GitHub Actions")
        toast("Memeriksa…")
        Thread {
            try {
                val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = j.getString("tag_name").removePrefix("v")
                fun code(v: String) = v.split(".").map { it.toIntOrNull() ?: 0 }.let { p -> (0..2).fold(0) { a, i -> a * 1000 + p.getOrElse(i) { 0 } } }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (code(tag) <= code(BuildConfig.VERSION_NAME)) toast("Sudah versi terbaru")
                    else MaterialAlertDialogBuilder(this).setTitle("Versi $tag tersedia")
                        .setPositiveButton("Unduh") { _, _ -> open(j.getString("html_url")) }
                        .setNegativeButton("Nanti", null).show()
                }
            } catch (_: Exception) { runOnUiThread { toast("Gagal memeriksa update") } }
        }.start()
    }
}
