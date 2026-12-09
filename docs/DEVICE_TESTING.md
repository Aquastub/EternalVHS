# Device validation checklist

The current workspace does not contain an Android SDK or Gradle installation, so the Android app could not be assembled or launched here. Run these checks after the first successful CI/Android Studio build.

## Install and launch

- [ ] Install the debug APK on Android 7.0+.
- [ ] Grant camera permission; verify denial leaves the app usable without crashing.
- [ ] Verify camera preview starts on the rear camera.
- [ ] Verify front/rear switching and relaunch persistence.

## GPU pipeline

- [ ] Confirm the preview is visible and correctly oriented in portrait and landscape.
- [ ] Select each preset and verify the actual image changes, not only the selected button.
- [ ] Toggle scanlines and confirm the effect is visible in preview.
- [ ] Tap to focus and pinch to zoom.
- [ ] Rotate the device while the camera is active; check crop and orientation.
- [ ] Switch cameras repeatedly and background/foreground the app; watch for a frozen preview or leaked surfaces.

## Capture outputs

- [ ] Capture a JPEG and inspect it outside the app. Confirm the selected effect is present.
- [ ] Record a short MP4 with audio and inspect it outside the app. Confirm the selected effect is present throughout and audio remains synchronized.
- [ ] Enable date stamp and watermark; confirm both appear in live preview, captured JPEG and recorded MP4.
- [ ] Disable each overlay independently and confirm it disappears from preview and both capture outputs.
- [ ] Verify overlay placement and readability in portrait and landscape recordings.
- [ ] Repeat with front camera and multiple presets.
- [ ] Stop recording, switch presets, and record again.
- [ ] Test low-storage and interrupted-recording behavior.

## Performance

- [ ] Test the Galaxy A07 (4 GB RAM) at the default HD quality.
- [ ] Check heat, dropped frames, camera latency and battery use over a longer recording.
- [ ] Confirm the app recovers after camera permission changes and process recreation.

## Known test blocker

Until these checks pass, the GPU path is an implementation in source, not a verified release feature. If CameraX reports a `CameraEffect` target or surface lifecycle error, inspect the first failing callback and EGL error before changing the target combination or surface lifecycle.


## Imported still-image editor

- [ ] Import a large JPEG/PNG and confirm decoding is sampled to a maximum 2048px working dimension.
- [ ] Confirm each preset changes the imported image.
- [ ] Import a valid `.cube` LUT and confirm it changes the imported image and is retained after restarting the app.
- [ ] Confirm the imported `.cube` LUT also changes live camera preview and is present in captured photos and videos.
- [ ] Test a 64³ LUT on a device that reports a 4096px maximum texture size; verify unsupported atlas sizes show a readable error and do not crash the GL thread.
- [ ] Try an invalid `.cube` file and confirm a readable error appears without leaving a broken LUT installed.
- [ ] Toggle date stamp and watermark and confirm they are burned into the exported JPEG.
- [ ] Save an edited image and verify it appears in `Pictures/EternalVHS/Edited`.

## Imported video editor

- [ ] Import a local MP4 and confirm it plays in the editor.
- [ ] Change presets and confirm the preview updates.
- [ ] Move the IN and OUT trim controls and verify the exported clip is trimmed correctly.
- [ ] Confirm imported `.cube` LUT, scanline overlay, date stamp and watermark appear in preview and exported MP4.
- [ ] Confirm source audio is retained and remains synchronized.
- [ ] Export a short clip first, then test longer 720p/1080p videos and check thermal behavior.

## Temporal live-camera effect

- [ ] Select Tape Echo and confirm the prior frame leaves a visible persistence trail.
- [ ] Confirm the effect is present in the viewfinder, captured still image and recorded video.
- [ ] Switch to a non-temporal preset and confirm old frames do not remain in the history buffer.
- [ ] Switch camera and rotate the device; confirm history is reset after surface changes.

## Known rendering differences

Imported-video export uses Media3's independent effect graph. It currently supports its color/HSL subset, user LUT, scanline overlay, date stamp and watermark. It does not yet match every live-camera tape displacement, noise, halation, temporal echo or glitch shader control.
