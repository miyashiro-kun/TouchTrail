package com.ian.touchtrail

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Tombol Quick Settings untuk menyalakan/mematikan trail tanpa membuka aplikasi. */
class TrailTileService : TileService() {

    companion object {
        /** Minta sistem memperbarui tampilan tile. */
        fun refresh(c: Context) {
            try { TileService.requestListeningState(c, ComponentName(c, TrailTileService::class.java)) } catch (_: Throwable) { }
        }
    }

    override fun onStartListening() = show(TrailService.running)

    override fun onClick() {
        when {
            TrailService.running -> { TrailService.stop(this); show(false) }
            !Settings.canDrawOverlays(this) -> openApp()
            else -> try { TrailService.start(this); show(true) } catch (_: Throwable) { openApp() }
        }
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(intent)
    }
}
