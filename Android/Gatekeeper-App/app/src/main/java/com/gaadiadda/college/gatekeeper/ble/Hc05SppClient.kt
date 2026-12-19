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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

enum class ReaderConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class ReaderStatus(
    val state: ReaderConnectionState = ReaderConnectionState.DISCONNECTED,
    val message: String = "Reader not connected",
    val deviceName: String = "HC-05",
)

/**
 * Classic Bluetooth SPP client for ESP8266 + RC522 + HC-05 reader.
 * Receives newline-terminated ASCII hex UID lines (e.g. "DEC165C0\r\n").
 * Keeps raw UID transient in memory only — never logs or persists it.
 */
class Hc05SppClient(private val context: Context) {
    private val _status = MutableStateFlow(ReaderStatus())
    val status: StateFlow<ReaderStatus> = _status.asStateFlow()

    private val _scannedUids = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val scannedUids: SharedFlow<String> = _scannedUids.asSharedFlow()

    private var socket: BluetoothSocket? = null
    private var lastUid: String? = null
    private var lastScanMs: Long = 0L

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun connectAndListen(targetDeviceName: String = "HC-05") = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission()) {
            _status.value = ReaderStatus(
                ReaderConnectionState.ERROR,
                "Bluetooth permission required — grant Nearby devices permission.",
                targetDeviceName,
            )
            return@withContext
        }

        val adapter: BluetoothAdapter? =
            context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _status.value = ReaderStatus(
                ReaderConnectionState.DISCONNECTED,
                "Turn on Bluetooth to connect to $targetDeviceName.",
                targetDeviceName,
            )
            return@withContext
        }

        val paired = adapter.bondedDevices.firstOrNull {
            it.name.equals(targetDeviceName, ignoreCase = true)
        }
        if (paired == null) {
            _status.value = ReaderStatus(
                ReaderConnectionState.DISCONNECTED,
                "Pair $targetDeviceName in Android Bluetooth Settings first (PIN 1234/0000).",
                targetDeviceName,
            )
            return@withContext
        }

        disconnect()
        _status.value = ReaderStatus(
            ReaderConnectionState.CONNECTING,
            "Connecting to $targetDeviceName...",
            paired.name ?: targetDeviceName,
        )

        var rfcommSocket: BluetoothSocket? = null
        try {
            rfcommSocket = paired.createRfcommSocketToServiceRecord(SPP_UUID)
            adapter.cancelDiscovery()
            rfcommSocket.connect()
            socket = rfcommSocket
            _status.value = ReaderStatus(
                ReaderConnectionState.CONNECTED,
                "Connected to ${paired.name ?: targetDeviceName}",
                paired.name ?: targetDeviceName,
            )

            val reader = BufferedReader(InputStreamReader(rfcommSocket.inputStream, Charsets.UTF_8))
            while (isActive && rfcommSocket.isConnected) {
                val rawLine = reader.readLine() ?: break
                val normalized = normalizeUidLine(rawLine) ?: continue
                val now = System.currentTimeMillis()
                // Match ESP8266 1.5s dedupe window so held cards don't spam server lookups.
                if (normalized == lastUid && (now - lastScanMs) < DEDUPE_MS) {
                    continue
                }
                lastUid = normalized
                lastScanMs = now
                _scannedUids.tryEmit(normalized)
            }

            if (_status.value.state == ReaderConnectionState.CONNECTED) {
                _status.value = ReaderStatus(
                    ReaderConnectionState.DISCONNECTED,
                    "Reader disconnected — tap Reconnect.",
                    targetDeviceName,
                )
            }
        } catch (e: Exception) {
            _status.value = ReaderStatus(
                ReaderConnectionState.ERROR,
                "Connection lost: ${e.message ?: "unable to reach $targetDeviceName"}",
                targetDeviceName,
            )
        } finally {
            try {
                rfcommSocket?.close()
            } catch (_: Exception) {
            }
            if (socket === rfcommSocket) {
                socket = null
            }
        }
    }

    fun disconnect() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        _status.value = ReaderStatus(
            ReaderConnectionState.DISCONNECTED,
            "Reader disconnected",
            _status.value.deviceName,
        )
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DEDUPE_MS = 1500L

        /**
         * Validates and normalizes plain-text ASCII hex UID from HC-05 (e.g. "DEC165C0\r\n").
         * Preserves leading zero bytes. Returns null for empty/malformed lines.
         */
        fun normalizeUidLine(line: String?): String? {
            if (line == null) return null
            val cleaned = line.trim().replace(" ", "").replace(":", "").replace("-", "").uppercase()
            if (cleaned.length < 2 || cleaned.length > 20 || cleaned.length % 2 != 0) return null
            if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
            return cleaned
        }
    }
}
