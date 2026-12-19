package com.mannatcommunication.hub;

import android.content.Context;
import android.database.Cursor;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * एक नंबर (RSN / सीरियल) को तीनों ऐप के डेटा में ढूँढता है: Red Data, Jio Customers, All Devices।
 * सिर्फ़ पढ़ता है, किसी का डेटा बदलता नहीं।
 */
final class UnifiedSearch {

    static final String APP_RED = "Red Data", APP_JIO = "Jio Customers", APP_DEV = "All Devices";

    static final class Hit {
        String app = "";
        int color = 0xFF6658F5;
        Class<?> open = null;
        String kind = "";                                   // IDU / STB / ODU / C6 (जो नंबर ढूँढा वह किसका है)
        String title = "";                                  // कस्टमर का नाम (या All Devices में "Sr. No. 85")
        int redIndex = -1;                                  // Red Data सूची में स्थान
        long jioId = -1;                                    // Jio कस्टमर की _id
        int srNo = 0;                                       // All Devices का Sr. No.
        String nos = "";                                    // Red Data में सेव काउंटिंग नंबर, जैसे "IDU 85, STB 12"
        String summary = "";                                // एक पंक्ति: किसके नाम पर, कहाँ वाईफ़ाई लगा है
        final ArrayList<String[]> rows = new ArrayList<>(); // {लेबल, मान}
        final ArrayList<String[]> devices = new ArrayList<>(); // {IDU/STB/ODU, नंबर}
    }

    static String norm(String x) {
        return x == null ? "" : x.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static String kindFromSerial(String s) {
        return RedDataActivity.kindOf(s);           // HG = IDU, SB = STB, OD = ODU, OD3 = C6
    }

    private static void row(Hit h, String label, String value) {
        if (value != null && !value.trim().isEmpty()) h.rows.add(new String[]{label, value.trim()});
    }

    private static String summary(String name, String father, String place) {
        String n = name.trim().isEmpty() ? "This customer" : name.trim();
        return n + (father.trim().isEmpty() ? "" : " (S/o " + father.trim() + ")")
                + " has Jio AirFiber installed" + (place.trim().isEmpty() ? "." : " at " + place.trim() + ".");
    }

    // "IDU 85, STB 12" -> kind का नंबर ("" अगर नहीं है)
    static String noOf(String nos, String kind) {
        if (nos == null) return "";
        for (String part : nos.split(",")) {
            String t = part.trim();
            if (t.toUpperCase(Locale.ROOT).startsWith(kind.toUpperCase(Locale.ROOT) + " ")) return t.substring(kind.length() + 1).trim();
        }
        return "";
    }

    /** Red Data में यह सीरियल किसी कस्टमर के पास है? null = नहीं; "" = है पर काउंटिंग नंबर नहीं आया; वरना काउंटिंग नंबर ("185 (20-11-2026)") */
    static String redNumberFor(Context ctx, String serial, String kind) {
        try {
            JSONArray a = new JSONArray(ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE).getString("data", "[]"));
            String s = norm(serial);
            String best = null;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (norm(o.optString("rsn")).equals(s) || norm(o.optString("stb")).equals(s) || norm(o.optString("odu")).equals(s)) {
                    String no = noOf(o.optString("nos"), kind);
                    if (!no.isEmpty()) return no;
                    best = "";
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    /** "IDU 85, STB 12" में kind का नंबर जोड़ो / बदलो (साथ में आज की तारीख़) */
    static String mergeNo(String nos, String kind, int srNo) {
        StringBuilder sb = new StringBuilder();
        for (String part : (nos == null ? "" : nos).split(",")) {
            String t = part.trim();
            if (t.isEmpty() || t.toUpperCase(Locale.ROOT).startsWith(kind.toUpperCase(Locale.ROOT) + " ")) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(t);
        }
        if (sb.length() > 0) sb.append(", ");
        return sb.append(kind).append(' ').append(srNo).append(" (")
                .append(new java.text.SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new java.util.Date())).append(')').toString();
    }

    /** Red Data के जिस कस्टमर के पास यह सीरियल है, उसके साथ डिवाइस का काउंटिंग नंबर जोड़ दो। कस्टमर का नाम लौटाता है (न मिले तो null) */
    static String attachNumber(Context ctx, String serial, String kind, int srNo) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE);
            JSONArray a = new JSONArray(sp.getString("data", "[]"));
            String s = norm(serial);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (!(norm(o.optString("rsn")).equals(s) || norm(o.optString("stb")).equals(s) || norm(o.optString("odu")).equals(s))) continue;
                StringBuilder sb = new StringBuilder();
                for (String part : o.optString("nos").split(",")) {
                    String t = part.trim();
                    if (t.isEmpty() || t.toUpperCase(Locale.ROOT).startsWith(kind.toUpperCase(Locale.ROOT) + " ")) continue;
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(t);
                }
                if (sb.length() > 0) sb.append(", ");
                sb.append(kind).append(' ').append(srNo);
                o.put("nos", sb.toString());
                sp.edit().putString("data", a.toString()).commit();
                String n = o.optString("name");
                return n.isEmpty() ? "customer" : n;
            }
        } catch (Exception ignored) { }
        return null;
    }

    // ---------- नाम / मोबाइल / गाँव / सीरियल: कुछ भी लिखकर तीनों डेटा में खोजो (आंशिक मेल भी चलेगा) ----------
    static ArrayList<Hit> searchText(Context ctx, String raw) {
        ArrayList<Hit> out = new ArrayList<>();
        String q = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (q.length() < 2) return out;
        String[] words = q.split("\\s+");
        try {
            JSONArray a = new JSONArray(ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE).getString("data", "[]"));
            for (int i = 0; i < a.length() && out.size() < 60; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String hay = (o.optString("name") + " " + o.optString("father") + " " + o.optString("mobile") + " "
                        + o.optString("village") + " " + o.optString("near") + " " + o.optString("id") + " "
                        + o.optString("rsn") + " " + o.optString("stb") + " " + o.optString("odu")).toLowerCase(Locale.ROOT);
                if (!all(hay, words)) continue;
                Hit h = new Hit();
                h.app = APP_RED; h.color = 0xFF6658F5; h.open = RedDataActivity.class; h.redIndex = i;
                h.title = o.optString("name").isEmpty() ? "Unnamed customer" : o.optString("name");
                h.summary = join(o.optString("father").isEmpty() ? "" : "S/o " + o.optString("father"),
                        o.optString("village"), o.optString("mobile"));
                out.add(h);
            }
        } catch (Exception ignored) { }
        try {
            DBHelper db = new DBHelper(ctx);
            Cursor c = db.getAllCustomers();
            try {
                while (c.moveToNext() && out.size() < 120) {
                    String hay = (col(c, "name") + " " + col(c, "father_name") + " " + col(c, "mobile") + " " + col(c, "location")
                            + " " + col(c, "address") + " " + col(c, "odu_serial") + " " + col(c, "idu_serial") + " "
                            + col(c, "stb_serial")).toLowerCase(Locale.ROOT);
                    if (!all(hay, words)) continue;
                    Hit h = new Hit();
                    h.app = APP_JIO; h.color = 0xFF1F4FD8; h.open = JioActivity.class;
                    h.jioId = c.getLong(c.getColumnIndex("_id"));
                    h.title = col(c, "name").isEmpty() ? "Unnamed customer" : col(c, "name");
                    h.summary = join(col(c, "father_name").isEmpty() ? "" : "S/o " + col(c, "father_name"),
                            col(c, "location"), col(c, "mobile"));
                    out.add(h);
                }
            } finally {
                c.close();
            }
        } catch (Exception ignored) { }
        if (words.length == 1 && q.length() >= 4) {
            try {
                DeviceStore ds = new DeviceStore(ctx);
                for (String t : new String[]{"IDU", "STB", "ODU"}) {
                    java.util.List<String> l = ds.list(t);
                    for (int i = 0; i < l.size() && out.size() < 160; i++) {
                        if (l.get(i).toLowerCase(Locale.ROOT).contains(q)) {
                            Hit h = new Hit();
                            h.app = APP_DEV; h.color = 0xFF0E9F6E; h.open = DevicesActivity.class; h.kind = t;
                            h.srNo = i + 1;
                            h.title = l.get(i);
                            h.summary = t + " list  •  Sr. No. " + (i + 1);
                            h.devices.add(new String[]{t, l.get(i)});
                            out.add(h);
                        }
                    }
                }
            } catch (Exception ignored) { }
        }
        return out;
    }

    private static boolean all(String hay, String[] words) {
        for (String w : words) if (!hay.contains(w)) return false;
        return true;
    }

    private static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(p.trim());
        }
        return sb.toString();
    }

    static int countRed(Context ctx) {
        try {
            return new JSONArray(ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE).getString("data", "[]")).length();
        } catch (Exception e) { return 0; }
    }

    static int countJio(Context ctx) {
        try {
            Cursor c = new DBHelper(ctx).getAllCustomers();
            try { return c.getCount(); } finally { c.close(); }
        } catch (Exception e) { return 0; }
    }

    /** Jio के असली आँकड़े: {कुल ग्राहक, इस महीने लगे, रिमाइंडर बाक़ी} */
    static int[] jioStats(Context ctx) {
        int total = 0, month = 0, due = 0;
        DBHelper db = null;
        try {
            db = new DBHelper(ctx);
            Cursor c = db.getAllCustomers();
            try {
                java.util.Calendar now = java.util.Calendar.getInstance();
                while (c.moveToNext()) {
                    total++;
                    String start = col(c, "start_date");
                    java.util.Date d = Reminder.parseDate(start);
                    if (d != null) {
                        java.util.Calendar k = java.util.Calendar.getInstance();
                        k.setTime(d);
                        if (k.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
                                && k.get(java.util.Calendar.MONTH) == now.get(java.util.Calendar.MONTH)) month++;
                    }
                    if (Reminder.stageDue(start, col(c, "reminded"), col(c, "stages"),
                            db.getPlanMonths(c.getLong(0))) != null) due++;
                }
            } finally { c.close(); }
        } catch (Exception ignored) {
        } finally {
            if (db != null) { try { db.close(); } catch (Exception ignored) { } }
        }
        return new int[]{total, month, due};
    }

    static int countDevices(Context ctx) {
        int n = 0;
        try {
            DeviceStore ds = new DeviceStore(ctx);
            for (String t : new String[]{"IDU", "STB", "ODU"})
                for (String x : ds.list(t)) if (!x.isEmpty()) n++;
        } catch (Exception ignored) { }
        return n;
    }

    static ArrayList<Hit> search(Context ctx, String raw) {
        ArrayList<Hit> out = new ArrayList<>();
        String s = norm(raw);
        if (s.isEmpty()) return out;
        try { searchRed(ctx, s, out); } catch (Exception ignored) { }
        try { searchJio(ctx, s, out); } catch (Exception ignored) { }
        try { searchDevices(ctx, s, out); } catch (Exception ignored) { }
        return out;
    }

    // ---------- Red Data: SharedPreferences "customer_list" / "data" ----------
    private static void searchRed(Context ctx, String s, ArrayList<Hit> out) throws Exception {
        SharedPreferences sp = ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE);
        String js = sp.getString("data", "[]");
        JSONArray a = new JSONArray(js);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String rsn = o.optString("rsn"), stb = o.optString("stb"), odu = o.optString("odu");
            String type = o.optString("type");
            String matchKind = null;
            if (!rsn.isEmpty() && norm(rsn).equals(s)) {
                matchKind = kindFromSerial(rsn);
                if (matchKind.isEmpty()) matchKind = type.isEmpty() ? "RSN" : type.toUpperCase(Locale.ROOT);
            } else if (!stb.isEmpty() && norm(stb).equals(s)) {
                matchKind = "STB";
            } else if (!odu.isEmpty() && norm(odu).equals(s)) {
                matchKind = RedDataActivity.oduLabel(odu, type);
            }
            if (matchKind == null) continue;

            Hit h = new Hit();
            h.app = APP_RED; h.color = 0xFF6658F5; h.open = RedDataActivity.class; h.kind = matchKind;
            String name = o.optString("name"), father = o.optString("father");
            String village = o.optString("village"), near = o.optString("near");
            h.title = name.isEmpty() ? "Unnamed customer" : name;
            String place = village.trim();
            if (!near.trim().isEmpty()) place = place.isEmpty() ? near.trim() : place + ", " + near.trim();
            h.summary = summary(name, father, place);
            row(h, "Work Order No.", o.optString("id"));
            row(h, "Father Name", father);
            row(h, "Village / Location", village);
            row(h, "Near By / Full address", near);
            row(h, "Mobile Number", o.optString("mobile"));
            row(h, "Status", o.optString("status"));
            h.nos = o.optString("nos");
            h.redIndex = i;
            row(h, "Calls / Messages", o.optInt("calls") + " calls (" + o.optInt("callok") + " connected)  •  " + o.optInt("wacount") + " messages");
            row(h, "Counting No. (on device)", h.nos);
            if (!rsn.isEmpty()) {
                String k = kindFromSerial(rsn);
                String kk = k.isEmpty() ? (type.isEmpty() ? "RSN" : type.toUpperCase(Locale.ROOT)) : k;
                h.devices.add(new String[]{kk, rsn, noOf(h.nos, kk)});
            }
            if (!stb.isEmpty() && !norm(stb).equals(norm(rsn))) h.devices.add(new String[]{"STB", stb, noOf(h.nos, "STB")});
            if (!odu.isEmpty() && !norm(odu).equals(norm(rsn))) {
                String ol = RedDataActivity.oduLabel(odu, type);
                h.devices.add(new String[]{ol, odu, noOf(h.nos, ol)});
            }
            out.add(h);
        }
    }

    // ---------- Jio Customers: SQLite (DBHelper) ----------
    private static String col(Cursor c, String name) {
        int i = c.getColumnIndex(name);
        return i < 0 || c.isNull(i) ? "" : c.getString(i);
    }

    private static void searchJio(Context ctx, String s, ArrayList<Hit> out) {
        DBHelper db = new DBHelper(ctx);
        Cursor c = db.getAllCustomers();
        try {
            while (c.moveToNext()) {
                String odu = col(c, "odu_serial"), idu = col(c, "idu_serial"), stb = col(c, "stb_serial");
                String matchKind = null;
                if (!odu.isEmpty() && norm(odu).equals(s)) matchKind = RedDataActivity.oduLabel(odu, "");
                else if (!idu.isEmpty() && norm(idu).equals(s)) matchKind = "IDU";
                else if (!stb.isEmpty() && norm(stb).equals(s)) matchKind = "STB";
                if (matchKind == null) continue;

                Hit h = new Hit();
                h.jioId = c.getLong(c.getColumnIndex("_id"));
                h.app = APP_JIO; h.color = 0xFF1F4FD8; h.open = JioActivity.class; h.kind = matchKind;
                String name = col(c, "name"), father = col(c, "father_name");
                String loc = col(c, "location"), addr = col(c, "address");
                h.title = name.isEmpty() ? "Unnamed customer" : name;
                String place = loc.trim();
                if (!addr.trim().isEmpty()) place = place.isEmpty() ? addr.trim() : place + ", " + addr.trim();
                h.summary = summary(name, father, place);
                row(h, "Father Name", father);
                row(h, "Mobile Number", col(c, "mobile"));
                row(h, "Location", loc);
                row(h, "Address", addr);
                row(h, "Start date (4-month plan)", col(c, "start_date"));
                if (!idu.isEmpty()) h.devices.add(new String[]{"IDU", idu});
                if (!stb.isEmpty()) h.devices.add(new String[]{"STB", stb});
                if (!odu.isEmpty()) h.devices.add(new String[]{RedDataActivity.oduLabel(odu, ""), odu});
                out.add(h);
            }
        } finally {
            c.close();
        }
    }

    // ---------- All Devices: DeviceStore (IDU / STB / ODU RSN lists with Sr. No.) ----------
    private static void searchDevices(Context ctx, String s, ArrayList<Hit> out) {
        DeviceStore ds = new DeviceStore(ctx);
        for (kotlin.Pair<String, Integer> p : ds.find(s)) {
            Hit h = new Hit();
            h.app = APP_DEV; h.color = 0xFF0E9F6E; h.open = DevicesActivity.class; h.kind = p.getFirst();
            h.srNo = p.getSecond();
            h.title = "Sr. No. " + p.getSecond();
            h.summary = "This " + p.getFirst() + " is saved in your All Devices list (" + p.getFirst()
                    + " list, Sr. No. " + p.getSecond() + ").";
            row(h, "List", p.getFirst() + " list");
            row(h, "Sr. No. (device number)", String.valueOf(p.getSecond()));
            row(h, "Devices in this list", String.valueOf(ds.count(p.getFirst())));
            h.devices.add(new String[]{p.getFirst(), s});
            out.add(h);
        }
    }
}
