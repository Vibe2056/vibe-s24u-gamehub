package com.winlator.cmod.core;

import android.app.Activity;
import android.app.Dialog;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import com.winlator.cmod.R;
import com.winlator.cmod.s24u.S24ULaunchHelper;
import com.winlator.cmod.s24u.VibeSplashView;

public class PreloaderDialog {
    private final Activity activity;
    private Dialog dialog;
    private Dialog vibeDialog;
    private VibeSplashView vibeSplashView;

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    private void create() {
        if (dialog != null) return;
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setContentView(R.layout.preloader_dialog);

        Window window = dialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            S24ULaunchHelper.applyFullscreenWindowFlags(window);
        }
    }

    public synchronized void show(int textResId) {
        if (isShowing()) return;
        close();
        if (dialog == null) create();
        ((TextView) dialog.findViewById(R.id.TextView)).setText(textResId);
        dialog.show();
    }

    public synchronized void showVibeSplash(String gameTitle, String engineBadge) {
        close();
        vibeDialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        vibeDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        vibeDialog.setCancelable(false);
        vibeDialog.setCanceledOnTouchOutside(false);

        vibeSplashView = new VibeSplashView(activity);
        vibeSplashView.setSplashInfo(gameTitle, engineBadge);
        vibeDialog.setContentView(
                vibeSplashView,
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        Window window = vibeDialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            S24ULaunchHelper.applyFullscreenWindowFlags(window);
        }
        vibeDialog.show();
    }

    public void showOnUiThread(final int textResId) {
        activity.runOnUiThread(() -> show(textResId));
    }

    public synchronized void close() {
        try {
            if (vibeSplashView != null) {
                vibeSplashView.stopAnimation();
                vibeSplashView = null;
            }
            if (vibeDialog != null) {
                vibeDialog.dismiss();
                vibeDialog = null;
            }
            if (dialog != null) {
                dialog.dismiss();
            }
        } catch (Exception e) {}
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return (dialog != null && dialog.isShowing())
                || (vibeDialog != null && vibeDialog.isShowing());
    }
}
