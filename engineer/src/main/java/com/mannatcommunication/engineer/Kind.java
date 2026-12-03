package com.mannatcommunication.engineer;

import java.util.Locale;

/** Serial (RSN) extractor & device type detector - matching Main App rules */
final class Kind {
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
            if (k.equals("OD") || k.equals("C6")) return "ODU";   // C6 / ODU
            if (k.equals("SB")) return "STB";
        }
        return "";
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
