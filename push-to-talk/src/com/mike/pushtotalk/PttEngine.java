package com.mike.pushtotalk;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;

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
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Shared connection/audio engine for Push to Talk.
 *
 * One instance per process, used by both MainActivity (UI, hold-to-talk)
 * and PttService (foreground service that keeps the party connection,
 * presence and incoming audio alive while the app is in the background
 * or the screen is off). Because both share this engine there is never
 * a duplicate MQTT connection.
 *
 * Audio pipeline (protocol v2, app 1.4):
 *  - 16 kHz mono voice, batched into 80 ms frames (12.5 packets/sec).
 *  - IMA ADPCM compression: 640 bytes/frame, ~64 kbps (was ~256 kbps
 *    raw PCM in 30 ms chunks). Each packet carries the codec state, so
 *    lost/reordered packets never desynchronise the decoder.
 *  - Every packet has a sequence number and timestamp. The receiver
 *    reorders packets in an adaptive jitter buffer (240-640 ms target),
 *    drops late/duplicate packets, and conceals losses by repeating
 *    the last frame with a fade instead of chopping to silence.
 *  - Capture, network publish and playback run on separate threads;
 *    under backpressure the oldest queued audio is dropped rather
 *    than building up latency.
 *  - MQTT QoS 0 for audio: retransmitting stale voice (QoS 1) only
 *    adds delay and jitter; a lost 80 ms frame is concealed instead.
 *
 * Party joining/presence (app 1.5):
 *  - The invite code alone is the party key (see PartyCode): it is
 *    normalised (case/spaces/hyphens ignored) and the party name is
 *    only a local label, so name differences can no longer split a
 *    party. Topics moved to a v2 namespace: a clean break, everyone
 *    creates/joins fresh on 1.5.
 *  - Each party has a deterministic "home" broker derived from the
 *    code, so all phones converge on the same broker. The other
 *    broker is only a fallback; a phone stuck on the fallback probes
 *    for the home broker and migrates back when it is reachable.
 *    (In 1.4 each phone alternated brokers independently after a
 *    drop, which could split one party across two brokers.)
 *  - Presence heartbeats every 5 s, members expire after 20 s, and
 *    joining sends a "hello" that existing members answer at once,
 *    so the member list populates immediately instead of within
 *    a heartbeat or two.
 */
public class PttEngine {

    public interface Listener {
        void onStateChanged();
    }

    static final int SAMPLE_RATE = 16000;
    static final int FRAME_MS = 80;
    static final int FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1000; // 1280
    static final int PROTOCOL_VERSION = 2;
    static final int CODEC_ADPCM = 1;
    static final String[] BROKERS = {"broker.emqx.io", "test.mosquitto.org"};
    static final int BROKER_PORT = 1883;
    static final String PREFS = "ptt";

    private static final int JITTER_MIN_MS = 240;
    private static final int JITTER_DEFAULT_MS = 320;
    private static final int JITTER_MAX_MS = 640;
    private static final int TX_QUEUE_MAX = 30; // ~2.4 s of audio

    private static PttEngine instance;

    public static synchronized PttEngine get(Context context) {
        if (instance == null) {
            instance = new PttEngine(context.getApplicationContext());
        }
        return instance;
    }

    private final Context appContext;
    private final AudioManager audioManager;
    private final SecureRandom random = new SecureRandom();
    private final String senderId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile String displayName = "";
    private volatile boolean wantConnected = false;
    private volatile boolean connected = false;
    private volatile String connectedBroker = "";
    private volatile String currentTopicBase = "";
    private volatile String currentPartyName = "";
    private volatile String currentPartyCode = ""; // normalised (PartyCode)
    private volatile String currentFingerprint = "";
    private volatile String homeBroker = "";
    private volatile String lastError = "";
    private volatile boolean transmitting = false;
    private volatile double volume = 0.9;

    private MqttClient mqtt;
    private Thread recordThread;
    private volatile boolean recording = false;
    private volatile boolean sendEndMarker = false;
    private int txSeq = 0;
    private final Object txSeqLock = new Object();

    // Outbound audio: capture thread enqueues, TX thread publishes, so a
    // slow socket never blocks the microphone.
    private final BlockingQueue<byte[]> txQueue = new LinkedBlockingQueue<>(TX_QUEUE_MAX);

    // ---- Receive jitter buffer (guarded by jitterLock) ----
    private final Object jitterLock = new Object();
    private final TreeMap<Integer, short[]> jitter = new TreeMap<>();
    private boolean streamActive = false;
    private boolean priming = false;
    private long primeDeadlineMs = 0;
    private String streamSender = "";
    private int nextSeq = 0;
    private int endSeq = -1;
    private short[] lastFrame = null;
    private int plcStreak = 0;
    private boolean underrunEpisode = false;
    private long lastPacketArrivalMs = 0;
    private long lastUnderrunMs = 0;
    private long lastAdaptMs = 0;

    private Thread playerThread;
    private volatile boolean playerRunning = false;
    private volatile AudioTrack receiveTrack;
    private volatile String receivingFrom = "";

    // ---- Audio statistics (shown in diagnostics) ----
    private volatile long rxPackets = 0;
    private volatile long rxLost = 0;
    private volatile long rxLate = 0;
    private volatile long rxDup = 0;
    private volatile long rxUnderruns = 0;
    private volatile long rxOldFormat = 0;
    private volatile long txPackets = 0;
    private volatile long txDropped = 0;
    private volatile int jitterTargetMs = JITTER_DEFAULT_MS;
    private volatile long lastStatsNotifyMs = 0;
    private volatile long lastOldFormatNoteMs = 0;

    // Other members seen via presence (self is never stored).
    private final PresenceStore presence = new PresenceStore();
    private volatile long presenceTxCount = 0;
    private volatile long presenceRxCount = 0;
    private volatile long lastPresenceRxMs = 0;
    private volatile long lastHelloResponseMs = 0;

    private final Runnable presenceTick = new Runnable() {
        @Override public void run() {
            if (connected && mqtt != null) {
                mqtt.publishPresence("join");
            }
            presence.prune(System.currentTimeMillis());
            notifyListeners();
            if (wantConnected) handler.postDelayed(this, 5000);
        }
    };

    private static class AudioPacket {
        String sender;
        String name;
        int seq;
        long timestampMs;
        short[] pcm; // decoded samples (audio packets only)
    }

    private PttEngine(Context context) {
        appContext = context;
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        senderId = randomHex(8);
        startPlayer();
        startTxThread();
    }

    // ---------------- Listener / state accessors ----------------

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    /** Re-notify listeners (e.g. after the service stops). */
    public void refresh() {
        notifyListeners();
    }

    private void notifyListeners() {
        for (Listener l : listeners) {
            try { l.onStateChanged(); } catch (Exception ignored) {}
        }
    }

    /** Throttled notify so live stats refresh without flooding the UI. */
    private void notifyStatsThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastStatsNotifyMs >= 1000) {
            lastStatsNotifyMs = now;
            notifyListeners();
        }
    }

    public boolean isWantConnected() { return wantConnected; }
    public boolean isConnected() { return connected; }
    public boolean isTransmitting() { return transmitting; }
    public String getConnectedBroker() { return connectedBroker; }
    public String getPartyName() { return currentPartyName; }
    public String getPartyCode() { return currentPartyCode; }
    public String getPartyFingerprint() { return currentFingerprint; }
    public String getHomeBroker() { return homeBroker; }
    public boolean isOnHomeBroker() {
        return !connectedBroker.isEmpty() && connectedBroker.equals(homeBroker);
    }
    public long getPresenceTxCount() { return presenceTxCount; }
    public long getPresenceRxCount() { return presenceRxCount; }
    public long getLastPresenceRxMs() { return lastPresenceRxMs; }
    public String getLastError() { return lastError; }
    public String getReceivingFrom() { return receivingFrom; }
    public String getSenderId() { return senderId; }
    public double getVolume() { return volume; }

    public void setVolume(double v) {
        volume = Math.max(0, Math.min(1, v));
        AudioTrack t = receiveTrack;
        if (t != null) { try { t.setVolume((float) volume); } catch (Exception ignored) {} }
    }

    public void setError(String msg) {
        lastError = msg == null ? "" : msg;
        notifyListeners();
    }

    public void setDisplayName(String raw) {
        String n = raw == null ? "" : raw.trim();
        if (n.length() > 24) n = n.substring(0, 24);
        displayName = n.replace('|', ' ').replace('\n', ' ');
    }

    public String displayName() {
        return displayName.isEmpty() ? "Guest-" + senderId.substring(0, 4) : displayName;
    }

    private String randomHex(int n) {
        String chars = "0123456789abcdef";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
        return sb.toString();
    }

    public String getAudioStatsText() {
        int bufferedMs;
        synchronized (jitterLock) {
            bufferedMs = jitter.size() * FRAME_MS;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Audio: ADPCM 16 kHz, ").append(FRAME_MS).append(" ms frames, ~64 kbps");
        sb.append("\nReceived: ").append(rxPackets)
                .append("  lost/concealed: ").append(rxLost)
                .append("  late: ").append(rxLate)
                .append("  duplicate: ").append(rxDup)
                .append("  underruns: ").append(rxUnderruns);
        sb.append("\nJitter buffer: target ").append(jitterTargetMs)
                .append(" ms, buffered now ").append(bufferedMs).append(" ms");
        sb.append("\nSent: ").append(txPackets)
                .append("  dropped (backpressure): ").append(txDropped);
        if (rxOldFormat > 0) {
            sb.append("\nOld-version audio ignored: ").append(rxOldFormat)
                    .append(" packets (everyone must update to 1.5)");
        }
        return sb.toString();
    }

    // ---------------- Connection ----------------

    public synchronized void connect(String partyName, String partyCode, String rawDisplayName) {
        setDisplayName(rawDisplayName);
        // The code alone is the party key, normalised so case, spaces
        // and hyphens never matter. The name is only a local label.
        String code = PartyCode.extract(partyCode);
        if (!PartyCode.isValid(code)) {
            lastError = "That party code doesn't look right. Paste the whole invite, "
                    + "or just the code from it (at least " + PartyCode.MIN_LENGTH
                    + " letters/numbers), then tap Join. The party name alone "
                    + "can't join a party - the code is the key.";
            notifyListeners();
            return;
        }
        // Already connected/connecting to this exact party: keep the
        // existing connection (e.g. activity returning from background),
        // just refresh the label/name and re-announce presence.
        if (wantConnected && code.equals(currentPartyCode)) {
            currentPartyName = partyName;
            if (connected && mqtt != null) mqtt.publishPresence("join");
            notifyListeners();
            return;
        }
        disconnectInternal();
        currentPartyName = partyName;
        currentPartyCode = code;
        currentFingerprint = PartyCode.fingerprint(code);
        homeBroker = BROKERS[PartyCode.homeBrokerIndex(code, BROKERS.length)];
        currentTopicBase = PartyCode.topicBase(code);
        wantConnected = true;
        connected = false;
        connectedBroker = "";
        presence.clear();
        presenceTxCount = 0;
        presenceRxCount = 0;
        lastPresenceRxMs = 0;
        synchronized (jitterLock) { resetStreamLocked(); }
        receivingFrom = "";
        lastError = "";
        // Persist so a sticky foreground-service restart can reconnect.
        prefs().edit()
                .putString("bgPartyName", partyName)
                .putString("bgPartyCode", code)
                .putString("bgDisplayName", displayName)
                .apply();
        mqtt = new MqttClient(currentTopicBase);
        mqtt.start();
        handler.removeCallbacks(presenceTick);
        handler.postDelayed(presenceTick, 1000);
        notifyListeners();
    }

    /** Reconnect from persisted background state after a process restart. */
    public synchronized boolean reconnectPersisted() {
        if (wantConnected) return true;
        SharedPreferences p = prefs();
        if (!p.getBoolean("bgEnabled", false)) return false;
        String code = p.getString("bgPartyCode", "");
        if (code == null || code.isEmpty()) return false;
        connect(p.getString("bgPartyName", "Party"), code, p.getString("bgDisplayName", ""));
        return true;
    }

    public synchronized void disconnect() {
        wantConnected = false;
        handler.removeCallbacks(presenceTick);
        disconnectInternal();
        synchronized (jitterLock) { resetStreamLocked(); }
        receivingFrom = "";
        prefs().edit().putBoolean("bgEnabled", false).apply();
        notifyListeners();
    }

    private void disconnectInternal() {
        stopTalkingInternal();
        txQueue.clear();
        MqttClient m = mqtt;
        mqtt = null;
        if (m != null) m.shutdown();
        connected = false;
        connectedBroker = "";
    }

    private SharedPreferences prefs() {
        return appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo info = cm == null ? null : cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    // ---------------- Transmit ----------------

    /** Returns an error message, or null if transmitting started.
     *  Caller must have checked RECORD_AUDIO permission first. */
    public String startTalking() {
        if (transmitting) return null;
        if (!connected || mqtt == null) {
            return "Not connected yet. Create/join a party and tap Connect, wait for Connected in the status, then hold to talk.";
        }
        // Let a previous burst's capture thread finish flushing first.
        Thread prev = recordThread;
        if (prev != null && prev.isAlive()) {
            try { prev.join(400); } catch (InterruptedException ignored) {}
        }
        transmitting = true;
        recording = true;
        sendEndMarker = false;
        receivingFrom = "";
        synchronized (jitterLock) { resetStreamLocked(); } // half-duplex
        requestAudioFocus();
        recordThread = new Thread(this::recordLoop, "ptt-record");
        recordThread.start();
        notifyListeners();
        return null;
    }

    public void stopTalking() {
        boolean was = transmitting;
        if (was) sendEndMarker = true; // capture thread sends it after flushing
        stopTalkingInternal();
        if (was) notifyListeners();
    }

    private void stopTalkingInternal() {
        transmitting = false;
        recording = false;
    }

    private void recordLoop() {
        AudioRecord recorder = null;
        NoiseSuppressor ns = null;
        AutomaticGainControl agc = null;
        AcousticEchoCanceler aec = null;
        Adpcm.Encoder encoder = new Adpcm.Encoder();
        long talkStartMs = System.currentTimeMillis();
        try {
            int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, FRAME_SAMPLES * 2 * 6);
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = new AudioRecord(MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, bufSize);
            }
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                setError("Microphone failed to start (AudioRecord state=" + recorder.getState() + "). Check mic permission and that no other app is using the mic.");
                stopTalkingInternal();
                return;
            }
            // Best-effort voice processing; harmless if unsupported.
            try {
                int session = recorder.getAudioSessionId();
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(session);
                    if (ns != null) ns.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(session);
                    if (agc != null) agc.setEnabled(true);
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(session);
                    if (aec != null) aec.setEnabled(true);
                }
            } catch (Throwable ignored) {}
            recorder.startRecording();
            short[] frame = new short[FRAME_SAMPLES];
            int filled = 0;
            while (recording) {
                int read = recorder.read(frame, filled, FRAME_SAMPLES - filled);
                if (read > 0) {
                    filled += read;
                    if (filled >= FRAME_SAMPLES) {
                        enqueueAudioFrame(encoder, frame, FRAME_SAMPLES,
                                System.currentTimeMillis() - talkStartMs);
                        filled = 0;
                    }
                } else if (read < 0) {
                    setError("Microphone read error code " + read + ".");
                    break;
                }
            }
            // Flush a partial final frame so the last words aren't clipped.
            if (filled >= SAMPLE_RATE / 100) { // at least 10 ms
                enqueueAudioFrame(encoder, frame, filled,
                        System.currentTimeMillis() - talkStartMs);
            }
        } catch (Throwable t) {
            setError("Microphone error: " + t.getMessage());
        } finally {
            if (sendEndMarker) {
                sendEndMarker = false;
                enqueuePacket(buildPacket(2, System.currentTimeMillis() - talkStartMs, null, 0, 0, 0), true);
            }
            if (ns != null) { try { ns.release(); } catch (Exception ignored) {} }
            if (agc != null) { try { agc.release(); } catch (Exception ignored) {} }
            if (aec != null) { try { aec.release(); } catch (Exception ignored) {} }
            if (recorder != null) {
                try { recorder.stop(); } catch (Exception ignored) {}
                try { recorder.release(); } catch (Exception ignored) {}
            }
            notifyListeners();
        }
    }

    private void enqueueAudioFrame(Adpcm.Encoder encoder, short[] frame, int samples, long timestampMs) {
        int predictor = encoder.getPredictor();
        int index = encoder.getIndex();
        byte[] coded = encoder.encode(frame, 0, samples);
        enqueuePacket(buildPacket(1, timestampMs, coded, predictor, index, samples), false);
    }

    /**
     * Protocol v2 packet:
     * 'P','U', version, type(1=audio,2=end), sender[8], seq int32,
     * timestampMs int32, codec, nameLen, name,
     * [audio only: predictor int16, stepIndex, sampleCount int16, ADPCM nibbles]
     * The different magic ('PU' vs v1 'PT') means old-version apps
     * silently ignore these packets instead of playing garbage.
     */
    private byte[] buildPacket(int type, long timestampMs, byte[] coded,
                               int predictor, int index, int samples) {
        byte[] nameBytes = displayName().getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > 48) {
            byte[] trimmed = new byte[48];
            System.arraycopy(nameBytes, 0, trimmed, 0, 48);
            nameBytes = trimmed;
        }
        int seq;
        synchronized (txSeqLock) { seq = txSeq++; }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write('P'); body.write('U');
        body.write(PROTOCOL_VERSION);
        body.write(type);
        byte[] id = senderId.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < 8; i++) body.write(i < id.length ? id[i] : ' ');
        writeInt(body, seq);
        writeInt(body, (int) timestampMs);
        body.write(CODEC_ADPCM);
        body.write(nameBytes.length);
        body.write(nameBytes, 0, nameBytes.length);
        if (type == 1 && coded != null) {
            body.write((predictor >> 8) & 0xff);
            body.write(predictor & 0xff);
            body.write(index & 0xff);
            body.write((samples >> 8) & 0xff);
            body.write(samples & 0xff);
            body.write(coded, 0, coded.length);
        }
        return body.toByteArray();
    }

    private void writeInt(ByteArrayOutputStream out, int v) {
        out.write((v >> 24) & 0xff);
        out.write((v >> 16) & 0xff);
        out.write((v >> 8) & 0xff);
        out.write(v & 0xff);
    }

    private void enqueuePacket(byte[] packet, boolean isEndMarker) {
        if (!txQueue.offer(packet)) {
            // Backpressure: drop the oldest queued audio rather than
            // building latency. The end marker always gets through.
            txQueue.poll();
            txDropped++;
            if (!txQueue.offer(packet) && isEndMarker) {
                txQueue.clear();
                txQueue.offer(packet);
            }
        }
    }

    private void startTxThread() {
        Thread tx = new Thread(() -> {
            while (true) {
                try {
                    byte[] packet = txQueue.poll(500, TimeUnit.MILLISECONDS);
                    if (packet == null) continue;
                    MqttClient m = mqtt;
                    if (m != null && connected) {
                        m.publishAudioBytes(packet);
                        txPackets++;
                    } else {
                        txDropped++;
                    }
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable t) {
                    txDropped++;
                }
            }
        }, "ptt-tx");
        tx.setDaemon(true);
        tx.start();
    }

    // ---------------- Receive / jitter buffer ----------------

    private void resetStreamLocked() {
        jitter.clear();
        streamActive = false;
        priming = false;
        streamSender = "";
        endSeq = -1;
        lastFrame = null;
        plcStreak = 0;
        underrunEpisode = false;
    }

    private void adaptTargetUpLocked() {
        long now = System.currentTimeMillis();
        if (now - lastAdaptMs < 1000) return;
        lastAdaptMs = now;
        jitterTargetMs = Math.min(JITTER_MAX_MS, jitterTargetMs + FRAME_MS);
    }

    private void onAudioPacket(AudioPacket pkt, boolean endMarker) {
        String who = pkt.name != null && !pkt.name.isEmpty() ? pkt.name : pkt.sender;
        presence.seen(pkt.sender, who, System.currentTimeMillis());
        if (transmitting) return; // half-duplex: don't play while talking
        long now = System.currentTimeMillis();
        synchronized (jitterLock) {
            if (endMarker) {
                if (streamActive && pkt.sender.equals(streamSender)) {
                    endSeq = pkt.seq;
                }
                return;
            }
            if (streamActive && !pkt.sender.equals(streamSender)) {
                if (now - lastPacketArrivalMs < 600) {
                    return; // someone else is mid-burst; one talker at a time
                }
                resetStreamLocked();
            }
            if (!streamActive) {
                streamActive = true;
                priming = true;
                primeDeadlineMs = now + jitterTargetMs;
                streamSender = pkt.sender;
                nextSeq = pkt.seq;
                endSeq = -1;
                lastFrame = null;
                plcStreak = 0;
                underrunEpisode = false;
                receivingFrom = who;
                notifyListeners();
            }
            if (pkt.seq < nextSeq) {
                rxLate++;
                adaptTargetUpLocked();
                notifyStatsThrottled();
                return;
            }
            if (pkt.seq > nextSeq + 38) {
                // >3 s sequence gap: previous burst's end marker was lost
                // and this is a new burst. Resync instead of concealing
                // seconds of phantom loss.
                jitter.clear();
                nextSeq = pkt.seq;
                endSeq = -1;
                priming = true;
                primeDeadlineMs = now + jitterTargetMs;
                lastFrame = null;
                plcStreak = 0;
            }
            if (jitter.containsKey(pkt.seq)) {
                rxDup++;
                return;
            }
            jitter.put(pkt.seq, pkt.pcm);
            rxPackets++;
            lastPacketArrivalMs = now;
            receivingFrom = who;
        }
        notifyStatsThrottled();
    }

    private void onOldFormatPacket(String sender) {
        if (sender.equals(senderId)) return;
        rxOldFormat++;
        long now = System.currentTimeMillis();
        if (now - lastOldFormatNoteMs > 15000) {
            lastOldFormatNoteMs = now;
            lastError = "Someone in the party is using an old version of Push to Talk. "
                    + "Audio only works when everyone has updated to version 1.5.";
            notifyListeners();
        }
    }

    private void startPlayer() {
        playerRunning = true;
        playerThread = new Thread(this::playerLoop, "ptt-player");
        playerThread.setDaemon(true);
        playerThread.start();
    }

    private void playerLoop() {
        AudioTrack track = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, FRAME_SAMPLES * 2 * 3);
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
            long nextFrameDueNs = 0;
            while (playerRunning) {
                short[] frame = null;
                boolean endStream = false;
                synchronized (jitterLock) {
                    long now = System.currentTimeMillis();
                    if (!streamActive) {
                        // idle
                    } else if (transmitting) {
                        resetStreamLocked();
                        endStream = true;
                    } else if (priming) {
                        boolean enoughBuffered = jitter.size() * FRAME_MS >= jitterTargetMs;
                        boolean burstEnded = endSeq >= 0;
                        if (enoughBuffered || burstEnded || now >= primeDeadlineMs) {
                            if (!jitter.isEmpty() || endSeq >= 0) {
                                priming = false;
                                nextFrameDueNs = System.nanoTime();
                            } else if (now - lastPacketArrivalMs > 2000) {
                                resetStreamLocked();
                                endStream = true;
                            }
                        }
                    }
                    if (streamActive && !priming) {
                        if (jitter.containsKey(nextSeq)) {
                            frame = jitter.remove(nextSeq);
                            lastFrame = frame;
                            plcStreak = 0;
                            underrunEpisode = false;
                            nextSeq++;
                        } else if (endSeq >= 0 && nextSeq >= endSeq) {
                            resetStreamLocked();
                            endStream = true;
                        } else if (!jitter.isEmpty() || endSeq >= 0) {
                            // Later packets (or the end marker) prove this
                            // frame is lost: conceal it, don't chop.
                            frame = concealFrameLocked();
                            rxLost++;
                            nextSeq++;
                        } else if (now - lastPacketArrivalMs > 2000) {
                            resetStreamLocked();
                            endStream = true;
                        } else {
                            // Buffer ran dry mid-burst: underrun. Conceal a
                            // few frames, then re-prime with a bigger target.
                            if (!underrunEpisode) {
                                underrunEpisode = true;
                                rxUnderruns++;
                                lastUnderrunMs = now;
                                adaptTargetUpLocked();
                            }
                            if (lastFrame != null && plcStreak < 3) {
                                frame = concealFrameLocked();
                                nextSeq++;
                            } else {
                                priming = true;
                                primeDeadlineMs = now + jitterTargetMs;
                            }
                        }
                    }
                    // Slowly shrink the target again when the link is stable
                    // and we are consistently over-buffered.
                    if (streamActive && !priming
                            && now - lastUnderrunMs > 8000
                            && now - lastAdaptMs > 4000
                            && jitterTargetMs > JITTER_MIN_MS
                            && jitter.size() * FRAME_MS > jitterTargetMs + 160) {
                        lastAdaptMs = now;
                        jitterTargetMs = Math.max(JITTER_MIN_MS, jitterTargetMs - 40);
                    }
                }
                if (endStream) {
                    receivingFrom = "";
                    notifyListeners();
                }
                if (frame == null) {
                    Thread.sleep(20);
                    continue;
                }
                // Pace playout at one frame per FRAME_MS; the track buffer
                // absorbs scheduling slop without adding much latency.
                long nowNs = System.nanoTime();
                if (nextFrameDueNs == 0 || nowNs - nextFrameDueNs > 240_000_000L) {
                    nextFrameDueNs = nowNs;
                }
                long sleepNs = nextFrameDueNs - nowNs;
                if (sleepNs > 0) {
                    Thread.sleep(sleepNs / 1_000_000, (int) (sleepNs % 1_000_000));
                }
                nextFrameDueNs += FRAME_MS * 1_000_000L;
                requestAudioFocus();
                track.write(frame, 0, frame.length, AudioTrack.WRITE_BLOCKING);
                notifyStatsThrottled();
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

    /** Packet-loss concealment: repeat the last frame, fading out. */
    private short[] concealFrameLocked() {
        plcStreak++;
        short[] out = new short[FRAME_SAMPLES];
        if (lastFrame == null) return out;
        double fade = Math.pow(0.7, plcStreak);
        int n = Math.min(lastFrame.length, FRAME_SAMPLES);
        for (int i = 0; i < n; i++) {
            out[i] = (short) (lastFrame[i] * fade);
        }
        lastFrame = out;
        return out;
    }

    @SuppressWarnings("deprecation")
    public void requestAudioFocus() {
        if (audioManager != null) {
            try {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            } catch (Exception ignored) {}
        }
    }

    // ---------------- Presence / diagnostics helpers ----------------

    public int participantCount() {
        return presence.otherCount(System.currentTimeMillis()) + 1; // + me
    }

    public List<String> participantNames() {
        List<String> names = new ArrayList<>();
        names.add(displayName() + " (you)");
        for (PresenceStore.Member m : presence.liveMembers(System.currentTimeMillis())) {
            names.add(m.name);
        }
        return names;
    }

    /** Member list with last-seen, for the main screen: two people
     *  with the same display name both show, and a stale member is
     *  visibly stale before they expire. */
    public List<String> participantDetails() {
        long now = System.currentTimeMillis();
        List<String> lines = new ArrayList<>();
        lines.add(displayName() + " (you)");
        for (PresenceStore.Member m : presence.liveMembers(now)) {
            long ago = m.seenSecondsAgo(now);
            lines.add(m.name + (ago <= 1 ? " (just seen)" : " (seen " + ago + "s ago)"));
        }
        return lines;
    }

    public String mediaVolumeText() {
        if (audioManager == null) return "unknown";
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                + "/" + audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                + (audioManager.isStreamMute(AudioManager.STREAM_MUSIC) ? " MUTED" : "");
    }

    public String routedDeviceText() {
        return routedDeviceText(receiveTrack);
    }

    public String routedDeviceText(AudioTrack track) {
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

    // ---------------- Minimal MQTT 3.1.1 client ----------------

    private class MqttClient extends Thread {
        private final String topicBase;
        private volatile boolean running = true;
        private Socket socket;
        private DataInputStream in;
        private OutputStream out;
        private final Object writeLock = new Object();
        private int packetId = 1;
        private volatile boolean migrateToHome = false;

        MqttClient(String topicBase) {
            super("ptt-mqtt");
            setDaemon(true);
            this.topicBase = topicBase;
        }

        void shutdown() {
            running = false;
            try {
                if (connected) {
                    publishPresence("leave");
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

        private String otherBroker() {
            for (String b : BROKERS) {
                if (!b.equals(homeBroker)) return b;
            }
            return homeBroker;
        }

        @Override
        public void run() {
            // Every phone in the party computes the same home broker
            // from the code. Try home first, home again, then the
            // fallback once, then home again... After any successful
            // connection drops, home is tried first again, so phones
            // converge instead of splitting across brokers.
            int failures = 0;
            while (running && wantConnected) {
                boolean useHome = (failures % 3 != 2);
                String broker = useHome ? homeBroker : otherBroker();
                try {
                    connectOnce(broker);
                    if (!running || mqtt != this) break;
                    failures = 0;
                    connected = true;
                    connectedBroker = broker;
                    presence.clear();
                    lastError = "Connected to party \"" + currentPartyName
                            + "\" (party check " + currentFingerprint + ") via " + broker + "."
                            + (useHome ? "" : " That is the fallback server; this party's home server is "
                                    + homeBroker + ", and the app will move back there when it can reach it. "
                                    + "If you can't see the others, check their status shows the same server.")
                            + " Hold the button to talk.";
                    notifyListeners();
                    // "hello" asks existing members to re-announce at
                    // once, so the member list fills immediately.
                    // Resubscription already happened in connectOnce.
                    publishPresence("hello");
                    if (!useHome) startHomeProbeThread();
                    readLoop();
                } catch (Throwable t) {
                    if (migrateToHome) {
                        migrateToHome = false;
                        failures = 0;
                        lastError = "This party's home server (" + homeBroker
                                + ") is reachable again - reconnecting there so the whole party is together...";
                        notifyListeners();
                    } else if (running && wantConnected && mqtt == this) {
                        failures++;
                        String next = (failures % 3 == 2) ? otherBroker() : homeBroker;
                        lastError = "Couldn't reach " + broker + " (" + friendly(t) + "). "
                                + "Retrying via " + next + "... Everyone in the party should end up on "
                                + homeBroker + " (this party's home server). Check internet; "
                                + "some networks block port 1883.";
                        notifyListeners();
                    }
                } finally {
                    if (mqtt == this) {
                        connected = false;
                        connectedBroker = "";
                    }
                    closeSocket();
                    notifyListeners();
                }
                if (!running || !wantConnected) break;
                long backoff = failures == 0 ? 600
                        : Math.min(20000, 1500L << Math.min(failures, 4));
                try { Thread.sleep(backoff); } catch (InterruptedException e) { break; }
            }
        }

        /** While stuck on the fallback broker, periodically check
         *  whether the party's home broker is reachable again; if so,
         *  drop the fallback connection so run() reconnects home.
         *  The probe is a bare MQTT CONNECT/CONNACK/DISCONNECT: it
         *  subscribes to nothing and publishes no presence. */
        private void startHomeProbeThread() {
            Thread probe = new Thread(() -> {
                while (running && wantConnected && mqtt == this && connected
                        && !homeBroker.equals(connectedBroker)) {
                    try { Thread.sleep(45000); } catch (InterruptedException e) { return; }
                    if (!running || !wantConnected || mqtt != this || !connected
                            || homeBroker.equals(connectedBroker)) return;
                    if (probeBroker(homeBroker)) {
                        migrateToHome = true;
                        closeSocket(); // breaks readLoop; run() reconnects home
                        return;
                    }
                }
            }, "ptt-home-probe");
            probe.setDaemon(true);
            probe.start();
        }

        private boolean probeBroker(String broker) {
            Socket probeSocket = null;
            try {
                probeSocket = new Socket();
                probeSocket.connect(new InetSocketAddress(broker, BROKER_PORT), 6000);
                probeSocket.setSoTimeout(6000);
                OutputStream probeOut = probeSocket.getOutputStream();
                DataInputStream probeIn = new DataInputStream(probeSocket.getInputStream());
                ByteArrayOutputStream vh = new ByteArrayOutputStream();
                writeUtf(vh, "MQTT");
                vh.write(4);
                vh.write(0x02); // clean session
                vh.write(0); vh.write(30); // keepalive 30s
                ByteArrayOutputStream payload = new ByteArrayOutputStream();
                writeUtf(payload, "mike-ptt-probe-" + senderId + "-" + randomHex(6));
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                body.write(vh.toByteArray());
                body.write(payload.toByteArray());
                probeOut.write(encodePacket(0x10, body.toByteArray()));
                probeOut.flush();
                int first = probeIn.read();
                if (first < 0 || (first & 0xF0) != 0x20) return false;
                int length = probeIn.read();
                if (length < 2) return false;
                byte[] connack = new byte[length];
                int off = 0;
                while (off < length) {
                    int n = probeIn.read(connack, off, length - off);
                    if (n < 0) return false;
                    off += n;
                }
                boolean ok = connack[1] == 0;
                try {
                    probeOut.write(encodePacket(0xE0, new byte[0]));
                    probeOut.flush();
                } catch (Exception ignored) {}
                return ok;
            } catch (Exception e) {
                return false;
            } finally {
                try { if (probeSocket != null) probeSocket.close(); } catch (Exception ignored) {}
            }
        }

        private String friendly(Throwable t) {
            String m = t.getMessage();
            return (m == null || m.isEmpty()) ? t.getClass().getSimpleName() : m;
        }

        private void connectOnce(String broker) throws IOException {
            socket = new Socket();
            socket.setTcpNoDelay(true); // voice packets must not wait to coalesce
            socket.connect(new InetSocketAddress(broker, BROKER_PORT), 8000);
            socket.setSoTimeout(70000);
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();

            ByteArrayOutputStream vh = new ByteArrayOutputStream();
            writeUtf(vh, "MQTT");
            vh.write(4);
            vh.write(0x02); // clean session
            vh.write(0); vh.write(60); // keepalive 60s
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

            int pid = nextPacketId();
            ByteArrayOutputStream sub = new ByteArrayOutputStream();
            sub.write((pid >> 8) & 0xff); sub.write(pid & 0xff);
            writeUtf(sub, topicBase + "/#");
            sub.write(0); // QoS 0: see class comment
            sendPacket(0x82, sub.toByteArray());

            long deadline = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < deadline) {
                int[] h = readPacketHeader();
                byte[] data = readFully(h[1]);
                int type = (h[0] & 0xF0) >> 4;
                if (type == 9) { // SUBACK
                    if (data.length >= 3 && (data[2] & 0x80) != 0) {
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
                        if (running && connected) sendPacket(0xC0, new byte[0]);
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
                if (qos > 0) pos += 2;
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
                String[] parts = s.split("\\|", -1);
                if (parts.length < 3) return;
                String id = parts[0];
                if (id.equals(senderId)) return;
                String name = parts[1].isEmpty() ? id : parts[1];
                String state = parts[2];
                presenceRxCount++;
                lastPresenceRxMs = System.currentTimeMillis();
                if ("leave".equals(state)) {
                    presence.remove(id);
                } else {
                    presence.seen(id, name, System.currentTimeMillis());
                    if ("hello".equals(state)) {
                        // Someone just joined/reconnected: re-announce
                        // at once so their member list fills immediately
                        // (throttled so a busy party doesn't storm).
                        long now = System.currentTimeMillis();
                        if (connected && now - lastHelloResponseMs >= 1000) {
                            lastHelloResponseMs = now;
                            publishPresence("join");
                        }
                    }
                }
                notifyListeners();
            } catch (Exception ignored) {}
        }

        private void handleAudio(byte[] payload) {
            try {
                if (payload.length < 22) return;
                if (payload[0] == 'P' && payload[1] == 'T') {
                    // Protocol v1 (app 1.3 and older): raw PCM, incompatible.
                    String sender = new String(payload, 4, 8, StandardCharsets.US_ASCII).trim();
                    onOldFormatPacket(sender);
                    return;
                }
                if (payload[0] != 'P' || payload[1] != 'U') return;
                if ((payload[2] & 0xff) != PROTOCOL_VERSION) return;
                int type = payload[3] & 0xff;
                String sender = new String(payload, 4, 8, StandardCharsets.US_ASCII).trim();
                if (sender.equals(senderId)) return;
                int seq = readInt(payload, 12);
                long timestampMs = readInt(payload, 16) & 0xffffffffL;
                int codec = payload[20] & 0xff;
                int nameLen = payload[21] & 0xff;
                int pos = 22 + nameLen;
                if (payload.length < pos) return;
                String name = nameLen > 0
                        ? new String(payload, 22, nameLen, StandardCharsets.UTF_8) : sender;
                AudioPacket pkt = new AudioPacket();
                pkt.sender = sender;
                pkt.name = name;
                pkt.seq = seq;
                pkt.timestampMs = timestampMs;
                if (type == 2) {
                    onAudioPacket(pkt, true);
                    return;
                }
                if (type != 1 || codec != CODEC_ADPCM) return;
                if (payload.length < pos + 5) return;
                int predictor = (payload[pos] << 8) | (payload[pos + 1] & 0xff);
                int index = payload[pos + 2] & 0xff;
                int samples = ((payload[pos + 3] & 0xff) << 8) | (payload[pos + 4] & 0xff);
                pos += 5;
                if (samples <= 0 || samples > FRAME_SAMPLES * 2) return;
                if (payload.length < pos + (samples + 1) / 2) return;
                Adpcm.Decoder decoder = new Adpcm.Decoder();
                decoder.reset(predictor, index);
                pkt.pcm = decoder.decode(payload, pos, samples);
                onAudioPacket(pkt, false);
            } catch (Exception ignored) {}
        }

        private int readInt(byte[] b, int off) {
            return ((b[off] & 0xff) << 24) | ((b[off + 1] & 0xff) << 16)
                    | ((b[off + 2] & 0xff) << 8) | (b[off + 3] & 0xff);
        }

        /** state: "hello" (just joined, please re-announce),
         *  "join" (heartbeat / hello response), or "leave". */
        void publishPresence(String state) {
            if (!connected && !"leave".equals(state)) return;
            try {
                String s = senderId + "|" + displayName() + "|" + state;
                publish(topicBase + "/presence", s.getBytes(StandardCharsets.UTF_8));
                presenceTxCount++;
            } catch (Exception ignored) {}
        }

        void publishAudioBytes(byte[] packet) {
            try {
                publish(topicBase + "/audio", packet);
            } catch (Exception e) {
                lastError = "Send failed: " + friendly(e);
                notifyListeners();
                throw new RuntimeException(e);
            }
        }

        private void publish(String topic, byte[] payload) throws IOException {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            writeUtf(body, topic);
            body.write(payload);
            sendPacket(0x30, body.toByteArray()); // QoS 0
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

        private byte[] encodePacket(int firstByte, byte[] body) {
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            packet.write(firstByte);
            int len = body.length;
            do {
                int digit = len % 128;
                len /= 128;
                if (len > 0) digit |= 0x80;
                packet.write(digit);
            } while (len > 0);
            packet.write(body, 0, body.length);
            return packet.toByteArray();
        }

        private void sendPacket(int firstByte, byte[] body) throws IOException {
            synchronized (writeLock) {
                OutputStream o = out;
                if (o == null) throw new IOException("not connected");
                o.write(encodePacket(firstByte, body));
                o.flush();
            }
        }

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
