package com.mannatcommunication.engineer;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;

/** Firebase के रास्ते। Workspace ID मुख्य ऐप वाली ही होनी चाहिए (वहाँ भी यही डिफ़ॉल्ट है) */
final class Cloud {
    private Cloud() { }

    static final String WS = "MANNAT_MUNAK_SHARED";

    static FirebaseFirestore db() { return FirebaseFirestore.getInstance(); }

    static FirebaseAuth auth() { return FirebaseAuth.getInstance(); }

    static CollectionReference col(String name) {
        return db().collection("workspaces").document(WS).collection(name);
    }

    static String uid() {
        FirebaseUser u = auth().getCurrentUser();
        return u == null ? null : u.getUid();
    }
}
