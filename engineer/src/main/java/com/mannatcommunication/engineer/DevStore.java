package com.mannatcommunication.engineer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** इंजीनियर के अपने पास पड़े डिवाइस: IDU / STB / ODU की तीन सूचियाँ (क्रम संख्या = जगह; मिटाने पर जगह ख़ाली रहती है) */
final class DevStore {
    static final String[] TYPES = {"IDU", "STB", "ODU"};

    private final SharedPreferences sp;
    private final Map<String, List<String>> data = new java.util.LinkedHashMap<>();

    DevStore(Context c) {
        sp = c.getSharedPreferences("eng_dev", Context.MODE_PRIVATE);
        load();
    }

    static String clean(String s) { return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replace(" ", ""); }

    private void load() {
        JSONObject o;
        try { o = new JSONObject(sp.getString("data", "{}")); } catch (Exception e) { o = new JSONObject(); }
        for (String t : TYPES) {
            JSONArray a = o.optJSONArray(t);
            List<String> l = new ArrayList<>();
            if (a != null) for (int i = 0; i < a.length(); i++) l.add(clean(a.optString(i, "")));
            // Keep empty trailing positions: counting numbers are permanent reservations.
            data.put(t, l);
        }
    }

    private void trim(List<String> l) {
        while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) l.remove(l.size() - 1);
    }

    private void save() {
        JSONObject o = new JSONObject();
        try { for (String t : TYPES) o.put(t, new JSONArray(data.get(t))); } catch (Exception ignored) { }
        sp.edit().putString("data", o.toString()).apply();
    }

    List<String> list(String t) { return new ArrayList<>(data.get(t)); }

    int count(String t) {
        int n = 0;
        for (String s : data.get(t)) if (!s.isEmpty()) n++;
        return n;
    }

    int total() { return count("IDU") + count("STB") + count("ODU"); }

    String json(String t) { return new JSONArray(data.get(t)).toString(); }

    /** किसी भी सूची में हो तो {प्रकार, क्रम संख्या}, वरना null */
    String[] find(String rsn) {
        String r = clean(rsn);
        for (String t : TYPES) {
            int i = data.get(t).indexOf(r);
            if (i >= 0) return new String[]{t, String.valueOf(i + 1)};
        }
        return null;
    }

    /** नया जोड़ता है। लौटाता है: क्रम संख्या (>0) जोड़ा गया; या -क्रम संख्या अगर पहले से था */
    int add(String type, String rsn) {
        String r = clean(rsn);
        String[] have = find(r);
        if (have != null) return -Integer.parseInt(have[1]);
        List<String> l = data.get(type);
        // Never reuse a deleted counting number for a different physical device.
        l.add(r);
        save();
        return l.size();
    }

    void remove(String type, String rsn) {
        List<String> l = data.get(type);
        int i = l.indexOf(clean(rsn));
        if (i >= 0) { l.set(i, ""); save(); }
    }

    /** किसी भी सूची से हटाओ (सीरियल से ही प्रकार ढूँढकर) */
    void removeAnywhere(String rsn) {
        String[] f = find(rsn);
        if (f != null) remove(f[0], rsn);
    }

    void replace(String type, List<String> values) {
        List<String> l = new ArrayList<>();
        for (String v : values) l.add(clean(v));
        // Keep blank positions from backups; they reserve the original numbers.
        data.put(type, l);
        save();
    }
}
