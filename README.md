<div align="center">

<img src="design/icon-rounded.png" width="128" height="128" alt="ScannerX icon">

# ScannerX

**A document scanner and PDF toolbox that runs entirely on your device.**

Scan, crop, recognise text, and edit PDFs with fully native apps for iOS and Android.<br>
No account, no cloud, no ads, no tracking.

[![Release](https://img.shields.io/github/v/release/amemiya02/ScannerX?color=17171a&label=release)](https://github.com/amemiya02/ScannerX/releases/latest)
[![Android CI](https://github.com/amemiya02/ScannerX/actions/workflows/android.yml/badge.svg)](https://github.com/amemiya02/ScannerX/actions/workflows/android.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-17171a.svg)](LICENSE)
![iOS 27+](https://img.shields.io/badge/iOS-27%2B-000000?logo=apple&logoColor=white)
![Android 10+](https://img.shields.io/badge/Android-10%2B-34a853?logo=android&logoColor=white)
![Swift 6](https://img.shields.io/badge/Swift-6-f05138?logo=swift&logoColor=white)
![Kotlin 2.5](https://img.shields.io/badge/Kotlin-2.5-7f52ff?logo=kotlin&logoColor=white)

**English** · [简体中文](README.zh-CN.md)

[Download](#download) · [Features](#features) · [Screenshots](#screenshots) · [Build from source](#build-from-source) · [Architecture](#architecture)

</div>

<p align="center">
  <img src="ios/screenshots/en/01-library.png" width="24%" alt="Document library on iOS">
  <img src="ios/screenshots/en/03-page-editor.png" width="24%" alt="Page editor on iOS">
  <img src="android/screenshots/en/01-library.png" width="24%" alt="Document library on Android">
  <img src="android/screenshots/en/04-toolbox.png" width="24%" alt="PDF toolbox on Android">
</p>

## Why ScannerX

Most scanner apps upload your documents, lock basic features behind a subscription, and wrap a cross-platform web view around it all. ScannerX takes the opposite position:

- **Private by construction.** Scanning, OCR, and every PDF operation run on the device. Your documents are never uploaded. The only network request the app makes is an optional check for a new version on GitHub.
- **Truly native.** SwiftUI and the system frameworks on iOS, Jetpack Compose and Material 3 on Android. There is no shared cross-platform layer, so each app looks and behaves the way its platform expects.
- **Complete, and free.** Scanning, OCR, searchable PDF export, and ten PDF tools are all included. Nothing is gated.

## Features

| | |
| --- | --- |
| **Scan** | The system document camera detects page edges, shoots automatically, and corrects perspective. You can also import photos, files, or existing PDFs; edges are detected on imported photos too. |
| **Edit** | Drag the four corners to crop, with a loupe for precision. Rotate, apply filters (Original, Enhance, Grayscale, B&W), reorder pages by dragging, and add or delete pages. Edits are non-destructive and can be changed at any time. |
| **Recognise text** | On-device OCR for English and Chinese. Search your whole library by the text inside your pages, and copy text out of any page. |
| **Export** | Searchable PDF with an invisible text layer, JPEG images, or plain text. Choose the page size and image quality. |
| **PDF toolbox** | Merge · Split and extract · Organise pages · Compress · Add password · Remove password · Watermark · PDF to images · Images to PDF · Extract text (with OCR for scanned PDFs). |
| **Languages** | English and Simplified Chinese, following the system language. |
| **Updates** | The app checks GitHub Releases for a new version. Android downloads, verifies, and installs the update in place; iOS takes you to the release. |

## Screenshots

### iOS

<p align="center">
  <img src="ios/screenshots/en/01-library.png" width="19%" alt="Library">
  <img src="ios/screenshots/en/02-document.png" width="19%" alt="Document">
  <img src="ios/screenshots/en/03-page-editor.png" width="19%" alt="Page editor">
  <img src="ios/screenshots/en/04-toolbox.png" width="19%" alt="Toolbox">
  <img src="ios/screenshots/en/06-library-dark.png" width="19%" alt="Library in dark mode">
</p>

### Android

<p align="center">
  <img src="android/screenshots/en/01-library.png" width="19%" alt="Library">
  <img src="android/screenshots/en/02-document.png" width="19%" alt="Document">
  <img src="android/screenshots/en/03-page-editor.png" width="19%" alt="Page editor">
  <img src="android/screenshots/en/04-toolbox.png" width="19%" alt="Toolbox">
  <img src="android/screenshots/en/05-library-dark.png" width="19%" alt="Library in dark mode">
</p>

## Download

Get the latest build from the [Releases page](https://github.com/amemiya02/ScannerX/releases/latest).

| Platform | File | Notes |
| --- | --- | --- |
| Android 10 or later | `ScannerX-<version>.apk` | Open the file to install. Later versions install from inside the app. |
| iOS / iPadOS 27 or later | `ScannerX-<version>-unsigned.ipa` | Unsigned. Sign and install it with your own Apple ID using a tool such as [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io), or [build from source](#ios-1). |

ScannerX is not on the App Store or Google Play.

## Build from source

```sh
git clone https://github.com/amemiya02/ScannerX.git
cd ScannerX
```

### iOS

Requires Xcode 27 and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`). The Xcode project is generated from `ios/project.yml` and is not checked in.

```sh
cd ios
xcodegen generate
open ScannerX.xcodeproj          # choose your team under Signing & Capabilities to run on a device

# Build and test from the command line
xcodebuild test -project ScannerX.xcodeproj -scheme ScannerX \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro' -derivedDataPath build
```

The simulator has no camera, so **Scan** falls back to the photo picker there.

### Android

Requires JDK 21 and the Android SDK (API 36). Open `android/` in Android Studio, or use the command line:

```sh
cd android
./gradlew assembleDebug           # build a debug APK
./gradlew testDebugUnitTest       # unit tests
./gradlew connectedDebugAndroidTest   # instrumented tests, needs a device or emulator
./gradlew assembleRelease         # release APK (R8, resource shrinking)
```

Release builds are signed with the key described by `~/.scannerx/keystore.properties` (or the file named by `SCANNERX_KEYSTORE_PROPERTIES`), with the keys `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. Without that file the release build fails, so that a release is never signed with the wrong key by accident; pass `-Pscannerx.allowDebugSigning=true` to sign with the debug key instead.

> [!NOTE]
> In-app updates only install over a build signed with the same key. If you build your own APK, updates from this repository's releases will not install over it.

## Architecture

```
ScannerX
├── ios/        Swift 6 · SwiftUI · SwiftData        (XcodeGen project)
├── android/    Kotlin · Jetpack Compose · Room      (Gradle project)
└── design/     App icon source
```

The two apps share a design and a feature set but no code. Each one calls its platform's own frameworks directly.

| | iOS | Android |
| --- | --- | --- |
| Language | Swift 6, strict concurrency | Kotlin 2.5, coroutines |
| UI | SwiftUI (Liquid Glass) | Jetpack Compose, Material 3 |
| Storage | SwiftData | Room, DataStore |
| Scanning | VisionKit document camera | ML Kit Document Scanner |
| Edge detection and OCR | Vision | ML Kit Text Recognition (on-device) |
| Image pipeline | Core Image, ImageIO | Android graphics, Coil |
| PDF | PDFKit, Core Graphics, Core Text | `PdfRenderer`, `PdfDocument`, PdfBox-Android |

Design decisions that apply to both apps:

- **Non-destructive editing.** Every page keeps its untouched source image next to the rendered result. Crop, rotation, and filter are stored as parameters, so they can be changed later without quality loss. A page with no edits is a byte-for-byte copy of its source, which avoids a second lossy encode.
- **Nothing heavy on the main thread.** Image processing, OCR, and PDF work run in the background. Thumbnails are decoded at display size into a memory-bounded cache.
- **Searchable PDFs.** Recognised text is drawn as an invisible layer aligned with the page image, so exported PDFs can be searched and selected in any reader.
- **Honest compression.** The light level only re-optimises embedded images and keeps text and vectors intact. The stronger levels rasterise pages to JPEG, which gives the smallest file but turns pages into images. If the result is not smaller than the original, the original is kept.

## Privacy

ScannerX has no analytics, no crash reporting, no advertising SDK, and no account system. Documents, recognised text, and settings are stored only in the app's private storage and leave the device only when you export or share them.

The app contacts `api.github.com` to look for a new release, at most once a day. On Android it also downloads the update file from GitHub when you choose to update. You can turn the automatic check off in Settings.

## Contributing

Issues and pull requests are welcome. Before you open a pull request, run the tests for the platform you changed, and keep user-facing strings translated in both English and Simplified Chinese.

## License

[MIT](LICENSE)
