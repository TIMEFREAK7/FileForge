# FileForge

*Your Files, Your Way.*

An Android app that converts and edits images and PDFs on the phone, fully offline. It has no network permission, so nothing you open in it can leave the phone. Made for family use, on Android 16 and newer.

**Status:** in development, no release yet. Images and PDFs work; video and audio come after v1. What is built, measured and still open is in [docs/](docs).

## What it does

- Converts HEIC, JPG, PNG and WebP to each other, with resizing. Location and other photo details are removed unless you choose to keep them.
- Turns images into one PDF, and PDF pages into images.
- Merges, splits and compresses PDFs; rotates, deletes, reorders and extracts pages.
- Signs, marks up and fills in PDFs, and hides (redacts) parts of a page so the hidden content is removed from the saved file.
- Opens password-protected PDFs and keeps the password on the result.

Your originals are never changed. Results go to one folder you choose on first run.

## Build

You need Java 21, the Android SDK (platform 36) and Python 3.

```
./gradlew :app:assembleDebug --configure-on-demand
```

`--configure-on-demand` leaves out the MP3 module, `engine-media`, which the app does not use yet. Without it, Gradle downloads the NDK (`28.2.13676358`) into your Android SDK if it is missing. To build that module you also need CMake `3.31.6`.

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. On Windows, use `gradlew.bat`.

The unit tests, lint and security checks that CI runs are listed in [.github/workflows/ci.yml](.github/workflows/ci.yml). Every dependency is pinned and checked by hash, so changing one also means refreshing the lockfiles and `gradle/verification-metadata.xml`.

A debug build also has on-phone checks: Settings → Run self-tests. CI runs the Quick ones, and `scripts/ui_check.py`, on an Android 16 emulator.

## Install

There is no APK to download yet, so build it as above, then either:

- run `adb install -r app/build/outputs/apk/debug/app-debug.apk` with the phone connected and USB debugging on, or
- copy the APK to the phone, open it in the file manager, and allow "Install unknown apps" when Android asks.

Android refuses an update signed with a different key. A debug build from another computer has a different key, so uninstall the old one first. That deletes FileForge's settings, job history and saved signatures; your converted files stay.

Release signing is covered in [docs/phase0.md](docs/phase0.md#release-signing-on-your-own-computer-never-in-the-cloud). The signing key never goes in this repository.

## Where things are

| Path | What it is |
| --- | --- |
| [docs/spec.md](docs/spec.md) | The spec: scope, design, security rules S1 to S16, test gates |
| [HANDOFF.md](HANDOFF.md) | Known bugs, open questions and the order of work |
| [docs/phase0.md](docs/phase0.md) to [docs/phase3.md](docs/phase3.md) | What each phase built and measured, and its known gaps |
| `app` | The Compose UI (one activity) |
| `jobs` | The background queue |
| `engine-image`, `engine-pdf` | The converters, run in separate processes so a bad file cannot take the app down |
| `engine-media` | An MP3 encoder test, not used by the app yet |
| `core` | Formats, limits, file names and page geometry in plain Kotlin |

## Licence

[MIT](LICENSE). `engine-media` includes LAME, which is LGPL.
