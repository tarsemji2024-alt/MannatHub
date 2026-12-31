package com.mannatcommunication.hub;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** All Devices और Red Data का मिलान, और स्कैन करके "सामान जमा" लगाना। */
public final class WoStore {
    private WoStore() { }

    /** एक मिला हुआ डिवाइस: ग्राहक का रिकॉर्ड, कौन-सा निशान, All Devices का टाइप और नंबर */
    public static final class Match {
        public String wo, name, village, mobile, flag, type, serial, uid;
        public int no;
    }

    private static final String[][] FIELDS = {{"rsn", ""}, {"stb", "dstb"}, {"odu", "dodu"}};

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE);
    }

    private static JSONArray read(Context c) {
        try { return new JSONArray(prefs(c).getString(RedDataActivity.KEY, "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private static String flagFor(int field, String serial) {
        if (field > 0) return FIELDS[field][1];
        String k = RedDataActivity.kindOf(serial);
        return k.equals("STB") ? "dstb" : (k.equals("ODU") || k.equals("C6")) ? "dodu" : "didu";
    }

    private static boolean done(JSONObject o) {
        return o.optString("status").toLowerCase(Locale.ROOT).trim().startsWith("done");
    }

    private static boolean has(JSONObject o, int field, String serial) {
        return UnifiedSearch.norm(o.optString(FIELDS[field][0])).equals(serial);
    }

    /** सीरियल Red Data में है और हर जगह पहले ही जमा हो चुका है (नया खुला वर्क ऑर्डर हो तो false) */
    public static boolean isCollected(Context c, String raw) {
        String serial = UnifiedSearch.norm(raw);
        if (serial.isEmpty()) return false;
        JSONArray a = read(c);
        boolean found = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            for (int f = 0; f < FIELDS.length; f++) {
                if (!has(o, f, serial)) continue;
                if (!done(o) && !o.optBoolean(flagFor(f, serial))) return false;
                found = true;
            }
        }
        return found;
    }

    /** All Devices के वे डिवाइस जिनका वर्क ऑर्डर अभी बाक़ी है */
    public static List<Match> matched(Context c) {
        DeviceStore store = new DeviceStore(c);
        JSONArray a = read(c);
        List<Match> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || done(o)) continue;
            for (int f = 0; f < FIELDS.length; f++) {
                String serial = UnifiedSearch.norm(o.optString(FIELDS[f][0]));
                if (serial.isEmpty() || o.optBoolean(flagFor(f, serial))) continue;
                for (String t : new String[]{"IDU", "STB", "ODU"}) {
                    int at = store.list(t).indexOf(serial);
                    if (at < 0) continue;
                    Match m = new Match();
                    m.wo = o.optString("id"); m.name = o.optString("name"); m.village = o.optString("village");
                    m.mobile = o.optString("mobile"); m.uid = o.optString("uid");
                    m.flag = flagFor(f, serial); m.type = t; m.serial = serial; m.no = at + 1;
                    out.add(m);
                    break;
                }
            }
        }
        return out;
    }

    /** {कुल माँगे गए सीरियल, मिले हुए (All Devices में या पहले जमा)} */
    public static int[] progress(Context c, Match m, List<Match> all) {
        JSONArray a = read(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || done(o)) continue;
            if (!m.uid.isEmpty() ? !m.uid.equals(o.optString("uid")) : !m.wo.equals(o.optString("id"))) continue;
            java.util.HashSet<String> need = new java.util.HashSet<>(), got = new java.util.HashSet<>();
            for (int f = 0; f < FIELDS.length; f++) {
                String s = UnifiedSearch.norm(o.optString(FIELDS[f][0]));
                if (s.isEmpty()) continue;
                need.add(s);
                if (o.optBoolean(flagFor(f, s))) got.add(s);
                for (Match x : all) if (x.serial.equals(s)) got.add(s);
            }
            return new int[]{need.size(), got.size()};
        }
        return new int[]{1, 1};
    }

    /** मिले हुए डिवाइस के गिनती नंबर Red Data में सेव करो */
    public static void saveNos(Context c, List<Match> all) {
        try {
            JSONArray a = read(c);
            boolean changed = false;
            for (Match m : all)
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o == null || done(o)) continue;
                    if (!m.uid.isEmpty() ? !m.uid.equals(o.optString("uid")) : !m.wo.equals(o.optString("id"))) continue;
                    String n = UnifiedSearch.mergeNo(o.optString("nos"), m.type, m.no);
                    if (!n.equals(o.optString("nos"))) { o.put("nos", n); changed = true; }
                }
            if (changed) prefs(c).edit().putString(RedDataActivity.KEY, a.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Red Data में निशान + पुराना गिनती नंबर सेव, फिर All Devices से हटाओ (जगह खाली रहती है) */
    public static boolean collect(Context c, Match m) {
        try {
            JSONArray a = read(c);
            boolean changed = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || done(o)) continue;
                if (!m.uid.isEmpty() ? !m.uid.equals(o.optString("uid")) : !m.wo.equals(o.optString("id"))) continue;
                boolean here = false, all = true;
                for (int f = 0; f < FIELDS.length; f++) {
                    if (has(o, f, m.serial)) here = true;
                }
                if (!here) continue;
                o.put(m.flag, true);
                for (int f = 0; f < FIELDS.length; f++) {
                    String s = UnifiedSearch.norm(o.optString(FIELDS[f][0]));
                    if (!s.isEmpty() && !o.optBoolean(flagFor(f, s))) all = false;
                }
                o.put("status", all ? "Done" : "Pending");
                o.put("nos", UnifiedSearch.mergeNo(o.optString("nos"), m.type, m.no));
                o.put("devby", "जमा: " + m.type + " #" + m.no + " " + m.serial + " "
                        + new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date())
                        + (o.optString("devby").startsWith("जमा") ? "\n" + o.optString("devby") : ""));
                changed = true;
            }
            if (!changed) return false;
            if (!prefs(c).edit().putString(RedDataActivity.KEY, a.toString()).commit()) return false;
            new DeviceStore(c).remove(m.type, m.serial);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
