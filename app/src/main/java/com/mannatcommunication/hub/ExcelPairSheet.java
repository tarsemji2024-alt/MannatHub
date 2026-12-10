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
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pure black dialog with exactly two colourful glowing buttons side by side (Share and Import).
 * Used on long-press of Red Data / Jio Customers / All Devices cards (Excel) and for the full backup.
 */
public final class ExcelPairSheet {

    private ExcelPairSheet() { }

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

    private static View bigButton(Context c, String icon, String label, String sub,
                                  int fill, int stroke, final Runnable onClick) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(box(c, fill, stroke, 20, 2));
        b.setPadding(dp(c, 6), dp(c, 18), dp(c, 6), dp(c, 16));
        b.setClickable(true);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            b.setElevation(dp(c, 8));
            b.setOutlineSpotShadowColor(stroke);
            b.setOutlineAmbientShadowColor(stroke);
        }
        TextView i = text(c, icon, Color.WHITE, 30, false);
        i.setGravity(Gravity.CENTER);
        b.addView(i, new LinearLayout.LayoutParams(-2, -2));
        TextView l = text(c, label, Color.WHITE, 18, true);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(c, 6), 0, 0);
        b.addView(l, new LinearLayout.LayoutParams(-2, -2));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(c, sub, 0xFFC9CBE0, 12, false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, dp(c, 3), 0, 0);
            b.addView(s, new LinearLayout.LayoutParams(-2, -2));
        }
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    /** Excel version: Share Excel + Import */
    public static void show(Activity a, String title, String sub, Runnable onShare, Runnable onImport) {
        show(a, title, sub, "📗", "Share Excel", "Excel .xlsx", "📥", "Import", "Excel .xlsx", onShare, onImport);
    }

    public static void show(Activity a, String title, String sub, Runnable onShare, Runnable onImport, Runnable onGear) {
        show(a, title, sub, "📗", "Share Excel", "Excel .xlsx", "📥", "Import", "Excel .xlsx", onShare, onImport, onGear);
    }

    public static void show(Activity a, String title, String sub,
                            String shareIcon, String shareLabel, String shareSub,
                            String importIcon, String importLabel, String importSub,
                            final Runnable onShare, final Runnable onImport) {
        show(a, title, sub, shareIcon, shareLabel, shareSub, importIcon, importLabel, importSub, onShare, onImport, null);
    }

    public static void show(Activity a, String title, String sub,
                            String shareIcon, String shareLabel, String shareSub,
                            String importIcon, String importLabel, String importSub,
                            final Runnable onShare, final Runnable onImport, final Runnable onGear) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(box(a, 0xFF000000, 0xFF6D5CE8, 26, 1.5f));
        root.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 12));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text(a, title, Color.WHITE, 20, true));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(a, sub, 0xFFA78BFA, 14, false);
            s.setPadding(0, dp(a, 4), 0, 0);
            titles.addView(s);
        }
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        if (onGear != null) {
            TextView gear = text(a, "⚙", Color.WHITE, 24, false);
            gear.setGravity(Gravity.CENTER);
            gear.setBackground(box(a, 0xFF1B1D33, 0, 22, 0));
            gear.setOnClickListener(v -> { d.dismiss(); onGear.run(); });
            head.addView(gear, new LinearLayout.LayoutParams(dp(a, 44), dp(a, 44)));
        }
        root.addView(head);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpA = new LinearLayout.LayoutParams(0, -2, 1f);
        lpA.setMargins(0, 0, dp(a, 6), 0);
        LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(0, -2, 1f);
        lpB.setMargins(dp(a, 6), 0, 0, 0);
        if (onShare != null) {
            row.addView(bigButton(a, shareIcon, shareLabel, shareSub, 0xFF0B2A16, 0xFF2ECC71,
                    () -> { d.dismiss(); onShare.run(); }), lpA);
            row.addView(bigButton(a, importIcon, importLabel, importSub, 0xFF1A1744, 0xFF7C6CF0,
                    () -> { d.dismiss(); onImport.run(); }), lpB);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(a, 16);
        if (onShare != null) root.addView(row, rp);
        else {
            TextView none = text(a, "Phone Book में Excel अभी नहीं है। ऊपर ⚙ से Duplicate Clean और Delete All मिलेंगे।", 0xFFC9CBE0, 14, false);
            none.setPadding(0, dp(a, 16), 0, 0);
            root.addView(none);
        }

        TextView close = text(a, "CLOSE", 0xFFA78BFA, 14, true);
        close.setGravity(Gravity.END);
        close.setPadding(dp(a, 12), dp(a, 16), dp(a, 4), dp(a, 4));
        close.setOnClickListener(v -> d.dismiss());
        root.addView(close, new LinearLayout.LayoutParams(-1, -2));

        d.setContentView(root);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }
}
