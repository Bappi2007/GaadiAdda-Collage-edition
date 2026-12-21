package com.gaadiadda.college.gatekeeper.ble

import android.Manifest
import android.annotation.SuppressLint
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class ReaderConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class ReaderStatus(
    val state: ReaderConnectionState = ReaderConnectionState.DISCONNECTED,
    val message: String = "Reader not connected",
    val deviceName: String = "HC-05",
)

/** Socket ownership, status and scan delivery stay on Main. Blocking RFCOMM operations run on IO. */
class Hc05SppClient(private val context: Context) {
    private val _status = MutableStateFlow(ReaderStatus())
    val status: StateFlow<ReaderStatus> = _status.asStateFlow()
    private var socket: BluetoothSocket? = null
    @Volatile
    private var clearDedupeRequested: Boolean = false

    /** Allows the next card tap immediately (e.g., right after Find Student in Link mode). */
    fun resetDedupe() {
        clearDedupeRequested = true
    }

    fun hasBluetoothPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun connectAndListen(onScan: (String) -> Unit) {
        if (!hasBluetoothPermission()) {
            _status.value = ReaderStatus(ReaderConnectionState.ERROR, "Allow Nearby devices and press Connect.")
            return
        }
        _status.value = ReaderStatus(ReaderConnectionState.CONNECTING, "Opening Bluetooth serial connection…")
        var active: BluetoothSocket? = null
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) {
                _status.value = ReaderStatus(message = "Turn on Bluetooth and press Connect.")
                return
            }
            val paired = adapter.bondedDevices.singleOrNull { it.name.equals("HC-05", ignoreCase = true) }
            if (paired == null) {
                _status.value = ReaderStatus(message = "Pair exactly one HC-05 in Bluetooth settings.")
                return
            }

            val connection = paired.createRfcommSocketToServiceRecord(SPP_UUID)
            active = connection
            socket = connection
            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED
                ) adapter.cancelDiscovery()
                connection.connect()
            }
            listen(connection, onScan)
            _status.value = ReaderStatus(message = "Reader disconnected. Press Connect.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (socket === active) {
                _status.value = ReaderStatus(ReaderConnectionState.ERROR, "Check reader power and pairing, then reconnect.")
            }
        } finally {
            if (socket === active) socket = null
            runCatching { active?.close() }
        }
    }

    private suspend fun listen(connection: BluetoothSocket, onScan: (String) -> Unit) = coroutineScope {
        val input = connection.inputStream
        val buffer = ByteArray(256)
        val frames = Hc05Frames()
        var lastUid: String? = null
        var cooldown: Job? = null
        var partialTimeout: Job? = null
        var scans = 0
        fun connected(message: String) {
            _status.value = ReaderStatus(ReaderConnectionState.CONNECTED, message)
        }
        connected("Waiting for data. Tap a card on the reader.")
        val waitingHint = launch {
            delay(10_000)
            connected("No data yet. If you tapped a card, check the reader’s serial output and 9600 baud.")
        }
        try {
            while (isActive && socket === connection) {
                val count = withContext(Dispatchers.IO) { input.read(buffer) }
                if (count < 0) break
                waitingHint.cancel()
                partialTimeout?.cancel()
                frames.feed(buffer, count) { uid ->
                    if (clearDedupeRequested) {
                        cooldown?.cancel()
                        lastUid = null
                        clearDedupeRequested = false
                    }
                    when {
                        uid == null -> connected("Unreadable data. Check hex format and 9600 baud.")
                        uid == lastUid -> connected("Repeat ignored. Remove the card, wait 2 seconds and tap again.")
                        else -> {
                            cooldown?.cancel()
                            lastUid = uid
                            cooldown = launch {
                                delay(DEDUPE_MS)
                                lastUid = null
                            }
                            scans++
                            connected("Cards read: $scans")
                            onScan(uid)
                        }
                    }
                }
                buffer.fill(0)
                if (frames.incomplete) {
                    connected("Receiving data. Waiting for a line ending (CR or LF).")
                    partialTimeout = launch {
                        delay(2_000)
                        frames.discardPartial()
                        connected("Incomplete data. Reconnect and tap again.")
                    }
                }
            }
        } finally {
            waitingHint.cancel()
            partialTimeout?.cancel()
            cooldown?.cancel()
        }
    }

    fun disconnect() {
        val previous = socket
        socket = null
        runCatching { previous?.close() }
        _status.value = ReaderStatus()
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DEDUPE_MS = 1500L
        fun normalizeUidLine(line: String?): String? = Hc05Frames.normalize(line)
    }
}
