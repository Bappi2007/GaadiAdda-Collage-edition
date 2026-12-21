package com.gaadiadda.college.gatekeeper.ble

import kotlinx.coroutines.flow.StateFlow

data class ScanEvent(
    val uidHex: String,
    val transport: TransportKindLabel,
    val sessionId: String,
    val sequence: Long,
    val simulated: Boolean = false,
)

enum class TransportKindLabel {
    ESP32_BLE,
    HC05_SPP,
    SIMULATION,
}

/**
 * Abstraction over physical card readers (ESP32 BLE GATT or HC-05 Classic BT SPP).
 * Implementations keep raw UIDs transient in memory only and never log or persist them.
 */
interface ScanSource {
    val status: StateFlow<ReaderStatus>
    fun hasPermission(): Boolean
    suspend fun connectAndListen(onScan: (ScanEvent) -> Unit)
    fun resetDedupe() {}
    fun disconnect()
}
