package com.bosecontrol.bmap.protocol

import java.io.ByteArrayOutputStream

/**
 * BMAP over BLE GATT segmentation & reassembly.
 *
 * Wire framing:
 *   [segByte] + chunk
 *   segByte = (lastIndex << 4) | index    (max 16 segments; single frame = 0x00)
 *   chunkSize = max(1, mtu - 4)           (ATT 3 bytes + segByte 1 byte)
 */
object BleFramer {
    const val DEFAULT_REQUESTED_MTU = 247
    const val DEFAULT_FALLBACK_MTU = 23
    const val MAX_SEGMENTS = 16

    fun chunkSizeForMtu(mtu: Int): Int = maxOf(1, mtu - 4)

    fun segmentForBle(payload: ByteArray, mtu: Int = DEFAULT_REQUESTED_MTU): List<ByteArray> {
        val chunkSize = chunkSizeForMtu(mtu)
        if (payload.isEmpty()) {
            return listOf(byteArrayOf(0x00))
        }

        val segmentCount = (payload.size + chunkSize - 1) / chunkSize
        require(segmentCount <= MAX_SEGMENTS) {
            "Payload (${payload.size} bytes) exceeds max $MAX_SEGMENTS BLE segments at MTU $mtu"
        }

        val lastIndex = segmentCount - 1
        val frames = ArrayList<ByteArray>(segmentCount)
        for (index in 0 until segmentCount) {
            val start = index * chunkSize
            val end = minOf(payload.size, start + chunkSize)
            val len = end - start
            val frame = ByteArray(1 + len)
            frame[0] = (((lastIndex and 0x0F) shl 4) or (index and 0x0F)).toByte()
            payload.copyInto(frame, destinationOffset = 1, startIndex = start, endIndex = end)
            frames.add(frame)
        }
        return frames
    }
}

class BleReassembler {
    private var active = false
    private var expectedLastIndex = 0
    private var nextIndex = 0
    private val buffer = ByteArrayOutputStream()

    fun reset() {
        active = false
        expectedLastIndex = 0
        nextIndex = 0
        buffer.reset()
    }

    /**
     * Feeds a single BLE GATT notification frame (`[segByte] + chunk`).
     * Returns the reassembled raw BMAP bytes when the final segment arrives, or `null` if incomplete/dropped.
     */
    fun feed(frame: ByteArray): ByteArray? {
        if (frame.isEmpty()) return null

        val segByte = frame[0].toInt() and 0xFF
        val lastIndex = (segByte ushr 4) and 0x0F
        val index = segByte and 0x0F

        if (index > lastIndex) {
            reset()
            return null
        }

        if (index == 0) {
            // Start of a new message (also cleanly recovers if an earlier multi-segment transfer was aborted)
            reset()
            active = true
            expectedLastIndex = lastIndex
            nextIndex = 0
        } else {
            if (!active || index != nextIndex || lastIndex != expectedLastIndex) {
                reset()
                return null
            }
        }

        if (frame.size > 1) {
            buffer.write(frame, 1, frame.size - 1)
        }

        if (index == expectedLastIndex) {
            val complete = buffer.toByteArray()
            reset()
            return complete
        } else {
            nextIndex = index + 1
            return null
        }
    }

    /**
     * Feeds a BLE notification frame and parses reassembled bytes via [BmapCodec.parseAllPackets].
     */
    fun feedAndParse(frame: ByteArray): List<BmapPacket>? {
        val assembled = feed(frame) ?: return null
        return BmapCodec.parseAllPackets(assembled).packets
    }
}
