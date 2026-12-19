package com.mannatcommunication.hub;

import android.content.Context;
import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * तीनों का एक ही बैकअप: Red Data + Jio Customers (फ़ोटो समेत) + All Devices (+ ऑफ़र फ़ोटो) एक ZIP फ़ाइल में।
 * ZIP के अंदर: info.json, red_data.json, jio_customers.json, all_devices.json, offer_photo.jpg / .png
 */
public final class FullBackup {
    private FullBackup() { }

    public static final String APP = "mannat_hub_full_backup";

    // ================= इन्क्रिप्शन (AES-256-GCM) =================
    // फ़ाइल = "MHB1" + salt(16) + iv(12) + एन्क्रिप्टेड ZIP। चाबी ऐप के अंदर बनती है, इसलिए फ़ाइल सिर्फ़ इसी ऐप में खुलती है।
    private static final byte[] MAGIC = {'M', 'H', 'B', '1'};
    private static final char[] SECRET = "Mannat|Hub|FullBackup|v1|Moonak".toCharArray();

    private static javax.crypto.SecretKey key(byte[] salt) throws Exception {
        javax.crypto.SecretKeyFactory f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        byte[] k = f.generateSecret(new javax.crypto.spec.PBEKeySpec(SECRET, salt, 20000, 256)).getEncoded();
        return new javax.crypto.spec.SecretKeySpec(k, "AES");
    }

    /** एन्क्रिप्टेड बैकअप फ़ाइल के bytes (शेयर / सेव के लिए) */
    public static byte[] buildEncrypted(Context ctx) throws Exception {
        byte[] zip = build(ctx);
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key(salt), new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] enc = c.doFinal(zip);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(MAGIC);
        out.write(salt);
        out.write(iv);
        out.write(enc);
        return out.toByteArray();
    }

    /** फ़ाइल के bytes से अंदर की फ़ाइलें: एन्क्रिप्टेड हो तो खोलकर, पुराना सादा ZIP हो तो सीधे */
    public static Map<String, byte[]> readAny(byte[] data) throws Exception {
        if (data.length > 32 && data[0] == MAGIC[0] && data[1] == MAGIC[1] && data[2] == MAGIC[2] && data[3] == MAGIC[3]) {
            byte[] salt = java.util.Arrays.copyOfRange(data, 4, 20);
            byte[] iv = java.util.Arrays.copyOfRange(data, 20, 32);
            byte[] enc = java.util.Arrays.copyOfRange(data, 32, data.length);
            byte[] zip;
            try {
                javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                c.init(javax.crypto.Cipher.DECRYPT_MODE, key(salt), new javax.crypto.spec.GCMParameterSpec(128, iv));
                zip = c.doFinal(enc);
            } catch (Exception e) {
                throw new Exception("फ़ाइल खराब है या यह Mannat का बैकअप नहीं है");
            }
            return read(zip);
        }
        return read(data);
    }

    // ================= बैकअप बनाना =================
    public static byte[] build(Context ctx) throws Exception {
        String red = ctx.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE).getString(RedDataActivity.KEY, "[]");
        int redCount = new JSONArray(red).length();

        DBHelper db = new DBHelper(ctx);
        JSONObject jio;
        try {
            jio = jioJson(db);
        } finally {
            db.close();
        }

        DeviceStore store = new DeviceStore(ctx);
        String devices = store.toJson();

        JSONObject info = new JSONObject();
        info.put("app", APP);
        info.put("version", 1);
        info.put("created", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new java.util.Date()));
        info.put("red", redCount);
        info.put("jio", jio.optInt("count"));
        info.put("devices", store.total());

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bos)) {
            put(z, "info.json", info.toString(2).getBytes(StandardCharsets.UTF_8));
            put(z, "red_data.json", red.getBytes(StandardCharsets.UTF_8));
            put(z, "jio_customers.json", jio.toString().getBytes(StandardCharsets.UTF_8));
            put(z, "all_devices.json", devices.getBytes(StandardCharsets.UTF_8));
            put(z, "phone_book.json", new PhoneBookStore(ctx).exportJson().getBytes(StandardCharsets.UTF_8));
            File offer = OfferPhoto.file(ctx);
            if (offer != null) {
                byte[] b = new byte[(int) offer.length()];
                try (FileInputStream in = new FileInputStream(offer)) {
                    int off = 0;
                    while (off < b.length) {
                        int n = in.read(b, off, b.length - off);
                        if (n < 0) break;
                        off += n;
                    }
                }
                put(z, offer.getName(), b);
            }
        }
        return bos.toByteArray();
    }

    private static void put(ZipOutputStream z, String name, byte[] data) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static String photoB64(String path) {
        if (path == null || path.isEmpty()) return "";
        try {
            File f = new File(path);
            if (!f.exists() || f.length() > 2_000_000) return "";
            byte[] data = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < data.length) {
                    int n = in.read(data, off, data.length - off);
                    if (n < 0) break;
                    off += n;
                }
            }
            return android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    /** Jio ग्राहकों का JSON (फ़ोटो समेत) - Jio के अपने बैकअप जैसा ही */
    public static JSONObject jioJson(DBHelper db) throws Exception {
        JSONArray list = new JSONArray();
        try (Cursor c = db.getAllCustomers()) {
            // cursor order: id, name, mobile, location, address, odu, idu, stb, father, start_date, reminded, photo, stages, lat, lng
            while (c.moveToNext()) {
                JSONObject item = new JSONObject();
                item.put("name", nz(c.getString(1)));
                item.put("father_name", nz(c.getString(8)));
                item.put("mobile", nz(c.getString(2)));
                item.put("location", nz(c.getString(3)));
                item.put("address", nz(c.getString(4)));
                item.put("odu_serial", nz(c.getString(5)));
                item.put("idu_serial", nz(c.getString(6)));
                item.put("stb_serial", nz(c.getString(7)));
                item.put("start_date", nz(c.getString(9)));
                item.put("reminded", nz(c.getString(10)));
                item.put("stages", nz(c.getString(12)));
                item.put("lat", nz(c.getString(13)));
                item.put("lng", nz(c.getString(14)));
                item.put("photo", photoB64(c.getString(11)));
                list.put(item);
            }
        }
        JSONObject root = new JSONObject();
        root.put("app", "airfiber_customers");
        root.put("version", 2);
        root.put("created", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new java.util.Date()));
        root.put("count", list.length());
        root.put("customers", list);
        return root;
    }

    // ================= फ़ाइल की जाँच =================
    /** ZIP के अंदर की फ़ाइलें; यह हमारा पूरा बैकअप न हो तो Exception */
    public static Map<String, byte[]> read(byte[] zip) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                files.put(e.getName(), b.toByteArray());
            }
        } catch (Exception ex) {
            throw new Exception("यह ZIP फ़ाइल पढ़ी नहीं जा सकी");
        }
        byte[] info = files.get("info.json");
        if (info == null || !APP.equals(new JSONObject(new String(info, StandardCharsets.UTF_8)).optString("app"))) {
            throw new Exception("यह Mannat का पूरा बैकअप नहीं है");
        }
        return files;
    }

    public static String describe(Map<String, byte[]> files) {
        try {
            JSONObject i = new JSONObject(new String(files.get("info.json"), StandardCharsets.UTF_8));
            return "Red Data: " + i.optInt("red") + " ग्राहक\nJio: " + i.optInt("jio") + " ग्राहक\nAll Devices: "
                    + i.optInt("devices") + " सीरियल नंबर\nबनाया गया: " + i.optString("created");
        } catch (Exception e) {
            return "";
        }
    }

    // ================= वापस लाना =================
    /**
     * replace = true: फ़ोन का मौजूदा डेटा मिटाकर बैकअप वाला (नए फ़ोन के लिए)।
     * replace = false: मौजूदा रहने दो, बैकअप से सिर्फ़ जो नहीं हैं वो जोड़ो।
     */
    public static String restore(Context ctx, Map<String, byte[]> files, boolean replace) throws Exception {
        StringBuilder out = new StringBuilder();

        // ---- Red Data ----
        byte[] red = files.get("red_data.json");
        if (red != null) {
            JSONArray in = new JSONArray(new String(red, StandardCharsets.UTF_8));
            android.content.SharedPreferences sp = ctx.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE);
            if (replace) {
                sp.edit().putString(RedDataActivity.KEY, in.toString()).apply();
                out.append("Red Data: ").append(in.length()).append(" ग्राहक\n");
            } else {
                JSONArray cur = new JSONArray(sp.getString(RedDataActivity.KEY, "[]"));
                HashSet<String> seen = new HashSet<>();
                for (int i = 0; i < cur.length(); i++) seen.add(redKey(cur.getJSONObject(i)));
                int added = 0;
                for (int i = 0; i < in.length(); i++) {
                    JSONObject o = in.getJSONObject(i);
                    if (seen.add(redKey(o))) { cur.put(o); added++; }
                }
                sp.edit().putString(RedDataActivity.KEY, cur.toString()).apply();
                out.append("Red Data: ").append(added).append(" नए जुड़े\n");
            }
        }

        // ---- Jio ----
        byte[] jio = files.get("jio_customers.json");
        if (jio != null) {
            List<String[]> rows = DataFiles.parseAny(jio);
            DBHelper db = new DBHelper(ctx);
            try {
                if (replace) {
                    List<Long> ids = new ArrayList<>();
                    try (Cursor c = db.getAllCustomers()) {
                        while (c.moveToNext()) ids.add(c.getLong(0));
                    }
                    for (long id : ids) db.deleteCustomer(id);
                }
                int[] r = db.importCustomers(rows);
                out.append("Jio: ").append(r[0]).append(" ग्राहक जुड़े\n");
            } finally {
                db.close();
            }
        }

        // ---- All Devices ----
        byte[] dev = files.get("all_devices.json");
        if (dev != null) {
            DeviceStore store = new DeviceStore(ctx);
            Map<String, List<String>> parsed = store.parseBackup(new String(dev, StandardCharsets.UTF_8));
            if (parsed != null) {
                if (replace) {
                    store.replaceAll(parsed);
                } else {
                    Map<String, List<String>> merged = new LinkedHashMap<>();
                    for (String t : DeviceStore.Companion.getTYPES()) {
                        List<String> list = new ArrayList<>(store.list(t));
                        HashSet<String> have = new HashSet<>(list);
                        for (String v : parsed.get(t)) {
                            if (!v.isEmpty() && have.add(v)) list.add(v);
                        }
                        merged.put(t, list);
                    }
                    store.replaceAll(merged);
                }
                out.append("All Devices: ").append(store.total()).append(" सीरियल नंबर\n");
            }
        }

        // ---- Phone Book ----
        byte[] pb = files.get("phone_book.json");
        if (pb != null) {
            int n = new PhoneBookStore(ctx).importJson(new String(pb, StandardCharsets.UTF_8), replace);
            out.append("Phone Book: ").append(n).append(replace ? " कस्टमर\n" : " नए जुड़े\n");
        }

        // ---- ऑफ़र फ़ोटो ----
        for (String ext : new String[]{"jpg", "png"}) {
            byte[] p = files.get("offer_photo." + ext);
            if (p != null && (replace || !OfferPhoto.has(ctx))) {
                OfferPhoto.saveBytes(ctx, p, ext);
                out.append("ऑफ़र फ़ोटो\n");
            }
        }
        return out.toString().trim();
    }

    private static String redKey(JSONObject o) {
        String id = o.optString("id").trim();
        if (!id.isEmpty()) return "id:" + id;
        return "nm:" + o.optString("mobile").trim() + "|" + o.optString("name").trim().toLowerCase(Locale.ROOT);
    }
}
