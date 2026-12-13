# Binaural Beats — native Android app

A real native Android application (Java, no HTML/WebView) that generates
binaural beats live with stereo `AudioTrack` output — a different tone in
each ear. Use headphones.

## Features
- Bands: Delta (0.5–4 Hz), Theta (4–8 Hz), Alpha (8–13 Hz),
  Beta (13–30 Hz), Gamma (30–50 Hz)
- Adjustable beat frequency: 0.5–50.0 Hz slider (0.1 Hz steps)
- Adjustable carrier pitch: 60–600 Hz slider
  - Left tone = carrier − beat/2, Right tone = carrier + beat/2
- Adjustable tone/waveform: Sine, Triangle, Soft Square
- Volume control
- Play / Pause (Resume) / Stop, with click-free gain ramping
- Timer: Infinite, 5/10/15/20/30/45/60/90 minutes, or Custom minutes,
  with countdown display and a gentle fade-out at the end
- Help button on the main screen: how-to-use notes (headphones, bands,
  beat/carrier adjustment, timer/infinite, test tones / Bluetooth
  reconnect if there's no sound) plus donationware contact

## Help / donationware

Tap **Help** on the main screen for how-to-use notes.

This app is donationware: free to use. If it helps you and you'd like to
support it, donations are welcome. Get in touch at hutch2k@gmail.com

The Help screen's email button opens your mail app addressed to
hutch2k@gmail.com with the subject "Binaural Beats — help / donation".

## Package
- Package name: `com.mike.binauralbeats`
- Version: 1.3 (versionCode 4)
- minSdk 23 (Android 6.0), targetSdk 34 (Android 14)
- Signed with a debug key (self-signed, CN=Android Debug) — fine for
  sideloading on your own phone, not for Play Store distribution.

## Install (sideload)
1. Download `BinauralBeats.apk` to your Android phone.
2. Tap the file to install. Android will warn that it is from an
   unknown source — allow "Install unknown apps" for your browser /
   Files app when prompted, then tap Install.
3. Open "Binaural Beats" from your app drawer, put headphones on,
   pick a band, and press Play.

## Rebuild
Toolchain (Temurin JDK 17 + Android SDK platform 34 / build-tools 34.0.0)
is downloaded under `tools/` in this folder. Then:

```sh
./build.sh
```

This runs aapt2 → javac → d8 → zipalign → apksigner and writes the
signed APK to `../your_files/binaural-beats-android/BinauralBeats.apk`,
then verifies it with `apksigner verify` and `aapt2 dump badging`.

Source: `src/com/mike/binauralbeats/MainActivity.java`,
manifest: `AndroidManifest.xml`, resources: `res/`.

Version 1.4 (versionCode 5). New custom launcher icon (head silhouette with sound waves), including an adaptive icon for Android 8+.
