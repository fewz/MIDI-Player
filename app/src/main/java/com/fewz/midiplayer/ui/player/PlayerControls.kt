package com.fewz.midiplayer.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.midi.DevicesState
import com.fewz.midiplayer.practice.Speed
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.common.Tip
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular

/** The two rows floating over the top of the stage (spec 2.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerControls(
    state: PlayerState,
    uiTime: () -> Double,
    devices: DevicesState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenDevices: () -> Unit,
    onTogglePlay: () -> Unit,
    onHands: (UserHands) -> Unit,
    onWait: (Boolean) -> Unit,
    onSpeed: (Int) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Double) -> Unit,
    onScrubEnd: () -> Unit,
    onMenuOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MidiPlayerTheme.colors
    val ready = state.load is PlayerLoad.Ready
    val usable = ready && !state.empty
    val narrow = LocalConfiguration.current.screenWidthDp < 760
    var handMenu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    LaunchedEffect(handMenu, speedMenu) { onMenuOpenChange(handMenu || speedMenu) }

    val connected = devices.connected != null
    val waitAllowed = usable && connected && state.hands != UserHands.NONE
    val speedLocked = !devices.soundToKeyboard && !state.phoneSpeedSupported

    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(Dimens.playerScrimHeight).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(colors.scrimTop, colors.scrimTopEnd)),
            ),
        )
        Column(Modifier.padding(horizontal = Dimens.playerOverlayPadding)) {
            // ---- row 1 ----
            Row(Modifier.fillMaxWidth().height(Dimens.barHeight), verticalAlignment = Alignment.CenterVertically) {
                Tip(stringResource(R.string.back)) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                }
                Text(
                    state.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(Dimens.space2))
                FileChip(state.version)
                Spacer(Modifier.weight(1f))

                // hand choice
                Box {
                    AssistChip(
                        onClick = { handMenu = true },
                        enabled = usable,
                        label = { Text(handLabel(state.hands), maxLines = 1) },
                        leadingIcon = { HandLeading(state.hands) },
                        colors = chipColors(),
                        border = AssistChipDefaults.assistChipBorder(true, borderColor = MaterialTheme.colorScheme.outline),
                    )
                    DropdownMenu(handMenu, { handMenu = false }) {
                        HandItem(UserHands.RIGHT, R.string.hand_menu_right, R.string.hand_sub_right, state.hands) { handMenu = false; onHands(it) }
                        HandItem(UserHands.LEFT, R.string.hand_menu_left, R.string.hand_sub_left, state.hands) { handMenu = false; onHands(it) }
                        HandItem(UserHands.BOTH, R.string.hand_menu_both, R.string.hand_sub_both, state.hands) { handMenu = false; onHands(it) }
                        HandItem(UserHands.NONE, R.string.hand_menu_none, R.string.hand_sub_none, state.hands) { handMenu = false; onHands(it) }
                    }
                }
                Spacer(Modifier.width(Dimens.space1))

                // wait mode
                val waitTip = when {
                    !connected -> stringResource(R.string.wait_need_keyboard)
                    state.hands == UserHands.NONE -> stringResource(R.string.wait_need_hand)
                    else -> stringResource(R.string.wait_mode)
                }
                Tip(waitTip) {
                    FilterChip(
                        selected = state.waitMode,
                        onClick = { if (waitAllowed) onWait(!state.waitMode) },
                        label = { Text(stringResource(R.string.wait_mode), maxLines = 1) },
                        leadingIcon = { Icon(Icons.Outlined.HourglassEmpty, null, Modifier.size(18.dp)) },
                        modifier = Modifier.alpha(if (waitAllowed) 1f else MidiPlayerAlpha.DISABLED),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurface,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true, selected = state.waitMode,
                            borderColor = MaterialTheme.colorScheme.outline, selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
                Spacer(Modifier.width(Dimens.space1))

                // speed
                Box {
                    AssistChip(
                        onClick = { speedMenu = true },
                        enabled = usable,
                        label = { Text("${state.speedPercent} %", style = MaterialTheme.typography.labelMedium.tabular()) },
                        leadingIcon = { Icon(Icons.Outlined.Speed, null, Modifier.size(18.dp)) },
                        colors = chipColors(),
                        border = AssistChipDefaults.assistChipBorder(true, borderColor = MaterialTheme.colorScheme.outline),
                    )
                    DropdownMenu(speedMenu, { speedMenu = false }, modifier = Modifier.width(Dimens.popupWidth)) {
                        SpeedPopup(state.speedPercent, speedLocked, onSpeed)
                    }
                }
                Spacer(Modifier.width(Dimens.space1))

                // device
                AssistChip(
                    onClick = onOpenDevices,
                    label = {
                        if (!narrow) {
                            Text(
                                devices.connected?.name?.take(14) ?: stringResource(R.string.no_keyboard), maxLines = 1,
                                color = if (connected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.Outlined.Piano, stringResource(R.string.keyboard_midi), Modifier.size(18.dp)) },
                    trailingIcon = if (connected) ({ Box(Modifier.size(Dimens.statusDot).background(colors.ok, CircleShape)) }) else null,
                    colors = chipColors(),
                    border = AssistChipDefaults.assistChipBorder(true, borderColor = MaterialTheme.colorScheme.outline),
                )

                Tip(stringResource(R.string.edit_this)) {
                    IconButton(onClick = onEdit, enabled = ready) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_this)) }
                }
            }

            // ---- row 2 ----
            Row(Modifier.fillMaxWidth().height(Dimens.playerRow2Height), verticalAlignment = Alignment.CenterVertically) {
                val playLabel = when {
                    state.atEnd -> stringResource(R.string.replay)
                    state.playing -> stringResource(R.string.pause)
                    else -> stringResource(R.string.play)
                }
                Tip(playLabel) {
                    IconButton(onClick = onTogglePlay, enabled = usable) {
                        Icon(
                            when {
                                state.atEnd -> Icons.Outlined.Replay
                                state.playing -> Icons.Outlined.Pause
                                else -> Icons.Outlined.PlayArrow
                            },
                            playLabel,
                        )
                    }
                }
                Text(
                    Format.time(uiTime()), style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.widthIn(min = 36.dp),
                )
                var dragging by remember { mutableStateOf(false) }
                val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Slider(
                    value = uiTime().toFloat().coerceIn(0f, state.duration.toFloat().coerceAtLeast(0.001f)),
                    onValueChange = {
                        if (!dragging) { dragging = true; onScrubStart() }
                        onScrub(it.toDouble())
                    },
                    onValueChangeFinished = { dragging = false; onScrubEnd() },
                    valueRange = 0f..state.duration.toFloat().coerceAtLeast(0.001f),
                    enabled = usable,
                    interactionSource = interaction,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline,
                    ),
                    thumb = { SliderDefaults.Thumb(interaction, thumbSize = DpSize(16.dp, 16.dp), enabled = usable) },
                    modifier = Modifier.weight(1f).padding(horizontal = Dimens.space2),
                )
                Text(
                    Format.time(state.duration), style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 36.dp),
                )
            }
        }
    }
}

@Composable
private fun chipColors() = AssistChipDefaults.assistChipColors(
    containerColor = Color.Transparent,
    labelColor = MaterialTheme.colorScheme.onSurface,
    leadingIconContentColor = MaterialTheme.colorScheme.onSurface,
)

@Composable
private fun handLabel(h: UserHands) = stringResource(
    when (h) {
        UserHands.RIGHT -> R.string.me_right
        UserHands.LEFT -> R.string.me_left
        UserHands.BOTH -> R.string.me_both
        UserHands.NONE -> R.string.listen
    },
)

@Composable
private fun HandLeading(h: UserHands) {
    val c = MidiPlayerTheme.colors
    if (h == UserHands.NONE) {
        Icon(Icons.Outlined.Headphones, null, Modifier.size(18.dp))
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (h == UserHands.LEFT || h == UserHands.BOTH) Swatch(c.leftLight)
            if (h == UserHands.RIGHT || h == UserHands.BOTH) Swatch(c.rightLight)
        }
    }
}

@Composable
private fun Swatch(color: Color) {
    Box(Modifier.size(Dimens.handSwatch).background(color, RoundedCornerShape(Dimens.handSwatchRadius)))
}

@Composable
private fun HandItem(value: UserHands, title: Int, sub: Int, selected: UserHands, onPick: (UserHands) -> Unit) {
    DropdownMenuItem(
        text = {
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingIcon = { if (value == selected) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) },
        onClick = { onPick(value) },
    )
}

@Composable
private fun SpeedPopup(percent: Int, locked: Boolean, onSpeed: (Int) -> Unit) {
    Column(Modifier.padding(Dimens.popupPadding).width(Dimens.popupWidth - Dimens.popupPadding * 2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.speed), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("$percent %", style = MaterialTheme.typography.labelMedium.tabular())
        }
        Slider(
            value = percent.toFloat(),
            onValueChange = { onSpeed(Speed.snap(it)) },
            valueRange = Speed.MIN.toFloat()..Speed.MAX.toFloat(),
            steps = (Speed.MAX - Speed.MIN) / Speed.STEP - 1,
            enabled = !locked,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
            listOf(50, 75, 100).forEach { p ->
                androidx.compose.material3.FilterChip(
                    selected = percent == p, enabled = !locked, onClick = { onSpeed(p) },
                    label = { Text("$p %", style = MaterialTheme.typography.labelMedium.tabular()) },
                )
            }
        }
        if (locked) {
            Spacer(Modifier.height(Dimens.space2))
            Text(stringResource(R.string.speed_unavailable), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Asli" (muted, outline) or the version name (text colour, primary border). */
@Composable
private fun FileChip(version: String?) {
    val original = version == null
    Surface(
        shape = RoundedCornerShape(999.dp), color = Color.Transparent,
        border = BorderStroke(Dimens.border, if (original) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary),
    ) {
        Text(
            version ?: stringResource(R.string.file_original),
            style = MaterialTheme.typography.labelSmall,
            color = if (original) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp).padding(horizontal = Dimens.fileChipPaddingH, vertical = Dimens.fileChipPaddingV),
        )
    }
}

/** Label look of the spec (panel, 1 dp border, radius 8): zoom pill, "Tekan:" pill. */
@Composable
fun LabelPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = MidiPlayerTheme.colors
    Surface(
        modifier = modifier, shape = MaterialTheme.shapes.small, color = c.labelBg,
        border = BorderStroke(Dimens.border, c.labelBorder),
    ) {
        Box(Modifier.padding(horizontal = Dimens.pillPaddingH, vertical = Dimens.pillPaddingV)) { content() }
    }
}

