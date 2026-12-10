package com.example.service

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class SmartTvBrandType(val label: String) {
    SAMSUNG_TIZEN("Samsung Smart TV"),
    LG_WEBOS("LG webOS TV"),
    CAST_ANDROID_TV("Android / Cast TV")
}

data class ConnectedSmartTv(
    val name: String,
    val hostAddress: String,
    val port: Int,
    val brandType: SmartTvBrandType
)

class SmartTvWifiClient(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val msgIdGen = AtomicInteger(1)

    private val _connectedTv = MutableStateFlow<ConnectedSmartTv?>(null)
    val connectedTv: StateFlow<ConnectedSmartTv?> = _connectedTv.asStateFlow()

    private val _tvStatusNote = MutableStateFlow<String?>(null)
    val tvStatusNote: StateFlow<String?> = _tvStatusNote.asStateFlow()

    private var activeWs: WebSocket? = null
    private var lgPointerWs: WebSocket? = null

    private val wsClient: OkHttpClient by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        OkHttpClient.Builder()
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    suspend fun connectSmartTv(
        ip: String,
        name: String,
        brandType: SmartTvBrandType,
        port: Int
    ): Pair<Boolean, String> {
        disconnect()
        return when (brandType) {
            SmartTvBrandType.SAMSUNG_TIZEN -> connectSamsung(ip, name, port)
            SmartTvBrandType.LG_WEBOS -> connectLgWebOs(ip, name, port)
            SmartTvBrandType.CAST_ANDROID_TV -> {
                val tv = ConnectedSmartTv(name, ip, port, brandType)
                _connectedTv.value = tv
                val msg = "Linked $name ($ip) via Wi-Fi Cast. Use YouTube/Media or pair BT Remote for full D-Pad."
                _tvStatusNote.value = msg
                true to msg
            }
        }
    }

    fun disconnect() {
        try { activeWs?.close(1000, "Disconnect") } catch (_: Exception) {}
        try { lgPointerWs?.close(1000, "Disconnect") } catch (_: Exception) {}
        activeWs = null
        lgPointerWs = null
        _connectedTv.value = null
    }

    fun sendRemoteKey(action: String): Pair<Boolean, String> {
        val tv = _connectedTv.value ?: return false to "No Smart TV connected over Wi-Fi."
        return when (tv.brandType) {
            SmartTvBrandType.SAMSUNG_TIZEN -> sendSamsungKey(tv, action)
            SmartTvBrandType.LG_WEBOS -> sendLgKey(tv, action)
            SmartTvBrandType.CAST_ANDROID_TV -> false to "${tv.name} supports YouTube Cast launch over Wi-Fi; connect BT Remote or Samsung/LG Wi-Fi TV for D-Pad."
        }
    }

    private suspend fun connectSamsung(ip: String, name: String, port: Int): Pair<Boolean, String> {
        val appNameB64 = Base64.encodeToString("MYRA".toByteArray(), Base64.NO_WRAP)
        val savedToken = prefs.getString("samsung_token_$ip", null).orEmpty()
        val tokenParam = if (savedToken.isNotBlank()) "&token=$savedToken" else ""
        val scheme = if (port == 8002) "wss" else "ws"
        val url = "$scheme://$ip:$port/api/v2/channels/samsung.remote.control?name=$appNameB64$tokenParam"

        val result = CompletableDeferred<Pair<Boolean, String>>()
        val req = Request.Builder().url(url).build()
        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeWs = webSocket
                val tv = ConnectedSmartTv(name, ip, port, SmartTvBrandType.SAMSUNG_TIZEN)
                _connectedTv.value = tv
                val msg = "Connected to $name ($ip) over Wi-Fi! Tap 'Allow' on your TV screen if prompted."
                _tvStatusNote.value = msg
                if (!result.isCompleted) result.complete(true to msg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    val token = json.optJSONObject("data")?.optString("token", "").orEmpty()
                    if (token.isNotBlank()) {
                        prefs.edit().putString("samsung_token_$ip", token).apply()
                    }
                } catch (_: Exception) {
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = "Samsung TV ($ip:$port) connection failed: ${t.localizedMessage ?: "Refused"}"
                _tvStatusNote.value = msg
                if (!result.isCompleted) result.complete(false to msg)
                if (activeWs === webSocket) {
                    activeWs = null
                    _connectedTv.value = null
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeWs === webSocket) {
                    activeWs = null
                    _connectedTv.value = null
                }
            }
        })

        return withTimeoutOrNull(3500L) { result.await() } ?: run {
            ws.cancel()
            false to "Timed out connecting to Samsung TV at $ip:$port"
        }
    }

    private fun sendSamsungKey(tv: ConnectedSmartTv, action: String): Pair<Boolean, String> {
        val ws = activeWs ?: return false to "Samsung TV socket disconnected — reconnect in Wi-Fi TV panel."
        val keyCode = when (action.lowercase()) {
            "power" -> "KEY_POWER"
            "mute" -> "KEY_MUTE"
            "vol_up" -> "KEY_VOLUP"
            "vol_down" -> "KEY_VOLDOWN"
            "ch_up" -> "KEY_CHUP"
            "ch_down" -> "KEY_CHDOWN"
            "source" -> "KEY_SOURCE"
            "menu" -> "KEY_MENU"
            "home" -> "KEY_HOME"
            "up" -> "KEY_UP"
            "down" -> "KEY_DOWN"
            "left" -> "KEY_LEFT"
            "right" -> "KEY_RIGHT"
            "ok" -> "KEY_ENTER"
            "back" -> "KEY_RETURN"
            "exit" -> "KEY_EXIT"
            "info" -> "KEY_INFO"
            "guide" -> "KEY_GUIDE"
            "prev_ch" -> "KEY_PRECH"
            "play", "play_pause" -> "KEY_PLAY"
            "pause" -> "KEY_PAUSE"
            "stop" -> "KEY_STOP"
            "rewind" -> "KEY_REWIND"
            "fast_forward" -> "KEY_FF"
            "red" -> "KEY_RED"
            "green" -> "KEY_GREEN"
            "yellow" -> "KEY_YELLOW"
            "blue" -> "KEY_BLUE"
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9" -> "KEY_$action"
            else -> return false to "Unsupported Samsung Wi-Fi key '$action'"
        }
        val payload = JSONObject()
            .put("method", "ms.remote.control")
            .put(
                "params",
                JSONObject()
                    .put("Cmd", "Click")
                    .put("DataOfCmd", keyCode)
                    .put("Option", "false")
                    .put("TypeOfRemote", "SendRemoteKey")
            )
        val ok = ws.send(payload.toString())
        val msg = if (ok) "Sent $keyCode to ${tv.name} over Wi-Fi!" else "Failed sending $keyCode to ${tv.name}"
        _tvStatusNote.value = msg
        return ok to msg
    }

    private suspend fun connectLgWebOs(ip: String, name: String, port: Int): Pair<Boolean, String> {
        val clientKey = prefs.getString("lg_client_key_$ip", "").orEmpty()
        val result = CompletableDeferred<Pair<Boolean, String>>()
        val req = Request.Builder().url("ws://$ip:$port").build()
        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeWs = webSocket
                val registerPayload = buildLgRegisterJson(clientKey)
                webSocket.send(registerPayload.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    val type = json.optString("type")
                    val payload = json.optJSONObject("payload")
                    if (type == "registered") {
                        val newKey = payload?.optString("client-key", "").orEmpty()
                        if (newKey.isNotBlank()) {
                            prefs.edit().putString("lg_client_key_$ip", newKey).apply()
                        }
                        val tv = ConnectedSmartTv(name, ip, port, SmartTvBrandType.LG_WEBOS)
                        _connectedTv.value = tv
                        val msg = "Paired & connected to LG TV ($ip) over Wi-Fi!"
                        _tvStatusNote.value = msg
                        requestLgPointerSocket(webSocket)
                        if (!result.isCompleted) result.complete(true to msg)
                    } else if (type == "response" && payload?.has("socketPath") == true) {
                        val socketPath = payload.optString("socketPath")
                        if (socketPath.isNotBlank()) {
                            connectLgPointerSocket(socketPath)
                        }
                    }
                } catch (_: Exception) {
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = "LG webOS ($ip:$port) connection failed: ${t.localizedMessage ?: "Refused"}"
                _tvStatusNote.value = msg
                if (!result.isCompleted) result.complete(false to msg)
                if (activeWs === webSocket) {
                    activeWs = null
                    _connectedTv.value = null
                }
            }
        })

        return withTimeoutOrNull(4500L) { result.await() } ?: run {
            ws.cancel()
            false to "Accept pairing prompt on your LG TV screen ($ip), then try Connect again."
        }
    }

    private fun requestLgPointerSocket(ws: WebSocket) {
        val req = JSONObject()
            .put("id", "ptr_${msgIdGen.getAndIncrement()}")
            .put("type", "request")
            .put("uri", "ssap://com.webos.service.networkinput/getPointerInputSocket")
        ws.send(req.toString())
    }

    private fun connectLgPointerSocket(socketPath: String) {
        scope.launch {
            try {
                lgPointerWs?.close(1000, "Refresh")
                val req = Request.Builder().url(socketPath).build()
                lgPointerWs = wsClient.newWebSocket(req, object : WebSocketListener() {})
            } catch (_: Exception) {
            }
        }
    }

    private fun sendLgKey(tv: ConnectedSmartTv, action: String): Pair<Boolean, String> {
        val ws = activeWs ?: return false to "LG TV disconnected."
        val pointerBtn = when (action.lowercase()) {
            "up" -> "UP"
            "down" -> "DOWN"
            "left" -> "LEFT"
            "right" -> "RIGHT"
            "ok" -> "ENTER"
            "back" -> "BACK"
            "exit" -> "EXIT"
            "home" -> "HOME"
            "menu" -> "MENU"
            else -> null
        }
        if (pointerBtn != null && lgPointerWs != null) {
            val ok = lgPointerWs?.send("type:button\nname:$pointerBtn\n\n") == true
            val msg = if (ok) "Sent $pointerBtn to ${tv.name} over Wi-Fi!" else "Failed sending $pointerBtn"
            _tvStatusNote.value = msg
            return ok to msg
        }

        val uri = when (action.lowercase()) {
            "vol_up" -> "ssap://audio/volumeUp"
            "vol_down" -> "ssap://audio/volumeDown"
            "mute" -> "ssap://audio/setMute"
            "ch_up" -> "ssap://tv/channelUp"
            "ch_down" -> "ssap://tv/channelDown"
            "play", "play_pause" -> "ssap://media.controls/play"
            "pause" -> "ssap://media.controls/pause"
            "stop" -> "ssap://media.controls/stop"
            "rewind" -> "ssap://media.controls/rewind"
            "fast_forward" -> "ssap://media.controls/fastForward"
            "power" -> "ssap://system/turnOff"
            "home" -> "ssap://com.webos.applicationManager/launch"
            else -> return false to "Key '$action' needs LG pointer socket (re-accept prompt on TV)."
        }
        val body = JSONObject()
            .put("id", "cmd_${msgIdGen.getAndIncrement()}")
            .put("type", "request")
            .put("uri", uri)
        if (action.equals("home", ignoreCase = true)) {
            body.put("payload", JSONObject().put("id", "com.webos.app.home"))
        } else if (action.equals("mute", ignoreCase = true)) {
            body.put("payload", JSONObject().put("mute", true))
        }
        val ok = ws.send(body.toString())
        val msg = if (ok) "Sent $action to ${tv.name} over Wi-Fi!" else "Failed sending $action"
        _tvStatusNote.value = msg
        return ok to msg
    }

    private fun buildLgRegisterJson(clientKey: String): JSONObject {
        val manifest = JSONObject()
            .put("manifestVersion", 1)
            .put(
                "permissions",
                JSONArray(
                    listOf(
                        "LAUNCH",
                        "CONTROL_AUDIO",
                        "CONTROL_INPUT_MEDIA_PLAYBACK",
                        "CONTROL_POWER",
                        "CONTROL_DISPLAY",
                        "CONTROL_INPUT_TV",
                        "CONTROL_MOUSE_AND_KEYBOARD"
                    )
                )
            )
        val payload = JSONObject()
            .put("pairingType", "PROMPT")
            .put("manifest", manifest)
        if (clientKey.isNotBlank()) {
            payload.put("client-key", clientKey)
        }
        return JSONObject()
            .put("id", "reg_${msgIdGen.getAndIncrement()}")
            .put("type", "register")
            .put("payload", payload)
    }

    companion object {
        private const val PREFS_NAME = "myra_smart_tv_wifi_prefs"
    }
}
