package com.mannatcommunication.hub;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Truecaller की Call History की सूची में एक-एक नंबर पर दबाता है, खुली स्क्रीन से नाम + नंबर पढ़कर
 * Phone Book में सेव करता है, Back करता है और अगले पर जाता है। "रोकें" से कभी भी रुक जाता है।
 * Accessibility सर्विस (WhatsAppSendService) चालू होनी चाहिए। Truecaller की स्क्रीन बदले तो यह चूक सकता है,
 * इसलिए lastDump में स्क्रीन की जानकारी रखता है (Debug कॉपी)।
 */
final class TcHistory {
    private TcHistory() { }

    interface Listener {
        void onProgress(int seen, int saved, String number, String name);

        void onFinished(boolean ok, String message, int seen, int saved);
    }

    private static final String TC = NameSearch.TC;
    private static final long TICK_MS = 500;
    private static final long DETAIL_MIN_MS = 1500;
    private static final long NAME_STABLE_MS = 1300;
    private static final long DETAIL_MAX_MS = 9000;
    private static final int LIST = 1, OPENED = 2, BACKING = 3;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile boolean running;
    static volatile String lastDump = "";

    private static Context app;
    private static Class<?> returnTo;
    private static Listener listener;
    private static int state, seen, saved, emptyScrolls, launchTries, clickTries;
    private static long stateAt, launchedAt, candSince;
    private static String rowKey = "", rowText = "", candName = "", candNum = "";
    private static final Set<String> done = new HashSet<>();
    // पहले चेक हो चुके नाम (ऐप बंद होने पर भी याद)
    private static final Set<String> known = new HashSet<>();
    private static final Set<String> knownThisRun = new HashSet<>();
    private static final int STOP_AFTER_KNOWN = 30;
    private static boolean wasComplete;
    private static int knownRun;
    private static String rowWho = "", lastSig = "";
    private static boolean tabTried, listDumped, detailDumped;
    private static final StringBuilder LOG = new StringBuilder();
    private static long startedAt, progressAt;
    private static String lastPkg = "";
    private static final long STUCK_MS = 45000;

    private static void log(String msg) {
        if (LOG.length() < 40000)
            LOG.append((SystemClock.uptimeMillis() - startedAt) / 1000).append("s  ").append(msg).append('\n');
    }

    private static void logScreen(String title, AccessibilityNodeInfo root) {
        log("---- " + title + " ----\n" + dump(root));
    }

    static boolean isRunning() { return running; }

    private static android.view.View stopView;

    /** Truecaller के ऊपर तैरता "रोकें" बटन */
    private static void showStop() {
        WhatsAppSendService s = WhatsAppSendService.live();
        if (s == null || stopView != null) return;
        try {
            android.widget.TextView b = new android.widget.TextView(s);
            b.setText("■ रोकें");
            b.setTextSize(16);
            b.setTextColor(0xFFFFFFFF);
            b.setPadding(36, 24, 36, 24);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xFFDC2626);
            bg.setCornerRadius(48);
            b.setBackground(bg);
            b.setOnClickListener(v -> cancel());
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(-2, -2,
                    android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL;
            ((android.view.WindowManager) s.getSystemService(Context.WINDOW_SERVICE)).addView(b, lp);
            stopView = b;
        } catch (Exception e) { log("रोकें बटन नहीं बना: " + e); }
    }

    private static void hideStop() {
        if (stopView == null) return;
        try {
            ((android.view.WindowManager) stopView.getContext().getSystemService(Context.WINDOW_SERVICE)).removeView(stopView);
        } catch (Exception ignored) { }
        stopView = null;
    }

    private static boolean wasInTc;
    private static long leftAt;

    static void setListener(Listener l) { listener = l; }

    static boolean start(Context ctx, Class<?> back, Listener l) {
        if (running || NameSearch.isRunning()) return false;
        app = ctx.getApplicationContext();
        returnTo = back;
        listener = l;
        done.clear();
        android.content.SharedPreferences sp = app.getSharedPreferences("tc_scan", 0);
        known.clear();
        known.addAll(sp.getStringSet("known", new HashSet<>()));
        knownThisRun.clear();
        knownRun = 0;
        lastSig = "";
        wasComplete = sp.getBoolean("complete", false);
        sp.edit().putBoolean("complete", false).apply();
        seen = 0;
        saved = 0;
        emptyScrolls = 0;
        launchTries = 1;
        tabTried = false;
        lastDump = "";
        listDumped = false;
        detailDumped = false;
        lastPkg = "";
        rowKey = "";
        clickTries = 0;
        LOG.setLength(0);
        startedAt = SystemClock.uptimeMillis();
        progressAt = startedAt;
        log("TcHistory रिपोर्ट v2, Android " + Build.VERSION.SDK_INT);
        state = LIST;
        stateAt = SystemClock.uptimeMillis();
        running = true;
        wasInTc = false;
        leftAt = 0;
        showStop();
        launchTruecaller();
        launchedAt = SystemClock.uptimeMillis();
        H.removeCallbacks(TICK);
        H.postDelayed(TICK, 1800);
        return true;
    }

    /** फ़ोन कॉल चल रही है या घंटी बज रही है */
    static boolean inCall(Context c) {
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int m = am.getMode();
        return m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_RINGTONE;
    }

    private static AccessibilityNodeInfo byDesc(AccessibilityNodeInfo n, String desc) {
        if (n == null) return null;
        CharSequence d = n.getContentDescription();
        if (d != null && desc.contentEquals(d)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = byDesc(n.getChild(i), desc);
            if (r != null) return r;
        }
        return null;
    }

    /** पंक्ति का नाम: "9h" जैसे बैज को छोड़कर पहला लिखा हुआ */
    private static AccessibilityNodeInfo nameNode(AccessibilityNodeInfo n) {
        if (n == null) return null;
        CharSequence t = n.getText();
        if (t != null) {
            String x = t.toString().trim();
            if (x.length() > 1 && !x.matches("\\d{1,3}[smhdw]")) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = nameNode(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private static boolean tap(AccessibilityService s, int x, int y) {
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(x, y);
        android.accessibilityservice.GestureDescription g =
                new android.accessibilityservice.GestureDescription.Builder()
                        .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60))
                        .build();
        return s.dispatchGesture(g, null, null);
    }

    static void cancel() {
        if (running) finish(false, "रोक दिया गया");
    }

    private static void launchTruecaller() {
        try {
            Intent i = app.getPackageManager().getLaunchIntentForPackage(TC);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                app.startActivity(i);
            }
        } catch (Exception ignored) { }
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            try {
                tick();
            } catch (Exception e) {
                finish(false, "रुक गया: " + e);
                return;
            }
            if (running) H.postDelayed(this, TICK_MS);
        }
    };

    private static void tick() {
        if (!running) return;
        long now = SystemClock.uptimeMillis();
        WhatsAppSendService svc = WhatsAppSendService.live();
        if (svc == null) { finish(false, "Accessibility बंद हो गई"); return; }
        AccessibilityNodeInfo root = svc.getRootInActiveWindow();
        String pkg = root == null || root.getPackageName() == null ? "(कोई स्क्रीन नहीं)" : root.getPackageName().toString();
        if (!pkg.equals(lastPkg)) { lastPkg = pkg; log("सामने: " + pkg); }
        if (now - progressAt > STUCK_MS) {
            if (root != null) logScreen("अटका, state=" + state, root);
            finish(false, "45 सेकंड से अटका था");
            return;
        }
        boolean inTc = root != null && root.getPackageName() != null && TC.contentEquals(root.getPackageName());
        // कॉल लगते/आते ही पूरा ऑटोमेशन बंद
        if (TcHistory.inCall(app)) { finish(false, "कॉल लग गई, इसलिए रोक दिया"); return; }
        if (inTc) { wasInTc = true; leftAt = 0; }
        if (!inTc) {
            // Truecaller खुलने के बाद बाहर आए (Back/Home) तो रुको, दोबारा मत खोलो
            if (wasInTc) {
                if (leftAt == 0) leftAt = now;
                else if (now - leftAt > 1500) finish(false, "Truecaller से बाहर आए, रोक दिया");
                return;
            }
            if (now - launchedAt > 5000) {
                if (launchTries >= 5) { finish(false, "Truecaller खुल नहीं रहा"); return; }
                launchTries++;
                launchedAt = now;
                launchTruecaller();
            }
            return;
        }
        launchTries = 0;
        if (closeAd(root)) return;

        if (state == LIST) { onList(svc, root, now); return; }
        if (state == OPENED) { onDetail(svc, root, now); return; }
        if (state == BACKING) {
            if (now - stateAt > 700) {
                if (listContainer(root) != null) { state = LIST; stateAt = now; }
                else if (now - stateAt > 3500) {            // Back से सूची नहीं लौटी: एक बार और Back
                    svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    stateAt = now;
                }
            }
        }
    }

    // ------------------------------------------------------------------ सूची

    private static void onList(WhatsAppSendService svc, AccessibilityNodeInfo root, long now) {
        AccessibilityNodeInfo list = listContainer(root);
        if (list == null) {
            if (!tabTried || now - stateAt > 6000) {
                tabTried = true;
                AccessibilityNodeInfo tab = findByLabel(root, new String[]{"calls", "call history", "history", "recent", "recents"});
                if (tab != null) click(tab);
            }
            if (now - stateAt > 25000) {
                lastDump = dump(root);
                finish(false, "Truecaller की Call History नहीं मिली");
            }
            return;
        }
        if (!listDumped) { listDumped = true; log("सूची: " + list.getClassName()); logScreen("सूची", root); }
        // अगली अनदेखी पंक्ति
        for (int i = 0; i < list.getChildCount(); i++) {
            AccessibilityNodeInfo row = list.getChild(i);
            if (row == null || !row.isVisibleToUser()) continue;
            List<String> texts = new ArrayList<>();
            texts(row, texts);
            if (texts.isEmpty() || findEditableCount(row) > 0 || isSearchBar(texts)) continue;
            String key = keyOf(texts);
            if (key.isEmpty() || done.contains(key)) continue;
            if (!looksLikeCallRow(texts)) { done.add(key); continue; }
            // तारीख़, Premium, विज्ञापन में कॉल बटन नहीं होता: छोड़ो
            if (byDesc(row, "primary_action") == null) continue;
            AccessibilityNodeInfo nameNode = nameNode(row);
            if (nameNode == null) continue;
            Rect nb = new Rect();
            nameNode.getBoundsInScreen(nb);
            Rect lb = new Rect();
            list.getBoundsInScreen(lb);
            AccessibilityNodeInfo bar = byDesc(root, "Recents");     // नीचे तैरती पट्टी
            int bottom = lb.bottom;
            if (bar != null) {
                Rect b = new Rect();
                bar.getBoundsInScreen(b);
                bottom = Math.min(bottom, b.top - 40);
            }
            if (nb.centerY() >= bottom || nb.top < lb.top) continue;     // ढकी पंक्ति: scroll के बाद
            done.add(key);
            String who = nameNode.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (who.matches("[0-9+\\-\\s()]{7,}")) continue;          // बिना नाम: खोलो ही मत
            if (known.contains(who)) {
                if (knownThisRun.add(who)) knownRun++;
                if (wasComplete && knownRun >= STOP_AFTER_KNOWN) { finish(true, "नए नंबर पूरे हो गए"); return; }
                continue;
            }
            String all = texts.toString().toLowerCase(Locale.ROOT);
            if (all.contains("spam") || all.contains("scam") || all.contains("premium")) continue;
            knownRun = 0;
            knownThisRun.add(who);
            rowWho = who;
            if (!key.equals(rowKey)) clickTries = 0;
            rowKey = key;
            rowText = nameNode.getText().toString().trim();
            // नाम के शुरू वाले हिस्से पर टैप: कॉल बटन से दूर
            if (!tap(svc, nb.left + Math.min(60, nb.width() / 2), nb.centerY())) {
                log("टैप नहीं हुआ: " + key);
                continue;
            }
            log("क्लिक: " + key);
            progressAt = now;
            seen++;
            state = OPENED;
            stateAt = now;
            candName = "";
            candNum = "";
            candSince = 0;
            emptyScrolls = 0;
            return;
        }
        // सब देख लिए: आगे स्क्रॉल
        List<String> screen = new ArrayList<>();
        texts(list, screen);
        String sig = screen.toString();
        if (sig.equals(lastSig)) emptyScrolls++;
        else { emptyScrolls = 0; progressAt = now; lastSig = sig; }
        if (emptyScrolls >= 4) { finish(true, "सूची पूरी हो गई"); return; }
        if (list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
            stateAt = now;
            log("आगे scroll किया");
            return;
        }
        logScreen("आगे scroll नहीं हुआ", root);
        finish(true, "सूची पूरी हो गई");
    }

    private static boolean looksLikeCallRow(List<String> texts) {
        for (String t : texts) if (t.matches(".*\\d{5,}.*") || t.matches("(?s).*\\p{L}{2,}.*")) return true;
        return false;
    }

    private static String keyOf(List<String> texts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(2, texts.size()); i++) sb.append(texts.get(i).toLowerCase(Locale.ROOT)).append('|');
        return sb.toString();
    }

    // ------------------------------------------------------------------ खुली हुई स्क्रीन

    private static void onDetail(WhatsAppSendService svc, AccessibilityNodeInfo root, long now) {
        long waited = now - stateAt;
        if (waited < DETAIL_MIN_MS) return;
        if (!detailDumped) { detailDumped = true; logScreen("क्लिक के बाद", root); }
        if (findEditableCount(root) > 0) {          // प्रोफ़ाइल की जगह सर्च खुल गया
            logScreen("सर्च खुल गया, Back", root);
            goBack(svc, now);
            return;
        }
        if (waited < 4000 && rowVisible(root)) {    // क्लिक नहीं लगा
            state = LIST;
            stateAt = now;
            seen--;
            if (clickTries < 2) { clickTries++; done.remove(rowKey); }
            log("सूची ही दिख रही है, कोशिश " + clickTries);
            return;
        }
        List<Object[]> items = new ArrayList<>();
        collect(root, items);
        String num = "", name = "";
        Rect nr = null;
        for (Object[] it : items) {                              // पहला नंबर जैसा लिखा
            String t = (String) it[0];
            String d = PhoneBookStore.normMobile(t);
            if (d.length() == 10 && t.replaceAll("[0-9+\\-\\s()]", "").isEmpty()) {
                num = d;
                nr = (Rect) it[1];
                break;
            }
        }
        for (Object[] it : items) {                              // नंबर से ऊपर का सबसे ऊपर वाला नाम जैसा
            String t = (String) it[0];
            Rect r = (Rect) it[1];
            if (!looksLikeName(t)) continue;
            if (nr != null && r.top > nr.bottom + 4) continue;
            name = t;
            break;
        }
        if (name.isEmpty() && looksLikeName(rowText)) name = rowText;
        if (num.isEmpty()) {
            String d = PhoneBookStore.normMobile(rowText);
            if (d.length() == 10) num = d;
        }

        boolean have = !name.isEmpty() && !num.isEmpty();
        if (have) {
            if (!name.equals(candName)) { candName = name; candNum = num; candSince = now; return; }
            if (now - candSince < NAME_STABLE_MS) return;
            save(name, num);
            progressAt = now;
            log("सेव: " + name + " " + num);
            goBack(svc, now);
            report(num, name);
            return;
        }
        if (waited > DETAIL_MAX_MS) {                            // नाम नहीं मिला: छोड़ो, अगला
            progressAt = now;
            logScreen("नाम/नंबर नहीं मिला (नंबर=" + num + " नाम=" + name + ")", root);
            goBack(svc, now);
            report(num.isEmpty() ? rowText : num, "");
        }
    }

    private static void save(String name, String num) {
        try {
            PhoneBookStore.Contact c = new PhoneBookStore.Contact();
            c.name = name;
            c.mobile = num;
            c.source = "Call History";
            c.lookupStatus = "FOUND";
            c.sourceApp = "TRUECALLER";
            new PhoneBookStore(app).upsert(c);
            saved++;
            known.add(rowWho);
            app.getSharedPreferences("tc_scan", 0).edit().putStringSet("known", new HashSet<>(known)).apply();
            NameSearch.foundList.add(new String[]{num, name});
        } catch (Exception e) { log("सेव में गलती: " + e); }
    }

    private static void report(String num, String name) {
        Listener l = listener;
        if (l != null) l.onProgress(seen, saved, num, name);
    }

    private static void goBack(WhatsAppSendService svc, long now) {
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        state = BACKING;
        stateAt = now;
    }

    private static void finish(boolean ok, String msg) {
        if (!running) return;
        running = false;
        H.removeCallbacks(TICK);
        hideStop();
        if (ok) app.getSharedPreferences("tc_scan", 0).edit().putBoolean("complete", true).apply();
        final int s = seen, v = saved;
        WhatsAppSendService svc = WhatsAppSendService.live();
        log("खत्म: " + msg + " | देखे " + s + " सेव " + v);
        lastDump = LOG.toString();
        copyReport();
        AccessibilityNodeInfo now = svc == null ? null : svc.getRootInActiveWindow();
        boolean stillInTc = now != null && now.getPackageName() != null && TC.contentEquals(now.getPackageName())
                && !TcHistory.inCall(app);
        if (stillInTc) {
            backIfTruecaller();
            H.postDelayed(TcHistory::backIfTruecaller, 700);
            H.postDelayed(() -> {
                try {
                    Intent i = new Intent(app, returnTo != null ? returnTo : PhoneBookActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    app.startActivity(i);
                } catch (Exception ignored) { }
            }, 1500);
        }
        Listener l = listener;
        if (l != null) l.onFinished(ok, msg, s, v);
    }

    private static void backIfTruecaller() {
        WhatsAppSendService x = WhatsAppSendService.live();
        if (x == null) return;
        AccessibilityNodeInfo r = x.getRootInActiveWindow();
        if (r != null && r.getPackageName() != null && TC.contentEquals(r.getPackageName()))
            x.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private static void copyReport() {
        try {
            ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("TcHistory report", lastDump));
        } catch (Exception ignored) { }
    }

    private static boolean isSearchBar(List<String> texts) {
        String t = texts.get(0).toLowerCase(Locale.ROOT);
        return t.startsWith("search") || t.startsWith("खोज");
    }

    private static boolean rowVisible(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo list = listContainer(root);
        if (list == null) return false;
        for (int i = 0; i < list.getChildCount(); i++) {
            AccessibilityNodeInfo row = list.getChild(i);
            if (row == null || !row.isVisibleToUser()) continue;
            List<String> t = new ArrayList<>();
            texts(row, t);
            if (keyOf(t).equals(rowKey)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ विज्ञापन बंद करना

    /** विज्ञापन का कांटी/Close/Skip बटन ऊपर के हिस्से में दिखे तो दबाओ. true = दबाया */
    static boolean closeAd(AccessibilityNodeInfo root) {
        if (root == null) return false;
        Rect scr = new Rect();
        root.getBoundsInScreen(scr);
        AccessibilityNodeInfo hit = findClose(root, scr.top + scr.height() / 4);
        return hit != null && click(hit);
    }

    private static AccessibilityNodeInfo findClose(AccessibilityNodeInfo n, int maxTop) {
        if (n == null) return null;
        if (n.isVisibleToUser()) {
            String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
            String tx = n.getText() == null ? "" : n.getText().toString().trim().toLowerCase(Locale.ROOT);
            String cd = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
            boolean label = tx.equals("skip") || tx.equals("skip ad") || tx.equals("close") || tx.equals("close ad")
                    || tx.equals("×") || tx.equals("✕") || cd.equals("close") || cd.equals("close ad")
                    || cd.equals("skip ad") || cd.equals("dismiss ad") || cd.equals("close advertisement")
                    || id.contains("close_button") || id.contains("ad_close") || id.endsWith("/close_ad");
            if (label) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                if (r.top <= maxTop) return n;
            }
            // popup के ये बटन अक्सर नीचे होते हैं, इसलिए कहीं भी
            for (String s : new String[]{tx, cd})
                if (s.equals("later") || s.equals("maybe later") || s.equals("not now") || s.equals("no thanks")
                        || s.equals("no, thanks") || s.equals("dismiss") || s.equals("x")) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findClose(n.getChild(i), maxTop);
            if (r != null) return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ स्क्रीन पढ़ने के टुकड़े

    private static AccessibilityNodeInfo listContainer(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        scrollables(root, all);
        AccessibilityNodeInfo best = null;
        int bestH = 0;
        for (AccessibilityNodeInfo n : all) {
            if (n.getChildCount() < 2) continue;
            String cls = String.valueOf(n.getClassName());
            if (cls.contains("Pager") || cls.contains("Horizontal")) continue;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.height() > bestH) { bestH = r.height(); best = n; }
        }
        return best;
    }

    private static void scrollables(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        if (n.isScrollable() && n.isVisibleToUser()) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) scrollables(n.getChild(i), out);
    }

    private static int findEditableCount(AccessibilityNodeInfo n) {
        if (n == null) return 0;
        int c = n.isEditable() && n.isVisibleToUser() ? 1 : 0;
        for (int i = 0; i < n.getChildCount(); i++) c += findEditableCount(n.getChild(i));
        return c;
    }

    private static void texts(AccessibilityNodeInfo n, List<String> out) {
        if (n == null) return;
        CharSequence t = n.getText();
        if (t != null && t.toString().trim().length() > 0) out.add(t.toString().trim());
        for (int i = 0; i < n.getChildCount(); i++) texts(n.getChild(i), out);
    }

    private static void collect(AccessibilityNodeInfo n, List<Object[]> out) {
        if (n == null) return;
        CharSequence t = n.getText();
        if (t != null && n.isVisibleToUser() && !n.isEditable()) {
            String s = t.toString().trim();
            if (!s.isEmpty()) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                out.add(new Object[]{s, r});
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    private static AccessibilityNodeInfo findByLabel(AccessibilityNodeInfo n, String[] labels) {
        if (n == null) return null;
        if (n.isVisibleToUser()) {
            String tx = n.getText() == null ? "" : n.getText().toString().trim().toLowerCase(Locale.ROOT);
            String cd = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
            for (String l : labels) if (tx.equals(l) || cd.equals(l)) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findByLabel(n.getChild(i), labels);
            if (r != null) return r;
        }
        return null;
    }

    private static final Set<String> SKIP = new HashSet<>(java.util.Arrays.asList(
            "truecaller", "calls", "call", "messages", "message", "contacts", "premium", "verified", "spam",
            "likely spam", "scam", "unknown", "block", "save", "report", "share", "more", "back", "close",
            "history", "search", "recent", "recents", "mobile", "phone", "home", "work", "edit", "add",
            "incoming", "outgoing", "missed", "rejected", "blocked", "today", "yesterday", "details",
            "call history", "view profile", "search the web", "whatsapp", "sms", "voice call", "video call", "India", "india"));

    private static boolean looksLikeName(String s) {
        if (s == null) return false;
        String low = s.toLowerCase(Locale.ROOT).trim();
        if (low.length() < 2 || low.length() > 40 || SKIP.contains(low)) return false;
        int digits = 0, letters = 0;
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (Character.isDigit(c)) digits++;
            else if (Character.isLetter(c)) letters++;
        }
        return letters >= 2 && digits < 4 && !low.contains("ago") && !low.contains("min") && !low.matches(".*\\d{1,2}:\\d{2}.*");
    }

    private static boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 6 && cur != null; i++) {
            if (cur.isClickable() && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    static String dump(AccessibilityNodeInfo root) {
        StringBuilder sb = new StringBuilder();
        dumpNode(root, 0, sb);
        return sb.length() > 7000 ? sb.substring(0, 7000) : sb.toString();
    }

    private static void dumpNode(AccessibilityNodeInfo n, int depth, StringBuilder sb) {
        if (n == null || sb.length() > 7000) return;
        CharSequence t = n.getText();
        CharSequence d = n.getContentDescription();
        if (t != null || d != null || n.isScrollable()) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            sb.append(depth).append(' ').append(n.getClassName()).append(" | ")
                    .append(t == null ? "" : t).append(" | ").append(d == null ? "" : d)
                    .append(" | ").append(r.top).append(',').append(r.left).append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) dumpNode(n.getChild(i), depth + 1, sb);
    }
}
