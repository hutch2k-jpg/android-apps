package com.mike.pushtotalk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Foreground service that keeps the party connection alive in the
 * background / with the screen off.
 *
 * The actual MQTT connection, presence and incoming-audio playback live
 * in the shared PttEngine; this service only provides the foreground
 * status, the persistent notification, and a partial wake lock so the
 * CPU does not sleep through incoming audio while background mode is on.
 *
 * Started explicitly from the app while it is in the foreground (Android
 * restricts starting foreground services from the background).
 * Transmitting stays in-app: hold-to-talk is on the main screen.
 */
public class PttService extends Service implements PttEngine.Listener {

    public static final String ACTION_START = "com.mike.pushtotalk.START_BACKGROUND";
    public static final String ACTION_STOP = "com.mike.pushtotalk.STOP_BACKGROUND";
    private static final String CHANNEL_ID = "party_background";
    private static final int NOTIFICATION_ID = 1001;

    private static volatile boolean running = false;

    public static boolean isRunning() {
        return running;
    }

    /** Called when the activity stops the service, so UI state updates
     *  immediately instead of waiting for onDestroy. */
    static void noteStopped() {
        running = false;
    }

    private PttEngine engine;
    private PowerManager.WakeLock wakeLock;
    private String lastNotificationText = "";

    @Override
    public void onCreate() {
        super.onCreate();
        engine = PttEngine.get(this);
        engine.addListener(this);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            // Stop action from the notification: full disconnect + stop.
            engine.disconnect();
            stopBackground();
            return START_NOT_STICKY;
        }
        // ACTION_START, or a sticky restart with a null intent after the
        // process was killed: reconnect from persisted state if needed.
        if (!engine.isWantConnected()) {
            if (!engine.reconnectPersisted()) {
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        getSharedPreferences(PttEngine.PREFS, MODE_PRIVATE)
                .edit().putBoolean("bgEnabled", true).apply();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, buildNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, buildNotification());
            }
        } catch (Exception e) {
            // E.g. Android refused a background foreground-service start
            // after a sticky restart. Don't crash; the user can re-enable
            // background mode from the app.
            engine.setError("Background mode could not start: " + e.getMessage()
                    + ". Open the app and tap \"Run in background\" again.");
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        acquireWakeLock();
        lastNotificationText = notificationText();
        engine.setError("Background mode on: you can leave the app or turn the screen off and still hear the party. "
                + "Tap the notification to come back and talk; use its Stop action to disconnect.");
        return START_STICKY;
    }

    @Override
    public void onStateChanged() {
        if (!running) return;
        String text = notificationText();
        if (!text.equals(lastNotificationText)) {
            lastNotificationText = text;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private String notificationText() {
        String party = engine.getPartyName().isEmpty() ? "party" : "\"" + engine.getPartyName() + "\"";
        if (!engine.getReceivingFrom().isEmpty()) {
            return "Receiving from " + engine.getReceivingFrom() + " in " + party;
        }
        if (engine.isTransmitting()) {
            return "You are talking in " + party;
        }
        if (engine.isConnected()) {
            return "Connected to " + party + " (" + engine.participantCount() + " in party) - listening";
        }
        if (engine.isWantConnected()) {
            return "Reconnecting to " + party + "...";
        }
        return "Background mode on";
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, PttService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder
                .setContentTitle("Push to Talk - background mode")
                .setContentText(notificationText())
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Party background mode", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Shows while Push to Talk keeps your party connection alive in the background");
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) return;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "PushToTalk:backgroundParty");
            wakeLock.setReferenceCounted(false);
            // Safety timeout: even if something goes wrong, the lock
            // cannot drain the battery forever. 12 hours covers a shift;
            // stopping background mode releases it much sooner.
            wakeLock.acquire(12L * 60L * 60L * 1000L);
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {}
        wakeLock = null;
    }

    private void stopBackground() {
        running = false;
        releaseWakeLock();
        getSharedPreferences(PttEngine.PREFS, MODE_PRIVATE)
                .edit().putBoolean("bgEnabled", false).apply();
        stopForeground(true);
        stopSelf();
        if (engine != null) engine.refresh();
    }

    @Override
    public void onDestroy() {
        running = false;
        releaseWakeLock();
        if (engine != null) {
            engine.removeListener(this);
            engine.refresh();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
