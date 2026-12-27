package com.mannatcommunication.hub;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Call History के बिना-नाम वाले नंबरों के नाम Truecaller के सर्च से खोजता है (कॉल लगाए बिना)।
 * Truecaller खोलकर उसके सर्च बॉक्स में नंबर लिखता है और नतीजे का पहला नाम पढ़कर Phone Book में सेव करता है।
 * Accessibility सर्विस (WhatsAppSendService) चालू होनी चाहिए। Truecaller की स्क्रीन बदले तो यह चूक सकता है,
 * इसलिए हर कदम की जानकारी lastDump में रखता है।
 */
final class NameSearch {
    private NameSearch() { }

    interface Listener {
        /** हर नंबर के बाद: name खाली हो तो नाम नहीं मिला */
        void onProgress(int done, int total, String number, String name, int found);

        void onFinished(boolean ok, String message, int found, int total);
    }

    static final String TC = "com.truecaller";
    private static final long TICK_MS = 450;
    private static final long MIN_WAIT_MS = 2200;      // नंबर लिखने के बाद कम से कम इतना रुको
    private static final long STABLE_MS = 1200;        // नाम इतनी देर टिका रहे तब मानो
    private static final long SAME_NAME_MS = 3500;     // पिछले नंबर जैसा ही नाम हो तो और इंतज़ार
    private static final long NOT_FOUND_MS = 7000;     // इतने में कुछ न दिखे = नाम नहीं मिला
    private static final long PER_NUMBER_MAX_MS = 30000;

    private static final int FIND = 1, TYPE = 2, WAIT = 3;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile boolean running;
    static volatile String lastDump = "";
    /** इस बार जिनके नाम मिले: {नंबर, नाम} — "नाम मिले" की सूची के लिए */
    static final List<String[]> foundList = new ArrayList<>();
    private static boolean submitted;
    private static long submitAt;

    private static Context app;
    private static Class<?> returnTo;
    private static Listener listener;
    private static List<String> queue = new ArrayList<>();
    private static List<String> originals = new ArrayList<>();
    private static int idx, found, state, attempts, launchTries, failStreak;
    private static long numStart, typedAt, launchedAt, candSince;
    private static String candText = "", prevName = "";
    private static final StringBuilder LOG = new StringBuilder();
    private static long startedAt, holdUntil;
    private static String lastPkg = "";
    private static boolean resubmitted, profileDumped;

    private static final String CP = "mannat_name_search_cp";
    private static final int MAX_BLOCKED_IN_ROW = 10;
    private static final long[] BACKOFF_MS = {500, 700, 900, 1200};
    private static int lastNodes, unstable;

    private static android.content.SharedPreferences cp() {
        return app.getSharedPreferences(CP, Context.MODE_PRIVATE);
    }

    private static int countNodes(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40) return 0;
        int c = 1;
        for (int i = 0; i < n.getChildCount(); i++) c += countNodes(n.getChild(i), depth + 1);
        return c;
    }

    private static void log(String msg) {
        if (LOG.length() < 40000)
            LOG.append((SystemClock.uptimeMillis() - startedAt) / 1000).append("s  ").append(msg).append('\n');
    }

    private static void logScreen(String title, AccessibilityNodeInfo root) {
        log("---- " + title + " ----\n" + dump(root));
    }

    static boolean isRunning() { return running; }

    private static boolean wasInTc;
    private static long leftAt;

    static void setListener(Listener l) { listener = l; }

    /** numbers: Phone Book में रखे असली नंबर (मूल रूप में) */
    static boolean start(Context ctx, Class<?> back, List<String> numbers, Listener l) {
        if (running || TcHistory.isRunning()) return false;
        app = ctx.getApplicationContext();
        returnTo = back;
        listener = l;
        queue = new ArrayList<>();
        originals = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String n : numbers) {
            String d = PhoneBookStore.normMobile(n);
            if (d.length() != 10 || !seen.add(d)) continue;
            queue.add(d);
            originals.add(n);
        }
        if (queue.isEmpty()) return false;
        // Checkpoint: पिछली अधूरी बार में जो नंबर हो चुके, उन्हें छोड़ो
        Set<String> doneBefore = new HashSet<>(cp().getStringSet("done", new HashSet<String>()));
        if (doneBefore.containsAll(queue)) cp().edit().clear().apply();
        else for (int i = queue.size() - 1; i >= 0; i--)
            if (doneBefore.contains(queue.get(i))) { queue.remove(i); originals.remove(i); }
        foundList.clear();
        idx = 0;
        found = 0;
        failStreak = 0;
        prevName = "";
        lastDump = "";
        LOG.setLength(0);
        startedAt = SystemClock.uptimeMillis();
        holdUntil = 0;
        lastPkg = "";
        log("NameSearch रिपोर्ट, नंबर " + queue.size() + ", Android " + android.os.Build.VERSION.SDK_INT);
        running = true;
        wasInTc = false;
        leftAt = 0;
        beginNumber(FIND);
        launchTruecaller();
        launchedAt = SystemClock.uptimeMillis();
        launchTries = 1;
        H.removeCallbacks(TICK);
        H.postDelayed(TICK, 1500);
        return true;
    }

    static void cancel() {
        if (!running) return;
        finish(false, "रोक दिया गया");
    }

    private static void beginNumber(int st) {
        state = st;
        attempts = 0;
        numStart = SystemClock.uptimeMillis();
        typedAt = 0;
        candText = "";
        candSince = 0;
        submitted = false;
        resubmitted = false;
        profileDumped = false;
        lastNodes = 0;
        unstable = 0;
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
        if (now < holdUntil) return;                        // Back के बाद स्क्रीन बदलने दो

        if (now - numStart > PER_NUMBER_MAX_MS) {            // यह नंबर बहुत देर से अटका है
            logScreen("30 सेकंड से अटका, state=" + state, root);
            failStreak++;
            goBackToSearch(svc, now);
            next("", "AD_BLOCKED");
            return;
        }

        AccessibilityNodeInfo et = findEditable(root);
        if (et == null && TcHistory.closeAd(root)) return;      // विज्ञापन का कांटी/Close दबाओ

        // सर्च के बाद प्रोफ़ाइल खुल गई: वहीं से नाम पढ़ो
        if (et == null && submitted) {
            if (!profileDumped) { profileDumped = true; logScreen("सर्च के बाद", root); }
            String cand = profileName(root, queue.get(idx));
            if (!cand.isEmpty()) {
                if (!cand.equals(candText)) { candText = cand; candSince = now; return; }
                if (now - candSince < STABLE_MS) return;
                goBackToSearch(svc, now);
                next(cand, "FOUND");
            } else if (now - typedAt >= NOT_FOUND_MS) {
                logScreen("प्रोफ़ाइल में नाम नहीं मिला", root);
                goBackToSearch(svc, now);
                next("", "NOT_FOUND");
            }
            return;
        }

        if (state == FIND) {
            int nodes = countNodes(root, 0);                 // स्क्रीन अभी बन रही हो तो थोड़ा रुको
            if (nodes != lastNodes && unstable < 3) {
                lastNodes = nodes;
                unstable++;
                holdUntil = now + 500;
                return;
            }
            if (et != null) { state = TYPE; }
            else {
                attempts++;
                if (attempts > 8) {
                    logScreen("सर्च बॉक्स नहीं", root);
                    goBackToSearch(svc, now);
                    next("", "AD_BLOCKED");
                    return;
                }
                AccessibilityNodeInfo trig = findSearchTrigger(root);
                if (trig != null) click(trig);
                holdUntil = now + BACKOFF_MS[Math.min(attempts - 1, BACKOFF_MS.length - 1)];
                return;
            }
        }

        if (state == TYPE) {
            if (et == null) { state = FIND; return; }
            setText(et, queue.get(idx));
            log("टाइप किया: " + queue.get(idx));
            typedAt = now;
            submitAt = now + 900;
            submitted = false;
            candText = "";
            candSince = 0;
            state = WAIT;
            return;
        }

        if (state == WAIT) {
            if (et == null) { state = FIND; return; }
            long waited = now - typedAt;
            if (!submitted && now >= submitAt) {                 // सिर्फ़ नंबर लिखने से इंटरनेट सर्च नहीं होती: सर्च दबाओ
                submitted = true;
                submitSearch(root, et, queue.get(idx));
                return;
            }
            if (submitted && !resubmitted && candText.isEmpty() && waited >= 3500) {
                resubmitted = true;
                submitSearch(root, et, queue.get(idx));
                return;
            }
            if (waited < MIN_WAIT_MS) return;
            String cand = extractName(root, et, queue.get(idx));      // null = अभी कुछ नहीं, "" = नतीजा नहीं
            if (cand != null && cand.isEmpty() && waited >= MIN_WAIT_MS + 600) {
                logScreen("नतीजा नहीं", root);
                next("", "NOT_FOUND");
                return;
            }
            if (cand != null && !cand.isEmpty()) {
                if (!cand.equals(candText)) { candText = cand; candSince = now; return; }
                long stable = now - candSince;
                boolean same = cand.equalsIgnoreCase(prevName);
                if (stable >= (same ? SAME_NAME_MS : STABLE_MS)) {
                    next(cand, "FOUND");
                }
                return;
            }
            if (waited >= NOT_FOUND_MS) {
                logScreen("7 सेकंड में नाम नहीं दिखा", root);
                next("", "NOT_FOUND");
            }
        }
    }

    /** इस नंबर का नतीजा दर्ज करो और अगले पर जाओ */
    private static void next(String name, String status) {
        String num = queue.get(idx);
        failStreak = "AD_BLOCKED".equals(status) ? failStreak + 1 : 0;
        log(num + " -> " + (name.isEmpty() ? "नाम नहीं मिला" : name));
        if (!name.isEmpty()) {
            found++;
            prevName = name;
            try {
                foundList.add(new String[]{originals.get(idx), name});
                PhoneBookStore.Contact c = new PhoneBookStore.Contact();
                c.name = name;
                c.mobile = originals.get(idx);
                new PhoneBookStore(app).upsert(c);
            } catch (Exception e) { log("सेव में गलती: " + e); }
        }
        try { new PhoneBookStore(app).setLookup(num, status); } catch (Exception e) { log("status सेव में गलती: " + e); }
        if (!"AD_BLOCKED".equals(status)) {              // रुकावट वाले अगली बार दोबारा होंगे
            Set<String> done = new HashSet<>(cp().getStringSet("done", new HashSet<String>()));
            done.add(num);
            cp().edit().putStringSet("done", done).putInt("lastIndex", idx).apply();
        }
        idx++;
        Listener l = listener;
        if (l != null) l.onProgress(idx, queue.size(), num, name, found);
        if (idx >= queue.size()) {
            cp().edit().clear().apply();
            finish(true, "सभी नंबर देख लिए");
            return;
        }
        if (failStreak >= MAX_BLOCKED_IN_ROW) {
            finish(false, "लगातार " + MAX_BLOCKED_IN_ROW + " नंबर अटके, Truecaller जाँचें (अगली बार यहीं से)");
            return;
        }
        beginNumber(TYPE);
    }

    private static void finish(boolean ok, String msg) {
        if (!running) return;
        running = false;
        H.removeCallbacks(TICK);
        final int f = found, t = queue.size();
        log("खत्म: " + msg + " | देखे " + idx + " मिले " + f);
        lastDump = LOG.toString();
        copyReport();
        WhatsAppSendService svc = WhatsAppSendService.live();
        AccessibilityNodeInfo now = svc == null ? null : svc.getRootInActiveWindow();
        boolean stillInTc = now != null && now.getPackageName() != null && TC.contentEquals(now.getPackageName())
                && !TcHistory.inCall(app);
        if (stillInTc) {
            backIfTruecaller();
            H.postDelayed(NameSearch::backIfTruecaller, 700);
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
        if (l != null) l.onFinished(ok, msg, f, t);
    }

    private static void backIfTruecaller() {
        WhatsAppSendService x = WhatsAppSendService.live();
        if (x == null) return;
        AccessibilityNodeInfo r = x.getRootInActiveWindow();
        if (r != null && r.getPackageName() != null && TC.contentEquals(r.getPackageName()))
            x.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private static void copyReport() {
        try {
            ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("NameSearch report", lastDump));
            Toast.makeText(app, "रिपोर्ट कॉपी हो गई", Toast.LENGTH_LONG).show();
        } catch (Exception ignored) { }
    }

    private static void goBackToSearch(WhatsAppSendService svc, long now) {
        svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        holdUntil = now + 1200;
    }

    /** प्रोफ़ाइल स्क्रीन: यही नंबर दिखे तभी उसके ऊपर वाला नाम लौटाओ, वरना "" */
    private static String profileName(AccessibilityNodeInfo root, String number) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        screen.bottom = screen.top;                  // पूरी स्क्रीन के लिखे हुए लो
        List<Object[]> names = new ArrayList<>();
        collect(root, screen, names);
        int numTop = numberTop(root, number);
        String best = "";
        int bestTop = Integer.MAX_VALUE;
        for (Object[] c : names) {
            int top = (Integer) c[1];
            if (top < numTop && top < bestTop) { best = (String) c[0]; bestTop = top; }
        }
        return numTop < 0 ? "" : best;
    }

    private static int numberTop(AccessibilityNodeInfo n, String number) {
        if (n == null) return -1;
        CharSequence t = n.getText();
        if (t != null && n.isVisibleToUser() && number.equals(PhoneBookStore.normMobile(t.toString()))) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            return r.top;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            int top = numberTop(n.getChild(i), number);
            if (top >= 0) return top;
        }
        return -1;
    }

    // ------------------------------------------------------------------ स्क्रीन पढ़ने के टुकड़े

    /** "नंबर के लिए सर्च" वाला बटन दबाओ, न मिले तो कीबोर्ड का Search/Enter */
    private static void submitSearch(AccessibilityNodeInfo root, AccessibilityNodeInfo et, String number) {
        AccessibilityNodeInfo hit = findSearchOnline(root, number);
        if (hit != null && click(hit)) { log("सर्च बटन दबाया"); return; }
        log("सर्च बटन नहीं मिला, कीबोर्ड का Enter");
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            et.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        }
    }

    private static AccessibilityNodeInfo findSearchOnline(AccessibilityNodeInfo n, String number) {
        if (n == null) return null;
        if (n.isVisibleToUser() && !n.isEditable()) {
            String tx = n.getText() == null ? "" : n.getText().toString().toLowerCase(Locale.ROOT);
            String cd = n.getContentDescription() == null ? "" : n.getContentDescription().toString().toLowerCase(Locale.ROOT);
            String all = tx + " " + cd;
            String last = number.length() > 6 ? number.substring(number.length() - 6) : number;
            if ((all.contains("search") || all.contains("खोज")) && all.replace(" ", "").contains(last)) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findSearchOnline(n.getChild(i), number);
            if (r != null) return r;
        }
        return null;
    }

    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        CharSequence cls = n.getClassName();
        if (n.isVisibleToUser() && (n.isEditable() || (cls != null && cls.toString().contains("EditText")))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findEditable(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private static AccessibilityNodeInfo findSearchTrigger(AccessibilityNodeInfo n) {
        if (n == null) return null;
        String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
        String tx = n.getText() == null ? "" : n.getText().toString().toLowerCase(Locale.ROOT);
        String cd = n.getContentDescription() == null ? "" : n.getContentDescription().toString().toLowerCase(Locale.ROOT);
        if (n.isVisibleToUser() && (id.contains("search") || tx.contains("search") || cd.contains("search")
                || tx.contains("खोज") || cd.contains("खोज"))) {
            return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findSearchTrigger(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private static boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 6 && cur != null; i++) {
            if (cur.isClickable() && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static void setText(AccessibilityNodeInfo et, String text) {
        et.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        et.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    private static final Set<String> SKIP = new HashSet<>(java.util.Arrays.asList(
            "search", "recent", "recents", "results", "truecaller", "cancel", "clear", "see all", "no results",
            "calls", "messages", "contacts", "premium", "verified", "spam", "likely spam", "scam", "unknown",
            "block", "call", "message", "save", "report", "share", "more", "back", "close", "history",
            "search numbers, names...", "search numbers, names", "no results found", "try again",
            "सर्च", "खोजें", "रद्द करें", "कॉल", "संपर्क", "संदेश", "स्पैम", "अज्ञात"));

    /** खोज-बॉक्स के नीचे का पहला "नाम जैसा" लिखा हुआ. null = अभी कुछ नहीं, "" = नतीजा नहीं मिला */
    private static String extractName(AccessibilityNodeInfo root, AccessibilityNodeInfo et, String number) {
        Rect etR = new Rect();
        et.getBoundsInScreen(etR);
        List<Object[]> cands = new ArrayList<>();
        boolean noResult = collect(root, etR, cands);
        if (cands.isEmpty()) return noResult ? "" : null;
        Collections.sort(cands, new Comparator<Object[]>() {
            @Override public int compare(Object[] a, Object[] b) {
                int c = Integer.compare((Integer) a[1], (Integer) b[1]);
                return c != 0 ? c : Integer.compare((Integer) a[2], (Integer) b[2]);
            }
        });
        return (String) cands.get(0)[0];
    }

    /** लौटाता है: "कोई नतीजा नहीं" जैसा लिखा दिखा या नहीं */
    private static boolean collect(AccessibilityNodeInfo n, Rect etR, List<Object[]> out) {
        if (n == null) return false;
        boolean noRes = false;
        CharSequence t = n.getText();
        if (t != null && n.isVisibleToUser() && !n.isEditable()) {
            String s = t.toString().trim();
            String low = s.toLowerCase(Locale.ROOT);
            if (low.contains("no result") || low.contains("no matches") || low.contains("कोई परिणाम")) noRes = true;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.top >= etR.bottom - 4 && looksLikeName(s, low)) {
                out.add(new Object[]{s, r.top, r.left});
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            if (collect(n.getChild(i), etR, out)) noRes = true;
        }
        return noRes;
    }

    private static boolean looksLikeName(String s, String low) {
        if (s.length() < 2 || s.length() > 40) return false;
        if (SKIP.contains(low) || low.contains("search") || low.contains("truecaller")) return false;
        int digits = 0, letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) digits++;
            else if (Character.isLetter(c)) letters++;
        }
        return letters >= 2 && digits < 5;
    }

    private static String dump(AccessibilityNodeInfo root) {
        StringBuilder sb = new StringBuilder();
        dumpNode(root, 0, sb);
        return sb.length() > 7000 ? sb.substring(0, 7000) : sb.toString();
    }

    private static void dumpNode(AccessibilityNodeInfo n, int depth, StringBuilder sb) {
        if (n == null || sb.length() > 7000) return;
        CharSequence t = n.getText();
        CharSequence d = n.getContentDescription();
        String id = n.getViewIdResourceName();
        if (t != null || d != null || (id != null && id.toLowerCase(Locale.ROOT).contains("search"))) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            sb.append(depth).append(' ')
                    .append(id == null ? "-" : id.replace("com.truecaller:id/", "")).append(" | ")
                    .append(t == null ? "" : t).append(" | ")
                    .append(d == null ? "" : d).append(" | ")
                    .append(r.top).append(',').append(r.left).append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) dumpNode(n.getChild(i), depth + 1, sb);
    }
}
