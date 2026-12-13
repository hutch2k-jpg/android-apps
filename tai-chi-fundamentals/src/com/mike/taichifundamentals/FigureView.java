package com.mike.taichifundamentals;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Animated articulated figure. A pose is 16 joints in normalized space
 * (x,y in 0..1, y down, ground at y=0.92):
 * 0 head, 1 neck, 2 shoulderL, 3 elbowL, 4 wristL,
 * 5 shoulderR, 6 elbowR, 7 wristR, 8 hipL, 9 kneeL, 10 ankleL,
 * 11 hipR, 12 kneeR, 13 ankleR, 14 pelvis, 15 chest.
 * Key poses are interpolated with cosine easing and loop continuously,
 * so the motion flows slowly like tai chi rather than snapping.
 */
class Pose {
    final float[][] j = new float[16][2];
    Pose() {}
    Pose(float... v) {
        for (int i = 0; i < 16; i++) { j[i][0] = v[i * 2]; j[i][1] = v[i * 2 + 1]; }
    }
}

public class FigureView extends View {
    private Pose[] poses = new Pose[0];
    private boolean playing = true;
    private boolean slow = true;
    private long startMs = SystemClock.uptimeMillis();
    private float pausedPhase = 0f; // in segments

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint limb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint torso = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint skin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint breath = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FigureView(Context c) {
        super(c);
        limb.setStyle(Paint.Style.STROKE); limb.setStrokeCap(Paint.Cap.ROUND); limb.setStrokeJoin(Paint.Join.ROUND);
        torso.setStyle(Paint.Style.STROKE); torso.setStrokeCap(Paint.Cap.ROUND);
        skin.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND);
        text.setColor(Color.argb(220, 220, 245, 235)); text.setTextAlign(Paint.Align.LEFT);
        breath.setStyle(Paint.Style.FILL);
        setContentDescription("Animated tai chi figure demonstration");
    }

    public void setPoses(Pose[] p) { poses = p; startMs = SystemClock.uptimeMillis(); pausedPhase = 0f; invalidate(); }
    public boolean isPlaying() { return playing; }
    public boolean isSlow() { return slow; }

    public void setPlaying(boolean play) {
        if (play == playing) return;
        if (play) { startMs = SystemClock.uptimeMillis() - (long) (pausedPhase * segmentMs()); }
        else { pausedPhase = currentPhase(); }
        playing = play; invalidate();
    }

    public void setSlow(boolean s) {
        if (s == slow) return;
        float phase = currentPhase();
        slow = s;
        startMs = SystemClock.uptimeMillis() - (long) (phase * segmentMs());
        pausedPhase = phase;
        invalidate();
    }

    private long segmentMs() { return slow ? 4200L : 2400L; }

    private float currentPhase() {
        if (poses.length == 0) return 0f;
        if (!playing) return pausedPhase;
        float p = (SystemClock.uptimeMillis() - startMs) / (float) segmentMs();
        return p % poses.length;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0 || poses.length == 0) return;

        bg.setShader(new LinearGradient(0, 0, 0, h,
                Color.rgb(0, 67, 83), Color.rgb(14, 77, 74), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(0, 0, w, h), w * 0.05f, w * 0.05f, bg);
        bg.setShader(null);

        // Faint decorative circles (yin-yang suggestion) behind the figure.
        breath.setColor(Color.argb(28, 160, 230, 200));
        canvas.drawCircle(w * 0.72f, h * 0.26f, w * 0.20f, breath);
        breath.setColor(Color.argb(20, 160, 230, 200));
        canvas.drawCircle(w * 0.28f, h * 0.72f, w * 0.16f, breath);

        float phase = currentPhase();
        int seg = ((int) phase) % poses.length;
        float t = phase - (int) phase;
        float e = (1f - (float) Math.cos(Math.PI * t)) / 2f; // smooth in/out
        Pose a = poses[seg], b = poses[(seg + 1) % poses.length];
        float[][] j = new float[16][2];
        for (int i = 0; i < 16; i++) {
            j[i][0] = (a.j[i][0] + (b.j[i][0] - a.j[i][0]) * e) * w;
            j[i][1] = (a.j[i][1] + (b.j[i][1] - a.j[i][1]) * e) * h;
        }

        // Breathing cue: a soft circle behind the chest that expands and
        // settles over each two-segment breath, plus an inhale/exhale label.
        double breathCycle = (phase % 2.0) / 2.0;               // 0..1
        double breathAmt = 0.5 - 0.5 * Math.cos(breathCycle * 2 * Math.PI);
        breath.setColor(Color.argb(46, 140, 230, 190));
        float br = w * (0.13f + 0.055f * (float) breathAmt);
        canvas.drawCircle(j[15][0], j[15][1], br, breath);
        text.setTextSize(w * 0.045f);
        canvas.drawText(breathCycle < 0.5 ? "inhale" : "exhale", w * 0.05f, h * 0.09f, text);

        // Ground line and shifting shadow (shows the weight moving).
        line.setColor(Color.argb(170, 190, 235, 215)); line.setStrokeWidth(w * 0.008f);
        canvas.drawLine(w * 0.08f, h * 0.92f, w * 0.92f, h * 0.92f, line);
        breath.setColor(Color.argb(70, 0, 30, 30));
        canvas.drawOval(new RectF(j[14][0] - w * 0.17f, h * 0.905f, j[14][0] + w * 0.17f, h * 0.935f), breath);

        float limbW = w * 0.052f;
        // Legs (deep teal trousers)
        limb.setColor(Color.rgb(23, 79, 74)); limb.setStrokeWidth(limbW);
        seg(canvas, j, 8, 9); seg(canvas, j, 9, 10);
        seg(canvas, j, 11, 12); seg(canvas, j, 12, 13);
        // Feet
        limb.setColor(Color.rgb(16, 56, 54)); limb.setStrokeWidth(w * 0.030f);
        canvas.drawLine(j[10][0], j[10][1], j[10][0] - w * 0.045f, j[10][1] + h * 0.006f, limb);
        canvas.drawLine(j[13][0], j[13][1], j[13][0] + w * 0.045f, j[13][1] + h * 0.006f, limb);
        // Torso (jade top)
        torso.setColor(Color.rgb(42, 157, 143)); torso.setStrokeWidth(w * 0.105f);
        canvas.drawLine(j[1][0], j[1][1] + h * 0.02f, j[14][0], j[14][1], torso);
        // Sash
        torso.setColor(Color.rgb(116, 179, 101)); torso.setStrokeWidth(w * 0.028f);
        canvas.drawLine(j[8][0], j[8][1] - h * 0.015f, j[11][0], j[11][1] - h * 0.015f, torso);
        // Arms (jade sleeves, skin hands)
        limb.setColor(Color.rgb(42, 157, 143)); limb.setStrokeWidth(limbW * 0.88f);
        seg(canvas, j, 2, 3); seg(canvas, j, 5, 6);
        limb.setColor(Color.rgb(242, 201, 160)); limb.setStrokeWidth(limbW * 0.62f);
        seg(canvas, j, 3, 4); seg(canvas, j, 6, 7);
        skin.setColor(Color.rgb(242, 201, 160));
        canvas.drawCircle(j[4][0], j[4][1], w * 0.030f, skin);
        canvas.drawCircle(j[7][0], j[7][1], w * 0.030f, skin);
        // Head with hair bun
        canvas.drawCircle(j[0][0], j[0][1], w * 0.062f, skin);
        skin.setColor(Color.rgb(38, 48, 48));
        canvas.drawArc(new RectF(j[0][0] - w * 0.062f, j[0][1] - w * 0.062f,
                j[0][0] + w * 0.062f, j[0][1] + w * 0.062f), 180, 180, true, skin);
        canvas.drawCircle(j[0][0], j[0][1] - w * 0.070f, w * 0.026f, skin);

        if (playing) postInvalidateDelayed(33);
    }

    private void seg(Canvas c, float[][] j, int a, int b) {
        c.drawLine(j[a][0], j[a][1], j[b][0], j[b][1], limb);
    }
}
