# Android Apps

Native Android apps by Mike. Each app is donationware: free to use. If an app helps you and you'd like to support it, donations are welcome. Get in touch at hutch2k@gmail.com.

## Download

Download the APK for the app you want from this repository's releases / APK files, then install it on your Android phone (see Install below). Each app also has a **Help** button on its main screen with how-to-use notes and the donationware contact email.

## Apps

All eight apps have custom launcher icons (adaptive icons on Android 8+).

- **Binaural Beats** (1.4) — `binaural-beats/` — Generates binaural beats in the delta, theta, alpha, beta, and gamma ranges, with adjustable beat frequency and carrier pitch, waveform and volume controls, and a timer or infinite play. Headphones recommended.
- **Polaroid Camera** (1.2) — `polaroid-camera/` — A retro instant-print camera: live preview in a Polaroid-style frame, front/back camera, flash modes, retro filters, caption or date, save to gallery and share.
- **Push to Talk** (1.5) — `push-to-talk/` — Internet walkie-talkie with party chats: create a party, share its invite, and hold the button to talk to everyone in the party. Background mode keeps you connected and able to hear the party with the app closed or screen off. Version 1.5 fixes party joining (code alone is the key, paste the whole invite to join, members appear within seconds, party-check fingerprint and home-server display); 1.4 fixed choppy audio with compressed voice and a jitter buffer. Everyone in the party must update to 1.5 and join a fresh party (older parties don't carry over). Treat the party code like a password; audio is not end-to-end encrypted.
- **Step Counter** (1.2) — `step-counter/` — Today's steps, progress toward an adjustable daily goal, estimated distance and calories, last-7-days history, and background counting.
- **Yoga Fundamentals** (1.0) — `yoga-fundamentals/` — Learn yoga from the ground up: breathing and alignment basics, 14 core poses with animated demonstrations alongside step-by-step written instructions, and a guided 10-minute morning flow. Works offline, no permissions.
- **Tai Chi Fundamentals** (1.0) — `tai-chi-fundamentals/` — Learn tai chi fundamentals: core principles, basic stances, and 10 core movements with slow animated demonstrations alongside step-by-step written instructions, plus a guided beginner form. Works offline, no permissions.
- **Subliminal Blaster** (1.2) — `subliminal-blaster/` — Flashes editable affirmations briefly on screen at adjustable speed (16–500 ms) and size, over other apps via a touch-through overlay or fullscreen in-app, with big START/STOP controls and a 10–60 minute or ∞ Infinite timer at the top of the main screen. Requires "Display over other apps" permission for background mode. ⚠ Photosensitivity warning: do not use if you have epilepsy or sensitivity to flashing lights.

- **Hypnotic Spiral** (1.0) — `hypnotic-spiral/` — Fullscreen animated hypnotic spiral for relaxation and focus: Classic, Vortex, Double, and Multi-arm styles, adjustable speed (RPM), direction, tightness, and line thickness, color themes (Classic B&W, Violet, Ocean, Sunset, Matrix, Rainbow) plus custom colors, optional center affirmation text, Relax / Deep Focus / Sleep Wind-Down presets, and a 1–60 minute or ∞ Infinite timer with gentle fade-out. Works offline, no permissions. ⚠ Photosensitivity warning: do not use if you have epilepsy or sensitivity to moving patterns; stop if dizzy or nauseous.

## Elder Scrolls Online apps

Copies of Mike's ESO Android apps are included in this repository's releases alongside the apps above. They also live in the [html-apps](https://github.com/hutch2k-jpg/html-apps) repository, with web versions you can open in any browser:

- **Drunken Chef** — ESO provisioning compendium: 572 recipes with effect / ingredient / level / quality filters. APK: `drunken-chef.apk` — [web version](https://hutch2k-jpg.github.io/html-apps/drunken-chef.html)
- **Alchemical Workings** — ESO alchemy: all 38 reagents and 34 effects, potion & poison brewing with solvents. APK: `Alchemical Workings APK.apk` — [web version](https://hutch2k-jpg.github.io/html-apps/alchemical-workings.html)
- **Scrying Helper** — ESO scrying: 259 leads and 36 mythics, with found-tracking, expiry countdowns and zone progress. APK: `Scrying Helper APK.apk` — [web version](https://hutch2k-jpg.github.io/html-apps/scrying-helper.html)

## Install

1. Download the app's `.apk` file to your Android phone.
2. Tap the downloaded file to install it. If Android asks, allow "Install unknown apps" for your browser or files app.
3. Open the app and allow the permission it asks for (camera for Polaroid Camera, microphone for Push to Talk, physical activity for Step Counter).
4. Tap **Help** in the app any time for how-to-use notes and contact info.

Minimum Android version: 6.0 (API 23).

## Donationware / contact

These apps are donationware: free to use. If one helps you and you'd like to support it, donations are welcome. Questions, help, or donations: **hutch2k@gmail.com**.

## Source

Each app folder contains its Java source (`src/`), resources (`res/`), `AndroidManifest.xml`, `build.sh`, and a `README.md`. The apps are built manually without Gradle (aapt2, javac, d8, zipalign, apksigner) and need a JDK 17 and Android SDK 34 toolchain, which is not included in this repository. The debug signing keystore is also not included; `build.sh` generates a local debug keystore if one is missing.
