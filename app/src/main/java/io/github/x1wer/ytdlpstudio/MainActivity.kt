package io.github.x1wer.ytdlpstudio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import io.github.x1wer.ytdlpstudio.ui.AppRoot
import io.github.x1wer.ytdlpstudio.ui.MainViewModel
import io.github.x1wer.ytdlpstudio.ui.Tab
import io.github.x1wer.ytdlpstudio.ui.YtsTheme

class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_QUEUE = "queue"
    }

    private val vm: MainViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        askNotifications()
        setContent {
            val settings by vm.settings.collectAsState()
            YtsTheme(settings.theme, settings.dynamicColor) { AppRoot(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        when {
            intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true ->
                vm.onShared(intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT))
            intent?.getStringExtra(EXTRA_TAB) == TAB_QUEUE -> vm.select(Tab.QUEUE)
        }
    }

    /** Android 13+: a letöltés állapotát és végét értesítés jelzi (a felhasználó elutasíthatja). */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (prefs.getBoolean("askedNotifications", false)) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
