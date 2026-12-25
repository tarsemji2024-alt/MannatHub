package com.mannatcommunication.engineer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Serial (RSN) extractor & device type detector with ODU/C6 learning */
final class Kind {
    private static final String PREF_NAME = "odu_c6_learner";
    private static final int LEARN_THRESHOLD = 6; // ~5-10 confirmations -> auto recognize

    private Kind() { }

    /** Extract only the RSN token (starts with R and contains digits) from barcode text */
    static String extractRsn(String text) {
        if (text == null) return "";
        String[] parts = text.toUpperCase(Locale.ROOT).split("[^A-Z0-9]+");
        for (String part : parts) {
            if (part.startsWith("R") && part.matches(".*\\d.*")) {
                return part;
            }
        }
        return "";
    }

    /** "IDU", "STB", "ODU" or "" (unknown) */
    static String of(String rsn) {
        String s = rsn == null ? "" : rsn.trim().toUpperCase(Locale.ROOT);
        if (s.length() >= 5) {
            String k = s.substring(3, 5);
            if (k.equals("HG")) return "IDU";
            if (k.equals("OD") || k.equals("C6")) return "ODU";
            if (k.equals("SB")) return "STB";
        }
        return "";
    }

    /** Learned detection using context & raw barcode/serial text */
    static String detectLearned(Context ctx, String rawOrRsn) {
        String up = rawOrRsn == null ? "" : rawOrRsn.trim().toUpperCase(Locale.ROOT);
        String direct = of(up);
        if (!direct.isEmpty()) return direct;

        if (ctx != null && !up.isEmpty()) {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String keyPrefix = up.length() >= 5 ? up.substring(0, 5) : up;
            String learnedType = sp.getString("type_" + keyPrefix, "");
            int count = sp.getInt("cnt_" + keyPrefix, 0);
            if (!learnedType.isEmpty() && count >= LEARN_THRESHOLD) {
                return learnedType;
            }
            if (up.contains("C6") || up.contains("ODU")) {
                int tagCnt = sp.getInt("tag_ODU", 0);
                if (tagCnt >= LEARN_THRESHOLD) return "ODU";
            }
        }
        return "";
    }

    /** Record user confirmation so app learns ODU vs C6 after ~5-10 prompts */
    static void learnType(Context ctx, String rawOrRsn, String chosenType) {
        if (ctx == null || chosenType == null || chosenType.trim().isEmpty()) return;
        String up = rawOrRsn == null ? "" : rawOrRsn.trim().toUpperCase(Locale.ROOT);
        String t = chosenType.trim().toUpperCase(Locale.ROOT);
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        if (!up.isEmpty()) {
            String keyPrefix = up.length() >= 5 ? up.substring(0, 5) : up;
            String prev = sp.getString("type_" + keyPrefix, t);
            int c = prev.equals(t) ? sp.getInt("cnt_" + keyPrefix, 0) + 1 : 1;
            ed.putString("type_" + keyPrefix, t);
            ed.putInt("cnt_" + keyPrefix, c);
        }
        if ("ODU".equals(t) && (up.contains("C6") || up.contains("ODU"))) {
            ed.putInt("tag_ODU", sp.getInt("tag_ODU", 0) + 1);
        }
        ed.apply();
    }

    /** कार्ड पर दिखाने का नाम: C6 वाला ODU "C6" लिखेगा, बाक़ी ODU / IDU / STB */
    static String shortLabel(String rsn, String type) {
        String s = rsn == null ? "" : rsn.trim().toUpperCase(Locale.ROOT);
        if ("ODU".equalsIgnoreCase(type)) {
            return (s.length() >= 5 && s.substring(3, 5).equals("C6")) ? "C6" : "ODU";
        }
        return type == null ? "" : type;
    }

    /** Display label: ODU clearly shown as C6/ODU */
    static String displayLabel(String type) {
        return "ODU".equalsIgnoreCase(type) ? "C6/ODU" : type;
    }

    /** Combined label helper used by device list dialogs */
    static String label(String rsn, String type) {
        String resolved = (type != null && !type.trim().isEmpty()) ? type.trim() : of(rsn);
        String shown = displayLabel(resolved);
        return (shown == null || shown.isEmpty()) ? "Device" : shown;
    }
}
