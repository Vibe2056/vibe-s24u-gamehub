package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.bumptech.glide.Glide;
import com.winlator.cmod.core.AppUtils;

import java.util.List;

/**
 * Safely launches XServerDisplayActivity in its own dedicated :game process & task
 * (taskAffinity="com.winlator.cmod.game"), frees launcher RAM cleanly without EVER
 * killing the game's task stack or process group, and enforces true edge-to-edge
 * S24 Ultra fullscreen (hiding status bar, gesture bar, and camera punch-hole bezel).
 */
public final class S24ULaunchHelper {
    private static final String TAG = "S24ULaunchHelper";
    private static final long SAFE_TRIM_DELAY_MS = 3500L;

    private S24ULaunchHelper() {}

    /**
     * Enables true edge-to-edge fullscreen on Galaxy S24 Ultra (hides status bar & nav bar
     * and extends content cleanly around the front camera punch-hole cutout).
     * Runs both immediately and posted to decorView so WindowInsetsController is guaranteed non-null.
     */
    public static void applyEdgeToEdgeFullscreen(Activity activity) {
        if (activity == null) return;
        try {
            Window window = activity.getWindow();
            if (window != null) {
                applyFullscreenWindowFlags(window);
                AppUtils.hideSystemUI(activity);
                View decor = window.getDecorView();
                if (decor != null) {
                    decor.post(() -> {
                        try {
                            applyFullscreenWindowFlags(window);
                            AppUtils.hideSystemUI(activity);
                        } catch (Throwable ignored) {}
                    });
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void applyFullscreenWindowFlags(Window window) {
        if (window == null) return;
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(lp);
            }
        } catch (Throwable ignored) {}
    }

    public static void launchGameAndReleaseLauncher(Activity activity, Intent gameIntent) {
        if (activity == null || gameIntent == null) return;

        Context appContext = activity.getApplicationContext();

        // Release Glide in-memory bitmap cache immediately before launching :game
        try {
            Glide.get(appContext).clearMemory();
        } catch (Throwable ignored) {}

        // Launch into XServerDisplayActivity's dedicated taskAffinity (com.winlator.cmod.game)
        gameIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(gameIntent);

        // Close MainActivity cleanly so :main drops to an empty background cached process
        // (NEVER call finishAndRemoveTask or Process.killProcess — One UI can abort the :game task!)
        if (!isGameProcess()) {
            Log.i(TAG, "Launched :game task — scheduling safe :main Activity release.");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    if (!activity.isFinishing() && !activity.isDestroyed() && isGameProcessAlive(appContext)) {
                        activity.finish();
                        System.gc();
                    }
                } catch (Throwable ignored) {}
            }, SAFE_TRIM_DELAY_MS);
        }
    }

    private static boolean isGameProcessAlive(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs == null) return false;
            for (ActivityManager.RunningAppProcessInfo info : procs) {
                if (info.processName != null && info.processName.endsWith(":game")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isGameProcess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            String procName = Application.getProcessName();
            return procName != null && procName.endsWith(":game");
        }
        return false;
    }
}
