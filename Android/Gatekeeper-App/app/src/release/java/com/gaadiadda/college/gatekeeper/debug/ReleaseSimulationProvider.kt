package com.gaadiadda.college.gatekeeper.debug

import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.GateDecisionResponse
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LinkCardResponse
import com.gaadiadda.college.gatekeeper.data.ResolveCardResponse
import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.SimulationSupport

/**
 * Release-only no-op provider. Zero fake controls, fixtures or login bypasses exist in release APKs.
 */
object PlatformSimulationProvider {
    fun create(): SimulationSupport = DisabledSimulationSupport
}

private object DisabledSimulationSupport : SimulationSupport {
    override val isAvailable: Boolean = false
    override val scenarios: List<SimScenario> = emptyList()
    override val pendingStudentIdHint: String = ""

    private val disabled = RepoResult.Failure("FORBIDDEN", "Simulation mode is disabled in release builds.")
    override fun lookupStudent(studentNumber: String): RepoResult<StudentLookup> = disabled
    override fun linkCard(request: LinkCardRequest): RepoResult<LinkCardResponse> = disabled
    override fun resolveCard(uidHex: String): RepoResult<ResolveCardResponse> = disabled
    override fun submitDecision(request: GateDecisionRequest): RepoResult<GateDecisionResponse> = disabled
    override fun resetFixtures() {}
}
