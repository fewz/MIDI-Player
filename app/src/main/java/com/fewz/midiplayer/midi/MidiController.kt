package com.fewz.midiplayer.midi

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

enum class Transport { USB, BLE }

/**
 * A keyboard in a list or connected. "Input" and "output" are from the app's side, as the Devices
 * screen shows them: [hasInput] = the keyboard sends notes to the phone, [hasOutput] = the phone can
 * send notes to the keyboard (so the keyboard makes the sound).
 */
data class KeyboardDevice(
    val id: String,
    val name: String,
    val transport: Transport,
    val hasInput: Boolean,
    val hasOutput: Boolean,
    val rssi: Int? = null,
)

data class DevicesState(
    val usb: List<KeyboardDevice> = emptyList(),
    val ble: List<KeyboardDevice> = emptyList(),
    val scanning: Boolean = false,
    /** A scan ended (by itself or stopped) at least once since the screen opened. */
    val scanDone: Boolean = false,
    val connectingId: String? = null,
    val failedId: String? = null,
    val connected: KeyboardDevice? = null,
    /** "Kirim suara ke keyboard": only meaningful when [connected] has an output. */
    val sendSound: Boolean = true,
) {
    /** True when the app's notes go to the keyboard instead of the phone speaker. */
    val soundToKeyboard: Boolean get() = connected?.hasOutput == true && sendSound
}

/**
 * Everything about the MIDI keyboard, one per app: USB list with hot-plug, BLE scan, one connection,
 * input events and output. Main-thread API (callbacks run on the main looper); [input] may be
 * collected from any thread. Needs a phone to test.
 */
class MidiController(context: Context) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val supportsMidi: Boolean = app.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)
    val supportsBle: Boolean = app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private val midiManager: MidiManager? = if (supportsMidi) app.getSystemService(MidiManager::class.java) else null
    private val bluetoothAdapter: BluetoothAdapter? =
        app.getSystemService(BluetoothManager::class.java)?.adapter

    private val _state = MutableStateFlow(DevicesState())
    val state: StateFlow<DevicesState> = _state.asStateFlow()

    private val _input = MutableSharedFlow<MidiEvent>(extraBufferCapacity = 512)

    /** Notes the keyboard sends. */
    val input: SharedFlow<MidiEvent> = _input.asSharedFlow()

    private val _lost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits once when the connected keyboard goes away by itself (unplugged, out of range). */
    val lost: SharedFlow<Unit> = _lost.asSharedFlow()

    private val usbInfos = HashMap<String, MidiDeviceInfo>()
    private val bleDevices = HashMap<String, BluetoothDevice>()
    private val bleFound = LinkedHashMap<String, KeyboardDevice>()

    private var openDevice: MidiDevice? = null
    private var openInfoId = -1
    private var inputPort: MidiInputPort? = null   // we send to the keyboard through this
    private var outputPort: MidiOutputPort? = null // the keyboard sends to us through this
    private val parser = MidiInputParser()
    private var connectJob: Job? = null
    private var scanJob: Job? = null
    private var scanCallback: ScanCallback? = null

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) = refreshUsb()
        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            refreshUsb()
            if (device.id == openInfoId) onConnectionLost()
        }
    }

    init {
        midiManager?.registerDeviceCallback(deviceCallback, handler)
        refreshUsb()
    }

    // ---- USB ------------------------------------------------------------------------------

    fun refreshUsb() {
        val mm = midiManager ?: return
        usbInfos.clear()
        val list = mm.devices.filter { it.type == MidiDeviceInfo.TYPE_USB }.map { info ->
            val id = "usb:${info.id}"
            usbInfos[id] = info
            KeyboardDevice(id, nameOf(info), Transport.USB, hasInput = info.outputPortCount > 0, hasOutput = info.inputPortCount > 0)
        }
        _state.update { it.copy(usb = list) }
    }

    private fun nameOf(info: MidiDeviceInfo): String {
        val p = info.properties
        return p.getString(MidiDeviceInfo.PROPERTY_NAME)
            ?: listOfNotNull(p.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER), p.getString(MidiDeviceInfo.PROPERTY_PRODUCT))
                .joinToString(" ").ifEmpty { "Keyboard MIDI" }
    }

    // ---- BLE scan -------------------------------------------------------------------------

    fun hasBluetoothPermissions(): Boolean = BlePermissions.required(android.os.Build.VERSION.SDK_INT).all {
        ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothOn(): Boolean = try {
        bluetoothAdapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    fun isLocationOn(): Boolean =
        app.getSystemService(android.location.LocationManager::class.java)
            ?.let { androidx.core.location.LocationManagerCompat.isLocationEnabled(it) } == true

    /** Starts a scan that stops by itself after 15 s. Check [BlePermissions.readiness] first. */
    @SuppressLint("MissingPermission")
    fun startScan() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: return
        if (scanCallback != null) return
        bleFound.clear()
        publishBle()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device
                val name = result.scanRecord?.deviceName
                    ?: try { dev.name } catch (_: SecurityException) { null }
                    ?: dev.address
                val id = "ble:${dev.address}"
                bleDevices[id] = dev
                bleFound[id] = KeyboardDevice(id, name, Transport.BLE, hasInput = true, hasOutput = true, rssi = result.rssi)
                publishBle()
            }

            override fun onScanFailed(errorCode: Int) = stopScan()
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString(BLE_MIDI_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(listOf(filter), settings, callback)
        } catch (_: SecurityException) {
            return
        }
        scanCallback = callback
        _state.update { it.copy(scanning = true) }
        scanJob = scope.launch {
            delay(SCAN_MILLIS)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        val cb = scanCallback ?: return
        scanCallback = null
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
        _state.update { it.copy(scanning = false, scanDone = true) }
    }

    private fun publishBle() {
        val sorted = bleFound.values.sortedByDescending { it.rssi ?: Int.MIN_VALUE }
        _state.update { it.copy(ble = sorted) }
    }

    // ---- connection -----------------------------------------------------------------------

    /** Connects [device]; any other keyboard is disconnected first. The result shows in [state]. */
    @SuppressLint("MissingPermission")
    fun connect(device: KeyboardDevice) {
        val mm = midiManager ?: return
        if (_state.value.connectingId != null) return
        closeConnection()
        _state.update { it.copy(connected = null, connectingId = device.id, failedId = null) }
        val listener = MidiManager.OnDeviceOpenedListener { opened ->
            if (_state.value.connectingId != device.id) {
                opened?.close()
                return@OnDeviceOpenedListener
            }
            connectJob?.cancel()
            if (opened == null) fail(device) else attach(device, opened)
        }
        try {
            when (device.transport) {
                Transport.USB -> {
                    val info = usbInfos[device.id] ?: return fail(device)
                    mm.openDevice(info, listener, handler)
                }
                Transport.BLE -> {
                    val bt = bleDevices[device.id] ?: return fail(device)
                    mm.openBluetoothDevice(bt, listener, handler)
                }
            }
        } catch (_: Exception) {
            return fail(device)
        }
        connectJob = scope.launch {
            delay(CONNECT_MILLIS)
            if (_state.value.connectingId == device.id) fail(device)
        }
    }

    private fun attach(device: KeyboardDevice, opened: MidiDevice) {
        val info = opened.info
        try {
            val out = if (info.outputPortCount > 0) opened.openOutputPort(0) else null
            val inp = if (info.inputPortCount > 0) opened.openInputPort(0) else null
            if (out == null && inp == null) {
                opened.close()
                return fail(device)
            }
            parser.reset()
            out?.connect(object : MidiReceiver() {
                override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    parser.feed(msg, offset, count) { _input.tryEmit(it) }
                }
            })
            openDevice = opened
            openInfoId = info.id
            outputPort = out
            inputPort = inp
            val real = device.copy(hasInput = out != null, hasOutput = inp != null)
            _state.update { it.copy(connected = real, connectingId = null, failedId = null, sendSound = true) }
        } catch (_: Exception) {
            try { opened.close() } catch (_: IOException) {}
            fail(device)
        }
    }

    private fun fail(device: KeyboardDevice) {
        connectJob?.cancel()
        _state.update { it.copy(connectingId = null, failedId = device.id) }
    }

    /** The user disconnects. */
    fun disconnect() {
        connectJob?.cancel()
        sendAllNotesOff()
        closeConnection()
        _state.update { it.copy(connected = null, connectingId = null) }
    }

    private fun onConnectionLost() {
        closeConnection()
        _state.update { it.copy(connected = null, connectingId = null) }
        _lost.tryEmit(Unit)
    }

    private fun closeConnection() {
        try { outputPort?.close() } catch (_: IOException) {}
        try { inputPort?.close() } catch (_: IOException) {}
        try { openDevice?.close() } catch (_: IOException) {}
        outputPort = null; inputPort = null; openDevice = null; openInfoId = -1
    }

    fun setSendSound(enabled: Boolean) {
        if (!enabled) sendAllNotesOff()
        _state.update { it.copy(sendSound = enabled) }
    }

    // ---- output ---------------------------------------------------------------------------

    /** Sends raw bytes to the keyboard; false when nothing is connected for output. */
    fun send(bytes: ByteArray): Boolean {
        val port = inputPort ?: return false
        return try {
            port.send(bytes, 0, bytes.size)
            true
        } catch (_: IOException) {
            false
        }
    }

    fun noteOn(pitch: Int, velocity: Int) = send(MidiOut.noteOn(pitch, velocity))
    fun noteOff(pitch: Int) = send(MidiOut.noteOff(pitch))
    fun sendAllNotesOff() = send(MidiOut.allNotesOff())

    /** The "Tes suara" button: C - E - G - C, 200 ms each. */
    suspend fun playTestSound() {
        for (p in intArrayOf(60, 64, 67, 72)) {
            noteOn(p, 90)
            delay(200)
            noteOff(p)
        }
    }

    companion object {
        const val BLE_MIDI_SERVICE = "03B80E5A-EDE8-4B33-A751-6CE34EC4C700"
        const val SCAN_MILLIS = 15_000L
        const val CONNECT_MILLIS = 15_000L
    }
}
