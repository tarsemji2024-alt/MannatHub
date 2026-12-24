package com.mannatcommunication.hub;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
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
        String waSent = "";          // WhatsApp मैसेज भेजने की तारीख; "Not on WhatsApp" = नंबर WhatsApp पर नहीं

        Contact copy() {
            Contact c = new Contact();
            c.id = id; c.name = name; c.fatherName = fatherName; c.mobile = mobile;
            c.village = village; c.address = address; c.source = source; c.photoUri = photoUri;
            c.offerNote = offerNote; c.websiteUrl = websiteUrl; c.waSent = waSent;
            return c;
        }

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
                o.put("waSent", waSent);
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
            c.waSent = o.optString("waSent", "");
            return c;
        }
    }

    private final Context appCtx;
    private final SharedPreferences sp;

    PhoneBookStore(Context ctx) {
        appCtx = ctx.getApplicationContext();
        sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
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
    private static final Object LOCK = new Object();

    boolean upsert(Contact incoming) {
        synchronized (LOCK) { return upsertLocked(incoming); }
    }

    private boolean upsertLocked(Contact incoming) {
        if (incoming == null) return false;
        String cleanMob = normMobile(incoming.mobile);
        String cleanName = safe(incoming.name).toLowerCase(Locale.ROOT);
        String cleanVill = safe(incoming.village).toLowerCase(Locale.ROOT);
        if (cleanMob.isEmpty() && cleanName.isEmpty()) return false;

        List<Contact> list = all();
        for (int i = 0; i < list.size(); i++) {
            Contact cur = list.get(i);
            String curMob = normMobile(cur.mobile);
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
        if (safe(incoming.id).isEmpty()) incoming.id = newId(incoming, list);
        list.add(0, incoming);
        saveAll(list);
        return true;
    }

    // ------------------------------------------------------------------
    // डिलीट / एडिट / भेजा-हुआ निशान
    // डिलीट किए कस्टमर की "निशानी" (नंबर या नाम+गाँव) याद रहती है, ताकि Red Data / Jio से सिंक उसे फिर वापस न जोड़ दे
    // ------------------------------------------------------------------

    private static final String KEY_DELETED = "deleted_keys";

    private java.util.HashSet<String> tombs() {
        java.util.HashSet<String> s = new java.util.HashSet<>();
        try {
            JSONArray a = new JSONArray(sp.getString(KEY_DELETED, "[]"));
            for (int i = 0; i < a.length(); i++) {
                String k = a.optString(i, "");
                if (!k.isEmpty()) s.add(k);
            }
        } catch (Exception ignored) { }
        return s;
    }

    private void saveTombs(java.util.HashSet<String> s) {
        JSONArray a = new JSONArray();
        for (String k : s) a.put(k);
        sp.edit().putString(KEY_DELETED, a.toString()).apply();
    }

    private static String mobKey(String mobile) {
        String m = normMobile(mobile);
        return m.isEmpty() ? "" : "m:" + m;
    }

    private static String personKey(Contact c) {
        String n = safe(c.name).toLowerCase(Locale.ROOT);
        return n.isEmpty() ? "" : "n:" + n + "|" + safe(c.village).toLowerCase(Locale.ROOT);
    }

    /** इस कस्टमर की निशानी (नंबर हो तो नंबर, वरना नाम+गाँव) */
    private static String tombKeyOf(Contact c) {
        String mk = mobKey(c.mobile);
        return mk.isEmpty() ? personKey(c) : mk;
    }

    private static int findIndex(List<Contact> list, Contact c) {
        if (!safe(c.id).isEmpty()) {
            for (int i = 0; i < list.size(); i++) {
                if (c.id.equals(list.get(i).id)) return i;
            }
        }
        String m = normMobile(c.mobile);
        String n = safe(c.name).toLowerCase(Locale.ROOT);
        String v = safe(c.village).toLowerCase(Locale.ROOT);
        for (int i = 0; i < list.size(); i++) {
            Contact x = list.get(i);
            if (normMobile(x.mobile).equals(m)
                    && safe(x.name).toLowerCase(Locale.ROOT).equals(n)
                    && safe(x.village).toLowerCase(Locale.ROOT).equals(v)) return i;
        }
        return -1;
    }

    /** कस्टमर हटाओ और उसकी निशानी याद रखो */
    boolean delete(Contact c) {
        synchronized (LOCK) {
            List<Contact> list = all();
            int i = findIndex(list, c);
            if (i < 0) return false;
            Contact gone = list.remove(i);
            java.util.HashSet<String> t = tombs();
            String k = tombKeyOf(gone);
            if (!k.isEmpty()) t.add(k);
            saveTombs(t);
            saveAll(list);
            return true;
        }
    }

    /** एडिट किया हुआ कस्टमर सेव करो (before = एडिट से पहले वाला) */
    boolean update(Contact edited, Contact before) {
        synchronized (LOCK) {
            List<Contact> list = all();
            int i = findIndex(list, before);
            if (i < 0) return false;
            Contact old = list.get(i);
            boolean mobChanged = !normMobile(old.mobile).equals(normMobile(edited.mobile));
            boolean personChanged = !personKey(old).equals(personKey(edited));
            java.util.HashSet<String> t = tombs();
            // पुराना नंबर / नाम Red Data या Jio में अब भी है; उसे फिर से नया कस्टमर बनने से रोको
            if (mobChanged && !mobKey(old.mobile).isEmpty()) t.add(mobKey(old.mobile));
            else if (mobKey(old.mobile).isEmpty() && personChanged && !personKey(old).isEmpty()) t.add(personKey(old));
            // नए नंबर / नाम की निशानी हटाओ (वह कस्टमर अब चाहिए)
            t.remove(mobKey(edited.mobile));
            if (mobKey(edited.mobile).isEmpty()) t.remove(personKey(edited));
            saveTombs(t);
            edited.id = old.id;
            list.set(i, edited);
            saveAll(list);
            return true;
        }
    }

    /** हाथ से जोड़ा नया कस्टमर: पुरानी डिलीट-निशानी हटाकर जोड़ो */
    boolean addManual(Contact c) {
        synchronized (LOCK) {
            java.util.HashSet<String> t = tombs();
            t.remove(mobKey(c.mobile));
            if (mobKey(c.mobile).isEmpty()) t.remove(personKey(c));
            saveTombs(t);
            return upsertLocked(c);
        }
    }

    /** WhatsApp का निशान सेव ("" = मिटाओ) */
    void setSent(Contact c, String value) {
        synchronized (LOCK) {
            List<Contact> list = all();
            int i = findIndex(list, c);
            if (i < 0) return;
            list.get(i).waSent = value == null ? "" : value;
            saveAll(list);
        }
    }

    // ------------------------------------------------------------------
    // Red Data + Jio Customers -> Phone Book (अपने-आप, बिना डुप्लिकेट, कुछ भी डिलीट नहीं)
    // ------------------------------------------------------------------

    /** Red Data और Jio के सारे कस्टमर Phone Book में जोड़ता/मिलाता है। लौटाता है: नए जुड़े कस्टमर की गिनती */
    int syncFromRedAndJio() {
        synchronized (LOCK) { return syncLocked(); }
    }

    private int syncLocked() {
        List<Contact> incoming = new ArrayList<>();

        // ---- Red Data ----
        try {
            SharedPreferences rp = appCtx.getSharedPreferences("customer_list", Context.MODE_PRIVATE);
            String json = rp.getString("data", null);
            if (json != null) {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Contact c = new Contact();
                    c.name = safe(o.optString("name"));
                    c.fatherName = safe(o.optString("father"));
                    c.mobile = safe(o.optString("mobile"));
                    c.village = safe(o.optString("village"));
                    c.address = safe(o.optString("near"));
                    c.source = "Red Data";
                    incoming.add(c);
                }
            }
        } catch (Exception ignored) { }

        // ---- Jio Customers ----
        Cursor cur = null;
        try {
            cur = new DBHelper(appCtx).getAllCustomers();
            if (cur != null) {
                int iN = cur.getColumnIndex("name");
                int iF = cur.getColumnIndex("father_name");
                int iM = cur.getColumnIndex("mobile");
                int iL = cur.getColumnIndex("location");
                int iA = cur.getColumnIndex("address");
                while (cur.moveToNext()) {
                    Contact c = new Contact();
                    c.name = col(cur, iN);
                    c.fatherName = col(cur, iF);
                    c.mobile = col(cur, iM);
                    c.village = col(cur, iL);
                    c.address = col(cur, iA);
                    c.source = "Jio";
                    incoming.add(c);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }

        return mergeAll(incoming);
    }

    // ------------------------------------------------------------------
    // फ़ोन के Contacts + Call History के नंबर -> Phone Book (अपने-आप, बिना डुप्लिकेट)
    // ------------------------------------------------------------------

    /** फ़ोन की Contacts और Call History के सारे नंबर Phone Book में जोड़ता है. लौटाता है: नए जुड़े नंबरों की गिनती */
    int syncFromPhone() {
        List<Contact> incoming = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();

        // ---- Contacts (नाम के साथ) ----
        Cursor c1 = null;
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(appCtx, android.Manifest.permission.READ_CONTACTS)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                c1 = appCtx.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
                while (c1 != null && c1.moveToNext()) {
                    String num = safe(c1.getString(1));
                    String mob = normMobile(num);
                    if (mob.length() < 7 || !seen.add(mob)) continue;
                    Contact c = new Contact();
                    c.name = safe(c1.getString(0));
                    c.mobile = num;
                    c.source = "Contacts";
                    incoming.add(c);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c1 != null) c1.close();
        }

        // ---- Call History (जिनका नाम नहीं, उनका नंबर ही नाम) ----
        Cursor c2 = null;
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(appCtx, android.Manifest.permission.READ_CALL_LOG)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                c2 = appCtx.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                        new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.CACHED_NAME},
                        null, null, android.provider.CallLog.Calls.DATE + " DESC");
                while (c2 != null && c2.moveToNext()) {
                    String num = safe(c2.getString(0));
                    String mob = normMobile(num);
                    if (mob.length() < 7 || !seen.add(mob)) continue;
                    Contact c = new Contact();
                    String nm = safe(c2.getString(1));
                    c.name = nm.isEmpty() ? mob : nm;
                    c.mobile = num;
                    c.source = "Call History";
                    incoming.add(c);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c2 != null) c2.close();
        }

        if (incoming.isEmpty()) return 0;
        synchronized (LOCK) { return mergeAll(incoming); }
    }

    private int mergeAll(List<Contact> incoming) {
        List<Contact> list = all();
        HashMap<String, Contact> byMob = new HashMap<>();
        HashMap<String, Contact> byPerson = new HashMap<>();
        for (Contact c : list) index(c, byMob, byPerson);

        java.util.HashSet<String> dead = tombs();
        int added = 0;
        boolean changed = false;
        for (Contact in : incoming) {
            String mob = normMobile(in.mobile);
            String nm = safe(in.name).toLowerCase(Locale.ROOT);
            String vil = safe(in.village).toLowerCase(Locale.ROOT);
            if (mob.isEmpty() && nm.isEmpty()) continue;
            if (!dead.isEmpty()) {                       // डिलीट किया हुआ कस्टमर वापस नहीं जुड़ेगा
                if (!mob.isEmpty()) { if (dead.contains("m:" + mob)) continue; }
                else if (dead.contains("n:" + nm + "|" + vil)) continue;
            }

            Contact cur = mob.isEmpty() ? null : byMob.get(mob);
            if (cur == null && !nm.isEmpty()) cur = byPerson.get(nm + "|" + vil);

            if (cur != null) {
                if (fillMissing(cur, in)) changed = true;
            } else {
                in.id = newId(in, list);
                list.add(in);
                index(in, byMob, byPerson);
                added++;
                changed = true;
            }
        }
        if (changed) saveAll(list);
        return added;
    }

    private static void index(Contact c, HashMap<String, Contact> byMob, HashMap<String, Contact> byPerson) {
        String mob = normMobile(c.mobile);
        if (!mob.isEmpty() && !byMob.containsKey(mob)) byMob.put(mob, c);
        String nm = safe(c.name).toLowerCase(Locale.ROOT);
        if (!nm.isEmpty()) {
            String k = nm + "|" + safe(c.village).toLowerCase(Locale.ROOT);
            if (!byPerson.containsKey(k)) byPerson.put(k, c);
        }
    }

    /** जो खाना खाली है वही भरो (हाथ से बदला हुआ कुछ नहीं बदलता); स्रोत में "Red Data + Jio" जुड़ता है */
    private static boolean fillMissing(Contact cur, Contact in) {
        boolean ch = false;
        if (cur.name.isEmpty() && !in.name.isEmpty()) { cur.name = in.name; ch = true; }
        if (cur.fatherName.isEmpty() && !in.fatherName.isEmpty()) { cur.fatherName = in.fatherName; ch = true; }
        if (cur.mobile.isEmpty() && !in.mobile.isEmpty()) { cur.mobile = in.mobile; ch = true; }
        if (cur.village.isEmpty() && !in.village.isEmpty()) { cur.village = in.village; ch = true; }
        if (cur.address.isEmpty() && !in.address.isEmpty()) { cur.address = in.address; ch = true; }
        if (!in.source.isEmpty()) {
            if (cur.source.isEmpty()) { cur.source = in.source; ch = true; }
            else if (!cur.source.contains(in.source)) { cur.source = cur.source + " + " + in.source; ch = true; }
        }
        return ch;
    }

    private static String col(Cursor c, int idx) {
        if (idx < 0) return "";
        try { return safe(c.getString(idx)); } catch (Exception e) { return ""; }
    }


    // ------------------------------------------------------------------
    // MannatHub temporary Android Contacts
    // केवल NOTE marker MANNATHUB_TEMP_V1 वाले raw contact को ही हटाया जाएगा.
    // बिना marker वाले सामान्य Contacts को यह routine कभी delete नहीं करता.
    // ------------------------------------------------------------------

    private static final String TEMP_NOTE = "MANNATHUB_TEMP_V1";

    /**
     * नाम/नंबर को Android Contacts में app-owned temporary contact के रूप में बनाता है.
     * यह method तभी उपयोग करें जब नाम उपयोगकर्ता ने स्वयं पुष्टि करके दिया हो.
     */
    boolean createTemporaryAndroidContact(String name, String mobile) {
        String n = safe(name);
        String m = safe(mobile);
        if (n.isEmpty() || normMobile(m).length() != 10) return false;
        if (androidx.core.content.ContextCompat.checkSelfPermission(appCtx,
                android.Manifest.permission.WRITE_CONTACTS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try {
            java.util.ArrayList<android.content.ContentProviderOperation> ops = new java.util.ArrayList<>();
            ops.add(android.content.ContentProviderOperation.newInsert(
                    android.provider.ContactsContract.RawContacts.CONTENT_URI).withValue(
                    android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(
                    android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
            ops.add(android.content.ContentProviderOperation.newInsert(
                    android.provider.ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(android.provider.ContactsContract.Data.MIMETYPE,
                            android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, n).build());
            ops.add(android.content.ContentProviderOperation.newInsert(
                    android.provider.ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(android.provider.ContactsContract.Data.MIMETYPE,
                            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, m)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE,
                            android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build());
            ops.add(android.content.ContentProviderOperation.newInsert(
                    android.provider.ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(android.provider.ContactsContract.Data.MIMETYPE,
                            android.provider.ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.Note.NOTE, TEMP_NOTE).build());
            appCtx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
            return true;
        } catch (Exception e) { return false; }
    }

    /**
     * Marker वाले temporary raw contacts को पहले PhoneBook में upsert करता है,
     * DB में नंबर मिलने की पुष्टि के बाद ही उस raw contact को delete करता है.
     * Dot वाले नाम, multi-number raw contacts और unmarked contacts सुरक्षित रहते हैं.
     */
    int syncAndDeleteMarkedTemporaryContacts() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(appCtx,
                android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                || androidx.core.content.ContextCompat.checkSelfPermission(appCtx,
                android.Manifest.permission.WRITE_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return 0;

        java.util.HashSet<Long> rawIds = new java.util.HashSet<>();
        android.database.Cursor notes = null;
        try {
            notes = appCtx.getContentResolver().query(android.provider.ContactsContract.Data.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.Data.RAW_CONTACT_ID},
                    android.provider.ContactsContract.Data.MIMETYPE + "=? AND "
                            + android.provider.ContactsContract.CommonDataKinds.Note.NOTE + "=?",
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE, TEMP_NOTE}, null);
            while (notes != null && notes.moveToNext()) rawIds.add(notes.getLong(0));
        } catch (Exception ignored) { }
        finally { if (notes != null) notes.close(); }

        int deleted = 0;
        for (Long rawId : rawIds) {
            android.database.Cursor phones = null;
            String display = "";
            String number = "";
            int rows = 0;
            try {
                phones = appCtx.getContentResolver().query(
                        android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                                android.provider.ContactsContract.CommonDataKinds.Phone.RAW_CONTACT_ID},
                        android.provider.ContactsContract.CommonDataKinds.Phone.RAW_CONTACT_ID + "=?",
                        new String[]{String.valueOf(rawId)}, null);
                while (phones != null && phones.moveToNext()) {
                    rows++;
                    display = safe(phones.getString(0));
                    number = safe(phones.getString(1));
                }
            } catch (Exception ignored) { }
            finally { if (phones != null) phones.close(); }

            if (rows != 1 || display.isEmpty() || display.endsWith(".")
                    || normMobile(number).length() != 10) continue;

            Contact c = new Contact();
            c.name = display;
            c.mobile = number;
            c.source = "Truecaller Temporary Contact";
            upsert(c);

            boolean saved = false;
            for (Contact stored : all()) {
                if (normMobile(stored.mobile).equals(normMobile(number))
                        && safe(stored.name).equalsIgnoreCase(display)) { saved = true; break; }
            }
            if (!saved) continue;

            try {
                int n = appCtx.getContentResolver().delete(
                        android.content.ContentUris.withAppendedId(
                                android.provider.ContactsContract.RawContacts.CONTENT_URI, rawId), null, null);
                if (n > 0) deleted++;
            } catch (Exception ignored) { }
        }
        return deleted;
    }

    // ------------------------------------------------------------------
    // Firebase Sync / Backup के लिए
    // ------------------------------------------------------------------

    /** नंबर हो तो नंबर से पक्की पहचान (दो फ़ोन में एक ही कस्टमर की पहचान एक जैसी बने), वरना अलग नई पहचान */
    private static String newId(Contact c, List<Contact> list) {
        String base;
        String m = normMobile(c.mobile);
        if (!m.isEmpty()) base = "PBm" + m;
        else base = "PB_" + System.currentTimeMillis() + "_" + (list.size() + 1);
        String id = base;
        int n = 1;
        boolean clash = true;
        while (clash) {
            clash = false;
            for (Contact x : list) {
                if (id.equals(x.id)) { clash = true; id = base + "_" + (++n); break; }
            }
        }
        return id;
    }

    /** सबकी पहचान (id) पक्की करके सूची देता है; जिनकी पहचान खाली थी उन्हें नई पहचान देकर सेव भी करता है */
    List<Contact> allWithIds() {
        synchronized (LOCK) {
            List<Contact> list = all();
            java.util.HashSet<String> used = new java.util.HashSet<>();
            boolean changed = false;
            for (Contact c : list) {
                if (safe(c.id).isEmpty() || used.contains(c.id)) {
                    List<Contact> others = new ArrayList<>();
                    for (Contact x : list) if (x != c && !safe(x.id).isEmpty() && used.contains(x.id)) others.add(x);
                    c.id = newId(c, others);
                    changed = true;
                }
                used.add(c.id);
            }
            if (changed) saveAll(list);
            return list;
        }
    }

    /** दूसरे फ़ोन से आए बदलाव लगाओ. लौटाता है: जिनकी पहचान बदलकर दूसरे फ़ोन वाली हो गई (उनकी पुरानी पहचान) */
    List<String> mergeRemote(java.util.Map<String, String> up, java.util.Set<String> del) {
        synchronized (LOCK) {
            List<String> replacedIds = new ArrayList<>();
            List<Contact> list = all();
            java.util.HashSet<String> t = tombs();
            for (String id : del) {
                for (int i = 0; i < list.size(); i++) {
                    if (id.equals(list.get(i).id)) {
                        String k = tombKeyOf(list.get(i));
                        if (!k.isEmpty()) t.add(k);          // यहाँ Red Data / Jio से वापस न जुड़े
                        list.remove(i);
                        break;
                    }
                }
            }
            for (java.util.Map.Entry<String, String> e : up.entrySet()) {
                Contact n;
                try { n = Contact.fromJson(new JSONObject(e.getValue())); } catch (Exception ex) { continue; }
                n.id = e.getKey();
                int at = -1;
                for (int i = 0; i < list.size(); i++) if (n.id.equals(list.get(i).id)) { at = i; break; }
                if (at < 0 && !normMobile(n.mobile).isEmpty()) {
                    for (int i = 0; i < list.size(); i++) {
                        if (normMobile(n.mobile).equals(normMobile(list.get(i).mobile))) {
                            replacedIds.add(list.get(i).id);
                            at = i;
                            break;
                        }
                    }
                }
                if (at >= 0) list.set(at, n); else list.add(0, n);
                t.remove(tombKeyOf(n));
            }
            saveTombs(t);
            saveAll(list);
            return replacedIds;
        }
    }

    /** इस फ़ोन की सूची हटाकर क्लाउड वाली रखो (Data Sync / नया फ़ोन) */
    void replaceFromRemote(java.util.Map<String, String> all) {
        synchronized (LOCK) {
            List<Contact> list = new ArrayList<>();
            for (java.util.Map.Entry<String, String> e : all.entrySet()) {
                try {
                    Contact n = Contact.fromJson(new JSONObject(e.getValue()));
                    n.id = e.getKey();
                    list.add(n);
                } catch (Exception ignored) { }
            }
            saveAll(list);
        }
    }

    String exportJson() {
        JSONArray arr = new JSONArray();
        for (Contact c : allWithIds()) arr.put(c.toJson());
        return arr.toString();
    }

    /** बैकअप से वापस लाओ. replace=true: मौजूदा हटाकर; false: सिर्फ़ जो नहीं हैं वो जोड़ो. लौटाता है: जुड़ी संख्या */
    int importJson(String json, boolean replace) throws Exception {
        synchronized (LOCK) {
            JSONArray in = new JSONArray(json);
            List<Contact> list = replace ? new ArrayList<Contact>() : all();
            HashMap<String, Contact> byMob = new HashMap<>();
            HashMap<String, Contact> byPerson = new HashMap<>();
            for (Contact c : list) index(c, byMob, byPerson);
            int added = 0;
            for (int i = 0; i < in.length(); i++) {
                JSONObject o = in.optJSONObject(i);
                if (o == null) continue;
                Contact c = Contact.fromJson(o);
                String mob = normMobile(c.mobile);
                String nm = safe(c.name).toLowerCase(Locale.ROOT);
                if (mob.isEmpty() && nm.isEmpty()) continue;
                if (!mob.isEmpty() && byMob.containsKey(mob)) continue;
                if (mob.isEmpty() && byPerson.containsKey(nm + "|" + safe(c.village).toLowerCase(Locale.ROOT))) continue;
                if (safe(c.id).isEmpty()) c.id = newId(c, list);
                list.add(c);
                index(c, byMob, byPerson);
                added++;
            }
            saveAll(list);
            return added;
        }
    }

    /** +91 / 0 हटाकर सिर्फ़ अंक: एक ही नंबर अलग-अलग तरह से लिखा हो तो भी मेल खाए */
    static String normMobile(String s) {
        String d = digitsOnly(s);
        if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
        else if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
        return d;
    }

    static String digitsOnly(String s) {
        return s == null ? "" : s.replaceAll("[^0-9]", "");
    }

    static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
