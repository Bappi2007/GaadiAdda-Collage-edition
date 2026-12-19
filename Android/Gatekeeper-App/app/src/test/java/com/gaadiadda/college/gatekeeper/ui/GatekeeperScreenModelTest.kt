package com.gaadiadda.college.gatekeeper.ui

import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatekeeperScreenModelTest {
    private val student = StudentLookup("id", "TEST-1", "Synthetic", "Test", "Test", 1, 1,
        "PENDING_VERIFICATION", false)
    private val link = GatekeeperScreenModel(mode = GateMode.LINK, studentNumberInput = "test-1", linkStudent = student)

    @Test
    fun onlyCurrentEligibleStudentCanReceiveAScan() {
        assertTrue(link.awaitingScan)
        assertFalse(link.copy(linkStudent = null).awaitingScan)
        assertFalse(link.copy(studentNumberInput = "TEST-2").awaitingScan)
        assertFalse(link.copy(linkStudent = student.copy(cardLinked = true)).awaitingScan)
        assertFalse(link.copy(linkStudent = student.copy(status = "SUSPENDED")).awaitingScan)
        assertFalse(link.copy(busy = true).awaitingScan)
        assertFalse(link.copy(linkCardUidPending = true).awaitingScan)
    }

    @Test
    fun editingIdInvalidatesBothSearchAndPendingScan() {
        val edited = link.copy(linkCardUidPending = true).editStudentNumber("TEST-2")
        assertNull(edited.linkStudent)
        assertFalse(edited.linkCardUidPending)
        assertFalse(edited.awaitingScan)
    }

    @Test
    fun autoLookupDoesNotReplaceASelectionOrDecision() {
        for (mode in listOf(GateMode.ENTRY, GateMode.EXIT)) {
            val idle = GatekeeperScreenModel(mode = mode)
            assertTrue(idle.awaitingScan)
            assertTrue(idle.copy(uiState = GateUiState.ERROR).awaitingScan)
            assertFalse(idle.copy(busy = true).awaitingScan)
            for (state in listOf(GateUiState.PLATE_CHOICE, GateUiState.CONFIRM_PHYSICAL,
                    GateUiState.DENIED, GateUiState.AUTHORIZED)) {
                assertFalse(idle.copy(uiState = state).awaitingScan)
            }
        }
    }
}
