package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * गाँव की सूची (Jio / Red Data / Phone Book) के लिए एक जैसा सिस्टम:
 *  - कार्ड को लेफ़्ट या राइट स्वाइप करो = वह गाँव (उसके सारे कस्टमर) डिलीट (पहले पूछेगा)
 *  - कार्ड पर देर तक दबाओ = चुनने का मोड चालू; फिर बाक़ी गाँव पर सिर्फ़ एक टैप से चुनो / हटाओ,
 *    नीचे "Delete (n)" दबाओ तो चुने हुए सारे गाँव एक साथ डिलीट (पहले पूछेगा)
 *  - चुनने का मोड बंद हो तो: एक टैप = गाँव खोलो, डबल टैप = गाँव का नाम सुधारो
 *
 * इस्तेमाल: VillageMulti m = new VillageMulti(activity, actions);
 *           m.attachBar(root);                 // सूची (ScrollView) जुड़ने के बाद
 *           list.addView(m.row(card, key, name, count, colorIdx), VillageUi.cardLp(this));
 *           सूची दोबारा बनाने से पहले m.reset();
 */
public final class VillageMulti {

    public interface Actions {
        /** एक टैप (चुनने का मोड बंद हो) */
        void onTap(String key, String name);

        /** डबल टैप: गाँव का नाम सुधारो */
        void onDouble(String key, String name, int count, int colorIdx);

        /** पूछने के बाद पक्का: इन गाँवों (key) को डिलीट करो, फिर सूची दोबारा दिखाओ */
        void onDelete(List<String> keys);
    }

    private final Activity act;
    private final Actions actions;
    private final LinkedHashSet<String> selected = new LinkedHashSet<>();
    private final LinkedHashMap<String, Row> rows = new LinkedHashMap<>();
    private boolean selecting = false;
    private LinearLayout bar;
    private TextView btnDelete;

    public VillageMulti(Activity act, Actions actions) {
        this.act = act;
        this.actions = actions;
    }

    private int dp(float v) {
        return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** नीचे की पट्टी (Cancel / Delete (n)); root में ScrollView जुड़ने के बाद बुलाओ */
    public void attachBar(LinearLayout root) {
        bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(10), dp(12), dp(12));
        bar.setBackgroundColor(0xFF0F172A);
        bar.setVisibility(View.GONE);

        TextView cancel = barButton("✕ Cancel", 0xFF475569);
        cancel.setOnClickListener(v -> {
            selected.clear();
            selecting = false;
            refresh();
        });
        btnDelete = barButton("🗑 Delete (0)", 0xFFDC2626);
        btnDelete.setOnClickListener(v -> {
            if (!selected.isEmpty()) confirm(new ArrayList<>(selected), null);
        });

        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
        a.rightMargin = dp(6);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -2, 1f);
        b.leftMargin = dp(6);
        bar.addView(cancel, a);
        bar.addView(btnDelete, b);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView barButton(String text, int color) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(12), dp(10), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(12));
        t.setBackground(g);
        return t;
    }

    /** सूची दोबारा बनाने से ठीक पहले बुलाओ: चुनाव और पुराने कार्ड साफ़ */
    public void reset() {
        selected.clear();
        rows.clear();
        selecting = false;
        refresh();
    }

    /** card (VillageUi.card) को स्वाइप + चुनने वाले रैपर में लपेटकर लौटाता है; इसे list में जोड़ो */
    public View row(View card, String key, String name, int count, int colorIdx) {
        Row r = new Row(card, key, name, count, colorIdx);
        rows.put(key, r);
        return r;
    }

    private void toggle(String key) {
        if (!selected.remove(key)) selected.add(key);
        if (selected.isEmpty()) selecting = false;
        refresh();
    }

    private void startSelecting(String key) {
        selecting = true;
        selected.add(key);
        refresh();
    }

    private void refresh() {
        for (Row r : rows.values()) r.showSelected(selected.contains(r.key));
        if (bar != null) bar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (btnDelete != null) btnDelete.setText("🗑 Delete (" + selected.size() + ")");
    }

    private void confirm(final List<String> keys, final Runnable onCancel) {
        int total = 0;
        for (String k : keys) {
            Row r = rows.get(k);
            if (r != null) total += r.count;
        }
        String msg;
        if (keys.size() == 1 && rows.get(keys.get(0)) != null) {
            Row r = rows.get(keys.get(0));
            msg = "\"" + r.name + "\" गाँव के " + r.count + " कस्टमर हमेशा के लिए डिलीट हो जाएँगे।";
        } else {
            msg = keys.size() + " गाँव के कुल " + total + " कस्टमर हमेशा के लिए डिलीट हो जाएँगे।";
        }
        new AlertDialog.Builder(act)
                .setTitle("गाँव डिलीट करें?")
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("डिलीट", (d, w) -> {
                    selected.clear();
                    selecting = false;
                    refresh();
                    actions.onDelete(keys);
                })
                .setNegativeButton("Cancel", (d, w) -> {
                    if (onCancel != null) onCancel.run();
                })
                .show();
    }

    // ------------------------------------------------------------------ एक गाँव की पंक्ति
    private final class Row extends FrameLayout {
        final String key, name;
        final int count, colorIdx;
        final View card;
        final FrameLayout bg;
        final View overlay;
        final TextView tick;
        final GestureDetector gd;
        final int slop;
        float downX, downY;
        boolean swiping = false;

        Row(View card, String key, String name, int count, int colorIdx) {
            super(act);
            this.card = card;
            this.key = key;
            this.name = name;
            this.count = count;
            this.colorIdx = colorIdx;
            this.slop = ViewConfiguration.get(act).getScaledTouchSlop();

            // पीछे की लाल पट्टी (स्वाइप करने पर दिखती है)
            bg = new FrameLayout(act);
            GradientDrawable red = new GradientDrawable();
            red.setColor(0xFFDC2626);
            red.setCornerRadius(dp(16));
            bg.setBackground(red);
            bg.setVisibility(View.INVISIBLE);
            bg.addView(label(), new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
            bg.addView(label(), new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
            addView(bg, new FrameLayout.LayoutParams(-1, -1));

            addView(card, new FrameLayout.LayoutParams(-1, -2));

            // चुने हुए गाँव पर हरी परत और ✔
            overlay = new View(act);
            GradientDrawable sel = new GradientDrawable();
            sel.setColor(0x6622C55E);
            sel.setCornerRadius(dp(16));
            sel.setStroke(dp(2), 0xFF22C55E);
            overlay.setBackground(sel);
            overlay.setVisibility(View.GONE);
            addView(overlay, new FrameLayout.LayoutParams(-1, -1));

            tick = new TextView(act);
            tick.setText("✔");
            tick.setTextColor(Color.WHITE);
            tick.setTextSize(24);
            tick.setTypeface(null, Typeface.BOLD);
            tick.setVisibility(View.GONE);
            FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
            tl.rightMargin = dp(18);
            addView(tick, tl);

            gd = new GestureDetector(act, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }

                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (swiping) return true;
                    if (selecting) toggle(Row.this.key);
                    else actions.onTap(Row.this.key, Row.this.name);
                    return true;
                }

                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (!swiping && !selecting)
                        actions.onDouble(Row.this.key, Row.this.name, Row.this.count, Row.this.colorIdx);
                    return true;
                }

                @Override public void onLongPress(MotionEvent e) {
                    if (swiping) return;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (selecting) toggle(Row.this.key);
                    else startSelecting(Row.this.key);
                }
            });
        }

        private TextView label() {
            TextView t = new TextView(act);
            t.setText("🗑 Delete");
            t.setTextColor(Color.WHITE);
            t.setTypeface(null, Typeface.BOLD);
            t.setPadding(dp(16), 0, dp(16), 0);
            return t;
        }

        void showSelected(boolean s) {
            overlay.setVisibility(s ? View.VISIBLE : View.GONE);
            tick.setVisibility(s ? View.VISIBLE : View.GONE);
        }

        private void snapBack() {
            card.animate().translationX(0f).alpha(1f).setDuration(150)
                    .withEndAction(() -> bg.setVisibility(View.INVISIBLE)).start();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) { return true; }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            gd.onTouchEvent(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    swiping = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                    if (!swiping && !selecting && Math.abs(dx) > slop * 2
                            && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        swiping = true;
                        bg.setVisibility(View.VISIBLE);
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (swiping) {
                        card.setTranslationX(dx);
                        card.setAlpha(Math.max(0.4f, 1f - Math.abs(dx) / Math.max(1, getWidth())));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (swiping) {
                        float dx = card.getTranslationX();
                        boolean go = ev.getActionMasked() == MotionEvent.ACTION_UP
                                && Math.abs(dx) > getWidth() * 0.35f;
                        if (go) {
                            final List<String> one = new ArrayList<>();
                            one.add(key);
                            card.animate().translationX(Math.signum(dx) * getWidth()).alpha(0f).setDuration(150)
                                    .withEndAction(() -> confirm(one, this::snapBack)).start();
                        } else {
                            snapBack();
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
    }
}
