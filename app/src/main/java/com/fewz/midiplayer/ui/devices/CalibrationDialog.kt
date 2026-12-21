package com.fewz.midiplayer.ui.devices

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.midi.MidiEvent
import com.fewz.midiplayer.practice.CalibrationResult
import com.fewz.midiplayer.practice.CalibrationState
import com.fewz.midiplayer.roll.KeyLayout
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.isBlackKey
import com.fewz.midiplayer.ui.common.DialogFrame
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular
import kotlinx.coroutines.flow.Flow

/**
 * Calibration: the user presses the lowest and then the highest key of the keyboard (spec 1). [auto] is
 * the first-connection variant (left button "Lewati"); the manual one has "Batal".
 */
@Composable
fun CalibrationDialog(
    deviceName: String,
    auto: Boolean,
    input: Flow<MidiEvent>,
    onSave: (lo: Int, hi: Int) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    var cal by remember { mutableStateOf(CalibrationState()) }
    LaunchedEffect(Unit) {
        input.collect { e ->
            if (e is MidiEvent.NoteOn && e.velocity > 0) cal = cal.onNoteOn(e.pitch, SystemClock.uptimeMillis())
        }
    }
    val result = cal.result

    DialogFrame(onDismiss = onDismiss, dismissOnClickOutside = false) {
        Text(stringResource(R.string.kb_cal_title), style = MaterialTheme.typography.titleMedium)
        Text(
            deviceName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(Dimens.space3))
            if (result == null) {
                Crossfade(cal.step, animationSpec = tween(150), label = "instruction") { step ->
                    Text(
                        stringResource(if (step == CalibrationState.Step.FIRST) R.string.kb_cal_step1 else R.string.kb_cal_step2),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(Dimens.space3))
            }
            OverviewStrip(cal, result)
            Spacer(Modifier.height(if (result == null) Dimens.space2 else Dimens.space3))
            Crossfade(result, animationSpec = tween(150), label = "body") { r ->
                if (r == null) StepRows(cal) else ResultBlock(r)
            }
        }
        Spacer(Modifier.height(Dimens.space4))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            when (result) {
                null -> TextButton(onClick = if (auto) onSkip else onDismiss) {
                    Text(stringResource(if (auto) R.string.kb_cal_skip else R.string.cancel))
                }
                is CalibrationResult.TooFew -> {
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { cal = CalibrationState() }) { Text(stringResource(R.string.kb_cal_retry)) }
                }
                is CalibrationResult.Valid -> {
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { cal = CalibrationState() },
                        border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.primary),
                    ) { Text(stringResource(R.string.kb_cal_retry)) }
                    Spacer(Modifier.width(Dimens.space2))
                    Button(onClick = { onSave(result.lo, result.hi) }) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }
}

/** The 88 keys in one row: the pressed keys violet (red when refused), the keys outside the result dimmed. */
@Composable
private fun OverviewStrip(cal: CalibrationState, result: CalibrationResult?) {
    val colors = MidiPlayerTheme.colors
    val container = MaterialTheme.colorScheme.surfaceContainer
    val outline = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(Dimens.radiusExtraSmall)
    Canvas(
        Modifier.fillMaxWidth().height(Dimens.calStripHeight).clip(shape).border(Dimens.border, outline, shape),
    ) {
        val layout = KeyLayout(PitchRange.FULL, size.width)
        val refused = result is CalibrationResult.TooFew
        val pressed = setOfNotNull(cal.first, cal.second)
        fun paint(p: Int): Color {
            val black = isBlackKey(p)
            return when {
                refused && p in pressed -> colors.wrong(black)
                p in pressed -> colors.userKey(black)
                result != null && p !in result.lo..result.hi -> colors.idleKey(black).copy(alpha = MidiPlayerAlpha.OUT_OF_RANGE)
                else -> colors.idleKey(black)
            }
        }
        drawRect(colors.stage)
        val gap = 1.dp.toPx()
        val h = size.height
        for (p in PitchRange.FULL.lo..PitchRange.FULL.hi) {
            if (isBlackKey(p)) continue
            drawRect(container, Offset(layout.x(p), 0f), Size(layout.whiteWidth - gap, h))
            drawRect(paint(p), Offset(layout.x(p), 0f), Size(layout.whiteWidth - gap, h))
        }
        for (p in PitchRange.FULL.lo..PitchRange.FULL.hi) {
            if (!isBlackKey(p)) continue
            drawRect(container, Offset(layout.x(p), 0f), Size(layout.blackWidth, h * KeyLayout.BLACK_HEIGHT))
            drawRect(paint(p), Offset(layout.x(p), 0f), Size(layout.blackWidth, h * KeyLayout.BLACK_HEIGHT))
        }
    }
}

@Composable
private fun StepRows(cal: CalibrationState) {
    Column {
        StepRow(1, R.string.kb_cal_lowest, cal.first, current = cal.first == null)
        StepRow(2, R.string.kb_cal_highest, cal.second, current = cal.first != null && cal.second == null)
        Spacer(Modifier.height(Dimens.space2))
        Text(
            stringResource(R.string.kb_cal_octave_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StepRow(number: Int, label: Int, pitch: Int?, current: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val done = pitch != null
    Row(Modifier.fillMaxWidth().height(Dimens.calStepRowHeight), verticalAlignment = Alignment.CenterVertically) {
        val badge = Modifier.size(Dimens.calStepBadge).clip(CircleShape)
        if (done) {
            Box(badge.background(MidiPlayerTheme.colors.ok), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = MidiPlayerTheme.colors.stage)
            }
        } else {
            val c = if (current) scheme.primary else scheme.outline
            Box(badge.border(Dimens.border, c, CircleShape), contentAlignment = Alignment.Center) {
                Text(
                    number.toString(), style = MaterialTheme.typography.labelMedium,
                    color = if (current) scheme.primary else scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(Dimens.space3))
        Text(
            stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (done || current) scheme.onSurface else scheme.onSurfaceVariant,
        )
        Crossfade(pitch, animationSpec = tween(150), label = "value") { p ->
            when {
                p != null -> Text(Format.noteName(p), style = MaterialTheme.typography.titleMedium.tabular(), color = scheme.onSurface)
                current -> Text(stringResource(R.string.kb_cal_waiting), style = MaterialTheme.typography.bodySmall, color = scheme.primary)
                else -> Text("\u2014", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ResultBlock(r: CalibrationResult) {
    val scheme = MaterialTheme.colorScheme
    val line = stringResource(R.string.kb_range, Format.noteName(r.lo), Format.noteName(r.hi), r.count)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (r is CalibrationResult.TooFew) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(Dimens.calWarnIcon), tint = scheme.error)
                Spacer(Modifier.width(Dimens.space2))
            }
            Text(line, style = MaterialTheme.typography.titleMedium.tabular(), color = scheme.onSurface)
        }
        if (r is CalibrationResult.Valid && r.unusual) {
            Row(Modifier.padding(top = Dimens.space2), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.WarningAmber, null, Modifier.size(Dimens.calWarnIcon), tint = scheme.tertiary)
                Spacer(Modifier.width(Dimens.space2))
                Text(stringResource(R.string.kb_cal_unusual), style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
            }
        }
        Text(
            stringResource(if (r is CalibrationResult.TooFew) R.string.kb_cal_too_few else R.string.kb_cal_result_body),
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Dimens.space1),
        )
    }
}
