package com.fewz.midiplayer.ui.library

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fewz.midi.HandSource
import com.fewz.midiplayer.R
import com.fewz.midiplayer.data.SongEntry
import com.fewz.midiplayer.data.VersionEntry
import com.fewz.midiplayer.midi.DevicesState
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.common.Tip
import com.fewz.midiplayer.ui.common.ToastHost
import com.fewz.midiplayer.ui.common.ToastState
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme
import com.fewz.midiplayer.ui.theme.tabular

private val IMPORT_TYPES = arrayOf("audio/midi", "audio/x-midi", "application/x-midi", "audio/mid", "*/*")

/** What the user wants to delete (drives the confirm dialog). */
private sealed interface DeleteTarget {
    data class WholeSong(val song: SongEntry) : DeleteTarget
    data class OneVersion(val song: SongEntry, val version: String) : DeleteTarget
}

/** A pending "Simpan ke…" (the picker returns later). */
private class PendingSave(val song: SongEntry, val version: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    devices: DevicesState,
    onPlay: (songId: String, version: String?) -> Unit,
    onEdit: (songId: String, version: String?) -> Unit,
    onOpenDevices: () -> Unit,
    vm: LibraryViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val toast = remember { ToastState() }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    var pendingSave by remember { mutableStateOf<PendingSave?>(null) }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        val p = pendingSave
        pendingSave = null
        if (uri != null && p != null) vm.saveTo(p.song, p.version, uri)
    }
    fun launchImport() = importPicker.launch(IMPORT_TYPES)

    // coming back from the editor: a new version (Save as) shows up at once
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    LaunchedEffect(Unit) {
        vm.eventFlow.collect { e ->
            when (e) {
                is LibraryEvent.Toast -> toast.show(e.message)
                is LibraryEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "audio/midi"
                        putExtra(Intent.EXTRA_STREAM, e.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_title)))
                }
            }
        }
    }

    val gridState = rememberLazyGridState()
    val fabExpanded by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(state.highlightId) {
        val id = state.highlightId ?: return@LaunchedEffect
        val index = state.importing.size + state.songs.indexOfFirst { it.id == id }
        if (index >= 0) gridState.animateScrollToItem(index)
    }

    val importing = state.importing.isNotEmpty()
    val showList = !state.loading && state.error == null
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row {
                        Text(stringResource(R.string.app_title_midi), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.app_title_player), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                },
                actions = {
                    Tip(stringResource(R.string.keyboard_midi)) {
                        IconButton(onClick = onOpenDevices) {
                            Box {
                                Icon(Icons.Outlined.Piano, stringResource(R.string.keyboard_midi), Modifier.size(Dimens.icon))
                                if (devices.connected != null) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd).size(Dimens.statusDot)
                                            .background(MidiPlayerTheme.colors.ok, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        floatingActionButton = {
            if (showList && (state.songs.isNotEmpty() || importing)) {
                ExtendedFloatingActionButton(
                    onClick = { if (!importing) launchImport() },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Outlined.Add, null) },
                    text = { Text(stringResource(R.string.import_midi)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.alpha(if (importing) MidiPlayerAlpha.DISABLED else 1f),
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CenterColumn {
                    Text(stringResource(R.string.library_loading), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(Dimens.space2))
                    LinearProgressIndicator(Modifier.widthIn(max = Dimens.indeterminateBarWidth).fillMaxWidth().height(Dimens.indeterminateBarHeight))
                }
                state.error != null -> CenterColumn {
                    Surface(
                        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(Modifier.padding(Dimens.errorCardPadding).widthIn(max = Dimens.dialogMaxWidth)) {
                            Text(stringResource(R.string.library_error), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(Dimens.space1))
                            Text(state.error ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(Dimens.space3))
                            Button(onClick = vm::refresh) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
                state.songs.isEmpty() && !importing -> CenterColumn {
                    Column(Modifier.widthIn(max = Dimens.emptyStateMaxWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(Dimens.iconLarge), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(Dimens.space3))
                        Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Dimens.space1))
                        Text(
                            stringResource(R.string.library_empty_body), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Dimens.space4))
                        Button(onClick = ::launchImport) { Text(stringResource(R.string.import_midi)) }
                    }
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(Dimens.gridCellMin),
                        modifier = Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = Dimens.screenPaddingPortrait, end = Dimens.screenPaddingPortrait,
                            top = Dimens.space2, bottom = Dimens.listBottomPadding,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.listGap),
                        verticalArrangement = Arrangement.spacedBy(Dimens.listGap),
                    ) {
                        items(state.importing, key = { "import:$it" }) { name -> ImportingCard(name) }
                        items(state.songs, key = { it.id }) { song ->
                            SongCard(
                                song = song,
                                highlighted = song.id == state.highlightId,
                                onPlay = { onPlay(song.id, null) },
                                onEdit = { onEdit(song.id, null) },
                                onPlayVersion = { onPlay(song.id, it) },
                                onEditVersion = { onEdit(song.id, it) },
                                onShare = { vm.share(song, it) },
                                onSaveTo = { version ->
                                    pendingSave = PendingSave(song, version)
                                    savePicker.launch(Format.exportFileName(song.title, version))
                                },
                                onDelete = { deleteTarget = it?.let { v -> DeleteTarget.OneVersion(song, v) } ?: DeleteTarget.WholeSong(song) },
                            )
                        }
                    }
                }
            }
            ToastHost(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp, start = Dimens.space4, end = Dimens.space4))
        }
    }

    deleteTarget?.let { target ->
        val (title, body, confirm) = when (target) {
            is DeleteTarget.WholeSong -> Triple(
                stringResource(R.string.delete_song_q, target.song.title), stringResource(R.string.delete_song_body),
                { vm.deleteSong(target.song.id) },
            )
            is DeleteTarget.OneVersion -> Triple(
                stringResource(R.string.delete_version_q, target.version), stringResource(R.string.delete_version_body),
                { vm.deleteVersion(target.song.id, target.version) },
            )
        }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.large,
            title = { Text(title, style = MaterialTheme.typography.titleMedium) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                Button(
                    onClick = { confirm(); deleteTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text(stringResource(R.string.delete)) }
            },
        )
    }
}

@Composable
private fun CenterColumn(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun CardSurface(highlighted: Boolean = false, content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(Dimens.border, if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) { content() }
}

@Composable
private fun ImportingCard(name: String) {
    CardSurface {
        Column(Modifier.padding(horizontal = Dimens.cardPaddingH, vertical = Dimens.cardPaddingV)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.importing), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Dimens.space2))
            LinearProgressIndicator(Modifier.fillMaxWidth().height(Dimens.indeterminateBarHeight))
        }
    }
}

@Composable
private fun SongCard(
    song: SongEntry,
    highlighted: Boolean,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onPlayVersion: (String) -> Unit,
    onEditVersion: (String) -> Unit,
    onShare: (version: String?) -> Unit,
    onSaveTo: (version: String?) -> Unit,
    onDelete: (version: String?) -> Unit,
) {
    var expanded by remember(song.id) { mutableStateOf(false) }
    CardSurface(highlighted) {
        Column(Modifier.padding(horizontal = Dimens.cardPaddingH, vertical = Dimens.cardPaddingV)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(onClick = onPlay)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (song.handSource == HandSource.PITCH_SPLIT) {
                            Spacer(Modifier.size(Dimens.space2))
                            Tip(stringResource(R.string.hands_guessed_tip)) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall, color = Color.Transparent,
                                    border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.outline),
                                ) {
                                    Text(
                                        stringResource(R.string.hands_guessed), style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.song_sub, Format.time(song.durationSeconds), song.noteCount, Format.date(song.importedAt)),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal).tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ExportMenu(
                    deleteLabel = stringResource(R.string.delete_song),
                    onShare = { onShare(null) }, onSaveTo = { onSaveTo(null) }, onDelete = { onDelete(null) },
                )
            }
            Spacer(Modifier.height(Dimens.space2))
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                Button(onClick = onPlay, modifier = Modifier.heightIn(min = Dimens.cardButtonHeight), contentPadding = PaddingValues(horizontal = Dimens.space3)) {
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(Dimens.space1))
                    Text(stringResource(R.string.play))
                }
                OutlinedButton(
                    onClick = onEdit, modifier = Modifier.heightIn(min = Dimens.cardButtonHeight),
                    contentPadding = PaddingValues(horizontal = Dimens.space3),
                    border = BorderStroke(Dimens.border, MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(Dimens.space1))
                    Text(stringResource(R.string.edit))
                }
            }
            if (song.versions.isNotEmpty()) {
                Spacer(Modifier.height(Dimens.space2))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(Dimens.space2))
                Text(stringResource(R.string.versions_title, song.versions.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val shown = if (expanded) song.versions else song.versions.take(3)
                shown.forEach { v ->
                    VersionRow(v, onPlayVersion, onEditVersion, { onShare(v.name) }, { onSaveTo(v.name) }, { onDelete(v.name) })
                }
                if (!expanded && song.versions.size > 3) {
                    TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.more_n, song.versions.size - 3)) }
                }
            }
        }
    }
}

@Composable
private fun VersionRow(
    v: VersionEntry,
    onPlay: (String) -> Unit,
    onEdit: (String) -> Unit,
    onShare: () -> Unit,
    onSaveTo: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = Dimens.versionRowHeight), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(v.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Format.dateTime(v.modifiedAt), style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Tip(stringResource(R.string.play)) {
            IconButton(onClick = { onPlay(v.name) }) { Icon(Icons.Outlined.PlayArrow, stringResource(R.string.play)) }
        }
        Tip(stringResource(R.string.edit)) {
            IconButton(onClick = { onEdit(v.name) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit)) }
        }
        ExportMenu(deleteLabel = stringResource(R.string.delete_version), onShare = onShare, onSaveTo = onSaveTo, onDelete = onDelete)
    }
}

@Composable
private fun ExportMenu(deleteLabel: String, onShare: () -> Unit, onSaveTo: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share)) },
                leadingIcon = { Icon(Icons.Outlined.Share, null) },
                onClick = { open = false; onShare() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.save_to)) },
                leadingIcon = { Icon(Icons.Outlined.Download, null) },
                onClick = { open = false; onSaveTo() },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            DropdownMenuItem(
                text = { Text(deleteLabel, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}
