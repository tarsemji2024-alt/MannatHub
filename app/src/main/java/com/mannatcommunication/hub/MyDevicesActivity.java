package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;


import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** इंजीनियर की अपनी All Devices: तीन सूचियाँ, स्कैन / टाइप करके जोड़ना, दबाकर रखकर चुनना, 🗑 से मिटाना और Excel शेयर करना */
public class MyDevicesActivity extends Activity {

    private DevStore store;
    private String cur = "IDU";
    private final TextView[] tabs = new TextView[3];
    private EditText search;
    private TextView info, selCount;
    private LinearLayout selBar;
    private final List<String[]> rows = new ArrayList<>();       // {क्रम संख्या, सीरियल, प्रकार}
    private final Set<String> selected = new LinkedHashSet<>();
    private BaseAdapter adapter;
    private float swipeStartY = -1f;
    private long lastSwipeTime = 0L, lastTapAt = 0L;
    private int swipeCount = 0;
    private String lastTapRsn = "";
    private TextView addBtn;
    private final Handler scanHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new DevStore(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 34), Ui.dp(this, 14), Ui.dp(this, 8));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "←", 26, 0xFFFFFFFF, true);
        back.setPadding(0, 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> onBackPressed());
        head.addView(back);
        head.addView(Ui.text(this, "My Devices", 22, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1f));

        TextView shareBtn = Ui.text(this, "📊 Share", 14, 0xFFFFFFFF, true);
        shareBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        shareBtn.setBackground(Ui.gradCard(this, new int[]{0xFF16A34A, 0xFF15803D}, 12));
        shareBtn.setOnClickListener(v -> shareDevicesExcel());
        head.addView(shareBtn);
        root.addView(head);

        info = Ui.text(this, "", 13, Ui.MUTED, false);
        root.addView(info, Ui.lp(this, -2, -2, 0, 2, 0, 8));

        // चुनने की पट्टी
        selBar = new LinearLayout(this);
        selBar.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable selBg = new android.graphics.drawable.GradientDrawable();
        selBg.setColor(0xFF000000);
        selBg.setCornerRadius(Ui.dp(this, 14));
        selBg.setStroke(Ui.dp(this, 2), 0xFFEF4444);
        selBar.setBackground(selBg);
        selBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        selBar.setVisibility(View.GONE);
        TextView cancel = Ui.text(this, "✕", 22, 0xFFB9BCD0, false);
        cancel.setOnClickListener(v -> clearSelection());
        selBar.addView(cancel);
        selCount = Ui.text(this, "", 17, 0xFFFFFFFF, true);
        selCount.setPadding(Ui.dp(this, 10), 0, 0, 0);
        selBar.addView(selCount, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView del = Ui.text(this, "🗑  Delete", 15, 0xFFFFFFFF, true);
        del.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        del.setBackground(Ui.gradCard(this, new int[]{0xFFEF4444, 0xFF991B1B}, 14));
        del.setOnClickListener(v -> confirmDelete());
        selBar.addView(del);
        root.addView(selBar);

        LinearLayout tabRow = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final String t = DevStore.TYPES[i];
            TextView tab = Ui.text(this, t, 15, 0xFFFFFFFF, true);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
            tab.setOnClickListener(v -> { cur = t; clearSelection(); refresh(); });
            tabs[i] = tab;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            p.rightMargin = Ui.dp(this, 6);
            tabRow.addView(tab, p);
        }
        root.addView(tabRow);

        // सर्च / जोड़ने वाला बार: 1 टैप = टाइप करना शुरू, 2 टैप (डबल-टैप) = स्कैनर शुरू
        search = Ui.input(this, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        search.setHint("सीरियल टाइप करें या 2 बार टैप करके स्कैन करें");
        search.setHintTextColor(Ui.MUTED);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { scan(); return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { focusSearch(); return true; }
            @Override public void onLongPress(MotionEvent e) { paste(); }
            @Override public boolean onDown(MotionEvent e) { return true; }
        });
        search.setOnTouchListener((v, ev) -> { gd.onTouchEvent(ev); return true; });
        search.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { hideKeyboard(); return true; }   // टाइप करने से सेव नहीं होता, सिर्फ़ खोज
            return false;
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            public void onTextChanged(CharSequence c, int a, int b, int d) { }
            public void afterTextChanged(android.text.Editable e) { refresh(); }
        });
        root.addView(search, Ui.lp(this, -1, -2, 0, 10, 0, 6));

        addBtn = Ui.button(this, "", 0xFF16A34A);
        addBtn.setVisibility(View.GONE);
        addBtn.setOnClickListener(v -> addSerial(search.getText().toString()));
        root.addView(addBtn, Ui.lp(this, -1, -2, 0, 0, 0, 8));

        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setClipToPadding(false);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup p) {
                String[] r = rows.get(i);
                boolean on = selected.contains(r[1]);
                LinearLayout row = new LinearLayout(MyDevicesActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(MyDevicesActivity.this, 14), Ui.dp(MyDevicesActivity.this, 14), Ui.dp(MyDevicesActivity.this, 14), Ui.dp(MyDevicesActivity.this, 14));
                int[] pal = on ? new int[]{0xFFDC2626, 0xFF7F1D1D} : Ui.PALETTE[i % Ui.PALETTE.length];
                row.setBackground(Ui.gradCard(MyDevicesActivity.this, pal, 16));      // हर लाइन का अलग रंग
                TextView n = Ui.text(MyDevicesActivity.this, on ? "✔" : r[0], 17, Color.WHITE, true);
                n.setMinWidth(Ui.dp(MyDevicesActivity.this, 40));
                row.addView(n);
                LinearLayout col = new LinearLayout(MyDevicesActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                String typeTag = Kind.displayLabel(r[2]);
                col.addView(Ui.text(MyDevicesActivity.this, typeTag + "  " + r[1], 17, Color.WHITE, true));
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout wrap = new LinearLayout(MyDevicesActivity.this);
                wrap.setPadding(0, 0, 0, Ui.dp(MyDevicesActivity.this, 8));
                wrap.addView(row, new LinearLayout.LayoutParams(-1, -2));
                return wrap;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, i, id) -> {
            String rsn = rows.get(i)[1];
            if (!selected.isEmpty()) { toggle(rsn); return; }
            long now = SystemClock.uptimeMillis();
            if (rsn.equals(lastTapRsn) && now - lastTapAt < 450) { copy(rsn); lastTapAt = 0; }   // डबल टैप = कॉपी
            else { lastTapRsn = rsn; lastTapAt = now; }
        });
        lv.setOnItemLongClickListener((p, v, i, id) -> { toggle(rows.get(i)[1]); return true; });
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        refresh();
    }

    private void shareDevicesExcel() {
        List<String> idu = compactList(store.list("IDU"));
        List<String> stb = compactList(store.list("STB"));
        List<String> odu = compactList(store.list("ODU"));

        int max = Math.max(idu.size(), Math.max(stb.size(), odu.size()));
        if (max == 0) {
            Toast.makeText(this, "शेयर करने के लिए कोई डिवाइस नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            File exportDir = new File(getCacheDir(), "exports");
            if (!exportDir.exists() && !exportDir.mkdirs()) {
                Toast.makeText(this, "फ़ोल्डर नहीं बन सका", Toast.LENGTH_SHORT).show();
                return;
            }

            File csvFile = new File(exportDir, "my_devices_idu_stb_odu.csv");
            StringBuilder sb = new StringBuilder();
            sb.append('\uFEFF'); // Excel में हिंदी/यूनिकोड के लिए UTF-8 BOM
            sb.append("Sr,IDU,STB,ODU\n");

            for (int i = 0; i < max; i++) {
                String vId = i < idu.size() ? idu.get(i) : "";
                String vStb = i < stb.size() ? stb.get(i) : "";
                String vOdu = i < odu.size() ? odu.get(i) : "";
                sb.append(i + 1).append(',')
                  .append(csvEscape(vId)).append(',')
                  .append(csvEscape(vStb)).append(',')
                  .append(csvEscape(vOdu)).append('\n');
            }

            try (FileOutputStream fos = new FileOutputStream(csvFile);
                 OutputStreamWriter osw = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
                osw.write(sb.toString());
            }

            Uri uri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    csvFile
            );

            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, "My Devices (IDU, STB, ODU)");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share Excel"));
        } catch (Exception e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static List<String> compactList(List<String> src) {
        List<String> out = new ArrayList<>();
        if (src == null) return out;
        for (String s : src) {
            if (s != null && !s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }

    private static String csvEscape(String value) {
        if (value == null) return "";
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private void refresh() {
        store = new DevStore(this);                       // स्कैनर से जुड़े नए डिवाइस भी दिखें
        rows.clear();
        String q = DevStore.clean(search.getText().toString());
        for (String t : DevStore.TYPES) {
            if (q.isEmpty() && !t.equals(cur)) continue;  // खोजते समय तीनों सूचियाँ
            List<String> l = store.list(t);
            for (int i = 0; i < l.size(); i++)
                if (!l.get(i).isEmpty() && l.get(i).contains(q)) rows.add(new String[]{String.valueOf(i + 1), l.get(i), t});
        }
        for (int i = 0; i < 3; i++) {
            String t = DevStore.TYPES[i];
            tabs[i].setText(Kind.displayLabel(t) + " (" + store.count(t) + ")");
            tabs[i].setBackground(Ui.round(this, t.equals(cur) ? 0xFF3D4DB7 : 0xFF242636, 14));
        }
        info.setText(store.total() + " devices");
        boolean missing = !q.isEmpty() && rows.isEmpty();
        addBtn.setText("नहीं मिला  •  ➕ सेव करें: " + q);
        addBtn.setVisibility(missing ? View.VISIBLE : View.GONE);
        selected.retainAll(namesOf(rows));
        showSelection();
        adapter.notifyDataSetChanged();
    }

    private void copy(String text) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("RSN", text));
        Toast.makeText(this, "कॉपी हो गया: " + text, Toast.LENGTH_SHORT).show();
    }

    private void paste() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        android.content.ClipData c = cm.getPrimaryClip();
        if (c == null || c.getItemCount() == 0) { Toast.makeText(this, "पेस्ट करने को कुछ नहीं है", Toast.LENGTH_SHORT).show(); return; }
        search.setText(c.getItemAt(0).coerceToText(this).toString().trim());
        search.setSelection(search.length());
        focusSearch();
    }

    private Set<String> namesOf(List<String[]> r) {
        Set<String> s = new LinkedHashSet<>();
        for (String[] x : r) s.add(x[1]);
        return s;
    }

    private void toggle(String rsn) {
        if (!selected.remove(rsn)) selected.add(rsn);
        showSelection();
        adapter.notifyDataSetChanged();
    }

    private void clearSelection() {
        selected.clear();
        showSelection();
        adapter.notifyDataSetChanged();
    }

    private void showSelection() {
        selBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        selCount.setText(selected.size() + " selected");
    }

    private void confirmDelete() {
        if (selected.isEmpty()) return;
        final List<String> picked = new ArrayList<>(selected);
        new AlertDialog.Builder(this)
                .setTitle(picked.size() + " devices मिटाएँ?")
                .setMessage("इनकी क्रम संख्या ख़ाली रहेगी, बाक़ी की संख्या वही रहेगी।")
                .setPositiveButton("Delete", (d, w) -> {
                    for (String r : picked) store.removeAnywhere(r);
                    selected.clear();
                    DevSync.push(this);
                    refresh();
                })
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    public void onBackPressed() {
        if (!selected.isEmpty()) clearSelection(); else super.onBackPressed();
    }

    private void focusSearch() {
        search.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    // ---------- जोड़ना ----------
    private void addSerial(String raw) {
        String extracted = Kind.extractRsn(raw);
        final String rsn = extracted.isEmpty() ? DevStore.clean(raw) : extracted;
        if (rsn.isEmpty()) return;
        String kind = Kind.detectLearned(this, rsn);
        if (kind.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(rsn + " कौन-सा डिवाइस है?")
                    .setItems(DevStore.TYPES, (d, w) -> { Kind.learnType(this, raw, DevStore.TYPES[w]); doAdd(DevStore.TYPES[w], rsn); })
                    .show();
            return;
        }
        doAdd(kind, rsn);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        DevSync.pullAdminChanges(this, this::refresh);      // मालिक ने जमा हो चुके डिवाइस हटाए हों तो यहाँ भी हट जाएँ
    }

    private void doAdd(String type, String rsn) {
        store = new DevStore(this);
        int pos = store.add(type, rsn);
        if (pos < 0) { Toast.makeText(this, rsn + " पहले से लिस्ट में है", Toast.LENGTH_LONG).show(); return; }
        cur = type;
        DevSync.push(this);
        String[] hit = findCustomerInRedData(rsn);        // वर्क ऑर्डर हो तब भी सेव रहता है
        if (hit != null) {
            saveScanToRedData(hit[0], type, rsn, pos);
            new AlertDialog.Builder(this).setTitle("⚠ वर्क ऑर्डर आ चुका है")
                    .setMessage(hit[1] + "\n" + Kind.label(rsn, type) + " #" + pos).setPositiveButton("ठीक है", null).show();
        }
        search.setText("");
        hideKeyboard();
        Toast.makeText(this, Kind.displayLabel(type) + " #" + pos + " सेव हुआ", Toast.LENGTH_SHORT).show();
    }

    /** {Red Data का uid, नाम, गाँव} या न मिले तो null */
    private String[] findCustomerInRedData(String rsn) {
        String target = DevStore.clean(rsn);
        if (target.isEmpty()) return null;
        for (String[] pair : RedSync.get(this).snapshot()) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(pair[1]);
                if (hasSerial(o.optString("rsn", ""), target) || hasSerial(o.optString("stb", ""), target) || hasSerial(o.optString("odu", ""), target)) {
                    return new String[]{pair[0], o.optString("name", ""), o.optString("village", "")};
                }
            } catch (Exception ignored) { }
        }
        return null;
    }

    private static boolean hasSerial(String field, String target) {
        if (field == null || field.trim().isEmpty()) return false;
        for (String part : field.trim().split("[\\s,;]+")) if (DevStore.clean(part).equals(target)) return true;
        return false;
    }

    /** device_scans: सिर्फ़ जुड़ता है (Firestore नियम से इंजीनियर इसे बदल या मिटा नहीं सकता), मालिक के पैनल में सबूत रहता है */
    private void saveScanToRedData(String redUid, String type, String rsn, int scanCount) {
        String engName = getSharedPreferences("eng_profile", MODE_PRIVATE).getString("name", "");
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("cuid", redUid);
        m.put("matchedRsn", DevStore.clean(rsn));
        m.put("kind", type);                 // IDU / STB / ODU
        m.put("scanCount", scanCount);
        m.put("by", engName);
        m.put("byUid", Cloud.uid());
        m.put("ts", com.google.firebase.firestore.FieldValue.serverTimestamp());
        Cloud.col("device_scans").add(m);
    }

    private void scan() {
        hideKeyboard();
        startActivity(new Intent(this, ScanActivity.class).putExtra(ScanActivity.EXTRA_SAVE, true));
    }

    // ---- My Devices स्क्रीन पर 2 बार नीचे स्वाइप = ऑटो-नेक्स्ट स्कैनर ----
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int minPull = Ui.dp(this, 100);
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeStartY = ev.getY();
        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP && swipeStartY >= 0f) {
            float dy = ev.getY() - swipeStartY;
            swipeStartY = -1f;
            if (dy > minPull) {
                long now = SystemClock.uptimeMillis();
                if (now - lastSwipeTime > 1400L) {
                    swipeCount = 0;
                }
                lastSwipeTime = now;
                swipeCount++;
                if (swipeCount >= 2) {
                    swipeCount = 0;
                    scanHandler.removeCallbacksAndMessages(null);
                    scan();
                } else {
                    scanHandler.removeCallbacksAndMessages(null);
                    scanHandler.postDelayed(() -> swipeCount = 0, 1400L);
                    Toast.makeText(this, "स्कैनर चलाने के लिए एक बार और नीचे स्वाइप करें", Toast.LENGTH_SHORT).show();
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        scanHandler.removeCallbacksAndMessages(null);
    }
}
