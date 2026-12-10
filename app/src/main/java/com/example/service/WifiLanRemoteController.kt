package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class WifiLinkState {
    DISCONNECTED,
    LISTENING_RECEIVER,
    CONNECTING,
    CONNECTED_CONTROLLER,
    CONNECTED_RECEIVER,
    CONNECTED_CAST_TV,
    CONNECTED_SMART_TV
}

data class WifiDiscoveredDevice(
    val id: String,
    val name: String,
    val hostAddress: String,
    val port: Int,
    val kindLabel: String,
    val category: String, // "myra_peer", "cast_tv", "android_tv", "pc_web", "other"
    val protocolTag: String,
    val isMyraPeer: Boolean = false,
    val supportsCastDial: Boolean = false
)

class WifiLanRemoteController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(2000, TimeUnit.MILLISECONDS)
            .build()
    }

    private val _linkState = MutableStateFlow(WifiLinkState.DISCONNECTED)
    val linkState: StateFlow<WifiLinkState> = _linkState.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<WifiDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<WifiDiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _connectedDevice = MutableStateFlow<WifiDiscoveredDevice?>(null)
    val connectedDevice: StateFlow<WifiDiscoveredDevice?> = _connectedDevice.asStateFlow()

    private val _statusNote = MutableStateFlow<String?>(null)
    val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

    private val _lastRemoteActivity = MutableStateFlow<String?>(null)
    val lastRemoteActivity: StateFlow<String?> = _lastRemoteActivity.asStateFlow()

    private val _localWifiIp = MutableStateFlow<String?>(null)
    val localWifiIp: StateFlow<String?> = _localWifiIp.asStateFlow()

    private val _isOnWifi = MutableStateFlow(false)
    val isOnWifi: StateFlow<Boolean> = _isOnWifi.asStateFlow()

    private val _remoteScreenBitmap = MutableStateFlow<Bitmap?>(null)
    val remoteScreenBitmap: StateFlow<Bitmap?> = _remoteScreenBitmap.asStateFlow()

    private val _remoteScreenUpdatedAtMs = MutableStateFlow(0L)
    val remoteScreenUpdatedAtMs: StateFlow<Long> = _remoteScreenUpdatedAtMs.asStateFlow()

    private val _isScreenMirrorActive = MutableStateFlow(false)
    val isScreenMirrorActive: StateFlow<Boolean> = _isScreenMirrorActive.asStateFlow()

    private val smartTvClient = SmartTvWifiClient(appContext)
    val connectedSmartTv: StateFlow<ConnectedSmartTv?> = smartTvClient.connectedTv

    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var writer: BufferedWriter? = null
    private var ioJob: Job? = null
    private var scanJob: Job? = null
    private var screenPollJob: Job? = null
    private var screenUnavailableReported = false
    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private val activeDiscoveryListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val resolveMutex = Mutex()
    private val deviceListMutex = Mutex()

    fun refreshNetworkInfo(): String? {
        val cm = connectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        var localIp: String? = null

        if (onWifi && activeNetwork != null) {
            val linkProps = cm.getLinkProperties(activeNetwork)
            localIp = linkProps?.linkAddresses
                ?.mapNotNull { it.address as? Inet4Address }
                ?.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress
        }

        _isOnWifi.value = onWifi && !localIp.isNullOrBlank()
        _localWifiIp.value = localIp
        if (!onWifi && _linkState.value == WifiLinkState.DISCONNECTED) {
            _statusNote.value = "Connect to Wi-Fi to discover and control devices on the same Wi-Fi."
        } else if (_statusNote.value == null && !localIp.isNullOrBlank()) {
            _statusNote.value = "Wi-Fi ready ($localIp). Tap Scan Wi-Fi or Start Receiver."
        }
        return localIp
    }

    fun startWifiReceiver() {
        val localIp = refreshNetworkInfo()
        if (!_isOnWifi.value || localIp.isNullOrBlank()) {
            _statusNote.value = "Connect to Wi-Fi first before starting Wi-Fi Receiver mode."
            return
        }
        disconnect()
        _linkState.value = WifiLinkState.LISTENING_RECEIVER

        ioJob = scope.launch {
            try {
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(0))
                }
                serverSocket = server
                val boundPort = server.localPort
                registerNsdReceiver(boundPort)
                _statusNote.value = "Wi-Fi Receiver active on $localIp:$boundPort — waiting for controller..."

                val client = server.accept()
                try {
                    server.close()
                } catch (_: Exception) {
                }
                serverSocket = null
                unregisterNsdReceiver()
                attachTcpSocket(
                    socket = client,
                    asReceiver = true,
                    deviceInfo = WifiDiscoveredDevice(
                        id = "peer_${client.inetAddress.hostAddress}",
                        name = client.inetAddress.canonicalHostName?.takeIf { it.isNotBlank() }
                            ?: "Wi-Fi Controller (${client.inetAddress.hostAddress})",
                        hostAddress = client.inetAddress.hostAddress.orEmpty(),
                        port = client.port,
                        kindLabel = "MYRA Wi-Fi Peer",
                        category = "myra_peer",
                        protocolTag = "TCP",
                        isMyraPeer = true
                    )
                )
            } catch (e: Exception) {
                if (_linkState.value == WifiLinkState.LISTENING_RECEIVER) {
                    _linkState.value = WifiLinkState.DISCONNECTED
                    _statusNote.value = "Wi-Fi Receiver stopped: ${e.localizedMessage ?: "Closed"}"
                }
                unregisterNsdReceiver()
            }
        }
    }

    fun scanWifiDevices() {
        val localIp = refreshNetworkInfo()
        if (!_isOnWifi.value || localIp.isNullOrBlank()) {
            _statusNote.value = "Connect to a Wi-Fi network first to scan same-Wi-Fi devices."
            return
        }
        if (_isScanning.value) {
            stopWifiScan()
            return
        }

        scanJob?.cancel()
        _isScanning.value = true
        _statusNote.value = "Scanning same Wi-Fi ($localIp) for MYRA devices, Smart TVs & PCs..."

        scanJob = scope.launch {
            acquireMulticastLock()
            try {
                deviceListMutex.withLock {
                    _discoveredDevices.value = emptyList()
                }
                startNsdBrowsers()

                val prefix = localIp.substringBeforeLast('.', "")
                if (prefix.isNotBlank()) {
                    val selfOctet = localIp.substringAfterLast('.').toIntOrNull() ?: -1
                    val candidateOctets = (1..254).filter { it != selfOctet }
                    candidateOctets.chunked(64).forEach { batch ->
                        if (!isActive) return@forEach
                        coroutineScope {
                            batch.map { octet ->
                                async(Dispatchers.IO) {
                                    val ip = "$prefix.$octet"
                                    probeHostOnLan(ip)
                                }
                            }.awaitAll()
                        }
                    }
                }

                // Keep mDNS active briefly so late-arriving announcements settle
                delay(1800L)
            } catch (e: Exception) {
                Log.w(TAG, "Wi-Fi scan warning: ${e.message}")
            } finally {
                stopNsdBrowsers()
                releaseMulticastLock()
                _isScanning.value = false
                val count = _discoveredDevices.value.size
                _statusNote.value = if (count > 0) {
                    "Found $count device${if (count == 1) "" else "s"} on your Wi-Fi network."
                } else {
                    "No controllable devices found on this Wi-Fi. Open MYRA -> 'Wi-Fi Receiver' on another phone or turn on your Smart TV."
                }
            }
        }
    }

    fun stopWifiScan() {
        scanJob?.cancel()
        scanJob = null
        stopNsdBrowsers()
        releaseMulticastLock()
        _isScanning.value = false
    }

    fun connectToDevice(device: WifiDiscoveredDevice) {
        stopWifiScan()
        if (device.isMyraPeer) {
            disconnect()
            _linkState.value = WifiLinkState.CONNECTING
            _statusNote.value = "Connecting to ${device.name} (${device.hostAddress}:${device.port})..."
            ioJob = scope.launch {
                try {
                    val socket = Socket()
                    socket.connect(InetSocketAddress(device.hostAddress, device.port), 4000)
                    attachTcpSocket(socket, asReceiver = false, deviceInfo = device)
                } catch (e: Exception) {
                    _linkState.value = WifiLinkState.DISCONNECTED
                    _connectedDevice.value = null
                    _statusNote.value = "Could not connect to ${device.name}: ${e.localizedMessage ?: "Ensure Wi-Fi Receiver is active on target device."}"
                }
            }
            return
        }

        if (device.category == "samsung_tv" || device.category == "lg_tv") {
            disconnect()
            _linkState.value = WifiLinkState.CONNECTING
            _statusNote.value = "Connecting to ${device.name} (${device.hostAddress}:${device.port})..."
            val brand = if (device.category == "samsung_tv") SmartTvBrandType.SAMSUNG_TIZEN else SmartTvBrandType.LG_WEBOS
            scope.launch {
                val (ok, msg) = smartTvClient.connectSmartTv(device.hostAddress, device.name, brand, device.port)
                if (ok) {
                    _connectedDevice.value = device
                    _linkState.value = WifiLinkState.CONNECTED_SMART_TV
                } else {
                    _connectedDevice.value = null
                    _linkState.value = WifiLinkState.DISCONNECTED
                }
                _statusNote.value = msg
            }
            return
        }

        if (device.supportsCastDial) {
            disconnect()
            _linkState.value = WifiLinkState.CONNECTING
            _statusNote.value = "Linking with ${device.name} over Wi-Fi..."
            scope.launch {
                val reachable = checkHttpPortReachable(device.hostAddress, device.port, "/setup/eureka_info") ||
                    checkTcpPortOpen(device.hostAddress, device.port, 1200)
                if (reachable) {
                    _connectedDevice.value = device
                    _linkState.value = WifiLinkState.CONNECTED_CAST_TV
                    _statusNote.value = "Linked to ${device.name} (${device.hostAddress}). YouTube & Cast TV controls ready."
                } else {
                    _connectedDevice.value = null
                    _linkState.value = WifiLinkState.DISCONNECTED
                    _statusNote.value = "${device.name} did not respond on Wi-Fi port ${device.port}."
                }
            }
            return
        }

        scope.launch {
            val reachable = checkTcpPortOpen(device.hostAddress, device.port, 1200)
            if (reachable) {
                if (device.category == "pc_web") {
                    _connectedDevice.value = device
                    _statusNote.value = "Verified ${device.name} at ${device.hostAddress}:${device.port}. Opening web interface or use Bluetooth HID for full mouse/keyboard."
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://${device.hostAddress}:${device.port}")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        appContext.startActivity(intent)
                    } catch (_: Exception) {
                    }
                } else {
                    _connectedDevice.value = device
                    _statusNote.value = "${device.name} (${device.hostAddress}) is online on your Wi-Fi. For full screen/app control, run MYRA 'Wi-Fi Receiver' or pair via Bluetooth Remote."
                }
            } else {
                _statusNote.value = "${device.name} is no longer reachable on ${device.hostAddress}:${device.port}."
            }
        }
    }

    fun connectSmartTvManual(ipAddress: String, brandType: SmartTvBrandType) {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) {
            _statusNote.value = "Enter your Smart TV's Wi-Fi IP address first."
            return
        }
        val port = when (brandType) {
            SmartTvBrandType.SAMSUNG_TIZEN -> 8001
            SmartTvBrandType.LG_WEBOS -> 3000
            SmartTvBrandType.CAST_ANDROID_TV -> 8008
        }
        val dev = WifiDiscoveredDevice(
            id = "manual_${brandType.name}_$cleanIp",
            name = "${brandType.label} ($cleanIp)",
            hostAddress = cleanIp,
            port = port,
            kindLabel = brandType.label,
            category = when (brandType) {
                SmartTvBrandType.SAMSUNG_TIZEN -> "samsung_tv"
                SmartTvBrandType.LG_WEBOS -> "lg_tv"
                SmartTvBrandType.CAST_ANDROID_TV -> "cast_tv"
            },
            protocolTag = "Wi-Fi TV",
            supportsCastDial = brandType == SmartTvBrandType.CAST_ANDROID_TV
        )
        disconnect()
        _linkState.value = WifiLinkState.CONNECTING
        _statusNote.value = "Connecting to ${dev.name}..."
        scope.launch {
            val (ok, msg) = smartTvClient.connectSmartTv(cleanIp, dev.name, brandType, port)
            if (ok) {
                _connectedDevice.value = dev
                _linkState.value = if (brandType == SmartTvBrandType.CAST_ANDROID_TV) {
                    WifiLinkState.CONNECTED_CAST_TV
                } else {
                    WifiLinkState.CONNECTED_SMART_TV
                }
            } else if (brandType == SmartTvBrandType.SAMSUNG_TIZEN) {
                // Retry Samsung encrypted WSS port 8002 automatically
                val (okWss, msgWss) = smartTvClient.connectSmartTv(cleanIp, dev.name, brandType, 8002)
                if (okWss) {
                    _connectedDevice.value = dev.copy(port = 8002)
                    _linkState.value = WifiLinkState.CONNECTED_SMART_TV
                    _statusNote.value = msgWss
                    return@launch
                }
                _connectedDevice.value = null
                _linkState.value = WifiLinkState.DISCONNECTED
                _statusNote.value = msgWss
                return@launch
            } else {
                _connectedDevice.value = null
                _linkState.value = WifiLinkState.DISCONNECTED
            }
            _statusNote.value = msg
        }
    }

    fun sendSmartTvKey(action: String): Pair<Boolean, String> {
        if (_linkState.value != WifiLinkState.CONNECTED_SMART_TV) {
            return false to "No Wi-Fi Smart TV connected."
        }
        val res = smartTvClient.sendRemoteKey(action)
        _statusNote.value = res.second
        return res
    }

    fun disconnect() {
        smartTvClient.disconnect()
        screenPollJob?.cancel()
        screenPollJob = null
        _isScreenMirrorActive.value = false
        _remoteScreenBitmap.value = null
        _remoteScreenUpdatedAtMs.value = 0L
        screenUnavailableReported = false
        ioJob?.cancel()
        ioJob = null

        val oldWriter = writer
        val oldSocket = activeSocket
        val oldServer = serverSocket
        writer = null
        activeSocket = null
        serverSocket = null

        _connectedDevice.value = null
        _linkState.value = WifiLinkState.DISCONNECTED

        scope.launch(Dispatchers.IO) {
            unregisterNsdReceiver()
            try { oldWriter?.close() } catch (_: Exception) {}
            try { oldSocket?.close() } catch (_: Exception) {}
            try { oldServer?.close() } catch (_: Exception) {}
        }
    }

    fun setScreenMirrorEnabled(enabled: Boolean, intervalMs: Long = 3500L) {
        screenPollJob?.cancel()
        screenPollJob = null
        if (!enabled || _linkState.value != WifiLinkState.CONNECTED_CONTROLLER) {
            _isScreenMirrorActive.value = false
            return
        }
        screenUnavailableReported = false
        _isScreenMirrorActive.value = true
        screenPollJob = scope.launch {
            while (isActive && _linkState.value == WifiLinkState.CONNECTED_CONTROLLER) {
                requestRemoteScreenshotOnce(silent = true)
                delay(intervalMs.coerceIn(1500L, 10000L))
            }
            _isScreenMirrorActive.value = false
        }
    }

    fun requestRemoteScreenshotOnce(silent: Boolean = false): Boolean {
        if (_linkState.value != WifiLinkState.CONNECTED_CONTROLLER) {
            if (!silent) {
                _statusNote.value = "Connect to a MYRA Wi-Fi Phone first to preview its screen."
            }
            return false
        }
        val payload = JSONObject()
            .put("type", "screen_capture_req")
            .put("maxWidth", 420)
            .put("quality", 52)
        return sendPacket(payload, "Refreshing connected device screen...", updateStatus = !silent)
    }

    fun sendRemoteTapRatio(xRatio: Float, yRatio: Float): Boolean {
        val payload = JSONObject()
            .put("type", "tap_xy")
            .put("x", xRatio.coerceIn(0.02f, 0.98f).toDouble())
            .put("y", yRatio.coerceIn(0.02f, 0.98f).toDouble())
        return sendPacket(payload, "Tapped connected phone screen")
    }

    fun sendFlashlight(enabled: Boolean): Boolean {
        val payload = JSONObject()
            .put("type", "flashlight")
            .put("value", if (enabled) "on" else "off")
        return sendPacket(payload, if (enabled) "Sent Flashlight ON over Wi-Fi" else "Sent Flashlight OFF over Wi-Fi")
    }

    fun sendOpenApp(appName: String): Boolean {
        if (_linkState.value == WifiLinkState.CONNECTED_CAST_TV) {
            if (appName.equals("youtube", ignoreCase = true)) {
                return launchCastYouTube("")
            }
            _statusNote.value = "${_connectedDevice.value?.name ?: "Cast TV"} supports YouTube over Wi-Fi Cast; connect MYRA Peer or Bluetooth Remote for $appName."
            return false
        }
        val payload = JSONObject()
            .put("type", "open_app")
            .put("target", appName.trim())
        return sendPacket(payload, "Opening $appName on Wi-Fi device")
    }

    fun sendPlayYouTube(query: String): Boolean {
        if (_linkState.value == WifiLinkState.CONNECTED_CAST_TV) {
            return launchCastYouTube(query)
        }
        val payload = JSONObject()
            .put("type", "youtube")
            .put("target", query.trim())
        return sendPacket(payload, "Playing on Wi-Fi device YouTube")
    }

    fun sendPlaceCall(target: String): Boolean {
        val payload = JSONObject()
            .put("type", "call")
            .put("target", target.trim())
        return sendPacket(payload, "Starting call on Wi-Fi device")
    }

    fun sendRemoteMediaAction(action: String): Boolean {
        val payload = JSONObject()
            .put("type", "media_key")
            .put("target", action)
        return sendPacket(payload, "Sent $action over Wi-Fi")
    }

    fun sendNavAction(action: String): Boolean {
        val payload = JSONObject()
            .put("type", "nav")
            .put("target", action)
        return sendPacket(payload, "Sent $action navigation over Wi-Fi")
    }

    fun sendTypeText(text: String): Boolean {
        if (text.isBlank()) return false
        val payload = JSONObject()
            .put("type", "text_input")
            .put("target", text)
        return sendPacket(payload, "Sent text over Wi-Fi")
    }

    fun sendSpeakText(text: String): Boolean {
        if (text.isBlank()) return false
        val payload = JSONObject()
            .put("type", "speak")
            .put("target", text.trim())
        return sendPacket(payload, "Speaking on Wi-Fi device")
    }

    fun sendIrCommand(
        categoryName: String,
        brandId: String,
        action: String,
        codeSet: Int = 1
    ): Boolean {
        val payload = JSONObject()
            .put("type", "ir_command")
            .put("category", categoryName)
            .put("brand", brandId)
            .put("action", action)
            .put("codeSet", codeSet)
        return sendPacket(payload, "Sent IR '$action' ($brandId) over Wi-Fi")
    }

    fun sendAcIrCommand(
        brandId: String,
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        codeSet: Int = 1,
        turbo: Boolean = false,
        sleep: Boolean = false,
        eco: Boolean = false,
        lightDisplay: Boolean = true,
        timerHours: Int = 0
    ): Boolean {
        val payload = JSONObject()
            .put("type", "ir_ac")
            .put("brand", brandId)
            .put("power", powerOn)
            .put("temp", tempC)
            .put("mode", mode)
            .put("fan", fanSpeed)
            .put("swing", swing)
            .put("codeSet", codeSet)
            .put("turbo", turbo)
            .put("sleep", sleep)
            .put("eco", eco)
            .put("light", lightDisplay)
            .put("timer", timerHours)
        return sendPacket(payload, "Sent AC IR ($tempC°C $mode) over Wi-Fi")
    }

    fun sendCustomIrHex(addressHex: String, commandHex: String, frequencyHz: Int = 38000): Boolean {
        val payload = JSONObject()
            .put("type", "ir_custom")
            .put("address", addressHex)
            .put("command", commandHex)
            .put("freq", frequencyHz)
        return sendPacket(payload, "Sent Custom IR ($addressHex:$commandHex) over Wi-Fi")
    }

    fun sendRawIrPattern(frequencyHz: Int, patternCsv: String, label: String): Boolean {
        val payload = JSONObject()
            .put("type", "ir_raw")
            .put("freq", frequencyHz)
            .put("pattern", patternCsv)
            .put("label", label)
        return sendPacket(payload, "Sent Raw IR ($label) over Wi-Fi")
    }

    private fun launchCastYouTube(query: String): Boolean {
        val dev = _connectedDevice.value ?: return false
        if (!dev.supportsCastDial) {
            _statusNote.value = "Connected device doesn't advertise Cast DIAL launch."
            return false
        }
        scope.launch {
            try {
                val url = "http://${dev.hostAddress}:${dev.port}/apps/YouTube"
                val postData = if (query.isNotBlank()) {
                    "v=${URLEncoder.encode(query.trim(), "UTF-8")}"
                } else {
                    ""
                }
                val body = postData.toRequestBody("application/x-www-form-urlencoded".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .post(body)
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful || resp.code in 200..299) {
                        _statusNote.value = "Launched YouTube on ${dev.name} over Wi-Fi!"
                    } else {
                        _statusNote.value = "${dev.name} returned HTTP ${resp.code} for YouTube DIAL launch (some newer TVs require Google Home / Cast app)."
                    }
                }
            } catch (e: Exception) {
                _statusNote.value = "Cast launch failed on ${dev.name}: ${e.localizedMessage ?: "Refused"}"
            }
        }
        return true
    }

    private fun sendPacket(json: JSONObject, successNote: String, updateStatus: Boolean = true): Boolean {
        val state = _linkState.value
        if (state == WifiLinkState.CONNECTED_CAST_TV) {
            _statusNote.value = "${_connectedDevice.value?.name ?: "Cast TV"} only supports YouTube DIAL launch over Wi-Fi; use Bluetooth Remote HID for full D-pad & media."
            return false
        }
        val activeWriter = writer
        if (activeWriter == null || activeSocket?.isConnected != true) {
            if (updateStatus) {
                _statusNote.value = "Connect to a MYRA Wi-Fi Peer device first."
            }
            return false
        }
        scope.launch {
            try {
                synchronized(this@WifiLanRemoteController) {
                    activeWriter.write(json.toString())
                    activeWriter.newLine()
                    activeWriter.flush()
                }
                if (updateStatus) {
                    _statusNote.value = successNote
                }
            } catch (e: Exception) {
                _statusNote.value = "Wi-Fi send failed: ${e.localizedMessage ?: "Disconnected"}"
                disconnect()
            }
        }
        return true
    }

    private suspend fun attachTcpSocket(
        socket: Socket,
        asReceiver: Boolean,
        deviceInfo: WifiDiscoveredDevice
    ) {
        activeSocket = socket
        _connectedDevice.value = deviceInfo
        _linkState.value = if (asReceiver) WifiLinkState.CONNECTED_RECEIVER else WifiLinkState.CONNECTED_CONTROLLER
        _statusNote.value = if (asReceiver) {
            "Wi-Fi Receiver linked with ${deviceInfo.name}"
        } else {
            "Connected to ${deviceInfo.name} over Wi-Fi!"
        }

        val outWriter = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
        writer = outWriter
        val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))

        try {
            while (scope.isActive && socket.isConnected && !socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val msgJson = JSONObject(line)
                when (msgJson.optString("type")) {
                    "ack" -> {
                        val ackMsg = msgJson.optString("message", "")
                        if (ackMsg.isNotBlank()) {
                            _lastRemoteActivity.value = "${deviceInfo.name}: $ackMsg"
                            _statusNote.value = "${deviceInfo.name}: $ackMsg"
                        }
                    }
                    "screen_frame" -> {
                        val b64 = msgJson.optString("data", "")
                        if (b64.isNotBlank()) {
                            try {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bmp != null) {
                                    screenUnavailableReported = false
                                    _remoteScreenBitmap.value = bmp
                                    _remoteScreenUpdatedAtMs.value = msgJson.optLong("ts", System.currentTimeMillis())
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed decoding Wi-Fi screen frame", e)
                            }
                        }
                    }
                    "screen_unavailable" -> {
                        val msg = msgJson.optString(
                            "message",
                            "Enable MYRA Accessibility Service or Screen Share on ${deviceInfo.name} to view live screenshots."
                        )
                        if (!screenUnavailableReported) {
                            screenUnavailableReported = true
                            _statusNote.value = msg
                        }
                    }
                    "screen_capture_req" -> {
                        val maxW = msgJson.optInt("maxWidth", 420).coerceIn(200, 640)
                        val q = msgJson.optInt("quality", 52).coerceIn(25, 80)
                        scope.launch {
                            val b64 = MyraAccessibilityService.captureRemoteScreenJpegBase64(maxWidth = maxW, quality = q)
                            val reply = if (!b64.isNullOrBlank()) {
                                JSONObject()
                                    .put("type", "screen_frame")
                                    .put("data", b64)
                                    .put("ts", System.currentTimeMillis())
                            } else {
                                JSONObject()
                                    .put("type", "screen_unavailable")
                                    .put(
                                        "message",
                                        "Enable MYRA Accessibility Service (Android 11+) or Screen Share on connected phone to view live screenshots."
                                    )
                            }
                            try {
                                synchronized(this@WifiLanRemoteController) {
                                    outWriter.write(reply.toString())
                                    outWriter.newLine()
                                    outWriter.flush()
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }
                    else -> {
                        val replyText = executeIncomingCommand(msgJson, deviceInfo.name)
                        val ack = JSONObject()
                            .put("type", "ack")
                            .put("message", replyText)
                        synchronized(this@WifiLanRemoteController) {
                            outWriter.write(ack.toString())
                            outWriter.newLine()
                            outWriter.flush()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Wi-Fi peer socket closed: ${e.message}")
        } finally {
            disconnect()
            _statusNote.value = "Wi-Fi link with ${deviceInfo.name} disconnected."
        }
    }

    private suspend fun executeIncomingCommand(cmd: JSONObject, peerName: String): String {
        val systemControl = SystemControlEngine(appContext)
        val type = cmd.optString("type")
        val target = cmd.optString("target")
        val value = cmd.optString("value")

        val resultMsg = when (type) {
            "flashlight" -> {
                val on = value.equals("on", ignoreCase = true) || value == "true"
                val ok = systemControl.setFlashlightEnabled(on)
                if (ok) {
                    if (on) "Flashlight turned ON" else "Flashlight turned OFF"
                } else {
                    "Could not toggle flashlight"
                }
            }
            "youtube" -> {
                if (target.isBlank()) {
                    if (systemControl.launchAppByNameOrPackage("youtube")) "Opened YouTube" else "YouTube not found"
                } else {
                    systemControl.automateYouTubeSearchScrollAndPlay(
                        query = target,
                        scrollDownSteps = 1,
                        autoPlay = true
                    )
                }
            }
            "call" -> {
                if (target.isBlank()) {
                    if (systemControl.launchAppByNameOrPackage("phone")) "Opened Phone Dialer" else "Could not open Dialer"
                } else {
                    systemControl.placePhoneCall(target)
                }
            }
            "open_app" -> {
                if (systemControl.launchAppByNameOrPackage(target)) {
                    "Opened $target"
                } else {
                    "Could not find $target"
                }
            }
            "media_key" -> executeLocalMediaAction(target)
            "nav" -> executeLocalNavAction(target)
            "text_input" -> {
                if (MyraAccessibilityService.performTextInput(target)) {
                    "Typed text"
                } else {
                    "Focus an input field & enable Accessibility Service"
                }
            }
            "speak" -> {
                speakOnThisPhone(target)
                "Spoke message on this phone"
            }
            "tap_xy" -> {
                val rx = cmd.optDouble("x", 0.5).toFloat()
                val ry = cmd.optDouble("y", 0.5).toFloat()
                if (MyraAccessibilityService.tapNormalized(rx, ry)) {
                    "Tapped screen"
                } else {
                    "Enable MYRA Accessibility Service on receiver phone to tap screen"
                }
            }
            "ir_command" -> {
                val catName = cmd.optString("category", "TV")
                val brand = cmd.optString("brand", "universal_tv")
                val action = cmd.optString("action", "power")
                val codeSet = cmd.optInt("codeSet", 1)
                val cat = IrApplianceCategory.entries.firstOrNull { it.name == catName } ?: IrApplianceCategory.TV
                val ir = IrRemoteEngine.getInstance(appContext)
                if (ir.hasIrEmitter()) {
                    ir.sendButtonCommand(cat, brand, action, codeSet = codeSet, allowRelay = false).message
                } else {
                    "This Wi-Fi receiver phone also has no physical IR Blaster LED."
                }
            }
            "ir_ac" -> {
                val brand = cmd.optString("brand", "gree_walton")
                val powerOn = cmd.optBoolean("power", true)
                val temp = cmd.optInt("temp", 24)
                val mode = cmd.optString("mode", "Cool")
                val fan = cmd.optString("fan", "Auto")
                val swing = cmd.optBoolean("swing", false)
                val codeSet = cmd.optInt("codeSet", 1)
                val turbo = cmd.optBoolean("turbo", false)
                val sleep = cmd.optBoolean("sleep", false)
                val eco = cmd.optBoolean("eco", false)
                val light = cmd.optBoolean("light", true)
                val timer = cmd.optInt("timer", 0)
                val ir = IrRemoteEngine.getInstance(appContext)
                if (ir.hasIrEmitter()) {
                    ir.sendAcState(
                        brandId = brand,
                        powerOn = powerOn,
                        tempC = temp,
                        mode = mode,
                        fanSpeed = fan,
                        swing = swing,
                        codeSet = codeSet,
                        turbo = turbo,
                        sleep = sleep,
                        eco = eco,
                        lightDisplay = light,
                        timerHours = timer,
                        allowRelay = false
                    ).message
                } else {
                    "This Wi-Fi receiver phone also has no physical IR Blaster LED."
                }
            }
            "ir_custom" -> {
                val addr = cmd.optString("address", "00FF")
                val command = cmd.optString("command", "12ED")
                val freq = cmd.optInt("freq", 38000)
                val ir = IrRemoteEngine.getInstance(appContext)
                if (ir.hasIrEmitter()) {
                    ir.sendCustomNecHex(addr, command, freq, allowRelay = false).message
                } else {
                    "This Wi-Fi receiver phone also has no physical IR Blaster LED."
                }
            }
            "ir_raw" -> {
                val freq = cmd.optInt("freq", 38000)
                val patternCsv = cmd.optString("pattern", "")
                val label = cmd.optString("label", "Raw IR")
                val ir = IrRemoteEngine.getInstance(appContext)
                if (ir.hasIrEmitter()) {
                    val arr = ir.parseRawTiming(patternCsv)
                    if (arr != null) ir.transmitPattern(freq, arr, label).message
                    else "Invalid raw IR pattern received"
                } else {
                    "This Wi-Fi receiver phone also has no physical IR Blaster LED."
                }
            }
            else -> "Unknown Wi-Fi command '$type'"
        }

        _lastRemoteActivity.value = "Wi-Fi ($peerName): $resultMsg"
        _statusNote.value = "Wi-Fi ($peerName): $resultMsg"
        return resultMsg
    }

    private fun executeLocalMediaAction(action: String): String {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Audio service unavailable"
        return when (action.lowercase(Locale.ROOT)) {
            "vol_up" -> {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "Volume Up"
            }
            "vol_down" -> {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "Volume Down"
            }
            "mute" -> {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                "Toggled Mute"
            }
            "play_pause" -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                "Toggled Play/Pause"
            }
            "next" -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                "Next Track"
            }
            "prev" -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "Previous Track"
            }
            "stop" -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_STOP)
                "Stopped Media"
            }
            else -> "Unknown media action: $action"
        }
    }

    private fun executeLocalNavAction(action: String): String {
        val ok = when (action.lowercase(Locale.ROOT)) {
            "home" -> MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "back" -> MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "menu" -> MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            "power" -> MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            "up", "page_up" -> MyraAccessibilityService.swipeDirection("down")
            "down", "page_down" -> MyraAccessibilityService.swipeDirection("up")
            "left" -> MyraAccessibilityService.swipeDirection("right")
            "right" -> MyraAccessibilityService.swipeDirection("left")
            "ok" -> MyraAccessibilityService.tapCenter()
            else -> false
        }
        return if (ok) {
            "Executed $action"
        } else {
            "Enable MYRA Accessibility Service on receiver phone for '$action'"
        }
    }

    private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
        try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {
        }
    }

    private fun speakOnThisPhone(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        VoiceEngine.getInstance(appContext).speakBackgroundNotice(clean)
    }

    private suspend fun probeHostOnLan(ip: String) {
        // 0. Check Samsung Smart TV (Tizen WS 8001/8002) and LG webOS TV (3000)
        val samsungPort = when {
            checkTcpPortOpen(ip, 8001, 90) -> 8001
            checkTcpPortOpen(ip, 8002, 90) -> 8002
            else -> null
        }
        if (samsungPort != null) {
            val hostName = resolveLanHostName(ip)
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "samsung_$ip",
                    name = hostName ?: "Samsung Smart TV ($ip)",
                    hostAddress = ip,
                    port = samsungPort,
                    kindLabel = "Samsung Smart TV",
                    category = "samsung_tv",
                    protocolTag = "Tizen Wi-Fi"
                )
            )
            return
        }

        if (checkTcpPortOpen(ip, 3000, 90)) {
            val hostName = resolveLanHostName(ip)
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "lg_$ip",
                    name = hostName ?: "LG webOS TV ($ip)",
                    hostAddress = ip,
                    port = 3000,
                    kindLabel = "LG webOS Smart TV",
                    category = "lg_tv",
                    protocolTag = "webOS Wi-Fi"
                )
            )
            return
        }

        // 1. Check Chromecast / Google TV / Android TV DIAL REST port (8008)
        if (checkTcpPortOpen(ip, 8008, 110)) {
            val castName = fetchCastDeviceName(ip) ?: "Smart TV / Cast ($ip)"
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "cast_$ip",
                    name = castName,
                    hostAddress = ip,
                    port = 8008,
                    kindLabel = "Smart TV / Cast",
                    category = "cast_tv",
                    protocolTag = "Cast DIAL",
                    isMyraPeer = false,
                    supportsCastDial = true
                )
            )
            return
        }

        // 2. Check Android TV Remote v2 (6466) or ADB over Wi-Fi (5555)
        if (checkTcpPortOpen(ip, 6466, 95)) {
            val hostName = resolveLanHostName(ip)
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "atv_$ip",
                    name = hostName ?: "Android TV ($ip)",
                    hostAddress = ip,
                    port = 6466,
                    kindLabel = "Android TV",
                    category = "android_tv",
                    protocolTag = "ATV Remote"
                )
            )
            return
        }

        if (checkTcpPortOpen(ip, 5555, 95)) {
            val hostName = resolveLanHostName(ip)
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "adb_$ip",
                    name = hostName ?: "Android / TV ($ip)",
                    hostAddress = ip,
                    port = 5555,
                    kindLabel = "Android / TV (Wi-Fi)",
                    category = "android_tv",
                    protocolTag = "LAN:5555"
                )
            )
            return
        }

        // 3. Check PC/Router HTTP endpoints (8080 or 80)
        val webPort = when {
            checkTcpPortOpen(ip, 8080, 85) -> 8080
            checkTcpPortOpen(ip, 80, 85) -> 80
            else -> null
        }
        if (webPort != null) {
            val hostName = resolveLanHostName(ip)
            addOrUpdateDevice(
                WifiDiscoveredDevice(
                    id = "web_${ip}_$webPort",
                    name = hostName ?: "Network Device ($ip)",
                    hostAddress = ip,
                    port = webPort,
                    kindLabel = "PC / Web Device",
                    category = "pc_web",
                    protocolTag = "HTTP:$webPort"
                )
            )
        }
    }

    private fun fetchCastDeviceName(ip: String): String? {
        return try {
            val req = Request.Builder()
                .url("http://$ip:8008/setup/eureka_info?params=version,device_info,name")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return null
                val json = JSONObject(raw)
                val name = json.optString("name", "").trim()
                val model = json.optJSONObject("device_info")?.optString("model_name", "").orEmpty().trim()
                when {
                    name.isNotBlank() && model.isNotBlank() && !name.contains(model, ignoreCase = true) ->
                        "$name ($model)"
                    name.isNotBlank() -> name
                    model.isNotBlank() -> model
                    else -> null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveLanHostName(ip: String): String? {
        return withTimeoutOrNull(220L) {
            try {
                val deferred = scope.async(Dispatchers.IO) {
                    val addr = InetAddress.getByName(ip)
                    val host = addr.canonicalHostName?.trim().orEmpty()
                    if (host.isBlank() || host == ip) null else host.substringBefore('.')
                }
                deferred.await()
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun checkTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun checkHttpPortReachable(ip: String, port: Int, path: String): Boolean {
        return try {
            val req = Request.Builder()
                .url("http://$ip:$port$path")
                .get()
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun addOrUpdateDevice(device: WifiDiscoveredDevice) {
        deviceListMutex.withLock {
            val current = _discoveredDevices.value.toMutableList()
            val idx = current.indexOfFirst {
                it.hostAddress == device.hostAddress &&
                    (it.isMyraPeer == device.isMyraPeer || it.port == device.port)
            }
            if (idx >= 0) {
                current[idx] = device
            } else {
                current.add(device)
            }
            _discoveredDevices.value = current.sortedWith(
                compareByDescending<WifiDiscoveredDevice> { it.isMyraPeer }
                    .thenByDescending { it.supportsCastDial }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
        }
    }

    private fun registerNsdReceiver(port: Int) {
        val mgr = nsdManager ?: return
        unregisterNsdReceiver()
        val info = NsdServiceInfo().apply {
            serviceName = "MYRA-${Build.MODEL.take(18)}"
            serviceType = NSD_TYPE_MYRA
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "Registered Wi-Fi NSD service: ${serviceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD register failed: $errorCode")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        try {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register NSD service: ${e.message}")
        }
    }

    private fun unregisterNsdReceiver() {
        val mgr = nsdManager ?: return
        val listener = registrationListener ?: return
        registrationListener = null
        try {
            mgr.unregisterService(listener)
        } catch (_: Exception) {
        }
    }

    private fun startNsdBrowsers() {
        val mgr = nsdManager ?: return
        stopNsdBrowsers()
        val types = listOf(NSD_TYPE_MYRA, NSD_TYPE_CAST, NSD_TYPE_ATV, NSD_TYPE_ADB)
        types.forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit

                override fun onServiceFound(service: NsdServiceInfo) {
                    val ownName = "MYRA-${Build.MODEL.take(18)}"
                    if (service.serviceType.contains("_myra-remote") &&
                        service.serviceName.equals(ownName, ignoreCase = true)
                    ) {
                        return
                    }
                    scope.launch {
                        resolveNsdServiceSafely(mgr, service)
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            activeDiscoveryListeners.add(listener)
            try {
                mgr.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (e: Exception) {
                Log.w(TAG, "NSD browse start error ($serviceType): ${e.message}")
            }
        }
    }

    private suspend fun resolveNsdServiceSafely(mgr: NsdManager, service: NsdServiceInfo) {
        resolveMutex.withLock {
            withContext(Dispatchers.IO) {
                val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                @Suppress("DEPRECATION")
                val resolveListener = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        done.complete(Unit)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val hostAddr = resolveServiceHostAddress(serviceInfo)
                        val selfIp = _localWifiIp.value
                        if (!hostAddr.isNullOrBlank() && hostAddr != selfIp) {
                            val stype = serviceInfo.serviceType.lowercase(Locale.ROOT)
                            val entry = when {
                                stype.contains("_myra-remote") -> WifiDiscoveredDevice(
                                    id = "myra_$hostAddr:${serviceInfo.port}",
                                    name = serviceInfo.serviceName.ifBlank { "MYRA Device ($hostAddr)" },
                                    hostAddress = hostAddr,
                                    port = serviceInfo.port,
                                    kindLabel = "MYRA Wi-Fi Phone",
                                    category = "myra_peer",
                                    protocolTag = "MYRA TCP:${serviceInfo.port}",
                                    isMyraPeer = true
                                )
                                stype.contains("_googlecast") -> WifiDiscoveredDevice(
                                    id = "cast_$hostAddr",
                                    name = serviceInfo.serviceName.substringBeforeLast('-').ifBlank { "Smart TV / Cast ($hostAddr)" },
                                    hostAddress = hostAddr,
                                    port = if (serviceInfo.port > 0) serviceInfo.port else 8008,
                                    kindLabel = "Smart TV / Cast",
                                    category = "cast_tv",
                                    protocolTag = "Cast mDNS",
                                    supportsCastDial = true
                                )
                                stype.contains("_androidtvremote2") -> WifiDiscoveredDevice(
                                    id = "atv_$hostAddr",
                                    name = serviceInfo.serviceName.ifBlank { "Android TV ($hostAddr)" },
                                    hostAddress = hostAddr,
                                    port = if (serviceInfo.port > 0) serviceInfo.port else 6466,
                                    kindLabel = "Android TV",
                                    category = "android_tv",
                                    protocolTag = "ATV mDNS"
                                )
                                else -> WifiDiscoveredDevice(
                                    id = "adb_$hostAddr",
                                    name = serviceInfo.serviceName.ifBlank { "Android Device ($hostAddr)" },
                                    hostAddress = hostAddr,
                                    port = if (serviceInfo.port > 0) serviceInfo.port else 5555,
                                    kindLabel = "Android / TV (Wi-Fi)",
                                    category = "android_tv",
                                    protocolTag = "mDNS"
                                )
                            }
                            scope.launch { addOrUpdateDevice(entry) }
                        }
                        done.complete(Unit)
                    }
                }
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(service, resolveListener)
                    kotlinx.coroutines.withTimeoutOrNull(1800L) {
                        done.await()
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveServiceHostAddress(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val host4 = info.hostAddresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            if (host4?.hostAddress != null) return host4.hostAddress
        }
        return info.host?.hostAddress
    }

    private fun stopNsdBrowsers() {
        val mgr = nsdManager ?: return
        activeDiscoveryListeners.forEach { listener ->
            try {
                mgr.stopServiceDiscovery(listener)
            } catch (_: Exception) {
            }
        }
        activeDiscoveryListeners.clear()
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("myra_wifi_nsd")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "WifiLanRemote"
        private const val NSD_TYPE_MYRA = "_myra-remote._tcp."
        private const val NSD_TYPE_CAST = "_googlecast._tcp."
        private const val NSD_TYPE_ATV = "_androidtvremote2._tcp."
        private const val NSD_TYPE_ADB = "_adb._tcp."

        @Volatile
        private var INSTANCE: WifiLanRemoteController? = null

        fun getInstance(context: Context): WifiLanRemoteController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: WifiLanRemoteController(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
