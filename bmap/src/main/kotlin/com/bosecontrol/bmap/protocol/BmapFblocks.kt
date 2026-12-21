package com.bosecontrol.bmap.protocol

object BmapFblocks {
    const val PRODUCT_INFO_FBLOCK = 0
    const val INIT_VERSION_FUNC = 1 // [0.1] BMAP version / QC35 mandatory init
    const val FIRMWARE_FUNC = 5 // [0.5]

    const val SETTINGS_FBLOCK = 1
    const val PRODUCT_NAME_FUNC = 2 // [1.2]
    const val CNC_FUNC = 5 // [1.5] Controlled Noise Cancellation (NC700, QC45, QC 2023/SC, QC Earbuds)
    const val ANR_FUNC = 6 // [1.6] Discrete ANR (QC35 / QC35 II)
    const val EQ_FUNC = 7 // [1.7]
    const val MULTIPOINT_FUNC = 10 // [1.10]
    const val SIDETONE_FUNC = 11 // [1.11]

    const val STATUS_FBLOCK = 2
    const val BATTERY_FUNC = 2 // [2.2]
    const val CHARGING_STATE_FUNC = 3 // [2.3]

    const val DEVICE_MGMT_FBLOCK = 4
    const val PAIRED_DEVICES_FUNC = 4 // [4.4]
    const val DEVICE_INFO_FUNC = 5 // [4.5]
    const val AUDIO_ROUTING_FUNC = 12 // [4.12]

    const val AUDIO_MGMT_FBLOCK = 5
    const val ACTIVE_SOURCE_FUNC = 1 // [5.1]

    const val NOTIFICATIONS_FBLOCK = 9
    const val NOTIFICATION_BY_FBLOCK_FUNC = 2 // [9.2]

    const val AUDIO_CONTROL_FBLOCK = 31
    const val GET_ALL_MODES_FUNC = 1 // [31.1]
    const val CURRENT_MODE_FUNC = 3 // [31.3]
    const val MODE_CONFIG_STATUS_FUNC = 6 // [31.6]
    const val AUDIO_SETTINGS_FUNC = 10 // [31.10]

    // Bluetooth UUIDs & RFCOMM Channels
    const val BOSE_RFCOMM_UUID = "00000000-deca-fade-deca-deafdecacaff"
    const val STANDARD_SPP_UUID = "00001101-0000-1000-8000-00805f9b34fb"
    const val BOSE_RFCOMM_CHANNEL = 2
    const val BOSE_RFCOMM_CHANNEL_LEGACY = 8

    const val BLE_BMAP_SERVICE_UUID = "0000febe-0000-1000-8000-00805f9b34fb"
    const val BLE_SECURE_RWN_CHAR_UUID = "c65b8f2f-aee2-4c89-b758-bc4892d6f2d8"
    const val BLE_UNSECURE_RWN_CHAR_UUID = "d417c028-9818-4354-99d1-2ac09d074591"
    const val BLE_CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    // NC700 mandatory notification subscription init payload for SETGET [9.2]
    val NC700_INIT_NOTIFY_PAYLOAD = byteArrayOf(0x01, 0x00, 0x05, 0x02, 0x37)

    // Known Bose Product IDs (from aaronsb/bosectl hardware-verified catalog)
    const val QC_ULTRA_2_HP_PID = 0x4082
    const val QC_HP_GEN2_PID = 0x4083
    const val QC_ULTRA_1_HP_PID = 0x4066
    const val QC_ULTRA_2_EARBUDS_PID = 0x4062
    const val QC_ULTRA_1_EARBUDS_PID = 0x4072
    const val QC_EARBUDS_2_PID = 0x4064
    const val ULTRA_OPEN_EARBUDS_PID = 0x4068
    const val QC_PRINCE_2023_PID = 0x4075
    const val QC45_PID = 0x4039
    const val QC_EARBUDS_1_PID = 0x402F
    const val NC700_PID = 0x4024
    const val QC35_PID = 0x400C
    const val QC35_II_PID = 0x4020

    const val QC_ULTRA_2_CODENAME = "wolverine"
}
