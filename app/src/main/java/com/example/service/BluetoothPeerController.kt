package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.core.LocalJsonStore
import com.example.core.MyraPreferences
import com.example.core.PersonalProfileJson
import com.example.core.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.UUID

enum class PeerLinkState {
    DISCONNECTED,
    LISTENING_RECEIVER,
    CONNECTING,
    CONNECTED_CONTROLLER,
    CONNECTED_RECEIVER
}

data class PairedBluetoothPhone(
    val name: String,
    val address: String,
    val kindLabel: String = "Device",
    val isAudioDevice: Boolean = false,
    val category: String = "other"
)

data class DiscoveredBluetoothDevice(
    val name: String,
    val address: String,
    val kindLabel: String,
    val isAudioDevice: Boolean,
    val isBonded: Boolean,
    val category: String = "other"
)

data class BluetoothVoiceActionResult(
    val success: Boolean,
    val replyText: String,
    val actionNote: String? = null
)

class BluetoothPeerController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val btPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _linkState = MutableStateFlow(PeerLinkState.DISCONNECTED)
    val linkState: StateFlow<PeerLinkState> = _linkState.asStateFlow()

    private val _connectedPeerName = MutableStateFlow<String?>(null)
    val connectedPeerName: StateFlow<String?> = _connectedPeerName.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<PairedBluetoothPhone>>(emptyList())
    val pairedDevices: StateFlow<List<PairedBluetoothPhone>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredBluetoothDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _statusNote = MutableStateFlow<String?>(null)
    val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

    private val _lastRemoteActivity = MutableStateFlow<String?>(null)
    val lastRemoteActivity: StateFlow<String?> = _lastRemoteActivity.asStateFlow()

    private val _connectedAudioAddresses = MutableStateFlow<Set<String>>(emptySet())
    val connectedAudioAddresses: StateFlow<Set<String>> = _connectedAudioAddresses.asStateFlow()

    private val _connectingAudioAddress = MutableStateFlow<String?>(null)
    val connectingAudioAddress: StateFlow<String?> = _connectingAudioAddress.asStateFlow()

    private val _remoteScreenBitmap = MutableStateFlow<Bitmap?>(null)
    val remoteScreenBitmap: StateFlow<Bitmap?> = _remoteScreenBitmap.asStateFlow()

    private val _remoteScreenUpdatedAtMs = MutableStateFlow(0L)
    val remoteScreenUpdatedAtMs: StateFlow<Long> = _remoteScreenUpdatedAtMs.asStateFlow()

    private val _isScreenMirrorActive = MutableStateFlow(false)
    val isScreenMirrorActive: StateFlow<Boolean> = _isScreenMirrorActive.asStateFlow()

    private var audioTimeoutJob: Job? = null
    private var screenPollJob: Job? = null
    private var screenUnavailableReported = false

    private var serverSocket: BluetoothServerSocket? = null
    private var activeSocket: BluetoothSocket? = null
    private var writer: BufferedWriter? = null
    private var ioJob: Job? = null

    private var receiverRegistered = false
    private var pendingAutoConnectAddress: String? = null
    private var pendingAutoConnectMode: String = "" // "audio", "peer", "hid"
    private var onHidBondSuccess: ((String) -> Unit)? = null

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    val addr = device.address ?: return
                    val name = safeDeviceName(device)
                    val bonded = try {
                        device.bondState == BluetoothDevice.BOND_BONDED
                    } catch (_: SecurityException) {
                        false
                    }
                    val (kind, isAudio, category) = classifyDeviceDetailed(device)
                    val entry = DiscoveredBluetoothDevice(
                        name = name,
                        address = addr,
                        kindLabel = kind,
                        isAudioDevice = isAudio,
                        isBonded = bonded,
                        category = category
                    )
                    val current = _discoveredDevices.value.toMutableList()
                    val existingIdx = current.indexOfFirst { it.address == addr }
                    if (existingIdx >= 0) {
                        current[existingIdx] = entry
                    } else {
                        current.add(entry)
                    }
                    _discoveredDevices.value = current.sortedByDescending { !it.name.startsWith("Device (") }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                    if (_discoveredDevices.value.isEmpty() && _statusNote.value?.contains("Scanning") == true) {
                        _statusNote.value = "Scan complete. Make the other device Bluetooth-visible and tap Scan again."
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val name = safeDeviceName(device)
                    when (bondState) {
                        BluetoothDevice.BOND_BONDING -> {
                            _statusNote.value = "Pairing with $name..."
                        }
                        BluetoothDevice.BOND_BONDED -> {
                            refreshPairedDevices()
                            _discoveredDevices.value = _discoveredDevices.value.map {
                                if (it.address == device.address) it.copy(isBonded = true, name = name) else it
                            }
                            _statusNote.value = "Paired with $name!"
                            if (pendingAutoConnectAddress == device.address) {
                                val mode = pendingAutoConnectMode
                                val hidCallback = onHidBondSuccess
                                pendingAutoConnectAddress = null
                                pendingAutoConnectMode = ""
                                onHidBondSuccess = null
                                when (mode) {
                                    "audio" -> connectAudioOrClassicDevice(device.address)
                                    "hid" -> hidCallback?.invoke(device.address)
                                    else -> connectToPeer(device.address)
                                }
                            }
                        }
                        BluetoothDevice.BOND_NONE -> {
                            if (pendingAutoConnectAddress == device.address) {
                                pendingAutoConnectAddress = null
                                pendingAutoConnectMode = ""
                                onHidBondSuccess = null
                                _statusNote.value = "Pairing cancelled or rejected by $name."
                            }
                        }
                    }
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val device = extractBluetoothDevice(intent)
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                    val addr = device?.address
                    val name = device?.let { safeDeviceName(it) } ?: "Audio device"
                    if (addr != null) {
                        when (state) {
                            BluetoothProfile.STATE_CONNECTED -> {
                                audioTimeoutJob?.cancel()
                                audioTimeoutJob = null
                                _connectingAudioAddress.value = null
                                _connectedAudioAddresses.value = _connectedAudioAddresses.value + addr
                                _statusNote.value = "Connected Bluetooth Audio to $name!"
                            }
                            BluetoothProfile.STATE_CONNECTING -> {
                                _connectingAudioAddress.value = addr
                                _statusNote.value = "Connecting Bluetooth Audio to $name..."
                            }
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                if (_connectingAudioAddress.value == addr) {
                                    audioTimeoutJob?.cancel()
                                    audioTimeoutJob = null
                                    _connectingAudioAddress.value = null
                                }
                                _connectedAudioAddresses.value = _connectedAudioAddresses.value - addr
                                refreshAudioConnectionStates()
                            }
                        }
                    } else {
                        refreshAudioConnectionStates()
                    }
                }
            }
        }
    }

    private fun ensureReceiverRegistered() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(
                appContext,
                discoveryReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register Bluetooth receiver", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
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
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: "Device (${device.address.takeLast(5)})"
        } catch (_: SecurityException) {
            "Device (${device.address.takeLast(5)})"
        }
    }

    @SuppressLint("MissingPermission")
    private fun classifyDeviceDetailed(device: BluetoothDevice): Triple<String, Boolean, String> {
        return try {
            val nameLower = device.name?.lowercase(Locale.ROOT).orEmpty()
            val devClass = device.bluetoothClass
            val major = devClass?.majorDeviceClass
            val fullClass = devClass?.deviceClass
            when {
                nameLower.contains("tv") || nameLower.contains("bravia") ||
                    nameLower.contains("webos") || nameLower.contains("tizen") ||
                    nameLower.contains("mi box") || nameLower.contains("fire stick") ->
                    Triple("Smart TV / Display", true, "tv")
                nameLower.contains("airpod") || nameLower.contains("buds") ||
                    nameLower.contains("hoco") || nameLower.contains("jbl") ||
                    nameLower.contains("headphone") || nameLower.contains("speaker") ||
                    nameLower.contains("earpod") || nameLower.contains("tws") ->
                    Triple("Speaker / Audio", true, "audio")
                major == BluetoothClass.Device.Major.AUDIO_VIDEO -> when (fullClass) {
                    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
                    BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
                    BluetoothClass.Device.AUDIO_VIDEO_VCR -> Triple("Smart TV / Display", true, "tv")
                    else -> Triple("Speaker / Audio", true, "audio")
                }
                major == BluetoothClass.Device.Major.PHONE -> Triple("Phone / Tablet", false, "phone")
                major == BluetoothClass.Device.Major.COMPUTER -> Triple("PC / Laptop", false, "computer")
                major == BluetoothClass.Device.Major.WEARABLE -> Triple("Smartwatch", false, "wearable")
                major == BluetoothClass.Device.Major.PERIPHERAL -> Triple("Input Device", false, "other")
                else -> Triple("Bluetooth Device", false, "other")
            }
        } catch (_: SecurityException) {
            Triple("Bluetooth Device", false, "other")
        }
    }

    @SuppressLint("MissingPermission")
    private fun classifyDevice(device: BluetoothDevice): Pair<String, Boolean> {
        val (kind, isAudio, _) = classifyDeviceDetailed(device)
        return kind to isAudio
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices(): List<PairedBluetoothPhone> {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Grant Bluetooth permission to see paired devices."
            _pairedDevices.value = emptyList()
            return emptyList()
        }
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _statusNote.value = "Bluetooth is not supported on this device."
            _pairedDevices.value = emptyList()
            return emptyList()
        }
        val list = try {
            adapter.bondedDevices.orEmpty()
                .map { dev ->
                    val (kind, isAudio, category) = classifyDeviceDetailed(dev)
                    PairedBluetoothPhone(
                        name = safeDeviceName(dev),
                        address = dev.address,
                        kindLabel = kind,
                        isAudioDevice = isAudio,
                        category = category
                    )
                }
                .sortedBy { it.name.lowercase() }
        } catch (e: SecurityException) {
            _statusNote.value = "Bluetooth permission required: ${e.message}"
            emptyList()
        }
        _pairedDevices.value = list
        refreshAudioConnectionStates()
        return list
    }

    @SuppressLint("MissingPermission")
    fun refreshAudioConnectionStates() {
        val adapter = bluetoothAdapter ?: return
        if (!hasBluetoothPermission() || !adapter.isEnabled) {
            _connectedAudioAddresses.value = emptySet()
            return
        }
        ensureReceiverRegistered()
        val a2dpFound = mutableSetOf<String>()
        val headsetFound = mutableSetOf<String>()
        try {
            adapter.getProfileProxy(
                appContext,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        try {
                            proxy.connectedDevices?.forEach { a2dpFound.add(it.address) }
                            _connectedAudioAddresses.value = a2dpFound + headsetFound
                        } catch (_: Exception) {
                        } finally {
                            try { adapter.closeProfileProxy(profile, proxy) } catch (_: Exception) {}
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) = Unit
                },
                BluetoothProfile.A2DP
            )
            adapter.getProfileProxy(
                appContext,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        try {
                            proxy.connectedDevices?.forEach { headsetFound.add(it.address) }
                            _connectedAudioAddresses.value = a2dpFound + headsetFound
                        } catch (_: Exception) {
                        } finally {
                            try { adapter.closeProfileProxy(profile, proxy) } catch (_: Exception) {}
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) = Unit
                },
                BluetoothProfile.HEADSET
            )
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun startNearbyScan() {
        if (!hasBluetoothPermission() || !hasScanPermission()) {
            _statusNote.value = "Grant Nearby Devices / Scan permission first."
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _statusNote.value = "Please turn ON Bluetooth first."
            return
        }
        ensureReceiverRegistered()
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            _discoveredDevices.value = emptyList()
            val started = adapter.startDiscovery()
            _isScanning.value = started
            _statusNote.value = if (started) {
                "Scanning nearby Bluetooth devices (phones, speakers, TVs, PCs)..."
            } else {
                "Could not start Bluetooth scan. Ensure Location/Bluetooth is enabled."
            }
        } catch (e: SecurityException) {
            _isScanning.value = false
            _statusNote.value = "Scan permission missing: ${e.localizedMessage}"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopNearbyScan() {
        if (!hasScanPermission()) return
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {
        }
        _isScanning.value = false
    }

    fun buildDiscoverableIntent(seconds: Int = 180): Intent {
        return Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, seconds)
        }
    }

    @SuppressLint("MissingPermission")
    fun pairAndConnect(address: String, asAudioProfile: Boolean) {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Grant Bluetooth permission first."
            return
        }
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) {
            _statusNote.value = "Turn ON Bluetooth first."
            return
        }
        ensureReceiverRegistered()
        if (hasScanPermission()) {
            try {
                adapter.cancelDiscovery()
                _isScanning.value = false
            } catch (_: Exception) {
            }
        }
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            _statusNote.value = "Invalid Bluetooth address."
            return
        }
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        if (bonded) {
            if (asAudioProfile) {
                connectAudioOrClassicDevice(address)
            } else {
                connectToPeer(address)
            }
            return
        }

        pendingAutoConnectAddress = address
        pendingAutoConnectMode = if (asAudioProfile) "audio" else "peer"
        onHidBondSuccess = null
        val ok = try {
            device.createBond()
        } catch (e: Exception) {
            _statusNote.value = "Pairing start failed: ${e.localizedMessage}"
            false
        }
        if (ok) {
            _statusNote.value = "Pairing request sent to ${safeDeviceName(device)} — accept the popup on both devices."
        } else {
            pendingAutoConnectAddress = null
            pendingAutoConnectMode = ""
            _statusNote.value = "Could not start pairing directly. Open BT Settings to pair manually."
        }
    }

    @SuppressLint("MissingPermission")
    fun pairForHidDevice(address: String, onPaired: (String) -> Unit) {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Grant Bluetooth permission first."
            return
        }
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) {
            _statusNote.value = "Turn ON Bluetooth first."
            return
        }
        ensureReceiverRegistered()
        if (hasScanPermission()) {
            try {
                adapter.cancelDiscovery()
                _isScanning.value = false
            } catch (_: Exception) {
            }
        }
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            _statusNote.value = "Invalid Bluetooth address."
            return
        }
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        if (bonded) {
            onPaired(address)
            return
        }

        pendingAutoConnectAddress = address
        pendingAutoConnectMode = "hid"
        onHidBondSuccess = onPaired
        val ok = try {
            device.createBond()
        } catch (e: Exception) {
            _statusNote.value = "Pairing start failed: ${e.localizedMessage}"
            false
        }
        if (ok) {
            _statusNote.value = "Pairing with ${safeDeviceName(device)} — accept the Bluetooth prompt on both devices."
        } else {
            pendingAutoConnectAddress = null
            pendingAutoConnectMode = ""
            onHidBondSuccess = null
            _statusNote.value = "Could not start pairing directly. Open BT Settings to pair."
        }
    }

    @SuppressLint("MissingPermission")
    fun connectAudioOrClassicDevice(address: String, allowBondFallback: Boolean = true) {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Grant Bluetooth Connect permission first."
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _statusNote.value = "Turn ON Bluetooth first."
            return
        }
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            _statusNote.value = "Invalid device address."
            return
        }
        val isBonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        if (!isBonded && allowBondFallback) {
            pairAndConnect(address, asAudioProfile = true)
            return
        }

        ensureReceiverRegistered()
        if (hasScanPermission()) {
            try {
                adapter.cancelDiscovery()
                _isScanning.value = false
            } catch (_: Exception) {
            }
        }
        val name = safeDeviceName(device)
        val (_, isAudio, category) = classifyDeviceDetailed(device)
        if (!isAudio && category == "phone") {
            connectToPeer(address)
            return
        }

        rememberLastTarget(address, name, if (isAudio) "audio" else category)
        audioTimeoutJob?.cancel()
        _connectingAudioAddress.value = address
        _statusNote.value = if (isBonded) {
            "Connecting Bluetooth Audio to $name..."
        } else {
            "পেয়ার ছাড়াই $name-এ ফোর্স অডিও কানেক্ট চেষ্টা করছি..."
        }

        audioTimeoutJob = scope.launch {
            delay(8000L)
            if (_connectingAudioAddress.value == address && address !in _connectedAudioAddresses.value) {
                _connectingAudioAddress.value = null
                _statusNote.value = if (isBonded) {
                    "$name didn't respond — make sure it is powered ON and nearby."
                } else {
                    "পেয়ার ছাড়া $name সাড়া দেয়নি। স্পিকার/হেডসেটে Android প্রথমবার ১ বার Pair চায় — পাশে 'Pair' চাপুন।"
                }
            }
        }

        val a2dpListener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try {
                    val alreadyConnected = proxy.connectedDevices?.any { it.address == address } == true
                    if (alreadyConnected) {
                        audioTimeoutJob?.cancel()
                        _connectingAudioAddress.value = null
                        _connectedAudioAddresses.value = _connectedAudioAddresses.value + address
                        _statusNote.value = "Connected Bluetooth Audio to $name!"
                        return
                    }
                    val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                    val ok = connectMethod.invoke(proxy, device) as? Boolean ?: false
                    if (ok) {
                        _statusNote.value = if (isBonded) {
                            "Connecting Bluetooth Audio to $name..."
                        } else {
                            "Force-connecting Audio to $name without pairing..."
                        }
                    } else {
                        audioTimeoutJob?.cancel()
                        _connectingAudioAddress.value = null
                        _statusNote.value = if (!isBonded) {
                            "Android সিস্টেম পেয়ার ছাড়া স্পিকার/হেডসেট অডিও ($name) ব্লক করেছে — প্রথমবার শুধু ১ বার 'Pair' চাপুন। (২টি ফোনে MYRA লিংক করতে পেয়ার লাগে না)"
                        } else {
                            "Could not connect audio to $name (ensure device is powered ON)."
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "A2DP connect reflection warning", e)
                } finally {
                    try {
                        adapter.closeProfileProxy(profile, proxy)
                    } catch (_: Exception) {
                    }
                }
            }

            override fun onServiceDisconnected(profile: Int) = Unit
        }
        adapter.getProfileProxy(appContext, a2dpListener, BluetoothProfile.A2DP)

        val headsetListener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try {
                    val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                    connectMethod.invoke(proxy, device)
                } catch (_: Exception) {
                } finally {
                    try {
                        adapter.closeProfileProxy(profile, proxy)
                    } catch (_: Exception) {
                    }
                }
            }

            override fun onServiceDisconnected(profile: Int) = Unit
        }
        adapter.getProfileProxy(appContext, headsetListener, BluetoothProfile.HEADSET)
    }

    @SuppressLint("MissingPermission")
    fun disconnectAudioDevice(address: String) {
        if (!hasBluetoothPermission()) return
        val adapter = bluetoothAdapter ?: return
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            return
        }
        val name = safeDeviceName(device)
        audioTimeoutJob?.cancel()
        _connectingAudioAddress.value = null
        _connectedAudioAddresses.value = _connectedAudioAddresses.value - address
        _statusNote.value = "Disconnecting audio from $name..."

        for (profileType in listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            adapter.getProfileProxy(
                appContext,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        try {
                            val disconnectMethod = proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java)
                            disconnectMethod.invoke(proxy, device)
                            _statusNote.value = "Disconnected audio from $name."
                        } catch (_: Exception) {
                        } finally {
                            try { adapter.closeProfileProxy(profile, proxy) } catch (_: Exception) {}
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) = Unit
                },
                profileType
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startReceiverServer() {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Bluetooth Connect permission required to start receiver mode."
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _statusNote.value = "Please turn ON Bluetooth first."
            return
        }
        disconnect()
        _linkState.value = PeerLinkState.LISTENING_RECEIVER
        _statusNote.value = "2nd Phone Receiver চালু — অন্য ফোন থেকে পেয়ার ছাড়াই সরাসরি ফোর্স কানেক্ট করতে পারবেন!"

        ioJob = scope.launch {
            try {
                // Insecure RFCOMM avoids OEM pairing/PIN stall issues between different Android brands
                val server = try {
                    adapter.listenUsingInsecureRfcommWithServiceRecord("MYRA_Phone_Link", MYRA_PEER_UUID)
                } catch (_: Exception) {
                    adapter.listenUsingRfcommWithServiceRecord("MYRA_Phone_Link", MYRA_PEER_UUID)
                }
                serverSocket = server
                val clientSocket = server.accept()
                try {
                    server.close()
                } catch (_: Exception) {
                }
                serverSocket = null
                attachSocket(clientSocket, asReceiver = true)
            } catch (e: Exception) {
                if (_linkState.value == PeerLinkState.LISTENING_RECEIVER) {
                    _linkState.value = PeerLinkState.DISCONNECTED
                    _statusNote.value = "Receiver stopped: ${e.localizedMessage ?: "Connection closed"}"
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun forceConnectDevice(address: String, category: String = "other", isAudioDevice: Boolean = false) {
        when {
            category == "audio" || isAudioDevice -> connectAudioOrClassicDevice(address, allowBondFallback = false)
            else -> connectToPeer(address)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(address: String) {
        if (!hasBluetoothPermission()) {
            _statusNote.value = "Bluetooth Connect permission required."
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _statusNote.value = "Turn ON Bluetooth first."
            return
        }
        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (_: Exception) {
            _statusNote.value = "Invalid Bluetooth device address."
            return
        }

        val isBonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }

        disconnect()
        _linkState.value = PeerLinkState.CONNECTING
        val targetName = safeDeviceName(device)
        rememberLastTarget(address, targetName, "peer")
        _statusNote.value = if (isBonded) {
            "Connecting to $targetName (ensure '2nd Phone Mode' is active on the 2nd phone)..."
        } else {
            "পেয়ার ছাড়াই $targetName-এ সরাসরি ফোর্স কানেক্ট করছি..."
        }

        ioJob = scope.launch {
            if (hasScanPermission()) {
                try {
                    adapter.cancelDiscovery()
                    _isScanning.value = false
                } catch (_: Exception) {
                }
            }
            var connectedSocket: BluetoothSocket? = null
            var lastErr: Exception? = null

            // When unbonded, use ONLY insecure RFCOMM sockets so Android never forces a pairing PIN popup!
            val attempts = buildList<() -> BluetoothSocket> {
                add { device.createInsecureRfcommSocketToServiceRecord(MYRA_PEER_UUID) }
                add {
                    val m = device.javaClass.getMethod("createInsecureRfcommSocket", Int::class.javaPrimitiveType)
                    m.invoke(device, 1) as BluetoothSocket
                }
                if (isBonded) {
                    add { device.createRfcommSocketToServiceRecord(MYRA_PEER_UUID) }
                    add {
                        val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                        m.invoke(device, 1) as BluetoothSocket
                    }
                }
            }

            for (createAttempt in attempts) {
                var candidate: BluetoothSocket? = null
                try {
                    candidate = createAttempt()
                    candidate.connect()
                    connectedSocket = candidate
                    break
                } catch (e: Exception) {
                    lastErr = e
                    try {
                        candidate?.close()
                    } catch (_: Exception) {
                    }
                }
            }

            if (connectedSocket != null) {
                attachSocket(connectedSocket, asReceiver = false)
            } else {
                Log.w(TAG, "Bluetooth peer connect failed", lastErr)
                _linkState.value = PeerLinkState.DISCONNECTED
                _connectedPeerName.value = null
                _statusNote.value = if (!isBonded) {
                    "পেয়ার ছাড়া $targetName-এ কানেক্ট হয়নি। ২য় ফোনে MYRA -> Phone Link -> '2nd Phone Mode' চালু রাখুন (অথবা Same Wi-Fi দিয়ে পেয়ার ছাড়াই কানেক্ট করুন)।"
                } else {
                    "Could not connect to $targetName. If it's a speaker/headset tap 'Audio', or if it's a phone open MYRA -> Control -> Phone Link -> '2nd Phone Mode' on that phone first."
                }
            }
        }
    }

    fun disconnect() {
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

        _linkState.value = PeerLinkState.DISCONNECTED
        _connectedPeerName.value = null

        if (oldWriter != null || oldSocket != null || oldServer != null) {
            scope.launch(Dispatchers.IO) {
                try { oldWriter?.close() } catch (_: Exception) {}
                try { oldSocket?.close() } catch (_: Exception) {}
                try { oldServer?.close() } catch (_: Exception) {}
            }
        }
    }

    fun setScreenMirrorEnabled(enabled: Boolean, intervalMs: Long = 3500L) {
        screenPollJob?.cancel()
        screenPollJob = null
        if (!enabled || _linkState.value != PeerLinkState.CONNECTED_CONTROLLER) {
            _isScreenMirrorActive.value = false
            return
        }
        screenUnavailableReported = false
        _isScreenMirrorActive.value = true
        screenPollJob = scope.launch {
            while (isActive && _linkState.value == PeerLinkState.CONNECTED_CONTROLLER) {
                requestRemoteScreenshotOnce(silent = true)
                delay(intervalMs.coerceIn(2000L, 10000L))
            }
            _isScreenMirrorActive.value = false
        }
    }

    fun requestRemoteScreenshotOnce(silent: Boolean = false): Boolean {
        if (_linkState.value != PeerLinkState.CONNECTED_CONTROLLER) {
            if (!silent) {
                _statusNote.value = "Link the 2nd phone via MYRA Bluetooth first to preview its screen."
            }
            return false
        }
        val payload = JSONObject()
            .put("type", "screen_capture_req")
            .put("maxWidth", 300)
            .put("quality", 42)
        return sendPacket(payload, "Refreshing remote screen preview...", updateStatus = !silent)
    }

    fun sendRemoteTapRatio(xRatio: Float, yRatio: Float): Boolean {
        val payload = JSONObject()
            .put("type", "tap_xy")
            .put("x", xRatio.coerceIn(0.02f, 0.98f).toDouble())
            .put("y", yRatio.coerceIn(0.02f, 0.98f).toDouble())
        return sendPacket(payload, "Tapped remote screen")
    }

    fun rememberLastTarget(address: String, name: String, mode: String) {
        btPrefs.edit()
            .putString(KEY_LAST_BT_ADDR, address)
            .putString(KEY_LAST_BT_NAME, name)
            .putString(KEY_LAST_BT_MODE, mode)
            .apply()
    }

    @SuppressLint("MissingPermission")
    fun scanBluetoothByVoice(isBengali: Boolean): BluetoothVoiceActionResult {
        val adapter = bluetoothAdapter
            ?: return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) "এই ডিভাইসে ব্লুটুথ হার্ডওয়্যার পাওয়া যায়নি।" else "Bluetooth hardware is not available on this device."
            )
        if (!hasBluetoothPermission() || !hasScanPermission()) {
            return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) {
                    "ব্লুটুথ স্ক্যান ও কানেক্ট করার জন্য Settings -> Permissions থেকে Nearby Devices পারমিশন দিন।"
                } else {
                    "Grant Nearby Devices permission in Settings -> Permissions to scan Bluetooth devices."
                }
            )
        }
        if (!adapter.isEnabled) {
            return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) "ফোনের ব্লুটুথ এখন বন্ধ আছে। দয়া করে ব্লুটুথ অন করুন।" else "Bluetooth is turned off. Please enable Bluetooth first."
            )
        }

        val bonded = refreshPairedDevices()
        startNearbyScan()
        val pairedHint = if (bonded.isNotEmpty()) {
            val topNames = bonded.take(4).joinToString(", ") { it.name }
            if (isBengali) " আপনার পেয়ার করা ডিভাইসগুলো হলো: $topNames।" else " Your paired devices: $topNames."
        } else {
            ""
        }
        val reply = if (isBengali) {
            "আশেপাশের ব্লুটুথ ডিভাইস স্ক্যান করছি।$pairedHint যেকোনো পেয়ার করা ডিভাইসের নাম বললেই কানেক্ট করে দেব।"
        } else {
            "Scanning nearby Bluetooth devices.$pairedHint Say any paired device name and I'll connect automatically."
        }
        return BluetoothVoiceActionResult(true, reply, "Scanning Bluetooth Devices")
    }

    @SuppressLint("MissingPermission")
    fun disconnectAllBluetoothByVoice(
        pcHid: PcHidController?,
        isBengali: Boolean
    ): BluetoothVoiceActionResult {
        val hidHost = pcHid?.state?.value?.connectedHostName
        val peerName = _connectedPeerName.value
        pcHid?.disconnectHost()
        disconnect()
        stopNearbyScan()
        val reply = if (hidHost != null || peerName != null) {
            val target = listOfNotNull(hidHost, peerName).joinToString(" & ")
            if (isBengali) "$target থেকে ব্লুটুথ ডিসকানেক্ট করে দিয়েছি।" else "Disconnected Bluetooth from $target."
        } else {
            if (isBengali) "সব ব্লুটুথ রিমোট ও লিংক ডিসকানেক্ট করা হয়েছে।" else "Disconnected active Bluetooth links."
        }
        return BluetoothVoiceActionResult(true, reply, "Bluetooth Disconnected")
    }

    @SuppressLint("MissingPermission")
    fun connectBluetoothByVoice(
        rawQuery: String,
        pcHid: PcHidController?,
        preferPeerLink: Boolean = false,
        isBengali: Boolean = rawQuery.any { it in '\u0980'..'\u09FF' }
    ): BluetoothVoiceActionResult {
        val adapter = bluetoothAdapter
            ?: return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) "এই ডিভাইসে ব্লুটুথ সাপোর্ট নেই।" else "Bluetooth is not supported on this device."
            )
        if (!hasBluetoothPermission()) {
            return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) {
                    "ব্লুটুথ কানেক্ট করার জন্য Settings -> Permissions থেকে Nearby Devices পারমিশন চালু করে দিন।"
                } else {
                    "Please grant Nearby Devices Bluetooth permission in Settings -> Permissions first."
                }
            )
        }
        if (!adapter.isEnabled) {
            return BluetoothVoiceActionResult(
                success = false,
                replyText = if (isBengali) {
                    "আপনার ফোনের ব্লুটুথ এখন বন্ধ আছে। দয়া করে ব্লুটুথ অন করুন, তারপর আবার বললেই কানেক্ট করে দেব।"
                } else {
                    "Bluetooth is currently OFF. Turn on Bluetooth and ask me again to connect automatically."
                }
            )
        }

        val bonded = refreshPairedDevices()
        pcHid?.refreshState()

        val lowerRaw = rawQuery.lowercase(Locale.ROOT)
        val requestedCategory = when {
            lowerRaw.contains("speaker") || lowerRaw.contains("headphone") || lowerRaw.contains("headset") ||
                lowerRaw.contains("earbud") || lowerRaw.contains("neckband") || lowerRaw.contains("airpod") ||
                lowerRaw.contains("audio") || lowerRaw.contains("স্পিকার") || lowerRaw.contains("হেডফোন") ||
                lowerRaw.contains("ইয়ারবাড") || lowerRaw.contains("ইয়ারবাড") || lowerRaw.contains("অডিও") -> "audio"
            lowerRaw.contains("tv") || lowerRaw.contains("television") || lowerRaw.contains("টিভি") || lowerRaw.contains("টেলিভিশন") -> "tv"
            lowerRaw.contains("pc") || lowerRaw.contains("laptop") || lowerRaw.contains("computer") ||
                lowerRaw.contains("পিসি") || lowerRaw.contains("ল্যাপটপ") || lowerRaw.contains("কম্পিউটার") -> "computer"
            lowerRaw.contains("phone") || lowerRaw.contains("tablet") || lowerRaw.contains("ফোন") ||
                lowerRaw.contains("মোবাইল") || lowerRaw.contains("ট্যাব") -> "phone"
            else -> null
        }

        val cleanQuery = extractBluetoothDeviceQuery(rawQuery)
        val normalizedQuery = cleanQuery.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\u0980-\u09FF]"), "")
        val queryTokens = cleanQuery.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.length >= 2 }
        val lastAddr = btPrefs.getString(KEY_LAST_BT_ADDR, null)

        // 1. Try matching among paired (bonded) devices for instant automatic connection
        if (bonded.isNotEmpty()) {
            val scoredBonded = bonded.map { dev ->
                val nameLower = dev.name.lowercase(Locale.ROOT)
                val normName = nameLower.replace(Regex("[^a-z0-9\u0980-\u09FF]"), "")
                var score = 0
                if (cleanQuery.isNotBlank()) {
                    if (nameLower == cleanQuery.lowercase(Locale.ROOT)) score += 120
                    if (nameLower.contains(cleanQuery.lowercase(Locale.ROOT))) score += 85
                    if (normalizedQuery.length >= 2 && normName.contains(normalizedQuery)) score += 75
                    val tokenHits = queryTokens.count { tok -> nameLower.contains(tok) }
                    score += tokenHits * 35
                }
                if (requestedCategory != null && dev.category == requestedCategory) {
                    score += 40
                }
                if (lastAddr != null && dev.address == lastAddr) {
                    score += 20
                }
                if (bonded.size == 1) {
                    score += 15
                }
                dev to score
            }.sortedByDescending { it.second }

            val bestPair = scoredBonded.firstOrNull()
            val hasExplicitName = cleanQuery.length >= 2 && !isGenericDeviceWord(cleanQuery)
            val matchedByName = bestPair != null && bestPair.second >= 60
            val matchedWithoutSpecificName = bestPair != null && !hasExplicitName && (bestPair.second > 0 || bonded.isNotEmpty())

            if (bestPair != null && (matchedByName || matchedWithoutSpecificName)) {
                val target = bestPair.first
                return executeAutoConnectPairedDevice(
                    target = target,
                    allBonded = bonded,
                    pcHid = pcHid,
                    preferPeerLink = preferPeerLink,
                    isBengali = isBengali
                )
            }
        }

        // 2. Check already-discovered nearby (unpaired) devices
        val discovered = _discoveredDevices.value
        if (discovered.isNotEmpty()) {
            val matchedDiscovered = discovered.firstOrNull { dev ->
                val nameLower = dev.name.lowercase(Locale.ROOT)
                val normName = nameLower.replace(Regex("[^a-z0-9\u0980-\u09FF]"), "")
                (cleanQuery.length >= 2 && (nameLower.contains(cleanQuery.lowercase(Locale.ROOT)) ||
                    (normalizedQuery.length >= 2 && normName.contains(normalizedQuery)))) ||
                    (requestedCategory != null && dev.category == requestedCategory)
            }
            if (matchedDiscovered != null) {
                if (preferPeerLink || matchedDiscovered.category == "phone") {
                    connectToPeer(matchedDiscovered.address)
                    val reply = if (isBengali) {
                        "পেয়ার ছাড়াই '${matchedDiscovered.name}'-এর সাথে সরাসরি ব্লুটুথ ফোর্স কানেক্ট করছি! ওই ফোনে MYRA -> 2nd Phone Mode চালু রাখুন।"
                    } else {
                        "Force-connecting directly to '${matchedDiscovered.name}' without pairing! Make sure 2nd Phone Mode is active on it."
                    }
                    return BluetoothVoiceActionResult(true, reply, "Force Link -> ${matchedDiscovered.name}")
                } else if (matchedDiscovered.category == "audio") {
                    connectAudioOrClassicDevice(matchedDiscovered.address, allowBondFallback = false)
                    val reply = if (isBengali) {
                        "'${matchedDiscovered.name}' অডিও ডিভাইসে পেয়ার ছাড়া ফোর্স কানেক্ট চেষ্টা করছি।"
                    } else {
                        "Trying direct audio force-connect to '${matchedDiscovered.name}' without pairing."
                    }
                    return BluetoothVoiceActionResult(true, reply, "Force Audio -> ${matchedDiscovered.name}")
                } else {
                    pcHid?.registerHidProfile()
                    val directResult = pcHid?.connectHost(matchedDiscovered.address).orEmpty()
                    val reply = if (isBengali) {
                        "'${matchedDiscovered.name}' ডিভাইসে ফোর্স কানেক্ট চেষ্টা করছি। $directResult"
                    } else {
                        "Trying direct force-connect to '${matchedDiscovered.name}'. $directResult"
                    }
                    return BluetoothVoiceActionResult(true, reply, "Force Connect -> ${matchedDiscovered.name}")
                }
            }
        }

        // 3. Not paired or scanned yet -> start nearby scan automatically
        if (hasScanPermission()) {
            startNearbyScan()
        }
        val pairedListText = if (bonded.isNotEmpty()) {
            bonded.take(4).joinToString(", ") { it.name }
        } else {
            ""
        }
        val reply = if (isBengali) {
            if (pairedListText.isNotBlank() && cleanQuery.isNotBlank()) {
                "'$cleanQuery' নামে কোনো পেয়ার করা ডিভাইস পাওয়া যায়নি, তাই আশেপাশের ডিভাইস স্ক্যান করছি। আপনার পেয়ার করা ডিভাইসগুলো হলো: $pairedListText।"
            } else {
                "এখনো কোনো ম্যাচিং ডিভাইস পেয়ার করা নেই, তাই আমি আশেপাশের ব্লুটুথ ডিভাইস স্ক্যান শুরু করেছি। ডিভাইসটি চালু ও ভিজিবল রাখুন।"
            }
        } else {
            if (pairedListText.isNotBlank() && cleanQuery.isNotBlank()) {
                "Couldn't find a paired device named '$cleanQuery', so I started scanning nearby. Your paired devices are: $pairedListText."
            } else {
                "No matching paired device found yet — I started scanning nearby Bluetooth devices."
            }
        }
        return BluetoothVoiceActionResult(false, reply, if (hasScanPermission()) "Scanning Bluetooth" else null)
    }

    private fun executeAutoConnectPairedDevice(
        target: PairedBluetoothPhone,
        allBonded: List<PairedBluetoothPhone>,
        pcHid: PcHidController?,
        preferPeerLink: Boolean,
        isBengali: Boolean
    ): BluetoothVoiceActionResult {
        val otherCount = (allBonded.size - 1).coerceAtLeast(0)
        val otherHint = if (otherCount > 0 && allBonded.size <= 4) {
            val others = allBonded.filter { it.address != target.address }.joinToString(", ") { it.name }
            if (isBengali) " (অন্য পেয়ার করা ডিভাইস: $others)" else " (Other paired: $others)"
        } else {
            ""
        }

        return when {
            preferPeerLink -> {
                connectToPeer(target.address)
                val msg = if (isBengali) {
                    "পেয়ার করা '${target.name}'-এর সাথে ব্লুটুথ ফোন লিংক অটোমেটিক কানেক্ট করছি।$otherHint"
                } else {
                    "Auto-connecting Bluetooth Phone Link to '${target.name}'.$otherHint"
                }
                BluetoothVoiceActionResult(true, msg, "BT Link -> ${target.name}")
            }
            target.category == "audio" -> {
                connectAudioOrClassicDevice(target.address)
                val msg = if (isBengali) {
                    "পেয়ার করা '${target.name}' ব্লুটুথ অডিওতে অটোমেটিক কানেক্ট করছি!$otherHint"
                } else {
                    "Auto-connecting Bluetooth audio to '${target.name}'!$otherHint"
                }
                BluetoothVoiceActionResult(true, msg, "BT Audio -> ${target.name}")
            }
            else -> {
                if (pcHid != null) {
                    val regMsg = pcHid.registerHidProfile()
                    val connectMsg = pcHid.connectHost(target.address)
                    rememberLastTarget(target.address, target.name, "hid")
                    if (connectMsg.contains("Initializing HID", ignoreCase = true) ||
                        regMsg.contains("Initializing", ignoreCase = true)
                    ) {
                        scope.launch {
                            delay(950L)
                            pcHid.refreshState()
                            pcHid.connectHost(target.address)
                        }
                    }
                } else {
                    connectAudioOrClassicDevice(target.address)
                }
                val msg = if (isBengali) {
                    "পেয়ার করা '${target.name}' ডিভাইসে ব্লুটুথ রিমোট অটোমেটিক কানেক্ট করছি!$otherHint"
                } else {
                    "Auto-connecting Bluetooth Remote to '${target.name}'!$otherHint"
                }
                BluetoothVoiceActionResult(true, msg, "BT Remote -> ${target.name}")
            }
        }
    }

    private fun extractBluetoothDeviceQuery(rawPrompt: String): String {
        return rawPrompt
            .replace(
                Regex("(?i)\\b(hey|ok|okay|please|myra|bluetooth|bt|wireless|connect|auto|automatically|pair|link|disconnect|scan|find|search|device|with|to|via|by|using|from|my|the|a|an|for|me)\\b"),
                " "
            )
            .replace(
                Regex("মায়রা|মায়রা|মাইরা|ওকে|আচ্ছা|দয়া করে|প্লিজ|আমার|ব্লুটুথ|ব্লুটুথে|দিয়ে|দিয়ে|মাধ্যমে|সাথে|পেয়ার|পেয়ার|করা|আছে|যে|ডিভাইসগুলো|ডিভাইস|গুলো|অটোমেটিক|অটো|সরাসরি|কানেক্ট|সংযুক্ত|লিংক|করো|কর|করে|দাও|দিন|দে|একটু|এটা|ওটা|টি|টা|কে|এর|নামের|নাম"),
                " "
            )
            .replace(Regex("[,।!?]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isGenericDeviceWord(clean: String): Boolean {
        val lower = clean.lowercase(Locale.ROOT).trim()
        return lower in setOf(
            "speaker", "headphone", "headphones", "headset", "earbuds", "tv", "smart tv",
            "pc", "laptop", "computer", "phone", "tablet", "audio",
            "স্পিকার", "হেডফোন", "ইয়ারবাড", "ইয়ারবাড", "টিভি", "পিসি", "ল্যাপটপ", "কম্পিউটার", "ফোন", "ট্যাবলেট"
        )
    }

    fun sendFlashlight(enabled: Boolean): Boolean {
        val payload = JSONObject()
            .put("type", "flashlight")
            .put("value", if (enabled) "on" else "off")
        return sendPacket(payload, if (enabled) "Sent Flashlight ON to remote phone" else "Sent Flashlight OFF to remote phone")
    }

    fun sendPlayYouTube(query: String): Boolean {
        val payload = JSONObject()
            .put("type", "youtube")
            .put("target", query.trim())
        return sendPacket(payload, "Sent YouTube command '${query.trim()}' to remote phone")
    }

    fun sendPlaceCall(nameOrNumber: String): Boolean {
        val target = nameOrNumber.trim()
        if (target.isBlank()) {
            _statusNote.value = "Enter a phone number or contact name first."
            return false
        }
        val payload = JSONObject()
            .put("type", "call")
            .put("target", target)
        return sendPacket(payload, "Sent Call '$target' to remote phone")
    }

    fun sendOpenApp(appName: String): Boolean {
        val target = appName.trim()
        if (target.isBlank()) return false
        val payload = JSONObject()
            .put("type", "open_app")
            .put("target", target)
        return sendPacket(payload, "Sent Open '$target' to remote phone")
    }

    fun sendSpeakText(text: String): Boolean {
        val target = text.trim()
        if (target.isBlank()) return false
        val payload = JSONObject()
            .put("type", "speak")
            .put("target", target)
        return sendPacket(payload, "Sent voice message to remote phone")
    }

    fun sendRemoteMediaAction(action: String): Boolean {
        val payload = JSONObject()
            .put("type", "media_key")
            .put("target", action.trim().lowercase())
        return sendPacket(payload, "Sent media '$action' to remote phone")
    }

    fun sendNavAction(action: String): Boolean {
        val payload = JSONObject()
            .put("type", "nav")
            .put("target", action.trim().lowercase())
        return sendPacket(payload, "Sent '$action' navigation to remote phone")
    }

    fun sendTypeText(text: String): Boolean {
        if (text.isBlank()) return false
        val payload = JSONObject()
            .put("type", "text_input")
            .put("target", text)
        return sendPacket(payload, "Typed text on remote phone")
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
        return sendPacket(payload, "Sent IR '$action' ($brandId) to remote phone")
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
        return sendPacket(payload, "Sent AC IR ($tempC°C $mode) to remote phone")
    }

    fun sendCustomIrHex(addressHex: String, commandHex: String, frequencyHz: Int = 38000): Boolean {
        val payload = JSONObject()
            .put("type", "ir_custom")
            .put("address", addressHex)
            .put("command", commandHex)
            .put("freq", frequencyHz)
        return sendPacket(payload, "Sent Custom IR ($addressHex:$commandHex) to remote phone")
    }

    fun sendProfileTransfer(
        profile: PersonalProfileJson,
        prefs: MyraPreferences? = null,
        includeApiKeysAndSettings: Boolean = false
    ): Boolean {
        val profileJson = JSONObject()
            .put("fullName", profile.fullName)
            .put("nickname", profile.nickname)
            .put("dateOfBirth", profile.dateOfBirth)
            .put("morningRoutine", profile.morningRoutine)
            .put("afternoonRoutine", profile.afternoonRoutine)
            .put("nightRoutine", profile.nightRoutine)
            .put("foodRoutine", profile.foodRoutine)
            .put("medicineRoutine", profile.medicineRoutine)
            .put("likes", profile.likes)
            .put("dislikes", profile.dislikes)
            .put("extraNotes", profile.extraNotes)
            .put("updatedAtMs", System.currentTimeMillis())

        val payload = JSONObject()
            .put("type", "profile_sync")
            .put("profile", profileJson)

        if (includeApiKeysAndSettings && prefs != null) {
            val settingsJson = JSONObject()
                .put("assistantName", prefs.assistantName)
                .put("personalityId", prefs.personalityId)
                .put("customPersonalityPrompt", prefs.customPersonalityPrompt)
                .put("responseStyle", prefs.responseStyle)
                .put("voicePreset", prefs.voicePreset)
                .put("voiceVolumePercent", prefs.voiceVolumePercent)
                .put("selectedEngineId", prefs.selectedEngine.id)
                .put("openRouterApiKey", prefs.openRouterApiKey)
                .put("openRouterModel", prefs.openRouterModel)
                .put("groqApiKeys", prefs.groqApiKeys)
                .put("geminiApiKey", prefs.geminiApiKey)
                .put("elevenLabsApiKey", prefs.elevenLabsApiKey)
                .put("voiceLanguageTag", prefs.voiceLanguageTag)
                .put("autoSpeakReplies", prefs.autoSpeakReplies)
                .put("wakeWordEnabled", prefs.wakeWordEnabled)
                .put("speechRate", prefs.speechRate.toDouble())
                .put("darkTheme", prefs.darkTheme)
            payload.put("settings", settingsJson)
        }

        val note = if (includeApiKeysAndSettings) {
            "Transferred Profile + API Keys & Settings to remote phone"
        } else {
            "Transferred Personal Profile JSON to remote phone"
        }
        return sendPacket(payload, note)
    }

    private fun sendPacket(json: JSONObject, successNote: String, updateStatus: Boolean = true): Boolean {
        val activeWriter = writer
        if (activeWriter == null || activeSocket?.isConnected != true) {
            if (updateStatus) {
                _statusNote.value = "Connect to the second Android phone via Bluetooth first."
            }
            return false
        }
        scope.launch {
            try {
                synchronized(this@BluetoothPeerController) {
                    activeWriter.write(json.toString())
                    activeWriter.newLine()
                    activeWriter.flush()
                }
                if (updateStatus) {
                    _statusNote.value = successNote
                }
            } catch (e: Exception) {
                _statusNote.value = "Bluetooth send failed: ${e.localizedMessage ?: "Disconnected"}"
                disconnect()
            }
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private suspend fun attachSocket(socket: BluetoothSocket, asReceiver: Boolean) {
        activeSocket = socket
        val peerName = socket.remoteDevice?.let { safeDeviceName(it) } ?: "Android Phone"
        _connectedPeerName.value = peerName
        _linkState.value = if (asReceiver) PeerLinkState.CONNECTED_RECEIVER else PeerLinkState.CONNECTED_CONTROLLER
        _statusNote.value = if (asReceiver) {
            "Linked as Receiver with $peerName"
        } else {
            "Connected to $peerName — ready to control remotely!"
        }

        val outWriter = BufferedWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8))
        writer = outWriter
        val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))

        try {
            while (scope.isActive && socket.isConnected) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val msgJson = JSONObject(line)
                when (msgJson.optString("type")) {
                    "ack" -> {
                        val ackMsg = msgJson.optString("message", "")
                        if (ackMsg.isNotBlank()) {
                            _lastRemoteActivity.value = "$peerName: $ackMsg"
                            _statusNote.value = "$peerName: $ackMsg"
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
                                Log.w(TAG, "Failed decoding Bluetooth screen frame", e)
                            }
                        }
                    }
                    "screen_unavailable" -> {
                        val msg = msgJson.optString(
                            "message",
                            "Enable MYRA Accessibility Service or Screen Share on $peerName to view live screenshots."
                        )
                        if (!screenUnavailableReported) {
                            screenUnavailableReported = true
                            _statusNote.value = msg
                        }
                    }
                    "screen_capture_req" -> {
                        val maxW = msgJson.optInt("maxWidth", 300).coerceIn(180, 480)
                        val q = msgJson.optInt("quality", 42).coerceIn(25, 75)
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
                                        "Enable MYRA Accessibility Service (Android 11+) or Screen Share on connected phone to show live screenshots."
                                    )
                            }
                            try {
                                synchronized(this@BluetoothPeerController) {
                                    outWriter.write(reply.toString())
                                    outWriter.newLine()
                                    outWriter.flush()
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }
                    else -> {
                        val replyText = executeIncomingCommand(msgJson, peerName)
                        val ack = JSONObject()
                            .put("type", "ack")
                            .put("message", replyText)
                        synchronized(this@BluetoothPeerController) {
                            outWriter.write(ack.toString())
                            outWriter.newLine()
                            outWriter.flush()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Bluetooth peer socket closed: ${e.message}")
        } finally {
            disconnect()
            _statusNote.value = "Bluetooth link with $peerName disconnected."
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
                    "Could not toggle flashlight on this device"
                }
            }
            "youtube" -> {
                if (target.isBlank()) {
                    val ok = systemControl.launchAppByNameOrPackage("youtube")
                    if (ok) "Opened YouTube" else "YouTube app not found"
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
                    if (systemControl.launchAppByNameOrPackage("phone")) "Opened Phone Dialer" else "Dialer unavailable"
                } else {
                    systemControl.placePhoneCall(target)
                }
            }
            "open_app" -> {
                val ok = systemControl.launchAppByNameOrPackage(target)
                if (ok) "Opened $target" else "Could not find $target"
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
                    "This receiver phone also has no physical IR Blaster."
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
                    "This receiver phone also has no physical IR Blaster."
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
                    "This receiver phone also has no physical IR Blaster."
                }
            }
            "profile_sync" -> {
                val pObj = cmd.optJSONObject("profile")
                var syncedParts = 0
                if (pObj != null) {
                    val incomingProfile = PersonalProfileJson(
                        fullName = pObj.optString("fullName", ""),
                        nickname = pObj.optString("nickname", ""),
                        dateOfBirth = pObj.optString("dateOfBirth", ""),
                        morningRoutine = pObj.optString("morningRoutine", ""),
                        afternoonRoutine = pObj.optString("afternoonRoutine", ""),
                        nightRoutine = pObj.optString("nightRoutine", ""),
                        foodRoutine = pObj.optString("foodRoutine", ""),
                        medicineRoutine = pObj.optString("medicineRoutine", ""),
                        likes = pObj.optString("likes", ""),
                        dislikes = pObj.optString("dislikes", ""),
                        extraNotes = pObj.optString("extraNotes", ""),
                        updatedAtMs = System.currentTimeMillis()
                    )
                    LocalJsonStore.getInstance(appContext).restorePersonalProfileFromCloud(incomingProfile)
                    syncedParts++
                }
                val sObj = cmd.optJSONObject("settings")
                if (sObj != null) {
                    SettingsDataStore(appContext).applyCloudPreferences(
                        assistantName = sObj.optString("assistantName", "MYRA"),
                        personalityId = sObj.optString("personalityId", "companion"),
                        customPersonalityPrompt = sObj.optString("customPersonalityPrompt", ""),
                        responseStyle = sObj.optString("responseStyle", "Balanced"),
                        voicePreset = sObj.optString("voicePreset", "Aoede - Breezy"),
                        voiceVolumePercent = sObj.optInt("voiceVolumePercent", 100),
                        selectedEngineId = sObj.optString("selectedEngineId", "gemini-3.8-flash"),
                        openRouterApiKey = sObj.optString("openRouterApiKey", ""),
                        openRouterModel = sObj.optString("openRouterModel", "openai/gpt-4o-mini"),
                        groqApiKeys = sObj.optString("groqApiKeys", ""),
                        geminiApiKey = sObj.optString("geminiApiKey", ""),
                        elevenLabsApiKey = sObj.optString("elevenLabsApiKey", ""),
                        voiceLanguageTag = sObj.optString("voiceLanguageTag", "bn-BD"),
                        autoSpeakReplies = sObj.optBoolean("autoSpeakReplies", true),
                        wakeWordEnabled = sObj.optBoolean("wakeWordEnabled", false),
                        speechRate = sObj.optDouble("speechRate", 1.0).toFloat(),
                        darkTheme = sObj.optBoolean("darkTheme", true)
                    )
                    syncedParts++
                }
                if (syncedParts > 1) {
                    "Received Profile + API Keys & Settings from $peerName!"
                } else {
                    "Received Personal Profile JSON from $peerName!"
                }
            }
            "speak" -> {
                speakOnThisPhone(target)
                "Spoke message on this phone"
            }
            "media_key" -> {
                executeRemoteMediaAction(target)
            }
            "nav" -> {
                executeRemoteNavAction(target)
            }
            "text_input" -> {
                if (MyraAccessibilityService.performTextInput(target)) {
                    "Typed text"
                } else {
                    "Enable MYRA Accessibility Service and focus a text field"
                }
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
            else -> "Unknown command '$type'"
        }

        _lastRemoteActivity.value = "Executed from $peerName: $resultMsg"
        _statusNote.value = "Executed from $peerName: $resultMsg"
        return resultMsg
    }

    private fun executeRemoteNavAction(action: String): String {
        val ok = when (action.lowercase(Locale.ROOT)) {
            "home" -> MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            "back" -> MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            "menu" -> MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)
            "power" -> MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            "up", "page_up" -> MyraAccessibilityService.swipeDirection("down")
            "down", "page_down" -> MyraAccessibilityService.swipeDirection("up")
            "left" -> MyraAccessibilityService.swipeDirection("right")
            "right" -> MyraAccessibilityService.swipeDirection("left")
            "ok" -> MyraAccessibilityService.tapCenter()
            else -> false
        }
        return if (ok) "Executed $action" else "Enable MYRA Accessibility Service on receiver phone for '$action'"
    }

    private fun executeRemoteMediaAction(action: String): String {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Audio service unavailable"
        return when (action.lowercase()) {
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
            else -> "Unknown media action: $action"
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

    companion object {
        private const val TAG = "BluetoothPeerLink"
        private const val PREFS_NAME = "myra_bt_prefs"
        private const val KEY_LAST_BT_ADDR = "last_bt_address"
        private const val KEY_LAST_BT_NAME = "last_bt_name"
        private const val KEY_LAST_BT_MODE = "last_bt_mode"
        private val MYRA_PEER_UUID: UUID = UUID.fromString("8a4d2c70-9f1b-4e3a-b7d2-51e8f9a03c11")

        @Volatile
        private var INSTANCE: BluetoothPeerController? = null

        fun getInstance(context: Context): BluetoothPeerController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BluetoothPeerController(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
