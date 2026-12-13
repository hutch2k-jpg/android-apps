package com.mike.stepcounter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;

import java.util.Locale;

/**
 * Foreground service (health type) that keeps listening to the hardware
 * step counter while the app is in the background, so midnight rollover
 * is captured and the notification always shows today's steps.
 * The hardware counter keeps counting even without this service; the
 * service mainly guarantees the day boundary and a live notification.
 */
public class StepService extends Service implements SensorEventListener {
    public static final String ACTION_STOP = "com.mike.stepcounter.STOP_SERVICE";
    private static final int NOTIF_ID = 1001;
    private static final String CHANNEL_ID = "step_counter";

    private SensorManager sensorManager;
    private Sensor stepSensor;
    private long lastNotifMs = 0;
    private int lastNotifSteps = -1;

    public static boolean isRunning(Context c) {
        return StepStore.prefs(c).getBoolean("service_running", false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        }
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notif = buildNotification(StepStore.todaySteps(this));
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Exception e) {
            // If foreground start is refused, do not limp along broken.
            StepStore.prefs(this).edit()
                    .putString("service_error", String.valueOf(e)).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        StepStore.prefs(this).edit()
                .putBoolean("service_running", true)
                .putString("service_error", "").apply();
        if (sensorManager != null && stepSensor != null) {
            sensorManager.registerListener(this, stepSensor,
                    SensorManager.SENSOR_DELAY_NORMAL);
        }
        return START_STICKY;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_STEP_COUNTER) return;
        long cumulative = Math.round(event.values[0]);
        int today = StepStore.onCumulative(this, cumulative);
        long now = System.currentTimeMillis();
        // Throttle notification updates: at most every 30 s, or on change
        // of 50+ steps, so we are not waking the notification shade often.
        if (today != lastNotifSteps
                && (now - lastNotifMs > 30000 || Math.abs(today - lastNotifSteps) >= 50)) {
            lastNotifMs = now;
            lastNotifSteps = today;
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(today));
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onDestroy() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        StepStore.prefs(this).edit().putBoolean("service_running", false).apply();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "Step Counter",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Shows today's step count");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(int steps) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int goal = StepStore.goal(this);
        String text = String.format(Locale.US, "%,d of %,d steps today", steps, goal);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setContentTitle("Step Counter")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }
}
