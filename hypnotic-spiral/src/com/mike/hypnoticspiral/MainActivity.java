package com.mike.hypnoticspiral;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/**
 * Hypnotic Spiral — a relaxation/focus visual. Fullscreen rotating spiral
 * with obvious controls. Explicit high-contrast colors everywhere; nothing
 * depends on the phone theme.
 */
public class MainActivity extends Activity {

    // Palette (explicit, theme-independent)
    private static final int BG = 0xFF0B0614;
    private static final int PANEL = 0xE61D1230;
    private static final int CARD = 0xFF2A1A45;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFFC9B8E8;
    private static final int ACCENT = 0xFFB388FF;
    private static final int GOLD = 0xFFFFD54F;
    private static final int GREEN = 0xFF2E7D32;
    private static final int RED = 0xFFB71C1C;
    private static final int CHIP_OFF = 0xFF3A2A5C;

    private static final String[] STYLE_NAMES = {"Classic", "Vortex", "Double", "Multi-arm"};
    private static final String[] THEME_NAMES =
            {"Classic B&W", "Violet", "Ocean", "Sunset", "Matrix", "Rainbow"};
    private static final int[][] THEMES = {
            {0xFFFFFFFF, 0xFF000000},
            {0xFFB388FF, 0xFF14082B},
            {0xFF4DD0E1, 0xFF012A36},
            {0xFFFFAB40, 0xFF2B0A12},
            {0xFF00E676, 0xFF001A0A},
            {0xFFFFFFFF, 0xFF000000}, // rainbow handled specially
    };
    private static final String[] COLOR_NAMES =
            {"White", "Black", "Violet", "Cyan", "Orange", "Green", "Pink", "Gold", "Blue", "Red"};
    private static final int[] COLORS =
            {0xFFFFFFFF, 0xFF000000, 0xFFB388FF, 0xFF4DD0E1, 0xFFFFAB40,
             0xFF00E676, 0xFFFF80AB, 0xFFFFD54F, 0xFF448AFF, 0xFFFF5252};
    private static final int[] TIMER_MIN = {1, 5, 10, 20, 30, 60, 0}; // 0 = infinite
    private static final float MAX_RPM = 30f; // sensible speed cap

    private SpiralView spiral;
    private LinearLayout panel;
    private TextView statusView;
    private Button startBtn, stopBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    // State
    private boolean running = false;
    private float rpm = 8f;
    private boolean clockwise = true;
    private int timerMin = 10;
    private long endAtMs = 0;
    private long lastFrameMs = 0;
    private boolean controlsVisible = true;

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            float dt = lastFrameMs == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameMs) / 1000f);
            lastFrameMs = now;
            float dir = clockwise ? 1f : -1f;
            spiral.setAngle(spiral.getAngle() + dir * rpm * 360f / 60f * dt);
            updateTimer(now);
            handler.postDelayed(this, 16);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("hypnotic_spiral", MODE_PRIVATE);
        buildUi();
        loadSettings();
        refreshAll();
        if (!prefs.getBoolean("safety_seen", false)) {
            showSafety(true);
        }
    }

    // ------------------------------------------------------------------ UI
    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String text, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String text, int bg, int fg, float sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(sp);
        b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundColor(bg);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        b.setPadding(dp(12), 0, dp(12), 0);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private SeekBar slider(int max, int progress) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(progress);
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(GOLD));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(CHIP_OFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        s.setLayoutParams(lp);
        return s;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        spiral = new SpiralView(this);
        root.addView(spiral, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spiral.setOnClickListener(v -> setControlsVisible(!controlsVisible));

        // Top bar: title + Help + Safety (always visible)
        LinearLayout top = row();
        top.setBackgroundColor(PANEL);
        top.setPadding(dp(12), dp(6), dp(8), dp(6));
        TextView title = label("Hypnotic Spiral  ·  v1.0", 18, TEXT, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(title);
        Button safetyBtn = button("Safety", CHIP_OFF, TEXT, 14);
        safetyBtn.setOnClickListener(v -> showSafety(false));
        top.addView(safetyBtn);
        Button helpBtn = button("Help", ACCENT, 0xFF1A0B2E, 14);
        helpBtn.setOnClickListener(v -> showHelp());
        top.addView(helpBtn);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        root.addView(top, topLp);

        // Bottom control panel (scrollable; START/STOP + status pinned at its top)
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(PANEL);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(10), dp(14), dp(16));
        scroll.addView(panel);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.BOTTOM;
        panelLp.height = dp(430);
        root.addView(scroll, panelLp);
        this.panelScroll = scroll;

        statusView = label("■ Stopped — tap START, then tap the spiral to hide controls",
                16, GOLD, true);
        statusView.setGravity(Gravity.CENTER);
        panel.addView(statusView);

        LinearLayout startRow = row();
        startBtn = button("▶ START", GREEN, TEXT, 22);
        startBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(68), 1f));
        startBtn.setOnClickListener(v -> start());
        stopBtn = button("■ STOP", RED, TEXT, 22);
        stopBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(68), 1f));
        stopBtn.setOnClickListener(v -> stop("Stopped"));
        startRow.addView(startBtn);
        startRow.addView(stopBtn);
        panel.addView(startRow);

        // Presets
        panel.addView(sectionLabel("Presets"));
        LinearLayout presetRow = row();
        presetRow.addView(presetButton("Relax", () -> applyPreset(6f, 1, 10, SpiralView.STYLE_CLASSIC)));
        presetRow.addView(presetButton("Deep Focus", () -> applyPreset(12f, 0, 20, SpiralView.STYLE_VORTEX)));
        presetRow.addView(presetButton("Sleep Wind-Down", () -> applyPreset(3f, 2, 30, SpiralView.STYLE_CLASSIC)));
        panel.addView(presetRow);

        // Style
        panel.addView(sectionLabel("Spiral style"));
        styleRow = row();
        for (int i = 0; i < STYLE_NAMES.length; i++) {
            final int idx = i;
            Button b = button(STYLE_NAMES[i], CHIP_OFF, TEXT, 14);
            b.setOnClickListener(v -> { spiral.style = idx; spiral.markDirty(); refreshChips(); save(); });
            styleRow.addView(b);
        }
        panel.addView(styleRow);

        armsRow = sliderRow("Arms", 7, 3, (p, tv) -> {
            spiral.arms = p + 1;
            tv.setText(String.valueOf(spiral.arms));
            spiral.markDirty(); save();
        });
        panel.addView(armsRow);

        // Speed + direction
        panel.addView(sectionLabel("Rotation"));
        speedRow = sliderRow("Speed", 60, 16, (p, tv) -> {
            rpm = p * MAX_RPM / 60f;
            tv.setText(String.format(Locale.US, "%.0f RPM", rpm));
            save();
        });
        panel.addView(speedRow);
        LinearLayout dirRow = row();
        dirCwBtn = button("Clockwise ↻ (inward)", CHIP_OFF, TEXT, 14);
        dirCwBtn.setOnClickListener(v -> { clockwise = true; refreshChips(); save(); });
        dirCcwBtn = button("Counter ↺ (outward)", CHIP_OFF, TEXT, 14);
        dirCcwBtn.setOnClickListener(v -> { clockwise = false; refreshChips(); save(); });
        dirRow.addView(dirCwBtn);
        dirRow.addView(dirCcwBtn);
        panel.addView(dirRow);

        turnsRow = sliderRow("Tightness (turns)", 20, 8, (p, tv) -> {
            spiral.turns = 2f + p * 0.5f;
            tv.setText(String.format(Locale.US, "%.1f", spiral.turns));
            spiral.markDirty(); save();
        });
        panel.addView(turnsRow);

        thickRow = sliderRow("Line thickness", 85, 40, (p, tv) -> {
            spiral.thickness = 0.15f + p / 100f;
            tv.setText(String.format(Locale.US, "%.0f%%", spiral.thickness * 100));
            spiral.markDirty(); save();
        });
        panel.addView(thickRow);

        // Theme + custom colors
        panel.addView(sectionLabel("Colors"));
        themeRow = row();
        for (int i = 0; i < THEME_NAMES.length; i++) {
            final int idx = i;
            Button b = button(THEME_NAMES[i], CHIP_OFF, TEXT, 13);
            b.setOnClickListener(v -> applyTheme(idx));
            themeRow.addView(b);
        }
        // Wrap themes into two rows of three for readability.
        LinearLayout themeRow2 = row();
        while (themeRow.getChildCount() > 3) {
            View child = themeRow.getChildAt(3);
            themeRow.removeViewAt(3);
            themeRow2.addView(child);
        }
        panel.addView(themeRow);
        panel.addView(themeRow2);

        LinearLayout colorRow = row();
        fgBtn = button("Spiral color: White", CARD, TEXT, 14);
        fgBtn.setOnClickListener(v -> cycleColor(true));
        bgBtn = button("Background: Black", CARD, TEXT, 14);
        bgBtn.setOnClickListener(v -> cycleColor(false));
        colorRow.addView(fgBtn);
        colorRow.addView(bgBtn);
        panel.addView(colorRow);

        glowBtn = button("Center glow: ON", CHIP_OFF, TEXT, 14);
        glowBtn.setOnClickListener(v -> {
            spiral.centerGlow = !spiral.centerGlow;
            spiral.invalidate(); refreshChips(); save();
        });
        panel.addView(glowBtn);

        // Center text
        panel.addView(sectionLabel("Center text / affirmation (optional)"));
        centerTextEdit = new EditText(this);
        centerTextEdit.setHint("e.g. I am calm and focused");
        centerTextEdit.setTextColor(TEXT);
        centerTextEdit.setHintTextColor(MUTED);
        centerTextEdit.setBackgroundColor(CARD);
        centerTextEdit.setTextSize(16);
        centerTextEdit.setSingleLine(true);
        centerTextEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        centerTextEdit.setPadding(dp(12), dp(10), dp(12), dp(10));
        centerTextEdit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                spiral.centerText = s.toString();
                spiral.invalidate(); save();
            }
        });
        panel.addView(centerTextEdit);
        textSizeRow = sliderRow("Text size", 40, 8, (p, tv) -> {
            spiral.centerTextSizeSp = 14f + p;
            tv.setText(String.format(Locale.US, "%.0f", spiral.centerTextSizeSp));
            spiral.invalidate(); save();
        });
        panel.addView(textSizeRow);

        // Timer
        panel.addView(sectionLabel("How long?"));
        timerRow = row();
        for (int m : TIMER_MIN) {
            final int mins = m;
            Button b = button(m == 0 ? "∞ Infinite" : m + " min", CHIP_OFF, TEXT, 14);
            b.setOnClickListener(v -> { timerMin = mins; refreshChips(); save(); });
            timerRow.addView(b);
        }
        LinearLayout timerRow2 = row();
        while (timerRow.getChildCount() > 4) {
            View child = timerRow.getChildAt(4);
            timerRow.removeViewAt(4);
            timerRow2.addView(child);
        }
        panel.addView(timerRow);
        panel.addView(timerRow2);

        TextView hint = label("Tap the spiral to hide/show controls. "
                + "Stop if you feel dizzy, nauseous, or get a headache.", 13, MUTED, false);
        hint.setPadding(0, dp(10), 0, 0);
        panel.addView(hint);

        setContentView(root);
    }

    private ScrollView panelScroll;
    private LinearLayout styleRow, themeRow, timerRow;
    private LinearLayout armsRow, speedRow, turnsRow, thickRow, textSizeRow;
    private Button dirCwBtn, dirCcwBtn, fgBtn, bgBtn, glowBtn;
    private EditText centerTextEdit;
    private int themeIdx = 1;

    private TextView sectionLabel(String text) {
        TextView t = label(text, 15, ACCENT, true);
        t.setPadding(0, dp(14), 0, dp(2));
        return t;
    }

    private interface SliderCb { void onChange(int progress, TextView value); }

    private LinearLayout sliderRow(String name, int max, int progress, SliderCb cb) {
        LinearLayout r = row();
        TextView nameTv = label(name, 14, TEXT, false);
        nameTv.setLayoutParams(new LinearLayout.LayoutParams(dp(130),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView valueTv = label("", 14, GOLD, true);
        valueTv.setLayoutParams(new LinearLayout.LayoutParams(dp(64),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        valueTv.setGravity(Gravity.END);
        SeekBar s = slider(max, progress);
        s.setTag(cb);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                cb.onChange(p, valueTv);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        r.addView(nameTv);
        r.addView(s);
        r.addView(valueTv);
        r.setTag(valueTv);
        return r;
    }

    private void setSlider(LinearLayout rowLayout, int progress) {
        SeekBar s = (SeekBar) rowLayout.getChildAt(1);
        s.setProgress(progress);
        // Fire callback to sync labels/state.
        SliderCb cb = (SliderCb) s.getTag();
        cb.onChange(progress, (TextView) rowLayout.getTag());
    }

    private Button presetButton(String name, Runnable action) {
        Button b = button(name, CARD, GOLD, 14);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void applyPreset(float presetRpm, int theme, int mins, int style) {
        rpm = presetRpm;
        timerMin = mins;
        spiral.style = style;
        applyTheme(theme);
        setSlider(speedRow, Math.round(rpm * 60f / MAX_RPM));
        spiral.markDirty();
        refreshChips();
        save();
        statusView.setText("Preset ready — tap START");
    }

    private void applyTheme(int idx) {
        themeIdx = idx;
        spiral.rainbow = (idx == 5);
        spiral.fgColor = THEMES[idx][0];
        spiral.bgColor = THEMES[idx][1];
        spiral.markDirty();
        refreshChips();
        save();
    }

    private void cycleColor(boolean foreground) {
        int current = foreground ? spiral.fgColor : spiral.bgColor;
        int idx = 0;
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == current) idx = i;
        int next = (idx + 1) % COLORS.length;
        if (foreground) { spiral.fgColor = COLORS[next]; spiral.rainbow = false; }
        else spiral.bgColor = COLORS[next];
        themeIdx = -1;
        spiral.markDirty();
        refreshChips();
        save();
    }

    private String colorName(int color) {
        for (int i = 0; i < COLORS.length; i++)
            if (COLORS[i] == color) return COLOR_NAMES[i];
        return "Custom";
    }

    private void chipState(Button b, boolean selected) {
        b.setBackgroundColor(selected ? GOLD : CHIP_OFF);
        b.setTextColor(selected ? 0xFF1A0B2E : TEXT);
    }

    private void refreshChips() {
        for (int i = 0; i < styleRow.getChildCount(); i++)
            chipState((Button) styleRow.getChildAt(i), i == spiral.style);
        chipState(dirCwBtn, clockwise);
        chipState(dirCcwBtn, !clockwise);
        // Theme chips live across themeRow + its sibling row.
        int t = 0;
        ViewGroup parent = (ViewGroup) themeRow.getParent();
        for (int r = 0; r < parent.getChildCount() && t < THEME_NAMES.length; r++) {
            View child = parent.getChildAt(r);
            if (child == themeRow || (child instanceof LinearLayout
                    && ((LinearLayout) child).getChildCount() > 0
                    && ((LinearLayout) child).getChildAt(0) instanceof Button
                    && THEME_NAMES[Math.min(t, 5)].equals(
                            ((Button) ((LinearLayout) child).getChildAt(0)).getText().toString()))) {
                LinearLayout rowL = (LinearLayout) child;
                for (int i = 0; i < rowL.getChildCount() && t < THEME_NAMES.length; i++, t++)
                    chipState((Button) rowL.getChildAt(i), t == themeIdx);
            }
        }
        fgBtn.setText("Spiral color: " + (spiral.rainbow ? "Rainbow" : colorName(spiral.fgColor)));
        bgBtn.setText("Background: " + colorName(spiral.bgColor));
        glowBtn.setText("Center glow: " + (spiral.centerGlow ? "ON" : "OFF"));
        chipState(glowBtn, spiral.centerGlow);
        int ti = 0;
        for (int r = 0; r < parent.getChildCount() && ti < TIMER_MIN.length; r++) {
            View child = parent.getChildAt(r);
            if (child instanceof LinearLayout) {
                LinearLayout rowL = (LinearLayout) child;
                for (int i = 0; i < rowL.getChildCount(); i++) {
                    View c = rowL.getChildAt(i);
                    if (c instanceof Button) {
                        String txt = ((Button) c).getText().toString();
                        for (int m : TIMER_MIN) {
                            String want = m == 0 ? "∞ Infinite" : m + " min";
                            if (want.equals(txt)) chipState((Button) c, m == timerMin);
                        }
                    }
                }
            }
        }
        armsRow.setVisibility(spiral.style == SpiralView.STYLE_MULTI ? View.VISIBLE : View.GONE);
    }

    private void setControlsVisible(boolean visible) {
        controlsVisible = visible;
        panelScroll.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // -------------------------------------------------------------- running
    private void start() {
        if (running) return;
        running = true;
        spiral.fade = 1f;
        lastFrameMs = 0;
        endAtMs = timerMin == 0 ? 0 : System.currentTimeMillis() + timerMin * 60_000L;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        startBtn.setEnabled(false);
        startBtn.setAlpha(0.45f);
        stopBtn.setEnabled(true);
        stopBtn.setAlpha(1f);
        statusView.setText(timerMin == 0
                ? "▶ Running — infinite · tap spiral to hide controls"
                : "▶ Running — " + timerMin + ":00 left · tap spiral to hide controls");
        handler.post(frame);
    }

    private void stop(String message) {
        running = false;
        handler.removeCallbacks(frame);
        spiral.fade = 1f;
        spiral.invalidate();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        startBtn.setEnabled(true);
        startBtn.setAlpha(1f);
        stopBtn.setEnabled(false);
        stopBtn.setAlpha(0.45f);
        statusView.setText("■ " + message);
        setControlsVisible(true);
    }

    private void updateTimer(long now) {
        if (endAtMs == 0) return;
        long left = endAtMs - now;
        if (left <= 0) {
            stop("Session complete — well done");
            return;
        }
        if (left < 3000) {
            spiral.fade = Math.max(0.08f, left / 3000f);
        }
        long sec = (left + 999) / 1000;
        statusView.setText(String.format(Locale.US,
                "▶ Running — %d:%02d left · tap spiral to hide controls", sec / 60, sec % 60));
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (running) stop("Paused — tap START to resume");
    }

    // ------------------------------------------------------------ settings
    private void save() {
        prefs.edit()
                .putInt("style", spiral.style)
                .putInt("arms", spiral.arms)
                .putFloat("turns", spiral.turns)
                .putFloat("thickness", spiral.thickness)
                .putInt("fg", spiral.fgColor)
                .putInt("bg", spiral.bgColor)
                .putBoolean("rainbow", spiral.rainbow)
                .putBoolean("glow", spiral.centerGlow)
                .putString("centerText", spiral.centerText)
                .putFloat("centerTextSize", spiral.centerTextSizeSp)
                .putFloat("rpm", rpm)
                .putBoolean("clockwise", clockwise)
                .putInt("timerMin", timerMin)
                .putInt("themeIdx", themeIdx)
                .apply();
    }

    private void loadSettings() {
        spiral.style = prefs.getInt("style", SpiralView.STYLE_CLASSIC);
        spiral.arms = prefs.getInt("arms", 4);
        spiral.turns = prefs.getFloat("turns", 6f);
        spiral.thickness = prefs.getFloat("thickness", 0.55f);
        themeIdx = prefs.getInt("themeIdx", 1);
        if (themeIdx >= 0 && themeIdx < THEMES.length) {
            spiral.rainbow = themeIdx == 5;
            spiral.fgColor = THEMES[themeIdx][0];
            spiral.bgColor = THEMES[themeIdx][1];
        } else {
            spiral.fgColor = prefs.getInt("fg", 0xFFB388FF);
            spiral.bgColor = prefs.getInt("bg", 0xFF14082B);
            spiral.rainbow = prefs.getBoolean("rainbow", false);
        }
        spiral.centerGlow = prefs.getBoolean("glow", true);
        spiral.centerText = prefs.getString("centerText", "");
        spiral.centerTextSizeSp = prefs.getFloat("centerTextSize", 22f);
        rpm = prefs.getFloat("rpm", 8f);
        clockwise = prefs.getBoolean("clockwise", true);
        timerMin = prefs.getInt("timerMin", 10);
    }

    private void refreshAll() {
        centerTextEdit.setText(spiral.centerText);
        setSlider(armsRow, spiral.arms - 1);
        setSlider(speedRow, Math.round(rpm * 60f / MAX_RPM));
        setSlider(turnsRow, Math.round((spiral.turns - 2f) / 0.5f));
        setSlider(thickRow, Math.round((spiral.thickness - 0.15f) * 100f));
        setSlider(textSizeRow, Math.round(spiral.centerTextSizeSp - 14f));
        stopBtn.setEnabled(false);
        stopBtn.setAlpha(0.45f);
        spiral.markDirty();
        refreshChips();
    }

    // -------------------------------------------------------------- dialogs
    private void showSafety(boolean firstRun) {
        String msg = "Please read before using Hypnotic Spiral:\n\n"
                + "• Do NOT use this app if you have epilepsy or sensitivity to "
                + "flashing/moving patterns (photosensitivity).\n"
                + "• Stop immediately if you feel dizzy, nauseous, disoriented, "
                + "or get a headache or eye strain.\n"
                + "• Never use while driving or operating machinery.\n"
                + "• Take breaks, blink normally, and keep a comfortable distance "
                + "from the screen.\n\n"
                + "This app is a relaxation and focus visual. It is not medical "
                + "treatment and makes no hypnosis or health claims.";
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("⚠ Safety")
                .setMessage(msg)
                .setPositiveButton(firstRun ? "I understand" : "OK", (d, w) -> {
                    prefs.edit().putBoolean("safety_seen", true).apply();
                });
        b.show();
    }

    private void showHelp() {
        String msg = "Hypnotic Spiral v1.0\n\n"
                + "HOW TO USE\n"
                + "1. Pick a preset, or set style, speed, colors, and timer yourself.\n"
                + "2. Tap the big green START. Tap the spiral to hide the controls "
                + "for a fullscreen view; tap again to bring them back.\n"
                + "3. Tap STOP any time. Timed sessions fade out gently at the end.\n\n"
                + "CONTROLS\n"
                + "• Styles: Classic, Vortex, Double, Multi-arm (1–8 arms).\n"
                + "• Speed up to 30 RPM; clockwise feels inward, counter feels outward.\n"
                + "• Tightness, line thickness, color themes, or your own spiral/background colors.\n"
                + "• Optional center text — try a short affirmation.\n"
                + "• Timer: 1–60 minutes or ∞ Infinite.\n\n"
                + "SAFETY\n"
                + "Not for photosensitive epilepsy. Stop if dizzy, nauseous, or headachy. "
                + "Never while driving. A relaxation/focus visual — no medical or hypnosis claims.\n\n"
                + "DONATIONWARE\n"
                + "This app is free to use. If it helps you and you'd like to support it, "
                + "donations are welcome. Questions, help, or donations: hutch2k@gmail.com";
        new AlertDialog.Builder(this)
                .setTitle("Help")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .setNeutralButton("Email hutch2k@gmail.com", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_SENDTO,
                            Uri.parse("mailto:hutch2k@gmail.com"));
                    i.putExtra(Intent.EXTRA_SUBJECT, "Hypnotic Spiral — help / donation");
                    try { startActivity(i); } catch (Exception ignored) {}
                })
                .show();
    }
}
