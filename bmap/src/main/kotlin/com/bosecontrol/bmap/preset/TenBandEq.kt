package com.bosecontrol.bmap.preset

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

/**
 * Pure-Kotlin 10-Band ISO Parametric/Graphic EQ model (31 Hz .. 16 kHz, -12.0 .. +12.0 dB, 0.5 dB steps)
 * with automatic clipping-prevention preamp and JSON CRUD persistence.
 */
object TenBandEqSpec {
    const val BAND_COUNT = 10
    const val MIN_GAIN_DB = -12.0f
    const val MAX_GAIN_DB = 12.0f
    const val STEP_DB = 0.5f
    const val MIN_MANUAL_PREAMP_DB = -12.0f
    const val MAX_MANUAL_PREAMP_DB = 6.0f

    val ISO_FREQUENCIES_HZ: List<Int> = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val ISO_LABELS: List<String> = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    /**
     * Upper cutoff frequencies (Hz) for Android DynamicsProcessing 10-band PreEQ.
     * Each cutoff sits at the geometric midpoint between adjacent ISO center frequencies.
     */
    val CUTOFF_FREQUENCIES_HZ: List<Float> = listOf(
        44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f
    )

    fun roundToHalfDb(raw: Float): Float {
        val clamped = raw.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        val snapped = round(clamped * 2f) / 2f
        return if (snapped == -0.0f) 0.0f else snapped
    }

    fun clampManualPreamp(raw: Float): Float {
        val clamped = raw.coerceIn(MIN_MANUAL_PREAMP_DB, MAX_MANUAL_PREAMP_DB)
        val snapped = round(clamped * 2f) / 2f
        return if (snapped == -0.0f) 0.0f else snapped
    }

    fun formatDb(gainDb: Float): String {
        val v = roundToHalfDb(gainDb)
        return when {
            v > 0f -> "+%.1f".format(java.util.Locale.US, v)
            v < 0f -> "%.1f".format(java.util.Locale.US, v)
            else -> "0.0"
        }
    }
}

data class TenBandEqSettings(
    val gainsDb: List<Float> = List(TenBandEqSpec.BAND_COUNT) { 0f }
) {
    fun normalized(): TenBandEqSettings {
        val list = List(TenBandEqSpec.BAND_COUNT) { idx ->
            TenBandEqSpec.roundToHalfDb(gainsDb.getOrElse(idx) { 0f })
        }
        return TenBandEqSettings(list)
    }

    fun withBand(index: Int, gainDb: Float): TenBandEqSettings {
        if (index !in 0 until TenBandEqSpec.BAND_COUNT) return normalized()
        val copy = normalized().gainsDb.toMutableList()
        copy[index] = TenBandEqSpec.roundToHalfDb(gainDb)
        return TenBandEqSettings(copy)
    }

    /**
     * Automatic anti-clipping preamp:
     * `preamp = -max(0.0f, max(bands))` so positive boosts never clip 0 dBFS.
     * Returns `0.0f` when all bands are <= 0 dB.
     */
    fun computeAutoPreampDb(): Float {
        val maxBoost = normalized().gainsDb.maxOrNull() ?: 0f
        return if (maxBoost > 0f) -maxBoost else 0.0f
    }

    fun effectivePreampDb(autoPreampEnabled: Boolean, manualPreampDb: Float = 0f): Float {
        return if (autoPreampEnabled) {
            computeAutoPreampDb()
        } else {
            TenBandEqSpec.clampManualPreamp(manualPreampDb)
        }
    }

    companion object {
        val FLAT = TenBandEqSettings(List(TenBandEqSpec.BAND_COUNT) { 0f })

        fun of(vararg values: Float): TenBandEqSettings =
            TenBandEqSettings(values.toList()).normalized()
    }
}

data class TenBandEqPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val settings: TenBandEqSettings,
    val isBuiltIn: Boolean = true
) {
    fun normalized(): TenBandEqPreset = copy(settings = settings.normalized())
}

object BuiltInTenBandPresets {
    const val ID_FLAT = "eq10_flat"
    const val ID_HARMAN = "eq10_harman"
    const val ID_BUS_RUMBLE = "eq10_bus_rumble"
    const val ID_SUBWAY = "eq10_subway"
    const val ID_VOCAL = "eq10_vocal"
    const val ID_CINEMA = "eq10_cinema"
    const val ID_PUNCH = "eq10_punch"
    const val ID_ACOUSTIC = "eq10_acoustic"
    const val ID_LATE_NIGHT = "eq10_late_night"

    val defaults: List<TenBandEqPreset> = listOf(
        TenBandEqPreset(
            id = ID_FLAT,
            name = "기본",
            subtitle = "조절 없는 원래 소리",
            settings = TenBandEqSettings.of(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_HARMAN,
            name = "밸런스 (추천)",
            subtitle = "저음과 고음의 균형을 맞춘 소리",
            settings = TenBandEqSettings.of(-4.0f, -3.5f, -2.0f, -0.5f, 0.0f, 1.5f, 3.0f, 2.5f, -1.0f, -2.5f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_BUS_RUMBLE,
            name = "울림 줄이기",
            subtitle = "버스·차량 저주파 웅웅거림 강력 완화",
            settings = TenBandEqSettings.of(-7.0f, -5.5f, -3.5f, -1.0f, 0.5f, 1.0f, 1.5f, 1.0f, 0.5f, 0.5f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_SUBWAY,
            name = "지하철",
            subtitle = "터널 굉음과 날카로운 마찰음 완화",
            settings = TenBandEqSettings.of(-3.0f, -2.5f, -1.5f, 0.0f, 0.5f, 1.5f, 1.0f, -1.5f, -2.0f, -1.0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_VOCAL,
            name = "목소리",
            subtitle = "보컬과 대사를 또렷하게",
            settings = TenBandEqSettings.of(-3.0f, -2.0f, -1.0f, 0.0f, 1.0f, 2.5f, 3.5f, 2.0f, -0.5f, -1.0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_CINEMA,
            name = "영화",
            subtitle = "박진감 있는 저음과 선명한 대사",
            settings = TenBandEqSettings.of(2.5f, 2.0f, 0.5f, -0.5f, 0.5f, 2.0f, 2.5f, 1.5f, 0.5f, 0.0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_PUNCH,
            name = "강한 저음",
            subtitle = "비트와 타격감을 생생하게",
            settings = TenBandEqSettings.of(3.5f, 3.0f, 1.5f, -0.5f, -1.0f, 0.5f, 1.5f, 2.0f, 1.5f, 1.0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_ACOUSTIC,
            name = "어쿠스틱",
            subtitle = "악기 소리를 맑고 넓게",
            settings = TenBandEqSettings.of(-1.5f, -1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f, 2.0f),
            isBuiltIn = true
        ),
        TenBandEqPreset(
            id = ID_LATE_NIGHT,
            name = "밤에 듣기",
            subtitle = "작은 볼륨에서도 또렷하게",
            settings = TenBandEqSettings.of(3.0f, 2.0f, 0.5f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f),
            isBuiltIn = true
        )
    )
}

object TenBandPresetCodec {

    fun encodePresets(presets: List<TenBandEqPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            val norm = p.normalized()
            val obj = JSONObject()
            obj.put("id", norm.id)
            obj.put("name", norm.name)
            obj.put("subtitle", norm.subtitle)
            obj.put("isBuiltIn", norm.isBuiltIn)
            val bands = JSONArray()
            norm.settings.gainsDb.forEach { bands.put(it.toDouble()) }
            obj.put("gainsDb", bands)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodePresets(json: String?): List<TenBandEqPreset> {
        if (json.isNullOrBlank()) return BuiltInTenBandPresets.defaults
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<TenBandEqPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val bandsArr = obj.optJSONArray("gainsDb")
                val gains = List(TenBandEqSpec.BAND_COUNT) { idx ->
                    val raw = bandsArr?.optDouble(idx, 0.0)?.toFloat() ?: 0f
                    TenBandEqSpec.roundToHalfDb(raw)
                }
                result.add(
                    TenBandEqPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        subtitle = obj.optString("subtitle", ""),
                        settings = TenBandEqSettings(gains),
                        isBuiltIn = obj.optBoolean("isBuiltIn", false)
                    )
                )
            }
            result.ifEmpty { BuiltInTenBandPresets.defaults }
        } catch (_: Exception) {
            BuiltInTenBandPresets.defaults
        }
    }

    fun encodeGains(settings: TenBandEqSettings): String {
        val arr = JSONArray()
        settings.normalized().gainsDb.forEach { arr.put(it.toDouble()) }
        return arr.toString()
    }

    fun decodeGains(json: String?): TenBandEqSettings {
        if (json.isNullOrBlank()) return TenBandEqSettings.FLAT
        return try {
            val arr = JSONArray(json)
            TenBandEqSettings(
                List(TenBandEqSpec.BAND_COUNT) { idx ->
                    TenBandEqSpec.roundToHalfDb(arr.optDouble(idx, 0.0).toFloat())
                }
            )
        } catch (_: Exception) {
            TenBandEqSettings.FLAT
        }
    }

    fun upsertPreset(current: List<TenBandEqPreset>, preset: TenBandEqPreset): List<TenBandEqPreset> {
        val norm = preset.normalized()
        val idx = current.indexOfFirst { it.id == norm.id }
        return if (idx >= 0) {
            current.toMutableList().apply { this[idx] = norm }
        } else {
            current + norm
        }
    }

    fun overwriteWithCurrent(
        current: List<TenBandEqPreset>,
        presetId: String,
        settings: TenBandEqSettings
    ): List<TenBandEqPreset> {
        val norm = settings.normalized()
        return current.map { p ->
            if (p.id == presetId) p.copy(settings = norm) else p
        }
    }

    fun deletePreset(current: List<TenBandEqPreset>, presetId: String): List<TenBandEqPreset> {
        val filtered = current.filterNot { it.id == presetId }
        return filtered.ifEmpty { BuiltInTenBandPresets.defaults }
    }
}
