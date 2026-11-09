package io.github.x1wer.ytdlpstudio.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import io.github.x1wer.ytdlpstudio.BuildConfig
import io.github.x1wer.ytdlpstudio.R

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsState()
    val update by vm.update.collectAsState()
    val ctx = LocalContext.current

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }
            vm.updateSettings { it.copy(saveTree = uri.toString()) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall) }

        item {
            SectionCard(title = stringResource(R.string.settings_appearance)) {
                val languages = listOf("system", "hu", "en")
                Dropdown("${stringResource(R.string.settings_language)} / Language", vm.currentLanguage(), languages,
                    {
                        when (it) {
                            "hu" -> ctx.getString(R.string.language_hu)
                            "en" -> ctx.getString(R.string.language_en)
                            else -> ctx.getString(R.string.language_system)
                        }
                    },
                    { vm.setLanguage(it) }, Modifier.fillMaxWidth())
                Dropdown(stringResource(R.string.settings_theme), s.theme, listOf("system", "light", "dark"),
                    {
                        ctx.getString(when (it) {
                            "light" -> R.string.theme_light
                            "dark" -> R.string.theme_dark
                            else -> R.string.theme_system
                        })
                    },
                    { v -> vm.updateSettings { it.copy(theme = v) } }, Modifier.fillMaxWidth())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchRow(stringResource(R.string.settings_dynamic_color), s.dynamicColor, { v -> vm.updateSettings { it.copy(dynamicColor = v) } })
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_downloads)) {
                Text(stringResource(R.string.settings_save_location), style = MaterialTheme.typography.labelLarge)
                val folder = s.saveTree.takeIf { it.isNotEmpty() }?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }
                Text(folder ?: stringResource(R.string.save_location_default), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickFolder.launch(null) }) { Text(stringResource(R.string.action_change)) }
                    if (s.saveTree.isNotEmpty()) {
                        TextButton(onClick = {
                            runCatching {
                                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(s.saveTree),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                            }
                            vm.updateSettings { it.copy(saveTree = "") }
                        }) { Text(stringResource(R.string.action_reset)) }
                    }
                }
                SwitchRow(stringResource(R.string.settings_wifi_only), s.wifiOnly, { v -> vm.updateSettings { it.copy(wifiOnly = v) } },
                    subtitle = stringResource(R.string.settings_wifi_only_hint))
                var langs by remember(s.subLangs) { mutableStateOf(s.subLangs) }
                OutlinedTextField(
                    value = langs,
                    onValueChange = { v ->
                        langs = v
                        vm.updateSettings { it.copy(subLangs = v) }
                    },
                    label = { Text(stringResource(R.string.settings_sub_langs)) },
                    supportingText = { Text(stringResource(R.string.settings_sub_langs_hint)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_ytdlp)) {
                Text(stringResource(R.string.ytdlp_installed, update.installed ?: stringResource(R.string.ytdlp_unknown)),
                    style = MaterialTheme.typography.bodyLarge)
                Dropdown(stringResource(R.string.ytdlp_channel), s.updateChannel, listOf("stable", "nightly"),
                    { ctx.getString(if (it == "nightly") R.string.channel_nightly else R.string.channel_stable) },
                    { v -> vm.updateSettings { it.copy(updateChannel = v) } }, Modifier.fillMaxWidth())
                if (update.status.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (update.busy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(update.status, style = MaterialTheme.typography.bodyMedium,
                            color = if (update.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val release = update.release
                    if (release != null) {
                        FilledTonalButton(onClick = vm::install, enabled = !update.busy) { Text(stringResource(R.string.action_install, release.tag)) }
                    } else {
                        OutlinedButton(onClick = vm::checkUpdate, enabled = !update.busy) { Text(stringResource(R.string.action_check_update)) }
                    }
                }
                update.backup?.let { backup ->
                    TextButton(onClick = vm::restore, enabled = !update.busy) { Text(stringResource(R.string.action_restore, backup)) }
                }
                Text(stringResource(R.string.update_verified_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_about)) {
                Text("${stringResource(R.string.app_name)} · ${stringResource(R.string.about_version, BuildConfig.VERSION_NAME)}",
                    style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.about_legal), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (update.appStatus.isNotEmpty()) Text(update.appStatus, style = MaterialTheme.typography.bodyMedium)
                Column {
                    update.appPage?.let { page ->
                        LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.action_open_page)) { ctx.openUrl(page) }
                    }
                    LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.action_check_app_update), vm::checkAppUpdate)
                    LinkRow(Icons.Outlined.Code, stringResource(R.string.action_source_code)) {
                        ctx.openUrl("https://github.com/${BuildConfig.APP_REPO}")
                    }
                    LinkRow(Icons.Outlined.Gavel, stringResource(R.string.settings_licenses)) { vm.show(Overlay.LICENSES) }
                    LinkRow(Icons.AutoMirrored.Outlined.Article, stringResource(R.string.settings_log)) { vm.show(Overlay.LOG) }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, modifier = Modifier.weight(1f))
    }
}
