package com.mike.binauralbeats;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

public class MainActivity extends Activity {

    // Bands: name, min Hz, max Hz, default Hz
    private static final String[] BAND_NAMES = {"Delta", "Theta", "Alpha", "Beta", "Gamma"};
    private static final double[] BAND_MIN = {0.5, 4.0, 8.0, 13.0, 30.0};
    private static final double[] BAND_MAX = {4.0, 8.0, 13.0, 30.0, 50.0};
    private static final double[] BAND_DEFAULT = {2.0, 6.0, 10.0, 18.0, 40.0};
    private static final String[] BAND_DESC = {
            "0.5-4 Hz - deep sleep",
            "4-8 Hz - meditation, drowsiness",
            "8-13 Hz - relaxed focus",
            "13-30 Hz - alert focus",
            "30-50 Hz - high mental activity"
    };

    private static final String[] TIMER_LABELS = {
            "Infinite", "5 minutes", "10 minutes", "15 minutes", "20 minutes",
            "30 minutes", "45 minutes", "60 minutes", "90 minutes", "Custom..."
    };
    private static final int[] TIMER_MINUTES = {0, 5, 10, 15, 20, 30, 45, 60, 90, -1};

    private TextView beatLabel;
    private TextView carrierLabel;
    private TextView freqLabel;
    private TextView volumeLabel;
    private TextView statusLabel;
    private TextView audioStatusLabel;
    private TextView countdownLabel;
    private SeekBar beatSeek;
    private SeekBar carrierSeek;
    private SeekBar volumeSeek;
    private Spinner waveformSpinner;
    private Spinner timerSpinner;
    private EditText customMinutes;
    private Button playPauseButton;
    private Button stopButton;
    private final Button[] bandButtons = new Button[5];

    private volatile double beatHz = 10.0;
    private volatile double carrierHz = 400.0;
    private volatile double volume = 0.85;
    private volatile int waveform = 0; // 0 sine, 1 triangle, 2 soft square

    private AudioEngine engine;
    private AudioManager audioManager;
    private volatile boolean testToneRunning = false;
    private Thread testToneThread;
    private ToneGenerator toneGenerator;
    private MediaPlayer mediaPlayer;
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {};
    private boolean playing = false;
    private boolean paused = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long timerEndMs = 0L;       // 0 = infinite / not running
    private long timerRemainingMs = 0L; // stored while paused
    private boolean fadingOut = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateCountdown();
            if (playing) handler.postDelayed(this, 250);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        buildUi();
        updateLabels();
        highlightBand();
    }

    private TextView label(String text, float size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 18, 0, 6);
        return t;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(18, 18, 28));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);
        scroll.addView(root);

        TextView title = label("Binaural Beats", 32, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 4);
        root.addView(title, matchWrap());

        TextView sub = label("Use headphones - a different tone plays in each ear.", 14, false);
        sub.setGravity(Gravity.CENTER);
        sub.setTextColor(Color.rgb(190, 190, 210));
        root.addView(sub, matchWrap());

        Button helpButton = new Button(this);
        helpButton.setText("Help");
        helpButton.setTextSize(16);
        helpButton.setAllCaps(false);
        LinearLayout.LayoutParams helpLp = matchWrap();
        helpLp.setMargins(6, 12, 6, 6);
        helpButton.setLayoutParams(helpLp);
        helpButton.setOnClickListener(v -> showHelp());
        root.addView(helpButton);

        root.addView(label("Brainwave band", 18, true), matchWrap());

        // Two rows of band buttons: Delta Theta Alpha / Beta Gamma
        int[][] rows = {{0, 1, 2}, {3, 4}};
        for (int[] row : rows) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int idx : row) {
                final int i = idx;
                Button b = new Button(this);
                b.setText(BAND_NAMES[i] + "\n" + BAND_DESC[i]);
                b.setTextSize(13);
                b.setAllCaps(false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(6, 6, 6, 6);
                b.setLayoutParams(lp);
                b.setOnClickListener(v -> {
                    beatHz = BAND_DEFAULT[i];
                    beatSeek.setProgress(beatToProgress(beatHz));
                    updateLabels();
                    highlightBand();
                });
                bandButtons[i] = b;
                line.addView(b);
            }
            root.addView(line, matchWrap());
        }

        beatLabel = label("", 16, false);
        root.addView(beatLabel, matchWrap());
        beatSeek = new SeekBar(this);
        beatSeek.setMax(495); // 0.5 to 50.0 Hz in 0.1 steps
        beatSeek.setProgress(beatToProgress(beatHz));
        beatSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                beatHz = 0.5 + p / 10.0;
                updateLabels();
                highlightBand();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(beatSeek, matchWrap());

        carrierLabel = label("", 16, false);
        root.addView(carrierLabel, matchWrap());
        carrierSeek = new SeekBar(this);
        carrierSeek.setMax(540); // 60 to 600 Hz
        carrierSeek.setProgress((int) carrierHz - 60);
        carrierSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                carrierHz = 60 + p;
                updateLabels();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(carrierSeek, matchWrap());

        freqLabel = label("", 14, false);
        freqLabel.setTextColor(Color.rgb(190, 190, 210));
        root.addView(freqLabel, matchWrap());

        root.addView(label("Tone (waveform)", 16, false), matchWrap());
        waveformSpinner = new Spinner(this);
        waveformSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Sine (smooth)", "Triangle (mellow)", "Square (soft, brighter)"}));
        waveformSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                waveform = pos;
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        root.addView(waveformSpinner, matchWrap());

        volumeLabel = label("", 16, false);
        root.addView(volumeLabel, matchWrap());
        volumeSeek = new SeekBar(this);
        volumeSeek.setMax(100);
        volumeSeek.setProgress(85);
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                volume = p / 100.0;
                updateLabels();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(volumeSeek, matchWrap());

        root.addView(label("Timer", 16, false), matchWrap());
        timerSpinner = new Spinner(this);
        timerSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, TIMER_LABELS));
        timerSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                customMinutes.setVisibility(
                        TIMER_MINUTES[pos] == -1 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        root.addView(timerSpinner, matchWrap());

        customMinutes = new EditText(this);
        customMinutes.setHint("Custom minutes (e.g. 25)");
        customMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        customMinutes.setTextColor(Color.WHITE);
        customMinutes.setHintTextColor(Color.rgb(150, 150, 170));
        customMinutes.setVisibility(View.GONE);
        root.addView(customMinutes, matchWrap());

        countdownLabel = label("", 22, true);
        countdownLabel.setGravity(Gravity.CENTER);
        root.addView(countdownLabel, matchWrap());

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(0, 24, 0, 0);

        playPauseButton = new Button(this);
        playPauseButton.setText("Play");
        playPauseButton.setTextSize(20);
        playPauseButton.setAllCaps(false);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f);
        lp1.setMargins(6, 6, 6, 6);
        playPauseButton.setLayoutParams(lp1);
        playPauseButton.setOnClickListener(v -> onPlayPause());
        controls.addView(playPauseButton);

        stopButton = new Button(this);
        stopButton.setText("Stop");
        stopButton.setTextSize(20);
        stopButton.setAllCaps(false);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.setMargins(6, 6, 6, 6);
        stopButton.setLayoutParams(lp2);
        stopButton.setOnClickListener(v -> stopPlayback());
        controls.addView(stopButton);
        root.addView(controls, matchWrap());

        statusLabel = label("Stopped", 14, false);
        statusLabel.setGravity(Gravity.CENTER);
        statusLabel.setTextColor(Color.rgb(190, 190, 210));
        root.addView(statusLabel, matchWrap());

        root.addView(label("Sound tests - try each one and note which you hear", 16, true), matchWrap());
        String[] testLabels = {
                "Test 1: AudioTrack tone (440 Hz)",
                "Test 2: System beep (music stream)",
                "Test 2b: System beep (alarm stream)",
                "Test 3: MediaPlayer tone (WAV file)"};
        for (int ti = 0; ti < testLabels.length; ti++) {
            final int which = ti;
            Button tb = new Button(this);
            tb.setText(testLabels[ti]);
            tb.setTextSize(15);
            tb.setAllCaps(false);
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(6, 6, 6, 6);
            tb.setLayoutParams(lp);
            tb.setOnClickListener(v -> {
                if (which == 0) playTestTone();
                else if (which == 1) playSystemBeep(AudioManager.STREAM_MUSIC, "music");
                else if (which == 2) playSystemBeep(AudioManager.STREAM_ALARM, "alarm");
                else playMediaPlayerTone();
            });
            root.addView(tb);
        }

        audioStatusLabel = label("Audio: not started yet. Tip: try Test 1, 2, 2b, 3 in order, with media volume up, and read back this yellow text.", 12, false);
        audioStatusLabel.setGravity(Gravity.START);
        audioStatusLabel.setTypeface(Typeface.MONOSPACE);
        audioStatusLabel.setTextColor(Color.rgb(255, 220, 130));
        root.addView(audioStatusLabel, matchWrap());

        setContentView(scroll);
    }

    private void showHelp() {
        String helpText =
                "Binaural Beats 1.4\n\n"
                + "How to use\n"
                + "\u2022 Headphones are recommended: a slightly different tone plays in each ear, and the difference is the beat you perceive.\n"
                + "\u2022 Pick a band \u2014 Delta, Theta, Alpha, Beta or Gamma \u2014 or fine-tune with the beat frequency slider.\n"
                + "\u2022 Adjust the carrier pitch to a tone that's comfortable to listen to, and choose a waveform and volume you like.\n"
                + "\u2022 Set a timer, or leave it on Infinite, then press Play. Pause/Resume and Stop are below the timer.\n"
                + "\u2022 No sound? Check your media volume, then try the sound test tones near the bottom of the main screen. If you're using Bluetooth headphones, power them off and back on (or disconnect and reconnect them), then try a test tone again.\n\n"
                + "Donationware\n"
                + "This app is donationware: free to use. If it helps you and you'd like to support it, donations are welcome. Get in touch at hutch2k@gmail.com";

        TextView message = new TextView(this);
        message.setText(helpText);
        message.setTextSize(16);
        message.setPadding(48, 32, 48, 16);

        Button emailButton = new Button(this);
        emailButton.setText("Email hutch2k@gmail.com");
        emailButton.setTextSize(16);
        emailButton.setAllCaps(false);
        LinearLayout.LayoutParams emailLp = matchWrap();
        emailLp.setMargins(48, 8, 48, 24);
        emailButton.setLayoutParams(emailLp);
        emailButton.setOnClickListener(v -> openEmail());

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(message, matchWrap());
        content.addView(emailButton);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);

        new AlertDialog.Builder(this)
                .setTitle("Help \u2014 Binaural Beats 1.4")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
    }

    private void openEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("mailto:hutch2k@gmail.com"));
        intent.putExtra(Intent.EXTRA_SUBJECT, "Binaural Beats \u2014 help / donation");
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this,
                    "No mail app found. You can email hutch2k@gmail.com",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this,
                    "Could not open a mail app. You can email hutch2k@gmail.com",
                    Toast.LENGTH_LONG).show();
        }
    }

    private int beatToProgress(double hz) {
        return (int) Math.round((hz - 0.5) * 10.0);
    }

    private int currentBandIndex() {
        for (int i = 0; i < BAND_NAMES.length; i++) {
            if (beatHz >= BAND_MIN[i] && (beatHz < BAND_MAX[i] || i == BAND_NAMES.length - 1)) {
                return i;
            }
        }
        return -1;
    }

    private void highlightBand() {
        int cur = currentBandIndex();
        for (int i = 0; i < bandButtons.length; i++) {
            if (bandButtons[i] == null) continue;
            bandButtons[i].setBackgroundColor(i == cur
                    ? Color.rgb(90, 70, 180) : Color.rgb(55, 55, 80));
            bandButtons[i].setTextColor(Color.WHITE);
        }
    }

    private void updateLabels() {
        int cur = currentBandIndex();
        String band = cur >= 0 ? BAND_NAMES[cur] : "";
        beatLabel.setText(String.format(Locale.US,
                "Beat frequency: %.1f Hz  (%s)", beatHz, band));
        carrierLabel.setText(String.format(Locale.US,
                "Carrier pitch: %.0f Hz", carrierHz));
        freqLabel.setText(String.format(Locale.US,
                "Left ear: %.1f Hz    Right ear: %.1f Hz",
                carrierHz - beatHz / 2.0, carrierHz + beatHz / 2.0));
        volumeLabel.setText("Volume: " + (int) Math.round(volume * 100) + "%");
    }

    private long selectedTimerMs() {
        int pos = timerSpinner.getSelectedItemPosition();
        int mins = TIMER_MINUTES[pos];
        if (mins == 0) return 0L; // infinite
        if (mins == -1) {
            try {
                int custom = Integer.parseInt(customMinutes.getText().toString().trim());
                if (custom <= 0) return 0L;
                return custom * 60_000L;
            } catch (NumberFormatException e) {
                return 0L;
            }
        }
        return mins * 60_000L;
    }

    private void setAudioStatus(String msg) {
        handler.post(() -> { if (audioStatusLabel != null) audioStatusLabel.setText(msg); });
    }
    private void setStatus(String msg) {
        handler.post(() -> { if (statusLabel != null) statusLabel.setText(msg); });
    }
    private String mediaVolumeText() {
        if (audioManager == null) return "media volume unknown";
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return "media volume " + cur + "/" + max;
    }
    private boolean checkMediaVolume() {
        if (audioManager == null) return true;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (cur == 0) {
            setAudioStatus("WARNING: Phone media volume is MUTED (0/" + max + ") - turn media volume UP, then press Play/Test tone again.");
            return false;
        }
        if (max > 0 && cur * 10 <= max) {
            setAudioStatus("WARNING: Phone media volume is very low (" + cur + "/" + max + ") - turn media volume up. Continuing anyway...");
        }
        return true;
    }
    @SuppressWarnings("deprecation")
    private void requestFocus() {
        if (audioManager != null) {
            int r = audioManager.requestAudioFocus(focusListener,
                    AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            if (r != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                setAudioStatus("Audio focus not granted (result " + r + "), " + mediaVolumeText() + " - trying to play anyway.");
            }
        }
    }
    @SuppressWarnings("deprecation")
    private void abandonFocus() {
        if (audioManager != null) {
            try { audioManager.abandonAudioFocus(focusListener); } catch (Exception ignored) {}
        }
    }


    // ---- Diagnostics: where is audio actually going? ----
    private int nativeSampleRate() {
        try {
            if (audioManager != null) {
                String v = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE);
                if (v != null) {
                    int r = Integer.parseInt(v.trim());
                    if (r >= 8000 && r <= 192000) return r;
                }
            }
        } catch (Exception ignored) {}
        return 44100;
    }
    private String nativeRateText() {
        String rate = null, frames = null;
        try {
            if (audioManager != null) {
                rate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE);
                frames = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER);
            }
        } catch (Exception ignored) {}
        return "Native output: sampleRate=" + rate + ", framesPerBuffer=" + frames
                + " (using " + nativeSampleRate() + " Hz)";
    }
    private String deviceTypeName(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE: return "builtin earpiece";
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: return "builtin speaker";
            case AudioDeviceInfo.TYPE_WIRED_HEADSET: return "wired headset (with mic)";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES: return "wired headphones";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: return "Bluetooth SCO (call audio)";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP: return "Bluetooth A2DP (media)";
            case AudioDeviceInfo.TYPE_HDMI: return "HDMI";
            case AudioDeviceInfo.TYPE_USB_DEVICE: return "USB device";
            case AudioDeviceInfo.TYPE_USB_ACCESSORY: return "USB accessory";
            case AudioDeviceInfo.TYPE_DOCK: return "dock";
            case AudioDeviceInfo.TYPE_TELEPHONY: return "telephony";
            case AudioDeviceInfo.TYPE_LINE_ANALOG: return "analog line";
            case AudioDeviceInfo.TYPE_LINE_DIGITAL: return "digital line";
            case AudioDeviceInfo.TYPE_AUX_LINE: return "aux line";
            case AudioDeviceInfo.TYPE_IP: return "IP";
            case AudioDeviceInfo.TYPE_BUS: return "bus";
            case AudioDeviceInfo.TYPE_USB_HEADSET: return "USB headset";
            case AudioDeviceInfo.TYPE_HEARING_AID: return "hearing aid";
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE: return "builtin speaker (safe)";
            case AudioDeviceInfo.TYPE_REMOTE_SUBMIX: return "remote submix";
            case AudioDeviceInfo.TYPE_BLE_HEADSET: return "Bluetooth LE headset";
            case AudioDeviceInfo.TYPE_BLE_SPEAKER: return "Bluetooth LE speaker";
            case AudioDeviceInfo.TYPE_HDMI_ARC: return "HDMI ARC";
            case AudioDeviceInfo.TYPE_HDMI_EARC: return "HDMI eARC";
            case AudioDeviceInfo.TYPE_DOCK_ANALOG: return "analog dock";
            default: return "type " + type;
        }
    }
    private String describeDevice(AudioDeviceInfo d) {
        if (d == null) return "null (no routed device reported)";
        String name = "";
        try {
            CharSequence pn = d.getProductName();
            if (pn != null) name = " \"" + pn + "\"";
        } catch (Exception ignored) {}
        return deviceTypeName(d.getType()) + name + " [id=" + d.getId()
                + ", sink=" + d.isSink() + "]";
    }
    private String routedText(AudioTrack track) {
        try {
            if (track != null) return describeDevice(track.getRoutedDevice());
        } catch (Throwable t) { return "getRoutedDevice error: " + t; }
        return "unknown";
    }
    private String diagnosticsText(String routedDesc) {
        StringBuilder b = new StringBuilder();
        b.append("Routed to: ").append(routedDesc).append("\n");
        b.append("Output devices:");
        try {
            AudioDeviceInfo[] devs = audioManager == null ? null
                    : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            if (devs == null || devs.length == 0) b.append(" (none reported)");
            else for (AudioDeviceInfo d : devs) b.append("\n  - ").append(describeDevice(d));
        } catch (Throwable t) { b.append(" error: ").append(t); }
        b.append("\n");
        if (audioManager != null) {
            int mv = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int mm = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int av = audioManager.getStreamVolume(AudioManager.STREAM_ALARM);
            int am = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            boolean mute = false;
            try { mute = audioManager.isStreamMute(AudioManager.STREAM_MUSIC); } catch (Exception ignored) {}
            b.append("Media volume ").append(mv).append("/").append(mm)
             .append(", media muted=").append(mute)
             .append(", alarm volume ").append(av).append("/").append(am).append("\n");
            b.append("Audio mode=").append(audioManager.getMode())
             .append(" (0=normal,2=in call,3=in communication)")
             .append(", ringerMode=").append(audioManager.getRingerMode())
             .append(" (0=silent,1=vibrate,2=normal)")
             .append(", musicActive=").append(audioManager.isMusicActive()).append("\n");
        }
        b.append(nativeRateText());
        b.append("\nApp volume ").append((int) Math.round(volume * 100)).append("%");
        return b.toString();
    }

    private void playTestTone() {
        if (playing) stopPlayback();
        stopAllTests();
        checkMediaVolume();
        requestFocus();
        testToneRunning = true;
        setStatus("Test 1: AudioTrack tone playing...");
        setAudioStatus("Test 1 (AudioTrack 440 Hz): starting...\n" + diagnosticsText("not started yet"));
        testToneThread = new Thread(() -> {
            AudioTrack track = null;
            try {
                final int sampleRate = nativeSampleRate();
                int minBuf = AudioTrack.getMinBufferSize(sampleRate,
                        AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                int bufSize = Math.max(minBuf, 8192);
                track = createTrack(sampleRate, bufSize);
                if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) {
                    int st = track == null ? -999 : track.getState();
                    setAudioStatus("ERROR: Test tone AudioTrack failed to initialize. state=" + st
                            + ", sampleRate=" + sampleRate + ", buffer=" + bufSize + ", minBuffer=" + minBuf
                            + ", " + mediaVolumeText());
                    setStatus("Test tone failed - see audio status below");
                    return;
                }
                track.setVolume(1.0f);
                track.play();
                short[] buffer = new short[1024 * 2];
                double phase = 0.0;
                double inc = 2.0 * Math.PI * 440.0 / sampleRate;
                long totalFrames = sampleRate * 3L;
                long done = 0;
                int writeCount = 0;
                double amp = Math.max(0.05, volume) * 0.9;
                while (testToneRunning && done < totalFrames) {
                    int frames = (int) Math.min(1024, totalFrames - done);
                    // fade in/out 50ms
                    for (int i = 0; i < frames; i++) {
                        long pos = done + i;
                        double env = Math.min(1.0, Math.min(pos, totalFrames - pos) / (sampleRate * 0.05));
                        short v = (short) (Math.sin(phase) * amp * env * Short.MAX_VALUE);
                        buffer[i*2] = v;
                        buffer[i*2+1] = v;
                        phase += inc;
                        if (phase > 2*Math.PI) phase -= 2*Math.PI;
                    }
                    int written = track.write(buffer, 0, frames * 2, AudioTrack.WRITE_BLOCKING);
                    if (written < 0) {
                        setAudioStatus("ERROR: Test tone write failed, error code " + written
                                + " (-3=invalid operation, -6=dead object). " + mediaVolumeText());
                        setStatus("Test tone error - see audio status below");
                        return;
                    }
                    done += frames;
                    writeCount++;
                    if (writeCount == 2 || writeCount == 40) {
                        setAudioStatus("Test 1 (AudioTrack 440 Hz): playing. state=" + track.getState()
                                + ", playState=" + track.getPlayState() + " (3=playing), "
                                + sampleRate + " Hz, buffer=" + bufSize + " bytes\n"
                                + diagnosticsText(routedText(track)));
                    }
                }
                setStatus("Test 1 finished - did you hear it?");
                setAudioStatus("Test 1 (AudioTrack) finished. If silent, try Test 2 / 2b / 3.\n"
                        + diagnosticsText(routedText(track)));
            } catch (Throwable t) {
                setAudioStatus("ERROR: Test tone exception: " + t);
                setStatus("Test tone error - see audio status below");
            } finally {
                testToneRunning = false;
                if (track != null) {
                    try { track.pause(); track.flush(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
                abandonFocus();
            }
        }, "test-tone");
        testToneThread.start();
    }
    private void stopTestTone() {
        testToneRunning = false;
        if (testToneThread != null) {
            try { testToneThread.join(300); } catch (InterruptedException ignored) {}
            testToneThread = null;
        }
    }

    private void stopToneGenerator() {
        if (toneGenerator != null) {
            try { toneGenerator.stopTone(); } catch (Exception ignored) {}
            try { toneGenerator.release(); } catch (Exception ignored) {}
            toneGenerator = null;
        }
    }
    private void stopMediaPlayer() {
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); } catch (Exception ignored) {}
            try { mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }
    private void stopAllTests() {
        stopTestTone();
        stopToneGenerator();
        stopMediaPlayer();
    }

    private void playSystemBeep(final int stream, final String streamName) {
        if (playing) stopPlayback();
        stopAllTests();
        checkMediaVolume();
        requestFocus();
        setStatus("Test 2" + (stream == AudioManager.STREAM_ALARM ? "b" : "")
                + ": system beep (" + streamName + " stream)...");
        try {
            toneGenerator = new ToneGenerator(stream, 100);
            boolean ok = toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 2000);
            setAudioStatus("Test 2" + (stream == AudioManager.STREAM_ALARM ? "b" : "")
                    + " (ToneGenerator, " + streamName + " stream, volume 100): startTone returned "
                    + ok + "\n" + diagnosticsText("n/a for ToneGenerator"));
            final ToneGenerator tg = toneGenerator;
            handler.postDelayed(() -> {
                if (toneGenerator == tg) {
                    stopToneGenerator();
                    abandonFocus();
                    setStatus("System beep (" + streamName + ") finished - did you hear it?");
                }
            }, 2600);
        } catch (Throwable t) {
            setAudioStatus("ERROR: ToneGenerator (" + streamName + ") exception: " + t
                    + "\n" + diagnosticsText("n/a"));
            setStatus("System beep error - see yellow text");
            stopToneGenerator();
            abandonFocus();
        }
    }

    private File writeTestWav() throws Exception {
        int sampleRate = nativeSampleRate();
        int seconds = 3;
        int frames = sampleRate * seconds;
        int dataBytes = frames * 2 * 2; // stereo PCM16
        File f = new File(getCacheDir(), "test440.wav");
        try (FileOutputStream out = new FileOutputStream(f)) {
            // WAV header
            writeAscii(out, "RIFF"); writeIntLE(out, 36 + dataBytes);
            writeAscii(out, "WAVE"); writeAscii(out, "fmt ");
            writeIntLE(out, 16); writeShortLE(out, 1); writeShortLE(out, 2);
            writeIntLE(out, sampleRate); writeIntLE(out, sampleRate * 4);
            writeShortLE(out, 4); writeShortLE(out, 16);
            writeAscii(out, "data"); writeIntLE(out, dataBytes);
            double phase = 0.0;
            double inc = 2.0 * Math.PI * 440.0 / sampleRate;
            double amp = Math.max(0.05, volume) * 0.9;
            byte[] chunk = new byte[4096 * 4];
            int filled = 0;
            for (int i = 0; i < frames; i++) {
                double env = Math.min(1.0, Math.min(i, frames - i) / (sampleRate * 0.05));
                short v = (short) (Math.sin(phase) * amp * env * Short.MAX_VALUE);
                phase += inc;
                if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
                for (int ch = 0; ch < 2; ch++) {
                    chunk[filled++] = (byte) (v & 0xff);
                    chunk[filled++] = (byte) ((v >> 8) & 0xff);
                }
                if (filled == chunk.length) { out.write(chunk); filled = 0; }
            }
            if (filled > 0) out.write(chunk, 0, filled);
        }
        return f;
    }
    private void writeAscii(FileOutputStream o, String s) throws Exception { o.write(s.getBytes("US-ASCII")); }
    private void writeIntLE(FileOutputStream o, int v) throws Exception {
        o.write(v & 0xff); o.write((v >> 8) & 0xff); o.write((v >> 16) & 0xff); o.write((v >> 24) & 0xff);
    }
    private void writeShortLE(FileOutputStream o, int v) throws Exception {
        o.write(v & 0xff); o.write((v >> 8) & 0xff);
    }

    private void playMediaPlayerTone() {
        if (playing) stopPlayback();
        stopAllTests();
        checkMediaVolume();
        requestFocus();
        setStatus("Test 3: MediaPlayer tone playing...");
        try {
            File wav = writeTestWav();
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mediaPlayer.setDataSource(wav.getAbsolutePath());
            mediaPlayer.setVolume(1.0f, 1.0f);
            mediaPlayer.setOnPreparedListener(mp -> {
                mp.start();
                String routed = "unknown (needs Android 9+)";
                if (Build.VERSION.SDK_INT >= 28) {
                    try { routed = describeDevice(mp.getRoutedDevice()); }
                    catch (Throwable t) { routed = "getRoutedDevice error: " + t; }
                }
                setAudioStatus("Test 3 (MediaPlayer WAV 440 Hz): playing, file=" + wav.getName()
                        + " (" + wav.length() + " bytes)\n" + diagnosticsText(routed));
            });
            mediaPlayer.setOnCompletionListener(mp -> {
                setStatus("Test 3 finished - did you hear it?");
                setAudioStatus("Test 3 (MediaPlayer) finished OK. If silent but Test 2 was audible, "
                        + "media routing/volume is the issue.\n" + diagnosticsText("playback finished"));
                stopMediaPlayer();
                abandonFocus();
            });
            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                setStatus("Test 3 error - see yellow text");
                setAudioStatus("ERROR: MediaPlayer error what=" + what + ", extra=" + extra
                        + "\n" + diagnosticsText("error"));
                stopMediaPlayer();
                abandonFocus();
                return true;
            });
            setAudioStatus("Test 3 (MediaPlayer WAV 440 Hz): preparing...\n"
                    + diagnosticsText("not started yet"));
            mediaPlayer.prepareAsync();
        } catch (Throwable t) {
            setAudioStatus("ERROR: MediaPlayer test exception: " + t + "\n" + diagnosticsText("error"));
            setStatus("Test 3 error - see yellow text");
            stopMediaPlayer();
            abandonFocus();
        }
    }

    private AudioTrack createTrack(int sampleRate, int bufSize) {
        AudioTrack t = null;
        try {
            t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (t.getState() == AudioTrack.STATE_INITIALIZED) return t;
            setAudioStatus("Audio: Builder track not initialized (state=" + t.getState() + "), trying classic STREAM_MUSIC track...");
            try { t.release(); } catch (Exception ignored) {}
        } catch (Throwable e) {
            setAudioStatus("Audio: Builder track failed (" + e + "), trying classic STREAM_MUSIC track...");
            if (t != null) try { t.release(); } catch (Exception ignored) {}
        }
        // Widely-compatible fallback
        return new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT,
                bufSize, AudioTrack.MODE_STREAM);
    }

    private void onPlayPause() {
        if (!playing) {
            startPlayback();
        } else if (!paused) {
            paused = true;
            if (engine != null) engine.setPaused(true);
            if (timerEndMs > 0) {
                timerRemainingMs = Math.max(0, timerEndMs - System.currentTimeMillis());
                timerEndMs = 0;
            }
            playPauseButton.setText("Resume");
            statusLabel.setText("Paused");
            updateCountdown();
        } else {
            checkMediaVolume();
            requestFocus();
            paused = false;
            if (engine != null) engine.setPaused(false);
            if (timerRemainingMs > 0) {
                timerEndMs = System.currentTimeMillis() + timerRemainingMs;
                timerRemainingMs = 0;
            }
            playPauseButton.setText("Pause");
            statusLabel.setText("Playing");
        }
    }

    private void startPlayback() {
        stopTestTone();
        checkMediaVolume();
        requestFocus();
        setAudioStatus("Audio: starting... " + mediaVolumeText()
                + ", app volume " + (int)Math.round(volume*100) + "%, carrier " + (int)carrierHz + " Hz");
        stopEngine();
        fadingOut = false;
        engine = new AudioEngine();
        engine.start();
        playing = true;
        paused = false;
        long timerMs = selectedTimerMs();
        timerEndMs = timerMs > 0 ? System.currentTimeMillis() + timerMs : 0L;
        timerRemainingMs = 0;
        playPauseButton.setText("Pause");
        statusLabel.setText(timerMs > 0 ? "Playing (timer set)" : "Playing (infinite)");
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private void stopPlayback() {
        stopAllTests();
        abandonFocus();
        playing = false;
        paused = false;
        fadingOut = false;
        timerEndMs = 0;
        timerRemainingMs = 0;
        handler.removeCallbacks(tick);
        stopEngine();
        playPauseButton.setText("Play");
        statusLabel.setText("Stopped");
        countdownLabel.setText("");
    }

    private void stopEngine() {
        if (engine != null) {
            engine.shutdown();
            engine = null;
        }
    }

    private void updateCountdown() {
        if (!playing) {
            countdownLabel.setText("");
            return;
        }
        if (paused) {
            if (timerRemainingMs > 0) {
                countdownLabel.setText(formatRemaining(timerRemainingMs) + "  (paused)");
            } else {
                countdownLabel.setText("Infinite  (paused)");
            }
            return;
        }
        if (timerEndMs == 0) {
            countdownLabel.setText("Infinite");
            return;
        }
        long remaining = timerEndMs - System.currentTimeMillis();
        if (remaining <= 0) {
            // Fade out over the last moment, then stop cleanly.
            if (!fadingOut) {
                fadingOut = true;
                if (engine != null) engine.fadeOutAndStop(() -> handler.post(this::stopPlayback));
                countdownLabel.setText("0:00");
                statusLabel.setText("Timer finished");
            }
            return;
        }
        // Begin a gentle fade in the final 5 seconds.
        if (remaining <= 5000 && engine != null) {
            engine.setFadeFactor(remaining / 5000.0);
        }
        countdownLabel.setText(formatRemaining(remaining));
    }

    private String formatRemaining(long ms) {
        long totalSec = (ms + 999) / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        stopAllTests();
        stopEngine();
        abandonFocus();
        super.onDestroy();
    }

    // ---- Stereo audio engine: separate left/right tones via AudioTrack ----
    private class AudioEngine extends Thread {
        private volatile boolean running = true;
        private volatile boolean enginePaused = false;
        private volatile double fadeFactor = 1.0;
        private volatile boolean fadeOutRequested = false;
        private Runnable onFadeDone;
        private AudioTrack track;

        void setPaused(boolean p) { enginePaused = p; }
        void setFadeFactor(double f) { fadeFactor = Math.max(0.0, Math.min(1.0, f)); }

        void fadeOutAndStop(Runnable done) {
            onFadeDone = done;
            fadeOutRequested = true;
        }

        void shutdown() {
            running = false;
            interrupt();
            try { join(500); } catch (InterruptedException ignored) {}
        }

        @Override
        public void run() {
            final int sampleRate = nativeSampleRate();
            final int frames = 1024;
            try {
                int minBuf = AudioTrack.getMinBufferSize(sampleRate,
                        AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                if (minBuf <= 0) {
                    setAudioStatus("ERROR: getMinBufferSize failed, code " + minBuf + ". " + mediaVolumeText());
                    setStatus("Audio error - see audio status below");
                    return;
                }
                int bufSize = Math.max(minBuf, frames * 4 * 4);
                track = createTrack(sampleRate, bufSize);
                if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) {
                    int st = track == null ? -999 : track.getState();
                    setAudioStatus("ERROR: AudioTrack failed to initialize. state=" + st
                            + " (1=initialized), sampleRate=" + sampleRate
                            + ", buffer=" + bufSize + ", minBuffer=" + minBuf
                            + ", " + mediaVolumeText());
                    setStatus("Audio error - see audio status below");
                    if (track != null) { try { track.release(); } catch (Exception ignored) {} track = null; }
                    return;
                }
                track.setVolume(1.0f);
                track.play();
                if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                    setAudioStatus("WARNING: AudioTrack playState=" + track.getPlayState()
                            + " (3=playing), state=" + track.getState() + ", "
                            + sampleRate + " Hz, buffer=" + bufSize + ", " + mediaVolumeText());
                }

                short[] buffer = new short[frames * 2];
                double phaseL = 0.0;
                double phaseR = 0.0;
                double gain = 0.0;
                double fadeGain = 1.0;
                int writeCount = 0;

                while (running) {
                    double beat = beatHz;
                    double carrier = carrierHz;
                    double freqL = Math.max(20.0, carrier - beat / 2.0);
                    double freqR = carrier + beat / 2.0;
                    double incL = 2.0 * Math.PI * freqL / sampleRate;
                    double incR = 2.0 * Math.PI * freqR / sampleRate;
                    int wave = waveform;
                    double targetGain = (enginePaused || fadeOutRequested) ? 0.0 : volume * 0.9;

                    for (int i = 0; i < frames; i++) {
                        gain += (targetGain - gain) * 0.002;
                        if (fadeOutRequested) {
                            fadeGain = Math.max(0.0, fadeGain - 1.0 / (sampleRate * 1.5));
                        }
                        double amp = gain * fadeFactor * fadeGain;
                        double left = waveformValue(wave, phaseL) * amp;
                        double right = waveformValue(wave, phaseR) * amp;
                        buffer[i * 2] = (short) (clamp(left) * Short.MAX_VALUE);
                        buffer[i * 2 + 1] = (short) (clamp(right) * Short.MAX_VALUE);
                        phaseL += incL;
                        if (phaseL > 2.0 * Math.PI) phaseL -= 2.0 * Math.PI;
                        phaseR += incR;
                        if (phaseR > 2.0 * Math.PI) phaseR -= 2.0 * Math.PI;
                    }
                    int written = track.write(buffer, 0, buffer.length, AudioTrack.WRITE_BLOCKING);
                    if (written < 0) {
                        setAudioStatus("ERROR: AudioTrack write failed, error code " + written
                                + " (-3=invalid operation, -6=dead object), state=" + track.getState()
                                + ", playState=" + track.getPlayState() + ", " + mediaVolumeText());
                        setStatus("Audio error - see audio status below");
                        break;
                    }
                    writeCount++;
                    if (written > 0 && (writeCount == 2 || writeCount == 50 || writeCount % 500 == 0)) {
                        setAudioStatus("Audio: OK - playing. state=" + track.getState()
                                + ", playState=" + track.getPlayState() + " (3=playing), "
                                + sampleRate + " Hz, buffer=" + bufSize + " bytes, wrote "
                                + written + " samples\n" + diagnosticsText(routedText(track)));
                    }
                    if (fadeOutRequested && fadeGain <= 0.0) {
                        break;
                    }
                }
            } catch (Throwable t) {
                setAudioStatus("ERROR: Audio engine exception: " + t + ". " + mediaVolumeText());
                setStatus("Audio error - see audio status below");
            } finally {
                if (track != null) {
                    try { track.pause(); track.flush(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                    track = null;
                }
                if (fadeOutRequested && onFadeDone != null) {
                    Runnable done = onFadeDone;
                    onFadeDone = null;
                    done.run();
                }
            }
        }

        private double clamp(double v) {
            return Math.max(-1.0, Math.min(1.0, v));
        }

        private double waveformValue(int wave, double phase) {
            double s = Math.sin(phase);
            switch (wave) {
                case 1: // triangle
                    return (2.0 / Math.PI) * Math.asin(s);
                case 2: // soft square (reduced amplitude, less harsh)
                    return Math.signum(s) * 0.45;
                default: // sine
                    return s;
            }
        }
    }
}
