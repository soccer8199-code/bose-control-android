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
    const val ID_FOCUS = "preset_focus"
    const val ID_CINEMA = "preset_cinema"
    const val ID_WALK_SUBWAY = "preset_walk_subway"
    const val ID_CAFE = "preset_cafe"
    const val ID_AWARE = "preset_aware"

    val defaultSituationPresets: List<SituationPreset> = listOf(
        SituationPreset(
            id = ID_BUS,
            name = "버스·저주파 완화",
            shortName = "버스",
            iconKey = "bus",
            description = "이압·방지턱 퍽소리 방지",
            ancLevel = 6,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = -2, mid = 0, treble = 1),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_BUS_RUMBLE
        ),
        SituationPreset(
            id = ID_FOCUS,
            name = "완전 집중",
            shortName = "집중",
            iconKey = "focus",
            description = "업무·독서·원음 집중",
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
            name = "영화·영상 몰입",
            shortName = "영화",
            iconKey = "cinema",
            description = "책상·소파 OTT 몰입",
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
            id = ID_WALK_SUBWAY,
            name = "도보·지하철 이동",
            shortName = "이동",
            iconKey = "walk",
            description = "이동 중 음악·바람 차단",
            ancLevel = 9,
            modeHint = HeadphoneMode.CUSTOM,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.MOTION,
            eq = EqSettings(bass = 1, mid = 0, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_PUNCH
        ),
        SituationPreset(
            id = ID_CAFE,
            name = "카페·사무실 대화",
            shortName = "대화",
            iconKey = "cafe",
            description = "주변 소리 적당히 허용",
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
            name = "외부 투명 (Aware)",
            shortName = "투명",
            iconKey = "aware",
            description = "외부 소리 선명하게 듣기",
            ancLevel = 0,
            modeHint = HeadphoneMode.AWARE,
            windBlock = false,
            activeSense = true,
            spatial = SpatialMode.OFF,
            eq = EqSettings(bass = 0, mid = 0, treble = 0),
            isBuiltIn = true,
            tenBandPresetId = BuiltInTenBandPresets.ID_FLAT
        )
    )

    val defaultEqPresets: List<EqPreset> = listOf(
        EqPreset(
            id = "eq_flat",
            name = "원음 플랫 (Flat)",
            subtitle = "보정 없는 기본 밸런스",
            eq = EqSettings(0, 0, 0),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_balanced_clean",
            name = "밸런스·오디오파일",
            subtitle = "2세대 기본 저음 부밍 완화, 해상도·개방감 향상",
            eq = EqSettings(-2, 0, 2),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_low_fatigue",
            name = "장시간 클린",
            subtitle = "장시간 청취 시 치찰음·피로 최소화",
            eq = EqSettings(-1, 1, -1),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_vocal",
            name = "보컬·팟캐스트",
            subtitle = "사람 목소리·대사 명료도 집중",
            eq = EqSettings(-2, 3, 1),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_vshape",
            name = "팝·힙합·EDM 펀치",
            subtitle = "클리핑 안전 범위 내 타격감 강화",
            eq = EqSettings(3, -1, 2),
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_cinema",
            name = "시네마·대사",
            subtitle = "웅장한 저역 + 대사 전달력 동시 강화",
            eq = EqSettings(3, 2, 1),
            tip = "몰입 오디오(정적/동적) 사용 시 고음(Treble)을 -1 낮추면 치찰음이 줄어듭니다.",
            isBuiltIn = true
        ),
        EqPreset(
            id = "eq_bus_rumble",
            name = "버스 저주파 컷",
            subtitle = "차체 저주파 공진 피로 최소화",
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
