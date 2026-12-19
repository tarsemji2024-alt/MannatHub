package com.mannatcommunication.hub;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** कनेक्शन की तारीख और चुने गए प्लान (1-12 महीने) से महीने गिनना व WhatsApp मैसेज बनाना */
public class Reminder {

    public static final int MIN_MONTHS = 1;
    public static final int MAX_MONTHS = 12;
    public static final int TARGET_MONTHS = 4;
    /** प्लान पूरा होने से इतने दिन पहले मुख्य रिमाइंडर शुरू */
    public static final int NOTICE_DAYS = 5;
    private static final String FMT = "dd-MM-yyyy";

    private static final String[] WEEKDAYS = {"रविवार", "सोमवार", "मंगलवार", "बुधवार", "गुरुवार", "शुक्रवार", "शनिवार"};
    private static final String[] MONTHS = {"जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून", "जुलाई",
            "अगस्त", "सितंबर", "अक्टूबर", "नवंबर", "दिसंबर"};
    private static final String[] ORDINAL = {
            "", "पहला", "दूसरा", "तीसरा", "चौथा", "पाँचवाँ", "छठा",
            "सातवाँ", "आठवाँ", "नौवाँ", "दसवाँ", "ग्यारहवाँ", "बारहवाँ"
    };

    public static int clampMonths(int months) {
        if (months < MIN_MONTHS) return MIN_MONTHS;
        if (months > MAX_MONTHS) return MAX_MONTHS;
        return months;
    }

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
    public static Calendar dueDate(Date start, int k) {
        Calendar c = Calendar.getInstance();
        c.setTime(start);
        c.add(Calendar.MONTH, Math.max(1, k));
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    public static long daysBetween(Calendar from, Calendar to) {
        long diffMs = to.getTimeInMillis() - from.getTimeInMillis();
        return Math.round(diffMs / 86400000.0);
    }

    /** पूरे हो चुके महीने; तारीख न हो तो -1 */
    public static int monthsCompleted(String start) {
        Date s = parseDate(start);
        if (s == null) return -1;
        Calendar today = midnight();
        int m = 0;
        while (m < 1200) {
            Calendar c = dueDate(s, m + 1);
            if (c.after(today)) break;
            m++;
        }
        return m;
    }

    public static boolean isDue(String start) {
        return isDue(start, TARGET_MONTHS);
    }

    public static boolean isDue(String start, int planMonths) {
        int pm = clampMonths(planMonths);
        return monthsCompleted(start) >= pm;
    }

    public static boolean isPending(String start, String reminded) {
        return isDue(start) && (reminded == null || reminded.trim().isEmpty());
    }

    /** भेजे जा चुके स्टेज की सूची ("1,2,P3") में यह स्टेज है? */
    public static boolean hasStage(String stages, String s) {
        return stages != null && ("," + stages + ",").contains("," + s + ",");
    }

    public static String stageDue(String start, String reminded, String stages) {
        return stageDue(start, reminded, stages, TARGET_MONTHS);
    }

    /**
     * प्लान समाप्ति (start + planMonths) से NOTICE_DAYS (5) दिन पहले से प्लान रिमाइंडर ड्यू माना जाता है।
     * यदि प्लान के बीच का कोई महीना भी 5 दिन में पूरा हो रहा हो, तो मासिक याद स्टेज ("M1".."M12") भी देता है।
     */
    public static String stageDue(String start, String reminded, String stages, int planMonths) {
        Date s = parseDate(start);
        if (s == null) return null;
        String rem = reminded == null ? "" : reminded.trim();
        if (rem.equals("NO-WA")) return null;
        int pm = clampMonths(planMonths);
        Calendar today = midnight();

        Calendar planEnd = dueDate(s, pm);
        long daysToPlanEnd = daysBetween(today, planEnd);
        String planKey = "P" + pm;
        if (daysToPlanEnd <= NOTICE_DAYS) {
            if (!rem.isEmpty() || hasStage(stages, planKey)) return null;
            return planKey;
        }

        int topMonthNotice = 0;
        for (int k = 1; k < pm; k++) {
            long left = daysBetween(today, dueDate(s, k));
            if (left <= NOTICE_DAYS && left >= 0) {
                topMonthNotice = k;
            }
        }
        if (topMonthNotice > 0) {
            String mKey = "M" + topMonthNotice;
            return hasStage(stages, mKey) ? null : mKey;
        }
        return null;
    }

    public static String statusText(String start, String reminded) {
        return statusText(start, reminded, null, TARGET_MONTHS);
    }

    public static String statusText(String start, String reminded, String stages) {
        return statusText(start, reminded, stages, TARGET_MONTHS);
    }

    public static String statusText(String start, String reminded, String stages, int planMonths) {
        Date s = parseDate(start);
        if (s == null) return "";
        int pm = clampMonths(planMonths);
        int m = Math.max(0, monthsCompleted(start));
        Calendar today = midnight();
        Calendar planEnd = dueDate(s, pm);
        long planDaysLeft = daysBetween(today, planEnd);
        boolean noWa = reminded != null && reminded.trim().equals("NO-WA");

        String planInfo = pm + "M प्लान (" + format(planEnd.getTime()) + ")";
        String dayInfo;
        if (planDaysLeft > 0) {
            dayInfo = "समाप्ति में " + planDaysLeft + " दिन बाक़ी";
        } else if (planDaysLeft == 0) {
            dayInfo = "आज प्लान पूरा हो रहा है";
        } else {
            dayInfo = Math.abs(planDaysLeft) + " दिन पहले पूरा हुआ";
        }

        String base = "महीना " + Math.min(pm, m + 1) + "/" + pm + " • " + planInfo + " • " + dayInfo;
        if (noWa) return base + " • ⚠ WhatsApp पर नहीं";
        if (reminded != null && !reminded.trim().isEmpty()) {
            return base + " • ✔ मैसेज भेजा " + reminded.trim();
        }
        if (stageDue(start, reminded, stages, pm) != null) {
            return base + " • ⏰ 5-दिन अलर्ट बाक़ी";
        }
        if (stages != null && !stages.trim().isEmpty()) {
            return base + " • ✔ याद भेजी गई";
        }
        return base;
    }

    public static String stageShort(String stage) {
        if (stage == null) return "रिमाइंडर";
        if (stage.startsWith("P")) {
            try {
                int m = clampMonths(Integer.parseInt(stage.substring(1)));
                return m + " महीने का प्लान (5 दिन पहले)";
            } catch (Exception ignored) { }
        }
        if (stage.startsWith("M")) {
            try {
                int m = clampMonths(Integer.parseInt(stage.substring(1)));
                return ORDINAL[m] + " महीना (मासिक याद)";
            } catch (Exception ignored) { }
        }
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
                + "आपके Jio AirFiber कनेक्शन का विवरण: मोबाइल {mobile}, जगह {village}, प्लान {plan}।\n\n"
                + "{status}\n"
                + "{recharge}\n\n"
                + "नया कनेक्शन या रिचार्ज करवाना हो तो तरसेम जी (मन्नत कम्युनिकेशन, मूनक) के नंबर 9988863580 पर संपर्क करें।\n\n"
                + "धन्यवाद।";
    }

    private static android.content.SharedPreferences tp(Context c) {
        return c.getSharedPreferences("msg_templates", Context.MODE_PRIVATE);
    }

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

    public static String fill(String template, String stage, String name, String mobile,
                              String village, String father, String start) {
        return fill(template, stage, name, mobile, village, father, start, TARGET_MONTHS);
    }

    public static String fill(String template, String stage, String name, String mobile,
                              String village, String father, String start, int planMonths) {
        int pm = clampMonths(planMonths);
        int k = 1;
        if (stage != null) {
            String digits = stage.replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) {
                try { k = clampMonths(Integer.parseInt(digits)); } catch (Exception ignored) { }
            }
        }
        String n = (name == null || name.trim().isEmpty()) ? "ग्राहक" : name.trim();
        Calendar today = midnight();
        String status = "";
        String recharge = "";
        Date s = parseDate(start);
        if (s != null) {
            int m = Math.max(0, monthsCompleted(start));
            Calendar base = dueDate(s, m);
            long d = Math.max(0, daysBetween(base, today));
            int nextCycleMonth = Math.min(pm, m + 1);
            Calendar nextDue = dueDate(s, nextCycleMonth);
            long nextLeft = daysBetween(today, nextDue);

            Calendar planEnd = dueDate(s, pm);
            long planLeft = daysBetween(today, planEnd);

            String elapsed;
            if (m > 0 && d > 0) elapsed = m + " महीने " + d + " दिन";
            else if (m > 0) elapsed = m + " महीने";
            else elapsed = d + " दिन";

            status = "आपका कनेक्शन " + start.trim() + " को लगा था (" + pm + " महीने का प्लान)। आज तक " + elapsed + " हो चुके हैं।";

            StringBuilder rec = new StringBuilder();
            if (nextLeft > 0) {
                rec.append("वर्तमान महीने/चक्र की समाप्ति ").append(dateText(nextDue))
                        .append(" को है (").append(nextLeft).append(" दिन बाक़ी)। ");
            } else if (nextLeft == 0) {
                rec.append("आज (").append(dateText(nextDue)).append(") वर्तमान महीना पूरा हो रहा है। ");
            } else {
                rec.append("वर्तमान महीना ").append(Math.abs(nextLeft)).append(" दिन पहले पूरा हो चुका है। ");
            }

            if (planLeft > 0) {
                rec.append("आपका ").append(pm).append(" महीने का प्लान ").append(dateText(planEnd))
                        .append(" को समाप्त होगा (प्लान में ").append(planLeft).append(" दिन बाक़ी");
                if (planLeft <= NOTICE_DAYS) rec.append(" — 5 दिन पहले रिचार्ज अलर्ट");
                rec.append(")।");
            } else if (planLeft == 0) {
                rec.append("आज (").append(dateText(planEnd)).append(") आपका ").append(pm)
                        .append(" महीने का प्लान पूरा हो रहा है। कृपया आज रिचार्ज करवा लें।");
            } else {
                rec.append("आपका ").append(pm).append(" महीने का प्लान ").append(dateText(planEnd))
                        .append(" को पूरा हो चुका है (").append(Math.abs(planLeft))
                        .append(" दिन निकल चुके हैं)। कृपया तुरंत रिचार्ज करवा लें।");
            }
            recharge = rec.toString();
        }
        String out = template
                .replace("{name}", n)
                .replace("{mobile}", mobile == null || mobile.trim().isEmpty() ? "-" : mobile.trim())
                .replace("{village}", village == null || village.trim().isEmpty() ? "-" : village.trim())
                .replace("{father}", father == null || father.trim().isEmpty() ? "-" : father.trim())
                .replace("{start}", start == null || start.trim().isEmpty() ? "-" : start.trim())
                .replace("{plan}", pm + (pm == 1 ? " महीना" : " महीने"))
                .replace("{today}", dateText(today))
                .replace("{month}", ORDINAL[k] + " महीना")
                .replace("{status}", status)
                .replace("{recharge}", recharge);
        return out.replaceAll("\n{3,}", "\n\n").trim();
    }

    public static String message(Context c, String stage, String name, String mobile,
                                 String village, String father, String start) {
        return message(c, stage, name, mobile, village, father, start, TARGET_MONTHS);
    }

    public static String message(Context c, String stage, String name, String mobile,
                                 String village, String father, String start, int planMonths) {
        return fill(template(c), stage, name, mobile, village, father, start, planMonths);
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
