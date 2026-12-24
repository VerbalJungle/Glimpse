# Glimpse Translate (`:feature:translate`)

Modulares Übersetzungsmodul **ohne eigenes schweres Übersetzungsmodell** und **ohne `INTERNET`- oder `QUERY_ALL_PACKAGES`-Berechtigung**.

## Unterstützte Wege (in Prioritätsreihenfolge)

1. **Offline Translator AIDL (`dev.davidv.translator.ITranslationService`)**
   - Direkte Integration der originalen, dual-lizenzierten (`GPL-3.0-or-later OR MIT`) AIDL-Schnittstelle von [DavidVentura/offline-translator](https://github.com/DavidVentura/offline-translator) unter `src/main/aidl/dev/davidv/translator/`:
     - `ErrorType.aidl`
     - `TranslationError.aidl`
     - `ITranslationCallback.aidl`
     - `ITranslationService.aidl`
   - Asynchrones `oneway`-Callback-Handling mit Connection-Timeout (5 s), Request-Timeout (15 s) und garantiertem `unbindService()`.
   - Unterstützt **Batch-Übersetzung** über eine einzige gebundene Service-Verbindung für die In-Place-Bildschirmübersetzung im Overlay.
   - `sourceLang = "auto"` bzw. `""` aktiviert automatische Spracherkennung; `targetLang = ""` nutzt die Standard-Zielsprache von Offline Translator.

2. **Generischer Glimpse AIDL-Vertrag (`org.glimpse.action.TRANSLATION_PROVIDER`)**
   - Bindet temporär an lokale Übersetzungsdienste, die `IGlimpseTranslationProvider.aidl` implementieren.
   - Unterstützt ebenfalls Batch-Übersetzung über eine einzige Verbindung.

3. **System-Übergabe als Fallback (`ACTION_TRANSLATE` / `ACTION_PROCESS_TEXT`)**
   - Erkennt über eng gefasste `<queries>`-Einträge installierte Übersetzungs-Apps und startet sie mit dem erkannten Text.
