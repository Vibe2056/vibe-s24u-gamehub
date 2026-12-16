#!/usr/bin/env python3
"""
Applies the VIBE S24 Ultra Low-RAM & AAA Optimization Overlay onto a checked-out
coffincolors/winlator (branch: cmod_bionic, pinned commit 49bfb90fce932107cf6a7c1af62f910e7a1a2bfd).

Usage:
    python3 scripts/apply-s24u-overlay.py --target /path/to/winlator [--overlay ./overlay]
"""

import argparse
import shutil
import sys
from pathlib import Path


def normalize_newlines(text: str) -> tuple[str, str]:
    eol = "\r\n" if "\r\n" in text else "\n"
    return text.replace("\r\n", "\n"), eol


def patch_file(path: Path, replacements: list[tuple[str, str]], label: str) -> None:
    if not path.is_file():
        raise FileNotFoundError(f"[{label}] Target file not found: {path}")

    raw = path.read_text(encoding="utf-8")
    content, eol = normalize_newlines(raw)

    for idx, (old, new) in enumerate(replacements, start=1):
        old_norm = old.replace("\r\n", "\n")
        new_norm = new.replace("\r\n", "\n")
        if new_norm in content:
            print(f"  [skip] {label} hunk #{idx} already applied")
            continue
        if old_norm not in content:
            raise RuntimeError(
                f"[{label}] Hunk #{idx} anchor not found in {path}!\n"
                f"Expected snippet:\n{old_norm}"
            )
        count = content.count(old_norm)
        if count != 1:
            raise RuntimeError(
                f"[{label}] Hunk #{idx} matched {count} times (expected 1) in {path}"
            )
        content = content.replace(old_norm, new_norm, 1)
        print(f"  [ok]   {label} hunk #{idx}")

    path.write_text(content.replace("\n", eol), encoding="utf-8")


def copy_overlay(overlay_dir: Path, target_dir: Path) -> int:
    copied = 0
    for src in overlay_dir.rglob("*"):
        if src.is_file():
            rel = src.relative_to(overlay_dir)
            # Keep build-time icon source out of winlator-src root
            if len(rel.parts) == 1 and rel.name.startswith("vibe_app_icon."):
                continue
            dst = target_dir / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)
            print(f"  [copy] {rel.as_posix()}")
            copied += 1
    return copied


def generate_vibe_launcher_icons(overlay_dir: Path, target_dir: Path) -> None:
    icon_src = None
    for candidate in ("vibe_app_icon.png", "vibe_app_icon.jpg"):
        p = overlay_dir / candidate
        if p.is_file():
            icon_src = p
            break
    if icon_src is None:
        print("  [icon] No vibe_app_icon found in overlay — keeping default launcher icons.")
        return

    try:
        from PIL import Image, ImageDraw
    except ImportError as exc:
        raise RuntimeError(
            "Pillow (PIL) is required to package the custom VIBE gaming app icon. "
            "Install it with: python3 -m pip install pillow"
        ) from exc

    res_dir = target_dir / "app/src/main/res"
    src_img = Image.open(icon_src).convert("RGBA")
    lanczos = getattr(Image, "Resampling", Image).LANCZOS
    bg_hex = "#070B14"
    bg_rgba = (7, 11, 20, 255)

    # Standard Android mipmap sizes: (legacy/round px, adaptive 108dp fg/bg px)
    densities = {
        "mdpi": (48, 108),
        "hdpi": (72, 162),
        "xhdpi": (96, 216),
        "xxhdpi": (144, 324),
        "xxxhdpi": (192, 432),
    }

    for density, (legacy_px, adaptive_px) in densities.items():
        mip_dir = res_dir / f"mipmap-{density}"
        mip_dir.mkdir(parents=True, exist_ok=True)

        # 1. Legacy square icon (ic_launcher.png)
        sq = src_img.resize((legacy_px, legacy_px), lanczos)
        sq.save(mip_dir / "ic_launcher.png", "PNG")

        # 2. Legacy round icon (ic_launcher_round.png)
        mask = Image.new("L", (legacy_px, legacy_px), 0)
        ImageDraw.Draw(mask).ellipse((0, 0, legacy_px - 1, legacy_px - 1), fill=255)
        rnd = Image.new("RGBA", (legacy_px, legacy_px), (0, 0, 0, 0))
        rnd.paste(sq, (0, 0), mask)
        rnd.save(mip_dir / "ic_launcher_round.png", "PNG")

        # 3. Adaptive foreground (108dp canvas with crest scaled cleanly into ~74% safe zone
        #    so Samsung One UI squircle/circle masking never clips the neon wings)
        fg = Image.new("RGBA", (adaptive_px, adaptive_px), bg_rgba)
        inner_px = max(1, int(round(adaptive_px * 0.74)))
        inner = src_img.resize((inner_px, inner_px), lanczos)
        offset = (adaptive_px - inner_px) // 2
        fg.paste(inner, (offset, offset), inner)
        fg.save(mip_dir / "ic_launcher_foreground.png", "PNG")

        # 4. Adaptive background (solid obsidian #070B14)
        bg = Image.new("RGBA", (adaptive_px, adaptive_px), bg_rgba)
        bg.save(mip_dir / "ic_launcher_background.png", "PNG")

        # 5. Remove legacy Winlator monochrome icon so themed icons never revert to stock Winlator
        mono = mip_dir / "ic_launcher_monochrome.png"
        if mono.exists():
            mono.unlink()

    # 6. Adaptive icon XMLs & background color resource
    anydpi_dir = res_dir / "mipmap-anydpi-v26"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    adaptive_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@color/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
        '</adaptive-icon>\n'
    )
    (anydpi_dir / "ic_launcher.xml").write_text(adaptive_xml, encoding="utf-8")
    (anydpi_dir / "ic_launcher_round.xml").write_text(adaptive_xml, encoding="utf-8")

    values_dir = res_dir / "values"
    values_dir.mkdir(parents=True, exist_ok=True)
    bg_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<resources>\n'
        f'    <color name="ic_launcher_background">{bg_hex}</color>\n'
        '</resources>\n'
    )
    (values_dir / "ic_launcher_background.xml").write_text(bg_xml, encoding="utf-8")
    print(f"  [icon] Generated VIBE gaming app launcher icons across all 5 mipmap densities from {icon_src.name}")


def apply_all(target_dir: Path, overlay_dir: Path) -> None:
    print(f"=== Step 1: Copying VIBE S24U overlay files from {overlay_dir} ===")
    copied = copy_overlay(overlay_dir, target_dir)
    print(f"Copied {copied} overlay file(s).")
    generate_vibe_launcher_icons(overlay_dir, target_dir)
    print()

    print("=== Step 2: Applying surgical source patches ===")

    # 1. app/build.gradle — brand versionName while keeping applicationId com.winlator.cmod
    patch_file(
        target_dir / "app/build.gradle",
        [
            (
                'versionName "Cmod-v13.1"',
                'versionName "Cmod-v13.1-VIBE-S24U"',
            ),
        ],
        "app/build.gradle",
    )

    # 2. AndroidManifest.xml — label + dedicated :game process for XServerDisplayActivity
    patch_file(
        target_dir / "app/src/main/AndroidManifest.xml",
        [
            (
                'android:label="Winlator Cmod"',
                'android:label="VIBE GameHub"',
            ),
            (
                '        <activity\n'
                '            android:name="com.winlator.cmod.MainActivity"\n'
                '            android:theme="@style/AppTheme.Dark"\n'
                '            android:screenOrientation="sensor"',
                '        <activity\n'
                '            android:name="com.winlator.cmod.MainActivity"\n'
                '            android:theme="@style/AppTheme.Dark"\n'
                '            android:screenOrientation="sensorLandscape"',
            ),
            (
                '        <activity\n'
                '            android:name="com.winlator.cmod.XServerDisplayActivity"\n'
                '            android:theme="@style/AppThemeFullscreen"\n'
                '            android:launchMode="singleTask"',
                '        <activity\n'
                '            android:name="com.winlator.cmod.XServerDisplayActivity"\n'
                '            android:process=":game"\n'
                '            android:taskAffinity="com.winlator.cmod.game"\n'
                '            android:theme="@style/AppThemeFullscreen"\n'
                '            android:launchMode="singleTask"',
            ),
        ],
        "AndroidManifest.xml",
    )

    # 2b. MainActivity.java — Fix Android 11-17 storage permission deadlock + launch VIBE Console Home by default
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/MainActivity.java",
        [
            (
                "import com.winlator.cmod.xenvironment.ImageFsInstaller;",
                "import com.winlator.cmod.s24u.S24ULaunchHelper;\nimport com.winlator.cmod.s24u.VibeConsoleFragment;\nimport com.winlator.cmod.xenvironment.ImageFsInstaller;",
            ),
            (
                "        drawerLayout = findViewById(R.id.DrawerLayout);",
                "        S24ULaunchHelper.applyEdgeToEdgeFullscreen(this);\n"
                "        drawerLayout = findViewById(R.id.DrawerLayout);\n"
                "        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> windowInsets.replaceSystemWindowInsets(0, 0, 0, 0));\n"
                "        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);",
            ),
            (
                "    private void setMenuItemTextColor(MenuItem menuItem, int color) {",
                "    @Override\n"
                "    public void onWindowFocusChanged(boolean hasFocus) {\n"
                "        super.onWindowFocusChanged(hasFocus);\n"
                "        if (hasFocus) S24ULaunchHelper.applyEdgeToEdgeFullscreen(this);\n"
                "    }\n\n"
                "    private void setMenuItemTextColor(MenuItem menuItem, int color) {",
            ),
            (
                '        isDarkMode = sharedPreferences.getBoolean("dark_mode", false);',
                '        isDarkMode = sharedPreferences.getBoolean("dark_mode", true);',
            ),
            (
                "        for (Fragment fragment : fragments) {\n"
                "            if (fragment instanceof ContainersFragment && fragment.isVisible()) {\n"
                "                finish();\n"
                "                return;\n"
                "            }\n"
                "        }\n\n"
                "        show(new ContainersFragment(), true);  // Pass `true` to trigger the reverse animation",
                "        for (Fragment fragment : fragments) {\n"
                "            if ((fragment instanceof VibeConsoleFragment || fragment instanceof ContainersFragment) && fragment.isVisible()) {\n"
                "                finish();\n"
                "                return;\n"
                "            }\n"
                "        }\n\n"
                "        show(new VibeConsoleFragment(), true);  // Return to VIBE Console Home",
            ),
            (
                "    private boolean requestAppPermissions() {\n"
                "        boolean hasWritePermission = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;\n"
                "        boolean hasReadPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;\n"
                "        boolean hasManageStoragePermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();\n\n"
                "        if (hasWritePermission && hasReadPermission && hasManageStoragePermission) {\n"
                "            return false; // All permissions are granted\n"
                "        }\n\n"
                "        if (!hasWritePermission || !hasReadPermission) {\n"
                "            String[] permissions = new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE};\n"
                "            ActivityCompat.requestPermissions(this, permissions, PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);\n"
                "        }\n\n"
                "        return true; // Permissions are still being requested\n"
                "    }",
                "    private boolean requestAppPermissions() {\n"
                "        boolean hasWritePermission = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;\n"
                "        boolean hasReadPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;\n\n"
                "        if (!hasWritePermission || !hasReadPermission) {\n"
                "            String[] permissions = new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE};\n"
                "            ActivityCompat.requestPermissions(this, permissions, PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);\n"
                "            return true;\n"
                "        }\n\n"
                "        return false;\n"
                "    }",
            ),
            (
                "            case R.id.main_menu_containers:\n"
                "                show(new ContainersFragment(), false);  // Forward animation\n"
                "                break;",
                "            case R.id.main_menu_containers:\n"
                "                show(new VibeConsoleFragment(), false);  // VIBE Console Home\n"
                "                break;",
            ),
        ],
        "MainActivity.java",
    )

    # 3. Container.java — S24U unified-RAM caps, Adreno 750 GMEM, big-core CPU affinity (2-7), lean HUD
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/container/Container.java",
        [
            (
                "import com.winlator.cmod.xenvironment.ImageFs;",
                "import com.winlator.cmod.s24u.S24UProfileManager;\nimport com.winlator.cmod.xenvironment.ImageFs;",
            ),
            (
                '    public static final String DEFAULT_ENV_VARS = "ZINK_DESCRIPTORS=lazy ZINK_DEBUG=compact MESA_SHADER_CACHE_DISABLE=false MESA_SHADER_CACHE_MAX_SIZE=512MB mesa_glthread=true WINEESYNC=1 TU_DEBUG=noconform,sysmem DXVK_HUD=devinfo,fps,frametimes,gpuload,version,api MANGOHUD=0 MANGOHUD_CONFIG=engine_version,gpu_stats=0";',
                '    public static final String DEFAULT_ENV_VARS = "ZINK_DESCRIPTORS=lazy ZINK_DEBUG=compact MESA_SHADER_CACHE_DISABLE=false MESA_SHADER_CACHE_MAX_SIZE=512M mesa_glthread=true WINEESYNC=1 TU_DEBUG=noconform,sysmem WINEDEBUG=-all DXVK_LOG_LEVEL=none VKD3D_DEBUG=none VKD3D_CONFIG=no_upload_hvv MALLOC_ARENA_MAX=2 MANGOHUD=0";',
            ),
            (
                '    public static final String DEFAULT_DXWRAPPERCONFIG = "version=" + DefaultVersion.DXVK + ",framerate=0,maxDeviceMemory=0,async=0,asyncCache=0" + ",vkd3dVersion=" + DefaultVersion.VKD3D + ",vkd3dLevel=12_1";',
                '    public static final String DEFAULT_DXWRAPPERCONFIG = "version=" + DefaultVersion.DXVK + ",framerate=40,maxDeviceMemory=4096,async=1,asyncCache=1" + ",vkd3dVersion=" + DefaultVersion.VKD3D + ",vkd3dLevel=12_1";',
            ),
            (
                '    public static final String DEFAULT_GRAPHICSDRIVERCONFIG = "version=" + DefaultVersion.WRAPPER + ";blacklistedExtensions=" + ";maxDeviceMemory=0" + ";adrenotoolsTurnip=1" + ";frameSync=Normal";',
                '    public static final String DEFAULT_GRAPHICSDRIVERCONFIG = "version=" + DefaultVersion.WRAPPER + ";blacklistedExtensions=" + ";maxDeviceMemory=4096" + ";adrenotoolsTurnip=1" + ";frameSync=Normal";',
            ),
            (
                "    private boolean showFPS;",
                "    private boolean showFPS = true;",
            ),
            (
                "    private boolean fullscreenStretched;",
                "    private boolean fullscreenStretched = true;",
            ),
            (
                "    public static String getFallbackCPUList() {\n"
                '        String cpuList = "";\n'
                "        int numProcessors = Runtime.getRuntime().availableProcessors();\n"
                '        for (int i = 0; i < numProcessors; i++) cpuList += (!cpuList.isEmpty() ? "," : "")+i;\n'
                "        return cpuList;\n"
                "    }",
                "    public static String getFallbackCPUList() {\n"
                "        return S24UProfileManager.getOptimalCpuList();\n"
                "    }",
            ),
        ],
        "Container.java",
    )

    # 4. DXVKConfigDialog.java — Fix shared-RAM double allocation & limit shader compiler threads
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/contentdialog/DXVKConfigDialog.java",
        [
            (
                "import com.winlator.cmod.xenvironment.ImageFs;",
                "import com.winlator.cmod.s24u.S24UProfileManager;\nimport com.winlator.cmod.xenvironment.ImageFs;",
            ),
            (
                '    public static final String DEFAULT_CONFIG = "version="+DefaultVersion.DXVK+",framerate=0,maxDeviceMemory=0,async=0,asyncCache=0";',
                '    public static final String DEFAULT_CONFIG = "version="+DefaultVersion.DXVK+",framerate=40,maxDeviceMemory=4096,async=1,asyncCache=1";',
            ),
            (
                '        String content = "\\"";\n'
                '        String maxDeviceMemory = config.get("maxDeviceMemory");\n'
                '        if (!maxDeviceMemory.isEmpty() && !maxDeviceMemory.equals("0")) {\n'
                '            content += "dxgi.maxDeviceMemory = "+maxDeviceMemory+\';\';\n'
                '            content += "dxgi.maxSharedMemory = "+maxDeviceMemory+\';\';\n'
                '        }',
                '        String content = "\\"";\n'
                '        String maxDeviceMemory = config.get("maxDeviceMemory");\n'
                '        int maxMemMb = 0;\n'
                '        try {\n'
                '            if (!maxDeviceMemory.isEmpty()) maxMemMb = Integer.parseInt(maxDeviceMemory);\n'
                '        } catch (NumberFormatException ignored) {}\n'
                '        if (maxMemMb > 0) {\n'
                '            int sharedMemMb = S24UProfileManager.getRecommendedSharedMemoryMb(maxMemMb);\n'
                '            int d3d9MemMb = Math.min(maxMemMb, 3072);\n'
                '            int compilerThreads = S24UProfileManager.getRecommendedCompilerThreads(maxMemMb);\n'
                '            content += "dxgi.maxDeviceMemory = " + maxMemMb + \';\';\n'
                '            content += "dxgi.maxSharedMemory = " + sharedMemMb + \';\';\n'
                '            content += "d3d9.maxAvailableMemory = " + d3d9MemMb + \';\';\n'
                '            content += "dxvk.numCompilerThreads = " + compilerThreads + \';\';\n'
                '            content += "dxvk.enableStateCache = True;";\n'
                '        } else {\n'
                '            content += "dxvk.numCompilerThreads = 4;dxvk.enableStateCache = True;";\n'
                '        }',
            ),
        ],
        "DXVKConfigDialog.java",
    )

    # 5. XServerDisplayActivity.java — VIBE gaming launch splash + low-RAM guards + onTrimMemory hook
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/XServerDisplayActivity.java",
        [
            (
                "import com.winlator.cmod.widget.FrameRating;",
                "import com.winlator.cmod.s24u.S24ULaunchHelper;\nimport com.winlator.cmod.s24u.S24UProfileManager;\nimport com.winlator.cmod.s24u.VibeEnginePrefs;\nimport com.winlator.cmod.widget.FrameRating;",
            ),
            (
                "        AppUtils.hideSystemUI(this);\n"
                "        AppUtils.keepScreenOn(this);",
                "        S24ULaunchHelper.applyEdgeToEdgeFullscreen(this);\n"
                "        AppUtils.keepScreenOn(this);",
            ),
            (
                "    @Override\n"
                "    public void onWindowFocusChanged(boolean hasFocus) {\n"
                "        super.onWindowFocusChanged(hasFocus);",
                "    @Override\n"
                "    public void onWindowFocusChanged(boolean hasFocus) {\n"
                "        super.onWindowFocusChanged(hasFocus);\n"
                "        if (hasFocus) S24ULaunchHelper.applyEdgeToEdgeFullscreen(this);",
            ),
            (
                "        preloaderDialog.show(R.string.starting_up);",
                "        try {\n"
                "            String vibeSplashTitle = (shortcut != null && shortcut.name != null && !shortcut.name.isEmpty())\n"
                "                    ? shortcut.name\n"
                '                    : (container != null && container.getName() != null ? container.getName() : "WINDOWS ENGINE");\n'
                "            String vibeSplashDriver = this.graphicsDriverConfig != null\n"
                '                    ? this.graphicsDriverConfig.getOrDefault("version", DefaultVersion.WRAPPER)\n'
                "                    : DefaultVersion.WRAPPER;\n"
                '            String vibeEmu = (emulator != null && !emulator.isEmpty()) ? emulator : "FEXCore";\n'
                '            String vibeDx = (dxwrapper != null && !dxwrapper.isEmpty()) ? dxwrapper.toUpperCase() : "DXVK";\n'
                '            String vibeSplashBadge = "S24 ULTRA  •  " + vibeSplashDriver + "  •  " + vibeEmu + "  •  " + vibeDx;\n'
                "            preloaderDialog.showVibeSplash(vibeSplashTitle, vibeSplashBadge);\n"
                "        } catch (Throwable ignored) {\n"
                "            preloaderDialog.show(R.string.starting_up);\n"
                "        }",
            ),
            (
                "        // Merge overrideEnvVars if present\n"
                "        if (overrideEnvVars != null) {\n"
                "            envVars.putAll(overrideEnvVars);\n"
                "            overrideEnvVars.clear(); // Clear overrideEnvVars as per smali logic\n"
                "        }",
                "        // Merge overrideEnvVars if present\n"
                "        if (overrideEnvVars != null) {\n"
                "            envVars.putAll(overrideEnvVars);\n"
                "            overrideEnvVars.clear(); // Clear overrideEnvVars as per smali logic\n"
                "        }\n\n"
                "        // S24 Ultra unified-RAM anti-OOM guards\n"
                "        int configuredVramMb = S24UProfileManager.DEFAULT_VRAM_CAP_MB;\n"
                "        try {\n"
                '            String vramStr = this.graphicsDriverConfig != null ? this.graphicsDriverConfig.get("maxDeviceMemory") : null;\n'
                "            if (vramStr != null && !vramStr.isEmpty()) {\n"
                "                int parsed = Integer.parseInt(vramStr);\n"
                "                if (parsed > 0) configuredVramMb = parsed;\n"
                "            }\n"
                "        } catch (NumberFormatException ignored) {}\n"
                "        S24UProfileManager.applyLowRamGuardEnvVars(envVars, configuredVramMb);\n"
                "        VibeEnginePrefs.applyToRuntimeEnv(this, envVars);",
            ),
            (
                "        if (container != null && container.isShowFPS()) {\n"
                "            frameRating = new FrameRating(this, container);\n"
                "            frameRating.setVisibility(View.GONE);\n"
                "            rootView.addView(frameRating);\n"
                "        }",
                "        if (container != null && container.isShowFPS()) {\n"
                "            frameRating = new FrameRating(this, container);\n"
                "            frameRating.setVisibility(View.VISIBLE);\n"
                "            rootView.addView(frameRating);\n"
                "        }",
            ),
            (
                "        else if (frameRatingWindowId != -1) {\n"
                "            frameRatingWindowId = -1;\n"
                '            Log.d("XServerDisplayActivity", "Hiding hud for Window " + window.getName());\n'
                "            runOnUiThread(() -> frameRating.setVisibility(View.GONE));\n"
                "            frameRating.reset();\n"
                "        }",
                "        else if (frameRatingWindowId != -1) {\n"
                "            frameRatingWindowId = -1;\n"
                '            Log.d("XServerDisplayActivity", "Resetting FPS on window unmap (keeping live VIBE HUD visible)");\n'
                "            frameRating.reset();\n"
                "        }",
            ),
            (
                "    @Override\n"
                "    protected void onDestroy() {\n"
                "        super.onDestroy();\n"
                "    }",
                "    @Override\n"
                "    public void onTrimMemory(int level) {\n"
                "        super.onTrimMemory(level);\n"
                "        if (level >= TRIM_MEMORY_RUNNING_LOW) {\n"
                '            Log.w("XServerDisplayActivity", "VIBE S24U memory pressure trim level=" + level + " — releasing JVM caches");\n'
                "            System.gc();\n"
                "        }\n"
                "    }\n\n"
                "    @Override\n"
                "    protected void onDestroy() {\n"
                "        super.onDestroy();\n"
                "    }",
            ),
        ],
        "XServerDisplayActivity.java",
    )

    # 6. ShortcutsFragment.java — Auto-recommend for RDR2/Spider-Man + menu hooks + :main teardown
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/ShortcutsFragment.java",
        [
            (
                "import com.winlator.cmod.core.PreloaderDialog;",
                "import com.winlator.cmod.core.PreloaderDialog;\nimport com.winlator.cmod.s24u.S24ULaunchHelper;\nimport com.winlator.cmod.s24u.VibeDriverHub;\nimport com.winlator.cmod.s24u.VibeGameAdvisor;",
            ),
            (
                "            holder.innerArea.setOnClickListener((v) -> runFromShortcut(item));",
                "            holder.innerArea.setOnClickListener((v) -> VibeGameAdvisor.checkAndLaunch(getActivity(), item, () -> runFromShortcut(item)));",
            ),
            (
                "            listItemMenu.inflate(R.menu.shortcut_popup_menu);\n"
                "            listItemMenu.setOnMenuItemClickListener((menuItem) -> {\n"
                "                int itemId = menuItem.getItemId();",
                "            listItemMenu.inflate(R.menu.shortcut_popup_menu);\n"
                '            listItemMenu.getMenu().add(0, 9241, 0, "VIBE Auto-Optimize (S24U)");\n'
                '            listItemMenu.getMenu().add(0, 9242, 0, "VIBE Turnip Drivers (GitHub)");\n'
                "            listItemMenu.setOnMenuItemClickListener((menuItem) -> {\n"
                "                int itemId = menuItem.getItemId();\n"
                "                if (itemId == 9241) {\n"
                "                    VibeGameAdvisor.showAdvisorForShortcut(getActivity(), shortcut);\n"
                "                    return true;\n"
                "                } else if (itemId == 9242) {\n"
                "                    VibeDriverHub.showDriverHubDialog(getActivity(), null);\n"
                "                    return true;\n"
                "                }",
            ),
            (
                '                intent.putExtra("disableXinput", disableXinputValue); // Use the actual value from the shortcut\n'
                "                activity.startActivity(intent);",
                '                intent.putExtra("disableXinput", disableXinputValue); // Use the actual value from the shortcut\n'
                "                S24ULaunchHelper.launchGameAndReleaseLauncher(activity, intent);",
            ),
        ],
        "ShortcutsFragment.java",
    )

    # 7. ContainersFragment.java — Tear down :main on launch + 1-tap S24U Preset & Turnip Driver Hub
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/ContainersFragment.java",
        [
            (
                "import com.winlator.cmod.xenvironment.ImageFs;",
                "import com.winlator.cmod.s24u.S24ULaunchHelper;\nimport com.winlator.cmod.s24u.S24UProfileManager;\nimport com.winlator.cmod.s24u.VibeDriverHub;\nimport com.winlator.cmod.xenvironment.ImageFs;",
            ),
            (
                "            case R.id.containers_menu_add:\n"
                "                if (!ImageFs.find(getContext()).isValid()) return false;",
                "            case R.id.containers_menu_add:\n"
                "                if (!ImageFs.find(getContext()).isValid()) {\n"
                "                    if (getActivity() instanceof MainActivity) {\n"
                "                        com.winlator.cmod.xenvironment.ImageFsInstaller.installIfNeeded((MainActivity) getActivity(), null);\n"
                "                    }\n"
                "                    return true;\n"
                "                }",
            ),
            (
                '        intent.putExtra("shortcut_path", s.file.getPath());\n'
                "        startActivity(intent);",
                '        intent.putExtra("shortcut_path", s.file.getPath());\n'
                "        S24ULaunchHelper.launchGameAndReleaseLauncher(getActivity(), intent);",
            ),
            (
                '                intent.putExtra("container_id", container.id);\n'
                "                requireActivity().startActivity(intent);",
                '                intent.putExtra("container_id", container.id);\n'
                "                S24ULaunchHelper.launchGameAndReleaseLauncher(requireActivity(), intent);",
            ),
            (
                "            listItemMenu.inflate(R.menu.container_popup_menu);\n"
                "            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listItemMenu.setForceShowIcon(true);\n\n"
                "            listItemMenu.setOnMenuItemClickListener((menuItem) -> {\n"
                "                switch (menuItem.getItemId()) {",
                "            listItemMenu.inflate(R.menu.container_popup_menu);\n"
                '            listItemMenu.getMenu().add(0, 9240, 0, "VIBE S24U AAA Preset");\n'
                '            listItemMenu.getMenu().add(0, 9241, 0, "VIBE Turnip Drivers (GitHub)");\n'
                "            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listItemMenu.setForceShowIcon(true);\n\n"
                "            listItemMenu.setOnMenuItemClickListener((menuItem) -> {\n"
                "                if (menuItem.getItemId() == 9240) {\n"
                "                    S24UProfileManager.showPresetPickerDialog(getContext(), container, () -> loadContainersList());\n"
                "                    return true;\n"
                "                } else if (menuItem.getItemId() == 9241) {\n"
                "                    VibeDriverHub.showDriverHubDialog(getActivity(), null);\n"
                "                    return true;\n"
                "                }\n"
                "                switch (menuItem.getItemId()) {",
            ),
        ],
        "ContainersFragment.java",
    )

    # 8. AdrenotoolsFragment.java — Add scrollable GitHub S24U Turnip Driver Hub alongside local .zip picker
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/AdrenotoolsFragment.java",
        [
            (
                "import com.winlator.cmod.contents.AdrenotoolsManager;",
                "import android.app.AlertDialog;\nimport com.winlator.cmod.contents.AdrenotoolsManager;\nimport com.winlator.cmod.s24u.VibeDriverHub;",
            ),
            (
                "        btInstallDriver.setOnClickListener((v) -> {\n"
                '            ContentDialog.confirm(getContext(), getString(R.string.install_drivers_message) + " " + getString(R.string.install_drivers_warning), () -> {\n'
                "                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);\n"
                "                intent.addCategory(Intent.CATEGORY_OPENABLE);\n"
                '                intent.setType("*/*");\n'
                "                getActivity().startActivityFromFragment(this, intent, MainActivity.OPEN_FILE_REQUEST_CODE);               \n"
                "            });\n"
                "        });",
                "        btInstallDriver.setOnClickListener((v) -> {\n"
                '            CharSequence[] options = new CharSequence[]{\n'
                '                    "Download S24U Turnip Drivers (GitHub)",\n'
                '                    "Install Local Driver (.zip)"\n'
                "            };\n"
                "            new AlertDialog.Builder(getContext())\n"
                '                    .setTitle("VIBE GPU Driver Installer")\n'
                "                    .setItems(options, (dialog, which) -> {\n"
                "                        if (which == 0) {\n"
                "                            VibeDriverHub.showDriverHubDialog(getActivity(), (driverId) -> {\n"
                "                                if (recyclerView != null && recyclerView.getAdapter() instanceof DriversAdapter) {\n"
                "                                    ((DriversAdapter) recyclerView.getAdapter()).addItem(driverId);\n"
                "                                }\n"
                "                            });\n"
                "                        } else {\n"
                '                            ContentDialog.confirm(getContext(), getString(R.string.install_drivers_message) + " " + getString(R.string.install_drivers_warning), () -> {\n'
                "                                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);\n"
                "                                intent.addCategory(Intent.CATEGORY_OPENABLE);\n"
                '                                intent.setType("*/*");\n'
                "                                getActivity().startActivityFromFragment(this, intent, MainActivity.OPEN_FILE_REQUEST_CODE);\n"
                "                            });\n"
                "                        }\n"
                "                    })\n"
                "                    .show();\n"
                "        });",
            ),
        ],
        "AdrenotoolsFragment.java",
    )

    # 9. BigPictureActivity.java — Reclaim ~150-300 MB Chromium WebView RAM on game launch
    patch_file(
        target_dir / "app/src/main/java/com/winlator/cmod/BigPictureActivity.java",
        [
            (
                "import com.winlator.cmod.container.Shortcut;",
                "import com.winlator.cmod.container.Shortcut;\nimport com.winlator.cmod.s24u.S24ULaunchHelper;",
            ),
            (
                '        intent.putExtra("disableXinput", disableXinputValue); // Use the actual value from the shortcut\n'
                "        startActivity(intent);",
                '        intent.putExtra("disableXinput", disableXinputValue); // Use the actual value from the shortcut\n'
                "        S24ULaunchHelper.launchGameAndReleaseLauncher(this, intent);",
            ),
        ],
        "BigPictureActivity.java",
    )

    # 10. arrays.xml — Add S24U 12 GB unified RAM sweet spots (3072 / 3584 / 5120 MB) & 45 FPS cap
    patch_file(
        target_dir / "app/src/main/res/values/arrays.xml",
        [
            (
                '    <string-array name="dxvk_max_device_memory_entries">\n'
                "        <item>0 (Default)</item>\n"
                "        <item>512 MB</item>\n"
                "        <item>1024 MB</item>\n"
                "        <item>2048 MB</item>\n"
                "        <item>4096 MB</item>\n"
                "    </string-array>",
                '    <string-array name="dxvk_max_device_memory_entries">\n'
                "        <item>0 (Default)</item>\n"
                "        <item>512 MB</item>\n"
                "        <item>1024 MB</item>\n"
                "        <item>2048 MB</item>\n"
                "        <item>3072 MB</item>\n"
                "        <item>3584 MB</item>\n"
                "        <item>4096 MB</item>\n"
                "        <item>5120 MB</item>\n"
                "    </string-array>",
            ),
            (
                '    <string-array name="device_memory_entries">\n'
                "    <item>0 (Default)</item>\n"
                "    <item>512 MB</item>\n"
                "    <item>1024 MB</item>\n"
                "    <item>2048 MB</item>\n"
                "    <item>4096 MB</item>\n"
                "    </string-array>",
                '    <string-array name="device_memory_entries">\n'
                "    <item>0 (Default)</item>\n"
                "    <item>512 MB</item>\n"
                "    <item>1024 MB</item>\n"
                "    <item>2048 MB</item>\n"
                "    <item>3072 MB</item>\n"
                "    <item>3584 MB</item>\n"
                "    <item>4096 MB</item>\n"
                "    <item>5120 MB</item>\n"
                "    </string-array>",
            ),
            (
                "        <item>40</item>\n"
                "        <item>50</item>",
                "        <item>40</item>\n"
                "        <item>45</item>\n"
                "        <item>50</item>",
            ),
        ],
        "arrays.xml",
    )

    print("\nALL VIBE S24 ULTRA OVERLAY PATCHES APPLIED SUCCESSFULLY!")


def main() -> int:
    parser = argparse.ArgumentParser(description="Apply VIBE S24U GameHub overlay onto Winlator Cmod Bionic.")
    parser.add_argument("--target", required=True, help="Path to checked-out coffincolors/winlator directory")
    parser.add_argument(
        "--overlay",
        default=str(Path(__file__).resolve().parent.parent / "overlay"),
        help="Path to overlay directory",
    )
    args = parser.parse_args()

    target = Path(args.target).resolve()
    overlay = Path(args.overlay).resolve()
    if not target.is_dir():
        print(f"ERROR: target directory does not exist: {target}", file=sys.stderr)
        return 1
    if not overlay.is_dir():
        print(f"ERROR: overlay directory does not exist: {overlay}", file=sys.stderr)
        return 1

    apply_all(target, overlay)
    return 0


if __name__ == "__main__":
    sys.exit(main())
