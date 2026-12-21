package com.bosecontrol.bluetooth

import org.junit.Assert.*
import org.junit.Test

class DualTransportCandidateTest {

    @Test
    fun identifiesBoseDevicesByNameAndOui() {
        assertTrue(DualTransportManager.isBoseCandidate("Bose QC Ultra Headphones", "11:22:33:44:55:66"))
        assertTrue(DualTransportManager.isBoseCandidate("QuietComfort Ultra 2", "11:22:33:44:55:66"))
        assertTrue(DualTransportManager.isBoseCandidate("My Headphones", "2C:41:A1:AA:BB:CC"))
        assertTrue(DualTransportManager.isBoseCandidate("Unknown", "04:52:C7:01:02:03"))
        assertFalse(DualTransportManager.isBoseCandidate("Galaxy Buds3 Pro", "AA:BB:CC:DD:EE:FF"))
    }
}
