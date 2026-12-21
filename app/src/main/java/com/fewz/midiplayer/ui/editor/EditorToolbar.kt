package com.fewz.midiplayer.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.Help
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.fewz.midi.Hand
import com.fewz.midiplayer.R
import com.fewz.midiplayer.editor.EditorState
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.ui.common.HandChip
import com.fewz.midiplayer.ui.common.Tip
import com.fewz.midiplayer.ui.common.WaitChip
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTextStyles
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The one selected note, for the second title line. */
data class SingleNote(val pitch: Int, val hand: Hand, val start: Double, val duration: Double)

/** What the toolbar needs from [EditorState]; equal values do not recompose it while a drag changes other things. */
@Stable
data class ToolbarModel(
    val noteCount: Int = 0,
    val selectionCount: Int = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val canPaste: Boolean = false,
    val dirty: Boolean = false,
    val selMinPitch: Int = 0,
    val selMaxPitch: Int = 0,
    val selMinStart: Double = 0.0,
    val single: SingleNote? = null,
) {
    companion object {
        fun of(s: EditorState): ToolbarModel {
            val sel = s.selectedNotes
            return ToolbarModel(
                noteCount = s.notes.size, selectionCount = s.selection.size,
                canUndo = s.canUndo, canRedo = s.canRedo, canPaste = s.canPaste, dirty = s.isDirty,
                selMinPitch = sel.minOfOrNull { it.pitch } ?: 0, selMaxPitch = sel.maxOfOrNull { it.pitch } ?: 0,
                selMinStart = sel.minOfOrNull { it.start } ?: 0.0,
                single = sel.singleOrNull()?.let { SingleNote(it.pitch, it.hand, it.start, it.duration) },
            )
        }
    }
}

/** The 48 dp toolbar of the editor (spec 2.3). */
@Composable
fun EditorToolbar(
    vm: EditorViewModel,
    ui: EditorUi,
    m: ToolbarModel,
    range: PitchRange,
    connected: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val width = LocalConfiguration.current.screenWidthDp
    val narrow = width < 780
    val showSaveText = width >= 880
    val ready = ui.load is EditorLoad.Ready
    // edits work while playing too: they pause first
    val editable = ready && !ui.saving && !ui.draftPrompt
    val hasSel = m.selectionCount > 0
    var moreOpen by remember { mutableStateOf(false) }
    var nudgeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(m.selectionCount, ui.playing) { if (m.selectionCount == 0 || ui.playing) nudgeOpen = false }

    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().height(Dimens.barHeight).padding(horizontal = Dimens.toolbarSidePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), enabled = true, onClick = onBack)
            TitleBlock(ui, m, Modifier.weight(1f).widthIn(min = Dimens.toolbarTitleMinWidth))

            ToolButton(
                Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo), editable && m.canUndo,
                tip = if (m.canUndo) stringResource(R.string.undo) else stringResource(R.string.undo_none), onClick = vm::undo,
            )
            ToolButton(
                Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.redo), editable && m.canRedo,
                tip = if (m.canRedo) stringResource(R.string.redo) else stringResource(R.string.redo_none), onClick = vm::redo,
            )
            Separator()
            val playTip = when {
                m.noteCount == 0 -> stringResource(R.string.no_notes_to_play)
                ui.playing -> stringResource(R.string.pause)
                else -> stringResource(R.string.play_from_line)
            }
            ToolButton(
                if (ui.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, playTip,
                ready && !ui.saving && !ui.draftPrompt && m.noteCount > 0, selected = ui.playing, onClick = vm::togglePlay,
            )
            // practice, as in the player: which hand the user plays, and wait mode
            val practiceUsable = ready && !ui.saving && !ui.draftPrompt && m.noteCount > 0
            HandChip(ui.hands, enabled = practiceUsable, onHands = vm::setHands, compact = narrow)
            Spacer(Modifier.width(Dimens.space1))
            WaitChip(
                on = ui.waitMode, allowed = practiceUsable && connected && ui.hands != UserHands.NONE,
                connected = connected, hands = ui.hands, onWait = vm::setWaitMode, compact = narrow,
            )
            Separator()
            ToolButton(
                Icons.Outlined.Checklist, stringResource(R.string.multi_select), editable, selected = ui.multiSelect,
                onClick = vm::toggleMultiSelect,
            )
            if (!narrow) {
                ToolButton(Icons.Outlined.SelectAll, stringResource(R.string.select_all), editable && m.noteCount > 0, onClick = vm::selectAll)
            }
            Separator()
            val needSel = if (hasSel) null else stringResource(R.string.select_first)
            ToolButton(
                Icons.Outlined.Delete, stringResource(R.string.delete_selected), editable && hasSel, tip = needSel ?: stringResource(R.string.delete_selected),
                danger = true, onClick = vm::deleteSelected,
            )
            ToolButton(Icons.Outlined.ContentCopy, stringResource(R.string.copy), editable && hasSel, tip = needSel ?: stringResource(R.string.copy), onClick = vm::copy)
            if (!narrow) {
                ToolButton(Icons.Outlined.ContentCut, stringResource(R.string.cut), editable && hasSel, tip = needSel ?: stringResource(R.string.cut), onClick = vm::cut)
            }
            ToolButton(
                Icons.Outlined.ContentPaste, stringResource(R.string.paste), editable && m.canPaste,
                tip = if (m.canPaste) stringResource(R.string.paste) else stringResource(R.string.clipboard_empty), onClick = vm::paste,
            )
            SwitchHandButton(editable && hasSel, needSel ?: stringResource(R.string.switch_hand), vm::switchHand)
            Separator()
            Box {
                ToolButton(
                    Icons.Outlined.OpenWith, stringResource(R.string.nudge), editable && hasSel, tip = needSel ?: stringResource(R.string.nudge),
                    selected = nudgeOpen, onClick = { nudgeOpen = !nudgeOpen },
                )
                if (nudgeOpen) {
                    NudgePad(
                        canLeft = m.selMinPitch - 1 >= range.lo, canRight = m.selMaxPitch + 1 <= range.hi,
                        canEarlier = m.selMinStart > 0.0, canLater = true,
                        onNudge = { semi, sec -> vm.nudge(semi, sec) }, onDismiss = { nudgeOpen = false },
                    )
                }
            }
            Separator()
            val saveTip = when {
                ui.file == null -> stringResource(R.string.save_new_tip)
                !m.dirty -> stringResource(R.string.no_changes)
                else -> stringResource(R.string.overwrite_tip)
            }
            val saveEnabled = ready && !ui.saving && !ui.playing && !ui.draftPrompt && (ui.file == null || m.dirty)
            Tip(saveTip) {
                OutlinedButton(
                    onClick = onSave, enabled = saveEnabled,
                    modifier = Modifier.height(Dimens.buttonHeight),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = if (showSaveText) 12.dp else 10.dp),
                    border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline.copy(alpha = if (saveEnabled) 1f else MidiPlayerAlpha.DISABLED)),
                ) {
                    if (ui.saving) {
                        CircularProgressIndicator(Modifier.size(Dimens.smallSpinner), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Save, stringResource(R.string.save), Modifier.size(Dimens.toolIcon))
                    }
                    if (showSaveText) {
                        Spacer(Modifier.width(Dimens.space1))
                        Text(stringResource(R.string.save), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Box {
                ToolButton(Icons.Outlined.MoreVert, stringResource(R.string.more), ready, onClick = { moreOpen = true })
                DropdownMenu(moreOpen, { moreOpen = false }) {
                    if (narrow) {
                        MenuItem(Icons.Outlined.SelectAll, R.string.select_all, editable && m.noteCount > 0) { moreOpen = false; vm.selectAll() }
                        MenuItem(Icons.Outlined.ContentCut, R.string.cut, editable && hasSel) { moreOpen = false; vm.cut() }
                    }
                    MenuItem(Icons.Outlined.SaveAs, R.string.save_as, ready && !ui.saving && !ui.playing && !ui.draftPrompt) { moreOpen = false; onSaveAs() }
                    MenuItem(Icons.AutoMirrored.Outlined.Help, R.string.help_gestures, true) { moreOpen = false; onHelp() }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(Dimens.border).background(MaterialTheme.colorScheme.outline))
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label), style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(icon, null, Modifier.size(Dimens.toolIcon)) },
        enabled = enabled, onClick = onClick,
    )
}

@Composable
private fun Separator() {
    Box(
        Modifier.padding(horizontal = Dimens.toolbarSeparatorMargin).size(Dimens.toolbarSeparatorWidth, Dimens.toolbarSeparatorHeight)
            .background(MaterialTheme.colorScheme.outline),
    )
}

/** Title (15 sp) with the unsaved dot, and the second line: file and selection. */
@Composable
private fun TitleBlock(ui: EditorUi, m: ToolbarModel, modifier: Modifier) {
    val colors = MidiPlayerTheme.colors
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val original = stringResource(R.string.file_original)
    val right = stringResource(R.string.hand_right)
    val left = stringResource(R.string.hand_left)
    Column(modifier.padding(horizontal = Dimens.space2), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (ui.load is EditorLoad.Loading) stringResource(R.string.editor_loading_title) else ui.title,
                style = MidiPlayerTextStyles.toolbarTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (m.dirty && ui.load is EditorLoad.Ready) {
                Spacer(Modifier.width(Dimens.space2))
                Tip(stringResource(R.string.dirty_tip)) { Box(Modifier.size(Dimens.statusDot).background(colors.dirty, CircleShape)) }
            }
        }
        if (ui.load is EditorLoad.Ready) {
            val line = buildAnnotatedString {
                val s = m.single
                if (s != null) {
                    append(Format.noteName(s.pitch) + " · ")
                    withStyle(SpanStyle(color = if (s.hand == Hand.RIGHT) colors.rightLight else colors.leftLight)) {
                        append(if (s.hand == Hand.RIGHT) right else left)
                    }
                    append(" · " + Format.timeHundredths(s.start) + " · " + String.format(java.util.Locale.US, "%.2f s", s.duration))
                } else {
                    append(ui.file ?: original)
                    if (m.selectionCount > 0) append(" · " + stringResource(R.string.n_selected, m.selectionCount))
                }
            }
            Text(line, style = MaterialTheme.typography.bodySmall.tabular(), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A 40 dp tool button with a 48 dp touch area; [selected] = toggle on, [danger] = icon turns red while pressed. */
@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tip: String = label,
    selected: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    val shape = RoundedCornerShape(Dimens.radiusSmall)
    val dangerNow = danger && pressed && enabled
    Tip(tip) {
        Box(
            Modifier.size(Dimens.touchMin)
                .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(Dimens.toolButton).clip(shape)
                    .background(
                        when {
                            selected -> MaterialTheme.colorScheme.primaryContainer
                            pressed && enabled -> MaterialTheme.colorScheme.surfaceVariant
                            else -> Color.Transparent
                        },
                    )
                    .then(
                        when {
                            selected -> Modifier.border(Dimens.border, primary, shape)
                            dangerNow -> Modifier.border(Dimens.border, error, shape)
                            else -> Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon, label, Modifier.size(Dimens.toolIcon).alpha(if (enabled) 1f else MidiPlayerAlpha.DISABLED),
                    tint = if (dangerNow) error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** `■ ⇄ ■`: blue swatch, swap icon, green swatch, 56 dp wide. */
@Composable
private fun SwitchHandButton(enabled: Boolean, tip: String, onClick: () -> Unit) {
    val c = MidiPlayerTheme.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(Dimens.radiusSmall)
    Tip(tip) {
        Box(
            Modifier.size(Dimens.toolButtonWide + 8.dp, Dimens.touchMin)
                .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClickLabel = tip, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.size(Dimens.toolButtonWide, Dimens.toolButton).clip(shape)
                    .background(if (pressed && enabled) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .alpha(if (enabled) 1f else MidiPlayerAlpha.DISABLED),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(Dimens.handSwatch).background(c.leftLight, RoundedCornerShape(Dimens.handSwatchRadius)))
                Icon(Icons.Outlined.SwapHoriz, tip, Modifier.padding(horizontal = 2.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                Box(Modifier.size(Dimens.handSwatch).background(c.rightLight, RoundedCornerShape(Dimens.handSwatchRadius)))
            }
        }
    }
}

/**
 * The nudge pad under the button, right-aligned (spec 2.3): up/down = 10 ms later/earlier, left/right = one
 * semitone. Holding repeats. Stays open until a tap outside or Back.
 */
@Composable
private fun NudgePad(
    canLeft: Boolean, canRight: Boolean, canEarlier: Boolean, canLater: Boolean,
    onNudge: (semitones: Int, seconds: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val offsetY = with(LocalDensity.current) { Dimens.touchMin.roundToPx() }
    Popup(
        alignment = Alignment.TopEnd, offset = IntOffset(0, offsetY), onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline), shadowElevation = Dimens.shadowElevation,
        ) {
            Column(Modifier.padding(Dimens.popupPadding), horizontalAlignment = Alignment.CenterHorizontally) {
                RepeatButton(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.nudge_later), canLater) { onNudge(0, 0.01) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RepeatButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.nudge_left), canLeft) { onNudge(-1, 0.0) }
                    Box(Modifier.size(Dimens.nudgeButton), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.nudge_step), style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RepeatButton(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.nudge_right), canRight) { onNudge(1, 0.0) }
                }
                RepeatButton(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.nudge_earlier), canEarlier) { onNudge(0, -0.01) }
            }
        }
    }
}

/** Fires once on press; held for 400 ms it repeats every 80 ms (spec 2.3 nudge pad). */
@Composable
private fun RepeatButton(icon: ImageVector, label: String, enabled: Boolean, onFire: () -> Unit) {
    val scope = rememberCoroutineScope()
    val enabledNow by rememberUpdatedState(enabled)
    val fire by rememberUpdatedState(onFire)
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier.size(Dimens.nudgeButton).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                pressed = true
                if (enabledNow) {
                    fire()
                    val job = scope.launch {
                        delay(REPEAT_FIRST_MS)
                        while (enabledNow) {
                            fire()
                            delay(REPEAT_EVERY_MS)
                        }
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                } else {
                    waitForUpOrCancellation()
                }
                pressed = false
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(Dimens.toolButton).clip(RoundedCornerShape(Dimens.radiusSmall))
                .background(if (pressed && enabled) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(Dimens.toolIcon).alpha(if (enabled) 1f else MidiPlayerAlpha.DISABLED))
        }
    }
}

private const val REPEAT_FIRST_MS = 400L
private const val REPEAT_EVERY_MS = 80L
