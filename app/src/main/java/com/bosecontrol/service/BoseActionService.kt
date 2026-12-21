package com.bosecontrol.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bosecontrol.BuildConfig
import com.bosecontrol.R
import com.bosecontrol.bmap.protocol.AncControlType
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.tile.BoseQuickTileService
import com.bosecontrol.widget.BoseWidgetUpdater
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicInteger

class BoseActionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingJobs = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        if (intent == null) {
            if (pendingJobs.get() <= 0) stopSelf(startId)
            return START_NOT_STICKY
        }

        pendingJobs.incrementAndGet()
        scope.launch {
            try {
                executeAction(applicationContext, intent)
            } finally {
                BoseWidgetUpdater.refreshAll(applicationContext)
                BoseQuickTileService.requestTileUpdate(applicationContext)
                if (pendingJobs.decrementAndGet() <= 0) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Best-effort if OS denies connectedDevice FGS before Bluetooth permission is granted
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "BoseControl 백그라운드 제어",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "홈 화면 위젯 및 퀵세팅 타일 명령 전송"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bose_headphones)
            .setContentTitle(BuildConfig.APP_DISPLAY_NAME)
            .setContentText("헤드폰에 설정을 적용하는 중...")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "bose_control_action_channel"
        private const val NOTIFICATION_ID = 4082

        const val ACTION_APPLY_PRESET = "com.bosecontrol.action.APPLY_PRESET"
        const val ACTION_SET_ANC = "com.bosecontrol.action.SET_ANC"
        const val ACTION_STEP_ANC = "com.bosecontrol.action.STEP_ANC"
        const val ACTION_CYCLE_SPATIAL = "com.bosecontrol.action.CYCLE_SPATIAL"
        const val ACTION_TOGGLE_WIND = "com.bosecontrol.action.TOGGLE_WIND"
        const val ACTION_REFRESH = "com.bosecontrol.action.REFRESH"
        const val ACTION_CYCLE_TILE_PRESET = "com.bosecontrol.action.CYCLE_TILE_PRESET"

        const val EXTRA_PRESET_ID = "extra_preset_id"
        const val EXTRA_ANC_LEVEL = "extra_anc_level"
        const val EXTRA_ANC_DELTA = "extra_anc_delta"

        fun dispatch(context: Context, intent: Intent) {
            val serviceIntent = Intent(context, BoseActionService::class.java).apply {
                action = intent.action
                putExtras(intent)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
            } catch (_: Exception) {
                // Fallback if OS temporarily blocks FGS start (e.g., before Bluetooth permission granted)
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    executeAction(context.applicationContext, serviceIntent)
                    BoseWidgetUpdater.refreshAll(context.applicationContext)
                    BoseQuickTileService.requestTileUpdate(context.applicationContext)
                }
            }
        }

        suspend fun executeAction(context: Context, intent: Intent) {
            val repo = BoseControllerRepository.getInstance(context)
            when (intent.action) {
                ACTION_APPLY_PRESET -> {
                    val presetId = intent.getStringExtra(EXTRA_PRESET_ID) ?: return
                    repo.applySituationPreset(presetId)
                }
                ACTION_SET_ANC -> {
                    val level = intent.getIntExtra(EXTRA_ANC_LEVEL, 6)
                    repo.setAncLevel(AncBarLogic.clampAnc(level))
                }
                ACTION_STEP_ANC -> {
                    val delta = intent.getIntExtra(EXTRA_ANC_DELTA, 0)
                    val curState = repo.state.value
                    if (curState.capabilities.ancControlType == AncControlType.ANR_1_6) {
                        val order = listOf(AnrMode.OFF, AnrMode.LOW, AnrMode.WIND, AnrMode.HIGH)
                        val idx = order.indexOf(curState.anrMode).coerceAtLeast(0)
                        val nextMode = order[(idx + if (delta >= 0) 1 else -1).coerceIn(0, order.lastIndex)]
                        repo.setAnrMode(nextMode)
                    } else {
                        val cur = curState.audioSettings.cncLevel
                        val target = if (delta >= 0) AncBarLogic.stepUp(cur, delta) else AncBarLogic.stepDown(cur, -delta)
                        repo.setAncLevel(target)
                    }
                }
                ACTION_CYCLE_SPATIAL -> {
                    val cur = repo.state.value.audioSettings.spatial
                    repo.setSpatialMode(AncBarLogic.nextSpatial(cur))
                }
                ACTION_TOGGLE_WIND -> {
                    val cur = repo.state.value.audioSettings.windBlock
                    repo.setWindBlock(!cur)
                }
                ACTION_REFRESH -> {
                    repo.refreshStatus()
                }
                ACTION_CYCLE_TILE_PRESET -> {
                    repo.cycleQuickTilePreset()
                }
            }
        }
    }
}
