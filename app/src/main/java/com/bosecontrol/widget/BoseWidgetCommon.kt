package com.bosecontrol.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.bosecontrol.BuildConfig
import com.bosecontrol.MainActivity
import com.bosecontrol.R
import com.bosecontrol.bmap.protocol.AncControlType
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.bmap.widget.AncSlotVisual
import com.bosecontrol.bmap.widget.WidgetLayoutPolicy
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.service.BoseActionService

object BoseWidgetUpdater {

    val ANC_SEGMENT_IDS = intArrayOf(
        R.id.anc_seg_0,
        R.id.anc_seg_1,
        R.id.anc_seg_2,
        R.id.anc_seg_3,
        R.id.anc_seg_4,
        R.id.anc_seg_5,
        R.id.anc_seg_6,
        R.id.anc_seg_7,
        R.id.anc_seg_8,
        R.id.anc_seg_9,
        R.id.anc_seg_10
    )

    val FULL_PRESET_CONTAINER_IDS = intArrayOf(
        R.id.btn_preset_0,
        R.id.btn_preset_1,
        R.id.btn_preset_2,
        R.id.btn_preset_3,
        R.id.btn_preset_4,
        R.id.btn_preset_5
    )

    val FULL_PRESET_ICON_IDS = intArrayOf(
        R.id.preset_icon_0,
        R.id.preset_icon_1,
        R.id.preset_icon_2,
        R.id.preset_icon_3,
        R.id.preset_icon_4,
        R.id.preset_icon_5
    )

    val FULL_PRESET_LABEL_IDS = intArrayOf(
        R.id.preset_label_0,
        R.id.preset_label_1,
        R.id.preset_label_2,
        R.id.preset_label_3,
        R.id.preset_label_4,
        R.id.preset_label_5
    )

    val COMPACT_PRESET_IDS = intArrayOf(
        R.id.btn_compact_preset_0,
        R.id.btn_compact_preset_1,
        R.id.btn_compact_preset_2,
        R.id.btn_compact_preset_3
    )

    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val fullIds = manager.getAppWidgetIds(ComponentName(context, BoseFullWidgetProvider::class.java))
        for (id in fullIds) {
            updateFullWidget(context, manager, id, manager.getAppWidgetOptions(id))
        }
        val compactIds = manager.getAppWidgetIds(ComponentName(context, BoseCompactWidgetProvider::class.java))
        for (id in compactIds) {
            updateCompactWidget(context, manager, id, manager.getAppWidgetOptions(id))
        }
    }

    fun updateFullWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle? = null
    ) {
        val opts = options ?: manager.getAppWidgetOptions(widgetId)
        val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val minH = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val layoutSpec = WidgetLayoutPolicy.resolveFullWidgetLayout(minW, minH)

        val prefs = AppPreferences(context)
        val proUnlocked = prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        val state = prefs.loadCachedState()
        val presets = prefs.loadSituationPresets()
        val views = RemoteViews(context.packageName, R.layout.widget_bose_full)

        val activeText = ContextCompat.getColor(context, R.color.widget_chip_active_text)
        val inactiveText = ContextCompat.getColor(context, R.color.widget_chip_inactive_text)
        val connColor = when {
            state.isBusy -> ContextCompat.getColor(context, R.color.widget_busy_dot)
            state.connected -> ContextCompat.getColor(context, R.color.widget_connected_dot)
            else -> ContextCompat.getColor(context, R.color.widget_idle_dot)
        }

        // Row 1: Minimal header (tap to open app or Pro paywall when locked)
        val headerIntent = if (proUnlocked) openAppPendingIntent(context) else openPaywallPendingIntent(context, "홈 화면 위젯", 9010)
        views.setOnClickPendingIntent(R.id.widget_header_row, headerIntent)
        views.setTextViewText(R.id.txt_conn_dot, "●")
        views.setTextColor(R.id.txt_conn_dot, connColor)

        val shortDevice = state.deviceName
            .replace("QuietComfort", "QC", ignoreCase = true)
            .replace("Bose ", "", ignoreCase = true)
            .trim()
            .ifBlank { "QC Ultra 2" }
        val headerTitle = when {
            !proUnlocked -> "$shortDevice · PRO"
            !state.activePresetName.isNullOrBlank() -> "$shortDevice · ${state.activePresetName}"
            else -> shortDevice
        }
        views.setTextViewText(R.id.txt_device_name, headerTitle)

        val batText = when {
            !proUnlocked -> "PRO"
            state.leftBatteryPercent != null && state.rightBatteryPercent != null ->
                "L${state.leftBatteryPercent} R${state.rightBatteryPercent}"
            state.batteryPercent != null ->
                if (state.isCharging) "⚡${state.batteryPercent}%" else "${state.batteryPercent}%"
            else -> "--%"
        }
        views.setTextViewText(R.id.txt_battery_status, batText)
        val batTint = if (state.connected && state.batteryPercent != null) {
            ContextCompat.getColor(context, R.color.widget_connected_dot)
        } else {
            ContextCompat.getColor(context, R.color.widget_text_secondary)
        }
        views.setInt(R.id.img_battery_icon, "setColorFilter", batTint)

        views.setOnClickPendingIntent(
            R.id.btn_refresh,
            if (proUnlocked) {
                actionPendingIntent(context, BoseActionService.ACTION_REFRESH, 1001)
            } else {
                openPaywallPendingIntent(context, "홈 화면 위젯", 9011)
            }
        )

        // Rows 2-3: 3x2 One UI Squircle Preset Tiles (icon + concise 1-line label)
        for (i in FULL_PRESET_CONTAINER_IDS.indices) {
            val containerId = FULL_PRESET_CONTAINER_IDS[i]
            val iconId = FULL_PRESET_ICON_IDS[i]
            val labelId = FULL_PRESET_LABEL_IDS[i]
            val preset = presets.getOrNull(i)
            if (preset == null) {
                views.setViewVisibility(containerId, View.INVISIBLE)
            } else {
                views.setViewVisibility(containerId, View.VISIBLE)
                val isSelected = proUnlocked && preset.id == state.activePresetId
                val fgColor = if (isSelected) activeText else inactiveText

                views.setInt(
                    containerId,
                    "setBackgroundResource",
                    if (isSelected) R.drawable.widget_tile_active else R.drawable.widget_tile_inactive
                )
                views.setViewVisibility(iconId, if (layoutSpec.showPresetIcons) View.VISIBLE else View.GONE)
                views.setImageViewResource(iconId, presetIconRes(preset.iconKey))
                views.setInt(iconId, "setColorFilter", fgColor)

                views.setTextViewText(
                    labelId,
                    WidgetLayoutPolicy.formatCompactPresetLabel(preset.id, preset.shortName)
                )
                views.setTextColor(labelId, fgColor)
                views.setOnClickPendingIntent(
                    containerId,
                    if (proUnlocked) {
                        presetPendingIntent(context, preset.id, 2000 + i)
                    } else {
                        openPaywallPendingIntent(context, "홈 화면 위젯", 9100 + i)
                    }
                )
            }
        }

        // Row 4: Seamless Continuous Capsule ANC 0..10 Bar (adapts for ANR_1_6 / hidden for NONE)
        val showAncBar = state.ancControlType != AncControlType.NONE
        views.setViewVisibility(R.id.anc_bar_row, if (showAncBar) View.VISIBLE else View.GONE)
        if (showAncBar) {
            bindAncBar(
                context = context,
                views = views,
                ancLevel = state.ancLevel,
                ancControlType = state.ancControlType,
                anrMode = state.anrMode,
                compactAncLabel = layoutSpec.useCompactAncLabel,
                proUnlocked = proUnlocked,
                requestCodeBase = 3000
            )
        }

        // Row 5: Adaptive secondary Spatial/Wind quick toggles (ONLY shown when resized to 4x3+ AND supported)
        val showSpatial = state.supportsSpatial
        val showWind = state.supportsWindBlock && state.ancControlType != AncControlType.ANR_1_6
        val showRow5 = layoutSpec.showSecondaryToggles && (showSpatial || showWind)
        views.setViewVisibility(
            R.id.widget_secondary_toggles_row,
            if (showRow5) View.VISIBLE else View.GONE
        )
        if (showRow5) {
            views.setViewVisibility(R.id.btn_toggle_spatial, if (showSpatial) View.VISIBLE else View.GONE)
            if (showSpatial) {
                val spatialActive = proUnlocked && state.spatial.wireValue != 0
                views.setTextViewText(R.id.btn_toggle_spatial, "몰입 ${state.spatial.shortLabelKo}")
                views.setInt(
                    R.id.btn_toggle_spatial,
                    "setBackgroundResource",
                    if (spatialActive) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
                )
                views.setTextColor(R.id.btn_toggle_spatial, if (spatialActive) activeText else inactiveText)
                views.setOnClickPendingIntent(
                    R.id.btn_toggle_spatial,
                    if (proUnlocked) {
                        actionPendingIntent(context, BoseActionService.ACTION_CYCLE_SPATIAL, 4001)
                    } else {
                        openPaywallPendingIntent(context, "홈 화면 위젯", 9201)
                    }
                )
            }

            views.setViewVisibility(R.id.btn_toggle_wind, if (showWind) View.VISIBLE else View.GONE)
            if (showWind) {
                val windActive = proUnlocked && state.windBlock
                views.setTextViewText(R.id.btn_toggle_wind, if (state.windBlock) "바람 ON" else "바람 OFF")
                views.setInt(
                    R.id.btn_toggle_wind,
                    "setBackgroundResource",
                    if (windActive) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
                )
                views.setTextColor(R.id.btn_toggle_wind, if (windActive) activeText else inactiveText)
                views.setOnClickPendingIntent(
                    R.id.btn_toggle_wind,
                    if (proUnlocked) {
                        actionPendingIntent(context, BoseActionService.ACTION_TOGGLE_WIND, 4002)
                    } else {
                        openPaywallPendingIntent(context, "홈 화면 위젯", 9202)
                    }
                )
            }
        }

        manager.updateAppWidget(widgetId, views)
    }

    fun updateCompactWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle? = null
    ) {
        val opts = options ?: manager.getAppWidgetOptions(widgetId)
        val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val layoutSpec = WidgetLayoutPolicy.resolveCompactWidgetLayout(minW)

        val prefs = AppPreferences(context)
        val proUnlocked = prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        val state = prefs.loadCachedState()
        val presets = prefs.loadSituationPresets()
        val views = RemoteViews(context.packageName, R.layout.widget_bose_compact)

        val activeText = ContextCompat.getColor(context, R.color.widget_chip_active_text)
        val inactiveText = ContextCompat.getColor(context, R.color.widget_chip_inactive_text)

        val coreOrder = listOf("preset_bus", "preset_focus", "preset_cinema", "preset_aware")
        val selectedFour = coreOrder.mapNotNull { id -> presets.firstOrNull { it.id == id } }
            .ifEmpty { presets.take(4) }
            .take(4)

        for (i in COMPACT_PRESET_IDS.indices) {
            val viewId = COMPACT_PRESET_IDS[i]
            val preset = selectedFour.getOrNull(i)
            if (preset == null) {
                views.setViewVisibility(viewId, View.INVISIBLE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                val isSelected = proUnlocked && preset.id == state.activePresetId
                views.setTextViewText(
                    viewId,
                    WidgetLayoutPolicy.formatCompactPresetLabel(preset.id, preset.shortName)
                )
                views.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (isSelected) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
                )
                views.setTextColor(viewId, if (isSelected) activeText else inactiveText)
                views.setOnClickPendingIntent(
                    viewId,
                    if (proUnlocked) {
                        presetPendingIntent(context, preset.id, 5000 + i)
                    } else {
                        openPaywallPendingIntent(context, "홈 화면 위젯", 9300 + i)
                    }
                )
            }
        }

        // Mini battery / PRO badge pill (always visible when Pro-locked so users immediately see PRO status)
        val showPill = !proUnlocked || layoutSpec.showBatteryBadge
        views.setViewVisibility(
            R.id.widget_compact_battery_pill,
            if (showPill) View.VISIBLE else View.GONE
        )
        if (showPill) {
            val badgeText = if (!proUnlocked) {
                "PRO"
            } else {
                state.batteryPercent?.let { if (state.isCharging) "⚡$it%" else "$it%" } ?: "앱"
            }
            views.setTextViewText(R.id.widget_compact_battery_pill, badgeText)
            views.setOnClickPendingIntent(
                R.id.widget_compact_battery_pill,
                if (proUnlocked) openAppPendingIntent(context) else openPaywallPendingIntent(context, "홈 화면 위젯", 9310)
            )
        }

        // Seamless Continuous Capsule ANC 0..10 Bar (adapts for ANR_1_6 / hidden for NONE)
        val showCompactAnc = state.ancControlType != AncControlType.NONE
        views.setViewVisibility(R.id.anc_bar_row, if (showCompactAnc) View.VISIBLE else View.GONE)
        if (showCompactAnc) {
            bindAncBar(
                context = context,
                views = views,
                ancLevel = state.ancLevel,
                ancControlType = state.ancControlType,
                anrMode = state.anrMode,
                compactAncLabel = layoutSpec.useCompactAncLabel,
                proUnlocked = proUnlocked,
                requestCodeBase = 6000
            )
        }

        manager.updateAppWidget(widgetId, views)
    }

    private fun bindAncBar(
        context: Context,
        views: RemoteViews,
        ancLevel: Int,
        ancControlType: AncControlType,
        anrMode: AnrMode,
        compactAncLabel: Boolean,
        proUnlocked: Boolean,
        requestCodeBase: Int
    ) {
        val clamped = AncBarLogic.clampAnc(ancLevel)
        val readout = when {
            !proUnlocked -> "PRO"
            ancControlType == AncControlType.ANR_1_6 ->
                if (compactAncLabel) anrMode.shortLabelKo else "ANR ${anrMode.shortLabelKo}"
            else -> WidgetLayoutPolicy.formatWidgetAncValue(clamped, compact = compactAncLabel)
        }
        views.setTextViewText(R.id.txt_anc_value, readout)
        views.setOnClickPendingIntent(
            R.id.txt_anc_value,
            if (proUnlocked) openAppPendingIntent(context) else openPaywallPendingIntent(context, "홈 화면 위젯", requestCodeBase + 200)
        )

        views.setOnClickPendingIntent(
            R.id.btn_anc_minus,
            if (proUnlocked) stepAncPendingIntent(context, -1, requestCodeBase + 100)
            else openPaywallPendingIntent(context, "홈 화면 위젯", requestCodeBase + 201)
        )
        views.setOnClickPendingIntent(
            R.id.btn_anc_plus,
            if (proUnlocked) stepAncPendingIntent(context, +1, requestCodeBase + 101)
            else openPaywallPendingIntent(context, "홈 화면 위젯", requestCodeBase + 202)
        )

        for (slot in 0..10) {
            val segViewId = ANC_SEGMENT_IDS[slot]
            val bgRes = when (WidgetLayoutPolicy.resolveAncSlotVisual(slot, clamped)) {
                AncSlotVisual.ZERO_THUMB -> R.drawable.widget_anc_seg_pill
                AncSlotVisual.LEFT_CAP_FILLED -> R.drawable.widget_anc_seg_left_filled
                AncSlotVisual.FILLED -> R.drawable.widget_anc_seg_filled
                AncSlotVisual.ACTIVE_THUMB -> R.drawable.widget_anc_seg_exact
                AncSlotVisual.EMPTY_TICK -> R.drawable.widget_anc_seg_empty_tick
                AncSlotVisual.EMPTY_TRACK -> R.drawable.widget_anc_seg_empty
            }
            views.setInt(segViewId, "setBackgroundResource", bgRes)
            views.setOnClickPendingIntent(
                segViewId,
                if (proUnlocked) setAncPendingIntent(context, slot, requestCodeBase + slot)
                else openPaywallPendingIntent(context, "홈 화면 위젯", requestCodeBase + 210 + slot)
            )
        }
    }

    private fun presetIconRes(iconKey: String): Int = when (iconKey) {
        "bus" -> R.drawable.ic_widget_bus
        "focus" -> R.drawable.ic_widget_focus
        "cinema" -> R.drawable.ic_widget_cinema
        "walk" -> R.drawable.ic_widget_walk
        "cafe" -> R.drawable.ic_widget_cafe
        "aware" -> R.drawable.ic_widget_aware
        else -> R.drawable.ic_widget_custom
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            9000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openPaywallPendingIntent(context: Context, featureLabel: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_PRO_PAYWALL, true)
            putExtra(MainActivity.EXTRA_PAYWALL_FEATURE_LABEL, featureLabel)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, BoseWidgetActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun presetPendingIntent(context: Context, presetId: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, BoseWidgetActionReceiver::class.java).apply {
            action = BoseActionService.ACTION_APPLY_PRESET
            putExtra(BoseActionService.EXTRA_PRESET_ID, presetId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun setAncPendingIntent(context: Context, level: Int, requestCode: Int): PendingIntent {
        val intent = Intent(context, BoseWidgetActionReceiver::class.java).apply {
            action = BoseActionService.ACTION_SET_ANC
            putExtra(BoseActionService.EXTRA_ANC_LEVEL, level)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun stepAncPendingIntent(context: Context, delta: Int, requestCode: Int): PendingIntent {
        val intent = Intent(context, BoseWidgetActionReceiver::class.java).apply {
            action = BoseActionService.ACTION_STEP_ANC
            putExtra(BoseActionService.EXTRA_ANC_DELTA, delta)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
