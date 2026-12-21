package com.fewz.midiplayer.ui.devices

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.data.KeyboardRanges
import com.fewz.midiplayer.midi.KeyboardDevice
import com.fewz.midiplayer.midi.MidiController
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Thin layer between the Devices screen and [MidiController] (which lives as long as the app). */
class DevicesViewModel(app: Application) : AndroidViewModel(app) {
    val midi: MidiController = (app as MidiPlayerApp).container.midi
    val ranges: KeyboardRanges = (app as MidiPlayerApp).container.keyboardRanges
    private val prefs = app.getSharedPreferences("devices", Context.MODE_PRIVATE)
    private var testJob: Job? = null

    /** The Bluetooth permission dialog has been shown at least once (needed to tell "denied" from "never asked"). */
    var askedBluetoothPermission: Boolean
        get() = prefs.getBoolean("asked_bluetooth_permission", false)
        set(v) = prefs.edit().putBoolean("asked_bluetooth_permission", v).apply()

    fun connect(d: KeyboardDevice) = midi.connect(d)

    fun testSound() {
        if (testJob?.isActive == true) return
        testJob = viewModelScope.launch { midi.playTestSound() }
    }

    override fun onCleared() {
        midi.stopScan()
    }
}
