package com.bosecontrol.data

import android.content.SharedPreferences
import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.preset.PresetStoreCodec
import com.bosecontrol.bmap.preset.SituationPreset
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
        assertEquals(3, migrated.size)

        // Untouched built-in name updated, while user's customized ancLevel=7 is preserved!
        val bus = migrated.first { it.id == BuiltInPresets.ID_BUS }
        assertEquals("버스·차량", bus.name)
        assertEquals(7, bus.ancLevel)

        // User-renamed built-in preset is NOT overwritten
        val focus = migrated.first { it.id == BuiltInPresets.ID_FOCUS }
        assertEquals("내 집중 모드", focus.name)
        assertEquals("내가 바꾼 설명", focus.description)

        // User-created custom preset is untouched
        val custom = migrated.first { it.id == "custom_flight" }
        assertEquals("비행기", custom.name)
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
