package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.contentdialog.ControllerAssignmentDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Custom GameHub-style slide-over "VIBE Command Center" replacing Winlator Cmod's generic drawer.
 * Provides live S24 Ultra Performance Modes, Frame Generation (Async Smooth / OptiScaler FSR 3),
 * Wine FSR + vkBasalt CAS Sharpening, Adreno 750 Turnip GMEM/Sysmem & FEXCore Fast-Math tuning,
 * Unified VRAM Ceiling, FPS Thermal Cap, Turnip Driver Hub, and Controller tools.
 */
public final class VibeCommandCenter {
    private static final String OPTISCALER_API =
            "https://api.github.com/repos/cdozdil/OptiScaler/releases/latest";

    private VibeCommandCenter() {}

    public static void show(Activity activity, Runnable onChanged) {
        if (activity == null || activity.isFinishing()) return;

        Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Context ctx = activity;
        LinearLayout scrim = new LinearLayout(ctx);
        scrim.setOrientation(LinearLayout.HORIZONTAL);
        scrim.setGravity(Gravity.END);
        scrim.setBackgroundColor(Color.parseColor("#8804070E"));
        scrim.setOnClickListener(v -> dialog.dismiss());

        // Slide-over right-hand gaming command panel
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        panel.setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 16));

        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#F50A101E"), Color.parseColor("#F50E162B")}
        );
        panelBg.setCornerRadii(new float[]{dp(ctx, 20), dp(ctx, 20), 0, 0, 0, 0, dp(ctx, 20), dp(ctx, 20)});
        panelBg.setStroke(dp(ctx, 1), Color.parseColor("#5500E5FF"));
        panel.setBackground(panelBg);

        int panelW = Math.min(dp(ctx, 430), (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.72f));
        scrim.addView(panel, new LinearLayout.LayoutParams(panelW, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                content.removeAllViews();
                populateContent(activity, dialog, content, this, onChanged);
            }
        };
        rebuild.run();

        dialog.setContentView(scrim, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }

        // Smooth slide-in animation
        panel.setTranslationX(panelW);
        dialog.show();
        panel.animate().translationX(0f).setDuration(240L).start();
    }

    private static void populateContent(
            Activity activity,
            Dialog dialog,
            LinearLayout root,
            Runnable refreshPanel,
            Runnable onChanged
    ) {
        Context ctx = activity;

        // 1. Header bar
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(ctx);
        tvTitle.setText("VIBE COMMAND CENTER");
        tvTitle.setTextColor(Color.parseColor("#00E5FF"));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tvTitle.setLetterSpacing(0.12f);
        titleCol.addView(tvTitle);

        S24UMemoryGuard.Snapshot snap = S24UMemoryGuard.sample(ctx);
        double freeRam = snap.availBytes / (1024.0 * 1024.0 * 1024.0);
        double freeDisk = S24UMemoryGuard.getFreeStorageGb();
        TextView tvSub = new TextView(ctx);
        tvSub.setText(String.format(Locale.ENGLISH, "RAM %.1fG FREE  •  STORAGE %.1fG FREE  •  %.0f°C",
                freeRam, Math.max(0.0, freeDisk), snap.batteryTempC));
        tvSub.setTextColor(Color.parseColor("#90A4AE"));
        tvSub.setTextSize(10.5f);
        tvSub.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        titleCol.addView(tvSub);

        head.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnClose = makeChip(ctx, "✕", false, "#33FFFFFF", "#FFFFFF");
        btnClose.setOnClickListener(v -> dialog.dismiss());
        head.addView(btnClose);
        root.addView(head);

        // 2. Section: Performance Profile
        addSectionTitle(ctx, root, "⚡ S24 ULTRA PERFORMANCE PROFILE");
        String perfMode = VibeEnginePrefs.getPerfMode(ctx);
        LinearLayout perfRow = makeRow(ctx);
        addChip(ctx, perfRow, "MAX FPS", "max_fps".equals(perfMode), v -> {
            VibeEnginePrefs.setPerfMode(ctx, "max_fps");
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, perfRow, "BALANCED", "balanced".equals(perfMode), v -> {
            VibeEnginePrefs.setPerfMode(ctx, "balanced");
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, perfRow, "ANTI-OOM", "anti_oom".equals(perfMode), v -> {
            VibeEnginePrefs.setPerfMode(ctx, "anti_oom");
            notifyChanged(refreshPanel, onChanged);
        });
        root.addView(perfRow);

        // 3. Section: Frame Generation & Upscaling
        addSectionTitle(ctx, root, "🎞 FRAME GENERATION & UPSCALING");
        String fgMode = VibeEnginePrefs.getFrameGenMode(ctx);
        LinearLayout fgRow = makeRow(ctx);
        addChip(ctx, fgRow, "OFF", "off".equals(fgMode), v -> {
            VibeEnginePrefs.setFrameGenMode(ctx, "off");
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, fgRow, "ASYNC SMOOTH", "async_smooth".equals(fgMode), v -> {
            VibeEnginePrefs.setFrameGenMode(ctx, "async_smooth");
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, fgRow, "FSR 3 (OPTISCALER)", "fsr3_optiscaler".equals(fgMode), v -> {
            VibeEnginePrefs.setFrameGenMode(ctx, "fsr3_optiscaler");
            notifyChanged(refreshPanel, onChanged);
        });
        root.addView(fgRow);

        LinearLayout fsrRow = makeRow(ctx);
        boolean casOn = VibeEnginePrefs.isUpscalingCas(ctx);
        addChip(ctx, fsrRow, casOn ? "✓ WINE FSR + CAS SHARPEN: ON" : "WINE FSR + CAS SHARPEN: OFF", casOn, v -> {
            VibeEnginePrefs.setUpscalingCas(ctx, !casOn);
            notifyChanged(refreshPanel, onChanged);
        });
        root.addView(fsrRow);

        TextView btnOpti = makeActionRowButton(ctx, "⬇ Download OptiScaler FSR 3 Frame Gen (GitHub)", "#249D4EDD", "#AA9D4EDD");
        btnOpti.setOnClickListener(v -> downloadOptiScaler(activity));
        root.addView(btnOpti);

        // 4. Section: Adreno 750 & FEXCore Driver Optimizer
        addSectionTitle(ctx, root, "🔧 ADRENO 750 TURNIP & FEXCORE TUNER");
        boolean gmem = VibeEnginePrefs.isTurnipGmem(ctx);
        LinearLayout drvRow = makeRow(ctx);
        addChip(ctx, drvRow, "TURNIP GMEM (FAST)", gmem, v -> {
            VibeEnginePrefs.setTurnipGmem(ctx, true);
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, drvRow, "SYSMEM (SAFE)", !gmem, v -> {
            VibeEnginePrefs.setTurnipGmem(ctx, false);
            notifyChanged(refreshPanel, onChanged);
        });
        root.addView(drvRow);

        boolean fexFast = VibeEnginePrefs.isFexFastMath(ctx);
        LinearLayout fexRow = makeRow(ctx);
        addChip(ctx, fexRow, "FEX FAST-MATH (+FPS)", fexFast, v -> {
            VibeEnginePrefs.setFexFastMath(ctx, true);
            notifyChanged(refreshPanel, onChanged);
        });
        addChip(ctx, fexRow, "FEX STRICT (COMPAT)", !fexFast, v -> {
            VibeEnginePrefs.setFexFastMath(ctx, false);
            notifyChanged(refreshPanel, onChanged);
        });
        root.addView(fexRow);

        // 5. Section: Unified VRAM Cap & FPS Thermal Limiter
        addSectionTitle(ctx, root, "🧠 UNIFIED VRAM CAP (12 GB S24U)");
        int vram = VibeEnginePrefs.getVramCapMb(ctx);
        LinearLayout vramRow = makeRow(ctx);
        int[] vramOpts = new int[]{3072, 3584, 4096, 5120};
        String[] vramLabels = new String[]{"3.0 GB", "3.5 GB", "4.0 GB", "5.0 GB"};
        for (int i = 0; i < vramOpts.length; i++) {
            final int mb = vramOpts[i];
            addChip(ctx, vramRow, vramLabels[i], vram == mb, v -> {
                VibeEnginePrefs.setVramCapMb(ctx, mb);
                notifyChanged(refreshPanel, onChanged);
            });
        }
        root.addView(vramRow);

        addSectionTitle(ctx, root, "🌡 FPS THERMAL LIMITER");
        int fps = VibeEnginePrefs.getFpsCap(ctx);
        LinearLayout fpsRow = makeRow(ctx);
        int[] fpsOpts = new int[]{30, 40, 45, 60, 0};
        String[] fpsLabels = new String[]{"30", "40", "45", "60", "MAX"};
        for (int i = 0; i < fpsOpts.length; i++) {
            final int cap = fpsOpts[i];
            addChip(ctx, fpsRow, fpsLabels[i], fps == cap, v -> {
                VibeEnginePrefs.setFpsCap(ctx, cap);
                notifyChanged(refreshPanel, onChanged);
            });
        }
        root.addView(fpsRow);

        // 6. Section: Tools & Drivers
        addSectionTitle(ctx, root, "🛠 DRIVERS & CONTROLS");
        TextView btnDrivers = makeActionRowButton(ctx, "⬇ VIBE S24U Turnip Driver Hub (GitHub)", "#2600E5FF", "#8800E5FF");
        btnDrivers.setOnClickListener(v -> {
            dialog.dismiss();
            VibeDriverHub.showDriverHubDialog(activity, id -> {
                if (onChanged != null) onChanged.run();
            });
        });
        root.addView(btnDrivers);

        TextView btnControllers = makeActionRowButton(ctx, "🎮 Controller Assignment & Gamepad", "#1FFFFFFF", "#44FFFFFF");
        btnControllers.setOnClickListener(v -> {
            dialog.dismiss();
            ControllerAssignmentDialog.show(activity);
        });
        root.addView(btnControllers);

        TextView btnInput = makeActionRowButton(ctx, "🕹 Touch Input Controls & Profiles", "#1FFFFFFF", "#44FFFFFF");
        btnInput.setOnClickListener(v -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                openDrawerItem((MainActivity) activity, R.id.main_menu_input_controls);
            }
        });
        root.addView(btnInput);

        TextView btnContents = makeActionRowButton(ctx, "📦 Installed Runtimes (Wine / FEX / DXVK)", "#1FFFFFFF", "#44FFFFFF");
        btnContents.setOnClickListener(v -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                openDrawerItem((MainActivity) activity, R.id.main_menu_contents);
            }
        });
        root.addView(btnContents);

        TextView btnSettings = makeActionRowButton(ctx, "⚙ Engine Settings", "#1FFFFFFF", "#44FFFFFF");
        btnSettings.setOnClickListener(v -> {
            dialog.dismiss();
            if (activity instanceof MainActivity) {
                openDrawerItem((MainActivity) activity, R.id.main_menu_settings);
            }
        });
        root.addView(btnSettings);
    }

    private static void openDrawerItem(MainActivity activity, int menuId) {
        try {
            com.google.android.material.navigation.NavigationView nav = activity.findViewById(R.id.NavigationView);
            if (nav != null && nav.getMenu().findItem(menuId) != null) {
                activity.onNavigationItemSelected(nav.getMenu().findItem(menuId));
            }
        } catch (Throwable ignored) {}
    }

    private static void downloadOptiScaler(Activity activity) {
        ProgressDialog progress = new ProgressDialog(activity);
        progress.setMessage("Fetching latest OptiScaler FSR 3 Frame Gen from GitHub...");
        progress.setCancelable(false);
        progress.show();

        Executors.newSingleThreadExecutor().execute(() -> {
            String resultMsg;
            try {
                OkHttpClient client = new OkHttpClient();
                Request req = new Request.Builder()
                        .url(OPTISCALER_API)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "VIBE-S24U-GameHub")
                        .build();
                String downloadUrl = null;
                String assetName = null;
                try (Response resp = client.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new Exception("GitHub returned HTTP " + resp.code());
                    }
                    JSONObject rel = new JSONObject(resp.body().string());
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.optJSONObject(i);
                            if (a == null) continue;
                            String name = a.optString("name", "");
                            if (name.endsWith(".7z") || name.endsWith(".zip")) {
                                assetName = name;
                                downloadUrl = a.optString("browser_download_url", "");
                                if (name.endsWith(".zip")) break;
                            }
                        }
                    }
                }
                if (downloadUrl == null || downloadUrl.isEmpty()) {
                    throw new Exception("No OptiScaler archive found in latest release.");
                }

                File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VIBE_FSR3_FrameGen");
                if (!outDir.exists()) outDir.mkdirs();
                File outFile = new File(outDir, assetName);

                Request dlReq = new Request.Builder()
                        .url(downloadUrl)
                        .header("User-Agent", "VIBE-S24U-GameHub")
                        .build();
                try (Response dlResp = client.newCall(dlReq).execute()) {
                    if (!dlResp.isSuccessful() || dlResp.body() == null) {
                        throw new Exception("Download failed: HTTP " + dlResp.code());
                    }
                    try (InputStream in = dlResp.body().byteStream();
                         FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                }

                VibeEnginePrefs.setFrameGenMode(activity, "fsr3_optiscaler");
                resultMsg = "Downloaded " + assetName + " to Downloads/VIBE_FSR3_FrameGen/!\n\n"
                        + "Extract it into your RDR2 or Spider-Man game folder (rename OptiScaler.dll -> dxgi.dll) and enable FSR 3 Frame Gen in-game.";
            } catch (Exception e) {
                resultMsg = "OptiScaler download failed: " + e.getMessage();
            }

            final String msg = resultMsg;
            activity.runOnUiThread(() -> {
                if (progress.isShowing()) progress.dismiss();
                if (!activity.isFinishing()) {
                    Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private static void notifyChanged(Runnable refreshPanel, Runnable onChanged) {
        if (refreshPanel != null) refreshPanel.run();
        if (onChanged != null) onChanged.run();
    }

    private static void addSectionTitle(Context ctx, LinearLayout parent, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#B0BEC5"));
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setLetterSpacing(0.10f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 14);
        lp.bottomMargin = dp(ctx, 6);
        parent.addView(tv, lp);
    }

    private static LinearLayout makeRow(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        row.setLayoutParams(lp);
        return row;
    }

    private static void addChip(Context ctx, LinearLayout row, String label, boolean active, View.OnClickListener click) {
        TextView chip = makeChip(ctx, label, active, "#2E00E5FF", "#00E5FF");
        chip.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) lp.leftMargin = dp(ctx, 6);
        row.addView(chip, lp);
    }

    private static TextView makeChip(Context ctx, String label, boolean active, String activeFill, String activeStroke) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setPadding(dp(ctx, 8), dp(ctx, 9), dp(ctx, 8), dp(ctx, 9));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 10));
        if (active) {
            bg.setColor(Color.parseColor(activeFill));
            bg.setStroke(dp(ctx, 1), Color.parseColor(activeStroke));
            tv.setTextColor(Color.WHITE);
        } else {
            bg.setColor(Color.parseColor("#16FFFFFF"));
            bg.setStroke(dp(ctx, 1), Color.parseColor("#24FFFFFF"));
            tv.setTextColor(Color.parseColor("#90A4AE"));
        }
        tv.setBackground(bg);
        return tv;
    }

    private static TextView makeActionRowButton(Context ctx, String label, String fillHex, String strokeHex) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 12));
        bg.setColor(Color.parseColor(fillHex));
        bg.setStroke(dp(ctx, 1), Color.parseColor(strokeHex));
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static int dp(Context ctx, int val) {
        return Math.round(val * ctx.getResources().getDisplayMetrics().density);
    }
}
