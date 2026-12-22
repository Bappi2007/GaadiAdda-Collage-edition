package com.gaadiadda.college.gatekeeper.sync

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * Lightweight OkHttp WebSocket listener receiving server delta hints from /ws/gate-sync.
 * Payloads contain ONLY hint type + reason + cursor (zero UIDs, credentials, or PII).
 * When disconnected or unavailable, AutoSyncEngine's foreground 15s delta loop keeps data fresh.
 */
class SyncWebSocketClient(
    private val onDeltaHint: (reason: String) -> Unit,
    private val onConnectionChanged: (connected: Boolean) -> Unit,
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    fun connect(apiBaseUrl: String, accessToken: String) {
        disconnect()
        val wsBase = apiBaseUrl.trim().trimEnd('/')
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        if (!wsBase.startsWith("wss://") && !wsBase.startsWith("ws://10.0.2.2") && !wsBase.startsWith("ws://127.0.0.1")) {
            return
        }
        val request = Request.Builder()
            .url("$wsBase/ws/gate-sync")
            .addHeader("Authorization", "Bearer $accessToken")
            .build()

        webSocket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onConnectionChanged(true)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("\"delta\"")) {
                        val reason = Regex("\"reason\"\\s*:\\s*\"([A-Z_]+)\"")
                            .find(text)?.groupValues?.getOrNull(1) ?: "RECORD_CHANGED"
                        onDeltaHint(reason)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onConnectionChanged(false)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onConnectionChanged(false)
                }
            },
        )
    }

    fun disconnect() {
        runCatching { webSocket?.close(1000, "client_stop") }
        webSocket = null
        onConnectionChanged(false)
    }
}
