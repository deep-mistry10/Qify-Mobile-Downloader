# QIFY Downloader for Android

A native Android media downloader developed by **Deep Mistry** (QIFY).
Download and process media directly on your device, without a QIFY backend, account, ads or analytics.

[Releases and APK downloads](https://github.com/deep-mistry10/Qify-Mobile-Downloader/releases)

## Features

- MP4 video and MP3 audio with selectable quality.
- Share supported HTTPS links directly to QIFY from other Android apps.
- Clipboard link detection and optional title/thumbnail preview.
- Background download queue, progress, speed, ETA and searchable history.
- Pause and resume where supported, cancel, retry and optional Wi-Fi-only mode.
- Custom download folders and light/dark/system themes.
- User-approved yt-dlp engine updates and GitHub app update notifications.

Download only your own media or media you have permission to download.
Website support can change; authentication, DRM, restricted content and unsupported formats can prevent downloads.

## Install

Android 10 (API 29) or newer; ARM64 and 32-bit ARM phones.
Download the signed APK from Releases when published.
Allow Android to install from the chosen source if prompted.
When upgrading, use an APK signed by the same release key.

## Build from source

Open the project in Android Studio with JDK 17, Android SDK 35 and Build-Tools 35.0.0.
Gradle resolves the bundled yt-dlp/Python/FFmpeg dependencies during build.

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

For distribution, generate a release APK in Android Studio using your private release keystore.
Never commit or publish signing keys or passwords.

## Releases and updates

Current source version: **1.2.0** (versionCode 3), package `site.qify.downloader`.

Publish stable, public GitHub releases with tags in the form `android-v1.2.0`.
Attach the corresponding signed APK as a release asset.
Increase both the version name and version code for every future app update.
The app checks release metadata directly on GitHub; users install APK updates manually.
Engine updates come directly from the upstream yt-dlp project.

## Privacy

Settings and download history are stored locally. Media links and metadata requests go directly to the relevant media websites and their hosts. Update checks contact GitHub.
There is no QIFY download server or analytics.
Completed downloads are written to Android Downloads or a user-selected folder.

## License

QIFY source is GPL-3.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
The app uses yt-dlp, youtubedl-android, FFmpeg, CPython and AndroidX; these retain their own licenses.
Review and fulfill all applicable binary redistribution and corresponding-source obligations before publishing an APK.

Developed by Deep | [QIFY](https://qify.site)