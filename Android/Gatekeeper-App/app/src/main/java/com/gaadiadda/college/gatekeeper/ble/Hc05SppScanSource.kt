package com.gaadiadda.college.gatekeeper.ble

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * Adapts the Classic Bluetooth SPP HC-05 reader client to the shared ScanSource interface.
 */
class Hc05SppScanSource(context: Context) : ScanSource {
    private val delegate = Hc05SppClient(context)
    private var sessionId: String = UUID.randomUUID().toString()
    private var sequence: Long = 0L

    override val status: StateFlow<ReaderStatus> = delegate.status
    override fun hasPermission(): Boolean = delegate.hasBluetoothPermission()

    fun listPairedDevices(): List<PairedBluetoothDevice> = delegate.listPairedDevices()
    fun selectDevice(macAddress: String?) = delegate.selectDevice(macAddress)
    fun selectedDeviceMac(): String? = delegate.selectedDeviceMac()

    override suspend fun connectAndListen(onScan: (ScanEvent) -> Unit) {
        sessionId = UUID.randomUUID().toString()
        sequence = 0L
        delegate.connectAndListen { uidHex ->
            sequence += 1L
            onScan(
                ScanEvent(
                    uidHex = uidHex,
                    transport = TransportKindLabel.HC05_SPP,
                    sessionId = sessionId,
                    sequence = sequence,
                    simulated = false,
                )
            )
        }
    }

    override fun resetDedupe() {
        delegate.resetDedupe()
    }

    override fun disconnect() {
        delegate.disconnect()
    }
}
