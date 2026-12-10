package com.mannatcommunication.hub;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** कनेक्शन की तारीख से महीने गिनना और WhatsApp का मैसेज बनाना (मैसेज-एजेंट) */
public class Reminder {

    public static final int TARGET_MONTHS = 4;
    /** हर महीना पूरा होने से इतने दिन पहले उस महीने का मैसेज भेजना शुरू */
    public static final int NOTICE_DAYS = 5;
    private static final String FMT = "dd-MM-yyyy";

    private static final String[] WEEKDAYS = {"रविवार", "सोमवार", "मंगलवार", "बुधवार", "गुरुवार", "शुक्रवार", "शनिवार"};
    private static final String[] MONTHS = {"जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून", "जुलाई",
            "अगस्त", "सितंबर", "अक्टूबर", "नवंबर", "दिसंबर"};
    private static final String[] ORDINAL = {"", "पहला", "दूसरा", "तीसरा", "चौथा"};

    public static Date parseDate(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            SimpleDateFormat f = new SimpleDateFormat(FMT, Locale.US);
            f.setLenient(false);
            return f.parse(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    public static String format(Date d) {
        return new SimpleDateFormat(FMT, Locale.US).format(d);
    }

    public static String today() {
        return format(new Date());
    }

    private static Calendar midnight() {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, 0);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        return t;
    }

    /** k-वाँ महीना पूरा होने की तारीख */
    private static Calendar dueDate(Date start, int k) {
        Calendar c = Calendar.getInstance();
        c.setTime(start);
        c.add(Calendar.MONTH, k);
        return c;
    }

    private static long daysBetween(Calendar from, Calendar to) {
        return Math.round((to.getTimeInMillis() - from.getTimeInMillis()) / 86400000.0);
    }

    /** पूरे हो चुके महीने; तारीख न हो तो -1 */
    public static int monthsCompleted(String start) {
        Date s = parseDate(start);
        if (s == null) return -1;
        Date today = midnight().getTime();
        int m = 0;
        while (m < 1200) {
            Calendar c = Calendar.getInstance();
            c.setTime(s);
            c.add(Calendar.MONTH, m + 1);
            if (c.getTime().after(today)) break;
            m++;
        }
        return m;
    }

    public static boolean isDue(String start) {
        return monthsCompleted(start) >= TARGET_MONTHS;
    }

    /** पुराना नाम: सिर्फ़ 4 महीने वाला मैसेज बाक़ी है? */
    public static boolean isPending(String start, String reminded) {
        return isDue(start) && (reminded == null || reminded.trim().isEmpty());
    }

    /** भेजे जा चुके स्टेज की सूची ("1,2") में यह स्टेज है? */
    public static boolean hasStage(String stages, String s) {
        return stages != null && ("," + stages + ",").contains("," + s + ",");
    }

    /**
     * अभी भेजने लायक मैसेज: "1", "2", "3", "4" (यानी उतने महीने वाला) या null।
     * k-वाँ महीना पूरा होने से NOTICE_DAYS (5) दिन पहले से उसका मैसेज बनता है। हमेशा सबसे ताज़ा महीना देखा जाता है,
     * पुराने छूटे महीनों के मैसेज नहीं भेजे जाते। 4 वाला मैसेज "reminded" में दर्ज होता है, बाक़ी "stages" में।
     */
    public static String stageDue(String start, String reminded, String stages) {
        Date s = parseDate(start);
        if (s == null) return null;
        String rem = reminded == null ? "" : reminded.trim();
        if (rem.equals("NO-WA")) return null;                   // नंबर WhatsApp पर नहीं
        Calendar today = midnight();
        int top = 0;
        for (int k = 1; k <= TARGET_MONTHS; k++) {
            if (daysBetween(today, dueDate(s, k)) <= NOTICE_DAYS) top = k;
        }
        if (top == 0) return null;
        if (top == TARGET_MONTHS) return rem.isEmpty() ? "4" : null;
        return hasStage(stages, String.valueOf(top)) ? null : String.valueOf(top);
    }

    public static String statusText(String start, String reminded) {
        return statusText(start, reminded, null);
    }

    public static String statusText(String start, String reminded, String stages) {
        int m = monthsCompleted(start);
        if (m < 0) return "";
        boolean noWa = reminded != null && reminded.trim().equals("NO-WA");
        if (m >= TARGET_MONTHS) {
            String done = m + " महीने पूरे";
            if (noWa) return "⚠ " + done + "  •  नंबर WhatsApp पर नहीं है";
            if (reminded != null && !reminded.trim().isEmpty()) {
                return "✔ " + done + "  •  मैसेज भेजा " + reminded.trim();
            }
            return "⏰ " + done + " — मैसेज बाक़ी";
        }
        String base = m == 0 ? "पहला महीना चल रहा है" : m + " महीना पूरा  •  महीना " + (m + 1) + " चल रहा है";
        if (noWa) return base + "  •  ⚠ WhatsApp पर नहीं";
        if (stageDue(start, reminded, stages) != null) return base + "  •  ⏰ मैसेज बाक़ी";
        if (stages != null && !stages.trim().isEmpty()) return base + "  •  ✔ मैसेज भेजा";
        return base;
    }

    // ---------- मैसेज-एजेंट: एक ही टेम्पलेट, बाक़ी सब अपने-आप भरता है ----------
    public static String stageShort(String stage) {
        switch (stage) {
            case "1": return "पहला महीना";
            case "2": return "दूसरा महीना";
            case "3": return "तीसरा महीना";
            default: return "चौथा महीना (रिचार्ज)";
        }
    }

    public static String defaultTemplate() {
        return "नमस्ते {name} जी,\n\n"
                + "आज {today} है।\n"
                + "आपके Jio AirFiber कनेक्शन का विवरण: मोबाइल {mobile}, जगह {village}।\n\n"
                + "{status}\n"
                + "{recharge}\n\n"
                + "नया कनेक्शन या ऑफ़र लेना हो तो तरसेम जी (मन्नत कम्युनिकेशन, मूनक) के नंबर 9988863580 पर संपर्क करें।\n\n"
                + "धन्यवाद।";
    }

    private static android.content.SharedPreferences tp(Context c) {
        return c.getSharedPreferences("msg_templates", Context.MODE_PRIVATE);
    }

    /** सेव किया हुआ टेम्पलेट, नहीं तो डिफ़ॉल्ट */
    public static String template(Context c) {
        String t = tp(c).getString("t_main", null);
        return (t == null || t.trim().isEmpty()) ? defaultTemplate() : t;
    }

    public static void saveTemplate(Context c, String text) {
        tp(c).edit().putString("t_main", text).apply();
    }

    public static void resetTemplate(Context c) {
        tp(c).edit().remove("t_main").apply();
    }

    private static String dateText(Calendar c) {
        return WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " "
                + MONTHS[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR);
    }

    /** इसी टेम्पलेट में कस्टमर का डेटा, आज की तारीख़/वार और महीने की स्थिति भर देता है */
    public static String fill(String template, String stage, String name, String mobile,
                              String village, String father, String start) {
        int k = 1;
        try { k = Math.max(1, Math.min(TARGET_MONTHS, Integer.parseInt(stage))); } catch (Exception ignored) { }
        String n = (name == null || name.trim().isEmpty()) ? "ग्राहक" : name.trim();
        Calendar today = midnight();
        String status = "";
        String recharge = "";
        Date s = parseDate(start);
        if (s != null) {
            // हिसाब भेजने वाले दिन (आज) के हिसाब से: कितने महीने-दिन हुए, अगला महीना/रिचार्ज कब, कितने दिन बाक़ी
            int m = Math.max(0, monthsCompleted(start));
            Calendar base = dueDate(s, m);                       // m महीने पूरे होने की तारीख
            long d = Math.max(0, daysBetween(base, today));      // उसके बाद के दिन
            int j = (m >= 1 && d == 0) ? m : m + 1;              // आज ही महीना पूरा हो रहा हो तो वही दिन रिचार्ज का
            Calendar due = dueDate(s, j);
            long left = daysBetween(today, due);
            String elapsed;
            if (m > 0 && d > 0) elapsed = m + " महीने " + d + " दिन";
            else if (m > 0) elapsed = m + " महीने";
            else elapsed = d + " दिन";
            status = "आपका कनेक्शन " + start.trim() + " को लगा था। आज तक " + elapsed + " हो चुके हैं।";
            String dueTxt = dateText(due);
            if (left > 0) {
                recharge = "आपका अगला महीना " + dueTxt + " को पूरा होगा। इसी तारीख़ को आपको अपना रिचार्ज करवाना है (अब "
                        + left + " दिन बाक़ी)।";
            } else {
                recharge = "आज (" + dueTxt + ") आपका महीना पूरा हो रहा है। कृपया आज ही अपना रिचार्ज करवा लें।";
            }
        }
        String out = template
                .replace("{name}", n)
                .replace("{mobile}", mobile == null || mobile.trim().isEmpty() ? "-" : mobile.trim())
                .replace("{village}", village == null || village.trim().isEmpty() ? "-" : village.trim())
                .replace("{father}", father == null || father.trim().isEmpty() ? "-" : father.trim())
                .replace("{start}", start == null || start.trim().isEmpty() ? "-" : start.trim())
                .replace("{today}", dateText(today))
                .replace("{month}", ORDINAL[k] + " महीना")
                .replace("{status}", status)
                .replace("{recharge}", recharge);
        return out.replaceAll("\n{3,}", "\n\n").trim();
    }

    /** भेजने के लिए तैयार मैसेज */
    public static String message(Context c, String stage, String name, String mobile,
                                 String village, String father, String start) {
        return fill(template(c), stage, name, mobile, village, father, start);
    }

    /** WhatsApp के लिए नंबर: 10 अंक हो तो आगे 91 जोड़ता है, वरना null */
    public static String waNumber(String mobile) {
        if (mobile == null) return null;
        String d = mobile.replaceAll("[^0-9]", "");
        if (d.length() == 10) return "91" + d;
        if (d.length() == 11 && d.startsWith("0")) return "91" + d.substring(1);
        if (d.length() >= 12) return d;
        return null;
    }
}
