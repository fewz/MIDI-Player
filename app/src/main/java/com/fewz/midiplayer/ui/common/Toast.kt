package com.fewz.midiplayer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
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

enum class ToastKind { OK, ERROR }

data class ToastMessage(val text: String, val kind: ToastKind = ToastKind.OK)

/** One toast at a time; a new one replaces the old (spec 2.5). OK stays 2.5 s, errors 5 s. */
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
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val cur = state.current ?: return
    LaunchedEffect(cur.first) {
        kotlinx.coroutines.delay(if (cur.second.kind == ToastKind.ERROR) 5000 else 2500)
        if (state.current?.first == cur.first) state.dismiss()
    }
    val msg = cur.second
    val border = if (msg.kind == ToastKind.OK) MidiPlayerTheme.colors.ok else MaterialTheme.colorScheme.error
    Surface(
        modifier = modifier
            .widthIn(max = 560.dp)
            .shadow(Dimens.shadowElevation, MaterialTheme.shapes.small, ambientColor = Color.Black.copy(MidiPlayerAlpha.SHADOW), spotColor = Color.Black.copy(MidiPlayerAlpha.SHADOW)),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(Dimens.border, border),
    ) {
        Row(Modifier.padding(horizontal = Dimens.toastPaddingH, vertical = Dimens.toastPaddingV)) {
            Text(
                if (msg.kind == ToastKind.OK) "\u2713 " else "! ",
                color = border, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
            )
            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
