package com.mannatcommunication.engineer;
import com.mannatcommunication.engineer.R;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.firestore.FieldValue;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Engineer Red Data:
 * - Village selector filter (NO delete option; engineer can only edit village name + status/address/notes)
 * - Pending color = Blue (0xFF3B82F6)
 * - Scanned ODU clearly shows C6/ODU
 * - Calling button with ONLY call count shown to engineer; backend reads Call Log duration (seconds)
 *   and syncs Call Receipt to Firestore (ecalls/{uid}/logs) for Main App.
 */
public class RedListActivity extends Activity {

    public static final String EXTRA_OPEN_CUSTOMER_UID = "open_customer_uid";
    private boolean requestedCustomerOpened = false;

    static final String[] PRESETS = {"Done", "Pending", "Yes", "Call Not Picked", "Not Returning"};
    private static final int REQ_CALL_PERMS = 505;

    static final class Row {
        String uid, id = "", name = "", village = "", mobile = "", status = "", type = "", rsn = "", stb = "", odu = "", father = "", near = "", notes = "";
        boolean dIdu, dStb, dOdu;
        String search = "";

        boolean isDone() { return status.toLowerCase(Locale.ROOT).trim().startsWith("done"); }
        boolean isPending() { return status.toLowerCase(Locale.ROOT).trim().startsWith("pending"); }
        String kind() { String k = Kind.of(rsn); return k.isEmpty() ? (type.equalsIgnoreCase("C6") ? "ODU" : type.toUpperCase(Locale.ROOT)) : k; }
        boolean hasIdu() { return kind().equals("IDU"); }
        boolean hasStb() { return kind().equals("STB") || (kind().equals("IDU") && !stb.trim().isEmpty()); }
        boolean hasOdu() { return kind().equals("ODU") || !odu.trim().isEmpty(); }
        boolean retIdu() { return dIdu || isDone(); }
        boolean retStb() { return dStb || isDone(); }
        boolean retOdu() { return dOdu || isDone(); }
        String serIdu() { return hasIdu() ? rsn : ""; }
        String serStb() { return hasStb() ? (kind().equals("STB") ? rsn : stb) : ""; }
        String serOdu() { return hasOdu() ? (kind().equals("ODU") ? rsn : odu) : ""; }

        int color() {
            String l = status.toLowerCase(Locale.ROOT).trim();
            if (l.startsWith("done")) return 0xFFEC4899;     // गुलाबी = पूरा हो गया
            if (l.startsWith("pending")) return 0xFF3B82F6;     // Blue for Pending
            if (l.startsWith("not")) return 0xFFFF4D4D;
            if (l.startsWith("call")) return 0xFFFFD60A;
            if (l.startsWith("yes")) return 0xFFFFA726;
            return 0xFF3A3D5C;
        }
    }

    private final List<Row> all = new ArrayList<>();
    private final List<Row> shown = new ArrayList<>();
    private final Map<String, String[]> over = new HashMap<>();
    private BaseAdapter adapter;
    private TextView count, villageBtn;
    private EditText search;
    private String selectedVillage = "";                        // "" = All Villages
    private SharedPreferences callPrefs;
    private Row pendingCallRow = null;
    private long pendingCallStartMs = 0;
    private Row permWaitingRow = null;
    private final Runnable onData = this::rebuild;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        callPrefs = getSharedPreferences("eng_call_counts", Context.MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 34), Ui.dp(this, 12), Ui.dp(this, 6));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "←", 26, Color.WHITE, true);
        back.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "Red Data", 22, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        count = Ui.text(this, "", 13, Ui.MUTED, false);
        head.addView(count);
        root.addView(head);

        // Village selector bar (select village to view data, no delete)
        villageBtn = Ui.text(this, "📍  All Villages  ▾", 14, Color.WHITE, true);
        villageBtn.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        GradientDrawable vbg = Ui.round(this, 0xFF232542, 14);
        vbg.setStroke(Ui.dp(this, 1), 0xFF7B6CFF);
        villageBtn.setBackground(vbg);
        villageBtn.setOnClickListener(v -> showVillagePicker());
        root.addView(villageBtn, Ui.lp(this, -1, -2, 0, 10, 0, 6));

        LinearLayout sb = new LinearLayout(this);
        sb.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF1B1C3A, 0xFF2A2460});
        sbg.setCornerRadius(Ui.dp(this, 22));
        sbg.setStroke(Ui.dp(this, 2), 0xFF7B6CFF);
        sb.setBackground(sbg);
        TextView lens = Ui.text(this, "🔍", 20, Color.WHITE, false);
        lens.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 4), 0);
        sb.addView(lens);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setHint("Search name, mobile, RSN...");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Color.WHITE);
        search.setTextSize(15);
        search.setBackground(null);
        search.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        sb.addView(search, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(sb, Ui.lp(this, -1, -2, 0, 4, 0, 8));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { filter(); }
            public void afterTextChanged(Editable s) { }
        });

        ListView lv = new ListView(this);
        lv.setDivider(null);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup p) { return card(shown.get(i)); }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, i, id) -> statusDialog(shown.get(i)));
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
        if (pendingCallRow != null) {
            final Row r = pendingCallRow;
            final long startMs = pendingCallStartMs;
            pendingCallRow = null;
            pendingCallStartMs = 0;
            // Read Call Log after brief delay so system finishes writing the call record
            search.postDelayed(() -> recordCallReceiptFromLog(r, startMs), 1200);
        }
    }

    @Override
    protected void onDestroy() {
        RedSync.get(this).removeListener(onData);
        super.onDestroy();
    }

    // ---------- Village Picker ----------
    private void showVillagePicker() {
        Map<String, Integer> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Row r : all) {
            String v = r.village == null || r.village.trim().isEmpty() ? "(No Village)" : r.village.trim();
            map.merge(v, 1, Integer::sum);
        }
        final List<String> keys = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        keys.add("");
        labels.add("All Villages (" + all.size() + ")");
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            keys.add(e.getKey());
            labels.add(e.getKey() + "  (" + e.getValue() + ")");
        }
        new AlertDialog.Builder(this)
                .setTitle("Select Village")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    selectedVillage = keys.get(w);
                    villageBtn.setText("📍  " + (selectedVillage.isEmpty() ? "All Villages" : selectedVillage) + "  ▾");
                    filter();
                })
                .show();
    }

    // ---------- Build List ----------
    private void rebuild() {
        final List<String[]> snap = RedSync.get(this).snapshot();
        new Thread(() -> {
            final List<Row> rows = new ArrayList<>(snap.size());
            for (String[] s : snap) {
                try {
                    JSONObject o = new JSONObject(s[1]);
                    Row r = new Row();
                    r.uid = s[0];
                    r.id = o.optString("id"); r.name = o.optString("name"); r.village = o.optString("village");
                    r.mobile = o.optString("mobile"); r.status = o.optString("status"); r.type = o.optString("type");
                    r.rsn = o.optString("rsn"); r.stb = o.optString("stb"); r.odu = o.optString("odu"); r.father = o.optString("father");
                    r.near = o.optString("near"); r.notes = o.optString("notes");
                    if (Done.has(RedListActivity.this, r.uid)) r.status = "Done";
                    r.dIdu = o.optBoolean("didu"); r.dStb = o.optBoolean("dstb"); r.dOdu = o.optBoolean("dodu");
                    r.search = (r.name + " " + r.village + " " + r.mobile + " " + r.id + " " + r.rsn + " " + r.stb + " " + r.odu + " " + r.father + " " + r.notes)
                            .toLowerCase(Locale.ROOT);
                    rows.add(r);
                } catch (Exception ignored) { }
            }
            Collections.sort(rows, (a, b2) -> a.name.compareToIgnoreCase(b2.name));
            runOnUiThread(() -> {
                all.clear();
                all.addAll(rows);
                applyOverrides();
                filter();
                openRequestedCustomerIfNeeded();
            });
        }).start();
    }

    private void openRequestedCustomerIfNeeded() {
        if (requestedCustomerOpened) return;
        String wantedUid = getIntent().getStringExtra(EXTRA_OPEN_CUSTOMER_UID);
        if (wantedUid == null || wantedUid.trim().isEmpty()) {
            requestedCustomerOpened = true;
            return;
        }
        for (Row r : all) {
            if (wantedUid.equals(r.uid)) {
                requestedCustomerOpened = true;
                statusDialog(r);
                return;
            }
        }
        requestedCustomerOpened = true;
        Toast.makeText(this, "यह ग्राहक Red Data में नहीं मिला। सूची अपडेट करके फिर कोशिश करें।",
                Toast.LENGTH_LONG).show();
    }

    private void applyOverrides() {
        for (Row r : all) {
            String[] o = over.get(r.uid);
            if (o == null) continue;
            if (o[0].equals(r.status) && o[4].equals(r.village) && o[5].equals(r.near) && o[6].equals(r.notes)) { over.remove(r.uid); continue; }
            r.status = o[0];
            r.dIdu = "1".equals(o[1]); r.dStb = "1".equals(o[2]); r.dOdu = "1".equals(o[3]);
            r.village = o[4]; r.near = o[5]; r.notes = o[6];
        }
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Row r : all) {
            if (!selectedVillage.isEmpty()) {
                String v = r.village == null || r.village.trim().isEmpty() ? "(No Village)" : r.village.trim();
                if (!v.equalsIgnoreCase(selectedVillage)) continue;
            }
            if (q.isEmpty() || r.search.contains(q)) shown.add(r);
        }
        String err = RedSync.get(this).error;
        count.setText(err.isEmpty() ? shown.size() + " / " + all.size() : "⚠ " + err);
        adapter.notifyDataSetChanged();
    }

    // ---------- Call + Backend Call Log Receipt ----------
    private static String normMob(String m) {
        if (m == null) return "";
        String d = m.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private int getCallCount(String mobile) {
        String m = normMob(mobile);
        return m.isEmpty() ? 0 : callPrefs.getInt("cnt_" + m, 0);
    }

    private void startCall(Row r) {
        String m = normMob(r.mobile);
        if (m.length() < 10) {
            Toast.makeText(this, "Invalid mobile number", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean hasCall = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        boolean hasLog = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        if (!hasCall || !hasLog) {
            permWaitingRow = r;
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALL_LOG}, REQ_CALL_PERMS);
            return;
        }
        placeCallNow(r, m);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] perms, int[] results) {
        super.onRequestPermissionsResult(requestCode, perms, results);
        if (requestCode == REQ_CALL_PERMS && permWaitingRow != null) {
            Row r = permWaitingRow;
            permWaitingRow = null;
            String m = normMob(r.mobile);
            if (m.length() >= 10) placeCallNow(r, m);
        }
    }

    private void placeCallNow(Row r, String m) {
        pendingCallRow = r;
        pendingCallStartMs = System.currentTimeMillis();
        // Immediately increment visible count for engineer
        int nextCount = callPrefs.getInt("cnt_" + m, 0) + 1;
        callPrefs.edit().putInt("cnt_" + m, nextCount).apply();
        adapter.notifyDataSetChanged();

        try {
            boolean hasCall = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            Intent intent = new Intent(hasCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:+91" + m));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Could not place call: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void recordCallReceiptFromLog(Row r, long sinceMs) {
        String m = normMob(r.mobile);
        if (m.isEmpty()) return;
        long durSec = 0;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor c = getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    CallLog.Calls.DATE + " >= ?",
                    new String[]{String.valueOf(sinceMs - 5000)},
                    CallLog.Calls.DATE + " DESC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String num = normMob(c.getString(0));
                        if (num.equals(m)) {
                            durSec = Math.max(0, c.getLong(2));
                            break;
                        }
                    }
                }
            } catch (Exception ignored) { }
        }
        int totalCount = callPrefs.getInt("cnt_" + m, 1);
        long prevSec = callPrefs.getLong("sec_" + m, 0);
        long totalSec = prevSec + durSec;
        callPrefs.edit().putLong("sec_" + m, totalSec).apply();

        // Sync backend Call Receipt to Firestore (visible ONLY in Main App)
        String uid = Cloud.uid();
        if (uid == null) return;
        String dateStr = new SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(new Date());
        Map<String, Object> receipt = new HashMap<>();
        receipt.put("cname", r.name);
        receipt.put("mobile", m);
        receipt.put("count", totalCount);
        receipt.put("totalSeconds", totalSec);
        receipt.put("lastSeconds", durSec);
        receipt.put("lastDate", dateStr);
        receipt.put("updatedAt", System.currentTimeMillis());
        Cloud.col("ecalls").document(uid).collection("logs").document(m)
                .set(receipt, com.google.firebase.firestore.SetOptions.merge());
    }

    // ---------- Card ----------
    private View card(final Row r) {
        int accent = r.color();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        card.setBackground(Ui.card(this, accent));

        View strip = new View(this);
        strip.setBackground(Ui.round(this, accent, 3));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(this, 4), -1);
        sp.rightMargin = Ui.dp(this, 10);
        card.addView(strip, sp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView wo = Ui.text(this, "WO: " + r.id, 12, accent, true);
        wo.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        wo.setBackground(Ui.round(this, (accent & 0x00FFFFFF) | 0x33000000, 14));
        top.addView(wo, new LinearLayout.LayoutParams(0, -2, 1f));
        String st = r.isDone() ? "WO Done" : r.isPending() ? "WO Pending" : r.status.trim();
        if (!st.isEmpty()) {
            int sc = r.isDone() ? 0xFFEC4899 : r.isPending() ? 0xFF3B82F6 : accent;
            TextView pill = Ui.text(this, st, 11, sc, false);
            pill.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
            GradientDrawable g = Ui.round(this, (sc & 0x00FFFFFF) | 0x1A000000, 14);
            g.setStroke(Ui.dp(this, 1), sc);
            pill.setBackground(g);
            top.addView(pill);
        }
        col.addView(top);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(Ui.text(this, r.name, 18, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));

        // Calling button showing ONLY call count (no duration/status visible to engineer)
        int calls = getCallCount(r.mobile);
        TextView callBtn = Ui.text(this, calls > 0 ? "📞 Call (" + calls + ")" : "📞 Call", 12, Color.WHITE, true);
        callBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        callBtn.setBackground(Ui.round(this, 0xFF1F7A4C, 12));
        callBtn.setOnClickListener(v -> startCall(r));
        nameRow.addView(callBtn);
        col.addView(nameRow, Ui.lp(this, -1, -2, 0, 6, 0, 0));

        col.addView(Ui.text(this, "📍 " + r.village + "     📱 " + r.mobile, 13, 0xFFC9CBE0, false),
                Ui.lp(this, -2, -2, 0, 2, 0, 0));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2));
        box.setBackground(Ui.round(this, 0xFF1F2038, 12));
        int n = 0;
        if (!r.serIdu().isEmpty()) { rsnLine(box, "IDU RSN", r.serIdu(), r.retIdu(), 0xFFFFA726, n++); }
        if (!r.serStb().isEmpty()) { rsnLine(box, "STB RSN", r.serStb(), r.retStb(), 0xFFA78BFA, n++); }
        if (!r.serOdu().isEmpty()) { rsnLine(box, "C6/ODU RSN", r.serOdu(), r.retOdu(), 0xFF45C4D6, n++); }
        if (n > 0) col.addView(box, Ui.lp(this, -1, -2, 0, 8, 0, 0));
        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 10));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return wrap;
    }

    private void rsnLine(LinearLayout box, String label, String num, boolean done, int dot, int idx) {
        if (idx > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.LINE);
            box.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        TextView l = Ui.text(this, "● " + label, 10, 0xFFB4B6CC, false);
        row.addView(l);
        TextView n = Ui.text(this, num + (done ? "  ✔" : ""), 13, done ? 0xFF2ECC71 : Color.WHITE, true);
        n.setGravity(Gravity.RIGHT);
        n.setSingleLine(true);
        row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(row);
    }

    // ---------- Status & Village Name Edit Dialog (NO delete option) ----------
    private void statusDialog(final Row r) {
        final String[] sel = {r.status};
        final List<CheckBox> boxes = new ArrayList<>();
        final List<String[]> devs = new ArrayList<>();
        final boolean[] busy = {false};
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout root = column();
        root.setBackground(grad(0xFF07163A, 0xFF050F2A, 22, 0xFF1D4ED8, 2));
        root.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout head = line();
        head.addView(badge(R.drawable.st_edit, 0xFF0A6CFF, 52, 28));
        LinearLayout titles = column();
        titles.setPadding(dp(12), 0, 0, 0);
        titles.addView(Ui.text(this, r.name.isEmpty() ? "Customer" : r.name, 23, Color.WHITE, true));
        LinearLayout place = line();
        place.addView(icon(R.drawable.st_pin, 0xFFFF3B30), new LinearLayout.LayoutParams(dp(20), dp(20)));
        place.addView(Ui.text(this, " " + (r.village.isEmpty() ? "-" : r.village), 18, 0xFFFFE114, true));
        titles.addView(place);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.ImageView close = icon(R.drawable.st_close, Color.WHITE);
        close.setPadding(dp(8), dp(8), dp(8), dp(8));
        close.setOnClickListener(v -> dlg.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(42), dp(42)));
        root.addView(head);
        root.addView(divider(0xFF1E7BFF), Ui.lp(this, -1, 2, 0, 10, 0, 0));

        LinearLayout box = column();
        box.addView(section(R.drawable.st_list, 0xFF1E90FF, "Select Status"));

        int[] ic = {R.drawable.st_done, R.drawable.st_clock, R.drawable.st_like, R.drawable.st_nocall, R.drawable.st_sync};
        final int[][] col = {{0xFF00D65C, 0xFF008F3C}, {0xFFFFB300, 0xFFF25C00}, {0xFF0084FF, 0xFF0040E0},
                {0xFFF5253A, 0xFFC0001E}, {0xFF9D00E8, 0xFF5200B8}};
        final List<View> btns = new ArrayList<>();
        LinearLayout pair = null;
        for (int i = 0; i < PRESETS.length; i++) {
            View b = action(ic[i], PRESETS[i], 16);
            btns.add(b);
            if (i == 4) { box.addView(b, Ui.lp(this, -1, dp(58), 0, 8, 0, 0)); break; }
            if (i % 2 == 0) { pair = line(); box.addView(pair, Ui.lp(this, -1, -2, 0, i == 0 ? 0 : 8, 0, 0)); }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(60), 1f);
            if (i % 2 == 1) p.leftMargin = dp(10);
            pair.addView(b, p);
        }
        final Runnable paint = () -> {
            for (int i = 0; i < PRESETS.length; i++) {
                boolean on = PRESETS[i].equalsIgnoreCase(sel[0].trim());
                btns.get(i).setBackground(grad(col[i][0], col[i][1], 14, on ? 0xFFFFFFFF : col[i][0], on ? 3 : 1));
                btns.get(i).setSelected(on);
            }
        };

        if (r.hasIdu()) devs.add(new String[]{"IDU", r.serIdu()});
        if (r.hasStb()) devs.add(new String[]{"STB", r.serStb()});
        if (r.hasOdu()) devs.add(new String[]{"ODU", r.serOdu()});
        if (!devs.isEmpty()) {
            box.addView(divider(0xFF35508A), Ui.lp(this, -1, 2, 0, 12, 0, 0));
            box.addView(section(R.drawable.st_devices, 0xFF00E5FF, "Device Collection"));
            LinearLayout list = column();
            list.setBackground(grad(0xFF111F45, 0xFF111F45, 14, 0xFF2E437A, 1));
            list.setPadding(dp(10), dp(4), dp(10), dp(4));
            for (String[] d : devs) {
                CheckBox cb = new CheckBox(this);
                                cb.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF5CF05C));
                                cb.setChecked(d[0].equals("IDU") ? r.retIdu() : d[0].equals("STB") ? r.retStb() : r.retOdu());
                boxes.add(cb);
                LinearLayout devRow = line();
                devRow.setPadding(0, dp(8), 0, dp(8));
                devRow.addView(cb);
                LinearLayout devCol = column();
                devCol.addView(Ui.text(this, Kind.displayLabel(d[0]), 14, 0xFF93C5FD, true));
                TextView rsnTv = Ui.text(this, d[1].isEmpty() ? "-" : d[1], 22, Color.WHITE, true);
                devCol.addView(rsnTv);
                devRow.addView(devCol, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView copyTv = Ui.text(this, "📋", 22, Color.WHITE, false);
                copyTv.setPadding(dp(8), dp(8), dp(4), dp(8));
                devRow.addView(copyTv);
                final String serial = d[1];
                View.OnClickListener copy = v -> {
                    if (serial.isEmpty()) return;
                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText("RSN", serial));
                    Toast.makeText(this, "कॉपी हो गया: " + serial, Toast.LENGTH_SHORT).show();
                };
                devCol.setOnClickListener(copy);
                copyTv.setOnClickListener(copy);
                list.addView(devRow, new LinearLayout.LayoutParams(-1, -2));
            }
            box.addView(list);
        }
        for (CheckBox cb : boxes) {
            cb.setOnCheckedChangeListener((bv, on) -> {
                if (busy[0]) return;
                int k = 0;
                for (CheckBox c : boxes) if (c.isChecked()) k++;
                String cur = sel[0].toLowerCase(Locale.ROOT).trim();
                if (k == boxes.size()) sel[0] = "Done";
                else if (k > 0 || cur.startsWith("done") || cur.startsWith("pending")) sel[0] = "Pending";
                paint.run();
            });
        }
        for (int i = 0; i < PRESETS.length; i++) {
            final String p = PRESETS[i];
            btns.get(i).setOnClickListener(v -> {
                sel[0] = p;
                busy[0] = true;
                if (p.equals("Done")) { for (CheckBox c : boxes) c.setChecked(true); }
                else {
                    boolean allOn = !boxes.isEmpty();
                    for (CheckBox c : boxes) if (!c.isChecked()) allOn = false;
                    if (allOn) for (CheckBox c : boxes) c.setChecked(false);
                }
                busy[0] = false;
                paint.run();
            });
        }
        paint.run();

        box.addView(section(R.drawable.st_home, 0xFF00E5FF, "Village / Address / Notes"));
        final EditText eVillage = field(box, R.drawable.st_pin, "Correct village name", r.village,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eAddr = field(box, R.drawable.st_home, "Full address", r.near,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final EditText eNotes = field(box, R.drawable.st_note, "Notes", r.notes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        eNotes.setSingleLine(false);
        eNotes.setMaxLines(4);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout foot = line();
        View cancel = action(R.drawable.st_close, "CANCEL", 16);
        cancel.setBackground(grad(0xFF5A6278, 0xFF2C3346, 16, 0xFF8890A8, 1));
        cancel.setOnClickListener(v -> dlg.dismiss());
        View ok = action(R.drawable.st_save, "SAVE", 16);
        ok.setBackground(grad(0xFF00E060, 0xFF00963C, 16, 0xFF6CFF9A, 1));
        ok.setOnClickListener(v -> {
            boolean i1 = false, s1 = false, o1 = false;
            for (int i = 0; i < devs.size(); i++) {
                boolean on = boxes.get(i).isChecked();
                if (devs.get(i)[0].equals("IDU")) i1 = on; else if (devs.get(i)[0].equals("STB")) s1 = on; else o1 = on;
            }
            int n = devs.size(), k = (i1 ? 1 : 0) + (s1 ? 1 : 0) + (o1 ? 1 : 0);
            String st = sel[0].trim();
            if (n > 0) {
                if (k == n) st = "Done";
                else if (st.toLowerCase(Locale.ROOT).startsWith("done")) st = "Pending";
            }
            save(r, st, i1, s1, o1, devs, eVillage.getText().toString().trim(),
                    eAddr.getText().toString().trim(), eNotes.getText().toString().trim());
            dlg.dismiss();
        });
        foot.addView(cancel, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, dp(52), 1f);
        op.leftMargin = dp(14);
        foot.addView(ok, op);
        root.addView(foot, Ui.lp(this, -1, -2, 0, 12, 0, 0));

        dlg.setContentView(root);
        dlg.show();
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.95f), -2);
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    // ---------- Dialog helpers ----------
    private int dp(float v) { return Ui.dp(this, v); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout line() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private GradientDrawable grad(int top, int bottom, int radius, int stroke, int width) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(width), stroke);
        return g;
    }

    private android.widget.ImageView icon(int res, int color) {
        android.widget.ImageView v = new android.widget.ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(color);
        return v;
    }

    private View badge(int res, int bg, int size, int inner) {
        android.widget.ImageView v = icon(res, Color.WHITE);
        v.setBackground(Ui.round(this, bg, size / 2f));
        int pad = dp((size - inner) / 2f);
        v.setPadding(pad, pad, pad, pad);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return v;
    }

    private View divider(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        return v;
    }

    private View section(int res, int color, String title) {
        LinearLayout l = line();
        l.setPadding(0, dp(12), 0, dp(10));
        l.addView(icon(res, color), new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView t = Ui.text(this, title, 16, Color.WHITE, true);
        t.setPadding(dp(12), 0, 0, 0);
        l.addView(t);
        return l;
    }

    private View action(int res, String label, int sp) {
        LinearLayout l = line();
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(6), 0, dp(6), 0);
        l.addView(icon(res, Color.WHITE), new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView t = Ui.text(this, label, label.length() > 10 ? 14 : sp, Color.WHITE, true);
        t.setPadding(dp(8), 0, 0, 0);
        l.addView(t);
        l.setClickable(true);
        return l;
    }

    private EditText field(LinearLayout box, int res, String hint, String value, int type) {
        LinearLayout l = line();
        l.setBackground(grad(0xFF111F45, 0xFF111F45, 18, 0xFF4A66A8, 1));
        l.setPadding(dp(14), 0, dp(8), 0);
        l.addView(icon(res, Color.WHITE), new LinearLayout.LayoutParams(dp(22), dp(22)));
        EditText e = Ui.input(this, type);
        e.setBackground(null);
        e.setHint(hint);
        e.setHintTextColor(0xFF93A3CC);
        e.setText(value);
        l.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(l, Ui.lp(this, -1, -2, 0, 0, 0, 8));
        return e;
    }

    private int colorOf(String p) {
        switch (p) {
            case "Done": return 0xFF1E9E5A;
            case "Pending": return 0xFF3B82F6;     // Blue
            case "Yes": return 0xFFE08A00;
            case "Call Not Picked": return 0xFFB89A00;
            default: return 0xFFC23A3A;
        }
    }

    private void save(final Row r, final String status, boolean i1, boolean s1, boolean o1, List<String[]> devs,
                      String village, String near, String notes) {
        String name = getSharedPreferences("eng_profile", Context.MODE_PRIVATE).getString("name", "");
        Map<String, Object> m = new HashMap<>();
        m.put("status", status);
        m.put("idu", i1);
        m.put("stb", s1);
        m.put("odu", o1);
        m.put("village", village);
        m.put("near", near);
        m.put("notes", notes);
        m.put("by", name);
        m.put("byUid", Cloud.uid());
        m.put("cname", r.name);
        m.put("ts", FieldValue.serverTimestamp());
        Cloud.col("status").document(r.uid).set(m)
                .addOnSuccessListener(x -> Toast.makeText(this, "Status updated", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
        Done.set(this, r.uid, status.toLowerCase(Locale.ROOT).startsWith("done"));
        over.put(r.uid, new String[]{status, i1 ? "1" : "0", s1 ? "1" : "0", o1 ? "1" : "0", village, near, notes});
        r.status = status;
        r.dIdu = i1; r.dStb = s1; r.dOdu = o1;
        r.village = village; r.near = near; r.notes = notes;
        if (status.toLowerCase(Locale.ROOT).startsWith("done")) {
            DevStore ds = new DevStore(this);
            for (String[] d : devs) if (!d[1].isEmpty()) ds.removeAnywhere(d[1]);
            DevSync.push(this);
        }
        filter();
    }
}
