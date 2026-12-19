package com.gaadiadda.college.gatekeeper

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.gaadiadda.college.gatekeeper.ble.Hc05SppClient
import com.gaadiadda.college.gatekeeper.ble.ReaderConnectionState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val readerClient = Hc05SppClient(this)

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
                model = GatekeeperScreenModel(
                    authenticated = model.authenticated,
                    staffLogin = model.staffLogin,
                    mode = nextMode,
                )
            }

            var attempt by remember { mutableIntStateOf(0) }
            val permissions = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { attempt++ }

            fun connect() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !readerClient.hasBluetoothPermission()) {
                    permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                } else {
                    attempt++
                }
            }

            LaunchedEffect(accessToken) {
                if (accessToken != null) connect()
            }

            // A pending link is bound to the selected student and this reader connection.
            LaunchedEffect(transientLinkUid, readerStatus.state, model.busy) {
                if (transientLinkUid == null || model.busy) return@LaunchedEffect
                if (readerStatus.state == ReaderConnectionState.CONNECTED) delay(30_000)
                transientLinkUid = null
                model = model.copy(linkCardUidPending = false, errorBanner = "Scan expired. Tap the card again.")
            }

            // Closing the socket also unblocks a pending connect/read when this effect is replaced.
            DisposableEffect(accessToken, attempt) {
                onDispose { readerClient.disconnect() }
            }
            LaunchedEffect(accessToken, attempt) {
                val authHeader = bearer ?: return@LaunchedEffect
                if (attempt == 0) return@LaunchedEffect
                readerClient.connectAndListen { uidHex ->
                    if (!model.awaitingScan) {
                        if (model.mode == GateMode.LINK && !model.busy && model.linkStudent == null &&
                            model.uiState == GateUiState.IDLE
                        ) {
                            model = model.copy(errorBanner = "Find the student first, then tap the card again.")
                        }
                        return@connectAndListen
                    }
                    if (model.mode == GateMode.LINK) {
                        transientLinkUid = uidHex
                        model = model.copy(linkCardUidPending = true, errorBanner = null)
                        return@connectAndListen
                    }

                    currentCardRef = null
                    model = model.copy(
                        busy = true,
                        errorBanner = null,
                        statusBanner = "Card detected — fetching details from server…",
                        uiState = GateUiState.RESOLVING,
                    )
                    // Keep draining the socket while the API is busy. Never queue a tap for a later mode.
                    scope.launch {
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
                                        decisionLabel = if (data.reasonCode == "CARD_UNKNOWN") "CARD NOT REGISTERED" else "CARD UNAVAILABLE",
                                        reasonCode = data.reasonCode ?: "CARD_UNKNOWN",
                                    )
                                }
                            } else {
                                model = model.copy(
                                    busy = false,
                                    statusBanner = null,
                                    uiState = GateUiState.ERROR,
                                    errorBanner = gateError(resp.code(), "Card lookup"),
                                )
                            }
                        } catch (e: Exception) {
                            model = model.copy(
                                busy = false,
                                statusBanner = null,
                                apiOnline = false,
                                uiState = GateUiState.ERROR,
                                errorBanner = "Card received. Unable to fetch details. Check your connection and tap again.",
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
                    onModeSelected = { if (!model.busy) resetScanState(it) },
                    onConnectReader = {
                        if (!model.busy) {
                            transientLinkUid = null
                            model = model.copy(linkCardUidPending = false)
                            connect()
                        }
                    },
                    onStudentNumberChanged = { value ->
                        if (!model.busy) {
                            transientLinkUid = null
                            model = model.editStudentNumber(value)
                        }
                    },
                    onSearchStudentForLink = search@{ studentNum ->
                        val authHeader = bearer ?: return@search
                        if (model.busy || model.mode != GateMode.LINK) return@search
                        transientLinkUid = null
                        model = model.editStudentNumber(studentNum).copy(busy = true)
                        scope.launch {
                            try {
                                val resp = ApiClient.api.lookupStudent(authHeader, studentNum)
                                val data = resp.body()?.data
                                if (resp.isSuccessful && data != null) {
                                    model = model.copy(busy = false, linkStudent = data)
                                } else {
                                    model = model.copy(busy = false, errorBanner = gateError(resp.code(), "Student lookup"))
                                }
                            } catch (e: Exception) {
                                model = model.copy(busy = false, errorBanner = "Could not reach server. Retry Find Student.")
                            }
                        }
                    },
                    onSelectVehicle = { v ->
                        model = model.copy(selectedVehicle = v, uiState = GateUiState.CONFIRM_PHYSICAL)
                    },
                    onConfirmPhysicalPlate = {
                        scope.launch {
                            val authHeader = bearer ?: return@launch
                            if (model.busy || model.uiState != GateUiState.CONFIRM_PHYSICAL) return@launch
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
                    onConfirmCardLink = link@{
                        val authHeader = bearer ?: return@link
                        val student = model.linkStudent ?: return@link
                        val uidHex = transientLinkUid ?: return@link
                        if (model.busy || model.mode != GateMode.LINK || !model.canLink ||
                            readerClient.status.value.state != ReaderConnectionState.CONNECTED
                        ) return@link
                        model = model.copy(busy = true, errorBanner = null)
                        transientLinkUid = null
                        scope.launch {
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
                                val linked = resp.body()?.data
                                if (resp.isSuccessful && linked?.studentId == student.id && linked.studentStatus == "ACTIVE") {
                                    model = model.copy(
                                        busy = false,
                                        linkCardUidPending = false,
                                        linkStudent = null,
                                        uiState = GateUiState.AUTHORIZED,
                                        decisionLabel = "CARD LINKED",
                                        reasonCode = "STUDENT_ACTIVE",
                                    )
                                } else {
                                    model = model.copy(
                                        busy = false,
                                        linkCardUidPending = false,
                                        errorBanner = gateError(resp.code(), "Link"),
                                    )
                                }
                            } catch (_: Exception) {
                                model = model.copy(
                                    busy = false,
                                    linkCardUidPending = false,
                                    linkStudent = null,
                                    errorBanner = "Link not confirmed. Find the student again to check card status.",
                                )
                            }
                        }
                    },
                    onResetNextScan = { if (!model.busy) resetScanState() },
                    onLogout = {
                        attempt = 0
                        accessToken = null
                        currentCardRef = null
                        transientLinkUid = null
                        model = GatekeeperScreenModel()
                    },
                )
            }
        }
    }

    private fun gateError(code: Int, action: String): String = when (code) {
        400 -> if (action == "Student lookup") "Check the exact Student ID." else "Check the card data and gate settings."
        401 -> "Session expired (HTTP 401). Sign out and sign in again."
        403 -> "Access denied. Ask an admin to check the gate and device assignment."
        404 -> "Student not found. Check the exact Student ID."
        409 -> "Card or student already linked, or account suspended. Check with an admin."
        else -> "$action failed (HTTP $code). Check the connection and retry."
    }
}
