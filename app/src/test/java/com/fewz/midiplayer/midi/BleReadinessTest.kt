package com.fewz.midiplayer.midi

import org.junit.Assert.assertEquals
import org.junit.Test

class BleReadinessTest {
    private fun r(
        sdk: Int = 34, ble: Boolean = true, granted: Boolean = true, asked: Boolean = true,
        rationale: Boolean = false, bt: Boolean = true, location: Boolean = true,
    ) = BlePermissions.readiness(sdk, ble, granted, asked, rationale, bt, location)

    @Test fun everythingFine() = assertEquals(BleReadiness.READY, r())

    @Test fun noBleHardware() = assertEquals(BleReadiness.NOT_SUPPORTED, r(ble = false, granted = false))

    @Test fun permissionNeverAsked() = assertEquals(BleReadiness.NEEDS_PERMISSION, r(granted = false, asked = false))

    @Test fun permissionDeniedCanAskAgain() =
        assertEquals(BleReadiness.PERMISSION_DENIED, r(granted = false, rationale = true))

    @Test fun permissionBlockedForever() = assertEquals(BleReadiness.PERMISSION_BLOCKED, r(granted = false, rationale = false))

    @Test fun bluetoothOff() = assertEquals(BleReadiness.BLUETOOTH_OFF, r(bt = false))

    @Test fun locationOnlyMattersOnAndroid11AndOlder() {
        assertEquals(BleReadiness.LOCATION_OFF, r(sdk = 30, location = false))
        assertEquals(BleReadiness.LOCATION_OFF, r(sdk = 26, location = false))
        assertEquals(BleReadiness.READY, r(sdk = 31, location = false))
    }

    @Test fun permissionBeatsBluetoothState() = assertEquals(BleReadiness.NEEDS_PERMISSION, r(granted = false, asked = false, bt = false))

    @Test fun requiredPermissionsBySdk() {
        assertEquals(2, BlePermissions.required(31).size)
        assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION"), BlePermissions.required(30))
    }

    @Test fun signalWords() {
        assertEquals(Signal.STRONG, Signal.of(-50))
        assertEquals(Signal.STRONG, Signal.of(-60))
        assertEquals(Signal.MEDIUM, Signal.of(-61))
        assertEquals(Signal.MEDIUM, Signal.of(-80))
        assertEquals(Signal.WEAK, Signal.of(-81))
    }
}
