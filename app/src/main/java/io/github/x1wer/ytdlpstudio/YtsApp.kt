package io.github.x1wer.ytdlpstudio

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import io.github.x1wer.ytdlpstudio.engine.YtRuntime
import io.github.x1wer.ytdlpstudio.queue.DownloadQueue
import io.github.x1wer.ytdlpstudio.queue.Notifications
import kotlin.concurrent.thread

class YtsApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var queue: DownloadQueue
        private set

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        queue = DownloadQueue(this, settings)
        Notifications.createChannels(this)
        // Első indításkor a Python és az FFmpeg kicsomagolása néhány másodperc.
        thread(name = "engine-init", isDaemon = true) { YtRuntime.prepare(this) }
    }

    /**
     * Az alkalmazásban választott nyelvű környezet a nem képernyőhöz kötött szövegekhez
     * (értesítések, sorkártyák). Android 12-n és régebbin az alkalmazás-környezet magától
     * nem követi a választott nyelvet.
     */
    fun localized(): Context {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isEmpty()) return this
        val config = Configuration(resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tags)) }
        return createConfigurationContext(config)
    }
}

/** A választott nyelvű környezet bármely környezetből. */
fun Context.localized(): Context = (applicationContext as? YtsApp)?.localized() ?: this
