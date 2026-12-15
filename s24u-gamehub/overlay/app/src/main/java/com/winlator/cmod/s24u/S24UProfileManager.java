package com.winlator.cmod.s24u;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Hardware-aware tuning and AAA preset manager tailored for the Samsung Galaxy S24 Ultra
 * (Snapdragon 8 Gen 3 for Galaxy, Adreno 750, 12 GB unified LPDDR5X RAM).
 */
public final class S24UProfileManager {
    private static final String TAG = "S24UProfileManager";
    private static final String PRESET_ASSET = "s24u_aaa_presets.json";

    public static final int DEFAULT_VRAM_CAP_MB = 4096;
    public static final int DEFAULT_FPS_LIMIT = 40;
    public static final String S24U_BIG_PRIME_CORES = "2,3,4,5,6,7";

    private S24UProfileManager() {}

    /**
     * Returns true on Galaxy S24 Ultra models (SM-S928B / SM-S928U / SM-S928N / SM-S928W / SM-S9280).
     */
    public static boolean isS24Ultra() {
        String model = Build.MODEL != null ? Build.MODEL.toUpperCase(Locale.ENGLISH) : "";
        return model.startsWith("SM-S928");
    }

    /**
     * On Snapdragon 8 Gen 3 (1x X4 + 5x A720 + 2x A520), cores 0-1 are efficiency cores.
     * Pinning Windows/FEXCore workloads to cores 2-7 prevents main game threads from stalling
     * on A520 efficiency cores while keeping 0-1 free for Android OS & audio threads.
     */
    public static String getOptimalCpuList() {
        int processors = Runtime.getRuntime().availableProcessors();
        if (processors == 8) {
            return S24U_BIG_PRIME_CORES;
        }
        StringBuilder sb = new StringBuilder();
        int start = processors >= 6 ? 2 : 0;
        for (int i = start; i < processors; i++) {
            if (sb.length() > 0) sb.append(',');
            sb.append(i);
        }
        return sb.toString();
    }

    /**
     * Limits DXVK shader compiler threads to prevent 1.5-2.5 GB RAM spikes during AAA level loads
     * that frequently trigger Android's Low Memory Killer Daemon (lmkd) on 12 GB unified-RAM devices.
     */
    public static int getRecommendedCompilerThreads(int maxDeviceMemoryMb) {
        if (maxDeviceMemoryMb > 0 && maxDeviceMemoryMb <= 3584) return 2;
        if (maxDeviceMemoryMb > 0 && maxDeviceMemoryMb <= 4096) return 3;
        return 4;
    }

    /**
     * Computes a safe DXGI shared system memory cap (half of VRAM cap, max 2048 MB) so DX11 games
     * do not double-count unified RAM as both dedicated VRAM and shared memory.
     */
    public static int getRecommendedSharedMemoryMb(int maxDeviceMemoryMb) {
        if (maxDeviceMemoryMb <= 0) return 2048;
        int half = maxDeviceMemoryMb / 2;
        return Math.max(512, Math.min(half, 2048));
    }

    /**
     * Applies baseline low-RAM and anti-OOM guards to the launch environment without overriding
     * explicit per-game user overrides where already customized.
     */
    public static void applyLowRamGuardEnvVars(EnvVars envVars, int vramCapMb) {
        if (envVars == null) return;

        if (!envVars.has("DXVK_LOG_LEVEL")) envVars.put("DXVK_LOG_LEVEL", "none");
        if (!envVars.has("VKD3D_DEBUG")) envVars.put("VKD3D_DEBUG", "none");
        if (!envVars.has("VKD3D_CONFIG")) envVars.put("VKD3D_CONFIG", "no_upload_hvv");
        if (!envVars.has("MESA_SHADER_CACHE_MAX_SIZE")) envVars.put("MESA_SHADER_CACHE_MAX_SIZE", "512M");
        if (!envVars.has("MALLOC_ARENA_MAX")) envVars.put("MALLOC_ARENA_MAX", "2");
        if (!envVars.has("WINE_LARGE_ADDRESS_AWARE")) envVars.put("WINE_LARGE_ADDRESS_AWARE", "1");

        // Enforce a Vulkan-layer VRAM ceiling if the user left it uncapped (0)
        if (!envVars.has("UTIL_LAYER_VMEM_MAX_SIZE")) {
            int safeCap = vramCapMb > 0 ? vramCapMb : DEFAULT_VRAM_CAP_MB;
            envVars.put("UTIL_LAYER_VMEM_MAX_SIZE", String.valueOf(safeCap));
        }

        Log.i(TAG, "Applied S24U low-RAM guards (UTIL_LAYER_VMEM_MAX_SIZE="
                + envVars.get("UTIL_LAYER_VMEM_MAX_SIZE") + " MB)");
    }

    /**
     * Loads the curated S24 Ultra AAA presets bundled in assets/s24u_aaa_presets.json.
     */
    public static List<JSONObject> loadPresets(Context context) {
        List<JSONObject> results = new ArrayList<>();
        try {
            String raw = FileUtils.readString(context, PRESET_ASSET);
            if (raw == null || raw.isEmpty()) return results;
            JSONObject root = new JSONObject(raw);
            JSONArray array = root.optJSONArray("presets");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item != null) results.add(item);
                }
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to parse " + PRESET_ASSET, e);
        }
        return results;
    }

    /**
     * Applies a selected preset JSON directly onto a Container and saves it to disk.
     */
    public static void applyPresetToContainer(Container container, JSONObject preset) {
        if (container == null || preset == null) return;

        if (preset.has("screenSize")) container.setScreenSize(preset.optString("screenSize", Container.DEFAULT_SCREEN_SIZE));
        if (preset.has("graphicsDriver")) container.setGraphicsDriver(preset.optString("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER));
        if (preset.has("graphicsDriverConfig")) container.setGraphicsDriverConfig(preset.optString("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG));
        if (preset.has("dxwrapper")) container.setDXWrapper(preset.optString("dxwrapper", Container.DEFAULT_DXWRAPPER));
        if (preset.has("dxwrapperConfig")) container.setDXWrapperConfig(preset.optString("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG));
        if (preset.has("audioDriver")) container.setAudioDriver(preset.optString("audioDriver", Container.DEFAULT_AUDIO_DRIVER));
        if (preset.has("emulator")) container.setEmulator(preset.optString("emulator", Container.DEFAULT_EMULATOR));
        if (preset.has("cpuList")) container.setCPUList(preset.optString("cpuList", getOptimalCpuList()));
        if (preset.has("cpuListWoW64")) container.setCPUListWoW64(preset.optString("cpuListWoW64", getOptimalCpuList()));

        EnvVars merged = new EnvVars(Container.DEFAULT_ENV_VARS);
        JSONObject envObj = preset.optJSONObject("envVars");
        if (envObj != null) {
            Iterator<String> keys = envObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                merged.put(k, envObj.optString(k, ""));
            }
        }
        container.setEnvVars(merged.toString());
        container.setShowFPS(true);
        container.saveData();
    }

    /**
     * Shows a one-tap S24 Ultra AAA preset chooser dialog for any container.
     */
    public static void showPresetPickerDialog(Context context, Container container, Runnable onApplied) {
        List<JSONObject> presets = loadPresets(context);
        if (presets.isEmpty()) {
            Toast.makeText(context, "No S24U presets found.", Toast.LENGTH_SHORT).show();
            return;
        }

        CharSequence[] labels = new CharSequence[presets.size()];
        for (int i = 0; i < presets.size(); i++) {
            labels[i] = presets.get(i).optString("name", "Preset " + (i + 1));
        }

        new AlertDialog.Builder(context)
                .setTitle("Apply S24 Ultra AAA Preset")
                .setItems(labels, (dialog, which) -> {
                    JSONObject chosen = presets.get(which);
                    applyPresetToContainer(container, chosen);
                    Toast.makeText(context,
                            "Applied: " + chosen.optString("name", "S24U Preset"),
                            Toast.LENGTH_SHORT).show();
                    if (onApplied != null) onApplied.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
