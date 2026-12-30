# phosLit ⇄ reelLit — Shared Architecture & Parity Agreement

> **Status:** Authoritative engineering contract.
> **Scope:** Defines every invariant that must remain in lock-step between the two
> sibling apps, and every axis where they are intentionally allowed to diverge.
> **Rule of precedence:** When code and this document disagree, either fix the code
> or amend this document in the same PR — never let them drift silently.

| App | Package | Role | Output |
|-----|---------|------|--------|
| **phosLit** | `com.phoslit.app` | Still / photo camera | `.dng` negative + graded `.jpg` print |
| **reelLit** | `com.reellits.app` | Cinema video camera | `.mp4` (H.264/HEVC + AAC) |

Both apps share one visual language, one grading pipeline core, one preset file
format, and one update/CI mechanism. Everything below is the frozen contract.

---

## 1. Project Identity & Shared Tech Stack

### 1.1 Sibling, never merged
- Two **separate `applicationId`s** — `com.phoslit.app` and `com.reellits.app` —
  so both install **side-by-side** on the Samsung Galaxy S24 Ultra and any other
  Android device without collision.
- Each owns its own `FileProvider` authority
  (`${applicationId}.fileprovider`), its own `DCIM/<app>/` + `Documents/<app>/`
  media directories, and its own rolling GitHub `latest` release.

### 1.2 Required toolchain (both repos)

| Setting | Value |
|---------|-------|
| Language | 100% Kotlin |
| JVM target | `VERSION_17` |
| Android Gradle Plugin | `8.7+` |
| Kotlin plugin | `2.0+` |
| `compileSdk` | `35` |
| `minSdk` | `31` |
| `targetSdk` | `35` |
| `viewBinding` | `true` |
| `buildConfig` | `true` |

### 1.3 Zero-Bloat dependency policy
Only these external layers are permitted:
- **AndroidX** (core, appcompat, activity, constraintlayout, recyclerview, viewpager2)
- **Material Components** (Slider, etc.)
- **Kotlin Coroutines**

Explicitly **banned:** third-party networking (OkHttp/Retrofit), JSON (Gson/Moshi),
image (Glide/Coil), and video (FFmpeg/ExoPlayer) libraries. Use `HttpURLConnection`,
`org.json`, framework `MediaStore`/`MediaCodec`/`BitmapFactory` directly.

### 1.4 Core seam architecture (`:look-core`, future Rust/Vulkan swapability)
The shared pure-Kotlin/JVM module **`:look-core`** (`com.filmlit.core`) holds the
platform-agnostic contracts that both `:phosLit` and `:reelLit` depend on. These
seams guarantee compile-time parity and allow a future Rust/Vulkan backend to drop
in without touching UI or camera logic:

- `CanonicalLook` — canonical `schemaVersion: 3` immutable grading state with
  `sanitized()`, `deepCopy()`, and v1/v2 unit-normalization helpers.
- `ColorWheelGrade` / `HslBand` / `HslBandGrade` — 4-zone color grading wheels
  (`hueDeg`, `sat`, `lum`) and 8-band HSL mixer.
- `MotionParams` — typed `reelLit` motion block + lossless raw JSON passthrough.
- `ToneCurveMath` — single Fritsch-Carlson monotone-cubic evaluator & 256×1 baker.
- `CubeLut` / `LutParser` — 3D LUT container and Adobe `.cube` parser/writer.
- `BuiltInFilmLuts` — unified 16-stock 33³ procedural stock catalog.
- `FilmlitArchive` — `.filmlit` v3 ZIP reader/writer + v1/v2/v3/JSON migrator.

> **Rule:** `:look-core` and app `core/` packages must never import `android.*`,
> `javax.microedition.*`, `android.opengl.*`, `android.hardware.camera2.*`, or any
> app-specific UI type. They are pure Kotlin data + math.

---

## 2. Visual & Design System Parity

The exact shared tokens below live in `res/values/colors.xml` (phosLit names are
prefixed `phos_`; reelLit mirrors them as `reel_`). **Both apps must use identical
hex values.**

### 2.1 Color tokens

| Token | Hex | Usage |
|-------|-----|-------|
| Canvas / background | `#000000` | True-black OLED; borderless framing hides the punch-hole |
| Surface (primary) | `#1C1C1E` | Cards, capsules, editor sheet |
| Surface (elevated / inputs) | `#2C2C2E` | Editable numeric pills, raised controls |
| Pill background | `#CC1C1C1E` | Translucent frosted-dark capsule fill (80% alpha) |
| Hairline border (strong) | `#26FFFFFF` | `1dp` card/pill outline (15% white) |
| Hairline border (subtle) | `#1AFFFFFF` | Divider hairlines (10% white) |
| Accent — warm amber | `#FF9F0A` | The single signal color: active states, thumbs, halos |
| Accent dim | `#33FF9F0A` | Amber glow halo |
| Text primary | `#FFFFFF` | Titles, values |
| Text label | `#D1D1D6` | Section labels |
| Text secondary | `#A1A1A6` | Sub-labels |
| Text muted | `#636366` | Disabled / hints |
| Shutter inner | `#F5F5F7` | Still shutter core fill |
| **reelLit only** | crimson record ring | `#FF3B30`-family record control |

### 2.2 Shape & corner radii
- **Cards & inline editor sheets:** `12dp–16dp`.
- **Pills / badges / mode toggles / lens selectors:** fully rounded — `999dp`
  (or a radius ≥ half the height) so short capsules read as pills.
- **Hairlines:** exactly `1dp`.

### 2.3 Typography — tabular numerals
Every numeric readout that can change width (ISO, shutter, timer, editable slider
values, `MM:SS` record time) must set:

```kotlin
paint.fontFeatureSettings = "tnum"
```

…so digits occupy fixed advance width and **never jitter horizontally** as values
animate. Non-numeric labels use the default proportional figures.

### 2.4 Ergonomics & haptics
- **Thumb zone:** every interactive control lives in the **lower ~35%** of the
  screen; the viewfinder owns the upper canvas untouched.
- **Touch targets:** `>= 44dp` on all tap-reachable elements.
- **Haptics:** `HapticFeedbackConstants.CLOCK_TICK` on toggles, resets, and
  capture/record triggers.

---

## 3. UI-UX & Interaction Parity

Shared spatial layout and state machine. Both apps read identically; only the
content of each region differs by medium.

### 3.1 Top telemetry bar (single uncluttered row)
- **Left — mode/format pill:**
  - phosLit: `RAW + FILM` / `FILM JPG` / `RAW ONLY` (`CaptureMode` cycle).
  - reelLit: `24/30/60 FPS`, `1080P/4K`, `180°` shutter-lock indicator,
    `ZEBRA`, and a `MM:SS` record timer.
- **Center — live tabular readout:** current ISO / shutter (tnum, §2.3).
- **Right — compact capsules:** `+LUT` and the **GitHub Updater** badge.

### 3.2 Live viewfinder & 4-page preview carousel
- Unobstructed live preview that **never dims while editing**.
- In `PRESET_EDITOR`, the top region switches to a **capped-height `ViewPager2`
  carousel**:
  - **Page 0 = `LIVE`** (the real GLSurfaceView, stable/non-recycled via
    `getItemViewType = position`, `offscreenPageLimit = 3`).
  - **Pages 1–3 = graded `res/raw/` reference scenes** (`SCENE 1..3`).
  - `<` / `>` chevrons + a **4-dot pagination pill**.
- Missing scene files degrade gracefully: the page stays and shows a
  `Drop preview_scene_N.jpg into res/raw/` placeholder (never crashes).

### 3.3 Before/After comparison
- **Press-and-hold `ORIGINAL`** bypass of all grading.
- **Toggleable split-screen wipe** driven by `uCompareSplitX`
  (`-1f` = disabled sentinel). **Strictly viewfinder/LIVE-only** — the baker and
  encoder passes hardcode `-1f` so it never bakes into an artifact.

### 3.4 Floating lens switcher
- Centered translucent pill **above the bottom dock**.
- phosLit: physical S24 Ultra lenses `0.6x`, `1x`, `3x`, `5x`.
- reelLit: same control, adapted to its active recording lens set.
- Runtime device/capability detection; on non-Samsung devices, fall back to
  `CONTROL_ZOOM_RATIO` adaptation rather than assuming fixed physical focal lengths.

### 3.5 Unified 2-state bottom dock (`CAMERA` ⇄ `PRESET_EDITOR`)

**`CAMERA` state**
- Horizontal `RecyclerView` preset carousel — custom `iconKey` glyphs inside
  `accentHex`-tinted rings.
- Centered tactile shutter (phosLit) / record ring (reelLit), flanked by
  `+LUT` (one side) and `EDIT` (other side).
- **Tap an inactive preset → select it. Tap the active preset → open the editor.**

**`PRESET_EDITOR` state**
- Capped-height inline sheet (`NestedScrollView`, **~240dp–280dp**).
- **Pinned header:** tappable icon badge, inline editable preset name (`EditText`),
  Undo / Redo, **Reset Tab** (long-press = **Reset All**), Export / Import, **`DONE`**.
- System Back is intercepted through **`OnBackPressedDispatcher`** (editor closes
  first, then the activity) — the editor is a dock state, not a separate activity.
- `android:windowSoftInputMode="adjustResize"` so the inline name field never hides
  behind the keyboard.

### 3.6 Modern parameter rows (`item_param_row.xml`)
- `16dp–20dp` vertical spacing inside `#1C1C1E` cards.
- **Tap the label → reset that parameter** to its neutral default.
- Right-aligned **editable numeric pill**: `EditText` on `#2C2C2E`, `tnum`,
  clamps to range on Done/focus-loss, with **no recursive listenter loops**.
- Track: thin **`3dp–4dp`** amber active track.
- Thumb: **`14dp–16dp`** white.
- Material `Slider`: `app:labelBehavior="gone"`.

### 3.7 Custom dark-glass views (zero-dependency)
- **`ToneCurveView`** — monotone-cubic curve editor with `LUMA | R | G | B` tabs.
- **`LiveHistogramView`** — RGB + luma histogram, with clipping indicators that
  are **viewfinder-only**.
- Both reuse preallocated `RectF`/`Path` scratch objects (no allocations inside
  `onDraw`).

### 3.8 Viewfinder-only overlays rule
Clipping warnings, zebras, aspect guides, and the `ORIGINAL` bypass **must always
evaluate to `0.0` / be absent on export & encoder passes.** They are framing aids,
never baked pixels.

---

## 4. Feature & Grading Pipeline Parity

### 4.1 Shared single-source GLES 3.0 shader pipeline
Both apps drive the **same** composite math from the **same** constants. There is
**one** source of truth for each shader stage; a change here is automatically a
change to both apps' output look.

**Non-negotiable invariants**
- Every GLSL uniform is bound with **identical values** in **both** `LutRenderer`
  (viewfinder) and `OffscreenFilmBaker` (phosLit still export) — and reelLit's
  encoder path. Verified by `FilmPipelineAuditTest`.
- A single LUT funnel: **`pushLutToViewfinder()`** is the *only* route that installs
  a LUT into the live viewfinder.
- Shaders are `#version 300 es` with `sampler2D` / `sampler3D`; the baker must carry
  **zero** `GL_OES_EGL_image_external_essl3` / `samplerExternalOES` leftovers.
- Blur FBOs run at **1/4 resolution** (Gaussian, Passes 1–3, **skipped when the
  corresponding look is neutral**). Glow/halation reference short edge is pinned to
  **360 px** (`GLOW_REFERENCE_SHORT_EDGE`).
- Rotation is applied as a **GPU `uTexMatrix`** transform only; output FBO dimensions
  **swap for 90/270**. Never CPU-rotate a full-res bitmap.

**Composite order (Pass 4) — locked identically in both apps:**

1. **UV & Optics (Pre-Grade):**
   - *(reelLit only)* Motion UV warp (`gateWeave`, `imperfectionShake`, `rollingShake`, `frameOffsetJitter`, `frameLineSlip`).
   - Edge `chromaAberration` + `lensSoftness` radially modulated by `cornerSoftness`.
   - *(reelLit only)* Pre-grade bilateral YCbCr chroma denoise.
   - Luma-only 5-tap unsharp `sharpen` (noise-cored via `smoothstep(0.010, 0.035, abs(lapL))`).
2. **Light, White Balance & Push/Pull:**
   - `pushPull` coupled chemistry (exposure/midtone slope shift + shoulder tightening).
   - `exposureEv`, `warmth`, `tint`, `brightness`, `contrast`, `whites`, `blacks`,
     `shadows`, `highlights`, `dehaze`, `clarity` (1/4-res detail), `blackFloor`
     (toe-only lift below ~0.30 luma), `highlightRolloff` (filmic soft-knee shoulder).
3. **Tone Curve:** 256×1 RGBA monotone-cubic ramp (`luma`, `red`, `green`, `blue`),
   sampled at texel centers `(v * 255.0 + 0.5) / 256.0`.
4. **Optical Glow:** `halation` (gated by `halationContrast`) + `bloom`.
5. **3D LUT:** `GL_TEXTURE_3D` / `GL_RGB16F` (17³ / 33³ / 65³ `.cube`) **or** the
   unified procedural 33³ stocks (§4.2), blended by `lut.intensity`.
6. **Post-LUT Color, Calibration & 4-Zone Color Grading:**
   - Subtractive CMY `colorDensity`, skin-safe `vibrance`, global `saturation`.
   - **RGB Calibration** (`calibRed/Green/Blue` Hue & Sat — guarded by `uHasCalib`).
   - **8-Band HSL Mixer** (`RED`→`MAGENTA`: hue/sat/lum — guarded by `uHasHsl`).
   - **4-Zone Color Grading** (`Shadows`, `Midtones`, `Highlights`, `Global` —
     guarded by `uHasGrading`):
     - `balL = clamp(L + balance * 0.35, 0.0, 1.0)`
     - `spread = mix(0.15, 0.55, blending)`
     - `shMask = 1.0 - smoothstep(0.0, 0.5 + spread * 0.4, balL)`
     - `hiMask = smoothstep(0.5 - spread * 0.4, 1.0, balL)`
     - `midMask = clamp(1.0 - shMask - hiMask, 0.0, 1.0)`
     - Chroma tint: `ΔC_z = (hsvToRgb(H_z / 360, 1.0, 0.5) - 0.5) * S_z * M_z * k_z`
       (`k_sh = k_hi = 0.35`, `k_mid = k_global = 0.25`, `M_global = 1.0`).
     - Per-wheel luminance: `ΔY_z = Y_z * M_z * 0.20` (exact `0.0` when `Y_z = 0`).
7. **Film Finish:** `grain`, `grainSize`, `grainSoftness`, `grainClump` (shadow-weighted),
   `grainColor` (3-layer CMY dye cloud), `colorGrain` (legacy RGB C-41 speckle),
   matte `fade`, `paperDmaxTint` (toe-only below `0.35` luma), `lightLeak`, radial
   `vignette`, and *(reelLit only)* temporal `flicker` + `aspectGate` mask.

> **4K Performance Guard Rule (Mandatory for `reelLit`):** Every newly adopted
> film-physics block (`pushPull`, `blackFloor`, `paperDmaxTint`, `grainClump`,
> `cornerSoftness`, `halationContrast`) and the grading/calibration/HSL blocks
> **must** sit behind `if (abs(uParam) > 0.001)` or a precomputed float guard
> (`uHasGrading`, `uHasCalib`, `uHasHsl`). The 3-level isotropic linear-light
> glow pyramid (`L0 360×640 → L1 180×320 → L2 90×160`) is strictly skipped when
> `halation <= 0.001 && bloom <= 0.001`.
>
> **Unit-to-Shader Gain Lock:** Canonical `contrast` (`-1..1`) maps 1:1 to
> slope offset (`phosLit: 1.0 + contrast`, `reelLit: 1.0 + uContrast`); canonical
> `grain` (`0..1`) maps 1:1 to optical amplitude (clamped `0..0.4` in `phosLit`).
> `reelLit`'s `denoiseChromaPreGrade` and `clarity` noise-coring (`smoothstep(0.010, 0.035, abs(detailLuma))`)
> are documented video-only exceptions that remain exact identity on flat synthetic patches.
>
> **Automated Parity Tolerances (`CrossAppShaderParityTest`):**
> - 1D Color/Tone matrix (12 ColorChecker patches + 256-step gray ramp): `<= 0.005` per-channel max delta (`<= 1e-4` neutral).
> - 2D Spatial Glow pyramid (halation + bloom, H/V isotropy, `+1.0 EV`, sky suppression): `<= 0.025` delta, H/V spread ratio `0.90..1.10`.
> - Grain RMS variance parity (dark `0.15`, mid `0.50`, bright `0.85`): calibrated via `fineRmsGain = 1.312` on crisp monochrome grain.
> - Shared 33³ built-in LUT tables: bit-exact (`0.0f` max delta via `:look-core`).

### 4.2 Shared built-in procedural stocks (no brand/film trademarks)
Generated purely in code in `:look-core` as 33³ `CubeLut`s — identical 16-stock
catalog in both apps:

`raw_clean` · `8mm_home_reel` · `matinee_35` · `tungsten_800` · `shoebox_94` ·
`instant_matte` · `sunlit_400` · `jade_transit` · `neon_fluor` · `cobalt_98` ·
`overpass_bleach` · `rust_coast` · `seaside_air` · `lobby_pastel` · `yellow_train` ·
`velvet_parlor`

### 4.3 Parity matrix — core (shared) vs. app-specific

| Capability | phosLit | reelLit | Shared contract? |
|------------|:-------:|:-------:|------------------|
| GLES 3.0 composite chain (§4.1) | ✅ | ✅ | **Yes — identical** |
| `LookParams` / stock LUTs (§4.2) | ✅ | ✅ | **Yes — identical** |
| Single LUT funnel | ✅ | ✅ | Yes |
| Viewfinder split wipe | ✅ | ✅ | Yes (viewfinder-only) |
| Tone curve / histogram views | ✅ | ✅ | Yes |
| Design tokens (§2) | ✅ | ✅ | **Yes — identical hex** |
| `.phoslit` import/export (§5) | ✅ | ✅ | **Yes — same schema** |
| GitHubUpdater / CI (§6) | ✅ | ✅ | **Yes — same file** |
| **Capture surfaces** | 3-surface 4:3 `Preview + RAW_SENSOR + JPEG` | 16:9 `TEMPLATE_RECORD` stream (no `RAW_SENSOR`) | No — medium-specific |
| **Artifact producer** | `OffscreenFilmBaker` (headless EGL14 Pbuffer, 360px blur edge) | Dual-surface shared-context EGL14 → `MediaCodec` | No |
| **Output** | `DngCreator` `.dng` + `.jpg` | `MediaCodec` (H.264/HEVC) + `AudioRecord` (AAC) + `MediaMuxer` → `.mp4` | No |
| **Mode** | `CaptureMode` (RAW + FILM / FILM JPG / RAW ONLY) | `24/30/60 FPS` + `180°` shutter lock (`1/48`, `1/60`, `1/120`) | No |
| **Extra tab** | Reference Photo Studier | **Motion** tab (§4.4) | No |

### 4.4 phosLit-only (stills)
- 3-surface 4:3 still capture.
- `OffscreenFilmBaker` headless export baking the JPEG through the identical chain.
- `DngCreator` writes the `.dng` negative + a `.jpg` print.
- `CaptureMode` cycle.
- Optional **Reference Photo Studier**.

### 4.5 reelLit-only (motion)
- Lightweight **16:9 `TEMPLATE_RECORD`** stream — **no `RAW_SENSOR` surface**.
- Dual-surface **shared-context** EGL14 pipeline feeding `MediaCodec`.
- `24/30/60 FPS` validation; **`180°` shutter lock** (`1/48s`, `1/60s`, `1/120s`).
- **6th `Motion` tab** — all viewfinder-only (never encoded into the `.mp4`):
  - `gateWeave`, `imperfectionShake`, `rollingShake`, `flicker`
  - `aspectGate`: `16:9` · `1.85:1` · `2.39:1` · `4:3`

---

## 5. Interoperability & `.filmlit` Universal Preset Format (`schemaVersion: 3`)

Defined by `:look-core`'s `FilmlitArchive.kt`. **Byte-for-byte compatible across both apps.**

### 5.1 Container
A plain **ZIP archive** (`java.util.zip` only, zero third-party deps) using the
canonical **`.filmlit`** extension. Both apps seamlessly import `.filmlit`, legacy
`.phoslit` (v1/v2), and bare `.json` files (detected by ZIP magic bytes `0x50 0x4B`).

| Entry | Required | Description |
|-------|----------|-------------|
| `preset.json` (UTF-8) | **Yes** | Canonical `schemaVersion: 3` preset JSON (≤ **256 KB**) |
| `lut.cube` | Optional | Bundled for custom `.cube` LUTs **and** for any non-catalog experimental built-in stock (baked at 33³ alongside `builtinId`); omitted for frozen shared catalog stocks (§4.2) (≤ **16 MB**) |

### 5.2 `preset.json` canonical schema (`schemaVersion = 3`)

```jsonc
{
  "schemaVersion": 3,
  "app": "phosLit",                 // or "reelLit"
  "name": "Dusk 800",
  "iconKey": "film",
  "accentHex": "#FF9F0A",
  "lut": {
    "builtinId": "shoebox_94",      // null | shared catalog key
    "fileName": null,               // null | sanitized custom .cube filename
    "intensity": 1.0                // 0.0..1.0
  },
  "light": {
    "exposureEv": 0.0,              // -2.0..2.0
    "brightness": 0.0,              // -1.0..1.0 (v1: brightness * 2.0)
    "contrast": 0.0,                // -1.0..1.0 (v1: (contrast - 1.0) * 2.0)
    "highlights": 0.0,              // -1.0..1.0
    "shadows": 0.0,                 // -1.0..1.0
    "whites": 0.0,                  // -1.0..1.0
    "blacks": 0.0,                  // -1.0..1.0
    "blackFloor": 0.0,              // 0.0..1.0
    "clarity": 0.0,                 // -1.0..1.0
    "dehaze": 0.0,                  // -1.0..1.0
    "highlightRolloff": 0.0         // 0.0..1.0
  },
  "whiteBalance": { "warmth": 0.0, "tint": 0.0 },
  "curves": {
    "luma": [0, 0, 1, 1],
    "red": [0, 0, 1, 1],
    "green": [0, 0, 1, 1],
    "blue": [0, 0, 1, 1]
  },
  "color": {
    "vibrance": 0.0,                // -1.0..1.0
    "saturation": 0.0,              // -1.0..1.0 (v1: saturation - 1.0)
    "colorDensity": 0.0,            // 0.0..1.0
    "hsl": [ { "h": 0, "s": 0, "l": 0 } /* x8 RED..MAGENTA */ ]
  },
  "grading": {
    "shadows":    { "hueDeg": 0.0, "sat": 0.0, "lum": 0.0 },
    "midtones":   { "hueDeg": 0.0, "sat": 0.0, "lum": 0.0 },
    "highlights": { "hueDeg": 0.0, "sat": 0.0, "lum": 0.0 },
    "global":     { "hueDeg": 0.0, "sat": 0.0, "lum": 0.0 },
    "blending": 0.5,                // 0.0..1.0
    "balance": 0.0                  // -1.0..1.0
  },
  "calibration": {
    "redHue": 0.0, "redSat": 0.0,
    "greenHue": 0.0, "greenSat": 0.0,
    "blueHue": 0.0, "blueSat": 0.0
  },
  "optics": {
    "sharpen": 0.0, "lensSoftness": 0.0, "cornerSoftness": 0.0,
    "chromaAberration": 0.0, "halation": 0.0, "halationContrast": 0.0, "bloom": 0.0
  },
  "film": {
    "grain": 0.0,                   // 0.0..1.0 (v1: (grain / 0.4).coerceIn(0, 1))
    "grainSize": 0.25,              // 0.0..1.0 (v1: ((grainSize - 0.5) / 2.0).coerceIn(0, 1))
    "grainSoftness": 0.0, "grainClump": 0.0,
    "grainColor": 0.0,              // 3-layer CMY dye cloud
    "colorGrain": 0.0,              // legacy RGB C-41 speckle
    "fade": 0.0, "paperDmaxTint": 0.0,
    "lightLeak": 0.0, "vignette": 0.0,
    "pushPull": 0.0                 // -2.0..2.0
  },
  // Optional: reelLit reads/writes natively; phosLit preserves verbatim via extraMotionJson
  "motion": { "gateWeave": 0.0, "imperfectionShake": 0.0, "rollingShake": 0.0, "flicker": 0.0, "aspectGate": "FULL_16_9" }
}
```

### 5.3 Forward/backward compatibility & migration rules
1. **Both apps import `.filmlit`, legacy `.phoslit` (v1/v2), and bare `.json`.**
   Archives are detected by ZIP magic bytes `0x50 0x4B`; otherwise parsed as UTF-8 JSON.
2. **Legacy unit normalization happens once at the contract boundary (`FilmlitArchive`):**
   - `phosLit` v1 → v3: `brightness * 2.0`, `(contrast - 1.0) * 2.0`,
     `saturation - 1.0`, `(grain / 0.4).coerceIn(0, 1)`,
     `((grainSize - 0.5) / 2.0).coerceIn(0, 1)`, zip `hslHue/Sat/Lum`, map
     `splitShadow*`/`splitHighlight*`, flat curves.
   - `reelLit` v2 → v3: direct range mapping, flatten `{x,y}` curves, map
     `hslBands[i]`, default new physics fields to `0.0`.
3. **Lossless `motion` passthrough:** `phosLit` stores any imported `motion` JSON
   verbatim in `extraMotionJson` and re-emits it untouched on `.filmlit` export.
4. **Every float is sanitized** with `nanOr(neutral).coerceIn(min, max)` before
   hitting the GPU or disk.

### 5.4 Security & hygiene (mandatory)
- **Strict allowlist:** only `preset.json` and `lut.cube` entries are read; anything
  else is ignored.
- **Path-traversal rejection** happens **before any disk write** — reject any entry
  containing `..`, `/`, or `\`.
- **Size caps:** `preset.json` ≤ **256 KB**; embedded `lut.cube` ≤ **16 MB**.
- **Collision-safe sanitized `.cube` names** written into `filesDir/luts/`
  (`imported_<timestamp>_<sanitized>.cube`).
- **Fresh `UUID` on every import** — an imported preset never overwrites an existing one.

---

## 6. Cross-App Functions & Ecosystem Workflows

### 6.1 "Open With" & direct handoff
Both apps register `ACTION_VIEW` intent filters for **both** `.filmlit` and legacy
`.phoslit`. A preset exported from phosLit opens directly in reelLit (and vice-versa)
via the Android Share Sheet or Files. `pathPattern` and `mimeType` attributes must
live on the **same `<data>` element** (splitting them into separate tags unions the
attributes and hijacks unrelated files).

### 6.2 Unified media & sidecar convention
- **Atomic `IS_PENDING` MediaStore writes** (`1` → publish → `0`) into
  `DCIM/phosLit/` and `DCIM/reelLit/`. On any failure the row is **deleted in the
  `catch`** so no 0-byte Gallery entries leak.
- Paired **`.json` recipe sidecars** in `Documents/phosLit/` and `Documents/reelLit/`,
  using the **same parameter keys** as the `.phoslit` `preset.json` (§5.2).
- A sidecar failure must **never** fail an already-published artifact.

### 6.3 Shared CI/CD & self-updater
Both repos use the **exact same** `GitHubUpdater.kt`:
- **Private-repo `302` redirect-safe:** never forward the `Authorization` header to
  `objects.githubusercontent.com` (strip it on cross-host redirect).
- Clean handling of offline / `404` / rate-limit; guard install intents when
  `canRequestPackageInstalls()` is `false`.
- Same `FileProvider` authority pattern: **`${applicationId}.fileprovider`**.
- Unified monorepo CI in `.github/workflows/build-phoslit.yml` and
  `.github/workflows/build-reellit.yml` (path-filtered): each `main` push
  publishes rolling pre-releases on separate tags (`phosLit-latest` with
  `phosLit-latest.apk` + `version.json`, and `reelLit-latest` with
  `reelLits-latest.apk`) using per-app signing secrets (`PHOSLIT_KEYSTORE_*` /
  `REELLIT_KEYSTORE_*`) so both apps OTA-upgrade independently in-place.

---

## 7. Governance & Drift-Prevention Checklist

Run this whenever you change **shaders**, **`LookParams`/`CinemaLookParams`**,
**`item_param_row.xml`**, or **`PresetArchive.kt`** in **either** repo.

- [ ] **Uniform parity:** every GLSL uniform literal in `LutRenderer` has an
      **identical** counterpart in `OffscreenFilmBaker` **and** reelLit's encoder.
      Re-audit the uniform regex against both files; `FilmPipelineAuditTest` is green.
- [ ] **Pass order intact:** §4.1 Passes 1–7 order is unchanged in both apps.
- [ ] **Shader cleanliness:** still `#version 300 es`; no
      `GL_OES_EGL_image_external` in the baker/encoder; every shader logs
      `glGetShaderInfoLog`, every program `glGetProgramInfoLog`, every FBO
      `glCheckFramebufferStatus`.
- [ ] **Neutral passthrough:** an all-zero/`LookParams()` render is **bit-identical**
      to a straight passthrough (no hidden offsets); identity LUT reproduces input.
- [ ] **Viewfinder-only gate:** split wipe (`uCompareSplitX`), zebras, clipping,
      aspect guides, Motion tab, and `ORIGINAL` bypass are **all `0.0`/absent** on
      export & encoder passes. `splitWipeIsViewfinderOnly` audit stays green.
- [ ] **New LookParams field →** added to `preset.json` writer **and** defensive
      reader with a neutral default; `schemaVersion` bumped only if the change is
      breaking; both apps still round-trip the previous version.
- [ ] **Design token →** identical hex/radius values mirrored into the other app's
      `colors.xml`/dimens; `tnum` applied to any new numeric readout.
- [ ] **`item_param_row.xml` →** spacing 16–20dp, 3–4dp amber track, 14–16dp thumb,
      `labelBehavior="gone"`, editable pill clamps without recursive loops — mirrored
      in both apps.
- [ ] **`PresetArchive.kt` →** allowlist + traversal-before-write + size caps +
      fresh UUID + collision-safe names all still enforced; JVM tests
      (`PresetArchiveTest`) pass in both repos.
- [ ] **MediaStore →** `IS_PENDING 1→0` + delete-row-in-catch preserved.
- [ ] **Updater →** `Authorization` never crosses a redirect host; install intent
      guarded; `GitHubUpdater.kt` byte-identical (or diff reviewed and synced).
- [ ] **Build:** `./gradlew clean testDebugUnitTest assembleDebug assembleRelease lint`
      → **0 errors**; no new unused resources/imports; APK sizes sanity-checked.
- [ ] **No brand/film names** introduced into UI copy or default preset display names.
- [ ] **`.dng` files are never modified** after publication by any post-process.

---

*End of agreement. Amending any invariant above requires a matching PR in both
`phosLit` and `reelLit` in the same change window, plus a note in this file's
revision history.*
