package com.ian.touchtrail

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/**
 * Kanvas yang menggambar satu [Trail] untuk tiap jari. Dipakai dua cara:
 *  - overlay layar penuh di [TrailService], diumpani koordinat layar lewat [pointer];
 *  - pratinjau di MainActivity ([selfTouch] = true), diumpani sentuhan view itu sendiri.
 */
class TrailCanvasView(ctx: Context) : View(ctx) {
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val loc = IntArray(2)

    /** Satu jari beserta jejaknya. Setelah jari lepas, jejaknya dipakai ulang oleh sentuhan berikutnya. */
    private class Finger(val slot: Int, val trail: Trail) {
        var id = -1
        var down = false
        var pathLen = 0f
        var lx = 0f
        var ly = 0f
    }

    private val fingers = ArrayList<Finger>()
    private var newTrail: (Int) -> Trail = { SpecialTrail.ASTEROID.create(density) }

    /** Urutan jari (0 = pertama) yang ditiru goresan contoh. */
    var demoSlot = 0

    var ink: Int = Color.WHITE
    var selfTouch = false

    /** Jeda sebelum jejak mulai memudar setelah jari lepas. */
    var releaseDelayMs = 120L

    /** Jejak akan dibuang atau view dilepas: hentikan suara milik jari yang masih menempel. */
    private fun unpressAll() { fingers.forEach { it.trail.unpress() } }

    override fun onDetachedFromWindow() {
        unpressAll()
        super.onDetachedFromWindow()
    }

    fun setTrail(t: SpecialTrail, cfg: TrailConfig) {
        unpressAll()
        fingers.clear()
        newTrail = { t.create(density, cfg).also { it.ink = ink } }
        invalidate()
    }

    /** [extra] = trail jari ke-2 dan seterusnya; jari di luar daftar memakai [t]. */
    fun setTrail(t: GeezTrail, cfg: TrailConfig, extra: List<GeezTrail> = emptyList()) {
        unpressAll()
        fingers.clear()
        newTrail = { slot -> (extra.getOrNull(slot - 1) ?: t).create(density, cfg).also { it.ink = ink } }
        invalidate()
    }

    /** Pasang jejak yang sedang diterapkan di Prefs (Geez Trail atau Special Trail). */
    fun setActive(c: Context) {
        if (Prefs.useGeez(c)) setTrail(Prefs.geez(c), Prefs.geezConfig(c), Prefs.geezExtra(c))
        else Prefs.trail(c).let { setTrail(it, Prefs.config(c, it)) }
    }

    /** Koordinat dalam piksel LAYAR (bukan koordinat view); dari [TouchReader]. */
    fun pointer(action: Int, id: Int, screenX: Float, screenY: Float) {
        getLocationOnScreen(loc)
        feed(action, id, screenX - loc[0], screenY - loc[1])
    }

    /** Goresan contoh untuk pratinjau, koordinat view. */
    fun demo(action: Int, x: Float, y: Float) = feed(action, 99, x, y)

    private fun feed(action: Int, id: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                // urutan jari = nomor terkecil yang belum dipakai jari lain yang masih menempel
                val slot = if (id == 99) demoSlot
                    else (0 until MAX_FINGERS).firstOrNull { n -> fingers.none { it.down && it.slot == n } } ?: return
                val f = fingers.firstOrNull { !it.down && it.slot == slot } ?: run {
                    if (fingers.size >= MAX_FINGERS) fingers.indexOfFirst { !it.down }.let { if (it < 0) return else fingers.removeAt(it) }
                    Finger(slot, newTrail(slot)).also { fingers.add(it) }
                }
                f.id = id; f.down = true; f.pathLen = 0f; f.lx = x; f.ly = y
                f.trail.begin(x, y, now)
                if (id != 99) f.trail.press()
            }
            MotionEvent.ACTION_MOVE -> fingers.firstOrNull { it.down && it.id == id }?.let { f ->
                f.pathLen += hypot(x - f.lx, y - f.ly); f.lx = x; f.ly = y
                f.trail.add(x, y, now)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                for (f in fingers) if (f.down && (id < 0 || f.id == id)) {
                    f.down = false
                    f.trail.unpress()
                    f.trail.end()
                    // sama seperti di Geez Launcher: "lift" (suara Paimon) hanya untuk goresan, bukan ketukan
                    if (action == MotionEvent.ACTION_UP && f.pathLen >= slop * 2f) f.trail.lift()
                    if (action == MotionEvent.ACTION_UP && f.pathLen < slop * 2f) f.trail.tap()
                    f.trail.release(now + releaseDelayMs)
                }
        }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!selfTouch) return false
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                feed(MotionEvent.ACTION_DOWN, e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) {
                val id = e.getPointerId(p)
                for (h in 0 until e.historySize) feed(MotionEvent.ACTION_MOVE, id, e.getHistoricalX(p, h), e.getHistoricalY(p, h))
                feed(MotionEvent.ACTION_MOVE, id, e.getX(p), e.getY(p))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                feed(MotionEvent.ACTION_UP, e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_CANCEL -> feed(MotionEvent.ACTION_CANCEL, -1, 0f, 0f)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        var again = false
        for (f in fingers) {
            if (!f.trail.isActive()) continue
            f.trail.draw(canvas, now)
            if (f.trail.isActive()) again = true
        }
        if (again) postInvalidateOnAnimation()
    }

    private companion object { const val MAX_FINGERS = 10 }
}
