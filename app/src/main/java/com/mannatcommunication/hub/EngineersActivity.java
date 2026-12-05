package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import kotlin.Pair;

/**
 * Engineers:
 * - Modern Recent Status Updates (rounded colorful button-like cards, tap for full message)
 * - Village -> Engineers (with Square Profile Card: Photo, Name, Village, Mobile, Email, Card No.)
 * - Devices (IDU / STB / C6-ODU) with Double-Swipe Down to share Excel (.xlsx)
 * - Call Report tab showing who the engineer called, date, call count, and duration in seconds
 */
public class EngineersActivity extends Activity {

    private static final class Eng {
        String uid = "", name = "", fatherName = "", village = "", address = "", mobile = "", email = "", cardNo = "", issueDate = "", photoB64 = "";
        boolean approved;
        boolean reapprovalRequested;
        long updatedAt;

        /** पूरी प्रोफ़ाइल: फ़ोटो, नाम, पिता का नाम, मोबाइल, गाँव, ईमेल */
        String missing() {
            StringBuilder m = new StringBuilder();
            if (photoB64.isEmpty()) m.append("फ़ोटो, ");
            if (name.trim().length() < 2) m.append("नाम, ");
            if (fatherName.trim().length() < 2) m.append("पिता का नाम, ");
            if (mobile.replaceAll("[^0-9]", "").length() < 10) m.append("मोबाइल, ");
            if (village.trim().length() < 2) m.append("गाँव, ");
            if (email.trim().isEmpty()) m.append("ईमेल, ");
            return m.length() == 0 ? "" : m.substring(0, m.length() - 2);
        }
    }

    private static final class CallEntry {
        String cname = "", mobile = "", date = "";
        int count = 0;
        long seconds = 0;
        long updatedAt = 0;
    }

    private final List<Eng> engs = new ArrayList<>();
    private int level = 0;                         // 0 village, 1 engineer, 2 engineer 3-card hub, 3 matched WO, 4 all devices
    private String village = "";
    private Eng current;
    private String tab = "IDU";                    // IDU, STB, ODU, CALLS
    private final Map<String, List<String>> devs = new LinkedHashMap<>();
    private final java.util.Set<String> sel = new java.util.LinkedHashSet<>();     // चुने हुए डिवाइस: "IDU#3"
    private final List<CallEntry> callLogs = new ArrayList<>();
    private boolean loading = false, devLoading = false;
    private String error = "";
    private ScrollView mainScroll;
    private LinearLayout content;
    private TextView title;
    private DoubleSwipe doubleSwipe;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable round(int fill, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        return g;
    }

    private GradientDrawable card(int accent) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF26304D, 0xFF1A2238});
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), accent);
        return g;
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        return v;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F1020);
        root.setPadding(dp(14), dp(34), dp(14), dp(8));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 26, Color.WHITE, true);
        back.setPadding(0, 0, dp(14), 0);
        back.setOnClickListener(v -> onBackPressed());
        head.addView(back);
        title = text("Engineers", 22, Color.WHITE, true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(head);

        mainScroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(10), 0, dp(20));
        mainScroll.addView(content);
        root.addView(mainScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        doubleSwipe = new DoubleSwipe(() -> {
            if (level == 4 && current != null) shareEngineerExcel();
        });

        if (SyncManager.get(this).engineersReady()) loadEngineers();
        render();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (doubleSwipe != null && level == 4 && mainScroll != null) {
            boolean atTop = !mainScroll.canScrollVertically(-1);
            doubleSwipe.onTouch(ev, true, atTop, dp(65));
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onBackPressed() {
        if (level == 3 || level == 4) { level = 2; render(); } else if (level > 0) { level--; render(); } else super.onBackPressed();
    }

    // ---------- Load Data ----------
    private com.google.firebase.firestore.ListenerRegistration engReg;

    /** इंजीनियर की सूची लाइव: फ़ोटो, नाम, मोबाइल या अप्रूवल का कोई भी बदलाव तुरंत यहाँ दिखता है */
    private void loadEngineers() {
        if (engReg != null) return;                // पहले से लाइव है, अपने-आप अपडेट होता रहेगा
        loading = true;
        error = "";
        engReg = SyncManager.get(this).workspaceCol("engineers").addSnapshotListener((snap, err) -> {
            if (err != null) {
                loading = false;
                error = err.getMessage() == null ? "error" : err.getMessage();
                if (engReg != null) { engReg.remove(); engReg = null; }
                render();
                return;
            }
            if (snap == null) return;
            engs.clear();
            for (QueryDocumentSnapshot d : snap) {
                Eng e = new Eng();
                e.uid = d.getId();
                e.name = nz(d.getString("name"));
                e.fatherName = nz(d.getString("fatherName"));
                e.village = nz(d.getString("village"));
                e.address = nz(d.getString("address"));
                e.mobile = nz(d.getString("mobile"));
                e.email = nz(d.getString("email"));
                e.cardNo = nz(d.getString("cardNumber"));
                e.issueDate = nz(d.getString("issueDate"));
                e.photoB64 = nz(d.getString("photoB64"));
                e.approved = Boolean.TRUE.equals(d.getBoolean("approved"));
                e.reapprovalRequested = Boolean.TRUE.equals(d.getBoolean("reapprovalRequested"));
                Object up = d.get("updatedAt");
                if (up instanceof com.google.firebase.Timestamp) e.updatedAt = ((com.google.firebase.Timestamp) up).toDate().getTime();
                else if (up instanceof Number) e.updatedAt = ((Number) up).longValue();
                engs.add(e);
            }
            loading = false;
            render();
        });
    }

    @Override
    protected void onDestroy() {
        if (engReg != null) { engReg.remove(); engReg = null; }
        super.onDestroy();
    }

    private void loadDevices(final Eng e) {
        devs.clear();
        callLogs.clear();
        devLoading = true;
        error = "";
        SyncManager.get(this).workspaceCol("edev").document(e.uid).collection("lists").get().addOnSuccessListener(snap -> {
            for (DocumentSnapshot d : snap.getDocuments()) {
                try {
                    JSONArray a = new JSONArray(d.getString("d") == null ? "[]" : d.getString("d"));
                    List<String> l = new ArrayList<>();
                    for (int i = 0; i < a.length(); i++) l.add(a.optString(i, ""));
                    devs.put(d.getId(), l);
                } catch (Exception ignored) { }
            }
            devLoading = false;
            render();
        }).addOnFailureListener(x -> {
            devLoading = false;
            error = x.getMessage() == null ? "error" : x.getMessage();
            render();
        });

        // Also load engineer's Call Receipts from Firestore
        SyncManager.get(this).workspaceCol("ecalls").document(e.uid).collection("logs").get().addOnSuccessListener(snap -> {
            callLogs.clear();
            for (DocumentSnapshot d : snap.getDocuments()) {
                CallEntry ce = new CallEntry();
                ce.cname = nz(d.getString("cname"));
                ce.mobile = nz(d.getString("mobile"));
                ce.date = nz(d.getString("lastDate"));
                Long cnt = d.getLong("count");
                Long sec = d.getLong("totalSeconds");
                Long upd = d.getLong("updatedAt");
                ce.count = cnt == null ? 0 : cnt.intValue();
                ce.seconds = sec == null ? 0 : sec;
                ce.updatedAt = upd == null ? 0 : upd;
                callLogs.add(ce);
            }
            Collections.sort(callLogs, (a, b2) -> Long.compare(b2.updatedAt, a.updatedAt));
            if (level == 2) render();
        });
    }

    private static String nz(String s) { return s == null ? "" : s; }

    // ---------- Double-Swipe Excel Share ----------
    private void shareEngineerExcel() {
        int total = 0;
        for (String t : new String[]{"IDU", "STB", "ODU"}) {
            List<String> l = devs.get(t);
            if (l != null) for (String s : l) if (!s.isEmpty()) total++;
        }
        if (total == 0) {
            Toast.makeText(this, "No devices to share", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            List<Pair<String, List<String>>> sheets = new ArrayList<>();
            for (String t : new String[]{"IDU", "STB", "ODU"}) {
                List<String> l = devs.get(t);
                sheets.add(new Pair<>(t.equals("ODU") ? "C6_ODU" : t, l == null ? new ArrayList<>() : l));
            }
            String safeName = (current != null && !current.name.isEmpty() ? current.name : "Engineer")
                    .replaceAll("[^a-zA-Z0-9_\\-]", "_");
            String date = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date());
            File dir = new File(getCacheDir(), "shared");
            dir.mkdirs();
            File f = new File(dir, safeName + "_Devices_" + date + ".xlsx");
            try (FileOutputStream out = new FileOutputStream(f)) {
                ExcelExporter.INSTANCE.write(out, sheets);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share " + current.name + " Devices Excel"));
        } catch (Exception e) {
            Toast.makeText(this, "Excel share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Screens ----------
    private void render() {
        content.removeAllViews();
        if (!SyncManager.get(this).engineersReady()) {
            note("Please login via Profile double-tap to connect Sync and Workspace ID.");
            return;
        }
        if (!error.isEmpty()) note("⚠ " + error);
        if (level == 0) renderVillages();
        else if (level == 1) renderEngineers();
        else if (level == 2) renderEngineerHub();
        else if (level == 3) renderMatchedWo();
        else renderDevices();
    }

    private void note(String m) {
        TextView t = text(m, 14, 0xFFFFB74D, false);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setBackground(round(0xFF3A2A10, 14));
        content.addView(t, lp(-1, -2, 0, 0, 0, 10));
    }

    private void renderVillages() {
        title.setText("Engineers");
        final SyncManager sm = SyncManager.get(this);
        int fresh = sm.engNew();
        JSONArray log = sm.engLog();

        // Modern colorful Recent Status Updates button
        LinearLayout updBtn = new LinearLayout(this);
        updBtn.setGravity(Gravity.CENTER_VERTICAL);
        updBtn.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable ubg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                fresh > 0 ? new int[]{0xFF15382B, 0xFF1A4A3A} : new int[]{0xFF23274A, 0xFF2E2A5C});
        ubg.setCornerRadius(dp(18));
        ubg.setStroke(dp(2), fresh > 0 ? 0xFF2ECC71 : 0xFF7B6CFF);
        updBtn.setBackground(ubg);
        updBtn.addView(text("🔔", 22, Color.WHITE, false), lp(-2, -2, 0, 0, 12, 0));
        LinearLayout uCol = new LinearLayout(this);
        uCol.setOrientation(LinearLayout.VERTICAL);
        uCol.addView(text("Recent Status Updates", 16, Color.WHITE, true));
        uCol.addView(text(log.length() + " updates" + (fresh > 0 ? "   " + fresh + " new" : "   Tap to view"),
                12, fresh > 0 ? 0xFF4ADE80 : 0xFFB4B6CC, false));
        updBtn.addView(uCol, new LinearLayout.LayoutParams(0, -2, 1f));
        updBtn.addView(text("›", 24, fresh > 0 ? 0xFF2ECC71 : 0xFF8B7CFF, true));
        updBtn.setOnClickListener(v -> showLog());
        content.addView(updBtn, lp(-1, -2, 0, 0, 0, 12));

        // Pending approvals
        for (final Eng e : engs) {
            if (e.approved) continue;
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(16), dp(12), dp(16), dp(12));
            box.setBackground(card(0xFFFFB020));
            box.addView(text("⏳ " + e.name, 18, Color.WHITE, true));
            box.addView(text(e.village + (e.mobile.isEmpty() ? "" : "   " + e.mobile) + "   Waiting approval", 13, 0xFFFFB74D, false));
            final String lack = e.missing();
            if (!lack.isEmpty()) {
                TextView inc = text("⚠ प्रोफ़ाइल अधूरी: " + lack, 12, 0xFFFF8A8A, true);
                box.addView(inc, lp(-2, -2, 0, 6, 0, 0));
            }
            if (e.reapprovalRequested) {
                TextView reqBadge = text("🔔 Request approval again", 12, Color.WHITE, true);
                reqBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
                reqBadge.setBackground(round(0xFFE65100, 10));
                box.addView(reqBadge, lp(-2, -2, 0, 6, 0, 0));
            }
            LinearLayout acts = new LinearLayout(this);
            TextView ok = text("✔ Approve", 15, Color.WHITE, true);
            ok.setGravity(Gravity.CENTER);
            ok.setPadding(0, dp(10), 0, dp(10));
            ok.setBackground(round(0xFF1E9E5A, 12));
            if (!lack.isEmpty()) {
                ok.setBackground(round(0xFF4A4D63, 12));           // अधूरी प्रोफ़ाइल: अप्रूव नहीं हो सकता
                ok.setOnClickListener(v -> Toast.makeText(this, "पहले इंजीनियर प्रोफ़ाइल पूरी करे: " + lack, Toast.LENGTH_LONG).show());
            } else {
                ok.setOnClickListener(v -> approve(e, true));
            }
            acts.addView(ok, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView no = text("✖ Reject", 15, Color.WHITE, true);
            no.setGravity(Gravity.CENTER);
            no.setPadding(0, dp(10), 0, dp(10));
            no.setBackground(round(0xFFC23A3A, 12));
            no.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Reject " + e.name + "?")
                    .setPositiveButton("Reject", (d, w) -> approve(e, false)).setNegativeButton("Cancel", null).show());
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
            np.leftMargin = dp(8);
            acts.addView(no, np);
            box.addView(acts, lp(-1, -2, 0, 10, 0, 0));
            content.addView(box, lp(-1, -2, 0, 0, 0, 10));
        }

        // Villages
        Map<String, Integer> villages = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Eng e : engs) if (e.approved) villages.merge(e.village.trim(), 1, Integer::sum);
        if (loading) content.addView(text("Loading...", 14, 0xFF9A9CB5, false));
        else if (villages.isEmpty()) content.addView(text("No approved engineers yet.", 14, 0xFF9A9CB5, false));
        for (final Map.Entry<String, Integer> v : villages.entrySet()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(14), dp(16), dp(14));
            row.setBackground(card(0xFF35426B));
            row.addView(text(v.getKey().isEmpty() ? "(No Village)" : v.getKey(), 18, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(text(v.getValue() + " engineer" + (v.getValue() > 1 ? "s" : ""), 15, 0xFF5B9BFF, true));
            row.setOnClickListener(x -> { village = v.getKey(); level = 1; render(); });
            content.addView(row, lp(-1, -2, 0, 0, 0, 8));
        }
    }

    private void renderEngineers() {
        title.setText(village.isEmpty() ? "Engineers" : village);
        for (final Eng e : engs) {
            if (!e.approved || !e.village.trim().equalsIgnoreCase(village)) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(14), dp(14), dp(14));
            row.setBackground(card(0xFF5B6BC0));

            // Bordered square rounded profile photo
            android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
            GradientDrawable ringBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF00D4FF, 0xFF7B6CFF, 0xFFEC4899});
            ringBg.setCornerRadius(dp(14));
            ring.setBackground(ringBg);
            ring.setPadding(dp(2), dp(2), dp(2), dp(2));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(round(0xFF2D3250, 12));
            iv.setClipToOutline(true);
            Bitmap bmp = decodePhoto(e.photoB64);
            if (bmp != null) iv.setImageBitmap(bmp);
            else iv.setImageBitmap(defaultEngAvatar(e.name));
            iv.setOnClickListener(v -> showEngineerProfileCard(e));
            ring.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
            row.addView(ring, lp(dp(60), dp(60), 0, 0, 12, 0));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView tvName = text(e.name, 18, Color.WHITE, true);
            tvName.setSingleLine(true);
            info.addView(tvName);
            String sub = (e.mobile.isEmpty() ? "No mobile" : "📱 " + e.mobile);
            if (!e.cardNo.isEmpty()) sub += "   ID: " + e.cardNo;
            info.addView(text(sub, 12, 0xFFB4B6CC, false), lp(-2, -2, 0, 3, 0, 0));
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView profBtn = text("Profile", 12, Color.WHITE, true);
            profBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
            profBtn.setBackground(round(0xFF3D4DB7, 10));
            profBtn.setOnClickListener(v -> showEngineerProfileCard(e));
            row.addView(profBtn, lp(-2, -2, 6, 0, 6, 0));

            row.addView(text("›", 24, 0xFF5B9BFF, true));
            row.setOnClickListener(x -> { current = e; tab = "IDU"; level = 2; loadDevices(e); render(); });
            content.addView(row, lp(-1, -2, 0, 0, 0, 10));
        }
    }

    private void showEngineerProfileCard(Eng e) {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setPadding(dp(22), dp(22), dp(22), dp(20));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1A1C34, 0xFF121326});
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(2), 0xFF7B6CFF);
        cardBox.setBackground(bg);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
        GradientDrawable ringBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF00D4FF, 0xFF6366F1, 0xFFEC4899});
        ringBg.setCornerRadius(dp(18));
        ring.setBackground(ringBg);
        ring.setPadding(dp(3), dp(3), dp(3), dp(3));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(round(0xFF2D3250, 15));
        iv.setClipToOutline(true);
        Bitmap bmp = decodePhoto(e.photoB64);
        if (bmp != null) iv.setImageBitmap(bmp);
        else iv.setImageBitmap(defaultEngAvatar(e.name));
        ring.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
        header.addView(ring, lp(dp(90), dp(90), 0, 0, 16, 0));

        LinearLayout headCol = new LinearLayout(this);
        headCol.setOrientation(LinearLayout.VERTICAL);
        headCol.addView(text(e.name.isEmpty() ? "Engineer" : e.name, 20, Color.WHITE, true));
        headCol.addView(text("Mannat Communication", 13, 0xFF8B7CFF, true), lp(-2, -2, 0, 3, 0, 0));
        headCol.addView(text(e.approved ? "✔ Approved Engineer" : "⏳ Pending Approval", 12,
                e.approved ? 0xFF2ECC71 : 0xFFFFB020, false), lp(-2, -2, 0, 4, 0, 0));
        header.addView(headCol, new LinearLayout.LayoutParams(0, -2, 1f));
        cardBox.addView(header, lp(-1, -2, 0, 0, 0, 16));

        addProfileField(cardBox, "Father's Name", e.fatherName);
        addProfileField(cardBox, "Village / Area", e.village);
        addProfileField(cardBox, "Mobile Number", e.mobile);
        addProfileField(cardBox, "Address", e.address);
        addProfileField(cardBox, "Card Number", e.cardNo.isEmpty() ? "Auto-generated on Approve" : e.cardNo);
        addProfileField(cardBox, "Email ID", e.email);
        if (e.updatedAt > 0) addProfileField(cardBox, "Last updated", new java.text.SimpleDateFormat("dd-MM-yyyy HH:mm", java.util.Locale.US).format(new java.util.Date(e.updatedAt)));

        // Copy Details + Download ID Card row
        LinearLayout idRow = new LinearLayout(this);
        idRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCopy = text("📋 Copy", 14, Color.WHITE, true);
        btnCopy.setGravity(Gravity.CENTER);
        btnCopy.setPadding(0, dp(11), 0, dp(11));
        btnCopy.setBackground(round(0xFF2E325A, 12));
        btnCopy.setOnClickListener(v -> {
            String infoTxt = "Name: " + e.name
                    + (e.fatherName.isEmpty() ? "" : "\nFather: " + e.fatherName)
                    + "\nVillage: " + e.village
                    + "\nMobile: " + e.mobile
                    + "\nCard No: " + e.cardNo
                    + "\nEmail: " + e.email;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Engineer Profile", infoTxt));
                Toast.makeText(this, "प्रोफ़ाइल जानकारी कॉपी हो गई", Toast.LENGTH_SHORT).show();
            }
        });
        idRow.addView(btnCopy, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView btnDlCard = text("🪪 Download Card", 14, Color.WHITE, true);
        btnDlCard.setGravity(Gravity.CENTER);
        btnDlCard.setPadding(0, dp(11), 0, dp(11));
        btnDlCard.setBackground(round(0xFF16A34A, 12));
        btnDlCard.setOnClickListener(v -> {
            try {
                String addr = e.address.isEmpty() ? e.village : e.address;
                String saved = HubIdCardGenerator.generateAndSave(
                        this, e.name, e.fatherName, e.mobile, e.cardNo, addr, e.issueDate, decodePhoto(e.photoB64));
                Toast.makeText(this, "✅ ID Card सेव हो गया:\n" + saved, Toast.LENGTH_LONG).show();
            } catch (Exception ex) {
                Toast.makeText(this, "ID Card डाउनलोड फेल: " + ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, -2, 1f);
        dlp.leftMargin = dp(8);
        idRow.addView(btnDlCard, dlp);
        cardBox.addView(idRow, lp(-1, -2, 0, 12, 0, 0));

        TextView btnOpen = text("View Devices & Call Report", 15, Color.WHITE, true);
        btnOpen.setGravity(Gravity.CENTER);
        btnOpen.setPadding(0, dp(13), 0, dp(13));
        btnOpen.setBackground(round(0xFF3D4DB7, 14));
        btnOpen.setOnClickListener(v -> {
            dlg.dismiss();
            current = e;
            tab = "IDU";
            level = 4;
            loadDevices(e);
            render();
        });
        cardBox.addView(btnOpen, lp(-1, -2, 0, 10, 0, 0));

        // Approve / Unapprove button (to remove an engineer who leaves the job)
        TextView btnToggle = text(e.approved ? "✖  Unapprove Engineer" : "✔  Approve Engineer", 15, Color.WHITE, true);
        btnToggle.setGravity(Gravity.CENTER);
        btnToggle.setPadding(0, dp(12), 0, dp(12));
        btnToggle.setBackground(round(e.approved ? 0xFFC23A3A : 0xFF1E9E5A, 14));
        btnToggle.setOnClickListener(v -> {
            if (e.approved) {
                new AlertDialog.Builder(this)
                        .setTitle("Unapprove " + e.name + "?")
                        .setMessage("इस इंजीनियर का एक्सेस बंद हो जाएगा और वह Red Data / My Devices नहीं खोल पाएगा।")
                        .setPositiveButton("Unapprove", (d2, w2) -> {
                            dlg.dismiss();
                            setApprovedStatus(e, false);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            } else {
                dlg.dismiss();
                approve(e, true);
            }
        });
        cardBox.addView(btnToggle, lp(-1, -2, 0, 10, 0, 0));

        dlg.setContentView(cardBox);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addProfileField(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setBackground(round(0xFF232542, 12));
        row.addView(text(label, 11, 0xFF9A9CB5, false));
        row.addView(text(value == null || value.trim().isEmpty() ? "-" : value.trim(), 15, Color.WHITE, true),
                lp(-2, -2, 0, 2, 0, 0));
        parent.addView(row, lp(-1, -2, 0, 0, 0, 8));
    }

    private Bitmap decodePhoto(String b64) {
        if (b64 == null || b64.isEmpty()) return null;
        try {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Level 2: Engineer 3-Card Hub (Profile Card | WO Matched | All Devices) ----------
    private void renderEngineerHub() {
        if (current == null) { level = 1; render(); return; }
        title.setText(current.name.isEmpty() ? "Engineer" : current.name);

        int totalDevs = 0;
        for (String t : new String[]{"IDU", "STB", "ODU"}) {
            List<String> l = devs.get(t);
            if (l != null) for (String s : l) if (!s.isEmpty()) totalDevs++;
        }
        List<String[]> matched = computeMatchedWo();

        // Card 1: Profile Card
        content.addView(hubOptionCard("🪪", "Profile Card",
                "View, Copy & Download ID Card Approve/Unapprove",
                0xFF7B6CFF, () -> showEngineerProfileCard(current)), lp(-1, -2, 0, 4, 0, 12));

        // Card 2: WO Matched Data
        String mSub = devLoading ? "Checking Red Data..."
                : (matched.size() + " matched in Red Data View & Share Excel");
        content.addView(hubOptionCard("✅", "WO Matched Data",
                mSub, 0xFFF59E0B, () -> { level = 3; render(); }), lp(-1, -2, 0, 0, 0, 12));

        // Card 3: All Devices
        String dSub = devLoading ? "Loading devices..."
                : (totalDevs + " stored devices (IDU/STB/C6-ODU) Share Excel");
        content.addView(hubOptionCard("📟", "All Devices",
                dSub, 0xFF2ECC71, () -> { tab = "IDU"; level = 4; render(); }), lp(-1, -2, 0, 0, 0, 12));
    }

    private View hubOptionCard(String emoji, String heading, String sub, int accent, Runnable onClick) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(18), dp(20), dp(18), dp(20));
        c.setBackground(card(accent));
        c.addView(text(emoji, 32, Color.WHITE, false), lp(-2, -2, 0, 0, 14, 0));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(heading, 19, Color.WHITE, true));
        col.addView(text(sub, 12, 0xFFC9CBE0, false), lp(-2, -2, 0, 4, 0, 0));
        c.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(text("›", 26, accent, true));
        c.setOnClickListener(v -> onClick.run());
        return c;
    }

    // ---------- Level 3: WO Matched Data + Share Excel ----------
    private List<String[]> computeMatchedWo() {
        List<String[]> out = new ArrayList<>();
        Map<String, String[]> engDevs = new LinkedHashMap<>(); // RSN -> {typeLabel, srNo}
        for (String t : new String[]{"IDU", "STB", "ODU"}) {
            List<String> l = devs.get(t);
            if (l == null) continue;
            for (int i = 0; i < l.size(); i++) {
                String r = UnifiedSearch.norm(l.get(i));
                if (!r.isEmpty()) engDevs.put(r, new String[]{t.equals("ODU") ? "C6/ODU" : t, String.valueOf(i + 1)});
            }
        }
        if (engDevs.isEmpty()) return out;
        try {
            JSONArray red = new JSONArray(getSharedPreferences(RedDataActivity.PREFS, MODE_PRIVATE).getString(RedDataActivity.KEY, "[]"));
            for (int i = 0; i < red.length(); i++) {
                JSONObject o = red.optJSONObject(i);
                if (o == null) continue;
                String[] cands = {UnifiedSearch.norm(o.optString("rsn")), UnifiedSearch.norm(o.optString("stb")), UnifiedSearch.norm(o.optString("odu"))};
                for (String sn : cands) {
                    if (sn.isEmpty() || !engDevs.containsKey(sn)) continue;
                    String[] info = engDevs.get(sn);
                    // {WO, Name, Village, Mobile, Status, Type, RSN, CountingNo}
                    out.add(new String[]{
                            o.optString("id", ""),
                            o.optString("name", ""),
                            o.optString("village", ""),
                            o.optString("mobile", ""),
                            o.optString("status", ""),
                            info[0],
                            sn,
                            info[1]
                    });
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    private void renderMatchedWo() {
        title.setText((current == null ? "" : current.name + " ") + "WO Matched");
        List<String[]> matched = computeMatchedWo();

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView cnt = text(matched.size() + " Matched Devices", 14, 0xFF4ADE80, true);
        topBar.addView(cnt, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView shareBtn = text("📗 Share Excel", 13, Color.WHITE, true);
        shareBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        shareBtn.setBackground(round(0xFF16A34A, 10));
        shareBtn.setOnClickListener(v -> shareMatchedWoExcel(matched));
        topBar.addView(shareBtn);
        content.addView(topBar, lp(-1, -2, 0, 0, 0, 12));

        if (devLoading) {
            content.addView(text("Loading...", 14, 0xFF9A9CB5, false));
            return;
        }
        if (matched.isEmpty()) {
            content.addView(text("इस इंजीनियर का कोई भी डिवाइस अभी Red Data के Work Order से मैच नहीं हुआ है।", 14, 0xFF9A9CB5, false));
            return;
        }
        // हर कस्टमर (WO) का एक ही कार्ड: उसमें IDU / STB / ODU सब डिवाइस साथ-साथ (इंजीनियर ऐप जैसा)
        Map<String, List<String[]>> grouped = new LinkedHashMap<>();
        for (String[] m : matched) {
            String gk = !m[0].isEmpty() ? "WO:" + m[0] : (m[1] + "|" + m[3]);
            List<String[]> g = grouped.computeIfAbsent(gk, k -> new ArrayList<>());
            boolean dup = false;
            for (String[] x : g) if (x[6].equals(m[6])) { dup = true; break; }
            if (!dup) g.add(m);
        }
        cnt.setText(grouped.size() + " Matched  •  " + matched.size() + " Devices");
        for (List<String[]> grp : grouped.values()) {
            final String[] m = grp.get(0);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(card(0xFFFF4DA6));       // गुलाबी किनारी: वर्क ऑर्डर पहले से आ चुका है

            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView wo = text("WO: " + (m[0].isEmpty() ? "-" : m[0]), 12, 0xFFFBBF24, true);
            wo.setPadding(dp(10), dp(3), dp(10), dp(3));
            wo.setBackground(round(0x33F59E0B, 12));
            top.addView(wo, new LinearLayout.LayoutParams(0, -2, 1f));
            boolean pending = m[4].isEmpty();           // Red Data में अभी स्टेटस नहीं = Pending
            TextView st = text(pending ? "Pending" : m[4], 11, Color.WHITE, true);
            st.setPadding(dp(8), dp(2), dp(8), dp(2));
            st.setBackground(round(pending ? 0xFFE08A00
                    : m[4].toLowerCase(Locale.ROOT).startsWith("done") ? 0xFF1E9E5A : 0xFF3B82F6, 10));
            top.addView(st);
            row.addView(top);

            row.addView(text("📦 ऑलरेडी वर्क ऑर्डर आ चुका है", 12, 0xFFFF8CC6, true), lp(-2, -2, 0, 6, 0, 0));
            row.addView(text(m[1].isEmpty() ? "Customer" : m[1], 18, Color.WHITE, true), lp(-2, -2, 0, 6, 0, 0));
            row.addView(text("📍 " + (m[2].isEmpty() ? "-" : m[2]) + "   •   📱 " + (m[3].isEmpty() ? "-" : m[3]),
                    13, 0xFFC9CBE0, false), lp(-2, -2, 0, 2, 0, 8));
            for (String[] dm : grp) {
                TextView devLine = text("✅ " + dm[5] + " #" + dm[7] + "  •  " + dm[6], 13, 0xFF4ADE80, true);
                devLine.setPadding(dp(10), dp(6), dp(10), dp(6));
                devLine.setBackground(round(0xFF15382B, 10));
                row.addView(devLine, lp(-1, -2, 0, 0, 0, 6));
            }

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            TextView openRed = text("📖 Open Red Data", 13, Color.WHITE, true);
            openRed.setGravity(Gravity.CENTER);
            openRed.setPadding(0, dp(8), 0, dp(8));
            openRed.setBackground(round(0xFF3D4DB7, 10));
            openRed.setOnClickListener(v -> startActivity(new Intent(this, RedDataActivity.class)));
            acts.addView(openRed, new LinearLayout.LayoutParams(0, -2, 1f));
            if (!m[3].trim().isEmpty()) {
                TextView callBtn = text("📞 Call", 13, Color.WHITE, true);
                callBtn.setGravity(Gravity.CENTER);
                callBtn.setPadding(0, dp(8), 0, dp(8));
                callBtn.setBackground(round(0xFF1F7A4C, 10));
                callBtn.setOnClickListener(v -> {
                    try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + m[3].trim()))); }
                    catch (Exception e) { Toast.makeText(this, "Dialer error", Toast.LENGTH_SHORT).show(); }
                });
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
                cp.leftMargin = dp(8);
                acts.addView(callBtn, cp);
            }
            row.addView(acts, lp(-1, -2, 0, 4, 0, 0));
            content.addView(row, lp(-1, -2, 0, 0, 0, 10));
        }
    }

    private void shareMatchedWoExcel(List<String[]> matched) {
        if (matched.isEmpty()) {
            Toast.makeText(this, "No matched data to share", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            List<String[]> rows = new ArrayList<>();
            for (String[] m : matched) {
                // Fit into DataFiles.writeXlsx 13-column format cleanly
                rows.add(new String[]{
                        m[1], m[0], m[3], m[2], m[4],
                        m[5].contains("ODU") ? m[6] : "",
                        m[5].equals("IDU") ? m[6] : "",
                        m[5].equals("STB") ? m[6] : "",
                        "#" + m[7], "", "", "", ""
                });
            }
            String safeName = (current != null && !current.name.isEmpty() ? current.name : "Engineer")
                    .replaceAll("[^a-zA-Z0-9_\\-]", "_");
            String date = new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(new Date());
            File dir = new File(getCacheDir(), "shared");
            dir.mkdirs();
            File f = new File(dir, safeName + "_WO_Matched_" + date + ".xlsx");
            try (FileOutputStream out = new FileOutputStream(f)) {
                DataFiles.writeXlsx(rows, out);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share " + current.name + " WO Matched Excel"));
        } catch (Exception e) {
            Toast.makeText(this, "Excel share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** चुने हुए डिवाइस हटाओ (जब पता चल जाए कि जमा हो चुके हैं): मुख्य ऐप में भी और इंजीनियर के ऐप में भी */
    private void confirmDeleteDevices() {
        final int n = sel.size();
        new AlertDialog.Builder(this)
                .setTitle("Delete " + n + " device" + (n > 1 ? "s" : "") + "?")
                .setMessage("ये डिवाइस " + (current == null ? "" : current.name + " की ") + "लिस्ट से हट जाएँगे, इंजीनियर के ऐप से भी। सिर्फ़ तब हटाइए जब डिवाइस जमा हो चुके हों।")
                .setPositiveButton("Delete", (d, w) -> deleteSelectedDevices())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteSelectedDevices() {
        if (current == null) return;
        java.util.Set<String> touched = new java.util.LinkedHashSet<>();
        for (String key : sel) {
            String[] kp = key.split("#");
            if (kp.length != 2) continue;
            List<String> l = devs.get(kp[0]);
            int idx;
            try { idx = Integer.parseInt(kp[1]); } catch (Exception e) { continue; }
            if (l == null || idx < 0 || idx >= l.size()) continue;
            l.set(idx, "");                                   // ख़ाली जगह: बाक़ी डिवाइस के नंबर वही रहते हैं
            touched.add(kp[0]);
        }
        for (String t : touched) {
            List<String> l = devs.get(t);
            while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) l.remove(l.size() - 1);
            JSONArray a = new JSONArray();
            for (String s : l) a.put(s);
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("d", a.toString());
            m.put("ts", com.google.firebase.firestore.FieldValue.serverTimestamp());
            m.put("adminTs", com.google.firebase.firestore.FieldValue.serverTimestamp());   // इंजीनियर का ऐप इसे देखकर अपनी सूची बदल लेगा
            SyncManager.get(this).workspaceCol("edev").document(current.uid).collection("lists").document(t)
                    .set(m, com.google.firebase.firestore.SetOptions.merge())
                    .addOnFailureListener(x -> Toast.makeText(this, "Delete failed: " + x.getMessage(), Toast.LENGTH_LONG).show());
        }
        Toast.makeText(this, sel.size() + " device हटाए", Toast.LENGTH_SHORT).show();
        sel.clear();
        render();
    }

    private void renderDevices() {
        title.setText(current == null ? "" : current.name);

        // Quick hint for Double-Swipe Excel share + Profile button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView shareBtn = text("📗 Share Excel", 13, Color.WHITE, true);
        shareBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        shareBtn.setBackground(round(0xFF16A34A, 10));
        shareBtn.setOnClickListener(v -> shareEngineerExcel());
        topBar.addView(shareBtn, lp(-2, -2, 0, 0, 8, 0));
        TextView hint = text("⬇⬇ या Double-swipe", 11, 0xFF60A5FA, false);
        topBar.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        if (current != null) {
            TextView pBtn = text("👤 Profile", 12, Color.WHITE, true);
            pBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
            pBtn.setBackground(round(0xFF2E325A, 10));
            pBtn.setOnClickListener(v -> showEngineerProfileCard(current));
            topBar.addView(pBtn);
        }
        content.addView(topBar, lp(-1, -2, 0, 0, 0, 10));

        // 4 Tabs: IDU, STB, C6/ODU, Calls
        String[] keys = {"IDU", "STB", "ODU", "CALLS"};
        LinearLayout tabs = new LinearLayout(this);
        for (int i = 0; i < keys.length; i++) {
            final String t = keys[i];
            String label;
            if (t.equals("CALLS")) {
                label = "Calls (" + callLogs.size() + ")";
            } else {
                int n = 0;
                List<String> l = devs.get(t);
                if (l != null) for (String s : l) if (!s.isEmpty()) n++;
                label = (t.equals("ODU") ? "C6/ODU" : t) + " (" + n + ")";
            }
            TextView tv = text(label, 12, Color.WHITE, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(4), dp(11), dp(4), dp(11));
            tv.setBackground(round(t.equals(tab) ? 0xFF3D4DB7 : 0xFF242636, 12));
            tv.setOnClickListener(x -> { tab = t; sel.clear(); render(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < keys.length - 1) p.rightMargin = dp(5);
            tabs.addView(tv, p);
        }
        content.addView(tabs, lp(-1, -2, 0, 0, 0, 10));

        if (tab.equals("CALLS")) {
            renderCallReport();
            return;
        }

        if (devLoading) { content.addView(text("Loading...", 14, 0xFF9A9CB5, false)); return; }
        List<String> l = devs.get(tab);
        boolean any = false;
        if (!sel.isEmpty()) {
            // चुने हुए डिवाइस: गिनती + Delete + रद्द
            LinearLayout bar = new LinearLayout(this);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(12), dp(8), dp(12), dp(8));
            bar.setBackground(round(0xFF3A1F2A, 12));
            bar.addView(text("✓ " + sel.size() + " चुने", 14, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView cancel = text("रद्द", 13, 0xFFB4B6CC, true);
            cancel.setPadding(dp(12), dp(8), dp(12), dp(8));
            cancel.setOnClickListener(x -> { sel.clear(); render(); });
            bar.addView(cancel);
            TextView del = text("🗑 Delete", 13, Color.WHITE, true);
            del.setPadding(dp(14), dp(8), dp(14), dp(8));
            del.setBackground(round(0xFFC23A3A, 10));
            del.setOnClickListener(x -> confirmDeleteDevices());
            bar.addView(del);
            content.addView(bar, lp(-1, -2, 0, 0, 0, 8));
        }
        if (l != null) {
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).isEmpty()) continue;
                any = true;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(14), dp(16), dp(14));
                final String key = tab + "#" + i;
                final boolean on = sel.contains(key);
                row.setBackground(card(on ? 0xFFC23A3A : 0xFF35426B));
                TextView n = text(on ? "✓" : String.valueOf(i + 1), 17, on ? 0xFFFF8A8A : 0xFF5B9BFF, true);
                n.setMinWidth(dp(40));
                row.addView(n);
                row.setOnClickListener(x -> { if (!sel.remove(key)) sel.add(key); render(); });      // एक टैप: चुनो / हटाओ
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(text(l.get(i), 17, Color.WHITE, true));
                if (tab.equals("ODU")) {
                    col.addView(text("C6/ODU", 11, 0xFF45C4D6, true));
                }
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                content.addView(row, lp(-1, -2, 0, 0, 0, 8));
            }
        }
        if (!any) content.addView(text("No devices in this list.", 14, 0xFF9A9CB5, false));
    }

    private void renderCallReport() {
        if (callLogs.isEmpty()) {
            content.addView(text("No call receipts recorded yet.", 14, 0xFF9A9CB5, false));
            return;
        }
        for (CallEntry ce : callLogs) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(card(ce.seconds > 0 ? 0xFF2ECC71 : 0xFF3B82F6));

            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(text(ce.cname.isEmpty() ? ce.mobile : ce.cname, 16, Color.WHITE, true),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            TextView badge = text("📞 " + ce.count + " calls", 12, 0xFF4ADE80, true);
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            badge.setBackground(round(0xFF15382B, 10));
            top.addView(badge);
            row.addView(top);

            row.addView(text("📱 " + ce.mobile + "     📅 " + (ce.date.isEmpty() ? "-" : ce.date),
                    12, 0xFFB4B6CC, false), lp(-2, -2, 0, 5, 0, 0));
            row.addView(text("⏱ Talk Time: " + ce.seconds + " sec", 13, 0xFF60A5FA, true),
                    lp(-2, -2, 0, 4, 0, 0));
            content.addView(row, lp(-1, -2, 0, 0, 0, 8));
        }
    }

    // ---------- Approve / Modern Recent Status Updates ----------
    private String nextAutoCardNumber() {
        int maxNum = 1000;
        for (Eng x : engs) {
            if (x.cardNo != null && x.cardNo.toUpperCase(Locale.ROOT).startsWith("JIO-")) {
                try {
                    int n = Integer.parseInt(x.cardNo.substring(4).replaceAll("[^0-9]", ""));
                    if (n > maxNum) maxNum = n;
                } catch (Exception ignored) { }
            }
        }
        return "JIO-" + (maxNum + 1);
    }

    private void setApprovedStatus(Eng e, boolean approved) {
        com.google.firebase.firestore.DocumentReference ref = SyncManager.get(this).workspaceCol("engineers").document(e.uid);
        ref.update("approved", approved)
                .addOnSuccessListener(x -> {
                    Toast.makeText(this, approved ? "Engineer approved" : "Engineer unapproved", Toast.LENGTH_SHORT).show();
                    loadEngineers();
                })
                .addOnFailureListener(x -> Toast.makeText(this, "Failed: " + x.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void approve(Eng e, boolean ok) {
        com.google.firebase.firestore.DocumentReference ref = SyncManager.get(this).workspaceCol("engineers").document(e.uid);
        if (!ok) {
            ref.delete()
                    .addOnSuccessListener(x -> loadEngineers())
                    .addOnFailureListener(x -> Toast.makeText(this, "Failed: " + x.getMessage(), Toast.LENGTH_LONG).show());
            return;
        }
        java.util.Map<String, Object> upd = new java.util.HashMap<>();
        upd.put("approved", true);
        upd.put("reapprovalRequested", false);
        String cardNo = e.cardNo == null ? "" : e.cardNo.trim();
        if (cardNo.isEmpty()) {
            cardNo = nextAutoCardNumber();
            upd.put("cardNumber", cardNo);
        }
        if (e.issueDate == null || e.issueDate.trim().isEmpty()) {
            upd.put("issueDate", new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT).format(new Date()));
        }
        final String assignedCard = cardNo;
        ref.update(upd)
                .addOnSuccessListener(x -> {
                    Toast.makeText(this, "✔ Approved! Card No: " + assignedCard, Toast.LENGTH_LONG).show();
                    loadEngineers();
                })
                .addOnFailureListener(x -> Toast.makeText(this, "Failed: " + x.getMessage(), Toast.LENGTH_LONG).show());
    }

    private int statusColor(String st) {
        String l = st == null ? "" : st.toLowerCase(Locale.ROOT).trim();
        if (l.startsWith("done")) return 0xFF2ECC71;
        if (l.startsWith("pending")) return 0xFF3B82F6;
        if (l.contains("not pick")) return 0xFFFFD60A;
        if (l.startsWith("yes")) return 0xFFFF9800;
        if (l.startsWith("not")) return 0xFFFF4D4D;
        return 0xFF7B6CFF;
    }

    private void showLog() {
        SyncManager sm = SyncManager.get(this);
        JSONArray a = sm.engLog();
        sm.engSeen();
        render();

        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0D0E18);
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(2), 0xFF7B6CFF);
        root.setBackground(bg);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(text("Recent Status Updates", 20, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView clr = text("🗑 Clear", 13, 0xFFFF8A8A, true);
        clr.setPadding(dp(12), dp(8), dp(12), dp(8));
        clr.setBackground(round(0xFF3A1F2A, 10));
        clr.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("सारी अपडेट साफ़ करें?")
                .setMessage("पुरानी अपडेट दोबारा नहीं दिखेंगी, सिर्फ़ नई आएँगी।")
                .setPositiveButton("Clear", (d, w) -> { sm.engClear(); dlg.dismiss(); render(); })
                .setNegativeButton("Cancel", null).show());
        titleRow.addView(clr);
        root.addView(titleRow, lp(-1, -2, 0, 0, 0, 12));

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        SimpleDateFormat f = new SimpleDateFormat("dd-MM-yyyy  HH:mm", Locale.US);
        if (a.length() == 0) {
            list.addView(text("No status updates yet.", 14, 0xFF9A9CB5, false));
        } else {
            for (int i = 0; i < a.length(); i++) {
                final JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                final String by = o.optString("b", "Engineer");
                final String cname = o.optString("n", "Customer");
                final String st = o.optString("s", "");
                final String vil = o.optString("v", "");
                final String addr = o.optString("a", "");
                final String notes = o.optString("m", "");
                final String timeStr = f.format(new Date(o.optLong("t")));
                final int sc = statusColor(st);

                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(dp(14), dp(12), dp(14), dp(12));
                GradientDrawable ibg = new GradientDrawable();
                ibg.setColor((sc & 0x00FFFFFF) | 0x22000000);
                ibg.setCornerRadius(dp(16));
                ibg.setStroke(dp(2), sc);
                item.setBackground(ibg);

                LinearLayout top = new LinearLayout(this);
                top.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout leftCol = new LinearLayout(this);
                leftCol.setOrientation(LinearLayout.VERTICAL);
                leftCol.addView(text(cname, 16, Color.WHITE, true));
                leftCol.addView(text(vil.isEmpty() ? "-" : vil, 12, 0xFFB8BCCF, false), lp(-2, -2, 0, 2, 0, 0));
                top.addView(leftCol, new LinearLayout.LayoutParams(0, -2, 1f));

                LinearLayout rightCol = new LinearLayout(this);
                rightCol.setOrientation(LinearLayout.VERTICAL);
                rightCol.setGravity(Gravity.END);
                TextView pill = text(st, 11, Color.WHITE, true);
                pill.setPadding(dp(10), dp(4), dp(10), dp(4));
                pill.setBackground(round(sc, 12));
                rightCol.addView(pill);
                rightCol.addView(text(by, 11, 0xFFE2E8F0, true), lp(-2, -2, 0, 4, 0, 0));
                top.addView(rightCol);
                item.addView(top);
                if (!notes.isEmpty()) {
                    TextView nt = text("💬 " + notes, 12, 0xFFE2E8F0, false);
                    nt.setMaxLines(1);
                    nt.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    item.addView(nt, lp(-1, -2, 0, 4, 0, 0));
                }

                item.setOnClickListener(v -> {
                    StringBuilder full = new StringBuilder();
                    full.append("Customer: ").append(cname).append("\n");
                    full.append("Status: ").append(st).append("\n");
                    full.append("Updated By: ").append(by).append("\n");
                    full.append("Time: ").append(timeStr);
                    if (!vil.isEmpty()) full.append("\nVillage: ").append(vil);
                    if (!addr.isEmpty()) full.append("\nAddress: ").append(addr);
                    if (!notes.isEmpty()) full.append("\nNotes: ").append(notes);
                    new AlertDialog.Builder(EngineersActivity.this)
                            .setTitle("Status Update Details")
                            .setMessage(full.toString())
                            .setPositiveButton("OK", null)
                            .show();
                });

                list.addView(item, lp(-1, -2, 0, 0, 0, 10));
            }
        }
        root.addView(sv, new LinearLayout.LayoutParams(-1, dp(420)));

        dlg.setContentView(root);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private Bitmap defaultEngAvatar(String name) {
        int s = 160;
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(bmp);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2D3250);
        c.drawRect(0, 0, s, s, p);
        p.setColor(0xFF8B9DFF);
        p.setTextSize(68f);
        p.setTextAlign(android.graphics.Paint.Align.CENTER);
        p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        String ch = (name != null && !name.trim().isEmpty()) ? name.trim().substring(0, 1).toUpperCase() : "E";
        android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
        float y = s / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(ch, s / 2f, y, p);
        return bmp;
    }
}