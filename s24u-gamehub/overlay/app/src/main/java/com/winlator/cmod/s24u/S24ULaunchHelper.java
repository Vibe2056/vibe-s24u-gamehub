package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import com.bumptech.glide.Glide;

/**
 * Isolates the Windows game runtime into android:process=":game" and cleanly tears down
 * the launcher UI process (:main, including BigPictureActivity's Chromium WebView and
 * Glide bitmap caches) immediately after handoff, reclaiming ~100-300 MB of RAM.
 */
public final class S24ULaunchHelper {
    private static final String TAG = "S24ULaunchHelper";
    private static final long TEARDOWN_DELAY_MS = 450L;

    private S24ULaunchHelper() {}

    public static void launchGameAndReleaseLauncher(Activity activity, Intent gameIntent) {
        if (activity == null || gameIntent == null) return;

        Context appContext = activity.getApplicationContext();

        // Clear Glide in-memory bitmap pool before handing off to :game
        try {
            Glide.get(appContext).clearMemory();
        } catch (Throwable ignored) {}

        // Start XServerDisplayActivity in its dedicated :game process
        gameIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(gameIntent);

        // Only terminate the current process if we are in the launcher (:main), never inside :game
        if (!isGameProcess()) {
            Log.i(TAG, "Handoff to :game initiated — scheduling :main launcher teardown to free RAM.");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    activity.finishAndRemoveTask();
                } catch (Throwable ignored) {
                    try {
                        activity.finish();
                    } catch (Throwable ignored2) {}
                }
                Process.killProcess(Process.myPid());
            }, TEARDOWN_DELAY_MS);
        }
    }

    public static boolean isGameProcess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            String procName = Application.getProcessName();
            return procName != null && procName.endsWith(":game");
        }
        return false;
    }
}
