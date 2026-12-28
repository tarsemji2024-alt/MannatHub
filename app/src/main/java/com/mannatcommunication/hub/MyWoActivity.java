package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;

/** WO Matched: All Devices के जिन डिवाइस का वर्क ऑर्डर आ चुका है। नीचे 2 बार स्वाइप = स्कैन करके हटाओ। */
public class MyWoActivity extends Activity {
    private ScrollView scroll;
    private LinearLayout content;
    private final DoubleSwipe swipe = new DoubleSwipe(this::scan);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFitsSystemWindows(true);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(24));
        scroll.addView(content);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        swipe.onTouch(ev, true, !scroll.canScrollVertically(-1), 110 * getResources().getDisplayMetrics().density);
        return super.dispatchTouchEvent(ev);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable box(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(10);
        return p;
    }

    private void render() {
        content.removeAllViews();
        Map<String, List<WoStore.Match>> groups = new LinkedHashMap<>();
        int total = 0;
        for (WoStore.Match m : WoStore.matched(this)) {
            String key = m.uid.isEmpty() ? m.wo + "|" + m.mobile : m.uid;
            List<WoStore.Match> g = groups.get(key);
            if (g == null) { g = new ArrayList<>(); groups.put(key, g); }
            g.add(m);
            total++;
        }
        content.addView(text("WO Matched  •  " + groups.size() + " वर्क ऑर्डर  •  " + total + " डिवाइस",
                18, Color.WHITE, true), gap());
        TextView btn = text("📷 स्कैन करके हटाएँ (या नीचे 2 बार स्वाइप)", 15, Color.WHITE, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(12), dp(14), dp(12), dp(14));
        btn.setBackground(box(0xFF3D4DB7, 0xFF8B9CFF));
        btn.setOnClickListener(v -> scan());
        content.addView(btn, gap());
        if (groups.isEmpty()) {
            content.addView(text("अभी कोई डिवाइस मैच नहीं है।", 14, 0xFF9A9CB5, false));
            return;
        }
        for (List<WoStore.Match> g : groups.values()) {
            WoStore.Match f = g.get(0);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackground(box(0xFF14151F, 0xFF4ADE80));
            card.addView(text("WO: " + (f.wo.isEmpty() ? "-" : f.wo), 13, 0xFFFBBF24, true));
            card.addView(text(f.name.isEmpty() ? "Customer" : f.name, 18, Color.WHITE, true));
            card.addView(text("📍 " + f.village + "   📱 " + f.mobile, 13, 0xFFC9CBE0, false));
            for (WoStore.Match m : g) {
                card.addView(text(m.type + " #" + m.no + "  •  " + m.serial, 14, 0xFF4ADE80, true));
            }
            content.addView(card, gap());
        }
    }

    private void scan() {
        GmsBarcodeScannerOptions o = new GmsBarcodeScannerOptions.Builder().enableAutoZoom().build();
        GmsBarcodeScanning.getClient(this, o).startScan()
                .addOnSuccessListener(r -> handle(r.getRawValue() == null ? "" : r.getRawValue()))
                .addOnFailureListener(e -> {
                    if (!ScanErrors.isCancel(e)) Toast.makeText(this, "Scan failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void handle(String raw) {
        DeviceStore store = new DeviceStore(this);
        String rsn = store.extractRsn(raw);
        if (rsn == null) rsn = UnifiedSearch.norm(raw);
        WoStore.Match hit = null;
        for (WoStore.Match m : WoStore.matched(this)) {
            if (m.serial.equals(rsn)) { hit = m; break; }
        }
        if (hit == null) {
            String why = WoStore.isCollected(this, rsn) ? "यह सामान पहले ही जमा हो चुका है।"
                    : "यह डिवाइस WO Matched में नहीं है।";
            new AlertDialog.Builder(this).setTitle(rsn).setMessage(why + "\nकुछ नहीं हटाया गया।")
                    .setPositiveButton("अगला स्कैन", (d, w) -> scan())
                    .setNegativeButton("बंद करें", null).show();
            return;
        }
        final WoStore.Match m = hit;
        new AlertDialog.Builder(this)
                .setTitle("All Devices से हटाएँ?")
                .setMessage(m.name + "\nWO: " + m.wo + "\n" + m.type + " #" + m.no + "\n" + m.serial)
                .setCancelable(false)
                .setPositiveButton("Yes", (d, w) -> {
                    boolean ok = WoStore.collect(this, m);
                    Toast.makeText(this, ok ? "हट गया। Red Data में #" + m.no + " सेव है" : "सेव नहीं हुआ", Toast.LENGTH_SHORT).show();
                    render();
                    scan();
                })
                .setNegativeButton("No", (d, w) -> scan())
                .show();
    }
}
