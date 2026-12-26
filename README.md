<div align="center">

<img src="docs/img/banner.svg" alt="Flow v1.9 — open-source offline photo editor" width="100%">

<br>

**A free, open-source, 100% offline color-grading & photo studio for Android.**

Liquid Glass UI · 269 real 3D LUT cubes · Layer stack & per-layer masks · Scopes · EXIF frames.  
No account. No cloud. No subscription. Zero `INTERNET` permission.

<br>

[![Release](https://img.shields.io/badge/APK-v1.9-EDE7DC?style=flat-square&logo=android&logoColor=black)](https://github.com/jaivedpereira/flow/releases)
[![Obtainium](https://img.shields.io/badge/Obtainium-Auto%20Updates-6E40C9?style=flat-square)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.zyon.flow%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fjaivedpereira%2Fflow%22%2C%22author%22%3A%22jaivedpereira%22%2C%22name%22%3A%22Flow%22%7D)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose-1.12-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-GPL%20v3-EDE7DC?style=flat-square)](LICENSE)

[![Cubes](https://img.shields.io/badge/3D%20LUTs-269-F0B296?style=flat-square)](#the-cube-pipeline)
[![Effects](https://img.shields.io/badge/Effects-17-F0B296?style=flat-square)](#effects)
[![Languages](https://img.shields.io/badge/Languages-5%20(EN%20·%20PT%20·%20ES%20·%20FR%20·%20DE)-965268?style=flat-square)](#library--studio)
[![Offline](https://img.shields.io/badge/Network-None-181222?style=flat-square)](#privacy)

</div>

---

## Install

- **GitHub Releases:** grab the latest signed `Flow-v1.9.apk` (with `SHA256SUMS.txt`) from [Releases](https://github.com/jaivedpereira/flow/releases).
- **Obtainium:** click the **Obtainium** badge above to track and install signed updates directly from GitHub.
- **FOSS / Alternative Stores:** Fastlane metadata (`fastlane/metadata/android/`), clean signing (`dependenciesInfo` omitted), and [PRIVACY.md](PRIVACY.md) are included for IzzyOnDroid, F-Droid, Samsung Galaxy Store, and Amazon Appstore.

---

## Screenshots (v1.9 · Liquid Glass)

<div align="center">
<table>
<tr>
<td align="center" width="25%">
<img src="docs/img/shot-home.png" alt="Flow v1.9 Home — Liquid Glass studio" width="210"><br>
<sub><b>Home</b> · Quick import, Edit Latest &amp; recipes</sub>
</td>
<td align="center" width="25%">
<img src="docs/img/shot-library.png" alt="Flow v1.9 Library — sharp photo grid" width="210"><br>
<sub><b>Library</b> · Crisp thumbnails &amp; Liquid Glass nav</sub>
</td>
<td align="center" width="25%">
<img src="docs/img/shot-batch.png" alt="Flow v1.9 Batch — profiles, ratios &amp; EXIF" width="210"><br>
<sub><b>Batch</b> · Look, ratio, export profile &amp; EXIF</sub>
</td>
<td align="center" width="25%">
<img src="docs/img/shot-about.png" alt="Flow v1.9 About — 5 languages &amp; disk cache" width="210"><br>
<sub><b>About</b> · In-app locale switcher &amp; cache</sub>
</td>
</tr>
</table>
</div>

<div align="center">
<img src="docs/img/before-after.gif" alt="Before and after — drag the divider" width="280">
<br>
<sub><i>Synthetic test frame, straight → graded. One cube, one curve, one frame.</i></sub>
</div>

---

## What's new in v1.9

<table>
<tr>
<td valign="top" width="50%">

**Visuals & Sharpness**
- **Liquid Glass UI** across Home, Library, Editor, Batch, and floating panels (AGSL refraction + frost on Android 13+, clean fallback on Android 8–12).
- **Razor-sharp previews:** aspect-aware gallery thumbnails, 64 MB disk thumbnail cache, `1600–2048 px` editor canvas, full-res (`3000 px`) crop/straighten preview, and explicit `FilterQuality` everywhere.
- **AGSL GPU live preview (Android 13+):** `RuntimeShader` accelerates live slider drags at 60–120 fps while keeping deterministic CPU exports.

</td>
<td valign="top" width="50%">

**Pro Creative & Privacy Tools**
- **Per-layer masks:** every adjustment, effect, text, or sticker layer can carry its own independent mask.
- **Snapshots (A / B / C):** save and switch multiple non-destructive looks in the same project without duplicating photo files.
- **Paint & Spot Loupe:** 2.75× magnified circular loupe with crosshair & brush ring that auto-flips away from your finger.
- **LUT Contact Sheet:** compare 4 or 6 LUTs side-by-side on your photo and tap to apply.
- **Waveform & Vectorscope:** tap the histogram to cycle RGB Histogram → IRE Waveform → CbCr Vectorscope (with 123° skin-tone line).
- **EXIF & 35mm Film Frames** + **Advanced Analog Grain** (size, roughness, color, shadows).
- **Offline Recipe Sharing:** `.flowrecipe` files, compact `FLOW1:` codes, and pure-Kotlin offline **QR codes**.
- **Export Profiles, EXIF Strip toggle & Edit Latest shortcut** (Home + launcher icon).

</td>
</tr>
</table>

---

## Table of contents

<table>
<tr>
<td valign="top" width="50%">

**The app**
- [What it is](#what-it-is)
- [Library & Studio](#library--studio)
- [Everything in the editor](#everything-in-the-editor)
- [Layers & Per-Layer Masks](#layers--per-layer-masks)
- [Masks](#masks)
- [Export & Privacy](#export--privacy)

</td>
<td valign="top" width="50%">

**Under the hood**
- [The cube pipeline](#the-cube-pipeline)
- [Render pipeline](#render-pipeline)
- [Effects](#effects)
- [Real-time strategy](#real-time-strategy)
- [Build & Tests](#build--tests)
- [Privacy](#privacy)

</td>
</tr>
</table>

---

## What it is

Flow is a photo editor built to do one thing properly: applying a look, and giving
you real, tactile controls to bend that look into something of your own.

It is not a social network, not a subscription, and not a demo. There is no
account, no upload, no telemetry. Import a photo, edit it, save it back. The whole
app works in airplane mode because there is nothing for it to talk to.

**What it is not:** a RAW developer, a Photoshop replacement, or an AI editor.
There is no server, so nothing in Flow pretends to understand your photograph.

---

## Library & Studio

- **Home (`Início`):** quick **Import**, **Edit Latest Photo** (also exposed as a launcher shortcut on the app icon), `.CUBE` import, **Batch**, recent edits contact sheet, and saved recipes.
- **Library (`Minhas fotos`):** projects store the photo copy plus every edit, layer, mask, and snapshot so reopening a project weeks later brings back the exact frame. Supports favourites, virtual albums (deleting an album never touches photos), multi-select, project duplication, and `ACTION_SEND` / `ACTION_EDIT` intents.
- **Disk + RAM thumbnail cache:** 32 MB RAM LRU backed by a 64 MB disk cache for instant cold starts.
- **Batch (`Lote`):** pick a recipe or project look, select photos, choose an optional **crop ratio** and **Export Profile**, toggle **Strip EXIF**, and watch live per-photo progress.
- **About (`Sobre`):** live package version, **in-app language switcher** (System, English, Português, Español, Français, Deutsch), and local **Storage & Cache** breakdown with one-tap cleanup.

---

## Everything in the editor

Twelve tabs, in the order you reach for them.

| Tab | What it holds |
|---|---|
| **Cubes** | 269 built-in 3D LUTs with search, 16 tags, `★` favourites, multi-cube stacking, `.cube` import & full-look bake, and **LUT Contact Sheet** (2×2 / 2×3 side-by-side comparison) |
| **Effects** | 17 algorithmic effects (Duotone, Orton, Light Leak, Tilt-Shift, Halation, CRT, Dither…), targetable masks, **Paint/Erase brush with 2.75× Loupe**, and **Spot Removal with Loupe** |
| **Adjust** | Exposure → blacks, dehaze, texture, scale-aware clarity, denoise, **advanced analog grain** (size, roughness, mono/color, shadows), **3-way colour wheels**, and live **Histogram / Waveform / Vectorscope** |
| **Curves** | Master + RGB monotone cubic curves with saved curve presets |
| **HSL** | 8 colour bands × hue / saturation / luminance |
| **Text** | Captions with custom fonts, drop shadows, blend modes, and on-canvas drag (base & layers) |
| **Sticker** | Stickers with size/rotation, blend modes, draggable on canvas (base & layers) |
| **Layers** | Bottom-to-top layer stack with 6 blend modes, inline opacity, and **per-layer masks** |
| **Crop** | Aspect ratios, rotate, mirror, straighten, perspective (rendered from full-res source in preview) |
| **Frame** | Clean border + **EXIF Light**, **EXIF Dark**, and **35mm Film Strip** frames with auto-detected camera metadata & optional LUT stamp |
| **Recipes** | Full look recipes, copy/paste, `.cube` export, and **offline sharing** via `.flowrecipe` files, `FLOW1:` codes, and offline **QR codes** |
| **Split** | Instant-touch draggable before / after divider |

Plus, on every photo: **Snapshots (A / B / C versions)**, **EXIF-aware loading**, **undo / redo** (auto-coalesced slider drags), **auto tone**, **hold to compare**, **active-edit tab indicators**, and **pinch to zoom**.

---

## Layers & Per-Layer Masks

A layer starts empty and you decide what it becomes: **Cube**, **Colour**, **Effect**, **Text**, or **Sticker**.

```
Layers ───────────────────────  [+ LAYER]
  ● Text "FLOW"         TEXT     [M] ◉ 🔒  ↑ ↓  🗑
  ● Effect Halation     EFFECT   [M] ◉ 🔒  ↑ ↓  🗑
  ● Cube Kodak          CUBE     [M] ◉ 🔒     ↓  🗑
  ───────────────────────────────────────────────
  ● Photo               BASE
```

- Layers composite **bottom to top**, and the order is real: a caption under an effect layer gets graded with the photo; one above it stays clean.
- Selecting a layer routes editing tabs — and **Mask tools** — to *that layer*. Each layer can hold its own persisted mask, letting you grade a sky gradient on one layer and brighten a subject radially on another.

---

## Masks

Five ways to control *where* an adjustment or layer lands, mixable additively:

| Mask | Use |
|---|---|
| **Brush** | Paint or erase by hand with a live 2.75× **Loupe** that shifts away from your finger |
| **Linear** | Smooth directional gradient from any edge |
| **Radial** | Spotlight or inverse vignette |
| **Luminance** | Target only shadows, midtones, or highlights |
| **Colour** | Target hues near a picked colour |

---

## Export & Privacy

```
PROFILES    Original · Full  ·  Instagram 4:5  ·  Web · WebP  ·  + Custom
FORMAT      JPEG · PNG · WebP
SIZE        Original · 3000 · 2048 · 1080 px
QUALITY     70 → 100  (auto-hidden for lossless PNG)
PRIVACY     Strip EXIF metadata  [ON / OFF]  (GPS is never exported)
```

- **Export Profiles:** save reusable combinations of format, size, quality, and EXIF preference — shared between single export and **Batch**.
- **EXIF privacy:** when Strip EXIF is off, only safe camera/lens/exposure tags are copied (orientation is already baked, GPS is always stripped). When on, exported images contain zero EXIF metadata.
- Exporting shows honest stage progress (**preparing → rendering → writing**) tied to real pipeline boundaries.

---

## The cube pipeline

A 3D LUT is a cube of colour: sample a coordinate, get the graded colour back. Flow ships **269 of them**.

```
luts.bin  7.57 MB  ·  269 cubes  ·  17³ = 4,913 entries each
```

Stored interleaved as `u16` RGB (`29,478` bytes per cube) with a `FLOWLUT1` header, loaded once into a direct `ByteBuffer` and sampled with **trilinear interpolation** for smooth gradients with zero per-frame allocation.

---

## Render pipeline

Twelve stages split into an expensive **Look Pass** and an instant **Finish Tail**, paired with an **AGSL GPU live preview** fast path on Android 13+:

<img src="docs/img/pipeline.svg" alt="Flow v1.9 render pipeline diagram" width="100%">

**Why this order.** Curves run after the colour matrix so they shape already-balanced tone. HSL runs after curves so saturation pushes don't twist chosen hues. Detail runs at the end of the Look pass so denoising cleans up before sharpening. Layers, analog grain, overlays, and EXIF/film frames run in the fast Finish tail so tweaking grain or borders never re-runs the full pipeline.

---

## Effects

Seventeen algorithmic filters — no static overlays:

<table>
<tr><td valign="top" width="50%">

**Ascii** — luminance to character ramp  
**Dither** — Floyd–Steinberg error diffusion  
**Bayer** — ordered 8×8 dithering  
**Halftone** — dot screen  
**Pixelate** — block averaging  
**Posterize** — quantised tone levels  
**CRT** — scanlines with phosphor falloff  
**Duotone** — 8 editorial two-tone palettes  
**Orton** — highlight bloom with subtle lift

</td><td valign="top" width="50%">

**Chroma** — per-channel RGB split  
**Halation** — warm red halo off highlights  
**Bloom** — threshold highlight glow  
**Noise** — colour film grain  
**Datamosh** — block displacement  
**Threshold** — hard luminance cut  
**Light Leak** — 5 warm 35mm film leaks  
**Tilt-Shift** — optical depth-of-field blur

</td></tr>
</table>

<img src="docs/img/effects-grid.png" alt="Effects grid" width="100%">

---

## Real-time strategy

- **Two-pass conflated pipeline:** expensive Look stages (`geometry → detail`) run on a conflated channel; Finish stages (`layers, vignette, analog grain, overlays, frames`) re-apply instantaneously without rebuilding the look.
- **AGSL GPU preview (Android 13+):** live slider drags apply an AGSL `RuntimeShader` `RenderEffect` for 60–120 fps feedback until the settled full-res CPU frame lands.
- **Race-free preview gate:** a monotonic render gate guarantees a fast-stage frame can never overwrite a settled full-resolution render.
- **Full-res crop preview:** when crop/straighten/perspective is active, geometry runs on `exportSrc` (`3000 px`) and downscales cleanly to the `1600–2048 px` editor canvas.

---

## Build & Tests

Requires JDK 21 and the Android SDK (`compileSdk 37`). **No API keys, no `google-services.json`, no `.env`.**

```bash
git clone https://github.com/jaivedpereira/flow.git
cd flow
./gradlew testDebugUnitTest assembleRelease
```

- **50 JVM unit tests** across 7 suites (`FlowEngineTest`, `V19EngineTest`, `LibraryV19Test`, `CreativeV19Test`, `ThumbSizingTest`, `EditorPreviewTest`, `LiquidGlassTest`).
- Release builds omit Google's encrypted `DependencyInfoBlock` (`dependenciesInfo { includeInApk = false }`) for clean FOSS store verification.
- NumPy reference validators live in `tools/validate_*.py`.

---

## Privacy

The app does not request the `INTERNET` permission. That is a hard boundary, not a
policy: there is no code path that could send anything anywhere, because the
permission is not in the manifest. See [PRIVACY.md](PRIVACY.md) for the full policy.

Imported photos are copied into the app's private storage. Originals in your gallery
are never modified, and GPS metadata is never exported.

---

## Tech

| | |
|---|---|
| Language | Kotlin 2.4 |
| UI | Jetpack Compose 1.12, Material 3, custom AGSL Liquid Glass |
| Build | Gradle 9.7, AGP 9.4 (`dependenciesInfo` disabled) |
| minSdk · targetSdk | 26 (Android 8.0) · 36 (Android 16) |
| Source | 61 Kotlin files, ~32,000 lines |
| Dependencies | AndroidX Core, Activity, Lifecycle, Compose, Material 3 (zero tracking/network SDKs) |
| Tests | 50 JVM unit tests + Python/NumPy pipeline validators |

---

## Contributing

Issues and pull requests are welcome. There is no CLA and no template to fill in.
Before sending a change to the render pipeline, run `./gradlew testDebugUnitTest` and the matching validator in `tools/`.

---

<div align="center">
<sub>

**GPL v3** · built by [jaivedpereira](https://github.com/jaivedpereira)

No account. No cloud. No subscription.

</sub>
</div>
