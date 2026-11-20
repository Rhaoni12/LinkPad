package com.example.bthidremote.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ConnectionStatus {
    DISCONNECTED,
    READY,
    CONNECTING,
    CONNECTED,
    BT_OFF,
    UNSUPPORTED
}

data class PcServerHost(
    val name: String,
    val ip: String,
    val port: Int = 9876
)

@SuppressLint("MissingPermission")
class HidController private constructor(context: Context) {
    companion object {
        const val UDP_PORT = 9876

        @Volatile
        private var INSTANCE: HidController? = null

        fun getInstance(context: Context): HidController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: HidController(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private val wifiManager = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val prefs = appContext.getSharedPreferences("bt_hid_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val callbackExecutor = Executors.newSingleThreadExecutor()
    private val screenDensity = appContext.resources.displayMetrics.density.coerceAtLeast(1f)

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private var isAppRegistered = false

    private var activeWifiHost: PcServerHost? = null
    private val udpSocket = DatagramSocket()

    private var activeGoogleTvHost: GoogleTvHost? = null
    private var gtvGestureAccX = 0f
    private var gtvGestureAccY = 0f

    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val status: StateFlow<ConnectionStatus> = _status

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName

    private val _isWifiMode = MutableStateFlow(false)
    val isWifiMode: StateFlow<Boolean> = _isWifiMode

    private val _isGoogleTvMode = MutableStateFlow(false)
    val isGoogleTvMode: StateFlow<Boolean> = _isGoogleTvMode

    private val _discoveredGoogleTvs = MutableStateFlow<List<GoogleTvHost>>(emptyList())
    val discoveredGoogleTvs: StateFlow<List<GoogleTvHost>> = _discoveredGoogleTvs

    private val _pairingPinTarget = MutableStateFlow<GoogleTvHost?>(null)
    val pairingPinTarget: StateFlow<GoogleTvHost?> = _pairingPinTarget

    private val _discoveredPcHosts = MutableStateFlow<List<PcServerHost>>(emptyList())
    val discoveredPcHosts: StateFlow<List<PcServerHost>> = _discoveredPcHosts

    private val _isScanningLan = MutableStateFlow(false)
    val isScanningLan: StateFlow<Boolean> = _isScanningLan

    private val _scannedBtDevices = MutableStateFlow<List<BluetoothDevice>>(emptyList())
    val scannedBtDevices: StateFlow<List<BluetoothDevice>> = _scannedBtDevices

    private val _isScanningBt = MutableStateFlow(false)
    val isScanningBt: StateFlow<Boolean> = _isScanningBt

    private val _discoverableRemainingSec = MutableStateFlow(0)
    val discoverableRemainingSec: StateFlow<Int> = _discoverableRemainingSec
    private var discoverableTimerJob: Job? = null

    private val _sleepTimerRemainingSec = MutableStateFlow(0)
    val sleepTimerRemainingSec: StateFlow<Int> = _sleepTimerRemainingSec
    private var sleepTimerJob: Job? = null
    private var timerWakeLock: PowerManager.WakeLock? = null

    private fun acquireTimerWakeLock(durationSec: Int) {
        releaseTimerWakeLock()
        try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            timerWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LinkPad::SleepTimerLock")?.apply {
                setReferenceCounted(false)
                acquire((durationSec + 20) * 1000L)
            }
        } catch (_: Exception) {}
    }

    private fun releaseTimerWakeLock() {
        try {
            if (timerWakeLock?.isHeld == true) {
                timerWakeLock?.release()
            }
        } catch (_: Exception) {}
        timerWakeLock = null
    }

    private fun syncKeepAliveService() {
        val isConn = _status.value == ConnectionStatus.CONNECTED
        val timerSec = _sleepTimerRemainingSec.value
        if (isConn || timerSec > 0) {
            val lang = prefs.getString("language", "pt") ?: "pt"
            val dev = _connectedDeviceName.value ?: when (lang) {
                "en" -> "Device"
                "es" -> "Dispositivo"
                else -> "Dispositivo"
            }
            val title = if (isConn) {
                when (lang) {
                    "en" -> "Connected to $dev"
                    "es" -> "Conectado a $dev"
                    else -> "Conectado a $dev"
                }
            } else {
                when (lang) {
                    "en" -> "Sleep Timer active"
                    "es" -> "Temporizador activo"
                    else -> "Sleep Timer ativo"
                }
            }
            val text = if (timerSec > 0) {
                val m = timerSec / 60
                val s = timerSec % 60
                when (lang) {
                    "en" -> "Scheduled power-off in %02d:%02d".format(m, s)
                    "es" -> "Apagado programado en %02d:%02d".format(m, s)
                    else -> "Desligamento programado em %02d:%02d".format(m, s)
                }
            } else {
                when (lang) {
                    "en" -> "Connection kept active in background"
                    "es" -> "Conexión mantenida en segundo plano"
                    else -> "Conexão mantida em segundo plano"
                }
            }
            KeepAliveService.startOrUpdate(appContext, title, text)
        } else {
            KeepAliveService.stop(appContext)
        }
    }

    private val _knownRevision = MutableStateFlow(0)
    val knownRevision: StateFlow<Int> = _knownRevision

    private val reportQueue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private var accDx = 0f
    private var accDy = 0f
    private var smoothVx = 0f
    private var smoothVy = 0f
    private var lastMouseTime = 0L

    private fun markBtDeviceKnown(address: String) {
        val set = (prefs.getStringSet("known_bt_macs", emptySet()) ?: emptySet()).toMutableSet()
        set.add(address)
        prefs.edit().putStringSet("known_bt_macs", set).apply()
        _knownRevision.value++
    }

    private fun markGtvHostKnown(host: GoogleTvHost) {
        val list = getKnownGoogleTvs().toMutableList()
        list.removeAll { it.ip == host.ip || it.name == host.name }
        list.add(0, host)
        val serialized = list.map { "${it.name}|${it.ip}" }.toSet()
        prefs.edit().putStringSet("known_gtv_entries", serialized).apply()
        _knownRevision.value++
    }

    private fun markPcHostKnown(host: PcServerHost) {
        val list = getKnownPcHosts().toMutableList()
        list.removeAll { it.ip == host.ip }
        list.add(0, host)
        val serialized = list.map { "${it.name}|${it.ip}" }.toSet()
        prefs.edit().putStringSet("known_pc_entries", serialized).apply()
        _knownRevision.value++
    }

    fun getKnownGoogleTvs(): List<GoogleTvHost> {
        val set = prefs.getStringSet("known_gtv_entries", emptySet()) ?: emptySet()
        val result = mutableListOf<GoogleTvHost>()
        for (entry in set) {
            val parts = entry.split("|")
            if (parts.size >= 2) {
                result.add(GoogleTvHost(parts[0], parts[1], 6466))
            }
        }
        val lastIp = prefs.getString("last_gtv_ip", null)
        val lastName = prefs.getString("last_gtv_name", null)
        if (!lastIp.isNullOrBlank() && !lastName.isNullOrBlank() && result.none { it.ip == lastIp }) {
            result.add(0, GoogleTvHost(lastName, lastIp, 6466))
        }
        return result
    }

    fun getKnownPcHosts(): List<PcServerHost> {
        val set = prefs.getStringSet("known_pc_entries", emptySet()) ?: emptySet()
        val result = mutableListOf<PcServerHost>()
        for (entry in set) {
            val parts = entry.split("|")
            if (parts.size >= 2) {
                result.add(PcServerHost(parts[0], parts[1], UDP_PORT))
            }
        }
        val lastIp = prefs.getString("last_pc_ip", null)
        val lastName = prefs.getString("last_pc_name", null)
        if (!lastIp.isNullOrBlank() && !lastName.isNullOrBlank() && result.none { it.ip == lastIp }) {
            result.add(0, PcServerHost(lastName, lastIp, UDP_PORT))
        }
        return result
    }

    fun getKnownBtDevices(): List<BluetoothDevice> {
        val knownMacs = (prefs.getStringSet("known_bt_macs", emptySet()) ?: emptySet()).toMutableSet()
        prefs.getString("last_device_mac", null)?.let { knownMacs.add(it) }
        return getPairedDevices().filter { knownMacs.contains(it.address) }
    }

    fun getUnrecognizedBondedBtDevices(): List<BluetoothDevice> {
        val knownMacs = (prefs.getStringSet("known_bt_macs", emptySet()) ?: emptySet()).toMutableSet()
        prefs.getString("last_device_mac", null)?.let { knownMacs.add(it) }
        return getPairedDevices().filterNot { knownMacs.contains(it.address) }
    }

    fun removeKnownBtDevice(address: String) {
        if (connectedDevice?.address == address) {
            disconnect()
        }
        val set = (prefs.getStringSet("known_bt_macs", emptySet()) ?: emptySet()).toMutableSet()
        set.remove(address)
        val edit = prefs.edit().putStringSet("known_bt_macs", set)
        if (prefs.getString("last_device_mac", null) == address) {
            edit.remove("last_device_mac")
        }
        edit.apply()
        _knownRevision.value++
    }

    fun removeKnownGoogleTv(ip: String) {
        if (activeGoogleTvHost?.ip == ip) {
            disconnect()
        }
        val current = getKnownGoogleTvs().filterNot { it.ip == ip }
        val serialized = current.map { "${it.name}|${it.ip}" }.toSet()
        val edit = prefs.edit().putStringSet("known_gtv_entries", serialized)
        if (prefs.getString("last_gtv_ip", null) == ip) {
            edit.remove("last_gtv_ip").remove("last_gtv_name")
        }
        edit.apply()
        _knownRevision.value++
    }

    fun removeKnownPcHost(ip: String) {
        if (activeWifiHost?.ip == ip) {
            disconnect()
        }
        val current = getKnownPcHosts().filterNot { it.ip == ip }
        val serialized = current.map { "${it.name}|${it.ip}" }.toSet()
        val edit = prefs.edit().putStringSet("known_pc_entries", serialized)
        if (prefs.getString("last_pc_ip", null) == ip) {
            edit.remove("last_pc_ip").remove("last_pc_name")
        }
        edit.apply()
        _knownRevision.value++
    }

    fun getActiveDeviceId(): String? {
        return when {
            activeGoogleTvHost != null -> "gtv:${activeGoogleTvHost?.ip}"
            activeWifiHost != null -> "pc:${activeWifiHost?.ip}"
            connectedDevice != null -> "bt:${connectedDevice?.address}"
            else -> null
        }
    }

    private val googleTvClient = GoogleTvClient(
        context = appContext,
        onHostsUpdated = { hosts ->
            _discoveredGoogleTvs.value = hosts
        },
        onPinRequired = { host ->
            _pairingPinTarget.value = host
            _status.value = ConnectionStatus.CONNECTING
        },
        onConnected = { host ->
            activeWifiHost = null
            activeGoogleTvHost = host
            _pairingPinTarget.value = null
            _isWifiMode.value = true
            _isGoogleTvMode.value = true
            _connectedDeviceName.value = host.name
            _status.value = ConnectionStatus.CONNECTED
            prefs.edit()
                .putString("last_conn_mode", "gtv")
                .putString("last_gtv_ip", host.ip)
                .putString("last_gtv_name", host.name)
                .apply()
            markGtvHostKnown(host)
        },
        onDisconnected = {
            if (activeGoogleTvHost != null) {
                activeGoogleTvHost = null
                _isGoogleTvMode.value = false
                _isWifiMode.value = false
                _connectedDeviceName.value = null
                _status.value = if (isAppRegistered) ConnectionStatus.READY else ConnectionStatus.DISCONNECTED
            }
        }
    )

    private val sdpSettings = BluetoothHidDeviceAppSdpSettings(
        "LinkPad Remote",
        "Bluetooth HID Remote Control, Trackpad & Keyboard",
        "LinkPad",
        BluetoothHidDevice.SUBCLASS1_COMBO,
        HidDescriptor.DESCRIPTOR
    )

    private val qosOut = BluetoothHidDeviceAppQosSettings(
        BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
        800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX
    )

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_ON) {
                        scope.launch {
                            delay(600)
                            initialize()
                        }
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        isAppRegistered = false
                        connectedDevice = null
                        stopDiscoverableCountdown()
                        if (activeWifiHost == null && activeGoogleTvHost == null) {
                            _connectedDeviceName.value = null
                            _status.value = ConnectionStatus.BT_OFF
                        }
                    }
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if (device != null && device.bondState != BluetoothDevice.BOND_BONDED && !device.name.isNullOrBlank()) {
                        val current = _scannedBtDevices.value.toMutableList()
                        if (current.none { it.address == device.address }) {
                            current.add(device)
                            _scannedBtDevices.value = current
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanningBt.value = true
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanningBt.value = false
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    val lastMac = prefs.getString("last_device_mac", null)
                    val lastMode = prefs.getString("last_conn_mode", "bt")
                    if (lastMode == "bt" && device != null && connectedDevice == null) {
                        if (lastMac == null || device.address == lastMac) {
                            scope.launch {
                                delay(450)
                                connect(device)
                            }
                        }
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (bondState == BluetoothDevice.BOND_BONDED && device != null) {
                        _scannedBtDevices.value = _scannedBtDevices.value.filterNot { it.address == device.address }
                        scope.launch {
                            delay(400)
                            connect(device)
                        }
                    }
                }
            }
        }
    }

    init {
        scope.launch {
            _status.collect { syncKeepAliveService() }
        }
        scope.launch {
            for (action in reportQueue) {
                try {
                    action()
                } catch (_: Exception) {}
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        appContext.registerReceiver(btReceiver, filter)

        val savedGtvIp = prefs.getString("last_gtv_ip", null)
        val savedGtvName = prefs.getString("last_gtv_name", "Smart TV") ?: "Smart TV"
        if (!savedGtvIp.isNullOrBlank()) {
            val gtvHost = GoogleTvHost(savedGtvName, savedGtvIp, 6466)
            markGtvHostKnown(gtvHost)
            if (prefs.getString("last_conn_mode", "bt") == "gtv") {
                connectToGoogleTv(gtvHost)
            }
        }

        val savedIp = prefs.getString("last_pc_ip", null)
        val savedName = prefs.getString("last_pc_name", "Windows PC") ?: "Windows PC"
        if (!savedIp.isNullOrBlank()) {
            val savedHost = PcServerHost(savedName, savedIp, UDP_PORT)
            markPcHostKnown(savedHost)
            if (prefs.getString("last_conn_mode", "bt") == "wifi") {
                connectToPcServer(savedHost)
            }
        }
    }

    /**
     * Wake-up Ping: Chamado quando a tela do celular é ligada ou o app volta ao foco.
     * Verifica silenciosamente a conexão ativa e reconecta o perfil HID se estiver ocioso.
     */
    fun onAppResumed() {
        scope.launch {
            val lastMode = prefs.getString("last_conn_mode", "bt") ?: "bt"
            if (lastMode == "bt") {
                val adapter = bluetoothAdapter
                if (adapter != null && adapter.isEnabled) {
                    val service = hidDevice
                    if (service == null || !isAppRegistered) {
                        initialize()
                    } else {
                        val curr = connectedDevice
                        if (curr == null || service.getConnectionState(curr) != BluetoothProfile.STATE_CONNECTED) {
                            autoReconnectIfNeeded()
                        } else {
                            // Envia pacote neutro de mouse (0,0) para tirar o link Bluetooth do modo sniff
                            try {
                                service.sendReport(curr, HidDescriptor.REPORT_ID_MOUSE, byteArrayOf(0, 0, 0, 0))
                            } catch (_: Exception) {}
                        }
                    }
                }
            } else if (lastMode == "gtv" && activeGoogleTvHost != null && !googleTvClient.isConnected) {
                activeGoogleTvHost?.let { connectToGoogleTv(it) }
            }
        }
    }

    fun getLastConnectionMode(): String {
        return prefs.getString("last_conn_mode", "bt") ?: "bt"
    }

    fun resetGoogleTvPairing() {
        activeGoogleTvHost = null
        _isGoogleTvMode.value = false
        _isWifiMode.value = false
        _pairingPinTarget.value = null
        googleTvClient.resetPairingCredentials()
        _connectedDeviceName.value = null
        _status.value = if (isAppRegistered) ConnectionStatus.READY else ConnectionStatus.DISCONNECTED
    }

    fun connectToGoogleTv(host: GoogleTvHost, forcePair: Boolean = false) {
        try {
            connectedDevice?.let { hidDevice?.disconnect(it) }
        } catch (_: Exception) {}
        connectedDevice = null
        activeWifiHost = null
        stopDiscoverableCountdown()

        _connectedDeviceName.value = host.name
        _status.value = ConnectionStatus.CONNECTING
        googleTvClient.connectOrPair(host, forcePair = forcePair)
    }

    fun submitGoogleTvPin(pin: String) {
        googleTvClient.submitPairingPin(pin)
    }

    fun cancelGoogleTvPin() {
        _pairingPinTarget.value = null
        googleTvClient.disconnect()
        _status.value = if (isAppRegistered) ConnectionStatus.READY else ConnectionStatus.DISCONNECTED
    }

    private fun startDiscoverableCountdown(seconds: Int) {
        discoverableTimerJob?.cancel()
        discoverableTimerJob = scope.launch {
            var rem = seconds
            _discoverableRemainingSec.value = rem
            while (rem > 0 && _status.value != ConnectionStatus.CONNECTED) {
                delay(1000L)
                rem--
                _discoverableRemainingSec.value = rem
            }
            _discoverableRemainingSec.value = 0
        }
    }

    private fun stopDiscoverableCountdown() {
        discoverableTimerJob?.cancel()
        _discoverableRemainingSec.value = 0
    }

    fun startBtScan() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return
        try {
            _scannedBtDevices.value = emptyList()
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            adapter.startDiscovery()
        } catch (_: Exception) {}
    }

    fun pairAndConnectDevice(device: BluetoothDevice) {
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {}
        prefs.edit()
            .putString("last_conn_mode", "bt")
            .putString("last_device_mac", device.address)
            .apply()

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            connect(device)
        } else {
            _connectedDeviceName.value = device.name ?: device.address
            _status.value = ConnectionStatus.CONNECTING
            try {
                device.createBond()
            } catch (_: Exception) {
                connect(device)
            }
        }
    }

    fun startSleepTimer(durationSeconds: Int) {
        sleepTimerJob?.cancel()
        if (durationSeconds <= 0) {
            _sleepTimerRemainingSec.value = 0
            releaseTimerWakeLock()
            syncKeepAliveService()
            return
        }
        val endTimeMs = SystemClock.elapsedRealtime() + durationSeconds * 1000L
        acquireTimerWakeLock(durationSeconds)
        _sleepTimerRemainingSec.value = durationSeconds
        syncKeepAliveService()

        sleepTimerJob = scope.launch {
            try {
                while (true) {
                    val remainingMs = endTimeMs - SystemClock.elapsedRealtime()
                    if (remainingMs <= 0L) {
                        _sleepTimerRemainingSec.value = 0
                        break
                    }
                    val remSec = ((remainingMs + 999L) / 1000L).toInt()
                    _sleepTimerRemainingSec.value = remSec
                    if (remSec % 30 == 0 || remSec <= 10) {
                        syncKeepAliveService()
                    }
                    delay(minOf(1000L, remainingMs))
                }
                triggerPowerOffDevice()
            } finally {
                releaseTimerWakeLock()
                syncKeepAliveService()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingSec.value = 0
        releaseTimerWakeLock()
        syncKeepAliveService()
    }

    private fun triggerPowerOffDevice() {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_SLEEP)
            googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_POWER)
            return
        }
        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            sendUdpPacket("K:APPS", wifiTarget)
            return
        }
        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val lowP = (HidDescriptor.MEDIA_POWER and 0xFF).toByte()
            val highP = ((HidDescriptor.MEDIA_POWER shr 8) and 0xFF).toByte()
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(lowP, highP))
            delay(60)
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            delay(40)

            val lowS = (HidDescriptor.MEDIA_SLEEP and 0xFF).toByte()
            val highS = ((HidDescriptor.MEDIA_SLEEP shr 8) and 0xFF).toByte()
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(lowS, highS))
            delay(60)
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            delay(20)
        }
    }

    private fun sendUdpPacket(payload: String, targetHost: PcServerHost? = activeWifiHost) {
        val host = targetHost ?: return
        scope.launch {
            try {
                val bytes = payload.toByteArray(Charsets.UTF_8)
                val address = InetAddress.getByName(host.ip)
                val packet = DatagramPacket(bytes, bytes.size, address, host.port)
                udpSocket.send(packet)
            } catch (_: Exception) {}
        }
    }

    fun discoverPcServers() {
        googleTvClient.startDiscovery()
        if (_isScanningLan.value) return
        scope.launch {
            _isScanningLan.value = true
            val found = mutableMapOf<String, PcServerHost>()
            _discoveredPcHosts.value.forEach { found[it.ip] = it }

            var multicastLock: WifiManager.MulticastLock? = null
            var scanSocket: DatagramSocket? = null
            try {
                multicastLock = wifiManager?.createMulticastLock("nexus_udp_discover")?.apply {
                    setReferenceCounted(true)
                    acquire()
                }

                scanSocket = DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 350
                }

                val discoverBytes = "NEXUS_DISCOVER".toByteArray(Charsets.UTF_8)
                val targets = mutableSetOf<InetAddress>()
                targets.add(InetAddress.getByName("255.255.255.255"))

                try {
                    val interfaces = NetworkInterface.getNetworkInterfaces()
                    while (interfaces.hasMoreElements()) {
                        val netIf = interfaces.nextElement()
                        if (!netIf.isUp || netIf.isLoopback) continue
                        for (ifAddr: InterfaceAddress in netIf.interfaceAddresses) {
                            ifAddr.broadcast?.let { targets.add(it) }
                        }
                    }
                } catch (_: Exception) {}

                repeat(2) {
                    for (addr in targets) {
                        try {
                            val pkt = DatagramPacket(discoverBytes, discoverBytes.size, addr, UDP_PORT)
                            scanSocket.send(pkt)
                        } catch (_: Exception) {}
                    }
                    delay(60)
                }

                val buf = ByteArray(512)
                val start = SystemClock.uptimeMillis()
                while (SystemClock.uptimeMillis() - start < 1100L) {
                    try {
                        val recvPkt = DatagramPacket(buf, buf.size)
                        scanSocket.receive(recvPkt)
                        val reply = String(recvPkt.data, 0, recvPkt.length, Charsets.UTF_8).trim()
                        if (reply.startsWith("NEXUS_HOST:")) {
                            val hostName = reply.removePrefix("NEXUS_HOST:").ifBlank { "Windows PC" }
                            val hostIp = recvPkt.address.hostAddress ?: continue
                            val host = PcServerHost(hostName, hostIp, UDP_PORT)
                            found[hostIp] = host
                            _discoveredPcHosts.value = found.values.toList()
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            } finally {
                try { scanSocket?.close() } catch (_: Exception) {}
                try {
                    if (multicastLock?.isHeld == true) multicastLock.release()
                } catch (_: Exception) {}
                _isScanningLan.value = false
            }
        }
    }

    fun connectToPcServer(host: PcServerHost) {
        scope.launch {
            try {
                connectedDevice?.let { hidDevice?.disconnect(it) }
            } catch (_: Exception) {}
            googleTvClient.disconnect()
            activeGoogleTvHost = null
            _isGoogleTvMode.value = false
            connectedDevice = null
            stopDiscoverableCountdown()

            activeWifiHost = host
            _isWifiMode.value = true
            _connectedDeviceName.value = host.name
            _status.value = ConnectionStatus.CONNECTED

            prefs.edit()
                .putString("last_conn_mode", "wifi")
                .putString("last_pc_ip", host.ip)
                .putString("last_pc_name", host.name)
                .apply()
            markPcHostKnown(host)

            try {
                val probeSocket = DatagramSocket().apply { soTimeout = 500 }
                val data = "NEXUS_DISCOVER".toByteArray(Charsets.UTF_8)
                val addr = InetAddress.getByName(host.ip)
                probeSocket.send(DatagramPacket(data, data.size, addr, host.port))
                val buf = ByteArray(256)
                val resp = DatagramPacket(buf, buf.size)
                probeSocket.receive(resp)
                val text = String(resp.data, 0, resp.length, Charsets.UTF_8).trim()
                if (text.startsWith("NEXUS_HOST:")) {
                    val realName = text.removePrefix("NEXUS_HOST:").ifBlank { host.name }
                    val updated = host.copy(name = realName)
                    activeWifiHost = updated
                    _connectedDeviceName.value = realName
                    prefs.edit().putString("last_pc_name", realName).apply()
                    markPcHostKnown(updated)
                }
                probeSocket.close()
            } catch (_: Exception) {}
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isAppRegistered = registered
            if (registered) {
                if (activeWifiHost != null || activeGoogleTvHost != null) return
                val lastMode = prefs.getString("last_conn_mode", "bt")
                val lastMac = prefs.getString("last_device_mac", null)
                val target = if (lastMode == "bt") {
                    getPairedDevices().find { it.address == lastMac } ?: pluggedDevice
                } else null

                if (target != null) {
                    connect(target)
                } else {
                    _status.value = ConnectionStatus.READY
                }
            } else if (activeWifiHost == null && activeGoogleTvHost == null) {
                connectedDevice = null
                _connectedDeviceName.value = null
                _status.value = ConnectionStatus.DISCONNECTED
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    googleTvClient.disconnect()
                    activeGoogleTvHost = null
                    _isGoogleTvMode.value = false
                    activeWifiHost = null
                    _isWifiMode.value = false
                    connectedDevice = device
                    _connectedDeviceName.value = device?.name ?: "Host"
                    _status.value = ConnectionStatus.CONNECTED
                    stopDiscoverableCountdown()
                    device?.address?.let {
                        prefs.edit()
                            .putString("last_conn_mode", "bt")
                            .putString("last_device_mac", it)
                            .apply()
                        markBtDeviceKnown(it)
                    }
                    releaseAllKeysNow()
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    if (activeWifiHost == null && activeGoogleTvHost == null) {
                        _status.value = ConnectionStatus.CONNECTING
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice?.address == device?.address || connectedDevice == null) {
                        connectedDevice = null
                        if (activeWifiHost == null && activeGoogleTvHost == null) {
                            _connectedDeviceName.value = null
                            _status.value = if (isAppRegistered) ConnectionStatus.READY else ConnectionStatus.DISCONNECTED
                        }
                    }
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = proxy as BluetoothHidDevice
                if (!isAppRegistered) {
                    registerHidApp()
                } else {
                    autoReconnectIfNeeded()
                }
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = null
                isAppRegistered = false
                connectedDevice = null
                if (activeWifiHost == null && activeGoogleTvHost == null) {
                    _status.value = ConnectionStatus.DISCONNECTED
                }
            }
        }
    }

    private fun registerHidApp() {
        val service = hidDevice ?: return
        if (isAppRegistered) {
            autoReconnectIfNeeded()
            return
        }
        val registered = try {
            service.registerApp(sdpSettings, null, qosOut, callbackExecutor, hidCallback)
        } catch (_: Exception) {
            false
        }
        if (!registered && activeWifiHost == null && activeGoogleTvHost == null) {
            _status.value = ConnectionStatus.UNSUPPORTED
        }
    }

    private fun autoReconnectIfNeeded() {
        if (activeWifiHost != null || activeGoogleTvHost != null) return
        val lastMode = prefs.getString("last_conn_mode", "bt")
        if (lastMode == "wifi" || lastMode == "gtv") return
        if (connectedDevice != null && _status.value == ConnectionStatus.CONNECTED) return
        val lastMac = prefs.getString("last_device_mac", null) ?: return
        val target = getPairedDevices().find { it.address == lastMac } ?: return
        connect(target)
    }

    fun initialize() {
        discoverPcServers()

        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            if (activeWifiHost == null && activeGoogleTvHost == null) {
                _status.value = ConnectionStatus.BT_OFF
            }
            return
        }
        if (hidDevice != null && isAppRegistered) {
            if (connectedDevice == null && activeWifiHost == null && activeGoogleTvHost == null) {
                autoReconnectIfNeeded()
            }
            return
        }
        if (hidDevice != null) {
            registerHidApp()
            return
        }
        adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE)
    }

    fun resetHidService() {
        scope.launch {
            googleTvClient.disconnect()
            activeGoogleTvHost = null
            _isGoogleTvMode.value = false
            activeWifiHost = null
            _isWifiMode.value = false
            _status.value = ConnectionStatus.CONNECTING
            try {
                releaseAllKeysNow()
                connectedDevice?.let { hidDevice?.disconnect(it) }
                hidDevice?.unregisterApp()
            } catch (_: Exception) {}
            isAppRegistered = false
            connectedDevice = null
            delay(500)
            registerHidApp()
        }
    }

    fun requestDiscoverable(activityContext: Context, durationSeconds: Int = 120) {
        if (hidDevice == null || !isAppRegistered) {
            initialize()
        }
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {}

        // Anuncia classe Periférico HID Combo (0x0025C0) idêntico ao 1º script funcional
        try {
            val adapter = bluetoothAdapter
            if (adapter != null) {
                val setCod = adapter.javaClass.getMethod("setBluetoothClass", BluetoothClass::class.java)
                val ctor = BluetoothClass::class.java.getDeclaredConstructor(Int::class.javaPrimitiveType)
                ctor.isAccessible = true
                val hidClass = ctor.newInstance(0x0025C0)
                setCod.invoke(adapter, hidClass)
            }
        } catch (_: Exception) {}

        startDiscoverableCountdown(durationSeconds)
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, durationSeconds)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activityContext.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun openBluetoothSettings(activityContext: Context) {
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {}
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activityContext.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun getPairedDevices(): List<BluetoothDevice> {
        val bonded = try {
            bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        return bonded.sortedByDescending {
            it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL
        }
    }

    fun connect(device: BluetoothDevice) {
        googleTvClient.disconnect()
        activeGoogleTvHost = null
        _isGoogleTvMode.value = false
        activeWifiHost = null
        _isWifiMode.value = false
        prefs.edit()
            .putString("last_conn_mode", "bt")
            .putString("last_device_mac", device.address)
            .apply()

        val service = hidDevice
        if (service == null || !isAppRegistered) {
            initialize()
            return
        }
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {}

        if (connectedDevice?.address == device.address && _status.value == ConnectionStatus.CONNECTED) {
            return
        }
        _connectedDeviceName.value = device.name ?: device.address
        _status.value = ConnectionStatus.CONNECTING
        service.connect(device)
    }

    fun disconnect() {
        releaseAllKeysNow()
        googleTvClient.disconnect()
        activeGoogleTvHost = null
        _isGoogleTvMode.value = false
        activeWifiHost = null
        _isWifiMode.value = false
        try {
            connectedDevice?.let { hidDevice?.disconnect(it) }
        } catch (_: Exception) {}
        connectedDevice = null
        _connectedDeviceName.value = null
        _status.value = if (isAppRegistered) ConnectionStatus.READY else ConnectionStatus.DISCONNECTED
    }

    fun releaseAllKeysNow() {
        val dev = connectedDevice ?: return
        val service = hidDevice ?: return
        try {
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, ByteArray(8))
            service.sendReport(dev, HidDescriptor.REPORT_ID_MOUSE, byteArrayOf(0, 0, 0, 0))
        } catch (_: Exception) {}
    }

    fun sendMenuKey() {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_MENU)
            return
        }
        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            sendUdpPacket("K:APPS", wifiTarget)
            return
        }
        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val low = (HidDescriptor.MEDIA_MENU and 0xFF).toByte()
            val high = ((HidDescriptor.MEDIA_MENU shr 8) and 0xFF).toByte()
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(low, high))
            delay(35)
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            delay(18)
            val press = byteArrayOf(0, 0, HidDescriptor.KEY_APPLICATION.toByte(), 0, 0, 0, 0, 0)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, press)
            delay(35)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, ByteArray(8))
            delay(18)
        }
    }

    fun sendAppSwitchKey() {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_APP_SWITCH)
            return
        }
        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            sendUdpPacket("K:APPS", wifiTarget)
            return
        }
        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val press = byteArrayOf(HidDescriptor.MOD_ALT.toByte(), 0, HidDescriptor.KEY_TAB.toByte(), 0, 0, 0, 0, 0)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, press)
            delay(45)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, ByteArray(8))
            delay(18)
        }
    }

    fun sendConsumerKey(usageCode: Int, holdMs: Long = 35L) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            val gtvKey = when (usageCode) {
                HidDescriptor.MEDIA_VOL_UP -> GoogleTvClient.KEYCODE_VOLUME_UP
                HidDescriptor.MEDIA_VOL_DOWN -> GoogleTvClient.KEYCODE_VOLUME_DOWN
                HidDescriptor.MEDIA_MUTE -> GoogleTvClient.KEYCODE_VOLUME_MUTE
                HidDescriptor.MEDIA_PLAY_PAUSE -> GoogleTvClient.KEYCODE_MEDIA_PLAY_PAUSE
                HidDescriptor.MEDIA_NEXT -> GoogleTvClient.KEYCODE_MEDIA_NEXT
                HidDescriptor.MEDIA_PREV -> GoogleTvClient.KEYCODE_MEDIA_PREVIOUS
                HidDescriptor.MEDIA_FAST_FORWARD -> GoogleTvClient.KEYCODE_MEDIA_FAST_FORWARD
                HidDescriptor.MEDIA_REWIND -> GoogleTvClient.KEYCODE_MEDIA_REWIND
                HidDescriptor.MEDIA_HOME -> GoogleTvClient.KEYCODE_HOME
                HidDescriptor.MEDIA_BACK -> GoogleTvClient.KEYCODE_BACK
                HidDescriptor.MEDIA_SEARCH -> GoogleTvClient.KEYCODE_SEARCH
                HidDescriptor.MEDIA_POWER -> GoogleTvClient.KEYCODE_POWER
                HidDescriptor.MEDIA_SLEEP -> GoogleTvClient.KEYCODE_SLEEP
                else -> null
            }
            if (gtvKey != null) googleTvClient.sendKeyPress(gtvKey)
            return
        }

        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            val keyCmd = when (usageCode) {
                HidDescriptor.MEDIA_VOL_UP -> "K:VOL_UP"
                HidDescriptor.MEDIA_VOL_DOWN -> "K:VOL_DOWN"
                HidDescriptor.MEDIA_MUTE -> "K:MUTE"
                HidDescriptor.MEDIA_PLAY_PAUSE -> "K:PLAY"
                HidDescriptor.MEDIA_NEXT, HidDescriptor.MEDIA_FAST_FORWARD -> "K:NEXT"
                HidDescriptor.MEDIA_PREV, HidDescriptor.MEDIA_REWIND -> "K:PREV"
                HidDescriptor.MEDIA_HOME -> "K:HOME"
                HidDescriptor.MEDIA_BACK -> "K:BACK"
                HidDescriptor.MEDIA_SEARCH -> "K:HOME"
                HidDescriptor.MEDIA_POWER, HidDescriptor.MEDIA_SLEEP -> "K:APPS"
                else -> null
            }
            if (keyCmd != null) sendUdpPacket(keyCmd, wifiTarget)
            return
        }

        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val low = (usageCode and 0xFF).toByte()
            val high = ((usageCode shr 8) and 0xFF).toByte()
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(low, high))
            delay(holdMs)
            service.sendReport(dev, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            delay(18)
        }
    }

    fun sendKeyboardKey(keyCode: Int, modifier: Int = 0, holdMs: Long = 35L) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            val gtvKey = when (keyCode) {
                HidDescriptor.KEY_UP -> GoogleTvClient.KEYCODE_DPAD_UP
                HidDescriptor.KEY_DOWN -> GoogleTvClient.KEYCODE_DPAD_DOWN
                HidDescriptor.KEY_LEFT -> GoogleTvClient.KEYCODE_DPAD_LEFT
                HidDescriptor.KEY_RIGHT -> GoogleTvClient.KEYCODE_DPAD_RIGHT
                HidDescriptor.KEY_ENTER -> GoogleTvClient.KEYCODE_DPAD_CENTER
                HidDescriptor.KEY_ESC -> GoogleTvClient.KEYCODE_BACK
                HidDescriptor.KEY_BACKSPACE -> GoogleTvClient.KEYCODE_DEL
                HidDescriptor.KEY_SPACE -> GoogleTvClient.KEYCODE_SPACE
                HidDescriptor.KEY_TAB -> GoogleTvClient.KEYCODE_MENU
                else -> null
            }
            if (gtvKey != null) {
                googleTvClient.sendKeyPress(gtvKey, longPress = holdMs > 300L)
            }
            return
        }

        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            val keyCmd = when (keyCode) {
                HidDescriptor.KEY_UP -> "K:UP"
                HidDescriptor.KEY_DOWN -> "K:DOWN"
                HidDescriptor.KEY_LEFT -> "K:LEFT"
                HidDescriptor.KEY_RIGHT -> "K:RIGHT"
                HidDescriptor.KEY_ENTER -> "K:OK"
                HidDescriptor.KEY_ESC -> "K:ESC"
                HidDescriptor.KEY_BACKSPACE -> "K:BACKSPACE"
                HidDescriptor.KEY_TAB -> "K:APPS"
                else -> null
            }
            if (keyCmd != null) sendUdpPacket(keyCmd, wifiTarget)
            return
        }

        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val press = byteArrayOf(modifier.toByte(), 0, keyCode.toByte(), 0, 0, 0, 0, 0)
            val release = ByteArray(8)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, press)
            delay(holdMs)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, release)
            delay(18)
        }
    }

    fun sendBackKey(longPress: Boolean = false) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_BACK, longPress = longPress)
            return
        }

        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            if (longPress) {
                sendUdpPacket("K:ESC", wifiTarget)
            } else {
                sendUdpPacket("K:BACK", wifiTarget)
            }
            return
        }

        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val pressEsc = byteArrayOf(0, 0, HidDescriptor.KEY_ESC.toByte(), 0, 0, 0, 0, 0)
            val releaseKb = ByteArray(8)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, pressEsc)
            delay(40)
            service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, releaseKb)
            delay(18)
        }
    }

    fun sendText(text: String) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            googleTvClient.sendTextSequential(text)
            return
        }

        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            if (text.isNotEmpty()) {
                sendUdpPacket("T:$text", wifiTarget)
            }
            return
        }

        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            val release = ByteArray(8)
            for (ch in text) {
                val pair = HidDescriptor.CHAR_MAP[ch] ?: continue
                val press = byteArrayOf(pair.first.toByte(), 0, pair.second.toByte(), 0, 0, 0, 0, 0)
                service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, press)
                delay(24)
                service.sendReport(dev, HidDescriptor.REPORT_ID_KEYBOARD, release)
                delay(24)
            }
        }
    }

    fun sendMouseDelta(
        rawDxPx: Float,
        rawDyPx: Float,
        sensitivity: Float,
        accelerationEnabled: Boolean,
        antiJitterEnabled: Boolean
    ) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            val stepThreshold = (42f * screenDensity) / sensitivity.coerceIn(0.6f, 2.5f)
            gtvGestureAccX += rawDxPx
            gtvGestureAccY += rawDyPx

            if (abs(gtvGestureAccX) >= stepThreshold || abs(gtvGestureAccY) >= stepThreshold) {
                if (abs(gtvGestureAccX) > abs(gtvGestureAccY)) {
                    if (gtvGestureAccX > 0) {
                        googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_RIGHT)
                    } else {
                        googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_LEFT)
                    }
                } else {
                    if (gtvGestureAccY > 0) {
                        googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_DOWN)
                    } else {
                        googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_UP)
                    }
                }
                gtvGestureAccX = 0f
                gtvGestureAccY = 0f
            }
            return
        }

        val wifiTarget = activeWifiHost
        val dev = connectedDevice
        val service = hidDevice
        if (wifiTarget == null && (dev == null || service == null)) return

        val dxDp = rawDxPx / (screenDensity * 0.48f)
        val dyDp = rawDyPx / (screenDensity * 0.48f)

        if (antiJitterEnabled) {
            val alpha = 0.65f
            smoothVx = alpha * dxDp + (1f - alpha) * smoothVx
            smoothVy = alpha * dyDp + (1f - alpha) * smoothVy
        } else {
            smoothVx = dxDp
            smoothVy = dyDp
        }

        val speed = hypot(smoothVx, smoothVy)
        if (antiJitterEnabled && speed < 0.08f) return

        val gain = if (accelerationEnabled) {
            val factor = (0.72f + (speed * 0.28f).pow(1.18f)).coerceIn(0.65f, 2.5f)
            sensitivity * factor
        } else {
            sensitivity
        }

        accDx += smoothVx * gain
        accDy += smoothVy * gain

        val now = SystemClock.uptimeMillis()
        if (now - lastMouseTime < 9L) return

        val sendX = accDx.roundToInt().coerceIn(-127, 127)
        val sendY = accDy.roundToInt().coerceIn(-127, 127)

        if (sendX != 0 || sendY != 0) {
            accDx -= sendX
            accDy -= sendY
            lastMouseTime = now

            if (wifiTarget != null) {
                sendUdpPacket("M:$sendX,$sendY", wifiTarget)
            } else if (dev != null && service != null) {
                service.sendReport(
                    dev,
                    HidDescriptor.REPORT_ID_MOUSE,
                    byteArrayOf(0, sendX.toByte(), sendY.toByte(), 0)
                )
            }
        }
    }

    fun resetMouseAccumulator() {
        accDx = 0f
        accDy = 0f
        smoothVx = 0f
        smoothVy = 0f
        gtvGestureAccX = 0f
        gtvGestureAccY = 0f
    }

    fun sendMouseWheel(wheel: Int) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            if (wheel > 0) {
                googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_UP)
            } else if (wheel < 0) {
                googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_DOWN)
            }
            return
        }

        val clampedW = wheel.coerceIn(-127, 127)
        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            sendUdpPacket("W:$clampedW", wifiTarget)
            return
        }
        val dev = connectedDevice ?: return
        val service = hidDevice ?: return
        service.sendReport(dev, HidDescriptor.REPORT_ID_MOUSE, byteArrayOf(0, 0, 0, clampedW.toByte()))
    }

    fun sendMouseClick(buttonBits: Int) {
        if (activeGoogleTvHost != null && googleTvClient.isConnected) {
            when (buttonBits) {
                2 -> googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_MENU)
                else -> googleTvClient.sendKeyPress(GoogleTvClient.KEYCODE_DPAD_CENTER)
            }
            return
        }

        val wifiTarget = activeWifiHost
        if (wifiTarget != null) {
            val code = when (buttonBits) {
                2 -> "2"
                4 -> "3"
                else -> "1"
            }
            sendUdpPacket("C:$code", wifiTarget)
            return
        }

        reportQueue.trySend {
            val dev = connectedDevice ?: return@trySend
            val service = hidDevice ?: return@trySend
            service.sendReport(dev, HidDescriptor.REPORT_ID_MOUSE, byteArrayOf(buttonBits.toByte(), 0, 0, 0))
            delay(32)
            service.sendReport(dev, HidDescriptor.REPORT_ID_MOUSE, byteArrayOf(0, 0, 0, 0))
            delay(15)
        }
    }
}
