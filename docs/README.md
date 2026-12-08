# Documentation index

- [Tapee source analysis](TAPEE_SOURCE_ANALYSIS.md): what was actually observed in the decompiled APK.
- [Independent reimplementation roadmap](REIMPLEMENTATION_ROADMAP.md): implementation stages and acceptance criteria.
- [Architecture](ARCHITECTURE.md): EGL/OpenGL ES pipeline, shader effects and lifecycle.
- [Device testing](DEVICE_TESTING.md): required install, camera, recording and performance checks.

The application code lives under `app/src/main/java/com/cyankstudios/eternalvhs/`. The `effects` package contains EternalVHS-owned renderer-neutral effect definitions. The `render` package contains the CameraX/EGL processor and camera effect adapter.
