# Push to Talk (native Android)

Internet walkie-talkie: hold the big button to talk, release to listen.
Everyone connected to the same channel code hears each other.

- Package: `com.mike.pushtotalk`, version 1.1 (versionCode 2)
- minSdk 23 (Android 6.0), targetSdk 34
- No account and no server of ours: audio goes through a public MQTT
  broker (`broker.emqx.io:1883`, fallback `test.mosquitto.org:1883`)
  using a minimal MQTT 3.1.1 client written in Java in this project.
- Audio: microphone 16 kHz mono PCM16, streamed in ~30 ms chunks,
  half-duplex (you don't hear others while you hold the button).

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

Keep the app open in the foreground while using it (v1 has no
background/foreground service).

## Tests built in

- **Test tone**: plays a 440 Hz beep through the speaker/headphones.
- **Mic test**: records 3 seconds locally and plays it back (no network).
  Use these to isolate mic/speaker problems from network problems.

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

## Build

`./build.sh` — manual aapt2 -> javac -> d8 -> zipalign -> apksigner
pipeline, reusing the JDK 17 + Android SDK 34 toolchain in
`../binaural-beats-android/tools/`. Output:
`../your_files/push-to-talk/PushToTalk.apk` (debug-signed, for
sideloading on your own phone, not Play Store distribution).
