package com.winlator.cmod.widget;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.s24u.S24UMemoryGuard;
import com.winlator.cmod.s24u.VibeMiniHudView;

/**
 * Always-on live VIBE S24 Ultra gaming telemetry HUD (FPS, CPU %, RAM Used/Free, Battery %/W/°C).
 * Unlike stock Winlator's FrameRating (which stayed GONE until a 3D Vulkan frame registered),
 * this HUD stays visible from container boot through loading screens and gameplay, self-refreshes
 * every 1.5s, and can be dragged anywhere on screen so it never blocks game controls.
 */
public class FrameRating extends FrameLayout implements Runnable {
    private static final long TELEMETRY_POLL_INTERVAL_MS = 1500L;
    private static final long FPS_STALE_TIMEOUT_MS = 2200L;

    private final Context context;
    private final VibeMiniHudView miniHudView;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private long lastTime = 0;
    private long lastFrameUpdateElapsed = 0;
    private long lastTelemetryTime = 0;
    private int frameCount = 0;
    private float lastFPS = 0;
    private String renderer = null;
    private String gpuName = null;
    private S24UMemoryGuard.Snapshot lastSnapshot = null;

    private float dragDownRawX = 0f;
    private float dragDownRawY = 0f;
    private float startTransX = 0f;
    private float startTransY = 0f;

    private final Runnable liveTicker = new Runnable() {
        @Override
        public void run() {
            if (!isAttachedToWindow()) return;
            long now = SystemClock.elapsedRealtime();
            if (lastFrameUpdateElapsed > 0 && now - lastFrameUpdateElapsed > FPS_STALE_TIMEOUT_MS) {
                lastFPS = 0f;
            }
            refreshHudNow();
            uiHandler.postDelayed(this, TELEMETRY_POLL_INTERVAL_MS);
        }
    };

    public FrameRating(Context context, Container container) {
        this(context, container, null);
    }

    public FrameRating(Context context, Container container, AttributeSet attrs) {
        this(context, container, attrs, 0);
    }

    public FrameRating(Context context, Container container, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.context = context;
        this.miniHudView = new VibeMiniHudView(context);
        this.lastSnapshot = S24UMemoryGuard.sample(context);

        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        float d = context.getResources().getDisplayMetrics().density;
        lp.leftMargin = Math.round(10f * d);
        lp.topMargin = Math.round(8f * d);
        addView(miniHudView, lp);

        setVisibility(View.VISIBLE);
        setElevation(24f);

        // Allow dragging the HUD pill cleanly to any corner
        setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragDownRawX = event.getRawX();
                    dragDownRawY = event.getRawY();
                    startTransX = getTranslationX();
                    startTransY = getTranslationY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    setTranslationX(startTransX + (event.getRawX() - dragDownRawX));
                    setTranslationY(startTransY + (event.getRawY() - dragDownRawY));
                    return true;
                default:
                    return false;
            }
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setVisibility(View.VISIBLE);
        refreshHudNow();
        uiHandler.removeCallbacks(liveTicker);
        uiHandler.postDelayed(liveTicker, TELEMETRY_POLL_INTERVAL_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        uiHandler.removeCallbacks(liveTicker);
        super.onDetachedFromWindow();
    }

    public void reset() {
        Log.d("FrameRating", "Resetting FPS counter (keeping live VIBE telemetry visible)");
        renderer = null;
        gpuName = null;
        lastFPS = 0;
        post(this::refreshHudNow);
    }

    public void setRenderer(String renderer) {
        this.renderer = renderer;
    }

    public void setGpuName(String gpuName) {
        this.gpuName = gpuName;
    }

    public void update() {
        long time = SystemClock.elapsedRealtime();
        lastFrameUpdateElapsed = time;
        if (lastTime == 0) lastTime = time;
        if (time >= lastTime + 500) {
            lastFPS = ((float) (frameCount * 1000) / (time - lastTime));
            post(this);
            lastTime = time;
            frameCount = 0;
        }
        frameCount++;
    }

    private void refreshHudNow() {
        if (getVisibility() != View.VISIBLE) setVisibility(View.VISIBLE);

        long now = SystemClock.elapsedRealtime();
        if (lastSnapshot == null || now - lastTelemetryTime >= TELEMETRY_POLL_INTERVAL_MS) {
            lastSnapshot = S24UMemoryGuard.sample(context);
            lastTelemetryTime = now;
        }

        String displayRenderer = renderer != null ? renderer
                : (gpuName != null ? gpuName : GPUInformation.getRenderer());
        miniHudView.updateMetrics(lastFPS, displayRenderer, lastSnapshot);
    }

    @Override
    public void run() {
        refreshHudNow();
    }
}
