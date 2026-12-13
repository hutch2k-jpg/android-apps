package com.mike.yogafundamentals;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

/**
 * Animated stick-figure demo: smoothly interpolates joint positions between
 * a pose's keyframes with easing, over a mat, with a soft "sun" breathing
 * circle and an inhale/exhale label synced to the motion.
 */
public class PoseView extends View {
    private Pose pose;
    private boolean playing = true;
    private float speed = 1f; // 0.5 slow, 1 normal
    private float phase = 0f; // 0..1 through the cycle
    private long lastTick = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!playing || pose == null) return;
            long now = SystemClock.uptimeMillis();
            if (lastTick > 0) {
                float dt = (now - lastTick) / 1000f;
                phase += dt * speed / pose.cycleSeconds;
                if (phase >= 1f) phase -= 1f;
            }
            lastTick = now;
            invalidate();
            handler.postDelayed(this, 16);
        }
    };

    private final Paint limb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint farLimb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint torso = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint matPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sunPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint jointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PoseView(Context ctx) {
        super(ctx);
        limb.setColor(Color.rgb(0x8C, 0x4A, 0x32));
        limb.setStrokeCap(Paint.Cap.ROUND);
        farLimb.setColor(Color.argb(110, 0x8C, 0x4A, 0x32));
        farLimb.setStrokeCap(Paint.Cap.ROUND);
        torso.setColor(Color.rgb(0xC6, 0x5D, 0x3B));
        torso.setStrokeCap(Paint.Cap.ROUND);
        headPaint.setColor(Color.rgb(0xFF, 0xE8, 0xC8));
        headPaint.setStyle(Paint.Style.FILL);
        matPaint.setColor(Color.rgb(0xE8, 0xC9, 0xA8));
        sunPaint.setColor(Color.argb(70, 0xD1, 0x64, 0x3E));
        textPaint.setColor(Color.rgb(0x7A, 0x3B, 0x2E));
        textPaint.setFakeBoldText(true);
        jointPaint.setColor(Color.rgb(0x7A, 0x3B, 0x2E));
        setBackgroundColor(Color.rgb(0xFF, 0xF3, 0xE2));
    }

    public void setPose(Pose p) {
        pose = p; phase = 0f; lastTick = 0;
        restart();
        invalidate();
    }

    public void setPlaying(boolean play) {
        playing = play;
        if (play) restart(); else handler.removeCallbacks(ticker);
        invalidate();
    }
    public boolean isPlaying() { return playing; }
    public void setSpeed(float s) { speed = s; }
    public float getSpeed() { return speed; }

    private void restart() {
        handler.removeCallbacks(ticker);
        lastTick = 0;
        if (playing && pose != null) handler.post(ticker);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); restart(); }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    private static float ease(float t) { return t * t * (3f - 2f * t); } // smoothstep

    /** Current joint positions after easing between keyframes. */
    private float[][] currentJoints() {
        float[][][] fr = pose.frames;
        int n = fr.length;
        float pos;
        if (pose.pingPong) {
            // 0 -> n-1 -> 0 over one cycle
            float tri = phase < 0.5f ? phase * 2f : (1f - phase) * 2f;
            pos = tri * (n - 1);
        } else {
            pos = phase * n; // loop round, last frame wraps to first
        }
        int a = (int) Math.floor(pos) % n;
        int b = (a + 1) % n;
        float t = ease(pos - (float) Math.floor(pos));
        float[][] out = new float[14][2];
        for (int j = 0; j < 14; j++) {
            out[j][0] = fr[a][j][0] + (fr[b][j][0] - fr[a][j][0]) * t;
            out[j][1] = fr[a][j][1] + (fr[b][j][1] - fr[a][j][1]) * t;
        }
        return out;
    }

    /** Breathing amount 0..1 and whether inhaling, synced to cycle phase. */
    private float breathAmount() {
        return 0.5f - 0.5f * (float) Math.cos(phase * 2f * Math.PI);
    }
    private boolean inhaling() { return phase < 0.5f; }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0 || pose == null) return;
        float unit = Math.min(w, h);
        // Keep the figure inside a centred square-ish stage.
        float stage = unit * 0.96f;
        float ox = (w - stage) / 2f;
        float oy = (h - stage) / 2f;
        float groundY = oy + 0.90f * stage;

        // Breathing sun behind the figure.
        float breath = breathAmount();
        float sunR = stage * (0.20f + 0.07f * breath);
        sunPaint.setAlpha(45 + (int) (55 * breath));
        c.drawCircle(ox + stage * 0.5f, oy + stage * 0.42f, sunR, sunPaint);
        sunPaint.setAlpha(30 + (int) (35 * breath));
        c.drawCircle(ox + stage * 0.5f, oy + stage * 0.42f, sunR * 1.35f, sunPaint);

        // Mat + ground line.
        RectF mat = new RectF(ox + stage * 0.06f, groundY,
                ox + stage * 0.94f, groundY + stage * 0.035f);
        c.drawRoundRect(mat, stage * 0.018f, stage * 0.018f, matPaint);

        float[][] j = currentJoints();
        float[][] px = new float[14][2];
        for (int i = 0; i < 14; i++) {
            px[i][0] = ox + j[i][0] * stage;
            px[i][1] = oy + j[i][1] * stage;
        }
        float limbW = stage * 0.042f;
        limb.setStrokeWidth(limbW);
        farLimb.setStrokeWidth(limbW * 0.85f);
        torso.setStrokeWidth(stage * 0.075f);

        // Front-view poses (shoulders well separated) draw both sides full
        // strength; side-view poses draw the far side paler for depth.
        boolean frontView = Math.abs(pose.frames[0][2][0] - pose.frames[0][3][0]) > 0.08f;
        farLimb.setColor(frontView ? limb.getColor()
                : Color.argb(110, 0x8C, 0x4A, 0x32));
        // Far-side limbs first (right side = index 3,5,7 / 9,11,13).
        seg(c, px, 3, 5, farLimb); seg(c, px, 5, 7, farLimb);
        seg(c, px, 9, 11, farLimb); seg(c, px, 11, 13, farLimb);
        // Torso: neck to midpoint of hips, plus shoulder and hip bars.
        float hipMidX = (px[8][0] + px[9][0]) / 2f;
        float hipMidY = (px[8][1] + px[9][1]) / 2f;
        c.drawLine(px[1][0], px[1][1], hipMidX, hipMidY, torso);
        limb.setStrokeWidth(limbW * 0.9f);
        seg(c, px, 2, 3, limb);
        seg(c, px, 8, 9, limb);
        limb.setStrokeWidth(limbW);
        // Near-side limbs.
        seg(c, px, 2, 4, limb); seg(c, px, 4, 6, limb);
        seg(c, px, 8, 10, limb); seg(c, px, 10, 12, limb);
        // Neck + head.
        seg(c, px, 1, 0, limb);
        float headR = stage * 0.062f;
        c.drawCircle(px[0][0], px[0][1], headR, headPaint);
        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(stage * 0.012f);
        outline.setColor(Color.rgb(0x8C, 0x4A, 0x32));
        c.drawCircle(px[0][0], px[0][1], headR, outline);
        // Hands, feet, joints.
        for (int i : new int[]{6, 7, 12, 13})
            c.drawCircle(px[i][0], px[i][1], limbW * 0.55f, jointPaint);
        for (int i : new int[]{4, 5, 10, 11})
            c.drawCircle(px[i][0], px[i][1], limbW * 0.38f, jointPaint);

        // Breath label.
        textPaint.setTextSize(stage * 0.055f);
        String label = playing ? (inhaling() ? "Inhale…" : "Exhale…") : "Paused";
        c.drawText(label, ox + stage * 0.05f, oy + stage * 0.09f, textPaint);
    }

    private void seg(Canvas c, float[][] px, int a, int b, Paint p) {
        c.drawLine(px[a][0], px[a][1], px[b][0], px[b][1], p);
    }
}
