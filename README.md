<h1 align="center">AppleTVLauncher</h1>

<p align="center">
  A lightweight tvOS-inspired Liquid Glass home screen launcher for Android TV and Google TV.
</p>

<p align="center">
  <a href="https://github.com/passs0/AppleTVLauncher/releases/latest"><img src="https://img.shields.io/github/v/release/passs0/AppleTVLauncher?label=Latest%20Release&color=007AFF" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Android%20TV-API%2029%2B-black?logo=android" alt="Android TV API 29+" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-green" alt="MIT License" /></a>
</p>

<p align="center">
  <img src="assets/preview.png" width="680" alt="AppleTVLauncher" />
</p>

---

## What it does

- **tvOS-inspired home layout:** Pitch-black canvas with a 3-app-block-wide Continue Watching row above a 6-column Liquid Glass Dock and 5:3 app grid.
- **Home screen reordering:** Long-press any app tile to rearrange your Dock and grid directly with the TV remote.
- **Live Continue Watching:** Pulls active media sessions and Android TV Watch Next channels with automatic artwork lookup.
- **Translucent control pane:** Press Menu (or remote Input/Settings when Accessibility override is enabled) for a crisp translucent dark left-side control pane with input switching, user profile toggle, Dynamic Text sizing, and per-app lock.
- **No root required:** Redirects the stock Google TV Home, Input, and Settings screens via a lightweight Accessibility service without touching DRM or bootloader state.

## Install

Download **`app-release.apk`** from [Releases](https://github.com/passs0/AppleTVLauncher/releases/latest) and install over ADB:

```zsh
adb install -r app-release.apk
```

Enable the Home/Input/Settings override service and media listener:

```zsh
adb shell settings put secure enabled_accessibility_services com.appletvlauncher.tv/com.appletvlauncher.tv.HomeOverrideService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener com.appletvlauncher.tv/com.appletvlauncher.tv.MediaListenerService
```

## Build from source

```zsh
git clone https://github.com/passs0/AppleTVLauncher.git && cd AppleTVLauncher
gradle assembleRelease
```

## Credits

- Design inspired by Apple tvOS, with Apple Music TV playback integration via [JObersi10/apple-music-tv](https://github.com/JObersi10/apple-music-tv).
- Built with [Google Antigravity](https://antigravity.google) — 100% AI-written code and UI, steered and tested by hand.

## License

[MIT](LICENSE)
