package com.ian.touchtrail

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.R as M
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.progressindicator.LinearProgressIndicator
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale
import kotlin.math.*

class MainActivity : AppCompatActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private val trails = SpecialTrail.values()
    private val cards = ArrayList<Card>()
    private var front = 0
    private var pickFor: SpecialTrail? = null
    private var step = 0
    private lateinit var dot: View
    private lateinit var applyBtn: MaterialButton
    private lateinit var home: View
    private var tab = 1

    // ── Geez Trail ──
    private val geezAll = GeezTrail.values()
    private lateinit var geezSel: GeezTrail            // trail milik slot jari yang sedang dipilih
    private val geezSlots = ArrayList<GeezTrail>()     // indeks 0 = jari pertama
    private var geezSlot = 0
    private lateinit var geezChips: LinearLayout
    private var musicStatus: TextView? = null
    private lateinit var geezCanvas: TrailCanvasView
    private lateinit var geezTitle: TextView
    private lateinit var geezApply: MaterialButton
    private lateinit var geezPage: View
    private lateinit var geezList: RecyclerView
    private lateinit var geezSheetHost: FrameLayout
    private var geezPanel: FrameLayout? = null
    private val geezBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeGeezPanel()
    }
    private lateinit var geezCard: FrameLayout
    private var geezStep = 0
    private var geezTouched = 0L

    // ── Update ──
    private var downloading = false
    private var updBlock: View? = null
    private var dlBox: LinearLayout? = null
    private lateinit var updText: TextView
    private lateinit var updBar: LinearProgressIndicator
    private lateinit var updBtn: MaterialButton
    private var updAction: () -> Unit = {}

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val t = pickFor ?: return@registerForActivityResult
        if (uri != null) Thread {
            try {
                val tmp = File(filesDir, "card.tmp")
                contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                tmp.renameTo(image(t))
                runOnUiThread { cards.getOrNull(t.ordinal)?.load() }
            } catch (_: Exception) { runOnUiThread { toast(L.t("Gambar gagal dibuka")) } }
        }.start()
    }

    private var musicSwitch: MaterialSwitch? = null
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) setMusicEq(true)
        else { musicSwitch?.isChecked = false; toast(L.t("Izin audio ditolak")) }
    }

    private fun setMusicEq(on: Boolean) {
        Prefs.setMusicEq(this, on)
        MusicLevel.enabled = on
        musicSwitch?.isChecked = on
        TrailService.reload(this)
    }

    private val poll = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1000) }
    }

    /** Hanya kartu paling depan yang dianimasikan, supaya ringan. */
    private val demo = object : Runnable {
        override fun run() {
            val c = cards[front].canvas
            if (home.visibility == View.VISIBLE && c.width > 0) {
                val n = step++ % 90
                val p = n / 55f
                val x = c.width * (0.15f + 0.7f * p)
                val y = c.height * ((if (cards[front].panelOpen) 0.12f else 0.32f) + 0.07f * sin(p * 2 * PI).toFloat())
                if (cards[front].trail == SpecialTrail.LV999 || cards[front].trail == SpecialTrail.KUPU || cards[front].trail == SpecialTrail.ROBIN) {
                    // contoh: satu ketukan (999), lalu tahan-geser (sayap)
                    val m = step % 170
                    val q = ((m - 90) / 60f).coerceIn(0f, 1f)
                    val wx = c.width * (0.25f + 0.5f * q)
                    val wy = c.height * ((if (cards[front].panelOpen) 0.2f else 0.45f) + 0.1f * sin(q * 2 * PI).toFloat())
                    if (m <= 4) c.demo(if (m == 0) MotionEvent.ACTION_DOWN else if (m == 4) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_MOVE, c.width * 0.5f, c.height * 0.4f)
                    else if (m in 75..165) c.demo(if (m == 75) MotionEvent.ACTION_DOWN else if (m == 165) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_MOVE, wx, wy)
                } else
                if (n <= 55) c.demo(when (n) { 0 -> MotionEvent.ACTION_DOWN; 55 -> MotionEvent.ACTION_CANCEL; else -> MotionEvent.ACTION_MOVE }, x, y)
            }
            ui.postDelayed(this, 16)
        }
    }

    private val demoGeez = object : Runnable {
        override fun run() {
            val c = geezCanvas
            if (geezPage.visibility == View.VISIBLE && c.width > 0 && SystemClock.uptimeMillis() - geezTouched > 1500L) {
                val n = geezStep++ % 90
                val p = n / 55f
                val x = c.width * (0.15f + 0.7f * p)
                val y = c.height * (0.42f + 0.08f * sin(p * 2 * PI).toFloat())
                if (n <= 55) c.demo(when (n) { 0 -> MotionEvent.ACTION_DOWN; 55 -> MotionEvent.ACTION_CANCEL; else -> MotionEvent.ACTION_MOVE }, x, y)
            }
            ui.postDelayed(this, 16)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = MaterialColors.getColor(this, attr, 0)
    private fun image(t: SpecialTrail) = File(filesDir, "card_${t.id}")
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun open(url: String) = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun lp(top: Int = 0, h: Int = -2) = LinearLayout.LayoutParams(-1, h).apply { topMargin = dp(top) }
    private fun shape(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun text(s: String, sp: Float, c: Int = color(M.attr.colorOnSurface)) =
        TextView(this).apply { text = s; textSize = sp; setTextColor(c) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pickFor = trails.firstOrNull { it.id == savedInstanceState?.getString("pick") }
        front = Prefs.trail(this).ordinal
        tab = savedInstanceState?.getInt("tab") ?: 1
        savedInstanceState?.getStringArray("slots")?.forEach { geezSlots.add(GeezTrail.fromId(it)) }
        if (geezSlots.isEmpty()) { geezSlots.add(Prefs.geez(this)); geezSlots.addAll(Prefs.geezExtra(this)) }
        geezSlot = (savedInstanceState?.getInt("slot") ?: 0).coerceIn(0, geezSlots.size - 1)
        geezSel = geezSlots[geezSlot]
        setContentView(buildUi())
        onBackPressedDispatcher.addCallback(this, geezBack)
        showCrashReport()
        if (savedInstanceState == null) splash()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pick", pickFor?.id); outState.putInt("tab", tab)
        outState.putStringArray("slots", geezSlots.map { it.id }.toTypedArray()); outState.putInt("slot", geezSlot)
    }
    override fun onResume() { super.onResume(); if (dlBox != null) refreshDownloaded(); ui.post(poll); ui.post(demo); ui.post(demoGeez) }
    override fun onPause() { ui.removeCallbacksAndMessages(null); super.onPause() }

    private fun buildUi(): View {
        // halaman di atas, navigation bar MD3 di bawah
        val root = column().apply { setBackgroundColor(color(M.attr.colorSurface)) }
        val pages = FrameLayout(this)

        // ── Trail: tumpukan kartu ──
        val trailPage = column()
        val top = LinearLayout(this).apply { setPadding(dp(24), dp(16), dp(12), 0); gravity = Gravity.CENTER_VERTICAL }
        val titles = column()
        titles.addView(text("Custom Tap Trail", 26f, color(androidx.appcompat.R.attr.colorPrimary)))
        titles.addView(text(L.t("Ganti show tap mu"), 15f, color(M.attr.colorOnSurfaceVariant)))
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        val hit = FrameLayout(this).apply { contentDescription = L.t("Status trail"); setOnClickListener { statusDialog() } }
        dot = View(this)
        hit.addView(dot, FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
        top.addView(hit, LinearLayout.LayoutParams(dp(48), dp(48)))
        trailPage.addView(top, lp())
        val stack = FrameLayout(this).apply { clipChildren = false }
        trails.forEach { t ->
            val c = Card(t); cards.add(c)
            stack.addView(c.box, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.72f).toInt(), -1, Gravity.CENTER_HORIZONTAL))
        }
        trailPage.addView(stack, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(0, dp(20), 0, dp(8)) })
        applyBtn = MaterialButton(this).apply {
            text = L.t("Terapkan"); minHeight = dp(56); cornerRadius = dp(28)
            setOnClickListener { cards[front].closePanel(); applyTrail(trails[front]) }
        }
        trailPage.addView(applyBtn, lp().apply { setMargins(dp(40), 0, dp(40), dp(12)) })
        home = trailPage
        stack.addOnLayoutChangeListener { v, _, t, _, b, _, oldT, _, oldB ->
            if (b - t != oldB - oldT) v.post {
                cards.forEach { c ->
                    c.box.layoutParams = (c.box.layoutParams as FrameLayout.LayoutParams).apply {
                        height = ((b - t) * 0.74f).toInt(); gravity = Gravity.CENTER
                    }
                }
            }
        }
        arrange(false)

        val settings = settingsPage()
        val geezPg = geezPage()
        geezPage = geezPg
        settings.visibility = View.GONE
        pages.addView(geezPg); pages.addView(trailPage); pages.addView(settings)
        val nav = BottomNavigationView(this).apply { labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED }
        nav.menu.add(0, 0, 0, "Geez Trail").setIcon(R.drawable.ic_geez)
        nav.menu.add(0, 1, 1, L.t("Trail")).setIcon(R.drawable.ic_trail)
        nav.menu.add(0, 2, 2, L.t("Pengaturan")).setIcon(R.drawable.ic_settings)
        nav.setOnItemSelectedListener {
            tab = it.itemId
            if (it.itemId != 0) closeGeezPanel()
            geezPg.visibility = if (it.itemId == 0) View.VISIBLE else View.GONE
            trailPage.visibility = if (it.itemId == 1) View.VISIBLE else View.GONE
            settings.visibility = if (it.itemId == 2) View.VISIBLE else View.GONE
            true
        }
        nav.selectedItemId = tab
        root.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav, LinearLayout.LayoutParams(-1, -2))
        return root
    }

    // ── Tab Geez Trail: kartu pratinjau, daftar pilihan, tombol Terapkan ──
    private fun geezPage(): View {
        val page = column()
        page.addView(text("Geez Trail", 26f, color(androidx.appcompat.R.attr.colorPrimary)).apply { setPadding(dp(24), dp(16), dp(24), 0) }, lp())

        geezCard = FrameLayout(this).apply { background = shape(GEEZ_BG, 24); clipToOutline = true }
        geezCard.addView(GridBackground(), FrameLayout.LayoutParams(-1, -1))
        geezCanvas = TrailCanvasView(this).apply { releaseDelayMs = 300L; selfTouch = true }
        geezCanvas.setOnTouchListener { _, _ -> geezTouched = SystemClock.uptimeMillis(); false }
        previewGeez()
        geezCard.addView(geezCanvas, FrameLayout.LayoutParams(-1, -1))
        geezTitle = text(geezSel.title, 20f, 0xFFFFFFFF.toInt())
        geezTitle.setPadding(dp(20), dp(32), dp(20), dp(16))
        geezTitle.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(GEEZ_BG and 0x00FFFFFF, GEEZ_BG))
        geezCard.addView(geezTitle, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        // tombol setelan bulat kecil di pojok kanan atas
        val gear = FrameLayout(this).apply {
            background = shape(0x33FFFFFF, 18); contentDescription = L.t("Pengaturan Geez Trail")
            setOnClickListener { toggleGeezPanel() }
        }
        gear.addView(ImageView(this).apply { setImageResource(R.drawable.ic_settings); imageTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt()) },
            FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        geezCard.addView(gear, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(12), dp(12), 0) })

        // slot jari: pilih slot, lalu ketuk trail di daftar
        geezChips = LinearLayout(this).apply { setPadding(dp(20), dp(4), dp(20), 0) }
        page.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(geezChips) }, lp())
        paintGeezChips()

        // Urutan lapisan: daftar (bawah), bottom sheet (tengah), kartu pratinjau (atas).
        // Sheet bisa meluncur turun dari balik kartu karena kartunya digambar paling atas.
        val area = FrameLayout(this)
        geezList = geezListView()
        area.addView(geezList, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(12 + 250 + 4) })
        // wadah sheet mulai 24dp di atas tepi bawah kartu, jadi tepi potongnya tersembunyi di balik kartu
        geezSheetHost = FrameLayout(this).apply { elevation = dp(2).toFloat() }
        area.addView(geezSheetHost, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(12 + 250 - 24) })
        geezCard.elevation = dp(4).toFloat()
        area.addView(geezCard, FrameLayout.LayoutParams(-1, dp(250)).apply { setMargins(dp(20), dp(12), dp(20), 0) })
        page.addView(area, LinearLayout.LayoutParams(-1, 0, 1f))

        geezApply = MaterialButton(this).apply {
            text = L.t("Terapkan"); minHeight = dp(56); cornerRadius = dp(28)
            setOnClickListener { closeGeezPanel(); applyGeez() }
        }
        page.addView(geezApply, lp().apply { setMargins(dp(40), dp(4), dp(40), dp(12)) })
        return page
    }

    /** Latar gelap dengan garis kisi hijau, supaya jejak yang terang tetap kelihatan. */
    private inner class GridBackground : View(this@MainActivity) {
        private val line = android.graphics.Paint().apply { color = 0x3322C55E; strokeWidth = dp(1).toFloat() }
        private val strong = android.graphics.Paint().apply { color = 0x6622C55E; strokeWidth = dp(1).toFloat() }
        override fun onDraw(c: android.graphics.Canvas) {
            val gap = dp(24).toFloat()
            var x = 0f; var i = 0
            while (x <= width) { c.drawLine(x, 0f, x, height.toFloat(), if (i % 4 == 0) strong else line); x += gap; i++ }
            var y = 0f; i = 0
            while (y <= height) { c.drawLine(0f, y, width.toFloat(), y, if (i % 4 == 0) strong else line); y += gap; i++ }
        }
    }

    private val GEEZ_BG = 0xFF07100B.toInt()

    // ── Daftar Geez Trail ──
    private class GeezHolder(val row: LinearLayout, val label: TextView, val radio: MaterialRadioButton) :
        RecyclerView.ViewHolder(row)

    /** Daftar satu kolom; tiap item muncul beranimasi saat masuk layar karena di-scroll. */
    private fun geezListView(): RecyclerView {
        val list = RecyclerView(this)
        var direction = 1   // 1 = scroll ke bawah, -1 = ke atas
        list.layoutManager = LinearLayoutManager(this)
        list.itemAnimator = null
        list.clipToPadding = false
        list.setPadding(dp(16), dp(8), dp(16), dp(8))
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { if (dy != 0) direction = if (dy > 0) 1 else -1 }
        })
        list.adapter = object : RecyclerView.Adapter<GeezHolder>() {
            override fun getItemCount() = geezAll.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GeezHolder {
                val row = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
                    setPadding(dp(20), dp(8), dp(12), dp(8))
                    layoutParams = RecyclerView.LayoutParams(-1, -2).apply { bottomMargin = dp(2) }
                }
                val label = text("", 16f)
                val radio = MaterialRadioButton(this@MainActivity).apply {
                    isClickable = false; isFocusable = false
                    minWidth = dp(40); minimumWidth = dp(40)
                }
                row.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(radio, LinearLayout.LayoutParams(-2, -2))
                return GeezHolder(row, label, radio)
            }

            override fun onBindViewHolder(h: GeezHolder, position: Int) {
                val t = geezAll[position]
                val on = t == geezSel
                val big = dp(20).toFloat()
                val small = dp(4).toFloat()
                // terpilih: bulat penuh; lainnya: hanya ujung atas dan bawah daftar yang bulat besar
                val top = if (on) dp(28).toFloat() else if (position == 0) big else small
                val bottom = if (on) dp(28).toFloat() else if (position == geezAll.size - 1) big else small
                val shape = GradientDrawable().apply {
                    setColor(color(if (on) M.attr.colorSecondaryContainer else M.attr.colorSurfaceContainer))
                    cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
                }
                h.row.background = android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(color(androidx.appcompat.R.attr.colorControlHighlight)), shape, null)
                h.row.isSelected = on
                h.row.setOnClickListener { selectGeez(t) }
                h.label.text = t.title
                h.label.setTextColor(color(if (on) M.attr.colorOnSecondaryContainer else M.attr.colorOnSurface))
                h.radio.isChecked = on
            }

            override fun onViewAttachedToWindow(h: GeezHolder) {
                // saat daftar pertama tampil, item muncul berurutan; saat di-scroll, langsung
                val delay = if (list.scrollState == RecyclerView.SCROLL_STATE_IDLE)
                    min(h.layoutPosition, 8) * 35L else 0L
                h.row.alpha = 0f
                h.row.translationY = (dp(40) * direction).toFloat()
                h.row.scaleX = 0.92f; h.row.scaleY = 0.92f
                h.row.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay(delay).setDuration(320L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).start()
            }

            override fun onViewDetachedFromWindow(h: GeezHolder) {
                h.row.animate().cancel()
                h.row.alpha = 1f; h.row.translationY = 0f; h.row.scaleX = 1f; h.row.scaleY = 1f
            }
        }
        return list
    }

    private fun selectGeez(t: GeezTrail) {
        geezSlots[geezSlot] = t
        showGeez(t)
        paintGeezChips()
        // Equalizer langsung mengikuti musik; minta izin bila belum ada
        if (t == GeezTrail.EQUALIZER && !MusicLevel.enabled) {
            if (MusicLevel.allowed(this)) setMusicEq(true) else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun previewGeez(cfg: TrailConfig = Prefs.geezConfig(this)) {
        geezCanvas.setTrail(geezSlots[0], cfg, geezSlots.drop(1))
        geezCanvas.demoSlot = geezSlot
    }

    /** Perbarui judul, pratinjau, dan sorotan daftar ke trail [t]. */
    private fun showGeez(t: GeezTrail) {
        val old = geezSel
        geezSel = t
        geezTitle.text = t.title
        previewGeez()
        geezStep = 0; geezTouched = 0L
        // payload membuat item diperbarui di tempat, tanpa mengulang animasi muncul
        geezList.adapter?.notifyItemChanged(old.ordinal, Unit)
        geezList.adapter?.notifyItemChanged(t.ordinal, Unit)
        refresh()
    }

    private fun selectSlot(i: Int) {
        geezSlot = i
        showGeez(geezSlots[i])
        paintGeezChips()
    }

    private fun paintGeezChips() {
        geezChips.removeAllViews()
        fun add(chip: Chip) = geezChips.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        geezSlots.forEachIndexed { i, t ->
            add(Chip(this).apply {
                text = "${i + 1}  ${t.title}"
                isCheckable = true; isChecked = i == geezSlot
                setOnClickListener { selectSlot(i) }
                if (i > 0) {
                    isCloseIconVisible = true
                    setOnCloseIconClickListener {
                        geezSlots.removeAt(i)
                        if (geezSlot >= i) geezSlot--
                        selectSlot(geezSlot.coerceAtLeast(0))
                    }
                }
            })
        }
        if (geezSlots.size < 5) add(Chip(this).apply {
            text = "+ ${L.t("Jari")}"
            setOnClickListener { geezSlots.add(geezSlots[0]); selectSlot(geezSlots.size - 1) }
        })
    }

    private fun closeGeezPanel() {
        val layer = geezPanel ?: return
        geezPanel = null
        geezBack.isEnabled = false
        val scrim = layer.getChildAt(0)
        val sheet = layer.getChildAt(1)
        scrim.setOnClickListener(null); scrim.isClickable = false
        scrim.animate().alpha(0f).setDuration(220L).start()
        // naik kembali ke balik kartu pratinjau
        sheet.animate().translationY(-sheet.height.toFloat()).setDuration(220L)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { geezSheetHost.removeView(layer) }.start()
        if (Prefs.useGeez(this)) TrailService.reload(this)
    }

    /** Bottom sheet di bawah pratinjau: hue, panjang, dan pudar untuk semua Geez Trail. */
    private fun toggleGeezPanel() {
        if (geezPanel != null) return closeGeezPanel()
        val col = column().apply { setPadding(dp(12), dp(12), dp(12), dp(4)) }
        col.addView(text(L.t("Pengaturan Geez Trail"), 16f).apply { setPadding(dp(8), 0, 0, 0) })
        col.addView(text(L.t("Berlaku untuk semua Geez Trail"), 12f, color(M.attr.colorOnSurfaceVariant)).apply { setPadding(dp(8), 0, 0, 0) })
        var cfg = Prefs.geezConfig(this)
        fun save(c: TrailConfig) { cfg = c; Prefs.setGeezConfig(this, c); previewGeez(c) }
        fun slider(title: String, from: Float, to: Float, step: Float, v: Float, change: (Float) -> Unit) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text(title, 12f).apply { setPadding(dp(8), 0, 0, 0) }, LinearLayout.LayoutParams(dp(72), -2))
            row.addView(Slider(this).apply {
                valueFrom = from; valueTo = to; stepSize = step
                value = (from + ((v - from) / step).roundToInt() * step).coerceIn(from, to)
                addOnChangeListener { _, x, user -> if (user) change(x) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(row, lp())
        }
        slider(L.t("Hue"), 0f, 359f, 1f, cfg.hue.toFloat()) { save(cfg.copy(hue = it.roundToInt())) }
        slider(L.t("Panjang"), 0.5f, 2f, 0.05f, cfg.length) { save(cfg.copy(length = it)) }
        slider(L.t("Pudar"), 0.5f, 2f, 0.05f, cfg.fade) { save(cfg.copy(fade = it)) }
        // 24dp teratas sheet berada di balik kartu
        val sheet = column().apply {
            isClickable = true
            setPadding(0, dp(24), 0, 0)
            val r = dp(28).toFloat()
            background = GradientDrawable().apply {
                setColor(color(M.attr.colorSurfaceContainerHigh)); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
            elevation = dp(2).toFloat()
        }
        sheet.addView(ScrollView(this).apply { addView(col) }, LinearLayout.LayoutParams(-1, -2, 1f))
        // drag handle di tepi bawah; ketuk untuk menutup
        val handle = FrameLayout(this).apply { contentDescription = L.t("Tutup"); setOnClickListener { closeGeezPanel() } }
        handle.addView(View(this).apply { background = shape(color(M.attr.colorOutline), 2) },
            FrameLayout.LayoutParams(dp(32), dp(4), Gravity.CENTER))
        sheet.addView(handle, LinearLayout.LayoutParams(-1, dp(32)))

        val scrim = View(this).apply { setBackgroundColor(0x52000000); alpha = 0f; setOnClickListener { closeGeezPanel() } }
        val layer = FrameLayout(this)
        layer.addView(scrim, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(24) })
        layer.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(28), 0, dp(28), dp(8)) })
        geezPanel = layer
        geezBack.isEnabled = true
        geezList.stopScroll()
        geezSheetHost.addView(layer, FrameLayout.LayoutParams(-1, -1))
        sheet.doOnPreDraw {
            sheet.translationY = -sheet.height.toFloat()
            sheet.animate().translationY(0f).setDuration(350L)
                .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        }
        scrim.animate().alpha(1f).setDuration(250L).start()
        geezStep = 0
    }

    private fun applyGeez() {
        Prefs.setGeez(this, geezSlots[0])
        Prefs.setGeezExtra(this, geezSlots.drop(1))
        Prefs.setUseGeez(this, true)
        startOrReload()
    }

    /** Kartu depan diam; kartu dari tumpukan belakang maju menimpanya. */
    private fun arrange(animate: Boolean, previous: Int = front) {
        val n = trails.size
        cards.forEachIndexed { i, c ->
            var d = (i - front + n) % n
            if (d > n / 2) d -= n
            val far = abs(d)
            c.closePanel()
            c.box.animate().cancel()
            c.box.visibility = if (far <= 2) View.VISIBLE else View.INVISIBLE
            val moved = animate && previous != front
            // semua kartu bergerak bersamaan; kartu lama tetap di bawah kartu yang maju
            val leaving = moved && i == previous
            c.box.translationZ = dp(if (leaving) 8 else 10 - far * 3).toFloat()
            if (d != 0) c.canvas.setTrail(c.trail, Prefs.config(this, c.trail))
            val scale = 1f - far * 0.08f
            c.box.animate().translationX(dp(26 * d).toFloat()).scaleX(scale).scaleY(scale)
                .setStartDelay(0L).setDuration(if (animate) 380L else 0L)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
            c.title.animate().cancel()
            c.title.alpha = 1f; c.title.translationY = 0f
            if (moved && d == 0) {
                c.title.alpha = 0f; c.title.translationY = dp(36).toFloat()
                c.title.animate().alpha(1f).translationY(0f).setStartDelay(120L).setDuration(360L).start()
            }
        }
        step = 0
    }

    private fun go(to: Int) {
        val previous = front
        front = (to + trails.size) % trails.size
        arrange(true, previous)
        refresh()
    }

    private inner class Card(val trail: SpecialTrail) {
        val box = FrameLayout(this@MainActivity)
        private val img = ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val canvas = TrailCanvasView(this@MainActivity).apply { releaseDelayMs = 300L }

        val title: TextView
        private var panel: View? = null

        fun closePanel() {
            val v = panel ?: return
            panel = null
            v.animate().translationY((v.height + dp(10)).toFloat()).setDuration(220L).withEndAction { box.removeView(v) }.start()
            if (trail == Prefs.trail(this@MainActivity)) TrailService.reload(this@MainActivity)
        }

        /** Lembar pengaturan yang muncul di DALAM kartu. */
        fun togglePanel() {
            if (panel != null) return closePanel()
            val v = panelView(trail, ::closePanel)
            panel = v
            // sedikit jarak dari tepi kartu
            box.addView(v, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(10), dp(10), dp(10), dp(10)) })
            v.translationY = box.height.toFloat()
            v.animate().translationY(0f).setDuration(300L).start()
            step = 0
        }

        val panelOpen get() = panel != null

        init {
            box.background = shape(color(M.attr.colorSurfaceInverse), 24)
            box.clipToOutline = true
            box.addView(img, FrameLayout.LayoutParams(-1, -1))
            box.addView(canvas, FrameLayout.LayoutParams(-1, -1))
            title = text(trail.title, 22f, color(M.attr.colorOnSurfaceInverse))
            title.setPadding(dp(20), dp(40), dp(20), dp(20))
            val base = color(M.attr.colorSurfaceInverse)
            title.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(base and 0x00FFFFFF, base))
            box.addView(title, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            canvas.setTrail(trail, Prefs.config(this@MainActivity, trail))
            load()
            gestures()
        }

        fun load() {
            img.setImageDrawable(null)
            val f = image(trail)
            if (f.exists()) try {
                if (Build.VERSION.SDK_INT >= 28)
                    img.setImageDrawable(ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { d, info, _ ->
                        d.setTargetSampleSize(max(1, info.size.width / 720))
                    })
                else img.setImageBitmap(BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 }))
            } catch (_: Exception) { }
        }

        private fun gestures() {
            var startX = 0f
            var swiped = false
            val detector = GestureDetector(this@MainActivity, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (!swiped) { if (front == trail.ordinal) togglePanel() else go(trail.ordinal) }
                    return true
                }
                override fun onLongPress(e: MotionEvent) {
                    if (!swiped && front == trail.ordinal && !panelOpen) pickImage(trail)
                }
            })
            box.setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { startX = e.rawX; swiped = false }
                val dx = e.rawX - startX
                if (abs(dx) > dp(16)) swiped = true
                detector.onTouchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > dp(40)) go(front + if (dx < 0) 1 else -1)
                true
            }
        }
    }

    private fun panelView(t: SpecialTrail, close: () -> Unit): View {
        val col = column().apply { setPadding(dp(12), dp(10), dp(12), dp(10)); isClickable = true }
        col.addView(text(t.title, 16f).apply { setPadding(dp(8), 0, 0, 0) })
        var cfg = Prefs.config(this, t)
        fun save(c: TrailConfig) { cfg = c; Prefs.setConfig(this, t, c); cards[t.ordinal].canvas.setTrail(t, c) }
        fun slider(title: String, from: Float, to: Float, step: Float, v: Float, change: (Float) -> Unit) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text(title, 12f).apply { setPadding(dp(8), 0, 0, 0) }, LinearLayout.LayoutParams(dp(72), -2))
            row.addView(Slider(this).apply {
                valueFrom = from; valueTo = to; stepSize = step
                value = (from + ((v - from) / step).roundToInt() * step).coerceIn(from, to)
                addOnChangeListener { _, x, user -> if (user) change(x) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(row, lp())
        }
        slider(L.t("Ukuran"), 0.5f, 2f, 0.05f, cfg.size) { save(cfg.copy(size = it)) }
        if (t == SpecialTrail.KUPU) {
            slider(L.t("Jam"), 0.5f, 2f, 0.05f, cfg.clock) { save(cfg.copy(clock = it)) }
            slider(L.t("Bros"), 0.5f, 2f, 0.05f, cfg.bros) { save(cfg.copy(bros = it)) }
            slider(L.t("Sayap"), 0.5f, 2f, 0.05f, cfg.wing) { save(cfg.copy(wing = it)) }
        }
        if (t == SpecialTrail.ROBIN) {
            slider(L.t("Partikel"), 0.25f, 2f, 0.25f, cfg.amount) { save(cfg.copy(amount = it)) }
            col.addView(MaterialSwitch(this).apply {
                text = L.t("Suara piano & lagu"); isChecked = Prefs.robinSound(this@MainActivity); setPadding(dp(8), 0, dp(8), 0)
                setOnCheckedChangeListener { _, on -> Prefs.setRobinSound(this@MainActivity, on) }
            }, lp())
            slider(L.t("Volume"), 0f, 1f, 0.05f, Prefs.robinVolume(this)) { Prefs.setRobinVolume(this, it) }
        }
        if (t == SpecialTrail.JIXUAN) {
            slider(L.t("Partikel"), 0.25f, 2f, 0.25f, cfg.amount) { save(cfg.copy(amount = it)) }
            slider(L.t("Kepakan"), 0.25f, 2f, 0.05f, cfg.speed) { save(cfg.copy(speed = it)) }
        }
        if (t == SpecialTrail.YUGIOH) col.addView(MaterialSwitch(this).apply {
            text = L.t("Aura kartu"); isChecked = cfg.aura; setPadding(dp(8), 0, dp(8), 0)
            setOnCheckedChangeListener { _, on -> save(cfg.copy(aura = on)) }
        }, lp())
        else if (t != SpecialTrail.MASK && t != SpecialTrail.LV999 && t != SpecialTrail.KUPU && t != SpecialTrail.ROBIN && t != SpecialTrail.JIXUAN) slider(L.t("Hue"), 0f, 359f, 1f, cfg.hue.toFloat()) { save(cfg.copy(hue = it.roundToInt())) }
        slider(L.t("Panjang"), 0.5f, 2f, 0.05f, cfg.length) { save(cfg.copy(length = it)) }
        slider(L.t("Pudar"), 0.5f, 2f, 0.05f, cfg.fade) { save(cfg.copy(fade = it)) }
        val buttons = LinearLayout(this)
        buttons.addView(MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = L.t("Gambar"); setOnClickListener { close(); pickImage(t) }
        })
        col.addView(buttons, lp(4))
        return ScrollView(this).apply {
            background = shape(color(M.attr.colorSurface), 24)
            clipToOutline = true
            addView(col)
        }
    }

    /** Splash: logo muncul memantul, jejak sentuh mengitarinya, lalu memudar. */
    private fun splash() {
        val layer = FrameLayout(this).apply { setBackgroundColor(color(M.attr.colorSurfaceInverse)); isClickable = true }
        val trail = TrailCanvasView(this).apply { releaseDelayMs = 200L }
        trail.setActive(this)
        val logo = ImageView(this).apply { setImageResource(R.mipmap.ic_launcher); scaleX = 0f; scaleY = 0f; rotation = -90f }
        val name = text("Custom Tap Trail", 24f, color(M.attr.colorOnSurfaceInverse)).apply { alpha = 0f; translationY = dp(24).toFloat() }
        layer.addView(trail, FrameLayout.LayoutParams(-1, -1))
        layer.addView(logo, FrameLayout.LayoutParams(dp(112), dp(112), Gravity.CENTER))
        layer.addView(name, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = dp(190) })
        addContentView(layer, ViewGroup.LayoutParams(-1, -1))
        logo.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(700L)
            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        name.animate().alpha(1f).translationY(0f).setStartDelay(500L).setDuration(400L).start()
        var started = false
        ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 350L; duration = 1100L
            addUpdateListener {
                val p = it.animatedValue as Float
                val a = p * 2 * PI - PI / 2
                val x = trail.width / 2f + dp(96) * cos(a).toFloat()
                val y = trail.height / 2f + dp(96) * sin(a).toFloat()
                trail.demo(if (!started) MotionEvent.ACTION_DOWN else if (p < 1f) MotionEvent.ACTION_MOVE else MotionEvent.ACTION_CANCEL, x, y)
                started = true
            }
            start()
        }
        layer.animate().alpha(0f).setStartDelay(1800L).setDuration(300L)
            .withEndAction { (layer.parent as? ViewGroup)?.removeView(layer) }.start()
    }

    // ── Pengaturan ──
    private fun settingsPage(): View {
        val col = column().apply { setPadding(dp(20), dp(20), dp(20), dp(24)) }
        col.addView(text(L.t("Pengaturan"), 20f).apply { gravity = Gravity.CENTER }, lp())
        val app = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        app.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(dp(64), dp(64)))
        val names = column().apply { setPadding(dp(16), 0, 0, 0) }
        names.addView(text("Custom Tap Trail", 22f))
        names.addView(text("${L.t("Versi")} ${BuildConfig.VERSION_NAME}", 14f, color(M.attr.colorOnSurfaceVariant)))
        app.addView(names)
        col.addView(app, lp(24))

        fun icon(tv: TextView, res: Int) {
            tv.setCompoundDrawablesRelativeWithIntrinsicBounds(res, 0, 0, 0)
            tv.compoundDrawablePadding = dp(16)
            tv.compoundDrawableTintList = ColorStateList.valueOf(color(M.attr.colorOnSurfaceVariant))
        }
        col.addView(text(L.t("Jejak sentuh"), 14f, color(M.attr.colorOnSurfaceVariant)), lp(28))
        fun toggle(s: String, res: Int, init: Boolean, set: (Boolean) -> Unit) = col.addView(MaterialSwitch(this).apply {
            text = s; textSize = 16f; isChecked = init; minHeight = dp(68); setPadding(dp(16), 0, dp(16), 0); icon(this, res)
            setOnCheckedChangeListener { _, on -> set(on); TrailService.reload(this@MainActivity) }
        }, lp())
        toggle(L.t("Sembunyikan Show taps bawaan"), R.drawable.ic_hide, Prefs.hideTaps(this)) { Prefs.setHideTaps(this, it) }
        toggle(L.t("Pulihkan Show taps saat mati"), R.drawable.ic_restore, Prefs.restoreTaps(this)) { Prefs.setRestoreTaps(this, it) }
        toggle(L.t("Trail pekat penuh"), R.drawable.ic_trail, Prefs.solid(this)) { Prefs.setSolid(this, it) }
        toggle(L.t("Suara \"ehe\" (Paimon)"), R.drawable.ic_sound, Prefs.sound(this)) { Prefs.setSound(this, it) }

        // tidak memakai toggle() karena perlu meminta izin dulu
        val music = MaterialSwitch(this).apply {
            text = L.t("Equalizer ikuti musik"); textSize = 16f; minHeight = dp(68); setPadding(dp(16), 0, dp(16), 0)
            icon(this, R.drawable.ic_sound)
            isChecked = Prefs.musicEq(this@MainActivity) && MusicLevel.allowed(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                if (on && !MusicLevel.allowed(this@MainActivity)) audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                else setMusicEq(on)
            }
        }
        musicSwitch = music
        col.addView(music, lp())
        musicStatus = text("", 12f, color(M.attr.colorOnSurfaceVariant)).apply { setPadding(dp(56), 0, dp(16), 0) }
        col.addView(musicStatus, lp())

        col.addView(MaterialSwitch(this).apply {
            text = L.t("Rekam log"); textSize = 16f; minHeight = dp(68); setPadding(dp(16), 0, dp(16), 0)
            icon(this, R.drawable.ic_info)
            isChecked = LogRecorder.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, on -> LogRecorder.setEnabled(this@MainActivity, on) }
        }, lp())

        col.addView(text(L.t("Lainnya"), 14f, color(M.attr.colorOnSurfaceVariant)), lp(20))
        val box = column().apply { background = shape(color(M.attr.colorSecondaryContainer), 24) }
        fun row(s: String, res: Int, click: () -> Unit) {
            val r = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(20), 0); setOnClickListener { click() }
            }
            val label = text(s, 16f, color(M.attr.colorOnSecondaryContainer)).also { icon(it, res) }
            r.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(text("›", 24f, color(M.attr.colorOnSecondaryContainer)))
            box.addView(r, lp(0, dp(60)))
        }
        row(L.t("Bahasa"), R.drawable.ic_language) {
            MaterialAlertDialogBuilder(this).setTitle(L.t("Bahasa"))
                .setSingleChoiceItems(L.names, L.lang) { d, i ->
                    d.dismiss(); L.set(this, i); TrailService.reload(this); recreate()
                }.show()
        }
        row(L.t("Hubungkan ADB"), R.drawable.ic_link) { adbChooser() }
        row(L.t("Opsi Developer"), R.drawable.ic_code) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (_: Exception) { toast(L.t("Opsi Developer belum aktif")) }
        }
        row(L.t("Tes root"), R.drawable.ic_root) {
            Thread { val ok = Privileged.rootAvailable()
                runOnUiThread { toast(if (ok) L.t("Root tersedia") else L.t("Root tidak tersedia")) } }.start()
        }
        row(L.t("Cek update"), R.drawable.ic_update) { checkUpdate() }
        // progres unduhan update muncul tepat di bawah baris "Cek update"
        val upd = column().apply { setPadding(dp(20), 0, dp(20), dp(12)); visibility = View.GONE }
        updText = text("", 14f, color(M.attr.colorOnSecondaryContainer))
        updBar = LinearProgressIndicator(this).apply { max = 100; visibility = View.GONE }
        updBtn = MaterialButton(this).apply { visibility = View.GONE; setOnClickListener { updAction() } }
        upd.addView(updText, lp())
        upd.addView(updBar, lp(8))
        upd.addView(updBtn, lp(8))
        box.addView(upd, lp())
        updBlock = upd
        // daftar APK yang sudah diunduh tapi belum dipasang
        dlBox = column().apply { setPadding(dp(20), 0, dp(20), dp(8)); visibility = View.GONE }
        box.addView(dlBox, lp())
        refreshDownloaded()
        row(L.t("Lihat log"), R.drawable.ic_code) { showLog() }
        row(L.t("Tentang"), R.drawable.ic_info) {
            dialog(L.t("Tentang"), "Custom Tap Trail ${BuildConfig.VERSION_NAME}\n" + L.t("Pengganti Show taps dengan jejak sentuhan. Jejak berasal dari Geez Launcher.\nLisensi GPL-3.0."))
        }
        row(L.t("Kredit library"), R.drawable.ic_heart) {
            dialog(L.t("Kredit library"), "AndroidX (Apache 2.0)\nMaterial Components (Apache 2.0)\nKotlin (Apache 2.0)\nShizuku API oleh RikkaApps (MIT)\nlibadb-android oleh Muntashir Al-Islam\nBouncy Castle (lisensi Bouncy Castle)\nConscrypt (Apache 2.0)\nData kartu: YGOPRODeck\nBelakang kartu: Yugipedia/Fandom")
        }
        col.addView(box, lp(8))
        return ScrollView(this).apply { addView(col) }
    }

    private fun showCrashReport() {
        val report = CrashLog.take(this) ?: return
        MaterialAlertDialogBuilder(this).setTitle(L.t("Aplikasi sempat crash")).setMessage(report)
            .setPositiveButton(L.t("Salin")) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
            }
            .setNegativeButton(L.t("Tutup"), null).show()
    }

    private fun showLog() {
        val log = LogRecorder.read(this)
        if (log.isBlank()) return toast(L.t("Log masih kosong. Nyalakan Rekam log dulu."))
        MaterialAlertDialogBuilder(this).setTitle("Log").setMessage(log.takeLast(4000))
            .setPositiveButton(L.t("Bagikan")) { _, _ ->
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log), "Log"))
            }
            .setNegativeButton(L.t("Salin")) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("log", log))
            }
            .setNeutralButton(L.t("Hapus")) { _, _ -> LogRecorder.clear(this) }.show()
    }

    private fun dialog(title: String, msg: String) {
        MaterialAlertDialogBuilder(this).setTitle(title).setMessage(msg).setPositiveButton(L.t("Tutup"), null).show()
    }

    private fun pickImage(t: SpecialTrail) {
        pickFor = t
        if (!image(t).exists()) return picker.launch("image/*")
        MaterialAlertDialogBuilder(this).setTitle(L.t("Gambar kartu"))
            .setItems(arrayOf(L.t("Pilih gambar lain"), L.t("Hapus gambar"))) { _, i ->
                if (i == 0) picker.launch("image/*") else { image(t).delete(); cards[t.ordinal].load() }
            }.show()
    }

    private fun applyTrail(t: SpecialTrail) {
        Prefs.setTrail(this, t)
        Prefs.setUseGeez(this, false)
        startOrReload()
    }

    private fun startOrReload() {
        if (!Settings.canDrawOverlays(this)) { toast(L.t("Beri izin tampil di atas aplikasi lain dulu")); openOverlay() }
        else if (TrailService.running) TrailService.reload(this)
        else { TrailService.start(this); askIgnoreBattery() }
        ui.postDelayed({ refresh() }, 600)
    }

    /** Minta dikecualikan dari optimasi baterai supaya layanan tidak mudah dimatikan. */
    @android.annotation.SuppressLint("BatteryLife")
    private fun askIgnoreBattery() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Throwable) { }
    }

    /** Titik status: hijau aktif, kuning memulai, merah gagal, abu-abu mati. */
    private fun refresh() {
        val s = TrailService.status
        val c = when {
            !TrailService.running -> color(M.attr.colorOutlineVariant)
            s.startsWith("Aktif") -> 0xFF2E9D4E.toInt()
            s.startsWith("Memulai") -> 0xFFE8A100.toInt()
            else -> color(androidx.appcompat.R.attr.colorError)
        }
        dot.background = shape(c, 7)
        musicStatus?.let { if (it.isShown) it.text = MusicLevel.status() }
        val on = TrailService.running
        val geez = Prefs.useGeez(this)
        applyBtn.text = if (on && !geez && trails[front] == Prefs.trail(this)) L.t("Diterapkan ✓") else L.t("Terapkan")
        geezApply.text = if (on && geez && geezSlots == listOf(Prefs.geez(this)) + Prefs.geezExtra(this)) L.t("Diterapkan ✓") else L.t("Terapkan")
    }

    private fun statusDialog() {
        val shizuku = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        val (label, action) = when {
            !Settings.canDrawOverlays(this) -> L.t("Beri izin overlay") to { openOverlay() }
            Privileged.shizukuGranted() || Adb.paired -> null to {}
            Privileged.shizukuRunning() -> L.t("Beri izin Shizuku") to {
                try { Shizuku.requestPermission(100) } catch (_: Throwable) { }
            }
            shizuku != null -> L.t("Buka Shizuku") to { startActivity(shizuku) }
            else -> L.t("Hubungkan ADB") to { adbChooser() }
        }
        val b = MaterialAlertDialogBuilder(this).setTitle(L.t("Status"))
            .setMessage(if (TrailService.running) L.status(TrailService.status) else L.t("Trail mati. Pilih kartu lalu tekan Terapkan."))
            .setPositiveButton(L.t("Tutup"), null)
        if (label != null) b.setNeutralButton(label) { _, _ -> action() }
        if (TrailService.running) b.setNegativeButton(L.t("Matikan trail")) { _, _ -> TrailService.stop(this); ui.postDelayed({ refresh() }, 400) }
        b.show()
    }

    /** Dua cara ADB: Wireless debugging (ada notifikasi wireless) atau USB lewat `adb tcpip 5555` (tanpa notifikasi). */
    private fun adbChooser() {
        val mark = " ✓"
        val labels = arrayOf(
            "Wireless debugging" + if (Adb.paired && !Adb.usbMode) mark else "",
            "USB (adb tcpip)" + if (Adb.paired && Adb.usbMode) mark else "")
        MaterialAlertDialogBuilder(this).setTitle(L.t("Mode ADB"))
            .setItems(labels) { _, i -> if (i == 0) pairAdb() else usbAdb() }.show()
    }

    private fun usbAdb() {
        MaterialAlertDialogBuilder(this).setTitle("USB (adb tcpip)")
            .setMessage(L.t("Cara pakai:\n\n1. Di HP: buka Tentang ponsel, ketuk Nomor build 7x, lalu di Opsi Developer aktifkan USB debugging.\n2. Di PC: unduh Android SDK Platform-Tools dari developer.android.com, lalu ekstrak.\n3. Sambungkan HP ke PC dengan kabel data.\n4. Buka terminal/CMD di folder platform-tools, ketik:\n\nadb devices\n\nIzinkan dialog debugging di HP. Di Linux/macOS pakai ./adb\n\n5. Lalu ketik:\n\nadb tcpip 5555\n\n6. Tekan Sambungkan di bawah, lalu izinkan dialog debugging (centang \"Selalu izinkan\"). Kabel boleh dicabut.\n\n7. Opsional, supaya trail pekat penuh (Android 12+):\n\nadb shell settings put global maximum_obscuring_opacity_for_touch 1.0\n\nMatikan lalu nyalakan lagi trail. Nilai ini tetap tersimpan dan melonggarkan perlindungan overlay untuk semua aplikasi. Untuk mengembalikan:\n\nadb shell settings delete global maximum_obscuring_opacity_for_touch\n\nCatatan: ulangi langkah 3-6 setelah HP restart. Port 5555 tetap terbuka di jaringan sampai HP restart atau Anda menjalankan \"adb usb\", jadi hindari Wi-Fi umum."))
            .setPositiveButton(L.t("Sambungkan")) { _, _ ->
                toast(L.t("Menghubungkan…"))
                Thread {
                    val ok = Adb.connectUsb()
                    runOnUiThread {
                        toast(if (ok) L.t("ADB USB terhubung") else L.t("ADB USB gagal. Pastikan sudah menjalankan \"adb tcpip 5555\" dari PC, lalu izinkan dialog debugging."))
                        if (ok) { TrailService.reload(this); ui.postDelayed({ refresh() }, 600) }
                    }
                }.start()
            }
            .setNegativeButton(L.t("Batal"), null).show()
    }

    private fun pairAdb() {
        if (Build.VERSION.SDK_INT < 30) return toast(L.t("Butuh Android 11 ke atas"))
        if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
            return toast(L.t("Izinkan notifikasi Touch Trail dulu"))
        startForegroundService(Intent(this, PairService::class.java))
        toast(L.t("Nyalakan Wireless debugging, lalu pilih Pair with pairing code"))
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        catch (_: Exception) { toast(L.t("Aktifkan Opsi Developer dulu")) }
    }

    private fun openOverlay() =
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    // ── Update dalam aplikasi ──

    private fun showUpd(msg: String, bar: Int? = null, btn: String? = null, action: () -> Unit = {}) {
        updBlock?.visibility = View.VISIBLE
        updText.text = msg
        updBar.visibility = if (bar == null) View.GONE else View.VISIBLE
        if (bar != null) updBar.setProgressCompat(bar, true)
        updBtn.visibility = if (btn == null) View.GONE else View.VISIBLE
        if (btn != null) updBtn.text = btn
        updAction = action
    }

    /** Daftar "Terunduh": tiap APK yang belum terpasang punya tombol Pasang dan Hapus. */
    private fun refreshDownloaded() {
        val box = dlBox ?: return
        box.removeAllViews()
        val files = Updater.downloaded(this)
        box.visibility = if (files.isEmpty()) View.GONE else View.VISIBLE
        if (files.isEmpty()) return
        box.addView(text(L.t("Terunduh"), 13f, color(M.attr.colorOnSecondaryContainer)), lp())
        files.forEach { f ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text("v${Updater.tagOf(f)} · ${mb(f.length())}", 15f, color(M.attr.colorOnSecondaryContainer)), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                text = L.t("Hapus"); setOnClickListener { f.delete(); refreshDownloaded() }
            })
            row.addView(MaterialButton(this).apply {
                text = L.t("Pasang"); setOnClickListener { installApk(f) }
            })
            box.addView(row, lp(4))
        }
    }

    private fun installApk(f: java.io.File) {
        // jangan force close: tampilkan penyebabnya supaya bisa dilaporkan
        try {
            if (!Updater.install(this, f)) toast(L.t("Izinkan pemasangan dari aplikasi ini, lalu tekan Pasang"))
        } catch (e: Throwable) {
            dialog(L.t("Gagal memasang"), e.toString())
        }
    }

    private fun mb(b: Long) = String.format(Locale.US, "%.1f MB", b / 1048576.0)

    private fun checkUpdate() {
        if (downloading) return
        val repo = BuildConfig.REPO
        if (repo.isEmpty()) return toast(L.t("Cek update hanya aktif di APK dari GitHub Actions"))
        toast(L.t("Memeriksa…"))
        Thread {
            try {
                val info = Updater.check(repo)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (info == null) { updBlock?.visibility = View.GONE; toast(L.t("Sudah versi terbaru")) }
                    else {
                        if (Updater.isReady(this, info)) {
                            val f = Updater.fileFor(this, info.tag)
                            refreshDownloaded()
                            showUpd("${L.t("Unduhan selesai")}: v${info.tag}", null, L.t("Pasang")) { installApk(f) }
                            return@runOnUiThread
                        }
                        showUpd("${L.t("Update tersedia")}: v${info.tag}", null, L.t("Unduh")) { startDownload(info) }
                        MaterialAlertDialogBuilder(this).setTitle("Update: ${info.tag}")
                            .setPositiveButton(L.t("Unduh")) { _, _ -> startDownload(info) }
                            .setNegativeButton(L.t("Nanti"), null).show()
                    }
                }
            } catch (_: Exception) { runOnUiThread { toast(L.t("Gagal memeriksa update")) } }
        }.start()
    }

    private fun startDownload(info: Updater.Info) {
        if (downloading) return
        if (info.apkUrl == null) { toast(L.t("Rilis tidak berisi APK")); return open(info.pageUrl) }
        if (Updater.isReady(this, info)) return installApk(Updater.fileFor(this, info.tag))
        downloading = true
        showUpd("${L.t("Mengunduh")} v${info.tag}… 0%", 0)
        Thread {
            try {
                val f = Updater.download(this, info) { done, total ->
                    runOnUiThread {
                        val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        val size = if (total > 0) "${mb(done)} / ${mb(total)}" else mb(done)
                        showUpd("${L.t("Mengunduh")} v${info.tag}… $pct% ($size)", pct)
                    }
                }
                runOnUiThread {
                    downloading = false
                    refreshDownloaded()
                    val install: () -> Unit = { installApk(f) }
                    showUpd("${L.t("Unduhan selesai")}: v${info.tag}", 100, L.t("Pasang"), install)
                    if (!isFinishing && !isDestroyed) install()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    downloading = false
                    showUpd("${L.t("Gagal mengunduh")}: ${t.message ?: t}", null, L.t("Unduh")) { startDownload(info) }
                }
            }
        }.start()
    }
}
