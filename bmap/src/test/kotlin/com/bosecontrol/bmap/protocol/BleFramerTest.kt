package com.bosecontrol.bmap.protocol

import org.junit.Assert.*
import org.junit.Test

class BleFramerTest {

    @Test
    fun singleFrameHasZeroSegByteAndReassembles() {
        val pkt = QcUltra2Codec.buildSetAudioSettings(
            AudioSettings(cncLevel = 6, autoCnc = false, spatial = SpatialMode.STILL, windBlock = true, ancToggle = true)
        )
        val raw = pkt.toBytes()
        val frames = BleFramer.segmentForBle(raw, mtu = 247)
        assertEquals(1, frames.size)
        assertEquals(0x00, frames[0][0].toInt() and 0xFF)
        assertEquals(1 + raw.size, frames[0].size)

        val reassembler = BleReassembler()
        val parsed = reassembler.feedAndParse(frames[0])
        assertNotNull(parsed)
        assertEquals(listOf(pkt), parsed)
    }

    @Test
    fun multiSegmentFramingAtDefaultMtu23() {
        // chunkSize = 23 - 4 = 19 bytes; 50 bytes -> 3 segments (19 + 19 + 12)
        val payload = ByteArray(46) { (it + 1).toByte() }
        val pkt = BmapPacket(4, 4, BmapOp.STATUS, payload)
        val raw = pkt.toBytes() // 50 bytes

        val frames = BleFramer.segmentForBle(raw, mtu = 23)
        assertEquals(3, frames.size)
        assertEquals(0x20, frames[0][0].toInt() and 0xFF) // last=2, idx=0
        assertEquals(0x21, frames[1][0].toInt() and 0xFF) // last=2, idx=1
        assertEquals(0x22, frames[2][0].toInt() and 0xFF) // last=2, idx=2

        val reassembler = BleReassembler()
        assertNull(reassembler.feedAndParse(frames[0]))
        assertNull(reassembler.feedAndParse(frames[1]))
        val result = reassembler.feedAndParse(frames[2])
        assertNotNull(result)
        assertEquals(listOf(pkt), result)
    }

    @Test
    fun reassemblerRecoversCleanlyAfterAbortedTransfer() {
        val reassembler = BleReassembler()
        // Aborted 3-segment transfer: only segment 0 arrives
        val abortedSeg0 = byteArrayOf(0x20, 0x01, 0x02, 0x03)
        assertNull(reassembler.feed(abortedSeg0))

        // New single-segment packet arrives cleanly (idx == 0 resets state)
        val freshPkt = QcUltra2Codec.buildGetBattery()
        val freshFrames = BleFramer.segmentForBle(freshPkt.toBytes(), mtu = 247)
        val parsed = reassembler.feedAndParse(freshFrames[0])
        assertNotNull(parsed)
        assertEquals(listOf(freshPkt), parsed)
    }

    @Test
    fun reassemblerDropsOutOfOrderContinuation() {
        val reassembler = BleReassembler()
        // Sending index 1 without index 0 must be ignored
        assertNull(reassembler.feed(byteArrayOf(0x21, 0xAA.toByte(), 0xBB.toByte())))
        // Sending wrong expectedLast mid-stream resets
        assertNull(reassembler.feed(byteArrayOf(0x20, 0x01, 0x02)))
        assertNull(reassembler.feed(byteArrayOf(0x31, 0x03, 0x04)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPayloadExceeding16Segments() {
        val huge = ByteArray(200)
        // mtu = 10 -> chunkSize = 6 -> 34 segments > 16
        BleFramer.segmentForBle(huge, mtu = 10)
    }
}
