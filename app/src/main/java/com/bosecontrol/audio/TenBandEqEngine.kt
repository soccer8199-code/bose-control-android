package com.bosecontrol.audio

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.preset.TenBandEqSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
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
 * Supports incremental single-band updates during live fader dragging so native DSP objects
 * are never recreated on every 0.5 dB step.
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
    private var lastAppliedGains: FloatArray? = null
    private var lastAppliedPreamp: Float = Float.NaN
    private var lastAppliedLimiter: Boolean? = null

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
            val existing = api28Handle
            if (existing == null) {
                val created = Api28Handle.createSessionZero()
                api28Handle = created
                created.applyAll(norm.gainsDb, effectivePreamp, limiterEnabled)
                lastAppliedGains = norm.gainsDb.toFloatArray()
                lastAppliedPreamp = effectivePreamp
                lastAppliedLimiter = limiterEnabled
            } else {
                // Incremental diff update: only push changed bands, preamp, or limiter
                val prevGains = lastAppliedGains
                if (prevGains == null || prevGains.size != TenBandEqSpec.BAND_COUNT) {
                    existing.applyAll(norm.gainsDb, effectivePreamp, limiterEnabled)
                    lastAppliedGains = norm.gainsDb.toFloatArray()
                    lastAppliedPreamp = effectivePreamp
                    lastAppliedLimiter = limiterEnabled
                } else {
                    for (i in 0 until TenBandEqSpec.BAND_COUNT) {
                        val g = norm.gainsDb[i]
                        if (prevGains[i] != g) {
                            existing.updateSingleBand(i, g)
                            prevGains[i] = g
                        }
                    }
                    if (lastAppliedPreamp != effectivePreamp) {
                        existing.updatePreamp(effectivePreamp)
                        lastAppliedPreamp = effectivePreamp
                    }
                    if (lastAppliedLimiter != limiterEnabled) {
                        existing.updateLimiter(limiterEnabled)
                        lastAppliedLimiter = limiterEnabled
                    }
                }
            }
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

    /**
     * Ultra-lightweight single-band incremental update for live 120Hz vertical fader dragging.
     */
    fun updateSingleBand(
        enabled: Boolean,
        bandIndex: Int,
        gainDb: Float,
        fullSettings: TenBandEqSettings,
        autoPreampEnabled: Boolean,
        manualPreampDb: Float,
        limiterEnabled: Boolean
    ): EqEngineStatus = synchronized(lock) {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return _status.value
        }
        val handle = api28Handle
        val prevGains = lastAppliedGains
        if (handle == null || prevGains == null || bandIndex !in 0 until TenBandEqSpec.BAND_COUNT) {
            return apply(enabled, fullSettings, autoPreampEnabled, manualPreampDb, limiterEnabled)
        }
        val snapped = TenBandEqSpec.roundToHalfDb(gainDb)
        val effectivePreamp = fullSettings.effectivePreampDb(autoPreampEnabled, manualPreampDb)
        if (prevGains[bandIndex] == snapped && lastAppliedPreamp == effectivePreamp) {
            return _status.value
        }
        return try {
            if (prevGains[bandIndex] != snapped) {
                handle.updateSingleBand(bandIndex, snapped)
                prevGains[bandIndex] = snapped
            }
            if (lastAppliedPreamp != effectivePreamp) {
                handle.updatePreamp(effectivePreamp)
                lastAppliedPreamp = effectivePreamp
            }
            _status.value
        } catch (t: Throwable) {
            releaseLocked()
            val failed = EqEngineStatus.AttachFailed("${t.javaClass.simpleName}: ${t.message ?: "unknown"}")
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
        lastAppliedGains = null
        lastAppliedPreamp = Float.NaN
        lastAppliedLimiter = null
        if (h != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { h.release() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private class Api28Handle private constructor(
        private val dp: DynamicsProcessing
    ) {
        fun applyAll(gainsDb: List<Float>, preampDb: Float, limiterEnabled: Boolean) {
            val eq = DynamicsProcessing.Eq(true, true, TenBandEqSpec.BAND_COUNT)
            for (i in 0 until TenBandEqSpec.BAND_COUNT) {
                eq.setBand(i, DynamicsProcessing.EqBand(true, TenBandEqSpec.CUTOFF_FREQUENCIES_HZ[i], gainsDb.getOrElse(i) { 0f }))
            }
            dp.setPreEqAllChannelsTo(eq)
            dp.setInputGainAllChannelsTo(preampDb)
            updateLimiter(limiterEnabled)
            if (!dp.enabled) {
                dp.enabled = true
            }
        }

        fun updateSingleBand(bandIndex: Int, gainDb: Float) {
            val band = DynamicsProcessing.EqBand(true, TenBandEqSpec.CUTOFF_FREQUENCIES_HZ[bandIndex], gainDb)
            dp.setPreEqBandAllChannelsTo(bandIndex, band)
        }

        fun updatePreamp(preampDb: Float) {
            dp.setInputGainAllChannelsTo(preampDb)
        }

        fun updateLimiter(limiterEnabled: Boolean) {
            val limiter = DynamicsProcessing.Limiter(
                true,
                limiterEnabled,
                0,
                1.0f,
                60.0f,
                10.0f,
                -0.5f,
                0.0f
            )
            dp.setLimiterAllChannelsTo(limiter)
        }

        fun release() {
            runCatching { dp.enabled = false }
            runCatching { dp.release() }
        }

        companion object {
            fun createSessionZero(): Api28Handle {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true,
                    TenBandEqSpec.BAND_COUNT,
                    false,
                    0,
                    false,
                    0,
                    true
                ).build()
                return Api28Handle(DynamicsProcessing(0, 0, config))
            }
        }
    }
}
