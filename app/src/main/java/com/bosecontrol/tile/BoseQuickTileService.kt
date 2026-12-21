package com.bosecontrol.tile

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.service.BoseActionService

class BoseQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(BoseActionService.ACTION_CYCLE_TILE_PRESET)
        BoseActionService.dispatch(applicationContext, intent)
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val state = AppPreferences(applicationContext).loadCachedState()
        val label = state.activePresetName ?: "Bose 프리셋"
        tile.label = label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bat = state.batteryPercent?.let { " · $it%" } ?: ""
            tile.subtitle = "ANC ${state.ancLevel}$bat"
        }
        tile.state = if (state.connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, BoseQuickTileService::class.java))
            }
        }
    }
}
