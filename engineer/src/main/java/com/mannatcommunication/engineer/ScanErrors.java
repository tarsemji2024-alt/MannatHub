package com.mannatcommunication.engineer;

/**
 * Google स्कैनर में बिना स्कैन किए बैक दबाने पर Task "फ़ेल" होता है (कोड 13 वगैरह), जबकि यह कोई गड़बड़ी नहीं है।
 * ऐसे बैक/रद्द पर कोई संदेश नहीं दिखाना है; असली गड़बड़ी (कैमरा अनुमति, मॉड्यूल न उतरना) पर संदेश दिखता रहेगा।
 */
final class ScanErrors {
    private ScanErrors() { }

    static boolean isCancel(Exception e) {
        if (e == null) return true;
        if (e instanceof java.util.concurrent.CancellationException) return true;
        String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (m.contains("cancel")) return true;
        try {
            Object c = e.getClass().getMethod("getErrorCode").invoke(e);
            if (c instanceof Integer) {
                int code = (Integer) c;
                return code == 13 || code == 1 || code == 201;     // 13: बैक दबाने पर आने वाला कोड; 1 / 201: रद्द
            }
        } catch (Exception ignored) { }
        return false;
    }
}
