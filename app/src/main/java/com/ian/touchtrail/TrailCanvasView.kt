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
 * Kanvas yang menggambar satu [Trail]. Dipakai dua cara:
 *  - overlay layar penuh di [TrailService], diumpani koordinat layar lewat [pointer];
 *  - pratinjau di MainActivity ([selfTouch] = true), diumpani sentuhan view itu sendiri.
 */
class TrailCanvasView(ctx: Context) : View(ctx) {
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val loc = IntArray(2)

    private var trail: Trail = SpecialTrail.ASTEROID.create(density)
    private var down = false
    private var pathLen = 0f
    private var lx = 0f
    private var ly = 0f

    var ink: Int = Color.WHITE
    var selfTouch = false

    /** Jeda sebelum jejak mulai memudar setelah jari lepas. */
    var releaseDelayMs = 120L

    fun setTrail(t: SpecialTrail, cfg: TrailConfig) {
        trail.clear()
        down = false
        trail = t.create(density, cfg).also { it.ink = ink }
        invalidate()
    }

    /** Koordinat dalam piksel LAYAR (bukan koordinat view); dari [TouchReader]. */
    fun pointer(action: Int, screenX: Float, screenY: Float) {
        getLocationOnScreen(loc)
        feed(action, screenX - loc[0], screenY - loc[1])
    }

    private fun feed(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                down = true; pathLen = 0f; lx = x; ly = y
                trail.begin(x, y, now)
            }
            MotionEvent.ACTION_MOVE -> if (down) {
                pathLen += hypot(x - lx, y - ly); lx = x; ly = y
                trail.add(x, y, now)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (down) {
                down = false
                trail.end()
                // sama seperti di Geez Launcher: "lift" (suara Paimon) hanya untuk goresan, bukan ketukan
                if (action == MotionEvent.ACTION_UP && pathLen >= slop * 2f) trail.lift()
                trail.release(now + releaseDelayMs)
            }
        }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!selfTouch) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                feed(MotionEvent.ACTION_DOWN, e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.historySize) feed(MotionEvent.ACTION_MOVE, e.getHistoricalX(i), e.getHistoricalY(i))
                feed(MotionEvent.ACTION_MOVE, e.x, e.y)
            }
            MotionEvent.ACTION_UP -> feed(MotionEvent.ACTION_UP, e.x, e.y)
            MotionEvent.ACTION_CANCEL -> feed(MotionEvent.ACTION_CANCEL, e.x, e.y)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        trail.draw(canvas, now)
        if (trail.isActive(now)) postInvalidateOnAnimation()
    }
}
