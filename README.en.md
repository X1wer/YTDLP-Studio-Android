# YTDLP Studio for Android

[Magyar](README.md) · **English**

A free video, audio and subtitle downloader for Android phones, built on
[yt-dlp](https://github.com/yt-dlp/yt-dlp). It is the mobile sibling of the desktop
[YTDLP Studio](https://github.com/X1wer/YTDLP-Studio): the same features, designed for touch. The
interface is available in **English and Hungarian**.

<p>
  <img src="docs/screenshots/download-en-dark.png" width="240" alt="Download screen, dark theme">
  <img src="docs/screenshots/options-hu-light.png" width="240" alt="Download options">
  <img src="docs/screenshots/queue-hu-light.png" width="240" alt="Downloads">
</p>

> Only download content you have the right to (your own, openly licensed, or permitted by the
> service). The app does not circumvent DRM.

## Features

- **Video** in MP4, MKV or WebM at the chosen quality (up to 4K/8K where available), with an
  estimated size before downloading.
- **Audio only**: MP3, M4A, AAC, Opus, FLAC, WAV or the original track, with cover art and metadata.
- **Subtitles only**: SRT or VTT.
- **Subtitles**: original, automatic (speech recognition) and auto-translated; several languages at
  once with search and type filter; as separate files or embedded with language tags.
- **Multi-language audio tracks** (dubs): one or more; several tracks in one MKV. A track is labeled
  “AI dub” only if YouTube marks it so.
- **Trimming**: two-handle slider, time fields, chapter picker. Only the selected section is
  downloaded and subtitles are retimed. Fast or precise (re-encoding) cut.
- **Playlists and channels**: list with selection and search, subfolder, numbering, gentle pace.
- **Google Drive**: any file shared by link (PDF, ZIP, image, document, APK…) and whole folders, in
  their original form; Google documents, spreadsheets and presentations as Word/Excel/PowerPoint or
  PDF files. For videos you can pick a quality or get the original file.
- **Download queue**: “Download now” or “Add to queue”; progress, speed, time left, cancel, retry,
  open, share; warnings and errors expand inline. Downloads continue in the background (shown in a
  notification) and wait out short connection losses.
- **Share**: in the YouTube app or a browser tap **Share → YTDLP Studio** and analysis starts.
- **yt-dlp updates** from inside the app (Stable or Nightly) with SHA-256 verification, a test run and
  rollback to the previous version.
- Saves to **Download/YTDLP Studio** (no permission needed) or any folder you choose.
- Light/dark theme, optional wallpaper colours (Android 12+), Wi-Fi-only downloads.
- **No ads, tracking or telemetry.** The app only contacts the links you open and, when you ask,
  GitHub's official release pages.

## Installation

Google Play does not allow YouTube downloaders, so the app is distributed as APK files.

1. Open the [Releases](https://github.com/X1wer/YTDLP-Studio-Android/releases) page on your phone.
2. Download the right file:
   - **`…-arm64-v8a.apk`** – almost every current phone (pick this if unsure),
   - `…-armeabi-v7a.apk` – older 32-bit phones,
   - `…-universal.apk` – works everywhere, but larger.
3. Open the downloaded file. If asked, allow your browser to “install unknown apps”, then tap
   **Install**.
4. On first start the app prepares yt-dlp for a few seconds and then offers to update it – accept.

Requires **Android 10** or newer. SHA-256 checksums are in the release's `…-SHA256SUMS.txt`.

## Usage

1. In the YouTube app (or a browser) tap **Share → YTDLP Studio** – or copy the link and tap
   **Paste** in the app.
2. **What do you want to download?** – *Video*, *Audio only* or *Subtitles only*, then format and
   quality.
3. Optionally choose **audio tracks**, **subtitles** (*Choose subtitles*) and **Download only a clip**.
4. **Download now** or **Add to queue**. Open (▶) or share the finished file on the **Downloads** tab.

## Google Drive files

Share or paste the Drive link of a file or folder, just like a video link. In a folder you can select
the files you need; subfolders open with a tap.

- Only files shared with **“Anyone with the link”** can be downloaded. The app does not handle
  signing in and does not bypass sharing restrictions.
- If the connection drops, the download continues where it stopped.
- Google may temporarily (for up to about a day) limit files that many people download.

## Bot checks and “too many requests”

YouTube limits how many requests it accepts from one network in a short time. After many analyses
or downloads it may temporarily ask for a “bot check” or answer with HTTP 429; this usually clears
by itself within minutes to hours.

- A download contacts YouTube only once, during analysis; the download reuses that data. Playlists
  are downloaded at a gentle pace.
- When a site limits requests, its downloads wait 15 minutes (with a countdown and a “Resume now”
  button), then the affected download is retried once. Other sites are not affected.
- The check cannot be completed in the app: YouTube does not send downloaders a solvable challenge,
  it simply rejects the request. The app does not try to bypass this.
- YouTube currently often refuses auto-translated subtitles; the video is still downloaded and the
  missing subtitle is explained on the download card.

## Known limitations

- Age-restricted and members-only videos need signing in, which the phone app does not handle (the
  desktop version can use browser cookies).
- Fast cuts may start at the nearest keyframe; precise cuts re-encode (slower).
- Live streams cannot be trimmed.
- The app is signed with its own key and is not from the Play Store.

## Building from source

Requirements: Android Studio (with its JDK) or JDK 17+, Android SDK 37.

```powershell
build\build_android.ps1
```

The script runs the unit tests, creates a signing key in `%USERPROFILE%\.ytdlp-studio-android` on
first run (the password is random and stored on disk only encrypted with Windows DPAPI), and puts
the signed APKs and checksums into `dist`. **Back up that folder**: without the key an installed app
cannot be updated, only reinstalled.

Tests and debug build:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

Structure: `core` – platform-independent logic (links, format selectors, subtitles, errors,
progress; tested on the JVM), `engine` – running yt-dlp/FFmpeg, saving, updater, `queue` – download
queue, foreground service, notifications, `ui` – Jetpack Compose interface.

## License

The Android app is licensed under the **GNU GPL v3** (see [LICENSE](LICENSE)) because the bundled
[youtubedl-android](https://github.com/yausername/youtubedl-android) runtime is GPL v3. The desktop
YTDLP Studio remains MIT-licensed.

| Component | Purpose | License |
|---|---|---|
| YTDLP Studio for Android | the app | GPL v3 |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | extraction and download | Unlicense |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) 0.18.1 | Python + yt-dlp on Android | GPL v3 |
| [FFmpeg](https://ffmpeg.org/) (Termux build) | merging, converting, cutting | GPL v3 |
| Python (Termux build) | runtime | PSF |
| [QuickJS](https://bellard.org/quickjs/) | YouTube JavaScript checks | MIT |
| AndroidX, Kotlin, kotlinx, Material Icons | interface, runtime | Apache 2.0 |

License texts are in [docs/licenses](docs/licenses) and in the app (Settings → Licenses).
