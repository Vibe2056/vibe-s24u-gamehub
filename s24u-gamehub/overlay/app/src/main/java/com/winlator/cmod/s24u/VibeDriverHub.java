package com.winlator.cmod.s24u;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * In-app scrollable GitHub Driver Hub for Samsung Galaxy S24 Ultra (Adreno 750).
 * Fetches verified Mesa Turnip AdrenoTools releases from K11MCH1/AdrenoToolsDrivers,
 * lets the user scroll and pick a build, downloads it, and installs it directly into
 * Winlator's AdrenoTools driver directory so it is immediately selectable per game.
 */
public final class VibeDriverHub {
    private static final String TAG = "VibeDriverHub";
    private static final String RELEASES_API =
            "https://api.github.com/repos/K11MCH1/AdrenoToolsDrivers/releases?per_page=25";

    public static final class DriverRelease {
        public final String displayName;
        public final String assetName;
        public final String downloadUrl;
        public final long sizeBytes;
        public final boolean recommendedForS24U;

        public DriverRelease(String displayName, String assetName, String downloadUrl, long sizeBytes, boolean recommendedForS24U) {
            this.displayName = displayName;
            this.assetName = assetName;
            this.downloadUrl = downloadUrl;
            this.sizeBytes = sizeBytes;
            this.recommendedForS24U = recommendedForS24U;
        }
    }

    private VibeDriverHub() {}

    /**
     * Opens the scrollable in-app S24U Turnip Driver Hub dialog.
     * onDriverInstalled receives the installed driver ID (from meta.json "name") on the UI thread.
     */
    public static void showDriverHubDialog(Activity activity, DriverInstalledCallback onDriverInstalled) {
        if (activity == null || activity.isFinishing()) return;

        ProgressDialog loading = new ProgressDialog(activity);
        loading.setMessage("VIBE Driver Hub: Fetching Adreno 750 Turnip releases from GitHub...");
        loading.setCancelable(true);
        loading.show();

        Executors.newSingleThreadExecutor().execute(() -> {
            List<DriverRelease> drivers = fetchTurnipReleases();
            activity.runOnUiThread(() -> {
                if (loading.isShowing()) loading.dismiss();
                if (activity.isFinishing()) return;

                if (drivers.isEmpty()) {
                    new AlertDialog.Builder(activity)
                            .setTitle("VIBE Turnip Driver Hub")
                            .setMessage("Could not load releases from GitHub right now.\n\n"
                                    + "Check your internet connection or use the built-in turnip25.1.0 driver (already pre-installed for Adreno 750).")
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    return;
                }

                AdrenotoolsManager manager = new AdrenotoolsManager(activity);
                List<String> installed = manager.enumarateInstalledDrivers();

                CharSequence[] labels = new CharSequence[drivers.size()];
                for (int i = 0; i < drivers.size(); i++) {
                    DriverRelease r = drivers.get(i);
                    double mb = r.sizeBytes > 0 ? (r.sizeBytes / (1024.0 * 1024.0)) : 0.0;
                    String badge = r.recommendedForS24U ? "[S24U Top Pick] " : "";
                    String instTag = isLikelyInstalled(installed, r.assetName) ? " [Installed]" : "";
                    labels[i] = String.format(Locale.ENGLISH, "%s%s (%.1f MB)%s", badge, r.displayName, mb, instTag);
                }

                new AlertDialog.Builder(activity)
                        .setTitle("VIBE S24U Turnip Drivers (GitHub)")
                        .setItems(labels, (dialog, which) -> {
                            DriverRelease selected = drivers.get(which);
                            downloadAndInstall(activity, selected, onDriverInstalled);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }

    private static boolean isLikelyInstalled(List<String> installed, String assetName) {
        String lowerAsset = assetName.toLowerCase(Locale.ENGLISH).replace(".zip", "");
        for (String id : installed) {
            String lowerId = id.toLowerCase(Locale.ENGLISH);
            if (lowerAsset.contains(lowerId) || lowerId.contains(lowerAsset)) return true;
        }
        return false;
    }

    private static List<DriverRelease> fetchTurnipReleases() {
        List<DriverRelease> recommended = new ArrayList<>();
        List<DriverRelease> others = new ArrayList<>();

        OkHttpClient client = new OkHttpClient();
        Request request = new Request.Builder()
                .url(RELEASES_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "S24U-VibeGameHub")
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                Log.w(TAG, "GitHub API returned HTTP " + response.code());
                return Collections.emptyList();
            }
            JSONArray releases = new JSONArray(response.body().string());
            for (int i = 0; i < releases.length(); i++) {
                JSONObject rel = releases.optJSONObject(i);
                if (rel == null) continue;
                String relName = rel.optString("name", rel.optString("tag_name", "Turnip"));
                JSONArray assets = rel.optJSONArray("assets");
                if (assets == null) continue;

                for (int j = 0; j < assets.length(); j++) {
                    JSONObject asset = assets.optJSONObject(j);
                    if (asset == null) continue;
                    String assetName = asset.optString("name", "");
                    String url = asset.optString("browser_download_url", "");
                    long size = asset.optLong("size", 0L);

                    String lower = assetName.toLowerCase(Locale.ENGLISH);
                    if (!lower.endsWith(".zip") || url.isEmpty()) continue;
                    // Skip A6xx-only or non-Adreno 750 specific zips
                    if (lower.contains("a6xx") && !lower.contains("a7xx")) continue;

                    boolean isTurnip = lower.contains("turnip") || relName.toLowerCase(Locale.ENGLISH).contains("turnip");
                    boolean isTopS24U = isTurnip && (lower.contains("auto") || lower.contains("gmem")
                            || lower.contains("a7xx") || lower.contains("turnip_v25") || lower.contains("turnip_v26")
                            || lower.contains("25.") || lower.contains("26."));

                    String title = assetName.replace(".zip", "").replace("_", " ");
                    DriverRelease item = new DriverRelease(title, assetName, url, size, isTopS24U);
                    if (isTopS24U) recommended.add(item);
                    else if (isTurnip) others.add(item);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error fetching GitHub Turnip releases", e);
            return Collections.emptyList();
        }

        List<DriverRelease> combined = new ArrayList<>(recommended.size() + others.size());
        combined.addAll(recommended);
        combined.addAll(others);
        return combined;
    }

    private static void downloadAndInstall(Activity activity, DriverRelease release, DriverInstalledCallback callback) {
        ProgressDialog progress = new ProgressDialog(activity);
        progress.setMessage("Downloading " + release.displayName + "...");
        progress.setCancelable(false);
        progress.show();

        Executors.newSingleThreadExecutor().execute(() -> {
            File tmpZip = new File(activity.getCacheDir(), "vibe_driver_dl.zip");
            String installedDriverId = "";
            String errorMsg = null;

            try {
                OkHttpClient client = new OkHttpClient();
                Request req = new Request.Builder()
                        .url(release.downloadUrl)
                        .header("User-Agent", "S24U-VibeGameHub")
                        .build();

                try (Response resp = client.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    try (InputStream in = resp.body().byteStream();
                         FileOutputStream out = new FileOutputStream(tmpZip)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    }
                }

                installedDriverId = extractAdrenotoolsZip(activity, tmpZip);
                if (installedDriverId.isEmpty()) {
                    errorMsg = "Driver zip did not contain a valid AdrenoTools meta.json (or is already installed).";
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed downloading/installing driver", e);
                errorMsg = e.getMessage();
            } finally {
                if (tmpZip.exists()) tmpZip.delete();
            }

            final String finalDriverId = installedDriverId;
            final String finalError = errorMsg;

            activity.runOnUiThread(() -> {
                if (progress.isShowing()) progress.dismiss();
                if (activity.isFinishing()) return;

                if (!finalDriverId.isEmpty()) {
                    Toast.makeText(activity,
                            "Installed Turnip driver: " + finalDriverId,
                            Toast.LENGTH_LONG).show();
                    if (callback != null) callback.onInstalled(finalDriverId);
                } else {
                    Toast.makeText(activity,
                            "Driver install failed: " + (finalError != null ? finalError : "Unknown error"),
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /**
     * Extracts an AdrenoTools .zip directly into files/imagefs/contents/adrenotools/<meta.name>/
     * matching AdrenotoolsManager's exact storage layout, with Zip Slip path protection.
     */
    private static String extractAdrenotoolsZip(Context context, File zipFile) throws IOException {
        File contentDir = new File(context.getFilesDir(), "imagefs/contents/adrenotools");
        if (!contentDir.exists()) contentDir.mkdirs();

        File tmpDir = new File(contentDir, "vibe_tmp_" + System.currentTimeMillis());
        if (tmpDir.exists()) FileUtils.delete(tmpDir);
        tmpDir.mkdirs();

        String canonicalTmp = tmpDir.getCanonicalPath() + File.separator;

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            byte[] buf = new byte[16384];
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(tmpDir, entry.getName());
                String canonicalOut = outFile.getCanonicalPath();
                if (!canonicalOut.startsWith(canonicalTmp)) {
                    throw new IOException("Blocked unsafe zip path: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int len;
                        while ((len = zis.read(buf)) > 0) {
                            fos.write(buf, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        }

        File metaFile = new File(tmpDir, "meta.json");
        if (!metaFile.isFile()) {
            FileUtils.delete(tmpDir);
            return "";
        }

        try {
            JSONObject meta = new JSONObject(FileUtils.readString(metaFile));
            String driverName = meta.optString("name", "").trim();
            if (driverName.isEmpty()) {
                FileUtils.delete(tmpDir);
                return "";
            }
            // Sanitize folder name
            driverName = driverName.replace("/", "_").replace("\\", "_");
            File destDir = new File(contentDir, driverName);
            if (destDir.exists()) {
                FileUtils.delete(destDir);
            }
            if (!tmpDir.renameTo(destDir)) {
                FileUtils.delete(tmpDir);
                return "";
            }
            return driverName;
        } catch (Exception e) {
            FileUtils.delete(tmpDir);
            return "";
        }
    }

    public interface DriverInstalledCallback {
        void onInstalled(String driverId);
    }
}
