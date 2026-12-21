package com.bosecontrol.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.service.BoseActionService

class BoseWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action.isNullOrBlank()) return

        // Optimistic immediate UI update so the One UI widget responds instantaneously on tap
        applyOptimisticUpdate(context.applicationContext, intent)
        BoseWidgetUpdater.refreshAll(context.applicationContext)

        BoseActionService.dispatch(context, intent)
    }

    private fun applyOptimisticUpdate(context: Context, intent: Intent) {
        val prefs = AppPreferences(context)
        val cur = prefs.loadCachedState()
        val updated = when (intent.action) {
            BoseActionService.ACTION_SET_ANC -> {
                val lvl = AncBarLogic.clampAnc(intent.getIntExtra(BoseActionService.EXTRA_ANC_LEVEL, cur.ancLevel))
                cur.copy(
                    ancLevel = lvl,
                    activePresetId = null,
                    activePresetName = null,
                    statusBadge = "ANC $lvl",
                    isBusy = true
                )
            }
            BoseActionService.ACTION_STEP_ANC -> {
                val delta = intent.getIntExtra(BoseActionService.EXTRA_ANC_DELTA, 0)
                val target = if (delta >= 0) {
                    AncBarLogic.stepUp(cur.ancLevel, delta)
                } else {
                    AncBarLogic.stepDown(cur.ancLevel, -delta)
                }
                cur.copy(
                    ancLevel = target,
                    activePresetId = null,
                    activePresetName = null,
                    statusBadge = "ANC $target",
                    isBusy = true
                )
            }
            BoseActionService.ACTION_APPLY_PRESET -> {
                val presetId = intent.getStringExtra(BoseActionService.EXTRA_PRESET_ID)
                val preset = prefs.loadSituationPresets().firstOrNull { it.id == presetId }
                if (preset != null) {
                    cur.copy(
                        ancLevel = AncBarLogic.clampAnc(preset.ancLevel),
                        spatial = preset.spatial,
                        windBlock = preset.windBlock,
                        activeSense = preset.activeSense,
                        activePresetId = preset.id,
                        activePresetName = preset.shortName,
                        statusBadge = preset.shortName,
                        isBusy = true
                    )
                } else {
                    cur.copy(isBusy = true)
                }
            }
            BoseActionService.ACTION_CYCLE_SPATIAL -> {
                val next = AncBarLogic.nextSpatial(cur.spatial)
                cur.copy(spatial = next, activePresetId = null, activePresetName = null, isBusy = true)
            }
            BoseActionService.ACTION_TOGGLE_WIND -> {
                cur.copy(windBlock = !cur.windBlock, activePresetId = null, activePresetName = null, isBusy = true)
            }
            BoseActionService.ACTION_REFRESH -> cur.copy(isBusy = true)
            else -> return
        }
        prefs.saveCachedState(updated)
    }
}
