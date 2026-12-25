package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * तीन तय डिज़ाइन (assets/cards/*.jpg) पर सिर्फ़ कस्टमर की जानकारी लिखता है।
 * जो जानकारी नहीं है, वह खाना खाली रहता है।
 */
final class CardMaker {
    private CardMaker() { }

    static final int RED = 1, JIO = 2, PHONE = 3;

    static final class Data {
        int type = PHONE;
        String name = "", father = "", mobile = "", village = "", address = "", wo = "";
        String startDate = "";
        int planMonths = 0;
        final List<String[]> devs = new ArrayList<>();   // {"IDU SR", "R123..."}
    }

    private static final int WHITE = 0xFFFFFFFF, YELLOW = 0xFFFFE234;

    static File cardFile(Context c) {
        File d = new File(c.getFilesDir(), "offer");
        if (!d.exists()) d.mkdirs();
        return new File(d, "card_" + java.util.UUID.randomUUID().toString().replace("-", "") + ".jpg");
    }

    static void deleteTemp(Context c) {
        try { new File(new File(c.getFilesDir(), "offer"), "card_tmp.jpg").delete(); } catch (Exception ignored) { }
    }

    /** message अब कार्ड पर नहीं लिखा जाता (डिज़ाइन तय है); null लौटे तो कार्ड नहीं बना */
    static File make(Context ctx, Data d, String message) {
        Bitmap out = null;
        try {
            String asset = d.type == RED ? "cards/red.jpg" : d.type == JIO ? "cards/jio.jpg" : "cards/phone.jpg";
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inMutable = true;
            o.inScaled = false;
            try (InputStream in = ctx.getAssets().open(asset)) {
                out = BitmapFactory.decodeStream(in, null, o);
            }
            if (out == null) return null;
            Canvas cv = new Canvas(out);
            if (d.type == RED) red(cv, d);
            else if (d.type == JIO) jio(cv, d);
            else phone(cv, d);

            File f = cardFile(ctx);
            try (FileOutputStream fo = new FileOutputStream(f)) {
                out.compress(Bitmap.CompressFormat.JPEG, 92, fo);
            }
            SendDiagnostics.step(ctx, "Build card", "SUCCESS", "Card image created: " + f.getName() + ", bytes=" + f.length());
            return f;
        } catch (Throwable t) {
            SendDiagnostics.step(ctx, "Build card", "FAIL", t.getClass().getSimpleName() + ": " + t.getMessage());
            return null;
        } finally {
            if (out != null) out.recycle();
        }
    }

    private static void red(Canvas c, Data d) {
        line(c, "नमस्ते जी, ", clean(d.name), "", 48, 708, 980, 58, false);
        value(c, d.mobile, 163, 836, 345, 48, true);
        value(c, d.village, 170, 986, 335, 48, true);
        value(c, d.father, 170, 1122, 800, 50, true);

        // दो डिब्बे: पहले IDU, दूसरे में STB; ODU/C6 खाली डिब्बे में जाता है
        String[][] slot = new String[2][];
        List<String[]> rest = new ArrayList<>();
        for (String[] v : d.devs) {
            if (v[0].startsWith("IDU") && slot[0] == null) slot[0] = v;
            else if (v[0].startsWith("STB") && slot[1] == null) slot[1] = v;
            else rest.add(v);
        }
        for (int i = 0; i < 2; i++) if (slot[i] == null && !rest.isEmpty()) slot[i] = rest.remove(0);
        int[] y = {788, 935};
        for (int i = 0; i < 2; i++) {
            String label = slot[i] != null ? slot[i][0] : (i == 0 ? "IDU SR" : "STB SR");
            center(c, label, 830, y[i], 290, 36, YELLOW);
            if (slot[i] != null) center(c, slot[i][1], 830, y[i] + 49, 290, 44, WHITE);
        }
        if (!rest.isEmpty()) center(c, rest.get(0)[0] + ": " + rest.get(0)[1], 540, 1170, 700, 24, WHITE);

        String warn = "ज़रूरी चेतावनी: अगर किसी का फ़ोन आए और वह डिवाइस मांगे, तो उसे डिवाइस तभी जमा करवाएँ "
                + "जब वह व्यक्ति आपसे OTP लेकर डिवाइस जमा करे। और OTP के बिना किसी को भी डिवाइस जमा न करवाएँ। "
                + "कई लोग WiFi डिवाइस उतारकर ले जा रहे हैं और वह ग्राहक के नाम से जमा नहीं हो रहा, "
                + "जिससे बाद में परेशानी हो सकती है।";
        SpannableString s = new SpannableString(warn);
        s.setSpan(new ForegroundColorSpan(YELLOW), 0, "ज़रूरी चेतावनी:".length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextPaint p = paint(31, WHITE, Typeface.DEFAULT_BOLD);
        StaticLayout sl;
        while (true) {
            sl = StaticLayout.Builder.obtain(s, 0, s.length(), p, 890)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
            if (sl.getHeight() <= 228 || p.getTextSize() <= 20) break;
            p.setTextSize(p.getTextSize() - 1);
        }
        c.save();
        c.translate(148, 1192 + Math.max(0, (228 - sl.getHeight()) / 2f));
        sl.draw(c);
        c.restore();
    }

    private static void jio(Canvas c, Data d) {
        line(c, "नमस्ते ", clean(d.name), " जी,", 501, 645, 920, 66, true);
        value(c, d.father, 178, 803, 300, 46, true);
        value(c, d.mobile, 178, 930, 300, 46, true);
        value(c, d.village, 178, 1059, 300, 46, true);
        wrapped(c, d.address, 178, 1154, 300, 92, 38);
        String idu = "", stb = "", odu = "";
        for (String[] v : d.devs) {
            if (v[0].startsWith("IDU")) idu = v[1];
            else if (v[0].startsWith("STB")) stb = v[1];
            else odu = v[1];
        }
        value(c, idu, 662, 829, 300, 36, false);
        value(c, stb, 662, 995, 300, 36, false);
        value(c, odu, 662, 1153, 300, 36, false);

        Date start = Reminder.parseDate(d.startDate);
        if (start != null) {
            center(c, Reminder.format(start), 278, 1348, 250, 40, WHITE);
            if (d.planMonths > 0) {
                Calendar k = Calendar.getInstance();
                k.setTime(start);
                k.add(Calendar.MONTH, d.planMonths);
                k.add(Calendar.DAY_OF_MONTH, -1);
                center(c, Reminder.format(k.getTime()), 590, 1348, 250, 40, WHITE);
            }
        }
        if (d.planMonths > 0) center(c, d.planMonths + " महीने", 873, 1346, 185, 46, WHITE);
    }

    private static void phone(Canvas c, Data d) {
        line(c, "नमस्ते ", clean(d.name), " जी,", 512, 602, 940, 66, true);
        value(c, d.mobile, 188, 752, 330, 50, true);
        value(c, d.village, 188, 904, 330, 50, true);
    }

    private static String clean(String s) { return s == null ? "" : s.trim(); }

    private static TextPaint paint(float size, int color, Typeface tf) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(tf);
        return p;
    }

    private static void fit(TextPaint p, String s, float maxW) {
        while (p.getTextSize() > 14 && p.measureText(s) > maxW) p.setTextSize(p.getTextSize() - 1);
    }

    private static float baseline(TextPaint p, float cy) {
        return cy - (p.ascent() + p.descent()) / 2;
    }

    private static void value(Canvas c, String s, float x, float cy, float maxW, float size, boolean serif) {
        s = clean(s);
        if (s.isEmpty()) return;
        TextPaint p = paint(size, WHITE, serif ? Typeface.create(Typeface.SERIF, Typeface.BOLD) : Typeface.DEFAULT_BOLD);
        fit(p, s, maxW);
        c.drawText(s, x, baseline(p, cy), p);
    }

    private static void center(Canvas c, String s, float cx, float cy, float maxW, float size, int color) {
        TextPaint p = paint(size, color, Typeface.DEFAULT_BOLD);
        fit(p, s, maxW);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, cx, baseline(p, cy), p);
    }

    /** नमस्ते वाली लाइन: नाम पीला, बाकी सफ़ेद */
    private static void line(Canvas c, String a, String name, String b, float x, float cy, float maxW,
                             float size, boolean centered) {
        TextPaint p = paint(size, WHITE, Typeface.create(Typeface.SERIF, Typeface.BOLD));
        if (name.isEmpty()) a = a.trim() + " ";
        fit(p, a + name + b, maxW);
        float left = centered ? x - p.measureText(a + name + b) / 2 : x;
        float y = baseline(p, cy);
        c.drawText(a, left, y, p);
        left += p.measureText(a);
        p.setColor(YELLOW);
        c.drawText(name, left, y, p);
        left += p.measureText(name);
        p.setColor(WHITE);
        c.drawText(b, left, y, p);
    }

    /** पता: ज़्यादा से ज़्यादा दो लाइन */
    private static void wrapped(Canvas c, String s, float x, float top, int w, int h, float size) {
        s = clean(s);
        if (s.isEmpty()) return;
        TextPaint p = paint(size, WHITE, Typeface.create(Typeface.SERIF, Typeface.BOLD));
        StaticLayout sl;
        while (true) {
            sl = StaticLayout.Builder.obtain(s, 0, s.length(), p, w).setIncludePad(false).build();
            if ((sl.getHeight() <= h && sl.getLineCount() <= 2) || p.getTextSize() <= 18) break;
            p.setTextSize(p.getTextSize() - 1);
        }
        c.save();
        c.clipRect(x, top, x + w, top + h);
        c.translate(x, top);
        sl.draw(c);
        c.restore();
    }
}
