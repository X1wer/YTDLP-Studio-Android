package io.github.x1wer.ytdlpstudio.ui

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.engine.AppLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlayScaffold(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                actions = { actions() },
            )
        },
        content = content,
    )
}

@Composable
fun LogScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val version by AppLog.version.collectAsState()
    val text = remember(version) { AppLog.snapshot() }
    OverlayScaffold(
        title = stringResource(R.string.settings_log),
        onBack = { vm.show(Overlay.NONE) },
        actions = {
            IconButton(onClick = {
                ctx.copyText(text)
                vm.toast(ctx.getString(R.string.copied))
            }) { Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.action_copy)) }
            IconButton(onClick = {
                val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                runCatching { ctx.startActivity(Intent.createChooser(share, null)) }
            }) { Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share)) }
            IconButton(onClick = AppLog::clear) { Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.action_clear_log)) }
        },
    ) { padding ->
        val scroll = rememberScrollState()
        SelectionContainer(Modifier.padding(padding).fillMaxSize()) {
            Text(
                text.ifEmpty { stringResource(R.string.log_empty) },
                style = MonoStyle,
                modifier = Modifier.fillMaxSize().verticalScroll(scroll).horizontalScroll(rememberScrollState()).padding(12.dp),
            )
        }
    }
}

private data class Component(val name: String, val purpose: Int, val license: String, val file: String)

private val COMPONENTS = listOf(
    Component("YTDLP Studio for Android", R.string.lic_app, "GNU GPL v3", "gpl-3.0.txt"),
    Component("yt-dlp", R.string.lic_ytdlp, "Unlicense", "yt-dlp-Unlicense.txt"),
    Component("youtubedl-android", R.string.lic_runtime, "GNU GPL v3", "gpl-3.0.txt"),
    Component("FFmpeg", R.string.lic_ffmpeg, "GNU GPL v3", "gpl-3.0.txt"),
    Component("Python", R.string.lic_python, "PSF License", "python-PSF.txt"),
    Component("QuickJS", R.string.lic_quickjs, "MIT", "quickjs-MIT.txt"),
    Component("Android Jetpack, Kotlin, kotlinx", R.string.lic_jetpack, "Apache 2.0", "apache-2.0.txt"),
    Component("Jackson, Apache Commons", R.string.lic_jackson, "Apache 2.0", "apache-2.0.txt"),
    Component("Material Icons", R.string.lic_icons, "Apache 2.0", "apache-2.0.txt"),
)

@Composable
fun LicensesScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    val file = open
    OverlayScaffold(
        title = stringResource(R.string.settings_licenses),
        onBack = { if (file != null) open = null else vm.show(Overlay.NONE) },
    ) { padding ->
        if (file != null) {
            val text = remember(file) { runCatching { ctx.assets.open("licenses/$file").bufferedReader().readText() }.getOrDefault(file) }
            SelectionContainer(Modifier.padding(padding).fillMaxSize()) {
                Text(text, style = MonoStyle, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp))
            }
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodyMedium) }
                items(COMPONENTS) { c ->
                    SectionCard {
                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                        Text("${stringResource(c.purpose)} · ${c.license}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row { TextButton(onClick = { open = c.file }) { Text(c.license) } }
                    }
                }
                item {
                    TextButton(onClick = { open = "THIRD-PARTY-NOTICES.txt" }, modifier = Modifier.fillMaxWidth()) {
                        Text("THIRD-PARTY-NOTICES")
                    }
                }
            }
        }
    }
}
