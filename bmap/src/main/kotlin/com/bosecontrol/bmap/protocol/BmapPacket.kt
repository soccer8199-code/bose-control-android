package com.bosecontrol.bmap.protocol

enum class BmapOp(val code: Int) {
    SET(0),
    GET(1),
    SETGET(2),
    STATUS(3),
    ERROR(4),
    START(5),
    RESULT(6),
    PROCESSING(7);

    companion object {
        fun fromCode(code: Int): BmapOp? = entries.firstOrNull { it.code == (code and 0x0F) }
    }
}

enum class BmapError(val code: Int, val label: String) {
    UNKNOWN(0, "Unknown"),
    LENGTH(1, "Length"),
    CHKSUM(2, "Checksum"),
    FBLOCK_NOT_SUPP(3, "FblockNotSupported"),
    FUNC_NOT_SUPP(4, "FuncNotSupported"),
    OP_NOT_SUPP(5, "OpNotSupported(Auth)"),
    INVALID_DATA(6, "InvalidData"),
    DATA_UNAVAIL(7, "DataUnavailable"),
    RUNTIME(8, "Runtime"),
    TIMEOUT(9, "Timeout"),
    INVALID_STATE(10, "InvalidState"),
    INVALID_TRANSITION(15, "InvalidTransition"),
    INSECURE_TRANSPORT(20, "InsecureTransport");

    companion object {
        fun fromCode(code: Int): BmapError = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class BmapPacket(
    val fblock: Int,
    val func: Int,
    val op: BmapOp,
    val payload: ByteArray = ByteArray(0),
    val deviceId: Int = 0,
    val portNum: Int = 0
) {
    val isError: Boolean get() = op == BmapOp.ERROR

    fun errorCode(): Int? = if (op == BmapOp.ERROR && payload.isNotEmpty()) {
        payload[0].toInt() and 0xFF
    } else null

    fun errorType(): BmapError? = errorCode()?.let { BmapError.fromCode(it) }

    fun toBytes(): ByteArray = BmapCodec.encodePacket(this)

    fun toHex(): String = BmapCodec.toHex(toBytes())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BmapPacket) return false
        return fblock == other.fblock &&
            func == other.func &&
            op == other.op &&
            deviceId == other.deviceId &&
            portNum == other.portNum &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = fblock
        result = 31 * result + func
        result = 31 * result + op.hashCode()
        result = 31 * result + deviceId
        result = 31 * result + portNum
        result = 31 * result + payload.contentHashCode()
        return result
    }

    override fun toString(): String {
        val err = errorType()?.let { " err=${errorCode()}(${it.label})" } ?: ""
        return "BmapPacket([$fblock.$func] op=$op len=${payload.size}$err hex=${BmapCodec.toHex(payload)})"
    }
}

data class ParseResult(
    val packets: List<BmapPacket>,
    val remainder: ByteArray
)

object BmapCodec {
    fun encodePacket(packet: BmapPacket): ByteArray {
        require(packet.fblock in 0..255) { "fblock out of range: ${packet.fblock}" }
        require(packet.func in 0..255) { "func out of range: ${packet.func}" }
        require(packet.deviceId in 0..3) { "deviceId out of range: ${packet.deviceId}" }
        require(packet.portNum in 0..3) { "portNum out of range: ${packet.portNum}" }
        require(packet.payload.size <= 255) { "payload too large: ${packet.payload.size}" }

        val flags = ((packet.deviceId and 0x03) shl 6) or
            ((packet.portNum and 0x03) shl 4) or
            (packet.op.code and 0x0F)

        val out = ByteArray(4 + packet.payload.size)
        out[0] = packet.fblock.toByte()
        out[1] = packet.func.toByte()
        out[2] = flags.toByte()
        out[3] = packet.payload.size.toByte()
        if (packet.payload.isNotEmpty()) {
            packet.payload.copyInto(out, destinationOffset = 4)
        }
        return out
    }

    fun encode(
        fblock: Int,
        func: Int,
        op: BmapOp,
        payload: ByteArray = ByteArray(0),
        deviceId: Int = 0,
        portNum: Int = 0
    ): ByteArray = encodePacket(BmapPacket(fblock, func, op, payload, deviceId, portNum))

    fun parseAllPackets(data: ByteArray): ParseResult {
        val packets = mutableListOf<BmapPacket>()
        var offset = 0

        while (offset + 4 <= data.size) {
            val fblock = data[offset].toInt() and 0xFF
            val func = data[offset + 1].toInt() and 0xFF
            val flags = data[offset + 2].toInt() and 0xFF
            val payloadLen = data[offset + 3].toInt() and 0xFF

            val opCode = flags and 0x0F
            val op = BmapOp.fromCode(opCode)
            if (op == null) {
                // Unknown op nibble: resync by skipping 1 byte (e.g., RFCOMM greeting noise)
                offset += 1
                continue
            }

            if (offset + 4 + payloadLen > data.size) {
                break
            }

            val deviceId = (flags ushr 6) and 0x03
            val portNum = (flags ushr 4) and 0x03
            val payload = if (payloadLen == 0) {
                ByteArray(0)
            } else {
                data.copyOfRange(offset + 4, offset + 4 + payloadLen)
            }

            packets.add(
                BmapPacket(
                    fblock = fblock,
                    func = func,
                    op = op,
                    payload = payload,
                    deviceId = deviceId,
                    portNum = portNum
                )
            )
            offset += 4 + payloadLen
        }

        val remainder = if (offset < data.size) {
            data.copyOfRange(offset, data.size)
        } else {
            ByteArray(0)
        }
        return ParseResult(packets, remainder)
    }

    fun toHex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    fun fromHex(hex: String): ByteArray {
        val clean = hex.replace(Regex("[^0-9A-Fa-f]"), "")
        require(clean.length % 2 == 0) { "Odd hex length: ${clean.length}" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
