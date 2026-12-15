package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Automatic game-aware recommendation engine for S24 Ultra (Snapdragon 8 Gen 3 / Adreno 750).
 * Recognizes heavy AAA titles like Red Dead Redemption 2, Spider-Man / Miles Morales, GTA V,
 * Cyberpunk 2077, etc., automatically picks the best installed Turnip driver + FEXCore ARM64EC
 * + VKD3D/DXVK + unified VRAM cap, and offers one-tap apply before launching.
 */
public final class VibeGameAdvisor {
    private static final String EXTRA_VIBE_OPTIMIZED = "vibeOptimized";

    private VibeGameAdvisor() {}

    /**
     * Finds the best matching S24 Ultra AAA preset for a Shortcut by inspecting its title and executable path.
     */
    public static JSONObject findRecommendation(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null) return null;
        String desktopText = "";
        try {
            if (shortcut.file != null && shortcut.file.isFile()) {
                desktopText = FileUtils.readString(shortcut.file);
                if (desktopText == null) desktopText = "";
            }
        } catch (Throwable ignored) {}

        String haystack = ((shortcut.name != null ? shortcut.name : "") + " "
                + (shortcut.file != null ? shortcut.file.getName() : "") + " "
                + desktopText).toLowerCase(Locale.ENGLISH);

        List<JSONObject> presets = S24UProfileManager.loadPresets(context);
        for (JSONObject preset : presets) {
            JSONArray keywords = preset.optJSONArray("matchKeywords");
            if (keywords != null) {
                for (int i = 0; i < keywords.length(); i++) {
                    String kw = keywords.optString(i, "").toLowerCase(Locale.ENGLISH);
                    if (!kw.isEmpty() && haystack.contains(kw)) {
                        return preset;
                    }
                }
            }
            JSONArray exes = preset.optJSONArray("executableHints");
            if (exes != null) {
                for (int i = 0; i < exes.length(); i++) {
                    String exe = exes.optString(i, "").toLowerCase(Locale.ENGLISH);
                    if (!exe.isEmpty() && haystack.contains(exe)) {
                        return preset;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Picks the best Turnip driver currently installed on the S24 Ultra (preferring newer GitHub-downloaded
     * Turnip 26.x / 25.3.x Auto/GMEM builds over the bundled turnip25.1.0 fallback).
     */
    public static String pickBestInstalledTurnipDriver(Context context) {
        try {
            AdrenotoolsManager mgr = new AdrenotoolsManager(context);
            List<String> installed = mgr.enumarateInstalledDrivers();
            String best = null;
            int bestScore = -1;
            for (String id : installed) {
                String lower = id.toLowerCase(Locale.ENGLISH);
                if (!lower.contains("turnip")) continue;
                int score = 10;
                if (lower.contains("26.")) score += 40;
                else if (lower.contains("25.3") || lower.contains("25.2")) score += 30;
                else if (lower.contains("25.")) score += 20;
                if (lower.contains("auto") || lower.contains("gmem")) score += 10;
                if (score > bestScore) {
                    bestScore = score;
                    best = id;
                }
            }
            if (best != null && !best.isEmpty()) return best;
        } catch (Throwable ignored) {}
        return DefaultVersion.WRAPPER; // bundled turnip25.1.0
    }

    /**
     * Applies a recommended preset directly onto a Shortcut (overriding stock System driver / Box64 mismatch)
     * and saves the .desktop metadata.
     */
    public static void applyPresetToShortcut(Context context, Shortcut shortcut, JSONObject preset, String forcedDriverId) {
        if (shortcut == null || preset == null) return;

        String driverId = (forcedDriverId != null && !forcedDriverId.isEmpty())
                ? forcedDriverId
                : pickBestInstalledTurnipDriver(context);

        String screenSize = preset.optString("screenSize", Container.DEFAULT_SCREEN_SIZE);
        String graphicsDriver = preset.optString("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER);
        String graphicsDriverConfig = preset.optString("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG);
        // Inject the best installed Turnip driver ID into version=<driverId>
        graphicsDriverConfig = replaceDriverVersion(graphicsDriverConfig, driverId);

        String dxwrapper = preset.optString("dxwrapper", Container.DEFAULT_DXWRAPPER);
        String dxwrapperConfig = preset.optString("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG);
        String audioDriver = preset.optString("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
        String emulator = preset.optString("emulator", Container.DEFAULT_EMULATOR);
        String cpuList = preset.optString("cpuList", S24UProfileManager.getOptimalCpuList());

        EnvVars mergedEnv = new EnvVars(Container.DEFAULT_ENV_VARS);
        JSONObject envObj = preset.optJSONObject("envVars");
        if (envObj != null) {
            Iterator<String> keys = envObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                mergedEnv.put(k, envObj.optString(k, ""));
            }
        }

        shortcut.putExtra("screenSize", screenSize);
        shortcut.putExtra("graphicsDriver", graphicsDriver);
        shortcut.putExtra("graphicsDriverConfig", graphicsDriverConfig);
        shortcut.putExtra("dxwrapper", dxwrapper);
        shortcut.putExtra("dxwrapperConfig", dxwrapperConfig);
        shortcut.putExtra("audioDriver", audioDriver);
        shortcut.putExtra("emulator", emulator);
        shortcut.putExtra("cpuList", cpuList);
        shortcut.putExtra("envVars", mergedEnv.toString());
        shortcut.putExtra(EXTRA_VIBE_OPTIMIZED, "1");
        shortcut.saveData();
    }

    private static String replaceDriverVersion(String config, String driverId) {
        if (config == null || config.isEmpty()) {
            return "version=" + driverId + ";blacklistedExtensions=;maxDeviceMemory=4096;adrenotoolsTurnip=1;frameSync=Normal";
        }
        String[] parts = config.split(";");
        StringBuilder sb = new StringBuilder();
        boolean replaced = false;
        for (String part : parts) {
            if (sb.length() > 0) sb.append(';');
            if (part.startsWith("version=")) {
                sb.append("version=").append(driverId);
                replaced = true;
            } else {
                sb.append(part);
            }
        }
        if (!replaced) {
            if (sb.length() > 0) sb.append(';');
            sb.append("version=").append(driverId);
        }
        return sb.toString();
    }

    /**
     * Called when launching a shortcut. If the game matches a known AAA profile (e.g. RDR2 or Spider-Man)
     * and has not been optimized by Vibe yet, displays a 1-tap Smart Recommendation dialog before launch.
     */
    public static void checkAndLaunch(Activity activity, Shortcut shortcut, Runnable launchAction) {
        if (activity == null || shortcut == null) {
            if (launchAction != null) launchAction.run();
            return;
        }

        boolean alreadyOptimized = "1".equals(shortcut.getExtra(EXTRA_VIBE_OPTIMIZED, "0"));
        JSONObject match = alreadyOptimized ? null : findRecommendation(activity, shortcut);

        if (match == null) {
            if (launchAction != null) launchAction.run();
            return;
        }

        showRecommendationDialog(activity, shortcut, match, launchAction);
    }

    /**
     * Opens the recommendation dialog manually (even if already optimized) or lets the user pick any S24U preset.
     */
    public static void showAdvisorForShortcut(Activity activity, Shortcut shortcut) {
        if (activity == null || shortcut == null) return;
        JSONObject match = findRecommendation(activity, shortcut);
        if (match != null) {
            showRecommendationDialog(activity, shortcut, match, null);
            return;
        }
        List<JSONObject> presets = S24UProfileManager.loadPresets(activity);
        if (presets.isEmpty()) return;
        CharSequence[] names = new CharSequence[presets.size()];
        for (int i = 0; i < presets.size(); i++) {
            names[i] = presets.get(i).optString("name", "Preset " + (i + 1));
        }
        new AlertDialog.Builder(activity)
                .setTitle("VIBE Auto-Optimize: " + shortcut.name)
                .setItems(names, (d, which) -> {
                    JSONObject chosen = presets.get(which);
                    applyPresetToShortcut(activity, shortcut, chosen, null);
                    Toast.makeText(activity, "Optimized " + shortcut.name + " for S24 Ultra!", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("Get Turnip Drivers (GitHub)", (d, w) ->
                        VibeDriverHub.showDriverHubDialog(activity, null))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void showRecommendationDialog(Activity activity, Shortcut shortcut, JSONObject preset, Runnable launchAction) {
        String bestDriver = pickBestInstalledTurnipDriver(activity);
        String name = preset.optString("name", "S24 Ultra AAA Preset");
        String screen = preset.optString("screenSize", "1280x720");
        String wrapper = preset.optString("dxwrapper", "vkd3d").toUpperCase(Locale.ENGLISH);
        String emu = preset.optString("emulator", "FEXCore");
        String tips = preset.optString("inGameTips", "");

        String message = "Detected Game: " + shortcut.name + "\n\n"
                + "Recommended S24 Ultra Setup:\n"
                + "• Profile: " + name + "\n"
                + "• GPU Driver: " + bestDriver + " (Adreno 750 Turnip)\n"
                + "• Translator: " + emu + " 2507 (ARM64EC — faster than x86/Box64)\n"
                + "• Graphics API: " + wrapper + " + Anti-OOM VRAM Cap\n"
                + "• Resolution: " + screen + " | Cores: 2-7 (Big/Prime)\n\n"
                + tips;

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle("VIBE Smart Auto-Optimize")
                .setMessage(message)
                .setPositiveButton(launchAction != null ? "Apply & Play" : "Apply Preset", (d, w) -> {
                    applyPresetToShortcut(activity, shortcut, preset, bestDriver);
                    Toast.makeText(activity, "VIBE S24U preset applied (" + bestDriver + ")", Toast.LENGTH_SHORT).show();
                    if (launchAction != null) launchAction.run();
                })
                .setNeutralButton("Get Turnip Drivers (GitHub)", (d, w) ->
                        VibeDriverHub.showDriverHubDialog(activity, installedDriverId -> {
                            applyPresetToShortcut(activity, shortcut, preset, installedDriverId);
                            Toast.makeText(activity,
                                    "Applied " + installedDriverId + " to " + shortcut.name + "!",
                                    Toast.LENGTH_LONG).show();
                            if (launchAction != null) launchAction.run();
                        }));

        if (launchAction != null) {
            builder.setNegativeButton("Play As-Is", (d, w) -> launchAction.run());
        } else {
            builder.setNegativeButton(android.R.string.cancel, null);
        }
        builder.show();
    }
}
