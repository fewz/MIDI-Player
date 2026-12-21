package com.fewz.midiplayer.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.ui.common.ToastHost
import com.fewz.midiplayer.ui.common.ToastState
import com.fewz.midiplayer.ui.devices.DevicesScreen
import com.fewz.midiplayer.ui.editor.EditorScreen
import com.fewz.midiplayer.ui.library.LibraryScreen
import com.fewz.midiplayer.ui.player.PlayerScreen

object Routes {
    const val LIBRARY = "library"
    const val DEVICES = "devices?calibrate={calibrate}"
    const val PLAYER = "player/{songId}?version={version}"
    const val EDITOR = "editor/{songId}?version={version}&t={t}"

    fun devices(calibrate: Boolean = false) = "devices?calibrate=$calibrate"
    fun player(songId: String, version: String?) = "player/${Uri.encode(songId)}?version=${Uri.encode(version ?: "")}"
    /** [atSeconds]: where the editor's playhead starts (the player's time when "Edit" was pressed); null = 0:00. */
    fun editor(songId: String, version: String?, atSeconds: Double? = null) =
        "editor/${Uri.encode(songId)}?version=${Uri.encode(version ?: "")}&t=${atSeconds?.toString().orEmpty()}"
}

private val songArgs = listOf(
    navArgument("songId") { type = NavType.StringType },
    navArgument("version") { type = NavType.StringType; defaultValue = "" },
)

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val container = (LocalContext.current.applicationContext as MidiPlayerApp).container
    val route by nav.currentBackStackEntryAsState()
    val current = route?.destination?.route
    val devices by container.midi.state.collectAsStateWithLifecycle()
    val toast = remember { ToastState() }
    val lostText = stringResource(R.string.devices_lost)

    // a file arrived through "Open with" / share: show the library, which imports it
    val inbox by container.importInbox.collectAsStateWithLifecycle()
    LaunchedEffect(inbox, current) {
        if (inbox.isNotEmpty() && current != null && current != Routes.LIBRARY) nav.popBackStack(Routes.LIBRARY, false)
    }
    // keyboard lost: the player says it itself (it also pauses), other screens use this toast
    LaunchedEffect(Unit) {
        container.midi.lost.collect {
            val r = nav.currentDestination?.route
            if (r != Routes.PLAYER && r != Routes.EDITOR) toast.error(lostText)
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = Routes.LIBRARY, modifier = Modifier.fillMaxSize()) {
            composable(Routes.LIBRARY) {
                LibraryScreen(
                    devices = devices,
                    onPlay = { id, v -> nav.navigate(Routes.player(id, v)) },
                    onEdit = { id, v -> nav.navigate(Routes.editor(id, v)) },
                    onOpenDevices = { nav.navigate(Routes.devices()) },
                )
            }
            composable(Routes.PLAYER, arguments = songArgs) { entry ->
                val id = entry.arguments?.getString("songId").orEmpty()
                val v = entry.arguments?.getString("version")?.takeIf { it.isNotEmpty() }
                PlayerScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { at -> nav.navigate(Routes.editor(id, v, at)) },
                    onOpenDevices = { nav.navigate(Routes.devices()) },
                    onRecalibrate = { nav.navigate(Routes.devices(calibrate = true)) },
                )
            }
            composable(Routes.EDITOR, arguments = songArgs + navArgument("t") { type = NavType.StringType; defaultValue = "" }) { entry ->
                val id = entry.arguments?.getString("songId").orEmpty()
                EditorScreen(
                    onBack = { nav.popBackStack() },
                    onOpenOriginal = { nav.navigate(Routes.editor(id, null)) { popUpTo(Routes.EDITOR) { inclusive = true } } },
                )
            }
            composable(
                Routes.DEVICES,
                arguments = listOf(navArgument("calibrate") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                DevicesScreen(
                    onBack = { nav.popBackStack() },
                    openCalibration = entry.arguments?.getBoolean("calibrate") == true,
                )
            }
        }
        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
}

