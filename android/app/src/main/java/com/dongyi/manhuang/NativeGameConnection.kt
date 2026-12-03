package com.dongyi.manhuang

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Native transport for the jootm2 JSON-over-WebSocket protocol.
 * The browser client uses the same endpoint (/ws) and { "type": ... } messages.
 */
class NativeGameConnection(private val listener: Listener) {
    interface Listener {
        fun onOpen()
        fun onMessage(text: String)
        fun onClosed(reason: String)
        fun onFailure(error: String)
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var socket: WebSocket? = null

    fun connect(address: String) {
        close()
        val request = try {
            Request.Builder().url(address).build()
        } catch (e: Exception) {
            listener.onFailure("WebSocket 地址无效：${e.message}")
            return
        }
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                socket = webSocket
                listener.onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                listener.onMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) socket = null
                listener.onClosed("code=$code, $reason")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket === webSocket) socket = null
                listener.onFailure(t.message ?: t.javaClass.simpleName)
            }
        })
    }

    fun send(type: String, payload: JSONObject = JSONObject()): Boolean {
        val ws = socket ?: return false
        return try {
            val message = JSONObject(payload.toString())
            message.put("type", type)
            ws.send(message.toString())
        } catch (_: Exception) {
            false
        }
    }

    fun close() {
        socket?.close(1000, "client close")
        socket = null
    }
}
