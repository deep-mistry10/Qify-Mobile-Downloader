# Third-party software
The source project uses the following build-time dependencies. They retain their upstream licenses.
- youtubedl-android 0.18.1 (GPL-3.0): https://github.com/yausername/youtubedl-android
- yt-dlp (bundled 2025.11.12 and optional upstream stable update): https://github.com/yt-dlp/yt-dlp
- FFmpeg and its bundled codecs/dependencies: https://ffmpeg.org/ and https://github.com/yausername/youtubedl-android/blob/master/BUILD_FFMPEG.md
- CPython: https://github.com/python/cpython
- AndroidX Core SplashScreen 1.0.1 (Apache-2.0): https://developer.android.com/jetpack/androidx/releases/core
- Android Gradle plugin, AndroidX, Kotlin runtime and transitive dependencies: see their Maven metadata and respective licenses.
- Official Gradle wrapper 8.11.1: https://github.com/gradle/gradle (Apache-2.0).

This ZIP contains QIFY source and the Gradle wrapper only; native engine binaries are resolved by Gradle from Maven Central. Before distributing an APK publicly, verify and fulfill all license obligations for the exact bundled binary builds (including corresponding source/build scripts and the notices required by their licenses). Preserve this project source.
