package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * GameHub-style Game .EXE / Alternate Launcher Editor + 1-Tap RDR2 Black-Screen Fixer.
 * Lets users browse phone storage or container C:\ to select any executable (e.g. Launcher.exe
 * or RDR2.exe), hook a secondary executable with delay, configure launch arguments (-vulkan
 * -ignorepipelinecache), and write an S24 Ultra Vulkan system.xml to fix RDR2 black screens.
 */
public final class VibeShortcutEditor {
    public static final String RDR2_VULKAN_ARGS = "-vulkan -ignorepipelinecache -USEALLAVAILABLECORES -cpuLoadRebalancing";

    private VibeShortcutEditor() {}

    public static void showAddGameDialog(Activity activity, Container container, Runnable onSaved) {
        if (activity == null || container == null) return;
        showEditorDialog(activity, container, null, onSaved);
    }

    public static void showEditShortcutDialog(Activity activity, Shortcut shortcut, Runnable onSaved) {
        if (activity == null || shortcut == null || shortcut.container == null) return;
        showEditorDialog(activity, shortcut.container, shortcut, onSaved);
    }

    private static void showEditorDialog(Activity activity, Container container, Shortcut existing, Runnable onSaved) {
        float d = activity.getResources().getDisplayMetrics().density;

        ScrollView scroll = new ScrollView(activity);
        scroll.setBackgroundColor(Color.parseColor("#0B1020"));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(18 * d);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView header = new TextView(activity);
        header.setText(existing != null ? "EDIT GAME & LAUNCHER .EXE" : "ADD GAME / LAUNCHER .EXE");
        header.setTextColor(Color.parseColor("#00E5FF"));
        header.setTextSize(15f);
        header.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        header.setLetterSpacing(0.08f);
        root.addView(header);

        TextView sub = new TextView(activity);
        sub.setText("Container: " + container.getName() + " — pick Launcher.exe, RDR2.exe, or hook a secondary launcher.");
        sub.setTextColor(Color.parseColor("#90A4AE"));
        sub.setTextSize(11f);
        sub.setPadding(0, Math.round(4 * d), 0, Math.round(12 * d));
        root.addView(sub);

        // 1. Game Title
        root.addView(makeLabel(activity, "GAME TITLE", d));
        EditText etTitle = makeInput(activity, "e.g. Red Dead Redemption 2", d);
        if (existing != null && existing.name != null) etTitle.setText(existing.name);
        root.addView(etTitle);

        // 2. Main Executable (.exe) + Browse button
        root.addView(makeLabel(activity, "MAIN EXECUTABLE (.EXE / LAUNCHER.EXE)", d));
        LinearLayout mainExeRow = new LinearLayout(activity);
        mainExeRow.setOrientation(LinearLayout.HORIZONTAL);
        mainExeRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText etMainExe = makeInput(activity, "D:\\RDR2\\Launcher.exe", d);
        if (existing != null && existing.path != null) etMainExe.setText(existing.path);
        mainExeRow.addView(etMainExe, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnBrowseMain = makeActionChip(activity, "📁 BROWSE", "#2800E5FF", "#00E5FF", d);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = Math.round(8 * d);
        mainExeRow.addView(btnBrowseMain, bLp);
        root.addView(mainExeRow);

        btnBrowseMain.setOnClickListener(v -> showExeBrowser(activity, container, pickedFile -> {
            String dosPath = toWineDosPath(container, pickedFile);
            etMainExe.setText(dosPath);
            if (etTitle.getText().toString().trim().isEmpty()) {
                etTitle.setText(inferNiceGameName(pickedFile));
            }
        }));

        // 3. Launch Arguments + Quick RDR2 Vulkan Fix Chip
        root.addView(makeLabel(activity, "LAUNCH ARGUMENTS (OPTIONAL)", d));
        EditText etArgs = makeInput(activity, "-vulkan -ignorepipelinecache", d);
        if (existing != null) etArgs.setText(existing.getExtra("execArgs", ""));
        root.addView(etArgs);

        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(0, Math.round(6 * d), 0, Math.round(4 * d));

        TextView chipRdr2 = makeActionChip(activity, "⚡ RDR2 VULKAN FIX ARGS", "#28FF6D00", "#FF6D00", d);
        chipRdr2.setOnClickListener(v -> {
            etArgs.setText(RDR2_VULKAN_ARGS);
            Toast.makeText(activity, "Added RDR2 Vulkan anti-black-screen flags!", Toast.LENGTH_SHORT).show();
        });
        chipRow.addView(chipRdr2);

        TextView chipWin = makeActionChip(activity, "+ -windowed", "#22FFFFFF", "#80DEEA", d);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.leftMargin = Math.round(8 * d);
        chipWin.setOnClickListener(v -> {
            String cur = etArgs.getText().toString().trim();
            if (!cur.contains("-windowed")) {
                etArgs.setText(cur.isEmpty() ? "-windowed" : (cur + " -windowed"));
            }
        });
        chipRow.addView(chipWin, wLp);
        root.addView(chipRow);

        // 4. Secondary / Hook Executable + Delay
        root.addView(makeLabel(activity, "SECONDARY / HOOK LAUNCHER .EXE (OPTIONAL)", d));
        LinearLayout secExeRow = new LinearLayout(activity);
        secExeRow.setOrientation(LinearLayout.HORIZONTAL);
        secExeRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText etSecExe = makeInput(activity, "Optional 2nd .exe to hook/launch", d);
        if (existing != null) etSecExe.setText(existing.getExtra("secondaryExec", ""));
        secExeRow.addView(etSecExe, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnBrowseSec = makeActionChip(activity, "📁 BROWSE", "#249D4EDD", "#C77DFF", d);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = Math.round(8 * d);
        secExeRow.addView(btnBrowseSec, sLp);
        root.addView(secExeRow);

        btnBrowseSec.setOnClickListener(v -> showExeBrowser(activity, container, pickedFile ->
                etSecExe.setText(toWineDosPath(container, pickedFile))));

        root.addView(makeLabel(activity, "SECONDARY HOOK DELAY (SECONDS)", d));
        EditText etDelay = makeInput(activity, "0", d);
        etDelay.setInputType(InputType.TYPE_CLASS_NUMBER);
        etDelay.setText(existing != null ? existing.getExtra("execDelay", "0") : "0");
        root.addView(etDelay);

        // 5. Dedicated 1-Tap RDR2 Black-Screen Fix Button
        TextView btnRdr2Fix = makeActionChip(activity,
                "🛠 1-TAP FIX RDR2 BLACK SCREEN (VULKAN system.xml + SAFE FEX/TURNIP)",
                "#33FF6D00", "#FF9100", d);
        btnRdr2Fix.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fixLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fixLp.topMargin = Math.round(14 * d);
        root.addView(btnRdr2Fix, fixLp);

        btnRdr2Fix.setOnClickListener(v -> {
            applyRdr2BlackScreenFix(activity, container, existing);
            etArgs.setText(RDR2_VULKAN_ARGS);
        });

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(scroll)
                .setPositiveButton("SAVE GAME", null)
                .setNegativeButton("CANCEL", null)
                .create();

        dialog.setOnShowListener(dIf -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = etTitle.getText().toString().trim();
            String mainExe = etMainExe.getText().toString().trim();
            String execArgs = etArgs.getText().toString().trim();
            String secExe = etSecExe.getText().toString().trim();
            String delayStr = etDelay.getText().toString().trim();
            if (delayStr.isEmpty()) delayStr = "0";

            if (mainExe.isEmpty()) {
                Toast.makeText(activity, "Please select or enter a .exe path first.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (title.isEmpty()) {
                title = FileUtils.getBasename(mainExe.replace('\\', '/'));
            }

            boolean ok = saveShortcutDesktopFile(activity, container, existing, title, mainExe, execArgs, secExe, delayStr);
            if (ok) {
                Toast.makeText(activity, "Saved game launcher: " + title, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (onSaved != null) onSaved.run();
            } else {
                Toast.makeText(activity, "Could not save .desktop shortcut.", Toast.LENGTH_LONG).show();
            }
        }));

        dialog.show();
    }

    /**
     * Applies the complete S24 Ultra RDR2 Black-Screen Fix:
     * 1) Writes Vulkan-mode system.xml (960x544 windowed, asyncCompute OFF, low shadows/water)
     * 2) Forces Turnip SYSMEM + Safe Accurate FEXCore (fixes RDR2/Launcher.exe init deadlocks)
     * 3) Sets MESA_VK_WSI_PRESENT_MODE=fifo & -vulkan -ignorepipelinecache
     */
    public static void applyRdr2BlackScreenFix(Context context, Container container, Shortcut shortcut) {
        if (context == null || container == null) return;

        // 1. Write S24 Ultra Vulkan system.xml inside container Wine Documents (both xuser and Public)
        String systemXml =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<rage__fwuiSystemSettingsCollection>\n" +
                "  <version value=\"37\" />\n" +
                "  <configSource>kSettingsConfig_Auto</configSource>\n" +
                "  <graphics>\n" +
                "    <tessellation>kSettingLevel_Low</tessellation>\n" +
                "    <shadowQuality>kSettingLevel_Low</shadowQuality>\n" +
                "    <farShadowQuality>kSettingLevel_Low</farShadowQuality>\n" +
                "    <reflectionQuality>kSettingLevel_Low</reflectionQuality>\n" +
                "    <mirrorQuality>kSettingLevel_Low</mirrorQuality>\n" +
                "    <ssao>kSettingLevel_Low</ssao>\n" +
                "    <textureQuality>kSettingLevel_Medium</textureQuality>\n" +
                "    <particleQuality>kSettingLevel_Low</particleQuality>\n" +
                "    <waterQuality>kSettingLevel_Custom</waterQuality>\n" +
                "    <volumetricsQuality>kSettingLevel_Custom</volumetricsQuality>\n" +
                "    <lightingQuality>kSettingLevel_Low</lightingQuality>\n" +
                "    <ambientLightingQuality>kSettingLevel_Low</ambientLightingQuality>\n" +
                "    <anisotropicFiltering value=\"0\" />\n" +
                "    <taa>kSettingLevel_Low</taa>\n" +
                "    <fxaaEnabled value=\"false\" />\n" +
                "    <msaa value=\"0\" />\n" +
                "    <reflectionMSAA value=\"0\" />\n" +
                "    <ssaoFullScreenEnabled value=\"false\" />\n" +
                "    <waterRefraction>kSettingLevel_Low</waterRefraction>\n" +
                "    <waterReflection>kSettingLevel_Low</waterReflection>\n" +
                "    <waterSimulationQuality value=\"0\" />\n" +
                "    <waterPhysicsQuality value=\"0\" />\n" +
                "    <volumetricsRaymarchResolutionUnclamped value=\"false\" />\n" +
                "    <volumetricsLightingQuality>kSettingLevel_Low</volumetricsLightingQuality>\n" +
                "    <volumetricsRaymarchQuality>kSettingLevel_Low</volumetricsRaymarchQuality>\n" +
                "    <shadowSoftShadows>kSettingLevel_Low</shadowSoftShadows>\n" +
                "    <particleLightingQuality>kSettingLevel_Low</particleLightingQuality>\n" +
                "    <grassShadows>kSettingLevel_Low</grassShadows>\n" +
                "    <longShadows value=\"false\" />\n" +
                "    <treeTessellationEnabled value=\"false\" />\n" +
                "    <decalQuality>kSettingLevel_Low</decalQuality>\n" +
                "    <furDisplayQuality>kSettingLevel_Low</furDisplayQuality>\n" +
                "    <sharpenIntensity value=\"0.500000\" />\n" +
                "    <motionBlur value=\"false\" />\n" +
                "  </graphics>\n" +
                "  <advancedGraphics>\n" +
                "    <API>kSettingAPI_Vulkan</API>\n" +
                "    <locked value=\"false\" />\n" +
                "    <asyncComputeEnabled value=\"false\" />\n" +
                "    <transferQueuesEnabled value=\"false\" />\n" +
                "    <shadowGrassShadows>kSettingLevel_Low</shadowGrassShadows>\n" +
                "    <shadowParticleShadows value=\"false\" />\n" +
                "    <shadowLongShadows value=\"false\" />\n" +
                "    <directionalShadowsAlpha value=\"false\" />\n" +
                "    <worldHeightShadowQuality value=\"0.000000\" />\n" +
                "    <directionalScreenSpaceShadowQuality value=\"0.000000\" />\n" +
                "    <ambientMaskVolumesHighPrecision value=\"false\" />\n" +
                "    <scatteringVolumeQuality>kSettingLevel_Low</scatteringVolumeQuality>\n" +
                "    <volumetricsRaymarchQuality>kSettingLevel_Low</volumetricsRaymarchQuality>\n" +
                "    <volumetricsLightingQuality>kSettingLevel_Low</volumetricsLightingQuality>\n" +
                "    <volumetricsRaymarchResolutionUnclamped value=\"false\" />\n" +
                "    <terrainShadowQuality>kSettingLevel_Low</terrainShadowQuality>\n" +
                "    <damageModelsDisabled value=\"false\" />\n" +
                "    <moreBasedLighting value=\"false\" />\n" +
                "    <deepsurfaceQuality>kSettingLevel_Low</deepsurfaceQuality>\n" +
                "  </advancedGraphics>\n" +
                "  <video>\n" +
                "    <adapterIndex value=\"0\" />\n" +
                "    <outputIndex value=\"0\" />\n" +
                "    <resolutionIndex value=\"0\" />\n" +
                "    <screenWidth value=\"960\" />\n" +
                "    <screenHeight value=\"544\" />\n" +
                "    <refreshRateIndex value=\"0\" />\n" +
                "    <refreshRateNumerator value=\"60\" />\n" +
                "    <refreshRateDenominator value=\"1\" />\n" +
                "    <windowed value=\"1\" />\n" +
                "    <vSync value=\"0\" />\n" +
                "    <tripleBuffered value=\"false\" />\n" +
                "    <pauseOnFocusLoss value=\"false\" />\n" +
                "    <constrainMousePointer value=\"false\" />\n" +
                "  </video>\n" +
                "  <system>\n" +
                "    <numBytesPerReplayBlock value=\"9000000\" />\n" +
                "    <numReplayBlocks value=\"36\" />\n" +
                "    <maxSizeOfStreamingReplay value=\"1024\" />\n" +
                "    <maxFileStoreSize value=\"65536\" />\n" +
                "  </system>\n" +
                "</rage__fwuiSystemSettingsCollection>\n";

        try {
            File rootDir = container.getRootDir();
            if (rootDir != null) {
                String[] userFolders = new String[]{"xuser", "Public"};
                for (String u : userFolders) {
                    File settingsDir = new File(rootDir,
                            ".wine/drive_c/users/" + u + "/Documents/Rockstar Games/Red Dead Redemption 2/Settings");
                    settingsDir.mkdirs();
                    FileUtils.writeString(new File(settingsDir, "system.xml"), systemXml);
                }
            }
        } catch (Throwable ignored) {}

        // 2. Apply safe Turnip SYSMEM + Safe FEXCore + FIFO Vulkan WSI to container
        EnvVars env = new EnvVars(container.getEnvVars());
        env.put("TU_DEBUG", "noconform,sysmem");
        env.put("MESA_VK_WSI_PRESENT_MODE", "fifo");
        env.put("FEX_TSOENABLED", "1");
        env.put("FEX_HALFBARRIERTSOENABLED", "0");
        env.put("FEX_X87REDUCEDPRECISION", "0");
        env.put("FEX_MULTIBLOCK", "0");
        env.put("WINE_CPU_TOPOLOGY", "6:2,3,4,5,6,7");
        env.put("UTIL_LAYER_VMEM_MAX_SIZE", "3584");
        env.put("DXVK_FRAME_RATE", "30");
        container.setEnvVars(env.toString());
        container.setDXWrapper("dxvk");
        container.setShowFPS(true);
        container.setFullscreenStretched(true);
        container.saveData();

        // 3. Switch global VIBE Engine toggles to safe mode so they don't re-enable GMEM/Fast-Math
        VibeEnginePrefs.setTurnipGmem(context, false);
        VibeEnginePrefs.setFexFastMath(context, false);
        VibeEnginePrefs.setUpscalingCas(context, false);
        VibeEnginePrefs.setVramCapMb(context, 3584);

        // 4. Update shortcut if provided
        if (shortcut != null) {
            shortcut.putExtra("execArgs", RDR2_VULKAN_ARGS);
            shortcut.putExtra("dxwrapper", "dxvk");
            shortcut.putExtra("envVars", env.toString());
            shortcut.saveData();
        }

        Toast.makeText(context,
                "RDR2 Black-Screen Fix applied! (Vulkan system.xml + Turnip SYSMEM + Safe FEX)",
                Toast.LENGTH_LONG).show();
    }

    private static boolean saveShortcutDesktopFile(Context context, Container container, Shortcut existing,
                                                   String title, String mainExeDosPath, String execArgs,
                                                   String secExe, String delayStr) {
        try {
            File desktopDir = container.getDesktopDir();
            if (!desktopDir.exists()) desktopDir.mkdirs();

            String safeFileName = title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (safeFileName.isEmpty()) safeFileName = "Game";

            File desktopFile = (existing != null && existing.file != null)
                    ? existing.file
                    : new File(desktopDir, safeFileName + ".desktop");

            String filesDir = context.getFilesDir().getAbsolutePath();
            String genericHomePath = filesDir + "/imagefs/home/xuser";
            String winePrefix = genericHomePath + "/.wine/dosdevices/z:" + genericHomePath + "/.wine";

            String normalizedDos = mainExeDosPath.replace('/', '\\');
            // Winlator Shortcut.java runs StringUtils.unescape() on the Exec target (4 backslashes -> 1 backslash)
            String escapedTargetPath = normalizedDos.replace("\\", "\\\\\\\\");
            String execCommand = "env WINEPREFIX=\"" + winePrefix + "\" wine " + escapedTargetPath;

            String wmClass = FileUtils.getName(normalizedDos.replace('\\', '/'));

            // Preserve any existing [Extra Data] keys if editing
            StringBuilder extraBlock = new StringBuilder();
            extraBlock.append("container_id=").append(container.id).append("\n");
            if (!execArgs.isEmpty()) extraBlock.append("execArgs=").append(execArgs).append("\n");
            if (!secExe.isEmpty()) extraBlock.append("secondaryExec=").append(secExe).append("\n");
            if (!delayStr.isEmpty() && !"0".equals(delayStr)) extraBlock.append("execDelay=").append(delayStr).append("\n");
            extraBlock.append("fullscreenStretched=1\n");

            if (existing != null) {
                String[] preserveKeys = new String[]{
                        "screenSize", "graphicsDriver", "graphicsDriverConfig",
                        "dxwrapper", "dxwrapperConfig", "audioDriver", "emulator",
                        "cpuList", "envVars", "vibeOptimized", "controlsProfile",
                        "disableXinput", "customIconPath", "customCoverArtPath"
                };
                for (String k : preserveKeys) {
                    String val = existing.getExtra(k, "");
                    if (!val.isEmpty()) {
                        extraBlock.append(k).append("=").append(val).append("\n");
                    }
                }
            }

            String content =
                    "[Desktop Entry]\n" +
                    "Name=" + title + "\n" +
                    "Exec=" + execCommand + "\n" +
                    "Type=Application\n" +
                    "StartupNotify=true\n" +
                    "Icon=\n" +
                    "StartupWMClass=" + wmClass + "\n\n" +
                    "[Extra Data]\n" +
                    extraBlock.toString();

            FileUtils.writeString(desktopFile, content);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private interface OnExePicked {
        void onPicked(File file);
    }

    private static void showExeBrowser(Activity activity, Container container, OnExePicked callback) {
        File startDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (startDir == null || !startDir.isDirectory()) {
            startDir = Environment.getExternalStorageDirectory();
        }
        browseDirectory(activity, container, startDir, callback);
    }

    private static void browseDirectory(Activity activity, Container container, File dir, OnExePicked callback) {
        if (dir == null || !dir.isDirectory()) {
            Toast.makeText(activity, "Cannot open folder — check Storage permission.", Toast.LENGTH_SHORT).show();
            return;
        }

        List<String> labels = new ArrayList<>();
        List<File> targets = new ArrayList<>();

        // Quick shortcuts at top
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File extRoot = Environment.getExternalStorageDirectory();
        File driveC = new File(container.getRootDir(), ".wine/drive_c");

        labels.add("⬆ .. (Parent Folder)");
        targets.add(dir.getParentFile() != null ? dir.getParentFile() : dir);

        if (downloads != null && downloads.isDirectory() && !dir.equals(downloads)) {
            labels.add("📥 Jump to Downloads (D:\\)");
            targets.add(downloads);
        }
        if (extRoot != null && extRoot.isDirectory() && !dir.equals(extRoot)) {
            labels.add("📱 Jump to Internal Storage (Z:\\)");
            targets.add(extRoot);
        }
        if (driveC.isDirectory() && !dir.equals(driveC)) {
            labels.add("💿 Jump to Container C:\\");
            targets.add(driveC);
        }

        File[] children = dir.listFiles();
        if (children != null) {
            Arrays.sort(children, Comparator.comparing((File f) -> !f.isDirectory())
                    .thenComparing(f -> f.getName().toLowerCase(Locale.ENGLISH)));
            for (File f : children) {
                String name = f.getName();
                if (name.startsWith(".")) continue;
                if (f.isDirectory()) {
                    labels.add("📁 " + name + "/");
                    targets.add(f);
                } else {
                    String lower = name.toLowerCase(Locale.ENGLISH);
                    if (lower.endsWith(".exe") || lower.endsWith(".bat") || lower.endsWith(".lnk")) {
                        labels.add("🎮 " + name);
                        targets.add(f);
                    }
                }
            }
        }

        new AlertDialog.Builder(activity)
                .setTitle("Pick .EXE: " + dir.getAbsolutePath())
                .setItems(labels.toArray(new CharSequence[0]), (d, which) -> {
                    File chosen = targets.get(which);
                    if (chosen.isDirectory()) {
                        browseDirectory(activity, container, chosen, callback);
                    } else {
                        callback.onPicked(chosen);
                    }
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private static String toWineDosPath(Container container, File file) {
        String abs = file.getAbsolutePath();
        File driveC = new File(container.getRootDir(), ".wine/drive_c");
        String cPrefix = driveC.getAbsolutePath();
        if (abs.startsWith(cPrefix)) {
            return "C:" + abs.substring(cPrefix.length()).replace('/', '\\');
        }
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (downloads != null) {
            String dPrefix = downloads.getAbsolutePath();
            if (abs.startsWith(dPrefix)) {
                return "D:" + abs.substring(dPrefix.length()).replace('/', '\\');
            }
        }
        return "Z:" + abs.replace('/', '\\');
    }

    private static String inferNiceGameName(File exeFile) {
        String base = FileUtils.getBasename(exeFile.getName());
        String lower = base.toLowerCase(Locale.ENGLISH);
        if (lower.equals("launcher") || lower.equals("play") || lower.equals("start") || lower.equals("game")) {
            File parent = exeFile.getParentFile();
            if (parent != null && parent.getName() != null && !parent.getName().isEmpty()) {
                return parent.getName();
            }
        }
        return base;
    }

    private static TextView makeLabel(Context ctx, String text, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#80DEEA"));
        tv.setTextSize(10f);
        tv.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        tv.setPadding(0, Math.round(10 * d), 0, Math.round(4 * d));
        return tv;
    }

    private static EditText makeInput(Context ctx, String hint, float d) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#607D8B"));
        et.setTextColor(Color.WHITE);
        et.setTextSize(12.5f);
        et.setSingleLine(true);
        et.setPadding(Math.round(10 * d), Math.round(8 * d), Math.round(10 * d), Math.round(8 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(8 * d);
        bg.setColor(Color.parseColor("#161F36"));
        bg.setStroke(Math.round(1 * d), Color.parseColor("#3800E5FF"));
        et.setBackground(bg);
        return et;
    }

    private static TextView makeActionChip(Context ctx, String text, String fillHex, String strokeHex, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setPadding(Math.round(10 * d), Math.round(8 * d), Math.round(10 * d), Math.round(8 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(10 * d);
        bg.setColor(Color.parseColor(fillHex));
        bg.setStroke(Math.round(1 * d), Color.parseColor(strokeHex));
        tv.setBackground(bg);
        return tv;
    }
}
