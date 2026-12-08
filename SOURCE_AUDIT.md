# Tapee 2.3.6 source audit (JADX 1.5.7)

Input: user-provided `tapee-2-3-6.apk`.

## Decompilation

- JADX processed 14,347 classes and emitted 21,589 files across source/resource output.
- JADX completed with 583 decompilation errors. The result is useful for inspection but is not a clean Android Studio source tree.
- The APK has package `com.owner.tapee`, version `2.3.6` (version code 36), min SDK 24, target SDK 37, and requires OpenGL ES 2.0 and a camera.

## App-level classes found

- `com.owner.tapee.MainActivity`
- `com.owner.tapee.SplashActivity`
- `com.owner.tapee.SettingsActivity`
- `com.owner.tapee.ImportMediaActivity`
- `com.owner.tapee.TapeeApp`
- `com.owner.tapee.Onboarding.OnboardingActivity`
- Camera UI controls under `com.owner.tapee.Controls`
- `com.owner.tapee.Widget.TapeeWidgetProvider`

`MainActivity` references `cn.ezandroid.lib.ezfilter.core.environment.SurfaceFitView`, camera2 classes, and many obfuscated `defpackage` classes. The original app's rendering implementation cannot be mechanically translated from decompiled Java to idiomatic Kotlin.

## Monetization and tracking components found

The manifest and `TapeeApp` reference Google Play Billing/licensing, Superwall, Google Mobile Ads, Unity Ads, Facebook Audience Network, Firebase Analytics, and license-checking components. These integrations are intentionally not carried into EternalVHS.

## LUT assets

31 PNG LUT atlases were found under the decompiled APK's `resources/assets/luts/` directory. They were initially copied into the prototype for inspection, then removed from the EternalVHS source because redistribution rights could not be established. No APK-derived LUT atlas is included in the current project archive.

## Conversion boundary

EternalVHS uses a new package identity, independent Kotlin effect model, original preset compositions and a new EGL/OpenGL ES shader pipeline. It does not reuse Tapee's package identity, app implementation, paywall, license checks, ad SDKs, analytics or LUT assets. The project is a feature-inspired independent rewrite, not a byte-for-byte or feature-complete conversion.
