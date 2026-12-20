package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * हर कस्टमर के लिए एक JPG कार्ड बनाता है: ऊपर पोस्टर फ़ोटो, नीचे कस्टमर की जानकारी
 * (नाम, पिता, मोबाइल, गाँव, पता, वर्क ऑर्डर, डिवाइस) और उसके नीचे मैसेज के रंगीन डिब्बे।
 * (50_50.html के डिज़ाइन जैसा, पर नीचे का हिस्सा मैसेज की लंबाई के हिसाब से बढ़ता है)
 */
final class CardMaker {
    private CardMaker() { }

    static final class Data {
        String name = "", father = "", mobile = "", village = "", address = "", wo = "";
        /** {"IDU SR", "R123..."} ... (ज़्यादा से ज़्यादा 3 दिखते हैं) */
        final List<String[]> devs = new ArrayList<>();
    }

    private static final int W = 1080;
    private static final int[] DEV_COLORS = {0xFFA78BFA, 0xFFFBBF24, 0xFF38BDF8};
    // {भराव, किनारा, लिखावट}: लाल, पीला, हरा, फिर दोहराओ
    private static final int[][] BOX = {
            {0x33EF4444, 0xFFEF4444, 0xFFFECACA},
            {0x33F59E0B, 0xFFF59E0B, 0xFFFDE047},
            {0x3322C55E, 0xFF22C55E, 0xFFBBF7D0},
    };

    static File cardFile(Context c) {
        File d = new File(c.getFilesDir(), "offer");
        if (!d.exists()) d.mkdirs();
        return new File(d, "card_" + java.util.UUID.randomUUID().toString().replace("-", "") + ".jpg");
    }

    static void deleteTemp(Context c) {
        try { new File(new File(c.getFilesDir(), "offer"), "card_tmp.jpg").delete(); } catch (Exception ignored) { }
    }

    /** null = बन नहीं पाया (पोस्टर फ़ोटो नहीं मिली वग़ैरह) */
    static File make(Context ctx, Data d, String message) {
        Bitmap poster = null, out = null;
        try {
            File pf = OfferPhoto.file(ctx);
            if (pf == null) { SendDiagnostics.step(ctx, "Build card", "FAIL", "Offer photo file is missing"); return null; }
            BitmapFactory.Options bo = new BitmapFactory.Options();
            bo.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(pf.getAbsolutePath(), bo);
            int sample = 1;
            while (bo.outWidth / (sample * 2) >= W) sample *= 2;
            bo.inJustDecodeBounds = false;
            bo.inSampleSize = sample;
            poster = BitmapFactory.decodeFile(pf.getAbsolutePath(), bo);
            if (poster == null) { SendDiagnostics.step(ctx, "Build card", "FAIL", "Offer photo could not be decoded"); return null; }
            int ph = Math.round(poster.getHeight() * (W / (float) poster.getWidth()));

            float pad = W * 0.045f;
            float inner = W - pad * 2;

            // ---------- नापना ----------
            TextPaint greetP = paint(W * 0.07f, 0xFFFDE047);
            String greet = d.name.trim().isEmpty() ? "नमस्ते जी," : "नमस्ते " + d.name.trim() + " जी,";
            fit(greetP, greet, inner, W * 0.034f);
            float greetH = greetP.getFontMetrics().descent - greetP.getFontMetrics().ascent;

            List<String[]> left = new ArrayList<>();
            addIf(left, "FATHER NAME", d.father);
            addIf(left, "MOBILE", d.mobile);
            addIf(left, "VILLAGE", d.village);
            addIf(left, "ADDRESS", d.address);
            List<String[]> right = new ArrayList<>();
            addIf(right, "WORK ORDER", d.wo);
            for (int i = 0; i < d.devs.size() && right.size() < 3; i++) addIf(right, d.devs.get(i)[0], d.devs.get(i)[1]);
            boolean hasRight = !right.isEmpty();
            boolean hasLeft = !left.isEmpty();

            float gap = W * 0.038f;
            float leftW = hasRight && hasLeft ? (inner - gap) * 0.5f : inner;
            float rightW = hasLeft ? inner - gap - leftW : inner;
            float lPad = leftW * 0.075f;
            float lInner = leftW - lPad * 2;

            TextPaint lblP = paint(W * 0.032f, 0xFFA78BFA);
            TextPaint valP = paint(W * 0.052f, Color.WHITE);
            List<StaticLayout> lVals = new ArrayList<>();
            float leftH = 0;
            for (String[] it : left) {
                StaticLayout sl = layout(it[1], valP, (int) lInner, Layout.Alignment.ALIGN_NORMAL);
                lVals.add(sl);
                leftH += lblP.getTextSize() * 1.3f + sl.getHeight() + W * 0.03f;
            }
            leftH += W * 0.03f;

            float rCardH = W * 0.185f, rGap = W * 0.02f;
            float rightH = right.size() * rCardH + Math.max(0, right.size() - 1) * rGap;
            float gridH = Math.max(Math.max(leftH, rightH), (hasLeft || hasRight) ? W * 0.3f : 0);
            if (!hasLeft && !hasRight) gridH = 0;

            float bPadX = W * 0.028f, bPadY = W * 0.026f, bGap = W * 0.025f;
            List<StaticLayout> boxes = new ArrayList<>();
            float boxesH = 0;
            for (int i = 0; i < paragraphs(message).size(); i++) {
                String p = paragraphs(message).get(i);
                TextPaint tp = paint(W * 0.05f, BOX[i % 3][2]);
                StaticLayout sl = layout(p, tp, (int) (inner - bPadX * 2), Layout.Alignment.ALIGN_CENTER);
                boxes.add(sl);
                boxesH += sl.getHeight() + bPadY * 2 + bGap;
            }

            float padTop = W * 0.04f, padBot = W * 0.04f;
            float panelH = padTop + greetH + W * 0.03f + (gridH > 0 ? gridH + W * 0.03f : 0) + boxesH + padBot;
            int totalH = ph + Math.round(panelH);

            // ---------- बनाना ----------
            out = Bitmap.createBitmap(W, totalH, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawBitmap(poster, null, new RectF(0, 0, W, ph), new Paint(Paint.FILTER_BITMAP_FLAG));
            Paint bg = new Paint();
            bg.setShader(new LinearGradient(0, ph, 0, totalH, 0xFF14172B, 0xFF0D1020, Shader.TileMode.CLAMP));
            cv.drawRect(0, ph, W, totalH, bg);
            Paint seam = new Paint();
            seam.setColor(0xFF7C3AED);
            cv.drawRect(0, ph, W, ph + Math.max(4, W * 0.005f), seam);

            float y = ph + padTop;
            cv.drawText(greet, pad, y - greetP.getFontMetrics().ascent, greetP);
            y += greetH + W * 0.03f;

            if (gridH > 0) {
                float boxR = W * 0.024f, stroke = Math.max(3, W * 0.005f);
                float leftX = pad;
                float rightX = hasLeft ? pad + leftW + gap : pad;
                if (hasLeft) {
                    rrect(cv, leftX, y, leftW, gridH, boxR, 0x8C1E293B, 0xB8A78BFA, stroke);
                    float step = (gridH - W * 0.03f) / left.size();
                    float cy0 = y + W * 0.015f;
                    for (int i = 0; i < left.size(); i++) {
                        StaticLayout sl = lVals.get(i);
                        float contentH = lblP.getTextSize() * 1.3f + sl.getHeight();
                        float top = cy0 + i * step + Math.max(0, (step - contentH) / 2);
                        if (i > 0) {
                            Paint sep = new Paint();
                            sep.setColor(0x38949EAB);
                            cv.drawRect(leftX + lPad, cy0 + i * step, leftX + lPad + lInner, cy0 + i * step + 2, sep);
                        }
                        cv.drawText(left.get(i)[0], leftX + lPad, top - lblP.getFontMetrics().ascent, lblP);
                        cv.save();
                        cv.translate(leftX + lPad, top + lblP.getTextSize() * 1.3f);
                        sl.draw(cv);
                        cv.restore();
                    }
                }
                if (hasRight) {
                    if (hasLeft) {
                        Paint dv = new Paint();
                        dv.setShader(new LinearGradient(0, y, 0, y + gridH, 0x4D8B5CF6, 0xFAA78BFA, Shader.TileMode.MIRROR));
                        cv.drawRect(pad + leftW + gap / 2 - 3, y, pad + leftW + gap / 2 + 3, y + gridH, dv);
                    }
                    float ch = Math.min(W * 0.24f, (gridH - rGap * (right.size() - 1)) / right.size());
                    float ry = y + Math.max(0, (gridH - (right.size() * ch + (right.size() - 1) * rGap)) / 2);
                    for (int i = 0; i < right.size(); i++) {
                        int accent = i == 0 && d.wo.trim().length() > 0 ? 0xFF38BDF8 : DEV_COLORS[(i - (d.wo.trim().isEmpty() ? 0 : 1) + 3) % 3];
                        rrect(cv, rightX, ry, rightW, ch, boxR, (accent & 0x00FFFFFF) | 0x28000000, accent, stroke);
                        TextPaint lp = paint(W * 0.03f, accent);
                        TextPaint vp = paint(W * 0.062f, Color.WHITE);
                        fit(vp, right.get(i)[1], rightW * 0.85f, W * 0.032f);
                        float th = lp.getTextSize() * 1.3f + vp.getTextSize() * 1.15f;
                        float ty = ry + Math.max(4, (ch - th) / 2);
                        cv.drawText(right.get(i)[0].toUpperCase(Locale.ROOT), rightX + rightW * 0.07f, ty - lp.getFontMetrics().ascent, lp);
                        cv.drawText(right.get(i)[1], rightX + rightW * 0.07f, ty + lp.getTextSize() * 1.3f - vp.getFontMetrics().ascent, vp);
                        ry += ch + rGap;
                    }
                }
                y += gridH + W * 0.03f;
            }

            for (int i = 0; i < boxes.size(); i++) {
                StaticLayout sl = boxes.get(i);
                float bh = sl.getHeight() + bPadY * 2;
                int[] st = BOX[i % 3];
                rrect(cv, pad, y, inner, bh, W * 0.024f, st[0], st[1], Math.max(3, W * 0.005f));
                cv.save();
                cv.translate(pad + bPadX, y + bPadY);
                sl.draw(cv);
                cv.restore();
                y += bh + bGap;
            }

            File f = cardFile(ctx);
            try (FileOutputStream fo = new FileOutputStream(f)) {
                out.compress(Bitmap.CompressFormat.JPEG, 92, fo);
            }
            SendDiagnostics.step(ctx, "Build card", "SUCCESS", "Card image created: " + f.getName() + ", bytes=" + f.length());
            return f;
        } catch (Throwable t) {
            SendDiagnostics.step(ctx, "Build card", "FAIL", t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()));
            return null;
        } finally {
            if (poster != null) poster.recycle();
            if (out != null) out.recycle();
        }
    }

    // ------------------------------------------------------------------ टुकड़े

    private static List<String> paragraphs(String message) {
        List<String> r = new ArrayList<>();
        if (message == null) return r;
        for (String p : message.replace("\r", "").split("\n\\s*\n")) {
            String t = p.trim();
            if (!t.isEmpty()) r.add(t);
        }
        return r;
    }

    private static void addIf(List<String[]> l, String label, String v) {
        if (v != null && !v.trim().isEmpty()) l.add(new String[]{label, v.trim()});
    }

    private static TextPaint paint(float size, int color) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        return p;
    }

    /** लिखावट चौड़ाई में न समाए तो छोटी करो */
    private static void fit(TextPaint p, String s, float maxW, float minSize) {
        while (p.getTextSize() > minSize && p.measureText(s) > maxW) p.setTextSize(p.getTextSize() - 1);
    }

    private static StaticLayout layout(String s, TextPaint p, int width, Layout.Alignment a) {
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(10, width))
                .setAlignment(a).setLineSpacing(0, 1.18f).setIncludePad(false).build();
    }

    private static void rrect(Canvas c, float x, float y, float w, float h, float r, int fill, int stroke, float sw) {
        RectF rf = new RectF(x, y, x + w, y + h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(rf, r, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setColor(stroke);
        c.drawRoundRect(rf, r, r, p);
    }
}
