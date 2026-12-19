package com.gaadiadda.college.gatekeeper.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Binary frame v1 contract (docs/HARDWARE.md):
 * SCAN: version u8=1 | type u8=1 | seq u32 LE | uidLen u8 (1..10) | uidBytes[uidLen]
 * ACK:  version u8=1 | type u8=2 | seq u32 LE | result u8 (0=accepted, 1=retry, 2=reject)
 */
data class ScanFrameV1(
    val version: Int,
    val type: Int,
    val sequence: Long,
    val uidBytes: ByteArray,
) {
    /** Preserves exact bytes including leading 0x00 bytes; keep transient in memory only. */
    fun toUidHex(): String = uidBytes.joinToString("") { "%02x".format(it) }

    fun clearSensitiveBytes() {
        uidBytes.fill(0)
    }

    companion object {
        const val SERVICE_UUID = "8b4d1000-79a1-46bc-9c8c-9d90a9c78001"
        const val SCAN_CHAR_UUID = "8b4d1001-79a1-46bc-9c8c-9d90a9c78001"
        const val ACK_CHAR_UUID = "8b4d1002-79a1-46bc-9c8c-9d90a9c78001"
        const val STATUS_CHAR_UUID = "8b4d1003-79a1-46bc-9c8c-9d90a9c78001"

        const val VERSION_V1 = 1
        const val TYPE_SCAN = 1
        const val TYPE_ACK = 2
        const val HEADER_SIZE = 7
        const val MAX_UID_LEN = 10

        const val ACK_ACCEPTED = 0
        const val ACK_RETRY = 1
        const val ACK_REJECT = 2

        fun parse(bytes: ByteArray): Result<ScanFrameV1> {
            if (bytes.size < HEADER_SIZE + 1) {
                return Result.failure(IllegalArgumentException("Frame too short: ${bytes.size}"))
            }
            val version = bytes[0].toInt() and 0xFF
            val type = bytes[1].toInt() and 0xFF
            if (version != VERSION_V1) {
                return Result.failure(IllegalArgumentException("Unsupported frame version: $version"))
            }
            if (type != TYPE_SCAN) {
                return Result.failure(IllegalArgumentException("Unexpected frame type: $type"))
            }
            val seq = ByteBuffer.wrap(bytes, 2, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            val uidLen = bytes[6].toInt() and 0xFF
            if (uidLen !in 1..MAX_UID_LEN) {
                return Result.failure(IllegalArgumentException("Invalid UID length: $uidLen"))
            }
            if (bytes.size != HEADER_SIZE + uidLen) {
                return Result.failure(IllegalArgumentException("Frame length mismatch: expected ${HEADER_SIZE + uidLen}, got ${bytes.size}"))
            }
            val uidCopy = bytes.copyOfRange(HEADER_SIZE, HEADER_SIZE + uidLen)
            return Result.success(ScanFrameV1(version, type, seq, uidCopy))
        }

        fun buildAck(sequence: Long, result: Int): ByteArray {
            val buf = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
            buf.put(VERSION_V1.toByte())
            buf.put(TYPE_ACK.toByte())
            buf.putInt(sequence.toInt())
            buf.put(result.toByte())
            return buf.array()
        }
    }
}
