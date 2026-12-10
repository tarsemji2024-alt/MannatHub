package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** डुप्लीकेट एंट्री ढूँढना और हटाना: 60s में हर एक नाम बारी-बारी स्कैन -> नतीजा -> Clean बटन */
final class CleanEntry {

    private static final long SCAN_DURATION_MS = 60_000L; // 1 मिनट स्कैन

    private static final class Item {
        Object ref;
        String displayName = "";
        String name = "", wo = "", mobile = "";
        final Set<String> serials = new HashSet<>();
        int filled;
    }

    private static final class ScanResult {
        final List<String> namesOnly = new ArrayList<>();
        final String detailsText;
        final int duplicateCount;

        ScanResult(String detailsText, int duplicateCount) {
            this.detailsText = detailsText;
            this.duplicateCount = duplicateCount;
        }
    }

    private static String cleanLabel(String s, String fallback) {
        if (s == null) return fallback;
        String t = s.trim();
        return t.isEmpty() ? fallback : t;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static String phone(String s) {
        String d = s == null ? "" : s.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private static void serial(Item i, String s) {
        if (norm(s).length() >= 6) i.serials.add(norm(s));
    }

    /** हर हटने वाली एंट्री -> बचने वाली एंट्री */
    private static Map<Item, Item> find(List<Item> all) {
        all.sort((a, b) -> a.serials.size() != b.serials.size()
                ? b.serials.size() - a.serials.size()
                : b.filled - a.filled);
        List<Item> kept = new ArrayList<>();
        Map<Item, Item> dup = new LinkedHashMap<>();
        for (Item b : all) {
            Item match = null;
            for (Item a : kept) {
                boolean same;
                if (!b.serials.isEmpty()) {
                    same = a.serials.containsAll(b.serials);
                } else {
                    same = !b.name.isEmpty() && a.name.equals(b.name)
                            && ((!b.wo.isEmpty() && a.wo.equals(b.wo))
                            || (!b.mobile.isEmpty() && a.mobile.equals(b.mobile)));
                }
                if (same) {
                    match = a;
                    break;
                }
            }
            if (match == null) kept.add(b);
            else dup.put(b, match);
        }
        return dup;
    }

    private static ScanResult executeScope(Context c, boolean apply, String scope) throws Exception {
        StringBuilder out = new StringBuilder();
        List<String> namesOnly = new ArrayList<>();
        int dupCount = 0;
        boolean all = scope.equals("ALL");

        if (all || scope.equals("RED")) {
            SharedPreferences rp = c.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(rp.getString(RedDataActivity.KEY, "[]"));
            List<Item> red = new ArrayList<>();
            for (int n = 0; n < arr.length(); n++) {
                JSONObject o = arr.getJSONObject(n);
                Item i = new Item();
                i.ref = o;
                i.displayName = cleanLabel(o.optString("name"), "Red Customer #" + (n + 1));
                namesOnly.add(i.displayName);
                i.name = norm(o.optString("name"));
                i.wo = norm(o.optString("id"));
                i.mobile = phone(o.optString("mobile"));
                serial(i, o.optString("rsn"));
                serial(i, o.optString("stb"));
                serial(i, o.optString("odu"));
                for (Iterator<String> k = o.keys(); k.hasNext(); ) {
                    if (!o.optString(k.next()).isEmpty()) i.filled++;
                }
                red.add(i);
            }
            Map<Item, Item> rd = find(red);
            Set<Object> gone = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Map.Entry<Item, Item> e : rd.entrySet()) {
                JSONObject b = (JSONObject) e.getKey().ref, a = (JSONObject) e.getValue().ref;
                gone.add(b);
                dupCount++;
                line(out, "Red Data", b.optString("name"), b.optString("id"), e.getKey().serials);
                for (String k : new String[]{"mobile", "village", "father", "near", "status"}) {
                    if (a.optString(k).isEmpty() && !b.optString(k).isEmpty()) a.put(k, b.optString(k));
                }
            }
            if (apply && !gone.isEmpty()) {
                JSONArray keep = new JSONArray();
                for (int n = 0; n < arr.length(); n++) {
                    if (!gone.contains(arr.getJSONObject(n))) keep.put(arr.getJSONObject(n));
                }
                rp.edit().putString(RedDataActivity.KEY, keep.toString()).commit();
            }
        }

        if (all || scope.equals("JIO")) {
            try (DBHelper helper = new DBHelper(c)) {
                SQLiteDatabase db = helper.getWritableDatabase();
                List<Item> jio = new ArrayList<>();
                try (Cursor cur = db.rawQuery("SELECT * FROM customers", null)) {
                    int idx = 0;
                    while (cur.moveToNext()) {
                        idx++;
                        ContentValues v = new ContentValues();
                        Item i = new Item();
                        for (int k = 0; k < cur.getColumnCount(); k++) {
                            String s = cur.getString(k);
                            v.put(cur.getColumnName(k), s);
                            if (s != null && !s.isEmpty()) i.filled++;
                        }
                        i.ref = v;
                        i.displayName = cleanLabel(v.getAsString("name"), "Jio Customer #" + idx);
                        namesOnly.add(i.displayName);
                        i.name = norm(v.getAsString("name"));
                        i.mobile = phone(v.getAsString("mobile"));
                        serial(i, v.getAsString("odu_serial"));
                        serial(i, v.getAsString("idu_serial"));
                        serial(i, v.getAsString("stb_serial"));
                        jio.add(i);
                    }
                }
                for (Map.Entry<Item, Item> e : find(jio).entrySet()) {
                    ContentValues b = (ContentValues) e.getKey().ref, a = (ContentValues) e.getValue().ref;
                    dupCount++;
                    line(out, "Jio Customers", b.getAsString("name"), "", e.getKey().serials);
                    if (!apply) continue;
                    ContentValues add = new ContentValues();
                    for (String k : new String[]{"father_name", "mobile", "location", "address", "start_date", "photo_path", "lat", "lng"}) {
                        String have = a.getAsString(k), from = b.getAsString(k);
                        if ((have == null || have.isEmpty()) && from != null && !from.isEmpty()) {
                            add.put(k, from);
                            a.put(k, from);
                        }
                    }
                    if (add.size() > 0) db.update("customers", add, "_id=?", new String[]{a.getAsString("_id")});
                    helper.deleteCustomer(Long.parseLong(b.getAsString("_id")));
                }
            }
        }

        if (all || scope.equals("DEV")) {
            DeviceStore store = new DeviceStore(c);
            Set<String> seen = new HashSet<>();
            Map<String, List<String>> devices = new LinkedHashMap<>();
            boolean changed = false;
            for (String type : new String[]{"IDU", "STB", "ODU"}) {
                List<String> list = new ArrayList<>(store.list(type));
                for (int n = 0; n < list.size(); n++) {
                    String s = norm(list.get(n));
                    if (!s.isEmpty()) {
                        namesOnly.add(type + " #" + (n + 1));
                        if (!seen.add(s)) {
                            dupCount++;
                            out.append("• All Devices (").append(type).append("): ").append(s).append('\n');
                            list.set(n, "");
                            changed = true;
                        }
                    }
                }
                devices.put(type, list);
            }
            if (apply && changed) store.replaceAll(devices);
        }

        if (all || scope.equals("BOOK")) {
            PhoneBookStore book = new PhoneBookStore(c);
            Map<String, PhoneBookStore.Contact> first = new HashMap<>();
            List<PhoneBookStore.Contact> keepList = new ArrayList<>();
            boolean bookChanged = false;
            int idx = 0;
            for (PhoneBookStore.Contact p : book.all()) {
                idx++;
                namesOnly.add(cleanLabel(p.name, "Contact #" + idx));
                String m = phone(p.mobile);
                PhoneBookStore.Contact a = m.isEmpty() ? null : first.get(m);
                if (a == null) {
                    if (!m.isEmpty()) first.put(m, p);
                    keepList.add(p);
                    continue;
                }
                bookChanged = true;
                dupCount++;
                out.append("• Phone Book: ").append(cleanLabel(p.name, "Contact")).append('\n');
                if (a.fatherName.isEmpty()) a.fatherName = p.fatherName;
                if (a.village.isEmpty()) a.village = p.village;
                if (a.address.isEmpty()) a.address = p.address;
                if (a.photoUri.isEmpty()) a.photoUri = p.photoUri;
            }
            if (apply && bookChanged) book.saveAll(keepList);
        }

        ScanResult res = new ScanResult(out.toString(), dupCount);
        res.namesOnly.addAll(namesOnly);
        return res;
    }

    private static void line(StringBuilder out, String where, String name, String wo, Set<String> serials) {
        out.append("• ").append(where).append(": ").append(cleanLabel(name, "Unnamed"));
        if (!wo.trim().isEmpty()) out.append(" (WO ").append(wo.trim()).append(")");
        if (!serials.isEmpty()) out.append(" ").append(serials);
        out.append('\n');
    }

    private static void backup(Context c) throws Exception {
        byte[] data = FullBackup.buildEncrypted(c);
        String name = "Mannat_before_clean_" + System.currentTimeMillis() + ".mhb";
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
            android.net.Uri u = c.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new Exception("Backup फ़ाइल नहीं बनी");
            try (OutputStream o = c.getContentResolver().openOutputStream(u)) {
                o.write(data);
            }
        } else {
            try (OutputStream o = new FileOutputStream(new File(c.getExternalFilesDir(null), name))) {
                o.write(data);
            }
        }
    }

    static void start(final Activity a) {
        start(a, "ALL");
    }

    static void start(final Activity a, final String scope) {
        try {
            ScanResult scan = executeScope(a, false, scope);
            showCleanCard(a, scope, scan);
        } catch (Exception e) {
            Toast.makeText(a, "Clean नहीं हो सका: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static String scopeLine(String scope) {
        switch (scope) {
            case "RED": return "Red Data";
            case "JIO": return "Jio Customers";
            case "DEV": return "All Devices";
            case "BOOK": return "Phone Book";
            default: return "Red Data • Phone Book • Jio • Devices";
        }
    }

    /** पहले डायलॉग खोलता है, फिर 60 सेकंड में हर एक नाम बारी-बारी दिखाते हुए 0% से 100% स्कैन करता है */
    private static void showCleanCard(final Activity a, final String scope, final ScanResult scan) {
        final int totalScanned = scan.namesOnly.size();
        final int dupFound = scan.duplicateCount;
        final int white = 0xFFFFFFFF;

        LinearLayout[] sh = FancyUi.shell(a, false, 0xFF101117, 30);
        final LinearLayout body = sh[1];

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(FancyUi.iconRing(a, "🧹", 58, true));
        TextView title = FancyUi.gradientText(a, "Duplicate Clean", 24, FancyUi.RAINBOW);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = FancyUi.dp(a, 12);
        head.addView(title, tlp);
        final TextView procChip = FancyUi.chip(a, "Scanning: 0 / " + totalScanned, FancyUi.CYAN_AMBER, 0xFF101117, 12);
        head.addView(procChip);
        body.addView(head);

        TextView scopeChip = FancyUi.outlineChip(a, scopeLine(scope), 12, 0xFFEC4899);
        LinearLayout.LayoutParams sclp = FancyUi.lp(a, 10);
        sclp.width = -2;
        body.addView(scopeChip, sclp);

        LinearLayout stats = new LinearLayout(a);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout box1 = statBox(a);
        box1.addView(FancyUi.text(a, "⧉ Total / Duplicates:", 13, 0xFFB6B9C9, false));
        final TextView totalTv = FancyUi.text(a, totalScanned + " / ?", 24, white, true);
        box1.addView(totalTv);

        LinearLayout box2 = statBox(a);
        box2.addView(FancyUi.text(a, "👤 Name:", 13, 0xFFB6B9C9, false));
        final TextView currentTv = FancyUi.text(a, "—", 15, white, true);
        currentTv.setMaxLines(1);
        currentTv.setEllipsize(TextUtils.TruncateAt.END);
        box2.addView(currentTv);

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, -1, 1f);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, -1, 1f);
        b2.leftMargin = FancyUi.dp(a, 10);
        stats.addView(box1, b1);
        stats.addView(box2, b2);
        body.addView(stats, FancyUi.lp(a, 14));

        final TextView statusTv = FancyUi.text(a, "", 15, white, false);
        LinearLayout statusBox = statBox(a);
        statusBox.addView(statusTv);
        body.addView(statusBox, FancyUi.lp(a, 10));

        LinearLayout barRing = new LinearLayout(a);
        android.graphics.drawable.GradientDrawable rg = new android.graphics.drawable.GradientDrawable();
        rg.setColor(0xFF15171F);
        rg.setCornerRadius(FancyUi.dp(a, 30));
        rg.setStroke(FancyUi.dp(a, 3), 0xFF3A3D4A);
        barRing.setBackground(rg);
        barRing.setPadding(FancyUi.dp(a, 8), FancyUi.dp(a, 8), FancyUi.dp(a, 8), FancyUi.dp(a, 8));
        final FancyUi.RainbowBar bar = new FancyUi.RainbowBar(a);
        barRing.addView(bar, new LinearLayout.LayoutParams(-1, FancyUi.dp(a, 26)));
        body.addView(barRing, FancyUi.lp(a, 18));

        LinearLayout sub = new LinearLayout(a);
        sub.setOrientation(LinearLayout.HORIZONTAL);
        TextView pd = FancyUi.text(a, "Progress display", 13, 0xFF9FA3B5, false);
        sub.addView(pd, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView remTv = FancyUi.text(a, "100% remaining", 13, 0xFF9FA3B5, false);
        sub.addView(remTv);
        body.addView(sub, FancyUi.lp(a, 6));

        final TextView pctTv = FancyUi.gradientText(a, "0%", 52, FancyUi.RAINBOW);
        pctTv.setGravity(Gravity.CENTER);
        body.addView(pctTv, FancyUi.lp(a, 2));

        final TextView pill = FancyUi.text(a, "Scanning • 0 of " + totalScanned, 15, white, false);
        pill.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable();
        pg.setColor(0xFF1A1C25);
        pg.setCornerRadius(FancyUi.dp(a, 22));
        pg.setStroke(FancyUi.dp(a, 1), 0xFF3A3D4A);
        pill.setBackground(pg);
        pill.setPadding(FancyUi.dp(a, 18), FancyUi.dp(a, 8), FancyUi.dp(a, 18), FancyUi.dp(a, 8));
        LinearLayout.LayoutParams plp = FancyUi.lp(a, 6);
        plp.width = -2;
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(pill, plp);

        final TextView msgTv = FancyUi.text(a, "स्कैनिंग शुरू हो रही है...", 15, 0xFFEDEEFF, false);
        msgTv.setGravity(Gravity.CENTER);
        body.addView(msgTv, FancyUi.lp(a, 18));
        final TextView hiTv = FancyUi.text(a, "60 सेकंड में सभी नाम बारी-बारी स्कैन होंगे", 13, 0xFF9FA3B5, false);
        hiTv.setGravity(Gravity.CENTER);
        body.addView(hiTv, FancyUi.lp(a, 6));

        final LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(btnRow, FancyUi.lp(a, 16));

        final Dialog dlg = FancyUi.show(a, sh[0], false);
        final boolean[] applied = {false};

        final Runnable closeNow = () -> {
            dlg.dismiss();
            if (applied[0]) a.recreate();
        };

        final Painter paint = (stepNow, totalSteps, pct, nameNow, txt) -> {
            bar.setProgress(pct / 100f);
            pctTv.setText(pct + "%");
            remTv.setText((100 - pct) + "% remaining");
            procChip.setText("Scanning: " + stepNow + " / " + totalSteps);
            statusTv.setText(Html("<font color='#9FA3B5'>Status: </font>" + txt[0]));
            currentTv.setText(nameNow);
            pill.setText(txt[1]);
            msgTv.setText(txt[2]);
            hiTv.setText(txt[3]);
        };

        final int steps = Math.max(1, totalScanned);
        final long intervalMs = Math.max(1L, SCAN_DURATION_MS / steps);
        final long startMs = SystemClock.elapsedRealtime();
        final Handler h = new Handler(Looper.getMainLooper());
        final int[] curIndex = {0};

        final Runnable onScanDone = () -> {
            totalTv.setText(totalScanned + " / " + dupFound);
            applyRainbowText(pctTv, "100%");
            if (dupFound == 0) {
                paint.accept(totalScanned, totalScanned, 100, "—", new String[]{
                        "कोई डुप्लीकेट नहीं मिला ✔",
                        "No duplicates • 0 of " + totalScanned,
                        "सब साफ़ है, डिलीट करने को कुछ नहीं है।",
                        "0% duplicates found"
                });
                btnRow.removeAllViews();
                TextView close = FancyUi.button(a, "✔  Close", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
                close.setOnClickListener(v -> closeNow.run());
                btnRow.addView(close, new LinearLayout.LayoutParams(-1, -2));
            } else {
                String firstDup = scan.detailsText.split("\n")[0];
                if (firstDup.startsWith("• ")) firstDup = firstDup.substring(2);
                paint.accept(totalScanned, totalScanned, 100, shorten(firstDup), new String[]{
                        dupFound + " डुप्लीकेट मिले",
                        dupFound + " duplicates of " + totalScanned,
                        "स्कैन पूरा हुआ। नीचे Clean दबाकर डुप्लीकेट हटाएँ।",
                        "Backup + clean ready"
                });
                btnRow.removeAllViews();
                TextView cancel = FancyUi.button(a, "✕  Cancel", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
                TextView cleanBtn = FancyUi.button(a, "🧹  Clean", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
                cancel.setOnClickListener(v -> closeNow.run());
                LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f);
                LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.5f);
                c2.leftMargin = FancyUi.dp(a, 10);
                btnRow.addView(cancel, c1);
                btnRow.addView(cleanBtn, c2);

                cleanBtn.setOnClickListener(v -> {
                    cleanBtn.setEnabled(false);
                    cancel.setEnabled(false);
                    statusTv.setText(Html("<font color='#9FA3B5'>Status: </font>बैकअप और क्लीनिंग जारी..."));
                    new Thread(() -> {
                        String err = null;
                        try {
                            backup(a);
                            executeScope(a, true, scope);
                        } catch (Exception e) {
                            err = e.getMessage() == null ? e.toString() : e.getMessage();
                        }
                        final String finalErr = err;
                        a.runOnUiThread(() -> {
                            btnRow.removeAllViews();
                            if (finalErr == null) {
                                applied[0] = true;
                                try {
                                    SyncManager.get(a).syncNow();
                                } catch (Exception ignored) { }
                                paint.accept(totalScanned, totalScanned, 100, "—", new String[]{
                                        "<font color='#4ADE80'>सारे डुप्लीकेट हट गए ✔</font>",
                                        "Cleaned • " + dupFound + " removed",
                                        "बैकअप Downloads में सुरक्षित है।",
                                        "Clean complete"
                                });
                                applyRainbowText(pctTv, "100%");
                            } else {
                                paint.accept(totalScanned, totalScanned, 100, "—", new String[]{
                                        "<font color='#F87171'>रुक गया: " + finalErr + "</font>",
                                        "Error",
                                        "कुछ भी नहीं हटाया गया।",
                                        ""
                                });
                            }
                            TextView close = FancyUi.button(a, "✔  Close", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
                            close.setOnClickListener(x -> closeNow.run());
                            btnRow.addView(close, new LinearLayout.LayoutParams(-1, -2));
                        });
                    }).start();
                });
            }
        };

        final Runnable scanTick = new Runnable() {
            @Override
            public void run() {
                if (a.isFinishing() || a.isDestroyed() || !dlg.isShowing()) return;

                if (totalScanned <= 0) {
                    long elapsed = SystemClock.elapsedRealtime() - startMs;
                    int pct = Math.min(100, (int) ((elapsed * 100L) / SCAN_DURATION_MS));
                    paint.accept(0, 0, pct, "—", new String[]{
                            "स्कैन हो रहा है...",
                            "Scanning • " + pct + "%",
                            "कोई नाम नहीं मिला, 1 मिनट स्कैन जारी...",
                            "कृपया 1 मिनट प्रतीक्षा करें"
                    });
                    if (elapsed < SCAN_DURATION_MS) {
                        h.postDelayed(this, 250L);
                    } else {
                        onScanDone.run();
                    }
                    return;
                }

                long elapsed = SystemClock.elapsedRealtime() - startMs;
                int targetIdx = Math.min(
                        totalScanned,
                        Math.max(curIndex[0] + 1, (int) ((elapsed * totalScanned) / SCAN_DURATION_MS) + 1)
                );

                while (curIndex[0] < targetIdx && curIndex[0] < totalScanned) {
                    int idx = curIndex[0]++;
                    int shownStep = idx + 1;
                    int pct = Math.min(100, Math.round((shownStep * 100f) / totalScanned));
                    String nameShown = shorten(scan.namesOnly.get(idx));

                    paint.accept(shownStep, totalScanned, pct, nameShown, new String[]{
                            "स्कैन हो रहा है: " + nameShown,
                            "Scanning • " + pct + "%",
                            "सभी नाम बारी-बारी स्कैन हो रहे हैं...",
                            "1 मिनट में सभी " + totalScanned + " नाम पूरे होंगे"
                    });
                }

                if (curIndex[0] < totalScanned) {
                    long remainingMs = Math.max(0L, SCAN_DURATION_MS - (SystemClock.elapsedRealtime() - startMs));
                    int leftItems = totalScanned - curIndex[0];
                    long nextDelay = Math.max(1L, Math.min(intervalMs, remainingMs / Math.max(1, leftItems)));
                    h.postDelayed(this, nextDelay);
                } else {
                    long waitEnd = SCAN_DURATION_MS - (SystemClock.elapsedRealtime() - startMs);
                    h.postDelayed(onScanDone, Math.max(50L, Math.min(300L, waitEnd)));
                }
            }
        };

        dlg.setOnDismissListener(d -> h.removeCallbacksAndMessages(null));
        h.postDelayed(scanTick, 100L);
    }

    private interface Painter {
        void accept(int stepNow, int totalSteps, int pct, String nameNow, String[] txt);
    }

    private static void applyRainbowText(TextView tv, String text) {
        if (tv == null || TextUtils.isEmpty(text)) return;
        int w = tv.getWidth();
        if (w <= 0) {
            tv.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
            );
            w = Math.max(tv.getMeasuredWidth(), 120);
        }
        android.graphics.Shader shader = new android.graphics.LinearGradient(
                0f, 0f, w, 0f,
                FancyUi.RAINBOW,
                null,
                android.graphics.Shader.TileMode.CLAMP
        );
        tv.getPaint().setShader(shader);
        tv.invalidate();
    }

    private static LinearLayout statBox(Context c) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF1B1D27);
        g.setCornerRadius(FancyUi.dp(c, 16));
        g.setStroke(FancyUi.dp(c, 2), 0xFF34374A);
        b.setBackground(g);
        b.setPadding(FancyUi.dp(c, 14), FancyUi.dp(c, 12), FancyUi.dp(c, 14), FancyUi.dp(c, 12));
        return b;
    }

    private static String shorten(String s) {
        return s.length() > 36 ? s.substring(0, 35) + "…" : s;
    }

    @SuppressWarnings("deprecation")
    private static CharSequence Html(String h) {
        return android.text.Html.fromHtml(h);
    }

    private static String label(String scope) {
        switch (scope) {
            case "RED": return "Red Data";
            case "JIO": return "Jio Customers";
            case "DEV": return "All Devices";
            default: return "Phone Book";
        }
    }

    /** कार्ड की ⚙ सेटिंग: Duplicate Clean और Delete All */
    static void tools(final Activity a, final String scope) {
        ExcelPairSheet.show(a, label(scope), "Settings", "🧹", "Duplicate Clean", "1m scan + clean",
                "🗑", "Delete All", "Backup + remove all",
                () -> start(a, scope), () -> deleteAll(a, scope), null);
    }

    private static int count(Context c, String scope) throws Exception {
        switch (scope) {
            case "RED":
                return new JSONArray(c.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE)
                        .getString(RedDataActivity.KEY, "[]")).length();
            case "JIO":
                try (DBHelper h = new DBHelper(c);
                     Cursor cur = h.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM customers", null)) {
                    return cur.moveToFirst() ? cur.getInt(0) : 0;
                }
            case "DEV":
                return new DeviceStore(c).total();
            default:
                return new PhoneBookStore(c).count();
        }
    }

    private static void wipe(Context c, String scope) throws Exception {
        switch (scope) {
            case "RED":
                c.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE)
                        .edit().putString(RedDataActivity.KEY, "[]").commit();
                break;
            case "JIO":
                try (DBHelper h = new DBHelper(c)) {
                    h.getWritableDatabase().delete("customers", null, null);
                }
                break;
            case "DEV": {
                Map<String, List<String>> empty = new HashMap<>();
                for (String t : new String[]{"IDU", "STB", "ODU"}) empty.put(t, new ArrayList<String>());
                new DeviceStore(c).replaceAll(empty);
                break;
            }
            default:
                new PhoneBookStore(c).saveAll(new ArrayList<PhoneBookStore.Contact>());
        }
    }

    static void deleteAll(final Activity a, final String scope) {
        try {
            final int n = count(a, scope);
            if (n == 0) {
                Toast.makeText(a, label(scope) + " पहले से खाली है", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(a)
                    .setTitle(label(scope) + ": सब डिलीट?")
                    .setMessage(n + " एंट्री हमेशा के लिए हटेंगी।\nहटाने से पहले Downloads में बैकअप बनेगा।\n\nSync चालू है तो यह बदलाव बाकी फ़ोन पर भी जा सकता है।")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Backup लेकर सब Delete", (d, w) -> {
                        try {
                            backup(a);
                            wipe(a, scope);
                            SyncManager.get(a).syncNow();
                            Toast.makeText(a, n + " एंट्री हटाईं। बैकअप Downloads में है", Toast.LENGTH_LONG).show();
                            a.recreate();
                        } catch (Exception e) {
                            Toast.makeText(a, "Delete रुक गया: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }).show();
        } catch (Exception e) {
            Toast.makeText(a, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
