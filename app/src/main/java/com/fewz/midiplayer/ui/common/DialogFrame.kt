package com.fewz.midiplayer.ui.common

import android.view.Gravity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.fewz.midiplayer.ui.theme.Dimens

/** The look of the editor's dialogs (spec 1.5): panel, 1 dp border, radius 12, max 420 dp; [top] puts it at the top (soft keyboard). */
@Composable
fun DialogFrame(
    onDismiss: () -> Unit,
    top: Boolean = false,
    dismissible: Boolean = true,
    dismissOnClickOutside: Boolean = dismissible,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissOnClickOutside, usePlatformDefaultWidth = false),
    ) {
        if (top) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect { window?.setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL) }
        }
        Surface(
            Modifier.padding(Dimens.dialogScreenMargin).widthIn(max = Dimens.dialogMaxWidth).fillMaxWidth(),
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline), shadowElevation = Dimens.shadowElevation,
        ) {
            Column(Modifier.padding(Dimens.errorCardPadding), content = content)
        }
    }
}

