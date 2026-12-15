package com.winlator.cmod.widget;

import android.content.Context;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.s24u.S24UMemoryGuard;
import com.winlator.cmod.s24u.VibeMiniHudView;

public class FrameRating extends FrameLayout implements Runnable {
    private static final long TELEMETRY_POLL_INTERVAL_MS = 1500L;

    private final Context context;
    private final VibeMiniHudView miniHudView;
    private long lastTime = 0;
    private long lastTelemetryTime = 0;
    private int frameCount = 0;
    private float lastFPS = 0;
    private String renderer = null;
    private String gpuName = null;
    private S24UMemoryGuard.Snapshot lastSnapshot = null;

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
        addView(miniHudView, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    public void reset() {
        Log.d("FrameRating", "Resetting FrameRating");
        renderer = null;
        gpuName = null;
        lastFPS = 0;
    }

    public void setRenderer(String renderer) {
        this.renderer = renderer;
    }

    public void setGpuName(String gpuName) {
        this.gpuName = gpuName;
    }

    public void update() {
        if (lastTime == 0) lastTime = SystemClock.elapsedRealtime();
        long time = SystemClock.elapsedRealtime();
        if (time >= lastTime + 500) {
            lastFPS = ((float) (frameCount * 1000) / (time - lastTime));
            post(this);
            lastTime = time;
            frameCount = 0;
        }
        frameCount++;
    }

    @Override
    public void run() {
        if (getVisibility() == GONE) setVisibility(View.VISIBLE);

        long now = SystemClock.elapsedRealtime();
        if (lastSnapshot == null || now - lastTelemetryTime >= TELEMETRY_POLL_INTERVAL_MS) {
            lastSnapshot = S24UMemoryGuard.sample(context);
            lastTelemetryTime = now;
        }

        String displayRenderer = renderer != null ? renderer
                : (gpuName != null ? gpuName : GPUInformation.getRenderer());
        miniHudView.updateMetrics(lastFPS, displayRenderer, lastSnapshot);
    }
}
