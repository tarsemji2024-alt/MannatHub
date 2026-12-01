package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.content.pm.PackageInfoCompat;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Smart Auto-Updater for MannatEngineer:
 *  - Checks GitHub version.json
 *  - Checks if APK is already downloaded in Downloads/MannatUpdates/ (no repeat download)
 *  - Saves downloaded APK persistently so user can view/re-install anytime
 *  - Shows "Install Now" prompt immediately after Unknown Sources permission is granted
 */
final class AppUpdater {
    private static final String UPDATE_JSON_URL = "https://raw.githubusercontent.com/tarsemji2024-alt/MannatHub/main/engineer/version.json";
    private static final String APK_PREFIX = "MannatEngineer";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile File pendingInstallFile = null;
    private static volatile String pendingVersionName = null;
    private static volatile boolean pendingForce = false;

    private AppUpdater() { }

    static void check(Activity activity) {
        check(activity, false);
    }

    static void check(Activity activity, boolean manual) {
        if (manual) {
            Toast.makeText(activity, "Checking for updates...", Toast.LENGTH_SHORT).show();
        }
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(UPDATE_JSON_URL + "?t=" + System.currentTimeMillis());
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(12000);
                if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    if (manual) toast(activity, "Update check failed (HTTP " + conn.getResponseCode() + ")");
                    return;
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                JSONObject json = new JSONObject(sb.toString());
                long remoteCode = json.optLong("versionCode", 0);
                String remoteName = json.optString("versionName", String.valueOf(remoteCode));
                String apkUrl = json.optString("apkUrl", "").trim();
                String notes = json.optString("releaseNotes", "New update available.");
                boolean force = json.optBoolean("forceUpdate", true);

                long localCode = getLocalVersionCode(activity);
                if (remoteCode > localCode && !apkUrl.isEmpty()) {
                    File cachedApk = getSavedApkFile(activity, remoteCode);
                    boolean alreadyDownloaded = cachedApk.exists() && cachedApk.length() > 500_000L;
                    mainHandler.post(() -> {
                        if (activity.isFinishing()) return;
                        if (alreadyDownloaded) {
                            showInstallReadyDialog(activity, cachedApk, remoteName, notes, force);
                        } else {
                            showUpdateAvailableDialog(activity, remoteCode, remoteName, apkUrl, notes, force);
                        }
                    });
                } else if (manual) {
                    File latestLocal = findLatestSavedApk(activity);
                    mainHandler.post(() -> {
                        if (activity.isFinishing()) return;
                        if (latestLocal != null) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Up to date (v" + getLocalVersionName(activity) + ")")
                                    .setMessage("Your app is already on the latest version.\n\nSaved update file found: " + latestLocal.getName())
                                    .setPositiveButton("Install Saved APK", (d, w) -> promptAndInstall(activity, latestLocal, getLocalVersionName(activity), false))
                                    .setNegativeButton("OK", null)
                                    .show();
                        } else {
                            Toast.makeText(activity, "✅ App is already up to date (v" + getLocalVersionName(activity) + ")", Toast.LENGTH_LONG).show();
                        }
                    });
                }
            } catch (Exception e) {
                if (manual) toast(activity, "Could not check update. Check internet.");
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    /** Call from Activity.onResume() so after enabling Unknown Sources, "Install Now" appears immediately. */
    static void onResume(Activity activity) {
        final File apk = pendingInstallFile;
        if (apk == null || !apk.exists()) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || activity.getPackageManager().canRequestPackageInstalls()) {
            final String vName = pendingVersionName != null ? pendingVersionName : "";
            final boolean force = pendingForce;
            pendingInstallFile = null;
            mainHandler.post(() -> {
                if (!activity.isFinishing()) {
                    showInstallReadyDialog(activity, apk, vName, "Permission enabled. Tap Install Now to update.", force);
                }
            });
        }
    }

    private static void showUpdateAvailableDialog(Activity activity, long remoteCode, String remoteName,
                                                  String apkUrl, String notes, boolean force) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle("🎉 New Update Available (v" + remoteName + ")")
                .setMessage(notes)
                .setCancelable(!force)
                .setPositiveButton("Download Update", (d, w) -> downloadApk(activity, remoteCode, remoteName, apkUrl, force));
        if (!force) {
            b.setNegativeButton("Later", null);
        }
        b.show();
    }

    private static void showInstallReadyDialog(Activity activity, File apkFile, String versionName,
                                               String notes, boolean force) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle("📦 Update Ready (v" + versionName + ")")
                .setMessage(notes + "\n\nSaved in: " + apkFile.getName())
                .setCancelable(!force)
                .setPositiveButton("Install Now", (d, w) -> promptAndInstall(activity, apkFile, versionName, force));
        if (!force) {
            b.setNegativeButton("Later", null);
        }
        b.show();
    }

    private static void downloadApk(Activity activity, long remoteCode, String remoteName,
                                    String apkUrl, boolean force) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        TextView statusTv = new TextView(activity);
        statusTv.setText("Downloading update... 0%");
        statusTv.setTextSize(15f);
        statusTv.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(statusTv);

        ProgressBar pb = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = pad / 2;
        box.addView(pb, lp);

        AlertDialog progDlg = new AlertDialog.Builder(activity)
                .setTitle("⬇️ Downloading v" + remoteName)
                .setView(box)
                .setCancelable(false)
                .create();
        progDlg.show();

        executor.execute(() -> {
            File outFile = getSavedApkFile(activity, remoteCode);
            File tmpFile = new File(outFile.getParentFile(), outFile.getName() + ".tmp");
            if (tmpFile.exists()) tmpFile.delete();

            HttpURLConnection conn = null;
            try {
                String currentUrl = apkUrl;
                for (int hop = 0; hop < 6; hop++) {
                    conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(45000);
                    conn.setInstanceFollowRedirects(false);
                    int code = conn.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = conn.getHeaderField("Location");
                        conn.disconnect();
                        currentUrl = new URL(new URL(currentUrl), loc).toString();
                        continue;
                    }
                    break;
                }
                if (conn == null || conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new Exception("HTTP error");
                }
                long total = conn.getContentLengthLong();
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream fos = new FileOutputStream(tmpFile)) {
                    byte[] buf = new byte[16384];
                    long done = 0;
                    int lastPct = -1;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pct = (int) Math.min(100, (done * 100L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final int pShow = pct;
                                mainHandler.post(() -> {
                                    pb.setIndeterminate(false);
                                    pb.setProgress(pShow);
                                    statusTv.setText("Downloading update... " + pShow + "%");
                                });
                            }
                        }
                    }
                    fos.flush();
                }
                if (outFile.exists()) outFile.delete();
                if (!tmpFile.renameTo(outFile)) {
                    throw new Exception("Could not save update file");
                }
                mainHandler.post(() -> {
                    try { progDlg.dismiss(); } catch (Exception ignored) { }
                    showInstallReadyDialog(activity, outFile, remoteName,
                            "Update downloaded and saved on your phone.", force);
                });
            } catch (Exception e) {
                if (tmpFile.exists()) tmpFile.delete();
                mainHandler.post(() -> {
                    try { progDlg.dismiss(); } catch (Exception ignored) { }
                    Toast.makeText(activity, "Download failed. Please try again.", Toast.LENGTH_LONG).show();
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void promptAndInstall(Activity activity, File apkFile, String versionName, boolean force) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            pendingInstallFile = apkFile;
            pendingVersionName = versionName;
            pendingForce = force;
            Toast.makeText(activity, "Please enable 'Allow from this source' and press Back.", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            return;
        }
        launchInstaller(activity, apkFile);
    }

    private static void launchInstaller(Activity activity, File apkFile) {
        try {
            Uri uri = FileProvider.getUriForFile(
                    activity, activity.getPackageName() + ".fileprovider", apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, "Could not open installer: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static File getUpdatesDir(Activity activity) {
        File base = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (base == null) base = activity.getFilesDir();
        File dir = new File(base, "MannatUpdates");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File getSavedApkFile(Activity activity, long versionCode) {
        return new File(getUpdatesDir(activity), APK_PREFIX + "_v" + versionCode + ".apk");
    }

    private static File findLatestSavedApk(Activity activity) {
        File[] list = getUpdatesDir(activity).listFiles();
        if (list == null) return null;
        File best = null;
        for (File f : list) {
            if (f.isFile() && f.getName().endsWith(".apk") && f.length() > 500_000L) {
                if (best == null || f.lastModified() > best.lastModified()) best = f;
            }
        }
        return best;
    }

    private static long getLocalVersionCode(Activity activity) {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            return PackageInfoCompat.getLongVersionCode(pi);
        } catch (Exception e) {
            return 1L;
        }
    }

    private static String getLocalVersionName(Activity activity) {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0";
        } catch (Exception e) {
            return "1.0";
        }
    }

    private static void toast(Activity activity, String msg) {
        mainHandler.post(() -> Toast.makeText(activity, msg, Toast.LENGTH_LONG).show());
    }
}
