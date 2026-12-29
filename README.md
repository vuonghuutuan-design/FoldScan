# FoldScan — Fast Fold-Aware Document Scanner for Galaxy Z Fold 7

FoldScan is a native Android application (Kotlin + Jetpack Compose + CameraX + Jetpack WindowManager + ML Kit) engineered specifically around the hardware and form factors of **Samsung Galaxy Z Fold 7** (Android 16 / One UI 8).

## Galaxy Z Fold 7 Adaptive Features
- **Cover Screen Quick-Scan (6.5" 21:9)**: Thumb-zone bottom controls (`Mode`, `Filter`, `Auto-Capture`, `Shutter`, `Batch Preview`) leaving the upper viewfinder unobstructed for fast one-handed captures.
- **Unfolded 8.0" Dual-Pane Studio (2184×1968)**: Live CameraX viewfinder + quad detection on the left pane paired with an instant cropped/enhanced preview, filter switcher, corner editor, OCR snippet, and 1-tap PDF export on the right pane.
- **Flex Mode / Tabletop Mode (`HALF_OPENED` Horizontal)**: Uses `WindowInfoTracker` & `FoldingFeature.bounds` to keep the viewfinder strictly above the hinge while placing an ergonomic hands-free control deck below the crease.
- **Book Posture (`HALF_OPENED` Vertical) & 2-Page Book Split**: Automatically splits wide open-book spreads into ordered Left & Right pages with inner spine gutter trimming.
- **No-S-Pen Finger Precision**: Includes a finger-friendly 4-corner manual adjuster with a floating magnifying loupe (`CornerEditorOverlay`) and an interactive Before/After split slider.
- **App Continuity**: Preserves camera binding, active batch, selected filters, and OCR state seamlessly when folding or unfolding mid-scan.

## 100% Offline Document Engine
- **Real-time Quad Detection & Auto-Capture**: Downscaled Y-plane Sobel gradients + RANSAC line fitting + temporal EMA smoothing (`DocumentEdgeDetector` & `QuadStabilityTracker`).
- **Projective Dewarp & Adaptive Filters**: `Matrix.setPolyToPoly` homography + `Magic Color` local illumination normalization, `Crisp B&W` integral-image adaptive thresholding, `Grayscale`, and `Whiteboard`.
- **On-Device OCR & Search**: Bundled ML Kit Text Recognition (`com.google.mlkit:text-recognition`) runs offline in the background for instant Vietnamese/English text extraction, clipboard copy, and library search.
- **PDF & JPEG Export**: Multi-page PDF export to `Downloads/FoldScan` (`High`, `Balanced`, `Compact`), JPEG export to `Pictures/FoldScan`, and Android ShareSheet via `FileProvider`.
- **Optional Google ML Kit Document Scanner**: One-tap launcher for Google Play Services' ML Kit scanner flow.

## Build & Test
```bash
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
