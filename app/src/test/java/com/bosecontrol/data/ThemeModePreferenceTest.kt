package com.bosecontrol.data

import android.content.SharedPreferences
import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.preset.BuiltInTenBandPresets
import com.bosecontrol.bmap.preset.PresetStoreCodec
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.theme.ThemeMode
import org.junit.Assert.*
import org.junit.Test

class ThemeModePreferenceTest {

    @Test
    fun initialPreferenceReturnsSystemDefault() {
        val prefs = AppPreferences(InMemorySharedPreferences())
        assertEquals(ThemeMode.SYSTEM, prefs.getThemeMode())
    }

    @Test
    fun savingDarkAndLightPersistsExactEnumName() {
        val backing = InMemorySharedPreferences()
        val prefs = AppPreferences(backing)

        prefs.setThemeMode(ThemeMode.DARK)
        assertEquals("DARK", backing.getString("theme_mode", null))
        assertEquals(ThemeMode.DARK, prefs.getThemeMode())

        prefs.setThemeMode(ThemeMode.LIGHT)
        assertEquals("LIGHT", backing.getString("theme_mode", null))
        assertEquals(ThemeMode.LIGHT, prefs.getThemeMode())

        prefs.setThemeMode(ThemeMode.SYSTEM)
        assertEquals("SYSTEM", backing.getString("theme_mode", null))
        assertEquals(ThemeMode.SYSTEM, prefs.getThemeMode())
    }

    @Test
    fun corruptedStoredThemeStringSafelyFallsBackToSystem() {
        val backing = InMemorySharedPreferences()
        backing.edit().putString("theme_mode", "BROKEN_THEME").apply()
        val prefs = AppPreferences(backing)
        assertEquals(ThemeMode.SYSTEM, prefs.getThemeMode())
    }

    @Test
    fun v061BuiltInCopyMigrationUpdatesUntouchedBuiltInsAndPreservesCustomPresets() {
        val backing = InMemorySharedPreferences()
        val prefs = AppPreferences(backing)

        // Simulate existing v0.6.0 user who customized bus ANC=7, renamed focus, and added a custom preset
        val legacyList = listOf(
            SituationPreset(
                id = BuiltInPresets.ID_BUS,
                name = "버스·저주파 완화",
                shortName = "버스",
                iconKey = "bus",
                description = "이압·방지턱 퍽소리 방지",
                ancLevel = 7, // user customized ANC value!
                modeHint = HeadphoneMode.CUSTOM,
                windBlock = true,
                activeSense = false,
                spatial = SpatialMode.OFF,
                eq = EqSettings(-2, 0, 1),
                isBuiltIn = true
            ),
            SituationPreset(
                id = BuiltInPresets.ID_FOCUS,
                name = "내 집중 모드", // user renamed!
                shortName = "내집",
                iconKey = "focus",
                description = "내가 바꾼 설명",
                ancLevel = 10,
                modeHint = HeadphoneMode.QUIET,
                windBlock = false,
                activeSense = false,
                spatial = SpatialMode.OFF,
                eq = EqSettings.FLAT,
                isBuiltIn = true
            ),
            SituationPreset(
                id = "custom_flight",
                name = "비행기",
                shortName = "비행",
                iconKey = "custom",
                description = "장거리 비행",
                ancLevel = 10,
                modeHint = HeadphoneMode.QUIET,
                windBlock = false,
                activeSense = false,
                spatial = SpatialMode.OFF,
                eq = EqSettings.FLAT,
                isBuiltIn = false
            )
        )
        prefs.saveSituationPresets(legacyList)
        prefs.migrateBuiltInCopyV061IfNeeded()

        val migrated = prefs.loadSituationPresets()
        assertEquals(4, migrated.size) // original 3 + newly inserted preset_subway

        // Untouched built-in name updated, while user's customized ancLevel=7 is preserved!
        val bus = migrated.first { it.id == BuiltInPresets.ID_BUS }
        assertEquals("버스·차량", bus.name)
        assertEquals(7, bus.ancLevel)

        // New Subway preset auto-inserted right after Bus
        assertEquals(BuiltInPresets.ID_SUBWAY, migrated[1].id)
        assertEquals(9, migrated[1].ancLevel)

        // User-renamed built-in preset is NOT overwritten
        val focus = migrated.first { it.id == BuiltInPresets.ID_FOCUS }
        assertEquals("내 집중 모드", focus.name)
        assertEquals("내가 바꾼 설명", focus.description)

        // User-created custom preset is untouched
        val custom = migrated.first { it.id == "custom_flight" }
        assertEquals("비행기", custom.name)
    }

    @Test
    fun v100MigrationUpgradesUntouchedBusAndAddsSubwayInBothSituationAndTenBandPresets() {
        val backing = InMemorySharedPreferences()
        backing.edit().putInt("copy_migration_version", 1).apply() // simulate existing v0.6.1 user
        val prefs = AppPreferences(backing)

        val v061Situation = listOf(
            SituationPreset(
                id = BuiltInPresets.ID_BUS,
                name = "버스·차량",
                shortName = "버스",
                iconKey = "bus",
                description = "울림·바람 소리 줄이기",
                ancLevel = 6,
                modeHint = HeadphoneMode.CUSTOM,
                windBlock = true,
                activeSense = false,
                spatial = SpatialMode.OFF,
                eq = EqSettings(-2, 0, 1),
                isBuiltIn = true,
                tenBandPresetId = BuiltInTenBandPresets.ID_BUS_RUMBLE
            ),
            SituationPreset(
                id = BuiltInPresets.ID_WALK_SUBWAY,
                name = "산책·이동",
                shortName = "이동",
                iconKey = "walk",
                description = "바람 차단 · 머리 추적",
                ancLevel = 9,
                modeHint = HeadphoneMode.CUSTOM,
                windBlock = true,
                activeSense = false,
                spatial = SpatialMode.MOTION,
                eq = EqSettings(1, 0, 0),
                isBuiltIn = true
            ),
            SituationPreset(
                id = BuiltInPresets.ID_AWARE,
                name = "주변 소리",
                shortName = "주변",
                iconKey = "aware",
                description = "바깥 소리 또렷하게",
                ancLevel = 0,
                modeHint = HeadphoneMode.AWARE,
                windBlock = false,
                activeSense = true,
                spatial = SpatialMode.OFF,
                eq = EqSettings.FLAT,
                isBuiltIn = true
            )
        )
        prefs.saveSituationPresets(v061Situation)

        val v061TenBand = listOf(
            TenBandEqPreset(
                id = BuiltInTenBandPresets.ID_BUS_RUMBLE,
                name = "울림 줄이기",
                subtitle = "차량·엔진 소리의 웅웅거림 감소",
                settings = TenBandEqSettings.of(-5.5f, -4.5f, -2.5f, -0.5f, 0.0f, 0.5f, 1.5f, 1.0f, 0.0f, 0.5f),
                isBuiltIn = true
            )
        )
        prefs.saveTenBandPresets(v061TenBand)

        prefs.migrateBuiltInCopyV061IfNeeded()

        val sitAfter = prefs.loadSituationPresets()
        assertEquals(4, sitAfter.size)
        val bus = sitAfter[0]
        assertEquals(4, bus.ancLevel)
        assertEquals(EqSettings(-4, 1, 1), bus.eq)
        assertEquals(BuiltInPresets.ID_SUBWAY, sitAfter[1].id)
        val walk = sitAfter.first { it.id == BuiltInPresets.ID_WALK_SUBWAY }
        assertEquals("산책·도보", walk.name)
        assertEquals("도보", walk.shortName)

        val eq10After = prefs.loadTenBandPresets()
        assertEquals(2, eq10After.size)
        assertEquals(
            listOf(-7.0f, -5.5f, -3.5f, -1.0f, 0.5f, 1.0f, 1.5f, 1.0f, 0.5f, 0.5f),
            eq10After[0].settings.gainsDb
        )
        assertEquals(BuiltInTenBandPresets.ID_SUBWAY, eq10After[1].id)
        assertEquals(
            listOf(-3.0f, -2.5f, -1.5f, 0.0f, 0.5f, 1.5f, 1.0f, -1.5f, -2.0f, -1.0f),
            eq10After[1].settings.gainsDb
        )
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl(map)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private class EditorImpl(private val backing: MutableMap<String, Any?>) : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) backing.clear()
                pending.forEach { (k, v) ->
                    if (v == null) backing.remove(k) else backing[k] = v
                }
            }
        }
    }
}
