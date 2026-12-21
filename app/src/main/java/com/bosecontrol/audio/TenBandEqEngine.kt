package com.bosecontrol.audio

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.preset.TenBandEqSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class EqEngineStatus {
    data object Disabled : EqEngineStatus()
    data class Active(val sessionId: Int = 0) : EqEngineStatus()
    data class UnsupportedApi(val apiLevel: Int) : EqEngineStatus()
    data class AttachFailed(val reason: String) : EqEngineStatus()

    fun shortLabelKo(): String = when (this) {
        is Active -> "활성 · Session $sessionId"
        Disabled -> "꺼짐"
        is UnsupportedApi -> "미지원 (API $apiLevel)"
        is AttachFailed -> "부착 실패"
    }

    fun diagnosticSummary(): String = when (this) {
        is Active -> "Active(session=$sessionId)"
        Disabled -> "Disabled"
        is UnsupportedApi -> "UnsupportedApi(api=$apiLevel, requires=28+)"
        is AttachFailed -> "AttachFailed($reason)"
    }
}

/**
 * Rootless Android 10-Band Precision EQ DSP Engine powered by [DynamicsProcessing] (API 28+).
 * Attaches to global output mix (sessionId = 0) when enabled and releases native resources immediately when disabled.
 */
class TenBandEqEngine {

    private val lock = Any()
    private val _status = MutableStateFlow<EqEngineStatus>(
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            EqEngineStatus.UnsupportedApi(Build.VERSION.SDK_INT)
        } else {
            EqEngineStatus.Disabled
        }
    )
    val status: StateFlow<EqEngineStatus> = _status.asStateFlow()

    private var api28Handle: Api28Handle? = null

    val isApiSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    fun apply(
        enabled: Boolean,
        settings: TenBandEqSettings,
        autoPreampEnabled: Boolean,
        manualPreampDb: Float,
        limiterEnabled: Boolean
    ): EqEngineStatus = synchronized(lock) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            val unsupported = EqEngineStatus.UnsupportedApi(Build.VERSION.SDK_INT)
            _status.value = unsupported
            return unsupported
        }

        if (!enabled) {
            releaseLocked()
            _status.value = EqEngineStatus.Disabled
            return EqEngineStatus.Disabled
        }

        val norm = settings.normalized()
        val effectivePreamp = norm.effectivePreampDb(autoPreampEnabled, manualPreampDb)

        return try {
            val handle = api28Handle ?: Api28Handle.createSessionZero().also { api28Handle = it }
            handle.update(
                gainsDb = norm.gainsDb,
                preampDb = effectivePreamp,
                limiterEnabled = limiterEnabled
            )
            val active = EqEngineStatus.Active(sessionId = 0)
            _status.value = active
            active
        } catch (t: Throwable) {
            releaseLocked()
            val reason = "${t.javaClass.simpleName}: ${t.message ?: "unknown"}"
            val failed = EqEngineStatus.AttachFailed(reason)
            _status.value = failed
            failed
        }
    }

    fun release() = synchronized(lock) {
        releaseLocked()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            _status.value = EqEngineStatus.Disabled
        }
    }

    private fun releaseLocked() {
        val h = api28Handle
        api28Handle = null
        if (h != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { h.release() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private class Api28Handle private constructor(
        private val dp: DynamicsProcessing
    ) {
        fun update(
            gainsDb: List<Float>,
            preampDb: Float,
            limiterEnabled: Boolean
        ) {
            val eq = DynamicsProcessing.Eq(true, true, TenBandEqSpec.BAND_COUNT)
            for (i in 0 until TenBandEqSpec.BAND_COUNT) {
                val cutoff = TenBandEqSpec.CUTOFF_FREQUENCIES_HZ[i]
                val gain = gainsDb.getOrElse(i) { 0f }
                eq.setBand(i, DynamicsProcessing.EqBand(true, cutoff, gain))
            }
            dp.setPreEqAllChannelsTo(eq)
            dp.setInputGainAllChannelsTo(preampDb)

            // Soft 0 dB ceiling limiter for peak clipping protection
            val limiter = DynamicsProcessing.Limiter(
                true,
                limiterEnabled,
                0,
                1.0f,   // attackTime ms
                60.0f,  // releaseTime ms
                10.0f,  // ratio 10:1
                -0.5f,  // threshold dB
                0.0f    // postGain dB
            )
            dp.setLimiterAllChannelsTo(limiter)
            if (!dp.enabled) {
                dp.enabled = true
            }
        }

        fun release() {
            runCatching { dp.enabled = false }
            runCatching { dp.release() }
        }

        companion object {
            fun createSessionZero(): Api28Handle {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,     // stereo channels
                    true,  // preEqInUse
                    TenBandEqSpec.BAND_COUNT,
                    false, // mbcInUse
                    0,     // mbcBandCount
                    false, // postEqInUse
                    0,     // postEqBandCount
                    true   // limiterInUse
                ).build()
                val dp = DynamicsProcessing(0, 0, config)
                return Api28Handle(dp)
            }
        }
    }
}
