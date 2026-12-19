package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GitHub से अपडेट: जाँच -> डाउनलोड (फ़ोन में सेव) -> जाँच (वही ऐप, वही key) -> "Install Now"।
 * साथ ही मैसेज में क्लिकेबल ब्राउज़र लिंक भी दिखता है ताकि यूज़र सीधे ब्राउज़र से भी APK डाउनलोड कर सके।
 */
final class AppUpdater {
    private AppUpdater() { }

    private static final String APP_LABEL = "Mannat Hub";
    private static final String APK_PREFIX = "MannatHub";
    private static final String DEFAULT_APK_URL =
            "https://github.com/tarsemji2024-alt/MannatHub/releases/latest/download/MannatHub.apk";
    private static final String META_URL =
            "https://github.com/tarsemji2024-alt/MannatHub/releases/latest/download/version-hub.json";
    private static final String META_URL_BACKUP =
            "https://raw.githubusercontent.com/tarsemji2024-alt/MannatHub/main/version.json";
    /** true: नई वर्शन आने पर अपडेट होने तक ऐप लॉक (अगर version फ़ाइल में forceUpdate न लिखा हो तब भी) */
    private static final boolean LOCK_DEFAULT = false;
    private static final int KEEP_FILES = 3;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static AlertDialog shown;

    private static final class Meta {
        int code;
        String name = "", notes = "", apkUrl = "";
        boolean force;
    }

    // ---------------------------------------------------------------- बाहर से बुलाने वाले

    /** ऐप खुलते समय चुपचाप जाँच: नई वर्शन हो तभी संदेश */
    static void check(final Activity a) {
        IO.execute(() -> {
            try {
                final Meta m = fetchMeta();
                if (m == null) return;
                prefs(a).edit().putInt("code", m.code).putString("name", m.name).putString("notes", m.notes)
                        .putString("url", m.apkUrl).putBoolean("force", m.force).apply();
                if (m.code > currentCode(a)) UI.post(() -> showAvailable(a, m));
            } catch (Exception ignored) { }
        });
    }

    /** onResume में: अनुमति देकर लौटे तो इंस्टॉल फिर पूछो; लॉक वाली ऐप में अपडेट पूरा न हुआ हो तो संदेश दोबारा */
    static void resume(final Activity a) {
        SharedPreferences p = prefs(a);
        int latest = p.getInt("code", 0);
        if (latest <= currentCode(a) || a.isFinishing()) return;
        if (shown != null && shown.isShowing()) return;
        Meta m = new Meta();
        m.code = latest;
        m.name = p.getString("name", "");
        m.notes = p.getString("notes", "");
        m.apkUrl = p.getString("url", DEFAULT_APK_URL);
        m.force = p.getBoolean("force", LOCK_DEFAULT);
        if (p.getBoolean("pending", false)) {
            p.edit().putBoolean("pending", false).apply();
            File f = fileFor(a, m.code);
            if (f.exists() && verify(a, f, m) == null) { promptInstall(a, f, m); return; }
        }
        if (m.force) showAvailable(a, m);
    }

    /** Profile के अंदर "Update" बटन */
    static void openManual(final Activity a) {
        final Meta[] latest = new Meta[1];
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 6));
        final TextView info = tv(a, "", 15, 0xFFFACC15, true);
        final TextView status = tv(a, "GitHub पर नई वर्शन देखी जा रही है...", 14, 0xFFFFB74D, true);
        final LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout savedBox = new LinearLayout(a);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(tv(a, APP_LABEL + " - Update", 20, 0xFFF472B6, true), lp(0, 8, 0, 10));
        box.addView(info);
        box.addView(status, lp(0, 8, 0, 8));
        box.addView(actions);
        box.addView(savedBox, lp(0, 12, 0, 0));
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setView(sv)
                .setNegativeButton("बंद करें", null)
                .create();
        dlg.show();
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF000000);
        bg.setCornerRadius(dp(a, 26));
        bg.setStroke(dp(a, 2), Color.WHITE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(bg);
        dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xFFF472B6);
        info.setText("अभी इंस्टॉल: v" + currentName(a) + "  (कोड " + currentCode(a) + ")");
        fillSaved(a, savedBox, dlg);
        IO.execute(() -> {
            Meta m = null;
            try { m = fetchMeta(); } catch (Exception ignored) { }
            final Meta mm = m;
            UI.post(() -> {
                if (!dlg.isShowing()) return;
                if (mm == null) {
                    status.setText("जाँच नहीं हो पाई। इंटरनेट देखकर दोबारा कोशिश कीजिए।");
                    return;
                }
                latest[0] = mm;
                prefs(a).edit().putInt("code", mm.code).putString("name", mm.name).putString("notes", mm.notes)
                        .putString("url", mm.apkUrl).putBoolean("force", mm.force).apply();
                if (mm.code > currentCode(a)) {
                    boolean have = fileFor(a, mm.code).exists();
                    status.setText("नई वर्शन मिली: v" + mm.name + (have ? "  (फ़ोन में डाउनलोड रखी है)" : ""));
                    status.setTextColor(0xFF4ADE80);

                    TextView go = button(a, have ? "⬆  Install Now" : "⬇  Download v" + mm.name, 0xFF16A34A);
                    go.setOnClickListener(v -> { dlg.dismiss(); startFlow(a, mm); });
                    actions.addView(go);

                    // ब्राउज़र से सीधा डाउनलोड करने का बटन और क्लिकेबल लिंक
                    TextView browserBtn = button(a, "🌐  ब्राउज़र से डाउनलोड करें", 0xFF2563EB);
                    browserBtn.setOnClickListener(v -> openInBrowser(a, mm.apkUrl));
                    actions.addView(browserBtn, lp(0, 8, 0, 0));

                    TextView linkTv = linkTv(a, "डाउनलोड लिंक:\n" + mm.apkUrl, 12, 0xFF60A5FA);
                    actions.addView(linkTv, lp(0, 8, 0, 0));

                    if (!mm.notes.isEmpty()) actions.addView(tv(a, mm.notes, 13, 0xFFB4B6CC, false), lp(0, 8, 0, 0));
                } else {
                    status.setText("✔ आपके पास सबसे नई वर्शन है (v" + mm.name + ")");
                    status.setTextColor(0xFF4ADE80);
                }
            });
        });
    }

    // पुराने बुलावों से मेल (HomeActivity / HubActivity में पहले से लिखे हुए)
    static void check(Activity a, boolean manual) { if (manual) openManual(a); else check(a); }

    static void onResume(Activity a) { resume(a); }

    // ---------------------------------------------------------------- संदेश और डाउनलोड

    private static void showAvailable(final Activity a, final Meta m) {
        if (a.isFinishing()) return;
        if (shown != null && shown.isShowing()) shown.dismiss();
        boolean have = fileFor(a, m.code).exists();
        String url = (m.apkUrl == null || m.apkUrl.trim().isEmpty()) ? DEFAULT_APK_URL : m.apkUrl.trim();

        String rawMsg = (m.notes.isEmpty() ? "ऐप की नई वर्शन उपलब्ध है।" : m.notes)
                + "\n\nब्राउज़र से डाउनलोड करने के लिए लिंक पर क्लिक करें:\n" + url
                + (m.force ? "\n\nऐप चलाने के लिए अभी अपडेट करना ज़रूरी है।" : "\n\nक्या अभी अपडेट करना चाहते हैं?")
                + (have ? "\n\n(अपडेट फ़ोन में डाउनलोड रखा है, सीधा इंस्टॉल होगा।)" : "");

        SpannableString spannable = new SpannableString(rawMsg);
        Linkify.addLinks(spannable, Linkify.WEB_URLS);

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("नया अपडेट आया है (v" + m.name + ")")
                .setMessage(spannable)
                .setCancelable(!m.force)
                .setPositiveButton(have ? "Install Now" : "डाउनलोड करें", null);
        if (!m.force) b.setNegativeButton("बाद में", null);

        shown = b.create();
        shown.setCanceledOnTouchOutside(!m.force);
        shown.show();

        // Dialog के अंदर लिंक को क्लिक करने योग्य बनाएँ (सीधा ब्राउज़र में खुलेगा)
        TextView msgView = shown.findViewById(android.R.id.message);
        if (msgView != null) {
            msgView.setMovementMethod(LinkMovementMethod.getInstance());
            msgView.setLinkTextColor(0xFF3B82F6);
        }

        // लॉक वाली ऐप में बटन दबाने पर डायलॉग बंद न हो
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> startFlow(a, m));
    }

    private static void openInBrowser(Activity a, String url) {
        try {
            String target = (url == null || url.trim().isEmpty()) ? DEFAULT_APK_URL : url.trim();
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target)));
        } catch (Exception e) {
            Toast.makeText(a, "ब्राउज़र नहीं खुला: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** फ़ोन में वही वर्शन रखी हो तो सीधा इंस्टॉल, वरना डाउनलोड */
    private static void startFlow(final Activity a, final Meta m) {
        File f = fileFor(a, m.code);
        if (f.exists()) {
            String err = verify(a, f, m);
            if (err == null) { promptInstall(a, f, m); return; }
            f.delete();                                      // ख़राब फ़ाइल हटाकर नई डाउनलोड
        }
        download(a, m);
    }

    private static void download(final Activity a, final Meta m) {
        if (shown != null && shown.isShowing()) shown.dismiss();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 22), dp(a, 18), dp(a, 22), dp(a, 8));
        final TextView t = tv(a, "डाउनलोड हो रहा है... 0%", 15, Color.WHITE, false);
        final ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        box.addView(t);
        box.addView(pb, lp(0, 10, 0, 0));
        final boolean[] cancelled = {false};
        final AlertDialog pd = new AlertDialog.Builder(a)
                .setTitle(APP_LABEL + " अपडेट")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("रद्द करें", (d, w) -> cancelled[0] = true)
                .create();
        pd.show();
        IO.execute(() -> {
            File dir = dir(a);
            File part = new File(dir, APK_PREFIX + "_v" + m.code + ".apk.part");
            File dest = fileFor(a, m.code);
            String fail = null;
            HttpURLConnection c = null;
            try {
                c = open(m.apkUrl);
                long len = c.getContentLength();
                String type = c.getContentType();
                if (type != null && type.toLowerCase(Locale.ROOT).contains("text/html")) throw new Exception("APK की जगह वेब पेज मिला। Release में APK जुड़ी है?");
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                    byte[] buf = new byte[16384];
                    long total = 0;
                    int n;
                    int lastPct = -1;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled[0]) throw new Exception("रद्द किया");
                        out.write(buf, 0, n);
                        total += n;
                        if (len > 0) {
                            final int pct = (int) (total * 100 / len);
                            if (pct != lastPct) {
                                lastPct = pct;
                                UI.post(() -> { pb.setProgress(pct); t.setText("डाउनलोड हो रहा है... " + pct + "%"); });
                            }
                        }
                    }
                    out.flush();
                    if (len > 0 && total != len) throw new Exception("डाउनलोड अधूरा रहा (" + total + " / " + len + ")");
                }
                if (dest.exists()) dest.delete();
                if (!part.renameTo(dest)) throw new Exception("फ़ाइल सेव नहीं हो पाई");
            } catch (Exception e) {
                fail = e.getMessage() == null ? "डाउनलोड फेल" : e.getMessage();
                part.delete();
            } finally {
                if (c != null) c.disconnect();
            }
            final String failMsg = fail;
            UI.post(() -> {
                pd.dismiss();
                if (failMsg != null) { downloadFailed(a, m, failMsg); return; }
                String err = verify(a, dest, m);
                if (err != null) { dest.delete(); problem(a, m, err); return; }
                prune(a);
                promptInstall(a, dest, m);
            });
        });
    }

    private static void downloadFailed(final Activity a, final Meta m, String msg) {
        String url = (m.apkUrl == null || m.apkUrl.trim().isEmpty()) ? DEFAULT_APK_URL : m.apkUrl.trim();
        SpannableString spannable = new SpannableString(
                msg + "\n\nइंटरनेट देखकर दोबारा कोशिश करें या नीचे लिंक पर क्लिक करके ब्राउज़र से डाउनलोड करें:\n" + url
        );
        Linkify.addLinks(spannable, Linkify.WEB_URLS);

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("डाउनलोड नहीं हुआ")
                .setMessage(spannable)
                .setCancelable(!m.force)
                .setPositiveButton("दोबारा कोशिश", (d, w) -> download(a, m));
        if (!m.force) b.setNegativeButton("बंद करें", null);
        AlertDialog dlg = b.show();
        TextView msgView = dlg.findViewById(android.R.id.message);
        if (msgView != null) {
            msgView.setMovementMethod(LinkMovementMethod.getInstance());
            msgView.setLinkTextColor(0xFF3B82F6);
        }
    }

    private static void problem(final Activity a, final Meta m, String err) {
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("यह अपडेट इंस्टॉल नहीं हो सकता")
                .setMessage(err)
                .setCancelable(!m.force)
                .setPositiveButton("दोबारा डाउनलोड", (d, w) -> download(a, m));
        if (!m.force) b.setNegativeButton("बंद करें", null);
        b.show();
    }

    // ---------------------------------------------------------------- इंस्टॉल

    private static void promptInstall(final Activity a, final File apk, final Meta m) {
        if (a.isFinishing()) return;
        if (shown != null && shown.isShowing()) shown.dismiss();
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("अपडेट तैयार है (v" + m.name + ")")
                .setMessage("अपडेट फ़ोन में सेव हो गया (" + mb(apk.length()) + ")।\nअब Install Now दबाइए। पुराना डेटा सुरक्षित रहेगा।")
                .setCancelable(!m.force)
                .setPositiveButton("Install Now", null);
        if (!m.force) b.setNegativeButton("बाद में", null);
        shown = b.create();
        shown.setCanceledOnTouchOutside(!m.force);
        shown.show();
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> installNow(a, apk, m));
    }

    private static void installNow(final Activity a, File apk, final Meta m) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !a.getPackageManager().canRequestPackageInstalls()) {
            prefs(a).edit().putBoolean("pending", true).apply();
            AlertDialog.Builder b = new AlertDialog.Builder(a)
                    .setTitle("इंस्टॉल की अनुमति दीजिए")
                    .setMessage("अगली स्क्रीन पर '" + APP_LABEL + "' के आगे \"Allow from this source\" चालू करके वापस आइए। फिर Install Now आएगा।")
                    .setCancelable(!m.force)
                    .setPositiveButton("सेटिंग्स खोलें", (d, w) -> {
                        try {
                            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + a.getPackageName())));
                        } catch (Exception e) {
                            Toast.makeText(a, "सेटिंग्स नहीं खुलीं", Toast.LENGTH_LONG).show();
                        }
                    });
            if (!m.force) b.setNegativeButton("बाद में", null);
            b.show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "इंस्टॉलर नहीं खुला: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- जाँच: वही ऐप, नई वर्शन, वही key

    /** सब ठीक हो तो null, वरना कारण (हिंदी में) */
    private static String verify(Context c, File f, Meta m) {
        try {
            if (f.length() < 200 * 1024) return "डाउनलोड की फ़ाइल बहुत छोटी है, शायद अधूरी या APK नहीं है।";
            try (FileInputStream in = new FileInputStream(f)) {
                if (in.read() != 'P' || in.read() != 'K') return "यह फ़ाइल APK नहीं है।";
            }
            PackageManager pm = c.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            PackageInfo arch = pm.getPackageArchiveInfo(f.getAbsolutePath(), flags);
            if (arch == null) return "APK ख़राब है (package invalid)। दोबारा डाउनलोड कीजिए।";
            if (!c.getPackageName().equals(arch.packageName)) {
                return "इस APK का पैकेज नाम अलग है (" + arch.packageName + ")। यह इस ऐप का अपडेट नहीं है।";
            }
            long newCode = Build.VERSION.SDK_INT >= 28 ? arch.getLongVersionCode() : arch.versionCode;
            if (newCode <= currentCode(c)) return "यह APK पुरानी या वही वर्शन है (कोड " + newCode + ")।";
            Signature[] a = sigs(arch);
            Signature[] b = sigs(pm.getPackageInfo(c.getPackageName(), flags));
            if (a != null && b != null && a.length > 0 && b.length > 0 && !Arrays.deepEquals(toBytes(a), toBytes(b))) {
                return "इस APK पर signing key अलग है, इसलिए यह पुरानी ऐप के ऊपर इंस्टॉल नहीं होगी।\n\n"
                        + "हल: GitHub में पुरानी ही key (DEBUG_KEYSTORE_B64) से बिल्ड कीजिए। "
                        + "अभी के लिए: पहले ऐप का Backup लेकर पुरानी ऐप हटाइए, फिर नई इंस्टॉल कीजिए।";
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static Signature[] sigs(PackageInfo p) {
        if (p == null) return null;
        if (Build.VERSION.SDK_INT >= 28) {
            if (p.signingInfo == null) return null;
            return p.signingInfo.hasMultipleSigners() ? p.signingInfo.getApkContentsSigners() : p.signingInfo.getSigningCertificateHistory();
        }
        return p.signatures;
    }

    private static byte[][] toBytes(Signature[] s) {
        byte[][] r = new byte[s.length][];
        for (int i = 0; i < s.length; i++) r[i] = s[i].toByteArray();
        return r;
    }

    // ---------------------------------------------------------------- सेव की हुई APK की सूची

    private static void fillSaved(final Activity a, final LinearLayout box, final AlertDialog parent) {
        box.removeAllViews();
        File[] files = savedFiles(a);
        if (files.length == 0) return;
        box.addView(tv(a, "फ़ोन में सेव की हुई अपडेट फ़ाइलें", 13, 0xFF9A9CB5, true));
        SimpleDateFormat df = new SimpleDateFormat("dd-MM-yyyy", Locale.US);
        for (final File f : files) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(a, 6), 0, dp(a, 6));
            String code = f.getName().replaceAll("[^0-9]+", " ").trim();
            row.addView(tv(a, "कोड " + code + "  •  " + mb(f.length()) + "  •  " + df.format(new Date(f.lastModified())), 13, Color.WHITE, false),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            TextView inst = tv(a, "Install", 13, 0xFF4ADE80, true);
            inst.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
            inst.setOnClickListener(v -> {
                Meta m = new Meta();
                try { m.code = Integer.parseInt(code.split(" ")[0]); } catch (Exception e) { m.code = 0; }
                m.name = String.valueOf(m.code);
                String err = verify(a, f, m);
                parent.dismiss();
                if (err != null) problem(a, m, err); else promptInstall(a, f, m);
            });
            TextView del = tv(a, "Delete", 13, 0xFFFF8A8A, true);
            del.setPadding(dp(a, 10), dp(a, 6), dp(a, 4), dp(a, 6));
            del.setOnClickListener(v -> { f.delete(); fillSaved(a, box, parent); });
            row.addView(inst);
            row.addView(del);
            box.addView(row);
        }
    }

    private static File[] savedFiles(Context c) {
        File[] fs = dir(c).listFiles((d, n) -> n.startsWith(APK_PREFIX + "_v") && n.endsWith(".apk"));
        if (fs == null) return new File[0];
        Arrays.sort(fs, new Comparator<File>() {
            @Override public int compare(File x, File y) { return Long.compare(y.lastModified(), x.lastModified()); }
        });
        return fs;
    }

    /** सबसे नई KEEP_FILES फ़ाइलें रखो, बाकी हटाओ */
    private static void prune(Context c) {
        File[] fs = savedFiles(c);
        for (int i = KEEP_FILES; i < fs.length; i++) fs[i].delete();
    }

    // ---------------------------------------------------------------- छोटे औज़ार

    private static Meta fetchMeta() throws Exception {
        for (String u : new String[]{META_URL, META_URL_BACKUP}) {
            HttpURLConnection c = null;
            try {
                c = open(u + (u.contains("raw.githubusercontent") ? "?t=" + System.currentTimeMillis() : ""));
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject j = new JSONObject(sb.toString());
                Meta m = new Meta();
                m.code = j.getInt("versionCode");
                m.name = j.optString("versionName", String.valueOf(m.code));
                m.apkUrl = j.optString("apkUrl", DEFAULT_APK_URL);
                if (m.apkUrl == null || m.apkUrl.trim().isEmpty()) m.apkUrl = DEFAULT_APK_URL;
                m.notes = j.optString("releaseNotes", "");
                m.force = j.optBoolean("forceUpdate", LOCK_DEFAULT);
                return m;
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return null;
    }

    /** GitHub के redirect (github.com -> objects.githubusercontent.com) हाथ से फ़ॉलो करता है */
    private static HttpURLConnection open(String url) throws Exception {
        String cur = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "MannatApp");
            int st = c.getResponseCode();
            if (st == 301 || st == 302 || st == 303 || st == 307 || st == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new Exception("redirect में पता नहीं मिला");
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            if (st != 200) { c.disconnect(); throw new Exception("सर्वर ने " + st + " दिया (फ़ाइल नहीं मिली)"); }
            return c;
        }
        throw new Exception("बहुत ज़्यादा redirect");
    }

    private static File dir(Context c) {
        File d = new File(c.getExternalFilesDir(null), "updates");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File fileFor(Context c, int code) { return new File(dir(c), APK_PREFIX + "_v" + code + ".apk"); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("app_updater", Context.MODE_PRIVATE); }

    @SuppressWarnings("deprecation")
    private static int currentCode(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) { return 0; }
    }

    private static String currentName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private static String mb(long b) { return String.format(Locale.US, "%.1f MB", b / 1048576.0); }

    private static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    private static LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(l, t, r, b);
        return p;
    }

    private static TextView tv(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private static TextView linkTv(Context c, String s, float sp, int color) {
        SpannableString spStr = new SpannableString(s);
        Linkify.addLinks(spStr, Linkify.WEB_URLS);
        TextView t = new TextView(c);
        t.setText(spStr);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLinkTextColor(color);
        t.setMovementMethod(LinkMovementMethod.getInstance());
        return t;
    }

    private static TextView button(Context c, String s, int color) {
        TextView t = tv(c, s, 15, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, 12));
        t.setBackground(g);
        return t;
    }
}
