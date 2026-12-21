package com.gaadiadda.college.gatekeeper.domain

import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.GateDecisionResponse
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LinkCardResponse
import com.gaadiadda.college.gatekeeper.data.ResolveCardResponse
import com.gaadiadda.college.gatekeeper.data.StudentLookup

/**
 * Contract for debug-only simulation support.
 * Release builds bind a no-op implementation with zero fake fixtures or login bypasses.
 */
interface SimulationSupport {
    val isAvailable: Boolean
    val scenarios: List<SimScenario>
    val pendingStudentIdHint: String

    fun lookupStudent(studentNumber: String): RepoResult<StudentLookup>
    fun linkCard(request: LinkCardRequest): RepoResult<LinkCardResponse>
    fun resolveCard(uidHex: String): RepoResult<ResolveCardResponse>
    fun submitDecision(request: GateDecisionRequest): RepoResult<GateDecisionResponse>
    fun resetFixtures()
}

sealed class RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>()
    data class Failure(
        val code: String,
        val message: String,
        val httpStatus: Int? = null,
        val resultUnknown: Boolean = false,
        val authExpired: Boolean = false,
    ) : RepoResult<Nothing>()
}
