# Glimpse OCR (`:feature:ocr`)

Schlankes On-Device-OCR-Modul auf Basis von **Tencent `ncnn`** (C++20, JNI, **Build from Source**, **ohne OpenCV-Abhängigkeit**).

## 1. Gebündeltes Standard-Modell (PP-OCR Tiny)

```
feature/ocr/src/main/assets/ocr_models/
  det.ncnn.param
  det.ncnn.bin
  rec.ncnn.param
  rec.ncnn.bin
  keys.txt
```

Die Modelle werden direkt über `AAssetManager` geladen. Optional können eigene `ncnn`-Modelle in den Einstellungen per SAF importiert und wieder auf den Standard zurückgesetzt werden.

### Modell-Herkunft & Lizenz

- **Upstream-Basis:** PaddleOCR PP-OCR Tiny (Detection + Recognition, **Apache-2.0**).
- **Konvertierung:** PaddlePaddle → ONNX (`paddle2onnx`) → `ncnn` (`pnnx`).
- **Wörterbuch:** `keys.txt` (6904 Zeichen, CTC-Blank auf Index `0`, Leerzeichen auf Index `6905` → 6906 Klassen).

## 2. `ncnn` aus dem Quellcode bauen (F-Droid-kompatibel)

```bash
chmod +x scripts/fetch-sources.sh
./scripts/fetch-sources.sh
```

Dadurch werden reine Quelltexte (keine vorkompilierten Binaries) nach `third_party/ncnn` geladen (Tag `20261020`, BSD-3-Clause). `CMakeLists.txt` kompiliert `ncnn` statisch als CPU-Build (ARM NEON / FP16, `NCNN_VULKAN=OFF`) mit 16-KB-Page-Size-Alignment (`-Wl,-z,max-page-size=16384`).

Für F-Droid-Build-Rezepte (`srclibs`) kann der Quellpfad alternativ über `-DGLIMPSE_NCNN_DIR=/pfad/zu/ncnn` übergeben werden.
