package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GitHub Auto-Updater for Mannat Engineer.
 * Locks the app until updated whenever a newer versionCode is published on GitHub.
 */
final class AppUpdater {
    private static final String UPDATE_JSON_URL =
            "https://raw.githubusercontent.com/tarsemji2024-alt/MannatHub/main/engineer/version.json";

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private AppUpdater() { }

    static void check(Activity activity, boolean mandatoryLock) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(UPDATE_JSON_URL + "?t=" + System.currentTimeMillis());
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();

                    JSONObject json = new JSONObject(sb.toString());
                    int remoteCode = json.getInt("versionCode");
                    String remoteName = json.optString("versionName", String.valueOf(remoteCode));
                    String apkUrl = json.getString("apkUrl");
                    String notes = json.optString("releaseNotes", "नया अपडेट उपलब्ध है। कृपया अभी अपडेट करें।");
                    boolean force = mandatoryLock || json.optBoolean("forceUpdate", true);

                    int currentCode = activity.getPackageManager()
                            .getPackageInfo(activity.getPackageName(), 0).versionCode;

                    if (remoteCode > currentCode) {
                        mainHandler.post(() -> {
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                showDialog(activity, remoteName, notes, apkUrl, force);
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void showDialog(Activity activity, String versionName, String notes, String apkUrl, boolean force) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle("नया अपडेट ज़रूरी है (v" + versionName + ")")
                .setMessage(notes + "\n\nइंजीनियर ऐप इस्तेमाल करने के लिए अभी अपडेट करना ज़रूरी है।")
                .setCancelable(!force)
                .setPositiveButton("अभी अपडेट करें", (d, w) -> downloadAndInstall(activity, apkUrl, force));
        if (!force) {
            b.setNegativeButton("बाद में", (d, w) -> d.dismiss());
        }
        AlertDialog dlg = b.create();
        dlg.setCanceledOnTouchOutside(!force);
        dlg.show();
    }

    private static void downloadAndInstall(Activity activity, String apkUrl, boolean force) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(activity, 20);
        layout.setPadding(pad, pad, pad, pad);

        TextView tv = new TextView(activity);
        tv.setText("अपडेट डाउनलोड हो रहा है... 0%");
        tv.setTextSize(15);
        layout.addView(tv);

        ProgressBar pb = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        layout.addView(pb);

        AlertDialog pd = new AlertDialog.Builder(activity)
                .setTitle("Mannat Engineer अपडेट")
                .setView(layout)
                .setCancelable(false)
                .create();
        pd.show();

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(apkUrl).openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.connect();

                int st = conn.getResponseCode();
                if (st == HttpURLConnection.HTTP_MOVED_TEMP || st == HttpURLConnection.HTTP_MOVED_PERM || st == HttpURLConnection.HTTP_SEE_OTHER) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = (HttpURLConnection) new URL(loc).openConnection();
                    conn.connect();
                }

                int len = conn.getContentLength();
                File dir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && !dir.exists()) dir.mkdirs();
                File apk = new File(dir, "MannatEngineer_update.apk");
                if (apk.exists()) apk.delete();

                InputStream in = conn.getInputStream();
                FileOutputStream out = new FileOutputStream(apk);
                byte[] buf = new byte[8192];
                long tot = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    tot += n;
                    out.write(buf, 0, n);
                    if (len > 0) {
                        int pct = (int) (tot * 100 / len);
                        mainHandler.post(() -> {
                            pb.setProgress(pct);
                            tv.setText("अपडेट डाउनलोड हो रहा है... " + pct + "%");
                        });
                    }
                }
                out.flush();
                out.close();
                in.close();

                mainHandler.post(() -> {
                    pd.dismiss();
                    installApk(activity, apk, force);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    pd.dismiss();
                    Toast.makeText(activity, "डाउनलोड फेल: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    if (force) showDialog(activity, "New", "डाउनलोड दोबारा प्रयास करें।", apkUrl, true);
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void installApk(Activity activity, File apk, boolean force) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity)
                    .setTitle("इंस्टॉल की अनुमति दें")
                    .setMessage("कृपया अगली स्क्रीन पर 'Allow from this source' चालू करें।")
                    .setCancelable(!force)
                    .setPositiveButton("सेटिंग्स खोलें", (d, w) -> {
                        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(i);
                    })
                    .show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(i);
    }
}
