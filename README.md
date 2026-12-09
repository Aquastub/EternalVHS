# EternalVHS

An independent Kotlin Android VHS / analog-video camera project. It is not a modified or repackaged Tapee APK. The app has its own effect model, presets, OpenGL ES shader pipeline and UI.

## Current project status

**Prototype source release 0.4.3 — Android build and device validation pending**

### Implemented in source

- Kotlin Android application (`com.cyankstudios.eternalvhs`), min SDK 24.
- CameraX camera preview, front/rear switching and HD video capture.
- CameraX `CameraEffect` + EGL/OpenGL ES 2.0 `SurfaceProcessor` implementation.
- Optional live-camera date stamp and EternalVHS watermark composited by the GPU into preview, captured photos and recorded video; imported-media overlays remain supported.
- Shared GPU output path configured for preview, video capture and still-image capture.
- Shader controls for saturation, contrast, brightness, warmth/tint, chroma shift, scanlines, interlace, tape wobble/jitter, tracking bands, noise/grain, dot crawl, halation, light leaks, dust, vignette, barrel distortion, chromatic aberration, edge softness and block displacement.
- Ten independent EternalVHS effect presets, including a live one-frame temporal echo / RGB trail preset.
- Double-buffered GPU history textures for live camera frame persistence, shared across camera preview, recording and still capture.
- Photo saving to `Pictures/EternalVHS` and video saving to `Movies/EternalVHS`.
- Imported still-image editing with bounded 2048px working resolution, color/tape/film processing, optional date stamp and watermark, and JPEG export.
- User `.cube` 3D LUT import, parsing and trilinear interpolation for still images; the same imported LUT is available to imported-video preview/export and the live CameraX GLES2 camera pipeline through a blue-slice 2D texture atlas.
- Imported-video editor with playback preview, trim in/out points, preset selection, date/watermark/scanline overlays, LUT application and MP4 export to `Movies/EternalVHS/Edited`.
- Tap-to-focus and pinch-to-zoom.
- Preset, scanline, camera-facing, flash, date-stamp, watermark and SD/HD/FHD capture-quality preferences persisted locally.
- No billing, subscriptions, ads, analytics, remote licensing or account requirement.

### Not finished yet

- The new EGL/CameraX pipeline has **not been compiled or tested on a physical device** in this environment. It must be verified on the Galaxy A07 and other CameraX devices before treating the effect recording/capture path as stable.
- Temporal echo is currently a one-frame persistence trail in the live camera GPU pipeline, not a multi-frame VHS tape memory model. Imported-video export currently applies the Media3 color/HSL, LUT and overlay subset; the live shader's full temporal echo, tape displacement and analog-noise model are not yet ported into the offline video renderer.
- Full datamosh simulation and a complete analog composite decoder are not implemented.
- Live-camera overlay rendering has been added in source but still needs visual validation on physical devices, including portrait/landscape orientation and recorded output.
- Camera quality offers SD/HD/FHD; exact frame-rate and aspect-ratio controls are not implemented. DataStore migration is also pending (preferences currently use SharedPreferences).
- No signed release APK is provided yet.

## 0.4.2 changes (not yet built or device tested)

- Fixed `.cube` row order (red-fastest); red and blue were swapped.
- `DOMAIN_MIN`/`DOMAIN_MAX` now apply to imported video.
- New chroma noise, head-switching noise and tape dropouts.
- Imported video now uses the camera shader (supersedes the older video limitation above). Still-photo import remains a reduced CPU effect set.
- Recording timer, immediate quality switching, consistent scanline toggle.

## Build

Open this folder in Android Studio with JDK 17 and Android SDK Platform 36. The project uses Android Gradle Plugin 8.10.1, Kotlin 2.2.0, CameraX 1.6.2 and AndroidX Media3 1.11.1.

```bash
gradle :app:assembleDebug
```

A GitHub Actions workflow is included to build a debug APK using a hosted Android SDK. A successful hosted build is still not a substitute for testing the camera pipeline on the target phone.

## Privacy and assets

The app does not request network access and does not bundle Tapee's APK-derived LUTs or proprietary implementation. Camera and microphone permissions are used only for camera capture and optional recorded audio. Imported `.cube` LUT files are stored in app-private storage. Original EternalVHS source is licensed under MIT; dependency licenses remain those of their respective upstream projects.

## Documentation

- `docs/TAPEE_SOURCE_ANALYSIS.md` — observations from the user-provided Tapee APK decompilation.
- `docs/REIMPLEMENTATION_ROADMAP.md` — remaining milestones and acceptance criteria.
- `docs/ARCHITECTURE.md` — current independent rendering architecture and limitations.
- `docs/DEVICE_TESTING.md` — manual camera, capture and performance test checklist.
- `SOURCE_AUDIT.md` — source-inspection boundary and asset decision.
