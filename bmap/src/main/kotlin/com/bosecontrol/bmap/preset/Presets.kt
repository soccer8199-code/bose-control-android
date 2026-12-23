package com.bosecontrol.bmap.preset

import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import org.json.JSONArray
import org.json.JSONObject

data class SituationPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val iconKey: String,
    val description: String,
    val ancLevel: Int,
    val modeHint: HeadphoneMode,
    val windBlock: Boolean,
    val activeSense: Boolean,
    val spatial: SpatialMode,
    val eq: EqSettings,
    val isBuiltIn: Boolean = true,
    val tenBandPresetId: String? = null
) {
    fun toAudioSettings(): AudioSettings = AudioSettings(
        cncLevel = ancLevel.coerceIn(0, 10),
        autoCnc = activeSense,
        spatial = spatial,
        windBlock = windBlock,
        ancToggle = true
    )

    fun normalized(): SituationPreset = copy(
        ancLevel = ancLevel.coerceIn(0, 10),
        eq = eq.clamped()
    )
}

data class EqPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val eq: EqSettings,
    val tip: String? = null,
    val isBuiltIn: Boolean = true
) {
    fun normalized(): EqPreset = copy(eq = eq.clamped())
}

object BuiltInPresets {
    const val ID_BUS = "preset_bus"
    const val ID_SUBWAY = "preset_subway"
    const val ID_FOCUS = "preset_focus"
    const val ID_CINEMA = "preset_cinema"
    const val ID_WALK_SUBWAY = "preset_walk_subway"
    const val ID_CAFE = "preset_cafe"
    const val ID_AWARE = "preset_aware"

    val defaultSituationPresets: List<SituationPreset> = listOf(
        SituationPreset(
            id = ID_BUS,
            name = "버스·차량",
            shortName = "버스",
            iconKey = "bus",
            description = "저주파 울림·귀 압박 줄이기",
            ancLevel = 4,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = -4, mid = 1, treble = 1),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_BUS_RUMBLE
        ),
        SituationPreset(
            id = ID_SUBWAY,
            name = "지하철",
            shortName = "지하철",
            iconKey = "subway",
            description = "터널 소음·돌풍 줄이기",
            ancLevel = 9,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = -1, mid = 1, treble = -1),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_SUBWAY
        ),
        SituationPreset(
            id = ID_FOCUS,
            name = "집중",
            shortName = "집중",
            iconKey = "focus",
            description = "소음 최대 차단",
            ancLevel = 10,
            modeHint = HeadphoneMode.QUIET,
            windBlock = false,
            activeSense = false,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = 0, mid = 0, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_HARMAN
        ),
        SituationPreset(
            id = ID_CINEMA,
            name = "영화",
            shortName = "영화",
            iconKey = "cinema",
            description = "영상에 맞는 공간 음향",
            ancLevel = 9,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = false,
            activeSense = false,
            spatial = SpatialMode.STILL,
            eq = EqSettings(bass = 1, mid = 0, treble = 1),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_CINEMA
        ),
        SituationPreset(
            id = ID_CAFE,
            name = "카페",
            shortName = "카페",
            iconKey = "cafe",
            description = "주변 소리와 자연스럽게",
            ancLevel = 4,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = false,
            activeSense = false,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = 0, mid = 1, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_VOCAL
        ),
        SituationPreset(
            id = ID_AWARE,
            name = "주변 소리",
            shortName = "주변",
            iconKey = "aware",
            description = "바깥 소리 또렷하게",
            ancLevel = 0,
            modeHint = HeadphoneMode.AWARE,
            windBlock = false,
            activeSense = true,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = 0, mid = 0, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_FLAT
        ),
        SituationPreset(
            id = ID_WALK_SUBWAY,
            name = "산책·도보",
            shortName = "도보",
            iconKey = "walk",
            description = "바람 차단 · 머리 추적",
            ancLevel = 9,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.MOTION,
            eq = EqSettings(bass = 1, mid = 0, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_PUNCH
        )
    )

    val defaultEqPresets: List<EqPreset> = listOf(
        EqPreset(
            id = "eq_flat",
            name = "기본",
            subtitle = "원래 소리 그대로",
            eq = EqSettings(0, 0, 0),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_balanced_clean",
            name = "선명하게",
            subtitle = "저음 울림을 줄여 깔끔하게",
            eq = EqSettings(-2, 0, 2),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_low_fatigue",
            name = "편안하게",
            subtitle = "오래 들어도 귀가 편한 소리",
            eq = EqSettings(-1, 1, -1),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_vocal",
            name = "목소리",
            subtitle = "보컬과 대사를 또렷하게",
            eq = EqSettings(-2, 3, 1),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_vshape",
            name = "풍부한 저음",
            subtitle = "리듬과 저음을 힘있게",
            eq = EqSettings(3, -1, 2),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_cinema",
            name = "영화",
            subtitle = "웅장한 효과음과 또렷한 대사",
            eq = EqSettings(3, 2, 1),
            tip = "공간 음향이 켜져 있어요. 고음을 1단계 낮추면 더 부드럽게 들려요.",
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_bus_rumble",
            name = "울림 줄이기",
            subtitle = "버스·기차의 웅웅거림 완화",
            eq = EqSettings(-3, 0, 1),
            isBuiltIn = true
        )
    )

    val quickTileFavoriteIds: List<String> = listOf(ID_BUS, ID_FOCUS, ID_AWARE)
}

object PresetStoreCodec {

    fun encodeSituationPresets(presets: List<SituationPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("shortName", p.shortName)
            obj.put("iconKey", p.iconKey)
            obj.put("description", p.description)
            obj.put("ancLevel", p.ancLevel.coerceIn(0, 10))
            obj.put("modeHint", p.modeHint.name)
            obj.put("windBlock", p.windBlock)
            obj.put("activeSense", p.activeSense)
            obj.put("spatial", p.spatial.name)
            obj.put("eqBass", p.eq.bass)
            obj.put("eqMid", p.eq.mid)
            obj.put("eqTreble", p.eq.treble)
            obj.put("isBuiltIn", p.isBuiltIn)
            if (p.tenBandPresetId != null) {
                obj.put("tenBandPresetId", p.tenBandPresetId)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeSituationPresets(json: String?): List<SituationPreset> {
        if (json.isNullOrBlank()) return BuiltInPresets.defaultSituationPresets
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<SituationPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val modeHint = runCatching {
                    HeadphoneMode.valueOf(obj.optString("modeHint", HeadphoneMode.CUSTOM.name))
                }.getOrDefault(HeadphoneMode.CUSTOM)
                val spatial = runCatching {
                    SpatialMode.valueOf(obj.optString("spatial", SpatialMode.OFF.name))
                }.getOrDefault(SpatialMode.OFF)
                result.add(
                    SituationPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        shortName = obj.optString("shortName", obj.getString("name").take(3)),
                        iconKey = obj.optString("iconKey", "custom"),
                        description = obj.optString("description", ""),
                        ancLevel = obj.optInt("ancLevel", 6).coerceIn(0, 10),
                        modeHint = modeHint,
                        windBlock = obj.optBoolean("windBlock", false),
                        activeSense = obj.optBoolean("activeSense", false),
                        spatial = spatial,
                        eq = EqSettings(
                            bass = obj.optInt("eqBass", 0),
                            mid = obj.optInt("eqMid", 0),
                            treble = obj.optInt("eqTreble", 0)
                        ).clamped(),
                        isBuiltIn = obj.optBoolean("isBuiltIn", false),
                        tenBandPresetId = if (obj.has("tenBandPresetId") && !obj.isNull("tenBandPresetId")) {
                            obj.optString("tenBandPresetId", "").takeIf { it.isNotBlank() }
                        } else {
                            null
                        }
                    )
                )
            }
            result.ifEmpty { BuiltInPresets.defaultSituationPresets }
        } catch (_: Exception) {
            BuiltInPresets.defaultSituationPresets
        }
    }

    fun encodeEqPresets(presets: List<EqPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("subtitle", p.subtitle)
            obj.put("bass", p.eq.bass)
            obj.put("mid", p.eq.mid)
            obj.put("treble", p.eq.treble)
            if (p.tip != null) obj.put("tip", p.tip)
            obj.put("isBuiltIn", p.isBuiltIn)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeEqPresets(json: String?): List<EqPreset> {
        if (json.isNullOrBlank()) return BuiltInPresets.defaultEqPresets
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<EqPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    EqPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        subtitle = obj.optString("subtitle", ""),
                        eq = EqSettings(
                            bass = obj.optInt("bass", 0),
                            mid = obj.optInt("mid", 0),
                            treble = obj.optInt("treble", 0)
                        ).clamped(),
                        tip = obj.optString("tip", "").takeIf { it.isNotBlank() },
                        isBuiltIn = obj.optBoolean("isBuiltIn", false)
                    )
                )
            }
            result.ifEmpty { BuiltInPresets.defaultEqPresets }
        } catch (_: Exception) {
            BuiltInPresets.defaultEqPresets
        }
    }

    fun upsertSituationPreset(
        current: List<SituationPreset>,
        preset: SituationPreset
    ): List<SituationPreset> {
        val norm = preset.normalized()
        val idx = current.indexOfFirst { it.id == norm.id }
        return if (idx >= 0) {
            current.toMutableList().apply { this[idx] = norm }
        } else {
            current + norm
        }
    }

    fun overwriteSituationPresetWithCurrent(
        current: List<SituationPreset>,
        presetId: String,
        audioSettings: AudioSettings,
        eq: EqSettings,
        modeHint: HeadphoneMode,
        tenBandPresetId: String? = null,
        updateTenBandLink: Boolean = false
    ): List<SituationPreset> {
        return current.map { p ->
            if (p.id == presetId) {
                p.copy(
                    ancLevel = audioSettings.cncLevel.coerceIn(0, 10),
                    windBlock = audioSettings.windBlock,
                    activeSense = audioSettings.autoCnc,
                    spatial = audioSettings.spatial,
                    eq = eq.clamped(),
                    modeHint = modeHint,
                    tenBandPresetId = if (updateTenBandLink) tenBandPresetId else p.tenBandPresetId
                )
            } else p
        }
    }

    fun deleteSituationPreset(current: List<SituationPreset>, presetId: String): List<SituationPreset> {
        val filtered = current.filterNot { it.id == presetId }
        return filtered.ifEmpty { BuiltInPresets.defaultSituationPresets }
    }

    fun upsertEqPreset(current: List<EqPreset>, preset: EqPreset): List<EqPreset> {
        val norm = preset.normalized()
        val idx = current.indexOfFirst { it.id == norm.id }
        return if (idx >= 0) {
            current.toMutableList().apply { this[idx] = norm }
        } else {
            current + norm
        }
    }

    fun deleteEqPreset(current: List<EqPreset>, presetId: String): List<EqPreset> {
        val filtered = current.filterNot { it.id == presetId }
        return filtered.ifEmpty { BuiltInPresets.defaultEqPresets }
    }
}
