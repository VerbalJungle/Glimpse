# Glimpse

Glimpse is a lightweight, open, and privacy-friendly **Circle-to-Search alternative** for Android (Android 13 / API 33 and newer). It runs as a regular `VoiceInteractionService` instead of an `AccessibilityService`, needs no permanent overlay, uses minimal permissions, and is completely independent of Google.

The German README is available [here](README_DE.md).

## Features

- **On-device text recognition (OCR):** Local recognition via `ncnn` (C++20, built from source, ARM NEON / FP16, without OpenCV) with a bundled PP-OCR Tiny model (~3.1 MB), configurable resolution (`512` / `736` / `960 px`), and optional import of custom models.
- **QR and barcode recognition:** Offline recognition via `zxing-cpp` (built from source).
- **Modular translation without a heavy built-in model:**
  - Direct inline and in-place screen translation via AIDL -> natively connected to **Offline Translator** (`dev.davidv.translator`) as well as the generic `IGlimpseTranslationProvider` interface.
  - Fallback to installed translation apps via `ACTION_TRANSLATE` and `ACTION_PROCESS_TEXT`.
- **Privacy-friendly text search:** Passes selected or circled text directly to the **default browser** or any other automatically detected installed browser.
- **Optional, modular image search:**
  - Disabled by default (opt-in).
  - Opens the configured provider directly in the browser (default: **TinEye**).
  - Copies the cropped region to the clipboard and optionally stores it temporarily as a single file (`Pictures/Glimpse/Glimpse_Crop.png`, without storage permission) for the Android Photo Picker; automatically deleted on the next launch.
  - Local sharing of cropped images via `ACTION_SEND` (`FileProvider`) as well as an optional direct-upload module in the `standard` flavor.
- **Minimal permissions:**
  - `offline` build (default): **0 network permissions** (no `INTERNET`).
  - No `AccessibilityService`, no `SYSTEM_ALERT_WINDOW`, no `RECORD_AUDIO`, no storage permissions, and no `QUERY_ALL_PACKAGES`.
  - Native dependencies (`ncnn`, `zxing-cpp`) are built completely from source; no precompiled `.so`/`.a`/`.aar` blobs and no Google Play `dependenciesInfo` block.
  - Respects `FLAG_SECURE`-protected apps and blocks invocation on the lock screen by default.

## Usage

### Initial Setup

1. Install and open Glimpse.
2. Tap **Settings** (*Settings → Apps → Default apps → Digital assistant app*) and select **Glimpse** as the default digital assistant.
3. In the same settings, enable **“Use screenshot”** — especially on GrapheneOS, this option is often disabled by default, which otherwise causes Android to block all assist screenshots.

> **Note:** After a reboot or system update, the `VoiceInteractionService` binding can occasionally be reset. In that case, switching the digital assistant briefly to *“None”* and back to *“Glimpse”* is enough.

### Invocation

- **Gesture navigation:** Diagonal swipe inward from either bottom corner of the screen.
- **3-button navigation:** Long-press the Home button.
- **Quick Settings tile:** Add the *“Glimpse”* tile to Quick Settings.
- **Share menu:** Share any image or screenshot via `ACTION_SEND` to *“Analyze with Glimpse”* (*“Mit Glimpse analysieren”*).
- **In-app test:** Analyze a locally stored image directly inside the app via **Test image** (*Bild testen*).

In the overlay, you can circle a region using **Circle/Lasso** or tap recognized text or a QR/barcode directly.

### Further Configuration

- **Search:** The system default browser is used by default; all other installed browsers are detected automatically. The search engine and an optional SearXNG URL (`%s` as placeholder) can be switched directly.
- **Image search:** Can be completely disabled. When *browser image search* is enabled, **TinEye** is selected by default; with *“Provide for Photo Picker”*, the cropped area appears immediately as the first image during upload and is automatically removed on the next start.
- **Translation:** Once *Offline Translator* (`dev.davidv.translator`) or a compatible AIDL service is installed, **Translate screen** is available directly in the overlay in addition to single-text translation. The target language can be configured or left on *App default*.
- **Text recognition:** The bundled PP-OCR Tiny models work out of the box. The resolution chips (`512` / `736` / `960 px`) control the trade-off between speed and detail. Custom `ncnn` models (`det.ncnn.param`, `det.ncnn.bin`, `rec.ncnn.param`, `rec.ncnn.bin`, `keys.txt`) can be imported via SAF and reset at any time.
- **Privacy:** Lock screen blocking is enabled by default.
- **Build flavors & building from source:**
  - Clone with `git clone --recursive` (or run `git submodule update --init` / `./scripts/fetch-sources.sh`) so the pinned `ncnn` and `zxing-cpp` source submodules are present under `third_party/`.
  - `offline` (default): completely without `INTERNET` permission (`./gradlew :app:assembleOfflineDebug`).
  - `standard`: additionally includes the isolated `:feature:search-upload` module (`INTERNET` only for opt-in direct upload, `./gradlew :app:assembleStandardDebug`).

## Project Structure

```text
Glimpse/
├── app/                     # App module, dashboard, settings & flavors (offline / standard)
├── core/
│   ├── model/               # Pure Kotlin models & interfaces (no Android dependencies)
│   └── assist/              # VoiceInteractionService, session, QS tile & ACTION_SEND entry
├── feature/
│   ├── ocr/                 # ncnn C++20/JNI OCR engine (built from source) & PP-OCR Tiny assets
│   ├── barcode/             # zxing-cpp C++20/JNI recognition (built from source)
│   ├── translate/           # AIDL clients (Offline Translator / Glimpse) & intent fallback
│   ├── search/              # Browser discovery, text/image search & FileProvider sharing
│   ├── search-upload/       # Optional direct-upload module (flavor 'standard' only)
│   └── overlay/             # Jetpack Compose overlay (lasso, text highlights, actions)
├── scripts/
│   └── fetch-sources.sh     # Initializes ncnn & zxing-cpp source submodules (fallback clone without .git)
├── gradle/                  # Gradle wrapper & version catalog (libs.versions.toml)
├── build.gradle.kts
└── settings.gradle.kts
```

## Licenses

The source code of this project is licensed under the MIT License.

### Third-Party Dependencies

- **[ncnn](https://github.com/Tencent/ncnn)** (`20261020`) — BSD-3-Clause (`Copyright 2017 Tencent`)
- **[zxing-cpp](https://github.com/zxing-cpp/zxing-cpp)** (`v3.0.2`, reader-only) — Apache-2.0 (`Copyright ZXing authors / Axel Waggershauser`)
- **[PaddleOCR / PP-OCR Tiny](https://github.com/PaddlePaddle/PaddleOCR)** *(converted to ncnn)* — Apache-2.0 (`Copyright PaddlePaddle Authors`)
- **[Offline Translator AIDL interface](https://github.com/DavidVentura/offline-translator)** (`dev.davidv.translator`) — MIT *(dual-licensed: `GPL-3.0-or-later OR MIT`, `Copyright (C) 2025 dic1911`)*
- **[AndroidX & Jetpack Compose](https://developer.android.com/jetpack)** — Apache-2.0 (`Copyright The Android Open Source Project`)
- **[Kotlin & kotlinx.coroutines](https://github.com/JetBrains/kotlin)** — Apache-2.0 (`Copyright JetBrains s.r.o.`)
- **[JUnit 4](https://junit.org/junit4/)** *(unit tests only, not included in the APK)* — EPL-1.0
