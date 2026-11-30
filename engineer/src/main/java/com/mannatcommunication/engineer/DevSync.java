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
            lists(uid).document(t).set(m);
        }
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
