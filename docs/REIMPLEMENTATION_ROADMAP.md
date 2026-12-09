# EternalVHS independent reimplementation roadmap

## Milestone 0 — Source comprehension
- [x] Inventory APK package, SDK levels, classes and decompilation limitations.
- [x] Identify app-level activities and camera entry points.
- [x] Identify Camera2 + `SurfaceFitView` rendering boundary.
- [x] Identify the 28-entry filter registry and broad effect parameter families.
- [x] Identify camera, imported-media, OSD and filter settings.
- [ ] Verify original behavior with runtime captures and device tests.

## Milestone 1 — Independent effect model
- [x] Create renderer-neutral Kotlin effect types.
- [x] Separate color, tape, signal, film, lens and temporal parameters.
- [x] Define ten original EternalVHS preset compositions.
- [ ] Add parameter editor UI and per-preset user customization.

## Milestone 2 — GPU camera pipeline
- [x] Add an EGL/OpenGL ES 2.0 `SurfaceProcessor` implementation.
- [x] Import CameraX camera frames through an external OES texture.
- [x] Add shader operations for color response and a first group of analog artifacts.
- [x] Configure a CameraX `CameraEffect` for preview, video and still-image outputs.
- [ ] Compile and verify API compatibility with CameraX 1.6.2.
- [ ] Verify orientation, mirroring, crop, rotation and surface lifecycle on real devices.
- [x] Add user-provided `.cube` LUT parsing and application to still images, imported video and the live camera GLES2 pipeline.

## Milestone 3 — Recording and still capture parity
- [x] Route CameraX video capture through the same configured camera effect.
- [x] Route CameraX still capture through the same configured camera effect.
- [ ] Verify the resulting MP4/JPEG files contain the selected effect on device.
- [ ] Verify audio/video synchronization, dropped-frame behavior and lifecycle recovery.
- [ ] Add recording pause/resume, quality selection and metadata/date stamp controls.

## Milestone 4 — Imported media
- [x] Import still images through Android content picker with sampled decoding.
- [x] Preview imported photos with the selected effect stack.
- [x] Export processed still images locally.
- [x] Import videos through Android content picker and preview them in Media3 ExoPlayer.
- [x] Trim imported clips and export MP4 with Media3 Transformer.
- [x] Apply user LUT, color/HSL controls and overlay metadata to imported video.
- [ ] Add progress UI, cancellation, share intents and storage-space handling.

## Milestone 5 — Camera/settings parity
- [x] Front/back camera selection.
- [x] Tap-to-focus and pinch-to-zoom.
- [x] HD recording quality fallback.
- [x] Persist selected preset, scanline setting and lens-facing choice.
- [x] Add flash toggle and SD/HD/FHD video-quality selection.
- [ ] Add frame-rate, aspect-ratio, stabilization and advanced orientation options.
- [x] Add date stamp and watermark controls for imported media.
- [x] Burn date stamp and watermark into live camera outputs in the shared GPU shader (device validation pending).
- [ ] Add shake-to-intensify, stabilization and a full settings screen.
- [ ] Migrate preferences to DataStore.

## Milestone 6 — Quality and release
- [x] Remove APK-derived LUT assets whose redistribution rights are unknown.
- [x] Add a hosted debug-build workflow.
- [ ] Build successfully in CI and resolve compiler/API errors.
- [ ] Test on the Samsung Galaxy A07 (4 GB RAM) and a range of CameraX devices.
- [ ] Adapt resolution/FPS based on device capabilities and thermal state.
- [ ] Add unit/instrumentation tests for effect bounds, renderer lifecycle and media outputs.
- [ ] Complete dependency/license audit and publish a tested release build.

## Acceptance criteria
- A selected preset visibly changes live camera pixels.
- A saved photo contains the selected effect.
- A saved video contains the selected effect for its entire duration, synchronized with audio.
- Imported media can be previewed, adjusted and exported.
- All included effects are available without paid tiers, ads, analytics tracking or remote licensing.
- The public repository contains no proprietary Tapee code or unlicensed assets.
