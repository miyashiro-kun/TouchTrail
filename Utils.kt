package com.ian.touchtrail

import androidx.core.graphics.ColorUtils

/** Ganti alpha warna (0..1). Dipakai banyak jejak di Trails.kt. */
fun withAlpha(color: Int, a: Float): Int =
    ColorUtils.setAlphaComponent(color, (a.coerceIn(0f, 1f) * 255f).toInt())
