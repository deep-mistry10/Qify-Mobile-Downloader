# QIFY Downloader for Android
Version 1.0.0 • Application ID: `site.qify.downloader`

A native Android companion to QIFY Downloader for PC, built in Java. yt-dlp, Python and FFmpeg are bundled in the APK from Maven Central (youtubedl-android 0.18.1). Downloads and media processing execute on the Android device. There is **no QIFY server**, account, Firebase, separate Python installation, or WebView.

## Build an APK on Windows / Android Studio
1. Extract the ZIP completely (do not open it inside the ZIP).
2. In Android Studio choose **File > Open** and open the extracted **QIFY-Downloader-Android** folder, the one containing `settings.gradle`.
3. Trust the project and let Gradle sync. The first sync requires internet for Gradle, Android Gradle Plugin and the engine libraries. Allow several minutes; native libraries are large.
4. Under **Tools > SDK Manager**, ensure Android SDK Platform 35 and Android SDK Build-Tools 35.0.0 are installed. If prompted to install missing packages, accept.
5. In **Settings > Build, Execution, Deployment > Build Tools > Gradle**, select Android Studio's embedded JDK (17 or 21). Use the included Gradle wrapper (8.11.1); no separate Gradle installation needed.
6. Choose **Build > Generate App Bundles or APKs > Generate APKs** (older Studio: Build > Build Bundle(s) / APK(s) > Build APK(s)).
7. Find `app/build/outputs/apk/debug/app-debug.apk`. Transfer it to your phone and install it, or run from Android Studio over USB debugging.

Alternatively open the Android Studio Terminal at the project root:
```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```
Use Android Studio's Gradle JDK, or set JAVA_HOME to its JBR/JDK first. The debug APK is signed with the standard debug key for personal testing. For public releases use **Build > Generate Signed App Bundle or APK > APK**, create your own keystore, and keep the key safe. No private key is included.

## Use
- Paste or share HTTPS media links to QIFY Downloader. Use only content you own or are allowed to download.
- Choose MP4 maximum resolution (360p to 2160p or best available), or MP3 target bitrate.
- Confirm you have permission and tap Download. Multiple links are queued sequentially.
- Background progress appears in the notification and on Downloads. Cancel or retry a failed job. Open and share completed files.
- Android saves finished files in `Downloads/QIFY Downloader`. No broad storage permission is requested.
- Settings supports light/dark/system themes and a user-initiated upstream stable yt-dlp update. No automatic updates or network requests to a QIFY backend.

## Source layout
- `MainActivity.java` — native UI, share intent, local file actions and settings.
- `DownloadService.java` — foreground data-sync service, serial executor, progress, cancellation, FFmpeg output and MediaStore export.
- `JobStore.java` — persistent local download history.
- `EngineMaintenance.java` — optional upstream engine update.
- `Rules.java` — URL/quality validation and format selection.
- `RulesTest.java` — JVM unit tests.
- `gradle/wrapper/` — official Gradle wrapper with pinned distribution SHA-256.

## Compatibility and limits
- Android 10 (API 29) or newer; target SDK 35, ARM64 and 32-bit ARM support. For an x86/x86_64 emulator add its ABI in app/build.gradle (upstream provides both).
- Python and FFmpeg native binaries make the APK relatively large. The first download initializes them and can take time. Devices need room for both temporary media and the exported copy.
- Bundled yt-dlp is 2025.11.12. You can use the optional check-for-update button in Settings. Websites may change or block downloads, require authentication, DRM or a JavaScript runtime not included here. There is no guarantee of any particular site's availability; no DRM/access-control bypass is provided.
- The queue handles one media item per link. A playlist link is restricted to its first item; full playlist downloading is not implemented yet. Retry restarts from scratch; byte-level resume after process death is not implemented.
- Android/phone vendor battery restrictions, force-stop and Android 15 foreground service duration limits can interrupt jobs. History marks interrupted jobs for manual retry.
- Maximum quality is a ceiling, not a guarantee of exact availability; higher bitrate cannot improve the original source. For videos that require transcoding, processing can be slow.
- Dark theme, storage, notifications, runtime engine and actual file outputs still need testing on a real Android device.

## Device smoke tests
Use a small, HTTPS-hosted, self-created or otherwise authorized video/audio clip.
1. Install the debug APK; open it, switch tabs and test all three themes.
2. Share a valid media URL from the browser to QIFY and verify it appears in the input.
3. Download a small MP4 at 360p; check the saved file, extension, playback and history.
4. Download an MP3 from your authorized clip; confirm playback and file location.
5. Enqueue two links; leave the app and check the foreground notification. Cancel one and retry.
6. Switch off the network while an item is running; verify error/retry behavior after reconnecting.
7. Force-stop the app during an active job, reopen and retry the Interrupted entry.
8. Verify an engine update on an idle queue; try downloading again.
9. Remove history and confirm finished files remain in the system Downloads app.
10. Test a release-signed APK on the target device before distribution.

The QIFY source is released under GPL-3.0; consult LICENSE and THIRD_PARTY_NOTICES.md before distributing APKs.
