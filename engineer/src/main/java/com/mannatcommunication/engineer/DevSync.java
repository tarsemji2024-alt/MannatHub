package com.mannatcommunication.engineer;

import android.content.Context;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** इंजीनियर की अपनी All Devices सूचियाँ क्लाउड में भेजना, ताकि मालिक के ऐप में उसके नाम से दिखें */
final class DevSync {
    private DevSync() { }

    private static com.google.firebase.firestore.CollectionReference lists(String uid) {
        return Cloud.col("edev").document(uid).collection("lists");
    }

    /** हर बदलाव के बाद तीनों सूचियाँ भेजो (छोटी हैं) */
    static void push(Context c) {
        String uid = Cloud.uid();
        if (uid == null) return;
        DevStore s = new DevStore(c);
        for (String t : DevStore.TYPES) {
            Map<String, Object> m = new HashMap<>();
            m.put("d", s.json(t));
            m.put("ts", FieldValue.serverTimestamp());
            lists(uid).document(t).set(m, com.google.firebase.firestore.SetOptions.merge());   // merge: मालिक का adminTs बना रहे
        }
    }

    /**
     * मालिक ने मुख्य ऐप से (जमा हो चुके) डिवाइस हटाए हों तो वह सूची यहाँ भी बदल दो।
     * मालिक का हर बदलाव "adminTs" के साथ आता है; जो समय इस फ़ोन ने पहले देख लिया उसे दोबारा नहीं लगाता।
     */
    static void pullAdminChanges(final Context c, final Runnable onChanged) {
        final String uid = Cloud.uid();
        if (uid == null) return;
        lists(uid).get().addOnSuccessListener(snap -> {
            android.content.SharedPreferences p = c.getSharedPreferences("dev_admin", Context.MODE_PRIVATE);
            DevStore s = new DevStore(c);
            boolean changed = false;
            for (DocumentSnapshot d : snap.getDocuments()) {
                com.google.firebase.Timestamp at = d.getTimestamp("adminTs");
                String j = d.getString("d");
                if (at == null || j == null) continue;
                long ms = at.toDate().getTime();
                String key = "adm_" + d.getId();
                if (ms <= p.getLong(key, 0)) continue;
                try {
                    JSONArray a = new JSONArray(j);
                    List<String> l = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) l.add(a.optString(i, ""));
                    for (String type : DevStore.TYPES) if (type.equals(d.getId())) s.replace(type, l);
                    p.edit().putLong(key, ms).apply();
                    changed = true;
                } catch (Exception ignored) { }
            }
            if (changed && onChanged != null) onChanged.run();
        });
    }

    /** नए फ़ोन पर लॉगिन किया और यहाँ कुछ नहीं है: क्लाउड से अपनी सूची ले आओ */
    static void pullIfEmpty(final Context c) {
        final String uid = Cloud.uid();
        if (uid == null) return;
        final DevStore s = new DevStore(c);
        if (s.total() > 0) return;
        lists(uid).get().addOnSuccessListener(snap -> {
            for (DocumentSnapshot d : snap.getDocuments()) {
                String t = d.getId();
                String j = d.getString("d");
                if (j == null) continue;
                try {
                    JSONArray a = new JSONArray(j);
                    List<String> l = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) l.add(a.optString(i, ""));
                    for (String type : DevStore.TYPES) if (type.equals(t)) s.replace(t, l);
                } catch (Exception ignored) { }
            }
        });
    }
}
