package com.fewz.midiplayer.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fewz.midi.Hand
import com.fewz.midiplayer.R
import com.fewz.midiplayer.roll.FallingRoll
import com.fewz.midiplayer.roll.KeyPaint
import com.fewz.midiplayer.roll.RollLayout
import com.fewz.midiplayer.roll.RollNote
import com.fewz.midiplayer.roll.RollNoteSource
import com.fewz.midiplayer.roll.RollStyle
import com.fewz.midiplayer.roll.isBlackKey
import com.fewz.midiplayer.editor.NoteBars
import com.fewz.midiplayer.ui.common.LandscapeImmersive
import com.fewz.midiplayer.ui.common.ToastHost
import com.fewz.midiplayer.ui.common.ToastState
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.PracticeLook
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.roll.flashOf
import com.fewz.midiplayer.roll.keyPaintOf
import com.fewz.midiplayer.ui.player.LabelPill
import com.fewz.midiplayer.ui.player.WaitPill
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerTextStyles
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular
import kotlinx.coroutines.delay

private sealed interface EditorDialog {
    data class SaveAs(val thenLeave: Boolean) : EditorDialog
    data class Overwrite(val thenLeave: Boolean) : EditorDialog
    data object Leave : EditorDialog
    data object Help : EditorDialog
}

/** The note editor (spec 2.3): toolbar, time ruler, falling-notes canvas with touch editing, dialogs. */
@Composable
fun EditorScreen(
    onBack: () -> Unit,
    onOpenOriginal: () -> Unit,
    vm: EditorViewModel = viewModel(),
) {
    LandscapeImmersive()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val editorSt = vm.editor.collectAsStateWithLifecycle()
    val model by remember { derivedStateOf { ToolbarModel.of(editorSt.value) } }
    val colors = MidiPlayerTheme.colors
    val toast = remember { ToastState() }
    val config = LocalConfiguration.current

    LaunchedEffect(config.screenWidthDp) { vm.setFullKeyboard(config.screenWidthDp >= Dimens.wideScreenAllKeys.value) }
    LaunchedEffect(Unit) { vm.toastFlow.collect { toast.show(it) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }

    // the playback clock: one call per display frame while the screen is visible
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) withFrameNanos { vm.onFrame(it) }
        }
    }
    val view = LocalView.current
    DisposableEffect(ui.playing) {
        view.keepScreenOn = ui.playing
        onDispose { view.keepScreenOn = false }
    }

    var layout by remember { mutableStateOf<RollLayout?>(null) }
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }
    var zoomTick by remember { mutableIntStateOf(0) }
    var zoomPill by remember { mutableStateOf(false) }
    LaunchedEffect(zoomTick) {
        if (zoomTick > 0) {
            zoomPill = true
            delay(800)
            zoomPill = false
        }
    }

    // flash of new / pasted notes: 0.55 -> 0 alpha over 400 ms
    val flashAnim = remember { Animatable(1f) }
    LaunchedEffect(vm.flash) {
        if (vm.flash != null) {
            flashAnim.snapTo(0f)
            flashAnim.animateTo(1f, tween(400, easing = LinearOutSlowInEasing))
        }
    }

    fun leave() {
        vm.leaveClean()
        onBack()
    }

    fun requestLeave() {
        if (vm.isPlaying) vm.pause()
        if (model.dirty && ui.load is EditorLoad.Ready) dialog = EditorDialog.Leave else leave()
    }
    BackHandler { requestLeave() }

    // ---- gestures ---------------------------------------------------------------------------
    val scope = rememberCoroutineScope()
    val viewConfig = LocalViewConfiguration.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val gestureUi = remember { EditorGestureUi() }
    val ctx = remember(vm) {
        GestureCtx(
            vm, gestureUi, scope, { layout }, density, viewConfig.touchSlop, viewConfig.longPressTimeoutMillis,
            viewConfig.doubleTapTimeoutMillis, haptic, { zoomTick++ },
        )
    }

    val notes = remember {
        RollNoteSource { from, to, block ->
            for (n in editorSt.value.notesInWindow(from, to)) block(RollNote(n.id, n.pitch, n.start, n.end, n.hand))
        }
    }
    // while practising, the hand the app plays is dimmed as in the player; paused = full colours for editing
    val dimFor by rememberUpdatedState(if (ui.playing) ui.hands else UserHands.NONE)
    val rollStyle = remember {
        RollStyle(
            minHeight = NoteBars.minHeightDp,
            noteAlpha = { PracticeLook.noteAlpha(dimFor, it) },
            noteFlash = { p ->
                val k = vm.keys[p]
                if (k?.kind == KeyKind.EXPECTED_HELD) flashOf(k.pressedAt, vm.wallNow) else 0f
            },
        )
    }
    val context = LocalContext.current
    val midi = remember { (context.applicationContext as MidiPlayerApp).container.midi }
    val devices by midi.state.collectAsStateWithLifecycle()
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.tabular()
    val rulerWidth = if (config.screenHeightDp >= Dimens.rulerTallScreen.value) Dimens.rulerWidthTall else Dimens.rulerWidth

    Box(Modifier.fillMaxSize().background(colors.stage).windowInsetsPadding(WindowInsets.displayCutout)) {
        Column(Modifier.fillMaxSize()) {
            EditorToolbar(
                vm = vm, ui = ui, m = model, range = vm.range, connected = devices.connected != null,
                onBack = { requestLeave() },
                onSave = { dialog = if (ui.file == null) EditorDialog.SaveAs(false) else EditorDialog.Overwrite(false) },
                onSaveAs = { dialog = EditorDialog.SaveAs(false) },
                onHelp = { dialog = EditorDialog.Help },
            )
            Row(Modifier.weight(1f).fillMaxWidth()) {
                EditorRuler(
                    layout = { layout }, time = { vm.time }, window = { vm.windowSeconds },
                    modifier = Modifier.width(rulerWidth).fillMaxHeight().pointerInput(ctx) { awaitEachGesture { scrollOnlyGesture(ctx) } },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    FallingRoll(
                        range = vm.range,
                        time = { vm.time },
                        windowSeconds = { vm.windowSeconds },
                        notes = notes,
                        keyPaint = { p ->
                            val target = gestureUi.targetKey
                            if (target != null && target.first == p) {
                                KeyPaint(colors.hand(target.second == Hand.RIGHT, isBlackKey(p)))
                            } else {
                                keyPaintOf(vm.keys[p], p, colors, vm.wallNow)
                            }
                        },
                        style = rollStyle,
                        onLayout = { layout = it },
                        underNotes = { vp -> drawTimeGrid(vp, colors) },
                        underKeyboard = { vp ->
                            drawSelectionMarks(
                                vp, editorSt.value, colors, ghosts = gestureUi.moving, flashIds = vm.flash?.ids ?: emptySet(),
                                flashAlpha = flashAlphaOf(flashAnim.value),
                            )
                        },
                        overlay = { vp ->
                            val st = editorSt.value
                            if (!ui.playing && !gestureUi.moving && gestureUi.box == null) drawHandles(vp, st, colors, gestureUi.activeHandle)
                            gestureUi.box?.let { drawSelectionBox(vp, it, colors) }
                            gestureUi.label?.let { drawDragLabel(it, colors, textMeasurer, labelStyle) }
                        },
                        modifier = Modifier.fillMaxSize().pointerInput(ctx) { awaitEachGesture { editorGesture(ctx) } },
                    )

                    // toasts and the zoom pill, top centre, 8 dp under the toolbar
                    Column(
                        Modifier.align(Alignment.TopCenter).padding(top = Dimens.pillTopOffset),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Dimens.space2),
                    ) {
                        ToastHost(toast)
                        if (vm.waitPill.isNotEmpty()) WaitPill(vm.waitPill)
                        if (zoomPill) {
                            LabelPill {
                                Text(
                                    "%.1f s".format(java.util.Locale.US, vm.windowSeconds),
                                    style = MaterialTheme.typography.labelMedium.tabular(), color = colors.labelText,
                                )
                            }
                        }
                    }

                    when (val load = ui.load) {
                        EditorLoad.Loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.loading_notes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(Dimens.space2))
                            LinearProgressIndicator(Modifier.widthIn(max = Dimens.indeterminateBarWidth).fillMaxWidth().height(Dimens.indeterminateBarHeight))
                        }
                        is EditorLoad.Error -> Surface(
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
                                    if (load.versionMissing) {
                                        OutlinedButton(onClick = onOpenOriginal) { Text(stringResource(R.string.open_original)) }
                                    } else {
                                        OutlinedButton(onClick = vm::load) { Text(stringResource(R.string.retry)) }
                                    }
                                }
                            }
                        }
                        EditorLoad.Ready -> if (model.noteCount == 0) {
                            Column(
                                Modifier.align(Alignment.Center).padding(horizontal = Dimens.space4),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(stringResource(R.string.editor_empty_1), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.editor_empty_2), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- dialogs ----------------------------------------------------------------------------
    if (ui.draftPrompt && ui.load is EditorLoad.Ready) DraftDialog(onContinue = vm::continueDraft, onDiscard = vm::discardDraft)

    when (val d = dialog) {
        is EditorDialog.SaveAs -> SaveAsDialog(
            defaultName = ui.defaultName, existing = ui.versionNames, saving = ui.saving,
            onSave = { name, result ->
                vm.saveAs(name) { err ->
                    result(err)
                    if (err == null) {
                        dialog = null
                        if (d.thenLeave) leave()
                    }
                }
            },
            onDismiss = { dialog = null },
        )
        is EditorDialog.Overwrite -> OverwriteDialog(
            name = ui.file.orEmpty(),
            onConfirm = {
                dialog = null
                vm.saveOverwrite { err -> if (err == null && d.thenLeave) leave() }
            },
            onDismiss = { dialog = null },
        )
        EditorDialog.Leave -> LeaveDialog(
            onDiscard = {
                dialog = null
                vm.discardAndStopDrafting()
                onBack()
            },
            onCancel = { dialog = null },
            onSave = {
                if (ui.file == null) {
                    dialog = EditorDialog.SaveAs(thenLeave = true)
                } else {
                    dialog = null
                    vm.saveOverwrite { err -> if (err == null) leave() }
                }
            },
        )
        EditorDialog.Help -> HelpSheet(onDismiss = { dialog = null })
        null -> {}
    }
}
