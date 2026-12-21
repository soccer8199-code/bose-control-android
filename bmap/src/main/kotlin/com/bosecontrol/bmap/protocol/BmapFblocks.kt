package com.bosecontrol.bmap.protocol

object BmapFblocks {
    const val PRODUCT_INFO_FBLOCK = 0
    const val FIRMWARE_FUNC = 5 // [0.5]

    const val SETTINGS_FBLOCK = 1
    const val PRODUCT_NAME_FUNC = 2 // [1.2]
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

    // Bluetooth UUIDs
    const val BOSE_RFCOMM_UUID = "00000000-deca-fade-deca-deafdecacaff"
    const val STANDARD_SPP_UUID = "00001101-0000-1000-8000-00805f9b34fb"
    const val BOSE_RFCOMM_CHANNEL = 2

    const val BLE_BMAP_SERVICE_UUID = "0000febe-0000-1000-8000-00805f9b34fb"
    const val BLE_SECURE_RWN_CHAR_UUID = "c65b8f2f-aee2-4c89-b758-bc4892d6f2d8"
    const val BLE_UNSECURE_RWN_CHAR_UUID = "d417c028-9818-4354-99d1-2ac09d074591"
    const val BLE_CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    const val QC_ULTRA_2_HP_PID = 0x4082
    const val QC_ULTRA_2_CODENAME = "wolverine"
}
