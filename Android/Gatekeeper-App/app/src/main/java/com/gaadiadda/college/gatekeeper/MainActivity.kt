package com.gaadiadda.college.gatekeeper

import android.Manifest
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gaadiadda.college.gatekeeper.ble.Esp32BleGattClient
import com.gaadiadda.college.gatekeeper.ble.Hc05SppScanSource
import com.gaadiadda.college.gatekeeper.ble.PairedBluetoothDevice
import com.gaadiadda.college.gatekeeper.ble.ScanSource
import com.gaadiadda.college.gatekeeper.data.LocalHistoryStore
import com.gaadiadda.college.gatekeeper.data.OfflineCacheStore
import com.gaadiadda.college.gatekeeper.data.OfflineQueueStore
import com.gaadiadda.college.gatekeeper.data.RealGateRepository
import com.gaadiadda.college.gatekeeper.data.SecureSessionStore
import com.gaadiadda.college.gatekeeper.data.local.GaadiAddaDatabase
import com.gaadiadda.college.gatekeeper.data.local.SyncLookupKeyStore
import com.gaadiadda.college.gatekeeper.debug.PlatformSimulationProvider
import com.gaadiadda.college.gatekeeper.domain.TransportKind
import com.gaadiadda.college.gatekeeper.sync.AutoSyncEngine
import com.gaadiadda.college.gatekeeper.sync.SyncWebSocketClient
import com.gaadiadda.college.gatekeeper.ui.GatekeeperDashboardScreen
import com.gaadiadda.college.gatekeeper.ui.GatekeeperLoginScreen
import com.gaadiadda.college.gatekeeper.ui.GatekeeperViewModel
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaTheme
import com.gaadiadda.college.gatekeeper.work.OfflineSyncConfig
import com.gaadiadda.college.gatekeeper.work.OfflineSyncScheduler
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContext = applicationContext
        OfflineSyncScheduler.ensurePeriodic(appContext)

        val encryptedDb = GaadiAddaDatabase.getInstance(appContext)
        val localDao = encryptedDb.gateVerificationDao()
        val lookupKeyStore = SyncLookupKeyStore(appContext)
        val repository = RealGateRepository()
        val historyStore = LocalHistoryStore(appContext)
        val autoSyncEngine = AutoSyncEngine(
            dao = localDao,
            lookupKeyStore = lookupKeyStore,
            repository = repository,
            historyStore = historyStore,
        )

        var wsClientRef: SyncWebSocketClient? = null
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GatekeeperViewModel(
                    repository = repository,
                    simulation = PlatformSimulationProvider.create(),
                    sessionStore = SecureSessionStore(appContext),
                    historyStore = historyStore,
                    cacheStore = OfflineCacheStore(appContext),
                    queueStore = OfflineQueueStore(appContext),
                    localDao = localDao,
                    lookupKeyStore = lookupKeyStore,
                    syncEngine = autoSyncEngine,
                    onScheduleSync = { OfflineSyncScheduler.enqueueOneTime(appContext) },
                    onSyncConfigChanged = { baseUrl, gateId ->
                        OfflineSyncConfig.save(appContext, baseUrl, gateId, BuildConfig.DEFAULT_DEVICE_ID)
                    },
                    onSessionReadyForSync = { baseUrl, accessToken ->
                        wsClientRef?.connect(baseUrl, accessToken)
                    },
                ) as T
            }
        }

        setContent {
            GaadiAddaTheme {
                val vm: GatekeeperViewModel = viewModel(factory = factory)
                val uiState by vm.state.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current

                // WebSocket live push hint client triggering immediate incremental delta sync.
                val wsClient = remember {
                    SyncWebSocketClient(
                        onDeltaHint = { vm.triggerIncrementalSync(manual = false) },
                        onConnectionChanged = { autoSyncEngine.setWsConnected(it) },
                    )
                }
                DisposableEffect(wsClient) {
                    wsClientRef = wsClient
                    onDispose { wsClient.disconnect() }
                }

                // Network reconnection listener triggering immediate sync when connectivity returns.
                DisposableEffect(appContext) {
                    val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            vm.onNetworkAvailabilityChanged(true)
                        }

                        override fun onLost(network: Network) {
                            val active = cm?.activeNetwork
                            val caps = active?.let { cm.getNetworkCapabilities(it) }
                            val stillConnected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                            vm.onNetworkAvailabilityChanged(stillConnected)
                        }
                    }
                    runCatching { cm?.registerDefaultNetworkCallback(callback) }
                    onDispose {
                        runCatching { cm?.unregisterNetworkCallback(callback) }
                    }
                }

                // Trigger immediate incremental sync when app resumes.
                DisposableEffect(lifecycleOwner, uiState.authenticated) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME && uiState.authenticated) {
                            vm.triggerIncrementalSync(manual = false)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // Lifecycle-aware foreground incremental sync loop (default 15s, admin-configurable).
                // Does NOT use periodic WorkManager for 15s polling.
                LaunchedEffect(
                    uiState.authenticated,
                    uiState.syncSnapshot.syncIntervalSeconds,
                    uiState.syncSnapshot.consecutiveFailures,
                ) {
                    if (!uiState.authenticated) {
                        wsClient.disconnect()
                        return@LaunchedEffect
                    }
                    while (true) {
                        val intervalMs = (uiState.syncSnapshot.syncIntervalSeconds.coerceIn(5, 300) * 1000L)
                        val backoffMs = autoSyncEngine.nextBackoffMs(uiState.syncSnapshot.consecutiveFailures)
                        val waitMs = maxOf(intervalMs, backoffMs)
                        delay(waitMs)
                        vm.triggerIncrementalSync(manual = false)
                    }
                }

                val activeSource: ScanSource = remember(uiState.transportKind) {
                    when (uiState.transportKind) {
                        TransportKind.BLE_ESP32 -> Esp32BleGattClient(appContext)
                        TransportKind.SPP_HC05 -> Hc05SppScanSource(appContext)
                    }
                }
                val readerStatus by activeSource.status.collectAsState()

                LaunchedEffect(readerStatus) {
                    vm.updateReaderStatus(readerStatus)
                }

                var connectAttempt by remember { mutableIntStateOf(0) }
                var pairedDevices by remember(activeSource) {
                    mutableStateOf<List<PairedBluetoothDevice>>(
                        (activeSource as? Hc05SppScanSource)?.listPairedDevices().orEmpty()
                    )
                }
                var selectedDeviceMac by remember(activeSource) {
                    mutableStateOf((activeSource as? Hc05SppScanSource)?.selectedDeviceMac())
                }

                fun refreshPairedDevices() {
                    val spp = activeSource as? Hc05SppScanSource ?: return
                    pairedDevices = spp.listPairedDevices()
                }

                val btPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    refreshPairedDevices()
                    connectAttempt++
                }

                fun requestConnect() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !activeSource.hasPermission()) {
                        btPermissionLauncher.launch(
                            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
                        )
                    } else {
                        connectAttempt++
                    }
                }

                DisposableEffect(activeSource) {
                    onDispose { activeSource.disconnect() }
                }

                LaunchedEffect(uiState.authenticated, activeSource, uiState.simulationEnabled) {
                    if (uiState.authenticated && !uiState.simulationEnabled && connectAttempt == 0) {
                        requestConnect()
                    }
                }

                // Clear repeat-tap suppression when a student is ready for linking or Next Scan runs.
                LaunchedEffect(uiState.linkStudent?.id, uiState.mode, uiState.uiState) {
                    if (uiState.awaitingScan) {
                        activeSource.resetDedupe()
                    }
                }

                LaunchedEffect(uiState.authenticated, activeSource, connectAttempt, uiState.simulationEnabled) {
                    if (!uiState.authenticated || uiState.simulationEnabled || connectAttempt == 0) {
                        return@LaunchedEffect
                    }
                    activeSource.connectAndListen { event ->
                        vm.onCardScanned(event.uidHex, simulated = false)
                    }
                }

                if (!uiState.authenticated) {
                    GatekeeperLoginScreen(
                        busy = uiState.busy,
                        error = uiState.errorBanner,
                        apiBaseUrl = uiState.apiBaseUrl,
                        onLogin = { login, password -> vm.login(login, password) },
                    )
                } else {
                    GatekeeperDashboardScreen(
                        model = uiState,
                        pairedDevices = pairedDevices,
                        selectedDeviceMac = selectedDeviceMac,
                        onSelectPairedDevice = { mac ->
                            (activeSource as? Hc05SppScanSource)?.selectDevice(mac)
                            selectedDeviceMac = mac
                            activeSource.disconnect()
                            requestConnect()
                        },
                        onRefreshPairedDevices = { refreshPairedDevices() },
                        onNavigate = { vm.navigate(it) },
                        onModeSelected = { vm.selectMode(it) },
                        onTransportSelected = {
                            activeSource.disconnect()
                            connectAttempt = 0
                            vm.selectTransport(it)
                        },
                        onConnectReader = { requestConnect() },
                        onDisconnectReader = {
                            connectAttempt = 0
                            activeSource.disconnect()
                        },
                        onToggleSimulation = { enabled ->
                            if (enabled) activeSource.disconnect()
                            vm.toggleSimulationMode(enabled)
                        },
                        onRunSimScenario = { vm.runSimulatedScenario(it) },
                        onResetSimFixtures = { vm.resetSimulatedFixtures() },
                        onLinkSearchTypeChanged = { vm.setLinkSearchFaculty(it) },
                        onStudentNumberChanged = { vm.onStudentNumberChanged(it) },
                        onSearchStudentForLink = { vm.searchStudentForLink(it) },
                        onSelectVehicle = { vm.selectVehicle(it.id) },
                        onPlateMismatch = { vm.reportPlateMismatch() },
                        onConfirmPhysicalPlate = { vm.confirmPhysicalPlate() },
                        onRetryPending = { vm.retryPendingSubmission() },
                        onConfirmCardLink = { vm.confirmCardLink() },
                        onUpdateSettings = { url, gate, dev -> vm.updateSettings(url, gate, dev) },
                        onRefreshCache = { vm.refreshOfflineCache(silent = false) },
                        onSyncNow = { vm.triggerIncrementalSync(manual = true) },
                        onCheckPlate = { vm.checkScannedPlate(it) },
                        onVisitorModeChanged = { vm.setVisitorScanMode(it) },
                        onConfirmVisitorEntry = { plate, name -> vm.confirmVisitorEntry(plate, name) },
                        onConfirmVisitorExit = { plate, entryId -> vm.confirmVisitorExit(plate, entryId) },
                        onSelectOpenVisitorForExit = {
                            vm.selectOpenVisitorForExit(it)
                            vm.navigate(com.gaadiadda.college.gatekeeper.domain.AppScreen.PLATE_CHECK)
                        },
                        onClearPlateCheck = { vm.clearPlateCheck() },
                        onResetNextScan = { vm.nextScan() },
                        onLogout = {
                            connectAttempt = 0
                            wsClient.disconnect()
                            activeSource.disconnect()
                            vm.logout()
                        },
                    )
                }
            }
        }
    }
}
