package com.mike.pushtotalk;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {

    private static final String HELP_EMAIL = "hutch2k@gmail.com";
    private static final String APP_VERSION = "Push to Talk 1.5";
    private static final int REQ_RECORD = 42;
    private static final int REQ_NOTIFICATIONS = 43;
    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME_SAMPLES = 480; // 30 ms at 16 kHz
    private static final String[] BROKERS = {"broker.emqx.io", "test.mosquitto.org"};
    private static final int BROKER_PORT = 1883;
    private static final String PREFS = "ptt";
    private static final String[] WORDS = {
            "amber", "anchor", "apple", "arrow", "aspen", "atlas", "bacon", "badge",
            "bamboo", "banjo", "basil", "beacon", "birch", "bison", "blazer", "breeze",
            "brick", "bridge", "brook", "cabin", "cactus", "candle", "canyon", "cedar",
            "cherry", "cipher", "citrus", "clover", "cobalt", "comet", "compass", "copper",
            "coral", "cosmos", "cricket", "crystal", "daisy", "delta", "desert", "diamond",
            "dolphin", "dragon", "eagle", "ember", "falcon", "fern", "fjord", "flint",
            "forest", "fossil", "garnet", "ginger", "glacier", "granite", "harbor", "hazel",
            "heron", "hickory", "honey", "horizon", "indigo", "iris", "ivory", "jade",
            "jasmine", "juniper", "karma", "kayak", "kestrel", "lagoon", "lantern", "laurel",
            "lava", "lemon", "lighthouse", "lilac", "linen", "lion", "lotus", "lunar",
            "magnet", "mango", "maple", "marble", "meadow", "mercury", "mesa", "meteor",
            "mint", "mist", "monsoon", "mosaic", "moss", "nectar", "nickel", "nomad",
            "oasis", "ocean", "olive", "onyx", "opal", "orbit", "orchid", "osprey",
            "otter", "palm", "panda", "papaya", "pebble", "pepper", "pine", "pioneer",
            "plaza", "plum", "polar", "pond", "poppy", "prairie", "quartz", "quiver",
            "radar", "rain", "raven", "reef", "ridge", "river", "robin", "rocket",
            "saffron", "sage", "salmon", "sapphire", "sequoia", "shadow", "sierra", "silver",
            "solar", "sparrow", "spruce", "stone", "storm", "summit", "sunset", "tango",
            "teak", "tempest", "thistle", "tide", "tiger", "timber", "topaz", "tulip",
            "tundra", "turquoise", "valley", "velvet", "violet", "voyager", "walnut", "willow",
            "winter", "wren", "zephyr", "zinnia"
    };

    private final SecureRandom random = new SecureRandom();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private EditText displayNameField;
    private EditText partyNameField;
    private EditText partyCodeField;
    private Spinner partySpinner;
    private Button connectButton;
    private Button backgroundButton;
    private Button pttButton;
    private TextView statusLabel;
    private TextView participantsLabel;
    private TextView receivingLabel;
    private TextView volumeLabel;

    private AudioManager audioManager;
    private SharedPreferences prefs;
    private PttEngine engine;
    private volatile boolean testRunning = false;

    private final List<Party> savedParties = new ArrayList<>();
    private ArrayAdapter<String> partyAdapter;

    private final PttEngine.Listener engineListener = () -> handler.post(this::syncUiFromEngine);

    private static class Party {
        String name;
        String code;
        Party(String n, String c) { name = n; code = c; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        engine = PttEngine.get(this);
        loadParties();
        buildUi();
        engine.addListener(engineListener);
        syncUiFromEngine();
        if (!hasMicPermission()) {
            engine.setError("Microphone permission not granted yet - tap Allow microphone, or hold the talk button and accept the prompt.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-bind to the running engine/service state without reconnecting.
        if (engine != null) syncUiFromEngine();
    }

    /** Reflect engine/service state in the UI (party, members, status). */
    private void syncUiFromEngine() {
        if (engine == null || connectButton == null) return;
        connectButton.setText(engine.isWantConnected() ? "Disconnect" : "Connect");
        if (backgroundButton != null) {
            backgroundButton.setText(PttService.isRunning()
                    ? "Run in background: ON (tap to turn off)"
                    : "Run in background: OFF (tap to turn on)");
        }
        if (engine.isWantConnected()) {
            // Never overwrite a field the user is typing in: in 1.4 a
            // presence update could revert a half-entered party code
            // back to the connected party's code, so joining a
            // different party while connected silently failed.
            if (!partyNameField.hasFocus()
                    && !engine.getPartyName().isEmpty()
                    && !engine.getPartyName().equals(partyNameField.getText().toString())) {
                partyNameField.setText(engine.getPartyName());
            }
            if (!partyCodeField.hasFocus()
                    && !engine.getPartyCode().isEmpty()
                    && !PartyCode.format(engine.getPartyCode())
                            .equals(partyCodeField.getText().toString())) {
                partyCodeField.setText(PartyCode.format(engine.getPartyCode()));
            }
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (engine.isTransmitting()) {
            pttButton.setText("Talking... release to stop");
            pttButton.setBackgroundColor(Color.rgb(200, 45, 45));
            receivingLabel.setText("You are talking");
        } else {
            pttButton.setText("Hold to talk");
            pttButton.setBackgroundColor(Color.rgb(45, 110, 200));
            receivingLabel.setText(engine.getReceivingFrom().isEmpty()
                    ? "" : "Receiving from " + engine.getReceivingFrom());
        }
        updateParticipantsLabel();
        updateStatus();
    }

    // ---------------- UI ----------------

    private TextView label(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 20, 0, 6);
        return t;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private Button button(String text, float size) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(size);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(6, 8, 6, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout row(Button... buttons) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        for (Button b : buttons) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(6, 8, 6, 8);
            b.setLayoutParams(lp);
            line.addView(b);
        }
        return line;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.rgb(150, 155, 175));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setSingleLine(true);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(6, 4, 6, 4);
        e.setLayoutParams(lp);
        return e;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(16, 18, 28));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 44, 44, 44);
        scroll.addView(root);

        TextView title = label("Push to Talk", 32, true, Color.WHITE);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 2);
        root.addView(title, matchWrap());

        TextView sub = label("Internet walkie-talkie + party chat. Hold the button to talk, release to listen. Everyone in the same party hears you.",
                14, false, Color.rgb(190, 195, 215));
        sub.setGravity(Gravity.CENTER);
        root.addView(sub, matchWrap());

        Button helpBtn = button("Help", 18);
        helpBtn.setOnClickListener(v -> showHelp());
        root.addView(helpBtn);

        TextView privacy = label("Privacy: this uses a public internet relay and is NOT end-to-end encrypted. Anyone who knows the party code can join and listen, so treat the code like a password and don't use it for sensitive conversations.",
                13, false, Color.rgb(255, 205, 130));
        root.addView(privacy, matchWrap());

        root.addView(label("Your display name (shown to the party)", 16, true, Color.WHITE), matchWrap());
        displayNameField = field("e.g. Mike", prefs.getString("displayName", ""));
        root.addView(displayNameField);

        root.addView(label("Party", 18, true, Color.WHITE), matchWrap());
        root.addView(label("Party name (just a label on your phone - only the code has to match)", 14, false, Color.rgb(190, 195, 215)), matchWrap());
        partyNameField = field("e.g. Night Crew", prefs.getString("partyName", ""));
        root.addView(partyNameField);
        root.addView(label("Party code (the key - paste the whole invite or just the code)", 14, false, Color.rgb(190, 195, 215)), matchWrap());
        String savedCode = PartyCode.extract(prefs.getString("partyCode", ""));
        if (!PartyCode.isValid(savedCode)) savedCode = PartyCode.normalize(generateCode());
        partyCodeField = field("paste invite or party code here", PartyCode.format(savedCode));
        // Multi-line so a whole pasted invite block fits; the code is
        // extracted from it automatically.
        partyCodeField.setSingleLine(false);
        partyCodeField.setMaxLines(4);
        partyCodeField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(partyCodeField);

        Button createBtn = button("Create new party (new code)", 16);
        createBtn.setOnClickListener(v -> createParty());
        Button joinBtn = button("Join with code above", 16);
        joinBtn.setOnClickListener(v -> joinParty());
        root.addView(row(createBtn, joinBtn), matchWrap());

        Button shareBtn = button("Share party invite", 16);
        shareBtn.setOnClickListener(v -> shareInvite());
        Button saveBtn = button("Save this party", 16);
        saveBtn.setOnClickListener(v -> {
            Party p = currentPartyFromFields(true);
            if (p != null) {
                saveParty(p);
                engine.setError("Saved party \"" + p.name + "\".");
                updateStatus();
            }
        });
        root.addView(row(shareBtn, saveBtn), matchWrap());

        root.addView(label("Saved parties", 16, true, Color.WHITE), matchWrap());
        partySpinner = new Spinner(this);
        partyAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, new ArrayList<String>());
        partySpinner.setAdapter(partyAdapter);
        refreshPartySpinner();
        root.addView(partySpinner, matchWrap());

        Button openBtn = button("Open selected party", 16);
        openBtn.setOnClickListener(v -> openSelectedParty());
        Button deleteBtn = button("Delete selected", 16);
        deleteBtn.setOnClickListener(v -> deleteSelectedParty());
        root.addView(row(openBtn, deleteBtn), matchWrap());

        connectButton = button("Connect", 20);
        connectButton.setOnClickListener(v -> toggleConnect());
        root.addView(connectButton);

        backgroundButton = button("Run in background: OFF (tap to turn on)", 17);
        backgroundButton.setOnClickListener(v -> toggleBackgroundMode());
        root.addView(backgroundButton);
        root.addView(label("Background mode keeps you connected and able to hear the party with the app closed or screen off. "
                + "Turn it on here while the app is open, after connecting. A notification stays visible; tap it to come back and talk, "
                + "or use its Stop action to disconnect. Talking itself stays in the app.",
                13, false, Color.rgb(190, 195, 215)), matchWrap());
        Button batteryBtn = button("Battery settings (if background mode gets stopped)", 15);
        batteryBtn.setOnClickListener(v -> openBatterySettings());
        root.addView(batteryBtn);

        receivingLabel = label("", 18, true, Color.rgb(140, 255, 170));
        receivingLabel.setGravity(Gravity.CENTER);
        root.addView(receivingLabel, matchWrap());

        pttButton = new Button(this);
        pttButton.setText("Hold to talk");
        pttButton.setTextSize(26);
        pttButton.setAllCaps(false);
        pttButton.setTextColor(Color.WHITE);
        pttButton.setBackgroundColor(Color.rgb(45, 110, 200));
        LinearLayout.LayoutParams pttLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 360);
        pttLp.setMargins(6, 18, 6, 18);
        pttButton.setLayoutParams(pttLp);
        pttButton.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startTalking();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    stopTalking();
                    return true;
                default:
                    return true;
            }
        });
        root.addView(pttButton);

        participantsLabel = label("Party members: just you (connect to see who else is here)", 15, false, Color.rgb(200, 220, 255));
        root.addView(participantsLabel, matchWrap());

        volumeLabel = label("Volume: " + Math.round(engine.getVolume() * 100) + "%", 16, false, Color.WHITE);
        root.addView(volumeLabel, matchWrap());
        SeekBar volumeSeek = new SeekBar(this);
        volumeSeek.setMax(100);
        volumeSeek.setProgress((int) Math.round(engine.getVolume() * 100));
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                engine.setVolume(p / 100.0);
                volumeLabel.setText("Volume: " + p + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(volumeSeek, matchWrap());

        root.addView(label("Tests (isolate mic/speaker from network)", 16, true, Color.WHITE), matchWrap());
        Button toneBtn = button("Test tone (440 Hz)", 16);
        toneBtn.setOnClickListener(v -> playTestTone());
        Button micBtn = button("Mic test (record 3s, play back)", 16);
        micBtn.setOnClickListener(v -> runMicTest());
        root.addView(row(toneBtn, micBtn), matchWrap());

        Button permBtn = button("Allow microphone", 16);
        permBtn.setOnClickListener(v -> requestMicPermission());
        root.addView(permBtn);

        statusLabel = label("", 13, false, Color.rgb(255, 220, 130));
        statusLabel.setTypeface(Typeface.MONOSPACE);
        root.addView(statusLabel, matchWrap());

        setContentView(scroll);
    }

    // ---------------- Help ----------------

    private void showHelp() {
        String message =
                APP_VERSION + "\n\n"
                + "How to use\n"
                + "1. Enter your display name (shown to the party).\n"
                + "2. Allow microphone access when prompted, or tap \"Allow microphone\" near the bottom of the main screen.\n"
                + "3. To start a party, enter a party name and tap \"Create new party (new code)\", then tap \"Share party invite\" and send the invite to your people. "
                + "To join someone else's party, paste the whole invite (or just the code) into the party code box and tap \"Join with code above\". "
                + "The party name is only a label on your own phone - it does not have to match. Only the code matters, and case, spaces and hyphens in the code don't matter either.\n"
                + "4. Check the member list: the others should appear within a few seconds. Both phones should show the same \"party check\" (6 characters in the status) - "
                + "if the checks differ, you are in different parties, so re-paste the invite. The status also shows which server you are on; everyone should end up on the same one.\n"
                + "5. Hold the big \"Hold to talk\" button to talk and release it to listen. "
                + "It is half-duplex, so you won't hear others while you are holding the button.\n"
                + "6. To keep hearing the party with the app closed or the screen off, tap \"Run in background\" after connecting, "
                + "while the app is still open. A notification stays visible while background mode is on: tap it to come back and talk, "
                + "or use its Stop action to disconnect. Talking itself stays in the app. Background mode uses some battery, and some phones' "
                + "battery savers may stop it - if that happens, use the Battery settings button and allow Push to Talk to run unrestricted.\n\n"
                + "Important: everyone must update to 1.5\n"
                + "Version 1.5 fixes party joining (the code alone is the key, pasting the whole invite works, "
                + "members appear within seconds) on top of 1.4's clearer audio. Parties from older versions "
                + "do not carry over: everyone must install 1.5, then one person creates a fresh party and "
                + "shares the new invite, and everyone else joins with it.\n\n"
                + "Can't see each other in the party?\n"
                + "Compare the party check and the server name in the status on both phones - both must match. "
                + "Make sure both phones are on version 1.5, both say Connected, and the joiner pasted the "
                + "invite into the code box and tapped \"Join with code above\" (not Create, which makes a "
                + "brand-new party). Presence counts in the status show whether your phone is hearing the "
                + "other phone at all.\n\n"
                + "Privacy\n"
                + "Treat the party code like a password: anyone who knows it can join and listen. Audio goes through a public internet relay and is not end-to-end encrypted, so don't use it for sensitive conversations.\n\n"
                + "No audio?\n"
                + "Use \"Test tone (440 Hz)\" to check the speaker/headphones and \"Mic test\" to record 3 seconds and play it back. "
                + "That separates mic/speaker problems from connection problems. Also check media volume and Bluetooth/headphone routing.\n\n"
                + "Choppy audio?\n"
                + "The status line at the bottom shows live audio statistics: packets received, lost/concealed, late, "
                + "underruns, and the jitter buffer size. A few lost packets is normal and is smoothed over; "
                + "lots of late packets or underruns means a weak connection - try Wi-Fi instead of mobile data, "
                + "or move closer to the router. If it is still choppy, note those numbers and report them.\n\n"
                + "Donationware\n"
                + "This app is donationware: free to use. If it helps you and you'd like to support it, donations are welcome. Get in touch at " + HELP_EMAIL;

        TextView body = new TextView(this);
        body.setText(message);
        body.setTextSize(15);
        body.setPadding(48, 32, 48, 16);
        ScrollView helpScroll = new ScrollView(this);
        helpScroll.addView(body);

        new AlertDialog.Builder(this)
                .setTitle("Help - " + APP_VERSION)
                .setView(helpScroll)
                .setPositiveButton("Email " + HELP_EMAIL, (dialog, which) -> openHelpEmail())
                .setNegativeButton("Close", null)
                .show();
    }

    private void openHelpEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:" + HELP_EMAIL));
        intent.putExtra(Intent.EXTRA_SUBJECT, "Push to Talk \u2014 help / donation");
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this,
                    "No mail app found. You can email " + HELP_EMAIL + " directly.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- Parties ----------------

    private String generateCode() {
        StringBuilder sb = new StringBuilder();
        sb.append(WORDS[random.nextInt(WORDS.length)]).append('-');
        sb.append(WORDS[random.nextInt(WORDS.length)]).append('-');
        sb.append(10000 + random.nextInt(90000)).append('-');
        sb.append(WORDS[random.nextInt(WORDS.length)]).append('-');
        sb.append(1000 + random.nextInt(9000));
        return sb.toString();
    }

    private String randomHex(int n) {
        String chars = "0123456789abcdef";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
        return sb.toString();
    }

    private String displayName() {
        String n = displayNameField == null ? "" : displayNameField.getText().toString().trim();
        if (n.isEmpty()) n = "Guest-" + engine.getSenderId().substring(0, 4);
        if (n.length() > 24) n = n.substring(0, 24);
        return n.replace('|', ' ').replace('\n', ' ');
    }

    private Party currentPartyFromFields(boolean requireCode) {
        String rawCode = partyCodeField.getText().toString();
        String code = PartyCode.extract(rawCode);
        if (requireCode && !PartyCode.isValid(code)) {
            engine.setError("That party code doesn't look right. Paste the whole invite, "
                    + "or just the code from it, into the code box, then tap \"Join with code above\". "
                    + "The party name alone can't join a party - the code is the key.");
            updateStatus();
            return null;
        }
        String name = partyNameField.getText().toString().trim();
        if (name.isEmpty()) name = PartyCode.extractInviteName(rawCode);
        if (name.isEmpty()) name = "Party " + PartyCode.fingerprint(code);
        if (name.length() > 40) name = name.substring(0, 40);
        partyCodeField.setText(PartyCode.format(code));
        partyNameField.setText(name);
        return new Party(name, code);
    }

    private void createParty() {
        String name = partyNameField.getText().toString().trim();
        if (name.isEmpty()) name = "My Party";
        partyNameField.setText(name);
        // Create always makes a brand-new code. To join someone else's
        // party, paste their invite and tap "Join with code above".
        partyCodeField.setText(PartyCode.format(PartyCode.normalize(generateCode())));
        Party p = currentPartyFromFields(true);
        if (p == null) return;
        saveParty(p);
        persistCurrent(p);
        engine.setError("Created party \"" + p.name + "\" (party check "
                + PartyCode.fingerprint(p.code) + "). Tap \"Share party invite\" "
                + "and send it to your people; they paste it into the code box and tap Join.");
        connectToParty(p);
    }

    private void joinParty() {
        Party p = currentPartyFromFields(true);
        if (p == null) return;
        saveParty(p);
        persistCurrent(p);
        connectToParty(p);
    }

    private void shareInvite() {
        Party p = currentPartyFromFields(true);
        if (p == null) return;
        saveParty(p);
        persistCurrent(p);
        String text = "Join my Push to Talk party \"" + p.name + "\"\n"
                + "Party code: " + PartyCode.format(p.code) + "\n"
                + "Party check: " + PartyCode.fingerprint(p.code)
                + " (both phones should show this)\n\n"
                + "Open Push to Talk 1.5, paste this whole invite into the party code box "
                + "(or just the code), tap \"Join with code above\", wait for Connected, "
                + "then hold the talk button to speak. The party name is just a label - "
                + "only the code has to match. Keep the code private - anyone with it can join and listen.";
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, "Push to Talk party invite: " + p.name);
        intent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(intent, "Share party invite"));
    }

    private void loadParties() {
        savedParties.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("parties", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                // Normalise codes saved by older versions and drop
                // duplicates that only differed by case/hyphens.
                String code = PartyCode.extract(o.optString("code"));
                if (!PartyCode.isValid(code)) continue;
                boolean duplicate = false;
                for (Party existing : savedParties) {
                    if (existing.code.equals(code)) { duplicate = true; break; }
                }
                if (!duplicate) savedParties.add(new Party(o.optString("name"), code));
            }
        } catch (Exception ignored) {}
    }

    private void persistParties() {
        try {
            JSONArray arr = new JSONArray();
            for (Party p : savedParties) {
                JSONObject o = new JSONObject();
                o.put("name", p.name);
                o.put("code", p.code);
                arr.put(o);
            }
            prefs.edit().putString("parties", arr.toString()).apply();
        } catch (Exception ignored) {}
        refreshPartySpinner();
    }

    private void saveParty(Party p) {
        for (Party existing : savedParties) {
            if (existing.code.equals(p.code)) {
                existing.name = p.name;
                persistParties();
                selectPartyInSpinner(p.code);
                return;
            }
        }
        savedParties.add(p);
        persistParties();
        selectPartyInSpinner(p.code);
    }

    private void persistCurrent(Party p) {
        engine.setDisplayName(displayNameField.getText().toString());
        prefs.edit()
                .putString("partyName", p.name)
                .putString("partyCode", p.code)
                .putString("displayName", displayNameField.getText().toString().trim())
                .apply();
    }

    private void refreshPartySpinner() {
        if (partyAdapter == null) return;
        partyAdapter.clear();
        if (savedParties.isEmpty()) {
            partyAdapter.add("(no saved parties yet)");
        } else {
            for (Party p : savedParties) {
                partyAdapter.add(p.name + "  [check " + PartyCode.fingerprint(p.code) + "]");
            }
        }
        partyAdapter.notifyDataSetChanged();
    }

    private void selectPartyInSpinner(String code) {
        if (partySpinner == null) return;
        for (int i = 0; i < savedParties.size(); i++) {
            if (savedParties.get(i).code.equals(code)) {
                partySpinner.setSelection(i);
                return;
            }
        }
    }

    private Party selectedSavedParty() {
        if (savedParties.isEmpty() || partySpinner == null) return null;
        int pos = partySpinner.getSelectedItemPosition();
        if (pos < 0 || pos >= savedParties.size()) return null;
        return savedParties.get(pos);
    }

    private void openSelectedParty() {
        Party p = selectedSavedParty();
        if (p == null) {
            engine.setError("No saved party selected. Create or join a party first and it will be saved here.");
            updateStatus();
            return;
        }
        partyNameField.setText(p.name);
        partyCodeField.setText(PartyCode.format(p.code));
        persistCurrent(p);
        connectToParty(p);
    }

    private void deleteSelectedParty() {
        Party p = selectedSavedParty();
        if (p == null) {
            engine.setError("No saved party to delete.");
            updateStatus();
            return;
        }
        savedParties.remove(p);
        persistParties();
        engine.setError("Deleted saved party \"" + p.name + "\" from this phone. Other people in that party are unaffected.");
        updateStatus();
    }

    // ---------------- Connection ----------------

    private void toggleConnect() {
        if (engine.isWantConnected()) {
            disconnect(true);
        } else {
            Party p = currentPartyFromFields(true);
            if (p == null) return;
            saveParty(p);
            persistCurrent(p);
            connectToParty(p);
        }
    }

    private void connectToParty(Party p) {
        persistCurrent(p);
        engine.connect(p.name, p.code, displayNameField.getText().toString());
        if (PttService.isRunning()) {
            // Refresh the foreground notification for the (new) party.
            startBackgroundService();
        }
        syncUiFromEngine();
    }

    private void disconnect(boolean userAction) {
        engine.disconnect();
        stopBackgroundService();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        syncUiFromEngine();
    }

    // ---------------- Background mode ----------------

    private boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    private void toggleBackgroundMode() {
        if (PttService.isRunning()) {
            stopBackgroundService();
            engine.setError("Background mode off. You stay connected while the app is open; "
                    + "closing the app will disconnect you.");
            syncUiFromEngine();
            return;
        }
        if (!engine.isWantConnected()) {
            engine.setError("Connect to a party first, then tap Run in background while the app is open. "
                    + "Android only lets background mode start from the open app.");
            syncUiFromEngine();
            return;
        }
        if (!hasNotificationPermission()) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
            // Start anyway: the service still runs, but Android may hide
            // its notification until permission is granted.
        }
        startBackgroundService();
        syncUiFromEngine();
    }

    private void startBackgroundService() {
        Intent intent = new Intent(this, PttService.class);
        intent.setAction(PttService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
        } catch (Exception e) {
            engine.setError("Could not start background mode: " + e.getMessage()
                    + ". Make sure you are connected and the app is open, then try again.");
        }
    }

    private void stopBackgroundService() {
        PttService.noteStopped();
        try {
            stopService(new Intent(this, PttService.class));
        } catch (Exception ignored) {}
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e2) {
                Toast.makeText(this, "Open Settings > Apps > Push to Talk > Battery and allow unrestricted use.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean isIgnoringBatteryOptimizations() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------- Talk / receive ----------------

    private boolean hasMicPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestMicPermission() {
        if (!hasMicPermission()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD);
        } else {
            engine.setError("Microphone permission is already granted.");
            updateStatus();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            engine.setError(granted
                    ? "Notification permission granted. Background mode notification will show while it is on."
                    : "Notification permission denied. Background mode can still run, but Android may hide its notification - "
                    + "allow notifications for Push to Talk in Settings to see it and use its Stop action.");
            syncUiFromEngine();
        }
        if (requestCode == REQ_RECORD) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            engine.setError(granted ? "Microphone permission granted. Hold the talk button to speak."
                    : "Microphone permission denied. The app cannot transmit or run the mic test until you allow it (tap Allow microphone, or Settings > Apps > Push to Talk > Permissions).");
            updateStatus();
        }
    }

    private void startTalking() {
        if (engine.isTransmitting()) return;
        if (testRunning) {
            engine.setError("Wait for the test to finish before talking.");
            syncUiFromEngine();
            return;
        }
        if (!engine.isConnected()) {
            engine.setError("Not connected yet. Create/join a party and tap Connect, wait for Connected in the status, then hold to talk.");
            syncUiFromEngine();
            return;
        }
        if (!hasMicPermission()) {
            requestMicPermission();
            return;
        }
        engine.setDisplayName(displayNameField.getText().toString());
        String error = engine.startTalking();
        if (error != null) engine.setError(error);
        syncUiFromEngine();
    }

    private void stopTalking() {
        engine.stopTalking();
        syncUiFromEngine();
    }

    private void requestAudioFocus() {
        engine.requestAudioFocus();
    }

    // ---------------- Tests ----------------

    private void playTestTone() {
        if (testRunning) return;
        testRunning = true;
        engine.setError("Playing test tone (440 Hz)...");
        updateStatus();
        new Thread(() -> {
            AudioTrack track = null;
            try {
                int rate = 44100;
                int minBuf = AudioTrack.getMinBufferSize(rate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack(AudioManager.STREAM_MUSIC, rate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(minBuf, 8192), AudioTrack.MODE_STREAM);
                if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                    engine.setError("Test tone failed: speaker output not initialized (state=" + track.getState() + ").");
                    return;
                }
                track.setVolume(1.0f);
                requestAudioFocus();
                track.play();
                String routed = routedDeviceText(track);
                engine.setError("Test tone playing. Output: " + routed + ", media volume " + mediaVolumeText() + ". If you hear nothing, check Bluetooth/headphone routing and media volume.");
                handler.post(this::updateStatus);
                int total = rate * 3 / 2;
                short[] buf = new short[1024];
                double phase = 0;
                double inc = 2 * Math.PI * 440.0 / rate;
                int done = 0;
                while (done < total) {
                    int n = Math.min(buf.length, total - done);
                    for (int i = 0; i < n; i++) {
                        double env = Math.min(1.0, Math.min(done + i, total - done - i) / (rate * 0.05));
                        buf[i] = (short) (Math.sin(phase) * 0.85 * env * Short.MAX_VALUE);
                        phase += inc;
                        if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
                    }
                    track.write(buf, 0, n, AudioTrack.WRITE_BLOCKING);
                    done += n;
                }
                engine.setError("Test tone finished. Output was: " + routed + ". If you heard the beep, speaker output works.");
            } catch (Throwable t) {
                engine.setError("Test tone error: " + t.getMessage());
            } finally {
                testRunning = false;
                if (track != null) {
                    try { track.pause(); track.flush(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
                handler.post(this::updateStatus);
            }
        }, "ptt-test-tone").start();
    }

    private void runMicTest() {
        if (testRunning) return;
        if (!hasMicPermission()) {
            requestMicPermission();
            return;
        }
        if (engine.isTransmitting()) {
            engine.setError("Release the talk button before running the mic test.");
            updateStatus();
            return;
        }
        testRunning = true;
        engine.setError("Mic test: recording 3 seconds - say something now...");
        updateStatus();
        new Thread(() -> {
            AudioRecord recorder = null;
            AudioTrack track = null;
            try {
                int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(minBuf, FRAME_SAMPLES * 2 * 4));
                if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                    engine.setError("Mic test failed: microphone not initialized (state=" + recorder.getState() + "). Check mic permission.");
                    return;
                }
                // Record, then run the audio through the same ADPCM codec
                // used for party audio, so the test proves the local
                // encode/decode path as well as mic and speaker.
                short[] recorded = new short[SAMPLE_RATE * 3];
                int totalRead = 0;
                recorder.startRecording();
                long end = System.currentTimeMillis() + 3000;
                long peak = 0;
                while (System.currentTimeMillis() < end && totalRead < recorded.length) {
                    int read = recorder.read(recorded, totalRead, recorded.length - totalRead);
                    if (read > 0) {
                        for (int i = totalRead; i < totalRead + read; i++) {
                            peak = Math.max(peak, Math.abs((int) recorded[i]));
                        }
                        totalRead += read;
                    }
                }
                try { recorder.stop(); } catch (Exception ignored) {}
                recorder.release();
                recorder = null;
                short[] decoded = new short[totalRead];
                Adpcm.Encoder encoder = new Adpcm.Encoder();
                int frameSamples = PttEngine.FRAME_SAMPLES;
                for (int off = 0; off < totalRead; off += frameSamples) {
                    int len = Math.min(frameSamples, totalRead - off);
                    int predictor = encoder.getPredictor();
                    int index = encoder.getIndex();
                    byte[] coded = encoder.encode(recorded, off, len);
                    Adpcm.Decoder decoder = new Adpcm.Decoder();
                    decoder.reset(predictor, index);
                    short[] out = decoder.decode(coded, 0, len);
                    System.arraycopy(out, 0, decoded, off, len);
                }
                engine.setError("Mic test: recorded " + totalRead + " samples, peak level " + peak + "/32767. Playing it back through the ADPCM codec now...");
                handler.post(this::updateStatus);
                int minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(minOut, 8192), AudioTrack.MODE_STREAM);
                if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                    engine.setError("Mic test playback failed: speaker not initialized (state=" + track.getState() + "). Recorded peak was " + peak + "/32767.");
                    return;
                }
                track.setVolume(1.0f);
                requestAudioFocus();
                track.play();
                track.write(decoded, 0, decoded.length, AudioTrack.WRITE_BLOCKING);
                Thread.sleep(200);
                engine.setError("Mic test finished (played back through the ADPCM codec). Peak level " + peak + "/32767"
                        + (peak < 300 ? " - that is very quiet; check the mic isn't covered/muted."
                        : " - mic picked up sound.") + " Output: " + routedDeviceText(track) + ".");
            } catch (Throwable t) {
                engine.setError("Mic test error: " + t.getMessage());
            } finally {
                testRunning = false;
                if (recorder != null) { try { recorder.release(); } catch (Exception ignored) {} }
                if (track != null) {
                    try { track.pause(); track.flush(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
                handler.post(this::updateStatus);
            }
        }, "ptt-mic-test").start();
    }

    // ---------------- Status / presence ----------------

    private String mediaVolumeText() {
        return engine.mediaVolumeText();
    }

    private String routedDeviceText(AudioTrack track) {
        return engine.routedDeviceText(track);
    }

    private void updateParticipantsLabel() {
        if (participantsLabel == null || engine == null) return;
        List<String> details = engine.participantDetails();
        String party = engine.getPartyName().isEmpty() ? "party" : "\"" + engine.getPartyName() + "\"";
        StringBuilder sb = new StringBuilder();
        sb.append("In ").append(party).append(" (").append(details.size()).append(")");
        if (!engine.getPartyFingerprint().isEmpty()) {
            sb.append(" - party check ").append(engine.getPartyFingerprint());
        }
        sb.append(":");
        for (String line : details) sb.append("\n\u2022 ").append(line);
        if (!engine.isConnected()) {
            sb.append("\n(connect to see who else is here)");
        } else if (details.size() == 1) {
            sb.append("\nNobody else seen yet. The other phone should show the same "
                    + "party check and the same server (below), be on version 1.5, "
                    + "and say Connected.");
        }
        participantsLabel.setText(sb.toString());
    }

    private void updateStatus() {
        if (statusLabel == null || engine == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("Status: ");
        if (engine.isConnected()) sb.append("Connected");
        else if (engine.isWantConnected()) sb.append("Connecting / reconnecting...");
        else sb.append("Not connected");
        if (!engine.getConnectedBroker().isEmpty()) {
            sb.append(" via ").append(engine.getConnectedBroker()).append(":").append(PttEngine.BROKER_PORT);
            if (!engine.getHomeBroker().isEmpty()) {
                sb.append(engine.isOnHomeBroker()
                        ? " (this party's home server)"
                        : " (FALLBACK server - home is " + engine.getHomeBroker()
                                + "; will move back when reachable)");
            }
        } else if (!engine.getHomeBroker().isEmpty() && engine.isWantConnected()) {
            sb.append(" (this party's home server: ").append(engine.getHomeBroker()).append(")");
        }
        sb.append("\nParty: ");
        if (!engine.getPartyName().isEmpty()) sb.append("\"").append(engine.getPartyName()).append("\"");
        else sb.append("(none selected)");
        if (!engine.getPartyFingerprint().isEmpty()) {
            sb.append("  party check: ").append(engine.getPartyFingerprint())
                    .append(" (compare on both phones)");
        }
        sb.append("\nMembers seen: ").append(engine.participantCount());
        sb.append("\nPresence: sent ").append(engine.getPresenceTxCount())
                .append(", received ").append(engine.getPresenceRxCount());
        if (engine.getLastPresenceRxMs() > 0) {
            sb.append(" (last ").append(Math.max(0,
                    (System.currentTimeMillis() - engine.getLastPresenceRxMs()) / 1000))
                    .append("s ago)");
        } else if (engine.isConnected()) {
            sb.append(" (none received yet - nobody else seen on this party/server)");
        }
        sb.append("\nYou: ").append(displayName()).append("  id: ").append(engine.getSenderId());
        sb.append("\nMic: ").append(hasMicPermission() ? "permission granted" : "permission NOT granted")
                .append(engine.isTransmitting() ? ", TRANSMITTING" : "");
        sb.append("\nBackground mode: ").append(PttService.isRunning() ? "ON (service running, notification shown)" : "off");
        sb.append("\nNotification permission: ").append(hasNotificationPermission() ? "granted" : "NOT granted");
        sb.append("\nBattery optimization: ").append(isIgnoringBatteryOptimizations()
                ? "app is exempt (good for background mode)"
                : "app is optimized (phone may stop background mode; see Battery settings button)");
        sb.append("\nOutput: ").append(engine.routedDeviceText());
        sb.append("\nMedia volume: ").append(mediaVolumeText());
        sb.append("\nInternet: ").append(engine.isOnline() ? "online" : "OFFLINE - check Wi-Fi/mobile data");
        sb.append("\n").append(engine.getAudioStatsText());
        if (!engine.getLastError().isEmpty()) sb.append("\n").append(engine.getLastError());
        statusLabel.setText(sb.toString());
    }

    @Override
    protected void onDestroy() {
        if (engine != null) {
            engine.removeListener(engineListener);
            // If background mode is on, the foreground service + engine
            // keep the party connection alive after this screen closes.
            // Otherwise closing the app disconnects, as before.
            if (!PttService.isRunning()) {
                engine.disconnect();
            }
        }
        super.onDestroy();
    }
}
