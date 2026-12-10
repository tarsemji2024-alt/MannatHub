package com.mannatcommunication.hub;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/** WhatsApp पर ग्राहकों के रिप्लाई: सेव करना, ग्राहक पहचानना (नंबर से Red Data / Jio में खोजकर) */
public final class ReplyStore {
    private ReplyStore() { }

    private static final String PREFS = "wa_replies";
    private static final int MAX = 300;

    // ---------- सेव ----------
    private static android.content.SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized JSONArray all(Context c) {
        try { return new JSONArray(sp(c).getString("list", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private static void save(Context c, JSONArray a) {
        sp(c).edit().putString("list", a.toString()).apply();
    }

    /** नया रिप्लाई जोड़ता है; वही (नंबर + मैसेज + समय) दोबारा आए तो false */
    public static synchronized boolean add(Context c, String name, String source, String number, String text, long time) {
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("number").equals(number) && o.optString("text").equals(text)
                    && Math.abs(o.optLong("time") - time) < 120000) return false;
        }
        try {
            JSONObject o = new JSONObject();
            o.put("id", System.nanoTime());
            o.put("name", name);
            o.put("source", source);
            o.put("number", number);
            o.put("text", text);
            o.put("time", time);
            o.put("mark", "");
            o.put("unread", true);
            JSONArray out = new JSONArray();
            out.put(o);                                       // सबसे नया सबसे ऊपर
            for (int i = 0; i < a.length() && out.length() < MAX; i++) out.put(a.get(i));
            save(c, out);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized int unread(Context c) {
        JSONArray a = all(c);
        int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optBoolean("unread")) n++;
        }
        return n;
    }

    public static synchronized void markAllRead(Context c) {
        JSONArray a = all(c);
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) o.put("unread", false);
            }
            save(c, a);
        } catch (Exception ignored) { }
    }

    /** mark: "", "yes", "no", "later" */
    public static synchronized void setMark(Context c, long id, String mark) {
        JSONArray a = all(c);
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.optLong("id") == id) { o.put("mark", mark); break; }
            }
            save(c, a);
        } catch (Exception ignored) { }
    }

    public static synchronized void delete(Context c, long id) {
        JSONArray a = all(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") != id) out.put(o);
        }
        save(c, out);
    }

    public static synchronized void clear(Context c) { save(c, new JSONArray()); }

    // ---------- ग्राहक पहचान ----------
    /** आख़िरी 10 अंक (91 / 0 हटाकर) */
    public static String last10(String s) {
        String d = s == null ? "" : s.replaceAll("[^0-9]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private static String waNum(String mobile) {
        String k = last10(mobile);
        return k.length() == 10 ? "91" + k : "";
    }

    /** नंबर से Red Data और Jio में ढूँढो: {नाम, "Red Data"/"Jio", नंबर} या null */
    public static String[] findByNumber(Context ctx, String number) {
        String key = last10(number);
        if (key.length() < 10) return null;
        try {
            JSONArray a = new JSONArray(ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE).getString("data", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && key.equals(last10(o.optString("mobile")))) {
                    return new String[]{o.optString("name"), "Red Data", "91" + key};
                }
            }
        } catch (Exception ignored) { }
        DBHelper db = null;
        try {
            db = new DBHelper(ctx);
            Cursor c = db.getAllCustomers();
            try {
                int im = c.getColumnIndex("mobile"), in = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    if (im >= 0 && key.equals(last10(c.getString(im)))) {
                        return new String[]{in >= 0 ? c.getString(in) : "", "Jio", "91" + key};
                    }
                }
            } finally { c.close(); }
        } catch (Exception ignored) {
        } finally {
            if (db != null) { try { db.close(); } catch (Exception ignored) { } }
        }
        return null;
    }

    private static String[] findByName(Context ctx, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return null;
        try {
            JSONArray a = new JSONArray(ctx.getSharedPreferences("customer_list", Context.MODE_PRIVATE).getString("data", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.optString("name").trim().equalsIgnoreCase(n)) {
                    return new String[]{o.optString("name"), "Red Data", waNum(o.optString("mobile"))};
                }
            }
        } catch (Exception ignored) { }
        DBHelper db = null;
        try {
            db = new DBHelper(ctx);
            Cursor c = db.getAllCustomers();
            try {
                int im = c.getColumnIndex("mobile"), in = c.getColumnIndex("name");
                while (c.moveToNext()) {
                    if (in >= 0 && n.equalsIgnoreCase(c.getString(in) == null ? "" : c.getString(in).trim())) {
                        return new String[]{c.getString(in), "Jio", im >= 0 ? waNum(c.getString(im)) : ""};
                    }
                }
            } finally { c.close(); }
        } catch (Exception ignored) {
        } finally {
            if (db != null) { try { db.close(); } catch (Exception ignored) { } }
        }
        return null;
    }

    /**
     * WhatsApp नोटिफ़िकेशन के शीर्षक (भेजने वाला) से ग्राहक पहचानना:
     * 1) शीर्षक नंबर हो (सेव न किया हुआ नंबर) -> सीधे नंबर से;
     * 2) शीर्षक नाम हो -> फ़ोन की Contacts से उसका नंबर निकालकर नंबर से (Contacts की अनुमति हो तो);
     * 3) आख़िर में ग्राहक के नाम से मिलान।
     * कोई ग्राहक न मिले तो null (यानी वह हमारे ग्राहकों में से नहीं, उसे सेव नहीं करते)
     */
    public static String[] resolve(Context ctx, String title) {
        if (title == null) return null;
        String t = title.trim();
        if (t.isEmpty()) return null;
        if (t.matches("[+0-9()\\-\\s]+")) {
            String[] r = findByNumber(ctx, t);
            return r == null ? null : new String[]{r[0], r[1], r[2]};
        }
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " = ?", new String[]{t}, null);
                while (c != null && c.moveToNext()) {
                    String[] r = findByNumber(ctx, c.getString(0));
                    if (r != null) return r;
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }
        return findByName(ctx, t.toLowerCase(Locale.ROOT).equals("whatsapp") ? "" : t);
    }
}
