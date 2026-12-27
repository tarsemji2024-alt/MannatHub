package com.mannatcommunication.engineer;

import android.content.Context;

import java.util.HashSet;
import java.util.Set;

/** Installation complete हो चुके ग्राहक (इस फ़ोन पर याद रहते हैं, ताकि गुलाबी रंग बना रहे) */
final class Done {
    private Done() { }

    static boolean has(Context c, String uid) {
        return c.getSharedPreferences("eng_done", Context.MODE_PRIVATE).getBoolean(uid, false);
    }

    static void set(Context c, String uid, boolean done) {
        android.content.SharedPreferences.Editor e = c.getSharedPreferences("eng_done", Context.MODE_PRIVATE).edit();
        if (done) e.putBoolean(uid, true); else e.remove(uid);
        e.apply();
    }
}
