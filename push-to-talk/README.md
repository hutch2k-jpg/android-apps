# Push to Talk (native Android)

Internet walkie-talkie: hold the big button to talk, release to listen.
Everyone connected to the same channel code hears each other.

- Package: `com.mike.pushtotalk`, version 1.4 (versionCode 5)
- minSdk 23 (Android 6.0), targetSdk 34
- No account and no server of ours: audio goes through a public MQTT
  broker (`broker.emqx.io:1883`, fallback `test.mosquitto.org:1883`)
  using a minimal MQTT 3.1.1 client written in Java in this project.
- Audio: microphone 16 kHz mono, half-duplex (you don't hear others
  while you hold the button).

## Audio quality fix (new in 1.4) — everyone must update

Version 1.4 fixes choppy, unintelligible audio with a new wire format
(protocol v2). **It cannot talk to version 1.3 or older: everyone in
the party must install 1.4.** If someone is still on an old version,
the status line says so and their audio is ignored (old versions
likewise ignore 1.4 audio instead of playing garbage).

What changed:

- Voice is batched into 80 ms frames (12.5 packets/sec instead of ~33).
- IMA ADPCM compression: ~64 kbps instead of ~256 kbps raw PCM, so far
  less bandwidth and broker overhead. Each packet carries the codec
  state, so lost/reordered packets never desynchronise decoding.
- Every packet has a sequence number and timestamp. The receiver
  reorders packets in an adaptive jitter buffer (240–640 ms target,
  grows on underruns/late packets, shrinks when the link is stable),
  drops late/duplicate packets, and conceals losses by repeating the
  last frame with a fade instead of chopping to silence.
- Capture, network publish and playback run on separate threads; under
  backpressure the oldest queued audio is dropped rather than building
  up latency. Noise suppression / AGC / echo cancellation are enabled
  where the phone supports them.
- MQTT QoS 0 for audio and presence: QoS 1 retransmission would
  deliver stale voice late and add jitter; a lost 80 ms frame is
  concealed instead. TCP_NODELAY is set so packets aren't held back
  to coalesce.
- The status line shows live audio statistics (packets received,
  lost/concealed, late, duplicate, underruns, jitter buffer target and
  current depth, packets sent/dropped) for diagnosing bad connections.
- The mic test now plays back through the same ADPCM codec, proving
  the local encode/decode path as well as mic and speaker.

Trade-off: the jitter buffer adds roughly a third to a half second of
delay before you hear the other person. For push-to-talk that is a
good trade for intelligible audio.

## Privacy — read this

The broker is **public** and audio is **not end-to-end encrypted**.
Anyone who knows your channel code can join the channel and listen.
Treat the channel code like a password: use the long generated code,
share it only with people you want to talk to, and don't use this app
for sensitive conversations.

## Party chats

A party is a named group channel: everyone who joins with the same
party code hears whoever holds push-to-talk (half-duplex, one talker
at a time). The app shows who is in the party (presence messages every
10 seconds, members drop off after ~35 seconds of silence) and who is
currently talking, by display name.

### Create a party and invite people

1. Enter your display name and a party name (e.g. "Night Crew").
2. Tap **Create new party** — it generates a long party code, saves the
   party on your phone, and connects you.
3. Tap **Share party invite** and send the invite (party name + code)
   to your people by text, Messenger, etc.

### Join a party

1. Enter your display name, the party name, and paste the exact party
   code from the invite.
2. Tap **Join party with this code** — it saves the party and connects.
3. Check the status line says Connected and the member list shows the
   others. Hold **Hold to talk**, speak, release to listen.

### Saved parties

Created/joined parties are saved on the phone. Pick one from the
**Saved parties** list and tap **Open selected party** to switch to it,
or **Delete selected** to remove it from this phone (other members are
unaffected). **Save this party** saves the name/code currently typed.

## Background mode (new in 1.2)

You can keep hearing the party with the app closed or the screen off:

1. Connect to a party as usual.
2. While the app is still open, tap **Run in background**. Allow
   notifications if Android asks (Android 13+).
3. Leave the app or turn the screen off. A persistent notification
   shows the party, whether you are connected/reconnecting, and who is
   talking. Incoming party audio keeps playing, presence keeps
   updating, and the connection reconnects automatically if the
   network drops.
4. Tap the notification to come back into the app and talk.
   **Talking itself stays in the app** (hold-to-talk is on the main
   screen; there is no talk button on the notification).
5. Use the notification's **Stop** action to disconnect completely, or
   tap **Run in background** again in the app to turn background mode
   off while staying connected in the foreground.

Limitations:

- Background mode must be turned on from the open app after connecting.
  Android does not let apps start this kind of service from the
  background on their own.
- The notification stays visible the whole time background mode is on.
  That is required by Android for foreground services.
- It uses some battery: the connection, presence and audio stay alive,
  and a partial wake lock (12-hour safety timeout) keeps the CPU from
  sleeping through incoming audio.
- Some phones' battery savers (especially aggressive OEM ones) may
  still stop it. If background mode keeps getting killed, tap
  **Battery settings** in the app and allow Push to Talk to run
  unrestricted / exempt it from battery optimization. The status line
  in the app shows whether the app is currently exempt.

## Tests built in

- **Test tone**: plays a 440 Hz beep through the speaker/headphones.
- **Mic test**: records 3 seconds locally and plays it back through the
  ADPCM codec (no network). Use these to isolate mic/speaker/codec
  problems from network problems. If party audio is still choppy, check
  the audio statistics in the status line: many late packets or
  underruns point to a weak connection.

## Help and donationware

Tap **Help** on the main screen for how-to-use notes and contact info.
The Help dialog's email button opens your mail app addressed to
hutch2k@gmail.com with subject "Push to Talk — help / donation".

This app is donationware: free to use. If it helps you and you'd like
to support it, donations are welcome. Get in touch at
hutch2k@gmail.com.

## Permissions

- Microphone (RECORD_AUDIO): to record your voice while holding the button.
- Internet + network state: to reach the MQTT broker.
- Foreground service + foreground service (media playback)
  (FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK): background
  mode runs as a media-playback foreground service so incoming party
  audio keeps playing with the app closed / screen off.
- Notifications (POST_NOTIFICATIONS, Android 13+): shows the persistent
  background-mode notification with its Stop action.
- Wake lock (WAKE_LOCK): partial wake lock while background mode is on,
  so the CPU does not sleep through incoming audio (12-hour timeout).

## Build

`./build.sh` — manual aapt2 -> javac -> d8 -> zipalign -> apksigner
pipeline, reusing the JDK 17 + Android SDK 34 toolchain in
`../binaural-beats-android/tools/`. Output:
`../your_files/push-to-talk/PushToTalk.apk` (debug-signed, for
sideloading on your own phone, not Play Store distribution).

New custom launcher icon (walkie-talkie), including an adaptive icon for Android 8+.
