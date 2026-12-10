package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** ऊपर की प्रोफ़ाइल फ़ोटो दबाने पर नीचे से खुलने वाली "Share & Import" शीट: शेयर, बैकअप और इंपोर्ट के सारे फ़ंक्शन यहीं */
public final class ShareImportSheet {

    public interface Actions {
        void shareExcel();
        void shareHtml();
        void shareCsv();
        void backupShare();
        void backupSave();
        void importFile();
    }

    private ShareImportSheet() { }

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static GradientDrawable box(Context c, int fill, int stroke, float radiusDp, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(dp(c, strokeDp), stroke);
        return g;
    }

    private static TextView text(Context c, String s, int color, float sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private static TextView section(Context c, String s) {
        TextView t = text(c, s, 0xFFB4B6CC, 13, true);
        t.setLetterSpacing(0.04f);
        t.setPadding(dp(c, 2), dp(c, 20), 0, dp(c, 8));
        return t;
    }

    /** बड़ा रंगीन कार्ड: ऊपर आइकन, बीच में नाम, नीचे छोटी जानकारी */
    private static View bigCard(Context c, String icon, String label, String sub,
                                int fill, int stroke, final Runnable onClick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(box(c, fill, stroke, 22, 2));
        card.setPadding(dp(c, 8), dp(c, 20), dp(c, 8), dp(c, 18));
        card.setClickable(true);
        card.setOnClickListener(v -> onClick.run());
        TextView i = text(c, icon, Color.WHITE, 38, false);
        i.setGravity(Gravity.CENTER);
        card.addView(i, new LinearLayout.LayoutParams(-2, -2));
        TextView l = text(c, label, Color.WHITE, 21, true);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(c, 8), 0, 0);
        card.addView(l, new LinearLayout.LayoutParams(-2, -2));
        TextView s = text(c, sub, 0xFFB4B6CC, 13, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, dp(c, 4), 0, 0);
        card.addView(s, new LinearLayout.LayoutParams(-2, -2));
        return card;
    }

    private static View chip(Context c, String label, int number) {
        LinearLayout ch = new LinearLayout(c);
        ch.setOrientation(LinearLayout.VERTICAL);
        ch.setGravity(Gravity.CENTER);
        ch.setBackground(box(c, 0xFF23243A, 0xFF34364F, 16, 1));
        ch.setPadding(dp(c, 4), dp(c, 12), dp(c, 4), dp(c, 12));
        TextView l = text(c, label, Color.WHITE, 15, true);
        l.setGravity(Gravity.CENTER);
        TextView n = text(c, String.valueOf(number), Color.WHITE, 20, true);
        n.setGravity(Gravity.CENTER);
        ch.addView(l, new LinearLayout.LayoutParams(-2, -2));
        ch.addView(n, new LinearLayout.LayoutParams(-2, -2));
        return ch;
    }

    private static LinearLayout row(Context c, View left, View right) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
        a.setMargins(0, 0, dp(c, 6), 0);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -2, 1f);
        b.setMargins(dp(c, 6), 0, 0, 0);
        r.addView(left, a);
        r.addView(right, b);
        return r;
    }

    private static View smallButton(Context c, String label, final Runnable onClick) {
        TextView t = text(c, label, 0xFFD9DAF0, 14, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(box(c, 0xFF23243A, 0xFF34364F, 14, 1));
        t.setPadding(dp(c, 8), dp(c, 13), dp(c, 8), dp(c, 13));
        t.setClickable(true);
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    public static void show(final Activity a, int total, int idu, int stb, int odu, String dateText,
                            final Actions act) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        float r = dp(a, 28);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF191A26);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 14));

        View handle = new View(a);
        handle.setBackground(box(a, 0xFF3A3C54, 0, 3, 0));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(a, 44), dp(a, 5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(a, 18);
        root.addView(handle, hp);

        root.addView(text(a, "Share & Import", Color.WHITE, 26, true));
        TextView sub = text(a, "Mannat Communication  •  " + total + " customers  •  " + dateText,
                0xFFA0A2B8, 14, false);
        sub.setPadding(0, dp(a, 4), 0, dp(a, 16));
        root.addView(sub);

        LinearLayout chips = new LinearLayout(a);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"Customers", "IDU", "STB", "ODU"};
        int[] nums = {total, idu, stb, odu};
        for (int i = 0; i < 4; i++) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.setMargins(i == 0 ? 0 : dp(a, 4), 0, i == 3 ? 0 : dp(a, 4), 0);
            chips.addView(chip(a, names[i], nums[i]), cp);
        }
        root.addView(chips, new LinearLayout.LayoutParams(-1, -2));

        root.addView(section(a, "EXPORT & IMPORT"));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
        vlp.topMargin = dp(a, 10);
        root.addView(bigCard(a, "📗", "Share Excel", "Customers .xlsx", 0xFF14301F, 0xFF2ECC71,
                () -> { d.dismiss(); act.shareExcel(); }), new LinearLayout.LayoutParams(-1, -2));
        root.addView(bigCard(a, "💾", "Share JSON Backup", "Full JSON Backup", 0xFF12263A, 0xFF38BDF8,
                () -> { d.dismiss(); act.backupShare(); }), vlp);
        LinearLayout.LayoutParams vlp2 = new LinearLayout.LayoutParams(-1, -2);
        vlp2.topMargin = dp(a, 10);
        root.addView(bigCard(a, "📥", "Import", "JSON, Excel, CSV", 0xFF2D2A5F, 0xFF7C6CF5,
                () -> { d.dismiss(); act.importFile(); }), vlp2);

        TextView close = text(a, "Close", 0xFF9A9AB8, 17, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dp(a, 18), 0, dp(a, 6));
        close.setOnClickListener(v -> d.dismiss());
        root.addView(close, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(a);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        d.setContentView(sv);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }
    }
}
