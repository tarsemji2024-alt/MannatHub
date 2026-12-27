package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * WO Matched (3rd Box):
 * - लेफ्ट/राइट स्वाइप करके मैच हुए डिवाइस को DevStore (My Devices) से डिलीट करें
 * - स्टेटस बटन पर क्लिक करके "UC" (Uninstallation Completed) मार्क करें -> कार्ड गुलाबी हो जाता है
 */
public class MatchedWoActivity extends Activity {

    private static final String UC_PREFS = "wo_matched_status_prefs";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_DONE = "DONE";
    private static final String STATUS_UC = "UC";

    private static final class MatchRow {
        String uid = "", wo = "", name = "", village = "", mobile = "", status = "", near = "", notes = "";
        final List<String> matchedDevices = new ArrayList<>(); // e.g. "IDU #3  •  R..."
        final List<String[]> deviceRefs = new ArrayList<>();   // {type, rsn}
    }

    private final List<MatchRow> rows = new ArrayList<>();
    private final List<MatchRow> allRows = new ArrayList<>();
    private String filter = "";            // "" = सब, "ODU", "STB"
    private TextView oduBtn, stbBtn;
    private BaseAdapter adapter;
    private TextView countTv, emptyTv;
    private final Runnable onData = this::rebuild;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 34), Ui.dp(this, 14), Ui.dp(this, 8));

        countTv = Ui.text(this, "", 26, 0xFF4ADE80, true);
        countTv.setGravity(Gravity.CENTER);
        root.addView(countTv, Ui.lp(this, -1, -2, 0, 4, 0, 10));

        LinearLayout bar = new LinearLayout(this);
        oduBtn = barButton("ODU", v -> { filter = "ODU".equals(filter) ? "" : "ODU"; applyFilter(); });
        stbBtn = barButton("STB+IDU", v -> { filter = "STB".equals(filter) ? "" : "STB"; applyFilter(); });
        TextView share = barButton("📤 Share", v -> shareList());
        share.setBackground(Ui.gradCard(this, new int[]{0xFF22C55E, 0xFF15803D}, 16));
        bar.addView(oduBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, -2, 1f);
        m1.leftMargin = Ui.dp(this, 8);
        bar.addView(stbBtn, m1);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, -2, 1f);
        m2.leftMargin = Ui.dp(this, 8);
        bar.addView(share, m2);
        root.addView(bar, Ui.lp(this, -1, -2, 0, 0, 0, 12));

        emptyTv = Ui.text(this, "अभी My Devices का कोई भी डिवाइस Red Data के Work Order से मैच नहीं हुआ है।", 14, Ui.MUTED, false);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 16), Ui.dp(this, 20));
        emptyTv.setVisibility(View.GONE);
        root.addView(emptyTv);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup p) { return renderCard(rows.get(i)); }
        };
        lv.setAdapter(adapter);
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);

        RedSync rs = RedSync.get(this);
        rs.start();
        rs.addListener(onData);
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
    }

    @Override
    protected void onDestroy() {
        RedSync.get(this).removeListener(onData);
        super.onDestroy();
    }

    private TextView barButton(String t, View.OnClickListener l) {
        TextView v = Ui.text(this, t, 15, Color.WHITE, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        v.setOnClickListener(l);
        return v;
    }

    private static boolean matches(MatchRow r, String f) {
        if (f.isEmpty()) return true;
        for (String[] ref : r.deviceRefs)
            if ("ODU".equals(f) ? ref[0].equals("ODU") : !ref[0].equals("ODU")) return true;
        return false;
    }

    private void applyFilter() {
        rows.clear();
        for (MatchRow r : allRows) if (matches(r, filter)) rows.add(r);
        countTv.setText(rows.size() + " वर्क ऑर्डर");
        oduBtn.setBackground(Ui.round(this, "ODU".equals(filter) ? 0xFF3D4DB7 : 0xFF242636, 16));
        stbBtn.setBackground(Ui.round(this, "STB".equals(filter) ? 0xFF3D4DB7 : 0xFF242636, 16));
        emptyTv.setText(allRows.isEmpty() ? "अभी कोई डिवाइस Work Order से मैच नहीं हुआ है।" : "इस बटन में कोई वर्क ऑर्डर नहीं है।");
        emptyTv.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    /** Installation complete: status Done, डिवाइस My Devices से बाहर, कार्ड सूची से बाहर */
    private void complete(MatchRow r) {
        Map<String, Object> m = new HashMap<>();
        boolean idu = false, stb = false, odu = false;
        DevStore ds = new DevStore(this);
        for (String[] ref : r.deviceRefs) {
            if (ref[0].equals("IDU")) idu = true; else if (ref[0].equals("STB")) stb = true; else odu = true;
            ds.remove(ref[0], ref[1]);
        }
        m.put("status", "Done");
        m.put("idu", idu);
        m.put("stb", stb);
        m.put("odu", odu);
        m.put("village", r.village);
        m.put("near", r.near);
        m.put("notes", r.notes);
        m.put("by", getSharedPreferences("eng_profile", MODE_PRIVATE).getString("name", ""));
        m.put("byUid", Cloud.uid());
        m.put("cname", r.name);
        m.put("ts", com.google.firebase.firestore.FieldValue.serverTimestamp());
        Cloud.col("status").document(r.uid).set(m)
                .addOnFailureListener(e -> Toast.makeText(getApplicationContext(), "Status नहीं भेजा गया: " + e.getMessage(), Toast.LENGTH_LONG).show());
        DevSync.push(this);
        com.mannatcommunication.engineer.Done.set(this, r.uid, true);
        getSharedPreferences(UC_PREFS, MODE_PRIVATE).edit().remove(ucKey(r)).apply();
        rebuild();
    }

    private String ucKey(MatchRow r) {
        if (r.wo != null && !r.wo.trim().isEmpty()) return "wo_" + r.wo.trim();
        if (!r.deviceRefs.isEmpty()) return "rsn_" + r.deviceRefs.get(0)[1];
        return "mob_" + r.mobile.trim();
    }

    private String getLocalStatus(MatchRow r) {
        String saved = getSharedPreferences(UC_PREFS, MODE_PRIVATE).getString(ucKey(r), "");
        if (STATUS_DONE.equals(saved) || STATUS_UC.equals(saved) || STATUS_PENDING.equals(saved)) return saved;
        String source = r.status == null ? "" : r.status.trim().toLowerCase(Locale.ROOT);
        return source.startsWith("done") ? STATUS_DONE : STATUS_PENDING;
    }

    private boolean isUc(MatchRow r) {
        return STATUS_UC.equals(getLocalStatus(r));
    }

    private void setLocalStatus(MatchRow r, String status) {
        getSharedPreferences(UC_PREFS, MODE_PRIVATE).edit().putString(ucKey(r), status).apply();
        adapter.notifyDataSetChanged();
    }

    static int countMatches(Activity ctx) {
        Map<String, String[]> myDevs = buildMyDeviceMap(ctx);
        if (myDevs.isEmpty()) return 0;
        int matched = 0;
        for (String[] pair : RedSync.get(ctx).snapshot()) {
            try {
                JSONObject o = new JSONObject(pair[1]);
                if (com.mannatcommunication.engineer.Done.has(ctx, pair[0]) || o.optString("status", "").trim().toLowerCase(Locale.ROOT).startsWith("done")) continue;
                String r1 = DevStore.clean(o.optString("rsn", ""));
                String r2 = DevStore.clean(o.optString("stb", ""));
                String r3 = DevStore.clean(o.optString("odu", ""));
                if (myDevs.containsKey(r1) || myDevs.containsKey(r2) || myDevs.containsKey(r3)) {
                    matched++;
                }
            } catch (Exception ignored) { }
        }
        return matched;
    }

    private static Map<String, String[]> buildMyDeviceMap(Activity ctx) {
        DevStore ds = new DevStore(ctx);
        Map<String, String[]> map = new HashMap<>();
        for (String t : DevStore.TYPES) {
            List<String> list = ds.list(t);
            for (int i = 0; i < list.size(); i++) {
                String rsn = DevStore.clean(list.get(i));
                if (!rsn.isEmpty()) {
                    map.put(rsn, new String[]{t, rsn, Kind.displayLabel(t) + " #" + (i + 1) + "  •  " + rsn});
                }
            }
        }
        return map;
    }

    private void rebuild() {
        final Map<String, String[]> myDevs = buildMyDeviceMap(this);
        final List<String[]> snap = RedSync.get(this).snapshot();
        new Thread(() -> {
            final List<MatchRow> out = new ArrayList<>();
            if (!myDevs.isEmpty()) {
                for (String[] pair : snap) {
                    try {
                        JSONObject o = new JSONObject(pair[1]);
                        if (com.mannatcommunication.engineer.Done.has(MatchedWoActivity.this, pair[0]) || o.optString("status", "").trim().toLowerCase(Locale.ROOT).startsWith("done")) continue;
                        String r1 = DevStore.clean(o.optString("rsn", ""));
                        String r2 = DevStore.clean(o.optString("stb", ""));
                        String r3 = DevStore.clean(o.optString("odu", ""));
                        List<String[]> hits = new ArrayList<>();
                        if (!r1.isEmpty() && myDevs.containsKey(r1)) hits.add(myDevs.get(r1));
                        if (!r2.isEmpty() && !r2.equals(r1) && myDevs.containsKey(r2)) hits.add(myDevs.get(r2));
                        if (!r3.isEmpty() && !r3.equals(r1) && !r3.equals(r2) && myDevs.containsKey(r3)) hits.add(myDevs.get(r3));
                        if (!hits.isEmpty()) {
                            MatchRow mr = new MatchRow();
                            mr.uid = pair[0];
                            mr.wo = o.optString("id", "");
                            mr.name = o.optString("name", "");
                            mr.village = o.optString("village", "");
                            mr.mobile = o.optString("mobile", "");
                            mr.status = o.optString("status", "");
                            mr.near = o.optString("near", "");
                            mr.notes = o.optString("notes", "");
                            for (String[] h : hits) {
                                mr.deviceRefs.add(new String[]{h[0], h[1]});
                                mr.matchedDevices.add(h[2]);
                            }
                            out.add(mr);
                        }
                    } catch (Exception ignored) { }
                }
            }
            runOnUiThread(() -> {
                allRows.clear();
                allRows.addAll(out);
                applyFilter();
            });
        }).start();
    }

    private void confirmDeleteMatched(final MatchRow r) {
        new AlertDialog.Builder(this)
                .setTitle("डिवाइस डिलीट करें?")
                .setMessage((r.name.isEmpty() ? "Customer" : r.name) + " (WO: " + (r.wo.isEmpty() ? "-" : r.wo) + ") के मैच हुए "
                        + r.deviceRefs.size() + " डिवाइस My Devices से हट जाएँगे।")
                .setPositiveButton("Delete", (d, w) -> {
                    DevStore ds = new DevStore(this);
                    for (String[] ref : r.deviceRefs) {
                        ds.remove(ref[0], ref[1]);
                    }
                    DevSync.push(this);
                    getSharedPreferences(UC_PREFS, MODE_PRIVATE).edit().remove(ucKey(r)).apply();
                    Toast.makeText(this, "डिलीट हो गया", Toast.LENGTH_SHORT).show();
                    rebuild();
                })
                .setNegativeButton("Cancel", (d, w) -> adapter.notifyDataSetChanged())
                .setOnCancelListener(d -> adapter.notifyDataSetChanged())
                .show();
    }

    private void showStatusPicker(final MatchRow r) {
        // Pending/Done/UC status badge is display-only. Only the green Done action opens this picker.
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 18));
        GradientDrawable panelBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF123B91, 0xFF071B48});
        panelBg.setCornerRadius(Ui.dp(this, 20));
        panelBg.setStroke(Ui.dp(this, 2), 0xFF38BDF8);
        panel.setBackground(panelBg);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Update Status", 20, Color.WHITE, true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = Ui.text(this, "✕", 24, Color.WHITE, true);
        close.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
        heading.addView(close);
        panel.addView(heading, Ui.lp(this, -1, -2, 0, 0, 0, 14));

        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setGravity(Gravity.CENTER);

        TextView doneBtn = Ui.text(this, "✓  Done", 16, Color.WHITE, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16));
        doneBtn.setBackground(Ui.gradCard(this, new int[]{0xFF16C653, 0xFF078A3C}, 16));
        choices.addView(doneBtn, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView ucBtn = Ui.text(this, "✓  Uninstallation\n     Completed", 14, Color.WHITE, true);
        ucBtn.setGravity(Gravity.CENTER);
        ucBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        ucBtn.setBackground(Ui.gradCard(this, new int[]{0xFFFF2995, 0xFFD90070}, 16));
        LinearLayout.LayoutParams ucLp = new LinearLayout.LayoutParams(0, -2, 1f);
        ucLp.leftMargin = Ui.dp(this, 10);
        choices.addView(ucBtn, ucLp);
        panel.addView(choices);

        TextView hint = Ui.text(this, "इनमें से कोई एक स्टेटस चुनें", 12, 0xFFBFDBFE, false);
        hint.setGravity(Gravity.CENTER);
        panel.addView(hint, Ui.lp(this, -1, -2, 0, 12, 0, 0));

        AlertDialog dialog = new AlertDialog.Builder(this).create();
        close.setOnClickListener(v -> dialog.dismiss());
        doneBtn.setOnClickListener(v -> {
            dialog.dismiss();
            new AlertDialog.Builder(this)
                    .setTitle("Installation complete?")
                    .setMessage(r.name + " का कार्ड हट जाएगा और उसके डिवाइस My Devices से डिलीट होंगे।")
                    .setPositiveButton("हाँ", (d, w) -> complete(r))
                    .setNegativeButton("नहीं", null)
                    .show();
        });
        ucBtn.setOnClickListener(v -> {
            setLocalStatus(r, STATUS_UC);
            Toast.makeText(this, "Uninstallation Completed — गुलाबी कार्ड", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        dialog.setView(panel);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90f), -2);
        }
    }

    private void shareList() {
        if (rows.isEmpty()) {
            Toast.makeText(this, "शेयर करने के लिए कोई Matched WO नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder("\uFEFFSr,WO,Name,Village,Mobile,Status,IDU,STB,ODU\n");
        int n = 0;
        for (MatchRow r : rows) {
            String local = getLocalStatus(r);
            String idu = "", stb = "", odu = "";
            for (String[] ref : r.deviceRefs) {
                if (ref[0].equals("IDU")) idu = ref[1]; else if (ref[0].equals("STB")) stb = ref[1]; else odu = ref[1];
            }
            sb.append(++n);
            for (String v : new String[]{r.wo, r.name, r.village, r.mobile,
                    STATUS_UC.equals(local) ? "Uninstallation Completed" : "Pending", idu, stb, odu})
                sb.append(",\"").append(v.replace("\"", "\"\"")).append('"');
            sb.append('\n');
        }
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "exports");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("folder");
            java.io.File file = new java.io.File(dir, "wo_matched.csv");
            try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(file), "UTF-8")) {
                w.write(sb.toString());
            }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/csv");
            i.putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share Excel"));
        } catch (Exception e) {
            Toast.makeText(this, "शेयर नहीं हो सका: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private View renderCard(final MatchRow r) {
        final String localStatus = getLocalStatus(r);
        final boolean uc = STATUS_UC.equals(localStatus);
        final boolean done = STATUS_DONE.equals(localStatus);

        final FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams outerPad = new FrameLayout.LayoutParams(-1, -2);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 10));

        final FrameLayout delBg = new FrameLayout(this);
        GradientDrawable redBg = new GradientDrawable();
        redBg.setColor(0xFFDC2626);
        redBg.setCornerRadius(Ui.dp(this, 18));
        delBg.setBackground(redBg);
        delBg.setVisibility(View.INVISIBLE);

        TextView leftDel = Ui.text(this, "🗑 Delete", 14, Color.WHITE, true);
        leftDel.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        delBg.addView(leftDel, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));

        TextView rightDel = Ui.text(this, "🗑 Delete", 14, Color.WHITE, true);
        rightDel.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        delBg.addView(rightDel, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));

        wrap.addView(delBg, new FrameLayout.LayoutParams(-1, -1));

        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        int cardStroke = uc ? 0xFFF472B6 : done ? 0xFF22C55E : 0xFF38BDF8;
        int[] cardColors = uc
                ? new int[]{0xFF4A0730, 0xFF21051B}
                : done ? new int[]{0xFF064E2B, 0xFF031D17}
                : new int[]{0xFF102B55, 0xFF07152F};
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cardColors);
        cardBg.setCornerRadius(Ui.dp(this, 20));
        cardBg.setStroke(Ui.dp(this, 2), cardStroke);
        card.setBackground(cardBg);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView wo = Ui.text(this, "WO: " + (r.wo.isEmpty() ? "-" : r.wo), 12, uc ? Color.WHITE : 0xFFFBBF24, true);
        wo.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
        wo.setBackground(Ui.round(this, uc ? 0x44FFFFFF : 0x33F59E0B, 12));
        top.addView(wo, new LinearLayout.LayoutParams(0, -2, 1f));

        String badgeLabel = uc ? "UC" : done ? "Done" : "Pending";
        int badgeColor = uc ? 0xFFEC168C : done ? 0xFF16A34A : 0xFF2563EB;
        TextView st = Ui.text(this, badgeLabel, 12, Color.WHITE, true);
        st.setGravity(Gravity.CENTER);
        st.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        st.setBackground(Ui.round(this, badgeColor, 16));
        st.setClickable(false);
        top.addView(st);
        TextView update = Ui.text(this, "✓ Done", 12, Color.WHITE, true);
        update.setGravity(Gravity.CENTER);
        update.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        update.setBackground(Ui.round(this, 0xFF16A34A, 16));
        update.setOnClickListener(v -> showStatusPicker(r));
        top.addView(update, Ui.lp(this, -2, -2, 6, 0, 0, 0));
        card.addView(top);

        TextView already = Ui.text(this,
                uc ? "✅ UC — अनइंस्टॉलेशन कंप्लीट (स्कैन व जमा)" : "📦 ऑलरेडी वर्क ऑर्डर आ चुका है",
                12, uc ? 0xFFFFE4E6 : 0xFFFF8CC6, true);
        card.addView(already, Ui.lp(this, -1, -2, 0, 6, 0, 0));

        card.addView(Ui.text(this, r.name.isEmpty() ? "Customer" : r.name, 18, Color.WHITE, true),
                Ui.lp(this, -1, -2, 0, 6, 0, 0));
        card.addView(Ui.text(this, "📍 " + (r.village.isEmpty() ? "-" : r.village) + "   •   📱 " + (r.mobile.isEmpty() ? "-" : r.mobile),
                13, uc ? 0xFFFCE7F3 : 0xFFC9CBE0, false), Ui.lp(this, -1, -2, 0, 2, 0, 8));

        for (String dev : r.matchedDevices) {
            TextView dTv = Ui.text(this, "✅ " + dev, 13, uc ? Color.WHITE : done ? 0xFF86EFAC : 0xFF7DD3FC, true);
            dTv.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            dTv.setBackground(Ui.round(this, uc ? 0x55300020 : done ? 0xFF15382B : 0xFF12345A, 10));
            card.addView(dTv, Ui.lp(this, -1, -2, 0, 0, 0, 6));
        }

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        TextView openRed = Ui.text(this, "👤 View Customer", 13, Color.WHITE, true);
        openRed.setGravity(Gravity.CENTER);
        openRed.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        openRed.setBackground(Ui.round(this, uc ? 0x44000000 : 0xFF3D4DB7, 10));
        openRed.setOnClickListener(v -> {
            if (r.uid == null || r.uid.trim().isEmpty()) {
                Toast.makeText(this, "इस ग्राहक की Red Data ID नहीं मिली", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(this, RedListActivity.class);
            intent.putExtra(RedListActivity.EXTRA_OPEN_CUSTOMER_UID, r.uid);
            startActivity(intent);
        });
        acts.addView(openRed, new LinearLayout.LayoutParams(0, -2, 1f));

        if (!r.mobile.trim().isEmpty()) {
            TextView callBtn = Ui.text(this, "📞 Call", 13, Color.WHITE, true);
            callBtn.setGravity(Gravity.CENTER);
            callBtn.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            callBtn.setBackground(Ui.round(this, uc ? 0xFFBE185D : 0xFF1F7A4C, 10));
            callBtn.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + r.mobile.trim()))); }
                catch (Exception e) { Toast.makeText(this, "Dialer error", Toast.LENGTH_SHORT).show(); }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.leftMargin = Ui.dp(this, 8);
            acts.addView(callBtn, cp);
        }
        card.addView(acts, Ui.lp(this, -1, -2, 0, 4, 0, 0));

        final float[] downX = {0f}, downY = {0f};
        final boolean[] dragging = {false};
        final int swipeThreshold = Ui.dp(this, 110);
        final int touchSlop = Ui.dp(this, 16);

        card.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX[0] = ev.getRawX();
                    downY[0] = ev.getRawY();
                    dragging[0] = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = ev.getRawX() - downX[0];
                    float dy = ev.getRawY() - downY[0];
                    if (!dragging[0] && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                        dragging[0] = true;
                        if (wrap.getParent() != null) wrap.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging[0]) {
                        card.setTranslationX(dx);
                        delBg.setVisibility(View.VISIBLE);
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging[0]) {
                        float tx = card.getTranslationX();
                        if (Math.abs(tx) > swipeThreshold) {
                            card.animate().translationX(0f).setDuration(140)
                                    .withEndAction(() -> delBg.setVisibility(View.INVISIBLE)).start();
                            confirmDeleteMatched(r);
                        } else {
                            card.animate().translationX(0f).setDuration(150)
                                    .withEndAction(() -> delBg.setVisibility(View.INVISIBLE)).start();
                        }
                        dragging[0] = false;
                        return true;
                    }
                    return false;
            }
            return false;
        });

        wrap.addView(card, outerPad);
        return wrap;
    }
}
