package com.fewz.midiplayer.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme

/** Transparent assist-chip colours of the player's overlay (also used in the editor toolbar). */
@Composable
fun practiceChipColors() = AssistChipDefaults.assistChipColors(
    containerColor = Color.Transparent,
    labelColor = MaterialTheme.colorScheme.onSurface,
    leadingIconContentColor = MaterialTheme.colorScheme.onSurface,
)

@Composable
fun handLabel(h: UserHands) = stringResource(
    when (h) {
        UserHands.RIGHT -> R.string.me_right
        UserHands.LEFT -> R.string.me_left
        UserHands.BOTH -> R.string.me_both
        UserHands.NONE -> R.string.listen
    },
)

/**
 * The hand choice: a chip with the hand swatches and a menu (Kanan / Kiri / Kedua / Dengarkan).
 * [compact] shows only the swatches (the label is in the tooltip). [onMenuOpenChange] reports the menu.
 */
@Composable
fun HandChip(
    hands: UserHands,
    enabled: Boolean,
    onHands: (UserHands) -> Unit,
    compact: Boolean = false,
    onMenuOpenChange: (Boolean) -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(open) { onMenuOpenChange(open) }
    val label = handLabel(hands)
    Box {
        Tip(label) {
            AssistChip(
                onClick = { open = true },
                enabled = enabled,
                label = { if (!compact) Text(label, maxLines = 1) },
                leadingIcon = { HandLeading(hands) },
                colors = practiceChipColors(),
                border = AssistChipDefaults.assistChipBorder(true, borderColor = MaterialTheme.colorScheme.outline),
            )
        }
        DropdownMenu(open, { open = false }) {
            val pick: (UserHands) -> Unit = { open = false; onHands(it) }
            HandItem(UserHands.RIGHT, R.string.hand_menu_right, R.string.hand_sub_right, hands, pick)
            HandItem(UserHands.LEFT, R.string.hand_menu_left, R.string.hand_sub_left, hands, pick)
            HandItem(UserHands.BOTH, R.string.hand_menu_both, R.string.hand_sub_both, hands, pick)
            HandItem(UserHands.NONE, R.string.hand_menu_none, R.string.hand_sub_none, hands, pick)
        }
    }
}

/**
 * The "Tunggu" (wait mode) chip. [allowed] false = dimmed and the tap does nothing; the tooltip says why
 * ([connected] false: no keyboard; [hands] NONE: no hand to wait for). [compact] shows only the icon.
 */
@Composable
fun WaitChip(
    on: Boolean,
    allowed: Boolean,
    connected: Boolean,
    hands: UserHands,
    onWait: (Boolean) -> Unit,
    compact: Boolean = false,
) {
    val tip = when {
        !connected -> stringResource(R.string.wait_need_keyboard)
        hands == UserHands.NONE -> stringResource(R.string.wait_need_hand)
        else -> stringResource(R.string.wait_mode)
    }
    Tip(tip) {
        FilterChip(
            selected = on,
            onClick = { if (allowed) onWait(!on) },
            label = { if (!compact) Text(stringResource(R.string.wait_mode), maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.HourglassEmpty, if (compact) stringResource(R.string.wait_mode) else null, Modifier.size(18.dp)) },
            modifier = Modifier.alpha(if (allowed) 1f else MidiPlayerAlpha.DISABLED),
            colors = FilterChipDefaults.filterChipColors(
                containerColor = Color.Transparent,
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                labelColor = MaterialTheme.colorScheme.onSurface,
                selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                iconColor = MaterialTheme.colorScheme.onSurface,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
            ),
            border = FilterChipDefaults.filterChipBorder(
                enabled = true, selected = on,
                borderColor = MaterialTheme.colorScheme.outline, selectedBorderColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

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
