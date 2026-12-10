package com.mannatcommunication.engineer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * मालिक के Red Data की पढ़ने-भर की प्रति: क्लाउड से आई ग्राहकों की एंट्री फ़ोन की फ़ाइल में रखता है,
 * और आगे सिर्फ़ बदली हुई एंट्री मँगाता है (इसलिए पहली बार के बाद तेज़ और सस्ता)।
 */
final class RedSync {
    private static RedSync inst;

    static synchronized RedSync get(Context c) {
        if (inst == null) inst = new RedSync(c.getApplicationContext());
        return inst;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, String> docs = new ConcurrentHashMap<>();       // uid -> ग्राहक का JSON
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private ListenerRegistration reg;
    private long tsS = 0;
    private int tsN = 0;
    private volatile boolean saving = false, dirty = false;
    volatile String error = "";
    volatile boolean synced = false;

    private RedSync(Context c) { app = c; }

    void addListener(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }

    void removeListener(Runnable r) { listeners.remove(r); }

    int size() { return docs.size(); }

    /** [uid, json] की सूची की प्रति */
    List<String[]> snapshot() {
        List<String[]> out = new ArrayList<>(docs.size());
        for (Map.Entry<String, String> e : docs.entrySet()) out.add(new String[]{e.getKey(), e.getValue()});
        return out;
    }

    private File file() { return new File(app.getFilesDir(), "red_cache.txt"); }

    /** फ़ाइल से पुरानी प्रति पढ़ो, फिर क्लाउड के बदलाव सुनना शुरू करो */
    synchronized void start() {
        if (reg != null) return;
        new Thread(() -> {
            loadFile();
            main.post(this::listen);
        }).start();
    }

    private void loadFile() {
        File f = file();
        if (!f.exists()) return;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String head = r.readLine();
            if (head == null) return;
            String[] h = head.split(",");
            tsS = Long.parseLong(h[0]);
            tsN = Integer.parseInt(h[1]);
            String line;
            while ((line = r.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab > 0) docs.put(line.substring(0, tab), line.substring(tab + 1));
            }
        } catch (Exception e) {
            docs.clear();
            tsS = 0;
            tsN = 0;
        }
        notifyAllListeners();
    }

    private synchronized void listen() {
        if (reg != null) return;
        reg = Cloud.col("red").whereGreaterThan("ts", new Timestamp(tsS, tsN)).addSnapshotListener((snap, err) -> {
            if (err != null) {
                error = err.getMessage() == null ? "error" : err.getMessage();
                stopListening();          // permission हटने पर Firestore listener मर जाता है; reg साफ़ करो ताकि दोबारा अप्रूव होने पर फिर शुरू हो सके
                notifyAllListeners();
                return;
            }
            if (snap == null) return;
            error = "";
            Timestamp max = new Timestamp(tsS, tsN);
            boolean changed = false;
            for (DocumentChange dc : snap.getDocumentChanges()) {
                if (dc.getType() == DocumentChange.Type.REMOVED) continue;
                DocumentSnapshot d = dc.getDocument();
                Timestamp ts = d.getTimestamp("ts");
                if (ts == null) continue;
                if (ts.compareTo(max) > 0) max = ts;
                String data = d.getString("d");
                if (Boolean.TRUE.equals(d.getBoolean("del")) || data == null || data.isEmpty()) {
                    changed |= docs.remove(d.getId()) != null;
                } else {
                    String old = docs.put(d.getId(), data);
                    changed |= !data.equals(old);
                }
            }
            tsS = max.getSeconds();
            tsN = max.getNanoseconds();
            synced = true;
            if (changed) { dirty = true; scheduleSave(); }
            notifyAllListeners();
        });
    }

    private void notifyAllListeners() {
        main.post(() -> { for (Runnable r : listeners) { try { r.run(); } catch (Exception ignored) { } } });
    }

    private void scheduleSave() {
        if (saving) return;
        saving = true;
        main.postDelayed(() -> new Thread(() -> {
            try {
                dirty = false;
                File tmp = new File(app.getFilesDir(), "red_cache.tmp");
                try (BufferedWriter w = new BufferedWriter(new FileWriter(tmp))) {
                    w.write(tsS + "," + tsN + "\n");
                    for (Map.Entry<String, String> e : docs.entrySet()) {
                        w.write(e.getKey() + "\t" + e.getValue().replace('\n', ' ') + "\n");
                    }
                }
                tmp.renameTo(file());
            } catch (Exception ignored) {
            } finally {
                saving = false;
                if (dirty) scheduleSave();
            }
        }).start(), 3000);
    }

    /** सुनना बंद (प्रति फ़ोन में रहती है); अगली बार start() से फिर शुरू होगा */
    synchronized void stopListening() {
        if (reg != null) { reg.remove(); reg = null; }
        synced = false;
    }

    /** लॉगआउट पर यह प्रति मिटा दो */
    synchronized void clear() {
        if (reg != null) { reg.remove(); reg = null; }
        docs.clear();
        tsS = 0;
        tsN = 0;
        synced = false;
        file().delete();
    }
}
