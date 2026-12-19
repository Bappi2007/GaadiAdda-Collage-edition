package com.gaadiadda.college.gatekeeper.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BleFrameParserTest {
    @Test
    fun parsesValidFramePreservingLeadingZeroByte() {
        val raw = MockBleScanner.syntheticScanFrame(sequence = 7L, uidHex = "00a1b2c3")
        val parsed = ScanFrameV1.parse(raw).getOrThrow()
        assertEquals(7L, parsed.sequence)
        assertEquals("00a1b2c3", parsed.toUidHex())
        parsed.clearSensitiveBytes()
    }

    @Test
    fun rejectsMalformedOrTruncatedFrame() {
        assertTrue(ScanFrameV1.parse(byteArrayOf(1, 1, 0)).isFailure)
        val badVer = MockBleScanner.syntheticScanFrame(1L, "04aabbcc")
        badVer[0] = 99
        assertTrue(ScanFrameV1.parse(badVer).isFailure)
    }

    @Test
    fun buildsAckFrame() {
        val ack = ScanFrameV1.buildAck(sequence = 42L, result = ScanFrameV1.ACK_ACCEPTED)
        assertEquals(7, ack.size)
        assertEquals(ScanFrameV1.VERSION_V1, ack[0].toInt() and 0xFF)
        assertEquals(ScanFrameV1.TYPE_ACK, ack[1].toInt() and 0xFF)
        assertEquals(42, ack[2].toInt() and 0xFF)
        assertEquals(ScanFrameV1.ACK_ACCEPTED, ack[6].toInt() and 0xFF)
    }
}
