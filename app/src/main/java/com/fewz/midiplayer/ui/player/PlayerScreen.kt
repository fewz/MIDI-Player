package com.fewz.midiplayer.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fewz.midi.Hand
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.practice.ClockMath
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.PracticeLook
import com.fewz.midiplayer.roll.FallingRoll
import com.fewz.midiplayer.roll.RollLayout
import com.fewz.midiplayer.roll.RollStyle
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.roll.flashOf
import com.fewz.midiplayer.roll.keyPaintOf
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.common.LandscapeImmersive
import com.fewz.midiplayer.ui.common.ToastHost
import com.fewz.midiplayer.ui.common.ToastState
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    /** Opens the editor at the given song time (the hit line now). */
    onEdit: (Double) -> Unit,
    onOpenDevices: () -> Unit,
    onRecalibrate: () -> Unit,
    vm: PlayerViewModel = viewModel(),
) {
    LandscapeImmersive()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val midi = remember { (context.applicationContext as MidiPlayerApp).container.midi }
    val devices by midi.state.collectAsStateWithLifecycle()
    val colors = MidiPlayerTheme.colors
    val toast = remember { ToastState() }

    LaunchedEffect(Unit) { vm.toastFlow.collect { toast.show(it) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pause() }

    // the clock: one call per display frame while the screen is visible
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) androidx.compose.runtime.withFrameNanos { vm.onFrame(it) }
        }
    }
    val view = LocalView.current
    DisposableEffect(state.playing) {
        view.keepScreenOn = state.playing
        onDispose { view.keepScreenOn = false }
    }

    var layout by remember { mutableStateOf<RollLayout?>(null) }
    var controlsFlag by remember { mutableStateOf(true) }
    var touchStamp by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var zoomTick by remember { mutableIntStateOf(0) }
    var zoomPill by remember { mutableStateOf(false) }

    val forced = !state.playing || state.atEnd || state.load !is PlayerLoad.Ready || menuOpen
    val controlsVisible = forced || controlsFlag
    LaunchedEffect(state.playing) { if (state.playing) controlsFlag = true }
    LaunchedEffect(state.playing, touchStamp, menuOpen) {
        if (state.playing && !menuOpen && controlsFlag) {
            delay(3000)
            controlsFlag = false
        }
    }
    LaunchedEffect(zoomTick) {
        if (zoomTick > 0) {
            zoomPill = true
            delay(800)
            zoomPill = false
        }
    }

    val canHideNow by rememberUpdatedState(controlsVisible && !forced)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val gestures = Modifier.pointerInput(vm) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val l = layout
            val onKeyboard = l != null && l.isOnKeyboard(down.position.y)
            var moved = false
            var multi = false
            var scrubbing = false
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.count { it.pressed }
                if (pressed >= 2) {
                    if (scrubbing) { vm.scrubEnd(); scrubbing = false }
                    multi = true
                    val zoom = event.calculateZoom()
                    if (zoom != 1f) {
                        vm.setWindow(ClockMath.zoomWindow(vm.windowSeconds, zoom, RollViewport.MIN_WINDOW_PLAYER, RollViewport.MAX_WINDOW_PLAYER))
                        zoomTick++
                    }
                    event.changes.forEach { it.consume() }
                } else if (!multi) {
                    val c = event.changes.first()
                    if (!moved && (c.position - down.position).getDistance() > touchSlop) moved = true
                    if (moved && !onKeyboard && l != null) {
                        if (!scrubbing) { scrubbing = true; vm.scrubStart() }
                        vm.scrubDrag(c.positionChange().y, l.fallHeight / vm.windowSeconds.toFloat())
                        c.consume()
                    }
                }
            } while (event.changes.any { it.pressed })
            if (scrubbing) vm.scrubEnd()
            if (!moved && !multi) {
                if (onKeyboard) {
                    l?.keyAt(down.position.x, down.position.y)?.let(vm::tapKey)
                } else {
                    if (canHideNow) controlsFlag = false else { controlsFlag = true; touchStamp++ }
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(colors.stage).windowInsetsPadding(WindowInsets.displayCutout),
    ) {
        val hands = state.hands
        FallingRoll(
            range = vm.range,
            time = { vm.time },
            windowSeconds = { vm.windowSeconds },
            notes = vm.notes,
            keyPaint = { p -> keyPaintOf(vm.keys[p], p, colors, vm.wallNow) },
            style = RollStyle(
                noteAlpha = { PracticeLook.noteAlpha(hands, it) },
                noteFlash = { p ->
                    val k = vm.keys[p]
                    if (k?.kind == KeyKind.EXPECTED_HELD) flashOf(k.pressedAt, vm.wallNow) else 0f
                },
                hideBefore = { vm.quietBefore },
            ),
            onLayout = { layout = it },
            modifier = Modifier.fillMaxSize().then(gestures),
        )

        // thin progress line while the controls are hidden
        if (!controlsVisible) {
            Canvas(Modifier.fillMaxWidth().height(Dimens.progressLineHidden)) {
                val frac = if (state.duration > 0) (vm.time / state.duration).toFloat().coerceIn(0f, 1f) else 0f
                drawRect(colors.hitLine.copy(alpha = MidiPlayerAlpha.PROGRESS_LINE), size = Size(size.width * frac, size.height))
            }
        }

        AnimatedVisibility(controlsVisible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            PlayerControls(
                state = state,
                uiTime = { vm.uiTime },
                devices = devices,
                onBack = { vm.pause(); onBack() },
                onEdit = { vm.pause(); onEdit(vm.time) },
                onOpenDevices = { vm.pause(); onOpenDevices() },
                onTogglePlay = { touchStamp++; vm.togglePlay() },
                onHands = { vm.setHands(it) },
                onWait = { vm.setWaitMode(it) },
                onSpeed = { vm.setSpeed(it) },
                onScrubStart = { vm.scrubStart() },
                onScrub = { vm.scrubTo(it) },
                onScrubEnd = { vm.scrubEnd() },
                onAddCheckpoint = { touchStamp++; vm.addCheckpoint() },
                onJumpCheckpoint = { touchStamp++; vm.jumpToCheckpoint(it) },
                onRemoveCheckpoint = { vm.removeCheckpoint(it) },
                onClearCheckpoints = { vm.clearCheckpoints() },
                onLoop = { touchStamp++; vm.setLoop(it) },
                onMenuOpenChange = { menuOpen = it },
                modifier = Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touchStamp++
                    }
                },
            )
        }

        // pills and toasts, top centre under the overlay
        Column(
            Modifier.align(Alignment.TopCenter)
                .padding(top = if (controlsVisible) Dimens.barHeight + Dimens.playerRow2Height + Dimens.space2 else Dimens.pillTopOffset),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.space2),
        ) {
            ToastHost(toast, onAction = { id ->
                if (id == PlayerViewModel.ACTION_RECALIBRATE) {
                    vm.pause()
                    onRecalibrate()
                }
            })
            if (vm.waitPill.isNotEmpty()) WaitPill(vm.waitPill)
            if (zoomPill) {
                LabelPill { Text("%.1f s".format(java.util.Locale.US, vm.windowSeconds), style = MaterialTheme.typography.labelMedium.tabular(), color = colors.labelText) }
            }
        }

        when (val load = state.load) {
            PlayerLoad.Loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.loading_notes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Dimens.space2))
                LinearProgressIndicator(Modifier.widthIn(max = Dimens.indeterminateBarWidth).fillMaxWidth().height(Dimens.indeterminateBarHeight))
            }
            is PlayerLoad.Error -> Surface(
                Modifier.align(Alignment.Center).widthIn(max = Dimens.dialogMaxWidth),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline),
            ) {
                Column(Modifier.padding(Dimens.errorCardPadding)) {
                    Text(stringResource(R.string.open_error_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Dimens.space1))
                    Text(load.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(Dimens.space3))
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                        Button(onClick = onBack) { Text("\u2190 " + stringResource(R.string.back)) }
                        OutlinedButton(onClick = vm::load) { Text(stringResource(R.string.retry)) }
                    }
                }
            }
            PlayerLoad.Ready -> if (state.empty) {
                Text(
                    stringResource(R.string.song_empty), Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "Tekan: E4 · G4": the keys the song waits for, each in its hand's colour. Also used by the editor. */
@Composable
fun WaitPill(keys: List<PendingKey>) {
    val colors = MidiPlayerTheme.colors
    LabelPill {
        val prefix = stringResource(R.string.press_keys)
        Text(
            buildAnnotatedString {
                append(prefix)
                keys.forEachIndexed { i, k ->
                    if (i > 0) append(" · ")
                    withStyle(SpanStyle(color = if (k.hand == Hand.RIGHT) colors.rightLight else colors.leftLight)) {
                        append(Format.noteName(k.pitch))
                    }
                }
            },
            style = MaterialTheme.typography.labelMedium.tabular(), color = colors.labelText,
        )
    }
}
