package com.gaadiadda.college.gatekeeper.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Hc05SppClientTest {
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
