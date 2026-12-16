package com.winlator.cmod.s24u;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.winlator.cmod.core.EnvVars;

/**
 * Persistent VIBE S24 Ultra Performance, Driver, Upscaling & Frame-Gen settings.
 * Applied directly by XServerDisplayActivity at game launch so every toggle in the
 * VIBE Command Center produces real Turnip / FEXCore / VKD3D / vkBasalt / FSR changes.
 */
public final class VibeEnginePrefs {
    private static final String PREF_NAME = "vibe_s24u_engine_prefs";
    private static final String TAG = "VibeEnginePrefs";

    public static final String KEY_PERF_MODE = "perf_mode";           // balanced | max_fps | anti_oom
    public static final String KEY_TURNIP_GMEM = "turnip_gmem";       // true = GMEM fast tile (Adreno 750), false = sysmem safe
    public static final String KEY_FEX_FAST_MATH = "fex_fast_math";   // true = FEX x87 reduced precision + half-barrier TSO + multiblock
    public static final String KEY_UPSCALING_CAS = "upscaling_cas";   // true = Wine Fullscreen FSR + vkBasalt CAS sharpening
    public static final String KEY_FRAME_GEN = "frame_gen_mode";      // off | async_smooth | fsr3_optiscaler
    public static final String KEY_VRAM_CAP_MB = "vram_cap_mb";       // 3072 | 3584 | 4096 | 5120
    public static final String KEY_FPS_CAP = "fps_cap";               // 0 (max) | 30 | 40 | 45 | 60

    private VibeEnginePrefs() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static String getPerfMode(Context ctx) {
        return prefs(ctx).getString(KEY_PERF_MODE, "max_fps");
    }

    public static void setPerfMode(Context ctx, String mode) {
        SharedPreferences.Editor e = prefs(ctx).edit().putString(KEY_PERF_MODE, mode);
        if ("max_fps".equals(mode)) {
            e.putBoolean(KEY_TURNIP_GMEM, true)
             .putBoolean(KEY_FEX_FAST_MATH, true)
             .putBoolean(KEY_UPSCALING_CAS, false)
             .putInt(KEY_VRAM_CAP_MB, 4096)
             .putInt(KEY_FPS_CAP, 40);
        } else if ("anti_oom".equals(mode)) {
            e.putBoolean(KEY_TURNIP_GMEM, false)
             .putBoolean(KEY_FEX_FAST_MATH, false)
             .putBoolean(KEY_UPSCALING_CAS, false)
             .putInt(KEY_VRAM_CAP_MB, 3072)
             .putInt(KEY_FPS_CAP, 30);
        } else {
            e.putBoolean(KEY_TURNIP_GMEM, false)
             .putBoolean(KEY_FEX_FAST_MATH, false)
             .putBoolean(KEY_UPSCALING_CAS, false)
             .putInt(KEY_VRAM_CAP_MB, 3584)
             .putInt(KEY_FPS_CAP, 30);
        }
        e.apply();
    }

    public static boolean isTurnipGmem(Context ctx) {
        return prefs(ctx).getBoolean(KEY_TURNIP_GMEM, false);
    }

    public static void setTurnipGmem(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_TURNIP_GMEM, enabled).apply();
    }

    public static boolean isFexFastMath(Context ctx) {
        return prefs(ctx).getBoolean(KEY_FEX_FAST_MATH, false);
    }

    public static void setFexFastMath(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_FEX_FAST_MATH, enabled).apply();
    }

    public static boolean isUpscalingCas(Context ctx) {
        return prefs(ctx).getBoolean(KEY_UPSCALING_CAS, false);
    }

    public static void setUpscalingCas(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_UPSCALING_CAS, enabled).apply();
    }

    public static String getFrameGenMode(Context ctx) {
        return prefs(ctx).getString(KEY_FRAME_GEN, "async_smooth");
    }

    public static void setFrameGenMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_FRAME_GEN, mode).apply();
    }

    public static int getVramCapMb(Context ctx) {
        return prefs(ctx).getInt(KEY_VRAM_CAP_MB, 3584);
    }

    public static void setVramCapMb(Context ctx, int mb) {
        prefs(ctx).edit().putInt(KEY_VRAM_CAP_MB, mb).apply();
    }

    public static int getFpsCap(Context ctx) {
        return prefs(ctx).getInt(KEY_FPS_CAP, 40);
    }

    public static void setFpsCap(Context ctx, int fps) {
        prefs(ctx).edit().putInt(KEY_FPS_CAP, fps).apply();
    }

    /**
     * Injects all active VIBE Command Center optimizations directly into the live Wine/Turnip/FEXCore environment.
     */
    public static void applyToRuntimeEnv(Context ctx, EnvVars envVars) {
        if (ctx == null || envVars == null) return;

        // 1. Adreno 750 Mesa Turnip mode: GMEM fast on-chip tile memory vs Sysmem compatibility
        if (isTurnipGmem(ctx)) {
            envVars.put("TU_DEBUG", "noconform");
        } else {
            envVars.put("TU_DEBUG", "noconform,sysmem");
        }

        // 2. FEXCore Snapdragon 8 Gen 3 translation flags (Safe Accurate default prevents RDR2/Launcher.exe deadlocks)
        if (isFexFastMath(ctx)) {
            envVars.put("FEX_TSOENABLED", "1");
            envVars.put("FEX_HALFBARRIERTSOENABLED", "1");
            envVars.put("FEX_X87REDUCEDPRECISION", "1");
            envVars.put("FEX_MULTIBLOCK", "1");
            envVars.put("FEX_MAXINST", "5000");
        } else {
            envVars.put("FEX_TSOENABLED", "1");
            envVars.put("FEX_HALFBARRIERTSOENABLED", "0");
            envVars.put("FEX_X87REDUCEDPRECISION", "0");
            envVars.put("FEX_MULTIBLOCK", "0");
        }

        // 3. Upscaling & CAS Sharpening (makes 544p/720p look crisp like 1080p on S24 Ultra)
        if (isUpscalingCas(ctx)) {
            envVars.put("WINE_FULLSCREEN_FSR", "1");
            envVars.put("WINE_FULLSCREEN_FSR_STRENGTH", "2");
            envVars.put("ENABLE_VKBASALT", "1");
            envVars.put("VKBASALT_CONFIG", "effects=cas;casSharpness=0.75;enableOnLaunch=True");
        }

        // 4. Frame Gen & Smooth Pacing hooks (preserve explicit fifo present mode for RDR2 Vulkan stability)
        String fgMode = getFrameGenMode(ctx);
        if ("async_smooth".equals(fgMode) || "fsr3_optiscaler".equals(fgMode)) {
            envVars.put("DXVK_ASYNC", "1");
            envVars.put("DXVK_GPLASYNCCACHE", "1");
            if (!"fifo".equals(envVars.get("MESA_VK_WSI_PRESENT_MODE"))) {
                envVars.put("MESA_VK_WSI_PRESENT_MODE", "mailbox");
            }
            envVars.put("VKD3D_CONFIG", "no_upload_hvv");
            if ("fsr3_optiscaler".equals(fgMode)) {
                // Enables OptiScaler DXGI/FSR3 Frame Generation DLL hook when installed into the game directory
                envVars.put("WINEDLLOVERRIDES", "dxgi=n,b;nvngx=n,b;version=n,b");
                envVars.put("PROTON_ENABLE_NVAPI", "1");
                envVars.put("DXVK_ENABLE_NVAPI", "1");
            }
        }

        // 5. Unified RAM & FPS Thermal Cap
        int vramMb = getVramCapMb(ctx);
        if (vramMb > 0) {
            envVars.put("UTIL_LAYER_VMEM_MAX_SIZE", String.valueOf(vramMb));
        }
        int fps = getFpsCap(ctx);
        if (fps > 0) {
            envVars.put("DXVK_FRAME_RATE", String.valueOf(fps));
        }

        Log.i(TAG, "Applied VIBE S24U runtime profile: gmem=" + isTurnipGmem(ctx)
                + ", fexFast=" + isFexFastMath(ctx)
                + ", fsrCas=" + isUpscalingCas(ctx)
                + ", frameGen=" + fgMode
                + ", vram=" + vramMb + "MB, fpsCap=" + fps);
    }
}
