package com.bosecontrol.data

import android.content.Context
import android.content.SharedPreferences
import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.preset.BuiltInTenBandPresets
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.PresetStoreCodec
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.preset.TenBandEqSpec
import com.bosecontrol.bmap.preset.TenBandPresetCodec
import com.bosecontrol.bmap.protocol.AncControlType
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.BoseDeviceCatalog
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.theme.ThemeMode
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.TransportKind

data class CachedWidgetState(
    val connected: Boolean,
    val deviceName: String,
    val batteryPercent: Int?,
    val isCharging: Boolean,
    val ancLevel: Int,
    val spatial: SpatialMode,
    val windBlock: Boolean,
    val activeSense: Boolean,
    val currentMode: HeadphoneMode,
    val activePresetId: String?,
    val activePresetName: String?,
    val transportKind: TransportKind,
    val statusBadge: String?,
    val isBusy: Boolean,
    val profileId: String = BoseDeviceCatalog.ID_QC_ULTRA2,
    val ancControlType: AncControlType = AncControlType.AUDIO_SETTINGS_31_10,
    val anrMode: AnrMode = AnrMode.HIGH,
    val supportsSpatial: Boolean = true,
    val supportsWindBlock: Boolean = true,
    val leftBatteryPercent: Int? = null,
    val rightBatteryPercent: Int? = null,
    val caseBatteryPercent: Int? = null
)

class AppPreferences internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun getThemeMode(): ThemeMode =
        ThemeMode.fromName(prefs.getString(KEY_THEME_MODE, null))

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    /**
     * One-time safe migrations for existing users upgrading from <= v0.6.1:
     * - v0.6.1: updates untouched built-in preset labels/subtitles to simplified Korean copy
     * - v1.0.0: upgrades untouched Bus preset & 10-band rumble curve, renames untouched Walk preset,
     *   and inserts the new Subway preset (situation + 10-band EQ) without touching user edits.
     */
    fun migrateBuiltInCopyV061IfNeeded() {
        val currentVersion = prefs.getInt(KEY_COPY_MIGRATION_VERSION, 0)
        if (currentVersion >= COPY_MIGRATION_V100) return

        val legacySituationNames = mapOf(
            BuiltInPresets.ID_BUS to "버스·저주파 완화",
            BuiltInPresets.ID_FOCUS to "완전 집중",
            BuiltInPresets.ID_CINEMA to "영화·영상 몰입",
            BuiltInPresets.ID_WALK_SUBWAY to "도보·지하철 이동",
            BuiltInPresets.ID_CAFE to "카페·사무실 대화",
            BuiltInPresets.ID_AWARE to "외부 투명 (Aware)"
        )
        val rawSit = prefs.getString(KEY_SITUATION_PRESETS, null)
        if (!rawSit.isNullOrBlank()) {
            val defaultsById = BuiltInPresets.defaultSituationPresets.associateBy { it.id }
            var list = PresetStoreCodec.decodeSituationPresets(rawSit).toMutableList()
            var changed = false

            if (currentVersion < COPY_MIGRATION_V061) {
                list = list.map { p ->
                    val fresh = defaultsById[p.id]
                    val legacyName = legacySituationNames[p.id]
                    if (fresh != null && p.isBuiltIn && legacyName != null && p.name == legacyName) {
                        changed = true
                        p.copy(
                            name = fresh.name,
                            shortName = fresh.shortName,
                            description = fresh.description
                        )
                    } else {
                        p
                    }
                }.toMutableList()
            }

            if (currentVersion < COPY_MIGRATION_V100) {
                val legacyBusEq = EqSettings(bass = -2, mid = 0, treble = 1)
                val freshBus = defaultsById[BuiltInPresets.ID_BUS]
                val freshWalk = defaultsById[BuiltInPresets.ID_WALK_SUBWAY]

                list = list.map { p ->
                    when {
                        // Upgrade untouched built-in Bus tuning (v0.1..v0.6.1 default ANC 6 & EQ -2/0/+1 -> ANC 4 & EQ -4/+1/+1)
                        p.id == BuiltInPresets.ID_BUS && p.isBuiltIn && freshBus != null &&
                            p.ancLevel == 6 && p.eq == legacyBusEq && p.windBlock && !p.activeSense && p.spatial == SpatialMode.OFF -> {
                            changed = true
                            p.copy(
                                description = freshBus.description,
                                ancLevel = freshBus.ancLevel,
                                eq = freshBus.eq
                            )
                        }
                        // Rename untouched Walk/Subway preset to Walk-only so it does not overlap with new Subway preset
                        p.id == BuiltInPresets.ID_WALK_SUBWAY && p.isBuiltIn && freshWalk != null &&
                            (p.name == "산책·이동" || p.name == "도보·지하철 이동") -> {
                            changed = true
                            p.copy(
                                name = freshWalk.name,
                                shortName = freshWalk.shortName,
                                description = freshWalk.description
                            )
                        }
                        else -> p
                    }
                }.toMutableList()

                // Auto-insert new Subway preset right after Bus if not already present
                if (list.none { it.id == BuiltInPresets.ID_SUBWAY }) {
                    val freshSubway = defaultsById[BuiltInPresets.ID_SUBWAY]
                    if (freshSubway != null) {
                        val busIdx = list.indexOfFirst { it.id == BuiltInPresets.ID_BUS }
                        val insertAt = if (busIdx >= 0) busIdx + 1 else 0
                        list.add(insertAt, freshSubway)
                        // Move built-in walk preset after aware if it would crowd the 4x2 top-6 widget slots
                        val walkIdx = list.indexOfFirst { it.id == BuiltInPresets.ID_WALK_SUBWAY && it.isBuiltIn }
                        val awareIdx = list.indexOfFirst { it.id == BuiltInPresets.ID_AWARE }
                        if (walkIdx in 0..5 && awareIdx > walkIdx) {
                            val walkItem = list.removeAt(walkIdx)
                            val newAwareIdx = list.indexOfFirst { it.id == BuiltInPresets.ID_AWARE }
                            list.add(newAwareIdx + 1, walkItem)
                        }
                        changed = true
                    }
                }
            }

            if (changed) saveSituationPresets(list)
        }

        val legacyEqNames = mapOf(
            "eq_flat" to "원음 플랫 (Flat)",
            "eq_balanced_clean" to "밸런스·오디오파일",
            "eq_low_fatigue" to "장시간 클린",
            "eq_vocal" to "보컬·팟캐스트",
            "eq_vshape" to "팝·힙합·EDM 펀치",
            "eq_cinema" to "시네마·대사",
            "eq_bus_rumble" to "버스 저주파 컷"
        )
        val rawEq = prefs.getString(KEY_EQ_PRESETS, null)
        if (!rawEq.isNullOrBlank() && currentVersion < COPY_MIGRATION_V061) {
            val defaultsById = BuiltInPresets.defaultEqPresets.associateBy { it.id }
            val loaded = PresetStoreCodec.decodeEqPresets(rawEq)
            var changed = false
            val migrated = loaded.map { p ->
                val fresh = defaultsById[p.id]
                val legacyName = legacyEqNames[p.id]
                if (fresh != null && p.isBuiltIn && legacyName != null && p.name == legacyName) {
                    changed = true
                    p.copy(name = fresh.name, subtitle = fresh.subtitle, tip = fresh.tip)
                } else {
                    p
                }
            }
            if (changed) saveEqPresets(migrated)
        }

        val legacyTenBandNames = mapOf(
            BuiltInTenBandPresets.ID_FLAT to "원음 플랫",
            BuiltInTenBandPresets.ID_HARMAN to "하만 타겟 보정",
            BuiltInTenBandPresets.ID_BUS_RUMBLE to "버스 저주파 핀셋 컷",
            BuiltInTenBandPresets.ID_VOCAL to "보컬·팟캐스트",
            BuiltInTenBandPresets.ID_CINEMA to "시네마·OTT",
            BuiltInTenBandPresets.ID_PUNCH to "팝·힙합·EDM 펀치",
            BuiltInTenBandPresets.ID_ACOUSTIC to "어쿠스틱·클래식",
            BuiltInTenBandPresets.ID_LATE_NIGHT to "심야 저볼륨"
        )
        val rawTen = prefs.getString(KEY_TEN_BAND_PRESETS, null)
        if (!rawTen.isNullOrBlank()) {
            val defaultsById = BuiltInTenBandPresets.defaults.associateBy { it.id }
            var list = TenBandPresetCodec.decodePresets(rawTen).toMutableList()
            var changed = false

            if (currentVersion < COPY_MIGRATION_V061) {
                list = list.map { p ->
                    val fresh = defaultsById[p.id]
                    val legacyName = legacyTenBandNames[p.id]
                    if (fresh != null && p.isBuiltIn && legacyName != null && p.name == legacyName) {
                        changed = true
                        p.copy(name = fresh.name, subtitle = fresh.subtitle)
                    } else {
                        p
                    }
                }.toMutableList()
            }

            if (currentVersion < COPY_MIGRATION_V100) {
                val legacyBus10 = TenBandEqSettings.of(-5.5f, -4.5f, -2.5f, -0.5f, 0.0f, 0.5f, 1.5f, 1.0f, 0.0f, 0.5f)
                val freshBus10 = defaultsById[BuiltInTenBandPresets.ID_BUS_RUMBLE]
                list = list.map { p ->
                    if (p.id == BuiltInTenBandPresets.ID_BUS_RUMBLE && p.isBuiltIn && freshBus10 != null &&
                        p.settings.normalized() == legacyBus10
                    ) {
                        changed = true
                        p.copy(subtitle = freshBus10.subtitle, settings = freshBus10.settings)
                    } else {
                        p
                    }
                }.toMutableList()

                if (list.none { it.id == BuiltInTenBandPresets.ID_SUBWAY }) {
                    val freshSubway10 = defaultsById[BuiltInTenBandPresets.ID_SUBWAY]
                    if (freshSubway10 != null) {
                        val busIdx = list.indexOfFirst { it.id == BuiltInTenBandPresets.ID_BUS_RUMBLE }
                        val insertAt = if (busIdx >= 0) busIdx + 1 else list.size
                        list.add(insertAt, freshSubway10)
                        changed = true
                    }
                }
            }

            if (changed) saveTenBandPresets(list)
        }

        prefs.edit().putInt(KEY_COPY_MIGRATION_VERSION, COPY_MIGRATION_V100).apply()
    }

    fun loadSituationPresets(): List<SituationPreset> =
        PresetStoreCodec.decodeSituationPresets(prefs.getString(KEY_SITUATION_PRESETS, null))

    fun saveSituationPresets(presets: List<SituationPreset>) {
        prefs.edit().putString(KEY_SITUATION_PRESETS, PresetStoreCodec.encodeSituationPresets(presets)).apply()
    }

    fun resetSituationPresets(): List<SituationPreset> {
        val defaults = BuiltInPresets.defaultSituationPresets
        saveSituationPresets(defaults)
        return defaults
    }

    fun loadEqPresets(): List<EqPreset> =
        PresetStoreCodec.decodeEqPresets(prefs.getString(KEY_EQ_PRESETS, null))

    fun saveEqPresets(presets: List<EqPreset>) {
        prefs.edit().putString(KEY_EQ_PRESETS, PresetStoreCodec.encodeEqPresets(presets)).apply()
    }

    fun resetEqPresets(): List<EqPreset> {
        val defaults = BuiltInPresets.defaultEqPresets
        saveEqPresets(defaults)
        return defaults
    }

    fun getSelectedDeviceMac(): String? = prefs.getString(KEY_SELECTED_MAC, null)

    fun setSelectedDeviceMac(mac: String?) {
        prefs.edit().putString(KEY_SELECTED_MAC, mac).apply()
    }

    fun getLinkPolicy(): LinkPolicy = LinkPolicy.fromName(prefs.getString(KEY_LINK_POLICY, null))

    fun setLinkPolicy(policy: LinkPolicy) {
        prefs.edit().putString(KEY_LINK_POLICY, policy.name).apply()
    }

    fun getManualProfileId(): String? = prefs.getString(KEY_MANUAL_PROFILE_ID, null)?.takeIf { it.isNotBlank() }

    fun setManualProfileId(profileId: String?) {
        prefs.edit().putString(KEY_MANUAL_PROFILE_ID, profileId).apply()
    }

    fun saveCachedState(state: CachedWidgetState) {
        prefs.edit()
            .putBoolean(KEY_LAST_CONNECTED, state.connected)
            .putString(KEY_LAST_DEVICE_NAME, state.deviceName)
            .putInt(KEY_LAST_BATTERY, state.batteryPercent ?: -1)
            .putBoolean(KEY_LAST_CHARGING, state.isCharging)
            .putInt(KEY_LAST_ANC, state.ancLevel.coerceIn(0, 10))
            .putString(KEY_LAST_SPATIAL, state.spatial.name)
            .putBoolean(KEY_LAST_WIND, state.windBlock)
            .putBoolean(KEY_LAST_ACTIVESENSE, state.activeSense)
            .putString(KEY_LAST_MODE, state.currentMode.name)
            .putString(KEY_LAST_PRESET_ID, state.activePresetId)
            .putString(KEY_LAST_PRESET_NAME, state.activePresetName)
            .putString(KEY_LAST_TRANSPORT, state.transportKind.name)
            .putString(KEY_LAST_STATUS_BADGE, state.statusBadge)
            .putBoolean(KEY_LAST_BUSY, state.isBusy)
            .putString(KEY_LAST_PROFILE_ID, state.profileId)
            .putString(KEY_LAST_ANC_TYPE, state.ancControlType.name)
            .putString(KEY_LAST_ANR_MODE, state.anrMode.name)
            .putBoolean(KEY_LAST_SUPPORTS_SPATIAL, state.supportsSpatial)
            .putBoolean(KEY_LAST_SUPPORTS_WIND, state.supportsWindBlock)
            .putInt(KEY_LAST_BAT_LEFT, state.leftBatteryPercent ?: -1)
            .putInt(KEY_LAST_BAT_RIGHT, state.rightBatteryPercent ?: -1)
            .putInt(KEY_LAST_BAT_CASE, state.caseBatteryPercent ?: -1)
            .apply()
    }

    fun loadCachedState(): CachedWidgetState {
        val bat = prefs.getInt(KEY_LAST_BATTERY, -1)
        val batL = prefs.getInt(KEY_LAST_BAT_LEFT, -1)
        val batR = prefs.getInt(KEY_LAST_BAT_RIGHT, -1)
        val batC = prefs.getInt(KEY_LAST_BAT_CASE, -1)
        val spatial = runCatching {
            SpatialMode.valueOf(prefs.getString(KEY_LAST_SPATIAL, SpatialMode.OFF.name)!!)
        }.getOrDefault(SpatialMode.OFF)
        val mode = runCatching {
            HeadphoneMode.valueOf(prefs.getString(KEY_LAST_MODE, HeadphoneMode.UNKNOWN.name)!!)
        }.getOrDefault(HeadphoneMode.UNKNOWN)
        val transport = runCatching {
            TransportKind.valueOf(prefs.getString(KEY_LAST_TRANSPORT, TransportKind.NONE.name)!!)
        }.getOrDefault(TransportKind.NONE)
        val ancType = runCatching {
            AncControlType.valueOf(prefs.getString(KEY_LAST_ANC_TYPE, AncControlType.AUDIO_SETTINGS_31_10.name)!!)
        }.getOrDefault(AncControlType.AUDIO_SETTINGS_31_10)
        val anrMode = runCatching {
            AnrMode.valueOf(prefs.getString(KEY_LAST_ANR_MODE, AnrMode.HIGH.name)!!)
        }.getOrDefault(AnrMode.HIGH)

        return CachedWidgetState(
            connected = prefs.getBoolean(KEY_LAST_CONNECTED, false),
            deviceName = prefs.getString(KEY_LAST_DEVICE_NAME, "Bose QC Ultra 2") ?: "Bose QC Ultra 2",
            batteryPercent = if (bat in 0..100) bat else null,
            isCharging = prefs.getBoolean(KEY_LAST_CHARGING, false),
            ancLevel = prefs.getInt(KEY_LAST_ANC, 6).coerceIn(0, 10),
            spatial = spatial,
            windBlock = prefs.getBoolean(KEY_LAST_WIND, false),
            activeSense = prefs.getBoolean(KEY_LAST_ACTIVESENSE, false),
            currentMode = mode,
            activePresetId = prefs.getString(KEY_LAST_PRESET_ID, null),
            activePresetName = prefs.getString(KEY_LAST_PRESET_NAME, null),
            transportKind = transport,
            statusBadge = prefs.getString(KEY_LAST_STATUS_BADGE, null),
            isBusy = prefs.getBoolean(KEY_LAST_BUSY, false),
            profileId = prefs.getString(KEY_LAST_PROFILE_ID, BoseDeviceCatalog.ID_QC_ULTRA2) ?: BoseDeviceCatalog.ID_QC_ULTRA2,
            ancControlType = ancType,
            anrMode = anrMode,
            supportsSpatial = prefs.getBoolean(KEY_LAST_SUPPORTS_SPATIAL, true),
            supportsWindBlock = prefs.getBoolean(KEY_LAST_SUPPORTS_WIND, true),
            leftBatteryPercent = if (batL in 0..100) batL else null,
            rightBatteryPercent = if (batR in 0..100) batR else null,
            caseBatteryPercent = if (batC in 0..100) batC else null
        )
    }

    fun saveLastEq(eq: EqSettings) {
        prefs.edit()
            .putInt(KEY_LAST_EQ_BASS, eq.bass)
            .putInt(KEY_LAST_EQ_MID, eq.mid)
            .putInt(KEY_LAST_EQ_TREBLE, eq.treble)
            .apply()
    }

    fun loadLastEq(): EqSettings = EqSettings(
        bass = prefs.getInt(KEY_LAST_EQ_BASS, 0),
        mid = prefs.getInt(KEY_LAST_EQ_MID, 0),
        treble = prefs.getInt(KEY_LAST_EQ_TREBLE, 0)
    ).clamped()

    // --- 10-Band Precision EQ (DynamicsProcessing) ---

    fun loadTenBandPresets(): List<TenBandEqPreset> =
        TenBandPresetCodec.decodePresets(prefs.getString(KEY_TEN_BAND_PRESETS, null))

    fun saveTenBandPresets(presets: List<TenBandEqPreset>) {
        prefs.edit().putString(KEY_TEN_BAND_PRESETS, TenBandPresetCodec.encodePresets(presets)).apply()
    }

    fun resetTenBandPresets(): List<TenBandEqPreset> {
        val defaults = BuiltInTenBandPresets.defaults
        saveTenBandPresets(defaults)
        return defaults
    }

    fun isTenBandEnabled(): Boolean = prefs.getBoolean(KEY_TEN_BAND_ENABLED, false)

    fun setTenBandEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TEN_BAND_ENABLED, enabled).apply()
    }

    fun isTenBandAutoPreamp(): Boolean = prefs.getBoolean(KEY_TEN_BAND_AUTO_PREAMP, true)

    fun setTenBandAutoPreamp(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TEN_BAND_AUTO_PREAMP, enabled).apply()
    }

    fun getTenBandManualPreampDb(): Float =
        TenBandEqSpec.clampManualPreamp(prefs.getFloat(KEY_TEN_BAND_MANUAL_PREAMP, 0f))

    fun setTenBandManualPreampDb(db: Float) {
        prefs.edit().putFloat(KEY_TEN_BAND_MANUAL_PREAMP, TenBandEqSpec.clampManualPreamp(db)).apply()
    }

    fun isTenBandLimiterEnabled(): Boolean = prefs.getBoolean(KEY_TEN_BAND_LIMITER, true)

    fun setTenBandLimiterEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TEN_BAND_LIMITER, enabled).apply()
    }

    fun getTenBandActivePresetId(): String? = prefs.getString(KEY_TEN_BAND_ACTIVE_PRESET, BuiltInTenBandPresets.ID_FLAT)

    fun setTenBandActivePresetId(presetId: String?) {
        prefs.edit().putString(KEY_TEN_BAND_ACTIVE_PRESET, presetId).apply()
    }

    fun loadTenBandGains(): TenBandEqSettings =
        TenBandPresetCodec.decodeGains(prefs.getString(KEY_TEN_BAND_GAINS, null))

    fun saveTenBandGains(settings: TenBandEqSettings) {
        prefs.edit().putString(KEY_TEN_BAND_GAINS, TenBandPresetCodec.encodeGains(settings)).apply()
    }

    // --- Play Flavor Pro Entitlement Offline Cache & 24h Trial ---

    fun getAdFreeUntilMs(): Long = prefs.getLong(KEY_AD_FREE_UNTIL_MS, 0L)

    fun setAdFreeUntilMs(epochMs: Long) {
        prefs.edit().putLong(KEY_AD_FREE_UNTIL_MS, epochMs).apply()
    }

    fun isProPurchasedCached(): Boolean = prefs.getBoolean(KEY_PRO_PURCHASED_CACHED, false)

    fun setProPurchasedCached(purchased: Boolean) {
        prefs.edit().putBoolean(KEY_PRO_PURCHASED_CACHED, purchased).apply()
    }

    fun hasProAccessNow(isPlayFlavor: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean =
        com.bosecontrol.bmap.billing.ProEntitlementPolicy.evaluate(
            isPlayFlavor = isPlayFlavor,
            isPurchased = isProPurchasedCached(),
            trialExpiryMs = getAdFreeUntilMs(),
            nowMs = nowMs
        ).hasProAccess

    companion object {
        private const val PREFS_NAME = "bose_control_prefs"
        private const val KEY_SITUATION_PRESETS = "situation_presets_json"
        private const val KEY_EQ_PRESETS = "eq_presets_json"
        private const val KEY_SELECTED_MAC = "selected_mac"
        private const val KEY_LINK_POLICY = "link_policy"
        private const val KEY_MANUAL_PROFILE_ID = "manual_profile_id"

        private const val KEY_LAST_CONNECTED = "last_connected"
        private const val KEY_LAST_DEVICE_NAME = "last_device_name"
        private const val KEY_LAST_BATTERY = "last_battery"
        private const val KEY_LAST_CHARGING = "last_charging"
        private const val KEY_LAST_ANC = "last_anc"
        private const val KEY_LAST_SPATIAL = "last_spatial"
        private const val KEY_LAST_WIND = "last_wind"
        private const val KEY_LAST_ACTIVESENSE = "last_activesense"
        private const val KEY_LAST_MODE = "last_mode"
        private const val KEY_LAST_PRESET_ID = "last_preset_id"
        private const val KEY_LAST_PRESET_NAME = "last_preset_name"
        private const val KEY_LAST_TRANSPORT = "last_transport"
        private const val KEY_LAST_STATUS_BADGE = "last_status_badge"
        private const val KEY_LAST_BUSY = "last_busy"
        private const val KEY_LAST_PROFILE_ID = "last_profile_id"
        private const val KEY_LAST_ANC_TYPE = "last_anc_type"
        private const val KEY_LAST_ANR_MODE = "last_anr_mode"
        private const val KEY_LAST_SUPPORTS_SPATIAL = "last_supports_spatial"
        private const val KEY_LAST_SUPPORTS_WIND = "last_supports_wind"
        private const val KEY_LAST_BAT_LEFT = "last_bat_left"
        private const val KEY_LAST_BAT_RIGHT = "last_bat_right"
        private const val KEY_LAST_BAT_CASE = "last_bat_case"
        private const val KEY_LAST_EQ_BASS = "last_eq_bass"
        private const val KEY_LAST_EQ_MID = "last_eq_mid"
        private const val KEY_LAST_EQ_TREBLE = "last_eq_treble"

        private const val KEY_TEN_BAND_PRESETS = "ten_band_presets_json"
        private const val KEY_TEN_BAND_ENABLED = "ten_band_enabled"
        private const val KEY_TEN_BAND_AUTO_PREAMP = "ten_band_auto_preamp"
        private const val KEY_TEN_BAND_MANUAL_PREAMP = "ten_band_manual_preamp"
        private const val KEY_TEN_BAND_LIMITER = "ten_band_limiter"
        private const val KEY_TEN_BAND_ACTIVE_PRESET = "ten_band_active_preset"
        private const val KEY_TEN_BAND_GAINS = "ten_band_gains_json"
        private const val KEY_AD_FREE_UNTIL_MS = "ad_free_until_ms"
        private const val KEY_PRO_PURCHASED_CACHED = "pro_purchased_cached"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_COPY_MIGRATION_VERSION = "copy_migration_version"
        private const val COPY_MIGRATION_V061 = 1
        private const val COPY_MIGRATION_V100 = 2
    }
}
