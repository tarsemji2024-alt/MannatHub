package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * फोटो + टेक्स्ट को जोड़कर JPG कार्ड बनाने वाली क्लास।
 * - ऊपर 50% OfferPhoto (बिना खिंचे/पिचके)
 * - नीचे 50% कस्टमर की जानकारी, सस्पेंड नोटिस और 2-लाइन OTP चेतावनी
 * - CustomerCard.java अलग है (वह JioActivity की स्क्रीन पर UI कार्ड दिखाता है)।
 */
public final class CustomerCardBuilder {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    public static final class CardData {
        public String name = "";
        public String father = "";
        public String mobile = "";
        public String village = "";
        public String address = "";
        public String wo = "";
        public String devices = "";
        public String note = "आपका कनेक्शन सस्पेंड हो चुका है, कृपया इसमें अब रिचार्ज न करें।";
        public String warningTop = "⚠️ चेतावनी: यदि कोई भी इंजीनियर आपको वाईफाई लेने के लिए आता है,";
        public String warningBottom = "तो बिना OTP के वाईफाई न दें; इससे आपको आने वाले समय में दिक्कत आ सकती है।";
    }

    public interface Callback {
        void onReady(File cardFile);
        void onError(String reason);
    }

    private CustomerCardBuilder() { }

    public static void buildAsync(final Context ctx, final File posterFile, final String tag,
                                  final CardData data, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        IO.execute(() -> {
            try {
                File f = buildSync(app, posterFile, tag, data);
                if (cb != null) cb.onReady(f);
            } catch (Exception e) {
                if (cb != null) cb.onError(e.getMessage() == null ? "कार्ड नहीं बना" : e.getMessage());
            }
        });
    }

    public static File buildSync(Context ctx, File posterFile, String tag, CardData d) throws Exception {
        if (posterFile == null || !posterFile.exists()) throw new IllegalStateException("फ़ोटो नहीं मिली");
        Bitmap poster = BitmapFactory.decodeFile(posterFile.getAbsolutePath());
        if (poster == null) throw new IllegalStateException("फ़ोटो नहीं खुल सकी");
        if (d == null) d = new CardData();

        int w = Math.max(720, poster.getWidth());
        int photoH = poster.getHeight();
        int cardH = Math.max(photoH, 760);
        Bitmap out = Bitmap.createBitmap(w, photoH + cardH, Bitmap.Config.ARGB_8888);

        Canvas cv = new Canvas(out);
        cv.drawColor(Color.parseColor("#0F1018"));

        Rect src = new Rect(0, 0, poster.getWidth(), poster.getHeight());
        Rect dst = new Rect(0, 0, w, photoH);
        cv.drawBitmap(poster, src, dst, null);
        poster.recycle();

        float pad = w * 0.04f;
        float top = photoH + pad * 0.65f;

        TextPaint greetPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        greetPaint.setColor(Color.WHITE);
        greetPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        greetPaint.setTextSize(w * 0.046f);
        String nameSafe = (d.name == null || d.name.trim().isEmpty()) ? "जी," : d.name.trim() + " जी,";
        cv.drawText("नमस्ते " + nameSafe, pad, top + greetPaint.getTextSize(), greetPaint);

        float colTop = top + greetPaint.getTextSize() + pad * 0.9f;
        float colBot = photoH + cardH - w * 0.25f;
        float midX = w * 0.50f;

        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(Color.parseColor("#475569"));
        borderPaint.setStrokeWidth(Math.max(2f, w * 0.003f));
        RectF leftRect = new RectF(pad, colTop, midX - pad * 0.35f, colBot);
        cv.drawRoundRect(leftRect, 16f, 16f, borderPaint);

        Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(Color.parseColor("#64748B"));
        linePaint.setStrokeWidth(Math.max(3f, w * 0.004f));
        cv.drawLine(midX, colTop, midX, colBot, linePaint);

        String leftText = joinNonEmpty("\n",
                lineIf("Father", d.father),
                lineIf("Mobile", d.mobile),
                lineIf("Village", d.village),
                lineIf("Address", d.address));
        String rightText = joinNonEmpty("\n",
                lineIf("WO", d.wo),
                d.devices == null ? "" : d.devices.trim());

        drawBlock(cv, leftText, leftRect.left + pad * 0.45f, leftRect.top + pad * 0.45f,
                leftRect.width() - pad * 0.9f, w * 0.032f, Color.WHITE);
        drawBlock(cv, rightText, midX + pad * 0.55f, colTop + pad * 0.45f,
                w - midX - pad * 1.15f, w * 0.033f, Color.parseColor("#93C5FD"));

        float suspTop = colBot + pad * 0.38f;
        float suspH = w * 0.085f;
        Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boxPaint.setColor(Color.parseColor("#7F1D1D"));
        RectF suspRect = new RectF(pad, suspTop, w - pad, suspTop + suspH);
        cv.drawRoundRect(suspRect, 16f, 16f, boxPaint);
        borderPaint.setColor(Color.parseColor("#EF4444"));
        cv.drawRoundRect(suspRect, 16f, 16f, borderPaint);
        drawCentered(cv, d.note, suspRect.left + 12, suspRect.top + 4, suspRect.right - 12, suspRect.bottom - 4,
                w * 0.028f, Color.WHITE);

        float warnTop = suspTop + suspH + pad * 0.35f;
        float warnH = w * 0.118f;
        boxPaint.setColor(Color.parseColor("#451A03"));
        RectF warnRect = new RectF(pad, warnTop, w - pad, warnTop + warnH);
        cv.drawRoundRect(warnRect, 16f, 16f, boxPaint);
        borderPaint.setColor(Color.parseColor("#F59E0B"));
        borderPaint.setStrokeWidth(Math.max(3f, w * 0.005f));
        cv.drawRoundRect(warnRect, 16f, 16f, borderPaint);
        drawCentered(cv, d.warningTop, warnRect.left + 12, warnRect.top + 4, warnRect.right - 12,
                warnRect.top + warnH * 0.52f, w * 0.025f, Color.parseColor("#FDE68A"));
        drawCentered(cv, d.warningBottom, warnRect.left + 12, warnRect.top + warnH * 0.48f,
                warnRect.right - 12, warnRect.bottom - 4, w * 0.022f, Color.WHITE);

        File dir = new File(ctx.getCacheDir(), "wa_cards");
        if (!dir.exists()) //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        String safe = (tag == null ? "card" : tag.replaceAll("\\W+", ""));
        File outFile = new File(dir, "card_" + safe + ".jpg");
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            out.compress(Bitmap.CompressFormat.JPEG, 88, fos);
        }
        out.recycle();
        return outFile;
    }

    public static void deleteFile(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static String lineIf(String k, String v) {
        return (v == null || v.trim().isEmpty()) ? "" : k + ": " + v.trim();
    }

    private static String joinNonEmpty(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(p.trim());
        }
        return sb.toString();
    }

    private static void drawBlock(Canvas cv, String text, float x, float y, float maxW, float size, int color) {
        if (text == null || text.isEmpty()) return;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(color);
        tp.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        tp.setTextSize(size);
        StaticLayout sl = StaticLayout.Builder.obtain(text, 0, text.length(), tp, Math.max(120, (int) maxW))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.18f)
                .build();
        cv.save();
        cv.translate(x, y);
        sl.draw(cv);
        cv.restore();
    }

    private static void drawCentered(Canvas cv, String text, float l, float t, float r, float b, float size, int color) {
        if (text == null || text.isEmpty()) return;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(color);
        tp.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        int maxW = Math.max(100, (int) (r - l));
        float curSize = size;
        tp.setTextSize(curSize);
        StaticLayout sl = StaticLayout.Builder.obtain(text, 0, text.length(), tp, maxW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(2f, 1.05f)
                .build();
        while (sl.getHeight() > (b - t) && curSize > 12f) {
            curSize -= 1f;
            tp.setTextSize(curSize);
            sl = StaticLayout.Builder.obtain(text, 0, text.length(), tp, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(2f, 1.05f)
                    .build();
        }
        cv.save();
        float y = t + Math.max(0f, ((b - t) - sl.getHeight()) * 0.5f);
        cv.translate(l, y);
        sl.draw(cv);
        cv.restore();
    }
}
