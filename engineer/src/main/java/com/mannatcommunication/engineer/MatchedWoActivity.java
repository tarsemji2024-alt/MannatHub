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

    private static final String UC_PREFS = "wo_matched_uc_prefs";

    private static final class MatchRow {
        String uid = "", wo = "", name = "", village = "", mobile = "", status = "";
        final List<String> matchedDevices = new ArrayList<>(); // e.g. "IDU #3  •  R..."
        final List<String[]> deviceRefs = new ArrayList<>();   // {type, rsn}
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

        root.addView(Ui.text(this, "बाएँ/दाएँ स्वाइप = Delete  •  स्टेटस बटन = UC (गुलाबी कार्ड)", 12, Ui.MUTED, false),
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

    private String ucKey(MatchRow r) {
        if (r.wo != null && !r.wo.trim().isEmpty()) return "wo_" + r.wo.trim();
        if (!r.deviceRefs.isEmpty()) return "rsn_" + r.deviceRefs.get(0)[1];
        return "mob_" + r.mobile.trim();
    }

    private boolean isUc(MatchRow r) {
        return getSharedPreferences(UC_PREFS, MODE_PRIVATE).getBoolean(ucKey(r), false);
    }

    private void setUc(MatchRow r, boolean uc) {
        SharedPreferences.Editor ed = getSharedPreferences(UC_PREFS, MODE_PRIVATE).edit();
        if (uc) ed.putBoolean(ucKey(r), true);
        else ed.remove(ucKey(r));
        ed.apply();
        adapter.notifyDataSetChanged();
    }

    static int countMatches(Activity ctx) {
        Map<String, String[]> myDevs = buildMyDeviceMap(ctx);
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
                rows.clear();
                rows.addAll(out);
                countTv.setText(rows.size() + " Matched");
                emptyTv.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                adapter.notifyDataSetChanged();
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
        final boolean currentlyUc = isUc(r);
        String[] options = currentlyUc
                ? new String[]{"↩  UC हटाएँ (Normal करें)"}
                : new String[]{"✅  UC (Uninstallation Completed)"};
        new AlertDialog.Builder(this)
                .setTitle("WO स्टेटस चुनें")
                .setItems(options, (d, w) -> {
                    setUc(r, !currentlyUc);
                    Toast.makeText(this,
                            !currentlyUc ? "UC मार्क हो गया (कार्ड गुलाबी)" : "UC हटा दिया गया",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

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
            String st = isUc(r) ? "UC" : (r.status.isEmpty() ? "Pending" : r.status);
            sb.append("\n").append(n).append(". ").append(r.name.isEmpty() ? "Customer" : r.name);
            if (!r.village.isEmpty()) sb.append(" - ").append(r.village);
            if (!r.mobile.isEmpty()) sb.append(" - ").append(r.mobile);
            sb.append("\n   WO: ").append(r.wo.isEmpty() ? "-" : r.wo)
                    .append("  (").append(st).append(")");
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
        final boolean uc = isUc(r);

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
        if (uc) {
            GradientDrawable pinkBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{0xFFDB2777, 0xFF831843});
            pinkBg.setCornerRadius(Ui.dp(this, 18));
            pinkBg.setStroke(Ui.dp(this, 2), 0xFFF472B6);
            card.setBackground(pinkBg);
        } else {
            card.setBackground(Ui.card(this, 0xFFFF4DA6));
        }

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView wo = Ui.text(this, "WO: " + (r.wo.isEmpty() ? "-" : r.wo), 12, uc ? Color.WHITE : 0xFFFBBF24, true);
        wo.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
        wo.setBackground(Ui.round(this, uc ? 0x44FFFFFF : 0x33F59E0B, 12));
        top.addView(wo, new LinearLayout.LayoutParams(0, -2, 1f));

        boolean pending = r.status.isEmpty();
        String badgeLabel = uc ? "UC" : (pending ? "Pending" : r.status);
        int badgeColor = uc ? 0xFFEC4899
                : pending ? 0xFFE08A00
                : r.status.toLowerCase(Locale.ROOT).startsWith("done") ? 0xFF1E9E5A : 0xFF3B82F6;
        TextView st = Ui.text(this, badgeLabel, 11.5f, Color.WHITE, true);
        st.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        st.setBackground(Ui.round(this, badgeColor, 10));
        st.setOnClickListener(v -> showStatusPicker(r));
        top.addView(st);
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
            TextView dTv = Ui.text(this, "✅ " + dev, 13, uc ? Color.WHITE : 0xFF4ADE80, true);
            dTv.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            dTv.setBackground(Ui.round(this, uc ? 0x33000000 : 0xFF15382B, 10));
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
