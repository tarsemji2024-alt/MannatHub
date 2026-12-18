package com.mannatcommunication.hub;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DBHelper extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "customers.db";
    private static final int DATABASE_VERSION = 9;

    private final Context appContext;

    public DBHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
        appContext = context.getApplicationContext();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE customers (" +
                "_id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "father_name TEXT, " +
                "mobile TEXT, " +
                "location TEXT, " +
                "address TEXT, " +
                "odu_serial TEXT, " +
                "idu_serial TEXT, " +
                "stb_serial TEXT, " +
                "start_date TEXT, " +
                "reminded TEXT, " +
                "photo_path TEXT, " +
                "stages TEXT, " +
                "lat TEXT, " +
                "lng TEXT, " +
                "uid TEXT, " +
                "plan_months INTEGER DEFAULT 4)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE customers ADD COLUMN father_name TEXT");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE customers ADD COLUMN start_date TEXT");
            db.execSQL("ALTER TABLE customers ADD COLUMN reminded TEXT");
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE customers ADD COLUMN photo_path TEXT");
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE customers ADD COLUMN stages TEXT");   // भेजे जा चुके मैसेज: 1,2,3,P4
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE customers ADD COLUMN lat TEXT");      // नक्शे पर कस्टमर की जगह
            db.execSQL("ALTER TABLE customers ADD COLUMN lng TEXT");
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE customers ADD COLUMN uid TEXT");       // सब फ़ोन में एक ही ग्राहक की पहचान (Sync)
        }
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE customers ADD COLUMN plan_months INTEGER DEFAULT 4"); // रिचार्ज प्लान अवधि (1-12 महीने)
        }
        if (oldVersion < 9) {
            // अब तक सबका प्लान 4 महीने माना जाता था; बटन से कोई महीना चुना ही नहीं गया था
            db.execSQL("UPDATE customers SET plan_months = 4");
        }
    }

    public long addCustomer(String name, String fatherName, String mobile, String location,
                            String address, String oduSerial, String iduSerial,
                            String stbSerial) {
        ContentValues values = valuesFor(name, fatherName, mobile, location, address,
                oduSerial, iduSerial, stbSerial);
        return getWritableDatabase().insert("customers", null, values);
    }

    public int updateCustomer(long id, String name, String fatherName, String mobile,
                              String location, String address, String oduSerial,
                              String iduSerial, String stbSerial) {
        ContentValues values = valuesFor(name, fatherName, mobile, location, address,
                oduSerial, iduSerial, stbSerial);
        return getWritableDatabase().update(
                "customers", values, "_id=?", new String[]{String.valueOf(id)});
    }

    public int deleteCustomer(long id) {
        return getWritableDatabase().delete(
                "customers", "_id=?", new String[]{String.valueOf(id)});
    }

    /**
     * Looks for other customers that already use the same mobile number or
     * serial numbers. Empty values are ignored. Returns a readable message,
     * or null when nothing matches. Pass excludeId = -1 for a new customer.
     */
    public String findDuplicates(long excludeId, String mobile, String oduSerial,
                                 String iduSerial, String stbSerial) {
        String[] columns = {"mobile", "odu_serial", "idu_serial", "stb_serial"};
        String[] labels = {"Mobile number", "ODU serial", "IDU serial", "STB serial"};
        String[] values = {mobile, oduSerial, iduSerial, stbSerial};
        StringBuilder message = new StringBuilder();
        SQLiteDatabase db = getReadableDatabase();
        for (int i = 0; i < columns.length; i++) {
            String value = values[i] == null ? "" : values[i].trim();
            if (value.isEmpty()) continue;
            try (Cursor cursor = db.query("customers", new String[]{"name"},
                    columns[i] + "=? COLLATE NOCASE AND _id!=?",
                    new String[]{value, String.valueOf(excludeId)},
                    null, null, "_id ASC", "1")) {
                if (cursor.moveToFirst()) {
                    if (message.length() > 0) message.append("\n");
                    message.append(labels[i]).append(" is already saved for ")
                            .append(cursor.getString(0));
                }
            }
        }
        return message.length() == 0 ? null : message.toString();
    }

    /**
     * Inserts many customers in one transaction. Each row is
     * {name, father name, mobile, location, address, odu, idu, stb}. Rows without a name,
     * and rows identical to an already saved customer, are skipped.
     * Returns {imported, skipped}.
     */
    public int[] importCustomers(java.util.List<String[]> rows) {
        int imported = 0;
        int skipped = 0;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String[] r : rows) {
                String photo = r.length > 13 ? r[13] : "";
                if (r[0].isEmpty()) {
                    skipped++;
                    continue;
                }
                long existing = findCustomerId(db, java.util.Arrays.copyOf(r, 8));
                if (existing >= 0) {                      // कस्टमर पहले से है: फ़ोटो न हो तो सिर्फ़ फ़ोटो जोड़ दो
                    restorePhoto(db, existing, photo, false);
                    skipped++;
                    continue;
                }
                long id = db.insert("customers", null, valuesFor(
                        r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7]));
                if (id == -1) {
                    skipped++;
                } else {
                    imported++;
                    if (r.length > 9) {
                        ContentValues extra = new ContentValues();
                        extra.put("start_date", r[8]);
                        extra.put("reminded", r[9]);
                        if (r.length > 10) extra.put("stages", r[10]);
                        if (r.length > 12) { extra.put("lat", r[11]); extra.put("lng", r[12]); }
                        if (r.length > 14) {
                            try {
                                int pm = Integer.parseInt(r[14].trim());
                                if (pm >= 1 && pm <= 12) extra.put("plan_months", pm);
                            } catch (Exception ignored) { }
                        }
                        db.update("customers", extra, "_id=?", new String[]{String.valueOf(id)});
                    }
                    restorePhoto(db, id, photo, true);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return new int[]{imported, skipped};
    }

    /** बैकअप में आई फ़ोटो (base64 JPEG) को ऐप की photos फ़ोल्डर में रखकर कस्टमर से जोड़ता है */
    private void restorePhoto(SQLiteDatabase db, long id, String base64, boolean force) {
        if (base64 == null || base64.isEmpty()) return;
        try {
            if (!force) {
                try (Cursor c = db.query("customers", new String[]{"photo_path"}, "_id=?",
                        new String[]{String.valueOf(id)}, null, null, null)) {
                    if (c.moveToFirst()) {
                        String p = c.getString(0);
                        if (p != null && !p.isEmpty() && new java.io.File(p).exists()) return;
                    }
                }
            }
            byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
            java.io.File dir = new java.io.File(appContext.getFilesDir(), "photos");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "customer_" + id + ".jpg");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                o.write(bytes);
            }
            ContentValues v = new ContentValues();
            v.put("photo_path", f.getAbsolutePath());
            db.update("customers", v, "_id=?", new String[]{String.valueOf(id)});
        } catch (Exception ignored) { }
    }

    private long findCustomerId(SQLiteDatabase db, String[] r) {
        try (Cursor cursor = db.query("customers", new String[]{"_id"},
                "name=? COLLATE NOCASE AND COALESCE(father_name,'')=? COLLATE NOCASE"
                        + " AND mobile=? COLLATE NOCASE AND location=? COLLATE NOCASE"
                        + " AND address=? COLLATE NOCASE AND odu_serial=? COLLATE NOCASE"
                        + " AND idu_serial=? COLLATE NOCASE AND stb_serial=? COLLATE NOCASE",
                r, null, null, null, "1")) {
            return cursor.moveToFirst() ? cursor.getLong(0) : -1;
        }
    }

    private boolean customerExists(SQLiteDatabase db, String[] r) {
        try (Cursor cursor = db.query("customers", new String[]{"_id"},
                "name=? COLLATE NOCASE AND COALESCE(father_name,'')=? COLLATE NOCASE"
                        + " AND mobile=? COLLATE NOCASE AND location=? COLLATE NOCASE"
                        + " AND address=? COLLATE NOCASE AND odu_serial=? COLLATE NOCASE"
                        + " AND idu_serial=? COLLATE NOCASE AND stb_serial=? COLLATE NOCASE",
                r, null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    private ContentValues valuesFor(String name, String fatherName, String mobile,
                                    String location, String address, String oduSerial,
                                    String iduSerial, String stbSerial) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        values.put("father_name", fatherName);
        values.put("mobile", mobile);
        values.put("location", location);
        values.put("address", address);
        values.put("odu_serial", oduSerial);
        values.put("idu_serial", iduSerial);
        values.put("stb_serial", stbSerial);
        return values;
    }

    /**
     * All non-empty serials saved in one column (odu_serial, idu_serial or
     * stb_serial), upper-cased. Used to recognise what kind of device a newly
     * scanned RSN is.
     */
    public List<String> getSerials(String column) {
        List<String> out = new ArrayList<>();
        if (!column.equals("odu_serial") && !column.equals("idu_serial")
                && !column.equals("stb_serial")) {
            return out;
        }
        try (Cursor cursor = getReadableDatabase().query("customers", new String[]{column},
                column + " IS NOT NULL AND " + column + "!=''", null, null, null, null)) {
            while (cursor.moveToNext()) {
                String value = cursor.getString(0);
                if (value != null && !value.trim().isEmpty()) {
                    out.add(value.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        return out;
    }

    /** रिचार्ज प्लान की अवधि (1 से 12 महीने) सेव करता है */
    public void setPlanMonths(long id, int months) {
        int safe = Math.max(1, Math.min(12, months));
        if (safe != getPlanMonths(id)) clearSentMarks(id);
        ContentValues v = new ContentValues();
        v.put("plan_months", safe);
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    public int getPlanMonths(long id) {
        try (Cursor c = getReadableDatabase().query("customers", new String[]{"plan_months"},
                "_id=?", new String[]{String.valueOf(id)}, null, null, null)) {
            if (c.moveToFirst() && !c.isNull(0)) {
                int v = c.getInt(0);
                if (v >= 1 && v <= 12) return v;
            }
        }
        return Reminder.TARGET_MONTHS;
    }

    /** कनेक्शन लगने की तारीख (DD-MM-YYYY) सेव करता है; खाली = तारीख नहीं */
    public void setStartDate(long id, String date) {
        String next = date == null ? "" : date;
        try (Cursor c = getReadableDatabase().query("customers", new String[]{"start_date"},
                "_id=?", new String[]{String.valueOf(id)}, null, null, null)) {
            if (c.moveToFirst() && c.getString(0) != null && !c.getString(0).isEmpty()
                    && !c.getString(0).equals(next)) clearSentMarks(id);
        }
        ContentValues v = new ContentValues();
        v.put("start_date", date == null ? "" : date);
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    /** नया रिचार्ज: रिमाइंडर दोबारा चालू हों ("WhatsApp पर नहीं" वाला निशान रहने दो) */
    private void clearSentMarks(long id) {
        ContentValues v = new ContentValues();
        v.put("stages", "");
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
        v = new ContentValues();
        v.put("reminded", "");
        getWritableDatabase().update("customers", v, "_id=? AND IFNULL(reminded,'')<>'NO-WA'",
                new String[]{String.valueOf(id)});
    }

    /** WhatsApp मैसेज भेजने के बाद आज की तारीख दर्ज करता है */
    public void markReminded(long id) {
        ContentValues v = new ContentValues();
        v.put("reminded", new java.text.SimpleDateFormat("dd-MM-yyyy", Locale.US)
                .format(new java.util.Date()));
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    /** किसी स्टेज ("1", "2", "3", "P4") का मैसेज भेजा जा चुका: याद रखो ताकि दोबारा न जाए */
    public void markStageSent(long id, String stage) {
        SQLiteDatabase db = getWritableDatabase();
        String cur = "";
        try (Cursor c = db.query("customers", new String[]{"stages"}, "_id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            if (c.moveToFirst() && c.getString(0) != null) cur = c.getString(0);
        }
        if (("," + cur + ",").contains("," + stage + ",")) return;
        ContentValues v = new ContentValues();
        v.put("stages", cur.isEmpty() ? stage : cur + "," + stage);
        db.update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    /** नंबर WhatsApp पर नहीं है: "NO-WA" दर्ज करो ताकि यह कस्टमर अगली बार कतार में न आए */
    public void markNotOnWhatsApp(long id) {
        ContentValues v = new ContentValues();
        v.put("reminded", "NO-WA");
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    /** नक्शे पर चुनी हुई जगह (खाली = जगह नहीं) */
    public void setLatLng(long id, String lat, String lng) {
        ContentValues v = new ContentValues();
        v.put("lat", lat == null ? "" : lat);
        v.put("lng", lng == null ? "" : lng);
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    /** कस्टमर की फ़ोटो (छोटी साइज़ JPEG) की फ़ाइल-जगह सेव करता है */
    public void setPhotoPath(long id, String path) {
        ContentValues v = new ContentValues();
        v.put("photo_path", path == null ? "" : path);
        getWritableDatabase().update("customers", v, "_id=?", new String[]{String.valueOf(id)});
    }

    public Cursor getAllCustomers() {
        return getReadableDatabase().query(
                "customers",
                new String[]{"_id", "name", "mobile", "location", "address",
                        "odu_serial", "idu_serial", "stb_serial", "father_name",
                        "start_date", "reminded", "photo_path", "stages", "lat", "lng"},
                null, null, null, null,
                "name COLLATE NOCASE ASC, _id ASC");
    }

    public Cursor getCustomer(long id) {
        return getReadableDatabase().query(
                "customers",
                new String[]{"_id", "name", "mobile", "location", "address",
                        "odu_serial", "idu_serial", "stb_serial", "father_name",
                        "start_date", "reminded", "photo_path", "stages", "lat", "lng"},
                "_id=?", new String[]{String.valueOf(id)}, null, null, null);
    }
}
