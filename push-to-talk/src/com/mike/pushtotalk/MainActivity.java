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
import android.os.Bundle;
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
    private static final String APP_VERSION = "Push to Talk 1.1";
    private static final int REQ_RECORD = 42;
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
    private final String senderId = randomHex(8);
    private final Handler handler = new Handler(Looper.getMainLooper());

    private EditText displayNameField;
    private EditText partyNameField;
    private EditText partyCodeField;
    private Spinner partySpinner;
    private Button connectButton;
    private Button pttButton;
    private TextView statusLabel;
    private TextView participantsLabel;
    private TextView receivingLabel;
    private TextView volumeLabel;

    private AudioManager audioManager;
    private SharedPreferences prefs;

    private final List<Party> savedParties = new ArrayList<>();
    private ArrayAdapter<String> partyAdapter;

    private volatile boolean wantConnected = false;
    private volatile boolean connected = false;
    private volatile String connectedBroker = "";
    private volatile String currentTopicBase = "";
    private volatile String currentPartyName = "";
    private volatile String currentPartyCode = "";
    private volatile String lastError = "";
    private volatile boolean transmitting = false;
    private volatile boolean testRunning = false;
    private volatile double volume = 0.9;

    private MqttClient mqtt;
    private Thread recordThread;
    private volatile boolean recording = false;
    private int txSeq = 0;

    private final BlockingQueue<AudioPacket> playQueue = new LinkedBlockingQueue<>();
    private Thread playerThread;
    private volatile boolean playerRunning = false;
    private volatile AudioTrack receiveTrack;
    private volatile String receivingFrom = "";
    private volatile long lastReceiveMs = 0;

    // senderId -> [displayName, lastSeenMs]
    private final Map<String, Object[]> participants = new HashMap<>();

    private final Runnable presenceTick = new Runnable() {
        @Override public void run() {
            if (connected && mqtt != null) {
                mqtt.publishPresence(false);
            }
            pruneParticipants();
            updateParticipantsLabel();
            updateStatus();
            if (wantConnected) handler.postDelayed(this, 10000);
        }
    };

    private static class Party {
        String name;
        String code;
        Party(String n, String c) { name = n; code = c; }
    }

    private static class AudioPacket {
        String sender;
        String name;
        int seq;
        byte[] pcm;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        loadParties();
        buildUi();
        startPlayer();
        updateStatus();
        updateParticipantsLabel();
        if (!hasMicPermission()) {
            setError("Microphone permission not granted yet - tap Allow microphone, or hold the talk button and accept the prompt.");
        }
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
        root.addView(label("Party name", 14, false, Color.rgb(190, 195, 215)), matchWrap());
        partyNameField = field("e.g. Night Crew", prefs.getString("partyName", ""));
        root.addView(partyNameField);
        root.addView(label("Party code (the password - share it only with your party)", 14, false, Color.rgb(190, 195, 215)), matchWrap());
        String savedCode = prefs.getString("partyCode", "");
        if (savedCode.isEmpty()) savedCode = generateCode();
        partyCodeField = field("party code", savedCode);
        root.addView(partyCodeField);

        Button createBtn = button("Create new party", 16);
        createBtn.setOnClickListener(v -> createParty());
        Button joinBtn = button("Join party with this code", 16);
        joinBtn.setOnClickListener(v -> joinParty());
        root.addView(row(createBtn, joinBtn), matchWrap());

        Button shareBtn = button("Share party invite", 16);
        shareBtn.setOnClickListener(v -> shareInvite());
        Button saveBtn = button("Save this party", 16);
        saveBtn.setOnClickListener(v -> {
            Party p = currentPartyFromFields(true);
            if (p != null) {
                saveParty(p);
                setError("Saved party \"" + p.name + "\".");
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

        volumeLabel = label("Volume: 90%", 16, false, Color.WHITE);
        root.addView(volumeLabel, matchWrap());
        SeekBar volumeSeek = new SeekBar(this);
        volumeSeek.setMax(100);
        volumeSeek.setProgress(90);
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                volume = p / 100.0;
                volumeLabel.setText("Volume: " + p + "%");
                AudioTrack t = receiveTrack;
                if (t != null) { try { t.setVolume((float) volume); } catch (Exception ignored) {} }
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
                + "3. To start a party, enter a party name and tap \"Create new party\", then tap \"Share party invite\" to send the invite code to your people. "
                + "To join someone else's party, enter the party name and paste the exact invite code, then tap \"Join party with this code\".\n"
                + "4. Wait for the status line to say Connected, then hold the big \"Hold to talk\" button to talk and release it to listen. "
                + "It is half-duplex, so you won't hear others while you are holding the button.\n"
                + "5. Keep the app open in the foreground while using it.\n\n"
                + "Privacy\n"
                + "Treat the party code like a password: anyone who knows it can join and listen. Audio goes through a public internet relay and is not end-to-end encrypted, so don't use it for sensitive conversations.\n\n"
                + "No audio?\n"
                + "Use \"Test tone (440 Hz)\" to check the speaker/headphones and \"Mic test\" to record 3 seconds and play it back. "
                + "That separates mic/speaker problems from connection problems. Also check media volume and Bluetooth/headphone routing.\n\n"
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

    private String sanitizeCode(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9_-]+", "-");
        s = s.replaceAll("-+", "-");
        while (s.startsWith("-")) s = s.substring(1);
        while (s.endsWith("-")) s = s.substring(0, s.length() - 1);
        if (s.length() > 64) s = s.substring(0, 64);
        return s;
    }

    private String displayName() {
        String n = displayNameField == null ? "" : displayNameField.getText().toString().trim();
        if (n.isEmpty()) n = "Guest-" + senderId.substring(0, 4);
        if (n.length() > 24) n = n.substring(0, 24);
        return n.replace('|', ' ').replace('\n', ' ');
    }

    private Party currentPartyFromFields(boolean requireCode) {
        String code = sanitizeCode(partyCodeField.getText().toString());
        if (requireCode && code.length() < 6) {
            setError("Party code is too short - tap Create new party for a long code, or paste the full code you were invited with.");
            updateStatus();
            return null;
        }
        String name = partyNameField.getText().toString().trim();
        if (name.isEmpty()) name = "Party " + (code.length() > 12 ? code.substring(0, 12) : code);
        if (name.length() > 40) name = name.substring(0, 40);
        partyCodeField.setText(code);
        partyNameField.setText(name);
        return new Party(name, code);
    }

    private void createParty() {
        String name = partyNameField.getText().toString().trim();
        if (name.isEmpty()) name = "My Party";
        partyNameField.setText(name);
        partyCodeField.setText(generateCode());
        Party p = currentPartyFromFields(true);
        if (p == null) return;
        saveParty(p);
        persistCurrent(p);
        setError("Created party \"" + p.name + "\". Share the invite so others can join with the same code.");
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
                + "Party code: " + p.code + "\n\n"
                + "Install the Push to Talk app, enter that party name and code, tap Join party / Connect, then hold the talk button to speak. "
                + "Keep the code private - anyone with it can join and listen.";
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
                savedParties.add(new Party(o.optString("name"), o.optString("code")));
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
            for (Party p : savedParties) partyAdapter.add(p.name + "  [" + p.code + "]");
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
            setError("No saved party selected. Create or join a party first and it will be saved here.");
            updateStatus();
            return;
        }
        partyNameField.setText(p.name);
        partyCodeField.setText(p.code);
        persistCurrent(p);
        connectToParty(p);
    }

    private void deleteSelectedParty() {
        Party p = selectedSavedParty();
        if (p == null) {
            setError("No saved party to delete.");
            updateStatus();
            return;
        }
        savedParties.remove(p);
        persistParties();
        setError("Deleted saved party \"" + p.name + "\" from this phone. Other people in that party are unaffected.");
        updateStatus();
    }

    // ---------------- Connection ----------------

    private void toggleConnect() {
        if (wantConnected) {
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
        disconnectInternal();
        currentPartyName = p.name;
        currentPartyCode = p.code;
        currentTopicBase = "mike-ptt/v1/" + p.code;
        wantConnected = true;
        connected = false;
        connectedBroker = "";
        synchronized (participants) { participants.clear(); }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        connectButton.setText("Disconnect");
        setError("");
        updateStatus();
        updateParticipantsLabel();
        mqtt = new MqttClient(currentTopicBase);
        mqtt.start();
        handler.removeCallbacks(presenceTick);
        handler.postDelayed(presenceTick, 3000);
    }

    private void disconnect(boolean userAction) {
        wantConnected = false;
        disconnectInternal();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        connectButton.setText("Connect");
        receivingLabel.setText("");
        updateStatus();
        updateParticipantsLabel();
    }

    private void disconnectInternal() {
        stopTalkingInternal();
        MqttClient m = mqtt;
        mqtt = null;
        if (m != null) m.shutdown();
        connected = false;
        connectedBroker = "";
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo info = cm == null ? null : cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return true;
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
            setError("Microphone permission is already granted.");
            updateStatus();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            setError(granted ? "Microphone permission granted. Hold the talk button to speak."
                    : "Microphone permission denied. The app cannot transmit or run the mic test until you allow it (tap Allow microphone, or Settings > Apps > Push to Talk > Permissions).");
            updateStatus();
        }
    }

    private void startTalking() {
        if (transmitting) return;
        if (testRunning) {
            setError("Wait for the test to finish before talking.");
            updateStatus();
            return;
        }
        if (!connected || mqtt == null) {
            setError("Not connected yet. Create/join a party and tap Connect, wait for Connected in the status, then hold to talk.");
            updateStatus();
            return;
        }
        if (!hasMicPermission()) {
            requestMicPermission();
            return;
        }
        transmitting = true;
        recording = true;
        pttButton.setText("Talking... release to stop");
        pttButton.setBackgroundColor(Color.rgb(200, 45, 45));
        receivingLabel.setText("You are talking");
        requestAudioFocus();
        recordThread = new Thread(this::recordLoop, "ptt-record");
        recordThread.start();
        updateStatus();
    }

    private void stopTalking() {
        boolean was = transmitting;
        stopTalkingInternal();
        if (was && mqtt != null && connected) {
            mqtt.publishAudio(2, new byte[0]); // end-of-transmission marker
        }
        updateStatus();
    }

    private void stopTalkingInternal() {
        transmitting = false;
        recording = false;
        if (pttButton != null) {
            handler.post(() -> {
                pttButton.setText("Hold to talk");
                pttButton.setBackgroundColor(Color.rgb(45, 110, 200));
                if (receivingFrom.isEmpty()) receivingLabel.setText("");
            });
        }
    }

    private void recordLoop() {
        AudioRecord recorder = null;
        try {
            int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, FRAME_SAMPLES * 2 * 4);
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                // Fall back to plain mic source.
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = new AudioRecord(MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, bufSize);
            }
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                setError("Microphone failed to start (AudioRecord state=" + recorder.getState() + "). Check mic permission and that no other app is using the mic.");
                handler.post(this::stopTalkingInternal);
                return;
            }
            recorder.startRecording();
            byte[] buf = new byte[FRAME_SAMPLES * 2];
            while (recording && transmitting) {
                int read = recorder.read(buf, 0, buf.length);
                if (read > 0) {
                    byte[] chunk = new byte[read];
                    System.arraycopy(buf, 0, chunk, 0, read);
                    MqttClient m = mqtt;
                    if (m != null && connected) m.publishAudio(1, chunk);
                } else if (read < 0) {
                    setError("Microphone read error code " + read + ".");
                    break;
                }
            }
        } catch (Throwable t) {
            setError("Microphone error: " + t.getMessage());
        } finally {
            if (recorder != null) {
                try { recorder.stop(); } catch (Exception ignored) {}
                try { recorder.release(); } catch (Exception ignored) {}
            }
            handler.post(this::updateStatus);
        }
    }

    private void onAudioPacket(AudioPacket pkt, boolean endMarker) {
        String who = pkt.name != null && !pkt.name.isEmpty() ? pkt.name : pkt.sender;
        synchronized (participants) {
            participants.put(pkt.sender, new Object[]{who, System.currentTimeMillis()});
        }
        if (transmitting) return; // half-duplex: don't play while talking
        if (endMarker) {
            handler.postDelayed(() -> {
                if (System.currentTimeMillis() - lastReceiveMs > 400) {
                    receivingFrom = "";
                    receivingLabel.setText("");
                }
            }, 450);
            return;
        }
        receivingFrom = who;
        lastReceiveMs = System.currentTimeMillis();
        handler.post(() -> {
            receivingLabel.setText("Receiving from " + who);
            updateParticipantsLabel();
        });
        if (playQueue.size() > 60) playQueue.poll(); // drop oldest if badly behind
        playQueue.offer(pkt);
    }

    private void startPlayer() {
        playerRunning = true;
        playerThread = new Thread(this::playerLoop, "ptt-player");
        playerThread.start();
    }

    private void playerLoop() {
        AudioTrack track = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, FRAME_SAMPLES * 2 * 8);
            track = new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    bufSize, AudioTrack.MODE_STREAM);
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                setError("Speaker output failed to initialize (AudioTrack state=" + track.getState() + "). Try the Test tone.");
                return;
            }
            receiveTrack = track;
            track.setVolume((float) volume);
            track.play();
            boolean primed = false;
            while (playerRunning) {
                AudioPacket pkt = playQueue.poll(200, TimeUnit.MILLISECONDS);
                if (pkt == null) {
                    primed = false;
                    if (!receivingFrom.isEmpty()
                            && System.currentTimeMillis() - lastReceiveMs > 700) {
                        receivingFrom = "";
                        handler.post(() -> receivingLabel.setText(""));
                    }
                    continue;
                }
                if (!primed) {
                    // Small jitter buffer: let a few packets accumulate.
                    Thread.sleep(80);
                    primed = true;
                }
                if (transmitting) continue;
                requestAudioFocus();
                track.write(pkt.pcm, 0, pkt.pcm.length, AudioTrack.WRITE_BLOCKING);
            }
        } catch (Throwable t) {
            if (playerRunning) setError("Speaker playback error: " + t.getMessage());
        } finally {
            receiveTrack = null;
            if (track != null) {
                try { track.pause(); track.flush(); } catch (Exception ignored) {}
                try { track.release(); } catch (Exception ignored) {}
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void requestAudioFocus() {
        if (audioManager != null) {
            try {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            } catch (Exception ignored) {}
        }
    }

    // ---------------- Tests ----------------

    private void playTestTone() {
        if (testRunning) return;
        testRunning = true;
        setError("Playing test tone (440 Hz)...");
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
                    setError("Test tone failed: speaker output not initialized (state=" + track.getState() + ").");
                    return;
                }
                track.setVolume(1.0f);
                requestAudioFocus();
                track.play();
                String routed = routedDeviceText(track);
                setError("Test tone playing. Output: " + routed + ", media volume " + mediaVolumeText() + ". If you hear nothing, check Bluetooth/headphone routing and media volume.");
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
                setError("Test tone finished. Output was: " + routed + ". If you heard the beep, speaker output works.");
            } catch (Throwable t) {
                setError("Test tone error: " + t.getMessage());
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
        if (transmitting) {
            setError("Release the talk button before running the mic test.");
            updateStatus();
            return;
        }
        testRunning = true;
        setError("Mic test: recording 3 seconds - say something now...");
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
                    setError("Mic test failed: microphone not initialized (state=" + recorder.getState() + "). Check mic permission.");
                    return;
                }
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buf = new byte[FRAME_SAMPLES * 2];
                recorder.startRecording();
                long end = System.currentTimeMillis() + 3000;
                long peak = 0;
                while (System.currentTimeMillis() < end) {
                    int read = recorder.read(buf, 0, buf.length);
                    if (read > 0) {
                        data.write(buf, 0, read);
                        for (int i = 0; i + 1 < read; i += 2) {
                            int v = (buf[i] & 0xff) | (buf[i + 1] << 8);
                            if (v > 32767) v -= 65536;
                            peak = Math.max(peak, Math.abs(v));
                        }
                    }
                }
                try { recorder.stop(); } catch (Exception ignored) {}
                recorder.release();
                recorder = null;
                byte[] pcm = data.toByteArray();
                setError("Mic test: recorded " + pcm.length + " bytes, peak level " + peak + "/32767. Playing it back now...");
                handler.post(this::updateStatus);
                int minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(minOut, 8192), AudioTrack.MODE_STREAM);
                if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                    setError("Mic test playback failed: speaker not initialized (state=" + track.getState() + "). Recorded peak was " + peak + "/32767.");
                    return;
                }
                track.setVolume(1.0f);
                requestAudioFocus();
                track.play();
                track.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
                Thread.sleep(200);
                setError("Mic test finished. Peak level " + peak + "/32767"
                        + (peak < 300 ? " - that is very quiet; check the mic isn't covered/muted."
                        : " - mic picked up sound.") + " Output: " + routedDeviceText(track) + ".");
            } catch (Throwable t) {
                setError("Mic test error: " + t.getMessage());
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

    private void setError(String msg) {
        lastError = msg == null ? "" : msg;
    }

    private String mediaVolumeText() {
        if (audioManager == null) return "unknown";
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                + "/" + audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                + (audioManager.isStreamMute(AudioManager.STREAM_MUSIC) ? " MUTED" : "");
    }

    private String routedDeviceText(AudioTrack track) {
        try {
            if (track != null) {
                AudioDeviceInfo d = track.getRoutedDevice();
                if (d != null) return deviceTypeName(d.getType()) + " (" + d.getProductName() + ")";
            }
        } catch (Exception ignored) {}
        try {
            if (audioManager != null) {
                AudioDeviceInfo[] outs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                List<String> names = new ArrayList<>();
                for (AudioDeviceInfo d : outs) names.add(deviceTypeName(d.getType()));
                if (!names.isEmpty()) return String.join(", ", names);
            }
        } catch (Exception ignored) {}
        return "unknown";
    }

    private String deviceTypeName(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: return "speaker";
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE: return "earpiece";
            case AudioDeviceInfo.TYPE_WIRED_HEADSET: return "wired headset";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES: return "wired headphones";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP: return "Bluetooth headphones";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: return "Bluetooth headset";
            case AudioDeviceInfo.TYPE_USB_HEADSET: return "USB headset";
            case AudioDeviceInfo.TYPE_USB_DEVICE: return "USB audio";
            case AudioDeviceInfo.TYPE_HDMI: return "HDMI";
            default: return "audio device type " + type;
        }
    }

    private void pruneParticipants() {
        long now = System.currentTimeMillis();
        synchronized (participants) {
            Iterator<Map.Entry<String, Object[]>> it = participants.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Object[]> e = it.next();
                if (now - (Long) e.getValue()[1] > 35000) it.remove();
            }
        }
    }

    private int participantCount() {
        pruneParticipants();
        synchronized (participants) {
            return participants.size() + 1; // + me
        }
    }

    private void updateParticipantsLabel() {
        if (participantsLabel == null) return;
        handler.post(() -> {
            List<String> names = new ArrayList<>();
            names.add(displayName() + " (you)");
            synchronized (participants) {
                List<String> others = new ArrayList<>();
                for (Object[] v : participants.values()) others.add(String.valueOf(v[0]));
                Collections.sort(others);
                names.addAll(others);
            }
            String party = currentPartyName.isEmpty() ? "party" : "\"" + currentPartyName + "\"";
            participantsLabel.setText("In " + party + " (" + names.size() + "): " + String.join(", ", names)
                    + (connected ? "" : "\n(connect to see who else is here)"));
        });
    }

    private void updateStatus() {
        if (statusLabel == null) return;
        handler.post(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Status: ");
            if (connected) sb.append("Connected");
            else if (wantConnected) sb.append("Connecting / reconnecting...");
            else sb.append("Not connected");
            if (!connectedBroker.isEmpty()) sb.append(" via ").append(connectedBroker).append(":").append(BROKER_PORT);
            sb.append("\nParty: ");
            if (!currentPartyName.isEmpty()) sb.append("\"").append(currentPartyName).append("\"");
            else sb.append("(none selected)");
            if (!currentPartyCode.isEmpty()) sb.append("  code: ").append(currentPartyCode);
            sb.append("\nMembers seen: ").append(participantCount());
            sb.append("\nYou: ").append(displayName()).append("  id: ").append(senderId);
            sb.append("\nMic: ").append(hasMicPermission() ? "permission granted" : "permission NOT granted")
                    .append(transmitting ? ", TRANSMITTING" : "");
            sb.append("\nOutput: ").append(routedDeviceText(receiveTrack));
            sb.append("\nMedia volume: ").append(mediaVolumeText());
            sb.append("\nInternet: ").append(isOnline() ? "online" : "OFFLINE - check Wi-Fi/mobile data");
            if (!lastError.isEmpty()) sb.append("\n").append(lastError);
            statusLabel.setText(sb.toString());
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(presenceTick);
        wantConnected = false;
        disconnectInternal();
        playerRunning = false;
        super.onDestroy();
    }

    // ---------------- Minimal MQTT 3.1.1 client ----------------

    private class MqttClient extends Thread {
        private final String topicBase;
        private volatile boolean running = true;
        private Socket socket;
        private DataInputStream in;
        private OutputStream out;
        private final Object writeLock = new Object();
        private int packetId = 1;

        MqttClient(String topicBase) {
            super("ptt-mqtt");
            this.topicBase = topicBase;
        }

        void shutdown() {
            running = false;
            try {
                if (connected) {
                    publishPresence(true);
                    sendPacket(0xE0, new byte[0]); // DISCONNECT
                }
            } catch (Exception ignored) {}
            closeSocket();
            interrupt();
        }

        private void closeSocket() {
            try { if (socket != null) socket.close(); } catch (Exception ignored) {}
            socket = null;
            in = null;
            out = null;
        }

        @Override
        public void run() {
            int attempt = 0;
            while (running && wantConnected) {
                String broker = BROKERS[attempt % BROKERS.length];
                try {
                    connectOnce(broker);
                    if (!running || mqtt != this) break;
                    attempt = 0;
                    connected = true;
                    connectedBroker = broker;
                    setError("Connected to party \"" + currentPartyName + "\". Hold the button to talk.");
                    handler.post(() -> { updateStatus(); updateParticipantsLabel(); });
                    publishPresence(false);
                    readLoop();
                } catch (Throwable t) {
                    if (running && wantConnected && mqtt == this) {
                        setError("Connection to " + broker + " failed/lost: " + friendly(t)
                                + ". Retrying" + (attempt % BROKERS.length == 0 ? " with fallback broker..." : "...")
                                + " Check internet; some networks block port 1883.");
                        handler.post(MainActivity.this::updateStatus);
                    }
                } finally {
                    if (mqtt == this) {
                        connected = false;
                        connectedBroker = "";
                    }
                    closeSocket();
                    handler.post(() -> { updateStatus(); updateParticipantsLabel(); });
                }
                if (!running || !wantConnected) break;
                attempt++;
                long backoff = Math.min(30000, 2000L * (1L << Math.min(attempt, 4)));
                try { Thread.sleep(backoff); } catch (InterruptedException e) { break; }
            }
        }

        private String friendly(Throwable t) {
            String m = t.getMessage();
            return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
        }

        private void connectOnce(String broker) throws IOException {
            socket = new Socket();
            socket.connect(new InetSocketAddress(broker, BROKER_PORT), 8000);
            socket.setSoTimeout(70000); // > keepalive, so a dead link is detected
            socket.setTcpNoDelay(true);
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();

            // CONNECT: MQTT 3.1.1, clean session, keepalive 60s
            ByteArrayOutputStream vh = new ByteArrayOutputStream();
            writeUtf(vh, "MQTT");
            vh.write(4);    // protocol level 3.1.1
            vh.write(0x02); // clean session
            vh.write(0); vh.write(60);
            ByteArrayOutputStream payload = new ByteArrayOutputStream();
            writeUtf(payload, "mike-ptt-" + senderId + "-" + randomHex(6));
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(vh.toByteArray());
            body.write(payload.toByteArray());
            sendPacket(0x10, body.toByteArray());

            int[] first = readPacketHeader();
            byte[] connack = readFully(first[1]);
            if ((first[0] & 0xF0) != 0x20 || connack.length < 2) {
                throw new IOException("unexpected reply from broker (not CONNACK)");
            }
            if (connack[1] != 0) {
                throw new IOException("broker refused connection, code " + connack[1]);
            }

            // SUBSCRIBE to <base>/# (audio + presence), QoS 0
            int pid = nextPacketId();
            ByteArrayOutputStream sub = new ByteArrayOutputStream();
            sub.write((pid >> 8) & 0xff); sub.write(pid & 0xff);
            writeUtf(sub, topicBase + "/#");
            sub.write(0);
            sendPacket(0x82, sub.toByteArray());

            // Wait for SUBACK (tolerate an early PUBLISH by handling it)
            long deadline = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < deadline) {
                int[] h = readPacketHeader();
                byte[] data = readFully(h[1]);
                int type = (h[0] & 0xF0) >> 4;
                if (type == 9) { // SUBACK
                    if (data.length >= 3 && (data[2] & 0xff) == 0x80) {
                        throw new IOException("broker refused subscription");
                    }
                    startPingThread();
                    return;
                } else if (type == 3) {
                    handlePublish(h[0], data);
                }
            }
            throw new IOException("timed out waiting for subscription confirmation");
        }

        private void startPingThread() {
            Thread ping = new Thread(() -> {
                while (running && wantConnected && connected) {
                    try {
                        Thread.sleep(30000);
                        if (running && connected) sendPacket(0xC0, new byte[0]); // PINGREQ
                    } catch (Exception e) {
                        return;
                    }
                }
            }, "ptt-mqtt-ping");
            ping.setDaemon(true);
            ping.start();
        }

        private void readLoop() throws IOException {
            while (running && wantConnected) {
                int[] h = readPacketHeader();
                byte[] data = readFully(h[1]);
                int type = (h[0] & 0xF0) >> 4;
                if (type == 3) {
                    handlePublish(h[0], data);
                }
                // PINGRESP (13) and anything else: ignore
            }
        }

        private void handlePublish(int firstByte, byte[] data) {
            try {
                if (data.length < 2) return;
                int topicLen = ((data[0] & 0xff) << 8) | (data[1] & 0xff);
                if (data.length < 2 + topicLen) return;
                String topic = new String(data, 2, topicLen, StandardCharsets.UTF_8);
                int pos = 2 + topicLen;
                int qos = (firstByte >> 1) & 0x03;
                if (qos > 0) pos += 2; // packet identifier
                if (pos > data.length) return;
                byte[] payload = new byte[data.length - pos];
                System.arraycopy(data, pos, payload, 0, payload.length);
                if (topic.endsWith("/presence")) {
                    handlePresence(payload);
                } else if (topic.endsWith("/audio")) {
                    handleAudio(payload);
                }
            } catch (Exception ignored) {}
        }

        private void handlePresence(byte[] payload) {
            try {
                String s = new String(payload, StandardCharsets.UTF_8);
                // format: senderId|displayName|join-or-leave
                String[] parts = s.split("\\|", -1);
                if (parts.length < 3) return;
                String id = parts[0];
                if (id.equals(senderId)) return;
                String name = parts[1].isEmpty() ? id : parts[1];
                boolean leave = "leave".equals(parts[2]);
                synchronized (participants) {
                    if (leave) participants.remove(id);
                    else participants.put(id, new Object[]{name, System.currentTimeMillis()});
                }
                updateParticipantsLabel();
                handler.post(MainActivity.this::updateStatus);
            } catch (Exception ignored) {}
        }

        private void handleAudio(byte[] payload) {
            try {
                // Header: 'P','T', version, type(1=audio,2=end), senderId 8 ascii,
                // seq int32 BE, format byte, nameLen byte, name utf8, then PCM16
                if (payload.length < 18) return;
                if (payload[0] != 'P' || payload[1] != 'T') return;
                int type = payload[3] & 0xff;
                String sender = new String(payload, 4, 8, StandardCharsets.US_ASCII).trim();
                if (sender.equals(senderId)) return; // ignore own echo
                int seq = ((payload[12] & 0xff) << 24) | ((payload[13] & 0xff) << 16)
                        | ((payload[14] & 0xff) << 8) | (payload[15] & 0xff);
                int nameLen = payload[17] & 0xff;
                int headerLen = 18 + nameLen;
                if (payload.length < headerLen) return;
                String name = nameLen > 0
                        ? new String(payload, 18, nameLen, StandardCharsets.UTF_8) : sender;
                AudioPacket pkt = new AudioPacket();
                pkt.sender = sender;
                pkt.name = name;
                pkt.seq = seq;
                pkt.pcm = new byte[payload.length - headerLen];
                System.arraycopy(payload, headerLen, pkt.pcm, 0, pkt.pcm.length);
                onAudioPacket(pkt, type == 2);
            } catch (Exception ignored) {}
        }

        void publishPresence(boolean leave) {
            if (!connected && !leave) return;
            try {
                String s = senderId + "|" + displayName() + "|" + (leave ? "leave" : "join");
                publish(topicBase + "/presence", s.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {}
        }

        void publishAudio(int type, byte[] pcm) {
            try {
                byte[] nameBytes = displayName().getBytes(StandardCharsets.UTF_8);
                if (nameBytes.length > 48) {
                    byte[] trimmed = new byte[48];
                    System.arraycopy(nameBytes, 0, trimmed, 0, 48);
                    nameBytes = trimmed;
                }
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                body.write('P'); body.write('T');
                body.write(1);          // version
                body.write(type);       // 1 audio, 2 end
                byte[] id = senderId.getBytes(StandardCharsets.US_ASCII);
                for (int i = 0; i < 8; i++) body.write(i < id.length ? id[i] : ' ');
                int seq = txSeq++;
                body.write((seq >> 24) & 0xff); body.write((seq >> 16) & 0xff);
                body.write((seq >> 8) & 0xff); body.write(seq & 0xff);
                body.write(1);          // format: 16 kHz mono PCM16
                body.write(nameBytes.length);
                body.write(nameBytes);
                body.write(pcm);
                publish(topicBase + "/audio", body.toByteArray());
            } catch (Exception e) {
                setError("Send failed: " + friendly(e));
                handler.post(MainActivity.this::updateStatus);
            }
        }

        private void publish(String topic, byte[] payload) throws IOException {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            writeUtf(body, topic);
            body.write(payload);
            sendPacket(0x30, body.toByteArray()); // PUBLISH QoS 0
        }

        private int nextPacketId() {
            packetId = packetId >= 65535 ? 1 : packetId + 1;
            return packetId;
        }

        private void writeUtf(ByteArrayOutputStream out, String s) throws IOException {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            out.write((b.length >> 8) & 0xff);
            out.write(b.length & 0xff);
            out.write(b);
        }

        private void sendPacket(int firstByte, byte[] body) throws IOException {
            synchronized (writeLock) {
                OutputStream o = out;
                if (o == null) throw new IOException("not connected");
                ByteArrayOutputStream packet = new ByteArrayOutputStream();
                packet.write(firstByte);
                int len = body.length;
                do {
                    int digit = len % 128;
                    len /= 128;
                    if (len > 0) digit |= 0x80;
                    packet.write(digit);
                } while (len > 0);
                packet.write(body);
                o.write(packet.toByteArray());
                o.flush();
            }
        }

        // Returns {firstByte, remainingLength}
        private int[] readPacketHeader() throws IOException {
            int first = in.read();
            if (first < 0) throw new IOException("broker closed the connection");
            int multiplier = 1;
            int length = 0;
            int digit;
            int count = 0;
            do {
                digit = in.read();
                if (digit < 0) throw new IOException("broker closed the connection");
                length += (digit & 0x7f) * multiplier;
                multiplier *= 128;
                if (++count > 4) throw new IOException("bad MQTT packet length");
            } while ((digit & 0x80) != 0);
            if (length > 1024 * 1024) throw new IOException("MQTT packet too large: " + length);
            return new int[]{first, length};
        }

        private byte[] readFully(int len) throws IOException {
            byte[] data = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(data, off, len - off);
                if (n < 0) throw new IOException("broker closed the connection");
                off += n;
            }
            return data;
        }
    }
}
