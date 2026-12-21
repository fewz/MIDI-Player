package com.fewz.midiplayer.ui.devices

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.PianoOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fewz.midiplayer.R
import com.fewz.midiplayer.data.KeyboardRange
import com.fewz.midiplayer.midi.BlePermissions
import com.fewz.midiplayer.midi.BleReadiness
import com.fewz.midiplayer.midi.DevicesState
import com.fewz.midiplayer.midi.KeyboardDevice
import com.fewz.midiplayer.midi.Signal
import com.fewz.midiplayer.midi.Transport
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(onBack: () -> Unit, openCalibration: Boolean = false, vm: DevicesViewModel = viewModel()) {
    val midi = vm.midi
    val state by midi.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var lastCalName by remember { mutableStateOf<String?>(null) }

    fun requiredPermissions() = BlePermissions.required(Build.VERSION.SDK_INT)

    fun readiness(): BleReadiness {
        val activity = context as? Activity
        val missing = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        return BlePermissions.readiness(
            sdk = Build.VERSION.SDK_INT,
            bleSupported = midi.supportsBle,
            permissionsGranted = missing.isEmpty(),
            askedBefore = vm.askedBluetoothPermission,
            canShowRationale = activity != null && missing.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) },
            bluetoothOn = midi.isBluetoothOn(),
            locationOn = midi.isLocationOn(),
        )
    }

    // ---- calibration dialog (docs/design/keyboard-range.md 1.1) ----
    val ranges by vm.ranges.entries.collectAsStateWithLifecycle()
    // null = closed, false = manual (Batal), true = automatic (Lewati)
    var dialogAuto by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var manualConsumed by rememberSaveable { mutableStateOf(false) }
    val kb = state.connected?.takeIf { it.hasInput }
    LaunchedEffect(kb?.name) {
        val name = kb?.name
        if (name == null) {
            // keyboard gone: close, and let the auto dialog come back if it reconnects
            if (dialogAuto != null) {
                dialogAuto = null
                lastCalName?.let { vm.ranges.unmarkPrompted(it) }
            }
        } else if (openCalibration && !manualConsumed) {
            manualConsumed = true
            dialogAuto = false
        } else if (vm.ranges.get(name) == null && vm.ranges.markPrompted(name)) {
            dialogAuto = true
        }
        lastCalName = name
    }

    // tick makes this recompute after a permission dialog, a settings round trip, or on resume
    val readiness = remember(tick, state.scanning) { readiness() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        midi.refreshUsb()
        tick++
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.askedBluetoothPermission = true
        tick++
        if (readiness() == BleReadiness.READY) midi.startScan()
    }
    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }

    fun requestPermission() = permissionLauncher.launch(requiredPermissions().toTypedArray())

    fun scan() {
        when (readiness()) {
            BleReadiness.NEEDS_PERMISSION, BleReadiness.PERMISSION_DENIED -> requestPermission()
            BleReadiness.READY -> if (state.scanning) midi.stopScan() else midi.startScan()
            else -> {}
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.devices_title_text), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (!midi.supportsMidi) {
                NoMidi()
                return@Box
            }
            LazyColumn(Modifier.widthIn(max = Dimens.devicesMaxWidth).fillMaxSize().padding(horizontal = Dimens.space4)) {
                state.connected?.let { c ->
                    item {
                        StatusCard(
                            c, state, ranges[c.name],
                            onCalibrate = { dialogAuto = false },
                            onSendSound = midi::setSendSound, onTest = vm::testSound, onDisconnect = midi::disconnect,
                        )
                    }
                }
                item {
                    SectionHeader(stringResource(R.string.devices_usb)) {
                        TextButton(onClick = midi::refreshUsbManually, enabled = !state.usbRefreshing) {
                            if (state.usbRefreshing) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(Dimens.space1))
                            Text(stringResource(R.string.devices_refresh))
                        }
                    }
                }
                if (state.usb.isEmpty()) {
                    item { Hint(stringResource(R.string.devices_no_usb)) }
                    item { UsbDiagnosis(state) }
                } else {
                    items(state.usb.size) { i -> DeviceRow(state.usb[i], state, vm::connect) }
                }
                item {
                    SectionHeader(stringResource(R.string.devices_bluetooth)) {
                        if (readiness != BleReadiness.NOT_SUPPORTED) {
                            TextButton(onClick = ::scan) {
                                Icon(Icons.AutoMirrored.Outlined.BluetoothSearching, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(Dimens.space1))
                                Text(stringResource(if (state.scanning) R.string.devices_stop else R.string.devices_scan))
                            }
                        }
                    }
                    if (state.scanning) LinearProgressIndicator(Modifier.fillMaxWidth().heightIn(max = Dimens.scanBarHeight))
                }
                when (readiness) {
                    BleReadiness.NOT_SUPPORTED -> item { Hint(stringResource(R.string.devices_no_ble)) }
                    BleReadiness.BLUETOOTH_OFF -> item {
                        InlineCard(stringResource(R.string.devices_bt_off), stringResource(R.string.devices_bt_on)) {
                            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }
                    }
                    BleReadiness.LOCATION_OFF -> item {
                        InlineCard(stringResource(R.string.devices_location_off), stringResource(R.string.devices_location_settings)) {
                            enableBluetooth.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        }
                    }
                    BleReadiness.PERMISSION_DENIED -> item {
                        InlineCard(stringResource(R.string.devices_perm_denied), stringResource(R.string.devices_allow), ::requestPermission)
                    }
                    BleReadiness.PERMISSION_BLOCKED -> item {
                        InlineCard(stringResource(R.string.devices_perm_denied), stringResource(R.string.devices_app_settings)) {
                            enableBluetooth.launch(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                            )
                        }
                    }
                    BleReadiness.NEEDS_PERMISSION, BleReadiness.READY -> {
                        if (state.scanning && state.ble.isEmpty()) item { Hint(stringResource(R.string.devices_scanning)) }
                        if (state.ble.isNotEmpty()) items(state.ble.size) { i -> DeviceRow(state.ble[i], state, vm::connect) }
                        if (!state.scanning && state.scanDone && state.ble.isEmpty()) {
                            item {
                                Column {
                                    Hint(stringResource(R.string.devices_none_found))
                                    TextButton(onClick = ::scan) { Text(stringResource(R.string.devices_scan_again)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val auto = dialogAuto
    if (auto != null && kb != null) CalibrationHost(auto, kb, vm) { dialogAuto = null }
}

@Composable
private fun CalibrationHost(auto: Boolean, kb: KeyboardDevice, vm: DevicesViewModel, onClose: () -> Unit) {
    CalibrationDialog(
        deviceName = kb.name, auto = auto, input = vm.midi.input,
        onSave = { lo, hi -> vm.ranges.saveRange(kb.name, lo, hi); onClose() },
        onSkip = { vm.ranges.skip(kb.name); onClose() },
        onDismiss = onClose,
    )
}

@Composable
private fun NoMidi() {
    Column(
        Modifier.fillMaxSize().padding(Dimens.space6), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.PianoOff, null, Modifier.size(Dimens.iconLarge), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(Dimens.space3))
        Text(stringResource(R.string.devices_no_midi), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.size(Dimens.space1))
        Text(
            stringResource(R.string.devices_no_midi_body), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatusCard(
    c: KeyboardDevice, state: DevicesState, range: KeyboardRange?, onCalibrate: () -> Unit,
    onSendSound: (Boolean) -> Unit, onTest: () -> Unit, onDisconnect: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().padding(top = Dimens.space2), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(horizontal = Dimens.cardPaddingH, vertical = Dimens.cardPaddingV)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(Dimens.statusDot).background(MidiPlayerTheme.colors.ok, CircleShape))
                Spacer(Modifier.width(Dimens.space2))
                Text(stringResource(R.string.devices_connected, c.name), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                (if (c.transport == Transport.USB) stringResource(R.string.devices_usb) else stringResource(R.string.devices_bluetooth)) +
                    " · " + ioText(c),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Dimens.space4),
            )
            if (c.hasInput) {
                val calibrated = range as? KeyboardRange.Calibrated
                Row(Modifier.fillMaxWidth().heightIn(min = Dimens.touchMin), verticalAlignment = Alignment.CenterVertically) {
                    if (calibrated != null) {
                        val r = calibrated.range
                        Text(
                            stringResource(R.string.kb_range_row, stringResource(R.string.kb_range, Format.noteName(r.lo), Format.noteName(r.hi), calibrated.keyCount)),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.tabular(), maxLines = 2,
                        )
                    } else {
                        Text(
                            stringResource(R.string.kb_range_none), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        )
                    }
                    TextButton(onClick = onCalibrate) {
                        Text(stringResource(if (calibrated != null) R.string.kb_recalibrate else R.string.kb_calibrate), maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = Dimens.touchMin), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.devices_send_sound), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = state.sendSound && c.hasOutput, onCheckedChange = onSendSound, enabled = c.hasOutput)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space2), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onTest, enabled = c.hasOutput,
                    border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.primary),
                ) { Text(stringResource(R.string.devices_test_sound)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDisconnect) { Text(stringResource(R.string.devices_disconnect)) }
            }
        }
    }
}

@Composable
private fun ioText(d: KeyboardDevice): String = stringResource(
    when {
        d.hasInput && d.hasOutput -> R.string.devices_in_out
        d.hasInput -> R.string.devices_in_only
        else -> R.string.devices_out_only
    },
)

@Composable
private fun SectionHeader(text: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(top = Dimens.sectionHeaderTop, bottom = Dimens.space1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        trailing()
    }
}

/** Why the USB list is empty: nothing on USB at all, a USB device that is not MIDI, or MIDI 2.0 only. */
@Composable
private fun UsbDiagnosis(state: DevicesState) {
    val text = when {
        state.usbMidi2.isNotEmpty() ->
            stringResource(R.string.devices_usb_midi2, state.usbMidi2.joinToString(", "))
        state.usbOther.isNotEmpty() ->
            stringResource(R.string.devices_usb_not_midi, state.usbOther.joinToString(", "))
        else -> stringResource(R.string.devices_usb_nothing)
    }
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Dimens.space2),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = Dimens.space2),
    )
}

@Composable
private fun InlineCard(text: String, button: String, onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(vertical = Dimens.space2), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(Dimens.cardPaddingH)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(Dimens.space2))
            Button(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
private fun DeviceRow(d: KeyboardDevice, state: DevicesState, onConnect: (KeyboardDevice) -> Unit) {
    val connected = state.connected?.id == d.id
    val connecting = state.connectingId == d.id
    val failed = state.failedId == d.id
    val supporting = when {
        failed -> stringResource(R.string.devices_failed)
        d.transport == Transport.USB -> ioText(d)
        d.rssi != null -> stringResource(
            when (Signal.of(d.rssi)) {
                Signal.STRONG -> R.string.devices_signal_strong
                Signal.MEDIUM -> R.string.devices_signal_medium
                Signal.WEAK -> R.string.devices_signal_weak
            },
        )
        else -> ""
    }
    ListItem(
        modifier = Modifier.heightIn(min = Dimens.deviceRowHeight),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Icon(if (d.transport == Transport.USB) Icons.Outlined.Piano else Icons.Outlined.Bluetooth, null, Modifier.size(Dimens.icon))
        },
        headlineContent = { Text(d.name, maxLines = 1) },
        supportingContent = {
            Text(supporting, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = {
            when {
                connected -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = MidiPlayerTheme.colors.ok)
                    Spacer(Modifier.width(Dimens.space1))
                    Text(stringResource(R.string.devices_connected_short), style = MaterialTheme.typography.bodySmall, color = MidiPlayerTheme.colors.ok)
                }
                connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(Dimens.smallSpinner), strokeWidth = 2.dp)
                    Spacer(Modifier.width(Dimens.space2))
                    Text(stringResource(R.string.devices_connecting), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                failed -> TextButton(onClick = { onConnect(d) }) { Text(stringResource(R.string.retry)) }
                else -> OutlinedButton(
                    onClick = { onConnect(d) }, enabled = state.connectingId == null,
                    border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.primary),
                ) { Text(stringResource(R.string.devices_connect)) }
            }
        },
    )
}
