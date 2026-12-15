package com.winlator.cmod.s24u;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Process;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Locale;

/**
 * Lightweight, non-root telemetry sampler for the Galaxy S24 Ultra (CPU, RAM, Battery %,
 * Power Draw in Watts, and Temperature). Designed for zero-stutter in-game HUD polling.
 */
public final class S24UMemoryGuard {
    public static final long TIGHT_FREE_RAM_BYTES = 2400L * 1024L * 1024L;    // 2.4 GB free
    public static final long CRITICAL_FREE_RAM_BYTES = 1400L * 1024L * 1024L; // 1.4 GB free

    private static long prevWallMs = 0L;
    private static long prevProcCpuMs = 0L;
    private static int lastCpuPercent = 0;

    public static final class Snapshot {
        public final long totalBytes;
        public final long availBytes;
        public final long usedBytes;
        public final float ramUsedFraction;
        public final int cpuPercent;
        public final int batteryPercent;
        public final float batteryTempC;
        public final float batteryWatts;
        public final boolean lowMemory;

        public Snapshot(
                long totalBytes,
                long availBytes,
                int cpuPercent,
                int batteryPercent,
                float batteryTempC,
                float batteryWatts,
                boolean lowMemory
        ) {
            this.totalBytes = totalBytes;
            this.availBytes = availBytes;
            this.usedBytes = Math.max(0L, totalBytes - availBytes);
            this.ramUsedFraction = totalBytes > 0 ? Math.min(1f, Math.max(0f, (float) usedBytes / (float) totalBytes)) : 0f;
            this.cpuPercent = Math.min(100, Math.max(0, cpuPercent));
            this.batteryPercent = Math.min(100, Math.max(0, batteryPercent));
            this.batteryTempC = batteryTempC;
            this.batteryWatts = batteryWatts;
            this.lowMemory = lowMemory;
        }

        public int getRamStatusColor() {
            if (lowMemory || availBytes < CRITICAL_FREE_RAM_BYTES) {
                return Color.parseColor("#FF5252"); // Red: lmkd OOM risk
            }
            if (availBytes < TIGHT_FREE_RAM_BYTES) {
                return Color.parseColor("#FFD740"); // Amber: tight headroom
            }
            return Color.parseColor("#00E676");     // Mint neon: healthy headroom
        }

        public int getCpuStatusColor() {
            if (cpuPercent >= 88) return Color.parseColor("#FF5252");
            if (cpuPercent >= 70) return Color.parseColor("#FFD740");
            return Color.parseColor("#00E5FF");
        }

        public int getBatteryStatusColor() {
            if (batteryTempC >= 43.0f || batteryPercent <= 15) return Color.parseColor("#FF5252");
            if (batteryTempC >= 39.5f || batteryPercent <= 30) return Color.parseColor("#FFD740");
            return Color.parseColor("#B388FF");
        }

        public String formatCompactRam() {
            double usedGb = usedBytes / (1024.0 * 1024.0 * 1024.0);
            double availGb = availBytes / (1024.0 * 1024.0 * 1024.0);
            return String.format(Locale.ENGLISH, "%.1fG (%.1fG free)", usedGb, availGb);
        }

        public String formatCompactBattery() {
            if (batteryWatts > 0.2f && batteryTempC > 0f) {
                return String.format(Locale.ENGLISH, "%d%% · %.1fW · %.1f°C", batteryPercent, batteryWatts, batteryTempC);
            }
            if (batteryTempC > 0f) {
                return String.format(Locale.ENGLISH, "%d%% · %.1f°C", batteryPercent, batteryTempC);
            }
            return String.format(Locale.ENGLISH, "%d%%", batteryPercent);
        }
    }

    private S24UMemoryGuard() {}

    public static double getFreeStorageGb() {
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long availBytes = stat.getAvailableBytes();
            return availBytes / (1024.0 * 1024.0 * 1024.0);
        } catch (Throwable ignored) {
            return -1.0;
        }
    }

    public static Snapshot sample(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (am != null) {
            am.getMemoryInfo(info);
        }

        int cpuPct = sampleCpuPercent();

        int battPct = 100;
        float tempC = -1f;
        float watts = 0f;
        try {
            Intent batteryIntent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batteryIntent != null) {
                int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    battPct = (int) ((level * 100f) / scale);
                }
                int tenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (tenths > 0) {
                    tempC = tenths / 10.0f;
                }
                int voltageMv = batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
                BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null && voltageMv > 0) {
                    long currentNow = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    // Samsung devices may report microamps or milliamps depending on kernel/One UI build
                    double amps = Math.abs(currentNow) > 25000 ? (Math.abs(currentNow) / 1_000_000.0) : (Math.abs(currentNow) / 1000.0);
                    double volts = voltageMv / 1000.0;
                    double calcWatts = amps * volts;
                    if (calcWatts >= 0.1 && calcWatts <= 35.0) {
                        watts = (float) calcWatts;
                    }
                }
            }
        } catch (Throwable ignored) {}

        return new Snapshot(info.totalMem, info.availMem, cpuPct, battPct, tempC, watts, info.lowMemory);
    }

    private static int sampleCpuPercent() {
        // Primary: non-root load estimation from /proc/loadavg (works on most Samsung kernels)
        // Blended with process CPU utilization so Wine/FEXCore load is accurately reflected.
        int procPct = sampleProcessCpuDelta();
        float loadPct = sampleLoadAvgPercent();
        if (loadPct > 0f) {
            lastCpuPercent = Math.round(Math.max(procPct, loadPct));
        } else {
            lastCpuPercent = procPct;
        }
        return lastCpuPercent;
    }

    private static int sampleProcessCpuDelta() {
        long nowWall = SystemClock.elapsedRealtime();
        long nowCpu = Process.getElapsedCpuTime();
        int pct = lastCpuPercent;
        if (prevWallMs > 0 && nowWall > prevWallMs) {
            long wallDelta = nowWall - prevWallMs;
            long cpuDelta = Math.max(0L, nowCpu - prevProcCpuMs);
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
            pct = (int) Math.min(100L, Math.round((cpuDelta * 100.0) / (wallDelta * (double) cores)));
        }
        prevWallMs = nowWall;
        prevProcCpuMs = nowCpu;
        return pct;
    }

    private static float sampleLoadAvgPercent() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/loadavg"))) {
            String line = reader.readLine();
            if (line != null && !line.isEmpty()) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length > 0) {
                    float load1m = Float.parseFloat(parts[0]);
                    int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
                    return Math.min(100f, Math.max(0f, (load1m / cores) * 100f));
                }
            }
        } catch (Throwable ignored) {}
        return -1f;
    }
}
