package com.mannatcommunication.hub;

import android.content.Context;

/** हर नंबर पर पिछली कोशिश में क्यों नहीं गया — कार्ड के नीचे दिखाने के लिए */
final class SendNotes {
    static final String NOT_ON_WA = "यह नंबर WhatsApp पर नहीं है";

    private SendNotes() { }

    private static String key(String num) {
        String d = num == null ? "" : num.replaceAll("[^0-9]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    static void set(Context c, String num, String note) {
        String k = key(num);
        if (k.length() < 10) return;
        android.content.SharedPreferences.Editor e = c.getSharedPreferences("wa_notes", Context.MODE_PRIVATE).edit();
        if (note == null || note.isEmpty()) e.remove(k);
        else e.putString(k, note);
        e.apply();
    }

    static String get(Context c, String num) {
        return c.getSharedPreferences("wa_notes", Context.MODE_PRIVATE).getString(key(num), "");
    }
}
