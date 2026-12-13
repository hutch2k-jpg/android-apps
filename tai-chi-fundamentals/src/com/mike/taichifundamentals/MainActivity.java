package com.mike.taichifundamentals;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int TEAL = Color.rgb(0, 67, 83);
    static final int TEAL_DARK = Color.rgb(14, 77, 74);
    static final int JADE = Color.rgb(42, 157, 143);
    static final int JADE_LIGHT = Color.rgb(116, 179, 101);
    static final int BG = Color.rgb(234, 244, 240);
    static final int CARD = Color.WHITE;
    static final int TEXT = Color.rgb(18, 46, 46);
    static final int MUTED = Color.rgb(70, 100, 98);

    private final ArrayDeque<Runnable> backStack = new ArrayDeque<>();
    private Runnable current;
    private SharedPreferences prefs;

    // Guided practice state
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable tick;
    private int guidedIndex = 0;
    private int guidedRemaining = 0;
    private boolean guidedPaused = false;
    private boolean guidedActive = false;
    private Button guidedPauseBtn;
    private TextView guidedCountdown;
    static final int GUIDED_SECONDS = 24;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("tai_chi", MODE_PRIVATE);
        current = this::showHome;
        showHome();
    }

    @Override protected void onPause() {
        super.onPause();
        if (guidedActive) {
            guidedPaused = true;
            stopTick();
            if (guidedPauseBtn != null) guidedPauseBtn.setText("▶ Resume");
            if (guidedCountdown != null)
                guidedCountdown.setText("Paused — " + guidedRemaining + "s left");
        }
    }

    @Override public void onBackPressed() {
        if (!backStack.isEmpty()) {
            stopGuided();
            Runnable r = backStack.pop();
            current = r;
            r.run();
        } else super.onBackPressed();
    }

    private void go(Runnable next) {
        stopGuided();
        if (current != null) backStack.push(current);
        current = next;
        next.run();
    }

    private void stopGuided() {
        guidedActive = false;
        stopTick();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void stopTick() { if (tick != null) handler.removeCallbacks(tick); }

    // ---------- UI helpers ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private LinearLayout page() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        return root;
    }

    private void setPage(LinearLayout root) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        setContentView(sv);
    }

    private TextView text(LinearLayout parent, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.18f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        parent.addView(t, lp);
        return t;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp((int) radiusDp));
        return d;
    }

    private Button button(LinearLayout parent, String label, int color, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label); b.setTextSize(18); b.setTextColor(Color.WHITE);
        b.setAllCaps(false); b.setBackground(rounded(color, 14));
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        parent.addView(b, lp);
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(CARD, 16));
        c.setPadding(dp(16), dp(14), dp(16), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(14);
        parent.addView(c, lp);
        return c;
    }

    private void header(LinearLayout root, String title, String subtitle) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setBackground(rounded(TEAL, 18));
        h.setPadding(dp(18), dp(18), dp(18), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(16);
        root.addView(h, lp);
        TextView t = text(h, title, 30, Color.WHITE, true);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        if (subtitle != null) {
            TextView s = text(h, subtitle, 17, Color.rgb(190, 235, 215), false);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
        }
    }

    private FigureView figure(LinearLayout parent, Pose[] poses, int heightDp) {
        FigureView f = new FigureView(this);
        f.setPoses(poses);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(heightDp));
        lp.bottomMargin = dp(10);
        parent.addView(f, lp);
        return f;
    }

    /** Play/Pause + Slow/Normal controls wired to a figure. */
    private void figureControls(LinearLayout parent, FigureView f) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        parent.addView(row, lp);
        Button play = smallButton(row, "❚❚  Pause");
        play.setOnClickListener(v -> {
            f.setPlaying(!f.isPlaying());
            play.setText(f.isPlaying() ? "❚❚  Pause" : "▶  Play");
        });
        Button speed = smallButton(row, "Speed: Slow");
        speed.setOnClickListener(v -> {
            f.setSlow(!f.isSlow());
            speed.setText(f.isSlow() ? "Speed: Slow" : "Speed: Normal");
        });
    }

    private Button smallButton(LinearLayout row, String label) {
        Button b = new Button(this);
        b.setText(label); b.setTextSize(16); b.setTextColor(Color.WHITE); b.setAllCaps(false);
        b.setBackground(rounded(TEAL_DARK, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(b, lp);
        return b;
    }

    // ---------- Screens ----------
    private void showHome() {
        LinearLayout root = page();
        header(root, "Tai Chi Fundamentals",
                "Slow movement, steady breath, rooted balance.\nLearn the principles, stances and a beginner form — fully offline.");
        figure(root, new Pose[]{Data.WUJI, Data.COMM_UP, Data.WAVE_L, Data.WAVE_C, Data.WAVE_R, Data.WAVE_C}, 300);
        button(root, "Learn the Fundamentals", TEAL_DARK, v -> go(this::showLearn));
        button(root, "Stances", JADE, v -> go(this::showStances));
        button(root, "Movements", JADE, v -> go(this::showMovements));
        button(root, "Guided Practice (Beginner Form)", TEAL, v -> go(() -> showGuided(0)));
        button(root, "Help", MUTED, v -> go(this::showHelp));
        TextView note = text(root, "No account, no internet, no permissions. Just you and the practice.",
                15, MUTED, false);
        note.setGravity(Gravity.CENTER_HORIZONTAL);
        setPage(root);
    }

    private void showLearn() {
        LinearLayout root = page();
        header(root, "Learn the Fundamentals", "The principles behind every movement");
        LinearLayout demo = card(root);
        text(demo, "Breathing & weight shifting", 20, TEAL_DARK, true);
        text(demo, "Watch the figure sink, shift its weight from leg to leg, and breathe. "
                + "The soft circle grows as you inhale and settles as you exhale. Try following along standing up.", 17, TEXT, false);
        FigureView f = figure(demo, new Pose[]{Data.WUJI, Data.SINK, Data.SWAY_L, Data.SINK, Data.SWAY_R, Data.SINK}, 320);
        figureControls(demo, f);

        String[][] principles = {
            {"Relaxation (Song)", "Song means to loosen and let go — not to collapse. Drop the shoulders, soften the elbows and knees, unclench the jaw and hands. Strength in tai chi comes from structure and the legs, not from tensing the arms. If you feel effort in your shoulders, you are probably muscling the movement."},
            {"Rooting and sinking", "Feel your weight pour down through the legs into the soles of the feet, as if roots grow into the floor. Sink by bending the knees slightly and letting the hips settle. A rooted person is hard to push over and moves with calm power."},
            {"Waist-led movement", "The waist is the commander: turns begin in the waist and hips, and the arms simply follow. When you reach or push, let the whole body take part instead of moving the arm on its own."},
            {"Continuous flow", "Movements link together without stopping, like a river or silk being drawn from a cocoon — steady, even, never jerking or rushing. The end of one movement is already the beginning of the next."},
            {"Breathing", "Breathe slowly and naturally through the nose, letting the lower belly expand on the inhale. Generally: inhale as you gather or raise, exhale as you extend, press or sink. Never force or hold the breath."},
            {"Empty and full", "At any moment one leg is 'full' (carrying the weight) and the other is 'empty' (light and free to move). Always empty a foot fully before stepping with it. Clear empty/full distinction is the secret of smooth, balanced stepping."},
        };
        for (String[] p : principles) {
            LinearLayout c = card(root);
            text(c, p[0], 20, TEAL_DARK, true);
            text(c, p[1], 17, TEXT, false);
        }
        LinearLayout posture = card(root);
        text(posture, "Posture basics", 20, TEAL_DARK, true);
        text(posture, "• Crown of the head floats up, chin slightly tucked — imagine a string gently lifting you.\n"
                + "• Spine long and upright; tailbone tucked very slightly, chest relaxed (not puffed out).\n"
                + "• Shoulders down, elbows dropped and slightly bent, wrists soft, fingers gently extended.\n"
                + "• Hips level, knees bent a little and tracking over the toes, never locked.\n"
                + "• Feet rooted: weight spread through the whole sole, toes relaxed, not gripping.\n"
                + "• Gaze soft and forward. Move slowly enough that you could stop, balanced, at any moment.", 17, TEXT, false);
        button(root, "Next: Stances", JADE, v -> go(this::showStances));
        setPage(root);
    }

    private void showStances() {
        LinearLayout root = page();
        header(root, "Stances", "The foundations every movement stands on");
        Item[] stances = Data.stances();
        for (int i = 0; i < stances.length; i++) {
            final int idx = i;
            Button b = button(root, stances[i].name + "\n" + stances[i].focus, TEAL_DARK,
                    v -> go(() -> showDetail(Data.stances()[idx], false)));
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        }
        setPage(root);
    }

    private void showMovements() {
        LinearLayout root = page();
        header(root, "Movements", "Ten beginner movements — tap one for its animated demo and steps");
        Item[] moves = Data.movements();
        for (int i = 0; i < moves.length; i++) {
            final int idx = i;
            boolean done = prefs.getBoolean("practiced_" + moves[i].name, false);
            Button b = button(root, (done ? "✓ " : "") + (i + 1) + ". " + moves[i].name + "\n" + moves[i].focus,
                    done ? JADE : TEAL_DARK, v -> go(() -> showDetail(Data.movements()[idx], true)));
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        }
        setPage(root);
    }

    private void showDetail(Item item, boolean isMovement) {
        LinearLayout root = page();
        header(root, item.name, item.focus);
        LinearLayout demo = card(root);
        text(demo, item.cue, 18, TEAL_DARK, true);
        FigureView f = figure(demo, item.poses, 360);
        figureControls(demo, f);
        text(demo, "Animated demo loops slowly. Follow the inhale / exhale cue in the corner.", 15, MUTED, false);

        LinearLayout steps = card(root);
        text(steps, "Step by step", 20, TEAL_DARK, true);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < item.steps.length; i++)
            sb.append(i + 1).append(". ").append(item.steps[i]).append("\n\n");
        text(steps, sb.toString().trim(), 17, TEXT, false);

        LinearLayout cues = card(root);
        text(cues, "Weight", 18, TEAL_DARK, true);
        text(cues, item.weight, 17, TEXT, false);
        text(cues, "Breath & weight-shift cues", 18, TEAL_DARK, true);
        text(cues, item.breath, 17, TEXT, false);
        text(cues, "Common mistakes", 18, TEAL_DARK, true);
        text(cues, item.mistakes, 17, TEXT, false);
        text(cues, "Practice tip", 18, TEAL_DARK, true);
        text(cues, item.tip, 17, TEXT, false);

        if (isMovement) {
            boolean done = prefs.getBoolean("practiced_" + item.name, false);
            Button mark = button(root, done ? "✓ Practiced — tap to unmark" : "Mark as practiced",
                    done ? JADE_LIGHT : JADE, null);
            mark.setOnClickListener(v -> {
                boolean now = !prefs.getBoolean("practiced_" + item.name, false);
                prefs.edit().putBoolean("practiced_" + item.name, now).apply();
                mark.setText(now ? "✓ Practiced — tap to unmark" : "Mark as practiced");
                mark.setBackground(rounded(now ? JADE_LIGHT : JADE, 14));
                Toast.makeText(this, now ? "Nice work — marked as practiced." : "Unmarked.",
                        Toast.LENGTH_SHORT).show();
            });
        }
        setPage(root);
    }

    // ---------- Guided practice ----------
    private void showGuided(int index) {
        Item[] moves = Data.movements();
        if (index >= moves.length) { showGuidedDone(); return; }
        guidedIndex = index;
        guidedRemaining = GUIDED_SECONDS;
        guidedPaused = false;
        guidedActive = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Item item = moves[index];

        LinearLayout root = page();
        header(root, "Guided Practice", "Beginner form — move slowly, breathe, follow the figure");
        text(root, String.format(Locale.US, "Movement %d of %d", index + 1, moves.length), 17, MUTED, true);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(moves.length); bar.setProgress(index + 1);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(14));
        blp.bottomMargin = dp(14);
        root.addView(bar, blp);

        LinearLayout demo = card(root);
        text(demo, item.name, 24, TEAL_DARK, true);
        text(demo, item.cue, 17, TEXT, false);
        FigureView f = figure(demo, item.poses, 340);
        TextView countdown = text(demo, "", 20, TEAL, true);
        countdown.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(row, new LinearLayout.LayoutParams(-1, -2));
        Button prev = smallButton(row, "◀ Previous");
        Button pause = smallButton(row, "❚❚ Pause");
        Button next = smallButton(row, "Next ▶");
        prev.setEnabled(index > 0);
        prev.setAlpha(index > 0 ? 1f : 0.45f);
        prev.setOnClickListener(v -> { stopTick(); showGuided(guidedIndex - 1); });
        next.setOnClickListener(v -> { stopTick(); showGuided(guidedIndex + 1); });
        guidedPauseBtn = pause;
        guidedCountdown = countdown;
        pause.setOnClickListener(v -> {
            guidedPaused = !guidedPaused;
            f.setPlaying(!guidedPaused);
            pause.setText(guidedPaused ? "▶ Resume" : "❚❚ Pause");
            if (guidedPaused) stopTick(); else startTick(countdown);
        });
        text(root, "About " + GUIDED_SECONDS + " seconds per movement. The screen stays on during practice. "
                + "Use Previous / Next any time, or pause and rest.", 15, MUTED, false);
        setPage(root);

        countdown.setText(guidedRemaining + " seconds");
        startTick(countdown);
    }

    private void startTick(TextView countdown) {
        stopTick();
        tick = new Runnable() {
            @Override public void run() {
                if (!guidedPaused) {
                    guidedRemaining--;
                    if (guidedRemaining <= 0) { showGuided(guidedIndex + 1); return; }
                }
                countdown.setText(guidedPaused ? "Paused — " + guidedRemaining + "s left"
                        : guidedRemaining + " seconds");
                handler.postDelayed(this, 1000);
            }
        };
        handler.postDelayed(tick, 1000);
    }

    private void showGuidedDone() {
        stopGuided();
        LinearLayout root = page();
        header(root, "Practice complete", "Well done. Stand quietly for a few breaths.");
        figure(root, new Pose[]{Data.CLOSE_CROSS, Data.COMM_UP, Data.CLOSE_DOWN, Data.WUJI}, 320);
        LinearLayout c = card(root);
        text(c, "You moved through the full beginner form: Commencing Form, Parting the Wild Horse's Mane, "
                + "White Crane Spreads Wings, Brush Knee and Push, Playing the Pipa, Repulse Monkey, "
                + "Grasp the Bird's Tail, Wave Hands Like Clouds, Golden Rooster Stands on One Leg, and Closing Form.", 17, TEXT, false);
        text(c, "Notice your breathing, balance and mood. A few slow minutes most days beats one long session once in a while.", 17, TEXT, false);
        button(root, "Practice again", JADE, v -> showGuided(0));
        button(root, "Back to home", TEAL_DARK, v -> { backStack.clear(); current = this::showHome; showHome(); });
        setPage(root);
    }

    private void showHelp() {
        LinearLayout root = page();
        header(root, "Help", "Tai Chi Fundamentals — version 1.0");
        LinearLayout c = card(root);
        text(c, "How to use this app", 20, TEAL_DARK, true);
        text(c, "• Learn the Fundamentals explains the core principles, with a breathing and weight-shift demo.\n"
                + "• Stances teaches Wuji, Horse, Bow and Empty stance — the foundations.\n"
                + "• Movements lists ten beginner movements. Each has a looping animated demo (Play/Pause and Slow/Normal speed), step-by-step instructions, breath and weight cues, common mistakes and a practice tip. Mark movements as practiced to track your progress with a ✓.\n"
                + "• Guided Practice leads you through the full beginner form in order, about " + GUIDED_SECONDS
                + " seconds per movement, with Pause/Resume, Previous and Next. The screen stays on while you practise.\n"
                + "• Everything works offline. The app asks for no permissions and collects no data.", 17, TEXT, false);
        text(c, "Donationware", 20, TEAL_DARK, true);
        text(c, "This app is donationware: free to use. If it helps you and you'd like to support it, "
                + "donations are welcome. Get in touch at hutch2k@gmail.com", 17, TEXT, false);
        text(c, "Safety", 20, TEAL_DARK, true);
        text(c, "This app offers general educational information about tai chi, not medical advice. "
                + "Listen to your body: move within a comfortable range, use a wall or chair for balance work, "
                + "and stop if anything hurts. If you have an injury, balance problems, or a health condition, "
                + "please consult a qualified professional before starting.", 17, TEXT, false);
        button(root, "✉  Email hutch2k@gmail.com", JADE, v -> {
            Intent intent = new Intent(Intent.ACTION_SENDTO,
                    Uri.parse("mailto:hutch2k@gmail.com"));
            intent.putExtra(Intent.EXTRA_SUBJECT, "Tai Chi Fundamentals — help / donation");
            try { startActivity(intent); }
            catch (Exception e) {
                Toast.makeText(this, "No mail app found. You can write to hutch2k@gmail.com",
                        Toast.LENGTH_LONG).show();
            }
        });
        text(root, "Tai Chi Fundamentals, version 1.0", 15, MUTED, false);
        setPage(root);
    }
}
