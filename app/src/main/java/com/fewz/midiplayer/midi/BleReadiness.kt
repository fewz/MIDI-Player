package com.fewz.midiplayer.midi

import android.Manifest

/** What stops the Bluetooth scan from working right now (decided in this order). */
enum class BleReadiness {
    NOT_SUPPORTED,

    /** Permission never asked: tapping "Cari" asks for it. */
    NEEDS_PERMISSION,

    /** Denied, but Android will still show the dialog. */
    PERMISSION_DENIED,

    /** Denied with "don't ask again": only the app settings can fix it. */
    PERMISSION_BLOCKED,
    BLUETOOTH_OFF,

    /** Android 11 and older only: the location switch must be on to find BLE devices. */
    LOCATION_OFF,
    READY,
}

object BlePermissions {
    /** Permissions needed to scan and connect: Bluetooth ones on Android 12+, location before that. */
    fun required(sdk: Int): List<String> =
        if (sdk >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun readiness(
        sdk: Int,
        bleSupported: Boolean,
        permissionsGranted: Boolean,
        askedBefore: Boolean,
        canShowRationale: Boolean,
        bluetoothOn: Boolean,
        locationOn: Boolean,
    ): BleReadiness = when {
        !bleSupported -> BleReadiness.NOT_SUPPORTED
        !permissionsGranted -> when {
            !askedBefore -> BleReadiness.NEEDS_PERMISSION
            canShowRationale -> BleReadiness.PERMISSION_DENIED
            else -> BleReadiness.PERMISSION_BLOCKED
        }
        !bluetoothOn -> BleReadiness.BLUETOOTH_OFF
        sdk <= 30 && !locationOn -> BleReadiness.LOCATION_OFF
        else -> BleReadiness.READY
    }
}

/** Signal word of a BLE device, from its RSSI (dBm): >= -60 strong, >= -80 medium, below weak. */
enum class Signal {
    STRONG, MEDIUM, WEAK;

    companion object {
        fun of(rssi: Int): Signal = when {
            rssi >= -60 -> STRONG
            rssi >= -80 -> MEDIUM
            else -> WEAK
        }
    }
}
