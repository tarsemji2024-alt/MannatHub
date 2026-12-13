package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Jio Customers लिस्ट का कस्टमर कार्ड। कार्ड का कोई भी बदलाव सिर्फ़ इसी फ़ाइल में करें। */
final class CustomerCard {

    /** कार्ड पर दबाने से क्या होगा, यह JioActivity बताती है */
    interface Actions {
        void edit();      // फ़ोटो
        void call();      // कार्ड, नंबर, कॉल बटन
        void whatsApp();  // WhatsApp बटन
    }

    // ---------- रंग: {कार्ड शुरू, कार्ड आख़िर, नाम का रंग} ----------
    private static final int[][] COLORS = {
            {0xFFC2620A, 0xFF6B3005, 0xFFFFE8C2},
            {0xFFCF1945, 0xFF740D2C, 0xFFFFD6DF},
            {0xFF0F7A4D, 0xFF063B27, 0xFFD1FAE5},
            {0xFF1D5FD1, 0xFF0C2A66, 0xFFDBEAFE},
            {0xFF7C2FC9, 0xFF3A1266, 0xFFEDE0FF},
            {0xFF0E7C86, 0xFF053A41, 0xFFCFFAFE},
    };
    private static final int FATHER_COLOR = 0xFFFFDD44;
    private static final int MOBILE_COLOR = 0xFF9BDDFB;
    private static final int PHOTO_COLOR = 0xFF6C5CFA;
    private static final int CALL_COLOR = 0xFF1565C0;
    private static final int WA_COLOR = 0xFF1FA855;

    private final Context ctx;

    private CustomerCard(Context ctx) {
        this.ctx = ctx;
    }

    static View build(Context ctx, JioActivity.CustomerItem c, int colorIndex, Bitmap photo,
                      String deviceLine, int callCount, int waCount, Actions actions) {
        return new CustomerCard(ctx).make(c, colorIndex, photo, deviceLine, callCount, waCount, actions);
    }

    private View make(JioActivity.CustomerItem c, int colorIndex, Bitmap photo, String deviceLine,
                      int callCount, int waCount, Actions actions) {
        int[] col = COLORS[colorIndex % COLORS.length];
        String name = c.name.trim();
        String mobileText = c.mobile.trim();
        boolean hasMobile = !mobileText.isEmpty();

        LinearLayout card = new LinearLayout(ctx);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{col[0], col[1]});
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(2), Color.WHITE);
        card.setBackground(bg);
        card.setElevation(dp(2));

        // ---------- फ़ोटो ----------
        PhotoView photoView = new PhotoView(ctx, photo,
                name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        photoView.setOnClickListener(v -> actions.edit());
        photoView.setOnLongClickListener(v -> {
            actions.call();
            return true;
        });
        photoView.setContentDescription("Edit " + name);
        card.addView(photoView, new LinearLayout.LayoutParams(dp(96), -1));

        LinearLayout right = column();
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1f);
        rightLp.leftMargin = dp(8);
        card.addView(right, rightLp);

        // ---------- नाम और उसके नीचे की लाइन ----------
        right.addView(text(name.isEmpty() ? "Unnamed customer" : name, 23, col[2], true));
        right.addView(new DividerView(ctx), new LinearLayout.LayoutParams(-1, dp(10)));

        LinearLayout lower = new LinearLayout(ctx);
        lower.setGravity(Gravity.BOTTOM);
        right.addView(lower, new LinearLayout.LayoutParams(-1, -2));

        // ---------- जानकारी ----------
        LinearLayout info = column();
        lower.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        if (deviceLine != null) info.addView(text(deviceLine, 13, 0xFFA7F3D0, true));
        if (!c.fatherName.trim().isEmpty()) {
            info.addView(text("Father: " + c.fatherName.trim(), 13, FATHER_COLOR, true));
        }
        TextView mobile = text(hasMobile ? mobileText : "Mobile not added", hasMobile ? 20 : 14,
                MOBILE_COLOR, true);
        if (hasMobile) mobile.setOnClickListener(v -> actions.call());
        info.addView(mobile);
        info.addView(text(c.location.trim().isEmpty() ? "Location not added" : c.location.trim(),
                14, Color.WHITE, true));
        info.addView(text("कॉल " + callCount + " • मैसेज " + waCount, 11, Color.WHITE, true));

        String month = Reminder.statusText(c.startDate, c.reminded, c.stages);
        if (!month.isEmpty()) {
            boolean due = Reminder.stageDue(c.startDate, c.reminded, c.stages) != null;
            TextView pill = text(month, 11, due ? 0xFFFDE68A : 0xFFA7F3D0, true);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(8), dp(3), dp(8), dp(3));
            pill.setBackground(rounded(0x99000000, 20));
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-1, -2);
            pillLp.topMargin = dp(5);
            info.addView(pill, pillLp);
        }

        // ---------- दाईं तरफ़: ऊपर कॉल, नीचे WhatsApp ----------
        if (hasMobile) {
            LinearLayout buttons = column();
            GradientDrawable frame = rounded(Color.WHITE, 14);
            buttons.setBackground(frame);
            buttons.setPadding(dp(1), dp(1), dp(1), dp(1));
            buttons.setClipToOutline(true);

            IconView call = new IconView(ctx, false);
            call.setBackgroundColor(CALL_COLOR);
            call.setContentDescription("Call " + name);
            call.setOnClickListener(v -> actions.call());
            buttons.addView(call, new LinearLayout.LayoutParams(-1, dp(46)));

            IconView wa = new IconView(ctx, true);
            wa.setBackgroundColor(WA_COLOR);
            wa.setContentDescription("WhatsApp " + name);
            wa.setOnClickListener(v -> actions.whatsApp());
            buttons.addView(wa, new LinearLayout.LayoutParams(-1, dp(46)));

            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(48), -2);
            bLp.leftMargin = dp(6);
            lower.addView(buttons, bLp);

            card.setOnClickListener(v -> actions.call());
            card.setContentDescription("Call " + name);
        }
        return card;
    }

    // ---------- छोटे सहायक ----------
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(float v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** गोल कोनों वाली फ़ोटो (या नाम का पहला अक्षर) और सफ़ेद बॉर्डर */
    private static final class PhotoView extends View {
        private final Bitmap bmp;
        private final String initial;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final float d;

        PhotoView(Context c, Bitmap bmp, String initial) {
            super(c);
            this.bmp = bmp;
            this.initial = initial;
            this.d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // ऊँचाई कार्ड के बाक़ी हिस्से से तय होती है, फ़ोटो से नहीं
            int h = MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hSpec) : 0;
            setMeasuredDimension(MeasureSpec.getSize(wSpec), h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            RectF r = new RectF(d, d, getWidth() - d, getHeight() - d);
            p.setStyle(Paint.Style.FILL);
            p.setColor(PHOTO_COLOR);
            if (bmp != null) {
                BitmapShader shader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float s = Math.max(r.width() / bmp.getWidth(), r.height() / bmp.getHeight());
                Matrix m = new Matrix();
                m.setScale(s, s);
                m.postTranslate(r.centerX() - bmp.getWidth() * s / 2, r.centerY() - bmp.getHeight() * s / 2);
                shader.setLocalMatrix(m);
                p.setShader(shader);
            }
            canvas.drawRoundRect(r, 14 * d, 14 * d, p);
            p.setShader(null);
            if (bmp == null) {
                p.setColor(Color.WHITE);
                p.setTextSize(36 * d);
                p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
                p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(initial, r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(Color.WHITE);
            canvas.drawRoundRect(r, 14 * d, 14 * d, p);
        }
    }

    /** नाम के नीचे की लाइन, बीच में हीरा */
    private static final class DividerView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        DividerView(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth() * 0.9f, mid = w / 2, y = getHeight() / 2f;
            p.setColor(Color.WHITE);
            p.setStrokeWidth(1.5f * d);
            canvas.drawLine(0, y, mid - 5 * d, y, p);
            canvas.drawLine(mid + 5 * d, y, w, y, p);
            Path diamond = new Path();
            diamond.moveTo(mid - 3.5f * d, y);
            diamond.lineTo(mid, y - 3.5f * d);
            diamond.lineTo(mid + 3.5f * d, y);
            diamond.lineTo(mid, y + 3.5f * d);
            diamond.close();
            canvas.drawPath(diamond, p);
        }
    }

    /** कॉल का रिसीवर या WhatsApp का निशान (कोई इमेज फ़ाइल नहीं चाहिए) */
    private static final class IconView extends View {
        private final boolean whatsApp;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, boolean whatsApp) {
            super(c);
            this.whatsApp = whatsApp;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight()) * 0.62f;
            canvas.save();
            canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
            canvas.scale(size / 24f, size / 24f);
            p.setColor(Color.WHITE);
            if (whatsApp) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f);
                p.setStrokeJoin(Paint.Join.ROUND);
                Path bubble = new Path();
                bubble.arcTo(new RectF(2.5f, 2.5f, 21.5f, 21.5f), 150, 330, true); // गोल बुलबुला
                bubble.lineTo(2.3f, 21.7f);                                       // नीचे की नोक
                bubble.close();
                canvas.drawPath(bubble, p);
                canvas.translate(5.8f, 5.8f);
                canvas.scale(0.52f, 0.52f);
            }
            p.setStyle(Paint.Style.FILL);
            canvas.drawPath(handset(), p);
            canvas.restore();
        }

        private static Path handset() {
            Path h = new Path();
            h.moveTo(6.62f, 10.79f);
            h.rCubicTo(1.44f, 2.83f, 3.76f, 5.14f, 6.59f, 6.59f);
            h.rLineTo(2.2f, -2.2f);
            h.rCubicTo(0.27f, -0.27f, 0.67f, -0.36f, 1.02f, -0.24f);
            h.rCubicTo(1.12f, 0.37f, 2.33f, 0.57f, 3.57f, 0.57f);
            h.rCubicTo(0.55f, 0f, 1f, 0.45f, 1f, 1f);
            h.lineTo(21f, 20f);
            h.rCubicTo(0f, 0.55f, -0.45f, 1f, -1f, 1f);
            h.rCubicTo(-9.39f, 0f, -17f, -7.61f, -17f, -17f);
            h.rCubicTo(0f, -0.55f, 0.45f, -1f, 1f, -1f);
            h.rLineTo(3.5f, 0f);
            h.rCubicTo(0.55f, 0f, 1f, 0.45f, 1f, 1f);
            h.rCubicTo(0f, 1.25f, 0.2f, 2.45f, 0.57f, 3.57f);
            h.rCubicTo(0.11f, 0.35f, 0.03f, 0.74f, -0.25f, 1.02f);
            h.close();
            return h;
        }
    }
}
