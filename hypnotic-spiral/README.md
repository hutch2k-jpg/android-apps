# Hypnotic Spiral

A native Android relaxation/focus visual: a smooth fullscreen animated
hypnotic spiral with big, obvious controls. Version 1.0. Works fully
offline, asks for **no permissions**.

## Features

- **Fullscreen spiral**, pre-rendered and rotated for smooth motion;
  tap the spiral to hide/show controls. Screen stays on while running.
- **Big ▶ START / ■ STOP** buttons and a status line (running time left,
  infinite, or stopped) pinned at the top of the control panel.
- **Presets**: Relax, Deep Focus, Sleep Wind-Down — one tap sets speed,
  colors, style, and timer.
- **Styles**: Classic (Archimedean), Vortex (logarithmic), Double,
  Multi-arm (1–8 arms). Adjustable tightness (turns) and line thickness.
- **Rotation**: speed slider with RPM readout (capped at 30 RPM),
  clockwise (inward feel) / counterclockwise (outward feel).
- **Colors**: Classic B&W, Violet, Ocean, Sunset, Matrix green, and
  Rainbow themes, plus your own spiral/background colors. Optional
  center glow/dot.
- **Center text**: an optional short affirmation shown at the center,
  with adjustable size.
- **Timer**: 1, 5, 10, 20, 30, or 60 minutes, or ∞ Infinite, with a
  countdown and a gentle fade-out at the end.
- Settings are remembered between sessions.
- **Help** button with how-to-use notes, safety information, and the
  donationware contact.

## Safety

⚠ Do **not** use this app if you have epilepsy or sensitivity to
flashing/moving patterns (photosensitivity). Stop immediately if you
feel dizzy, nauseous, disoriented, or get a headache or eye strain.
Never use while driving or operating machinery. Take breaks and keep a
comfortable distance from the screen.

This app is a relaxation and focus visual. It is not medical treatment
and makes no hypnosis or health claims.

## Install

1. Download `HypnoticSpiral.apk` to your Android phone.
2. Tap the downloaded file to install it. If Android asks, allow
   "Install unknown apps" for your browser or files app.
3. Open **Hypnotic Spiral**, read the safety note, pick a preset or set
   your own spiral, and tap **START**.

Minimum Android version: 6.0 (API 23). No permissions required.

## Donationware / contact

This app is donationware: free to use. If it helps you and you'd like
to support it, donations are welcome. Questions, help, or donations:
**hutch2k@gmail.com**.

## Building

Built manually without Gradle (aapt2 → javac → d8 → zipalign →
apksigner) via `./build.sh`, reusing the JDK 17 + Android SDK 34
toolchain in `../binaural-beats-android/tools`. The debug signing
keystore is generated locally if missing and is not included in the
repository.
