package com.mannatcommunication.engineer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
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
 * Automatically finds devices from "My Devices" (IDU / STB / C6-ODU) whose Work Order
 * has arrived in "Red Data", so the engineer can immediately see and submit/close them.
 */
public class MatchedWoActivity extends Activity {

    private static final class MatchRow {
        String wo = "", name = "", village = "", mobile = "", status = "";
        final List<String> matchedDevices = new ArrayList<>(); // e.g. "IDU #3  •  R..."
    }

    private final List<MatchRow> rows = new ArrayList<>();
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

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "←", 26, Color.WHITE, true);
        back.setPadding(0, 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "WO Matched", 22, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        countTv = Ui.text(this, "", 13, 0xFF4ADE80, true);
        head.addView(countTv);
        TextView share = Ui.text(this, "📤 Share", 13, Color.WHITE, true);
        share.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        share.setBackground(Ui.gradCard(this, new int[]{0xFF22C55E, 0xFF15803D}, 14));
        share.setOnClickListener(v -> shareList());
        head.addView(share, Ui.lp(this, -2, -2, 10, 0, 0, 0));
        root.addView(head);

        root.addView(Ui.text(this, "My Devices में पड़े वे डिवाइस जिनका Work Order Red Data में आ गया है", 12, Ui.MUTED, false),
                Ui.lp(this, -1, -2, 0, 4, 0, 12));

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

    static int countMatches(Activity ctx) {
        Map<String, String> myDevs = buildMyDeviceMap(ctx);
        if (myDevs.isEmpty()) return 0;
        int matched = 0;
        for (String[] pair : RedSync.get(ctx).snapshot()) {
            try {
                JSONObject o = new JSONObject(pair[1]);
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

    private static Map<String, String> buildMyDeviceMap(Activity ctx) {
        DevStore ds = new DevStore(ctx);
        Map<String, String> map = new HashMap<>();
        for (String t : DevStore.TYPES) {
            List<String> list = ds.list(t);
            for (int i = 0; i < list.size(); i++) {
                String rsn = DevStore.clean(list.get(i));
                if (!rsn.isEmpty()) {
                    map.put(rsn, Kind.displayLabel(t) + " #" + (i + 1) + "  •  " + rsn);
                }
            }
        }
        return map;
    }

    private void rebuild() {
        final Map<String, String> myDevs = buildMyDeviceMap(this);
        final List<String[]> snap = RedSync.get(this).snapshot();
        new Thread(() -> {
            final List<MatchRow> out = new ArrayList<>();
            if (!myDevs.isEmpty()) {
                for (String[] pair : snap) {
                    try {
                        JSONObject o = new JSONObject(pair[1]);
                        String r1 = DevStore.clean(o.optString("rsn", ""));
                        String r2 = DevStore.clean(o.optString("stb", ""));
                        String r3 = DevStore.clean(o.optString("odu", ""));
                        List<String> hits = new ArrayList<>();
                        if (!r1.isEmpty() && myDevs.containsKey(r1)) hits.add(myDevs.get(r1));
                        if (!r2.isEmpty() && !r2.equals(r1) && myDevs.containsKey(r2)) hits.add(myDevs.get(r2));
                        if (!r3.isEmpty() && !r3.equals(r1) && !r3.equals(r2) && myDevs.containsKey(r3)) hits.add(myDevs.get(r3));
                        if (!hits.isEmpty()) {
                            MatchRow mr = new MatchRow();
                            mr.wo = o.optString("id", "");
                            mr.name = o.optString("name", "");
                            mr.village = o.optString("village", "");
                            mr.mobile = o.optString("mobile", "");
                            mr.status = o.optString("status", "");
                            mr.matchedDevices.addAll(hits);
                            out.add(mr);
                        }
                    } catch (Exception ignored) { }
                }
            }
            runOnUiThread(() -> {
                rows.clear();
                rows.addAll(out);
                countTv.setText(rows.size() + " Matched");
                emptyTv.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                adapter.notifyDataSetChanged();
            });
        }).start();
    }

    /** पूरी लिस्ट को लिखित मैसेज की तरह WhatsApp / Telegram / कहीं भी शेयर करो */
    private void shareList() {
        if (rows.isEmpty()) {
            Toast.makeText(this, "शेयर करने के लिए कोई Matched WO नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        String eng = getSharedPreferences("eng_profile", MODE_PRIVATE).getString("name", "");
        StringBuilder sb = new StringBuilder();
        sb.append("✅ WO Matched: ").append(rows.size());
        if (!eng.isEmpty()) sb.append("\nEngineer: ").append(eng);
        sb.append("\n");
        int n = 0;
        for (MatchRow r : rows) {
            n++;
            sb.append("\n").append(n).append(". ").append(r.name.isEmpty() ? "Customer" : r.name);
            if (!r.village.isEmpty()) sb.append(" - ").append(r.village);
            if (!r.mobile.isEmpty()) sb.append(" - ").append(r.mobile);
            sb.append("\n   WO: ").append(r.wo.isEmpty() ? "-" : r.wo)
                    .append("  (").append(r.status.isEmpty() ? "Pending" : r.status).append(")");
            for (String d : r.matchedDevices) sb.append("\n   ").append(d);
            sb.append("\n");
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "WO Matched (" + rows.size() + ")");
        i.putExtra(Intent.EXTRA_TEXT, sb.toString());
        try { startActivity(Intent.createChooser(i, "WO Matched शेयर करें")); }
        catch (Exception e) { Toast.makeText(this, "शेयर नहीं हो सका", Toast.LENGTH_SHORT).show(); }
    }

    private View renderCard(final MatchRow r) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(Ui.card(this, 0xFFFF4DA6));      // गुलाबी किनारी: वर्क ऑर्डर पहले से आ चुका है

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView wo = Ui.text(this, "WO: " + (r.wo.isEmpty() ? "-" : r.wo), 12, 0xFFFBBF24, true);
        wo.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
        wo.setBackground(Ui.round(this, 0x33F59E0B, 12));
        top.addView(wo, new LinearLayout.LayoutParams(0, -2, 1f));
        {
            boolean pending = r.status.isEmpty();          // Red Data में अभी कोई स्टेटस नहीं = Pending
            TextView st = Ui.text(this, pending ? "Pending" : r.status, 11, Color.WHITE, true);
            st.setPadding(Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2));
            st.setBackground(Ui.round(this, pending ? 0xFFE08A00 : r.status.toLowerCase(java.util.Locale.ROOT).startsWith("done") ? 0xFF1E9E5A : 0xFF3B82F6, 10));
            top.addView(st);
        }
        card.addView(top);

        TextView already = Ui.text(this, "📦 ऑलरेडी वर्क ऑर्डर आ चुका है", 12, 0xFFFF8CC6, true);
        card.addView(already, Ui.lp(this, -1, -2, 0, 6, 0, 0));

        card.addView(Ui.text(this, r.name.isEmpty() ? "Customer" : r.name, 18, Color.WHITE, true),
                Ui.lp(this, -1, -2, 0, 6, 0, 0));
        card.addView(Ui.text(this, "📍 " + (r.village.isEmpty() ? "-" : r.village) + "   •   📱 " + (r.mobile.isEmpty() ? "-" : r.mobile),
                13, 0xFFC9CBE0, false), Ui.lp(this, -1, -2, 0, 2, 0, 8));

        for (String dev : r.matchedDevices) {
            TextView dTv = Ui.text(this, "✅ " + dev, 13, 0xFF4ADE80, true);
            dTv.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            dTv.setBackground(Ui.round(this, 0xFF15382B, 10));
            card.addView(dTv, Ui.lp(this, -1, -2, 0, 0, 0, 6));
        }

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        TextView openRed = Ui.text(this, "📖 Open Red Data", 13, Color.WHITE, true);
        openRed.setGravity(Gravity.CENTER);
        openRed.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        openRed.setBackground(Ui.round(this, 0xFF3D4DB7, 10));
        openRed.setOnClickListener(v -> startActivity(new Intent(this, RedListActivity.class)));
        acts.addView(openRed, new LinearLayout.LayoutParams(0, -2, 1f));

        if (!r.mobile.trim().isEmpty()) {
            TextView callBtn = Ui.text(this, "📞 Call", 13, Color.WHITE, true);
            callBtn.setGravity(Gravity.CENTER);
            callBtn.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            callBtn.setBackground(Ui.round(this, 0xFF1F7A4C, 10));
            callBtn.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + r.mobile.trim()))); }
                catch (Exception e) { Toast.makeText(this, "Dialer error", Toast.LENGTH_SHORT).show(); }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.leftMargin = Ui.dp(this, 8);
            acts.addView(callBtn, cp);
        }
        card.addView(acts, Ui.lp(this, -1, -2, 0, 4, 0, 0));

        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 10));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return wrap;
    }
}
