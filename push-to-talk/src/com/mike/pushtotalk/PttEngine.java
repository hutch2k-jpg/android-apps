package com.mike.pushtotalk;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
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
 */
public class PttEngine {

    public interface Listener {
        void onStateChanged();
    }

    static final int SAMPLE_RATE = 16000;
    static final int FRAME_SAMPLES = 480; // 30 ms at 16 kHz
    static final String[] BROKERS = {"broker.emqx.io", "test.mosquitto.org"};
    static final int BROKER_PORT = 1883;
    static final String PREFS = "ptt";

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
    private volatile String currentPartyCode = "";
    private volatile String lastError = "";
    private volatile boolean transmitting = false;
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
            notifyListeners();
            if (wantConnected) handler.postDelayed(this, 10000);
        }
    };

    private static class AudioPacket {
        String sender;
        String name;
        int seq;
        byte[] pcm;
    }

    private PttEngine(Context context) {
        appContext = context;
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        senderId = randomHex(8);
        startPlayer();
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

    public boolean isWantConnected() { return wantConnected; }
    public boolean isConnected() { return connected; }
    public boolean isTransmitting() { return transmitting; }
    public String getConnectedBroker() { return connectedBroker; }
    public String getPartyName() { return currentPartyName; }
    public String getPartyCode() { return currentPartyCode; }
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

    // ---------------- Connection ----------------

    public synchronized void connect(String partyName, String partyCode, String rawDisplayName) {
        setDisplayName(rawDisplayName);
        // Already connected/connecting to this exact party: keep the
        // existing connection (e.g. activity returning from background).
        if (wantConnected && partyCode.equals(currentPartyCode)) {
            currentPartyName = partyName;
            notifyListeners();
            return;
        }
        disconnectInternal();
        currentPartyName = partyName;
        currentPartyCode = partyCode;
        currentTopicBase = "mike-ptt/v1/" + partyCode;
        wantConnected = true;
        connected = false;
        connectedBroker = "";
        synchronized (participants) { participants.clear(); }
        receivingFrom = "";
        lastError = "";
        // Persist so a sticky foreground-service restart can reconnect.
        prefs().edit()
                .putString("bgPartyName", partyName)
                .putString("bgPartyCode", partyCode)
                .putString("bgDisplayName", displayName)
                .apply();
        mqtt = new MqttClient(currentTopicBase);
        mqtt.start();
        handler.removeCallbacks(presenceTick);
        handler.postDelayed(presenceTick, 3000);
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
        receivingFrom = "";
        prefs().edit().putBoolean("bgEnabled", false).apply();
        notifyListeners();
    }

    private void disconnectInternal() {
        stopTalkingInternal();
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

    // ---------------- Talk / receive ----------------

    /** Returns an error message, or null if transmitting started.
     *  Caller must have checked RECORD_AUDIO permission first. */
    public String startTalking() {
        if (transmitting) return null;
        if (!connected || mqtt == null) {
            return "Not connected yet. Create/join a party and tap Connect, wait for Connected in the status, then hold to talk.";
        }
        transmitting = true;
        recording = true;
        receivingFrom = "";
        requestAudioFocus();
        recordThread = new Thread(this::recordLoop, "ptt-record");
        recordThread.start();
        notifyListeners();
        return null;
    }

    public void stopTalking() {
        boolean was = transmitting;
        stopTalkingInternal();
        if (was && mqtt != null && connected) {
            mqtt.publishAudio(2, new byte[0]); // end-of-transmission marker
        }
        notifyListeners();
    }

    private void stopTalkingInternal() {
        transmitting = false;
        recording = false;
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
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = new AudioRecord(MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, bufSize);
            }
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                setError("Microphone failed to start (AudioRecord state=" + recorder.getState() + "). Check mic permission and that no other app is using the mic.");
                stopTalkingInternal();
                notifyListeners();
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
            notifyListeners();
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
                    notifyListeners();
                }
            }, 450);
            return;
        }
        receivingFrom = who;
        lastReceiveMs = System.currentTimeMillis();
        if (playQueue.size() > 60) playQueue.poll(); // drop oldest if badly behind
        playQueue.offer(pkt);
        notifyListeners();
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
                        notifyListeners();
                    }
                    continue;
                }
                if (!primed) {
                    Thread.sleep(80); // small jitter buffer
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
    public void requestAudioFocus() {
        if (audioManager != null) {
            try {
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            } catch (Exception ignored) {}
        }
    }

    // ---------------- Presence / diagnostics helpers ----------------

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

    public int participantCount() {
        pruneParticipants();
        synchronized (participants) {
            return participants.size() + 1; // + me
        }
    }

    public List<String> participantNames() {
        pruneParticipants();
        List<String> names = new ArrayList<>();
        names.add(displayName() + " (you)");
        synchronized (participants) {
            List<String> others = new ArrayList<>();
            for (Object[] v : participants.values()) others.add(String.valueOf(v[0]));
            Collections.sort(others);
            names.addAll(others);
        }
        return names;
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

        MqttClient(String topicBase) {
            super("ptt-mqtt");
            setDaemon(true);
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
                    lastError = "Connected to party \"" + currentPartyName + "\". Hold the button to talk.";
                    notifyListeners();
                    publishPresence(false);
                    readLoop();
                } catch (Throwable t) {
                    if (running && wantConnected && mqtt == this) {
                        lastError = "Connection to " + broker + " failed/lost: " + friendly(t)
                                + ". Retrying" + (attempt % BROKERS.length == 0 ? " with fallback broker..." : "...")
                                + " Check internet; some networks block port 1883.";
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
            socket.setSoTimeout(70000);
            socket.setTcpNoDelay(true);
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
            sub.write(0);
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
                boolean leave = "leave".equals(parts[2]);
                synchronized (participants) {
                    if (leave) participants.remove(id);
                    else participants.put(id, new Object[]{name, System.currentTimeMillis()});
                }
                notifyListeners();
            } catch (Exception ignored) {}
        }

        private void handleAudio(byte[] payload) {
            try {
                if (payload.length < 18) return;
                if (payload[0] != 'P' || payload[1] != 'T') return;
                int type = payload[3] & 0xff;
                String sender = new String(payload, 4, 8, StandardCharsets.US_ASCII).trim();
                if (sender.equals(senderId)) return;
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
                body.write(1);
                body.write(type);
                byte[] id = senderId.getBytes(StandardCharsets.US_ASCII);
                for (int i = 0; i < 8; i++) body.write(i < id.length ? id[i] : ' ');
                int seq = txSeq++;
                body.write((seq >> 24) & 0xff); body.write((seq >> 16) & 0xff);
                body.write((seq >> 8) & 0xff); body.write(seq & 0xff);
                body.write(1);
                body.write(nameBytes.length);
                body.write(nameBytes);
                body.write(pcm);
                publish(topicBase + "/audio", body.toByteArray());
            } catch (Exception e) {
                lastError = "Send failed: " + friendly(e);
                notifyListeners();
            }
        }

        private void publish(String topic, byte[] payload) throws IOException {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            writeUtf(body, topic);
            body.write(payload);
            sendPacket(0x30, body.toByteArray());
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
