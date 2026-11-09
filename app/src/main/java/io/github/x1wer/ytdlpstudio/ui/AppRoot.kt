package io.github.x1wer.ytdlpstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.x1wer.ytdlpstudio.R

@Composable
fun AppRoot(vm: MainViewModel) {
    val tab by vm.tab.collectAsState()
    val overlay by vm.overlay.collectAsState()
    val jobs by vm.queue.jobs.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val ctx = LocalContext.current

    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message.text,
                actionLabel = if (message.openQueue && vm.tab.value != Tab.QUEUE) ctx.getString(R.string.view_queue) else null,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.select(Tab.QUEUE)
        }
    }

    when (overlay) {
        Overlay.LOG -> {
            BackHandler { vm.show(Overlay.NONE) }
            LogScreen(vm)
            return
        }
        Overlay.LICENSES -> {
            BackHandler { vm.show(Overlay.NONE) }
            LicensesScreen(vm)
            return
        }
        Overlay.NONE -> Unit
    }
    BackHandler(enabled = tab != Tab.DOWNLOAD) { vm.select(Tab.DOWNLOAD) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.DOWNLOAD, onClick = { vm.select(Tab.DOWNLOAD) },
                    icon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_download)) },
                )
                val active = jobs.count { it.active }
                NavigationBarItem(
                    selected = tab == Tab.QUEUE, onClick = { vm.select(Tab.QUEUE) },
                    icon = {
                        BadgedBox(badge = { if (active > 0) Badge { Text(active.toString()) } }) {
                            Icon(Icons.Outlined.Downloading, contentDescription = null)
                        }
                    },
                    label = { Text(stringResource(R.string.tab_queue)) },
                )
                NavigationBarItem(
                    selected = tab == Tab.SETTINGS, onClick = { vm.select(Tab.SETTINGS) },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            when (tab) {
                Tab.DOWNLOAD -> DownloadScreen(vm)
                Tab.QUEUE -> QueueScreen(vm)
                Tab.SETTINGS -> SettingsScreen(vm)
            }
        }
    }
}
