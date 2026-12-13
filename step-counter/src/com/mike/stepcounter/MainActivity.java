package com.mike.stepcounter;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity implements SensorEventListener {
    private static final int REQ_ACTIVITY = 101;
    private static final int REQ_NOTIFICATIONS = 102;

    private SensorManager sensorManager;
    private Sensor stepSensor;
    private Sensor accelSensor;
    private boolean usingFallback = false;

    private TextView stepsView;
    private TextView goalView;
    private TextView statsView;
    private TextView statusView;
    private TextView historyView;
    private TextView walkTestView;
    private ProgressBar progressBar;
    private EditText goalInput;
    private EditText strideInput;
    private Button permissionButton;
    private Button serviceButton;
    private HistoryChart chart;

    private long lastCumulativeSeen = -1;
    private String lastError = "";

    // Walk test
    private boolean walkTestActive = false;
    private long walkTestStartCumulative = -1;
    private int walkTestStartFallback = 0;

    // Accelerometer fallback peak detection
    private double lastMagnitude = 0;
    private long lastPeakMs = 0;
    private boolean aboveThreshold = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        usingFallback = (stepSensor == null && accelSensor != null);
        buildUi();
        if (!hasActivityPermission()) {
            requestActivityPermission();
        }
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerSensors();
        // Steps taken while the app was closed are included because the
        // hardware counter kept counting; the next event (delivered
        // promptly on register) recomputes today from the cumulative value.
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }

    private void registerSensors() {
        if (sensorManager == null) return;
        sensorManager.unregisterListener(this);
        if (stepSensor != null) {
            boolean ok = sensorManager.registerListener(this, stepSensor,
                    SensorManager.SENSOR_DELAY_NORMAL);
            if (!ok) lastError = "Could not register step sensor listener.";
        } else if (accelSensor != null) {
            sensorManager.registerListener(this, accelSensor,
                    SensorManager.SENSOR_DELAY_GAME);
        }
    }

    // ---------- permissions ----------
    private boolean hasActivityPermission() {
        if (Build.VERSION.SDK_INT < 29) return true;
        return checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestActivityPermission() {
        if (Build.VERSION.SDK_INT >= 29) {
            requestPermissions(
                    new String[]{Manifest.permission.ACTIVITY_RECOGNITION},
                    REQ_ACTIVITY);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_ACTIVITY) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                lastError = "";
                registerSensors();
                startBackgroundService();
            } else {
                lastError = "Physical activity permission denied — the step "
                        + "sensor will not report steps until it is allowed.";
            }
        }
        refresh();
    }

    // ---------- background service ----------
    private void startBackgroundService() {
        if (stepSensor == null) {
            lastError = "No hardware step sensor, so background counting "
                    + "is unavailable; accelerometer estimate works only "
                    + "while the app is open.";
            refresh();
            return;
        }
        requestNotificationPermissionIfNeeded();
        Intent i = new Intent(this, StepService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Exception e) {
            lastError = "Could not start background counting: " + e.getMessage();
        }
        refresh();
    }

    private void stopBackgroundService() {
        stopService(new Intent(this, StepService.class));
        StepStore.prefs(this).edit().putBoolean("service_running", false).apply();
        refresh();
    }

    // ---------- sensor events ----------
    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_STEP_COUNTER) {
            lastCumulativeSeen = Math.round(event.values[0]);
            StepStore.onCumulative(this, lastCumulativeSeen);
            refresh();
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER
                && usingFallback) {
            double x = event.values[0], y = event.values[1], z = event.values[2];
            double magnitude = Math.sqrt(x * x + y * y + z * z);
            long now = System.currentTimeMillis();
            // Simple peak detection: magnitude crosses ~12 m/s^2 upward,
            // with a 300 ms refractory period. This is an estimate only.
            if (magnitude > 12.0 && !aboveThreshold && now - lastPeakMs > 300) {
                aboveThreshold = true;
                lastPeakMs = now;
                StepStore.addFallbackStep(this);
                refresh();
            } else if (magnitude < 10.5) {
                aboveThreshold = false;
            }
            lastMagnitude = magnitude;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    // ---------- UI ----------
    private TextView label(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 16, 0, 6);
        return t;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 8, 0, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(16, 20, 28));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);
        scroll.addView(root);

        TextView title = label("Step Counter", 32, true, Color.WHITE);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 4);
        root.addView(title, matchWrap());

        TextView sub = label("Today's steps", 16, false, Color.rgb(180, 195, 215));
        sub.setGravity(Gravity.CENTER);
        root.addView(sub, matchWrap());

        stepsView = label("0", 72, true, Color.WHITE);
        stepsView.setGravity(Gravity.CENTER);
        stepsView.setPadding(0, 8, 0, 0);
        root.addView(stepsView, matchWrap());

        goalView = label("", 16, false, Color.rgb(180, 195, 215));
        goalView.setGravity(Gravity.CENTER);
        root.addView(goalView, matchWrap());

        progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        LinearLayout.LayoutParams plp = matchWrap();
        plp.height = 36;
        plp.setMargins(0, 16, 0, 8);
        progressBar.setLayoutParams(plp);
        root.addView(progressBar);

        statsView = label("", 16, false, Color.WHITE);
        root.addView(statsView, matchWrap());

        Button helpButton = button("Help");
        helpButton.setOnClickListener(v -> showHelp());
        root.addView(helpButton);

        permissionButton = button("Allow physical activity permission");
        permissionButton.setOnClickListener(v -> requestActivityPermission());
        root.addView(permissionButton);

        serviceButton = button("Start background counting");
        serviceButton.setOnClickListener(v -> {
            if (StepService.isRunning(this)) stopBackgroundService();
            else startBackgroundService();
        });
        root.addView(serviceButton);

        root.addView(label("Walk test", 18, true, Color.WHITE), matchWrap());
        TextView walkHelp = label(
                "Tap Start walk test, walk 20 steps, then tap Finish. "
                + "The app reports how many steps the sensor counted.",
                14, false, Color.rgb(180, 195, 215));
        root.addView(walkHelp, matchWrap());
        Button walkButton = button("Start walk test (walk 20 steps)");
        walkTestView = label("", 15, false, Color.rgb(255, 220, 130));
        walkButton.setOnClickListener(v -> {
            if (!walkTestActive) {
                walkTestActive = true;
                walkTestStartCumulative = lastCumulativeSeen >= 0
                        ? lastCumulativeSeen : StepStore.lastCumulative(this);
                walkTestStartFallback = StepStore.fallbackSteps(this);
                walkButton.setText("Finish walk test");
                walkTestView.setText("Walk test running — walk 20 steps, "
                        + "then tap Finish. Note: some phones batch step "
                        + "sensor events, so the count may update in bursts.");
            } else {
                walkTestActive = false;
                walkButton.setText("Start walk test (walk 20 steps)");
                long counted;
                if (usingFallback) {
                    counted = StepStore.fallbackSteps(this) - walkTestStartFallback;
                } else {
                    long nowCum = lastCumulativeSeen >= 0
                            ? lastCumulativeSeen : StepStore.lastCumulative(this);
                    counted = (walkTestStartCumulative >= 0 && nowCum >= 0)
                            ? Math.max(0, nowCum - walkTestStartCumulative) : -1;
                }
                if (counted < 0) {
                    walkTestView.setText("Walk test: no sensor value received yet, "
                            + "so nothing could be counted. Check the status "
                            + "line below and the permission state.");
                } else {
                    walkTestView.setText(String.format(Locale.US,
                            "Walk test result: sensor counted %d steps "
                            + "(expected about 20).", counted));
                }
            }
        });
        root.addView(walkButton);
        root.addView(walkTestView, matchWrap());

        root.addView(label("Daily goal (steps)", 16, false, Color.WHITE), matchWrap());
        goalInput = new EditText(this);
        goalInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        goalInput.setTextColor(Color.WHITE);
        goalInput.setText(String.valueOf(StepStore.goal(this)));
        root.addView(goalInput, matchWrap());

        root.addView(label("Stride length (cm) — used for distance estimate",
                16, false, Color.WHITE), matchWrap());
        strideInput = new EditText(this);
        strideInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        strideInput.setTextColor(Color.WHITE);
        strideInput.setText(String.valueOf(StepStore.strideCm(this)));
        root.addView(strideInput, matchWrap());

        Button saveSettings = button("Save goal and stride");
        saveSettings.setOnClickListener(v -> {
            try {
                int g = Integer.parseInt(goalInput.getText().toString().trim());
                int s = Integer.parseInt(strideInput.getText().toString().trim());
                StepStore.setGoal(this, g);
                StepStore.setStrideCm(this, s);
                lastError = "";
            } catch (NumberFormatException e) {
                lastError = "Goal and stride must be whole numbers.";
            }
            refresh();
        });
        root.addView(saveSettings);

        Button reset = button("Reset today's count to zero");
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Reset today?")
                .setMessage("Today's step count will go back to zero. "
                        + "Previous days in history are kept.")
                .setPositiveButton("Reset", (d, w) -> {
                    StepStore.resetToday(this);
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show());
        root.addView(reset);

        root.addView(label("Last 7 days", 18, true, Color.WHITE), matchWrap());
        chart = new HistoryChart(this);
        LinearLayout.LayoutParams clp = matchWrap();
        clp.height = 420;
        chart.setLayoutParams(clp);
        root.addView(chart);
        historyView = label("", 15, false, Color.WHITE);
        root.addView(historyView, matchWrap());

        root.addView(label("Status / diagnostics", 18, true, Color.WHITE), matchWrap());
        statusView = label("", 13, false, Color.rgb(255, 220, 130));
        statusView.setTypeface(Typeface.MONOSPACE);
        root.addView(statusView, matchWrap());

        setContentView(scroll);
    }

    // ---------- help / donationware ----------
    private void showHelp() {
        String message =
                "Step Counter 1.1\n\n"
                + "How to use\n"
                + "• Allow the Physical activity permission when asked — "
                + "on Android 10 and later the step sensor will not report "
                + "steps without it.\n"
                + "• Use the Walk test to verify counting: tap Start walk "
                + "test, walk 20 steps, then tap Finish and check how many "
                + "steps the sensor counted.\n"
                + "• Tap Start background counting to keep counting for a "
                + "full day, including midnight rollover. Steps before the "
                + "app or background service first runs on a given day are "
                + "not counted that day, so leaving background counting on "
                + "captures the whole day.\n"
                + "• Adjust your daily goal and stride length below, then "
                + "tap Save goal and stride. Stride is used for the "
                + "distance estimate.\n"
                + "• On some phones step-sensor events arrive in bursts, "
                + "so the count may jump by several steps at once instead "
                + "of updating one step at a time. That is normal.\n\n"
                + "This app is donationware: free to use. If it helps you "
                + "and you'd like to support it, donations are welcome. "
                + "Get in touch at hutch2k@gmail.com";
        new AlertDialog.Builder(this)
                .setTitle("Help — Step Counter 1.1")
                .setMessage(message)
                .setPositiveButton("Email hutch2k@gmail.com",
                        (d, w) -> openHelpEmail())
                .setNegativeButton("Close", null)
                .show();
    }

    private void openHelpEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("mailto:hutch2k@gmail.com"));
        intent.putExtra(Intent.EXTRA_SUBJECT,
                "Step Counter — help / donation");
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this,
                    "No mail app found. You can email hutch2k@gmail.com",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void refresh() {
        if (stepsView == null) return;
        int steps = StepStore.todaySteps(this);
        int goal = StepStore.goal(this);
        int strideCm = StepStore.strideCm(this);
        double km = steps * strideCm / 100000.0;
        double miles = km * 0.621371;
        double calories = steps * 0.04;
        int remaining = Math.max(0, goal - steps);
        int percent = goal > 0 ? (int) Math.min(100, steps * 100L / goal) : 0;

        stepsView.setText(String.format(Locale.US, "%,d", steps));
        goalView.setText(String.format(Locale.US,
                "%d%% of %,d-step goal%s", percent, goal,
                usingFallback ? "  (accelerometer estimate)" : ""));
        progressBar.setProgress(percent);
        statsView.setText(String.format(Locale.US,
                "Distance: %.2f km (%.2f miles) at %d cm stride\n"
                + "Calories: about %.0f kcal (rough estimate, 0.04 per step)\n"
                + "Steps remaining to goal: %,d",
                km, miles, strideCm, calories, remaining));

        permissionButton.setVisibility(hasActivityPermission()
                ? View.GONE : View.VISIBLE);
        boolean running = StepService.isRunning(this);
        serviceButton.setText(running
                ? "Stop background counting (notification on)"
                : "Start background counting (notification)");
        serviceButton.setEnabled(stepSensor != null);

        // History list, newest first
        Map<String, Integer> hist = StepStore.history(this);
        StringBuilder hb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            String key = StepStore.dateKeyDaysAgo(i);
            int val = i == 0 ? steps
                    : (hist.containsKey(key) ? hist.get(key) : 0);
            hb.append(StepStore.prettyDate(key))
              .append(i == 0 ? " (today)" : "")
              .append(": ")
              .append(String.format(Locale.US, "%,d", val))
              .append(" steps\n");
        }
        historyView.setText(hb.toString().trim());
        if (chart != null) chart.invalidate();

        // Diagnostics
        String sensorLine;
        if (stepSensor != null) {
            sensorLine = "Step sensor: present\n  name: " + stepSensor.getName()
                    + "\n  vendor: " + stepSensor.getVendor();
        } else if (accelSensor != null) {
            sensorLine = "Step sensor: NOT present on this phone.\n"
                    + "Using accelerometer estimate while app is open "
                    + "(counts may be rough).";
        } else {
            sensorLine = "Step sensor: NOT present, and no accelerometer "
                    + "either — this phone cannot count steps in this app.";
        }
        long lastEvent = StepStore.lastEventWallMs(this);
        String lastEventText = lastEvent > 0
                ? new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        .format(new Date(lastEvent))
                : "never";
        String serviceError = StepStore.prefs(this)
                .getString("service_error", "");
        StringBuilder sb = new StringBuilder();
        sb.append(sensorLine).append('\n');
        sb.append("Physical activity permission: ")
          .append(Build.VERSION.SDK_INT < 29 ? "not required on this Android version"
                  : hasActivityPermission() ? "granted" : "NOT granted")
          .append('\n');
        sb.append("Raw cumulative sensor value: ")
          .append(StepStore.lastCumulative(this) >= 0
                  ? String.valueOf(StepStore.lastCumulative(this)) : "none yet")
          .append('\n');
        sb.append("Baseline (start of today): ")
          .append(StepStore.baseline(this) >= 0
                  ? String.valueOf(StepStore.baseline(this)) : "not set yet")
          .append("  date: ")
          .append(StepStore.baselineDate(this).isEmpty()
                  ? "—" : StepStore.baselineDate(this))
          .append('\n');
        sb.append("Today's computed steps: ").append(steps).append('\n');
        sb.append("Last sensor event: ").append(lastEventText).append('\n');
        sb.append("Background counting service: ")
          .append(running ? "running" : "not running").append('\n');
        if (serviceError != null && !serviceError.isEmpty()) {
            sb.append("Service error: ").append(serviceError).append('\n');
        }
        if (!lastError.isEmpty()) {
            sb.append("Note: ").append(lastError).append('\n');
        }
        sb.append("Steps before the app/service first runs each day are "
                + "not counted that day; keep background counting on to "
                + "capture the full day including midnight rollover.");
        statusView.setText(sb.toString());
    }

    /** Simple 7-day bar chart drawn programmatically. */
    private class HistoryChart extends View {
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint goalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        HistoryChart(Context c) {
            super(c);
            barPaint.setColor(Color.rgb(90, 180, 120));
            goalPaint.setColor(Color.rgb(255, 200, 90));
            goalPaint.setStrokeWidth(3f);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(30f);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Map<String, Integer> hist = StepStore.history(getContext());
            int goal = StepStore.goal(getContext());
            int[] values = new int[7];
            String[] labels = new String[7];
            int max = goal;
            for (int i = 0; i < 7; i++) {
                String key = StepStore.dateKeyDaysAgo(6 - i);
                values[i] = (i == 6) ? StepStore.todaySteps(getContext())
                        : (hist.containsKey(key) ? hist.get(key) : 0);
                labels[i] = StepStore.prettyDate(key).substring(0, 3);
                max = Math.max(max, values[i]);
            }
            float w = getWidth(), h = getHeight();
            float chartH = h - 90f;
            float slot = w / 7f;
            float barW = slot * 0.55f;
            // Goal line
            float goalY = chartH - (goal / (float) max) * (chartH - 40f);
            canvas.drawLine(0, goalY, w, goalY, goalPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText("goal", 6, Math.max(32f, goalY - 8f), textPaint);
            textPaint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) {
                float cx = slot * i + slot / 2f;
                float barH = (values[i] / (float) max) * (chartH - 40f);
                canvas.drawRect(cx - barW / 2f, chartH - barH,
                        cx + barW / 2f, chartH, barPaint);
                canvas.drawText(String.valueOf(values[i]), cx,
                        Math.max(32f, chartH - barH - 8f), textPaint);
                canvas.drawText(labels[i], cx, h - 24f, textPaint);
            }
        }
    }
}
