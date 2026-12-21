package com.gaadiadda.college.gatekeeper.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

enum class ReaderConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class PairedBluetoothDevice(
    val name: String,
    val macAddress: String,
)

data class ReaderStatus(
    val state: ReaderConnectionState = ReaderConnectionState.DISCONNECTED,
    val message: String = "Reader not connected",
    val deviceName: String = "HC-05",
    val macAddress: String? = null,
)

private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

/**
 * Connects to a Classic Bluetooth SPP reader (HC-05) by MAC address and streams
 * newline-terminated ASCII UID lines on Dispatchers.IO.
 * Callers must keep emitted UIDs transient in memory only and never log/persist them.
 */
@SuppressLint("MissingPermission")
fun listenForRfidUids(
    adapter: BluetoothAdapter,
    macAddress: String,
    onConnectionChanged: (Boolean) -> Unit,
): Flow<String> = listenForRfidUidsInternal(adapter, macAddress, onConnectionChanged) {}

@SuppressLint("MissingPermission")
private fun listenForRfidUidsInternal(
    adapter: BluetoothAdapter,
    macAddress: String,
    onConnectionChanged: (Boolean) -> Unit,
    onSocketChanged: (BluetoothSocket?) -> Unit,
): Flow<String> = flow {
    val device = adapter.getRemoteDevice(macAddress)
    var socket: BluetoothSocket? = null

    try {
        socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        onSocketChanged(socket)
        runCatching { adapter.cancelDiscovery() }
        socket.connect()
        onConnectionChanged(true)

        val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
        while (true) {
            val line = reader.readLine() ?: break
            val uid = line.trim().uppercase()
            if (uid.isNotEmpty()) {
                emit(uid)
            }
        }
    } finally {
        onSocketChanged(null)
        onConnectionChanged(false)
        try {
            socket?.close()
        } catch (_: Exception) {
        }
    }
}.flowOn(Dispatchers.IO)

/** Socket ownership, status and scan delivery stay on Main. Blocking RFCOMM operations run via Flow on IO. */
class Hc05SppClient(private val context: Context) {
    private val _status = MutableStateFlow(ReaderStatus())
    val status: StateFlow<ReaderStatus> = _status.asStateFlow()

    @Volatile
    private var selectedMacAddress: String? = null

    @Volatile
    private var clearDedupeRequested: Boolean = false

    @Volatile
    private var activeDisconnect: Boolean = false

    @Volatile
    private var activeSocket: BluetoothSocket? = null

    fun hasBluetoothPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    /** Selects a specific paired HC-05 / SPP reader MAC address (null = auto-pick single HC-05). */
    fun selectDevice(macAddress: String?) {
        selectedMacAddress = macAddress?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    }

    fun selectedDeviceMac(): String? = selectedMacAddress

    /** Allows the next card tap immediately (e.g., right after Find Student in Link mode). */
    fun resetDedupe() {
        clearDedupeRequested = true
    }

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<PairedBluetoothDevice> {
        if (!hasBluetoothPermission()) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices
            .orEmpty()
            .map { PairedBluetoothDevice(name = it.name ?: "Unnamed Device", macAddress = it.address) }
            .sortedWith(compareByDescending<PairedBluetoothDevice> { it.name.contains("HC-05", ignoreCase = true) }.thenBy { it.name })
    }

    @SuppressLint("MissingPermission")
    suspend fun connectAndListen(onScan: (String) -> Unit) = coroutineScope {
        if (!hasBluetoothPermission()) {
            _status.value = ReaderStatus(ReaderConnectionState.ERROR, "Allow Nearby devices and press Connect.")
            return@coroutineScope
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _status.value = ReaderStatus(message = "Turn on Bluetooth and press Connect.")
            return@coroutineScope
        }

        val bonded = adapter.bondedDevices.orEmpty()
        val preferredMac = selectedMacAddress
        val paired = when {
            preferredMac != null -> bonded.firstOrNull { it.address.equals(preferredMac, ignoreCase = true) }
            else -> bonded.singleOrNull { it.name.equals("HC-05", ignoreCase = true) }
        }
        if (paired == null) {
            val hint = if (preferredMac != null) {
                "Selected reader ($preferredMac) is not paired. Check Reader tab."
            } else {
                val count = bonded.count { it.name.equals("HC-05", ignoreCase = true) }
                if (count > 1) {
                    "Multiple HC-05 devices paired. Select one in the Reader tab."
                } else {
                    "Pair HC-05 in Bluetooth settings (PIN 1234/0000), then press Connect."
                }
            }
            _status.value = ReaderStatus(message = hint)
            return@coroutineScope
        }

        val deviceLabel = paired.name ?: "HC-05"
        val deviceMac = paired.address
        activeDisconnect = false
        _status.value = ReaderStatus(
            ReaderConnectionState.CONNECTING,
            "Opening Bluetooth serial connection to $deviceLabel…",
            deviceLabel,
            deviceMac,
        )

        var lastUid: String? = null
        var cooldown: Job? = null
        var scans = 0

        try {
            listenForRfidUidsInternal(
                adapter = adapter,
                macAddress = deviceMac,
                onConnectionChanged = { connected ->
                    if (connected) {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.CONNECTED,
                            "Connected to $deviceLabel. Tap a card on the RC522 reader.",
                            deviceLabel,
                            deviceMac,
                        )
                    } else if (!activeDisconnect) {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.DISCONNECTED,
                            "Reader disconnected. Press Connect.",
                            deviceLabel,
                            deviceMac,
                        )
                    }
                },
                onSocketChanged = { sock -> activeSocket = sock },
            ).collect { rawLine ->
                if (activeDisconnect) return@collect
                val uid = Hc05Frames.normalize(rawLine)
                if (clearDedupeRequested) {
                    cooldown?.cancel()
                    lastUid = null
                    clearDedupeRequested = false
                }
                when {
                    uid == null -> {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.CONNECTED,
                            "Unreadable data received. Check hex format and 9600 baud.",
                            deviceLabel,
                            deviceMac,
                        )
                    }
                    uid == lastUid -> {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.CONNECTED,
                            "Repeat ignored. Remove the card briefly and tap again.",
                            deviceLabel,
                            deviceMac,
                        )
                    }
                    else -> {
                        cooldown?.cancel()
                        lastUid = uid
                        cooldown = launch {
                            delay(DEDUPE_MS)
                            lastUid = null
                        }
                        scans += 1
                        _status.value = ReaderStatus(
                            ReaderConnectionState.CONNECTED,
                            "Connected to $deviceLabel • Cards read: $scans",
                            deviceLabel,
                            deviceMac,
                        )
                        onScan(uid)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (!activeDisconnect) {
                _status.value = ReaderStatus(
                    ReaderConnectionState.ERROR,
                    "Check $deviceLabel power, pairing and 9600 baud, then reconnect.",
                    deviceLabel,
                    deviceMac,
                )
            }
        } finally {
            cooldown?.cancel()
        }
    }

    fun disconnect() {
        activeDisconnect = true
        val sock = activeSocket
        activeSocket = null
        runCatching { sock?.close() }
        _status.value = ReaderStatus()
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DEDUPE_MS = 1500L
        fun normalizeUidLine(line: String?): String? = Hc05Frames.normalize(line)
    }
}
