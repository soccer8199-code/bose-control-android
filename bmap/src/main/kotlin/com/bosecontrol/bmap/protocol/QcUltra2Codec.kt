package com.bosecontrol.bmap.protocol

enum class SpatialMode(val wireValue: Int, val displayNameKo: String, val shortLabelKo: String) {
    OFF(0, "끔 (Off)", "끔"),
    STILL(1, "정적 (Still)", "정적"),
    MOTION(2, "동적 (Motion)", "동적");

    fun next(): SpatialMode = when (this) {
        OFF -> STILL
        STILL -> MOTION
        MOTION -> OFF
    }

    companion object {
        fun fromWire(value: Int): SpatialMode = entries.firstOrNull { it.wireValue == value } ?: OFF
    }
}

enum class HeadphoneMode(val wireIndex: Int, val displayNameKo: String) {
    QUIET(0, "Quiet (완전 차단)"),
    AWARE(1, "Aware (외부 투명)"),
    IMMERSION(2, "Immersion (몰입)"),
    CINEMA(3, "Cinema (시네마)"),
    CUSTOM(0xFF, "Custom (사용자)"),
    UNKNOWN(-1, "알 수 없음");

    companion object {
        fun fromWire(index: Int): HeadphoneMode = entries.firstOrNull { it.wireIndex == (index and 0xFF) } ?: UNKNOWN
    }
}

enum class EqBand(val bandId: Int, val labelKo: String) {
    BASS(0, "저음 (Bass)"),
    MID(1, "중음 (Mid)"),
    TREBLE(2, "고음 (Treble)");

    companion object {
        fun fromId(id: Int): EqBand? = entries.firstOrNull { it.bandId == id }
    }
}

data class EqSettings(
    val bass: Int = 0,
    val mid: Int = 0,
    val treble: Int = 0
) {
    fun clamped(): EqSettings = EqSettings(
        bass = bass.coerceIn(MIN_LEVEL, MAX_LEVEL),
        mid = mid.coerceIn(MIN_LEVEL, MAX_LEVEL),
        treble = treble.coerceIn(MIN_LEVEL, MAX_LEVEL)
    )

    fun formatCompact(): String = "${signed(bass)} / ${signed(mid)} / ${signed(treble)}"

    private fun signed(v: Int): String = if (v > 0) "+$v" else v.toString()

    companion object {
        const val MIN_LEVEL = -10
        const val MAX_LEVEL = 10
        val FLAT = EqSettings(0, 0, 0)
    }
}

data class EqBandReading(
    val band: EqBand,
    val min: Int,
    val max: Int,
    val current: Int
)

data class AudioSettings(
    val cncLevel: Int = 10,
    val autoCnc: Boolean = false,
    val spatial: SpatialMode = SpatialMode.OFF,
    val windBlock: Boolean = false,
    val ancToggle: Boolean = true
) {
    fun clamped(): AudioSettings = copy(cncLevel = cncLevel.coerceIn(0, 10))
}

data class BatteryComponent(
    val componentId: Int,
    val percent: Int,
    val flags: Int
)

data class BatteryInfo(
    val percent: Int,
    val components: List<BatteryComponent> = emptyList()
)

data class SidetoneState(
    val persist: Int = 1,
    val level: Int = 0
)

data class PairedDeviceInfo(
    val mac: String,
    val name: String? = null,
    val isActive: Boolean = false
)

enum class SourceType(val wireCode: Int, val label: String) {
    BLUETOOTH(1, "Bluetooth"),
    AUX(2, "AUX"),
    UNKNOWN(0, "Unknown");

    companion object {
        fun fromWire(code: Int): SourceType = entries.firstOrNull { it.wireCode == code } ?: UNKNOWN
    }
}

data class ActiveSourceInfo(
    val sourceType: SourceType,
    val mac: String?
)

data class ModeConfigItem(
    val index: Int,
    val name: String,
    val rawHex: String
)

object QcUltra2Codec {

    fun buildGetFirmware(): BmapPacket =
        BmapPacket(BmapFblocks.PRODUCT_INFO_FBLOCK, BmapFblocks.FIRMWARE_FUNC, BmapOp.GET)

    fun parseFirmware(payload: ByteArray): String =
        payload.takeWhile { it.toInt() != 0 }.toByteArray().toString(Charsets.US_ASCII).trim()

    fun buildGetProductName(): BmapPacket =
        BmapPacket(BmapFblocks.SETTINGS_FBLOCK, BmapFblocks.PRODUCT_NAME_FUNC, BmapOp.GET)

    fun parseProductName(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val bytes = if (payload.size > 1) payload.copyOfRange(1, payload.size) else payload
        return bytes.takeWhile { it.toInt() != 0 }.toByteArray().toString(Charsets.UTF_8).trim()
    }

    // [1.7] 3-Band EQ
    fun buildGetEq(): BmapPacket =
        BmapPacket(BmapFblocks.SETTINGS_FBLOCK, BmapFblocks.EQ_FUNC, BmapOp.GET)

    fun buildSetEqBand(band: EqBand, value: Int): BmapPacket {
        val clamped = value.coerceIn(EqSettings.MIN_LEVEL, EqSettings.MAX_LEVEL)
        return BmapPacket(
            fblock = BmapFblocks.SETTINGS_FBLOCK,
            func = BmapFblocks.EQ_FUNC,
            op = BmapOp.SETGET,
            payload = byteArrayOf(clamped.toByte(), band.bandId.toByte())
        )
    }

    fun buildSetAllEqBands(eq: EqSettings): List<BmapPacket> {
        val c = eq.clamped()
        return listOf(
            buildSetEqBand(EqBand.BASS, c.bass),
            buildSetEqBand(EqBand.MID, c.mid),
            buildSetEqBand(EqBand.TREBLE, c.treble)
        )
    }

    fun parseEqReadings(payload: ByteArray): List<EqBandReading> {
        val readings = mutableListOf<EqBandReading>()
        var i = 0
        while (i + 4 <= payload.size) {
            val minSigned = payload[i].toInt()
            val maxSigned = payload[i + 1].toInt()
            val curSigned = payload[i + 2].toInt()
            val bandId = payload[i + 3].toInt() and 0xFF
            val band = EqBand.fromId(bandId)
            if (band != null) {
                readings.add(EqBandReading(band, minSigned, maxSigned, curSigned))
            }
            i += 4
        }
        return readings
    }

    fun parseEqSettings(payload: ByteArray): EqSettings? {
        val readings = parseEqReadings(payload)
        if (readings.isEmpty()) return null
        val bass = readings.firstOrNull { it.band == EqBand.BASS }?.current ?: 0
        val mid = readings.firstOrNull { it.band == EqBand.MID }?.current ?: 0
        val treble = readings.firstOrNull { it.band == EqBand.TREBLE }?.current ?: 0
        return EqSettings(bass, mid, treble).clamped()
    }

    // [1.10] Multipoint
    fun buildGetMultipoint(): BmapPacket =
        BmapPacket(BmapFblocks.SETTINGS_FBLOCK, BmapFblocks.MULTIPOINT_FUNC, BmapOp.GET)

    fun buildSetMultipoint(enabled: Boolean): BmapPacket =
        BmapPacket(
            BmapFblocks.SETTINGS_FBLOCK,
            BmapFblocks.MULTIPOINT_FUNC,
            BmapOp.SETGET,
            byteArrayOf(if (enabled) 1 else 0)
        )

    fun parseMultipoint(payload: ByteArray): Boolean? {
        if (payload.isEmpty()) return null
        return ((payload[0].toInt() and 0xFF) and 0x02) != 0
    }

    // [1.11] Sidetone
    fun buildGetSidetone(): BmapPacket =
        BmapPacket(BmapFblocks.SETTINGS_FBLOCK, BmapFblocks.SIDETONE_FUNC, BmapOp.GET)

    fun buildSetSidetone(level: Int, persist: Int = 1): BmapPacket =
        BmapPacket(
            BmapFblocks.SETTINGS_FBLOCK,
            BmapFblocks.SIDETONE_FUNC,
            BmapOp.SETGET,
            byteArrayOf((persist and 0xFF).toByte(), level.coerceIn(0, 3).toByte())
        )

    fun parseSidetone(payload: ByteArray): SidetoneState? {
        if (payload.isEmpty()) return null
        return if (payload.size >= 2) {
            SidetoneState(
                persist = payload[0].toInt() and 0xFF,
                level = payload[1].toInt() and 0xFF
            )
        } else {
            SidetoneState(persist = 1, level = payload[0].toInt() and 0xFF)
        }
    }

    // [2.2] Battery (supports single-byte & multi-component 4-byte records defensively)
    fun buildGetBattery(): BmapPacket =
        BmapPacket(BmapFblocks.STATUS_FBLOCK, BmapFblocks.BATTERY_FUNC, BmapOp.GET)

    fun parseBattery(payload: ByteArray): BatteryInfo? {
        if (payload.isEmpty()) return null

        // Multi-component 4-byte records heuristic:
        // e.g. [componentId (0..3), percent (0..100), flags, reserved] repeated
        if (payload.size >= 4 && payload.size % 4 == 0) {
            val firstByte = payload[0].toInt() and 0xFF
            val secondByte = payload[1].toInt() and 0xFF
            val looksLikeComponentRecords =
                (payload.size >= 8 && firstByte in 0..3 && secondByte in 0..100) ||
                    (payload.size == 4 && firstByte in 0..3 && secondByte in 1..100)

            if (looksLikeComponentRecords) {
                val comps = mutableListOf<BatteryComponent>()
                var i = 0
                while (i + 4 <= payload.size) {
                    val compId = payload[i].toInt() and 0xFF
                    val pct = (payload[i + 1].toInt() and 0xFF).coerceIn(0, 100)
                    val flags = payload[i + 2].toInt() and 0xFF
                    comps.add(BatteryComponent(compId, pct, flags))
                    i += 4
                }
                val primary = comps.firstOrNull { it.percent in 0..100 }?.percent ?: 0
                return BatteryInfo(percent = primary, components = comps)
            }
        }

        val rawPct = payload[0].toInt() and 0xFF
        if (rawPct in 0..100) {
            return BatteryInfo(percent = rawPct)
        }
        // Fallback: find first byte in 0..100
        val fallback = payload.map { it.toInt() and 0xFF }.firstOrNull { it in 0..100 } ?: return null
        return BatteryInfo(percent = fallback)
    }

    // [2.3] ChargingState
    fun buildGetChargingState(): BmapPacket =
        BmapPacket(BmapFblocks.STATUS_FBLOCK, BmapFblocks.CHARGING_STATE_FUNC, BmapOp.GET)

    fun parseChargingState(payload: ByteArray): Boolean? {
        if (payload.isEmpty()) return null
        return (payload[0].toInt() and 0xFF) != 0
    }

    // [4.4] PairedDevices, [4.5] DeviceInfo, [4.12] AudioRouting
    fun buildGetPairedDevices(): BmapPacket =
        BmapPacket(BmapFblocks.DEVICE_MGMT_FBLOCK, BmapFblocks.PAIRED_DEVICES_FUNC, BmapOp.GET)

    fun parsePairedDevices(payload: ByteArray): List<String> {
        if (payload.size < 6) return emptyList()
        val startOffset = when {
            payload.size % 6 == 0 -> 0
            (payload.size - 1) % 6 == 0 -> 1 // optional leading status/count byte
            else -> 0
        }
        val macs = mutableListOf<String>()
        var i = startOffset
        while (i + 6 <= payload.size) {
            val macBytes = payload.copyOfRange(i, i + 6)
            if (macBytes.any { it.toInt() != 0 }) {
                macs.add(formatMac(macBytes))
            }
            i += 6
        }
        return macs
    }

    fun buildGetDeviceInfo(mac: String): BmapPacket =
        BmapPacket(
            BmapFblocks.DEVICE_MGMT_FBLOCK,
            BmapFblocks.DEVICE_INFO_FUNC,
            BmapOp.GET,
            parseMac(mac)
        )

    fun parseDeviceInfoName(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val markerIdx = payload.indexOfFirst { (it.toInt() and 0xFF) == 0x03 }
        if (markerIdx >= 0 && markerIdx + 1 < payload.size) {
            val slice = payload.copyOfRange(markerIdx + 1, payload.size)
                .takeWhile { it.toInt() != 0 }
                .toByteArray()
            val name = slice.toString(Charsets.UTF_8).trim()
            if (name.isNotEmpty()) return name
        }
        // Fallback: if payload starts with 6-byte MAC + metadata, scan printable UTF-8 tail
        if (payload.size > 8) {
            val tail = payload.copyOfRange(8, payload.size)
                .dropWhile { (it.toInt() and 0xFF) < 0x20 }
                .takeWhile { it.toInt() != 0 }
                .toByteArray()
                .toString(Charsets.UTF_8)
                .trim()
            if (tail.isNotEmpty()) return tail
        }
        return null
    }

    fun buildAudioRouting(mac: String): BmapPacket {
        val macBytes = parseMac(mac)
        val payload = ByteArray(7)
        payload[0] = 0x82.toByte()
        macBytes.copyInto(payload, destinationOffset = 1)
        return BmapPacket(
            BmapFblocks.DEVICE_MGMT_FBLOCK,
            BmapFblocks.AUDIO_ROUTING_FUNC,
            BmapOp.START,
            payload
        )
    }

    // [5.1] ActiveSource
    fun buildGetActiveSource(): BmapPacket =
        BmapPacket(BmapFblocks.AUDIO_MGMT_FBLOCK, BmapFblocks.ACTIVE_SOURCE_FUNC, BmapOp.GET)

    fun parseActiveSource(payload: ByteArray): ActiveSourceInfo? {
        if (payload.size < 3) return null
        val type = SourceType.fromWire(payload[2].toInt() and 0xFF)
        val mac = if (payload.size >= 9) {
            val macBytes = payload.copyOfRange(3, 9)
            if (macBytes.any { it.toInt() != 0 }) formatMac(macBytes) else null
        } else null
        return ActiveSourceInfo(type, mac)
    }

    // [9.2] NotificationByFblock
    fun buildEnableNotifications(
        fblocks: List<Int> = listOf(
            BmapFblocks.SETTINGS_FBLOCK,
            BmapFblocks.STATUS_FBLOCK,
            BmapFblocks.AUDIO_MGMT_FBLOCK,
            BmapFblocks.AUDIO_CONTROL_FBLOCK
        )
    ): BmapPacket {
        // Common BMAP [9.2] bitmask/list payload: fblock IDs to subscribe to
        val payload = ByteArray(fblocks.size) { i -> (fblocks[i] and 0xFF).toByte() }
        return BmapPacket(
            BmapFblocks.NOTIFICATIONS_FBLOCK,
            BmapFblocks.NOTIFICATION_BY_FBLOCK_FUNC,
            BmapOp.SETGET,
            payload
        )
    }

    // [31.1] GetAllModes & [31.6] ModeConfigStatus
    fun buildGetAllModes(): BmapPacket =
        BmapPacket(BmapFblocks.AUDIO_CONTROL_FBLOCK, BmapFblocks.GET_ALL_MODES_FUNC, BmapOp.START)

    fun parseModeConfigStatus(payload: ByteArray): ModeConfigItem? {
        if (payload.isEmpty()) return null
        val index = payload[0].toInt() and 0xFF
        // Extract printable UTF-8 name if present after mode header bytes
        val printable = payload.drop(1)
            .dropWhile { b -> val v = b.toInt() and 0xFF; v < 0x20 || v > 0x7E }
            .takeWhile { b -> val v = b.toInt() and 0xFF; v != 0 }
            .toByteArray()
            .toString(Charsets.UTF_8)
            .trim()
        val resolvedName = printable.ifEmpty { HeadphoneMode.fromWire(index).displayNameKo }
        return ModeConfigItem(
            index = index,
            name = resolvedName,
            rawHex = BmapCodec.toHex(payload)
        )
    }

    // [31.3] CurrentMode
    fun buildGetCurrentMode(): BmapPacket =
        BmapPacket(BmapFblocks.AUDIO_CONTROL_FBLOCK, BmapFblocks.CURRENT_MODE_FUNC, BmapOp.GET)

    fun buildSetCurrentMode(mode: HeadphoneMode): BmapPacket =
        BmapPacket(
            BmapFblocks.AUDIO_CONTROL_FBLOCK,
            BmapFblocks.CURRENT_MODE_FUNC,
            BmapOp.START,
            byteArrayOf((mode.wireIndex and 0xFF).toByte())
        )

    fun parseCurrentMode(payload: ByteArray): HeadphoneMode? {
        if (payload.isEmpty()) return null
        return HeadphoneMode.fromWire(payload[0].toInt() and 0xFF)
    }

    // [31.10] AudioSettings (5 bytes)
    fun buildGetAudioSettings(): BmapPacket =
        BmapPacket(BmapFblocks.AUDIO_CONTROL_FBLOCK, BmapFblocks.AUDIO_SETTINGS_FUNC, BmapOp.GET)

    /**
     * Encodes [AudioSettings] into the 5-byte `[31.10]` payload.
     *
     * IMPORTANT QC Ultra 2 HP firmware guard:
     * Sending `autoCnc = 1` via `[31.10]` can return Runtime Error 8 on QC Ultra 2 HP.
     * By default (`allowAutoCnc = false`), byte[1] is forced to `0`.
     * Pass `allowAutoCnc = true` ONLY inside the explicit guarded ActiveSense attempt path.
     */
    fun encodeAudioSettingsPayload(settings: AudioSettings, allowAutoCnc: Boolean = false): ByteArray {
        val c = settings.clamped()
        val autoCncByte = if (allowAutoCnc && c.autoCnc) 1 else 0
        return byteArrayOf(
            c.cncLevel.toByte(),
            autoCncByte.toByte(),
            c.spatial.wireValue.toByte(),
            (if (c.windBlock) 1 else 0).toByte(),
            (if (c.ancToggle) 1 else 0).toByte()
        )
    }

    fun buildSetAudioSettings(settings: AudioSettings, allowAutoCnc: Boolean = false): BmapPacket =
        BmapPacket(
            fblock = BmapFblocks.AUDIO_CONTROL_FBLOCK,
            func = BmapFblocks.AUDIO_SETTINGS_FUNC,
            op = BmapOp.SETGET,
            payload = encodeAudioSettingsPayload(settings, allowAutoCnc = allowAutoCnc)
        )

    fun parseAudioSettings(payload: ByteArray): AudioSettings? {
        if (payload.size < 5) return null
        return AudioSettings(
            cncLevel = (payload[0].toInt() and 0xFF).coerceIn(0, 10),
            autoCnc = (payload[1].toInt() and 0xFF) != 0,
            spatial = SpatialMode.fromWire(payload[2].toInt() and 0xFF),
            windBlock = (payload[3].toInt() and 0xFF) != 0,
            ancToggle = (payload[4].toInt() and 0xFF) != 0
        )
    }

    fun formatMac(bytes: ByteArray): String {
        require(bytes.size == 6) { "MAC must be 6 bytes" }
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    fun parseMac(mac: String): ByteArray {
        val clean = mac.replace(":", "").replace("-", "").trim()
        require(clean.length == 12) { "Invalid MAC address: $mac" }
        return ByteArray(6) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
