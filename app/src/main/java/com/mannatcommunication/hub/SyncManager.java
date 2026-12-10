package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * सब फ़ोन में एक जैसा डेटा (Red Data + Jio + All Devices) - Firebase Firestore के ज़रिए।
 *
 * - हर ग्राहक / सूची का एक दस्तावेज़ (uid से); बदला हुआ ही भेजा जाता है, सारा नहीं।
 * - एक फ़ोन में बदलाव -> कुछ सेकंड में दूसरे फ़ोन में (ऐप खुला हो तो; बंद हो तो अगली बार खुलने पर)।
 * - दो फ़ोन में एक ही ग्राहक अलग-अलग बदला तो जो बाद में सेव हुआ (सर्वर के समय से) वही रहता है।
 * - सब काम एक ही पीछे के थ्रेड पर, ताकि आपस में टकराएँ नहीं।
 */
public final class SyncManager {

    public interface Done { void run(String error); }          // error == null यानी सफल

    private static SyncManager inst;

    public static synchronized SyncManager get(Context c) {
        if (inst == null) inst = new SyncManager(c.getApplicationContext());
        return inst;
    }

    private final Context app;
    private final SharedPreferences sp;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Runnable> uiListeners = new CopyOnWriteArrayList<>();
    private final List<ListenerRegistration> regs = new ArrayList<>();
    private final AtomicBoolean diffQueued = new AtomicBoolean(false);
    private final Map<String, Map<String, String>> known = new HashMap<>();
    private final Map<String, String> lastFp = new HashMap<>();
    private final Dataset[] sets;

    private FirebaseFirestore fs;
    private FirebaseAuth auth;
    private volatile boolean running = false;
    private volatile String status = "Sync बंद है";
    private volatile int started = 0;                    // दिखती हुई स्क्रीनें (ऐप आगे है या नहीं)
    private boolean callbacksRegistered = false;
    private int up = 0, down = 0;
    private long lastSyncAt = 0;

    private SyncManager(Context c) {
        app = c;
        sp = c.getSharedPreferences("sync_state", Context.MODE_PRIVATE);
        sets = new Dataset[]{new RedSet(), new JioSet(), new DevSet(), new PhoneSet()};
    }

    // ================= बाहर के लिए =================
    public boolean isConfigured() { return sp.getBoolean("enabled", false); }

    public String email() { return sp.getString("email", ""); }

    public String workspace() { return sp.getString("workspace", ""); }

    /** Engineers वाला हिस्सा चल सकता है? (Sync जुड़ा हो और Workspace ID भरी हो) */
    public boolean engineersReady() { return isConfigured() && !workspace().isEmpty(); }

    /** Workspace के नीचे का कोई भी Firestore collection (Engineers स्क्रीन के लिए) */
    public com.google.firebase.firestore.CollectionReference workspaceCol(String name) {
        if (fs == null) fs = FirebaseFirestore.getInstance();
        return col(name);
    }

    // ---------- इंजीनियरों के स्टेटस बदलाव का लॉग ----------
    private SharedPreferences logPrefs() { return app.getSharedPreferences("eng_log", Context.MODE_PRIVATE); }

    /** नए से पुराना: {n: ग्राहक, s: स्टेटस, b: किसने, t: समय} */
    public JSONArray engLog() {
        try {
            JSONArray all = new JSONArray(logPrefs().getString("log", "[]"));
            long cleared = logPrefs().getLong("clearedAt", 0);
            if (cleared == 0) return all;
            JSONArray keep = new JSONArray();                    // Clear के बाद की ही अपडेट दिखाओ; पुरानी कभी वापस नहीं आती
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                if (o != null && o.optLong("t") > cleared) keep.put(o);
            }
            return keep;
        } catch (Exception e) { return new JSONArray(); }
    }

    /** Recent Status Updates साफ़ करो: अब तक की सारी अपडेट हट जाती हैं और दोबारा नहीं दिखेंगी, सिर्फ़ नई आएँगी */
    public void engClear() {
        logPrefs().edit().putString("log", "[]").putLong("clearedAt", System.currentTimeMillis()).apply();
    }

    public int engNew() {
        long seen = logPrefs().getLong("seen", 0);
        JSONArray a = engLog();
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && a.optJSONObject(i).optLong("t") > seen) n++;
        return n;
    }

    public void engSeen() { logPrefs().edit().putLong("seen", System.currentTimeMillis()).apply(); }

    /** साझा Workspace का नाम ठीक है? (अक्षर, अंक, _ और - ; 3 से 40 अक्षर) */
    public static boolean validWorkspace(String w) { return w != null && w.matches("[A-Za-z0-9_-]{3,40}"); }

    // डेटा का रास्ता: Workspace हो तो workspaces/<ID>/red ..., न हो तो सीधे red ...
    private com.google.firebase.firestore.CollectionReference col(String name) {
        String w = workspace();
        if (w.isEmpty()) return fs.collection(name);
        return fs.collection("workspaces").document(w).collection(name);
    }

    public String status() {
        if (!isConfigured()) return "Sync बंद है";
        String t = lastSyncAt == 0 ? "-" : new SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(new Date(lastSyncAt));
        return status + "\nWorkspace: " + (workspace().isEmpty() ? "(सीधा)" : workspace()) + "\nअकाउंट: " + email() + "\nआख़िरी बदलाव: " + t + "\nभेजे: " + up + "   आए: " + down;
    }

    public void addUiListener(Runnable r) { if (!uiListeners.contains(r)) uiListeners.add(r); }

    public void removeUiListener(Runnable r) { uiListeners.remove(r); }

    private void notifyUi() {
        main.post(() -> { for (Runnable r : uiListeners) { try { r.run(); } catch (Exception ignored) { } } });
    }

    /** ऐप खुलते समय: पहले से जुड़ा हो तो चुपचाप चालू */
    public void startIfConfigured() {
        registerCallbacks();
        if (isConfigured() && !running) ex.execute(() -> { try { startInternal(); } catch (Exception e) { status = "Sync: " + msg(e); } });
    }

    /** पहली बार जोड़ना. upload = true: इस फ़ोन का डेटा क्लाउड में; false: क्लाउड का डेटा इस फ़ोन में (पुराना मिटकर) */
    public void connect(final String email, final String pass, final String workspace, final boolean upload, final Done done) {
        registerCallbacks();
        ex.execute(() -> {
            String err = null;
            try {
                stopInternal();
                sp.edit().putString("workspace", workspace == null ? "" : workspace.trim()).apply();
                auth = FirebaseAuth.getInstance();
                fs = FirebaseFirestore.getInstance();
                Tasks.await(auth.signInWithEmailAndPassword(email, pass), 40, TimeUnit.SECONDS);
                // नई शुरुआत
                for (Dataset d : sets) { known.put(d.name, new HashMap<>()); lastFp.remove(d.name); setLastTs(d.name, new Timestamp(0, 0)); saveKnown(d.name); }
                if (upload) {
                    pushAll();
                } else {
                    pullAll();
                }
                sp.edit().putString("email", email).putString("pass", pass).putBoolean("enabled", true).apply();
                startInternal();
            } catch (Exception e) {
                err = msg(e);
                stopInternal();
            }
            final String er = err;
            main.post(() -> done.run(er));
        });
    }

    public void sendPasswordReset(final String email, final Done done) {
        ex.execute(() -> {
            String err = null;
            try {
                String target = email == null ? "" : email.trim();
                if (target.isEmpty() && sp != null) {
                    target = sp.getString("email", "").trim();
                }
                if (target.isEmpty()) {
                    err = "ईमेल दर्ज करें";
                } else {
                    com.google.android.gms.tasks.Task<Void> resetTask =
                            FirebaseAuth.getInstance().sendPasswordResetEmail(target);
                    Tasks.await(resetTask, 30, TimeUnit.SECONDS);
                }
            } catch (Exception e) {
                err = msg(e);
            }
            final String er = err;
            main.post(() -> { if (done != null) done.run(er); });
        });
    }

    public void disconnect() {
        ex.execute(() -> {
            stopInternal();
            try { if (auth != null) auth.signOut(); } catch (Exception ignored) { }
            sp.edit().clear().apply();                  // (Workspace और लॉगिन भी साफ़)
            known.clear();
            lastFp.clear();
            status = "Sync बंद है";
        });
    }

    /** अभी के बदलाव तुरंत भेजो */
    public void syncNow() { scheduleDiff(); }

    // ================= अंदर का काम =================
    private static String msg(Exception e) {
        String m = e.getMessage();
        if (e instanceof java.util.concurrent.ExecutionException && e.getCause() != null) m = e.getCause().getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    private void registerCallbacks() {
        if (callbacksRegistered) return;
        callbacksRegistered = true;
        ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle b) { }
            public void onActivityStarted(Activity a) { started++; }
            public void onActivityResumed(Activity a) { }
            public void onActivityPaused(Activity a) { if (running) scheduleDiff(); }    // स्क्रीन छोड़ते ही बदलाव भेजो
            public void onActivityStopped(Activity a) { started = Math.max(0, started - 1); }
            public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            public void onActivityDestroyed(Activity a) { }
        });
    }

    private void startInternal() throws Exception {
        if (running) return;
        auth = FirebaseAuth.getInstance();
        fs = FirebaseFirestore.getInstance();
        if (auth.getCurrentUser() == null) {
            Tasks.await(auth.signInWithEmailAndPassword(sp.getString("email", ""), sp.getString("pass", "")), 40, TimeUnit.SECONDS);
        }
        running = true;
        status = "जुड़ा हुआ ✔";
        for (final Dataset d : sets) {
            Query q = col(d.name).whereGreaterThan("ts", lastTs(d.name));
            regs.add(q.addSnapshotListener(ex, (snap, err) -> {
                if (err != null) { status = "Sync: " + err.getMessage(); return; }
                if (snap != null) onSnapshot(d, snap);
            }));
        }
        if (!workspace().isEmpty()) {                 // इंजीनियरों के भेजे स्टेटस सुनो
            regs.add(col("status").whereGreaterThan("ts", lastTs("status")).addSnapshotListener(ex, (snap, err) -> {
                if (err != null || snap == null) return;
                onStatusSnapshot(snap);
            }));
            // इंजीनियर ने जो डिवाइस स्कैन किया और Red Data के ग्राहक से मिला: उसका गिनती नंबर ग्राहक की Counting No. में जोड़ो
            regs.add(col("device_scans").whereGreaterThan("ts", lastTs("device_scans")).addSnapshotListener(ex, (snap, err) -> {
                if (err != null || snap == null) return;
                onRedUpdatesSnapshot(snap);
            }));
        }
        scheduleDiff();
        main.postDelayed(ticker, 10000);
    }

    private void stopInternal() {
        running = false;
        for (ListenerRegistration r : regs) { try { r.remove(); } catch (Exception ignored) { } }
        regs.clear();
        main.removeCallbacks(ticker);
    }

    // हर 10 सेकंड में (ऐप आगे हो तब) अपने बदलाव खोजकर भेजो
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (started > 0) scheduleDiff();
            main.postDelayed(this, 10000);
        }
    };

    private void scheduleDiff() {
        if (!running || !diffQueued.compareAndSet(false, true)) return;
        ex.execute(() -> {
            diffQueued.set(false);
            try { diffAndPush(); } catch (Exception e) { status = "Sync: " + msg(e); }
        });
    }

    // ---------- भेजना ----------
    private void pushAll() throws Exception {
        for (Dataset d : sets) pushDataset(d, true);
    }

    private void diffAndPush() throws Exception {
        for (Dataset d : sets) pushDataset(d, false);
    }

    private Map<String, String> known(String ds) {
        Map<String, String> m = known.get(ds);
        if (m == null) {
            m = new HashMap<>();
            try {
                JSONObject o = new JSONObject(sp.getString("known_" + ds, "{}"));
                for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); m.put(k, o.getString(k)); }
            } catch (Exception ignored) { }
            known.put(ds, m);
        }
        return m;
    }

    private void saveKnown(String ds) {
        sp.edit().putString("known_" + ds, new JSONObject(known(ds)).toString()).apply();
    }

    private Timestamp lastTs(String ds) {
        return new Timestamp(sp.getLong("ts_s_" + ds, 0), sp.getInt("ts_n_" + ds, 0));
    }

    private void setLastTs(String ds, Timestamp t) {
        sp.edit().putLong("ts_s_" + ds, t.getSeconds()).putInt("ts_n_" + ds, t.getNanoseconds()).apply();
    }

    private String deviceId() {
        String id = sp.getString("device", null);
        if (id == null) { id = UUID.randomUUID().toString().substring(0, 8); sp.edit().putString("device", id).apply(); }
        return id;
    }

    private void pushDataset(Dataset d, boolean force) throws Exception {
        String fp = d.fingerprint();
        if (!force && fp != null && fp.equals(lastFp.get(d.name))) return;        // कुछ बदला ही नहीं
        Map<String, String> local = d.local();
        Map<String, String> kn = known(d.name);
        Map<String, String> pending = new HashMap<>();
        WriteBatch batch = fs.batch();
        int n = 0;
        for (Map.Entry<String, String> e : local.entrySet()) {
            String h = sha1(e.getValue());
            if (h.equals(kn.get(e.getKey()))) continue;
            Map<String, Object> doc = new HashMap<>();
            doc.put("d", e.getValue());
            doc.put("del", false);
            doc.put("ts", FieldValue.serverTimestamp());
            doc.put("by", deviceId());
            batch.set(col(d.name).document(e.getKey()), doc);
            pending.put(e.getKey(), h);
            if (++n >= 400) { commit(batch, d, pending); batch = fs.batch(); pending = new HashMap<>(); n = 0; }
        }
        for (String uid : new ArrayList<>(kn.keySet())) {            // जो फ़ोन से मिट गए उनकी "मिटा हुआ" निशानी
            if (local.containsKey(uid) || "DEL".equals(kn.get(uid))) continue;
            Map<String, Object> doc = new HashMap<>();
            doc.put("d", "");
            doc.put("del", true);
            doc.put("ts", FieldValue.serverTimestamp());
            doc.put("by", deviceId());
            batch.set(col(d.name).document(uid), doc);
            pending.put(uid, "DEL");
            if (++n >= 400) { commit(batch, d, pending); batch = fs.batch(); pending = new HashMap<>(); n = 0; }
        }
        if (n > 0) commit(batch, d, pending);
        lastFp.put(d.name, fp);
    }

    private void commit(WriteBatch batch, Dataset d, Map<String, String> pending) throws Exception {
        Tasks.await(batch.commit(), 90, TimeUnit.SECONDS);
        known(d.name).putAll(pending);
        saveKnown(d.name);
        up += pending.size();
        lastSyncAt = System.currentTimeMillis();
        status = "जुड़ा हुआ ✔";
    }

    // ---------- लाना ----------
    private void onSnapshot(Dataset d, QuerySnapshot snap) {
        Map<String, String> upserts = new HashMap<>();
        Set<String> dels = new HashSet<>();
        Map<String, String> kn = known(d.name);
        Map<String, String> newKnown = new HashMap<>();
        Timestamp max = lastTs(d.name);
        for (DocumentChange dc : snap.getDocumentChanges()) {
            if (dc.getType() == DocumentChange.Type.REMOVED) continue;
            DocumentSnapshot doc = dc.getDocument();
            if (doc.getMetadata().hasPendingWrites()) continue;                // हमारा अपना, अभी सर्वर तक नहीं पहुँचा
            Timestamp ts = doc.getTimestamp("ts");
            if (ts == null) continue;
            if (ts.compareTo(max) > 0) max = ts;
            String uid = doc.getId();
            boolean isDel = Boolean.TRUE.equals(doc.getBoolean("del"));
            String data = doc.getString("d");
            String h = isDel ? "DEL" : sha1(data == null ? "" : data);
            if (h.equals(kn.get(uid))) continue;                                // हमारे पास पहले से यही है
            if (isDel) dels.add(uid); else upserts.put(uid, data == null ? "" : data);
            newKnown.put(uid, h);
        }
        try {
            if (!upserts.isEmpty() || !dels.isEmpty()) {
                d.apply(upserts, dels, kn);
                kn.putAll(newKnown);
                saveKnown(d.name);
                down += newKnown.size();
                lastFp.remove(d.name);                                           // अगली बार फिर से जाँचना है
                lastSyncAt = System.currentTimeMillis();
                notifyUi();
            }
            if (max.compareTo(lastTs(d.name)) > 0) setLastTs(d.name, max);
            status = "जुड़ा हुआ ✔";
        } catch (Exception e) {
            status = "Sync: " + msg(e);
        }
    }

    // ---------- इंजीनियर का बदला स्टेटस -> Red Data में लगाना ----------
    private void onStatusSnapshot(QuerySnapshot snap) {
        Timestamp max = lastTs("status");
        List<DocumentSnapshot> ups = new ArrayList<>();
        for (DocumentChange dc : snap.getDocumentChanges()) {
            if (dc.getType() == DocumentChange.Type.REMOVED) continue;
            DocumentSnapshot d = dc.getDocument();
            if (d.getMetadata().hasPendingWrites()) continue;
            Timestamp ts = d.getTimestamp("ts");
            if (ts == null) continue;
            if (ts.compareTo(max) > 0) max = ts;
            ups.add(d);
        }
        try {
            if (!ups.isEmpty() && applyStatuses(ups)) {
                lastFp.remove("red");
                notifyUi();
                scheduleDiff();                         // बदला हुआ Red Data सब फ़ोन में भी चला जाए
            }
            if (max.compareTo(lastTs("status")) > 0) setLastTs("status", max);
        } catch (Exception e) {
            status = "Sync: " + msg(e);
        }
    }

    private void onRedUpdatesSnapshot(QuerySnapshot snap) {
        Timestamp max = lastTs("device_scans");
        List<DocumentSnapshot> ups = new ArrayList<>();
        for (DocumentChange dc : snap.getDocumentChanges()) {
            if (dc.getType() == DocumentChange.Type.REMOVED) continue;
            DocumentSnapshot d = dc.getDocument();
            if (d.getMetadata().hasPendingWrites()) continue;
            Timestamp ts = d.getTimestamp("ts");
            if (ts == null) continue;
            if (ts.compareTo(max) > 0) max = ts;
            ups.add(d);
        }
        try {
            if (!ups.isEmpty() && applyDeviceScans(ups)) {
                lastFp.remove("red");
                notifyUi();
                scheduleDiff();                         // बदला हुआ Red Data बाकी फ़ोन में भी चला जाए
            }
            if (max.compareTo(lastTs("device_scans")) > 0) setLastTs("device_scans", max);
        } catch (Exception e) {
            status = "Sync: " + msg(e);
        }
    }

    /** सीरियल की पहचान: IDU / STB / ODU (C6 भी ODU) */
    private static String kindOfSerial(String rsn) {
        String s = rsn == null ? "" : rsn.trim().toUpperCase(java.util.Locale.ROOT).replace(" ", "");
        if (s.length() >= 5) {
            String k = s.substring(3, 5);
            if (k.equals("HG")) return "IDU";
            if (k.equals("OD") || k.equals("C6")) return "ODU";
            if (k.equals("SB")) return "STB";
        }
        return "";
    }

    private static boolean hasSerial(String field, String s) {
        if (field == null || field.trim().isEmpty()) return false;
        for (String part : field.trim().split("[\\s,;]+")) if (part.trim().toUpperCase(java.util.Locale.ROOT).equals(s)) return true;
        return false;
    }

    /**
     * इंजीनियर ने जो डिवाइस स्कैन किया और Red Data के ग्राहक से मिला (device_scans: सिर्फ़ बनता है, बदला या मिटाया नहीं जा सकता):
     *  - डिवाइस "आ चुका" चिह्नित (didu / dstb / dodu)
     *  - ग्राहक के सारे डिवाइस आ गए हों तो स्टेटस अपने-आप Done (हरा), वरना Pending (नीला)
     *  - गिनती नंबर Counting No. में, और "डिवाइस किस इंजीनियर के पास है" की निशानी
     */
    private boolean applyDeviceScans(List<DocumentSnapshot> ups) throws Exception {
        SharedPreferences rp = app.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE);
        JSONArray arr = new JSONArray(rp.getString(RedDataActivity.KEY, "[]"));
        Map<String, JSONObject> byUid = new HashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String u = o.optString("uid");
            if (u.isEmpty()) u = "w" + o.optString("id").trim();
            byUid.put(u, o);
        }
        boolean changed = false;
        JSONArray newLog = new JSONArray();
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US);
        for (DocumentSnapshot d : ups) {
            String cuid = d.getString("cuid");
            String serial = d.getString("matchedRsn");
            Long no = d.getLong("scanCount");
            if (cuid == null || serial == null) continue;
            JSONObject o = byUid.get(cuid);
            if (o == null) continue;
            String ser = serial.trim().toUpperCase(java.util.Locale.ROOT).replace(" ", "");
            String kind = d.getString("kind");
            if (kind == null || kind.isEmpty()) kind = kindOfSerial(ser);
            Timestamp ts = d.getTimestamp("ts");
            String when = df.format(ts == null ? new java.util.Date() : ts.toDate());
            String by = d.getString("by") == null ? "" : d.getString("by");
            String tag = "Device with " + by + " " + kind + (no == null ? "" : " #" + no) + " " + when;
            if (tag.equals(o.optString("devby"))) continue;               // यही स्कैन पहले लग चुका है
            // 1) कौन-सा डिवाइस आया
            String mainKind = kindOfSerial(o.optString("rsn"));
            if (hasSerial(o.optString("rsn"), ser)) setFlag(o, mainKind.equals("STB") ? "dstb" : mainKind.equals("ODU") ? "dodu" : "didu", true);
            else if (hasSerial(o.optString("stb"), ser)) setFlag(o, "dstb", true);
            else if (hasSerial(o.optString("odu"), ser)) setFlag(o, "dodu", true);
            else if (kind.equals("IDU")) setFlag(o, "didu", true);
            else if (kind.equals("STB")) setFlag(o, "dstb", true);
            else setFlag(o, "dodu", true);
            // 2) ग्राहक के सारे डिवाइस आ गए?
            boolean needIdu = mainKind.equals("IDU") || (!mainKind.equals("STB") && !mainKind.equals("ODU"));
            boolean needStb = mainKind.equals("STB") || !o.optString("stb").trim().isEmpty();
            boolean needOdu = mainKind.equals("ODU") || !o.optString("odu").trim().isEmpty();
            boolean all = (!needIdu || o.optBoolean("didu")) && (!needStb || o.optBoolean("dstb")) && (!needOdu || o.optBoolean("dodu"));
            String oldSt = o.optString("status");
            String newSt = all ? "Done" : (oldSt.toLowerCase(java.util.Locale.ROOT).startsWith("done") ? oldSt : "Pending");
            o.put("status", newSt);
            // 3) गिनती नंबर + किसके पास है
            if (no != null) o.put("nos", UnifiedSearch.mergeNo(o.optString("nos"), kind, no.intValue()));
            o.put("devby", tag);
            changed = true;
            JSONObject e = new JSONObject();
            e.put("n", o.optString("name"));
            e.put("s", (all ? "Done (device received)" : "Pending (device received)") + " " + kind + (no == null ? "" : " #" + no));
            e.put("b", by);
            e.put("v", o.optString("village"));
            e.put("a", o.optString("near"));
            e.put("m", "Device " + ser + " scanned by " + by);
            e.put("t", ts == null ? System.currentTimeMillis() : ts.toDate().getTime());
            newLog.put(e);
        }
        if (!changed) return false;
        rp.edit().putString(RedDataActivity.KEY, arr.toString()).commit();
        JSONArray log = engLog();
        JSONArray out = new JSONArray();
        for (int i = 0; i < newLog.length(); i++) out.put(newLog.get(i));
        for (int i = 0; i < log.length() && out.length() < 100; i++) out.put(log.get(i));
        logPrefs().edit().putString("log", out.toString()).apply();
        return true;
    }

    private boolean applyStatuses(List<DocumentSnapshot> ups) throws Exception {
        SharedPreferences rp = app.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE);
        JSONArray arr = new JSONArray(rp.getString(RedDataActivity.KEY, "[]"));
        Map<String, JSONObject> byUid = new HashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String u = o.optString("uid");
            if (u.isEmpty()) u = "w" + o.optString("id").trim();         // पुराने रिकॉर्ड की पक्की पहचान (WO से)
            byUid.put(u, o);
        }
        boolean changed = false;
        JSONArray log = engLog();
        JSONArray newLog = new JSONArray();
        for (DocumentSnapshot d : ups) {
            JSONObject o = byUid.get(d.getId());
            if (o == null) continue;
            String st = d.getString("status");
            if (st == null) continue;
            boolean i1 = Boolean.TRUE.equals(d.getBoolean("idu")), s1 = Boolean.TRUE.equals(d.getBoolean("stb")), o1 = Boolean.TRUE.equals(d.getBoolean("odu"));
            String vVillage = d.getString("village"), vNear = d.getString("near"), vNotes = d.getString("notes");
            boolean sameVillage = vVillage == null || vVillage.equals(o.optString("village"));
            boolean sameNear = vNear == null || vNear.equals(o.optString("near"));
            boolean sameNotes = vNotes == null || vNotes.equals(o.optString("notes"));
            if (st.equals(o.optString("status")) && i1 == o.optBoolean("didu") && s1 == o.optBoolean("dstb") && o1 == o.optBoolean("dodu")
                    && sameVillage && sameNear && sameNotes) continue;
            o.put("status", st);
            setFlag(o, "didu", i1);
            setFlag(o, "dstb", s1);
            setFlag(o, "dodu", o1);
            if (vVillage != null && !vVillage.isEmpty()) o.put("village", vVillage);
            if (vNear != null && !vNear.isEmpty()) o.put("near", vNear);
            if (vNotes != null) o.put("notes", vNotes);
            changed = true;
            Timestamp ts = d.getTimestamp("ts");
            JSONObject e = new JSONObject();
            e.put("n", o.optString("name"));
            e.put("s", st);
            e.put("b", d.getString("by") == null ? "" : d.getString("by"));
            e.put("v", o.optString("village"));
            e.put("a", o.optString("near"));
            e.put("m", o.optString("notes"));
            e.put("t", ts == null ? System.currentTimeMillis() : ts.toDate().getTime());
            newLog.put(e);
        }
        if (!changed) return false;
        rp.edit().putString(RedDataActivity.KEY, arr.toString()).commit();
        JSONArray out = new JSONArray();
        for (int i = 0; i < newLog.length(); i++) out.put(newLog.get(i));
        for (int i = 0; i < log.length() && out.length() < 100; i++) out.put(log.get(i));
        logPrefs().edit().putString("log", out.toString()).apply();
        return true;
    }

    private static void setFlag(JSONObject o, String key, boolean v) throws Exception {
        if (v) o.put(key, true); else o.remove(key);
    }

    /** इस फ़ोन का डेटा हटाकर क्लाउड का डेटा लाना */
    private void pullAll() throws Exception {
        Map<String, Map<String, String>> fetched = new HashMap<>();
        Map<String, Timestamp> maxTs = new HashMap<>();
        boolean any = false;
        for (Dataset d : sets) {
            QuerySnapshot s = Tasks.await(col(d.name).get(Source.SERVER), 120, TimeUnit.SECONDS);
            Map<String, String> m = new HashMap<>();
            Timestamp max = new Timestamp(0, 0);
            for (QueryDocumentSnapshot doc : s) {
                Timestamp ts = doc.getTimestamp("ts");
                if (ts != null && ts.compareTo(max) > 0) max = ts;
                if (Boolean.TRUE.equals(doc.getBoolean("del"))) continue;
                String data = doc.getString("d");
                if (data != null && !data.isEmpty()) { m.put(doc.getId(), data); any = true; }
            }
            fetched.put(d.name, m);
            maxTs.put(d.name, max);
        }
        if (!any) throw new Exception("क्लाउड में अभी कोई डेटा नहीं है। पहले मुख्य फ़ोन से \"Upload\" कीजिए");
        for (Dataset d : sets) {
            Map<String, String> m = fetched.get(d.name);
            d.replaceAll(m);
            Map<String, String> kn = new HashMap<>();
            for (Map.Entry<String, String> e : m.entrySet()) kn.put(e.getKey(), sha1(e.getValue()));
            known.put(d.name, kn);
            saveKnown(d.name);
            setLastTs(d.name, maxTs.get(d.name));
            lastFp.remove(d.name);
            down += m.size();
        }
        lastSyncAt = System.currentTimeMillis();
        notifyUi();
    }

    // ================= हैश / JSON =================
    static String sha1(String s) {
        try {
            byte[] b = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    /** चाबियाँ क्रम से लगाकर JSON की एक ही तय शक्ल (हर फ़ोन पर एक जैसा हैश) */
    static String canon(JSONObject o) throws Exception {
        TreeSet<String> keys = new TreeSet<>();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) keys.add(it.next());
        JSONObject out = new JSONObject();
        for (String k : keys) out.put(k, o.get(k));
        return out.toString();
    }

    // ================= डेटा के तीन हिस्से =================
    private abstract class Dataset {
        final String name;
        Dataset(String n) { name = n; }
        abstract Map<String, String> local() throws Exception;                  // uid -> JSON
        abstract void apply(Map<String, String> up, Set<String> del, Map<String, String> known) throws Exception;
        abstract void replaceAll(Map<String, String> all) throws Exception;
        String fingerprint() { return null; }
    }

    // ---------- Red Data ----------
    private class RedSet extends Dataset {
        RedSet() { super("red"); }

        private SharedPreferences prefs() { return app.getSharedPreferences(RedDataActivity.PREFS, Context.MODE_PRIVATE); }

        @Override
        String fingerprint() {
            String raw = prefs().getString(RedDataActivity.KEY, "[]");
            return raw.length() + ":" + raw.hashCode();
        }

        @Override
        Map<String, String> local() throws Exception {
            JSONArray arr = new JSONArray(prefs().getString(RedDataActivity.KEY, "[]"));
            Map<String, String> out = new HashMap<>();
            boolean changed = false;
            Set<String> used = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) used.add(arr.getJSONObject(i).optString("uid"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String uid = o.optString("uid");
                if (uid.isEmpty()) {
                    String w = o.optString("id").trim();
                    uid = (!w.isEmpty() && !used.contains("w" + w)) ? "w" + w : "u" + UUID.randomUUID();
                    used.add(uid);
                    o.put("uid", uid);
                    changed = true;
                }
                out.put(uid, canon(o));
            }
            if (changed) prefs().edit().putString(RedDataActivity.KEY, arr.toString()).commit();
            return out;
        }

        @Override
        void apply(Map<String, String> up, Set<String> del, Map<String, String> known) throws Exception {
            JSONArray arr = new JSONArray(prefs().getString(RedDataActivity.KEY, "[]"));
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < arr.length(); i++) idx.put(arr.getJSONObject(i).optString("uid"), i);
            JSONArray out = new JSONArray();
            Set<String> handled = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String uid = o.optString("uid");
                if (del.contains(uid)) continue;
                if (up.containsKey(uid)) { JSONObject n = new JSONObject(up.get(uid)); n.put("uid", uid); out.put(n); handled.add(uid); }
                else out.put(o);
            }
            for (Map.Entry<String, String> e : up.entrySet()) {
                if (handled.contains(e.getKey())) continue;
                JSONObject n = new JSONObject(e.getValue());
                n.put("uid", e.getKey());
                out.put(n);
            }
            prefs().edit().putString(RedDataActivity.KEY, out.toString()).commit();
        }

        @Override
        void replaceAll(Map<String, String> all) throws Exception {
            JSONArray out = new JSONArray();
            for (Map.Entry<String, String> e : all.entrySet()) {
                JSONObject n = new JSONObject(e.getValue());
                n.put("uid", e.getKey());
                out.put(n);
            }
            prefs().edit().putString(RedDataActivity.KEY, out.toString()).commit();
        }
    }

    // ---------- Jio ग्राहक (फ़ोटो नहीं जाती, सिर्फ़ ब्योरा) ----------
    private static final String[] JIO_COLS = {"name", "father_name", "mobile", "location", "address", "odu_serial",
            "idu_serial", "stb_serial", "start_date", "reminded", "stages", "lat", "lng"};

    private class JioSet extends Dataset {
        JioSet() { super("jio"); }

        @Override
        Map<String, String> local() throws Exception {
            DBHelper db = new DBHelper(app);
            try {
                SQLiteDatabase w = db.getWritableDatabase();
                Map<String, String> out = new HashMap<>();
                List<long[]> missing = new ArrayList<>();
                List<String> missingUid = new ArrayList<>();
                Cursor c = w.rawQuery("SELECT _id, uid, " + join(JIO_COLS) + ", photo_path FROM customers", null);
                try {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String uid = c.getString(1);
                        if (uid == null || uid.isEmpty()) {
                            uid = "j" + UUID.randomUUID();
                            missing.add(new long[]{id});
                            missingUid.add(uid);
                        }
                        JSONObject o = new JSONObject();
                        for (int i = 0; i < JIO_COLS.length; i++) {
                            String v = c.getString(2 + i);
                            o.put(JIO_COLS[i], v == null ? "" : v);
                        }
                        String pb = photoB64(c.getString(2 + JIO_COLS.length));   // फ़ोटो भी साथ में (छोटी करके)
                        if (!pb.isEmpty()) o.put("photo", pb);
                        out.put(uid, canon(o));
                    }
                } finally { c.close(); }
                for (int i = 0; i < missing.size(); i++) {
                    ContentValues cv = new ContentValues();
                    cv.put("uid", missingUid.get(i));
                    w.update("customers", cv, "_id=?", new String[]{String.valueOf(missing.get(i)[0])});
                }
                return out;
            } finally { db.close(); }
        }

        private String join(String[] a) {
            StringBuilder sb = new StringBuilder();
            for (String s : a) { if (sb.length() > 0) sb.append(", "); sb.append(s); }
            return sb.toString();
        }

        private final Map<String, String> photoCache = new HashMap<>();

        /** फ़ोटो की फ़ाइल को छोटा JPEG बनाकर base64 में देता है (Firebase में कस्टमर के साथ जाती है) */
        private String photoB64(String path) {
            try {
                if (path == null || path.trim().isEmpty()) return "";
                java.io.File f = new java.io.File(path);
                if (!f.exists() || f.length() == 0) return "";
                String key = path + "|" + f.length() + "|" + f.lastModified();
                String hit = photoCache.get(key);
                if (hit != null) return hit;
                android.graphics.BitmapFactory.Options bo = new android.graphics.BitmapFactory.Options();
                bo.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(path, bo);
                int max = Math.max(bo.outWidth, bo.outHeight);
                int sample = 1;
                while (max / sample > 900) sample *= 2;
                bo = new android.graphics.BitmapFactory.Options();
                bo.inSampleSize = sample;
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(path, bo);
                if (bmp == null) return "";
                String res = "";
                int[] qs = {72, 55, 40};
                for (int q : qs) {
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, bos);
                    res = android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP);
                    if (res.length() < 600000) break;
                }
                bmp.recycle();
                if (res.length() >= 900000) res = "";
                photoCache.put(key, res);
                return res;
            } catch (Throwable t) {
                return "";
            }
        }

        /** Firebase से आई फ़ोटो को इस फ़ोन की photos फ़ोल्डर में फ़ाइल बनाकर कस्टमर से जोड़ता है */
        private void restorePhotoFile(ContentValues cv, String uid, String b64) {
            try {
                if (b64 == null || b64.isEmpty()) return;
                byte[] bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                java.io.File dir = new java.io.File(app.getFilesDir(), "photos");
                if (!dir.exists()) dir.mkdirs();
                java.io.File f = new java.io.File(dir, "sync_" + uid.replaceAll("[^A-Za-z0-9_-]", "") + ".jpg");
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) { out.write(bytes); }
                cv.put("photo_path", f.getAbsolutePath());
            } catch (Throwable ignored) { }
        }

        private ContentValues values(String json, String uid) throws Exception {
            JSONObject o = new JSONObject(json);
            ContentValues cv = new ContentValues();
            for (String col : JIO_COLS) cv.put(col, o.optString(col));
            restorePhotoFile(cv, uid, o.optString("photo"));
            return cv;
        }

        @Override
        void apply(Map<String, String> up, Set<String> del, Map<String, String> known) throws Exception {
            DBHelper db = new DBHelper(app);
            try {
                SQLiteDatabase w = db.getWritableDatabase();
                w.beginTransaction();
                try {
                    for (String uid : del) w.delete("customers", "uid=?", new String[]{uid});
                    for (Map.Entry<String, String> e : up.entrySet()) {
                        ContentValues cv = values(e.getValue(), e.getKey());
                        int n = w.update("customers", cv, "uid=?", new String[]{e.getKey()});
                        if (n == 0) { cv.put("uid", e.getKey()); w.insert("customers", null, cv); }
                    }
                    w.setTransactionSuccessful();
                } finally { w.endTransaction(); }
            } finally { db.close(); }
        }

        @Override
        void replaceAll(Map<String, String> all) throws Exception {
            DBHelper db = new DBHelper(app);
            try {
                SQLiteDatabase w = db.getWritableDatabase();
                w.beginTransaction();
                try {
                    w.delete("customers", null, null);
                    for (Map.Entry<String, String> e : all.entrySet()) {
                        ContentValues cv = values(e.getValue(), e.getKey());
                        cv.put("uid", e.getKey());
                        w.insert("customers", null, cv);
                    }
                    w.setTransactionSuccessful();
                } finally { w.endTransaction(); }
            } finally { db.close(); }
        }
    }

    // ---------- All Devices: तीन सूचियाँ (IDU / STB / ODU), हर सूची छोटे-छोटे टुकड़ों (chunk) में ----------
    // एक दस्तावेज़ की सीमा 1 MB है; बड़ी सूची (Excel import) एक में नहीं समाती थी, इसलिए अब हर 1500 खानों का अलग दस्तावेज़
    private static final int DEV_CHUNK = 1500;

    private class DevSet extends Dataset {
        DevSet() { super("dev"); }

        private String key(String t, int i) { return t + "_" + String.format(java.util.Locale.US, "%03d", i); }

        private String slice(List<String> l, int i) {
            int from = i * DEV_CHUNK, to = Math.min(l.size(), from + DEV_CHUNK);
            if (from >= l.size()) return "[]";
            return new JSONArray(new ArrayList<>(l.subList(from, to))).toString();
        }

        @Override
        Map<String, String> local() throws Exception {
            DeviceStore st = new DeviceStore(app);
            Map<String, String> out = new HashMap<>();
            for (String t : DeviceStore.Companion.getTYPES()) {
                List<String> l = st.list(t);
                int n = (l.size() + DEV_CHUNK - 1) / DEV_CHUNK;
                for (int i = 0; i < n; i++) out.put(key(t, i), slice(l, i));
            }
            return out;
        }

        private List<String> parse(String json) throws Exception {
            JSONArray a = new JSONArray(json);
            List<String> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) l.add(a.optString(i, ""));
            return l;
        }

        private int idx(String t, String k) {
            if (!k.startsWith(t + "_")) return -1;
            try { return Integer.parseInt(k.substring(t.length() + 1)); } catch (Exception e) { return -1; }
        }

        private List<String> mergeSlices(List<String> theirs, List<String> mine) {
            List<String> merged = new ArrayList<>(theirs);
            HashSet<String> have = new HashSet<>(theirs);
            for (String v : mine) {
                if (v.isEmpty() || have.contains(v)) continue;
                int gap = merged.indexOf("");
                if (gap >= 0) merged.set(gap, v); else merged.add(v);
                have.add(v);
            }
            return merged;
        }

        @Override
        void apply(Map<String, String> up, Set<String> del, Map<String, String> known) throws Exception {
            DeviceStore st = new DeviceStore(app);
            Map<String, List<String>> next = new HashMap<>();
            for (String t : DeviceStore.Companion.getTYPES()) {
                List<String> mine = new ArrayList<>(st.list(t));
                int maxIdx = (mine.size() + DEV_CHUNK - 1) / DEV_CHUNK;
                boolean touched = false;
                for (String k : up.keySet()) { int i = idx(t, k); if (i >= 0) { touched = true; maxIdx = Math.max(maxIdx, i + 1); } }
                for (String k : del) { int i = idx(t, k); if (i >= 0) touched = true; }
                String legacy = up.get(t);                       // पुराने वर्शन का एक-दस्तावेज़ वाला डेटा
                if (!touched && legacy != null) {
                    List<String> theirs = parse(legacy);
                    next.put(t, mine.isEmpty() ? theirs : mergeSlices(theirs, mine));
                    continue;
                }
                if (!touched) { next.put(t, mine); continue; }
                List<String> all = new ArrayList<>();
                for (int i = 0; i < maxIdx; i++) {
                    String k = key(t, i);
                    List<String> mineSl = new ArrayList<>(mine.subList(Math.min(mine.size(), i * DEV_CHUNK), Math.min(mine.size(), (i + 1) * DEV_CHUNK)));
                    List<String> res;
                    if (up.containsKey(k)) {
                        List<String> theirs = parse(up.get(k));
                        boolean mineChanged = !sha1(new JSONArray(mineSl).toString()).equals(known.get(k));
                        res = (!mineChanged || known.get(k) == null) ? theirs : mergeSlices(theirs, mineSl);
                    } else if (del.contains(k)) {
                        res = new ArrayList<>();
                    } else {
                        res = mineSl;
                    }
                    if (i < maxIdx - 1) while (res.size() < DEV_CHUNK) res.add("");
                    all.addAll(res);
                }
                next.put(t, all);
            }
            st.replaceAll(next);
        }

        @Override
        void replaceAll(Map<String, String> all) throws Exception {
            if (all.isEmpty()) return;                 // क्लाउड में कुछ नहीं: इस फ़ोन का डेटा मत मिटाओ
            DeviceStore st = new DeviceStore(app);
            Map<String, List<String>> next = new HashMap<>();
            for (String t : DeviceStore.Companion.getTYPES()) {
                TreeMap<Integer, String> parts = new TreeMap<>();
                for (Map.Entry<String, String> e : all.entrySet()) { int i = idx(t, e.getKey()); if (i >= 0) parts.put(i, e.getValue()); }
                List<String> l = new ArrayList<>();
                if (parts.isEmpty()) {
                    String legacy = all.get(t);
                    if (legacy != null) l = parse(legacy);
                } else {
                    int last = parts.lastKey();
                    for (int i = 0; i <= last; i++) {
                        List<String> sl = parts.containsKey(i) ? parse(parts.get(i)) : new ArrayList<String>();
                        if (i < last) while (sl.size() < DEV_CHUNK) sl.add("");
                        l.addAll(sl);
                    }
                }
                next.put(t, l);
            }
            st.replaceAll(next);
        }
    }

    // ---------- Phone Book: हर कस्टमर एक दस्तावेज़ ----------
    private class PhoneSet extends Dataset {
        PhoneSet() { super("phone"); }

        @Override
        Map<String, String> local() throws Exception {
            PhoneBookStore st = new PhoneBookStore(app);
            Map<String, String> out = new HashMap<>();
            for (PhoneBookStore.Contact c : st.allWithIds()) out.put(c.id, canon(c.toJson()));
            return out;
        }

        @Override
        void apply(Map<String, String> up, Set<String> del, Map<String, String> known) throws Exception {
            PhoneBookStore st = new PhoneBookStore(app);
            for (String oldId : st.mergeRemote(up, del)) {
                if (!up.containsKey(oldId)) known.put(oldId, "DEL");     // पुरानी पहचान क्लाउड से मत मिटाओ
            }
        }

        @Override
        void replaceAll(Map<String, String> all) throws Exception {
            if (all.isEmpty()) return;                 // क्लाउड में Phone Book नहीं: इस फ़ोन की सूची मत मिटाओ
            new PhoneBookStore(app).replaceFromRemote(all);
        }
    }
}
