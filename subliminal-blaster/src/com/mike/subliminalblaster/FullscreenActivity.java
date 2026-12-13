package com.mike.subliminalblaster;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Random;

/** In-app fullscreen flashing — no overlay permission needed. */
public class FullscreenActivity extends Activity implements FlashEngine.Listener {
    private FlashEngine engine;
    private Prefs.Settings settings;
    private TextView flashText;
    private TextView statusText;
    private Button pauseBtn;
    private final Random random = new Random();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        settings = Prefs.loadSettings(this);
        List<String> texts = Prefs.enabledTexts(this);
        if (texts.isEmpty()) {
            Toast.makeText(this, "No affirmations are enabled.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#120626"));

        flashText = new TextView(this);
        flashText.setTextSize(settings.textSizeSp);
        flashText.setTextColor(Prefs.COLOR_VALUES[settings.colorIndex]);
        flashText.setAlpha(settings.opacity / 100f);
        flashText.setGravity(Gravity.CENTER);
        flashText.setPadding(dp(18), dp(10), dp(18), dp(10));
        if (settings.pill) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(170, 45, 20, 80));
            bg.setCornerRadius(dp(24));
            flashText.setBackground(bg);
        }
        flashText.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.CENTER;
        root.addView(flashText, flp);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#B39DDB"));
        statusText.setTextSize(14);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        slp.topMargin = dp(24);
        root.addView(statusText, slp);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        pauseBtn = new Button(this);
        pauseBtn.setText("Pause");
        pauseBtn.setTextColor(Color.parseColor("#FFF3E0"));
        pauseBtn.setBackgroundColor(Color.parseColor("#3A2160"));
        pauseBtn.setOnClickListener(v -> {
            if (engine == null) return;
            if (engine.isPaused()) { engine.resume(); pauseBtn.setText("Pause"); }
            else { engine.pause(); pauseBtn.setText("Resume"); }
        });
        Button exitBtn = new Button(this);
        exitBtn.setText("Exit");
        exitBtn.setTextColor(Color.parseColor("#FFF3E0"));
        exitBtn.setBackgroundColor(Color.parseColor("#3A2160"));
        exitBtn.setOnClickListener(v -> finish());
        controls.addView(pauseBtn);
        controls.addView(exitBtn);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        clp.bottomMargin = dp(28);
        root.addView(controls, clp);

        setContentView(root);
        engine = new FlashEngine(settings, texts, this);
        engine.start();
    }

    @Override protected void onDestroy() {
        if (engine != null) engine.stop();
        super.onDestroy();
    }

    @Override public void show(String text) {
        flashText.setText(text);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) flashText.getLayoutParams();
        switch (settings.position) {
            case Prefs.POS_TOP:
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.topMargin = dp(90); lp.bottomMargin = 0; lp.leftMargin = 0;
                break;
            case Prefs.POS_BOTTOM:
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.bottomMargin = dp(110); lp.topMargin = 0; lp.leftMargin = 0;
                break;
            case Prefs.POS_RANDOM: {
                lp.gravity = Gravity.TOP | Gravity.START;
                int w = getResources().getDisplayMetrics().widthPixels;
                int h = getResources().getDisplayMetrics().heightPixels;
                lp.leftMargin = random.nextInt(Math.max(1, w / 3));
                lp.topMargin = dp(70) + random.nextInt(Math.max(1, h / 2));
                lp.bottomMargin = 0;
                break;
            }
            default:
                lp.gravity = Gravity.CENTER;
                lp.topMargin = 0; lp.bottomMargin = 0; lp.leftMargin = 0;
        }
        flashText.setLayoutParams(lp);
        flashText.setVisibility(View.VISIBLE);
    }

    @Override public void hide() { flashText.setVisibility(View.INVISIBLE); }

    @Override public void tick(long remainingMs, int flashes) {
        statusText.setText(FlashEngine.formatRemaining(remainingMs) + "  •  " + flashes + " flashed");
    }

    @Override public void finished(int totalFlashes) {
        if (settings.vibrateOnFinish) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        v.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE));
                    } else v.vibrate(400);
                }
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "Session complete — " + totalFlashes + " affirmations flashed.",
                Toast.LENGTH_LONG).show();
        finish();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
