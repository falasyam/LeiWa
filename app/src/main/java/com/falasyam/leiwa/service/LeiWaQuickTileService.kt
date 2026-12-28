package com.falasyam.leiwa.service

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.falasyam.leiwa.MainActivity

/**
 * Quick Settings Tile to launch LeiWa directly in PRO mode from the Android notification shade.
 */
class LeiWaQuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "LeiWa PRO"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("leiwa_mode", "PRO")
        }
        startActivityAndCollapse(intent)
    }
}
