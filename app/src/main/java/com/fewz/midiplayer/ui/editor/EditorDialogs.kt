package com.fewz.midiplayer.ui.editor

import android.view.Gravity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.fewz.midiplayer.R
import com.fewz.midiplayer.editor.VersionNameRules
import com.fewz.midiplayer.ui.theme.Dimens

/** The look of the editor's dialogs (spec 1.5): panel, 1 dp border, radius 12, max 420 dp; [top] puts it at the top (soft keyboard). */
@Composable
private fun DialogFrame(
    onDismiss: () -> Unit,
    top: Boolean = false,
    dismissible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissible, usePlatformDefaultWidth = false),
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

/**
 * "Simpan sebagai versi baru": name field with live validation. [onSave] gets the name and a callback for
 * a write error (null = success; the caller closes the dialog then).
 */
@Composable
fun SaveAsDialog(
    defaultName: String,
    existing: Set<String>,
    saving: Boolean,
    onSave: (name: String, result: (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var field by remember { mutableStateOf(TextFieldValue(defaultName, TextRange(0, defaultName.length))) }
    var writeError by remember { mutableStateOf<String?>(null) }
    val nameError = VersionNameRules.check(field.text, existing)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = { if (nameError == null && !saving) onSave(field.text.trim()) { writeError = it } }

    DialogFrame(onDismiss = { if (!saving) onDismiss() }, top = true, dismissible = !saving) {
        Text(stringResource(R.string.save_as_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Dimens.space1))
        Text(stringResource(R.string.save_as_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Dimens.space3))
        OutlinedTextField(
            value = field, onValueChange = { if (!saving) { field = it; writeError = null } },
            singleLine = true, readOnly = saving, isError = nameError != null || writeError != null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Spacer(Modifier.height(Dimens.space1))
        Text(stringResource(R.string.save_as_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val err = writeError ?: nameError
        if (err != null) {
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(Dimens.space4))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) }
            Spacer(Modifier.padding(horizontal = Dimens.space1))
            Button(onClick = { submit() }, enabled = nameError == null && !saving) {
                Text(stringResource(if (saving) R.string.saving else R.string.save))
            }
        }
    }
}

/** Confirm before overwriting a version. */
@Composable
fun OverwriteDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DialogFrame(onDismiss = onDismiss) {
        Text(stringResource(R.string.overwrite_title, name), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Dimens.space2))
        Text(stringResource(R.string.overwrite_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Dimens.space4))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            Spacer(Modifier.padding(horizontal = Dimens.space1))
            Button(onClick = onConfirm) { Text(stringResource(R.string.overwrite)) }
        }
    }
}

/** Back with unsaved changes: Buang (left, red) / Batal / Simpan… */
@Composable
fun LeaveDialog(onDiscard: () -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    DialogFrame(onDismiss = onCancel) {
        Text(stringResource(R.string.leave_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Dimens.space2))
        Text(stringResource(R.string.leave_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Dimens.space4))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDiscard) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            Spacer(Modifier.padding(horizontal = Dimens.space1))
            Button(onClick = onSave) { Text(stringResource(R.string.save_dots)) }
        }
    }
}

/** A draft of an earlier session exists (spec decision 14). The user must answer. */
@Composable
fun DraftDialog(onContinue: () -> Unit, onDiscard: () -> Unit) {
    DialogFrame(onDismiss = {}, dismissible = false) {
        Text(stringResource(R.string.draft_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Dimens.space2))
        Text(stringResource(R.string.draft_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Dimens.space4))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDiscard) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            Button(onClick = onContinue) { Text(stringResource(R.string.draft_continue)) }
        }
    }
}

/** "Bantuan gerakan": the gesture table in a bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rows = listOf(
        R.string.help_g1 to R.string.help_a1, R.string.help_g2 to R.string.help_a2, R.string.help_g3 to R.string.help_a3,
        R.string.help_g4 to R.string.help_a4, R.string.help_g5 to R.string.help_a5, R.string.help_g6 to R.string.help_a6,
        R.string.help_g7 to R.string.help_a7, R.string.help_g8 to R.string.help_a8, R.string.help_g9 to R.string.help_a9,
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.space6, vertical = Dimens.space2)) {
            Text(stringResource(R.string.help_gestures), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Dimens.space3))
            Row {
                Text(stringResource(R.string.help_gesture), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.help_action), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for ((g, a) in rows) {
                Row(Modifier.padding(vertical = 6.dp)) {
                    Text(stringResource(g), Modifier.weight(1f).padding(end = Dimens.space3), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(a), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(Dimens.space4))
        }
    }
}
