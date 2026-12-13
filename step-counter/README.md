# Step Counter (native Android)

Version 1.2 (versionCode 3), package `com.mike.stepcounter`, minSdk 23, targetSdk 34.
Java, no external dependencies. Debug-signed APK for sideloading.

## Help / donationware
Tap **Help** on the main screen for brief how-to-use notes (Physical activity
permission, Walk test, background counting for a full day, goal/stride, and
step counts arriving in bursts on some phones).

This app is donationware: free to use. If it helps you and you'd like to
support it, donations are welcome. Get in touch at hutch2k@gmail.com.
The Help dialog's **Email hutch2k@gmail.com** button opens your mail app
addressed to hutch2k@gmail.com with the subject
"Step Counter — help / donation".

## Install
1. Download `StepCounter.apk` to the phone and tap it. Allow "Install unknown apps"
   for the browser/Files app if Android asks (expected for a debug-signed sideload).
2. Open **Step Counter** and allow the **Physical activity** permission
   (required on Android 10+ for the step sensor to report).
3. Run the **Walk test**: tap Start, walk 20 steps, tap Finish, and check the
   counted number. Some phones batch step-sensor events, so counts can update
   in bursts.
4. Tap **Start background counting** to keep a notification with today's steps
   and capture midnight rollover. Allow notifications if asked.

## How counting works
- Primary source: hardware `TYPE_STEP_COUNTER` (cumulative steps since reboot).
  Today = cumulative − baseline, where the baseline is set at the first sensor
  event of the day. Reboots (counter reset) and midnight rollover are handled;
  the previous day is finalized into history.
- Steps taken while the app is closed still count, because the hardware counter
  keeps counting — as long as the baseline for today was already set. Steps
  before the app/background service first runs on a given day are not counted
  that day, so keep background counting on for a full day.
- If the phone has no step sensor, the app says so in the status line and uses
  an accelerometer peak-detection estimate while the app is open, clearly labeled.
- Daily goal (default 10,000) and stride length (default 76 cm) are adjustable
  and persisted. Distance = steps × stride. Calories ≈ 0.04 kcal/step (rough).
- History: last 7 days bar chart + list, persisted on the phone.

## Permissions
`ACTIVITY_RECOGNITION` (step sensor), `FOREGROUND_SERVICE` +
`FOREGROUND_SERVICE_HEALTH` (background counting service, health type),
`POST_NOTIFICATIONS` (step notification). Nothing else.

## Build
`./build.sh` — manual aapt2 → javac → d8 → zipalign → apksigner pipeline,
reusing the JDK 17 + Android SDK 34 toolchain in
`../binaural-beats-android/tools/` (read-only). Output:
`../your_files/step-counter/StepCounter.apk`.

## Troubleshooting
If steps don't count, report: the exact status/diagnostics text (sensor
present/name/vendor, permission state, raw cumulative value, baseline, last
sensor event time), and the Walk test result (counted vs 20).

New custom launcher icon (footprints in an activity ring), including an adaptive icon for Android 8+.
