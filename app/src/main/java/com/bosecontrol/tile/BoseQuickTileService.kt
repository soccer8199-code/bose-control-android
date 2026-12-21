package com.bosecontrol.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.bosecontrol.BuildConfig
import com.bosecontrol.MainActivity
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.service.BoseActionService

class BoseQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val proUnlocked = AppPreferences(applicationContext).hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        if (!proUnlocked) {
            val paywallIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_PRO_PAYWALL, true)
                putExtra(MainActivity.EXTRA_PAYWALL_FEATURE_LABEL, "퀵세팅 타일")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    applicationContext,
                    9400,
                    paywallIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(paywallIntent)
            }
            syncTileUi()
            return
        }

        val intent = Intent(BoseActionService.ACTION_CYCLE_TILE_PRESET)
        BoseActionService.dispatch(applicationContext, intent)
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val prefs = AppPreferences(applicationContext)
        val proUnlocked = prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        if (!proUnlocked) {
            tile.label = "QCTap Pro"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "잠금 해제 필요"
            }
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
            return
        }

        val state = prefs.loadCachedState()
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
