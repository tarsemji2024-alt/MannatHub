package com.mannatcommunication.engineer;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** छोटे-छोटे दिखावट वाले सहायक (सब स्क्रीन कोड से बनती हैं) */
final class Ui {
    private Ui() { }

    static final int BG = 0xFF000000, CARD = 0xFF000000, LINE = 0xFF3A3D5C, MUTED = 0xFF9A9CB5, ACCENT = 0xFF7B6CFF;

    /** हर कार्ड के दो रंग (ऊपर-बाएँ से नीचे-दाएँ), मुख्य ऐप जैसे */
    static final int[][] PALETTE = {
            {0xFF7C3AED, 0xFF3B1D80},
            {0xFF2563EB, 0xFF173C8C},
            {0xFF059669, 0xFF064E3B},
            {0xFFD97706, 0xFF7A3E06},
            {0xFFE11D48, 0xFF7F1233},
            {0xFF0891B2, 0xFF0B4F63},
            {0xFFC026D3, 0xFF6B1478},
            {0xFF65A30D, 0xFF3A5A08}
    };

    /** रंगीन कार्ड: दो रंग का ग्रेडिएंट + हल्की सफ़ेद किनारी */
    static GradientDrawable gradCard(Context c, int[] pair, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pair[0], pair[1]});
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, 2), 0xB3FFFFFF);
        return g;
    }

    static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    static GradientDrawable round(Context c, int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable card(Context c, int accent) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF000000, 0xFF000000});
        g.setCornerRadius(dp(c, 20));
        int r = (accent >> 16) & 0xFF, gg = (accent >> 8) & 0xFF, b = accent & 0xFF;
        r += (255 - r) * 3 / 10; gg += (255 - gg) * 3 / 10; b += (255 - b) * 3 / 10;
        g.setStroke(dp(c, 2), 0xFF000000 | (r << 16) | (gg << 8) | b);
        return g;
    }

    static TextView text(Context c, String t, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        return v;
    }

    static TextView button(Context c, String t, int bg) {
        TextView v = text(c, t, 16, 0xFFFFFFFF, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
        v.setBackground(round(c, bg, 16));
        return v;
    }

    static EditText input(Context c, int inputType) {
        EditText e = new EditText(c);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextColor(0xFFFFFFFF);
        e.setTextSize(16);
        e.setBackground(round(c, 0xFF242636, 14));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        return e;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }
}
