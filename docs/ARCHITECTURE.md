# EternalVHS architecture

## Camera path

`MainActivity` creates CameraX `Preview`, `ImageCapture` and `VideoCapture` use cases and binds them as one `UseCaseGroup`. The group includes `EternalVhsCameraEffect`, whose `GlVhsSurfaceProcessor` receives camera frames and sends processed frames to each CameraX output surface.

The processor owns a dedicated `HandlerThread` for EGL/GLES calls. CameraX input frames arrive through an Android `SurfaceTexture` backed by an OpenGL ES external texture (`GL_TEXTURE_EXTERNAL_OES`). For each active `SurfaceOutput`, the processor creates an EGL window surface, applies CameraX's output transform matrix and draws a full-screen shader pass. EGL presentation timestamps are forwarded from the camera texture to output surfaces.

## First shader pass

The current single-pass fragment shader includes:

- Color: saturation, contrast, brightness, warmth and tint.
- Tape/signal: horizontal wobble, vertical jitter, tracking band, chroma offset, scanlines, interlace, noise and dot-crawl-like texture.
- Film: grain, halation, light leak, dust and vignette.
- Lens/digital artifacts: barrel distortion, chromatic separation, edge desaturation/softening approximation and block displacement.

These are initial approximations, not a full analog signal simulation. Live camera now has a one-frame temporal persistence trail, while imported media uses separate CPU/Media3 processing paths. A multi-frame tape-memory model, full datamosh simulation and complete composite decoder remain future work.

## Lifecycle and threading

All EGL/GLES work is posted to the processor's GL handler thread. CameraX output surfaces are tracked until their end-of-life callback, then their EGL surfaces are destroyed and `SurfaceOutput.close()` is called. The Activity unbinds CameraX before closing the processor.

This lifecycle implementation still needs device validation. CameraX surface reconfiguration, output teardown and encoder behavior can vary across devices.

## Device/performance target

The initial configuration uses HD video quality with CameraX's lower-quality fallback. This is intentionally conservative for mid-range Android phones. The renderer currently uses one shader pass and reuses vertex buffers and shader locations; further profiling is required before setting an FPS or resolution guarantee.

## Asset policy

No Tapee-derived LUT image is bundled. The source APK's LUT atlas redistribution rights were not established. Users may import their own `.cube` LUTs; these are stored privately and applied to imported photos, imported-video preview/export, and the live camera shader. The live renderer uploads an independently generated RGBA atlas on its GL thread and preserves the previous LUT if a replacement upload fails.


## Still and imported-video paths

Still imports are decoded with a sampled bitmap bounded to 2048 pixels on the longest side, then processed by `BitmapEffectProcessor`. It supports the renderer-neutral color, tape, signal and film parameters, optional user `.cube` LUT interpolation, date text and a small EternalVHS watermark. JPEG output is written to the user's media library.

Imported video uses AndroidX Media3 ExoPlayer for preview and Transformer for trimmed MP4 export. `VideoVhsEffects` maps color/HSL controls, user LUTs and CanvasOverlay scanline/date/watermark layers into Media3's effect graph. This graph is deliberately separate from the CameraX live shader; it does not yet reproduce every live analog signal and temporal effect.

## Live camera text overlays

The camera processor creates a transparent 1280×720 RGBA text texture on its EGL thread. Date and watermark options are applied by the shared fragment shader in screen space, so the same overlay is present in preview, CameraX still capture and video recording. The bitmap is regenerated only when the options change or the local clock advances to a new minute; it is not rasterized for every camera frame. The imported-video Media3 path explicitly disables this live-only texture and uses its own CanvasOverlay implementation.

## Live temporal persistence

`GlVhsSurfaceProcessor` keeps two RGBA history textures. The previous processed frame is sampled by the next frame when `frameEcho` or `colorTrail` is enabled. The new output is copied into the alternate history texture and the pair is swapped once per camera frame, so multiple CameraX output surfaces see the same prior frame. History is reset when the input surface or effect stack changes. The current model is a one-frame echo, not a long multi-frame tape buffer.


## Live camera LUT sampling

User `.cube` LUTs are uploaded on the GL thread as a GLES2-compatible 2D atlas: blue slices are placed horizontally, red varies across each slice, and green varies vertically. The fragment shader samples adjacent blue slices and interpolates between them after applying the LUT's `DOMAIN_MIN`/`DOMAIN_MAX`. This avoids requiring GLES3 3D textures. The atlas width is `LUT_3D_SIZE²`, so the renderer checks `GL_MAX_TEXTURE_SIZE`; oversized atlases are rejected rather than silently failing. Pixel channels are packed explicitly as RGBA bytes to avoid Android ARGB integer byte-order differences. Upload errors are reported through the camera effect error callback.
