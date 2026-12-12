package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class BondedHostInfo(
    val name: String,
    val address: String,
    val isConnected: Boolean = false,
    val kindLabel: String = "Device",
    val category: String = "other"
)

data class PcHidState(
    val isSupported: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isHidRegistered: Boolean = false,
    val connectedHostName: String? = null,
    val connectedHostAddress: String? = null,
    val connectingHostAddress: String? = null,
    val bondedHosts: List<BondedHostInfo> = emptyList(),
    val usbHidAvailable: Boolean = false,
    val activeTransport: String = "Not Connected",
    val statusNote: String = "Connect a PC, Smart TV, Tablet, Phone, or Audio device via Bluetooth."
) {
    val isReadyToSend: Boolean
        get() = connectedHostAddress != null || usbHidAvailable
}

class PcHidController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendMutex = Mutex()
    private val hidExecutor = Executors.newSingleThreadExecutor()

    private val macroStore = PcMacroStore.getInstance(appContext)
    val savedMacros: StateFlow<List<PcMacroWorkflow>> = macroStore.macros
    val macroChain: StateFlow<List<PcMacroChainItem>> = macroStore.chain

    private val _macroState = MutableStateFlow(PcMacroRecorderState())
    val macroState: StateFlow<PcMacroRecorderState> = _macroState.asStateFlow()

    private val macroRecordLock = Any()
    @Volatile
    private var isMacroReplaying = false
    private var macroReplayJob: Job? = null
    private var lastMoveRecordedAtMs = 0L
    private var lastScrollRecordedAtMs = 0L

    private val _state = MutableStateFlow(PcHidState())
    val state: StateFlow<PcHidState> = _state.asStateFlow()

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var hidProxy: Any? = null
    private var connectedHost: BluetoothDevice? = null
    private var isProxyRequested = false
    private var connectTimeoutJob: Job? = null

    init {
        ioScope.launch {
            refreshState()
        }
    }

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun requiredRuntimePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            emptyArray()
        }
    }

    fun checkUsbHidGadgetWritable(): Boolean {
        return try {
            val kbd = File("/dev/hidg0")
            kbd.exists() && kbd.canWrite()
        } catch (_: Exception) {
            false
        }
    }

    fun refreshState() {
        val adapter = bluetoothAdapter
        val btSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null
        val permGranted = hasBluetoothPermissions()
        val btEnabled = try {
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
        val usbWritable = checkUsbHidGadgetWritable()

        val bonded = if (btSupported && permGranted && btEnabled) {
            readBondedHostsSafely(adapter)
        } else {
            emptyList()
        }

        val currentConnectedName = readDeviceNameSafely(connectedHost)
        val currentConnectedAddr = connectedHost?.address
        val transport = when {
            currentConnectedAddr != null -> "Bluetooth HID"
            usbWritable -> "USB Cable HID (Root)"
            else -> "Not Connected"
        }

        _state.update { prev ->
            prev.copy(
                isSupported = btSupported || usbWritable,
                hasBluetoothPermission = permGranted,
                isBluetoothEnabled = btEnabled,
                bondedHosts = bonded,
                connectedHostName = currentConnectedName,
                connectedHostAddress = currentConnectedAddr,
                usbHidAvailable = usbWritable,
                activeTransport = transport
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && btSupported && permGranted && btEnabled) {
            val hid = hidProxy as? BluetoothHidDevice
            if (hid == null && !isProxyRequested) {
                registerHidProfile()
            } else if (hid != null && _state.value.isHidRegistered) {
                syncConnectedDevices(hid)
            }
        }
    }

    fun registerHidProfile(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            val note = "Bluetooth HID requires Android 9 (API 28) or newer."
            _state.update { it.copy(statusNote = note) }
            return note
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            val note = "Bluetooth hardware is unavailable on this device."
            _state.update { it.copy(statusNote = note) }
            return note
        }
        if (!hasBluetoothPermissions()) {
            val note = "Grant Nearby Devices permission first to initialize MYRA PC Keyboard & Mouse."
            _state.update { it.copy(hasBluetoothPermission = false, statusNote = note) }
            return note
        }
        if (!isBluetoothEnabledSafely(adapter)) {
            val note = "Turn on Bluetooth to connect your phone to your PC."
            _state.update { it.copy(isBluetoothEnabled = false, statusNote = note) }
            return note
        }

        if (hidProxy != null && _state.value.isHidRegistered) {
            refreshState()
            return "MYRA Bluetooth Keyboard & Mouse service is active."
        }

        registerHidProfileApi28(adapter)
        return "Initializing MYRA Bluetooth HID Keyboard & Mouse..."
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun registerHidProfileApi28(adapter: BluetoothAdapter) {
        if (isProxyRequested && hidProxy == null) return
        isProxyRequested = true
        try {
            val listener = object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    isProxyRequested = false
                    if (profile != BluetoothProfile.HID_DEVICE) return
                    val hid = proxy as? BluetoothHidDevice ?: return
                    hidProxy = hid
                    registerAppWithSdp(hid)
                }

                override fun onServiceDisconnected(profile: Int) {
                    isProxyRequested = false
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        hidProxy = null
                        connectedHost = null
                        _state.update {
                            it.copy(
                                isHidRegistered = false,
                                connectedHostName = null,
                                connectedHostAddress = null,
                                activeTransport = if (it.usbHidAvailable) "USB Cable HID (Root)" else "Not Connected",
                                statusNote = "Bluetooth HID profile disconnected."
                            )
                        }
                    }
                }
            }
            adapter.getProfileProxy(appContext, listener, BluetoothProfile.HID_DEVICE)
        } catch (e: Exception) {
            isProxyRequested = false
            Log.e(TAG, "Failed to request HID profile proxy", e)
            _state.update { it.copy(statusNote = "HID init failed: ${e.localizedMessage}") }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun registerAppWithSdp(hid: BluetoothHidDevice) {
        try {
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "MYRA Universal BT Remote",
                "MYRA AI Bluetooth Remote, Touchpad & Keyboard",
                "MYRA",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                HID_REPORT_DESCRIPTOR
            )
            val qos = BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                800,
                9,
                0,
                11250,
                BluetoothHidDeviceAppQosSettings.MAX
            )
            val callback = object : BluetoothHidDevice.Callback() {
                override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                    val pluggedName = readDeviceNameSafely(pluggedDevice)
                    if (registered && pluggedDevice != null) {
                        // Do not auto-mark pluggedDevice connected until onConnectionStateChanged confirms STATE_CONNECTED
                    }
                    _state.update {
                        it.copy(
                            isHidRegistered = registered,
                            statusNote = if (registered) {
                                if (pluggedName != null) {
                                    "BT Remote Active — Tap '$pluggedName' or pair from your target device's Bluetooth menu."
                                } else {
                                    "BT Remote Active — Pair or tap any device below (PC, Smart TV, Tablet, or Phone)."
                                }
                            } else {
                                "Bluetooth HID registration stopped."
                            }
                        )
                    }
                    if (registered) {
                        syncConnectedDevices(hid)
                    }
                }

                override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                    val devName = readDeviceNameSafely(device) ?: device?.address ?: "Device"
                    when (state) {
                        BluetoothProfile.STATE_CONNECTED -> {
                            connectTimeoutJob?.cancel()
                            connectTimeoutJob = null
                            connectedHost = device
                            val addr = device?.address
                            if (addr != null) {
                                appContext.getSharedPreferences("myra_bt_prefs", Context.MODE_PRIVATE)
                                    .edit()
                                    .putString("last_bt_address", addr)
                                    .putString("last_bt_name", devName)
                                    .putString("last_bt_mode", "hid")
                                    .apply()
                            }
                            val bonded = readBondedHostsSafely(bluetoothAdapter)
                            _state.update {
                                it.copy(
                                    connectedHostName = devName,
                                    connectedHostAddress = addr,
                                    connectingHostAddress = null,
                                    bondedHosts = bonded,
                                    activeTransport = "Bluetooth HID",
                                    statusNote = "Connected to $devName — Remote, Touchpad & Keyboard ready!"
                                )
                            }
                        }
                        BluetoothProfile.STATE_CONNECTING -> {
                            _state.update {
                                it.copy(
                                    connectingHostAddress = device?.address,
                                    statusNote = "Connecting BT Remote to $devName..."
                                )
                            }
                        }
                        BluetoothProfile.STATE_DISCONNECTED -> {
                            connectTimeoutJob?.cancel()
                            connectTimeoutJob = null
                            val wasConnectedToThis = connectedHost?.address == device?.address
                            val wasAttemptingThis = _state.value.connectingHostAddress == device?.address
                            if (wasConnectedToThis) {
                                connectedHost = null
                                if (!checkUsbHidGadgetWritable() && macroReplayJob?.isActive == true) {
                                    stopRepeatMacro("Bluetooth disconnected — Repeat Workflow stopped.")
                                }
                            }
                            val bonded = readBondedHostsSafely(bluetoothAdapter)
                            val devCategory = device?.let { classifyHostDevice(it).second } ?: "other"
                            val disconnectMsg = if (wasAttemptingThis && !wasConnectedToThis) {
                                when (devCategory) {
                                    "phone" -> "$devName rejected HID Remote. Turn ON 'Input device' for this phone in $devName's Bluetooth menu, or use 'Link MYRA'."
                                    "tv" -> "$devName didn't accept HID Remote. Accept the prompt on the TV screen or connect from $devName's Bluetooth menu."
                                    else -> "Could not connect HID Remote to $devName. Pair/accept 'MYRA Universal BT Remote' from $devName."
                                }
                            } else {
                                "Disconnected from $devName."
                            }
                            _state.update {
                                it.copy(
                                    connectedHostName = if (wasConnectedToThis) null else it.connectedHostName,
                                    connectedHostAddress = if (wasConnectedToThis) null else it.connectedHostAddress,
                                    connectingHostAddress = if (wasAttemptingThis) null else it.connectingHostAddress,
                                    bondedHosts = bonded,
                                    activeTransport = if (wasConnectedToThis) {
                                        if (it.usbHidAvailable) "USB Cable HID (Root)" else "Not Connected"
                                    } else {
                                        it.activeTransport
                                    },
                                    statusNote = disconnectMsg
                                )
                            }
                        }
                    }
                }
            }
            val accepted = hid.registerApp(sdp, null, qos, hidExecutor, callback)
            if (!accepted) {
                _state.update { it.copy(statusNote = "Could not register Bluetooth HID service (another HID app may be active).") }
            }
        } catch (e: Exception) {
            Log.e(TAG, "HID registerApp error", e)
            _state.update { it.copy(statusNote = "HID register error: ${e.localizedMessage}") }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun syncConnectedDevices(hid: BluetoothHidDevice) {
        try {
            val active = hid.getDevicesMatchingConnectionStates(intArrayOf(BluetoothProfile.STATE_CONNECTED))
            val first = active.firstOrNull()
            if (first != null) {
                connectedHost = first
                val name = readDeviceNameSafely(first) ?: first.address
                _state.update {
                    it.copy(
                        connectedHostName = name,
                        connectedHostAddress = first.address,
                        connectingHostAddress = null,
                        bondedHosts = readBondedHostsSafely(bluetoothAdapter),
                        activeTransport = "Bluetooth HID",
                        statusNote = "Connected to $name"
                    )
                }
            } else if (connectedHost != null) {
                val stillConnected = hid.getConnectionState(connectedHost) == BluetoothProfile.STATE_CONNECTED
                if (!stillConnected) {
                    connectedHost = null
                    _state.update {
                        it.copy(
                            connectedHostName = null,
                            connectedHostAddress = null,
                            bondedHosts = readBondedHostsSafely(bluetoothAdapter),
                            activeTransport = if (it.usbHidAvailable) "USB Cable HID (Root)" else "Not Connected"
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun getPreferredReconnectHost(): BondedHostInfo? {
        val prefs = appContext.getSharedPreferences("myra_bt_prefs", Context.MODE_PRIVATE)
        val lastAddr = prefs.getString("last_bt_address", null)
        val bonded = _state.value.bondedHosts
        if (!lastAddr.isNullOrBlank()) {
            bonded.firstOrNull { it.address == lastAddr }?.let { return it }
        }
        return bonded.firstOrNull { it.category == "computer" } ?: bonded.firstOrNull { it.category != "audio" }
    }

    fun tryReconnectLastHost(): String {
        if (_state.value.isReadyToSend) {
            return "Connected to ${_state.value.connectedHostName ?: "Laptop"}."
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val hid = hidProxy as? BluetoothHidDevice
            if (hid != null && _state.value.isHidRegistered) {
                syncConnectedDevices(hid)
                if (_state.value.isReadyToSend) {
                    return "Connected to ${_state.value.connectedHostName ?: "Laptop"}."
                }
            }
        }
        val preferred = getPreferredReconnectHost()
            ?: return "No paired Laptop found. Open BT Remote to scan & pair your Laptop."
        return connectHost(preferred.address)
    }

    fun connectHost(address: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "Requires Android 9+."
        if (!hasBluetoothPermissions()) return "Bluetooth permission required."
        val hid = hidProxy as? BluetoothHidDevice
        if (hid == null || !_state.value.isHidRegistered) {
            registerHidProfile()
            return "Initializing HID first — tap the PC again in a moment."
        }
        return connectHostApi28(hid, address)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun connectHostApi28(hid: BluetoothHidDevice, address: String): String {
        return try {
            val bondedTarget = bluetoothAdapter?.bondedDevices?.firstOrNull { it.address == address }
            val target = bondedTarget ?: try {
                bluetoothAdapter?.getRemoteDevice(address)
            } catch (_: Exception) {
                null
            } ?: return "Invalid Bluetooth device address."
            val isBonded = bondedTarget != null || try {
                target.bondState == BluetoothDevice.BOND_BONDED
            } catch (_: SecurityException) {
                false
            }
            val name = target.name ?: address
            val (_, category) = classifyHostDevice(target)
            if (category == "audio") {
                val msg = "$name is an audio speaker/headset — tap 'Connect Audio' for sound."
                _state.update { it.copy(connectingHostAddress = null, statusNote = msg) }
                return msg
            }

            connectTimeoutJob?.cancel()
            val ok = hid.connect(target)
            if (ok) {
                val msg = if (isBonded) {
                    "Connecting BT Remote to $name..."
                } else {
                    "পেয়ার ছাড়াই $name-এ HID রিমোট ফোর্স কানেক্ট চেষ্টা করছি..."
                }
                _state.update { it.copy(connectingHostAddress = address, statusNote = msg) }
                connectTimeoutJob = ioScope.launch {
                    delay(7000L)
                    if (_state.value.connectingHostAddress == address && connectedHost?.address != address) {
                        val timeoutNote = when (category) {
                            "phone" -> "$name didn't accept HID Remote directly. Use 'Force' in MYRA Phone Link (পেয়ার ছাড়াই কানেক্ট হবে)!"
                            "tv" -> "$name didn't respond to HID Remote. Check $name's screen for an Input prompt or pair once."
                            else -> "$name didn't respond in time. Pair once or connect from $name's Bluetooth list."
                        }
                        _state.update { it.copy(connectingHostAddress = null, statusNote = timeoutNote) }
                    }
                }
                msg
            } else {
                val msg = if (!isBonded) {
                    "Android সিস্টেম পেয়ার ছাড়া PC/TV Keyboard-Mouse HID ($name) ব্লক করেছে — প্রথমবার শুধু ১ বার 'Pair' চাপুন (২টি ফোনে MYRA লিংক বা Wi-Fi-তে পেয়ার লাগে না)।"
                } else {
                    "Could not initiate HID link to $name. Open $name's Bluetooth menu and connect to this phone."
                }
                _state.update { it.copy(connectingHostAddress = null, statusNote = msg) }
                msg
            }
        } catch (e: Exception) {
            val msg = "Connect error: ${e.localizedMessage}"
            _state.update { it.copy(connectingHostAddress = null, statusNote = msg) }
            msg
        }
    }

    fun disconnectHost(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "Not connected."
        val hid = hidProxy as? BluetoothHidDevice ?: return "HID not initialized."
        val target = connectedHost ?: return "No active device connection."
        return disconnectHostApi28(hid, target)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun disconnectHostApi28(hid: BluetoothHidDevice, target: BluetoothDevice): String {
        return try {
            hid.disconnect(target)
            connectedHost = null
            _state.update {
                it.copy(
                    connectedHostName = null,
                    connectedHostAddress = null,
                    bondedHosts = readBondedHostsSafely(bluetoothAdapter),
                    activeTransport = if (it.usbHidAvailable) "USB Cable HID (Root)" else "Not Connected",
                    statusNote = "Disconnected from device."
                )
            }
            "Disconnected."
        } catch (e: Exception) {
            "Disconnect error: ${e.localizedMessage}"
        }
    }

    fun buildDiscoverableIntent(): Intent {
        return Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
        }
    }

    // --- Mouse Controls ---

    fun moveCursor(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        if (_macroState.value.isRecording && !isMacroReplaying) {
            recordMoveStep(dx, dy)
        }
        if (!_state.value.isReadyToSend) return
        ioScope.launch {
            sendMutex.withLock {
                var remX = dx
                var remY = dy
                while (remX != 0 || remY != 0) {
                    val stepX = remX.coerceIn(-127, 127)
                    val stepY = remY.coerceIn(-127, 127)
                    sendMouseRaw(buttons = 0, dx = stepX, dy = stepY, wheel = 0)
                    remX -= stepX
                    remY -= stepY
                }
            }
        }
    }

    fun clickMouse(buttonMask: Int = MOUSE_LEFT): Boolean {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        val stepType = when (buttonMask) {
            MOUSE_RIGHT -> PcMacroStepType.RIGHT_CLICK
            MOUSE_MIDDLE -> PcMacroStepType.MIDDLE_CLICK
            else -> PcMacroStepType.LEFT_CLICK
        }
        if (isRec) {
            recordSimpleStep(stepType)
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded ${stepType.name.replace('_', ' ')} (${_macroState.value.recordedSteps.size} steps). Connect Laptop to send live."
            } else {
                "Connect your PC via Bluetooth HID first."
            }
            _state.update { it.copy(statusNote = msg) }
            return isRec
        }
        ioScope.launch {
            sendMutex.withLock {
                sendMouseRaw(buttons = buttonMask, dx = 0, dy = 0, wheel = 0)
                delay(24L)
                sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
            }
        }
        return true
    }

    fun doubleClickLeft(): Boolean {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        if (isRec) {
            recordSimpleStep(PcMacroStepType.DOUBLE_CLICK)
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded Double Click (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect your PC via Bluetooth HID first."
            }
            _state.update { it.copy(statusNote = msg) }
            return isRec
        }
        ioScope.launch {
            sendMutex.withLock {
                repeat(2) {
                    sendMouseRaw(buttons = MOUSE_LEFT, dx = 0, dy = 0, wheel = 0)
                    delay(24L)
                    sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
                    delay(70L)
                }
            }
        }
        return true
    }

    fun scrollWheel(delta: Int): Boolean {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        val clamped = delta.coerceIn(-127, 127)
        if (isRec && clamped != 0) {
            recordScrollStep(clamped)
        }
        if (!_state.value.isReadyToSend) {
            _state.update {
                it.copy(
                    statusNote = if (isRec) {
                        "Recorded Scroll (${_macroState.value.recordedSteps.size} steps)."
                    } else {
                        "Connect your PC via Bluetooth HID first."
                    }
                )
            }
            return isRec
        }
        ioScope.launch {
            sendMutex.withLock {
                sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = clamped)
            }
        }
        return true
    }

    // --- Universal Consumer Remote & D-Pad Controls (TV, Phone, Tablet, PC) ---

    fun sendConsumerCommand(actionId: String): String {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        val (mask, label) = when (actionId.lowercase()) {
            "vol_up", "camera_shutter" -> CONSUMER_VOL_UP to if (actionId.lowercase() == "camera_shutter") "Camera Shutter / Vol+" else "Volume Up"
            "vol_down" -> CONSUMER_VOL_DOWN to "Volume Down"
            "mute" -> CONSUMER_MUTE to "Mute / Unmute"
            "play_pause" -> CONSUMER_PLAY_PAUSE to "Play / Pause"
            "next" -> CONSUMER_NEXT_TRACK to "Next Track / Video"
            "prev" -> CONSUMER_PREV_TRACK to "Previous Track / Video"
            "stop" -> CONSUMER_STOP to "Stop Media"
            "home" -> CONSUMER_HOME to "Home"
            "back" -> CONSUMER_BACK to "Back"
            "search" -> CONSUMER_SEARCH to "Search"
            "menu" -> CONSUMER_MENU to "Menu"
            "power" -> CONSUMER_POWER to "Power / Sleep"
            else -> return "Unknown remote action: $actionId"
        }
        if (isRec) {
            recordSimpleStep(PcMacroStepType.CONSUMER, arg = actionId.lowercase(Locale.ROOT))
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded $label (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect a device via Bluetooth Remote first."
            }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        ioScope.launch {
            sendMutex.withLock {
                sendConsumerPressAndRelease(mask)
            }
        }
        val note = "Sent $label"
        _state.update { it.copy(statusNote = note) }
        return note
    }

    fun sendRemoteDpad(actionId: String): String {
        return when (actionId.lowercase()) {
            "up", "down", "left", "right", "space", "enter", "esc", "tab" -> sendSpecialKey(actionId.uppercase())
            "ok" -> sendSpecialKey("ENTER")
            "page_up" -> sendSpecialKey("PAGE_UP")
            "page_down" -> sendSpecialKey("PAGE_DOWN")
            "home", "back", "menu", "power", "search" -> sendConsumerCommand(actionId)
            else -> sendSpecialKey(actionId.uppercase())
        }
    }

    // --- Keyboard, Shortcuts & Text Typing ---

    fun sendShortcut(shortcutId: String): String {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        val spec = when (shortcutId.lowercase()) {
            "copy", "ctrl_c" -> Pair(MOD_CTRL, KEY_C) to "Sent Ctrl+C (Copy)"
            "paste", "ctrl_v" -> Pair(MOD_CTRL, KEY_V) to "Sent Ctrl+V (Paste)"
            "cut", "ctrl_x" -> Pair(MOD_CTRL, KEY_X) to "Sent Ctrl+X (Cut)"
            "select_all", "ctrl_a" -> Pair(MOD_CTRL, KEY_A) to "Sent Ctrl+A (Select All)"
            "undo", "ctrl_z" -> Pair(MOD_CTRL, KEY_Z) to "Sent Ctrl+Z (Undo)"
            "redo", "ctrl_y" -> Pair(MOD_CTRL, KEY_Y) to "Sent Ctrl+Y (Redo)"
            "save", "ctrl_s" -> Pair(MOD_CTRL, KEY_S) to "Sent Ctrl+S (Save)"
            "close_tab", "ctrl_w" -> Pair(MOD_CTRL, KEY_W) to "Sent Ctrl+W (Close Tab)"
            "alt_tab" -> Pair(MOD_ALT, KEY_TAB) to "Sent Alt+Tab (Switch Window)"
            "alt_f4" -> Pair(MOD_ALT, KEY_F4) to "Sent Alt+F4 (Close Window)"
            "win_run", "win_r" -> Pair(MOD_GUI, KEY_R) to "Sent Win+R (Run)"
            "desktop", "win_d" -> Pair(MOD_GUI, KEY_D) to "Sent Win+D (Show Desktop)"
            "lock", "win_l" -> Pair(MOD_GUI, KEY_L) to "Sent Win+L (Lock PC)"
            "explorer", "win_e" -> Pair(MOD_GUI, KEY_E) to "Sent Win+E (File Explorer)"
            "task_mgr" -> Pair(MOD_CTRL or MOD_SHIFT, KEY_ESC) to "Sent Ctrl+Shift+Esc (Task Manager)"
            else -> null
        } ?: return "Unknown shortcut: $shortcutId"

        val (combo, label) = spec
        if (isRec) {
            recordSimpleStep(PcMacroStepType.SHORTCUT, arg = shortcutId.lowercase(Locale.ROOT))
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded ${label.removePrefix("Sent ")} (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect a device via Bluetooth Remote first."
            }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        ioScope.launch {
            sendMutex.withLock {
                sendKeyPressAndRelease(modifier = combo.first, keyCode = combo.second)
            }
        }
        _state.update { it.copy(statusNote = label) }
        return label
    }

    fun sendSpecialKey(keyName: String): String {
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        val (mod, keyCode) = resolveSpecialKeySpec(keyName) ?: return "Unsupported key: $keyName"
        if (isRec) {
            recordSimpleStep(PcMacroStepType.SPECIAL_KEY, arg = keyName.uppercase(Locale.ROOT))
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded Key $keyName (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect a device via Bluetooth Remote first."
            }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        ioScope.launch {
            sendMutex.withLock {
                sendKeyPressAndRelease(modifier = mod, keyCode = keyCode)
            }
        }
        val note = "Pressed $keyName"
        _state.update { it.copy(statusNote = note) }
        return note
    }

    fun typeText(text: String, pressEnterAfter: Boolean = false): String {
        if (text.isEmpty()) return "Nothing to type."
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        if (isRec) {
            recordSimpleStep(PcMacroStepType.TYPE_TEXT, arg = text, pressEnter = pressEnterAfter)
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded typing '${text.take(20)}' (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect a device via Bluetooth Remote first."
            }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        ioScope.launch {
            sendMutex.withLock {
                typeTextInternal(text)
                if (pressEnterAfter) {
                    delay(35L)
                    sendKeyPressAndRelease(0, KEY_ENTER)
                }
            }
        }
        val note = "Typed ${text.length} chars${if (pressEnterAfter) " + Enter" else ""}"
        _state.update { it.copy(statusNote = note) }
        return note
    }

    // --- PC Workflows (Zero PC Software Required) ---

    fun runPcLaunchWorkflow(commandOrUrl: String): String {
        val clean = commandOrUrl.trim()
        if (clean.isBlank()) return "Provide a command, app name, or URL (e.g., notepad, calc, https://youtube.com)."
        val isRec = _macroState.value.isRecording && !isMacroReplaying
        if (isRec) {
            recordSimpleStep(PcMacroStepType.PC_LAUNCH, arg = clean)
        }
        if (!_state.value.isReadyToSend) {
            val msg = if (isRec) {
                "Recorded Win+R '$clean' (${_macroState.value.recordedSteps.size} steps)."
            } else {
                "Connect a device via Bluetooth Remote first."
            }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        ioScope.launch {
            sendMutex.withLock {
                sendKeyPressAndRelease(MOD_GUI, KEY_R)
                delay(420L)
                typeTextInternal(clean)
                delay(60L)
                sendKeyPressAndRelease(0, KEY_ENTER)
            }
        }
        val note = "Ran PC workflow: Win+R -> '$clean' -> Enter"
        _state.update { it.copy(statusNote = note) }
        return note
    }

    fun launchQuickAppOnConnectedHost(shortcutId: String): String {
        val clean = shortcutId.trim().lowercase(Locale.ROOT)
        if (!_state.value.isReadyToSend) {
            val msg = "Connect a device via Bluetooth Remote first."
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        val hostAddr = _state.value.connectedHostAddress
        val hostName = _state.value.connectedHostName.orEmpty()
        val hostCategory = _state.value.bondedHosts.firstOrNull { it.address == hostAddr }?.category
        val lowerName = hostName.lowercase(Locale.ROOT)
        val looksLikeMobileOrTv = hostCategory == "phone" || hostCategory == "tv" ||
            listOf(
                "phone", "android", "galaxy", "samsung", "redmi", "xiaomi", "poco",
                "realme", "oppo", "vivo", "oneplus", "pixel", "tecno", "infinix",
                "itel", "motorola", "nokia", "tv", "bravia", "shield", "mi box", "webos", "tizen"
            ).any { lowerName.contains(it) }

        if (looksLikeMobileOrTv) {
            val label = when (clean) {
                "youtube" -> "YouTube"
                "facebook" -> "Facebook"
                "whatsapp" -> "WhatsApp"
                "phone" -> "Phone"
                "chrome" -> "Chrome"
                "messenger" -> "Messenger"
                "camera" -> "Camera"
                "settings" -> "Settings"
                else -> shortcutId.trim()
            }
            ioScope.launch {
                sendMutex.withLock {
                    when (clean) {
                        "chrome" -> sendKeyPressAndRelease(MOD_GUI, KEY_B)
                        "settings" -> sendKeyPressAndRelease(MOD_GUI, KEY_I)
                        else -> {
                            sendConsumerPressAndRelease(CONSUMER_SEARCH)
                            delay(480L)
                            typeTextInternal(label)
                            delay(240L)
                            sendKeyPressAndRelease(0, KEY_ENTER)
                        }
                    }
                }
            }
            val note = "Sent '$label' launch to ${hostName.ifBlank { "Bluetooth device" }}"
            _state.update { it.copy(statusNote = note) }
            return note
        }

        val pcCommand = when (clean) {
            "youtube" -> "https://www.youtube.com"
            "facebook" -> "https://www.facebook.com"
            "whatsapp" -> "https://web.whatsapp.com"
            "phone" -> "ms-phone:"
            "chrome" -> "chrome"
            "messenger" -> "https://www.messenger.com"
            "camera" -> "microsoft.windows.camera:"
            "settings" -> "ms-settings:"
            else -> shortcutId.trim()
        }
        return runPcLaunchWorkflow(pcCommand)
    }

    fun runPcPresetWorkflow(workflowId: String): String {
        if (!_state.value.isReadyToSend) {
            val msg = "Connect your PC via Bluetooth HID first."
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        return when (workflowId) {
            "open_notepad" -> runPcLaunchWorkflow("notepad")
            "open_calc" -> runPcLaunchWorkflow("calc")
            "open_youtube" -> runPcLaunchWorkflow("https://www.youtube.com")
            "open_cmd" -> runPcLaunchWorkflow("cmd")
            "copy_switch_paste" -> {
                recordSimpleStep(PcMacroStepType.PRESET_WORKFLOW, arg = "copy_switch_paste")
                ioScope.launch {
                    sendMutex.withLock {
                        sendKeyPressAndRelease(MOD_CTRL, KEY_C)
                        delay(160L)
                        sendKeyPressAndRelease(MOD_ALT, KEY_TAB)
                        delay(420L)
                        sendKeyPressAndRelease(MOD_CTRL, KEY_V)
                    }
                }
                val note = "Ran workflow: Copy -> Alt+Tab -> Paste"
                _state.update { it.copy(statusNote = note) }
                note
            }
            "select_all_copy" -> {
                recordSimpleStep(PcMacroStepType.PRESET_WORKFLOW, arg = "select_all_copy")
                ioScope.launch {
                    sendMutex.withLock {
                        sendKeyPressAndRelease(MOD_CTRL, KEY_A)
                        delay(120L)
                        sendKeyPressAndRelease(MOD_CTRL, KEY_C)
                    }
                }
                val note = "Ran workflow: Select All -> Copy"
                _state.update { it.copy(statusNote = note) }
                note
            }
            "lock_pc" -> sendShortcut("lock")
            "show_desktop" -> sendShortcut("desktop")
            else -> "Unknown workflow"
        }
    }

    // --- Recordable Laptop Macro Workflow & Repeat Loop ---

    fun setPendingMacroName(name: String) {
        _macroState.update { it.copy(pendingName = name) }
    }

    fun addManualMacroStep(
        type: PcMacroStepType,
        arg: String = "",
        pressEnter: Boolean = false,
        dx: Int = 0,
        dy: Int = 0
    ) {
        if (!_macroState.value.isRecording || isMacroReplaying) return
        when (type) {
            PcMacroStepType.MOVE -> moveCursor(dx, dy)
            PcMacroStepType.LEFT_CLICK -> clickMouse(MOUSE_LEFT)
            PcMacroStepType.RIGHT_CLICK -> clickMouse(MOUSE_RIGHT)
            PcMacroStepType.MIDDLE_CLICK -> clickMouse(MOUSE_MIDDLE)
            PcMacroStepType.DOUBLE_CLICK -> doubleClickLeft()
            PcMacroStepType.SHORTCUT -> sendShortcut(arg)
            PcMacroStepType.SPECIAL_KEY -> sendSpecialKey(arg)
            PcMacroStepType.TYPE_TEXT -> typeText(arg, pressEnterAfter = pressEnter)
            PcMacroStepType.PC_LAUNCH -> runPcLaunchWorkflow(arg)
            else -> recordSimpleStep(type, arg = arg, pressEnter = pressEnter)
        }
    }

    fun addStepToSavedMacro(
        macroId: String,
        type: PcMacroStepType,
        arg: String = "",
        pressEnter: Boolean = false
    ) {
        val current = macroStore.getById(macroId) ?: return
        val step = PcMacroStep(
            type = type,
            arg = arg,
            pressEnter = pressEnter,
            delayAfterMs = current.defaultClickDelayMs
        )
        macroStore.addStepToMacro(macroId, step)
        _macroState.update {
            it.copy(statusText = "Added '${step.displayTitle()}' to #${current.sequenceNumber} '${current.name}'.")
        }
    }

    fun setMacroDefaultClickDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(100L, 60000L)
        synchronized(macroRecordLock) {
            _macroState.update { state ->
                val updatedRecorded = if (state.isRecording) {
                    state.recordedSteps.map { step ->
                        if (step.isMoveOnly()) step else step.copy(delayAfterMs = clamped)
                    }
                } else {
                    state.recordedSteps
                }
                state.copy(
                    defaultClickDelayMs = clamped,
                    recordedSteps = updatedRecorded
                )
            }
        }
    }

    fun startMacroRecording(): String {
        if (macroReplayJob?.isActive == true) {
            stopRepeatMacro()
        }
        synchronized(macroRecordLock) {
            lastMoveRecordedAtMs = 0L
            lastScrollRecordedAtMs = 0L
            _macroState.update {
                it.copy(
                    isRecording = true,
                    recordedSteps = emptyList(),
                    statusText = if (_state.value.isReadyToSend) {
                        "রেকর্ডিং চালু! নিচের Touchpad/Click/Copy-Paste বাটন অথবা BT Remote ব্যবহার করে Stop Workflow চাপুন।"
                    } else {
                        "রেকর্ডিং চালু! নিচের বাটন বা BT Remote থেকে অ্যাকশন রেকর্ড করুন, তারপর Stop Workflow চেপে সেভ করুন।"
                    }
                )
            }
        }
        val note = _macroState.value.statusText
        _state.update { it.copy(statusNote = note) }
        return note
    }

    fun cancelMacroRecording() {
        synchronized(macroRecordLock) {
            _macroState.update {
                it.copy(
                    isRecording = false,
                    recordedSteps = emptyList(),
                    statusText = "Recording cancelled."
                )
            }
        }
    }

    fun stopAndSaveMacroRecording(name: String = "", overrideDelayMs: Long? = null): PcMacroWorkflow? {
        val captured: List<PcMacroStep>
        val effectiveDelayMs: Long
        val typedPendingName: String
        synchronized(macroRecordLock) {
            effectiveDelayMs = (overrideDelayMs ?: _macroState.value.defaultClickDelayMs).coerceIn(100L, 60000L)
            captured = _macroState.value.recordedSteps
            typedPendingName = _macroState.value.pendingName
            _macroState.update {
                it.copy(
                    isRecording = false,
                    recordedSteps = emptyList(),
                    defaultClickDelayMs = effectiveDelayMs
                )
            }
        }
        if (captured.isEmpty()) {
            val msg = "কোনো অ্যাকশন পাওয়া যায়নি! Start Workflow চাপার পর নিচের Touchpad, Left/Right Click, Copy/Paste বা Type বাটনে চাপ দিন, তারপর Stop Workflow চাপুন।"
            _macroState.update { it.copy(statusText = msg) }
            _state.update { it.copy(statusNote = msg) }
            return null
        }

        val finalSteps = if (overrideDelayMs != null) {
            captured.map { step ->
                if (step.isMoveOnly()) step else step.copy(delayAfterMs = effectiveDelayMs)
            }
        } else {
            captured
        }
        val nextSeq = macroStore.macros.value.size + 1
        val cleanName = name.trim().ifBlank {
            typedPendingName.trim().ifBlank { "Workflow $nextSeq" }
        }
        val workflow = PcMacroWorkflow(
            sequenceNumber = nextSeq,
            name = cleanName,
            steps = finalSteps,
            defaultClickDelayMs = effectiveDelayMs
        )
        val savedWorkflow = macroStore.addMacro(workflow)
        val msg = "সেভ হয়েছে: #${savedWorkflow.sequenceNumber} '$cleanName' (${finalSteps.size}টি ধাপ)। নিচে Saved Laptop Workflows থেকে Repeat Workflow বা Run 1x চাপুন!"
        _macroState.update {
            it.copy(
                pendingName = "",
                statusText = msg
            )
        }
        _state.update { it.copy(statusNote = msg) }
        return savedWorkflow
    }

    fun runMacroOnce(macroId: String): String = launchMacroPlayback(macroId, repeatForever = false)

    fun startRepeatMacro(macroId: String): String = launchMacroPlayback(macroId, repeatForever = true)

    private suspend fun ensureConnectedForPlayback(targetLabel: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (hidProxy as? BluetoothHidDevice)?.let { syncConnectedDevices(it) }
        }
        if (_state.value.isReadyToSend) return true

        val preferred = getPreferredReconnectHost()
        if (preferred != null && hasBluetoothPermissions() && _state.value.isBluetoothEnabled) {
            _macroState.update {
                it.copy(statusText = "Connecting to ${preferred.name} before running '$targetLabel'...")
            }
            connectHost(preferred.address)
            repeat(14) {
                if (!coroutineContext.isActive) return false
                if (_state.value.isReadyToSend) return true
                delay(250L)
            }
        }
        return _state.value.isReadyToSend
    }

    private fun launchMacroPlayback(macroId: String, repeatForever: Boolean): String {
        val macro = macroStore.getById(macroId) ?: return "Workflow not found."
        if (macro.steps.isEmpty()) return "Workflow '${macro.name}' has no steps."
        if (_macroState.value.isRecording) {
            _macroState.update { it.copy(isRecording = false) }
        }
        macroReplayJob?.cancel()

        macroReplayJob = ioScope.launch {
            if (!ensureConnectedForPlayback(macro.name)) {
                val msg = "ল্যাপটপ Bluetooth HID-এ কানেক্ট করা নেই! উপরের 'Connect Laptop' বা BT Remote ট্যাব থেকে ল্যাপটপ কানেক্ট করে আবার Repeat/Run চাপুন।"
                _macroState.update { it.copy(statusText = msg) }
                _state.update { it.copy(statusNote = msg) }
                return@launch
            }
            macroStore.incrementRunCount(macroId)
            isMacroReplaying = true
            try {
                var loopCount = 1
                do {
                    val liveMacro = macroStore.getById(macroId) ?: macro
                    val steps = liveMacro.steps
                    if (steps.isEmpty()) break
                    _macroState.update {
                        it.copy(
                            isRepeating = repeatForever,
                            isRunningOnce = !repeatForever,
                            activeMacroId = liveMacro.id,
                            activeMacroName = liveMacro.name,
                            currentLoopCount = loopCount,
                            totalSteps = steps.size
                        )
                    }
                    for ((index, step) in steps.withIndex()) {
                        if (!coroutineContext.isActive) break
                        if (!_state.value.isReadyToSend) {
                            _macroState.update {
                                it.copy(statusText = "Bluetooth disconnected — stopped '${liveMacro.name}'.")
                            }
                            return@launch
                        }
                        _macroState.update {
                            it.copy(
                                currentStepIndex = index + 1,
                                totalSteps = steps.size,
                                statusText = if (repeatForever) {
                                    "Loop #$loopCount • Step ${index + 1}/${steps.size}: ${step.displayTitle()}"
                                } else {
                                    "Running ${index + 1}/${steps.size}: ${step.displayTitle()}"
                                }
                            )
                        }
                        executeMacroStepBlocking(step)
                        delay(step.delayAfterMs.coerceIn(30L, 60000L))
                    }
                    loopCount++
                    if (repeatForever && coroutineContext.isActive) {
                        delay(120L)
                    }
                } while (repeatForever && coroutineContext.isActive)

                if (!repeatForever) {
                    _macroState.update {
                        it.copy(statusText = "Completed '${macro.name}' (${macro.steps.size} steps).")
                    }
                }
            } finally {
                isMacroReplaying = false
                _macroState.update {
                    it.copy(
                        isRepeating = false,
                        isRunningOnce = false,
                        isChainActive = false,
                        isChainWaiting = false,
                        activeChainIndex = 0,
                        totalChainItems = 0,
                        activeMacroId = null,
                        activeMacroName = null,
                        currentLoopCount = 0,
                        currentStepIndex = 0,
                        totalSteps = 0
                    )
                }
            }
        }
        val startMsg = if (repeatForever) {
            "Repeating '${macro.name}' on laptop until Stop Repeat Workflow is tapped."
        } else {
            "Running '${macro.name}' once on laptop..."
        }
        _state.update { it.copy(statusNote = startMsg) }
        return startMsg
    }

    // --- Sequential Multi-Workflow Chain Controls & Execution ---

    fun addWorkflowToChain(macroId: String, delayAfterMs: Long = 2000L): String {
        val macro = macroStore.getById(macroId) ?: return "Workflow not found."
        macroStore.appendToChain(macroId, delayAfterMs)
        val msg = "Added #${macro.sequenceNumber} '${macro.name}' to run sequence."
        _state.update { it.copy(statusNote = msg) }
        return msg
    }

    fun fillChainWithAllWorkflows(delayAfterMs: Long = 2000L): String {
        val count = macroStore.macros.value.size
        if (count == 0) return "Save at least 1 workflow first."
        macroStore.fillChainSequential(delayAfterMs)
        val msg = "Added all $count workflows in order (1 -> $count)."
        _state.update { it.copy(statusNote = msg) }
        return msg
    }

    fun moveChainItem(index: Int, delta: Int) {
        macroStore.moveChainItem(index, delta)
    }

    fun updateChainItemDelay(entryId: String, delayAfterMs: Long) {
        macroStore.updateChainItemDelay(entryId, delayAfterMs)
    }

    fun removeChainItem(entryId: String) {
        macroStore.removeChainItem(entryId)
    }

    fun clearMacroChain() {
        if (_macroState.value.isChainActive) {
            stopRepeatMacro("Cleared workflow sequence.")
        }
        macroStore.clearChain()
    }

    fun runMacroChainOnce(): String = launchChainPlayback(repeatForever = false)

    fun startRepeatMacroChain(): String = launchChainPlayback(repeatForever = true)

    private fun launchChainPlayback(repeatForever: Boolean): String {
        val initialChain = macroStore.chain.value
        val resolvedInitial = initialChain.mapNotNull { item ->
            macroStore.getById(item.macroId)?.takeIf { it.steps.isNotEmpty() }?.let { item to it }
        }
        if (resolvedInitial.isEmpty()) {
            val msg = "Add workflows to the Sequential Queue first."
            _macroState.update { it.copy(statusText = msg) }
            _state.update { it.copy(statusNote = msg) }
            return msg
        }
        if (_macroState.value.isRecording) {
            _macroState.update { it.copy(isRecording = false) }
        }
        macroReplayJob?.cancel()

        macroReplayJob = ioScope.launch {
            if (!ensureConnectedForPlayback("Workflow Sequence")) {
                val msg = "ল্যাপটপ Bluetooth HID-এ কানেক্ট করা নেই! উপরের 'Connect Laptop' বা BT Remote ট্যাব থেকে ল্যাপটপ কানেক্ট করে আবার চালান।"
                _macroState.update { it.copy(statusText = msg) }
                _state.update { it.copy(statusNote = msg) }
                return@launch
            }
            isMacroReplaying = true
            try {
                var loopCount = 1
                do {
                    val liveChain = macroStore.chain.value
                    val queue = liveChain.mapNotNull { item ->
                        macroStore.getById(item.macroId)?.takeIf { it.steps.isNotEmpty() }?.let { item to it }
                    }
                    if (queue.isEmpty()) break

                    for ((qIdx, pair) in queue.withIndex()) {
                        if (!coroutineContext.isActive) break
                        val chainItem = pair.first
                        val macro = macroStore.getById(pair.second.id) ?: pair.second
                        val steps = macro.steps
                        if (steps.isEmpty()) continue

                        macroStore.incrementRunCount(macro.id)
                        _macroState.update {
                            it.copy(
                                isRepeating = repeatForever,
                                isRunningOnce = !repeatForever,
                                isChainActive = true,
                                isChainWaiting = false,
                                activeChainIndex = qIdx + 1,
                                totalChainItems = queue.size,
                                activeMacroId = macro.id,
                                activeMacroName = "#${macro.sequenceNumber} ${macro.name}",
                                currentLoopCount = loopCount,
                                currentStepIndex = 0,
                                totalSteps = steps.size
                            )
                        }

                        for ((sIdx, step) in steps.withIndex()) {
                            if (!coroutineContext.isActive) break
                            if (!_state.value.isReadyToSend) {
                                _macroState.update {
                                    it.copy(statusText = "Bluetooth disconnected — stopped workflow sequence.")
                                }
                                return@launch
                            }
                            _macroState.update {
                                it.copy(
                                    currentStepIndex = sIdx + 1,
                                    totalSteps = steps.size,
                                    isChainWaiting = false,
                                    statusText = "Seq ${qIdx + 1}/${queue.size} (#${macro.sequenceNumber} ${macro.name}) • Step ${sIdx + 1}/${steps.size}: ${step.displayTitle()}"
                                )
                            }
                            executeMacroStepBlocking(step)
                            delay(step.delayAfterMs.coerceIn(30L, 60000L))
                        }

                        val hasAnotherAfter = (qIdx < queue.lastIndex) || repeatForever
                        val gapMs = (macroStore.chain.value.firstOrNull { it.entryId == chainItem.entryId }?.delayAfterMs
                            ?: chainItem.delayAfterMs).coerceIn(0L, 300_000L)
                        if (hasAnotherAfter && gapMs > 0L && coroutineContext.isActive) {
                            val nextPair = queue[(qIdx + 1) % queue.size]
                            val nextLabel = "#${nextPair.second.sequenceNumber} ${nextPair.second.name}"
                            _macroState.update {
                                it.copy(
                                    isChainWaiting = true,
                                    statusText = "Waiting ${formatDelaySec(gapMs)} before $nextLabel..."
                                )
                            }
                            delay(gapMs)
                        }
                    }
                    loopCount++
                } while (repeatForever && coroutineContext.isActive)

                if (!repeatForever) {
                    _macroState.update {
                        it.copy(statusText = "Completed workflow sequence (${resolvedInitial.size} workflows).")
                    }
                }
            } finally {
                isMacroReplaying = false
                _macroState.update {
                    it.copy(
                        isRepeating = false,
                        isRunningOnce = false,
                        isChainActive = false,
                        isChainWaiting = false,
                        activeChainIndex = 0,
                        totalChainItems = 0,
                        activeMacroId = null,
                        activeMacroName = null,
                        currentLoopCount = 0,
                        currentStepIndex = 0,
                        totalSteps = 0
                    )
                }
            }
        }

        val startMsg = if (repeatForever) {
            "Repeating workflow sequence (${resolvedInitial.size} workflows) until stopped."
        } else {
            "Running workflow sequence (${resolvedInitial.size} workflows) once..."
        }
        _state.update { it.copy(statusNote = startMsg) }
        return startMsg
    }

    fun stopRepeatMacro(reason: String = "Repeat Workflow stopped.") {
        macroReplayJob?.cancel()
        macroReplayJob = null
        isMacroReplaying = false
        _macroState.update {
            it.copy(
                isRepeating = false,
                isRunningOnce = false,
                isChainActive = false,
                isChainWaiting = false,
                activeChainIndex = 0,
                totalChainItems = 0,
                activeMacroId = null,
                activeMacroName = null,
                currentLoopCount = 0,
                currentStepIndex = 0,
                totalSteps = 0,
                statusText = reason
            )
        }
        _state.update { it.copy(statusNote = reason) }
    }

    fun updateMacroUniformClickDelay(macroId: String, delayMs: Long) {
        val current = macroStore.getById(macroId) ?: return
        val clamped = delayMs.coerceIn(100L, 60000L)
        val updatedSteps = current.steps.map { step ->
            if (step.isMoveOnly()) step else step.copy(delayAfterMs = clamped)
        }
        macroStore.updateMacro(
            current.copy(
                defaultClickDelayMs = clamped,
                steps = updatedSteps
            )
        )
        _macroState.update {
            it.copy(statusText = "Updated click delay for '${current.name}' to ${formatDelaySec(clamped)}.")
        }
    }

    fun updateMacroStepDelay(macroId: String, stepId: String, delayMs: Long) {
        val current = macroStore.getById(macroId) ?: return
        val clamped = delayMs.coerceIn(30L, 60000L)
        val updatedSteps = current.steps.map { step ->
            if (step.id == stepId) step.copy(delayAfterMs = clamped) else step
        }
        macroStore.updateMacro(current.copy(steps = updatedSteps))
    }

    fun removeMacroStep(macroId: String, stepId: String) {
        val current = macroStore.getById(macroId) ?: return
        val updatedSteps = current.steps.filterNot { it.id == stepId }
        if (updatedSteps.isEmpty()) {
            deleteMacro(macroId)
        } else {
            macroStore.updateMacro(current.copy(steps = updatedSteps))
        }
    }

    fun renameMacro(macroId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val current = macroStore.getById(macroId) ?: return
        macroStore.updateMacro(current.copy(name = clean))
    }

    fun deleteMacro(macroId: String) {
        if (_macroState.value.activeMacroId == macroId) {
            stopRepeatMacro("Deleted active workflow.")
        }
        macroStore.deleteMacro(macroId)
    }

    private fun recordMoveStep(dx: Int, dy: Int) {
        val now = System.currentTimeMillis()
        synchronized(macroRecordLock) {
            if (!_macroState.value.isRecording || isMacroReplaying) return
            val steps = _macroState.value.recordedSteps.toMutableList()
            val last = steps.lastOrNull()
            if (last != null && last.type == PcMacroStepType.MOVE && (now - lastMoveRecordedAtMs) < 350L) {
                steps[steps.lastIndex] = last.copy(dx = last.dx + dx, dy = last.dy + dy)
            } else {
                steps.add(
                    PcMacroStep(
                        type = PcMacroStepType.MOVE,
                        dx = dx,
                        dy = dy,
                        delayAfterMs = 80L
                    )
                )
            }
            lastMoveRecordedAtMs = now
            _macroState.update { it.copy(recordedSteps = steps) }
        }
    }

    private fun recordScrollStep(wheel: Int) {
        val now = System.currentTimeMillis()
        synchronized(macroRecordLock) {
            if (!_macroState.value.isRecording || isMacroReplaying) return
            val steps = _macroState.value.recordedSteps.toMutableList()
            val last = steps.lastOrNull()
            if (last != null &&
                last.type == PcMacroStepType.SCROLL &&
                (now - lastScrollRecordedAtMs) < 350L &&
                (last.wheel >= 0) == (wheel >= 0)
            ) {
                steps[steps.lastIndex] = last.copy(wheel = (last.wheel + wheel).coerceIn(-127, 127))
            } else {
                steps.add(
                    PcMacroStep(
                        type = PcMacroStepType.SCROLL,
                        wheel = wheel,
                        delayAfterMs = _macroState.value.defaultClickDelayMs
                    )
                )
            }
            lastScrollRecordedAtMs = now
            _macroState.update { it.copy(recordedSteps = steps) }
        }
    }

    private fun recordSimpleStep(
        type: PcMacroStepType,
        arg: String = "",
        pressEnter: Boolean = false
    ) {
        if (!_macroState.value.isRecording || isMacroReplaying) return
        synchronized(macroRecordLock) {
            if (!_macroState.value.isRecording || isMacroReplaying) return
            val step = PcMacroStep(
                type = type,
                arg = arg,
                pressEnter = pressEnter,
                delayAfterMs = _macroState.value.defaultClickDelayMs
            )
            _macroState.update { it.copy(recordedSteps = it.recordedSteps + step) }
        }
    }

    private suspend fun executeMacroStepBlocking(step: PcMacroStep) {
        sendMutex.withLock {
            when (step.type) {
                PcMacroStepType.MOVE -> sendMoveInterpolatedBlocking(step.dx, step.dy)
                PcMacroStepType.LEFT_CLICK -> {
                    sendMouseRaw(buttons = MOUSE_LEFT, dx = 0, dy = 0, wheel = 0)
                    delay(26L)
                    sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
                }
                PcMacroStepType.RIGHT_CLICK -> {
                    sendMouseRaw(buttons = MOUSE_RIGHT, dx = 0, dy = 0, wheel = 0)
                    delay(26L)
                    sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
                }
                PcMacroStepType.MIDDLE_CLICK -> {
                    sendMouseRaw(buttons = MOUSE_MIDDLE, dx = 0, dy = 0, wheel = 0)
                    delay(26L)
                    sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
                }
                PcMacroStepType.DOUBLE_CLICK -> {
                    repeat(2) {
                        sendMouseRaw(buttons = MOUSE_LEFT, dx = 0, dy = 0, wheel = 0)
                        delay(26L)
                        sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = 0)
                        delay(70L)
                    }
                }
                PcMacroStepType.SCROLL -> {
                    sendMouseRaw(buttons = 0, dx = 0, dy = 0, wheel = step.wheel.coerceIn(-127, 127))
                }
                PcMacroStepType.SHORTCUT -> {
                    val combo = resolveShortcutCombo(step.arg)
                    if (combo != null) {
                        sendKeyPressAndRelease(modifier = combo.first, keyCode = combo.second)
                    }
                }
                PcMacroStepType.SPECIAL_KEY -> {
                    val spec = resolveSpecialKeySpec(step.arg)
                    if (spec != null) {
                        sendKeyPressAndRelease(modifier = spec.first, keyCode = spec.second)
                    }
                }
                PcMacroStepType.TYPE_TEXT -> {
                    typeTextInternal(step.arg)
                    if (step.pressEnter) {
                        delay(35L)
                        sendKeyPressAndRelease(0, KEY_ENTER)
                    }
                }
                PcMacroStepType.CONSUMER -> {
                    val mask = resolveConsumerMask(step.arg)
                    if (mask != 0) {
                        sendConsumerPressAndRelease(mask)
                    }
                }
                PcMacroStepType.PC_LAUNCH -> {
                    sendKeyPressAndRelease(MOD_GUI, KEY_R)
                    delay(420L)
                    typeTextInternal(step.arg)
                    delay(60L)
                    sendKeyPressAndRelease(0, KEY_ENTER)
                }
                PcMacroStepType.PRESET_WORKFLOW -> {
                    when (step.arg) {
                        "copy_switch_paste" -> {
                            sendKeyPressAndRelease(MOD_CTRL, KEY_C)
                            delay(160L)
                            sendKeyPressAndRelease(MOD_ALT, KEY_TAB)
                            delay(420L)
                            sendKeyPressAndRelease(MOD_CTRL, KEY_V)
                        }
                        "select_all_copy" -> {
                            sendKeyPressAndRelease(MOD_CTRL, KEY_A)
                            delay(120L)
                            sendKeyPressAndRelease(MOD_CTRL, KEY_C)
                        }
                    }
                }
            }
        }
    }

    private suspend fun sendMoveInterpolatedBlocking(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        val maxAxis = max(abs(dx), abs(dy))
        val chunks = max(1, (maxAxis + 39) / 40)
        var sentX = 0
        var sentY = 0
        for (i in 1..chunks) {
            if (!coroutineContext.isActive) return
            val targetX = (dx.toFloat() * i / chunks).roundToInt()
            val targetY = (dy.toFloat() * i / chunks).roundToInt()
            var stepX = targetX - sentX
            var stepY = targetY - sentY
            while (stepX != 0 || stepY != 0) {
                val px = stepX.coerceIn(-127, 127)
                val py = stepY.coerceIn(-127, 127)
                sendMouseRaw(buttons = 0, dx = px, dy = py, wheel = 0)
                stepX -= px
                stepY -= py
            }
            sentX = targetX
            sentY = targetY
            if (i < chunks) delay(12L)
        }
    }

    private fun resolveShortcutCombo(shortcutId: String): Pair<Int, Int>? = when (shortcutId.lowercase(Locale.ROOT)) {
        "copy", "ctrl_c" -> MOD_CTRL to KEY_C
        "paste", "ctrl_v" -> MOD_CTRL to KEY_V
        "cut", "ctrl_x" -> MOD_CTRL to KEY_X
        "select_all", "ctrl_a" -> MOD_CTRL to KEY_A
        "undo", "ctrl_z" -> MOD_CTRL to KEY_Z
        "redo", "ctrl_y" -> MOD_CTRL to KEY_Y
        "save", "ctrl_s" -> MOD_CTRL to KEY_S
        "close_tab", "ctrl_w" -> MOD_CTRL to KEY_W
        "alt_tab" -> MOD_ALT to KEY_TAB
        "alt_f4" -> MOD_ALT to KEY_F4
        "win_run", "win_r" -> MOD_GUI to KEY_R
        "desktop", "win_d" -> MOD_GUI to KEY_D
        "lock", "win_l" -> MOD_GUI to KEY_L
        "explorer", "win_e" -> MOD_GUI to KEY_E
        "task_mgr" -> (MOD_CTRL or MOD_SHIFT) to KEY_ESC
        else -> null
    }

    private fun resolveSpecialKeySpec(keyName: String): Pair<Int, Int>? = when (keyName.uppercase(Locale.ROOT)) {
        "ENTER" -> 0 to KEY_ENTER
        "ESC" -> 0 to KEY_ESC
        "BACKSPACE" -> 0 to KEY_BACKSPACE
        "TAB" -> 0 to KEY_TAB
        "SPACE" -> 0 to KEY_SPACE
        "DELETE" -> 0 to KEY_DELETE
        "UP" -> 0 to KEY_UP
        "DOWN" -> 0 to KEY_DOWN
        "LEFT" -> 0 to KEY_LEFT
        "RIGHT" -> 0 to KEY_RIGHT
        "HOME" -> 0 to KEY_HOME
        "PAGE_UP" -> 0 to KEY_PAGE_UP
        "END" -> 0 to KEY_END
        "PAGE_DOWN" -> 0 to KEY_PAGE_DOWN
        "WIN" -> MOD_GUI to 0
        "F5" -> 0 to KEY_F5
        "F11" -> 0 to KEY_F11
        else -> null
    }

    private fun resolveConsumerMask(actionId: String): Int = when (actionId.lowercase(Locale.ROOT)) {
        "vol_up", "camera_shutter" -> CONSUMER_VOL_UP
        "vol_down" -> CONSUMER_VOL_DOWN
        "mute" -> CONSUMER_MUTE
        "play_pause" -> CONSUMER_PLAY_PAUSE
        "next" -> CONSUMER_NEXT_TRACK
        "prev" -> CONSUMER_PREV_TRACK
        "stop" -> CONSUMER_STOP
        "home" -> CONSUMER_HOME
        "back" -> CONSUMER_BACK
        "search" -> CONSUMER_SEARCH
        "menu" -> CONSUMER_MENU
        "power" -> CONSUMER_POWER
        else -> 0
    }

    private fun formatDelaySec(delayMs: Long): String {
        val sec = delayMs / 1000.0
        return if (delayMs % 1000L == 0L) "${delayMs / 1000L}s" else String.format(Locale.US, "%.1fs", sec)
    }

    // --- Low-Level HID Frame Dispatch ---

    private suspend fun typeTextInternal(text: String) {
        for (ch in text) {
            val pair = asciiToHid(ch) ?: continue
            sendKeyPressAndRelease(modifier = pair.first, keyCode = pair.second)
            delay(18L)
        }
    }

    private suspend fun sendKeyPressAndRelease(modifier: Int, keyCode: Int) {
        val pressFrame = byteArrayOf(
            modifier.toByte(),
            0x00,
            keyCode.toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            0x00
        )
        sendKeyboardRaw(pressFrame)
        delay(22L)
        sendKeyboardRaw(EMPTY_KEYBOARD_FRAME)
    }

    private fun sendKeyboardRaw(frame: ByteArray) {
        val host = connectedHost
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && host != null && hasBluetoothPermissions()) {
            val hid = hidProxy as? BluetoothHidDevice
            if (hid != null) {
                sendReportApi28(hid, host, REPORT_ID_KEYBOARD, frame)
                return
            }
        }
        if (checkUsbHidGadgetWritable()) {
            writeUsbHidFile("/dev/hidg0", frame)
        }
    }

    private suspend fun sendConsumerPressAndRelease(bitMask: Int) {
        val pressFrame = byteArrayOf(
            (bitMask and 0xFF).toByte(),
            ((bitMask ushr 8) and 0xFF).toByte()
        )
        sendConsumerRaw(pressFrame)
        delay(28L)
        sendConsumerRaw(EMPTY_CONSUMER_FRAME)
    }

    private fun sendConsumerRaw(frame: ByteArray) {
        val host = connectedHost
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && host != null && hasBluetoothPermissions()) {
            val hid = hidProxy as? BluetoothHidDevice
            if (hid != null) {
                sendReportApi28(hid, host, REPORT_ID_CONSUMER, frame)
                return
            }
        }
    }

    private fun sendMouseRaw(buttons: Int, dx: Int, dy: Int, wheel: Int) {
        val frame = byteArrayOf(
            buttons.toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()
        )
        val host = connectedHost
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && host != null && hasBluetoothPermissions()) {
            val hid = hidProxy as? BluetoothHidDevice
            if (hid != null) {
                sendReportApi28(hid, host, REPORT_ID_MOUSE, frame)
                return
            }
        }
        if (checkUsbHidGadgetWritable()) {
            writeUsbHidFile("/dev/hidg1", frame)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun sendReportApi28(hid: BluetoothHidDevice, host: BluetoothDevice, reportId: Int, frame: ByteArray) {
        try {
            hid.sendReport(host, reportId, frame)
        } catch (e: Exception) {
            Log.w(TAG, "sendReport failed for id=$reportId", e)
        }
    }

    private fun writeUsbHidFile(path: String, frame: ByteArray) {
        try {
            FileOutputStream(File(path)).use { out ->
                out.write(frame)
                out.flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "USB HID write failed on $path", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun isBluetoothEnabledSafely(adapter: BluetoothAdapter): Boolean {
        return try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun classifyHostDevice(device: BluetoothDevice): Pair<String, String> {
        return try {
            val nameLower = device.name?.lowercase(Locale.ROOT).orEmpty()
            val devClass = device.bluetoothClass
            val major = devClass?.majorDeviceClass
            val fullClass = devClass?.deviceClass
            when {
                nameLower.contains("tv") || nameLower.contains("bravia") ||
                    nameLower.contains("webos") || nameLower.contains("tizen") ||
                    nameLower.contains("mi box") || nameLower.contains("fire stick") -> "Smart TV / Display" to "tv"
                nameLower.contains("airpod") || nameLower.contains("buds") ||
                    nameLower.contains("hoco") || nameLower.contains("jbl") ||
                    nameLower.contains("headphone") || nameLower.contains("speaker") ||
                    nameLower.contains("earpod") || nameLower.contains("tws") -> "Speaker / Audio" to "audio"
                major == BluetoothClass.Device.Major.COMPUTER -> "PC / Laptop" to "computer"
                major == BluetoothClass.Device.Major.PHONE -> "Phone / Tablet" to "phone"
                major == BluetoothClass.Device.Major.AUDIO_VIDEO -> when (fullClass) {
                    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
                    BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
                    BluetoothClass.Device.AUDIO_VIDEO_VCR -> "Smart TV / Display" to "tv"
                    else -> "Speaker / Audio" to "audio"
                }
                major == BluetoothClass.Device.Major.WEARABLE -> "Wearable" to "other"
                else -> "Bluetooth Device" to "other"
            }
        } catch (_: SecurityException) {
            "Bluetooth Device" to "other"
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBondedHostsSafely(adapter: BluetoothAdapter?): List<BondedHostInfo> {
        if (adapter == null || !hasBluetoothPermissions()) return emptyList()
        return try {
            val connectedAddr = connectedHost?.address
            adapter.bondedDevices.orEmpty().map { dev ->
                val (kind, category) = classifyHostDevice(dev)
                BondedHostInfo(
                    name = dev.name ?: dev.address,
                    address = dev.address,
                    isConnected = dev.address == connectedAddr,
                    kindLabel = kind,
                    category = category
                )
            }.sortedByDescending { it.isConnected }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDeviceNameSafely(device: BluetoothDevice?): String? {
        if (device == null || !hasBluetoothPermissions()) return null
        return try {
            device.name ?: device.address
        } catch (_: Exception) {
            device.address
        }
    }

    private fun asciiToHid(ch: Char): Pair<Int, Int>? {
        return when (ch) {
            in 'a'..'z' -> 0 to (0x04 + (ch - 'a'))
            in 'A'..'Z' -> MOD_SHIFT to (0x04 + (ch - 'A'))
            '1' -> 0 to 0x1E
            '2' -> 0 to 0x1F
            '3' -> 0 to 0x20
            '4' -> 0 to 0x21
            '5' -> 0 to 0x22
            '6' -> 0 to 0x23
            '7' -> 0 to 0x24
            '8' -> 0 to 0x25
            '9' -> 0 to 0x26
            '0' -> 0 to 0x27
            '!' -> MOD_SHIFT to 0x1E
            '@' -> MOD_SHIFT to 0x1F
            '#' -> MOD_SHIFT to 0x20
            '$' -> MOD_SHIFT to 0x21
            '%' -> MOD_SHIFT to 0x22
            '^' -> MOD_SHIFT to 0x23
            '&' -> MOD_SHIFT to 0x24
            '*' -> MOD_SHIFT to 0x25
            '(' -> MOD_SHIFT to 0x26
            ')' -> MOD_SHIFT to 0x27
            '\n', '\r' -> 0 to KEY_ENTER
            '\t' -> 0 to KEY_TAB
            ' ' -> 0 to KEY_SPACE
            '-' -> 0 to 0x2D
            '_' -> MOD_SHIFT to 0x2D
            '=' -> 0 to 0x2E
            '+' -> MOD_SHIFT to 0x2E
            '[' -> 0 to 0x2F
            '{' -> MOD_SHIFT to 0x2F
            ']' -> 0 to 0x30
            '}' -> MOD_SHIFT to 0x30
            '\\' -> 0 to 0x31
            '|' -> MOD_SHIFT to 0x31
            ';' -> 0 to 0x33
            ':' -> MOD_SHIFT to 0x33
            '\'' -> 0 to 0x34
            '"' -> MOD_SHIFT to 0x34
            '`' -> 0 to 0x35
            '~' -> MOD_SHIFT to 0x35
            ',' -> 0 to 0x36
            '<' -> MOD_SHIFT to 0x36
            '.' -> 0 to 0x37
            '>' -> MOD_SHIFT to 0x37
            '/' -> 0 to 0x38
            '?' -> MOD_SHIFT to 0x38
            else -> null
        }
    }

    companion object {
        private const val TAG = "PcHidController"
        private const val REPORT_ID_KEYBOARD = 1
        private const val REPORT_ID_MOUSE = 2
        private const val REPORT_ID_CONSUMER = 3

        const val MOUSE_LEFT = 0x01
        const val MOUSE_RIGHT = 0x02
        const val MOUSE_MIDDLE = 0x04

        private const val CONSUMER_VOL_UP = 0x0001
        private const val CONSUMER_VOL_DOWN = 0x0002
        private const val CONSUMER_MUTE = 0x0004
        private const val CONSUMER_PLAY_PAUSE = 0x0008
        private const val CONSUMER_NEXT_TRACK = 0x0010
        private const val CONSUMER_PREV_TRACK = 0x0020
        private const val CONSUMER_STOP = 0x0040
        private const val CONSUMER_HOME = 0x0080
        private const val CONSUMER_BACK = 0x0100
        private const val CONSUMER_SEARCH = 0x0200
        private const val CONSUMER_MENU = 0x0400
        private const val CONSUMER_POWER = 0x0800

        private const val MOD_CTRL = 0x01
        private const val MOD_SHIFT = 0x02
        private const val MOD_ALT = 0x04
        private const val MOD_GUI = 0x08

        private const val KEY_A = 0x04
        private const val KEY_B = 0x05
        private const val KEY_C = 0x06
        private const val KEY_D = 0x07
        private const val KEY_E = 0x08
        private const val KEY_I = 0x0C
        private const val KEY_L = 0x0F
        private const val KEY_R = 0x15
        private const val KEY_S = 0x16
        private const val KEY_V = 0x19
        private const val KEY_W = 0x1A
        private const val KEY_X = 0x1B
        private const val KEY_Y = 0x1C
        private const val KEY_Z = 0x1D

        private const val KEY_ENTER = 0x28
        private const val KEY_ESC = 0x29
        private const val KEY_BACKSPACE = 0x2A
        private const val KEY_TAB = 0x2B
        private const val KEY_SPACE = 0x2C
        private const val KEY_F4 = 0x3D
        private const val KEY_F5 = 0x3E
        private const val KEY_F11 = 0x44
        private const val KEY_HOME = 0x4A
        private const val KEY_PAGE_UP = 0x4B
        private const val KEY_DELETE = 0x4C
        private const val KEY_END = 0x4D
        private const val KEY_PAGE_DOWN = 0x4E
        private const val KEY_RIGHT = 0x4F
        private const val KEY_LEFT = 0x50
        private const val KEY_DOWN = 0x51
        private const val KEY_UP = 0x52

        private val EMPTY_KEYBOARD_FRAME = ByteArray(8)
        private val EMPTY_CONSUMER_FRAME = ByteArray(2)

        private val HID_REPORT_DESCRIPTOR = byteArrayOf(
            // Report ID 1: Standard Keyboard
            0x05, 0x01,
            0x09, 0x06,
            0xA1.toByte(), 0x01,
            0x85.toByte(), 0x01,
            0x05, 0x07,
            0x19, 0xE0.toByte(),
            0x29, 0xE7.toByte(),
            0x15, 0x00,
            0x25, 0x01,
            0x75, 0x01,
            0x95.toByte(), 0x08,
            0x81.toByte(), 0x02,
            0x95.toByte(), 0x01,
            0x75, 0x08,
            0x81.toByte(), 0x01,
            0x95.toByte(), 0x06,
            0x75, 0x08,
            0x15, 0x00,
            0x25, 0x65,
            0x05, 0x07,
            0x19, 0x00,
            0x29, 0x65,
            0x81.toByte(), 0x00,
            0xC0.toByte(),

            // Report ID 2: Standard Relative Mouse
            0x05, 0x01,
            0x09, 0x02,
            0xA1.toByte(), 0x01,
            0x85.toByte(), 0x02,
            0x09, 0x01,
            0xA1.toByte(), 0x00,
            0x05, 0x09,
            0x19, 0x01,
            0x29, 0x03,
            0x15, 0x00,
            0x25, 0x01,
            0x95.toByte(), 0x03,
            0x75, 0x01,
            0x81.toByte(), 0x02,
            0x95.toByte(), 0x01,
            0x75, 0x05,
            0x81.toByte(), 0x01,
            0x05, 0x01,
            0x09, 0x30,
            0x09, 0x31,
            0x09, 0x38,
            0x15, 0x81.toByte(),
            0x25, 0x7F,
            0x75, 0x08,
            0x95.toByte(), 0x03,
            0x81.toByte(), 0x06,
            0xC0.toByte(),
            0xC0.toByte(),

            // Report ID 3: Consumer Control (Media, Volume, TV / Phone Navigation)
            0x05, 0x0C,
            0x09, 0x01,
            0xA1.toByte(), 0x01,
            0x85.toByte(), 0x03,
            0x15, 0x00,
            0x25, 0x01,
            0x75, 0x01,
            0x95.toByte(), 0x0C,
            0x0A, 0xE9.toByte(), 0x00, // Volume Up
            0x0A, 0xEA.toByte(), 0x00, // Volume Down
            0x0A, 0xE2.toByte(), 0x00, // Mute
            0x0A, 0xCD.toByte(), 0x00, // Play/Pause
            0x0A, 0xB5.toByte(), 0x00, // Next Track
            0x0A, 0xB6.toByte(), 0x00, // Previous Track
            0x0A, 0xB7.toByte(), 0x00, // Stop
            0x0A, 0x23, 0x02,          // AC Home
            0x0A, 0x24, 0x02,          // AC Back
            0x0A, 0x21, 0x02,          // AC Search
            0x0A, 0x40, 0x00,          // Menu
            0x0A, 0x30, 0x00,          // Power
            0x81.toByte(), 0x02,
            0x75, 0x01,
            0x95.toByte(), 0x04,       // 4 padding bits -> 16-bit (2 bytes) report
            0x81.toByte(), 0x03,
            0xC0.toByte()
        )

        @Volatile
        private var INSTANCE: PcHidController? = null

        fun getInstance(context: Context): PcHidController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: PcHidController(context).also { INSTANCE = it }
            }
        }
    }
}
