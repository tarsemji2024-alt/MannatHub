package com.mannatcommunication.hub;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import org.json.JSONObject;
import java.io.*;
import java.util.*;

/** WO Matched: स्वाइप = डिलीट, नीचे 2 बार स्वाइप = स्कैन करके जमा (गुलाबी, आधे घंटे बाद गायब) */
public class MyWoActivity extends Activity {
    private static final long KEEP = 30 * 60 * 1000L;
    private ScrollView scroll;
    private LinearLayout content;
    private String filter = "";
    private final DoubleSwipe swipe = new DoubleSwipe(this::scan);
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::render;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFitsSystemWindows(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(14), dp(12), dp(24));
        scroll.addView(content);
        setContentView(scroll);
    }
    @Override protected void onResume() { super.onResume(); render(); }
    @Override protected void onPause() { super.onPause(); timer.removeCallbacks(tick); }
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        swipe.onTouch(ev, true, !scroll.canScrollVertically(-1), dp(110));
        return super.dispatchTouchEvent(ev);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }
    private GradientDrawable box(int fill, int line) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(18)); g.setStroke(dp(2), line);
        return g;
    }
    private LinearLayout.LayoutParams gap(int w, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, -2, weight);
        p.setMargins(dp(3), 0, dp(3), dp(10));
        return p;
    }
    private void barButton(LinearLayout bar, String label, boolean on, Runnable tap) {
        TextView t = text(label, 15, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setBackground(box(on ? 0xFF3D4DB7 : 0xFF242636, on ? 0xFF91B5FF : 0xFF242636));
        t.setOnClickListener(v -> tap.run());
        bar.addView(t, gap(0, 1f));
    }
    private boolean shows(String type) {
        return filter.isEmpty() || (filter.equals("ODU") ? type.equals("ODU") : !type.equals("ODU"));
    }
    private Map<String, List<WoStore.Match>> group(List<WoStore.Match> all) {
        Map<String, List<WoStore.Match>> g = new LinkedHashMap<>();
        for (WoStore.Match m : all) {
            String k = m.uid.isEmpty() ? m.wo + "|" + m.mobile : m.uid;
            if (!g.containsKey(k)) g.put(k, new ArrayList<>());
            g.get(k).add(m);
        }
        return g;
    }

    private void render() {
        timer.removeCallbacks(tick);
        content.removeAllViews();
        final List<WoStore.Match> all = WoStore.matched(this);
        WoStore.saveNos(this, all);
        Map<String, List<WoStore.Match>> groups = group(all);
        TextView head = text(groups.size() + " वर्क ऑर्डर", 26, 0xFF4ADE80);
        head.setGravity(Gravity.CENTER);
        content.addView(head);
        LinearLayout bar = new LinearLayout(this);
        barButton(bar, "ODU", filter.equals("ODU"), () -> { filter = filter.equals("ODU") ? "" : "ODU"; render(); });
        barButton(bar, "STB+IDU", filter.equals("SI"), () -> { filter = filter.equals("SI") ? "" : "SI"; render(); });
        barButton(bar, "📤 Share", false, () -> share(all));
        content.addView(bar);

        // जमा हो चुके: गुलाबी कार्ड, आधे घंटे तक
        SharedPreferences pink = getSharedPreferences("wo_pink", MODE_PRIVATE);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> e : pink.getAll().entrySet()) {
            try {
                JSONObject o = new JSONObject(String.valueOf(e.getValue()));
                if (now - o.getLong("time") >= KEEP) { pink.edit().remove(e.getKey()).apply(); continue; }
                TextView t = text("✅ जमा हो गया\n" + o.getString("info"), 16, Color.WHITE);
                t.setPadding(dp(14), dp(12), dp(14), dp(12));
                t.setBackground(box(0xFF831843, 0xFFF472B6));
                content.addView(t, gap(-1, 0));
            } catch (Exception ignored) { }
        }

        for (List<WoStore.Match> g : groups.values()) {
            boolean visible = false;
            for (WoStore.Match m : g) visible |= shows(m.type);
            if (visible) addCard(g, all);
        }
        timer.postDelayed(tick, 60000);
    }

    private void addCard(final List<WoStore.Match> g, List<WoStore.Match> all) {
        final WoStore.Match f = g.get(0);
        int[] p = WoStore.progress(this, f, all);
        boolean full = p[1] >= p[0];
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(box(full ? 0xFF063322 : 0xFF0C1D3D, full ? 0xFF22C55E : 0xFF38BDF8));
        LinearLayout top = row();
        top.addView(text("WO: " + (f.wo.isEmpty() ? "-" : f.wo), 14, 0xFFFBBF24), new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(pill("Pending", 0xFF2563EB, () -> Toast.makeText(this, "यह वर्क ऑर्डर अभी Pending है", Toast.LENGTH_SHORT).show()));
        top.addView(pill("✓ Done", 0xFF16A34A, () -> confirmDone(g)));
        card.addView(top);
        card.addView(text("📦 ऑलरेडी वर्क ऑर्डर आ चुका है", 13, 0xFFF9A8D4));
        card.addView(text(f.name.isEmpty() ? "Customer" : f.name, 19, Color.WHITE));
        card.addView(text("📍 " + f.village + "  •  📱 " + f.mobile, 13, 0xFFC9CBE0));
        for (final WoStore.Match m : g) {
            if (!shows(m.type)) continue;
            TextView d = text("✅ " + m.type + " #" + m.no + "  •  " + m.serial, 15, 0xFF7DD3FC);
            d.setPadding(dp(12), dp(9), dp(12), dp(9));
            d.setBackground(box(0xFF12345A, 0xFF12345A));
            d.setOnClickListener(v -> {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("RSN", m.serial));
                Toast.makeText(this, "Serial कॉपी हो गया", Toast.LENGTH_SHORT).show();
            });
            card.addView(d, gap(-1, 0));
        }
        LinearLayout actions = row();
        actions.addView(pill("👤 View Customer", 0xFF3D4DB7,
                () -> startActivity(new Intent(this, RedDataActivity.class).putExtra("edit_serial", f.serial))), gap(0, 1f));
        actions.addView(pill("📞 Call", 0xFF1F7A4A, () -> {
            if (f.mobile.isEmpty()) Toast.makeText(this, "मोबाइल नंबर नहीं है", Toast.LENGTH_SHORT).show();
            else startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + f.mobile)));
        }), gap(0, 1f));
        card.addView(actions);
        final float[] down = new float[2];
        card.setClickable(true);
        card.setOnTouchListener((v, ev) -> {
            float dx = ev.getRawX() - down[0], dy = ev.getRawY() - down[1];
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                down[0] = ev.getRawX(); down[1] = ev.getRawY();
            } else if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    v.setTranslationX(dx);
                }
            } else {
                if (ev.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(v.getTranslationX()) > dp(110)) confirmDelete(g);
                v.setTranslationX(0);
            }
            return true;
        });
        content.addView(card, gap(-1, 0));
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }
    private TextView pill(String label, int color, Runnable tap) {
        TextView t = text(label, 14, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setBackground(box(color, color));
        t.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = dp(6);
        t.setLayoutParams(p);
        return t;
    }
    private void confirmDone(List<WoStore.Match> g) {
        new AlertDialog.Builder(this).setTitle("Done करें?")
                .setMessage(g.get(0).name + " के " + g.size() + " डिवाइस जमा होंगे और All Devices से हटेंगे")
                .setPositiveButton("Done", (d, w) -> { for (WoStore.Match m : g) collect(m); })
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmDelete(List<WoStore.Match> g) {
        new AlertDialog.Builder(this).setTitle("डिलीट करें?")
                .setMessage(g.get(0).name + " के " + g.size() + " डिवाइस All Devices से हट जाएँगे")
                .setPositiveButton("Delete", (d, w) -> {
                    DeviceStore store = new DeviceStore(this);
                    for (WoStore.Match m : g) store.remove(m.type, m.serial);
                    render();
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void scan() {
        GmsBarcodeScanning.getClient(this, new GmsBarcodeScannerOptions.Builder().enableAutoZoom().build())
                .startScan()
                .addOnSuccessListener(r -> handle(r.getRawValue() == null ? "" : r.getRawValue()))
                .addOnFailureListener(e -> {
                    if (!ScanErrors.isCancel(e)) Toast.makeText(this, "Scan failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void handle(String raw) {
        String rsn = new DeviceStore(this).extractRsn(raw);
        if (rsn == null) rsn = UnifiedSearch.norm(raw);
        final List<WoStore.Match> all = WoStore.matched(this);
        for (final WoStore.Match m : all) {
            if (!m.serial.equals(rsn)) continue;
            new AlertDialog.Builder(this).setTitle("डिवाइस जमा करें?")
                    .setMessage(m.name + "\nWO: " + m.wo + "\n" + m.type + " #" + m.no + "\n" + m.serial)
                    .setPositiveButton("हाँ", (d, w) -> collect(m))
                    .setNegativeButton("नहीं", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(rsn).setMessage("यह डिवाइस WO Matched में नहीं है")
                .setPositiveButton("फिर स्कैन करें", (d, w) -> scan()).setNegativeButton("बंद", null).show();
    }

    private void collect(WoStore.Match m) {
        if (!WoStore.collect(this, m)) { Toast.makeText(this, "सेव नहीं हुआ", Toast.LENGTH_SHORT).show(); return; }
        boolean open = false;
        for (WoStore.Match x : WoStore.matched(this))
            open |= m.uid.isEmpty() ? x.wo.equals(m.wo) : x.uid.equals(m.uid);
        if (!open) {
            try {
                JSONObject o = new JSONObject().put("time", System.currentTimeMillis())
                        .put("info", "WO: " + m.wo + "\n" + m.name + "\n" + m.type + " #" + m.no + "  •  " + m.serial);
                getSharedPreferences("wo_pink", MODE_PRIVATE).edit().putString(m.serial, o.toString()).apply();
            } catch (Exception ignored) { }
        }
        render();
    }

    private String csv(String s) { return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\""; }

    private void share(List<WoStore.Match> all) {
        if (all.isEmpty()) { Toast.makeText(this, "शेयर करने को कुछ नहीं", Toast.LENGTH_SHORT).show(); return; }
        try {
            File dir = new File(getCacheDir(), "shared");
            dir.mkdirs();
            File file = new File(dir, "WO_Matched.csv");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(file), "UTF-8")) {
                w.write("\uFEFFWork Order,Name,Village,Mobile,Type,Count No,Serial\n");
                for (WoStore.Match m : all)
                    w.write(csv(m.wo) + "," + csv(m.name) + "," + csv(m.village) + "," + csv(m.mobile) + ","
                            + m.type + "," + m.no + "," + csv(m.serial) + "\n");
            }
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/csv");
            i.putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share WO Matched"));
        } catch (Exception e) {
            Toast.makeText(this, "Share नहीं हुआ: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
