# Installing MobiXournal on Android

> Read when you are installing MobiXournal on an Android tablet or phone, or want to know where saved notebooks live.

_A guide page for Android: putting the app on a tablet or phone, and finding the documents it saves. The internal map is [architecture.md](architecture.md)._

## Requirements

- **Android 8.0 or newer** (API 26).
- A tablet or phone (a stylus is recommended for pressure-sensitive notes; touch works for everything else).
- No account, subscription, or internet connection required to open or save notebooks.

## Install from GitHub Releases

1. Download `MobiXournal-<version>.apk` from [GitHub Releases](https://github.com/amarzano2005/MobiXournal/releases). The current Android build is **2.6.0** (`versionCode 21`).
2. Open the downloaded `.apk` and allow installs from that browser/file manager when Android prompts you.
3. Updating an existing release keeps your settings, recent list, and recovery data intact, **provided both APKs share the same signing certificate**. Switching between a self-built/debug APK and a GitHub Release build requires uninstalling first (see [the signing setup](tools.md)). Save all open notebooks before uninstalling: unsaved recovery data is deleted.

> **Building from source?** Use `scripts/release-apk.sh` for a signed release APK or `.\gradlew.bat assembleDebug` for debug; see [the build & signing guide](tools.md).

## Where your notebooks live

- Notebooks are saved wherever you choose in Android's system file picker (internal storage, SD card, or a synced folder such as Google Drive, Nextcloud, OneDrive, or WebDAV).
- The app does not lock notebooks inside private storage; moving a file in a file manager only requires reopening it once to update **Recents**.
- Both `.mobix` and `.xopp` open and save directly in their own format without silent conversion.

## Uninstall

Uninstalling MobiXournal removes the app and its crash-recovery cache, **not** your saved notebooks.

## How it works

- [mobix-format.md](mobix-format.md) — document format and non-converting save policy.
- [xopp-bridge.md](xopp-bridge.md) — `.xopp` round-trip rules.
- [tools.md](tools.md) — APK build and signing pipelines for developers.
