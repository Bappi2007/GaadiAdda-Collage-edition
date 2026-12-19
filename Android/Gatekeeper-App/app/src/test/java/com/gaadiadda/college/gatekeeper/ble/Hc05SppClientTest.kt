package com.gaadiadda.college.gatekeeper.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Hc05SppClientTest {
    @Test
    fun plainPrintlnWorksAtEveryBluetoothChunkBoundary() {
        for (length in listOf(4, 7, 10)) {
            val uid = "00" + "a1".repeat(length - 1)
            val bytes = "$uid\r\n".toByteArray()
            for (split in 1 until bytes.size) {
                val stream = Hc05Frames()
                val scans = mutableListOf<String?>()
                stream.feed(bytes, split) { scans.add(it) }
                val rest = bytes.copyOfRange(split, bytes.size)
                stream.feed(rest, rest.size) { scans.add(it) }
                assertEquals(listOf(uid.uppercase()), scans)
            }
        }
    }

    @Test
    fun staleFragmentsCannotMergeWithTheNextCard() {
        val stream = Hc05Frames()
        val scans = mutableListOf<String?>()
        val partial = "01".repeat(2).toByteArray()
        stream.feed(partial, partial.size) { scans.add(it) }
        stream.discardPartial()
        val uid = "02".repeat(4)
        val bytes = "$uid\r\n$uid\r\n".toByteArray()
        stream.feed(bytes, bytes.size) { scans.add(it) }
        assertEquals(listOf(null, uid), scans)
    }

    @Test
    fun fragmentedAndBatchedFramesPreserveBytesAndIgnoreBlankTerminators() {
        val stream = Hc05Frames()
        val scans = mutableListOf<String?>()
        fun receive(chunk: String) {
            val bytes = chunk.toByteArray()
            stream.feed(bytes, bytes.size) { scans.add(it) }
        }
        val uid = "00" + "ab".repeat(3)
        receive("Card UID: 00 ab")
        assertTrue(stream.incomplete)
        assertTrue(scans.isEmpty())
        receive(" ab ab\r")
        receive("\n\r\nUID=$uid\n$uid\r\n")
        assertEquals(List(3) { uid.uppercase() }, scans)
    }

    @Test
    fun invalidOrOverlongInputCannotBecomePartialCards() {
        val stream = Hc05Frames()
        val scans = mutableListOf<String?>()
        val uid = "01".repeat(7)
        val bytes = ("A".repeat(81) + "$uid\nUID: 0-1\n\u0000$uid\r$uid\n").toByteArray()
        stream.feed(bytes, bytes.size) { scans.add(it) }
        assertEquals(listOf(null, null, null, uid), scans)
    }

    @Test
    fun normalizesValidHexLinesPreservingLeadingZeros() {
        assertEquals("DEC165C0", Hc05SppClient.normalizeUidLine("dec165c0\r\n"))
        assertEquals("00A1B2C3", Hc05SppClient.normalizeUidLine("  00a1b2c3  "))
        assertEquals("04AABBCC", Hc05SppClient.normalizeUidLine("04:aa:bb:cc"))
    }

    @Test
    fun rejectsEmptyOrMalformedLines() {
        assertNull(Hc05SppClient.normalizeUidLine(null))
        assertNull(Hc05SppClient.normalizeUidLine(""))
        assertNull(Hc05SppClient.normalizeUidLine("UID sent: DEC165C0"))
        assertNull(Hc05SppClient.normalizeUidLine("ABC")) // odd length
        assertNull(Hc05SppClient.normalizeUidLine("00112233445566778899AA")) // > 10 bytes
    }
}
