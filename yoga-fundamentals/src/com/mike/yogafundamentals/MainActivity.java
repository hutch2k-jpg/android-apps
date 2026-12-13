package com.mike.yogafundamentals;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Yoga Fundamentals — fully offline, no permissions.
 * Screens: Home, Learn the Fundamentals, Poses, Pose detail (animated demo),
 * Guided Practice (10-Minute Morning Flow), Help.
 */
public class MainActivity extends Activity {
    // Terracotta / cream palette matching the launcher icon.
    static final int BG = Color.rgb(0xFF, 0xF6, 0xE9);
    static final int CARD = Color.rgb(0xFF, 0xFB, 0xF2);
    static final int TERRA = Color.rgb(0xC6, 0x5D, 0x3B);
    static final int TERRA_DARK = Color.rgb(0x9C, 0x44, 0x26);
    static final int BROWN = Color.rgb(0x3E, 0x27, 0x23);
    static final int MUTED = Color.rgb(0x7A, 0x5C, 0x4F);
    static final int SAGE = Color.rgb(0x6E, 0x7F, 0x5C);

    private List<Pose> poses;
    private SharedPreferences prefs;
    private ScrollView scroll;
    private LinearLayout root;
    private final Deque<Runnable> backStack = new ArrayDeque<>();
    private Runnable currentScreen;

    // Guided practice state
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private Runnable practiceTick;
    private int practiceStep;
    private int practiceRemaining; // seconds left in current pose
    private boolean practicePaused;
    // Morning flow: pose index -> seconds. Totals 600s = 10 minutes.
    private static final int[][] FLOW = {
        {5, 60},   // Child's Pose
        {6, 60},   // Cat-Cow
        {2, 45},   // Downward Facing Dog
        {1, 45},   // Standing Forward Fold
        {0, 30},   // Mountain
        {7, 45},   // Warrior I
        {8, 45},   // Warrior II
        {9, 45},   // Triangle
        {10, 60},  // Tree
        {11, 45},  // Bridge
        {12, 60},  // Seated Forward Fold
        {13, 60},  // Corpse Pose
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        poses = Pose.all();
        prefs = getSharedPreferences("yoga", MODE_PRIVATE);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, dp(32));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        showHome(false);
    }

    @Override protected void onDestroy() {
        stopPracticeTimer();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (!backStack.isEmpty()) {
            Runnable r = backStack.pop();
            navigate(r, false);
        } else {
            super.onBackPressed();
        }
    }

    private void navigate(Runnable screen, boolean push) {
        stopPracticeTimer();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (push && currentScreen != null) backStack.push(currentScreen);
        currentScreen = screen;
        root.removeAllViews();
        scroll.scrollTo(0, 0);
        screen.run();
    }

    // ---------- UI helpers ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void add(View v) { add(v, 0, 10); }
    private void add(View v, int topDp, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp); lp.bottomMargin = dp(bottomDp);
        root.addView(v, lp);
    }
    private void addTo(LinearLayout parent, View v, int topDp, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp); lp.bottomMargin = dp(bottomDp);
        parent.addView(v, lp);
    }

    private Button bigButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(19);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(rounded(color, 14));
        b.setPadding(dp(16), dp(16), dp(16), dp(16));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private Button smallButton(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setTextColor(filled ? Color.WHITE : TERRA_DARK);
        GradientDrawable d = rounded(filled ? TERRA : CARD, 12);
        if (!filled) d.setStroke(dp(2), TERRA);
        b.setBackground(d);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(CARD, 16));
        int p = dp(16);
        c.setPadding(p, p, p, p);
        return c;
    }

    private void section(String title, String body) {
        LinearLayout c = card();
        addTo(c, text(title, 19, TERRA_DARK, true), 0, 6);
        addTo(c, text(body, 17, BROWN, false), 0, 0);
        add(c, 0, 12);
    }

    private void header(String title, String subtitle) {
        add(text(title, 30, TERRA_DARK, true), 4, 2);
        if (subtitle != null) add(text(subtitle, 17, MUTED, false), 0, 16);
    }

    private void backButton() {
        Button b = smallButton("‹ Back", false);
        b.setOnClickListener(v -> onBackPressed());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(b, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        add(row, 0, 12);
    }

    // ---------- Home ----------
    private void showHome(boolean push) {
        navigate(() -> {
            backStack.clear();
            TextView sun = text("☀", 54, TERRA, false);
            sun.setGravity(Gravity.CENTER);
            add(sun, 12, 0);
            TextView title = text("Yoga Fundamentals", 34, TERRA_DARK, true);
            title.setGravity(Gravity.CENTER);
            add(title, 0, 4);
            TextView sub = text("Breathing, alignment and 14 foundational poses —\nwith animated demos, fully offline.",
                    17, MUTED, false);
            sub.setGravity(Gravity.CENTER);
            add(sub, 0, 24);

            int practiced = 0;
            for (Pose p : poses) if (prefs.getBoolean("practiced_" + p.name, false)) practiced++;
            TextView prog = text("Poses marked practiced: " + practiced + " of " + poses.size(),
                    16, SAGE, true);
            prog.setGravity(Gravity.CENTER);
            add(prog, 0, 20);

            Button learn = bigButton("Learn the Fundamentals", TERRA);
            learn.setOnClickListener(v -> showLearn());
            add(learn, 0, 12);
            Button posesBtn = bigButton("Poses", TERRA);
            posesBtn.setOnClickListener(v -> showPoses());
            add(posesBtn, 0, 12);
            Button flow = bigButton("Guided Practice\n10-Minute Morning Flow", SAGE);
            flow.setOnClickListener(v -> startPractice());
            add(flow, 0, 12);
            Button help = bigButton("Help", TERRA_DARK);
            help.setOnClickListener(v -> showHelp());
            add(help, 0, 12);
            TextView foot = text("No account, no internet, no permissions.\nJust you, your breath and a little floor space.",
                    15, MUTED, false);
            foot.setGravity(Gravity.CENTER);
            add(foot, 8, 0);
        }, push);
    }

    // ---------- Learn ----------
    private void showLearn() {
        navigate(() -> {
            backButton();
            header("Learn the Fundamentals", "Breathing, safety and alignment — the roots of every pose.");

            LinearLayout breathCard = card();
            addTo(breathCard, text("Try it now: breathing demo", 19, TERRA_DARK, true), 0, 4);
            addTo(breathCard, text("Breathe with the circle — inhale as it grows, exhale as it shrinks. Four seconds each way is a good start.",
                    17, BROWN, false), 0, 8);
            BreathingView bv = new BreathingView(this);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(240));
            breathCard.addView(bv, blp);
            add(breathCard, 0, 12);

            section("Breathing basics",
                "Your breath is the metronome of yoga. If you can breathe slowly and steadily in a pose, "
                + "you are probably in the right place. If the breath gets ragged or you catch yourself holding it, "
                + "ease off — that is useful information, not failure.");
            section("Diaphragmatic (belly) breathing",
                "Place one hand on your belly and one on your chest. Inhale through your nose and let the belly "
                + "hand rise first as the diaphragm draws air deep into the lungs. Exhale slowly and feel the belly "
                + "soften back. Aim for slow, quiet breaths — roughly 4 counts in, 4–6 counts out. This style of "
                + "breathing calms the nervous system and is the foundation for everything else in this app.");
            section("Ujjayi breath (\"ocean breath\")",
                "Breathe in and out through your nose with a slight constriction at the back of the throat, "
                + "so the breath makes a soft sound like distant ocean waves — imagine fogging a mirror with your "
                + "mouth closed, then close the mouth and keep that throat shape. Ujjayi warms the body, gives your "
                + "mind something to listen to, and helps you pace movement. Keep it gentle; it should never feel strained.");
            section("Breath-led movement",
                "Let the breath start each movement rather than muscling into position. As a rule of thumb: "
                + "inhale to lengthen, lift or open; exhale to fold, lower or deepen. In Cat-Cow, for example, "
                + "the inhale creates Cow and the exhale creates Cat. Moving this way keeps you honest about your "
                + "limits and turns a sequence of poses into a flowing practice.");
            section("Safety & alignment principles",
                "• Warm up first. A few minutes of Cat-Cow, gentle twists or walking around prepares muscles and joints.\n"
                + "• Never force a pose. Flexibility is built over weeks of gentle, consistent practice — not one heroic stretch.\n"
                + "• Pain vs. stretch: a broad, dull stretch sensation that eases as you breathe is normal. Sharp, pinching, "
                + "electric or joint pain is a stop sign. Come out of the pose and try a modification.\n"
                + "• Alignment protects joints: knees track over toes, wrists under shoulders, spine long before it bends.\n"
                + "• Use props without apology. Blocks, belts, pillows, chairs and walls make poses accessible and safer — "
                + "they are tools of good practice, not shortcuts.\n"
                + "• Listen to your body. Energy, sleep, old injuries and yesterday's workout all change what is right today. "
                + "Child's Pose and Corpse Pose are always available.\n"
                + "• Come out slowly, especially from folds and inversions, and rest if you feel dizzy.");
            section("A simple way to practise",
                "Start with a minute of belly breathing, warm up with Cat-Cow, explore a few poses from the Poses list "
                + "(mark them practiced as you learn them), and finish with Corpse Pose. Or press Guided Practice on the "
                + "home screen and follow the 10-Minute Morning Flow. Short and regular beats long and rare.");
        }, true);
    }

    /** Expanding/contracting circle with Inhale/Exhale text. */
    static class BreathingView extends View {
        private final Handler h = new Handler(Looper.getMainLooper());
        private long start;
        private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable tick = new Runnable() {
            @Override public void run() { invalidate(); h.postDelayed(this, 16); }
        };
        BreathingView(android.content.Context ctx) {
            super(ctx);
            circle.setColor(Color.argb(120, 0xD1, 0x64, 0x3E));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(4f);
            ring.setColor(TERRA);
            label.setColor(TERRA_DARK);
            label.setFakeBoldText(true);
            label.setTextAlign(Paint.Align.CENTER);
        }
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            start = SystemClock.uptimeMillis();
            h.post(tick);
        }
        @Override protected void onDetachedFromWindow() {
            h.removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float maxR = Math.min(getWidth(), getHeight()) * 0.40f;
            float t = ((SystemClock.uptimeMillis() - start) % 8000) / 8000f; // 8s cycle
            float amt = 0.5f - 0.5f * (float) Math.cos(t * 2 * Math.PI);
            float r = maxR * (0.45f + 0.55f * amt);
            c.drawCircle(cx, cy, maxR, ring);
            c.drawCircle(cx, cy, r, circle);
            label.setTextSize(Math.min(getWidth(), getHeight()) * 0.11f);
            c.drawText(t < 0.5f ? "Inhale" : "Exhale", cx, cy + label.getTextSize() * 0.35f, label);
        }
    }

    // ---------- Poses list ----------
    private void showPoses() {
        navigate(() -> {
            backButton();
            header("Poses", "14 foundational poses. Tap one for an animated demo and step-by-step instructions. ✓ = marked practiced.");
            for (int i = 0; i < poses.size(); i++) {
                final int idx = i;
                Pose p = poses.get(i);
                LinearLayout c = card();
                boolean done = prefs.getBoolean("practiced_" + p.name, false);
                addTo(c, text((done ? "✓ " : "") + p.name, 20, TERRA_DARK, true), 0, 2);
                addTo(c, text(p.sanskrit + "  •  " + p.focus, 16, MUTED, false), 0, 0);
                c.setOnClickListener(v -> showPose(idx, true));
                add(c, 0, 10);
            }
        }, true);
    }

    // ---------- Pose detail ----------
    private void showPose(int idx, boolean push) {
        Pose p = poses.get(idx);
        navigate(() -> {
            backButton();
            header(p.name, p.sanskrit + "  •  " + p.focus);

            PoseView pv = new PoseView(this);
            pv.setPose(p);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(330));
            plp.bottomMargin = dp(10);
            root.addView(pv, plp);

            LinearLayout controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            Button playBtn = smallButton("Pause", true);
            playBtn.setOnClickListener(v -> {
                boolean now = !pv.isPlaying();
                pv.setPlaying(now);
                playBtn.setText(now ? "Pause" : "Play");
            });
            Button speedBtn = smallButton("Speed: Normal", false);
            speedBtn.setOnClickListener(v -> {
                boolean slow = pv.getSpeed() == 1f;
                pv.setSpeed(slow ? 0.5f : 1f);
                speedBtn.setText(slow ? "Speed: Slow" : "Speed: Normal");
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.rightMargin = dp(8);
            controls.addView(playBtn, clp);
            controls.addView(speedBtn, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            add(controls, 0, 14);

            StringBuilder steps = new StringBuilder();
            for (int i = 0; i < p.steps.length; i++)
                steps.append(i + 1).append(". ").append(p.steps[i]).append("\n\n");
            section("Step by step", steps.toString().trim());
            section("Breath cue", p.breath);
            section("Suggested hold", p.hold);
            section("Benefits", p.benefits);
            section("Common mistakes", p.mistakes);
            section("Modifications & cautions", p.modifications);

            CheckBox practiced = new CheckBox(this);
            practiced.setText("Mark as practiced");
            practiced.setTextSize(18);
            practiced.setTextColor(BROWN);
            practiced.setChecked(prefs.getBoolean("practiced_" + p.name, false));
            practiced.setOnCheckedChangeListener((btn, checked) -> {
                prefs.edit().putBoolean("practiced_" + p.name, checked).apply();
                Toast.makeText(this, checked ? p.name + " marked practiced ✓"
                        : p.name + " unmarked", Toast.LENGTH_SHORT).show();
            });
            add(practiced, 4, 16);

            LinearLayout nav = new LinearLayout(this);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            Button prev = smallButton("‹ Previous pose", false);
            prev.setEnabled(idx > 0);
            prev.setOnClickListener(v -> showPose(idx - 1, false));
            Button next = smallButton("Next pose ›", false);
            next.setEnabled(idx < poses.size() - 1);
            next.setOnClickListener(v -> showPose(idx + 1, false));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nlp.rightMargin = dp(8);
            nav.addView(prev, nlp);
            nav.addView(next, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            add(nav, 0, 8);
        }, push);
    }

    // ---------- Guided practice ----------
    private void startPractice() {
        practiceStep = 0;
        practicePaused = false;
        practiceRemaining = FLOW[0][1];
        showPracticeStep(true);
    }

    private void stopPracticeTimer() {
        if (practiceTick != null) timerHandler.removeCallbacks(practiceTick);
        practiceTick = null;
    }

    private int flowTotalSeconds() {
        int s = 0; for (int[] f : FLOW) s += f[1]; return s;
    }
    private int flowElapsedSeconds() {
        int s = 0;
        for (int i = 0; i < practiceStep; i++) s += FLOW[i][1];
        return s + (FLOW[practiceStep][1] - practiceRemaining);
    }

    private void showPracticeStep(boolean push) {
        Pose p = poses.get(FLOW[practiceStep][0]);
        navigate(() -> {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            header("10-Minute Morning Flow",
                    "Pose " + (practiceStep + 1) + " of " + FLOW.length
                    + "  •  Screen stays on during practice.");

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(flowTotalSeconds());
            bar.setProgress(flowElapsedSeconds());
            add(bar, 0, 14);

            TextView name = text(p.name, 28, TERRA_DARK, true);
            name.setGravity(Gravity.CENTER);
            add(name, 0, 2);
            TextView cue = text(p.focus + "\n" + p.breath, 17, MUTED, false);
            cue.setGravity(Gravity.CENTER);
            add(cue, 0, 12);

            PoseView pv = new PoseView(this);
            pv.setPose(p);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(320));
            plp.bottomMargin = dp(8);
            root.addView(pv, plp);

            TextView timer = text(formatTime(practiceRemaining), 44, TERRA_DARK, true);
            timer.setGravity(Gravity.CENTER);
            add(timer, 0, 14);

            LinearLayout controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            Button prev = smallButton("‹ Previous", false);
            prev.setEnabled(practiceStep > 0);
            prev.setOnClickListener(v -> {
                practiceStep--;
                practiceRemaining = FLOW[practiceStep][1];
                showPracticeStep(false);
            });
            Button pause = smallButton(practicePaused ? "Resume" : "Pause", true);
            Button next = smallButton(practiceStep == FLOW.length - 1 ? "Finish" : "Next ›", false);
            next.setOnClickListener(v -> advancePractice());
            pause.setOnClickListener(v -> {
                practicePaused = !practicePaused;
                pause.setText(practicePaused ? "Resume" : "Pause");
                pv.setPlaying(!practicePaused);
            });
            pv.setPlaying(!practicePaused);
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp1.rightMargin = dp(8);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp2.rightMargin = dp(8);
            controls.addView(prev, lp1);
            controls.addView(pause, lp2);
            controls.addView(next, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            add(controls, 0, 12);

            Button quit = smallButton("End practice", false);
            quit.setOnClickListener(v -> { backStack.clear(); showHome(false); });
            add(quit, 0, 8);

            stopPracticeTimer();
            practiceTick = new Runnable() {
                @Override public void run() {
                    if (practicePaused) { timerHandler.postDelayed(this, 500); return; }
                    practiceRemaining--;
                    if (practiceRemaining <= 0) {
                        advancePractice();
                        return;
                    }
                    timer.setText(formatTime(practiceRemaining));
                    bar.setProgress(flowElapsedSeconds());
                    timerHandler.postDelayed(this, 1000);
                }
            };
            timerHandler.postDelayed(practiceTick, 1000);
        }, push);
    }

    private void advancePractice() {
        stopPracticeTimer();
        if (practiceStep >= FLOW.length - 1) {
            showPracticeComplete();
        } else {
            practiceStep++;
            practiceRemaining = FLOW[practiceStep][1];
            practicePaused = false;
            showPracticeStep(false);
        }
    }

    private void showPracticeComplete() {
        navigate(() -> {
            TextView sun = text("☀", 64, TERRA, false);
            sun.setGravity(Gravity.CENTER);
            add(sun, 24, 8);
            TextView t = text("Practice complete", 32, TERRA_DARK, true);
            t.setGravity(Gravity.CENTER);
            add(t, 0, 8);
            TextView body = text("Ten minutes, done. Notice how your body and breath feel "
                    + "compared with when you started — that awareness is the real practice.\n\n"
                    + "Roll to one side, sit up slowly, and carry the steadiness into your day. Namaste.",
                    18, BROWN, false);
            body.setGravity(Gravity.CENTER);
            add(body, 0, 24);
            Button again = bigButton("Do the flow again", SAGE);
            again.setOnClickListener(v -> startPractice());
            add(again, 0, 12);
            Button home = bigButton("Back to home", TERRA);
            home.setOnClickListener(v -> { backStack.clear(); showHome(false); });
            add(home, 0, 12);
        }, false);
    }

    private String formatTime(int seconds) {
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    // ---------- Help ----------
    private void showHelp() {
        navigate(() -> {
            backButton();
            header("Help", "Yoga Fundamentals  •  Version 1.0");
            section("How to use this app",
                "• Learn the Fundamentals explains breathing (belly breathing, ujjayi, breath-led movement), "
                + "safety and alignment, with an animated breathing circle to practise with.\n"
                + "• Poses lists 14 foundational poses. Tap any pose for an animated demo, step-by-step instructions, "
                + "breath cue, suggested hold, benefits, common mistakes and modifications. Use Play/Pause and the "
                + "Slow/Normal speed toggle to study the movement, and tick \"Mark as practiced\" to track your progress.\n"
                + "• Guided Practice runs a 10-Minute Morning Flow: 12 poses with a countdown timer, animated demo and "
                + "progress bar. Pause, go back, or skip ahead anytime; the screen stays on while you practise.\n"
                + "• The app is fully offline and asks for no permissions. Your practiced checkmarks are stored only on this phone.");
            section("About the animated demos",
                "Each pose is shown by an animated figure that moves smoothly between the key positions of the pose, "
                + "with an inhale/exhale cue synced to the motion. This replaces filmed video so the app works anywhere, "
                + "with no internet and no large downloads. Move at your own pace — the figure is a guide, not a metronome "
                + "you must match.");
            section("Donationware",
                "This app is donationware: free to use. If it helps you and you'd like to support it, "
                + "donations are welcome. Get in touch at hutch2k@gmail.com");
            Button email = bigButton("Email hutch2k@gmail.com", TERRA);
            email.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_SENDTO,
                        Uri.parse("mailto:hutch2k@gmail.com"));
                intent.putExtra(Intent.EXTRA_SUBJECT, "Yoga Fundamentals — help / donation");
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(this, "No email app found. You can write to hutch2k@gmail.com",
                            Toast.LENGTH_LONG).show();
                }
            });
            add(email, 0, 16);
            section("Safety disclaimer",
                "Yoga Fundamentals provides general educational information only; it is not medical advice and is not a "
                + "substitute for guidance from a qualified yoga teacher or healthcare professional. Listen to your body, "
                + "never force a pose, and stop if you feel pain, dizziness or shortness of breath. If you have an injury, "
                + "are pregnant, or have a health condition, consult a qualified professional before practising. "
                + "You practise at your own risk.");
            TextView foot = text("Yoga Fundamentals  •  Version 1.0  •  Fully offline, no permissions",
                    15, MUTED, false);
            foot.setGravity(Gravity.CENTER);
            add(foot, 4, 0);
        }, true);
    }
}
