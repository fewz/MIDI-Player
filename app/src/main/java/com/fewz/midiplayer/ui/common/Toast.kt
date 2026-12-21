package com.fewz.midiplayer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme

enum class ToastKind { OK, WARN, ERROR }

/**
 * [actionLabel] + [actionId] add a button; the screen maps the id to what it does (a view model must not
 * hold navigation lambdas).
 */
data class ToastMessage(
    val text: String,
    val kind: ToastKind = ToastKind.OK,
    val actionLabel: String? = null,
    val actionId: String? = null,
)

/** One toast at a time; a new one replaces the old (spec 2.5). OK stays 2.5 s, WARN and errors 5 s, with an action 8 s. */
@Stable
class ToastState {
    private var counter = 0L
    var current by mutableStateOf<Pair<Long, ToastMessage>?>(null)
        private set

    fun show(message: ToastMessage) {
        current = ++counter to message
    }

    fun dismiss() {
        current = null
    }

    fun ok(text: String) = show(ToastMessage(text, ToastKind.OK))
    fun error(text: String) = show(ToastMessage(text, ToastKind.ERROR))
}

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier, onAction: (String) -> Unit = {}) {
    val cur = state.current ?: return
    val msg = cur.second
    val hasAction = msg.actionLabel != null && msg.actionId != null
    LaunchedEffect(cur.first) {
        kotlinx.coroutines.delay(
            when {
                hasAction -> 8000
                msg.kind == ToastKind.OK -> 2500
                else -> 5000
            },
        )
        if (state.current?.first == cur.first) state.dismiss()
    }
    val border = when (msg.kind) {
        ToastKind.OK -> MidiPlayerTheme.colors.ok
        ToastKind.WARN -> MaterialTheme.colorScheme.tertiary
        ToastKind.ERROR -> MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = modifier
            .widthIn(max = 560.dp)
            .shadow(Dimens.shadowElevation, MaterialTheme.shapes.small, ambientColor = Color.Black.copy(MidiPlayerAlpha.SHADOW), spotColor = Color.Black.copy(MidiPlayerAlpha.SHADOW)),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(Dimens.border, border),
    ) {
        val padding = if (hasAction) {
            PaddingValues(start = Dimens.toastPaddingH, end = Dimens.toastActionPaddingEnd, top = Dimens.toastActionPaddingV, bottom = Dimens.toastActionPaddingV)
        } else {
            PaddingValues(horizontal = Dimens.toastPaddingH, vertical = Dimens.toastPaddingV)
        }
        Row(Modifier.padding(padding), verticalAlignment = if (hasAction) Alignment.CenterVertically else Alignment.Top) {
            Text(
                if (msg.kind == ToastKind.OK) "\u2713 " else "! ",
                color = border, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                msg.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                modifier = if (hasAction) Modifier.weight(1f, fill = false) else Modifier,
            )
            if (hasAction) {
                Spacer(Modifier.width(Dimens.space3))
                TextButton(
                    onClick = {
                        onAction(msg.actionId!!)
                        state.dismiss()
                    },
                    modifier = Modifier.heightIn(min = Dimens.toolButton),
                ) { Text(msg.actionLabel!!, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
    }
}
