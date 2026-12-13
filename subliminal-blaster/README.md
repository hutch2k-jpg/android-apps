# Subliminal Blaster

Native Android app (version 1.2) that flashes affirmation messages briefly on screen — at subliminally fast speeds if you like — over other apps while you use your phone, or fullscreen inside the app.

Donationware: free to use. If it helps you and you'd like to support it, donations are welcome. Questions, help, or donations: **hutch2k@gmail.com**.

## ⚠ Safety first

This app flashes text repeatedly. **If you have epilepsy or are sensitive to flashing lights, do not use it.** Stop immediately if you feel dizzy, nauseous, get a headache, or feel unwell. Only the text flashes — never the whole screen — and you can stop instantly from the notification. Longer flash durations and longer gaps between flashes are gentler. This is an affirmation practice tool and makes no medical or health claims.

## Bug fix in 1.2

The affirmations list could show blank, widely spaced rows on some phones, with the affirmation words invisible. The list has been rebuilt: each affirmation now sits in its own compact block with the words in large white type beside its tick box, and **✎ Edit**, **↑**, **↓**, and **✕ Delete** buttons underneath. Tapping the words also opens the editor, and the edit box itself is now dark text on cream so what you're typing is always readable. The app also pins its own color scheme (and opts out of force-dark inversion) so phone light/dark themes can't wash any text out.

## Controls (new in 1.1)

Everything needed to start is at the top of the main screen, visible without scrolling:

1. **How long?** — tap a timer chip: **10, 20, 30, 40, 50, or 60 min**, or **∞ Infinite** to keep flashing until you stop it. The selected timer is highlighted in gold.
2. **Where?** — tap **Over other apps** or **Fullscreen**.
3. Tap the big green **▶ START** button. The status line at the top shows **Running** with the time left (or "infinite").
4. **❚❚ Pause** / **▶ Resume** pauses and carries on; the big red **■ STOP** button ends the session. Pause and Stop are also in the notification during background sessions.

Affirmations and flash settings are below the start controls — scroll down for those.

## Features

- **Editable affirmations**: add, edit, delete, enable/disable, and reorder your messages; restore the built-in defaults; copy/paste the list as plain text (one per line) to share or back up. Everything is saved on your phone.
- **Adjustable flashing**: flash duration 16–500 ms (presets at 33/50/100/250 ms; 33–100 ms is the classic subliminal range), gap between flashes 0.5–10 s, text size, opacity, text color, screen position (center/top/bottom/random), optional background pill for readability, sequential or shuffle order.
- **Live preview**: see a sample, or preview at exactly the real speed, before starting.
- **Background overlay**: flashes appear over other apps and never block your touches. A persistent notification shows time remaining and flashes so far, with Pause/Resume and Stop.
- **Timer**: 10, 20, 30, 40, 50, or 60 minutes, or **∞ Infinite**, chosen with the labeled chips at the top of the main screen. Optional vibration and a completion notification when the timer finishes. Session stats show how many affirmations have flashed.
- **Fullscreen mode**: flash inside the app with no overlay permission needed.
- **Help** button with how-to-use notes, the safety warning, and the donationware contact email.

## Install

1. Download `SubliminalBlaster.apk` to your Android phone.
2. Tap the file to install. If Android asks, allow "Install unknown apps" for your browser or files app.
3. Open Subliminal Blaster and read the safety warning.

Minimum Android version: 6.0 (API 23).

## Overlay permission (for background flashing)

Android requires your explicit permission before an app can draw over other apps:

1. In Subliminal Blaster, make sure **Over other apps** is selected under "Where?", then tap the big green **▶ START** button (or **Allow display over other apps**).
2. Android opens a settings screen — find **Subliminal Blaster** and turn on **Allow display over other apps**.
3. Go back to the app and tap **▶ START** again. You can now switch to any other app; the affirmations will keep flashing until the timer ends or you stop them from the notification.

On Android 13+, also allow notifications when asked, so you can see the remaining time and use Pause/Stop. If you decline, the session still runs but the controls are only in the app.

## Permissions

- **Display over other apps** (`SYSTEM_ALERT_WINDOW`): shows the brief affirmation text over other apps during a background session. Touch-through, so it never blocks your taps.
- **Foreground service** (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`): keeps a user-started flash session running with its timer while other apps are in front, with a visible notification the whole time.
- **Notifications** (`POST_NOTIFICATIONS`): the session notification with remaining time and Pause/Stop, plus the completion note.
- **Vibrate** (`VIBRATE`): optional gentle buzz when the timer finishes (can be turned off in the app).

No internet access, no accounts, no tracking. Affirmations and settings never leave your phone.

## Building

Built manually without Gradle (aapt2 → javac → d8 → zipalign → apksigner), reusing the JDK 17 + Android SDK 34 toolchain in `../binaural-beats-android/tools`. Run `./build.sh`; it generates a local debug keystore if one is missing and writes the signed APK to `../your_files/subliminal-blaster/SubliminalBlaster.apk`.
