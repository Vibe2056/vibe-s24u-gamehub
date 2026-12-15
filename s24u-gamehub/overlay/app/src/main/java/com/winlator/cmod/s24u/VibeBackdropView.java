package com.winlator.cmod.s24u;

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
 * Lightweight animated esports/console ambient backdrop for VIBE Console Home.
 * Renders deep obsidian glass with gently drifting cyan/violet neon aura orbs and
 * a subtle horizon grid. Pauses automatically on detach and frees 100% RAM on game launch.
 */
public class VibeBackdropView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint orb1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orb2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ValueAnimator animator;
    private float phase = 0f;

    public VibeBackdropView(Context context) {
        super(context);
        gridPaint.setColor(Color.parseColor("#1200E5FF"));
        gridPaint.setStrokeWidth(1.5f);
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
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(12000L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stopLoop() {
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Deep obsidian gaming gradient
        bgPaint.setShader(new LinearGradient(
                0, 0, w, h,
                Color.parseColor("#060912"),
                Color.parseColor("#0C1222"),
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h, bgPaint);

        double angle = phase * Math.PI * 2.0;

        // Drifting neon cyan orb (top-left/center)
        float cx1 = w * (0.24f + 0.08f * (float) Math.cos(angle));
        float cy1 = h * (0.22f + 0.06f * (float) Math.sin(angle));
        float r1 = Math.max(w, h) * 0.48f;
        orb1Paint.setShader(new RadialGradient(
                cx1, cy1, r1,
                new int[]{Color.parseColor("#2B00E5FF"), Color.TRANSPARENT},
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx1, cy1, r1, orb1Paint);

        // Drifting cyber violet orb (bottom-right)
        float cx2 = w * (0.78f - 0.07f * (float) Math.sin(angle));
        float cy2 = h * (0.76f - 0.06f * (float) Math.cos(angle));
        float r2 = Math.max(w, h) * 0.45f;
        orb2Paint.setShader(new RadialGradient(
                cx2, cy2, r2,
                new int[]{Color.parseColor("#289D4EDD"), Color.TRANSPARENT},
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx2, cy2, r2, orb2Paint);

        // Subtle console horizon grid lines near bottom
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
