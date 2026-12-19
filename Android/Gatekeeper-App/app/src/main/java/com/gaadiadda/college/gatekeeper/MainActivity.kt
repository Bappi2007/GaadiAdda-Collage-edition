package com.gaadiadda.college.gatekeeper

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.gaadiadda.college.gatekeeper.ble.Hc05SppClient
import com.gaadiadda.college.gatekeeper.data.ApiClient
import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LoginRequest
import com.gaadiadda.college.gatekeeper.data.ResolveCardRequest
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.ui.GatekeeperDashboardScreen
import com.gaadiadda.college.gatekeeper.ui.GatekeeperLoginScreen
import com.gaadiadda.college.gatekeeper.ui.GatekeeperScreenModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

class MainActivity : ComponentActivity() {
    private lateinit var readerClient: Hc05SppClient
    private var readerJob: Job? = null

    private val btPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            startReaderListener()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readerClient = Hc05SppClient(this)

        setContent {
            val scope = rememberCoroutineScope()
            val readerStatus by readerClient.status.collectAsState()

            var accessToken by remember { mutableStateOf<String?>(null) }
            var currentCardRef by remember { mutableStateOf<String?>(null) }
            // Keep raw UID transient in memory ONLY while linking; clear immediately after.
            var transientLinkUid by remember { mutableStateOf<String?>(null) }
            var model by remember { mutableStateOf(GatekeeperScreenModel()) }

            val bearer = accessToken?.let { "Bearer $it" }

            fun resetScanState(nextMode: GateMode = model.mode) {
                currentCardRef = null
                transientLinkUid = null
                model = model.copy(
                    mode = nextMode,
                    uiState = GateUiState.IDLE,
                    busy = false,
                    errorBanner = null,
                    statusBanner = null,
                    resolvedStudent = null,
                    eligibleVehicles = emptyList(),
                    selectedVehicle = null,
                    linkCardUidPending = false,
                    decisionLabel = null,
                    reasonCode = null,
                    lastPlateDisplay = null,
                )
            }

            // Automatically look up card in backend when HC-05 sends a UID!
            LaunchedEffect(accessToken) {
                if (accessToken != null) {
                    requestBtAndConnect()
                    readerClient.scannedUids.collect { uidHex ->
                        val authHeader = bearer ?: return@collect
                        if (model.mode == GateMode.LINK) {
                            if (model.linkStudent != null) {
                                transientLinkUid = uidHex
                                model = model.copy(linkCardUidPending = true, errorBanner = null, statusBanner = "Card scanned — confirm identity to link.")
                            } else {
                                model = model.copy(errorBanner = "Find the student by Student ID first before tapping a card.")
                            }
                            return@collect
                        }

                        model = model.copy(
                            busy = true,
                            errorBanner = null,
                            statusBanner = "Card detected — fetching details from server...",
                            uiState = GateUiState.RESOLVING,
                        )
                        try {
                            val resp = ApiClient.api.resolveCard(
                                bearer = authHeader,
                                body = ResolveCardRequest(
                                    uidHex = uidHex,
                                    gateId = BuildConfig.DEFAULT_GATE_ID,
                                    deviceId = BuildConfig.DEFAULT_DEVICE_ID,
                                ),
                            )
                            val data = resp.body()?.data
                            if (resp.isSuccessful && data != null) {
                                if (data.resolved && data.cardRef != null) {
                                    currentCardRef = data.cardRef
                                    model = model.copy(
                                        busy = false,
                                        statusBanner = null,
                                        uiState = GateUiState.PLATE_CHOICE,
                                        resolvedStudent = data.student,
                                        eligibleVehicles = data.eligibleVehicles ?: emptyList(),
                                    )
                                } else {
                                    model = model.copy(
                                        busy = false,
                                        statusBanner = null,
                                        uiState = GateUiState.DENIED,
                                        decisionLabel = "CARD NOT REGISTERED",
                                        reasonCode = data.reasonCode ?: "CARD_UNKNOWN",
                                    )
                                }
                            } else {
                                model = model.copy(
                                    busy = false,
                                    statusBanner = null,
                                    uiState = GateUiState.ERROR,
                                    errorBanner = if (resp.code() == 401) {
                                        "Session expired (HTTP 401) — tap Sign Out and sign in again."
                                    } else {
                                        "Server error HTTP ${resp.code()}"
                                    },
                                )
                            }
                        } catch (e: Exception) {
                            model = model.copy(
                                busy = false,
                                statusBanner = null,
                                apiOnline = false,
                                uiState = GateUiState.ERROR,
                                errorBanner = "Network error: ${e.message ?: "cannot reach server"}",
                            )
                        }
                    }
                }
            }

            if (accessToken == null) {
                GatekeeperLoginScreen(
                    busy = model.busy,
                    error = model.errorBanner,
                    apiBaseUrl = BuildConfig.API_BASE_URL,
                    onLogin = { login, password ->
                        scope.launch {
                            model = model.copy(busy = true, errorBanner = null)
                            try {
                                val resp = ApiClient.api.login(LoginRequest(login = login, password = password, clientType = "android"))
                                val data = resp.body()?.data
                                if (resp.isSuccessful && data != null) {
                                    if (data.user.role != "GATEKEEPER") {
                                        model = model.copy(busy = false, errorBanner = "Only GATEKEEPER accounts can use this app.")
                                    } else {
                                        accessToken = data.accessToken
                                        model = model.copy(
                                            authenticated = true,
                                            staffLogin = data.user.login,
                                            busy = false,
                                            apiOnline = true,
                                        )
                                    }
                                } else {
                                    model = model.copy(busy = false, errorBanner = "Invalid login or HTTP ${resp.code()}")
                                }
                            } catch (e: Exception) {
                                model = model.copy(busy = false, errorBanner = "Cannot reach server: ${e.message}")
                            }
                        }
                    },
                )
            } else {
                GatekeeperDashboardScreen(
                    model = model.copy(readerStatus = readerStatus),
                    onModeSelected = { resetScanState(it) },
                    onConnectReader = { requestBtAndConnect() },
                    onSearchStudentForLink = { studentNum ->
                        scope.launch {
                            val authHeader = bearer ?: return@launch
                            model = model.copy(busy = true, errorBanner = null, linkStudent = null, linkCardUidPending = false)
                            try {
                                val resp = ApiClient.api.lookupStudent(authHeader, studentNum)
                                val data = resp.body()?.data
                                if (resp.isSuccessful && data != null) {
                                    model = model.copy(busy = false, linkStudent = data)
                                } else {
                                    model = model.copy(busy = false, errorBanner = "Student not found (HTTP ${resp.code()})")
                                }
                            } catch (e: Exception) {
                                model = model.copy(busy = false, errorBanner = "Lookup failed: ${e.message}")
                            }
                        }
                    },
                    onSelectVehicle = { v ->
                        model = model.copy(selectedVehicle = v, uiState = GateUiState.CONFIRM_PHYSICAL)
                    },
                    onConfirmPhysicalPlate = {
                        scope.launch {
                            val authHeader = bearer ?: return@launch
                            val cardRef = currentCardRef ?: return@launch
                            val vehicle = model.selectedVehicle ?: return@launch
                            val eventId = UUID.randomUUID().toString()
                            model = model.copy(busy = true, errorBanner = null)
                            try {
                                val resp = ApiClient.api.submitDecision(
                                    bearer = authHeader,
                                    idempotencyKey = eventId,
                                    body = GateDecisionRequest(
                                        eventId = eventId,
                                        direction = model.mode.name,
                                        cardRef = cardRef,
                                        vehicleId = vehicle.id,
                                        gateId = BuildConfig.DEFAULT_GATE_ID,
                                        deviceId = BuildConfig.DEFAULT_DEVICE_ID,
                                        physicalPlateConfirmed = true,
                                        clientTime = Instant.now().toString(),
                                    ),
                                )
                                val data = resp.body()?.data
                                if (resp.isSuccessful && data != null) {
                                    val authorized = data.decision == "AUTHORIZED"
                                    model = model.copy(
                                        busy = false,
                                        uiState = if (authorized) GateUiState.AUTHORIZED else GateUiState.DENIED,
                                        decisionLabel = data.decision,
                                        reasonCode = data.reasonCode,
                                        lastPlateDisplay = vehicle.plateDisplay,
                                    )
                                    currentCardRef = null
                                } else {
                                    model = model.copy(busy = false, errorBanner = "Decision error HTTP ${resp.code()}")
                                }
                            } catch (e: Exception) {
                                model = model.copy(busy = false, errorBanner = "Network error: ${e.message}")
                            }
                        }
                    },
                    onConfirmCardLink = {
                        scope.launch {
                            val authHeader = bearer ?: return@launch
                            val student = model.linkStudent ?: return@launch
                            val uidHex = transientLinkUid ?: return@launch
                            model = model.copy(busy = true, errorBanner = null)
                            try {
                                val resp = ApiClient.api.linkCard(
                                    bearer = authHeader,
                                    body = LinkCardRequest(
                                        studentId = student.id,
                                        uidHex = uidHex,
                                        gateId = BuildConfig.DEFAULT_GATE_ID,
                                        deviceId = BuildConfig.DEFAULT_DEVICE_ID,
                                        verificationConfirmed = true,
                                        eventId = UUID.randomUUID().toString(),
                                    ),
                                )
                                transientLinkUid = null
                                if (resp.isSuccessful) {
                                    model = model.copy(
                                        busy = false,
                                        linkCardUidPending = false,
                                        linkStudent = null,
                                        uiState = GateUiState.AUTHORIZED,
                                        decisionLabel = "CARD LINKED",
                                        reasonCode = "STUDENT_ACTIVE",
                                        lastPlateDisplay = student.studentNumber,
                                    )
                                } else {
                                    model = model.copy(busy = false, linkCardUidPending = false, errorBanner = "Link rejected (HTTP ${resp.code()})")
                                }
                            } catch (e: Exception) {
                                transientLinkUid = null
                                model = model.copy(busy = false, linkCardUidPending = false, errorBanner = "Link failed: ${e.message}")
                            }
                        }
                    },
                    onResetNextScan = { resetScanState() },
                    onLogout = {
                        readerClient.disconnect()
                        readerJob?.cancel()
                        accessToken = null
                        currentCardRef = null
                        transientLinkUid = null
                        model = GatekeeperScreenModel()
                    },
                )
            }
        }
    }

    private fun requestBtAndConnect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !readerClient.hasBluetoothPermission()) {
            btPermissionLauncher.launch(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            )
        } else {
            startReaderListener()
        }
    }

    private fun startReaderListener() {
        readerJob?.cancel()
        readerJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            readerClient.connectAndListen("HC-05")
        }
    }

    override fun onDestroy() {
        readerJob?.cancel()
        readerClient.disconnect()
        super.onDestroy()
    }
}
