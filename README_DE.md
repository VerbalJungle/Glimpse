# Glimpse

Glimpse ist eine leichtgewichtige, offene und datenschutzfreundliche **Circle-to-Search-Alternative** für Android (ab Android 13 / API 33). Sie läuft als regulärer `VoiceInteractionService` statt über `AccessibilityService`, benötigt kein permanentes Overlay, kommt mit minimalen Berechtigungen aus und ist vollständig unabhängig von Google.

Hier geht es zur [englischen README](README.md)
## Features

- **On-Device-Texterkennung (OCR):** Lokale Erkennung über `ncnn` (C++20, Build from Source, ARM NEON / FP16, ohne OpenCV) mit gebündeltem PP-OCR-Tiny-Modell (~3,1 MB), einstellbarer Auflösung (`512` / `736` / `960 px`) optionalem Import eigener Modelle.
- **QR- und Barcode-Erkennung:** Offline-Erkennung via `zxing-cpp` (Build from Source)
- **Modulare Übersetzung ohne eigenes schweres Modell:**
  - Direkte Inline- und In-Place-Bildschirmübersetzung über AIDL — nativ angebunden an **Offline Translator** (`dev.davidv.translator`) sowie über die generische Schnittstelle `IGlimpseTranslationProvider`.
  - Fallback auf installierte Übersetzungs-Apps über `ACTION_TRANSLATE` und `ACTION_PROCESS_TEXT`.
- **Datenschutzfreundliche Textsuche:** Übergibt markierten oder eingekreisten Text direkt an den **Standardbrowser** oder jeden anderen automatisch erkannten installierten Browser. Voreinstellungen: DuckDuckGo, Startpage, Qwant, Kagi, Brave Search oder eigene URL-Vorlage (z. B. SearXNG).
- **Optionale, modulare Bildsuche:**
  - Standardmäßig deaktiviert (Opt-in).
  - Öffnet den konfigurierten Anbieter direkt im Browser (Standard: **TinEye**; außerdem Kagi, SauceNAO, Yandex Images oder eigene URL).
  - Legt den Ausschnitt in die Zwischenablage und optional temporär als einzelne Datei (`Pictures/Glimpse/Glimpse_Crop.png`, ohne Speicherberechtigung) für den Android Photo Picker ab; wird beim nächsten Aufruf automatisch gelöscht.
  - Lokales Teilen von Bildausschnitten über `ACTION_SEND` (`FileProvider`) sowie optionales Direkt-Upload-Modul im `standard`-Flavor.
- **Minimale Berechtigungen:**
  - `offline`-Build (Standard): **0 Netzwerk-Berechtigungen** (kein `INTERNET`).
  - Kein `AccessibilityService`, kein `SYSTEM_ALERT_WINDOW`, kein `RECORD_AUDIO`, keine Speicherberechtigungen und kein `QUERY_ALL_PACKAGES`.
  - Native Abhängigkeiten (`ncnn`, `zxing-cpp`) werden vollständig aus dem Quellcode gebaut; keine vorkompilierten `.so`/`.a`/`.aar`-Blobs und kein Google-Play-`dependenciesInfo`-Block.
  - Respektiert `FLAG_SECURE`-geschützte Apps und blockiert den Aufruf standardmäßig auf dem Sperrbildschirm.

## Nutzung

### Ersteinrichtung

1. Glimpse installieren und öffnen.
2. Auf **Einstellungen** tippen (*Einstellungen → Apps → Standard-Apps → Digitaler Assistent*) und **Glimpse** als Standard-Digital-Assistent auswählen.
3. In denselben Einstellungen **„Screenshot verwenden“** (*Use screenshot*) aktivieren — insbesondere unter GrapheneOS ist diese Option häufig standardmäßig deaktiviert, wodurch Android sonst alle Assist-Screenshots blockiert.

> **GrapheneOS-Hinweis:** Nach einem Neustart oder Systemupdate kann die `VoiceInteractionService`-Bindung gelegentlich zurückgesetzt werden. In diesem Fall genügt es, den digitalen Assistenten kurz auf *„Keine“* und wieder auf *„Glimpse“* umzustellen.

### Aufruf

- **Gestennavigation:** Diagonaler Swipe aus einer der unteren Bildschirmecken.
- **3-Button-Navigation:** Home-Taste lange gedrückt halten.
- **Quick-Settings-Tile:** Kachel *„Glimpse“* in den Schnelleinstellungen hinzufügen.
- **Teilen-Menü:** Beliebiges Bild oder Screenshot über `ACTION_SEND` an *„Mit Glimpse analysieren“* senden.
- **In-App-Test:** In der App über **Bild testen** direkt ein lokal gespeichertes Bild analysieren.

Im Overlay kann ein Bereich per **Kreis/Lasso** eingekreist oder erkannter Text bzw. ein QR-/Barcode direkt angetippt werden.

### Weitere Konfiguration

- **Suche:** Standardmäßig wird der System-Standardbrowser genutzt; alle weiteren installierten Browser werden automatisch erkannt. Suchmaschine und optionale SearXNG-URL (`%s` als Platzhalter) lassen sich direkt umschalten.
- **Bildsuche:** Komplett abschaltbar. Bei aktivierter *Browser-Bildsuche* ist **TinEye** voreingestellt; mit *„Für Photo Picker bereitstellen“* erscheint der zugeschnittene Bereich beim Upload sofort als erstes Bild und wird beim nächsten Start automatisch entfernt.
- **Übersetzung:** Sobald *Offline Translator* (`dev.davidv.translator`) oder ein kompatibler AIDL-Dienst installiert ist, steht neben der Einzelübersetzung auch **Bildschirm übersetzen** direkt im Overlay bereit. Die Zielsprache lässt sich festlegen oder auf *App-Standard* belassen.
- **Texterkennung:** Die mitgelieferten PP-OCR-Tiny-Modelle funktionieren sofort. Über die Auflösungs-Chips (`512` / `736` / `960 px`) lässt sich das Verhältnis zwischen Geschwindigkeit und Detailgrad steuern. Eigene `ncnn`-Modelle (`det.ncnn.param`, `det.ncnn.bin`, `rec.ncnn.param`, `rec.ncnn.bin`, `keys.txt`) können per SAF importiert und jederzeit wieder zurückgesetzt werden.
- **Datenschutz:** Sperrbildschirm-Blockierung ist standardmäßig aktiv.
- **Build-Flavors & Eigenbau:**
  - Mit `git clone --recursive` klonen (oder `git submodule update --init` bzw. `./scripts/fetch-sources.sh` ausführen), damit die gepinnten Quellcode-Submodules für `ncnn` und `zxing-cpp` unter `third_party/` vorhanden sind.
  - `offline` (Standard): komplett ohne `INTERNET`-Berechtigung (`./gradlew :app:assembleOfflineDebug`).
  - `standard`: enthält zusätzlich das isolierte Modul `:feature:search-upload` (`INTERNET` nur für opt-in Direkt-Upload, `./gradlew :app:assembleStandardDebug`).

## Projektstruktur

```text
Glimpse/
├── app/                     # App-Modul, Dashboard, Einstellungen & Flavors (offline / standard)
├── core/
│   ├── model/               # Reine Kotlin-Modelle & Schnittstellen (ohne Android-Abhängigkeiten)
│   └── assist/              # VoiceInteractionService, Session, QS-Tile & ACTION_SEND-Entry
├── feature/
│   ├── ocr/                 # ncnn C++20/JNI OCR-Engine (Build from Source) & PP-OCR-Tiny-Assets
│   ├── barcode/             # zxing-cpp C++20/JNI Erkennung (Build from Source)
│   ├── translate/           # AIDL-Clients (Offline Translator / Glimpse) & Intent-Fallback
│   ├── search/              # Browser-Discovery, Text-/Bildsuche & FileProvider-Sharing
│   ├── search-upload/       # Optionales Direkt-Upload-Modul (nur Flavor 'standard')
│   └── overlay/             # Jetpack-Compose-Overlay (Lasso, Text-Highlights, Aktionen)
├── scripts/
│   └── fetch-sources.sh     # Initialisiert die ncnn- & zxing-cpp-Submodules (Fallback-Klon ohne .git)
├── gradle/                  # Gradle Wrapper & Version Catalog (libs.versions.toml)
├── build.gradle.kts
└── settings.gradle.kts
```

## Lizenzen

Der Quellcode dieses Projektes ist unter MIT lizensiert.

### Drittanbieter-Abhängigkeiten

- **[ncnn](https://github.com/Tencent/ncnn)** (`20261020`) — BSD-3-Clause (`Copyright 2017 Tencent`)
- **[zxing-cpp](https://github.com/zxing-cpp/zxing-cpp)** (`v3.0.2`, Reader-only) — Apache-2.0 (`Copyright ZXing authors / Axel
Waggershauser`)
- **[PaddleOCR / PP-OCR Tiny](https://github.com/PaddlePaddle/PaddleOCR)** *(konvertiert nach ncnn)* — Apache-2.0 (`Copyright     
PaddlePaddle Authors`)
- **[Offline Translator AIDL-Schnittstelle](https://github.com/DavidVentura/offline-translator)** (`dev.davidv.translator`) — MIT
  *(dual-lizenziert: `GPL-3.0-or-later OR MIT`, `Copyright (C) 2025 dic1911`)*
- **[AndroidX & Jetpack Compose](https://developer.android.com/jetpack)** — Apache-2.0 (`Copyright The Android Open Source Project`)
- **[Kotlin & kotlinx.coroutines](https://github.com/JetBrains/kotlin)** — Apache-2.0 (`Copyright JetBrains s.r.o.`)
- **[JUnit 4](https://junit.org/junit4/)** *(nur Unit-Tests, nicht in der APK)* — EPL-1.0