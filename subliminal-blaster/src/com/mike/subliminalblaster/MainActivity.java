package com.mike.subliminalblaster;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
    private Button stopBtn;
    private Button pauseBtn;
    private Button overlayBtn;
    private final List<Button> timerButtons = new ArrayList<>();
    private final List<Button> modeButtons = new ArrayList<>();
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
        modeButtons.clear();
        colorButtons.clear();
        positionButtons.clear();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(32));
        scroll.addView(root);

        LinearLayout titleRow = row();
        TextView title = text("Subliminal Blaster", 26, GOLD, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(title);
        Button helpBtn = button("Help");
        helpBtn.setOnClickListener(v -> showHelp());
        Button warnBtn = button("Safety");
        warnBtn.setOnClickListener(v -> showWarning(false));
        titleRow.addView(helpBtn);
        titleRow.addView(warnBtn);
        root.addView(titleRow);
        root.addView(text("Version 1.2 — flashes your affirmations briefly on screen.",
                13, MUTED, false));

        // Start-here card: status, big START/STOP, timer (incl. Infinite), and mode
        // are all at the top, visible without scrolling.
        LinearLayout session = card(root, "Start here");
        statusText = text("■ Stopped", 20, CREAM, true);
        statusText.setGravity(Gravity.CENTER);
        session.addView(statusText);

        LinearLayout controls = row();
        startBtn = bigButton("▶ START", "#2E7D32");
        startBtn.setOnClickListener(v -> startSelectedMode());
        stopBtn = bigButton("■ STOP", "#B71C1C");
        stopBtn.setOnClickListener(v -> sendService(FlashService.ACTION_STOP));
        controls.addView(startBtn);
        controls.addView(stopBtn);
        session.addView(controls);

        pauseBtn = bigButton("❚❚ Pause", "#6A3FB5");
        pauseBtn.setTextSize(18);
        LinearLayout.LayoutParams pauseLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        pauseLp.setMargins(dp(3), dp(3), dp(3), dp(3));
        pauseBtn.setLayoutParams(pauseLp);
        pauseBtn.setOnClickListener(v -> togglePause());
        session.addView(pauseBtn);

        session.addView(text("How long?", 15, MUTED, true));
        int[] timers = {10, 20, 30, 40, 50, 60, 0};
        LinearLayout timerRow1 = row();
        LinearLayout timerRow2 = row();
        for (int k = 0; k < timers.length; k++) {
            int t = timers[k];
            Button b = chipButton(t == 0 ? "∞ Infinite" : t + " min");
            final int val = t;
            b.setOnClickListener(v -> { s.timerMinutes = val; save(); refreshSelectors(); });
            timerButtons.add(b);
            if (k < 4) {
                timerRow1.addView(b);
            } else {
                if (t == 0) {
                    // Infinite spans the leftover width so it can't be missed.
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, dp(52), 2f);
                    lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                    b.setLayoutParams(lp);
                }
                timerRow2.addView(b);
            }
        }
        session.addView(timerRow1);
        session.addView(timerRow2);

        session.addView(text("Where?", 15, MUTED, true));
        LinearLayout modeRow = row();
        String[] modes = {"Over other apps", "Fullscreen"};
        for (int k = 0; k < modes.length; k++) {
            Button b = chipButton(modes[k]);
            b.setTextSize(16);
            final int val = k;
            b.setOnClickListener(v -> {
                s.mode = val; save(); refreshSelectors(); refreshOverlayStatus();
            });
            modeButtons.add(b);
            modeRow.addView(b);
        }
        session.addView(modeRow);

        overlayStatus = text("", 13, MUTED, false);
        session.addView(overlayStatus);
        overlayBtn = button("Allow display over other apps");
        overlayBtn.setOnClickListener(v -> openOverlaySettings());
        session.addView(overlayBtn);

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
        aff.addView(text("Tick the ones to flash. Tap an affirmation or its Edit "
                + "button to change it. Use ↑ ↓ to reorder.", 13, MUTED, false));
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
        bar.setProgressTintList(ColorStateList.valueOf(GOLD));
        bar.setThumbTintList(ColorStateList.valueOf(GOLD));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#5E35B1")));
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
        cb.setTextSize(15);
        cb.setTextColor(CREAM);
        cb.setButtonTintList(ColorStateList.valueOf(GOLD));
        cb.setChecked(value);
        cb.setOnCheckedChangeListener((v, checked) -> setter.set(checked));
        return cb;
    }

    private void refreshSelectors() {
        int[] timers = {10, 20, 30, 40, 50, 60, 0};
        for (int i = 0; i < timerButtons.size() && i < timers.length; i++) {
            styleChip(timerButtons.get(i), timers[i] == s.timerMinutes);
        }
        for (int i = 0; i < modeButtons.size(); i++) {
            styleChip(modeButtons.get(i), i == s.mode);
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

            // One compact block per affirmation: the text gets almost the full
            // card width on its own line (checkbox beside it), with the action
            // buttons on a second line. Explicit white-on-purple colors so the
            // words are readable whatever the phone theme does.
            LinearLayout block = new LinearLayout(this);
            block.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(Color.parseColor("#341A5E"));
            rowBg.setCornerRadius(dp(10));
            block.setBackground(rowBg);
            block.setPadding(dp(8), dp(6), dp(8), dp(6));
            LinearLayout.LayoutParams blockLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            blockLp.setMargins(0, dp(4), 0, dp(4));
            block.setLayoutParams(blockLp);

            LinearLayout topRow = row();
            CheckBox cb = new CheckBox(this);
            cb.setChecked(a.enabled);
            cb.setButtonTintList(ColorStateList.valueOf(GOLD));
            cb.setOnCheckedChangeListener((v, checked) -> {
                affirmations.get(idx).enabled = checked;
                saveAffirmations();
                rebuildAffirmationList();
            });
            topRow.addView(cb);

            TextView tv = new TextView(this);
            tv.setText(a.text);
            tv.setTextSize(17);
            tv.setTextColor(a.enabled ? Color.WHITE : Color.parseColor("#C5B3E6"));
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tv.setLayoutParams(tvLp);
            tv.setOnClickListener(v -> editAffirmation(idx));
            topRow.addView(tv);
            block.addView(topRow);

            LinearLayout btnRow = row();
            btnRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            Button edit = smallButton("✎ Edit");
            edit.setOnClickListener(v -> editAffirmation(idx));
            Button up = smallButton("↑");
            up.setOnClickListener(v -> move(idx, -1));
            Button down = smallButton("↓");
            down.setOnClickListener(v -> move(idx, 1));
            Button del = smallButton("✕ Delete");
            del.setOnClickListener(v -> {
                affirmations.remove(idx);
                saveAffirmations();
                rebuildAffirmationList();
            });
            btnRow.addView(edit);
            btnRow.addView(up);
            btnRow.addView(down);
            btnRow.addView(del);
            block.addView(btnRow);

            affList.addView(block);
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

    /** Edit field with explicit dark-on-cream colors, readable in any theme. */
    private EditText styledInput() {
        EditText input = new EditText(this);
        input.setTextSize(18);
        input.setTextColor(Color.parseColor("#1A0B2E"));
        input.setHintTextColor(Color.parseColor("#6D5A8A"));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FFF3E0"));
        bg.setCornerRadius(dp(10));
        input.setBackground(bg);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        return input;
    }

    private FrameLayout inputFrame(EditText input) {
        FrameLayout frame = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(20), dp(8), dp(20), dp(4));
        frame.addView(input, lp);
        return frame;
    }

    private void editAffirmation(int idx) {
        EditText input = styledInput();
        input.setHint("Type your affirmation");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (idx >= 0) {
            input.setText(affirmations.get(idx).text);
            input.setSelection(input.getText().length());
        }
        new AlertDialog.Builder(this)
                .setTitle(idx >= 0 ? "Edit affirmation" : "Add affirmation")
                .setView(inputFrame(input))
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
        EditText input = styledInput();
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
                .setView(inputFrame(input))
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

    /** The big START button: begins flashing in whichever mode is selected. */
    private void startSelectedMode() {
        if (s.mode == 1) startFullscreen();
        else startBackground();
    }

    private void startFullscreen() {
        if (FlashService.running) {
            Toast.makeText(this, "Background session is running — tap STOP first.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (Prefs.enabledTexts(this).isEmpty()) {
            Toast.makeText(this, "Enable at least one affirmation first.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, FullscreenActivity.class));
    }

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
                            + "\"Allow display over other apps\". Then come back and tap the big START button.\n\n"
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
        Toast.makeText(this, "Running — flashing over other apps. Tap STOP here or in the notification to end.",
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
        if (s.mode == 1) {
            overlayStatus.setText("Fullscreen flashes inside this app — no extra permission needed.");
            overlayStatus.setTextColor(MUTED);
        } else if (allowed) {
            overlayStatus.setText("✓ Display over other apps: allowed — START will flash over other apps.");
            overlayStatus.setTextColor(Color.parseColor("#81C784"));
        } else {
            overlayStatus.setText("Display over other apps: not allowed yet. "
                    + "Tap START and the app will guide you, or allow it now:");
            overlayStatus.setTextColor(GOLD);
        }
        if (overlayBtn != null) {
            overlayBtn.setVisibility(s.mode == 0 && !allowed ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshStatus() {
        if (statusText == null) return;
        boolean running = FlashService.running;
        if (running) {
            String left = FlashService.remainingMs < 0
                    ? "infinite"
                    : FlashEngine.formatRemaining(FlashService.remainingMs) + " left";
            statusText.setText((FlashService.paused ? "❚❚ Paused — " : "▶ Running — ")
                    + left + "  •  " + FlashService.flashes + " flashed");
            statusText.setTextColor(FlashService.paused ? GOLD : Color.parseColor("#81C784"));
        } else {
            statusText.setText("■ Stopped");
            statusText.setTextColor(CREAM);
        }
        // START only when stopped; STOP and Pause only while running.
        // Dimmed = not available right now, so the live control is obvious.
        if (startBtn != null) {
            startBtn.setEnabled(!running);
            startBtn.setAlpha(running ? 0.35f : 1f);
        }
        if (stopBtn != null) {
            stopBtn.setEnabled(running);
            stopBtn.setAlpha(running ? 1f : 0.35f);
        }
        if (pauseBtn != null) {
            pauseBtn.setEnabled(running);
            pauseBtn.setAlpha(running ? 1f : 0.35f);
            pauseBtn.setText(FlashService.paused ? "▶ Resume" : "❚❚ Pause");
        }
        // Timer and mode apply to the next session, so lock them while one runs.
        for (Button b : timerButtons) { b.setEnabled(!running); b.setAlpha(running ? 0.5f : 1f); }
        for (Button b : modeButtons) { b.setEnabled(!running); b.setAlpha(running ? 0.5f : 1f); }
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
                + "Everything you need to start is at the top of the main screen.\n\n"
                + "1. Under \"How long?\", tap a timer: 10, 20, 30, 40, 50, or 60 minutes — "
                + "or tap \"∞ Infinite\" to keep flashing until you stop it. "
                + "The selected timer is highlighted in gold.\n"
                + "2. Under \"Where?\", tap \"Over other apps\" to flash while you use other "
                + "apps, or \"Fullscreen\" to flash inside this app.\n"
                + "3. Tap the big green ▶ START button. The status at the top shows "
                + "\"Running\" with the time left (or \"infinite\").\n"
                + "4. Tap ❚❚ Pause to pause and ▶ Resume to carry on. Tap the big red "
                + "■ STOP button to end the session. You can also pause or stop from the "
                + "notification while flashing over other apps.\n\n"
                + "The first time you start \"Over other apps\", Android will ask you to allow "
                + "\"Display over other apps\" — that's what lets the flashes appear while you "
                + "use other apps. The flashes never block your touches. Fullscreen needs no "
                + "extra permission.\n\n"
                + "Your affirmations and flash settings are below the start controls — scroll "
                + "down to tick the affirmations you want, tap ＋ Add to write your own, tap any "
                + "line to edit it, and set flash duration (33–100 ms is the classic subliminal "
                + "range), gap, text size, color, and position. Use the preview to check how "
                + "it looks.\n\n"
                + "Safety: if you have epilepsy or sensitivity to flashing lights, do not use this "
                + "app. Stop if you feel unwell. Only the text flashes, never the whole screen.\n\n"
                + "Subliminal Blaster 1.2 is donationware: free to use. If it helps you and you'd "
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

    /** Large, unmissable action button (START / STOP / Pause), half the row each. */
    private Button bigButton(String t, String bgHex) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(22);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackground(roundedBg(Color.parseColor(bgHex), 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(72), 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    /** Tappable selector chip (timer lengths, mode), equal share of its row. */
    private Button chipButton(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(CREAM);
        b.setBackground(roundedBg(Color.parseColor("#3A2160"), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable roundedBg(int color, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radiusDp));
        return bg;
    }

    /** Selected chip = gold with dark text; unselected = deep purple with cream text. */
    private void styleChip(Button b, boolean selected) {
        b.setBackground(roundedBg(selected ? GOLD : Color.parseColor("#3A2160"), 12));
        b.setTextColor(selected ? Color.parseColor("#1A0B2E") : CREAM);
    }

    private Button smallButton(String t) {
        Button b = button(t);
        b.setTextSize(14);
        b.setTextColor(CREAM);
        b.setBackground(roundedBg(Color.parseColor("#4A2A7A"), 8));
        b.setMinWidth(dp(44));
        b.setMinimumHeight(dp(40));
        b.setPadding(dp(10), dp(2), dp(10), dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(dp(3), dp(2), dp(3), dp(2));
        b.setLayoutParams(lp);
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
