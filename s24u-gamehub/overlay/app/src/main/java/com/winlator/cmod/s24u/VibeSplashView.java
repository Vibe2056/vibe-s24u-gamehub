package com.winlator.cmod.s24u;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Lightweight hardware-accelerated Canvas gaming launch animation displaying the "VIBE" brand,
 * active game title, and S24 Ultra engine badge while Wine/FEXCore/Turnip initializes.
 * Cancels all animators immediately on detach so 0% CPU and 0 KB remain in RAM during gameplay.
 */
public class VibeSplashView extends View {
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gamePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();
    private final RectF barRect = new RectF();
    private final RectF sweepRect = new RectF();

    private ValueAnimator loopAnimator;
    private float phase = 0f;
    private String gameTitle = "STARTING ENGINE";
    private String engineBadge = "S24 ULTRA  •  TURNIP + FEXCORE + LOW-RAM";

    public VibeSplashView(Context context) {
        super(context);

        bgPaint.setColor(Color.parseColor("#E6070A12"));

        gridPaint.setColor(Color.parseColor("#1400E5FF"));
        gridPaint.setStrokeWidth(2f);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);

        titlePaint.setColor(Color.WHITE);
        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setLetterSpacing(0.28f);

        glowPaint.setColor(Color.parseColor("#5500E5FF"));
        glowPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        glowPaint.setTextAlign(Paint.Align.CENTER);
        glowPaint.setLetterSpacing(0.28f);

        gamePaint.setColor(Color.parseColor("#E0F7FA"));
        gamePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        gamePaint.setTextAlign(Paint.Align.CENTER);
        gamePaint.setLetterSpacing(0.12f);

        subPaint.setColor(Color.parseColor("#90A4AE"));
        subPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        subPaint.setTextAlign(Paint.Align.CENTER);

        barTrackPaint.setColor(Color.parseColor("#26FFFFFF"));
        barFillPaint.setStyle(Paint.Style.FILL);
    }

    public void setSplashInfo(String gameTitle, String engineBadge) {
        if (gameTitle != null && !gameTitle.trim().isEmpty()) {
            this.gameTitle = gameTitle.trim().toUpperCase();
        }
        if (engineBadge != null && !engineBadge.trim().isEmpty()) {
            this.engineBadge = engineBadge.trim().toUpperCase();
        }
        invalidate();
    }

    public void startAnimation() {
        stopAnimation();
        loopAnimator = ValueAnimator.ofFloat(0f, 1f);
        loopAnimator.setDuration(2200L);
        loopAnimator.setRepeatCount(ValueAnimator.INFINITE);
        loopAnimator.setInterpolator(new LinearInterpolator());
        loopAnimator.addUpdateListener(anim -> {
            phase = (float) anim.getAnimatedValue();
            invalidate();
        });
        loopAnimator.start();
    }

    public void stopAnimation() {
        if (loopAnimator != null) {
            loopAnimator.cancel();
            loopAnimator.removeAllUpdateListeners();
            loopAnimator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float density = getResources().getDisplayMetrics().density;
        float cx = w * 0.5f;
        float cy = h * 0.45f;

        // 1. Deep gaming backdrop
        canvas.drawRect(0, 0, w, h, bgPaint);

        // 2. Subtle animated diagonal cyber grid lines
        float spacing = 44f * density;
        float shift = (phase * spacing) % spacing;
        for (float x = -h + shift; x < w + h; x += spacing) {
            canvas.drawLine(x, 0, x - h * 0.35f, h, gridPaint);
        }

        // 3. Rotating neon dual-arc gaming emblem ring
        float radius = Math.min(w, h) * 0.21f;
        ringRect.set(cx - radius, cy - radius, cx + radius, cy + radius);

        ringPaint.setStrokeWidth(3.5f * density);
        ringPaint.setColor(Color.parseColor("#2400E5FF"));
        canvas.drawOval(ringRect, ringPaint);

        float startAngle = phase * 360f;
        ringPaint.setColor(Color.parseColor("#00E5FF"));
        canvas.drawArc(ringRect, startAngle, 95f, false, ringPaint);

        ringPaint.setColor(Color.parseColor("#9D4EDD"));
        canvas.drawArc(ringRect, startAngle + 180f, 95f, false, ringPaint);

        // 4. Glowing "VIBE" centerpiece with subtle breathing pulse
        float pulse = 0.85f + 0.15f * (float) Math.sin(phase * Math.PI * 2.0);
        float titleSize = Math.max(32f * density, radius * 0.46f);
        titlePaint.setTextSize(titleSize);
        glowPaint.setTextSize(titleSize);

        float textY = cy + (titleSize * 0.34f);

        glowPaint.setAlpha((int) (90 * pulse));
        canvas.drawText("VIBE", cx + 2f * density, textY + 2f * density, glowPaint);

        float sweepX = cx - radius + (phase * radius * 2.4f);
        titlePaint.setShader(new LinearGradient(
                sweepX - radius * 0.6f, cy,
                sweepX + radius * 0.6f, cy,
                new int[]{
                        Color.parseColor("#00E5FF"),
                        Color.WHITE,
                        Color.parseColor("#C77DFF")
                },
                null,
                Shader.TileMode.CLAMP
        ));
        canvas.drawText("VIBE", cx, textY, titlePaint);
        titlePaint.setShader(null);

        // 5. Game title + S24U engine badge
        float infoY = cy + radius + 34f * density;
        gamePaint.setTextSize(15f * density);
        canvas.drawText(gameTitle, cx, infoY, gamePaint);

        subPaint.setTextSize(11f * density);
        canvas.drawText(engineBadge, cx, infoY + 20f * density, subPaint);

        // 6. Sleek animated progress sweep bar
        float barW = Math.min(w * 0.46f, 340f * density);
        float barH = 4f * density;
        float barTop = infoY + 34f * density;
        barRect.set(cx - barW * 0.5f, barTop, cx + barW * 0.5f, barTop + barH);
        canvas.drawRoundRect(barRect, barH, barH, barTrackPaint);

        float segW = barW * 0.32f;
        float travel = barW + segW;
        float segLeft = (cx - barW * 0.5f) - segW + (phase * travel);
        float clampedLeft = Math.max(barRect.left, segLeft);
        float clampedRight = Math.min(barRect.right, segLeft + segW);
        if (clampedRight > clampedLeft) {
            sweepRect.set(clampedLeft, barRect.top, clampedRight, barRect.bottom);
            barFillPaint.setShader(new LinearGradient(
                    clampedLeft, barRect.top, clampedRight, barRect.top,
                    Color.parseColor("#00E5FF"), Color.parseColor("#9D4EDD"),
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(sweepRect, barH, barH, barFillPaint);
            barFillPaint.setShader(null);
        }
    }
}
