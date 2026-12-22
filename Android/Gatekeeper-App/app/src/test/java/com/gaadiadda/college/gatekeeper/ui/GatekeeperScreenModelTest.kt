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

    @Test
    fun facultyLookupMatchesFormattedMobileAndToggleClearsPendingState() {
        val faculty = StudentLookup(
            id = "fac-1",
            studentNumber = "9876500001",
            fullName = "Prof. Synthetic",
            department = "CS",
            branch = "FACULTY",
            academicYear = 1,
            semester = 1,
            status = "PENDING_VERIFICATION",
            cardLinked = false,
            memberType = "FACULTY",
            mobileNumber = "9876500001",
        )
        assertTrue(faculty.isFaculty)
        assertFalse(student.isFaculty)

        val facModel = GatekeeperScreenModel(
            mode = GateMode.LINK,
            linkSearchFaculty = true,
            studentNumberInput = "98765 00001",
            linkStudent = faculty,
        )
        assertTrue(facModel.canLink)
        assertTrue(facModel.awaitingScan)

        val toggled = facModel.copy(linkCardUidPending = true).withLinkSearchFaculty(false)
        assertFalse(toggled.linkSearchFaculty)
        assertNull(toggled.linkStudent)
        assertFalse(toggled.linkCardUidPending)
        assertFalse(toggled.awaitingScan)
    }
}
