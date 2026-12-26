# PlaylistMaker Android

Android companion app for the original PlaylistMaker web project:
https://github.com/majidshekarii/playlistmaker

The original web repository is kept separate and is not modified by this Android project.

## Architecture
- Android shell: WebView loads the existing PlaylistMaker interface from app assets.
- Native playback foundation: AndroidX Media3 ExoPlayer inside a MediaSessionService.
- JavaScript bridge: AndroidPlayer exposes play, pause, resume, seek, volume and speed commands.
- GitHub Actions builds a debug APK and publishes it as a workflow artifact.

## Build
Open this repository in Android Studio with JDK 17 and Android SDK 35, or run:
gradle :app:assembleDebug

APK output: app/build/outputs/apk/debug/app-debug.apk

## Development status
This is the initial Android foundation. The next integration step is connecting the web player's queue, metadata, progress, and transport controls to the native Media3 player. Local uploaded audio and crossfade need dedicated handling; they are not yet claimed as supported by the native service.
