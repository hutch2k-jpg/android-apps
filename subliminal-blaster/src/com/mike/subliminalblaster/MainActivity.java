package com.mike.subliminalblaster;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int BG = Color.parseColor("#1A0B2E");
    private static final int CARD = Color.parseColor("#2A1548");
    private static final int CREAM = Color.parseColor("#FFF3E0");
    private static final int MUTED = Color.parseColor("#B39DDB");
    private static final int GOLD = Color.parseColor("#FFD54F");

    private Prefs.Settings s;
    private List<Prefs.Aff> affirmations;

    private TextView statusText;
    private TextView overlayStatus;
    private TextView previewText;
    private LinearLayout affList;
    private Button startBtn;
    private Button pauseBtn;
    private final List<Button> timerButtons = new ArrayList<>();
    private final List<Button> colorButtons = new ArrayList<>();
    private final List<Button> positionButtons = new ArrayList<>();
    private final Handler poller = new Handler(Looper.getMainLooper());
    private boolean previewRunning = false;
    private int previewIndex = 0;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refreshStatus();
            poller.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        s = Prefs.loadSettings(this);
        affirmations = Prefs.loadAffirmations(this);
        buildUi();
        if (!Prefs.seenWarning(this)) {
            showWarning(true);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshOverlayStatus();
        refreshStatus();
        poller.removeCallbacks(poll);
        poller.post(poll);
    }

    @Override protected void onPause() {
        poller.removeCallbacks(poll);
        previewRunning = false;
        super.onPause();
    }

    // ---------- UI construction ----------

    private void buildUi() {
        timerButtons.clear();
        colorButtons.clear();
        positionButtons.clear();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(root);

        TextView title = text("Subliminal Blaster", 28, GOLD, true);
        root.addView(title);
        root.addView(text("Flashes your affirmations briefly on screen — over other apps, "
                + "or fullscreen here. Version 1.0", 14, MUTED, false));

        LinearLayout topRow = row();
        Button helpBtn = button("Help");
        helpBtn.setOnClickListener(v -> showHelp());
        Button warnBtn = button("Safety");
        warnBtn.setOnClickListener(v -> showWarning(false));
        topRow.addView(helpBtn);
        topRow.addView(warnBtn);
        root.addView(topRow);

        // Session card
        LinearLayout session = card(root, "Session");
        statusText = text("Not running", 16, CREAM, true);
        session.addView(statusText);
        overlayStatus = text("", 14, MUTED, false);
        session.addView(overlayStatus);
        Button overlayBtn = button("Allow display over other apps");
        overlayBtn.setOnClickListener(v -> openOverlaySettings());
        session.addView(overlayBtn);

        session.addView(text("Timer", 14, MUTED, true));
        LinearLayout timerRow = row();
        int[] timers = {10, 20, 30, 40, 50, 60, 0};
        for (int t : timers) {
            Button b = button(t == 0 ? "∞" : t + "m");
            final int val = t;
            b.setOnClickListener(v -> { s.timerMinutes = val; save(); refreshSelectors(); });
            timerButtons.add(b);
            timerRow.addView(b);
        }
        session.addView(timerRow);

        LinearLayout controls = row();
        startBtn = button("▶ Start over other apps");
        startBtn.setOnClickListener(v -> startBackground());
        pauseBtn = button("Pause");
        pauseBtn.setOnClickListener(v -> togglePause());
        Button stopBtn = button("Stop");
        stopBtn.setOnClickListener(v -> sendService(FlashService.ACTION_STOP));
        controls.addView(startBtn);
        controls.addView(pauseBtn);
        controls.addView(stopBtn);
        session.addView(controls);

        Button fullBtn = button("Fullscreen mode (no overlay needed)");
        fullBtn.setOnClickListener(v -> {
            if (FlashService.running) {
                Toast.makeText(this, "Background session is running — stop it first.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (Prefs.enabledTexts(this).isEmpty()) {
                Toast.makeText(this, "Enable at least one affirmation first.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, FullscreenActivity.class));
        });
        session.addView(fullBtn);

        // Preview card
        LinearLayout preview = card(root, "Preview");
        FrameLayout previewBox = new FrameLayout(this);
        previewBox.setBackgroundColor(Color.parseColor("#120626"));
        previewBox.setMinimumHeight(dp(130));
        previewText = new TextView(this);
        previewText.setGravity(Gravity.CENTER);
        previewText.setPadding(dp(16), dp(8), dp(16), dp(8));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        previewBox.addView(previewText, plp);
        preview.addView(previewBox);
        LinearLayout prevRow = row();
        Button showBtn = button("Show sample");
        showBtn.setOnClickListener(v -> { previewRunning = false; showPreviewSample(900); });
        Button realBtn = button("Preview at real speed");
        realBtn.setOnClickListener(v -> togglePreviewLoop());
        prevRow.addView(showBtn);
        prevRow.addView(realBtn);
        preview.addView(prevRow);
        preview.addView(text("Sample is shown longer so you can read it. "
                + "\"Real speed\" flashes exactly as a session would.", 12, MUTED, false));

        // Flash settings card
        LinearLayout flash = card(root, "Flash settings");
        addSlider(flash, "Flash duration", 16, 500, s.flashMs,
                v -> v + " ms" + (v <= 60 ? " (subliminal)" : ""),
                v -> { s.flashMs = v; save(); });
        LinearLayout presetRow = row();
        for (int preset : new int[]{33, 50, 100, 250}) {
            Button b = button(preset + " ms");
            b.setOnClickListener(v -> { s.flashMs = preset; save(); buildUi(); });
            presetRow.addView(b);
        }
        flash.addView(presetRow);
        addSlider(flash, "Time between flashes", 1, 20, s.intervalMs / 500,
                v -> String.format("%.1f s", v * 0.5),
                v -> { s.intervalMs = v * 500; save(); });
        addSlider(flash, "Text size", 14, 72, s.textSizeSp,
                v -> v + " sp",
                v -> { s.textSizeSp = v; save(); stylePreview(); });
        addSlider(flash, "Opacity", 10, 100, s.opacity,
                v -> v + "%",
                v -> { s.opacity = v; save(); stylePreview(); });

        flash.addView(text("Text color", 14, MUTED, true));
        LinearLayout colorRow = row();
        for (int i = 0; i < Prefs.COLOR_NAMES.length; i++) {
            Button b = button(Prefs.COLOR_NAMES[i]);
            b.setTextColor(Prefs.COLOR_VALUES[i]);
            final int idx = i;
            b.setOnClickListener(v -> { s.colorIndex = idx; save(); refreshSelectors(); stylePreview(); });
            colorButtons.add(b);
            colorRow.addView(b);
        }
        flash.addView(colorRow);

        flash.addView(text("Position", 14, MUTED, true));
        LinearLayout posRow = row();
        for (int i = 0; i < Prefs.POSITION_NAMES.length; i++) {
            Button b = button(Prefs.POSITION_NAMES[i]);
            final int idx = i;
            b.setOnClickListener(v -> { s.position = idx; save(); refreshSelectors(); });
            positionButtons.add(b);
            posRow.addView(b);
        }
        flash.addView(posRow);

        flash.addView(check("Background pill behind text (easier to read)", s.pill,
                v -> { s.pill = v; save(); stylePreview(); }));
        flash.addView(check("Shuffle affirmation order", s.shuffle,
                v -> { s.shuffle = v; save(); }));
        flash.addView(check("Vibrate when timer finishes", s.vibrateOnFinish,
                v -> { s.vibrateOnFinish = v; save(); }));

        // Affirmations card
        LinearLayout aff = card(root, "Affirmations");
        aff.addView(text("Tick the ones to flash. Tap a line to edit it. "
                + "Use ↑ ↓ to reorder.", 12, MUTED, false));
        affList = new LinearLayout(this);
        affList.setOrientation(LinearLayout.VERTICAL);
        aff.addView(affList);
        LinearLayout affRow = row();
        Button addBtn = button("＋ Add");
        addBtn.setOnClickListener(v -> editAffirmation(-1));
        Button copyBtn = button("Copy list");
        copyBtn.setOnClickListener(v -> exportAffirmations());
        Button pasteBtn = button("Paste list");
        pasteBtn.setOnClickListener(v -> importAffirmations());
        Button resetBtn = button("Restore defaults");
        resetBtn.setOnClickListener(v -> confirmRestore());
        affRow.addView(addBtn);
        affRow.addView(copyBtn);
        affRow.addView(pasteBtn);
        affRow.addView(resetBtn);
        aff.addView(affRow);

        setContentView(scroll);
        rebuildAffirmationList();
        refreshSelectors();
        stylePreview();
        showPreviewSample(0);
        refreshOverlayStatus();
        refreshStatus();
    }

    private interface IntFmt { String fmt(int v); }
    private interface IntSet { void set(int v); }
    private interface BoolSet { void set(boolean v); }

    private void addSlider(LinearLayout parent, String label, int min, int max, int value,
                           IntFmt fmt, IntSet setter) {
        TextView tv = text(label + ": " + fmt.fmt(value), 15, CREAM, false);
        parent.addView(tv);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int v = min + p;
                tv.setText(label + ": " + fmt.fmt(v));
                setter.set(v);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        parent.addView(bar);
    }

    private CheckBox check(String label, boolean value, BoolSet setter) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextColor(CREAM);
        cb.setChecked(value);
        cb.setOnCheckedChangeListener((v, checked) -> setter.set(checked));
        return cb;
    }

    private void refreshSelectors() {
        int[] timers = {10, 20, 30, 40, 50, 60, 0};
        for (int i = 0; i < timerButtons.size() && i < timers.length; i++) {
            markSelected(timerButtons.get(i), timers[i] == s.timerMinutes);
        }
        for (int i = 0; i < colorButtons.size(); i++) {
            markSelected(colorButtons.get(i), i == s.colorIndex);
        }
        for (int i = 0; i < positionButtons.size(); i++) {
            markSelected(positionButtons.get(i), i == s.position);
        }
    }

    private void markSelected(Button b, boolean selected) {
        b.setBackgroundColor(selected ? Color.parseColor("#6A3FB5") : Color.parseColor("#3A2160"));
        if (selected) b.setTypeface(Typeface.DEFAULT_BOLD);
        else b.setTypeface(Typeface.DEFAULT);
    }

    // ---------- Preview ----------

    private String sampleText() {
        for (Prefs.Aff a : affirmations) if (a.enabled) return a.text;
        return "I am calm and confident";
    }

    private void stylePreview() {
        if (previewText == null) return;
        previewText.setTextSize(Math.min(s.textSizeSp, 40));
        previewText.setTextColor(Prefs.COLOR_VALUES[s.colorIndex]);
        previewText.setAlpha(s.opacity / 100f);
        if (s.pill) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(170, 45, 20, 80));
            bg.setCornerRadius(dp(24));
            previewText.setBackground(bg);
        } else {
            previewText.setBackground(null);
        }
    }

    private void showPreviewSample(long hideAfterMs) {
        stylePreview();
        previewText.setText(sampleText());
        previewText.setVisibility(View.VISIBLE);
        if (hideAfterMs > 0) {
            previewText.postDelayed(() -> {
                if (!previewRunning) previewText.setVisibility(View.INVISIBLE);
            }, hideAfterMs);
        }
    }

    private void togglePreviewLoop() {
        previewRunning = !previewRunning;
        if (previewRunning) {
            List<String> texts = new ArrayList<>();
            for (Prefs.Aff a : affirmations) if (a.enabled) texts.add(a.text);
            if (texts.isEmpty()) texts.add(sampleText());
            previewIndex = 0;
            Runnable loop = new Runnable() {
                @Override public void run() {
                    if (!previewRunning) return;
                    stylePreview();
                    previewText.setText(texts.get(previewIndex % texts.size()));
                    previewIndex++;
                    previewText.setVisibility(View.VISIBLE);
                    previewText.postDelayed(() -> previewText.setVisibility(View.INVISIBLE), s.flashMs);
                    previewText.postDelayed(this, (long) s.flashMs + s.intervalMs);
                }
            };
            previewText.post(loop);
            Toast.makeText(this, "Previewing at real speed — tap again to stop.",
                    Toast.LENGTH_SHORT).show();
        } else {
            previewText.setVisibility(View.INVISIBLE);
        }
    }

    // ---------- Affirmations ----------

    private void rebuildAffirmationList() {
        affList.removeAllViews();
        for (int i = 0; i < affirmations.size(); i++) {
            final int idx = i;
            Prefs.Aff a = affirmations.get(i);
            LinearLayout rowL = row();
            CheckBox cb = new CheckBox(this);
            cb.setChecked(a.enabled);
            cb.setOnCheckedChangeListener((v, checked) -> {
                affirmations.get(idx).enabled = checked;
                saveAffirmations();
            });
            rowL.addView(cb);
            TextView tv = text(a.text, 16, a.enabled ? CREAM : MUTED, false);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tv.setPadding(dp(4), dp(10), dp(4), dp(10));
            tv.setOnClickListener(v -> editAffirmation(idx));
            rowL.addView(tv);
            Button up = smallButton("↑");
            up.setOnClickListener(v -> move(idx, -1));
            Button down = smallButton("↓");
            down.setOnClickListener(v -> move(idx, 1));
            Button del = smallButton("✕");
            del.setOnClickListener(v -> {
                affirmations.remove(idx);
                saveAffirmations();
                rebuildAffirmationList();
            });
            rowL.addView(up);
            rowL.addView(down);
            rowL.addView(del);
            affList.addView(rowL);
        }
    }

    private void move(int idx, int delta) {
        int to = idx + delta;
        if (to < 0 || to >= affirmations.size()) return;
        Prefs.Aff tmp = affirmations.get(idx);
        affirmations.set(idx, affirmations.get(to));
        affirmations.set(to, tmp);
        saveAffirmations();
        rebuildAffirmationList();
    }

    private void editAffirmation(int idx) {
        EditText input = new EditText(this);
        input.setHint("Type your affirmation");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (idx >= 0) {
            input.setText(affirmations.get(idx).text);
            input.setSelection(input.getText().length());
        }
        new AlertDialog.Builder(this)
                .setTitle(idx >= 0 ? "Edit affirmation" : "Add affirmation")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String t = input.getText().toString().trim();
                    if (t.isEmpty()) return;
                    if (idx >= 0) affirmations.get(idx).text = t;
                    else affirmations.add(new Prefs.Aff(t, true));
                    saveAffirmations();
                    rebuildAffirmationList();
                    showPreviewSample(0);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void exportAffirmations() {
        StringBuilder sb = new StringBuilder();
        for (Prefs.Aff a : affirmations) if (a.enabled) sb.append(a.text).append('\n');
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("affirmations", sb.toString().trim()));
            Toast.makeText(this, "Enabled affirmations copied — paste them anywhere to share or save.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void importAffirmations() {
        EditText input = new EditText(this);
        input.setHint("One affirmation per line");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(5);
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip()
                && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip != null) input.setText(clip);
        }
        new AlertDialog.Builder(this)
                .setTitle("Paste affirmations")
                .setMessage("One per line. Add them to your list, or replace the list entirely.")
                .setView(input)
                .setPositiveButton("Add", (d, w) -> applyImport(input.getText().toString(), false))
                .setNeutralButton("Replace all", (d, w) -> applyImport(input.getText().toString(), true))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyImport(String raw, boolean replace) {
        List<String> lines = new ArrayList<>();
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (!t.isEmpty()) lines.add(t);
        }
        if (lines.isEmpty()) {
            Toast.makeText(this, "Nothing to import.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (replace) affirmations.clear();
        int added = 0;
        for (String t : lines) {
            boolean exists = false;
            for (Prefs.Aff a : affirmations) if (a.text.equalsIgnoreCase(t)) exists = true;
            if (!exists) { affirmations.add(new Prefs.Aff(t, true)); added++; }
        }
        saveAffirmations();
        rebuildAffirmationList();
        Toast.makeText(this, added + " affirmation(s) imported.", Toast.LENGTH_SHORT).show();
    }

    private void confirmRestore() {
        new AlertDialog.Builder(this)
                .setTitle("Restore default affirmations?")
                .setMessage("Your current list will be replaced with the built-in defaults.")
                .setPositiveButton("Restore", (d, w) -> {
                    affirmations.clear();
                    for (String t : Prefs.defaultTexts()) affirmations.add(new Prefs.Aff(t, true));
                    saveAffirmations();
                    rebuildAffirmationList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- Session control ----------

    private void startBackground() {
        if (Prefs.enabledTexts(this).isEmpty()) {
            Toast.makeText(this, "Enable at least one affirmation first.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Display over other apps")
                    .setMessage("To flash affirmations while you use other apps, Android needs "
                            + "your permission to display over other apps.\n\n"
                            + "Tap \"Open settings\", find Subliminal Blaster, and turn on "
                            + "\"Allow display over other apps\". Then come back and tap Start.\n\n"
                            + "The flashes never block your touches — you can keep using your "
                            + "phone normally, and stop any time from the notification.")
                    .setPositiveButton("Open settings", (d, w) -> openOverlaySettings())
                    .setNegativeButton("Not now", null)
                    .show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        sendService(FlashService.ACTION_START);
        Toast.makeText(this, "Flashing over other apps. Pause or stop from the notification.",
                Toast.LENGTH_LONG).show();
    }

    private void togglePause() {
        if (!FlashService.running) return;
        sendService(FlashService.paused ? FlashService.ACTION_RESUME : FlashService.ACTION_PAUSE);
    }

    private void sendService(String action) {
        Intent i = new Intent(this, FlashService.class);
        i.setAction(action);
        if (Build.VERSION.SDK_INT >= 26 && FlashService.ACTION_START.equals(action)) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        refreshStatus();
    }

    private void openOverlaySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Exception ignored) {
                Toast.makeText(this, "Open Settings → Apps → Subliminal Blaster → "
                        + "\"Display over other apps\" and allow it.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void refreshOverlayStatus() {
        if (overlayStatus == null) return;
        boolean allowed = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        overlayStatus.setText(allowed
                ? "✓ Display over other apps: allowed"
                : "Display over other apps: not allowed yet (needed for background flashing)");
        overlayStatus.setTextColor(allowed ? Color.parseColor("#81C784") : GOLD);
    }

    private void refreshStatus() {
        if (statusText == null) return;
        if (FlashService.running) {
            statusText.setText((FlashService.paused ? "Paused" : "Flashing over other apps")
                    + "  •  " + FlashEngine.formatRemaining(FlashService.remainingMs)
                    + "  •  " + FlashService.flashes + " flashed");
            pauseBtn.setText(FlashService.paused ? "Resume" : "Pause");
        } else {
            statusText.setText("Not running");
            pauseBtn.setText("Pause");
        }
    }

    // ---------- Dialogs ----------

    private void showWarning(boolean firstRun) {
        new AlertDialog.Builder(this)
                .setTitle("⚠ Photosensitivity warning")
                .setMessage("This app flashes text on your screen, sometimes very briefly "
                        + "and repeatedly.\n\n"
                        + "If you have epilepsy or are sensitive to flashing lights, do not use "
                        + "this app. Stop immediately if you feel dizzy, nauseous, get a headache, "
                        + "or feel unwell in any way.\n\n"
                        + "Only the text flashes — never the whole screen — and you can stop "
                        + "instantly from the notification. Longer flash durations and longer gaps "
                        + "between flashes are gentler.\n\n"
                        + "This is an affirmation practice tool. It makes no medical or health claims.")
                .setPositiveButton(firstRun ? "I understand" : "Close", (d, w) -> {
                    if (firstRun) Prefs.setSeenWarning(this);
                })
                .setCancelable(!firstRun)
                .show();
    }

    private void showHelp() {
        String msg = "How to use\n\n"
                + "1. Tick the affirmations you want to flash, or tap ＋ Add to write your own. "
                + "Tap any line to edit it.\n"
                + "2. Set the flash duration (33–100 ms is the classic subliminal range), "
                + "the gap between flashes, text size, color, and position. Use the preview "
                + "to check how it looks.\n"
                + "3. Pick a timer — 10 minutes up to an hour, or ∞ for infinite.\n"
                + "4. Tap \"Start over other apps\". The first time, Android will ask you to allow "
                + "\"Display over other apps\" — that's what lets the flashes appear while you use "
                + "other apps. The flashes never block your touches.\n"
                + "5. Pause or stop any time from the notification, or come back here.\n\n"
                + "No overlay permission? Use \"Fullscreen mode\" to flash inside this app instead.\n\n"
                + "Safety: if you have epilepsy or sensitivity to flashing lights, do not use this "
                + "app. Stop if you feel unwell. Only the text flashes, never the whole screen.\n\n"
                + "Subliminal Blaster 1.0 is donationware: free to use. If it helps you and you'd "
                + "like to support it, donations are welcome. Questions, help, or donations: "
                + "hutch2k@gmail.com";
        new AlertDialog.Builder(this)
                .setTitle("Help — Subliminal Blaster")
                .setMessage(msg)
                .setPositiveButton("Email hutch2k@gmail.com", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_SENDTO,
                            Uri.parse("mailto:hutch2k@gmail.com"));
                    i.putExtra(Intent.EXTRA_SUBJECT, "Subliminal Blaster — help / donation");
                    try { startActivity(i); }
                    catch (Exception e) {
                        Toast.makeText(this, "No email app found. Write to hutch2k@gmail.com",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    // ---------- Small helpers ----------

    private void save() { Prefs.saveSettings(this, s); }
    private void saveAffirmations() { Prefs.saveAffirmations(this, affirmations); }

    private TextView text(String t, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(4), 0, dp(4));
        return tv;
    }

    private Button button(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextColor(CREAM);
        b.setBackgroundColor(Color.parseColor("#3A2160"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private Button smallButton(String t) {
        Button b = button(t);
        b.setMinWidth(dp(40));
        b.setPadding(dp(6), dp(2), dp(6), dp(2));
        return b;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout card(LinearLayout parent, String heading) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(16));
        c.setBackground(bg);
        c.setPadding(dp(14), dp(10), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        c.setLayoutParams(lp);
        c.addView(text(heading, 18, GOLD, true));
        parent.addView(c);
        return c;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
