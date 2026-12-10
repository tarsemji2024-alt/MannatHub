package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** काले रंगीन कार्ड वाले डायलॉग के साझा टुकड़े (किनारी, आइकन, पट्टी, बटन, रेनबो बार) */
final class FancyUi {
    private FancyUi() { }

    static final int[] RAINBOW = {0xFFFF4D6D, 0xFFFF9A3D, 0xFFFDE047, 0xFF4ADE80, 0xFF22D3EE, 0xFFA855F7, 0xFFE879F9};
    static final int[] CYAN_AMBER = {0xFF22D3EE, 0xFFF59E0B};

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** {बाहरी किनारी वाला डिब्बा, अंदर का काला हिस्सा}. rainbow=false हो तो सफ़ेद मोटी किनारी */
    static LinearLayout[] shell(Context c, boolean rainbow, int bodyColor, int radiusDp) {
        LinearLayout outer = new LinearLayout(c);
        GradientDrawable ob = rainbow
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xFF8B5CF6, 0xFF3B82F6, 0xFF10B981, 0xFFF59E0B, 0xFFEC4899})
                : new GradientDrawable();
        if (!rainbow) ob.setColor(0xFFFFFFFF);
        ob.setCornerRadius(dp(c, radiusDp));
        outer.setBackground(ob);
        int bw = dp(c, rainbow ? 2 : 3);
        outer.setPadding(bw, bw, bw, bw);

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(bodyColor);
        bb.setCornerRadius(dp(c, radiusDp) - bw);
        body.setBackground(bb);
        body.setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 16));
        outer.addView(body, new LinearLayout.LayoutParams(-1, -2));
        return new LinearLayout[]{outer, body};
    }

    /** स्क्रीन की 92% चौड़ाई, छोटे फ़ोन पर स्क्रॉल भी चलता है */
    static Dialog show(Activity a, View root, boolean cancelable) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(cancelable);
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        d.setContentView(sv);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    static void gradient(TextView tv, int[] colors) {
        String t = tv.getText().toString();
        float w = Math.max(1f, tv.getPaint().measureText(t));
        tv.getPaint().setShader(new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.CLAMP));
        tv.invalidate();
    }

    static TextView gradientText(Context c, String text, float sp, int[] colors) {
        TextView tv = new TextView(c);
        tv.setTextSize(sp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        gradient(tv, colors);
        return tv;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    /** रंगीन किनारी वाला आइकन टाइल (oval=true हो तो गोल) */
    static View iconRing(Context c, String emoji, int sizeDp, boolean oval) {
        LinearLayout ring = new LinearLayout(c);
        GradientDrawable rb = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFFF4D6D, 0xFFFDE047, 0xFF22D3EE, 0xFFA855F7});
        if (oval) rb.setShape(GradientDrawable.OVAL); else rb.setCornerRadius(dp(c, 18));
        ring.setBackground(rb);
        int p = dp(c, 3);
        ring.setPadding(p, p, p, p);
        TextView in = new TextView(c);
        in.setText(emoji);
        in.setTextSize(sizeDp * 0.42f);
        in.setGravity(Gravity.CENTER);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0xFF1B1D36);
        if (oval) ib.setShape(GradientDrawable.OVAL); else ib.setCornerRadius(dp(c, 15));
        in.setBackground(ib);
        ring.addView(in, new LinearLayout.LayoutParams(-1, -1));
        ring.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return ring;
    }

    static TextView circleButton(Context c, String glyph, int sizeDp) {
        TextView t = new TextView(c);
        t.setText(glyph);
        t.setTextSize(sizeDp * 0.45f);
        t.setTextColor(0xFFE5E7EB);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFF2A2D45);
        g.setStroke(dp(c, 1), 0x44FFFFFF);
        t.setBackground(g);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return t;
    }

    /** रंगीन गोली (चिप): भरी हुई ग्रेडिएंट */
    static TextView chip(Context c, String text, int[] colors, int textColor, float sp) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(textColor);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
        g.setCornerRadius(dp(c, 24));
        t.setBackground(g);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        return t;
    }

    /** रंगीन किनारी वाली ख़ाली गोली */
    static TextView outlineChip(Context c, String text, float sp, int strokeColor) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x22FFFFFF & strokeColor);
        g.setCornerRadius(dp(c, 20));
        g.setStroke(dp(c, 2), strokeColor);
        t.setBackground(g);
        t.setPadding(dp(c, 12), dp(c, 5), dp(c, 12), dp(c, 5));
        return t;
    }

    /** आइकन + लिखावट वाली रंगीन सूचना-पट्टी */
    static LinearLayout banner(Context c, String emoji, String text, int bg, int stroke) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(c, 16));
        g.setStroke(dp(c, 1), stroke);
        row.setBackground(g);
        row.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        TextView ic = new TextView(c);
        ic.setText(emoji);
        ic.setTextSize(22);
        ic.setGravity(Gravity.CENTER);
        row.addView(ic, new LinearLayout.LayoutParams(dp(c, 34), -2));
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(0xFFF1F2FF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = dp(c, 8);
        row.addView(tv, lp);
        return row;
    }

    static TextView button(Context c, String text, int c1, int c2, int stroke) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(Color.WHITE);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(c, 24));
        g.setStroke(dp(c, 1), stroke);
        t.setBackground(g);
        t.setPadding(dp(c, 10), dp(c, 14), dp(c, 10), dp(c, 14));
        return t;
    }

    static LinearLayout.LayoutParams lp(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(c, topDp);
        return p;
    }

    /** रेनबो प्रोग्रेस बार */
    static final class RainbowBar extends View {
        private float progress = 0f;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        RainbowBar(Context c) {
            super(c);
            track.setColor(0xFF262A36);
        }

        void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            fill.setShader(new LinearGradient(0, 0, w, 0, RAINBOW, null, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            r.set(0, 0, w, h);
            cv.drawRoundRect(r, h / 2, h / 2, track);
            float fw = w * progress;
            if (fw <= 0) return;
            r.set(0, 0, Math.max(fw, h), h);
            cv.drawRoundRect(r, h / 2, h / 2, fill);
        }
    }
}
