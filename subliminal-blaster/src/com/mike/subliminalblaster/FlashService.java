package com.mike.subliminalblaster;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Random;

/**
 * Foreground service that flashes affirmations in a touch-through overlay
 * window over other apps, until the timer ends or the user stops it.
 */
public class FlashService extends Service implements FlashEngine.Listener {
    public static final String ACTION_START = "com.mike.subliminalblaster.START";
    public static final String ACTION_PAUSE = "com.mike.subliminalblaster.PAUSE";
    public static final String ACTION_RESUME = "com.mike.subliminalblaster.RESUME";
    public static final String ACTION_STOP = "com.mike.subliminalblaster.STOP";

    private static final String CHANNEL = "flash_session";
    private static final int NOTIF_ID = 42;

    // Live state read by MainActivity (same process).
    public static volatile boolean running = false;
    public static volatile boolean paused = false;
    public static volatile long remainingMs = -1;
    public static volatile int flashes = 0;

    private WindowManager wm;
    private TextView overlayText;
    private WindowManager.LayoutParams overlayParams;
    private FlashEngine engine;
    private Prefs.Settings settings;
    private long lastNotifUpdate = 0;
    private final Random random = new Random();

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopSession(false);
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE.equals(action)) {
            if (engine != null) engine.pause();
            syncState();
            updateNotification();
            return START_STICKY;
        }
        if (ACTION_RESUME.equals(action)) {
            if (engine != null) engine.resume();
            syncState();
            updateNotification();
            return START_STICKY;
        }
        // START (default)
        if (engine != null && engine.isRunning()) {
            updateNotification();
            return START_STICKY;
        }
        startSession();
        return START_STICKY;
    }

    private void startSession() {
        settings = Prefs.loadSettings(this);
        List<String> texts = Prefs.enabledTexts(this);
        if (texts.isEmpty()) {
            Toast.makeText(this, "No affirmations are enabled. Turn some on in the app first.",
                    Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is off. Open Subliminal Blaster and tap "
                    + "\"Allow display over other apps\".", Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        createChannel();
        Notification notif = buildNotification("Starting…");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notif);
        }
        createOverlay();
        engine = new FlashEngine(settings, texts, this);
        running = true;
        paused = false;
        flashes = 0;
        engine.start();
        syncState();
        updateNotification();
    }

    private void stopSession(boolean finished) {
        if (engine != null) { engine.stop(); engine = null; }
        removeOverlay();
        running = false;
        paused = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (engine != null) { engine.stop(); engine = null; }
        removeOverlay();
        running = false;
        paused = false;
        super.onDestroy();
    }

    // ---- FlashEngine.Listener ----

    @Override public void show(String text) {
        if (overlayText == null) return;
        overlayText.setText(text);
        applyPosition();
        overlayText.setVisibility(TextView.VISIBLE);
    }

    @Override public void hide() {
        if (overlayText != null) overlayText.setVisibility(TextView.INVISIBLE);
    }

    @Override public void tick(long remaining, int flashCount) {
        remainingMs = remaining;
        flashes = flashCount;
        long now = System.currentTimeMillis();
        if (now - lastNotifUpdate >= 1000) {
            lastNotifUpdate = now;
            updateNotification();
        }
    }

    @Override public void finished(int totalFlashes) {
        flashes = totalFlashes;
        if (settings != null && settings.vibrateOnFinish) {
            try {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        v.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        v.vibrate(400);
                    }
                }
            } catch (Exception ignored) { }
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            Notification done = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Subliminal Blaster session complete")
                    .setContentText(totalFlashes + " affirmations flashed. Nice work.")
                    .setContentIntent(openAppIntent())
                    .setAutoCancel(true)
                    .build();
            nm.notify(NOTIF_ID + 1, done);
        }
        stopSession(true);
    }

    private void syncState() {
        if (engine != null) {
            running = engine.isRunning();
            paused = engine.isPaused();
            remainingMs = engine.remainingMs();
            flashes = engine.getFlashes();
        }
    }

    // ---- Overlay window ----

    private void createOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlayText = new TextView(this);
        overlayText.setTextSize(settings.textSizeSp);
        overlayText.setTextColor(Prefs.COLOR_VALUES[settings.colorIndex]);
        overlayText.setAlpha(settings.opacity / 100f);
        overlayText.setGravity(Gravity.CENTER);
        overlayText.setPadding(dp(18), dp(10), dp(18), dp(10));
        overlayText.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.92));
        if (settings.pill) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(170, 20, 8, 40));
            bg.setCornerRadius(dp(24));
            overlayText.setBackground(bg);
        }
        overlayText.setVisibility(TextView.INVISIBLE);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        applyPosition();
        try {
            wm.addView(overlayText, overlayParams);
        } catch (Exception e) {
            Toast.makeText(this, "Could not show the overlay: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            stopSession(false);
        }
    }

    private void applyPosition() {
        if (overlayParams == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        switch (settings.position) {
            case Prefs.POS_TOP:
                overlayParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                overlayParams.x = 0;
                overlayParams.y = dp(70);
                break;
            case Prefs.POS_BOTTOM:
                overlayParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                overlayParams.x = 0;
                overlayParams.y = dp(90);
                break;
            case Prefs.POS_RANDOM:
                overlayParams.gravity = Gravity.TOP | Gravity.START;
                overlayParams.x = random.nextInt(Math.max(1, dm.widthPixels / 3));
                overlayParams.y = dp(60) + random.nextInt(Math.max(1, dm.heightPixels / 2));
                break;
            default:
                overlayParams.gravity = Gravity.CENTER;
                overlayParams.x = 0;
                overlayParams.y = 0;
        }
        if (wm != null && overlayText != null && overlayText.isAttachedToWindow()) {
            try { wm.updateViewLayout(overlayText, overlayParams); } catch (Exception ignored) { }
        }
    }

    private void removeOverlay() {
        if (wm != null && overlayText != null) {
            try { wm.removeView(overlayText); } catch (Exception ignored) { }
        }
        overlayText = null;
    }

    // ---- Notification ----

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL, "Flash sessions", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Shows while affirmations are flashing, with Pause and Stop.");
                nm.createNotificationChannel(ch);
            }
        }
    }

    private PendingIntent openAppIntent() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent serviceIntent(String action, int code) {
        Intent i = new Intent(this, FlashService.class);
        i.setAction(action);
        return PendingIntent.getService(this, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Subliminal Blaster")
                .setContentText(text)
                .setContentIntent(openAppIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (paused) {
            b.addAction(android.R.drawable.ic_media_play, "Resume",
                    serviceIntent(ACTION_RESUME, 1));
        } else {
            b.addAction(android.R.drawable.ic_media_pause, "Pause",
                    serviceIntent(ACTION_PAUSE, 2));
        }
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop",
                serviceIntent(ACTION_STOP, 3));
        return b.build();
    }

    private void updateNotification() {
        if (!running) return;
        String text;
        if (paused) {
            text = "Paused — " + flashes + " flashed so far";
        } else if (remainingMs < 0) {
            text = "Flashing affirmations — " + flashes + " so far (infinite)";
        } else {
            text = "Flashing affirmations — " + FlashEngine.formatRemaining(remainingMs)
                    + " left, " + flashes + " flashed";
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
