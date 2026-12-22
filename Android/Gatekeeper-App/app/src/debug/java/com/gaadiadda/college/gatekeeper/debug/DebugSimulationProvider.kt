package com.gaadiadda.college.gatekeeper.debug

import com.gaadiadda.college.gatekeeper.data.EligibleVehicle
import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.GateDecisionResponse
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LinkCardResponse
import com.gaadiadda.college.gatekeeper.data.MinimalStudent
import com.gaadiadda.college.gatekeeper.data.ResolveCardResponse
import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.domain.ReasonMessages
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.SimulationSupport
import java.time.Instant
import java.util.UUID

/**
 * Debug-only synthetic simulator (never compiled into release builds).
 * Matches fixtures in Reference/Android-Integration.md.
 */
object PlatformSimulationProvider {
    fun create(): SimulationSupport = DebugSimulationSupport()
}

private class DebugSimulationSupport : SimulationSupport {
    override val isAvailable: Boolean = true
    override val scenarios: List<SimScenario> = SimScenario.entries
    override val pendingStudentIdHint: String = "TEST-C"

    private val linkedCards = mutableMapOf(
        "00A10001" to "sim-student-a",
        "00A10002" to "sim-student-b",
        "00A10004" to "sim-student-a",
        "00A10005" to "sim-student-b",
        "00A10006" to "sim-student-a",
    )
    private val pendingStudent = StudentLookup(
        id = "sim-student-c",
        studentNumber = "TEST-C",
        fullName = "Synthetic Student C",
        department = "Computer Science",
        branch = "CSE",
        academicYear = 2,
        semester = 4,
        status = "PENDING_VERIFICATION",
        cardLinked = false,
        memberType = "STUDENT",
        mobileNumber = "9876500003",
    )
    private val pendingFaculty = StudentLookup(
        id = "sim-faculty-1",
        studentNumber = "9876500001",
        fullName = "Prof. Synthetic Faculty",
        department = "Computer Science",
        branch = "FACULTY",
        academicYear = 1,
        semester = 1,
        status = "PENDING_VERIFICATION",
        cardLinked = false,
        memberType = "FACULTY",
        mobileNumber = "9876500001",
    )
    private var studentCLinked = false
    private var facultyLinked = false
    private val lostEventIdsTriggered = mutableSetOf<String>()
    private val committedDecisions = mutableMapOf<String, Pair<GateDecisionRequest, GateDecisionResponse>>()
    private val openVisits = mutableSetOf("sim-veh-locked", "sim-veh-lost")

    override fun resetFixtures() {
        studentCLinked = false
        facultyLinked = false
        lostEventIdsTriggered.clear()
        committedDecisions.clear()
        openVisits.clear()
        openVisits.addAll(listOf("sim-veh-locked", "sim-veh-lost"))
        linkedCards.keys.filter { it == "00A10003" }.toList().forEach { linkedCards.remove(it) }
    }

    override fun lookupStudent(studentNumber: String): RepoResult<StudentLookup> {
        val norm = studentNumber.trim().uppercase()
        val mobileNorm = norm.replace(Regex("[\\s\\-()]"), "").removePrefix("+")
        return when {
            norm == "TEST-C" || mobileNorm == "9876500003" -> RepoResult.Success(
                pendingStudent.copy(
                    status = if (studentCLinked) "ACTIVE" else "PENDING_VERIFICATION",
                    cardLinked = studentCLinked,
                )
            )
            mobileNorm == "9876500001" -> RepoResult.Success(
                pendingFaculty.copy(
                    status = if (facultyLinked) "ACTIVE" else "PENDING_VERIFICATION",
                    cardLinked = facultyLinked,
                )
            )
            norm == "TEST-A" -> RepoResult.Success(
                StudentLookup("sim-student-a", "TEST-A", "Synthetic Student A", "CS", "CSE", 3, 6, "ACTIVE", true, "STUDENT", "9876500000")
            )
            norm == "TEST-B" -> RepoResult.Success(
                StudentLookup("sim-student-b", "TEST-B", "Synthetic Student B", "CS", "IT", 2, 4, "ACTIVE", true, "STUDENT", "9876500002")
            )
            else -> RepoResult.Failure("NOT_FOUND", "Simulated record not found. Try TEST-C (student) or 9876500001 (faculty).", httpStatus = 404)
        }
    }

    override fun linkCard(request: LinkCardRequest): RepoResult<LinkCardResponse> {
        val uid = request.uidHex.trim().uppercase()
        if (linkedCards.containsKey(uid)) {
            return RepoResult.Failure("CARD_ALREADY_LINKED", ReasonMessages.describe("CARD_ALREADY_LINKED"), httpStatus = 409)
        }
        if (request.studentId == "sim-student-c" && studentCLinked) {
            return RepoResult.Failure("CARD_ALREADY_LINKED", ReasonMessages.describe("CARD_ALREADY_LINKED"), httpStatus = 409)
        }
        if (request.studentId == "sim-faculty-1" && facultyLinked) {
            return RepoResult.Failure("CARD_ALREADY_LINKED", ReasonMessages.describe("CARD_ALREADY_LINKED"), httpStatus = 409)
        }
        linkedCards[uid] = request.studentId
        if (request.studentId == "sim-student-c") studentCLinked = true
        if (request.studentId == "sim-faculty-1") facultyLinked = true
        return RepoResult.Success(
            LinkCardResponse(
                cardId = UUID.randomUUID().toString(),
                studentId = request.studentId,
                studentStatus = "ACTIVE",
                linkedAt = Instant.now().toString(),
            )
        )
    }

    override fun resolveCard(uidHex: String): RepoResult<ResolveCardResponse> {
        val uid = uidHex.trim().uppercase()
        return when (uid) {
            "00A10007" -> RepoResult.Failure(
                code = "NETWORK_ERROR",
                message = "Simulated API unreachable — no automatic entry or exit.",
                resultUnknown = false,
            )
            "00A10099" -> RepoResult.Success(
                ResolveCardResponse(false, "CARD_UNKNOWN", null, null, emptyList())
            )
            "00A10001" -> RepoResult.Success(
                ResolveCardResponse(
                    resolved = true,
                    reasonCode = "OK",
                    cardRef = "sim_cref_a",
                    student = MinimalStudent("sim-student-a", "TEST-A", "Synthetic Student A"),
                    eligibleVehicles = listOf(
                        EligibleVehicle("sim-veh-a", "TEST-A", "TESTA", "BIKE", "OWNER", false, 1, "sim-veh-a" in openVisits, null),
                        EligibleVehicle("sim-veh-b", "TEST-B", "TESTB", "CAR", "OWNER", false, 1, "sim-veh-b" in openVisits, null),
                    ),
                )
            )
            "00A10002" -> RepoResult.Success(
                ResolveCardResponse(
                    resolved = true,
                    reasonCode = "OK",
                    cardRef = "sim_cref_b",
                    student = MinimalStudent("sim-student-b", "TEST-B", "Synthetic Student B"),
                    eligibleVehicles = listOf(
                        EligibleVehicle("sim-veh-b", "TEST-B", "TESTB", "CAR", "SHARED", false, 1, "sim-veh-b" in openVisits, null),
                    ),
                )
            )
            "00A10004" -> RepoResult.Success(
                ResolveCardResponse(
                    resolved = true,
                    reasonCode = "OK",
                    cardRef = "sim_cref_locked",
                    student = MinimalStudent("sim-student-a", "TEST-A", "Synthetic Student A"),
                    eligibleVehicles = listOf(
                        EligibleVehicle("sim-veh-locked", "TEST-B", "TESTB", "CAR", "OWNER", true, 4, true, "sim-open-1"),
                    ),
                )
            )
            "00A10005" -> RepoResult.Success(
                ResolveCardResponse(
                    resolved = true,
                    reasonCode = "OK",
                    cardRef = "sim_cref_expired",
                    student = MinimalStudent("sim-student-b", "TEST-B", "Synthetic Student B"),
                    eligibleVehicles = listOf(
                        EligibleVehicle("sim-veh-expired", "TEST-B", "TESTB", "CAR", "SHARED", false, 2, false, null),
                    ),
                )
            )
            "00A10006" -> RepoResult.Success(
                ResolveCardResponse(
                    resolved = true,
                    reasonCode = "OK",
                    cardRef = "sim_cref_lost",
                    student = MinimalStudent("sim-student-a", "TEST-A", "Synthetic Student A"),
                    eligibleVehicles = listOf(
                        EligibleVehicle("sim-veh-lost", "TEST-A", "TESTA", "BIKE", "OWNER", false, 1, "sim-veh-lost" in openVisits, null),
                    ),
                )
            )
            else -> RepoResult.Success(
                ResolveCardResponse(false, "CARD_UNKNOWN", null, null, emptyList())
            )
        }
    }

    override fun submitDecision(request: GateDecisionRequest): RepoResult<GateDecisionResponse> {
        val existing = committedDecisions[request.eventId]
        if (existing != null) {
            if (existing.first != request) {
                return RepoResult.Failure("IDEMPOTENCY_CONFLICT", ReasonMessages.describe("IDEMPOTENCY_CONFLICT"), httpStatus = 409)
            }
            return RepoResult.Success(existing.second.copy(idempotentReplay = true))
        }

        // Simulate lost response ONCE after committing so retry returns same result.
        if (request.cardRef == "sim_cref_lost" && request.eventId !in lostEventIdsTriggered) {
            lostEventIdsTriggered.add(request.eventId)
            val response = evaluateAndCommit(request)
            committedDecisions[request.eventId] = request to response
            return RepoResult.Failure("RESULT_UNKNOWN", ReasonMessages.describe("RESULT_UNKNOWN"), resultUnknown = true)
        }

        val response = evaluateAndCommit(request)
        committedDecisions[request.eventId] = request to response
        return RepoResult.Success(response)
    }

    private fun evaluateAndCommit(request: GateDecisionRequest): GateDecisionResponse {
        val now = Instant.now().toString()
        if (request.cardRef == "sim_cref_expired") {
            return GateDecisionResponse(request.eventId, "DENIED", "SHARE_EXPIRED", null, now, 2)
        }
        if (request.direction == "EXIT" && request.vehicleId == "sim-veh-locked") {
            return GateDecisionResponse(request.eventId, "DENIED", "VEHICLE_LOCKED", "sim-open-1", now, 4)
        }
        if (request.direction == "ENTRY") {
            if (request.vehicleId in openVisits) {
                return GateDecisionResponse(request.eventId, "DENIED", "ALREADY_INSIDE", null, now, 1)
            }
            openVisits.add(request.vehicleId)
            return GateDecisionResponse(request.eventId, "AUTHORIZED", "OK", "sim-visit-${request.eventId.take(6)}", now, 1)
        } else {
            if (request.vehicleId !in openVisits) {
                return GateDecisionResponse(request.eventId, "DENIED", "NO_ACTIVE_VISIT", null, now, 1)
            }
            openVisits.remove(request.vehicleId)
            return GateDecisionResponse(request.eventId, "AUTHORIZED", "OK", "sim-visit-${request.eventId.take(6)}", now, 1)
        }
    }
}
