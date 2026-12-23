package com.gaadiadda.college.gatekeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndianPlateParserTest {

    @Test
    fun parsesStandardStateAndUnionTerritoryPlates() {
        val mh = IndianPlateParser.normalizeManual("mh-12 ab 1234")
        assertNotNull(mh)
        assertEquals("MH12AB1234", mh!!.plateNormalized)
        assertEquals("MH 12 AB 1234", mh.plateDisplay)
        assertEquals("STATE", mh.seriesType)
        assertFalse(mh.correctedFromOcr)

        val ka = IndianPlateParser.normalizeManual("KA01M1234")
        assertNotNull(ka)
        assertEquals("KA01M1234", ka!!.plateNormalized)

        val dl = IndianPlateParser.normalizeManual("DL 4C AF 1234")
        assertNotNull(dl)
        assertEquals("DL4CAF1234", dl!!.plateNormalized)

        val noSeries = IndianPlateParser.normalizeManual("GJ 05 1234")
        assertNotNull(noSeries)
        assertEquals("GJ051234", noSeries!!.plateNormalized)
    }

    @Test
    fun parsesBharatSeriesPlatesAndRejectsPre2021() {
        val bh = IndianPlateParser.normalizeManual("22 BH 1234 AA")
        assertNotNull(bh)
        assertEquals("22BH1234AA", bh!!.plateNormalized)
        assertEquals("22 BH 1234 AA", bh.plateDisplay)
        assertEquals("BH", bh.seriesType)

        assertNull(IndianPlateParser.normalizeManual("19 BH 1234 AA"))
    }

    @Test
    fun extractsTwoLineStackedPlatesAndIgnoresIndStickerNoise() {
        val best = IndianPlateParser.extractBestPlate(
            listOf("IND", "MH 12", "AB 1234", "CALL 9876543210")
        )
        assertNotNull(best)
        assertEquals("MH12AB1234", best!!.plateNormalized)
    }

    @Test
    fun repairsConservativeOcrConfusionsInStateAndBhPlates() {
        // I -> 1 in digit slot, O -> 0 in last-4 digit slot
        val repairedState = IndianPlateParser.extractBestPlate(listOf("MHI2AB123O"))
        assertNotNull(repairedState)
        assertEquals("MH12AB1230", repairedState!!.plateNormalized)
        assertTrue(repairedState.correctedFromOcr)

        // O -> 0 in BH number slot
        val repairedBh = IndianPlateParser.extractBestPlate(listOf("22BH12O4AA"))
        assertNotNull(repairedBh)
        assertEquals("22BH1204AA", repairedBh!!.plateNormalized)
        assertTrue(repairedBh.correctedFromOcr)
    }

    @Test
    fun rejectsInvalidStateCodesAndGarbageText() {
        assertNull(IndianPlateParser.normalizeManual("ZZ12AB1234"))
        assertNull(IndianPlateParser.extractBestPlate(listOf("IND", "WELCOME TO CAMPUS", "12345")))
        assertNull(IndianPlateParser.normalizeManual("ABC"))
        // Manual validation does not aggressively auto-correct typos so gatekeepers notice mistakes.
        assertNull(IndianPlateParser.normalizeManual("MHI2AB1234"))
    }

    @Test
    fun prefersCleanExactMatchOverOcrRepairedCandidate() {
        val candidates = IndianPlateParser.extractCandidates(listOf("MHI2AB123O", "KA01CD5678"))
        assertTrue(candidates.size >= 2)
        assertEquals("KA01CD5678", candidates.first().plateNormalized)
        assertFalse(candidates.first().correctedFromOcr)
    }

    @Test
    fun plateCheckResultModelHasNoAuthorizationCapability() {
        val visitor = PlateCheckResult(
            status = PlateCheckStatus.UNREGISTERED_VISITOR,
            plateDisplay = "MH 12 XY 9876",
            plateNormalized = "MH12XY9876",
            message = "Unregistered / visitor vehicle. OCR cannot authorize entry or exit.",
        )
        assertEquals(PlateCheckStatus.UNREGISTERED_VISITOR, visitor.status)
        assertFalse(visitor.exitLocked)
        assertFalse(visitor.hasOpenVisit)
    }
}
