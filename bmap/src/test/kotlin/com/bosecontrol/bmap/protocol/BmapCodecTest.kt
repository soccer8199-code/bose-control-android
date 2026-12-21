package com.bosecontrol.bmap.protocol

import org.junit.Assert.*
import org.junit.Test

class BmapCodecTest {

    @Test
    fun encodeAndParseRoundTripWithFlags() {
        val original = BmapPacket(
            fblock = 31,
            func = 10,
            op = BmapOp.SETGET,
            payload = byteArrayOf(6, 0, 1, 1, 1),
            deviceId = 2,
            portNum = 1
        )
        val wire = BmapCodec.encodePacket(original)
        assertEquals(9, wire.size)
        assertEquals(31, wire[0].toInt() and 0xFF)
        assertEquals(10, wire[1].toInt() and 0xFF)
        // flags = (2 << 6) | (1 << 4) | 2 = 0x80 | 0x10 | 0x02 = 0x92
        assertEquals(0x92, wire[2].toInt() and 0xFF)
        assertEquals(5, wire[3].toInt() and 0xFF)

        val parsed = BmapCodec.parseAllPackets(wire)
        assertEquals(1, parsed.packets.size)
        assertEquals(0, parsed.remainder.size)
        assertEquals(original, parsed.packets[0])
    }

    @Test
    fun parseMultipleConcatenatedPacketsWithPartialRemainder() {
        val p1 = BmapPacket(2, 2, BmapOp.STATUS, byteArrayOf(85))
        val p2 = BmapPacket(2, 3, BmapOp.STATUS, byteArrayOf(1))
        val partialHeader = byteArrayOf(31, 10, BmapOp.STATUS.code.toByte(), 5, 6, 0) // missing 3 payload bytes

        val combined = p1.toBytes() + p2.toBytes() + partialHeader
        val result = BmapCodec.parseAllPackets(combined)

        assertEquals(2, result.packets.size)
        assertEquals(p1, result.packets[0])
        assertEquals(p2, result.packets[1])
        assertArrayEquals(partialHeader, result.remainder)
    }

    @Test
    fun parseResyncsPastInvalidOpPrefixByte() {
        // 1 stray byte before [31.10] causes flags at offset 0 to be 0x0A (invalid op nibble),
        // so parser skips 1 byte and cleanly recovers the valid [31.10] STATUS packet.
        val valid = BmapPacket(31, 10, BmapOp.STATUS, byteArrayOf(6, 0, 0, 1, 1))
        val result = BmapCodec.parseAllPackets(byteArrayOf(0xFF.toByte()) + valid.toBytes())

        assertEquals(listOf(valid), result.packets)
        assertEquals(0, result.remainder.size)
    }

    @Test
    fun errorCodesMapCorrectly() {
        val expected = mapOf(
            0 to BmapError.UNKNOWN,
            1 to BmapError.LENGTH,
            2 to BmapError.CHKSUM,
            3 to BmapError.FBLOCK_NOT_SUPP,
            4 to BmapError.FUNC_NOT_SUPP,
            5 to BmapError.OP_NOT_SUPP,
            6 to BmapError.INVALID_DATA,
            7 to BmapError.DATA_UNAVAIL,
            8 to BmapError.RUNTIME,
            9 to BmapError.TIMEOUT,
            10 to BmapError.INVALID_STATE,
            15 to BmapError.INVALID_TRANSITION,
            20 to BmapError.INSECURE_TRANSPORT,
            99 to BmapError.UNKNOWN
        )

        expected.forEach { (code, expectedEnum) ->
            val pkt = BmapPacket(31, 10, BmapOp.ERROR, byteArrayOf(code.toByte()))
            assertTrue(pkt.isError)
            assertEquals(code, pkt.errorCode())
            assertEquals(expectedEnum, pkt.errorType())
        }
    }
}
