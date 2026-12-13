# Polaroid Camera (native Android)

A retro Polaroid-style camera app for Mike. Native Java, no external
dependencies, no HTML/WebView.

- Package: `com.mike.polaroidcamera`, version 1.2 (versionCode 3)
- minSdk 23 (Android 6.0), targetSdk 34, portrait only
- APK: `~/workspace/your_files/polaroid-camera/PolaroidCamera.apk`
  (debug-signed for sideloading, not Play Store)

## Features
- Live Camera2 preview in a white instant-print style viewfinder frame
- Runtime camera permission with explanation and re-request button
- Big red shutter button, front/back camera flip
- Flash Off / Auto / On (disabled gracefully if no flash unit)
- Filters (selectable before capture, re-appliable after): Classic Polaroid,
  Faded 70s, Sepia, Black & White, Vivid Retro, Original — warm cast, fade,
  lifted blacks, vignette, subtle grain
- Square-cropped photo composed onto a white Polaroid frame with a thick
  bottom border; optional handwritten-style caption (date used if blank)
- Save to gallery (`Pictures/PolaroidCamera` via MediaStore; scoped storage
  on API 29+, legacy permission flow on API 23–28) and Share via the saved
  MediaStore URI with `ACTION_SEND` (no FileProvider/androidx needed)
- On-screen error messages instead of silent failure
- **Help** button (top of the main screen) with how-to-use notes and a
  tappable email action (subject "Polaroid Camera — help / donation")

## Help / donationware

This app is donationware: free to use. If it helps you and you'd like to
support it, donations are welcome. Get in touch at hutch2k@gmail.com

Tap **Help** in the app for usage notes, or email hutch2k@gmail.com.
Polaroid Camera 1.1.

## Install
1. Copy `PolaroidCamera.apk` to the phone and tap it.
2. Allow "Install unknown apps" for the browser/Files app if prompted
   (expected: debug-signed sideload, not Play Store).
3. Open **Polaroid Camera** and allow camera permission.

## Rebuild
`./build.sh` — manual aapt2 → javac → d8 → zipalign → apksigner pipeline,
reusing the JDK 17 + Android SDK 34 toolchain in
`../binaural-beats-android/tools/`.

## Not device-tested
Built and verified (signing + package inspection) in the VM; no physical
device/emulator was available. Camera preview/capture/save behavior needs
confirmation on Mike's phone. If something fails, note the exact on-screen
status message.

New custom launcher icon (instant camera), including an adaptive icon for Android 8+.
