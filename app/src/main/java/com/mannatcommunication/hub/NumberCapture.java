package com.mannatcommunication.hub;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Jio FSM और कॉलिंग स्क्रीन पर दिखा नंबर Phone Book में अपने-आप जोड़ता है। सिर्फ़ पढ़ता है, कुछ दबाता नहीं। */
final class NumberCapture {
    private NumberCapture() { }

    /** FSM अपने-आप न पकड़ा जाए तो उसका package name यहाँ लिखें, जैसे {"com.xxx.yyy"} */
    private static final String[] FSM_MANUAL = {};

    private static final Set<String> DIALERS = new HashSet<>(Arrays.asList(
            "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
            "com.android.incallui", "com.samsung.android.incallui"));
    private static final Set<String> FSM = new HashSet<>();

    private static final Pattern PHONE = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\+?91[ \\-]?|0)?([6-9][0-9]{4}[ \\-]?[0-9]{5})(?![0-9A-Za-z])");
    private static final long SAME_NUMBER_MS = 8000;
    private static final long SCAN_GAP_MS = 700;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static String lastNumber = "";
    private static long lastAt, lastScan;

    /** सर्विस चालू होते समय: FSM ढूँढो और सुनने वाली ऐप की सूची में डायलर + FSM जोड़ो */
    static String[] packages(Context ctx, String[] base) {
        FSM.clear();
        FSM.addAll(Arrays.asList(FSM_MANUAL));
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo r : ctx.getPackageManager().queryIntentActivities(i, 0)) {
                String pkg = r.activityInfo.packageName;
                String all = (pkg + " " + r.loadLabel(ctx.getPackageManager())).toLowerCase(Locale.ROOT);
                if (all.contains("fsm") && !pkg.equals(ctx.getPackageName())) FSM.add(pkg);
            }
        } catch (Exception ignored) { }
        Set<String> out = new LinkedHashSet<>();
        if (base != null) out.addAll(Arrays.asList(base));
        out.addAll(DIALERS);
        out.add(NameSearch.TC);
        out.addAll(FSM);
        return out.toArray(new String[0]);
    }

    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (NameSearch.isRunning() || TcHistory.isRunning()) return;
        CharSequence p = e.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        String source;
        if (FSM.contains(pkg)) source = "JIO_FSM";
        else if (DIALERS.contains(pkg)) source = "CALL_LOG";
        else if (NameSearch.TC.equals(pkg)) source = "TRUECALLER";
        else return;

        if ("JIO_FSM".equals(source) && saveCard(svc, pkg)) return;

        boolean click = e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED;
        long now = SystemClock.uptimeMillis();
        if (!click && now - lastScan < SCAN_GAP_MS) return;
        lastScan = now;

        AccessibilityNodeInfo node = click ? e.getSource() : svc.getRootInActiveWindow();
        if (node == null || node.getPackageName() == null || !pkg.contentEquals(node.getPackageName())) return;

        Set<String> byId = new LinkedHashSet<>();
        Set<String> any = new LinkedHashSet<>();
        collect(node, byId, any, 0);
        Set<String> best = byId.isEmpty() ? any : byId;
        if (best.size() != 1) return;              // सूची में कई नंबर हों तो अंदाज़े से सेव न करो
        String num = best.iterator().next();

        if (num.equals(lastNumber) && now - lastAt < ("TRUECALLER".equals(source) ? 1500 : SAME_NUMBER_MS)) { if (!"TRUECALLER".equals(source)) lastAt = now; return; }
        lastNumber = num;
        lastAt = now;
        final Context app = svc.getApplicationContext();
        if ("TRUECALLER".equals(source)) {
            AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            String found = root == null ? "" : NameSearch.profileName(root, num);
            String low = found.toLowerCase(Locale.ROOT);
            // कॉल स्क्रीन के लिखे को नाम न मानो
            final String name = low.contains("call") || low.contains("कॉल") ? "" : found;
            IO.execute(() -> {
                try { new PhoneBookStore(app).saveTruecaller(num, name); } catch (Exception ignored) { }
            });
            return;
        }
        IO.execute(() -> {
            try { new PhoneBookStore(app).captureNumber(num, source); } catch (Exception ignored) { }
        });
    }

    private static String lastCard = "";

    /** कस्टमर कार्ड खुला हो तो दोनों नंबर, नाम और गाँव सेव करो। कार्ड न हो तो false */
    private static boolean saveCard(AccessibilityService svc, String pkg) {
        AccessibilityNodeInfo root = svc.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return false;
        List<String> t = new ArrayList<>();
        texts(root, t, 0);
        int reg = t.indexOf("Reg. Mobile Number");
        int adr = t.indexOf("Address");
        if (reg < 1 || adr < 0) { lastCard = ""; return false; }
        if (adr + 1 >= t.size()) return true;            // पता अभी लोड हो रहा है

        final String name = t.get(reg - 1);
        final String first = numberAfter(t, reg);
        final String alt = numberAfter(t, t.indexOf("Alternate Mobile Number"));
        final String address = t.get(adr + 1);
        if (first.isEmpty()) return true;
        String key = name + "|" + first + "|" + alt + "|" + address;
        if (key.equals(lastCard)) return true;
        lastCard = key;

        final Context app = svc.getApplicationContext();
        IO.execute(() -> {
            try {
                PhoneBookStore store = new PhoneBookStore(app);
                store.saveFsm(first, name, address);
                if (!alt.isEmpty() && !alt.equals(first)) store.saveFsm(alt, name, address);
            } catch (Exception ignored) { }
        });
        Toast.makeText(app, "सेव: " + name, Toast.LENGTH_SHORT).show();
        return true;
    }

    private static void texts(AccessibilityNodeInfo n, List<String> out, int depth) {
        if (n == null || depth > 40) return;
        CharSequence s = n.getText();
        if (s != null && s.toString().trim().length() > 0) out.add(s.toString().trim());
        for (int i = 0; i < n.getChildCount(); i++) texts(n.getChild(i), out, depth + 1);
    }

    private static String numberAfter(List<String> t, int from) {
        if (from < 0) return "";
        for (int i = from + 1; i < t.size() && i <= from + 2; i++) {
            String d = PhoneBookStore.normMobile(t.get(i));
            if (d.length() == 10) return d;
        }
        return "";
    }

    /** Find बटन से FSM खोलने के लिए */
    static Intent fsmIntent(Context ctx) {
        for (String p : packages(ctx, null)) {
            if (!FSM.contains(p)) continue;
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) return i;
        }
        return null;
    }

    private static void collect(AccessibilityNodeInfo n, Set<String> byId, Set<String> any, int depth) {
        if (n == null || depth > 40 || any.size() > 1 && byId.size() > 1) return;
        if (n.isVisibleToUser() && !n.isPassword()) {
            String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
            boolean phoneId = id.contains("mobile") || id.contains("phone") || id.contains("msisdn")
                    || id.contains("contact") || id.contains("number");
            for (CharSequence s : new CharSequence[]{n.getText(), n.getContentDescription()}) {
                if (s == null) continue;
                Matcher m = PHONE.matcher(s);
                while (m.find()) {
                    String d = m.group(1).replaceAll("[^0-9]", "");
                    any.add(d);
                    if (phoneId) byId.add(d);
                }
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), byId, any, depth + 1);
    }
}
