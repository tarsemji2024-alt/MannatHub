package com.mannatcommunication.hub;

import android.annotation.SuppressLint;
import androidx.core.content.FileProvider;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.app.Dialog;
import android.view.Window;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Xml;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import org.xmlpull.v1.XmlPullParser;
import java.util.zip.ZipFile;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class RedDataActivity extends Activity {

    static class Customer {
        String id = "", name = "", village = "", mobile = "", rsn = "", type = "", status = "", stb = "", father = "", near = "", waSent = "", odu = "", nos = "", devBy = "", notes = "";
        int calls = 0, callOk = 0, waCount = 0;
        // हर डिवाइस का अलग Returned / Done निशान (पुराने कस्टमर में ये खाली हैं: तब status "Done" = तीनों Done)
        boolean dIdu = false, dStb = false, dOdu = false;
        String uid = "u" + java.util.UUID.randomUUID();        // सब फ़ोन में इस ग्राहक की एक जैसी पहचान (Sync)
        boolean isDone() { return status.toLowerCase(Locale.ROOT).trim().startsWith("done"); }
        boolean isPending() { return status.toLowerCase(Locale.ROOT).trim().startsWith("pending"); }
        private String kind() {
            String k = kindOf(rsn);
            return k.isEmpty() ? kindOfType(type) : k;
        }
        boolean hasIdu() { return kind().equals("IDU"); }
        boolean hasStb() { return kind().equals("STB") || (kind().equals("IDU") && !stb.trim().isEmpty()); }
        boolean hasOdu() { return kind().equals("ODU") || kind().equals("C6") || !odu.trim().isEmpty(); }
        // पुराना रिकॉर्ड: status Done है और निशान कभी सेव नहीं हुए -> हर डिवाइस Done माना जाएगा
        boolean retIdu() { return dIdu || isDone(); }
        boolean retStb() { return dStb || isDone(); }
        boolean retOdu() { return dOdu || isDone(); }
        // Done = green, Pending = red-pink, Yes = orange, Call Not Picked = yellow, Not Returning = red
        int statusColor() {
            String l = status.toLowerCase(Locale.ROOT).trim();
            if (l.isEmpty()) return 0;
            if (l.contains("not pick")) return 0xFFFFD600;                                   // yellow
            if (l.startsWith("done")) return 0xFF2ECC71;                                     // green
            if (l.startsWith("pending")) return 0xFF3B82F6;                                  // blue (WO Pending)
            if (l.equals("yes") || l.equals("y") || l.equals("ok")) return 0xFFFF9800;      // orange
            if (l.startsWith("not") || l.equals("no") || l.contains("switch")) return 0xFFFF4D4D; // red
            return 0;
        }
        // "Send all": सब कस्टमर को मैसेज जाए, सिवाय उनके जो Done / Not Returning हैं
        boolean needsWhatsApp() {
            String l = status == null ? "" : status.toLowerCase(Locale.ROOT).trim();
            if (isDone()) return false;
            if (l.startsWith("not") || l.equals("no") || l.contains("switch") || l.contains("not return")) {
                return false;
            }
            return true;
        }

        String all() {
            return (id + " " + name + " " + village + " " + mobile + " " + rsn + " " + type + " " + status + " " + stb + " " + father + " " + near)
                    .toLowerCase(Locale.ROOT);
        }
    }

    static final String PREFS = "customer_list", KEY = "data";
    static final int REQ_CALL = 101;
    static final int REQ_OFFER_PHOTO = 404;
    private android.widget.ImageView rdOfferThumb;
    private TextView rdOfferStatus;

    ArrayList<Customer> all = new ArrayList<>();
    ArrayList<Customer> shown = new ArrayList<>();
    String pendingNumber = null;
    Adapter adapter;
    SwipeListView list;
    TextView sendAll;
    EditText search;
    SearchBoxGestures searchGestures;
    TextView count;

    // ---------- दूसरे फ़ोन का बदलाव आने पर सूची ताज़ा (Sync) ----------
    private String editingUid = null;                     // जिस ग्राहक का Edit खुला है उसका uid
    private final Runnable syncReload = this::reloadKeepEditing;

    void reloadKeepEditing() {
        ArrayList<Customer> old = new ArrayList<>(all);
        loadData();
        cleanOldDuplicatesOnce();
        if (editingUid != null) {                          // Edit खुला हो तो उस ग्राहक का मौजूदा (बदलता हुआ) रूप ही रहने दो
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).uid.equals(editingUid)) {
                    for (Customer o : old) if (o.uid.equals(editingUid)) { all.set(i, o); break; }
                    break;
                }
            }
        }
        fixTypes();
        applyFilter();
    }

    @Override
    protected void onDestroy() {
        SyncManager.get(this).removeUiListener(syncReload);
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SyncManager.get(this).addUiListener(syncReload);
        setContentView(R.layout.rd_activity_main);
        DiagnosticsShortcut.attach(this);
        search = findViewById(R.id.search);
        buildVillageBar();
        searchGestures = SearchBoxGestures.attach(search);      // एक टैप = लिखो (कीबोर्ड)
        count = findViewById(R.id.count);
        sendAll = findViewById(R.id.tvSendAll);
        sendAll.setOnClickListener(v -> startQueue());
        findViewById(R.id.tvEditMsg).setVisibility(View.GONE);   // अब सिर्फ़ कार्ड जाता है
        list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.emptyView));
        list.setOnDeleteListener(pos -> {
            if (pos >= 0 && pos < shown.size()) deleteCustomer(shown.get(pos));
        });
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (list.closeOpenRow()) return;
            showEdit(shown.get(pos), false);
        });

        loadData();
        fixTypes();
        // पिछली बार का गाँव और क्रम (Most customers / Fewest / A-Z) याद रखा हुआ
        villageSort = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("village_sort", 2);  // डिफ़ॉल्ट अब A-Z
        villageFilter = getSharedPreferences(PREFS, MODE_PRIVATE).getString("village_filter", "");
        if (!villageFilter.isEmpty()) {
            boolean exists = false;
            for (Customer c : all) if (vKey(c.village).equals(villageFilter)) { exists = true; break; }
            if (!exists) villageFilter = "";
        }
        applyFilter();

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) { applyFilter(); }
            public void afterTextChanged(Editable s) {}
        });
        attachProfileMenu();
    }


    // ---------- सूची को 2 बार नीचे खींचो (swipe down) = स्कैनर ----------
    // (कस्टमर का कार्ड खुलने के बाद उसके अंदर नीचे खींचने से नया कस्टमर वाला हिस्सा पहले जैसा ही है)
    private boolean swipeStartOk = false;
    private final DoubleSwipe doubleSwipe = new DoubleSwipe(() -> { list.closeOpenRow(); scanSerial(); });

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            int[] loc = new int[2];
            search.getLocationOnScreen(loc);
            swipeStartOk = ev.getRawY() > loc[1];                 // सिर्फ़ सर्च बॉक्स और सूची वाले हिस्से से
        }
        boolean atTop = list.getVisibility() != View.VISIBLE || !list.canScrollVertically(-1);
        if (!list.isSwipingRow()) doubleSwipe.onTouch(ev, swipeStartOk, atTop, dpx(110));
        return super.dispatchTouchEvent(ev);
    }

    // ---------- Save / Load ----------
    void loadData() {
        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = sp.getString(KEY, null);
        all.clear();
        boolean uidAssigned = false;
        java.util.HashSet<String> usedUid = new java.util.HashSet<>();
        try {
            if (json != null) {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Customer c = new Customer();
                    c.id = o.optString("id"); c.name = o.optString("name");
                    c.village = o.optString("village"); c.mobile = o.optString("mobile");
                    c.rsn = o.optString("rsn"); c.type = o.optString("type");
                    c.status = o.optString("status"); c.stb = o.optString("stb"); c.father = o.optString("father"); c.near = o.optString("near"); c.waSent = o.optString("wasent"); c.odu = o.optString("odu"); c.nos = o.optString("nos"); c.devBy = o.optString("devby"); c.calls = o.optInt("calls"); c.callOk = o.optInt("callok"); c.waCount = o.optInt("wacount");
                    c.notes = o.optString("notes");
                    c.dIdu = o.optBoolean("didu"); c.dStb = o.optBoolean("dstb"); c.dOdu = o.optBoolean("dodu");
                    String su = o.optString("uid");
                    if (!su.isEmpty()) {
                        c.uid = su;
                    } else {                                   // पुराना रिकॉर्ड: WO से पक्की पहचान, नहीं तो नई
                        String w = c.id.trim();
                        if (!w.isEmpty() && !usedUid.contains("w" + w)) c.uid = "w" + w;
                        uidAssigned = true;
                    }
                    usedUid.add(c.uid);
                    all.add(c);
                }
            }
        } catch (Exception e) { }
        if (uidAssigned) {
            try { sp.edit().putString(KEY, toJson().toString()).apply(); } catch (Exception e) { }
        }
    }

    JSONArray toJson() throws Exception {
        JSONArray arr = new JSONArray();
        for (Customer c : all) {
            JSONObject o = new JSONObject();
            o.put("id", c.id); o.put("name", c.name); o.put("village", c.village);
            o.put("mobile", c.mobile); o.put("rsn", c.rsn); o.put("type", c.type);
            o.put("status", c.status); o.put("stb", c.stb); o.put("father", c.father); o.put("near", c.near); o.put("wasent", c.waSent); o.put("odu", c.odu); o.put("nos", c.nos); if (!c.devBy.isEmpty()) o.put("devby", c.devBy); o.put("calls", c.calls); o.put("callok", c.callOk); o.put("wacount", c.waCount);
            o.put("notes", c.notes);
            o.put("uid", c.uid);
            if (c.dIdu) o.put("didu", true);
            if (c.dStb) o.put("dstb", true);
            if (c.dOdu) o.put("dodu", true);
            arr.put(o);
        }
        return arr;
    }

    void saveData() {
        try {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, toJson().toString()).apply();
        } catch (Exception e) { }
        scheduleLinkedWrite();                       // जुड़ी हुई फ़ाइल में भी वही बदलाव सेव
    }

    // ---------- Smart detection ----------
    static String title(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char ch : s.trim().toCharArray()) {
            sb.append(up ? Character.toUpperCase(ch) : Character.toLowerCase(ch));
            up = (ch == ' ' || ch == '/' || ch == '.' || ch == '-');
        }
        return sb.toString();
    }

    static int lev(String a, String b) {
        int[] p = new int[b.length() + 1], q = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            q[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                q[j] = Math.min(Math.min(q[j - 1] + 1, p[j] + 1), p[j - 1] + cost);
            }
            int[] t = p; p = q; q = t;
        }
        return p[b.length()];
    }

    String canonVillage(String t, List<Customer> known) {
        String l = t.trim().toLowerCase(Locale.ROOT);
        if (l.length() < 3) return null;
        for (Customer c : known) {
            if (!c.village.isEmpty() && c.village.toLowerCase(Locale.ROOT).equals(l)) return title(c.village);
        }
        if (l.length() < 6) return null;
        int lim = l.length() >= 9 ? 2 : 1;
        for (Customer c : known) {
            String v = c.village.toLowerCase(Locale.ROOT);
            if (!v.isEmpty() && Math.abs(v.length() - l.length()) <= lim && lev(v, l) <= lim) return title(c.village);
        }
        return null;
    }

    static String[] splitLine(String line) {
        String[] f = line.split("\t");
        if (f.length < 3) f = line.trim().split("\\s*[,;|]\\s*");
        if (f.length < 3) f = line.trim().split("\\s{2,}");
        if (f.length < 3) f = line.trim().split("\\s+");
        return f;
    }

    static String join(String[] w, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) { if (sb.length() > 0) sb.append(' '); sb.append(w[i]); }
        return sb.toString();
    }

    Customer smartParse(String line, List<Customer> known) {
        String[] toks = splitLine(line);
        boolean delim = line.contains("\t") || line.contains(",") || line.contains("|") || line.trim().split("\\s{2,}").length >= 3;
        Customer c = new Customer();
        ArrayList<String> tens = new ArrayList<>();
        ArrayList<String> texts = new ArrayList<>();
        for (String t : toks) {
            String s = t.trim();
            if (s.isEmpty()) continue;
            String d = s.replaceAll("[\\s\\-]", "");
            if (d.startsWith("+91")) d = d.substring(3);
            else if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
            else if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
            if (d.matches("\\d{10}")) tens.add(d);
            else if (d.matches("7\\d{8}")) c.id = d;
            else if (d.matches("(?i)R[A-Z0-9]{9,}") && d.matches(".*\\d.*")) c.rsn = d.toUpperCase(Locale.ROOT);
            else if (d.matches("(?i)ODU|IDU|STB|C6")) c.type = d.toUpperCase(Locale.ROOT);
            else if (d.matches("(?i)yes|not|no|y|n")) c.status = d.toLowerCase(Locale.ROOT).startsWith("y") ? "Yes" : "Not Returning";
            else if (d.matches("\\d+")) { /* skip stray numbers */ }
            else texts.add(s);
        }
        if (tens.size() >= 2) {
            String a = tens.get(0), b = tens.get(1);
            if (!a.startsWith("7") && b.startsWith("7")) { c.mobile = a; c.id = b; }
            else { c.id = a; c.mobile = b; }
        } else if (tens.size() == 1) {
            String a = tens.get(0);
            if (c.id.isEmpty() && a.matches("(71|709)\\d{7,8}")) c.id = a;
            else c.mobile = a;
        }
        ArrayList<String> nameParts = new ArrayList<>();
        String village = "";
        for (String t : texts) {
            String cv = canonVillage(t, known);
            if (cv != null && village.isEmpty()) { village = cv; continue; }
            String[] w = t.split("\\s+");
            if (w.length > 1 && village.isEmpty()) {
                String last = canonVillage(w[w.length - 1], known);
                if (last != null) { village = last; t = join(w, 0, w.length - 1); }
                else {
                    String first = canonVillage(w[0], known);
                    if (first != null) { village = first; t = join(w, 1, w.length); }
                }
            }
            nameParts.add(t);
        }
        if (village.isEmpty()) {
            if (delim && nameParts.size() >= 2) village = title(nameParts.remove(nameParts.size() - 1));
            else if (!delim && nameParts.size() >= 3) village = title(nameParts.remove(nameParts.size() - 1));
        }
        StringBuilder nm = new StringBuilder();
        for (String p : nameParts) { if (nm.length() > 0) nm.append(' '); nm.append(p); }
        c.name = title(nm.toString());
        c.village = village;
        if (c.name.isEmpty() && c.mobile.isEmpty() && c.id.isEmpty() && c.rsn.isEmpty()) return null;
        return c;
    }

    boolean isDup(Customer n) {
        for (Customer c : all) {
            if (!n.id.isEmpty() && n.id.equals(c.id)) return true;
            if (!n.rsn.isEmpty() && n.rsn.equals(c.rsn)) return true;
        }
        return false;
    }

    // ---------- Excel import ----------
    static final int REQ_FILE = 202;
    ArrayList<Customer> pendingRows = new ArrayList<>();
    boolean pendingOwn = false;               // इसी ऐप की Export की हुई फ़ाइल है
    volatile boolean lastParsedOwn = false;

    interface RowSink { boolean row(ArrayList<String> cells) throws Exception; }

    void pickExcel() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/json",
                "text/plain", "application/octet-stream"});
        startActivityForResult(i, REQ_FILE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OFFER_PHOTO) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try {
                    OfferPhoto.screen = "red";
                    OfferPhoto.saveFrom(this, data.getData());
                    refreshRdOfferPhoto();
                    Toast.makeText(this, "फ़ोटो सेव हो गई ✅", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "फ़ोटो सेव नहीं हुई: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (req == REQ_SAVE) {
            if (res == RESULT_OK && data != null && data.getData() != null && pendingExport != null) {
                try {
                    OutputStream o = getContentResolver().openOutputStream(data.getData());
                    o.write(pendingExport);
                    o.close();
                    Toast.makeText(this, "Saved ✅", Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            pendingExport = null;
            return;
        }
        if (req == REQ_FILE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            pendingUri = null;
            try {                                    // इस फ़ाइल को हमेशा के लिए पढ़ने+लिखने की इजाज़त
                getContentResolver().takePersistableUriPermission(u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                pendingUri = u;
            } catch (Exception e) {
                Toast.makeText(this, "This location cannot be kept linked for auto-saving. Pick the file from Files / Downloads / Documents.", Toast.LENGTH_LONG).show();
            }
            readExcel(u);
        }
    }

    void readExcel(final Uri uri) {
        Toast.makeText(this, "Reading Excel file…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                File tmp = new File(getCacheDir(), "import.xlsx");
                InputStream in = getContentResolver().openInputStream(uri);
                FileOutputStream out = new FileOutputStream(tmp);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.close();
                in.close();
                final ArrayList<Customer> rows = isJsonFile(tmp) ? parseJsonBackup(tmp) : parseExcel(tmp);
                tmp.delete();
                runOnUiThread(() -> askImport(rows));
            } catch (final Exception e) {
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("Could not read file")
                        .setMessage("Only a Backup (.json) or an Excel (.xlsx) file can be imported. For an old .xls file, open it in Excel and use Save As .xlsx.\n\n" + e)
                        .setPositiveButton("OK", null).show());
            }
        }).start();
    }

    void askImport(ArrayList<Customer> rows) {
        if (rows.isEmpty()) {
            Toast.makeText(this, "No customers found in the file", Toast.LENGTH_LONG).show();
            return;
        }
        pendingRows = rows;
        pendingOwn = lastParsedOwn;
        new AlertDialog.Builder(this)
                .setTitle(rows.size() + " customers found in file")
                .setMessage(pendingOwn
                        ? "This file was exported from this app. All columns (status, father, near by...) are read exactly as saved.\n\n\"Replace all\" gives back the same list as in the file."
                        : "Name, village, mobile, work order and RSN were detected automatically.")
                .setPositiveButton("Add to list", (d, w) -> applyImport(false))
                .setNeutralButton("Replace all", (d, w) -> applyImport(true))
                .setNegativeButton("Cancel", (d, w) -> pendingUri = null)
                .show();
    }

    private static String normMob(String m) {
        if (m == null) return "";
        String d = m.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private static boolean sameTriple(Customer a, Customer b) {
        String n1 = a.name == null ? "" : a.name.trim();
        String n2 = b.name == null ? "" : b.name.trim();
        String m1 = normMob(a.mobile), m2 = normMob(b.mobile);
        String d1 = norm(a.rsn), d2 = norm(b.rsn);
        return !n1.isEmpty() && n1.equalsIgnoreCase(n2)
                && !m1.isEmpty() && m1.equals(m2)
                && d1.equals(d2);
    }

    // Duplicate check: skip ONLY when Name + Mobile + Device (RSN) all three match
    Customer findDup(Customer n) {
        for (Customer c : all) {
            if (sameTriple(n, c)) return c;
        }
        return null;
    }

    Customer findByWo(Customer n) {
        for (Customer c : all) {
            if (c != n && c.id != null && !c.id.isEmpty() && c.id.equals(n.id)) return c;
        }
        return null;
    }

    void cleanOldDuplicatesOnce() {
        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.getBoolean("dedup_triple_v1_done", false)) return;
        ArrayList<Customer> unique = new ArrayList<>();
        int removed = 0;
        for (Customer c : all) {
            boolean dup = false;
            for (Customer u : unique) {
                if (sameTriple(c, u)) { dup = true; break; }
            }
            if (dup) removed++; else unique.add(c);
        }
        sp.edit().putBoolean("dedup_triple_v1_done", true).apply();
        if (removed > 0) {
            all.clear();
            all.addAll(unique);
            saveData();
            Toast.makeText(this, removed + " old duplicate entries cleaned", Toast.LENGTH_LONG).show();
        }
    }

    // अपनी Export वाली फ़ाइल में एक ही पंक्ति पहचानने की कुंजी: WO + RSN + नाम + मोबाइल
    Customer findSame(Customer n) {
        for (Customer c : all) {
            if (n.id.equals(c.id) && n.rsn.equals(c.rsn) && n.name.equalsIgnoreCase(c.name)
                    && n.mobile.equals(c.mobile)) return c;
        }
        return null;
    }

    void applyImport(boolean replace) {
        if (replace && pendingOwn) {                 // हूबहू वही लिस्ट वापस
            all.clear();
            all.addAll(pendingRows);
            int total = pendingRows.size();
            pendingRows = new ArrayList<>();
            saveData();
            applyFilter();
            Toast.makeText(this, total + " customers restored exactly as in the file", Toast.LENGTH_LONG).show();
            offerLink();
            return;
        }
        if (replace) all.clear();
        int added = 0, updated = 0, skipped = 0;
        for (Customer n : pendingRows) {
            if (!pendingOwn && n.id != null && !n.id.isEmpty() && findByWo(n) != null) { skipped++; continue; }   // वही वर्क ऑर्डर दोबारा नहीं
            Customer ex = pendingOwn ? findSame(n) : findDup(n);
            if (ex == null) { all.add(n); added++; continue; }
            if (pendingOwn) {                        // फ़ाइल को सही मानो: बदली हुई चीज़ें अपडेट
                boolean chg = !(ex.status.equals(n.status) && ex.village.equals(n.village)
                        && ex.type.equals(n.type) && ex.stb.equals(n.stb)
                        && ex.father.equals(n.father) && ex.near.equals(n.near));
                ex.status = n.status; ex.village = n.village; ex.type = n.type;
                ex.stb = n.stb; ex.father = n.father; ex.near = n.near; ex.odu = n.odu;
                ex.dIdu = n.dIdu; ex.dStb = n.dStb; ex.dOdu = n.dOdu;
                if (ex.waSent.isEmpty()) ex.waSent = n.waSent;
                if (chg) updated++;
                continue;
            }
            boolean ch = false;
            if (ex.father.isEmpty() && !n.father.isEmpty()) { ex.father = n.father; ch = true; }
            if (ex.near.isEmpty() && !n.near.isEmpty()) { ex.near = n.near; ch = true; }
            if (ex.status.isEmpty() && !n.status.isEmpty()) { ex.status = n.status; ch = true; }
            if (ex.village.isEmpty() && !n.village.isEmpty()) { ex.village = n.village; ch = true; }
            if (ex.mobile.isEmpty() && !n.mobile.isEmpty()) { ex.mobile = n.mobile; ch = true; }
            if (ex.type.isEmpty() && !n.type.isEmpty()) { ex.type = n.type; ch = true; }
            if (ex.stb.isEmpty() && !n.stb.isEmpty()) { ex.stb = n.stb; ch = true; }
            if (ex.odu.isEmpty() && !n.odu.isEmpty()) { ex.odu = n.odu; ch = true; }
            if (ch) updated++;
        }
        pendingRows = new ArrayList<>();
        saveData();
        applyFilter();
        Toast.makeText(this, added + " new added, " + updated + " updated, " + skipped + " duplicate work orders skipped", Toast.LENGTH_LONG).show();
        offerLink();
    }

    // ---------- जुड़ी हुई फ़ाइल: ऐप हर बदलाव इसी फ़ाइल में सेव करता है ----------
    Uri pendingUri = null;
    boolean linkDirty = false;
    final Object linkLock = new Object();
    final Handler saveHandler = new Handler(Looper.getMainLooper());
    final Runnable linkWriter = () -> { linkDirty = false; writeLinkedNow(false); };

    Uri linkUri() {
        String s = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("link_uri", null);
        return s == null ? null : Uri.parse(s);
    }

    String linkName() {
        Uri u = linkUri();
        if (u == null) return "";
        try (android.database.Cursor c = getContentResolver().query(u,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception e) { }
        return "file";
    }

    void offerLink() {
        final Uri u = pendingUri;
        pendingUri = null;
        if (u == null) return;
        if (pendingOwn) { linkFile(u); return; }      // अपने ही फ़ॉर्मैट की फ़ाइल: सीधे जोड़ दो
        new AlertDialog.Builder(this)
                .setTitle("Keep this file updated?")
                .setMessage("Link this file so every change in the app is saved into it automatically.\n\n"
                        + "The file will be rewritten in this app's format (No., Work Order, Name, Village, Mobile, RSN, Type, Status, STB, Father, Near By, WA Sent). "
                        + "Keep a copy of the original if you need it.")
                .setPositiveButton("Link", (d, w) -> linkFile(u))
                .setNegativeButton("No", null)
                .show();
    }

    void linkFile(Uri u) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("link_uri", u.toString()).apply();
        writeLinkedNow(true);
    }

    void scheduleLinkedWrite() {
        if (linkUri() == null) return;
        linkDirty = true;
        saveHandler.removeCallbacks(linkWriter);
        saveHandler.postDelayed(linkWriter, 1500);
    }

    void writeLinkedNow(final boolean report) {
        final Uri u = linkUri();
        if (u == null) return;
        final byte[] data;
        try { data = buildXlsx(); } catch (Exception e) { return; }
        new Thread(() -> {
            synchronized (linkLock) {
                try {
                    OutputStream o = getContentResolver().openOutputStream(u, "wt");
                    o.write(data);
                    o.close();
                    if (report) runOnUiThread(() -> Toast.makeText(this,
                            "Linked ✅ Every change now saves into: " + linkName(), Toast.LENGTH_LONG).show());
                } catch (final Exception e) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Could not save into the linked file (" + e.getMessage() + "). Use Import to link it again.",
                            Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    ArrayList<Customer> parseExcel(File f) throws Exception {
        final ArrayList<Customer> out = new ArrayList<>();
        lastParsedOwn = false;
        final ArrayList<Customer> known = new ArrayList<>(all);
        final int[][] map = {null};
        final boolean[] first = {true};
        ZipFile zf = new ZipFile(f);
        try {
            ArrayList<String> shared = readShared(zf);
            for (String[] sh : readSheetList(zf)) {
                final String sheetName = sh[0];
                map[0] = null;
                first[0] = true;
                readSheet(zf, sh[1], shared, cells -> {
                    if (first[0]) {
                        first[0] = false;
                        int[] m = headerMap(cells);
                        if (m != null) { map[0] = m; if (m[8] >= 0 || m[9] >= 0) lastParsedOwn = true; return true; }
                        map[0] = defaultMap(cells);
                    }
                    Customer c = rowToCustomer(sheetName, cells, map[0], known);
                    if (c != null) { out.add(c); known.add(c); }
                    return out.size() < 50000;
                });
            }
        } finally {
            zf.close();
        }
        return out;
    }

    static String clean(String s) {
        if (s == null) return "";
        s = s.replace('\u00a0', ' ').replace("\u200b", "").replace("\u200e", "").replace("\u200f", "").replace("\ufeff", "").trim();
        return s.equals("#N/A") ? "" : s;
    }

    static String get(ArrayList<String> cells, int i) {
        return (i < 0 || i >= cells.size()) ? "" : clean(cells.get(i));
    }

    int[] headerMap(ArrayList<String> cells) {
        int[] m = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};
        for (int i = 0; i < cells.size(); i++) {
            String h = clean(cells.get(i)).toLowerCase(Locale.ROOT);
            if (h.isEmpty()) continue;
            int k = -1;
            if (h.contains("wa sent")) k = 10;
            else if (h.startsWith("counting") || h.startsWith("device no")) k = 12;
            else if (h.startsWith("calls conn")) k = 14;
            else if (h.equals("calls")) k = 13;
            else if (h.startsWith("messages sent")) k = 15;
            else if (h.startsWith("odu") || h.startsWith("c6") || h.startsWith("audio") || h.startsWith("ऑडियो")) k = 11;
            else if (h.matches("idu([^a-z].*)?")) k = 4;
            else if (h.contains("father")) k = 8;
            else if (h.contains("near")) k = 9;
            else if (h.contains("order id") || h.contains("work order") || h.equals("wo") || h.equals("order")) k = 0;
            else if (h.equals("name") || h.contains("customer")) k = 1;
            else if (h.contains("address") || h.contains("village") || h.contains("location")) k = 2;
            else if (h.contains("mobile") || h.contains("phone") || h.contains("contact")) k = 3;
            else if (h.contains("stb")) k = 7;
            else if (h.contains("serial") || h.equals("rsn")) k = 4;
            else if (h.equals("type")) k = 5;
            else if (h.contains("remark") || h.contains("status")) k = 6;
            if (k >= 0 && m[k] < 0) m[k] = i;
        }
        return (m[1] >= 0 && m[3] >= 0) ? m : null;
    }

    int[] defaultMap(ArrayList<String> cells) {
        if (cells.size() >= 5 && get(cells, 0).replaceAll("\\D", "").matches("\\d{9,10}"))
            return new int[]{0, 1, 2, 3, 4, 5, 6, -1, -1, -1};
        return null;
    }

    Customer rowToCustomer(String sheet, ArrayList<String> cells, int[] m, List<Customer> known) {
        Customer c;
        if (m == null) {
            StringBuilder sb = new StringBuilder();
            for (String s : cells) sb.append(clean(s)).append('\t');
            c = smartParse(sb.toString(), known);
            if (c == null) return null;
        } else {
            c = new Customer();
            boolean own = m.length > 9 && (m[8] >= 0 || m[9] >= 0);   // इसी ऐप की Export की हुई फ़ाइल
            if (own) {
                // बिना कुछ बदले, जैसा सेव था वैसा ही वापस
                c.id = get(cells, m[0]);
                c.name = get(cells, m[1]);
                c.village = get(cells, m[2]);
                c.mobile = get(cells, m[3]);
                c.rsn = get(cells, m[4]);
                c.type = get(cells, m[5]);
                c.status = get(cells, m[6]);
                c.stb = get(cells, m[7]);
            } else {
                c.id = get(cells, m[0]).replaceAll("\\D", "");
                c.name = title(get(cells, m[1]).replaceFirst("(?i)^(mr|mrs|ms|shri|smt)\\.?\\s+", "").trim());
                String v = get(cells, m[2]);
                if (!v.isEmpty()) {
                    String cv = canonVillage(v, known);
                    c.village = cv != null ? cv : title(v);
                }
                String mob = get(cells, m[3]).replaceAll("\\D", "");
                c.mobile = mob.length() > 10 ? mob.substring(mob.length() - 10) : mob;
                c.rsn = get(cells, m[4]).replace(" ", "").toUpperCase(Locale.ROOT);
                c.type = get(cells, m[5]).toUpperCase(Locale.ROOT);
                c.stb = get(cells, m[7]).replace(" ", "").toUpperCase(Locale.ROOT);
                String st = get(cells, m[6]);
                String sl = st.toLowerCase(Locale.ROOT);
                c.status = (sl.equals("yes") || sl.equals("y")) ? "Yes"
                        : (sl.equals("not") || sl.equals("no")) ? "Not Returning"
                        : sl.equals("done") ? "Done" : st;
            }
            c.father = get(cells, m.length > 8 ? m[8] : -1);
            c.near = get(cells, m.length > 9 ? m[9] : -1);
            c.waSent = get(cells, m.length > 10 ? m[10] : -1);
            c.odu = get(cells, m.length > 11 ? m[11] : -1);
            c.nos = get(cells, m.length > 12 ? m[12] : -1);
            c.calls = toInt(get(cells, m.length > 13 ? m[13] : -1));
            c.callOk = toInt(get(cells, m.length > 14 ? m[14] : -1));
            c.waCount = toInt(get(cells, m.length > 15 ? m[15] : -1));
        }
        String dk = kindOf(c.rsn);
        if (!dk.isEmpty()) c.type = dk;                      // RSN से पहचान: C6 / ODU / IDU / STB
        if (c.type.isEmpty()) {
            String sn = sheet.toLowerCase(Locale.ROOT);
            if (sn.contains("idu")) c.type = "IDU";
            else if (sn.contains("odu")) c.type = "ODU";
        }
        if (c.name.equalsIgnoreCase("name")) return null;
        if (m != null && !(m.length > 9 && (m[8] >= 0 || m[9] >= 0))) {   // कंपनी की फ़ाइल: बिना नाम/मोबाइल या बिना डिवाइस वाली खाली पंक्ति छोड़ दो
            if (c.name.isEmpty() || c.mobile.isEmpty()) return null;
            if (c.rsn.isEmpty() && c.stb.isEmpty() && c.odu.isEmpty()) return null;
        }
        if (c.name.isEmpty() && c.mobile.isEmpty() && c.rsn.isEmpty() && c.stb.isEmpty()) return null;
        return c;
    }

    // ---------- xlsx reader (no library) ----------
    static int colIndex(String ref) {
        int idx = 0;
        for (int i = 0; i < ref.length(); i++) {
            char ch = ref.charAt(i);
            if (!Character.isLetter(ch)) break;
            idx = idx * 26 + (Character.toUpperCase(ch) - 'A' + 1);
        }
        return idx - 1;
    }

    static String normNum(String v) {
        v = v.trim();
        if (v.matches("-?\\d+(\\.\\d+)?[eE][+-]?\\d+")) {
            try { return new BigDecimal(v).toPlainString(); } catch (Exception e) { }
        }
        if (v.matches("\\d+\\.0+")) return v.substring(0, v.indexOf('.'));
        return v;
    }

    ArrayList<String> readShared(ZipFile zf) throws Exception {
        ArrayList<String> out = new ArrayList<>();
        ZipEntry ze = zf.getEntry("xl/sharedStrings.xml");
        if (ze == null) return out;
        XmlPullParser p = Xml.newPullParser();
        p.setInput(zf.getInputStream(ze), null);
        StringBuilder sb = null;
        boolean inRph = false;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = p.getName();
                if (n.equals("si")) sb = new StringBuilder();
                else if (n.equals("rPh")) inRph = true;
                else if (n.equals("t") && sb != null && !inRph) sb.append(p.nextText());
            } else if (ev == XmlPullParser.END_TAG) {
                String n = p.getName();
                if (n.equals("rPh")) inRph = false;
                else if (n.equals("si")) { out.add(sb == null ? "" : sb.toString()); sb = null; }
            }
            ev = p.next();
        }
        return out;
    }

    ArrayList<String[]> readSheetList(ZipFile zf) throws Exception {
        java.util.HashMap<String, String> rel = new java.util.HashMap<>();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(zf.getInputStream(zf.getEntry("xl/_rels/workbook.xml.rels")), null);
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG && p.getName().equals("Relationship"))
                rel.put(p.getAttributeValue(null, "Id"), p.getAttributeValue(null, "Target"));
        }
        ArrayList<String[]> out = new ArrayList<>();
        XmlPullParser q = Xml.newPullParser();
        q.setInput(zf.getInputStream(zf.getEntry("xl/workbook.xml")), null);
        for (int ev = q.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = q.next()) {
            if (ev == XmlPullParser.START_TAG && q.getName().equals("sheet")) {
                String name = q.getAttributeValue(null, "name");
                String rid = null;
                for (int i = 0; i < q.getAttributeCount(); i++) {
                    String an = q.getAttributeName(i);
                    if (an.equals("r:id") || an.equals("id")) rid = q.getAttributeValue(i);
                }
                String target = rid == null ? null : rel.get(rid);
                if (target == null) continue;
                out.add(new String[]{name == null ? "" : name, target.startsWith("/") ? target.substring(1) : "xl/" + target});
            }
        }
        return out;
    }

    static String readInline(XmlPullParser p) throws Exception {
        StringBuilder sb = new StringBuilder();
        int ev = p.next();
        while (!(ev == XmlPullParser.END_TAG && p.getName().equals("is"))) {
            if (ev == XmlPullParser.START_TAG && p.getName().equals("t")) sb.append(p.nextText());
            ev = p.next();
        }
        return sb.toString();
    }

    void readSheet(ZipFile zf, String path, ArrayList<String> shared, RowSink sink) throws Exception {
        ZipEntry ze = zf.getEntry(path);
        if (ze == null) return;
        XmlPullParser p = Xml.newPullParser();
        p.setInput(zf.getInputStream(ze), null);
        ArrayList<String> row = new ArrayList<>();
        int col = -1, blankStreak = 0;
        String t = null, val = "";
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = p.getName();
                if (n.equals("row")) { row = new ArrayList<>(); col = -1; }
                else if (n.equals("c")) {
                    String ref = p.getAttributeValue(null, "r");
                    col = ref != null ? colIndex(ref) : col + 1;
                    t = p.getAttributeValue(null, "t");
                    val = "";
                } else if (n.equals("v")) val = p.nextText();
                else if (n.equals("is")) val = readInline(p);
            } else if (ev == XmlPullParser.END_TAG) {
                String n = p.getName();
                if (n.equals("c")) {
                    String v = val;
                    if ("s".equals(t)) {
                        try {
                            int i = Integer.parseInt(v.trim());
                            v = i < shared.size() ? shared.get(i) : "";
                        } catch (Exception e) { v = ""; }
                    } else if (t == null || "n".equals(t)) v = normNum(v);
                    while (row.size() <= col) row.add("");
                    if (col >= 0) row.set(col, v);
                } else if (n.equals("row")) {
                    boolean blank = true;
                    for (String s : row) if (!s.trim().isEmpty()) { blank = false; break; }
                    if (blank) { if (++blankStreak >= 200) return; }
                    else { blankStreak = 0; if (!sink.row(row)) return; }
                }
            }
            ev = p.next();
        }
    }

    // ---------- View / Edit: बिना टाइटल, बिना बटन; बैक दबाते ही अपने-आप सेव ----------
    private Runnable editCommit = null;

    private int dpx(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static GradientDrawable roundBg(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    // RSN के 4-5वें अक्षर से डिवाइस पहचानो: HG = IDU, OD = ODU (C6 भी ODU), SB = STB
    static String kindOf(String rsn) {
        String s = rsn == null ? "" : rsn.trim().toUpperCase(Locale.ROOT);
        if (s.length() >= 5) {
            String k = s.substring(3, 5);
            if (k.equals("HG")) return "IDU";
            if (k.equals("OD")) return s.length() > 5 && s.charAt(5) == '3' ? "C6" : "ODU";
            if (k.equals("SB")) return "STB";
        }
        return "";
    }

    // ODU वाले खाने का नाम: नंबर से पहचान (C6 या ODU), न हो सके तो टाइप से
    static String oduLabel(String num, String type) {
        String k = kindOf(num);
        if (k.equals("C6") || k.equals("ODU")) return k;
        return "C6".equalsIgnoreCase(type) ? "C6" : "ODU";
    }

    // सभी कस्टमर का टाइप RSN से ठीक करो (पहले C6 को भी ODU लिखा रहता था)
    void fixTypes() {
        boolean ch = false;
        for (Customer c : all) {
            String k = kindOf(c.rsn);
            if (!k.isEmpty() && !k.equals(c.type)) { c.type = k; ch = true; }
        }
        if (ch) saveData();
    }

    static String kindOfType(String t) {
        String s = t == null ? "" : t.trim().toUpperCase(Locale.ROOT);
        if (s.equals("C6") || s.equals("ODU")) return "ODU";
        if (s.equals("IDU") || s.equals("STB")) return s;
        return "";
    }

    private EditText editField(LinearLayout parent, String label, String value, int inputType) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFF9AA0B8);
        t.setTextSize(12);
        t.setPadding(dpx(4), dpx(12), 0, dpx(4));
        parent.addView(t);
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setBackground(roundBg(0xFF2A2C3A, dpx(12)));
        e.setPadding(dpx(14), dpx(12), dpx(14), dpx(12));
        parent.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    // "IDU  Returned / Done" वाला चेकबॉक्स
    private CheckBox doneBox(LinearLayout parent, String label, int color, boolean on) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label + "  Returned / Done");
        cb.setTextColor(color);
        cb.setTextSize(15);
        cb.setTypeface(null, android.graphics.Typeface.BOLD);
        cb.setChecked(on);
        cb.setButtonTintList(android.content.res.ColorStateList.valueOf(color));
        cb.setBackground(roundBg(0xFF242636, dpx(12)));
        cb.setPadding(dpx(10), dpx(8), dpx(10), dpx(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dpx(8);
        parent.addView(cb, lp);
        return cb;
    }

    // डिवाइस की लाइन: रंगीन नाम (ODU / IDU / STB) और उसका नंबर
    private EditText deviceRow(LinearLayout parent, String label, int color, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(roundBg(0xFF2A2C3A, dpx(12)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(color);
        t.setTextSize(14);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        row.addView(t, new LinearLayout.LayoutParams(dpx(58), -2));
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setBackground(null);
        e.setPadding(0, dpx(12), dpx(14), dpx(12));
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dpx(8);
        parent.addView(row, lp);
        return e;
    }

    private static String up(EditText e) {
        return e.getText().toString().trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }

    void showEdit(final Customer c, final boolean isNew) {
        editingUid = isNew ? null : c.uid;
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final Runnable[] onPull = {null};
        final float[] pd = new float[3];
        final ScrollView sv = new ScrollView(this) {
            // कार्ड खुला है और ऊपर तक है: नीचे swipe = नया कस्टमर जोड़ने का फ़ॉर्म
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) { pd[0] = ev.getRawX(); pd[1] = ev.getRawY(); pd[2] = 0; }
                else if (ev.getActionMasked() == MotionEvent.ACTION_MOVE && pd[2] == 0 && !canScrollVertically(-1)) {
                    float dy = ev.getRawY() - pd[1], dx = ev.getRawX() - pd[0];
                    if (dy > dpx(110) && dy > Math.abs(dx) * 2f && onPull[0] != null) { pd[2] = 1; onPull[0].run(); return true; }
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        sv.setBackground(roundBg(0xFF1C1D27, dpx(26)));
        sv.setClipToOutline(true);
        sv.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpx(20), dpx(10), dpx(20), dpx(24));
        sv.addView(root);

        final EditText eWo = editField(root, "Work Order No.", c.id, InputType.TYPE_CLASS_TEXT);
        final EditText eName = editField(root, "Customer Name", c.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eFather = editField(root, "Father Name", c.father, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eLoc = editField(root, "Village / Location", c.village, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eNear = editField(root, "Near By / Full address", c.near, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final EditText eMob = editField(root, "Mobile Number", c.mobile, InputType.TYPE_CLASS_PHONE);
        final EditText eNotes = editField(root, "Notes (ग्राहक ने जो बताया)", c.notes, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        // डिवाइस: जो हैं सिर्फ़ वही दिखते हैं (ODU अकेला, या IDU + STB, या तीनों)
        TextView dh = new TextView(this);
        dh.setText("Devices");
        dh.setTextColor(0xFF9AA0B8);
        dh.setTextSize(12);
        dh.setPadding(dpx(4), dpx(16), 0, 0);
        root.addView(dh);
        if (!c.devBy.isEmpty()) {                     // इंजीनियर ने स्कैन किया: डिवाइस उसी के पास है
            TextView wb = new TextView(this);
            wb.setText("📦 " + c.devBy);
            wb.setTextColor(0xFFFF8CC6);
            wb.setTextSize(14);
            wb.setTypeface(null, android.graphics.Typeface.BOLD);
            wb.setPadding(dpx(4), dpx(6), 0, dpx(2));
            root.addView(wb);
        }
        if (!c.nos.isEmpty()) {                       // डिवाइस पर लगे काउंटिंग नंबर (All Devices वाला Sr. No.)
            TextView cn = new TextView(this);
            cn.setText("Counting No.:  " + c.nos);
            cn.setTextColor(0xFF2ECC71);
            cn.setTextSize(14);
            cn.setTypeface(null, android.graphics.Typeface.BOLD);
            cn.setPadding(dpx(4), dpx(6), 0, dpx(2));
            root.addView(cn);
        }
        {
            String have = haveText(c);
            TextView hv = new TextView(this);
            hv.setText((have.isEmpty() ? "" : "✔ In All Devices now:  " + have.substring(6) + "\n")
                    + "Calls: " + c.calls + " (connected " + c.callOk + ")     Messages sent: " + c.waCount);
            hv.setTextColor(have.isEmpty() ? 0xFFA0A3B8 : 0xFF2ECC71);
            hv.setTextSize(13);
            hv.setPadding(dpx(4), dpx(4), 0, dpx(4));
            root.addView(hv);
        }

        String vOdu = c.odu, vIdu = "", vStb = c.stb, vOther = "";
        String kind = kindOf(c.rsn);
        if (kind.isEmpty()) kind = kindOfType(c.type);
        if (!c.rsn.isEmpty()) {
            if (kind.equals("ODU") || kind.equals("C6")) { if (vOdu.isEmpty()) vOdu = c.rsn; else vOther = c.rsn; }
            else if (kind.equals("IDU")) vIdu = c.rsn;
            else if (kind.equals("STB")) { if (vStb.isEmpty()) vStb = c.rsn; else vOther = c.rsn; }
            else vOther = c.rsn;
        }
        final boolean wasC6 = c.type.equalsIgnoreCase("C6");
        final String origRsn = c.rsn;
        final String oduName = oduLabel(vOdu, c.type);
        final EditText eOdu = vOdu.isEmpty() ? null
                : deviceRow(root, oduName, oduName.equals("C6") ? 0xFFF58AB5 : 0xFF45C4D6, vOdu);
        final EditText eIdu = vIdu.isEmpty() ? null : deviceRow(root, "IDU", 0xFF8B7CFF, vIdu);
        final EditText eStb = vStb.isEmpty() ? null : deviceRow(root, "STB", 0xFFF59E5B, vStb);
        final ArrayList<EditText> eOthers = new ArrayList<>();
        if (!vOther.isEmpty()) eOthers.add(deviceRow(root, "RSN", 0xFF9AA0B8, vOther));
        if (eOdu == null && eIdu == null && eStb == null && eOthers.isEmpty()) {
            eOthers.add(deviceRow(root, "RSN", 0xFF9AA0B8, ""));      // कुछ नहीं है: एक खाली खाना, टाइप करने पर अपने-आप पहचान
        }
        final TextView addDev = new TextView(this);
        addDev.setText("+ Add another RSN");
        addDev.setTextColor(0xFF8B7CFF);
        addDev.setTextSize(14);
        addDev.setPadding(dpx(4), dpx(12), dpx(4), dpx(4));
        addDev.setOnClickListener(x -> {
            EditText ne = deviceRow(root, "RSN", 0xFF9AA0B8, "");
            eOthers.add(ne);
            root.removeView(addDev);                    // लाइन के नीचे ही रहे
            root.addView(addDev);
            ne.requestFocus();
        });
        root.addView(addDev);

        // स्टेटस: Select से Done / Yes / Call Not Picked / Not Returning
        TextView sh = new TextView(this);
        sh.setText("Status");
        sh.setTextColor(0xFF9AA0B8);
        sh.setTextSize(12);
        sh.setPadding(dpx(4), dpx(12), 0, dpx(4));
        root.addView(sh);
        LinearLayout srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        srow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText eSt = new EditText(this);
        eSt.setText(c.status);
        eSt.setTextColor(Color.WHITE);
        eSt.setTextSize(17);
        eSt.setSingleLine(true);
        eSt.setFocusable(false);
        eSt.setBackground(roundBg(0xFF2A2C3A, dpx(12)));
        eSt.setPadding(dpx(14), dpx(12), dpx(14), dpx(12));
        srow.addView(eSt, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView pick = new TextView(this);
        pick.setText("▼ Select");
        pick.setTextColor(Color.WHITE);
        pick.setTextSize(15);
        pick.setGravity(Gravity.CENTER);
        pick.setBackground(roundBg(0xFF6B5CE7, dpx(12)));
        pick.setPadding(dpx(16), dpx(12), dpx(16), dpx(12));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
        plp.leftMargin = dpx(8);
        srow.addView(pick, plp);
        root.addView(srow, new LinearLayout.LayoutParams(-1, -2));
        View.OnClickListener choose = x -> showPresets(eSt);
        eSt.setOnClickListener(choose);
        pick.setOnClickListener(choose);

        // ---- IDU / STB / ODU: हर डिवाइस का अलग Returned / Done चेकबॉक्स (जो डिवाइस हैं सिर्फ़ वही) ----
        final CheckBox cIdu = eIdu == null ? null : doneBox(root, "IDU", 0xFF8B7CFF, c.retIdu());
        final CheckBox cStb = eStb == null ? null : doneBox(root, "STB", 0xFFF59E5B, c.retStb());
        final CheckBox cOdu = eOdu == null ? null : doneBox(root, oduName, oduName.equals("C6") ? 0xFFF58AB5 : 0xFF45C4D6, c.retOdu());
        final ArrayList<CheckBox> boxes = new ArrayList<>();
        if (cIdu != null) boxes.add(cIdu);
        if (cStb != null) boxes.add(cStb);
        if (cOdu != null) boxes.add(cOdu);
        final boolean[] busy = {false};
        // चेकबॉक्स बदलने पर स्टेटस अपने-आप: सब Done = Done, कुछ Done = Pending
        CompoundButton.OnCheckedChangeListener onBox = (bv, on) -> {
            if (busy[0]) return;
            busy[0] = true;
            int k = 0;
            for (CheckBox b : boxes) if (b.isChecked()) k++;
            String cur = eSt.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (k == boxes.size()) eSt.setText("Done");
            else if (k > 0 || cur.startsWith("done") || cur.startsWith("pending")) eSt.setText("Pending");
            busy[0] = false;
        };
        for (CheckBox b : boxes) b.setOnCheckedChangeListener(onBox);
        // स्टेटस हाथ से चुनने पर: Done = सारे चेकबॉक्स टिक; कोई और स्टेटस और सब टिक थे = टिक हटाओ
        eSt.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b0, int c0, int d0) {}
            public void onTextChanged(CharSequence a, int b0, int c0, int d0) {}
            public void afterTextChanged(Editable e) {
                if (busy[0] || boxes.isEmpty()) return;
                busy[0] = true;
                String t = e.toString().trim().toLowerCase(Locale.ROOT);
                if (t.startsWith("done")) {
                    for (CheckBox b : boxes) b.setChecked(true);
                } else {
                    boolean allOn = true;
                    for (CheckBox b : boxes) if (!b.isChecked()) allOn = false;
                    if (allOn) for (CheckBox b : boxes) b.setChecked(false);
                }
                busy[0] = false;
            }
        });

        // ---- सेव: बैक दबाने, बाहर दबाने या ऐप से निकलने पर ----
        final boolean[] added = {false};
        final Runnable commit = () -> {
            String vo = eOdu == null ? "" : up(eOdu);
            String vi = eIdu == null ? "" : up(eIdu);
            String vs = eStb == null ? "" : up(eStb);
            String unk = "";
            for (EditText e : eOthers) {
                String v = up(e);
                if (v.isEmpty()) continue;
                String k = kindOf(v);
                if ((k.equals("ODU") || k.equals("C6")) && vo.isEmpty()) vo = v;
                else if (k.equals("IDU") && vi.isEmpty()) vi = v;
                else if (k.equals("STB") && vs.isEmpty()) vs = v;
                else unk = unk.isEmpty() ? v : unk + " " + v;
            }
            String newRsn = "", newType = "", newStb = "", newOdu = "";
            if (!vo.isEmpty() && vi.isEmpty() && vs.isEmpty() && unk.isEmpty()) {
                newRsn = vo;                                         // ODU / C6 अकेला
                newType = oduLabel(vo, (wasC6 && vo.equals(origRsn)) ? "C6" : "ODU");
            } else {
                newOdu = vo;
                if (!vi.isEmpty()) { newRsn = vi; newType = "IDU"; newStb = vs; }
                else if (!vs.isEmpty()) { newRsn = vs; newType = "STB"; }
                if (!unk.isEmpty()) {
                    if (newRsn.isEmpty()) newRsn = unk;
                    else if (newStb.isEmpty()) newStb = unk;
                    else newRsn = newRsn + " " + unk;
                }
            }
            String wo = eWo.getText().toString().trim();
            String name = eName.getText().toString().trim();
            String mob = eMob.getText().toString().trim();
            String father = eFather.getText().toString().trim();
            String loc = eLoc.getText().toString().trim();
            String near = eNear.getText().toString().trim();
            String notes = eNotes.getText().toString().trim();
            boolean empty = wo.isEmpty() && name.isEmpty() && mob.isEmpty() && father.isEmpty() && loc.isEmpty()
                    && near.isEmpty() && notes.isEmpty() && newRsn.isEmpty() && newStb.isEmpty() && newOdu.isEmpty();
            if (isNew && !added[0] && empty) return;                  // नया और खाली: कुछ नहीं जोड़ना
            c.id = wo; c.name = name; c.mobile = mob; c.father = father; c.village = loc; c.near = near; c.notes = notes;
            c.rsn = newRsn; c.type = newType; c.stb = newStb; c.odu = newOdu;
            // जो डिवाइस अब हैं: उनके Done निशान सेव करो; सब Done = status Done, कुछ बाक़ी = Pending
            boolean hI = !vi.isEmpty(), hS = !vs.isEmpty(), hO = !vo.isEmpty();
            c.dIdu = hI && cIdu != null && cIdu.isChecked();
            c.dStb = hS && cStb != null && cStb.isChecked();
            c.dOdu = hO && cOdu != null && cOdu.isChecked();
            int nDev = (hI ? 1 : 0) + (hS ? 1 : 0) + (hO ? 1 : 0);
            int nDone = (c.dIdu ? 1 : 0) + (c.dStb ? 1 : 0) + (c.dOdu ? 1 : 0);
            String st = eSt.getText().toString().trim();
            if (nDev > 0) {
                if (nDone == nDev) st = "Done";
                else if (st.toLowerCase(Locale.ROOT).startsWith("done")) st = "Pending";   // नया डिवाइस जुड़ा, वो अभी बाक़ी
            }
            c.status = st;
            if (isNew && !added[0]) { all.add(0, c); added[0] = true; }
            saveData();
            applyFilter();
            moveDoneDevices(c);
        };
        editCommit = commit;
        dlg.setOnDismissListener(x -> {
            commit.run();
            editCommit = null;
            editingUid = null;
            if (editOnlyMode) finish();               // Hub से आए थे: सेव होते ही वापस
        });

        onPull[0] = () -> {
            editOnlyMode = false;                      // Hub से आए हों तब भी स्क्रीन बंद न हो
            dlg.dismiss();                             // dismiss पर इस कस्टमर का डेटा सेव हो जाता है
            showEdit(new Customer(), true);            // फिर नया कस्टमर; Back = उसका डेटा सेव
        };
        dlg.setContentView(sv);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (isNew ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        }
        dlg.show();
        if (isNew) eWo.requestFocus();
    }

    static final String[] PRESETS = {"Done", "Pending", "Yes", "Call Not Picked", "Not Returning"};
    static final String[] TYPES = {"ODU", "IDU", "STB", "C6"};

    void showTypes(final EditText target) {
        new AlertDialog.Builder(this).setTitle("Select type")
                .setItems(TYPES, (d, w) -> target.setText(TYPES[w]))
                .setNeutralButton("Clear", (d, w) -> target.setText(""))
                .setNegativeButton("Cancel", null)
                .show();
    }

    void showPresets(final EditText target) {
        new AlertDialog.Builder(this).setTitle("Select status")
                .setItems(PRESETS, (d, w) -> target.setText(PRESETS[w]))
                .setNeutralButton("Clear", (d, w) -> target.setText(""))
                .show();
    }

    // ---------- Export ----------
    static final int REQ_SAVE = 303;
    byte[] pendingExport = null;

    void showExportDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Export as")
                .setItems(new String[]{"📊 Excel file (.xlsx)", "🌐 HTML page (search + call + edit)"},
                        (d, w) -> startExport(w == 0))
                .setNegativeButton("Cancel", null)
                .show();
    }

    void startExport(boolean excel) {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            String mime, name;
            if (excel) {
                pendingExport = buildXlsx();
                mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                name = "customer_list_" + stamp + ".xlsx";
            } else {
                pendingExport = buildHtml().getBytes("UTF-8");
                mime = "text/html";
                name = "customer_list_" + stamp + ".html";
            }
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            startActivityForResult(i, REQ_SAVE);
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    String buildHtml() throws Exception {
        String json = toJson().toString().replace("<", "\\u003c");
        return HtmlTemplate.HTML.replace("__DATA__", json)
                .replace("__STAMP__", String.valueOf(System.currentTimeMillis()));
    }

    static String x(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static void put(ZipOutputStream z, String name, String content) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes("UTF-8"));
        z.closeEntry();
    }

    byte[] buildXlsx() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bos);
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
        put(z, "[Content_Types].xml", xml
            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            + "</Types>");
        put(z, "_rels/.rels", xml
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
            + "</Relationships>");
        put(z, "xl/workbook.xml", xml
            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<sheets><sheet name=\"Customers\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        put(z, "xl/_rels/workbook.xml.rels", xml
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
            + "</Relationships>");

        StringBuilder sb = new StringBuilder(xml);
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        String[] head = {"No.", "Work Order", "Name", "Village / Location", "Mobile", "RSN", "Type", "Status", "STB", "Father Name", "Near By", "WA Sent", "ODU", "Counting No.", "Calls", "Calls Connected", "Messages Sent"};
        addRow(sb, 1, head);
        int r = 2;
        for (Customer c : all) {
            addRow(sb, r, new String[]{String.valueOf(r - 1), c.id, c.name, c.village, c.mobile, c.rsn, c.type, c.status, c.stb, c.father, c.near, c.waSent, c.odu, c.nos, String.valueOf(c.calls), String.valueOf(c.callOk), String.valueOf(c.waCount)});
            r++;
        }
        sb.append("</sheetData></worksheet>");
        put(z, "xl/worksheets/sheet1.xml", sb.toString());
        z.close();
        return bos.toByteArray();
    }

    void addRow(StringBuilder sb, int row, String[] cells) {
        sb.append("<row r=\"").append(row).append("\">");
        for (int i = 0; i < cells.length; i++) {
            sb.append("<c r=\"").append((char) ('A' + i)).append(row).append("\" t=\"inlineStr\"><is><t>")
              .append(x(cells[i])).append("</t></is></c>");
        }
        sb.append("</row>");
    }

    // ---------- Search ----------
    boolean editOnlyMode = false;

    // एक Back: लिखने का मोड बंद; दूसरा Back: स्क्रीन बंद
    @Override
    public void onBackPressed() {
        if (searchGestures != null && searchGestures.exitIfTyping()) return;
        super.onBackPressed();
    }

    // स्टेटस "Done" होते ही: इस कस्टमर के डिवाइस All Devices की लिस्ट से हट जाते हैं
    // और उनके काउंटिंग नंबर (Sr. No.) इसी कस्टमर के साथ सेव हो जाते हैं (ताकि डिवाइस ढूँढना आसान रहे)
    void moveDoneDevices(Customer c) {
        if (!c.status.trim().equalsIgnoreCase("done")) return;
        DeviceStore ds = new DeviceStore(this);
        boolean changed = false;
        for (String raw : new String[]{c.rsn, c.stb, c.odu}) {
            if (raw == null) continue;
            for (String part : raw.trim().split("[\\s,;]+")) {
                String sn = UnifiedSearch.norm(part);
                if (sn.length() < 5) continue;
                for (kotlin.Pair<String, Integer> p : ds.find(sn)) {
                    c.nos = UnifiedSearch.mergeNo(c.nos, p.getFirst(), p.getSecond());
                    ds.remove(p.getFirst(), sn);
                    changed = true;
                }
            }
        }
        if (changed) {
            saveData();
            applyFilter();
            Toast.makeText(this, "Counting No. saved (" + c.nos + ") and removed from All Devices",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------- गाँव: एक बटन दबाओ -> सारे गाँव एक साथ पूरी स्क्रीन पर (नाम बाईं तरफ़, कस्टमर की गिनती दाईं तरफ़) ----------
    String villageFilter = "";
    ArrayList<Customer> deletedBackup = null;
    private TextView villageBtn;
    private LinearLayout villageActions;
    private int villageSort = 0;                         // 0 = ज़्यादा कस्टमर पहले, 1 = कम कस्टमर पहले, 2 = A-Z

    static String vKey(String v) {
        return v == null ? "" : v.trim().replaceAll("[,;.\\s]+$", "").toLowerCase(Locale.ROOT);
    }

    void buildVillageBar() {
        villageBtn = new TextView(this);
        villageBtn.setTextSize(15);
        villageBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        villageBtn.setTextColor(0xFFFFFFFF);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF7C3AED, 0xFF2563EB});
        g.setCornerRadius(dpx(14));
        g.setStroke(dpx(1), 0xB3FFFFFF);
        villageBtn.setBackground(g);
        villageBtn.setPadding(dpx(16), dpx(11), dpx(16), dpx(11));
        villageBtn.setOnClickListener(v -> showVillageList());
        View anchor = findViewById(R.id.searchBox);          // पूरा सर्च बार (🔍 + लिखने की जगह)
        ViewGroup parent = (ViewGroup) anchor.getParent();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dpx(8);
        parent.addView(villageBtn, parent.indexOfChild(anchor) + 1, lp);
        villageActions = new LinearLayout(this);          // हटाने के बाद UNDO की पट्टी
        villageActions.setOrientation(LinearLayout.HORIZONTAL);
        villageActions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        villageActions.setVisibility(View.GONE);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dpx(6);
        parent.addView(villageActions, parent.indexOfChild(anchor) + 2, ap);
    }

    // {key, नाम, कस्टमर की गिनती} - चुने हुए क्रम में
    ArrayList<String[]> villageList() {
        java.util.HashMap<String, Integer> counts = new java.util.HashMap<>();
        java.util.HashMap<String, String> names = new java.util.HashMap<>();
        for (Customer c : all) {
            String k = vKey(c.village);
            if (k.isEmpty()) continue;
            Integer old = counts.get(k);
            counts.put(k, old == null ? 1 : old + 1);
            if (!names.containsKey(k)) names.put(k, c.village.trim().replaceAll("[,;.\\s]+$", ""));
        }
        ArrayList<String[]> rows = new ArrayList<>();
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet())
            rows.add(new String[]{e.getKey(), names.get(e.getKey()), String.valueOf(e.getValue())});
        final int mode = villageSort;
        java.util.Collections.sort(rows, (x, y) -> {
            int cx = Integer.parseInt(x[2]), cy = Integer.parseInt(y[2]);
            if (mode == 2) return x[1].compareToIgnoreCase(y[1]);
            if (cx != cy) return mode == 0 ? cy - cx : cx - cy;
            return x[1].compareToIgnoreCase(y[1]);
        });
        return rows;
    }

    void refreshVillageBar() {
        if (villageBtn == null) return;
        ArrayList<String[]> rows = villageList();
        String label = "📍 All Village (" + rows.size() + ")   ▾";
        if (!villageFilter.isEmpty()) {
            label = null;
            for (String[] r : rows) if (r[0].equals(villageFilter)) label = "📍 " + r[1] + " (" + r[2] + ")   ▾";
            if (label == null) { villageFilter = ""; label = "📍 All Village (" + rows.size() + ")   ▾"; }
        }
        villageBtn.setText(label);
        villageBtn.setTextColor(0xFFFFFFFF);
        updateVillageActions();
    }

    void updateVillageActions() {
        if (villageActions == null) return;
        villageActions.removeAllViews();
        if (deletedBackup == null) { villageActions.setVisibility(View.GONE); return; }
        TextView msg = new TextView(this);
        msg.setText("Villages deleted.");
        msg.setTextColor(0xFFB9BCD0);
        msg.setTextSize(14);
        villageActions.addView(msg);
        TextView undo = new TextView(this);
        undo.setText("↩ UNDO");
        undo.setTextColor(0xFF8B7FFF);
        undo.setTextSize(14);
        undo.setTypeface(null, android.graphics.Typeface.BOLD);
        undo.setPadding(dpx(18), dpx(8), dpx(8), dpx(8));
        undo.setOnClickListener(v -> {
            all.clear();
            all.addAll(deletedBackup);
            deletedBackup = null;
            saveData();
            applyFilter();
            Toast.makeText(this, "Restored", Toast.LENGTH_SHORT).show();
        });
        villageActions.addView(undo);
        villageActions.setVisibility(View.VISIBLE);
    }

    // पूरी स्क्रीन की रंगीन गाँव-सूची (Phone Book जैसी): एक टैप = उस गाँव के कस्टमर; डबल टैप = गाँव का नाम सुधारो;
    // दबाए रखो = गाँव डिलीट (ऊपर UNDO की पट्टी आती है)
    void showVillageList() {
        final android.app.Dialog dlg = new android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(VillageUi.panelBg(this, 0));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.setPadding(dpx(16), dpx(18), dpx(10), dpx(10));
        final TextView title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(-2, -2));
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));      // बीच की ख़ाली जगह
        final TextView sortBtn = new TextView(this);
        sortBtn.setTextColor(0xFFE9D5FF);
        sortBtn.setTextSize(13);
        sortBtn.setPadding(dpx(10), dpx(8), dpx(10), dpx(8));
        head.addView(sortBtn);
        final TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(0xFFFFFFFF);
        close.setTextSize(24);
        close.setPadding(dpx(12), dpx(2), dpx(12), dpx(2));
        head.addView(close);
        root.addView(head);

        final ScrollView sv = new ScrollView(this);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dpx(14), dpx(6), dpx(14), dpx(16));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            ArrayList<String[]> rows = villageList();
            title.setText("Villages (" + rows.size() + ")");
            sortBtn.setText(villageSort == 0 ? "Most customers ▾" : villageSort == 1 ? "Fewest customers ▾" : "A - Z ▾");

            // पहली पंक्ति: सारे गाँव
            LinearLayout allRow = VillageUi.card(this, 0, "All Village", String.valueOf(all.size()));
            VillageUi.attach(allRow, this, () -> { villageFilter = ""; applyFilter(); dlg.dismiss(); }, null, null);
            list.addView(allRow, VillageUi.cardLp(this));

            int idx = 0;
            for (final String[] r : rows) {
                idx++;
                final int colorIdx = idx;
                final String key = r[0], vname = r[1];
                final int cnt = Integer.parseInt(r[2]);
                LinearLayout row = VillageUi.card(this, idx, vname, r[2]);
                VillageUi.attach(row, this,
                        () -> {                                           // एक टैप = इस गाँव के कस्टमर
                            villageFilter = key;
                            applyFilter();
                            dlg.dismiss();
                        },
                        () -> VillageUi.editName(this, vname, cnt, colorIdx, nv -> {      // डबल टैप = नाम सुधारो
                            for (Customer c : all) if (vKey(c.village).equals(key)) c.village = nv;
                            if (key.equals(villageFilter)) villageFilter = vKey(nv);
                            saveData();
                            applyFilter();
                            Toast.makeText(this, "Village updated", Toast.LENGTH_SHORT).show();
                        }, () -> render[0].run()),
                        () -> VillageUi.confirmDelete(this, vname, cnt, colorIdx, () -> {   // दबाए रखो = डिलीट
                            deletedBackup = new ArrayList<>(all);
                            java.util.Iterator<Customer> it = all.iterator();
                            while (it.hasNext()) if (vKey(it.next().village).equals(key)) it.remove();
                            if (key.equals(villageFilter)) villageFilter = "";
                            saveData();
                            applyFilter();
                            Toast.makeText(this, cnt + " customers deleted", Toast.LENGTH_SHORT).show();
                        }, () -> render[0].run()));
                list.addView(row, VillageUi.cardLp(this));
            }
        };

        sortBtn.setOnClickListener(v -> {
            villageSort = (villageSort + 1) % 3;
            // चुना हुआ क्रम याद रखो (अगली बार वही मिलेगा); क्रम बदला तो सूची ऊपर से
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("village_sort", villageSort).putInt("village_scroll", 0).apply();
            render[0].run();
            sv.scrollTo(0, 0);
        });
        close.setOnClickListener(v -> dlg.dismiss());

        render[0].run();
        dlg.setContentView(root);
        // जहाँ छोड़ा था वहीं से खुले: बंद होते समय सूची की जगह याद रखो, खुलते समय वहीं पहुँचाओ
        final int savedScroll = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("village_scroll", 0);
        dlg.setOnDismissListener(x -> getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("village_scroll", sv.getScrollY()).apply());
        dlg.show();
        sv.post(() -> sv.scrollTo(0, savedScroll));
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF022C22));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    void applyFilter() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("village_filter", villageFilter).apply();
        refreshVillageBar();
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        String[] words = q.isEmpty() ? new String[0] : q.split("\\s+");
        shown.clear();
        for (Customer c : all) {
            if (!villageFilter.isEmpty() && !vKey(c.village).equals(villageFilter)) continue;
            String hay = c.all();
            boolean ok = true;
            for (String w : words) { if (!hay.contains(w)) { ok = false; break; } }
            if (ok) shown.add(c);
        }
        java.util.Collections.sort(shown, (x, y) -> x.name.compareToIgnoreCase(y.name));
        count.setText(shown.size() + " / " + all.size());
        sendAll.setText("📨 Send all (" + eligible().size() + ")");
        adapter.notifyDataSetChanged();
    }

    void deleteCustomer(Customer c) {
        all.remove(c);
        saveData();
        list.resetOpen();
        applyFilter();
        Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show();
    }

    // ---------- WhatsApp ----------
    // Message sent to customers (editable from the "Message" link on the main screen).
    // {NAME} {WO} {RSN} {MOBILE} {VILLAGE} are filled in for each customer.
    static final String DEFAULT_MSG =
        "नमस्ते {NAME} जी,\n\n" +
        "आपके पास जो Jio AirFiber डिवाइस है, कंपनी उसके कोई पैसे नहीं लेती। यह आपको इस्तेमाल के लिए बिल्कुल फ्री दिया जाता है।\n\n" +
        "आपकी जानकारी:\n" +
        "नाम: {NAME}\n" +
        "पिता का नाम: {FATHER}\n" +
        "गाँव : {VILLAGE}\n" +
        "पता: {NEAR}\n" +
        "मोबाइल: {MOBILE}\n" +
        "वर्क ऑर्डर: {WO}\n" +
        "{DEVICES}\n\n" +
        "⚠️ ज़रूरी चेतावनी: अगर किसी का फ़ोन आए और वह डिवाइस मांगे, तो उसे डिवाइस तभी जमा करवाएँ जब वह व्यक्ति आपसे OTP लेकर डिवाइस जमा करे। वर्क ऑर्डर और OTP के बिना किसी को भी डिवाइस जमा न करवाएँ। कई लोग WiFi डिवाइस उतारकर ले जा रहे हैं और वह ग्राहक के नाम से जमा नहीं हो रहा, जिससे बाद में परेशानी हो सकती है।\n\n" +
        "अगर आप सर्विस चलाना चाहते हैं, तो अभी ऑफर चल रहा है: सिर्फ ₹2200 में 5 महीने के लिए नया कनेक्शन ले सकते हैं।\n\n" +
        " हमारा address है: पुराने bus stand के सामने water box वाली गली, मुनक।\n\n" +
        "किसी भी जानकारी के लिए तरसेम जी को 9988863580 पर कॉल कर सकते हैं।\n\n" +
        "धन्यवाद,\n" +
        "मन्नत कम्युनिकेशन";

    ArrayList<Customer> waQueue = new ArrayList<>();
    int waIndex = 0;
    boolean waActive = false, waOpened = false;

    String template() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("wa_msg3", DEFAULT_MSG);
    }

    // fills the template; a line whose placeholder value is empty (e.g. no father name) is left out
    /** वेबसाइट का लिंक (मैसेज एडिटर में भरा हुआ) हर मैसेज के आख़िर में जुड़कर जाता है */
    String websiteLink() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("wa_link", "").trim();
    }

    String fillTemplate(String tpl, Customer c) {
        String body = fillTemplateBody(tpl, c);
        String link = websiteLink();
        if (link.isEmpty() || body.contains(link)) return body;
        return body.trim() + "\n\n🔗 " + link;
    }

    String fillTemplateBody(String tpl, Customer c) {
        java.util.LinkedHashMap<String, String> v = new java.util.LinkedHashMap<>();
        boolean onlyStbLeft = c.hasIdu() && c.retIdu() && c.hasStb() && !c.retStb() && !(c.hasOdu() && !c.retOdu());
        StringBuilder devs = new StringBuilder();
        String idu = "", stbv = "", oduv = "", c6v = "";
        ArrayList<String[]> allDevs = devicesOf(c);
        ArrayList<String[]> activeDevs = new ArrayList<>();
        for (String[] d : allDevs) {
            boolean returned = (d[0].equals("IDU") && c.retIdu())
                    || (d[0].equals("STB") && c.retStb())
                    || ((d[0].equals("ODU") || d[0].equals("C6")) && c.retOdu());
            if (!returned) activeDevs.add(d);
        }
        if (activeDevs.isEmpty()) activeDevs = allDevs;
        for (String[] d : activeDevs) {
            if (devs.length() > 0) devs.append('\n');
            devs.append(d[0]).append(" RSN: ").append(d[1]);
            if (d[0].equals("IDU")) idu = d[1];
            else if (d[0].equals("STB")) stbv = d[1];
            else if (d[0].equals("C6")) c6v = d[1];
            else if (d[0].equals("ODU")) oduv = d[1];
        }
        if (onlyStbLeft) {
            if (tpl.contains("आपके पास जो Jio AirFiber डिवाइस है")) {
                tpl = tpl.replace("आपके पास जो Jio AirFiber डिवाइस है",
                        "आपका Jio AirFiber राउटर (IDU) जमा हो चुका है, अब सिर्फ़ आपका Jio सेट-टॉप बॉक्स (STB) बाकी है। यह डिवाइस भी आपको फ्री दिया गया था,");
            } else {
                tpl = "नोट: आपका IDU जमा हो चुका है, अब सिर्फ़ आपका सेट-टॉप बॉक्स (STB) जमा करवाना बाकी है।\n\n" + tpl;
            }
        }
        v.put("{NAME}", c.name); v.put("{FATHER}", c.father); v.put("{VILLAGE}", c.village);
        v.put("{NEAR}", c.near); v.put("{MOBILE}", c.mobile); v.put("{WO}", c.id);
        v.put("{RSN}", c.rsn); v.put("{DEVICES}", devs.toString());
        v.put("{IDU}", idu); v.put("{STB}", stbv); v.put("{ODU}", oduv); v.put("{C6}", c6v);
        StringBuilder sb = new StringBuilder();
        for (String line : tpl.split("\n", -1)) {
            boolean skip = false;
            for (java.util.Map.Entry<String, String> e : v.entrySet()) {
                if (line.contains(e.getKey()) && e.getValue().trim().isEmpty()) { skip = true; break; }
            }
            if (skip) continue;
            for (java.util.Map.Entry<String, String> e : v.entrySet()) line = line.replace(e.getKey(), e.getValue());
            sb.append(line).append('\n');
        }
        return sb.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    // 10-digit Indian mobile -> 91XXXXXXXXXX, or null if the number is not valid
    static String waNumber(String raw) {
        String d = raw.replaceAll("\\D", "");
        if (d.length() > 10) d = d.substring(d.length() - 10);
        return d.length() == 10 ? "91" + d : null;
    }

    private Customer singleSend;   // अकेले बटन से भेजा गया, नतीजे का इंतज़ार

    private void refreshRdOfferPhoto() {
        if (rdOfferStatus == null || rdOfferThumb == null) return;
        OfferPhoto.screen = "red";
        File f = OfferPhoto.file(this);
        if (f == null || !f.exists()) {
            rdOfferStatus.setText("कोई फ़ोटो सेव नहीं है (अभी सिर्फ़ टेक्स्ट मैसेज जाएगा)");
            rdOfferThumb.setVisibility(View.GONE);
            return;
        }
        rdOfferStatus.setText("✅ फ़ोटो सेव है: ऊपर फ़ोटो + नीचे मैसेज जाएगा (हटाने के लिए यहाँ दबाएँ)");
        try {
            android.graphics.BitmapFactory.Options op = new android.graphics.BitmapFactory.Options();
            op.inSampleSize = 4;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), op);
            if (bm != null) {
                rdOfferThumb.setImageBitmap(bm);
                rdOfferThumb.setVisibility(View.VISIBLE);
                return;
            }
        } catch (Throwable ignored) { }
        rdOfferThumb.setVisibility(View.GONE);
    }

    boolean openWhatsApp(Customer c, boolean auto) {
        String num = waNumber(c.mobile);
        SendDiagnostics.start(this, "Red Data Activity", num == null ? c.mobile : num);
        if (num == null) {
            SendDiagnostics.fail(this, "Validate number", "Invalid or missing mobile number");
            c.waSent = "No mobile number";
            saveData();
            applyFilter();
            Toast.makeText(this, "Invalid mobile number", Toast.LENGTH_SHORT).show();
            return false;
        }
        CardMaker.Data d = new CardMaker.Data();
        d.name = c.name; d.father = c.father; d.mobile = c.mobile; d.village = c.village;
        d.address = c.near; d.wo = c.id;
        d.type = CardMaker.RED;
        ArrayList<String[]> all = devicesOf(c), active = new ArrayList<>();
        for (String[] dv : all) {
            boolean returned = (dv[0].equals("IDU") && c.retIdu()) || (dv[0].equals("STB") && c.retStb())
                    || ((dv[0].equals("ODU") || dv[0].equals("C6")) && c.retOdu());
            if (!returned) active.add(dv);
        }
        if (active.isEmpty()) active = all;
        for (String[] dv : active) d.devs.add(new String[]{dv[0] + " SR", dv[1]});
        // कस्टमर की जानकारी कार्ड में अलग से जाती है, इसलिए मैसेज से वे लाइनें हटाओ
        String msg = fillTemplate(stripLines(template(), "{NAME}", "{FATHER}", "{VILLAGE}", "{NEAR}", "{MOBILE}",
                "{WO}", "{RSN}", "{DEVICES}", "{IDU}", "{STB}", "{ODU}", "{C6}"), c);
        File card = CardMaker.make(this, d, msg);
        if (card == null) {
            SendDiagnostics.fail(this, "Build card", "CardMaker returned null; check offer photo and card data");
            Toast.makeText(this, "कार्ड नहीं बन पाया (फ़ोटो जाँचें)", Toast.LENGTH_LONG).show();
            return false;
        }
        boolean ok = auto ? WhatsAppSendService.sendCard(-1, "4", num, card)
                : WhatsAppSendService.launchCard(this, num, card);
        if (!ok) { SendDiagnostics.fail(this, "Start WhatsApp send", "sendCard/launchCard returned false"); Toast.makeText(this, "WhatsApp नहीं खुला", Toast.LENGTH_LONG).show(); }
        return ok;
    }

    static String stripLines(String tpl, String... tokens) {
        StringBuilder sb = new StringBuilder();
        outer:
        for (String line : tpl.split("\n", -1)) {
            for (String t : tokens) if (line.contains(t)) continue outer;
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    // customers in the current list who need a reminder and have a valid number
    ArrayList<Customer> eligible() {
        ArrayList<Customer> out = new ArrayList<>();
        for (Customer c : shown)
            if (c.needsWhatsApp() && waNumber(c.mobile) != null && c.waSent.isEmpty()) out.add(c);   // जिन्हें भेज चुके, वे छूटेंगे
        return out;
    }

    // इस लिस्ट के वे कस्टमर जिन्हें मैसेज जा चुका है
    ArrayList<Customer> sentOnes() {
        ArrayList<Customer> out = new ArrayList<>();
        for (Customer c : shown)
            if (c.needsWhatsApp() && waNumber(c.mobile) != null && !c.waSent.isEmpty()) out.add(c);
        return out;
    }

    void markSent(Customer c) {
        c.waSent = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date());
        c.waCount++;                                  // कितनी बार मैसेज जा चुका
        saveData();
        applyFilter();
    }

    boolean waAuto = false;
    final Handler uiHandler = new Handler(Looper.getMainLooper());

    int waDelay() {
        int d = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("wa_delay2", 3);
        return Math.max(1, Math.min(600, d));
    }

    long waEndMs = 0;                             // 0 = जब तक सब न हो जाएँ; वरना इस समय पर रुक जाओ

    static int num(EditText e, int def) {
        try { return Integer.parseInt(e.getText().toString().trim()); } catch (Exception x) { return def; }
    }

    static String fmt(long s) {
        long h = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sc) : String.format(Locale.US, "%d:%02d", m, sc);
    }

    TextView label(String s) {
        TextView t = new TextView(this);
        t.setTextSize(13);
        t.setText(s);
        t.setPadding(0, 18, 0, 0);
        return t;
    }

    void startQueue() {
        if (WhatsAppSendService.needPhoto(this)) return;
        final ArrayList<Customer> q = eligible();
        final ArrayList<Customer> sent = sentOnes();
        if (q.isEmpty()) {
            if (sent.isEmpty()) {
                Toast.makeText(this, "No Call Not Picked customers in this list", Toast.LENGTH_LONG).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Everyone is already done")
                    .setMessage(sent.size() + " customers in this list were already handled (message sent, or number not on WhatsApp).\n\n"
                            + "Start a new round? This clears those marks so the message can go to all of them again (for example 2-4 days later).")
                    .setPositiveButton("New round", (d, w) -> {
                        for (Customer c : sent) if (!"Not on WhatsApp".equals(c.waSent)) c.waSent = "";
                        saveData();
                        applyFilter();
                        startQueue();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        final boolean auto = WhatsAppSendService.isEnabled();
        final SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        TextView info = new TextView(this);
        info.setTextSize(14);
        final EditText sec = new EditText(this);
        sec.setInputType(InputType.TYPE_CLASS_NUMBER);
        sec.setText(String.valueOf(waDelay()));
        final EditText mins = new EditText(this);
        mins.setInputType(InputType.TYPE_CLASS_NUMBER);
        mins.setText(String.valueOf(sp.getInt("wa_minutes", 30)));
        String skipNote = sent.isEmpty() ? "" : sent.size() + " customers were already handled earlier and are skipped.\n\n";
        if (auto) {
            info.setText(skipNote + "Auto mode: the app opens WhatsApp for each customer, taps Send, comes back and waits before the next one. "
                    + "Numbers that are not on WhatsApp are skipped automatically. Keep the screen on and don't use the phone meanwhile.\n\n"
                    + "WhatsApp's rules discourage automated bulk messages and your number can get restricted. "
                    + "Start with a few customers.");
            box.addView(info);
            box.addView(label("Seconds between messages (1 - 600, default 3):"));
            box.addView(sec);
            box.addView(label("Stop after how many minutes (0 = until all are done):"));
            box.addView(mins);
        } else {
            info.setText(skipNote + "Manual mode: WhatsApp opens for each customer with the message ready. Tap Send, then come back here for the next one.\n\n"
                    + "For automatic sending, turn on \"Mannat - WhatsApp ऑटो-सेंड\" in Accessibility settings.");
            box.addView(info);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Send WhatsApp to " + q.size() + " customers?")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    waEndMs = 0;
                    if (auto) {
                        int v = Math.max(1, Math.min(600, num(sec, 3)));
                        int m = Math.max(0, Math.min(600, num(mins, 30)));
                        sp.edit().putInt("wa_delay2", v).putInt("wa_minutes", m).apply();
                        if (m > 0) waEndMs = System.currentTimeMillis() + m * 60000L;
                    }
                    waQueue = q;
                    waIndex = 0;
                    waActive = true;
                    waAuto = auto;
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    openQueued();
                })
                .setNegativeButton("Cancel", null);
        if (!auto) {
            b.setNeutralButton("Enable auto", (d, w) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }
        b.show();
    }

    void finishQueue() {
        waActive = false;
        waAuto = false;
        waOpened = false;
        waEndMs = 0;
        uiHandler.removeCallbacksAndMessages(null);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    void openQueued() {
        Customer c = waQueue.get(waIndex);
        waIndex++;
        waOpened = true;
        if (waAuto) WhatsAppSendService.begin(waNumber(c.mobile));
        if (!openWhatsApp(c, waAuto)) {         // WhatsApp खुला ही नहीं: onResume कभी नहीं आएगा, इसलिए यहीं रोको
            if (waAuto) WhatsAppSendService.cancel();
            finishQueue();
            Toast.makeText(this, "WhatsApp could not be opened - sending stopped", Toast.LENGTH_LONG).show();
        }
    }

    // होम (Hub) के Backup/Import बटन से आने पर सीधे Share & Import शीट खुले
    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        final String find = getIntent() == null ? null : getIntent().getStringExtra("search_serial");
        if (find != null) {
            getIntent().removeExtra("search_serial");
            search.post(() -> search.setText(find));
        }
        final String exAct = getIntent() == null ? null : getIntent().getStringExtra("excel_action");
        if (exAct != null) {
            getIntent().removeExtra("excel_action");
            getWindow().getDecorView().post(() -> { if (exAct.equals("share")) shareFile(true); else pickExcel(); });
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_share", false)) {
            getIntent().removeExtra("open_share");
            getWindow().getDecorView().post(() -> showShareSheet());
        } else if (getIntent() != null && (getIntent().getStringExtra("edit_serial") != null
                || getIntent().getIntExtra("edit_index", -1) >= 0)) {
            final String sn = UnifiedSearch.norm(getIntent().getStringExtra("edit_serial"));
            final int ei = getIntent().getIntExtra("edit_index", -1);
            getIntent().removeExtra("edit_serial");
            getIntent().removeExtra("edit_index");
            editOnlyMode = true;                      // सूची नहीं दिखानी: सिर्फ़ इस कस्टमर का Edit वाला पन्ना
            findViewById(android.R.id.content).setVisibility(View.INVISIBLE);
            getWindow().getDecorView().post(() -> {
                Customer found = (ei >= 0 && ei < all.size()) ? all.get(ei) : null;
                if (found == null) for (Customer x : all) {
                    if (UnifiedSearch.norm(x.rsn).equals(sn) || UnifiedSearch.norm(x.stb).equals(sn)
                            || UnifiedSearch.norm(x.odu).equals(sn)) { found = x; break; }
                }
                if (found == null) {
                    Toast.makeText(this, "Customer not found", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    showEdit(found, false);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        WhatsAppSendService.appVisible = true;
        OfferPhoto.screen = "red";
        WhatsAppSendService.returnTo = RedDataActivity.class;
        WhatsAppSendService.warnIfOff(this);
        if (singleSend != null) {
            if (WhatsAppSendService.result == 1) markSent(singleSend);
            else if (WhatsAppSendService.result == 3) {
                singleSend.waSent = "Not on WhatsApp";
                saveData();
                applyFilter();
            }
            singleSend = null;
        }
        rebuildDevIndex();
        if (searchGestures != null) searchGestures.reset();
        if (adapter != null) adapter.notifyDataSetChanged();
        finishPendingCall();
        if (waActive && waOpened) {
            waOpened = false;
            if (waAuto) autoNext();
            else { markSent(waQueue.get(waIndex - 1)); showNext(); }
        }
    }

    @Override
    protected void onPause() {
        if (editCommit != null) editCommit.run();     // एडिट खुला हो तो अभी तक का सब सेव
        WhatsAppSendService.appVisible = false;
        if (linkDirty) { saveHandler.removeCallbacks(linkWriter); linkWriter.run(); }
        super.onPause();
    }

    // manual mode: ask before opening the next chat
    void showNext() {
        if (waIndex >= waQueue.size()) {
            finishQueue();
            Toast.makeText(this, "All messages done ✅", Toast.LENGTH_LONG).show();
            return;
        }
        Customer c = waQueue.get(waIndex);
        new AlertDialog.Builder(this)
                .setTitle("Next: " + (waIndex + 1) + " of " + waQueue.size())
                .setMessage(c.name + "\n" + c.mobile)
                .setCancelable(false)
                .setPositiveButton("Open WhatsApp", (d, w) -> openQueued())
                .setNeutralButton("Skip", (d, w) -> { waIndex++; showNext(); })
                .setNegativeButton("Stop", (d, w) -> finishQueue())
                .show();
    }

    // auto mode: back in the app after a send attempt
    void autoNext() {
        Customer c = waQueue.get(waIndex - 1);
        int r = WhatsAppSendService.result;
        if (r == 1 || r == 4) {                          // भेजें दब गया: याद रखो कि इसे भेज दिया
            markSent(c);
        } else if (r == 3) {                             // नंबर WhatsApp पर नहीं है: Cancel दब चुका, इसे याद रखो और आगे बढ़ो
            c.waSent = "Not on WhatsApp";
            saveData();
            applyFilter();
            Toast.makeText(this, c.name + ": not on WhatsApp, skipped", Toast.LENGTH_SHORT).show();
        } else {                                         // Send नहीं मिला: रुके बिना अगला (इसे अगली बार फिर मौका मिलेगा)
            Toast.makeText(this, c.name + ": Send not found, skipped", Toast.LENGTH_SHORT).show();
        }
        showCountdown();
    }

    void showCountdown() {
        if (waIndex >= waQueue.size()) {
            finishQueue();
            Toast.makeText(this, "All messages done ✅", Toast.LENGTH_LONG).show();
            return;
        }
        final Customer next = waQueue.get(waIndex);
        long now = System.currentTimeMillis();
        long gap = waDelay() * 1000L;
        if (waEndMs > 0 && now + gap > waEndMs) {                // तय समय पूरा: बाक़ी अगली बार वहीं से
            int rest = waQueue.size() - waIndex;
            finishQueue();
            new AlertDialog.Builder(this)
                    .setTitle("Time is up")
                    .setMessage(rest + " customers are still pending. Press Send all again later - it continues from the next one.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        countdown("Done " + waIndex + " of " + waQueue.size(), "Next: " + next.name, now + gap, this::openQueued);
    }

    // target समय तक गिनती दिखाओ, फिर काम चलाओ (Stop दबाने पर कतार बंद)
    void countdown(String title, final String what, final long targetMs, final Runnable then) {
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(" ")
                .setCancelable(false)
                .setNegativeButton("Stop", (x, w) -> finishQueue())
                .create();
        d.show();
        uiHandler.post(new Runnable() {
            @Override public void run() {
                long left = targetMs - System.currentTimeMillis();
                if (left <= 0) {
                    d.dismiss();
                    then.run();
                    return;
                }
                d.setMessage(what + " in " + fmt((left + 999) / 1000) + "\nKeep the screen on.");
                uiHandler.postDelayed(this, 1000);
            }
        });
    }

    void editMessage() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(8);
        et.setGravity(Gravity.TOP);
        et.setText(template());
        et.setSelection(et.getText().length());

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpx(16), dpx(8), dpx(16), 0);
        TextView hint = new TextView(this);
        hint.setTextSize(13);
        hint.setText("Write or change the message below - it saves automatically when you go Back. "
                + "Tap a button to insert a field where the cursor is. A line whose field is empty for a customer is skipped.");
        box.addView(hint);

        String[][] fields = {{"Name", "{NAME}"}, {"Father", "{FATHER}"}, {"Village", "{VILLAGE}"},
                {"Address", "{NEAR}"}, {"Mobile", "{MOBILE}"}, {"Work Order", "{WO}"},
                {"All devices", "{DEVICES}"}, {"IDU", "{IDU}"}, {"STB", "{STB}"}, {"ODU", "{ODU}"}, {"C6", "{C6}"}};
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] f : fields) {
            TextView t = new TextView(this);
            t.setText("+ " + f[0]);
            t.setTextSize(13);
            t.setTextColor(Color.WHITE);
            t.setBackground(roundBg(0xFF6B5CE7, dpx(14)));
            t.setPadding(dpx(12), dpx(7), dpx(12), dpx(7));
            t.setOnClickListener(v -> {
                int p = Math.max(0, et.getSelectionStart());
                et.getText().insert(p, f[1]);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dpx(6);
            chips.addView(t, lp);
        }
        hs.addView(chips);
        box.addView(hs, shLp(-1, -2, 0, dpx(10), 0, dpx(6)));
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));

        TextView prev = new TextView(this);
        prev.setText("👁 Preview with a real customer");
        prev.setTextSize(14);
        prev.setTextColor(0xFF6B5CE7);
        prev.setPadding(0, dpx(12), 0, dpx(6));
        prev.setOnClickListener(v -> {
            Customer sample = null;
            for (Customer c : all) if (!c.father.isEmpty() || !devicesOf(c).isEmpty()) { sample = c; break; }
            if (sample == null) { sample = new Customer(); sample.name = "Sample Customer"; sample.mobile = "9999999999"; }
            new AlertDialog.Builder(this).setTitle("Preview")
                    .setMessage(fillTemplate(et.getText().toString(), sample))
                    .setPositiveButton("OK", null).show();
        });
        box.addView(prev);

        // मैसेज बटन के अंदर ही फ़ोटो चुनने, देखने और हटाने का सीधा फंक्शन
        LinearLayout photoBox = new LinearLayout(this);
        photoBox.setOrientation(LinearLayout.VERTICAL);
        photoBox.setBackground(roundBg(0xFF242636, dpx(14)));
        photoBox.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));

        TextView pickPhotoBtn = new TextView(this);
        pickPhotoBtn.setText("🖼  मैसेज के साथ जाने वाली फ़ोटो चुनें / बदलें");
        pickPhotoBtn.setTextSize(14);
        pickPhotoBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        pickPhotoBtn.setTextColor(Color.WHITE);
        pickPhotoBtn.setGravity(Gravity.CENTER);
        pickPhotoBtn.setBackground(roundBg(0xFF2563EB, dpx(12)));
        pickPhotoBtn.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));
        pickPhotoBtn.setOnClickListener(v -> {
            try {
                OfferPhoto.screen = "red";
                Intent pi = new Intent(Intent.ACTION_GET_CONTENT);
                pi.setType("image/*");
                pi.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg", "image/png"});
                startActivityForResult(Intent.createChooser(pi, "फ़ोटो चुनिए"), REQ_OFFER_PHOTO);
            } catch (Exception ex) {
                Toast.makeText(this, "गैलरी नहीं खुल सकी", Toast.LENGTH_SHORT).show();
            }
        });
        photoBox.addView(pickPhotoBtn, new LinearLayout.LayoutParams(-1, -2));

        rdOfferThumb = new android.widget.ImageView(this);
        rdOfferThumb.setAdjustViewBounds(true);
        rdOfferThumb.setMaxHeight(dpx(150));
        rdOfferThumb.setVisibility(View.GONE);
        photoBox.addView(rdOfferThumb, shLp(-2, -2, 0, dpx(8), 0, 0));

        rdOfferStatus = new TextView(this);
        rdOfferStatus.setTextSize(13);
        rdOfferStatus.setTextColor(0xFFB9BCD0);
        rdOfferStatus.setPadding(dpx(2), dpx(6), dpx(2), dpx(2));
        rdOfferStatus.setOnClickListener(v -> {
            OfferPhoto.screen = "red";
            if (OfferPhoto.has(this)) {
                OfferPhoto.remove(this);
                refreshRdOfferPhoto();
                Toast.makeText(this, "फ़ोटो हटा दी गई (अब सिर्फ़ मैसेज जाएगा)", Toast.LENGTH_SHORT).show();
            }
        });
        photoBox.addView(rdOfferStatus, new LinearLayout.LayoutParams(-1, -2));
        refreshRdOfferPhoto();
        box.addView(photoBox, shLp(-1, -2, 0, dpx(10), 0, dpx(4)));

        // वेबसाइट का लिंक: हर मैसेज के साथ आख़िर में अपने-आप जुड़कर जाएगा
        TextView linkTitle = new TextView(this);
        linkTitle.setText("🔗  वेबसाइट का लिंक (हर मैसेज के साथ)");
        linkTitle.setTextSize(15);
        linkTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        linkTitle.setPadding(0, dpx(14), 0, dpx(4));
        box.addView(linkTitle);
        final EditText etLink = new EditText(this);
        etLink.setHint("https://... (ख़ाली छोड़ें तो लिंक नहीं जाएगा)");
        etLink.setSingleLine(true);
        etLink.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        etLink.setText(websiteLink());
        box.addView(etLink, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("✏ Message")
                .setView(sv)
                .create();
        // koi Save/Reset button nahi: Back dabane ya bahar tap karne par message apne-aap save ho jata hai
        dlg.setOnDismissListener(d -> {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("wa_link", etLink.getText().toString().trim()).apply();
            String t = et.getText().toString();
            if (t.trim().isEmpty()) return;          // khali message kabhi save nahi hota
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("wa_msg3", t).apply();
        });
        dlg.show();
    }

    // ---------- Call ----------
    Customer pendingCallCustomer = null;
    long pendingCallTime = 0;
    boolean callStarted = false;
    final java.util.HashMap<String, String> devIdx = new java.util.HashMap<>();   // RSN -> "IDU 85" (All Devices में मौजूद)

    static int toInt(String t) {
        try { return Integer.parseInt(t.trim()); } catch (Exception e) { return 0; }
    }

    void rebuildDevIndex() {
        devIdx.clear();
        try {
            DeviceStore ds = new DeviceStore(this);
            for (String t : new String[]{"IDU", "STB", "ODU"}) {
                java.util.List<String> l = ds.list(t);
                for (int i = 0; i < l.size(); i++) if (!l.get(i).isEmpty()) devIdx.put(l.get(i), t + " " + (i + 1));
            }
        } catch (Exception ignored) { }
    }

    // इस कस्टमर के कौन-से डिवाइस हमारे All Devices में मौजूद हैं (काउंटिंग नंबर के साथ)
    String haveText(Customer c) {
        StringBuilder sb = new StringBuilder();
        for (String raw : new String[]{c.rsn, c.stb, c.odu}) {
            if (raw == null) continue;
            for (String part : raw.trim().split("[\\s,;]+")) {
                String hit = devIdx.get(UnifiedSearch.norm(part));
                if (hit != null) { if (sb.length() > 0) sb.append(" · "); sb.append(hit); }
            }
        }
        return sb.length() == 0 ? "" : "Have: " + sb;
    }

    void callCustomer(Customer c) {
        pendingCallCustomer = c;
        pendingCallTime = System.currentTimeMillis();
        callStarted = false;
        callNumber(c.mobile);
    }

    // कॉल से लौटकर: कॉल-लॉग देखो। 0 सेकंड = घंटी बजी / मिस कॉल मारकर काट दी, उससे ज़्यादा = बात हुई
    void finishPendingCall() {
        if (pendingCallCustomer == null || !callStarted) return;
        final Customer c = pendingCallCustomer;
        final long since = pendingCallTime;
        pendingCallCustomer = null;
        callStarted = false;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            int dur = -1;
            if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
                String last10 = c.mobile.replaceAll("\\D", "");
                if (last10.length() > 10) last10 = last10.substring(last10.length() - 10);
                try (android.database.Cursor cur = getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                        new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.TYPE,
                                android.provider.CallLog.Calls.DURATION},
                        android.provider.CallLog.Calls.DATE + ">=?", new String[]{String.valueOf(since - 3000)},
                        android.provider.CallLog.Calls.DATE + " DESC")) {
                    while (cur != null && cur.moveToNext()) {
                        String num = cur.getString(0) == null ? "" : cur.getString(0).replaceAll("\\D", "");
                        if (cur.getInt(1) == android.provider.CallLog.Calls.OUTGOING_TYPE && num.endsWith(last10)) {
                            dur = cur.getInt(2);
                            break;
                        }
                    }
                } catch (Exception ignored) { }
            }
            c.calls++;
            if (dur > 0) c.callOk++;
            saveData();
            applyFilter();
            Toast.makeText(this, dur > 0 ? "Call connected (" + dur + " sec) - call #" + c.calls
                    : dur == 0 ? "Not connected (rang / missed call) - call #" + c.calls
                    : "Call counted - call #" + c.calls, Toast.LENGTH_SHORT).show();
        }, 900);
    }

    void callNumber(String raw) {
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() > 10) digits = digits.substring(digits.length() - 10);
        if (digits.length() != 10) {
            Toast.makeText(this, "Invalid mobile number", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingNumber = digits;
        // पहली बार कॉल-लॉग पढ़ने की अनुमति भी माँगो (कॉल जुड़ी या नहीं, यह पहचानने के लिए)
        boolean wantLog = checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED
                && !getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("asked_calllog", false);
        if (wantLog) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("asked_calllog", true).apply();
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALL_LOG}, REQ_CALL);
            return;
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            callStarted = true;
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:+91" + digits)));
        } else {
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_CALL && pendingNumber != null) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            callStarted = true;
            startActivity(new Intent(ok ? Intent.ACTION_CALL : Intent.ACTION_DIAL,
                    Uri.parse("tel:+91" + pendingNumber)));
            pendingNumber = null;
        }
    }

    // ---------- List adapter ----------
    // बाएँ कॉलम में लिखने लायक़ चौड़ाई (स्क्रीन - किनारे - कार्ड की पैडिंग - पट्टी - दाएँ बटन)
    float leftColumnPx() {
        return getResources().getDisplayMetrics().widthPixels - dpx(20 + 24 + 14 + 78 + 8 + 8);
    }

    // टेक्स्ट को दी हुई चौड़ाई में एक लाइन में बैठाने के लिए अक्षर का साइज (max से min तक घटाकर) तय करता है
    void fitText(TextView tv, CharSequence t, float availPx, float maxSp, float minSp) {
        android.text.TextPaint p = new android.text.TextPaint(tv.getPaint());
        float sd = getResources().getDisplayMetrics().scaledDensity;
        float sp = maxSp;
        while (sp > minSp) {
            p.setTextSize(sp * sd);
            if (p.measureText(t.toString()) <= availPx) break;
            sp -= 0.5f;
        }
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
    }

    // RSN डिब्बे की एक पंक्ति: बिंदु + "IDU RSN" बाईं तरफ़, पूरा नंबर दाईं तरफ़ (जगह कम हो तो अक्षर अपने-आप छोटे), Done हो तो ✔
    void addRsnCell(LinearLayout box, String label, String value, int dot, boolean done) {
        if (box.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(0xFF3A3D5C);
            box.addView(line, new LinearLayout.LayoutParams(-1, dpx(1)));
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, dpx(7), 0, dpx(7));

        TextView h = new TextView(this);
        h.setText("●  " + label);
        h.setTextSize(10);
        h.setTextColor(0xFFB4B6CC);
        h.setSingleLine(true);
        SpannableString sp = new SpannableString("●  " + label);
        sp.setSpan(new ForegroundColorSpan(dot), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        h.setText(sp);
        row.addView(h, new LinearLayout.LayoutParams(-2, -2));

        TextView n = new TextView(this);
        n.setText(value);
        n.setTypeface(null, android.graphics.Typeface.BOLD);
        n.setTextColor(Color.WHITE);
        n.setSingleLine(true);
        n.setGravity(android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL);
        // पूरा नंबर दिखे: जगह के हिसाब से अक्षर का साइज नापकर छोटा करो
        float labelPx = new android.text.TextPaint(h.getPaint()).measureText("●  " + label) * 1.0f;
        float avail = leftColumnPx() - dpx(20) - labelPx - dpx(done ? 24 : 12) - dpx(8);
        fitText(n, value, avail, 14, 8);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.leftMargin = dpx(8);
        row.addView(n, np);

        if (done) {
            TextView ck = new TextView(this);
            ck.setText("✔");
            ck.setTextSize(13);
            ck.setTextColor(0xFF2ECC71);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.leftMargin = dpx(4);
            row.addView(ck, cp);
        }
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = LayoutInflater.from(RedDataActivity.this).inflate(R.layout.rd_item_customer, parent, false);
            final Customer c = shown.get(i);
            final boolean done = c.isDone(), pending = c.isPending();
            int sc = c.statusColor();
            int accent = sc != 0 ? sc : 0xFF3A3D5C;
            int accent2 = pending ? 0xFF60A5FA : accent;           // Pending की पट्टी नीली (Blue)

            // ---- कार्ड: गहरा नीला, किनारी स्टेटस के रंग की ----
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF1B1C30, 0xFF15162A});
            gd.setCornerRadius(dpx(24));
            gd.setStroke(dpx(2), (accent & 0x00FFFFFF) | 0x99000000);
            v.findViewById(R.id.card).setBackground(gd);

            // ---- बाईं रंगीन पट्टी ----
            GradientDrawable sg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{accent, accent2});
            sg.setCornerRadius(dpx(3));
            v.findViewById(R.id.statusStrip).setBackground(sg);

            // ---- WO: नंबर की गोली (स्टेटस के रंग की) ----
            TextView wo = v.findViewById(R.id.tvSub2);
            wo.setText("WO: " + c.id);
            wo.setTextColor(accent);
            wo.setBackground(roundBg((accent & 0x00FFFFFF) | 0x33000000, dpx(16)));
            wo.setVisibility(c.id.isEmpty() ? View.GONE : View.VISIBLE);

            // ---- ऊपर दाएँ: ✓ WO Done / ⏱ WO Pending (बाक़ी स्टेटस का अपना नाम) ----
            TextView stt = v.findViewById(R.id.tvStatus);
            String stText;
            int stColor;
            if (done) { stText = "WO Done"; stColor = 0xFF2ECC71; }
            else if (pending) { stText = "WO Pending"; stColor = 0xFF3B82F6; }
            else { stText = c.status.trim(); stColor = accent; }
            stt.setText(stText.isEmpty() ? "" : "💬  " + stText);
            stt.setTextColor(stColor);
            GradientDrawable pg = roundBg((stColor & 0x00FFFFFF) | 0x1A000000, dpx(16));
            pg.setStroke(dpx(2), stColor);
            stt.setBackground(pg);
            stt.setVisibility(stText.isEmpty() ? View.GONE : View.VISIBLE);

            // ---- नाम, पिता, गाँव + मोबाइल ----
            float leftPx = leftColumnPx();
            TextView tnm = v.findViewById(R.id.tvName);
            tnm.setText(c.name);
            fitText(tnm, c.name, leftPx, 20, 12);                   // नाम एक ही लाइन में, लंबा हो तो अक्षर छोटे
            TextView tf = v.findViewById(R.id.tvFather);
            tf.setText("👤 " + c.father);
            tf.setVisibility(c.father.isEmpty() ? View.GONE : View.VISIBLE);
            TextView tloc = v.findViewById(R.id.tvSub1);
            String locTxt = "📍 " + c.village + "   📱 " + c.mobile;
            tloc.setText(locTxt);
            fitText(tloc, locTxt, leftPx, 13, 9);

            String tk = c.kind();

            // ---- RSN का डिब्बा: IDU RSN | STB RSN | ODU RSN (जो हैं सिर्फ़ वही; Done हो तो ✓) ----
            LinearLayout box = v.findViewById(R.id.rsnBox);
            box.removeAllViews();
            String vIdu = c.hasIdu() ? c.rsn : "";
            String vStb = c.hasStb() ? (tk.equals("STB") ? c.rsn : c.stb) : "";
            String vOdu = c.hasOdu() ? ((tk.equals("ODU") || tk.equals("C6")) ? c.rsn : c.odu) : "";
            if (!vIdu.isEmpty()) addRsnCell(box, "IDU RSN", vIdu, 0xFFFFA726, c.retIdu());
            if (!vStb.isEmpty()) addRsnCell(box, "STB RSN", vStb, 0xFFA78BFA, c.retStb());
            if (!vOdu.isEmpty()) addRsnCell(box, (tk.equals("C6") ? "C6" : "ODU") + " RSN", vOdu, 0xFF45C4D6, c.retOdu());
            GradientDrawable bg = roundBg(0xFF1F2038, dpx(16));
            bg.setStroke(dpx(1), 0xFF3A3D5C);
            box.setBackground(bg);
            box.setVisibility(box.getChildCount() == 0 ? View.GONE : View.VISIBLE);

            // ---- All Devices में जो डिवाइस मिले उनका काउंटिंग नंबर ----
            final String have = haveText(c);
            TextView tn = v.findViewById(R.id.tvNear);
            String note = SendNotes.get(RedDataActivity.this, c.mobile);
            if (note.isEmpty() && "Not on WhatsApp".equals(c.waSent)) note = SendNotes.NOT_ON_WA;
            String below = have.isEmpty() ? "" : "✔ " + have;
            if (!note.isEmpty()) below += (below.isEmpty() ? "" : "\n") + "⚠ " + note;
            tn.setSingleLine(false);
            tn.setMaxLines(4);
            tn.setText(below);
            tn.setVisibility(below.isEmpty() ? View.GONE : View.VISIBLE);

            // ---- Call और WhatsApp: बटन पर उनकी गिनती भी ----
            View callBtn = v.findViewById(R.id.btnCall);
            ((TextView) v.findViewById(R.id.tvCallCount)).setText(c.calls > 0 ? String.valueOf(c.calls) : "");
            callBtn.setOnClickListener(x -> callCustomer(c));
            View wa = v.findViewById(R.id.btnWa);
            GradientDrawable wg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1F4A45, 0xFF1A3340});
            wg.setCornerRadius(dpx(14));
            wg.setStroke(dpx(1), 0x882ECC71);
            wa.setBackground(wg);
            ((TextView) v.findViewById(R.id.tvWaCount)).setText(c.waCount > 0 ? String.valueOf(c.waCount) : "");
            boolean hasWa = waNumber(c.mobile) != null;
            wa.setVisibility(hasWa ? View.VISIBLE : View.GONE);
            wa.setOnClickListener(x -> {
                if (WhatsAppSendService.needPhoto(RedDataActivity.this)) return;
                final boolean auto = WhatsAppSendService.isEnabled();
                waActive = false;
                waAuto = false;
                waOpened = false;
                if (auto) {
                    WhatsAppSendService.begin(waNumber(c.mobile));
                    singleSend = c;
                } else {
                    WhatsAppSendService.warnIfOff(RedDataActivity.this);
                }
                if (openWhatsApp(c, auto)) {
                    if (!auto) markSent(c);
                } else if (auto) {
                    WhatsAppSendService.cancel();
                    singleSend = null;
                }
            });

            // swipe की हालत reset और रिसाइकल-बिन से delete जोड़ना
            v.findViewById(R.id.card).setTranslationX(0f);
            v.findViewById(R.id.binLayer).setVisibility(View.INVISIBLE);
            View.OnClickListener del = x -> deleteCustomer(c);
            v.findViewById(R.id.binLeft).setOnClickListener(del);
            v.findViewById(R.id.binRight).setOnClickListener(del);
            return v;
        }
    }

    // गाँव की पंक्ति का कार्ड: All Devices के सीरियल नंबर वाली पंक्ति जैसा (ग्रेडिएंट + किनारी + गोल कोने)
    private GradientDrawable villageCard(int top, int bottom, int stroke) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dpx(16));
        g.setStroke(dpx(1), stroke);
        return g;
    }

    private LinearLayout.LayoutParams villageLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dpx(14), 0, dpx(14), dpx(8));
        return lp;
    }

    // ---------- प्रोफ़ाइल फ़ोटो: दबाए रखो / डबल टैप = 4 विकल्प ----------
    @SuppressLint("ClickableViewAccessibility")
    void attachProfileMenu() {
        View p = findViewById(R.id.imgProfile);
        p.setOnLongClickListener(v -> { showProfileMenu(); return true; });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { showProfileMenu(); return true; }
        });
        p.setOnTouchListener((v, ev) -> { gd.onTouchEvent(ev); return false; });
    }

    void showProfileMenu() { showShareSheet(); }

    void showShareChoice() {
        shareFile(true);
    }

    void shareFile(boolean excel) {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            byte[] data;
            String mime, name;
            if (excel) {
                data = buildXlsx();
                mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                name = "customer_list_" + stamp + ".xlsx";
            } else {
                data = buildHtml().getBytes("UTF-8");
                mime = "text/html";
                name = "customer_list_" + stamp + ".html";
            }
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            File f = new File(dir, name);
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(data);
            fo.close();
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType(mime);
            s.putExtra(Intent.EXTRA_STREAM, uri);
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, "Share via"));
        } catch (Exception e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- सर्च बॉक्स में डबल टैप = स्कैनर (RSN / सीरियल नंबर) ----------
    @SuppressLint("ClickableViewAccessibility")
    void attachDoubleTapScan(EditText field) {
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
                scanSerial();
                return true;
            }
        });
        // false लौटाने से एक टैप पर सामान्य टाइपिंग चलती रहती है
        field.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            return false;
        });
    }

    void scanSerial() {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .enableAutoZoom()
                .build();
        GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this, options);
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    String raw = barcode.getRawValue();
                    String serial = extractSerial(raw);
                    if (serial.isEmpty()) {
                        Toast.makeText(this, "No serial number found - scan again",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String sn = UnifiedSearch.norm(serial);
                    for (Customer x : all) {
                        if (UnifiedSearch.norm(x.rsn).equals(sn) || UnifiedSearch.norm(x.stb).equals(sn)
                                || UnifiedSearch.norm(x.odu).equals(sn)) {
                            search.setText(serial);      // पॉपअप नहीं: सीधे सर्च में दिखाओ
                            return;
                        }
                    }
                    showDeviceCard(serial, true);
                })
                .addOnFailureListener(e -> {
                    if (ScanErrors.isCancel(e)) return;           // बैक दबाया: कोई संदेश नहीं
                    Toast.makeText(this, "Could not open scanner: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    // हर तरह का सीरियल: पहले R से शुरू होने वाला RSN (अंक के साथ); न मिले तो ODU/IDU/STB शब्द
    // छोड़कर पहला ऐसा शब्द जिसमें अंक हों और 5+ अक्षर हों; वह भी न मिले तो पूरा स्कैन किया टेक्स्ट
    static String extractSerial(String text) {
        if (text == null) return "";
        String[] parts = text.toUpperCase(Locale.ROOT).split("[^A-Z0-9]+");
        for (String part : parts) {
            if (part.startsWith("R") && part.matches(".*\\d.*")) return part;
        }
        for (String part : parts) {
            if (part.length() >= 5 && part.matches(".*\\d.*")) return part;
        }
        return text.trim();
    }

    // =====================================================================
    //  Share & Import sheet  +  scanned-device customer card (with barcode)
    // =====================================================================
    static final String[] C128 = {
            "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212",
            "221213", "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221",
            "223211", "221132", "221231", "213212", "223112", "312131", "311222", "321122", "321221",
            "312212", "322112", "322211", "212123", "212321", "232121", "111323", "131123", "131321",
            "112313", "132113", "132311", "211313", "231113", "231311", "112133", "112331", "132131",
            "113123", "113321", "133121", "313121", "211331", "231131", "213113", "213311", "213131",
            "311123", "311321", "331121", "312113", "312311", "332111", "314111", "221411", "431111",
            "111224", "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
            "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111", "111242",
            "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
            "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311",
            "113141", "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
    };

    // Code 128-B: returns bar(true)/space(false) modules for the text
    static boolean[] code128Modules(String text) {
        ArrayList<Integer> vals = new ArrayList<>();
        vals.add(104);
        long sum = 104;
        int pos = 1;
        for (char ch : text.toCharArray()) {
            int v = (ch >= 32 && ch <= 126) ? ch - 32 : 0;
            vals.add(v);
            sum += (long) v * pos++;
        }
        vals.add((int) (sum % 103));
        vals.add(106);
        ArrayList<Boolean> m = new ArrayList<>();
        for (int v : vals) {
            String p = C128[v];
            boolean bar = true;
            for (int i = 0; i < p.length(); i++) {
                int w = p.charAt(i) - '0';
                for (int k = 0; k < w; k++) m.add(bar);
                bar = !bar;
            }
        }
        boolean[] r = new boolean[m.size()];
        for (int i = 0; i < r.length; i++) r[i] = m.get(i);
        return r;
    }

    static class BarcodeView extends View {
        final boolean[] mods;
        final android.graphics.Paint paint = new android.graphics.Paint();
        BarcodeView(Context c, boolean[] m) {
            super(c);
            mods = m;
            paint.setColor(Color.BLACK);
            paint.setAntiAlias(false);
        }
        @Override
        protected void onDraw(android.graphics.Canvas cv) {
            int quiet = 4;
            float unit = (float) getWidth() / (mods.length + quiet * 2);
            int i = 0;
            while (i < mods.length) {
                if (!mods[i]) { i++; continue; }
                int j = i;
                while (j < mods.length && mods[j]) j++;
                cv.drawRect((quiet + i) * unit, 0, (quiet + j) * unit, getHeight(), paint);
                i = j;
            }
        }
    }

    static String norm(String x) {
        return x == null ? "" : x.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    static class Hit { Customer c; String label = ""; }

    Hit findByDevice(String serial) {
        String s = norm(serial);
        if (s.isEmpty()) return null;
        for (Customer c : all) {
            String[] nums = {c.rsn, c.stb, c.odu};
            for (int k = 0; k < 3; k++) {
                if (!nums[k].isEmpty() && norm(nums[k]).equals(s)) {
                    Hit h = new Hit();
                    h.c = c;
                    String kind = kindOf(nums[k]);
                    if (kind.isEmpty()) {
                        if (k == 1) kind = "STB";
                        else if (k == 2) kind = oduLabel(c.odu, c.type);
                        else kind = c.type.isEmpty() ? "DEVICE" : c.type.toUpperCase(Locale.ROOT);
                    }
                    h.label = kind;
                    return h;
                }
            }
        }
        return null;
    }

    // all devices a customer has: {label, number}
    ArrayList<String[]> devicesOf(Customer c) {
        ArrayList<String[]> r = new ArrayList<>();
        if (!c.rsn.isEmpty()) {
            String k = kindOf(c.rsn);
            if (k.isEmpty()) k = c.type.isEmpty() ? "RSN" : c.type.toUpperCase(Locale.ROOT);
            r.add(new String[]{k, c.rsn});
        }
        if (!c.stb.isEmpty() && !norm(c.stb).equals(norm(c.rsn))) r.add(new String[]{"STB", c.stb});
        if (!c.odu.isEmpty() && !norm(c.odu).equals(norm(c.rsn))) r.add(new String[]{oduLabel(c.odu, c.type), c.odu});
        return r;
    }

    static int devColor(String label) {
        if (label.equals("IDU")) return 0xFF8E7CFF;
        if (label.equals("STB")) return 0xFFFFB74D;
        if (label.equals("C6")) return 0xFFF58AB5;
        return 0xFF45C4D6;
    }

    private TextView shText(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, android.graphics.Typeface.BOLD);
        return v;
    }

    private LinearLayout.LayoutParams shLp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private TextView shButton(String t, int bg, int fg) {
        TextView b = shText(t, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(0.08f);
        b.setBackground(roundBg(bg, dpx(18)));
        b.setPadding(dpx(12), dpx(16), dpx(12), dpx(16));
        return b;
    }

    private void shInfoRow(LinearLayout parent, String label, String value, int color) {
        if (value == null || value.trim().isEmpty()) return;
        parent.addView(shText(label, 12, 0xFF8A8DA3, false), shLp(-2, -2, 0, dpx(10), 0, 0));
        TextView v = shText(value.trim(), 17, color, true);
        v.setTextIsSelectable(true);
        parent.addView(v, shLp(-2, -2, 0, dpx(2), 0, 0));
    }

    // ---------- device result card (scan or typed number) ----------
    void showDeviceCard(String serialIn, final boolean scanned) {
        final String serial = norm(serialIn);
        final Hit hit = findByDevice(serial);
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        GradientDrawable frame = roundBg(0xFF1C1D27, dpx(26));
        frame.setStroke(dpx(1), 0xFF34364A);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(frame);
        sv.setClipToOutline(true);
        sv.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dpx(20), dpx(24), dpx(20), dpx(18));
        sv.addView(root);

        TextView em = shText(hit != null ? "✅" : "❌", 50, Color.WHITE, false);
        em.setGravity(Gravity.CENTER);
        root.addView(em, shLp(-2, -2, 0, 0, 0, 0));
        TextView st = shText(hit != null ? "This device is in your list" : "This device is not in your list",
                20, hit != null ? 0xFF2ECC71 : 0xFFFF4D4D, true);
        st.setGravity(Gravity.CENTER);
        root.addView(st, shLp(-2, -2, 0, dpx(6), 0, 0));

        if (hit != null) {
            TextView chip = shText(hit.label, 15, 0xFFE6E1FF, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(roundBg(0xFF2F2A6B, dpx(20)));
            chip.setPadding(dpx(22), dpx(8), dpx(22), dpx(8));
            root.addView(chip, shLp(-2, -2, 0, dpx(14), 0, 0));
        }

        root.addView(shText("Serial number (RSN)", 13, 0xFFA0A3B8, false), shLp(-2, -2, 0, dpx(16), 0, 0));
        TextView sn = shText(serial, 23, Color.WHITE, true);
        sn.setGravity(Gravity.CENTER);
        sn.setTextIsSelectable(true);
        root.addView(sn, shLp(-2, -2, 0, dpx(6), 0, 0));

        // barcode (white rounded box)
        LinearLayout bx = new LinearLayout(this);
        bx.setBackground(roundBg(Color.WHITE, dpx(16)));
        bx.setPadding(dpx(16), dpx(14), dpx(16), dpx(14));
        bx.addView(new BarcodeView(this, code128Modules(serial)), new LinearLayout.LayoutParams(-1, dpx(64)));
        root.addView(bx, shLp(-1, -2, 0, dpx(14), 0, 0));

        if (hit != null) {
            final Customer c = hit.c;
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(roundBg(0xFF242636, dpx(18)));
            panel.setPadding(dpx(18), dpx(14), dpx(18), dpx(16));

            panel.addView(shText("CUSTOMER DETAILS", 12, 0xFF8A8DA3, true));
            String nm = c.name.isEmpty() ? "Unnamed customer" : c.name;
            TextView big = shText(nm, 22, Color.WHITE, true);
            panel.addView(big, shLp(-2, -2, 0, dpx(6), 0, 0));

            String place = c.village.trim();
            if (!c.near.trim().isEmpty()) place = place.isEmpty() ? c.near.trim() : place + ", " + c.near.trim();
            String sum = nm + (c.father.trim().isEmpty() ? "" : " (S/o " + c.father.trim() + ")")
                    + " has Jio AirFiber installed" + (place.isEmpty() ? "." : " at " + place + ".");
            TextView sm = shText(sum, 15, 0xFFB9BCD0, false);
            sm.setLineSpacing(0f, 1.15f);
            panel.addView(sm, shLp(-2, -2, 0, dpx(8), 0, 0));

            shInfoRow(panel, "Work Order No.", c.id, Color.WHITE);
            shInfoRow(panel, "Father Name", c.father, Color.WHITE);
            shInfoRow(panel, "Village / Location", c.village, Color.WHITE);
            shInfoRow(panel, "Near By / Full address", c.near, Color.WHITE);
            shInfoRow(panel, "Mobile Number", c.mobile, Color.WHITE);
            int sc = c.statusColor();
            shInfoRow(panel, "Status", c.status, sc != 0 ? sc : Color.WHITE);

            ArrayList<String[]> devs = devicesOf(c);
            if (!devs.isEmpty()) {
                panel.addView(shText("Devices", 12, 0xFF8A8DA3, false), shLp(-2, -2, 0, dpx(12), 0, 0));
                for (String[] d : devs) {
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(shText(d[0], 14, devColor(d[0]), true), new LinearLayout.LayoutParams(dpx(52), -2));
                    TextView num = shText(d[1], 16, norm(d[1]).equals(serial) ? Color.WHITE : 0xFFB9BCD0, true);
                    num.setTextIsSelectable(true);
                    row.addView(num, new LinearLayout.LayoutParams(0, -2, 1f));
                    panel.addView(row, shLp(-1, -2, 0, dpx(4), 0, 0));
                }
            }
            root.addView(panel, shLp(-1, -2, 0, dpx(14), 0, 0));

            if (!c.mobile.trim().isEmpty()) {
                final String mob = c.mobile.trim();
                TextView call = shButton("📞  CALL", 0xFF1F7A4C, Color.WHITE);
                call.setOnClickListener(v -> {
                    try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + mob))); }
                    catch (Exception e) { }
                });
                root.addView(call, shLp(-1, -2, 0, dpx(14), 0, 0));
            }
            TextView open = shButton("OPEN CUSTOMER", 0xFF2A2C3A, Color.WHITE);
            open.setOnClickListener(v -> { dlg.dismiss(); showEdit(c, false); });
            root.addView(open, shLp(-1, -2, 0, dpx(10), 0, 0));
        }

        TextView again = shButton("📷  SCAN AGAIN", 0xFF6B5CE7, Color.WHITE);
        again.setOnClickListener(v -> { dlg.dismiss(); scanSerial(); });
        root.addView(again, shLp(-1, -2, 0, dpx(16), 0, 0));

        TextView close = shText("Close", 17, 0xFFB9BCD0, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dpx(14), 0, dpx(6));
        close.setOnClickListener(v -> dlg.dismiss());
        root.addView(close, shLp(-1, -2, 0, dpx(4), 0, 0));

        dlg.setContentView(sv);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // ---------- Share & Import bottom sheet ----------
    private LinearLayout shTile(String emoji, String title, String sub, int stroke, int fill, final Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = roundBg(fill, dpx(22));
        g.setStroke(dpx(2), stroke);
        t.setBackground(g);
        t.setPadding(dpx(8), dpx(14), dpx(8), dpx(14));
        TextView e = shText(emoji, 34, Color.WHITE, false);
        e.setGravity(Gravity.CENTER);
        t.addView(e);
        TextView h = shText(title, 20, Color.WHITE, true);
        h.setGravity(Gravity.CENTER);
        t.addView(h, shLp(-2, -2, 0, dpx(6), 0, 0));
        TextView s = shText(sub, 13, 0xFFB9BCD0, false);
        s.setGravity(Gravity.CENTER);
        t.addView(s, shLp(-2, -2, 0, dpx(2), 0, 0));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private LinearLayout shChip(String label, int count) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        GradientDrawable g = roundBg(0xFF242636, dpx(18));
        g.setStroke(dpx(1), 0xFF34364A);
        c.setBackground(g);
        c.setPadding(dpx(6), dpx(14), dpx(6), dpx(14));
        TextView a = shText(label, 18, Color.WHITE, true);
        a.setGravity(Gravity.CENTER);
        c.addView(a);
        TextView b = shText(String.valueOf(count), 20, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        c.addView(b);
        return c;
    }

    void showShareSheet() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        float r = dpx(28);
        GradientDrawable top = new GradientDrawable();
        top.setColor(0xFF1C1D27);
        top.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});

        ScrollView sv = new ScrollView(this);
        sv.setBackground(top);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpx(20), dpx(10), dpx(20), dpx(18));
        sv.addView(root);

        View handle = new View(this);
        handle.setBackground(roundBg(0xFF3A3C50, dpx(3)));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dpx(44), dpx(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dpx(16);
        root.addView(handle, hp);

        root.addView(shText("Share & Import", 27, Color.WHITE, true));
        String date = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date());
        root.addView(shText("Red Data     " + all.size() + " customers     " + date, 14, 0xFFA0A3B8, false),
                shLp(-2, -2, 0, dpx(4), 0, 0));

        int idu = 0, stb = 0, odu = 0;
        for (Customer c : all) {
            for (String[] d : devicesOf(c)) {
                if (d[0].equals("IDU")) idu++;
                else if (d[0].equals("STB")) stb++;
                else if (d[0].equals("ODU") || d[0].equals("C6")) odu++;
            }
        }
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(shChip("IDU", idu), shLp(0, -2, 0, 0, dpx(5), 0));
        ((LinearLayout.LayoutParams) chips.getChildAt(0).getLayoutParams()).weight = 1f;
        chips.addView(shChip("STB", stb), shLp(0, -2, dpx(5), 0, dpx(5), 0));
        ((LinearLayout.LayoutParams) chips.getChildAt(1).getLayoutParams()).weight = 1f;
        chips.addView(shChip("ODU", odu), shLp(0, -2, dpx(5), 0, 0, 0));
        ((LinearLayout.LayoutParams) chips.getChildAt(2).getLayoutParams()).weight = 1f;
        root.addView(chips, shLp(-1, -2, 0, dpx(18), 0, 0));

        TextView l1 = shText("EXPORT & IMPORT", 13, 0xFFA0A3B8, true);
        l1.setLetterSpacing(0.06f);
        root.addView(l1, shLp(-2, -2, dpx(2), dpx(20), 0, 0));

        LinearLayout vBox = new LinearLayout(this);
        vBox.setOrientation(LinearLayout.VERTICAL);

        LinearLayout tExcel = shTile("📗", "Share Excel", "Red Data .xlsx", 0xFF2ECC71, 0xFF16301F,
                () -> { dlg.dismiss(); shareFile(true); });
        vBox.addView(tExcel, shLp(-1, -2, 0, dpx(10), 0, 0));

        LinearLayout tBackup = shTile("💾", "Share JSON Backup", "Full Red Data .json", 0xFF38BDF8, 0xFF12293F,
                () -> { dlg.dismiss(); shareJsonBackup(); });
        vBox.addView(tBackup, shLp(-1, -2, 0, dpx(10), 0, 0));

        LinearLayout tImport = shTile("📥", "Import", "JSON or Excel (.xlsx)", 0xFF6B5CE7, 0xFF2C2866,
                () -> { dlg.dismiss(); pickExcel(); });
        vBox.addView(tImport, shLp(-1, -2, 0, dpx(10), 0, 0));

        root.addView(vBox, shLp(-1, -2, 0, 0, 0, 0));

        if (linkUri() != null) {
            TextView un = shText("🔗 Linked: " + linkName() + "  -  tap to unlink", 14, 0xFF8E9BFF, false);
            un.setGravity(Gravity.CENTER);
            un.setPadding(0, dpx(14), 0, dpx(4));
            un.setOnClickListener(v -> {
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("link_uri").apply();
                Toast.makeText(this, "File unlinked", Toast.LENGTH_SHORT).show();
                dlg.dismiss();
            });
            root.addView(un, shLp(-1, -2, 0, dpx(8), 0, 0));
        }


        TextView close = shText("Close", 17, 0xFFB9BCD0, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dpx(16), 0, dpx(6));
        close.setOnClickListener(v -> dlg.dismiss());
        root.addView(close, shLp(-1, -2, 0, dpx(6), 0, 0));

        dlg.setContentView(sv);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // ---------- Backup (JSON Share) ----------
    void shareJsonBackup() {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            byte[] data = toJson().toString(2).getBytes("UTF-8");
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            File f = new File(dir, "red_data_backup_" + stamp + ".json");
            try (FileOutputStream fo = new FileOutputStream(f)) { fo.write(data); }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("application/json");
            s.putExtra(Intent.EXTRA_STREAM, uri);
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, "Share JSON Backup"));
        } catch (Exception e) {
            Toast.makeText(this, "Backup share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Backup (JSON) ----------
    void startBackup() {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            pendingExport = toJson().toString(2).getBytes("UTF-8");
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "red_data_backup_" + stamp + ".json");
            startActivityForResult(i, REQ_SAVE);
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    static boolean isJsonFile(File f) throws Exception {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            int b;
            while ((b = in.read()) != -1) {
                if (b == 0xEF || b == 0xBB || b == 0xBF || b == ' ' || b == '\n' || b == '\r' || b == '\t') continue;
                return b == '[' || b == '{';
            }
        }
        return false;
    }

    ArrayList<Customer> parseJsonBackup(File f) throws Exception {
        pendingUri = null;                           // never link a JSON file (the link writes Excel)
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        }
        String txt = new String(bo.toByteArray(), "UTF-8").replace("\uFEFF", "").trim();
        JSONArray arr;
        if (txt.startsWith("{")) {
            arr = new JSONObject(txt).optJSONArray("customers");
            if (arr == null) throw new Exception("This JSON file is not a Red Data backup");
        } else {
            arr = new JSONArray(txt);
        }
        ArrayList<Customer> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Customer c = new Customer();
            c.id = o.optString("id"); c.name = o.optString("name");
            c.village = o.optString("village"); c.mobile = o.optString("mobile");
            c.rsn = o.optString("rsn"); c.type = o.optString("type");
            c.status = o.optString("status"); c.stb = o.optString("stb");
            c.father = o.optString("father"); c.near = o.optString("near");
            c.waSent = o.optString("wasent"); c.odu = o.optString("odu"); c.nos = o.optString("nos"); c.devBy = o.optString("devby"); c.calls = o.optInt("calls"); c.callOk = o.optInt("callok"); c.waCount = o.optInt("wacount");
            c.dIdu = o.optBoolean("didu"); c.dStb = o.optBoolean("dstb"); c.dOdu = o.optBoolean("dodu");
            if (!o.optString("uid").isEmpty()) c.uid = o.optString("uid");
            if (c.name.isEmpty() && c.mobile.isEmpty() && c.id.isEmpty() && c.rsn.isEmpty()) continue;
            out.add(c);
        }
        lastParsedOwn = true;                        // same format as the app saves: restore exactly
        return out;
    }
}
