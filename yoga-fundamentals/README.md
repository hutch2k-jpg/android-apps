# Yoga Fundamentals

A native Android app (Java, no external dependencies) teaching the fundamentals
of yoga: breathing, safety and alignment, 14 foundational poses with animated
demos, and a guided 10-Minute Morning Flow.

- **Package:** `com.mike.yogafundamentals`
- **Version:** 1.0 (versionCode 1)
- **Min SDK:** 23 (Android 6.0) · **Target SDK:** 34
- **Permissions:** none at all — fully offline, no account, no internet.
  Practiced checkmarks are stored only on the phone (SharedPreferences).

## Features

- **Home** — Learn the Fundamentals, Poses, Guided Practice, Help, plus a
  practiced-poses counter.
- **Learn the Fundamentals** — diaphragmatic (belly) breathing, ujjayi
  ("ocean") breath, breath-led movement, and safety & alignment principles
  (warm up, never force, pain vs. stretch, props, listen to your body),
  with an animated breathing circle (inhale/exhale, 4 seconds each way).
- **Poses** — 14 poses: Mountain, Standing Forward Fold, Downward Facing Dog,
  Plank, Cobra, Child's Pose, Cat-Cow, Warrior I, Warrior II, Triangle, Tree,
  Bridge, Seated Forward Fold, Corpse Pose. The list shows each pose's focus
  and a ✓ once marked practiced.
- **Pose detail** — an animated demo: a custom Canvas view drawing an
  articulated figure (thick rounded limbs, torso, head, hands/feet) over a
  mat, smoothly interpolating joint positions between keyframes with easing
  (ping-pong or looping), plus a breathing "sun" and inhale/exhale label
  synced to the motion. Play/Pause and Slow/Normal speed toggle. This
  replaces filmed video so the app works completely offline. Also includes
  numbered step-by-step instructions, breath cue, suggested hold, benefits,
  common mistakes, modifications/cautions, and a persisted
  "Mark as practiced" toggle.
- **Guided Practice — 10-Minute Morning Flow** — 12 poses (Child's Pose,
  Cat-Cow, Downward Dog, Standing Forward Fold, Mountain, Warrior I,
  Warrior II, Triangle, Tree, Bridge, Seated Forward Fold, Corpse Pose)
  totalling exactly 10 minutes, with per-pose countdown timer, animated
  demo, key cue, pose x-of-y and progress bar, Pause/Resume, Previous/Next,
  a completion screen, and the screen kept on during practice.
- **Help** — how to use the app, donationware note, tap-to-email button
  (`hutch2k@gmail.com`), app name/version, and a safety disclaimer
  (general educational information, not medical advice).

Design: clean, large text, terracotta/cream palette matching the launcher
icon (terracotta background, cream lotus figure in a sun), portrait.

## Build

Manual toolchain, no Gradle: `aapt2 compile/link → javac → d8 → zipalign →
apksigner`, reusing the JDK 17 + Android SDK 34 in
`../binaural-beats-android/tools/` (read-only). A standard debug keystore
(`debug.keystore`, alias `androiddebugkey`) is generated in the project root
if missing; it is not part of the published source.

```sh
./build.sh
# -> ../your_files/yoga-fundamentals/YogaFundamentals.apk
```

Project layout: `src/` (Java sources: `MainActivity`, `Pose`, `PoseView`),
`res/` (launcher mipmaps incl. adaptive icon, values), `AndroidManifest.xml`,
`build.sh`, this README.

## Donationware

This app is donationware: free to use. If it helps you and you'd like to
support it, donations are welcome. Get in touch at hutch2k@gmail.com
