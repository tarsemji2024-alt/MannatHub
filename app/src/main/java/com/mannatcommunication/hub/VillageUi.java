package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * गाँव-सूची का साझा रंगीन डिज़ाइन (Phone Book और Red Data दोनों में एक जैसा):
 *  - एक क्लिक = उस गाँव के कस्टमर दिखाओ
 *  - डबल क्लिक = गाँव का नाम सुधारो (सब कस्टमर का गाँव बदल जाता है), Back दबाते ही सेव
 *  - दबाकर रखो (long press) = गाँव डिलीट
 */
final class VillageUi {
    private VillageUi() { }

    interface NameSaved { void save(String newName); }

    // हर कार्ड के दो रंग (ऊपर-बाएँ से नीचे-दाएँ)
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

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** सूची के पीछे का गहरा हरा बैकग्राउंड (गोल कोनों के लिए radiusDp, पूरी स्क्रीन के लिए 0) */
    static GradientDrawable panelBg(Context c, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF065F46, 0xFF022C22});
        g.setCornerRadius(dp(c, radiusDp));
        if (radiusDp > 0) g.setStroke(dp(c, 1), 0xAA34D399);
        return g;
    }

    /** गाँव का रंगीन कार्ड: बाईं तरफ़ नाम, दाईं तरफ़ गिनती. दोनों सूचियों में साइज़ एक जैसा */
    static LinearLayout card(Context c, int idx, String name, String count) {
        int[] pal = PALETTE[idx % PALETTE.length];
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[0], pal[1]});
        bg.setCornerRadius(dp(c, 16));
        bg.setStroke(dp(c, 1), 0xB3FFFFFF);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 58));
        row.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        row.setBackground(bg);
        TextView n = new TextView(c);
        n.setText(name);
        n.setTextColor(Color.WHITE);
        n.setTextSize(18);
        n.setTypeface(null, Typeface.BOLD);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView k = new TextView(c);
        k.setText(count);
        k.setTextColor(Color.WHITE);
        k.setTextSize(18);
        k.setTypeface(null, Typeface.BOLD);
        k.setPadding(dp(c, 12), 0, 0, 0);
        row.addView(k);
        return row;
    }

    static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 8);
        return lp;
    }

    /**
     * एक क्लिक / डबल क्लिक / देर तक दबाना - तीनों अलग-अलग.
     * डबल क्लिक दूसरी बार उँगली उठाने पर चलता है, इसलिए उसके साथ long press (डिलीट) कभी नहीं खुलता.
     * single / dbl / longp में से जिसकी ज़रूरत न हो उसे null दे सकते हैं.
     */
    static void attach(final View v, Context c, final Runnable single, final Runnable dbl, final Runnable longp) {
        final boolean[] secondTap = {false};
        final GestureDetector gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (single != null) single.run();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                secondTap[0] = true;                       // अब यह डबल-टैप है; long press नहीं गिना जाएगा
                return true;
            }

            @Override public boolean onDoubleTapEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP && secondTap[0]) {
                    secondTap[0] = false;
                    if (dbl != null) dbl.run();
                }
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (secondTap[0]) return;                  // डबल-टैप के दौरान उँगली टिकी रही तो डिलीट नहीं
                if (longp != null) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    longp.run();
                }
            }
        });
        v.setClickable(true);
        v.setOnTouchListener((view, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_CANCEL) secondTap[0] = false;
            return gd.onTouchEvent(ev);
        });
    }

    private static Dialog cardDialog(Activity a, int idx, LinearLayout box) {
        int[] pal = PALETTE[idx % PALETTE.length];
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[0], pal[1]});
        bg.setCornerRadius(dp(a, 24));
        bg.setStroke(dp(a, 1), 0xB3FFFFFF);
        box.setBackground(bg);
        box.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 20));
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f), WindowManager.LayoutParams.WRAP_CONTENT);
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        return d;
    }

    private static TextView label(Activity a, String t, int sp, boolean bold, int color) {
        TextView tv = new TextView(a);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    /** गाँव का नाम सुधारने का रंगीन, गोल कोनों वाला कार्ड. Save बटन नहीं: Back दबाते ही नाम सेव. onClose हर हाल में बंद होने पर चलता है */
    static void editName(final Activity a, final String oldName, int count, int idx,
                         final NameSaved cb, final Runnable onClose) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label(a, "✏️  गाँव का नाम सुधारें", 20, true, Color.WHITE));
        LinearLayout.LayoutParams sub = new LinearLayout.LayoutParams(-2, -2);
        sub.topMargin = dp(a, 4);
        box.addView(label(a, count + " कस्टमर का गाँव बदल जाएगा", 13, false, 0xCCFFFFFF), sub);

        final EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setText(oldName);
        et.setSelectAllOnFocus(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setTextColor(Color.WHITE);
        et.setTextSize(18);
        et.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        GradientDrawable etBg = new GradientDrawable();
        etBg.setColor(0x55000000);
        etBg.setCornerRadius(dp(a, 16));
        etBg.setStroke(dp(a, 1), 0x99FFFFFF);
        et.setBackground(etBg);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.topMargin = dp(a, 14);
        box.addView(et, elp);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = dp(a, 10);
        box.addView(label(a, "Back दबाओ = नाम अपने-आप सेव", 12, false, 0xB3FFFFFF), hlp);

        final Dialog d = cardDialog(a, idx, box);
        d.setOnDismissListener(x -> {
            String nv = et.getText().toString().trim();
            if (!nv.isEmpty() && !nv.equals(oldName)) cb.save(nv);
            if (onClose != null) onClose.run();
        });
        d.show();
        et.requestFocus();
    }

    /** गाँव डिलीट की पुष्टि: रंगीन, गोल कोनों वाला कार्ड */
    static void confirmDelete(final Activity a, String name, int count, int idx,
                              final Runnable yes, final Runnable onClose) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label(a, "🗑  गाँव डिलीट करें?", 20, true, Color.WHITE));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
        mlp.topMargin = dp(a, 10);
        box.addView(label(a, name + " के सभी " + count + " कस्टमर डिलीट हो जाएँगे।", 15, false, 0xFFFFFFFF), mlp);

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(a, 18);
        box.addView(btns, blp);

        final Dialog d = cardDialog(a, idx, box);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        final boolean[] ok = {false};

        TextView cancel = label(a, "रद्द करें", 16, true, Color.WHITE);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(a, 8), dp(a, 13), dp(a, 8), dp(a, 13));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(0x55000000);
        cBg.setCornerRadius(dp(a, 16));
        cBg.setStroke(dp(a, 1), 0x99FFFFFF);
        cancel.setBackground(cBg);
        cancel.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -2, 1f);
        l1.rightMargin = dp(a, 6);
        btns.addView(cancel, l1);

        TextView del = label(a, "डिलीट", 16, true, Color.WHITE);
        del.setGravity(Gravity.CENTER);
        del.setPadding(dp(a, 8), dp(a, 13), dp(a, 8), dp(a, 13));
        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(0xFFDC2626);
        dBg.setCornerRadius(dp(a, 16));
        dBg.setStroke(dp(a, 1), 0xCCFFFFFF);
        del.setBackground(dBg);
        del.setOnClickListener(v -> { ok[0] = true; d.dismiss(); });
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -2, 1f);
        l2.leftMargin = dp(a, 6);
        btns.addView(del, l2);

        d.setOnDismissListener(x -> {
            if (ok[0] && yes != null) yes.run();
            if (onClose != null) onClose.run();
        });
        d.show();
    }
}
