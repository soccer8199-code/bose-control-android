package com.bosecontrol.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bosecontrol.BuildConfig
import com.bosecontrol.MainActivity
import com.bosecontrol.bmap.protocol.AncControlType
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.protocol.UniversalPresetAdapter
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.service.BoseActionService

class BoseWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action.isNullOrBlank()) return

        val appCtx = context.applicationContext
        if (!AppPreferences(appCtx).hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)) {
            BoseWidgetUpdater.refreshAll(appCtx)
            runCatching {
                appCtx.startActivity(
                    Intent(appCtx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(MainActivity.EXTRA_OPEN_PRO_PAYWALL, true)
                        putExtra(MainActivity.EXTRA_PAYWALL_FEATURE_LABEL, "홈 화면 위젯")
                    }
                )
            }
            return
        }

        // Optimistic immediate UI update so the One UI widget responds instantaneously on tap
        applyOptimisticUpdate(appCtx, intent)
        BoseWidgetUpdater.refreshAll(appCtx)

        BoseActionService.dispatch(context, intent)
    }

    private fun applyOptimisticUpdate(context: Context, intent: Intent) {
        val prefs = AppPreferences(context)
        val cur = prefs.loadCachedState()
        val updated = when (intent.action) {
            BoseActionService.ACTION_SET_ANC -> {
                val lvl = AncBarLogic.clampAnc(intent.getIntExtra(BoseActionService.EXTRA_ANC_LEVEL, cur.ancLevel))
                if (cur.ancControlType == AncControlType.ANR_1_6) {
                    val mapped = UniversalPresetAdapter.mapWidgetAncToAnrMode(lvl)
                    cur.copy(
                        ancLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(mapped),
                        anrMode = mapped,
                        windBlock = mapped == AnrMode.WIND,
                        activePresetId = null,
                        activePresetName = null,
                        statusBadge = "ANR ${mapped.shortLabelKo}",
                        isBusy = true
                    )
                } else {
                    cur.copy(
                        ancLevel = lvl,
                        activePresetId = null,
                        activePresetName = null,
                        statusBadge = "ANC $lvl",
                        isBusy = true
                    )
                }
            }
            BoseActionService.ACTION_STEP_ANC -> {
                val delta = intent.getIntExtra(BoseActionService.EXTRA_ANC_DELTA, 0)
                if (cur.ancControlType == AncControlType.ANR_1_6) {
                    val order = listOf(AnrMode.OFF, AnrMode.LOW, AnrMode.WIND, AnrMode.HIGH)
                    val idx = order.indexOf(cur.anrMode).coerceAtLeast(0)
                    val nextMode = order[(idx + if (delta >= 0) 1 else -1).coerceIn(0, order.lastIndex)]
                    cur.copy(
                        ancLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(nextMode),
                        anrMode = nextMode,
                        windBlock = nextMode == AnrMode.WIND,
                        activePresetId = null,
                        activePresetName = null,
                        statusBadge = "ANR ${nextMode.shortLabelKo}",
                        isBusy = true
                    )
                } else {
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
            }
            BoseActionService.ACTION_APPLY_PRESET -> {
                val presetId = intent.getStringExtra(BoseActionService.EXTRA_PRESET_ID)
                val preset = prefs.loadSituationPresets().firstOrNull { it.id == presetId }
                if (preset != null) {
                    val nextAnr = if (cur.ancControlType == AncControlType.ANR_1_6) {
                        UniversalPresetAdapter.mapPresetToAnrMode(preset.ancLevel, preset.windBlock)
                    } else {
                        cur.anrMode
                    }
                    val nextAnc = if (cur.ancControlType == AncControlType.ANR_1_6) {
                        UniversalPresetAdapter.anrModeToDisplayAncLevel(nextAnr)
                    } else {
                        AncBarLogic.clampAnc(preset.ancLevel)
                    }
                    cur.copy(
                        ancLevel = nextAnc,
                        anrMode = nextAnr,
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
