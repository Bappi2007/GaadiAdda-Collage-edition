package com.gaadiadda.college.gatekeeper.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Pure session + sequence deduplicator for BLE GATT v1 frames.
 * A reconnect starts a new session and clears previous sequence history.
 */
class BleSessionDeduplicator {
    private var sessionId: String = ""
    private val seenSequences = mutableSetOf<Long>()

    fun startNewSession(newSessionId: String = UUID.randomUUID().toString()): String {
        sessionId = newSessionId
        seenSequences.clear()
        return sessionId
    }

    fun currentSessionId(): String = sessionId

    /** Returns true if this (session, sequence) has not yet been delivered. */
    fun markIfNew(sequence: Long): Boolean {
        if (sessionId.isEmpty()) startNewSession()
        return seenSequences.add(sequence)
    }

    fun reset() {
        sessionId = ""
        seenSequences.clear()
    }
}

/**
 * Proposed ESP32 BLE GATT v1 transport (Reference/Android-Integration.md).
 * UUIDs are configurable until confirmed against actual ESP32 firmware.
 * Not yet verified on physical ESP32 hardware.
 */
class Esp32BleGattClient(
    private val context: Context,
    private val serviceUuid: UUID = UUID.fromString(ScanFrameV1.SERVICE_UUID),
    private val scanCharUuid: UUID = UUID.fromString(ScanFrameV1.SCAN_CHAR_UUID),
    private val ackCharUuid: UUID = UUID.fromString(ScanFrameV1.ACK_CHAR_UUID),
    private val statusCharUuid: UUID = UUID.fromString(ScanFrameV1.STATUS_CHAR_UUID),
    private val allowedDeviceAddresses: Set<String> = emptySet(),
    private val scanTimeoutMs: Long = 15_000L,
) : ScanSource {

    private val _status = MutableStateFlow(ReaderStatus(deviceName = "ESP32 BLE"))
    override val status: StateFlow<ReaderStatus> = _status.asStateFlow()

    private val deduplicator = BleSessionDeduplicator()
    private var activeGatt: BluetoothGatt? = null
    private var ackCharacteristic: BluetoothGattCharacteristic? = null
    private var activeScanCallback: ScanCallback? = null

    override fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connectAndListen(onScan: (ScanEvent) -> Unit) {
        if (!hasPermission()) {
            _status.value = ReaderStatus(
                ReaderConnectionState.ERROR,
                "Allow Nearby devices permission and press Connect.",
                "ESP32 BLE",
            )
            return
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _status.value = ReaderStatus(
                ReaderConnectionState.DISCONNECTED,
                "Turn on Bluetooth and press Connect.",
                "ESP32 BLE",
            )
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _status.value = ReaderStatus(
                ReaderConnectionState.ERROR,
                "BLE scanning is unavailable on this device.",
                "ESP32 BLE",
            )
            return
        }

        _status.value = ReaderStatus(
            ReaderConnectionState.CONNECTING,
            "Scanning for approved ESP32 BLE reader (UUID unconfirmed until firmware check)…",
            "ESP32 BLE",
        )

        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(serviceUuid)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()

        val foundDevice = withTimeoutOrNull(scanTimeoutMs) {
            suspendCancellableCoroutine { cont: CancellableContinuation<android.bluetooth.BluetoothDevice?> ->
                val callback = object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        val dev = result.device ?: return
                        // Never trust advertised name alone; enforce allow-list when provisioned.
                        if (allowedDeviceAddresses.isNotEmpty() && dev.address !in allowedDeviceAddresses) {
                            return
                        }
                        stopLeScan(scanner, this)
                        if (cont.isActive) cont.resume(dev)
                    }

                    override fun onScanFailed(errorCode: Int) {
                        stopLeScan(scanner, this)
                        if (cont.isActive) cont.resume(null)
                    }
                }
                activeScanCallback = callback
                scanner.startScan(listOf(filter), settings, callback)
                cont.invokeOnCancellation { stopLeScan(scanner, callback) }
            }
        }

        if (foundDevice == null) {
            _status.value = ReaderStatus(
                ReaderConnectionState.DISCONNECTED,
                "No approved ESP32 BLE reader found within timeout. Check power and retry.",
                "ESP32 BLE",
            )
            return
        }

        val sessionId = deduplicator.startNewSession()
        suspendCancellableCoroutine<Unit> { cont ->
            val gattCallback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.CONNECTING,
                            "Discovering GATT services…",
                            "ESP32 BLE",
                        )
                        gatt.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        deduplicator.reset()
                        ackCharacteristic = null
                        _status.value = ReaderStatus(
                            ReaderConnectionState.DISCONNECTED,
                            "BLE reader disconnected. Reconnect requires a fresh scan.",
                            "ESP32 BLE",
                        )
                        if (cont.isActive) cont.resume(Unit)
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        gatt.disconnect()
                        return
                    }
                    val service = gatt.getService(serviceUuid)
                    val scanChar = service?.getCharacteristic(scanCharUuid)
                    ackCharacteristic = service?.getCharacteristic(ackCharUuid)
                    val statusChar = service?.getCharacteristic(statusCharUuid)
                    if (service == null || scanChar == null || ackCharacteristic == null) {
                        _status.value = ReaderStatus(
                            ReaderConnectionState.ERROR,
                            "Reader does not expose expected GATT v1 characteristics.",
                            "ESP32 BLE",
                        )
                        gatt.disconnect()
                        return
                    }
                    enableCccd(gatt, scanChar)
                    if (statusChar != null) {
                        enableCccd(gatt, statusChar)
                    }
                    _status.value = ReaderStatus(
                        ReaderConnectionState.CONNECTED,
                        "ESP32 BLE connected (transport active — firmware check required).",
                        "ESP32 BLE",
                    )
                }

                @Deprecated("Deprecated in API 33; handled via modern overload below")
                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                ) {
                    @Suppress("DEPRECATION")
                    val bytes = characteristic.value ?: return
                    handleCharacteristicPayload(gatt, characteristic.uuid, bytes, sessionId, onScan)
                }

                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    value: ByteArray,
                ) {
                    handleCharacteristicPayload(gatt, characteristic.uuid, value, sessionId, onScan)
                }
            }

            activeGatt = foundDevice.connectGatt(context, false, gattCallback)
            cont.invokeOnCancellation { disconnect() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleCharacteristicPayload(
        gatt: BluetoothGatt,
        uuid: UUID,
        value: ByteArray,
        sessionId: String,
        onScan: (ScanEvent) -> Unit,
    ) {
        if (uuid == statusCharUuid) {
            if (value.size >= 2 && value[0].toInt() == 1) {
                val msg = when (value[1].toInt() and 0xFF) {
                    0 -> "Reader ready"
                    1 -> "Reader busy"
                    else -> "Reader error reported"
                }
                _status.value = ReaderStatus(ReaderConnectionState.CONNECTED, msg, "ESP32 BLE")
            }
            return
        }
        if (uuid != scanCharUuid) return

        val parsed = ScanFrameV1.parse(value)
        if (parsed.isFailure) {
            _status.value = ReaderStatus(
                ReaderConnectionState.CONNECTED,
                "Malformed BLE scan frame rejected.",
                "ESP32 BLE",
            )
            return
        }
        val frame = parsed.getOrThrow()
        val isNew = deduplicator.markIfNew(frame.sequence)
        // Transport ACK is completely separate from backend gate authorization.
        sendAck(gatt, frame.sequence, ScanFrameV1.ACK_ACCEPTED)
        if (!isNew) {
            frame.clearSensitiveBytes()
            return
        }
        val uidHex = frame.toUidHex().uppercase()
        frame.clearSensitiveBytes()
        onScan(
            ScanEvent(
                uidHex = uidHex,
                transport = TransportKindLabel.ESP32_BLE,
                sessionId = sessionId,
                sequence = frame.sequence,
                simulated = false,
            )
        )
    }

    @SuppressLint("MissingPermission")
    private fun sendAck(gatt: BluetoothGatt, sequence: Long, result: Int) {
        val ackChar = ackCharacteristic ?: return
        val ackBytes = ScanFrameV1.buildAck(sequence, result)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(ackChar, ackBytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            ackChar.value = ackBytes
            ackChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(ackChar)
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableCccd(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(char, true)
        val cccd = char.getDescriptor(CCCD_UUID) ?: return
        val isIndicate = (char.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
        val value = if (isIndicate) {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, value)
        } else {
            @Suppress("DEPRECATION")
            cccd.value = value
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(cccd)
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopLeScan(scanner: android.bluetooth.le.BluetoothLeScanner, callback: ScanCallback) {
        runCatching { scanner.stopScan(callback) }
        if (activeScanCallback === callback) activeScanCallback = null
    }

    @SuppressLint("MissingPermission")
    override fun disconnect() {
        deduplicator.reset()
        ackCharacteristic = null
        val gatt = activeGatt
        activeGatt = null
        runCatching {
            gatt?.disconnect()
            gatt?.close()
        }
        val cb = activeScanCallback
        activeScanCallback = null
        if (cb != null) {
            runCatching {
                context.getSystemService(BluetoothManager::class.java)
                    ?.adapter?.bluetoothLeScanner?.stopScan(cb)
            }
        }
        _status.value = ReaderStatus(
            ReaderConnectionState.DISCONNECTED,
            "ESP32 BLE disconnected",
            "ESP32 BLE",
        )
    }

    companion object {
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
