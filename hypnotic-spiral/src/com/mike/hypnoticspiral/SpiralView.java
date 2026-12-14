package com.mike.hypnoticspiral;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Fullscreen hypnotic spiral. The spiral itself is pre-rendered to an
 * offscreen bitmap whenever its shape/colors change; each animation frame
 * only rotates that bitmap, so motion stays smooth (60fps target) even on
 * large screens.
 */
public class SpiralView extends View {

    public static final int STYLE_CLASSIC = 0;   // Archimedean
    public static final int STYLE_VORTEX = 1;    // Logarithmic
    public static final int STYLE_DOUBLE = 2;    // Two arms
    public static final int STYLE_MULTI = 3;     // Adjustable arms

    // Settings (set from MainActivity)
    public int style = STYLE_CLASSIC;
    public int arms = 4;
    public float turns = 6f;
    public float thickness = 0.55f;      // 0.15 .. 1.0 of arm spacing
    public int fgColor = Color.WHITE;
    public int bgColor = Color.BLACK;
    public boolean rainbow = false;
    public boolean centerGlow = true;
    public String centerText = "";
    public float centerTextSizeSp = 22f;
    public float fade = 1f;              // timer fade-out 0..1

    private Bitmap spiralBitmap;
    private boolean bitmapDirty = true;
    private float angleDeg = 0f;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SpiralView(Context context) {
        super(context);
        setBackgroundColor(Color.BLACK);
    }

    public void markDirty() { bitmapDirty = true; invalidate(); }

    public void setAngle(float deg) {
        angleDeg = deg % 360f;
        invalidate();
    }

    public float getAngle() { return angleDeg; }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        bitmapDirty = true;
    }

    private int armCount() {
        if (style == STYLE_DOUBLE) return 2;
        if (style == STYLE_MULTI) return Math.max(1, Math.min(8, arms));
        return 1;
    }

    private void rebuildBitmap(int w, int h) {
        int diag = (int) Math.ceil(Math.hypot(w, h)) + 8;
        // Cap bitmap size for memory on huge screens; rotation upscales smoothly.
        int size = Math.min(diag, 2200);
        if (spiralBitmap != null) spiralBitmap.recycle();
        spiralBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(spiralBitmap);
        float cx = size / 2f, cy = size / 2f;
        float maxR = size / 2f;

        int nArms = armCount();
        // Radial spacing between successive turns of one arm.
        float spacing = maxR / Math.max(1.5f, turns);
        float strokeW = Math.max(2f, spacing * thickness / Math.max(1, nArms * 0.72f));

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(strokeW);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        int steps = 2600;
        double maxTheta = turns * 2.0 * Math.PI;
        for (int arm = 0; arm < nArms; arm++) {
            double offset = arm * 2.0 * Math.PI / nArms;
            if (rainbow) {
                // Draw in colored segments along the path.
                int seg = 90;
                for (int s = 0; s < seg; s++) {
                    Path path = new Path();
                    int i0 = s * steps / seg, i1 = (s + 1) * steps / seg;
                    for (int i = i0; i <= i1; i++) {
                        double t = (double) i / steps;
                        double theta = t * maxTheta;
                        double r = radius(t, maxR, maxTheta);
                        float x = cx + (float) (r * Math.cos(theta + offset));
                        float y = cy + (float) (r * Math.sin(theta + offset));
                        if (i == i0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    float hue = (s * 360f / seg + arm * 40f) % 360f;
                    p.setColor(Color.HSVToColor(new float[]{hue, 0.85f, 1f}));
                    c.drawPath(path, p);
                }
            } else {
                Path path = new Path();
                for (int i = 0; i <= steps; i++) {
                    double t = (double) i / steps;
                    double theta = t * maxTheta;
                    double r = radius(t, maxR, maxTheta);
                    float x = cx + (float) (r * Math.cos(theta + offset));
                    float y = cy + (float) (r * Math.sin(theta + offset));
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                p.setColor(fgColor);
                c.drawPath(path, p);
            }
        }
        bitmapDirty = false;
    }

    private double radius(double t, float maxR, double maxTheta) {
        if (style == STYLE_VORTEX) {
            // Logarithmic spiral: tight center, rapidly expanding edge.
            double b = Math.log(maxR / 2.0) / maxTheta;
            return 2.0 * Math.exp(b * t * maxTheta);
        }
        // Archimedean: even spacing.
        return t * maxR;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (bitmapDirty || spiralBitmap == null) rebuildBitmap(w, h);

        canvas.drawColor(bgColor);
        float cx = w / 2f, cy = h / 2f;
        float diag = (float) Math.hypot(w, h);
        int bs = spiralBitmap.getWidth();
        float scale = diag / bs;

        bitmapPaint.setAlpha((int) (255 * fade));
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angleDeg);
        canvas.scale(scale, scale);
        canvas.drawBitmap(spiralBitmap, -bs / 2f, -bs / 2f, bitmapPaint);
        canvas.restore();

        float minDim = Math.min(w, h);
        if (centerGlow) {
            float gr = minDim * 0.16f;
            int glowColor = rainbow ? 0xFFB388FF : fgColor;
            glowPaint.setShader(new RadialGradient(cx, cy, gr,
                    withAlpha(glowColor, (int) (170 * fade)),
                    withAlpha(glowColor, 0), Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, gr, glowPaint);
            dotPaint.setColor(withAlpha(rainbow ? 0xFFB388FF : fgColor, (int) (255 * fade)));
            canvas.drawCircle(cx, cy, Math.max(4f, minDim * 0.012f), dotPaint);
        }

        String txt = centerText == null ? "" : centerText.trim();
        if (!txt.isEmpty()) {
            float density = getResources().getDisplayMetrics().scaledDensity;
            textPaint.setTextSize(centerTextSizeSp * density);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setFakeBoldText(true);
            float tw = textPaint.measureText(txt);
            float padX = 18f * density, padY = 10f * density;
            float th = textPaint.getTextSize();
            pillPaint.setColor(withAlpha(0xFF000000, (int) (150 * fade)));
            RectF pill = new RectF(cx - tw / 2 - padX, cy - th / 2 - padY,
                    cx + tw / 2 + padX, cy + th / 2 + padY);
            canvas.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, pillPaint);
            textPaint.setColor(withAlpha(0xFFFFFFFF, (int) (255 * fade)));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(txt, cx, baseline, textPaint);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }
}
