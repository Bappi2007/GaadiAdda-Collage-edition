package com.gaadiadda.college.gatekeeper.ble

/**
 * Debug-only BLE frame fixture generator (excluded from release builds).
 * Never claim simulated scans as real hardware results.
 */
object MockBleScanner {
    const val IS_SIMULATOR = true

    fun syntheticScanFrame(sequence: Long, uidHex: String = "00a1b2c3"): ByteArray {
        val clean = uidHex.trim().lowercase()
        require(clean.length in 2..20 && clean.length % 2 == 0) { "Invalid synthetic UID hex" }
        val uidBytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val frame = ByteArray(ScanFrameV1.HEADER_SIZE + uidBytes.size)
        frame[0] = ScanFrameV1.VERSION_V1.toByte()
        frame[1] = ScanFrameV1.TYPE_SCAN.toByte()
        frame[2] = (sequence and 0xFF).toByte()
        frame[3] = ((sequence shr 8) and 0xFF).toByte()
        frame[4] = ((sequence shr 16) and 0xFF).toByte()
        frame[5] = ((sequence shr 24) and 0xFF).toByte()
        frame[6] = uidBytes.size.toByte()
        uidBytes.copyInto(frame, ScanFrameV1.HEADER_SIZE)
        return frame
    }
}
