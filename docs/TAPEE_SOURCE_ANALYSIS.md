# Tapee 2.3.6 — source analysis for the independent EternalVHS rewrite

This document records behavior observed in the user-supplied APK after JADX 1.5.7 decompilation. It is an architectural reading, not a claim that decompiled Java is original source. JADX completed 14,347 classes and emitted 21,589 files, with 583 decompilation errors.

## 1. Application structure observed

| Original class | Observed responsibility |
|---|---|
| `com.owner.tapee.TapeeApp` | Application startup, shared app services, sensor capability check, cleanup, lifecycle registration, analytics and subscription SDK initialization |
| `MainActivity` | Main camera screen, camera lifecycle, capture/recording state, filter selection, zoom/focus/flash, overlays and import handoff |
| `SettingsActivity` | Programmatically builds grouped settings rows and camera/media preferences |
| `ImportMediaActivity` | Receives Android `ACTION_SEND` or data-URI shares and forwards media to the main activity after setup/permission checks |
| `SplashActivity` | Launcher/setup entry point |
| `OnboardingActivity` | First-run setup and tutorial flow |
| `Controls.*` | Custom camera controls: shutter, camera keys, mode switch, pills, rotated layouts and filter UI |
| `Widget.TapeeWidgetProvider` | Home-screen widget integration |

The main screen is declared in `res/layout/activity_main.xml`. It uses a `ConstraintLayout`, custom camera controls, a filter panel, an options panel, a render view, and alternate control layouts for portrait/window/landscape arrangements.

## 2. Camera and rendering pipeline

Observed facts:

- `MainActivity` owns a `cn.ezandroid.lib.ezfilter.core.environment.SurfaceFitView` named `render_view2`.
- The app uses Android Camera2 (`CameraManager`, `CameraDevice`, `CameraCaptureSession`, `CaptureRequest`) rather than CameraX.
- The camera session is assembled through an obfuscated helper (`se`) and a camera/render implementation (`af`).
- `MainActivity.S(CameraDevice)` selects a frame-rate range, passes the camera device, preview size, FPS range and output size into the session builder, obtains the camera implementation, and sets the render view to continuous mode (`setRenderMode(0)`).
- That setup also applies zoom, optional stabilization and autofocus preferences to the active camera implementation.
- The app requests filter-specific frame-rate ranges when a filter is selected. `MainActivity.l(int)` updates the selected filter, persists `last_filter`, consults the filter descriptor for its maximum frame rate, updates the active camera session when needed, then refreshes filter UI.
- `SurfaceFitView` is the only clearly named class recovered from the `ezfilter` package. The actual effect graph is represented mostly by obfuscated app/dependency classes and could not be cleanly recovered from the Java output alone.

Implication for EternalVHS: CameraX is a sensible independent camera/session layer, but it does not reproduce the original renderer by itself. We need an explicit GPU processing stage with one source texture and a chain of effects, shared by preview and recording outputs.

## 3. Original filter model observed

`defpackage.j20` is the central filter registry. Its static initializer creates 28 `f20` filter descriptors. The descriptors contain an identifier, display title, feature flags, optional shader/resource references and numeric effect parameters. They are registered in a linked map and parallel ID/title arrays.

Observed filter titles (for reference when designing equivalent *categories*, not copying the original implementation):

- R-Tape, G-Tape, B-Tape
- Free VHS, True VHS, Chewed
- Vision, Vision+, Night Vision
- Fisheye, Night Fisheye, Skate Cam
- Generation, Generation Loss, Lunar, Fresh Tape, Off Air, Skyline, Interlaced
- Datamosh, Mosh Tape
- Super 8, Projector
- MiniDV, DV 60i
- Composite, Trails, Bad Cable

The parameter vocabulary reveals the effect families the original renderer supports:

- Tape transport: vertical jitter, wobble, tracking lines, tracking drops, head-switch artifacts, tracking slip and track drift.
- Composite signal: chroma bleed, chroma delay/taps, coax chroma, saturation loss, dot crawl, luma/chroma noise and tint drift.
- Image response: peak/contrast, shadows-to-black, highlights-to-white, sharpness and aperture.
- Film/video formats: Super 8 light-leak/projector controls, MiniDV block/freeze/blue-channel controls, interlace and fisheye.
- Temporal effects: RGB echo/trails, datamosh-like persistence, particles and animated line patterns.

`f20` is not the renderer. It is a descriptor/configuration object. The shader/resource execution path is delegated to obfuscated classes and the filter environment.

## 4. Camera controls and modes observed

The original activity exposes or references:

- Photo/video mode switch and a shutter button with mode-dependent state.
- Front/back camera switching.
- Flash/torch control.
- Zoom in/out controls and touch focus indicator.
- Filter chooser and per-filter options panel.
- Aspect-ratio, frame-rate and resolution quick controls.
- Recording indicator/recording limit UI.
- Import/gallery entry point.
- Orientation-aware control placement and alternate portrait/window layouts.

The `MainActivity` persists the last filter and other camera preferences. It also keeps the chosen date-stamp configuration and shake strength.

## 5. Settings observed

`SettingsActivity` builds these groups and settings:

### Camera & Video
- Resolution (`high_resolution`)
- Camera framerate (`camera_framerate` is read in the camera/filter logic)
- Aspect ratio (`aspect_ratio`)
- Auto orientation (`auto_orientation`)
- Autofocus (`camera_autofocus`, only shown when camera hardware supports it)
- Stabilization (`camera_stabilization`, only shown when supported)

### Imported Media
- Imported media aspect ratio (`imported_media_aspect`)

### On-screen display
- App logo/watermark toggle (`toggle_watermark`)
- Vintage date toggle (`change_year`)
- Custom date enable/full setting (`custom_date_full`) and stored date (`custom_date`)

### Filters
- Shake to intensify (`shake_amount`)

Community, privacy, terms, social links, app version and ad privacy controls are also present in the original settings screen. EternalVHS will not copy third-party tracking, monetization or social funnel behavior.

## 6. Import and output behavior

`ImportMediaActivity` accepts Android share intents (`ACTION_SEND`) and direct data URIs. It reads the shared stream or first ClipData item, checks setup and permissions, then forwards the URI and MIME type to `MainActivity` with an internal import action.

The original app has a dedicated import activity and imported-media aspect preference. The current EternalVHS foundation does not yet implement this workflow.

## 7. What we will reproduce independently

We will reproduce user-facing capabilities and the broad visual/effect categories, not Tapee's code, obfuscated implementation, package identity, paywall logic, analytics, licensing or SDK wiring.

Proposed EternalVHS layers:

1. **Camera domain** — CameraX lifecycle, camera selection, focus, zoom, flash, photo/video mode, supported quality/FPS discovery.
2. **Effect model** — typed Kotlin data classes for analog signal, tape transport, film response, lens and temporal effects.
3. **GPU renderer** — OpenGL ES 2.0-compatible shader passes; LUT sampling plus independently authored signal/noise/distortion shaders.
4. **Output graph** — same effect configuration feeds preview and encoded video; still images and imported media use the same effect definitions in an offline render path.
5. **Media library** — MediaStore import/export and user-controlled save locations.
6. **Settings** — DataStore-backed preferences, only for features EternalVHS actually supports.
7. **UI** — independent controls and responsive layouts, inspired by the functional layout but not copied pixel-for-pixel.

## 8. Important caveats

- JADX output is lossy: 583 methods/classes failed decompilation, and names in `defpackage` are obfuscated.
- The original filter implementation cannot be translated mechanically from the recovered Java.
- The LUT PNGs came from the supplied APK. Their redistribution rights are not established by the APK itself. They should remain a local development reference until the user confirms permission to redistribute them; the public open-source build should use original/generated LUTs or assets with a clear license.
- Filter names and parameter names are evidence about feature categories, not a specification of exact pixel output. Exact visual matching requires controlled reference frames and iterative shader tuning.
