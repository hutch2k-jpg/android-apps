# Tai Chi Fundamentals

A native Android app for learning tai chi basics — principles, stances, ten
beginner movements with looping animated figure demos, and a guided beginner
form. Fully offline: **no permissions at all**, no account, no ads, no data
collection.

Package: `com.mike.taichifundamentals` · Version 1.0 (versionCode 1) ·
minSdk 23, targetSdk 34 · Portrait.

## Features

- **Home** — Learn the Fundamentals, Stances, Movements, Guided Practice, Help.
- **Learn the Fundamentals** — core principles (relaxation/song, rooting and
  sinking, waist-led movement, continuous flow, breathing, empty/full weight
  distinction), posture basics, and an animated breathing/weight-shift demo.
- **Stances** — Wuji (standing), Horse Stance, Bow Stance and Empty Stance,
  each with an animated demo, written steps, weight distribution and common
  mistakes.
- **Movements** (10) — Commencing Form, Parting the Wild Horse's Mane, White
  Crane Spreads Wings, Brush Knee and Push, Playing the Pipa, Repulse Monkey,
  Grasp the Bird's Tail (Ward Off / Roll Back / Press / Push), Wave Hands Like
  Clouds, Golden Rooster Stands on One Leg, Closing Form. The list shows a
  focus line per movement and a ✓ for movements marked as practiced
  (persisted in SharedPreferences).
- **Movement detail** — a custom Canvas animated demo: an articulated figure
  smoothly and slowly interpolating through key joint positions (continuous
  looping flow), with a breathing cue (expanding circle + inhale/exhale
  label), Play/Pause and Slow/Normal speed (slow tai chi pace by default).
  Plus numbered step-by-step instructions, breath and weight-shift cues,
  common mistakes, and a practice tip.
- **Guided Practice (Beginner Form)** — steps through all ten movements in
  form order with a slow per-movement countdown, animated demo, key cue,
  progress (movement x of y + progress bar), Pause/Resume, Previous, Next and
  a completion screen. The screen stays on during practice.
- **Help** — how to use the app, donationware note with tap-to-email
  (hutch2k@gmail.com), app name/version, and a gentle safety disclaimer.

The animated demos are drawn in code (joint-coordinate key poses interpolated
on a Canvas) instead of filmed video, so the whole app works offline in a
small APK with zero permissions.

## Donationware

This app is donationware: free to use. If it helps you and you'd like to
support it, donations are welcome. Get in touch at hutch2k@gmail.com.

## Safety

General educational information, not medical advice. Listen to your body,
move within a comfortable range, use support for balance work, and consult a
qualified professional for injuries, balance issues, or health conditions.

## Build notes

Manual toolchain, no Gradle and no external dependencies (plain Java against
the Android framework):

```
aapt2 compile/link -> javac -> d8 -> zipalign -> apksigner (debug key)
```

`build.sh` reuses the JDK 17 + Android SDK 34 toolchain in
`../binaural-beats-android/tools/` (read-only) and writes the signed APK to
`../your_files/tai-chi-fundamentals/TaiChiFundamentals.apk`. It generates a
standard `debug.keystore` in the project root if one is missing (the keystore
is not part of the published source). Source layout: `src/` (MainActivity,
FigureView, Data), `res/` (launcher icons incl. adaptive icon),
`AndroidManifest.xml`.
