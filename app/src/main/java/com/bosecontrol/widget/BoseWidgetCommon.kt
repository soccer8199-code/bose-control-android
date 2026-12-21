package com.bosecontrol.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.bosecontrol.MainActivity
import com.bosecontrol.R
import com.bosecontrol.bmap.widget.AncBarLogic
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

    val FULL_PRESET_IDS = intArrayOf(
        R.id.btn_preset_0,
        R.id.btn_preset_1,
        R.id.btn_preset_2,
        R.id.btn_preset_3,
        R.id.btn_preset_4,
        R.id.btn_preset_5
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
            updateFullWidget(context, manager, id)
        }
        val compactIds = manager.getAppWidgetIds(ComponentName(context, BoseCompactWidgetProvider::class.java))
        for (id in compactIds) {
            updateCompactWidget(context, manager, id)
        }
    }

    fun updateFullWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = AppPreferences(context)
        val state = prefs.loadCachedState()
        val presets = prefs.loadSituationPresets()
        val views = RemoteViews(context.packageName, R.layout.widget_bose_full)

        // Header tap -> open app
        views.setOnClickPendingIntent(R.id.widget_header_row, openAppPendingIntent(context))

        val connSymbol = when {
            state.isBusy -> "●"
            state.connected -> "●"
            else -> "○"
        }
        val connColor = when {
            state.isBusy -> 0xFFF59E0B.toInt()
            state.connected -> 0xFF34D399.toInt()
            else -> 0xFF94A3B8.toInt()
        }
        views.setTextViewText(R.id.txt_conn_dot, connSymbol)
        views.setTextColor(R.id.txt_conn_dot, connColor)
        views.setTextViewText(R.id.txt_device_name, state.deviceName)

        val batText = state.batteryPercent?.let {
            if (state.isCharging) "⚡$it%" else "$it%"
        } ?: "--%"
        val modeLabel = state.activePresetName ?: state.statusBadge ?: AncBarLogic.formatAncBadge(state.ancLevel)
        views.setTextViewText(R.id.txt_battery_status, "$batText · $modeLabel")

        // Refresh button
        views.setOnClickPendingIntent(
            R.id.btn_refresh,
            actionPendingIntent(context, BoseActionService.ACTION_REFRESH, 1001)
        )

        // Preset grid (up to 6)
        for (i in FULL_PRESET_IDS.indices) {
            val viewId = FULL_PRESET_IDS[i]
            val preset = presets.getOrNull(i)
            if (preset == null) {
                views.setViewVisibility(viewId, View.INVISIBLE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                val isSelected = preset.id == state.activePresetId
                views.setTextViewText(viewId, "${preset.shortName} (${preset.ancLevel})")
                views.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (isSelected) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
                )
                views.setTextColor(
                    viewId,
                    if (isSelected) 0xFF0F172A.toInt() else 0xFFE2E8F0.toInt()
                )
                views.setOnClickPendingIntent(
                    viewId,
                    presetPendingIntent(context, preset.id, 2000 + i)
                )
            }
        }

        // Interactive 11-segment ANC bar (0..10) + [-] / [+]
        bindAncBar(context, views, state.ancLevel, requestCodeBase = 3000)

        // Spatial & Wind quick toggles
        views.setTextViewText(R.id.btn_toggle_spatial, "몰입: ${state.spatial.shortLabelKo}")
        views.setInt(
            R.id.btn_toggle_spatial,
            "setBackgroundResource",
            if (state.spatial.wireValue != 0) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
        )
        views.setTextColor(
            R.id.btn_toggle_spatial,
            if (state.spatial.wireValue != 0) 0xFF0F172A.toInt() else 0xFFE2E8F0.toInt()
        )
        views.setOnClickPendingIntent(
            R.id.btn_toggle_spatial,
            actionPendingIntent(context, BoseActionService.ACTION_CYCLE_SPATIAL, 4001)
        )

        views.setTextViewText(R.id.btn_toggle_wind, if (state.windBlock) "바람차단 ON" else "바람차단 OFF")
        views.setInt(
            R.id.btn_toggle_wind,
            "setBackgroundResource",
            if (state.windBlock) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
        )
        views.setTextColor(
            R.id.btn_toggle_wind,
            if (state.windBlock) 0xFF0F172A.toInt() else 0xFFE2E8F0.toInt()
        )
        views.setOnClickPendingIntent(
            R.id.btn_toggle_wind,
            actionPendingIntent(context, BoseActionService.ACTION_TOGGLE_WIND, 4002)
        )

        manager.updateAppWidget(widgetId, views)
    }

    fun updateCompactWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = AppPreferences(context)
        val state = prefs.loadCachedState()
        val presets = prefs.loadSituationPresets()
        val views = RemoteViews(context.packageName, R.layout.widget_bose_compact)

        // Select 4 core presets (Bus, Focus, Cinema, Aware if present, else first 4)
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
                val isSelected = preset.id == state.activePresetId
                views.setTextViewText(viewId, preset.shortName)
                views.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (isSelected) R.drawable.widget_chip_active else R.drawable.widget_chip_inactive
                )
                views.setTextColor(
                    viewId,
                    if (isSelected) 0xFF0F172A.toInt() else 0xFFE2E8F0.toInt()
                )
                views.setOnClickPendingIntent(
                    viewId,
                    presetPendingIntent(context, preset.id, 5000 + i)
                )
            }
        }

        // Interactive 11-segment ANC bar (0..10) + [-] / [+]
        bindAncBar(context, views, state.ancLevel, requestCodeBase = 6000)

        manager.updateAppWidget(widgetId, views)
    }

    private fun bindAncBar(
        context: Context,
        views: RemoteViews,
        ancLevel: Int,
        requestCodeBase: Int
    ) {
        val clamped = AncBarLogic.clampAnc(ancLevel)
        views.setTextViewText(R.id.txt_anc_value, "ANC $clamped")

        views.setOnClickPendingIntent(
            R.id.btn_anc_minus,
            stepAncPendingIntent(context, -1, requestCodeBase + 100)
        )
        views.setOnClickPendingIntent(
            R.id.btn_anc_plus,
            stepAncPendingIntent(context, +1, requestCodeBase + 101)
        )

        for (level in 0..10) {
            val segViewId = ANC_SEGMENT_IDS[level]
            val filled = AncBarLogic.isSegmentFilled(level, clamped)
            val exact = AncBarLogic.isSegmentExact(level, clamped)
            val bgRes = when {
                exact -> R.drawable.widget_anc_seg_exact
                filled -> R.drawable.widget_anc_seg_filled
                else -> R.drawable.widget_anc_seg_empty
            }
            views.setInt(segViewId, "setBackgroundResource", bgRes)
            views.setOnClickPendingIntent(
                segViewId,
                setAncPendingIntent(context, level, requestCodeBase + level)
            )
        }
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
