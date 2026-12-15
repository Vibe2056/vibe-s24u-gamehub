package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.winlator.cmod.ContainerDetailFragment;
import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.XrActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.ImageFsInstaller;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * GameHub-Lite / Console-style Home Dashboard for VIBE GameHub on Galaxy S24 Ultra.
 * Features animated neon backdrop, horizontal snap game/container cards, spring-animated
 * classic gaming controls, 1-tap RDR2/Spider-Man/AAA quick-create, live RAM/Temp pills,
 * and zero-MB launcher teardown when launching games into :game.
 */
public class VibeConsoleFragment extends Fragment {
    private static final int TAB_ALL = 0;
    private static final int TAB_GAMES = 1;
    private static final int TAB_CONTAINERS = 2;
    private static final int TAB_PRESETS = 3;

    private ContainerManager containerManager;
    private ContentsManager contentsManager;
    private PreloaderDialog preloaderDialog;
    private RecyclerView carousel;
    private ConsoleCardAdapter adapter;
    private TextView tvRamPill;
    private TextView tvBatPill;
    private TextView tvDriverPill;
    private TextView tvSelectedTitle;
    private TextView tvSelectedMeta;
    private TextView btnPlay;
    private TextView btnTune;
    private TextView btnEdit;
    private TextView btnDelete;
    private final TextView[] tabViews = new TextView[4];

    private final List<ConsoleItem> displayedItems = new ArrayList<>();
    private int activeTab = TAB_ALL;
    private int selectedIndex = 0;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable telemetryTick = new Runnable() {
        @Override
        public void run() {
            if (!isAdded()) return;
            refreshTelemetryPills();
            uiHandler.postDelayed(this, 2500L);
        }
    };

    private enum ItemKind { SHORTCUT, CONTAINER, QUICK_PRESET, CUSTOM_CREATE }

    private static final class ConsoleItem {
        final ItemKind kind;
        final String title;
        final String badge;
        final String subtitle;
        final String specs;
        final int gradStart;
        final int gradEnd;
        final Bitmap icon;
        final Shortcut shortcut;
        final Container container;
        final JSONObject presetJson;

        ConsoleItem(ItemKind kind, String title, String badge, String subtitle, String specs,
                    int gradStart, int gradEnd, Bitmap icon, Shortcut shortcut, Container container, JSONObject presetJson) {
            this.kind = kind;
            this.title = title;
            this.badge = badge;
            this.subtitle = subtitle;
            this.specs = specs;
            this.gradStart = gradStart;
            this.gradEnd = gradEnd;
            this.icon = icon;
            this.shortcut = shortcut;
            this.container = container;
            this.presetJson = presetJson;
        }
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(false);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        Context ctx = requireContext();
        preloaderDialog = new PreloaderDialog(requireActivity());
        containerManager = new ContainerManager(ctx);
        contentsManager = new ContentsManager(ctx);
        contentsManager.syncContents();

        FrameLayout root = new FrameLayout(ctx);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. Animated cyberpunk/console backdrop
        root.addView(new VibeBackdropView(ctx), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Main vertical console chrome (Header + Tabs + Carousel + Bottom Action Dock)
        LinearLayout shell = new LinearLayout(ctx);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(18), dp(12), dp(18), dp(14));
        root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        shell.addView(buildHeaderBar(ctx));
        shell.addView(buildTabStrip(ctx));

        // 3. Horizontal GameHub-style Card Carousel
        carousel = new RecyclerView(ctx);
        carousel.setClipToPadding(false);
        carousel.setPadding(dp(6), dp(8), dp(6), dp(8));
        LinearLayoutManager lm = new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false);
        carousel.setLayoutManager(lm);
        adapter = new ConsoleCardAdapter();
        carousel.setAdapter(adapter);
        new LinearSnapHelper().attachToRecyclerView(carousel);

        LinearLayout.LayoutParams carouselLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        carouselLp.topMargin = dp(6);
        shell.addView(carousel, carouselLp);

        // 4. Bottom Classic Gaming Action Dock
        shell.addView(buildActionDock(ctx));

        // Entrance animation
        shell.setAlpha(0f);
        shell.setTranslationY(dp(14));
        shell.animate().alpha(1f).translationY(0f).setDuration(380L).start();

        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        hideLegacyActionBar(true);
        reloadLibrary();
        refreshTelemetryPills();
        uiHandler.removeCallbacks(telemetryTick);
        uiHandler.postDelayed(telemetryTick, 2000L);
    }

    @Override
    public void onPause() {
        uiHandler.removeCallbacks(telemetryTick);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        hideLegacyActionBar(false);
        super.onDestroyView();
    }

    private void hideLegacyActionBar(boolean hide) {
        if (getActivity() instanceof AppCompatActivity) {
            ActionBar bar = ((AppCompatActivity) getActivity()).getSupportActionBar();
            if (bar != null) {
                if (hide) bar.hide();
                else bar.show();
            }
        }
    }

    private View buildHeaderBar(Context ctx) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Left: VIBE Brand + S24 ULTRA chip
        LinearLayout brandBox = new LinearLayout(ctx);
        brandBox.setOrientation(LinearLayout.HORIZONTAL);
        brandBox.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLogo = new TextView(ctx);
        tvLogo.setText("VIBE");
        tvLogo.setTextColor(Color.parseColor("#00E5FF"));
        tvLogo.setTextSize(22f);
        tvLogo.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tvLogo.setLetterSpacing(0.18f);
        brandBox.addView(tvLogo);

        TextView tvDeviceChip = makePill(ctx, "S24 ULTRA · 8 GEN 3", "#1A00E5FF", "#6600E5FF", "#E0F7FA");
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.leftMargin = dp(10);
        brandBox.addView(tvDeviceChip, chipLp);

        header.addView(brandBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Right: Telemetry pills + quick buttons
        LinearLayout rightBar = new LinearLayout(ctx);
        rightBar.setOrientation(LinearLayout.HORIZONTAL);
        rightBar.setGravity(Gravity.CENTER_VERTICAL);

        tvRamPill = makePill(ctx, "RAM --", "#2200E676", "#5500E676", "#00E676");
        tvBatPill = makePill(ctx, "BAT --", "#22B388FF", "#55B388FF", "#D1C4E9");
        tvDriverPill = makePill(ctx, "DRIVERS", "#229D4EDD", "#779D4EDD", "#FFFFFF");
        attachSpringPress(tvDriverPill);
        tvDriverPill.setOnClickListener(v -> VibeDriverHub.showDriverHubDialog(getActivity(), driverId -> {
            refreshTelemetryPills();
            Toast.makeText(ctx, "Driver ready: " + driverId, Toast.LENGTH_SHORT).show();
        }));

        TextView btnAdd = makePill(ctx, "+ ADD", "#3300E5FF", "#AA00E5FF", "#FFFFFF");
        attachSpringPress(btnAdd);
        btnAdd.setOnClickListener(v -> openQuickCreateChooser());

        TextView btnMenu = makePill(ctx, "☰ MENU", "#26FFFFFF", "#55FFFFFF", "#FFFFFF");
        attachSpringPress(btnMenu);
        btnMenu.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).toggleDrawer();
            }
        });

        addWithLeftMargin(rightBar, tvRamPill, 0);
        addWithLeftMargin(rightBar, tvBatPill, 6);
        addWithLeftMargin(rightBar, tvDriverPill, 8);
        addWithLeftMargin(rightBar, btnAdd, 6);
        addWithLeftMargin(rightBar, btnMenu, 6);

        header.addView(rightBar);
        return header;
    }

    private View buildTabStrip(Context ctx) {
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        strip.setLayoutParams(lp);

        String[] names = new String[]{"ALL LIBRARY", "GAMES", "CONTAINERS", "S24U QUICK-CREATE"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView tab = new TextView(ctx);
            tab.setText(names[i]);
            tab.setTextSize(11.5f);
            tab.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            tab.setLetterSpacing(0.08f);
            tab.setPadding(dp(14), dp(7), dp(14), dp(7));
            attachSpringPress(tab);
            tab.setOnClickListener(v -> {
                activeTab = idx;
                selectedIndex = 0;
                updateTabVisuals();
                reloadLibrary();
            });
            tabViews[i] = tab;
            addWithLeftMargin(strip, tab, i == 0 ? 0 : 8);
        }
        updateTabVisuals();
        return strip;
    }

    private void updateTabVisuals() {
        for (int i = 0; i < tabViews.length; i++) {
            boolean active = (i == activeTab);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            if (active) {
                bg.setColor(Color.parseColor("#2E00E5FF"));
                bg.setStroke(dp(1), Color.parseColor("#00E5FF"));
                tabViews[i].setTextColor(Color.WHITE);
            } else {
                bg.setColor(Color.parseColor("#14FFFFFF"));
                bg.setStroke(dp(1), Color.parseColor("#22FFFFFF"));
                tabViews[i].setTextColor(Color.parseColor("#90A4AE"));
            }
            tabViews[i].setBackground(bg);
        }
    }

    private View buildActionDock(Context ctx) {
        LinearLayout dock = new LinearLayout(ctx);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(14), dp(10), dp(14), dp(10));

        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setCornerRadius(dp(16));
        dockBg.setColor(Color.parseColor("#CC0D1322"));
        dockBg.setStroke(dp(1), Color.parseColor("#3300E5FF"));
        dock.setBackground(dockBg);

        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockLp.topMargin = dp(8);
        dock.setLayoutParams(dockLp);

        // Selected item summary
        LinearLayout infoCol = new LinearLayout(ctx);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        tvSelectedTitle = new TextView(ctx);
        tvSelectedTitle.setText("VIBE S24 ULTRA");
        tvSelectedTitle.setTextColor(Color.WHITE);
        tvSelectedTitle.setTextSize(15f);
        tvSelectedTitle.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tvSelectedTitle.setSingleLine(true);
        tvSelectedTitle.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(tvSelectedTitle);

        tvSelectedMeta = new TextView(ctx);
        tvSelectedMeta.setText("Select a game card or create an S24U container");
        tvSelectedMeta.setTextColor(Color.parseColor("#90A4AE"));
        tvSelectedMeta.setTextSize(11f);
        tvSelectedMeta.setSingleLine(true);
        tvSelectedMeta.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(tvSelectedMeta);

        dock.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Tactile gaming action buttons
        btnPlay = makePrimaryPlayButton(ctx, "▶ PLAY");
        btnTune = makeDockButton(ctx, "⚡ AUTO-TUNE", "#269D4EDD", "#AA9D4EDD");
        btnEdit = makeDockButton(ctx, "⚙ CONFIG", "#22FFFFFF", "#55FFFFFF");
        btnDelete = makeDockButton(ctx, "✕ REMOVE", "#26FF5252", "#88FF5252");

        btnPlay.setOnClickListener(v -> handlePrimaryAction());
        btnTune.setOnClickListener(v -> handleAutoTuneAction());
        btnEdit.setOnClickListener(v -> handleEditAction());
        btnDelete.setOnClickListener(v -> handleDeleteAction());

        addWithLeftMargin(dock, btnPlay, 8);
        addWithLeftMargin(dock, btnTune, 8);
        addWithLeftMargin(dock, btnEdit, 8);
        addWithLeftMargin(dock, btnDelete, 8);

        return dock;
    }

    public void reloadLibrary() {
        if (!isAdded()) return;
        Context ctx = requireContext();
        containerManager = new ContainerManager(ctx);
        displayedItems.clear();

        ArrayList<Shortcut> shortcuts = containerManager.loadShortcuts();
        ArrayList<Container> containers = containerManager.getContainers();
        List<JSONObject> presets = S24UProfileManager.loadPresets(ctx);

        if (activeTab == TAB_ALL || activeTab == TAB_GAMES) {
            for (Shortcut s : shortcuts) {
                int[] colors = pickColorsForTitle(s.name);
                String driver = extractVersion(s.getExtra("graphicsDriverConfig", s.container.getGraphicsDriverConfig()));
                String dx = s.getExtra("dxwrapper", s.container.getDXWrapper()).toUpperCase(Locale.ENGLISH);
                String res = s.getExtra("screenSize", s.container.getScreenSize());
                displayedItems.add(new ConsoleItem(
                        ItemKind.SHORTCUT,
                        s.name,
                        "PC GAME",
                        "Container: " + s.container.getName(),
                        driver + " · FEXCORE · " + dx + " · " + res,
                        colors[0], colors[1],
                        s.icon, s, s.container, null
                ));
            }
        }

        if (activeTab == TAB_ALL || activeTab == TAB_CONTAINERS) {
            for (Container c : containers) {
                int[] colors = pickColorsForTitle(c.getName());
                String driver = extractVersion(c.getGraphicsDriverConfig());
                String dx = c.getDXWrapper().toUpperCase(Locale.ENGLISH);
                displayedItems.add(new ConsoleItem(
                        ItemKind.CONTAINER,
                        c.getName(),
                        "CONTAINER #" + c.id,
                        "Windows Bionic ARM64EC Environment",
                        driver + " · " + (c.getEmulator() != null ? c.getEmulator() : "FEXCore") + " · " + dx + " · " + c.getScreenSize(),
                        colors[0], colors[1],
                        null, null, c, null
                ));
            }
        }

        // Always show 1-tap S24U Quick-Create cards when library is empty OR on the Presets tab
        boolean showQuickStart = (activeTab == TAB_PRESETS) || displayedItems.isEmpty();
        if (showQuickStart) {
            for (JSONObject p : presets) {
                String name = p.optString("name", "S24U Preset");
                int[] colors = pickColorsForTitle(name);
                String dx = p.optString("dxwrapper", "dxvk").toUpperCase(Locale.ENGLISH);
                String res = p.optString("screenSize", "1280x720");
                displayedItems.add(new ConsoleItem(
                        ItemKind.QUICK_PRESET,
                        name,
                        "1-TAP S24U SETUP",
                        p.optString("description", "Pre-tuned for Snapdragon 8 Gen 3 & Adreno 750"),
                        "TURNIP · FEXCORE 2507 · " + dx + " · " + res,
                        colors[0], colors[1],
                        null, null, null, p
                ));
            }
            displayedItems.add(new ConsoleItem(
                    ItemKind.CUSTOM_CREATE,
                    "Custom Container",
                    "ADVANCED EDITOR",
                    "Configure Wine, DXVK, VKD3D, Turnip & Drives manually",
                    "BIONIC · ARM64EC · ADRENO 750",
                    Color.parseColor("#1E293B"), Color.parseColor("#0F766E"),
                    null, null, null, null
            ));
        }

        if (selectedIndex >= displayedItems.size()) {
            selectedIndex = Math.max(0, displayedItems.size() - 1);
        }

        adapter.notifyDataSetChanged();
        updateSelectedDock();
    }

    private void updateSelectedDock() {
        if (displayedItems.isEmpty() || selectedIndex < 0 || selectedIndex >= displayedItems.size()) {
            tvSelectedTitle.setText("VIBE S24 ULTRA");
            tvSelectedMeta.setText("Tap + ADD to create your first optimized container");
            btnPlay.setText("+ ADD");
            btnTune.setVisibility(View.GONE);
            btnEdit.setVisibility(View.GONE);
            btnDelete.setVisibility(View.GONE);
            return;
        }

        ConsoleItem item = displayedItems.get(selectedIndex);
        tvSelectedTitle.setText(item.title);
        tvSelectedMeta.setText(item.specs);

        if (item.kind == ItemKind.SHORTCUT || item.kind == ItemKind.CONTAINER) {
            btnPlay.setText("▶ PLAY");
            btnTune.setVisibility(View.VISIBLE);
            btnEdit.setVisibility(View.VISIBLE);
            btnDelete.setVisibility(item.kind == ItemKind.CONTAINER ? View.VISIBLE : View.GONE);
        } else if (item.kind == ItemKind.QUICK_PRESET) {
            btnPlay.setText("+ CREATE NOW");
            btnTune.setVisibility(View.GONE);
            btnEdit.setVisibility(View.GONE);
            btnDelete.setVisibility(View.GONE);
        } else {
            btnPlay.setText("+ OPEN EDITOR");
            btnTune.setVisibility(View.GONE);
            btnEdit.setVisibility(View.GONE);
            btnDelete.setVisibility(View.GONE);
        }
    }

    private void handlePrimaryAction() {
        if (displayedItems.isEmpty()) {
            openQuickCreateChooser();
            return;
        }
        ConsoleItem item = displayedItems.get(selectedIndex);
        switch (item.kind) {
            case SHORTCUT:
                VibeGameAdvisor.checkAndLaunch(getActivity(), item.shortcut, () -> launchShortcut(item.shortcut));
                break;
            case CONTAINER:
                launchContainer(item.container);
                break;
            case QUICK_PRESET:
                ensureImageFsReady(() -> createContainerFromPreset(item.presetJson));
                break;
            case CUSTOM_CREATE:
                ensureImageFsReady(this::openCustomContainerEditor);
                break;
        }
    }

    private void handleAutoTuneAction() {
        if (displayedItems.isEmpty()) return;
        ConsoleItem item = displayedItems.get(selectedIndex);
        if (item.kind == ItemKind.SHORTCUT && item.shortcut != null) {
            VibeGameAdvisor.showAdvisorForShortcut(getActivity(), item.shortcut);
        } else if (item.kind == ItemKind.CONTAINER && item.container != null) {
            S24UProfileManager.showPresetPickerDialog(getContext(), item.container, this::reloadLibrary);
        }
    }

    private void handleEditAction() {
        if (displayedItems.isEmpty()) return;
        ConsoleItem item = displayedItems.get(selectedIndex);
        if (item.kind == ItemKind.CONTAINER && item.container != null) {
            openContainerEditor(item.container.id);
        } else if (item.kind == ItemKind.SHORTCUT && item.shortcut != null) {
            VibeGameAdvisor.showAdvisorForShortcut(getActivity(), item.shortcut);
        }
    }

    private void handleDeleteAction() {
        if (displayedItems.isEmpty()) return;
        ConsoleItem item = displayedItems.get(selectedIndex);
        if (item.kind == ItemKind.CONTAINER && item.container != null) {
            ContentDialog.confirm(getContext(), R.string.do_you_want_to_remove_this_container, () -> {
                preloaderDialog.show(R.string.removing_container);
                containerManager.removeContainerAsync(item.container, () -> {
                    preloaderDialog.close();
                    reloadLibrary();
                });
            });
        }
    }

    private void ensureImageFsReady(Runnable onReady) {
        Context ctx = getContext();
        if (ctx == null) return;
        if (ImageFs.find(ctx).isValid()) {
            onReady.run();
            return;
        }
        if (getActivity() instanceof MainActivity) {
            Toast.makeText(ctx, "Installing VIBE S24U engine files first (one-time setup)...", Toast.LENGTH_LONG).show();
            ImageFsInstaller.installIfNeeded((MainActivity) getActivity(), () -> {
                if (isAdded() && ImageFs.find(requireContext()).isValid()) {
                    onReady.run();
                } else if (isAdded()) {
                    Toast.makeText(requireContext(), "Engine install did not complete — check storage space.", Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private void openQuickCreateChooser() {
        ensureImageFsReady(() -> {
            Context ctx = getContext();
            if (ctx == null) return;
            List<JSONObject> presets = S24UProfileManager.loadPresets(ctx);
            CharSequence[] items = new CharSequence[presets.size() + 1];
            for (int i = 0; i < presets.size(); i++) {
                items[i] = "⚡ " + presets.get(i).optString("name", "S24U Preset");
            }
            items[presets.size()] = "⚙ Custom Container (Advanced Winlator Editor)";

            new AlertDialog.Builder(ctx)
                    .setTitle("Create VIBE S24 Ultra Container")
                    .setItems(items, (d, which) -> {
                        if (which == presets.size()) {
                            openCustomContainerEditor();
                        } else {
                            createContainerFromPreset(presets.get(which));
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
    }

    private void createContainerFromPreset(JSONObject preset) {
        Context ctx = getContext();
        if (ctx == null || preset == null) return;
        preloaderDialog.show(R.string.creating_container);

        try {
            String bestDriver = VibeGameAdvisor.pickBestInstalledTurnipDriver(ctx);
            String baseName = preset.optString("name", "VIBE S24U");
            int dashIdx = baseName.indexOf("—");
            if (dashIdx > 0) baseName = baseName.substring(0, dashIdx).trim();

            String gfxCfg = preset.optString("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG);
            if (gfxCfg.contains("version=")) {
                gfxCfg = gfxCfg.replaceFirst("version=[^;]*", "version=" + bestDriver);
            }

            EnvVars env = new EnvVars(Container.DEFAULT_ENV_VARS);
            JSONObject envObj = preset.optJSONObject("envVars");
            if (envObj != null) {
                Iterator<String> keys = envObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    env.put(k, envObj.optString(k, ""));
                }
            }

            JSONObject data = new JSONObject();
            data.put("name", baseName);
            data.put("screenSize", preset.optString("screenSize", Container.DEFAULT_SCREEN_SIZE));
            data.put("envVars", env.toString());
            data.put("cpuList", preset.optString("cpuList", S24UProfileManager.getOptimalCpuList()));
            data.put("cpuListWoW64", preset.optString("cpuListWoW64", S24UProfileManager.getOptimalCpuList()));
            data.put("graphicsDriver", preset.optString("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER));
            data.put("graphicsDriverConfig", gfxCfg);
            data.put("emulator", preset.optString("emulator", Container.DEFAULT_EMULATOR));
            data.put("dxwrapper", preset.optString("dxwrapper", Container.DEFAULT_DXWRAPPER));
            data.put("ddrawrapper", Container.DEFAULT_DDRAWRAPPER);
            data.put("dxwrapperConfig", preset.optString("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG));
            data.put("audioDriver", preset.optString("audioDriver", Container.DEFAULT_AUDIO_DRIVER));
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("showFPS", true);
            data.put("wow64Mode", true);
            data.put("startupSelection", Container.STARTUP_SELECTION_ESSENTIAL);
            data.put("box64Version", DefaultVersion.BOX64);
            data.put("fexcoreVersion", DefaultVersion.FEXCORE);
            data.put("wineVersion", WineInfo.MAIN_WINE_VERSION.identifier());

            containerManager.createContainerAsync(data, contentsManager, created -> {
                preloaderDialog.close();
                if (!isAdded()) return;
                if (created != null) {
                    Toast.makeText(requireContext(),
                            "Created " + created.getName() + " (" + bestDriver + ")!",
                            Toast.LENGTH_LONG).show();
                    activeTab = TAB_ALL;
                    updateTabVisuals();
                    reloadLibrary();
                } else {
                    Toast.makeText(requireContext(),
                            "Could not create container — opening advanced editor.",
                            Toast.LENGTH_LONG).show();
                    openCustomContainerEditor();
                }
            });
        } catch (Exception e) {
            preloaderDialog.close();
            Toast.makeText(ctx, "Create error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openCustomContainerEditor() {
        openContainerEditor(0);
    }

    private void openContainerEditor(int containerId) {
        hideLegacyActionBar(false);
        FragmentManager fm = getParentFragmentManager();
        Fragment target = containerId > 0 ? new ContainerDetailFragment(containerId) : new ContainerDetailFragment();
        fm.beginTransaction()
                .setCustomAnimations(R.anim.slide_in_up, R.anim.slide_out_down, R.anim.slide_in_down, R.anim.slide_out_up)
                .addToBackStack(null)
                .replace(R.id.FLFragmentContainer, target)
                .commit();
    }

    private void launchShortcut(Shortcut shortcut) {
        Activity activity = getActivity();
        if (activity == null || shortcut == null) return;
        if (!XrActivity.isEnabled(activity)) {
            Intent intent = new Intent(activity, XServerDisplayActivity.class);
            intent.putExtra("container_id", shortcut.container.id);
            intent.putExtra("shortcut_path", shortcut.file.getPath());
            intent.putExtra("shortcut_name", shortcut.name);
            intent.putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"));
            S24ULaunchHelper.launchGameAndReleaseLauncher(activity, intent);
        } else {
            XrActivity.openIntent(activity, shortcut.container.id, shortcut.file.getPath());
        }
    }

    private void launchContainer(Container container) {
        Activity activity = getActivity();
        if (activity == null || container == null) return;
        File box64File = new File(activity.getFilesDir(), "imagefs/usr/bin/box64");
        if (box64File.exists()) box64File.delete();

        if (!XrActivity.isEnabled(activity)) {
            Intent intent = new Intent(activity, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            S24ULaunchHelper.launchGameAndReleaseLauncher(activity, intent);
        } else {
            XrActivity.openIntent(activity, container.id, null);
        }
    }

    private void refreshTelemetryPills() {
        if (!isAdded()) return;
        S24UMemoryGuard.Snapshot snap = S24UMemoryGuard.sample(requireContext());
        double freeGb = snap.availBytes / (1024.0 * 1024.0 * 1024.0);
        tvRamPill.setText(String.format(Locale.ENGLISH, "%.1fG FREE", freeGb));
        tvRamPill.setTextColor(snap.getRamStatusColor());

        if (snap.batteryTempC > 0f) {
            tvBatPill.setText(String.format(Locale.ENGLISH, "%d%% · %.0f°C", snap.batteryPercent, snap.batteryTempC));
        } else {
            tvBatPill.setText(String.format(Locale.ENGLISH, "%d%%", snap.batteryPercent));
        }

        String bestTurnip = VibeGameAdvisor.pickBestInstalledTurnipDriver(requireContext());
        tvDriverPill.setText("GPU: " + (bestTurnip.length() > 12 ? bestTurnip.substring(0, 12) : bestTurnip));
    }

    private static String extractVersion(String gfxConfig) {
        if (gfxConfig == null) return "TURNIP";
        for (String part : gfxConfig.split(";")) {
            if (part.startsWith("version=")) {
                String v = part.substring("version=".length()).trim();
                return v.isEmpty() ? "TURNIP" : v.toUpperCase(Locale.ENGLISH);
            }
        }
        return "TURNIP";
    }

    private static int[] pickColorsForTitle(String title) {
        String lower = title != null ? title.toLowerCase(Locale.ENGLISH) : "";
        if (lower.contains("rdr") || lower.contains("red dead")) {
            return new int[]{Color.parseColor("#7F1D1D"), Color.parseColor("#B45309")};
        }
        if (lower.contains("spider") || lower.contains("miles")) {
            return new int[]{Color.parseColor("#991B1B"), Color.parseColor("#1D4ED8")};
        }
        if (lower.contains("gta") || lower.contains("grand theft")) {
            return new int[]{Color.parseColor("#065F46"), Color.parseColor("#CA8A04")};
        }
        if (lower.contains("cyberpunk")) {
            return new int[]{Color.parseColor("#854D0E"), Color.parseColor("#7E22CE")};
        }
        if (lower.contains("ultra-low") || lower.contains("anti-oom")) {
            return new int[]{Color.parseColor("#1E3A8A"), Color.parseColor("#0F766E")};
        }
        return new int[]{Color.parseColor("#0F172A"), Color.parseColor("#0E7490")};
    }

    private TextView makePill(Context ctx, String text, String fillHex, String strokeHex, String textHex) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(textHex));
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        tv.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.parseColor(fillHex));
        bg.setStroke(dp(1), Color.parseColor(strokeHex));
        tv.setBackground(bg);
        return tv;
    }

    private TextView makePrimaryPlayButton(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#04101A"));
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setLetterSpacing(0.08f);
        tv.setPadding(dp(20), dp(10), dp(20), dp(10));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#00E5FF"), Color.parseColor("#7C4DFF")}
        );
        bg.setCornerRadius(dp(12));
        tv.setBackground(bg);
        attachSpringPress(tv);
        return tv;
    }

    private TextView makeDockButton(Context ctx, String text, String fillHex, String strokeHex) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tv.setPadding(dp(13), dp(10), dp(13), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor(fillHex));
        bg.setStroke(dp(1), Color.parseColor(strokeHex));
        tv.setBackground(bg);
        attachSpringPress(tv);
        return tv;
    }

    private void attachSpringPress(View v) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start();
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(180L)
                        .setInterpolator(new OvershootInterpolator(1.6f)).start();
            }
            return false;
        });
    }

    private void addWithLeftMargin(LinearLayout parent, View child, int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftDp);
        parent.addView(child, lp);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class ConsoleCardAdapter extends RecyclerView.Adapter<ConsoleCardAdapter.CardVH> {
        final class CardVH extends RecyclerView.ViewHolder {
            final LinearLayout cardRoot;
            final FrameLayout artBanner;
            final ImageView ivIcon;
            final TextView tvBadge;
            final TextView tvTitle;
            final TextView tvSub;
            final TextView tvSpecs;

            CardVH(LinearLayout root, FrameLayout artBanner, ImageView ivIcon,
                   TextView tvBadge, TextView tvTitle, TextView tvSub, TextView tvSpecs) {
                super(root);
                this.cardRoot = root;
                this.artBanner = artBanner;
                this.ivIcon = ivIcon;
                this.tvBadge = tvBadge;
                this.tvTitle = tvTitle;
                this.tvSub = tvSub;
                this.tvSpecs = tvSpecs;
            }
        }

        @NonNull
        @Override
        public CardVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            RecyclerView.LayoutParams clp = new RecyclerView.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT);
            clp.setMargins(dp(7), dp(4), dp(7), dp(4));
            card.setLayoutParams(clp);
            card.setPadding(dp(2), dp(2), dp(2), dp(2));
            attachSpringPress(card);

            // Art header banner
            FrameLayout banner = new FrameLayout(ctx);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f);
            card.addView(banner, blp);

            ImageView ivIcon = new ImageView(ctx);
            ivIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER);
            banner.addView(ivIcon, ilp);

            TextView tvBadge = new TextView(ctx);
            tvBadge.setTextColor(Color.WHITE);
            tvBadge.setTextSize(9.5f);
            tvBadge.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            tvBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dp(8));
            badgeBg.setColor(Color.parseColor("#88000000"));
            tvBadge.setBackground(badgeBg);
            FrameLayout.LayoutParams bdgLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            bdgLp.setMargins(dp(10), dp(10), 0, 0);
            banner.addView(tvBadge, bdgLp);

            // Bottom details area
            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView tvTitle = new TextView(ctx);
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(14f);
            tvTitle.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            body.addView(tvTitle);

            TextView tvSub = new TextView(ctx);
            tvSub.setTextColor(Color.parseColor("#90A4AE"));
            tvSub.setTextSize(10.5f);
            tvSub.setMaxLines(2);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(3);
            body.addView(tvSub, slp);

            TextView tvSpecs = new TextView(ctx);
            tvSpecs.setTextColor(Color.parseColor("#00E5FF"));
            tvSpecs.setTextSize(9.5f);
            tvSpecs.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            tvSpecs.setMaxLines(1);
            tvSpecs.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            splp.topMargin = dp(6);
            body.addView(tvSpecs, splp);

            return new CardVH(card, banner, ivIcon, tvBadge, tvTitle, tvSub, tvSpecs);
        }

        @Override
        public void onBindViewHolder(@NonNull CardVH h, int position) {
            ConsoleItem item = displayedItems.get(position);
            boolean isSelected = (position == selectedIndex);

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(dp(16));
            cardBg.setColor(Color.parseColor("#DF0E1526"));
            cardBg.setStroke(dp(isSelected ? 2 : 1),
                    isSelected ? Color.parseColor("#00E5FF") : Color.parseColor("#28FFFFFF"));
            h.cardRoot.setBackground(cardBg);

            GradientDrawable artBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{item.gradStart, item.gradEnd}
            );
            artBg.setCornerRadii(new float[]{dp(14), dp(14), dp(14), dp(14), 0, 0, 0, 0});
            h.artBanner.setBackground(artBg);

            if (item.icon != null) {
                h.ivIcon.setImageBitmap(item.icon);
                h.ivIcon.clearColorFilter();
                h.ivIcon.setVisibility(View.VISIBLE);
            } else {
                h.ivIcon.setImageResource(item.kind == ItemKind.QUICK_PRESET
                        ? R.drawable.icon_gamepad
                        : R.drawable.icon_container);
                h.ivIcon.setColorFilter(Color.parseColor("#DDFFFFFF"));
                h.ivIcon.setVisibility(View.VISIBLE);
            }

            h.tvBadge.setText(item.badge);
            h.tvTitle.setText(item.title);
            h.tvSub.setText(item.subtitle);
            h.tvSpecs.setText(item.specs);

            float targetScale = isSelected ? 1.02f : 0.96f;
            h.cardRoot.setScaleX(targetScale);
            h.cardRoot.setScaleY(targetScale);

            h.cardRoot.setOnClickListener(v -> {
                int pos = h.getAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                if (pos == selectedIndex) {
                    handlePrimaryAction();
                } else {
                    int prev = selectedIndex;
                    selectedIndex = pos;
                    notifyItemChanged(prev);
                    notifyItemChanged(selectedIndex);
                    updateSelectedDock();
                    carousel.smoothScrollToPosition(selectedIndex);
                }
            });

            h.cardRoot.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN &&
                        (keyCode == KeyEvent.KEYCODE_BUTTON_A || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                    selectedIndex = h.getAdapterPosition();
                    updateSelectedDock();
                    handlePrimaryAction();
                    return true;
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return displayedItems.size();
        }
    }
}
