package com.mannatcommunication.hub;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** स्थायी Phone Book: Red Data / Jio से कस्टमर जुड़ते हैं, डिलीट करने पर भी बने रहते हैं */
final class PhoneBookStore {
    private static final String PREF = "mannat_phone_book_v1";
    private static final String KEY_ITEMS = "items_json";

    static final class Contact {
        String id = "";
        String name = "";
        String fatherName = "";
        String mobile = "";
        String village = "";
        String address = "";
        String source = "";
        String photoUri = "";
        String offerNote = "";
        String websiteUrl = "";

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("fatherName", fatherName);
                o.put("mobile", mobile);
                o.put("village", village);
                o.put("address", address);
                o.put("source", source);
                o.put("photoUri", photoUri);
                o.put("offerNote", offerNote);
                o.put("websiteUrl", websiteUrl);
            } catch (Exception ignored) { }
            return o;
        }

        static Contact fromJson(JSONObject o) {
            Contact c = new Contact();
            if (o == null) return c;
            c.id = o.optString("id", "");
            c.name = o.optString("name", "");
            c.fatherName = o.optString("fatherName", "");
            c.mobile = o.optString("mobile", "");
            c.village = o.optString("village", "");
            c.address = o.optString("address", "");
            c.source = o.optString("source", "");
            c.photoUri = o.optString("photoUri", "");
            c.offerNote = o.optString("offerNote", "");
            c.websiteUrl = o.optString("websiteUrl", "");
            return c;
        }
    }

    private final SharedPreferences sp;

    PhoneBookStore(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    List<Contact> all() {
        List<Contact> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) out.add(Contact.fromJson(obj));
            }
        } catch (Exception ignored) { }
        return out;
    }

    int count() { return all().size(); }

    void saveAll(List<Contact> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (Contact c : list) {
                if (c != null) arr.put(c.toJson());
            }
        }
        sp.edit().putString(KEY_ITEMS, arr.toString()).apply();
    }

    /** मोबाइल या नाम+गाँव के आधार पर बिना डुप्लिकेट जोड़े या अपडेट करे (कभी डिलीट नहीं करता) */
    boolean upsert(Contact incoming) {
        if (incoming == null) return false;
        String cleanMob = digitsOnly(incoming.mobile);
        String cleanName = safe(incoming.name).toLowerCase(Locale.ROOT);
        String cleanVill = safe(incoming.village).toLowerCase(Locale.ROOT);
        if (cleanMob.isEmpty() && cleanName.isEmpty()) return false;

        List<Contact> list = all();
        for (int i = 0; i < list.size(); i++) {
            Contact cur = list.get(i);
            String curMob = digitsOnly(cur.mobile);
            boolean sameMob = !cleanMob.isEmpty() && cleanMob.equals(curMob);
            boolean samePerson = !cleanName.isEmpty()
                    && cleanName.equals(safe(cur.name).toLowerCase(Locale.ROOT))
                    && cleanVill.equals(safe(cur.village).toLowerCase(Locale.ROOT));
            if (sameMob || samePerson) {
                if (!safe(incoming.name).isEmpty()) cur.name = safe(incoming.name);
                if (!safe(incoming.fatherName).isEmpty()) cur.fatherName = safe(incoming.fatherName);
                if (!safe(incoming.mobile).isEmpty()) cur.mobile = safe(incoming.mobile);
                if (!safe(incoming.village).isEmpty()) cur.village = safe(incoming.village);
                if (!safe(incoming.address).isEmpty()) cur.address = safe(incoming.address);
                if (!safe(incoming.source).isEmpty()) cur.source = safe(incoming.source);
                if (!safe(incoming.photoUri).isEmpty()) cur.photoUri = safe(incoming.photoUri);
                if (!safe(incoming.offerNote).isEmpty()) cur.offerNote = safe(incoming.offerNote);
                if (!safe(incoming.websiteUrl).isEmpty()) cur.websiteUrl = safe(incoming.websiteUrl);
                list.set(i, cur);
                saveAll(list);
                return false;
            }
        }
        if (safe(incoming.id).isEmpty()) {
            incoming.id = "PB_" + System.currentTimeMillis() + "_" + (list.size() + 1);
        }
        list.add(0, incoming);
        saveAll(list);
        return true;
    }

    static String digitsOnly(String s) {
        return s == null ? "" : s.replaceAll("[^0-9]", "");
    }

    static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
