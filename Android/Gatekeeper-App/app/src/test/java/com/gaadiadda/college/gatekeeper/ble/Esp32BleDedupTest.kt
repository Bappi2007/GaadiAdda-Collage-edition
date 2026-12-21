package com.gaadiadda.college.gatekeeper.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Esp32BleDedupTest {
    @Test
    fun deduplicatesRepeatedSequenceWithinSameSession() {
        val dedup = BleSessionDeduplicator()
        dedup.startNewSession("session-1")
        assertTrue(dedup.markIfNew(1L))
        assertFalse(dedup.markIfNew(1L))
        assertTrue(dedup.markIfNew(2L))
    }

    @Test
    fun reconnectStartsNewSessionAndAllowsFreshSequenceOne() {
        val dedup = BleSessionDeduplicator()
        val s1 = dedup.startNewSession("session-1")
        assertTrue(dedup.markIfNew(1L))
        dedup.reset()
        val s2 = dedup.startNewSession("session-2")
        assertNotEquals(s1, s2)
        assertTrue(dedup.markIfNew(1L))
    }

    @Test
    fun bleScanFramePreservesLeadingZeroBytesAndRejectsLengthMismatch() {
        val frameBytes = MockBleScanner.syntheticScanFrame(sequence = 9L, uidHex = "0001abff")
        val parsed = ScanFrameV1.parse(frameBytes).getOrThrow()
        assertEquals(9L, parsed.sequence)
        assertEquals("0001abff", parsed.toUidHex())
        parsed.clearSensitiveBytes()

        val truncated = frameBytes.copyOf(frameBytes.size - 1)
        assertTrue(ScanFrameV1.parse(truncated).isFailure)
    }
}
