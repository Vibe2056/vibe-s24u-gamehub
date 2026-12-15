package com.winlator.cmod.s24u;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Dynamic animated esports/console ambient backdrop for VIBE Console Home.
 * Smoothly shifts atmospheric neon aura colors to match whichever game card is selected
 * (e.g., Crimson/Gold for RDR2, Spider Red/Cobalt for Spider-Man, Emerald/Gold for GTA V).
 */
public class VibeBackdropView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint orb1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orb2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();

    private ValueAnimator loopAnimator;
    private ValueAnimator tintAnimator;
    private float phase = 0f;

    private int primaryOrbColor = Color.parseColor("#00E5FF");
    private int secondaryOrbColor = Color.parseColor("#9D4EDD");

    public VibeBackdropView(Context context) {
        super(context);
        gridPaint.setStrokeWidth(1.5f);
    }

    public void transitionTheme(int newPrimary, int newSecondary) {
        final int from1 = primaryOrbColor;
        final int from2 = secondaryOrbColor;
        if (tintAnimator != null) tintAnimator.cancel();
        tintAnimator = ValueAnimator.ofFloat(0f, 1f);
        tintAnimator.setDuration(420L);
        tintAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            primaryOrbColor = (int) argbEvaluator.evaluate(t, from1, newPrimary);
            secondaryOrbColor = (int) argbEvaluator.evaluate(t, from2, newSecondary);
            invalidate();
        });
        tintAnimator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoop();
        super.onDetachedFromWindow();
    }

    private void startLoop() {
        stopLoop();
        loopAnimator = ValueAnimator.ofFloat(0f, 1f);
        loopAnimator.setDuration(12000L);
        loopAnimator.setRepeatCount(ValueAnimator.INFINITE);
        loopAnimator.setInterpolator(new LinearInterpolator());
        loopAnimator.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        loopAnimator.start();
    }

    private void stopLoop() {
        if (loopAnimator != null) {
            loopAnimator.cancel();
            loopAnimator.removeAllUpdateListeners();
            loopAnimator = null;
        }
        if (tintAnimator != null) {
            tintAnimator.cancel();
            tintAnimator = null;
        }
    }

    private static int withAlpha(int rgb, int alpha) {
        return Color.argb(alpha, Color.red(rgb), Color.green(rgb), Color.blue(rgb));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        bgPaint.setShader(new LinearGradient(
                0, 0, w, h,
                Color.parseColor("#050811"),
                Color.parseColor("#0B1120"),
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, bgPaint);

        double angle = phase * Math.PI * 2.0;

        float cx1 = w * (0.24f + 0.08f * (float) Math.cos(angle));
        float cy1 = h * (0.24f + 0.06f * (float) Math.sin(angle));
        float r1 = Math.max(w, h) * 0.52f;
        orb1Paint.setShader(new RadialGradient(
                cx1, cy1, r1,
                new int[]{withAlpha(primaryOrbColor, 58), Color.TRANSPARENT},
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx1, cy1, r1, orb1Paint);

        float cx2 = w * (0.78f - 0.07f * (float) Math.sin(angle));
        float cy2 = h * (0.74f - 0.06f * (float) Math.cos(angle));
        float r2 = Math.max(w, h) * 0.48f;
        orb2Paint.setShader(new RadialGradient(
                cx2, cy2, r2,
                new int[]{withAlpha(secondaryOrbColor, 52), Color.TRANSPARENT},
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx2, cy2, r2, orb2Paint);

        gridPaint.setColor(withAlpha(primaryOrbColor, 26));
        float horizonY = h * 0.72f;
        float stepY = (h - horizonY) / 5f;
        for (int i = 0; i <= 5; i++) {
            float y = horizonY + i * stepY;
            canvas.drawLine(0, y, w, y, gridPaint);
        }
        int cols = 10;
        for (int i = 0; i <= cols; i++) {
            float topX = (w / (float) cols) * i;
            float botX = (w * 0.5f) + (topX - w * 0.5f) * 1.65f;
            canvas.drawLine(topX, horizonY, botX, h, gridPaint);
        }
    }
}
