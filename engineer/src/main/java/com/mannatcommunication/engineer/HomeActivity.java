package com.mannatcommunication.engineer;
import com.mannatcommunication.engineer.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.Query;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * HomeActivity (Aurora Bento Edition):
 *  - Profile card with TJ/avatar ring, Mannat Communication, Moonak • Sunam JC-01, Mobile chip
 *  - Red Data hero card (Rose/Crimson) + Canvas bar chart
 *  - Bento row: My Devices (Emerald + IDU/STB/ODU bars) & WO Matched (Amber + Ring gauge)
 *  - Updates feed box with Refresh & Clear + live Firestore status updates
 *  - Keeps all profile editing, photo crop, Firestore sync, barcode scanner & device import logic
 */
public class HomeActivity extends Activity {

    private static final int REQ_CAMERA = 41, REQ_GALLERY = 42, REQ_ENG_IMPORT = 49;

    private LinearLayout body, updatesContainer;
    private ScrollView homeScroll;
    private float swipeStartY = -1f;
    private long lastSwipeTime = 0L;
    private int swipeCount = 0;
    private final Handler swipeHandler = new Handler(Looper.getMainLooper());
    private ImageView photo;
    private TextView hello, where, mobileLine;
    private SharedPreferences sp;
    private Uri cameraUri;

    private TextView redBig, redSub, devBig, devSub, woBig, woSub;
    private MiniBarChart redBarChart;
    private RingGauge woRingGauge;
    private View barIdU, barStb, barOdu;
    private TextView cntIdU, cntStb, cntOdu;
    private float ratioIdU = 0.45f, ratioStb = 0.32f, ratioOdu = 0.23f;
    private boolean countsRegistered = false;
    private final Runnable countsCb = () -> runOnUiThread(this::refreshCounts);

    private int dp(float v) { return Ui.dp(this, v); }

    private GradientDrawable bentoBg(int c1, int c2, int stroke, float rDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(dp(rDp));
        g.setStroke(dp(1.2f), stroke);
        return g;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Cloud.uid() == null) { startActivity(new Intent(this, LoginActivity.class)); finish(); return; }
        sp = getSharedPreferences("eng_profile", Context.MODE_PRIVATE);

        ScrollView sv = new ScrollView(this);
        homeScroll = sv;
        sv.setBackgroundColor(0xFF09090D);
        getWindow().setNavigationBarColor(0xFF09090D);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(34), dp(14), dp(24));
        sv.addView(root);

        // ---------- 1. Aurora Profile Card ----------
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(bentoBg(0xFF1D1B2E, 0xFF11121A, 0x44FFFFFF, 26));
        card.setOnClickListener(v -> editProfile());

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout ring = new FrameLayout(this);
        int ringSize = dp(74), picSize = dp(64);
        GradientDrawable ringBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF38BDF8, 0xFF8B5CF6});
        ringBg.setCornerRadius(dp(20));
        ring.setBackground(ringBg);

        photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setBackground(Ui.round(this, 0xFF141824, 15));
        photo.setClipToOutline(true);
        photo.setImageBitmap(defaultAvatar());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(picSize, picSize);
        plp.gravity = Gravity.CENTER;
        ring.addView(photo, plp);
        photo.setOnClickListener(v -> choosePhoto());
        top.addView(ring, Ui.lp(this, ringSize, ringSize, 0, 0, 14, 0));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView biz = Ui.text(this, "Mannat Communication", 19, Color.WHITE, true);
        biz.setSingleLine(true);
        biz.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(biz);

        where = Ui.text(this, formatWhere(sp.getString("village", "")), 13, 0xFFB8B8CC, false);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(where, Ui.lp(this, -1, -2, 0, 3, 0, 0));

        TextView editHint = Ui.text(this, "Tap card to edit profile", 11.5f, 0xFF818CF8, false);
        brand.addView(editHint, Ui.lp(this, -2, -2, 0, 4, 0, 0));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        View div = new View(this);
        div.setBackgroundColor(0x28FFFFFF);
        card.addView(div, Ui.lp(this, -1, 1, 0, 14, 0, 12));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);

        hello = Ui.text(this, sp.getString("name", "Engineer"), 16, 0xFFE5E7EB, true);
        hello.setSingleLine(true);
        hello.setEllipsize(TextUtils.TruncateAt.END);
        bottom.addView(hello, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView jio = new ImageView(this);
        jio.setImageResource(R.drawable.eng_jio_logo);
        bottom.addView(jio, Ui.lp(this, dp(24), dp(24), 8, 0, 6, 0));

        mobileLine = Ui.text(this, formatMobile(sp.getString("mobile", "")), 13, Color.WHITE, true);
        mobileLine.setSingleLine(true);
        mobileLine.setPadding(dp(12), dp(6), dp(12), dp(6));
        mobileLine.setBackground(bentoBg(0xFF2563EB, 0xFF4F46E5, 0x33FFFFFF, 18));
        bottom.addView(mobileLine, new LinearLayout.LayoutParams(-2, -2));

        card.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        root.addView(card);

        loadLocalPhoto();

        // ---------- 2. Dynamic Body (Bento Cards / Approval / Mandatory Profile) ----------
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, Ui.lp(this, -1, -2, 0, 14, 0, 0));

        // ---------- 3. Updates Feed Box ----------
        LinearLayout feedCard = new LinearLayout(this);
        feedCard.setOrientation(LinearLayout.VERTICAL);
        feedCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        feedCard.setBackground(bentoBg(0xFF15161E, 0xFF0E0F14, 0x26FFFFFF, 24));

        LinearLayout feedHead = new LinearLayout(this);
        feedHead.setGravity(Gravity.CENTER_VERTICAL);
        feedHead.addView(Ui.text(this, "🔔  Updates", 17, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));

        TextView refBtn = Ui.text(this, "Refresh", 12, 0xFF60A5FA, true);
        refBtn.setPadding(dp(11), dp(5), dp(11), dp(5));
        refBtn.setBackground(bentoBg(0xFF1E293B, 0xFF0F172A, 0x3360A5FA, 12));
        refBtn.setOnClickListener(v -> loadUpdates());
        feedHead.addView(refBtn);

        TextView clrBtn = Ui.text(this, "Clear", 12, 0xFF94A3B8, true);
        clrBtn.setPadding(dp(11), dp(5), dp(11), dp(5));
        clrBtn.setBackground(bentoBg(0xFF1E293B, 0xFF0F172A, 0x3394A3B8, 12));
        clrBtn.setOnClickListener(v -> clearUpdates());
        feedHead.addView(clrBtn, Ui.lp(this, -2, -2, 8, 0, 0, 0));
        feedCard.addView(feedHead);

        updatesContainer = new LinearLayout(this);
        updatesContainer.setOrientation(LinearLayout.VERTICAL);
        updatesContainer.addView(Ui.text(this, "Loading recent updates...", 13, Ui.MUTED, false),
                Ui.lp(this, -2, -2, 0, 10, 0, 0));
        feedCard.addView(updatesContainer, Ui.lp(this, -1, -2, 0, 8, 0, 0));

        root.addView(feedCard, Ui.lp(this, -1, -2, 0, 14, 0, 0));
        setContentView(sv);
        AppUpdater.check(this);
    }

    private void buildBentoDashboard() {
        body.removeAllViews();

        // Hero Card: Red Data (Rose/Crimson) + Bar Chart
        LinearLayout redCard = new LinearLayout(this);
        redCard.setOrientation(LinearLayout.HORIZONTAL);
        redCard.setGravity(Gravity.CENTER_VERTICAL);
        redCard.setPadding(dp(20), dp(20), dp(14), dp(20));
        redCard.setBackground(bentoBg(0xFFE11D48, 0xFF881337, 0x26FFFFFF, 26));
        redCard.setOnClickListener(v -> startActivity(new Intent(this, RedListActivity.class)));

        LinearLayout redLeft = new LinearLayout(this);
        redLeft.setOrientation(LinearLayout.VERTICAL);
        redLeft.addView(Ui.text(this, "▥  Red Data", 16, Color.WHITE, true));
        redBig = Ui.text(this, "0", 46, Color.WHITE, true);
        redBig.setPadding(0, dp(10), 0, 0);
        redLeft.addView(redBig);
        redLeft.addView(Ui.text(this, "customers", 14, 0xFFFFE4E6, false));
        redSub = Ui.text(this, "Village-wise • Status & Call", 11.5f, 0xFFFECDD3, false);
        redSub.setPadding(0, dp(6), 0, 0);
        redLeft.addView(redSub);
        redCard.addView(redLeft, new LinearLayout.LayoutParams(0, -2, 1.2f));

        redBarChart = new MiniBarChart(this);
        redCard.addView(redBarChart, new LinearLayout.LayoutParams(0, dp(116), 1f));
        body.addView(redCard);

        // Bento Row: My Devices (Emerald) + WO Matched (Amber)
        LinearLayout bentoRow = new LinearLayout(this);
        bentoRow.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout devCard = new LinearLayout(this);
        devCard.setOrientation(LinearLayout.VERTICAL);
        devCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        devCard.setBackground(bentoBg(0xFF059669, 0xFF064E3B, 0x26FFFFFF, 24));
        devCard.setOnClickListener(v -> startActivity(new Intent(this, MyDevicesActivity.class)));
        devCard.setOnLongClickListener(v -> { openEngineerDeviceImport(); return true; });

        devCard.addView(Ui.text(this, "▤  My Devices", 15, Color.WHITE, true));
        devBig = Ui.text(this, "0", 38, Color.WHITE, true);
        devBig.setPadding(0, dp(8), 0, 0);
        devCard.addView(devBig);
        devCard.addView(Ui.text(this, "devices", 13, 0xFFD1FAE5, false));

        devSub = Ui.text(this, "IDU • STB • ODU", 11, 0xFFA7F3D0, false);
        devCard.addView(devSub, Ui.lp(this, -2, -2, 0, 6, 0, 4));

        Object[] iduRow = makeDeviceBar("IDU", 0xFF6EE7B7);
        barIdU = (View) iduRow[0]; cntIdU = (TextView) iduRow[1];
        devCard.addView((View) iduRow[2], Ui.lp(this, -1, -2, 0, 6, 0, 0));

        Object[] stbRow = makeDeviceBar("STB", 0xFFA7F3D0);
        barStb = (View) stbRow[0]; cntStb = (TextView) stbRow[1];
        devCard.addView((View) stbRow[2], Ui.lp(this, -1, -2, 0, 6, 0, 0));

        Object[] oduRow = makeDeviceBar("ODU", 0xFF34D399);
        barOdu = (View) oduRow[0]; cntOdu = (TextView) oduRow[1];
        devCard.addView((View) oduRow[2], Ui.lp(this, -1, -2, 0, 6, 0, 0));

        LinearLayout woCard = new LinearLayout(this);
        woCard.setOrientation(LinearLayout.VERTICAL);
        woCard.setGravity(Gravity.CENTER_HORIZONTAL);
        woCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        woCard.setBackground(bentoBg(0xFFD97706, 0xFF78350F, 0x26FFFFFF, 24));
        woCard.setOnClickListener(v -> startActivity(new Intent(this, MatchedWoActivity.class)));

        woCard.addView(Ui.text(this, "✓  WO Matched", 15, Color.WHITE, true));
        woRingGauge = new RingGauge(this);
        woCard.addView(woRingGauge, Ui.lp(this, -2, -2, 0, 12, 0, 0));

        woBig = Ui.text(this, "0", 1, Color.TRANSPARENT, false);
        woBig.setVisibility(View.GONE);
        woCard.addView(woBig);

        woSub = Ui.text(this, "My Devices found in Red Data", 11, 0xFFFEF3C7, false);
        woSub.setGravity(Gravity.CENTER);
        woCard.addView(woSub, Ui.lp(this, -2, -2, 0, 8, 0, 0));
        woCard.addView(Ui.text(this, "Ready to close", 12, 0xFFFDE68A, true), Ui.lp(this, -2, -2, 0, 2, 0, 0));

        LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(0, -1, 1f);
        lpLeft.rightMargin = dp(6);
        LinearLayout.LayoutParams lpRight = new LinearLayout.LayoutParams(0, -1, 1f);
        lpRight.leftMargin = dp(6);
        bentoRow.addView(devCard, lpLeft);
        bentoRow.addView(woCard, lpRight);
        body.addView(bentoRow, Ui.lp(this, -1, -2, 0, 12, 0, 0));
    }

    private Object[] makeDeviceBar(String label, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Ui.text(this, label, 11.5f, 0xFFD1FAE5, true), new LinearLayout.LayoutParams(dp(36), -2));

        final float[] r = {0.2f};
        View track = new View(this) {
            @Override
            protected void onDraw(Canvas c) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(0x33000000);
                c.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), dp(4), dp(4), p);
                p.setColor(color);
                float ratio = (this == barIdU) ? ratioIdU : (this == barStb) ? ratioStb : ratioOdu;
                c.drawRoundRect(new RectF(0, 0, Math.max(dp(4), getWidth() * ratio), getHeight()), dp(4), dp(4), p);
            }
        };
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(7), 1f);
        tlp.rightMargin = dp(6);
        row.addView(track, tlp);

        TextView cnt = Ui.text(this, "0", 11.5f, Color.WHITE, true);
        row.addView(cnt);
        return new Object[]{track, cnt, row};
    }

    private String formatWhere(String village) {
        String v = (village == null || village.trim().isEmpty()) ? "Moonak" : village.trim();
        return v + "  •  Sunam JC-01";
    }

    private String formatMobile(String mobile) {
        String m = mobile == null ? "" : mobile.trim();
        return m.isEmpty() ? "Add Mobile" : "M: " + m;
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppUpdater.onResume(this);
        if (Cloud.uid() == null) return;
        load();
        refreshCounts();
    }

    private com.google.firebase.firestore.ListenerRegistration profileReg;

    @Override
    protected void onPause() {
        super.onPause();
        if (profileReg != null) { profileReg.remove(); profileReg = null; }
    }

    private void load() {
        if (Cloud.uid() == null) return;
        if (profileReg != null) { profileReg.remove(); profileReg = null; }
        profileReg = Cloud.col("engineers").document(Cloud.uid()).addSnapshotListener((snap, err) -> {
            if (err != null) { message("Could not check: " + err.getMessage(), true); return; }
            if (snap != null) show(snap);
        });
    }

    private void message(String m, boolean retry) {
        redBig = null;
        body.removeAllViews();
        TextView t = Ui.text(this, m, 15, 0xFFFFB74D, false);
        t.setPadding(dp(16), dp(16), dp(16), dp(16));
        t.setBackground(Ui.round(this, 0xFF3A2A10, 16));
        body.addView(t);
        if (retry) {
            TextView again = Ui.button(this, "Check Again", 0xFF6B5CE7);
            again.setOnClickListener(v -> load());
            body.addView(again, Ui.lp(this, -1, -2, 0, 12, 0, 0));
        }
    }

    private void show(DocumentSnapshot d) {
        if (!d.exists()) {
            message("Your profile was not found. Tap Profile card to Logout and create a new profile.", false);
            return;
        }
        String name = nz(d.getString("name"));
        String fatherName = nz(d.getString("fatherName"));
        String village = nz(d.getString("village"));
        String address = nz(d.getString("address"));
        String mobile = nz(d.getString("mobile"));
        String cardNo = nz(d.getString("cardNumber"));
        String issueDate = nz(d.getString("issueDate"));
        boolean isApproved = Boolean.TRUE.equals(d.getBoolean("approved"));
        String email = nz(d.getString("email"));
        if (email.isEmpty()) {
            FirebaseUser fu = Cloud.auth().getCurrentUser();
            if (fu != null && fu.getEmail() != null) email = fu.getEmail();
        }
        String photoB64 = d.getString("photoB64");
        sp.edit()
                .putString("name", name)
                .putString("fatherName", fatherName)
                .putString("village", village)
                .putString("address", address)
                .putString("mobile", mobile)
                .putString("cardNumber", cardNo)
                .putString("issueDate", issueDate)
                .putBoolean("approved", isApproved)
                .putString("email", email)
                .apply();
        hello.setText(name.isEmpty() ? "Engineer" : name);
        where.setText(formatWhere(village));
        mobileLine.setText(formatMobile(mobile));
        if (photoB64 != null && !photoB64.isEmpty()) {
            sp.edit().putString("photoB64", photoB64).apply();
            setPhotoFromBase64(photoB64);
        }
        boolean hasPhoto = (photoB64 != null && !photoB64.isEmpty()) || !sp.getString("photoB64", "").isEmpty();
        if (!profileComplete(name, fatherName, mobile, village, email, hasPhoto)) {
            RedSync.get(this).stopListening();
            showMandatoryProfile(name, fatherName, mobile, village, address, email, hasPhoto);
            return;
        }
        if (!isApproved) {
            RedSync.get(this).stopListening();
            message("⏳ Waiting for owner approval.\n\nRed Data and My Devices will open as soon as you are approved.", true);
            TextView reqBtn = Ui.button(this, "🔄  Request approval again", 0xFFE65100);
            reqBtn.setOnClickListener(v -> {
                Map<String, Object> m = new HashMap<>();
                m.put("reapprovalRequested", true);
                m.put("reapprovalRequestedAt", System.currentTimeMillis());
                Cloud.col("engineers").document(Cloud.uid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                        .addOnSuccessListener(x -> Toast.makeText(this, "✅ Approval request sent to owner!", Toast.LENGTH_LONG).show())
                        .addOnFailureListener(e -> Toast.makeText(this, "Request failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            });
            body.addView(reqBtn, Ui.lp(this, -1, -2, 0, 14, 0, 0));
            return;
        }

        RedSync.get(this).start();
        DevSync.pullIfEmpty(this);
        buildBentoDashboard();
        if (!countsRegistered) { RedSync.get(this).addListener(countsCb); countsRegistered = true; }
        refreshCounts();
        loadUpdates();
    }

    private void clearUpdates() {
        sp.edit().putLong("updates_cleared_at", System.currentTimeMillis()).apply();
        updatesContainer.removeAllViews();
        updatesContainer.addView(Ui.text(this, "Updates cleared. Tap Refresh for new updates.", 13, Ui.MUTED, false));
        Toast.makeText(this, "Updates साफ़ हो गए", Toast.LENGTH_SHORT).show();
    }

    private void loadUpdates() {
        final long clearedAt = sp.getLong("updates_cleared_at", 0L);
        Cloud.col("status").orderBy("ts", Query.Direction.DESCENDING).limit(8).get()
                .addOnSuccessListener(snap -> {
                    updatesContainer.removeAllViews();
                    int shown = 0;
                    SimpleDateFormat f = new SimpleDateFormat("dd-MM HH:mm", Locale.US);
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Timestamp ts = d.getTimestamp("ts");
                        if (clearedAt > 0 && ts != null && ts.toDate().getTime() <= clearedAt) continue;
                        String cname = nz(d.getString("cname"));
                        String st = nz(d.getString("status"));
                        String by = nz(d.getString("by"));
                        String tStr = ts == null ? "" : f.format(ts.toDate());

                        LinearLayout row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(dp(12), dp(9), dp(12), dp(9));
                        row.setBackground(bentoBg(0xFF1D1F2B, 0xFF151721, 0x22FFFFFF, 14));

                        LinearLayout top = new LinearLayout(this);
                        top.setGravity(Gravity.CENTER_VERTICAL);
                        top.addView(Ui.text(this, cname.isEmpty() ? "Customer" : cname, 14.5f, Color.WHITE, true),
                                new LinearLayout.LayoutParams(0, -2, 1f));
                        int sc = st.toLowerCase(Locale.ROOT).startsWith("done") ? 0xFF2ECC71
                                : st.toLowerCase(Locale.ROOT).startsWith("pending") ? 0xFF3B82F6 : 0xFFF59E0B;
                        TextView pill = Ui.text(this, st.isEmpty() ? "Update" : st, 11, sc, true);
                        pill.setPadding(dp(10), dp(3), dp(10), dp(3));
                        pill.setBackground(bentoBg(0x28000000 | (sc & 0x00FFFFFF), 0x18000000 | (sc & 0x00FFFFFF), 0x55000000 | (sc & 0x00FFFFFF), 12));
                        top.addView(pill);
                        row.addView(top);

                        row.addView(Ui.text(this, (by.isEmpty() ? "Engineer" : by) + (tStr.isEmpty() ? "" : "  •  " + tStr),
                                11.5f, 0xFF9CA3AF, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
                        updatesContainer.addView(row, Ui.lp(this, -1, -2, 0, 0, 0, 7));
                        shown++;
                    }
                    if (shown == 0) {
                        updatesContainer.addView(Ui.text(this, "No recent updates yet.", 13, Ui.MUTED, false));
                    }
                })
                .addOnFailureListener(e -> {
                    updatesContainer.removeAllViews();
                    updatesContainer.addView(Ui.text(this, "Updates unavailable offline.", 13, Ui.MUTED, false));
                });
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static int tokens(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        int n = 0;
        for (String p : s.trim().split("[\\s,;]+")) if (!p.isEmpty()) n++;
        return n;
    }

    private void refreshCounts() {
        if (redBig == null) return;
        final DevStore ds = new DevStore(this);
        final int idu = ds.count("IDU"), stb = ds.count("STB"), odu = ds.count("ODU");
        final int totalDev = idu + stb + odu;
        devBig.setText(String.valueOf(totalDev));
        devSub.setText("IDU " + idu + "  •  STB " + stb + "  •  ODU " + odu);
        if (cntIdU != null) cntIdU.setText(String.valueOf(idu));
        if (cntStb != null) cntStb.setText(String.valueOf(stb));
        if (cntOdu != null) cntOdu.setText(String.valueOf(odu));
        float denom = Math.max(1f, totalDev);
        ratioIdU = idu / denom;
        ratioStb = stb / denom;
        ratioOdu = odu / denom;
        if (barIdU != null) barIdU.invalidate();
        if (barStb != null) barStb.invalidate();
        if (barOdu != null) barOdu.invalidate();

        new Thread(() -> {
            int cust = 0, devs = 0;
            java.util.List<String[]> snap = RedSync.get(this).snapshot();
            float[] buckets = new float[12];
            for (String[] pair : snap) {
                cust++;
                buckets[cust % 12] += 1f;
                try {
                    org.json.JSONObject o = new org.json.JSONObject(pair[1]);
                    devs += tokens(o.optString("rsn", "")) + tokens(o.optString("stb", "")) + tokens(o.optString("odu", ""));
                } catch (Exception ignored) { }
            }
            float maxB = 1f;
            for (float v : buckets) if (v > maxB) maxB = v;
            final float[] norms = new float[12];
            for (int i = 0; i < 12; i++) norms[i] = cust == 0 ? 0.25f : Math.max(0.18f, buckets[i] / maxB);

            final int fc = cust, fd = devs;
            final int matched = MatchedWoActivity.countMatches(HomeActivity.this);
            runOnUiThread(() -> {
                if (redBig == null) return;
                redBig.setText(String.valueOf(fc));
                redSub.setText(fd + " devices • Village-wise • Status & Call");
                if (redBarChart != null) redBarChart.setValues(norms);
                woBig.setText(String.valueOf(matched));
                if (woRingGauge != null) {
                    float pct = totalDev <= 0 ? 0f : Math.min(1f, (float) matched / totalDev);
                    woRingGauge.setData(String.valueOf(matched), "matched", pct);
                }
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        if (countsRegistered) { RedSync.get(this).removeListener(countsCb); countsRegistered = false; }
        super.onDestroy();
    }

    // ---------- Mandatory Profile ----------
    private String dName = "", dFather = "", dMobile = "", dVillage = "", dAddress = "";
    private boolean draftInit = false;

    private static boolean profileComplete(String name, String father, String mobile, String village, String email, boolean hasPhoto) {
        String digits = mobile.replaceAll("[^0-9]", "");
        return name.trim().length() >= 2 && father.trim().length() >= 2 && digits.length() >= 10
                && village.trim().length() >= 2 && !email.trim().isEmpty() && hasPhoto;
    }

    private EditText draftField(String label, String hint, int type, String value, final int which) {
        body.addView(Ui.text(this, label, 12, Ui.MUTED, false), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        EditText e = Ui.input(this, type);
        e.setHint(hint);
        e.setText(value);
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable ed) {
                String v = ed.toString();
                if (which == 0) dName = v; else if (which == 1) dFather = v; else if (which == 2) dMobile = v;
                else if (which == 3) dVillage = v; else dAddress = v;
            }
        });
        body.addView(e, Ui.lp(this, -1, -2, 0, 4, 0, 0));
        return e;
    }

    private void showMandatoryProfile(String name, String father, String mobile, String village, String address, String email, boolean hasPhoto) {
        redBig = null;
        if (!draftInit) { dName = name; dFather = father; dMobile = mobile; dVillage = village; dAddress = address; draftInit = true; }
        body.removeAllViews();
        body.addView(Ui.text(this, "👤 अपनी प्रोफ़ाइल पूरी कीजिए", 20, Color.WHITE, true));
        body.addView(Ui.text(this, "फ़ोटो, नाम, पिता का नाम, मोबाइल और गाँव भरे बिना आप आगे नहीं जा सकते।",
                13, 0xFFFFB74D, false), Ui.lp(this, -1, -2, 0, 6, 0, 6));

        TextView photoBtn = Ui.button(this, hasPhoto ? "📷  फ़ोटो बदलिए  (✔ लग चुकी है)" : "📷  फ़ोटो लगाइए (ज़रूरी)", hasPhoto ? 0xFF16A34A : 0xFFE65100);
        photoBtn.setOnClickListener(v -> choosePhoto());
        body.addView(photoBtn, Ui.lp(this, -1, -2, 0, 8, 0, 0));

        final EditText eName = draftField("नाम / Full Name", "आपका नाम", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, dName, 0);
        final EditText eFather = draftField("पिता का नाम / Father's Name", "पिता का नाम", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, dFather, 1);
        final EditText eMobile = draftField("मोबाइल नंबर / Mobile", "10 अंकों का मोबाइल", InputType.TYPE_CLASS_NUMBER, dMobile, 2);
        final EditText eVillage = draftField("गाँव / Village", "गाँव का नाम", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, dVillage, 3);
        final EditText eAddress = draftField("पूरा पता / Address (वैकल्पिक)", "मकान नंबर, गाँव, तहसील, ज़िला", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, dAddress, 4);
        body.addView(Ui.text(this, "ईमेल: " + (email.isEmpty() ? "-" : email), 13, Ui.MUTED, false), Ui.lp(this, -1, -2, 0, 10, 0, 0));

        TextView save = Ui.button(this, "✔  सेव करें और आगे बढ़ें", 0xFF3B82F6);
        save.setOnClickListener(v -> saveMandatory(eName.getText().toString().trim(), eFather.getText().toString().trim(),
                eMobile.getText().toString().trim(), eVillage.getText().toString().trim(), eAddress.getText().toString().trim()));
        body.addView(save, Ui.lp(this, -1, -2, 0, 14, 0, 0));
    }

    private void saveMandatory(String name, String father, String mobile, String village, String address) {
        String email = sp.getString("email", "");
        if (email.isEmpty() && Cloud.auth().getCurrentUser() != null && Cloud.auth().getCurrentUser().getEmail() != null) {
            email = Cloud.auth().getCurrentUser().getEmail();
        }
        String b64 = sp.getString("photoB64", "");
        String miss = name.length() < 2 ? "नाम" : father.length() < 2 ? "पिता का नाम" : mobile.replaceAll("[^0-9]", "").length() < 10 ? "10 अंकों का मोबाइल"
                : village.length() < 2 ? "गाँव" : b64.isEmpty() ? "फ़ोटो" : email.isEmpty() ? "ईमेल" : "";
        if (!miss.isEmpty()) { Toast.makeText(this, "पहले भरिए: " + miss, Toast.LENGTH_LONG).show(); return; }
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("fatherName", father);
        m.put("mobile", mobile);
        m.put("village", village);
        m.put("address", address);
        m.put("email", email);
        m.put("photoB64", b64);
        m.put("profileComplete", true);
        m.put("updatedAt", FieldValue.serverTimestamp());
        Cloud.col("engineers").document(Cloud.uid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener(x -> {
                    sp.edit().putString("name", name).putString("fatherName", father).putString("mobile", mobile)
                            .putString("village", village).putString("address", address).apply();
                    Toast.makeText(this, "✅ प्रोफ़ाइल सेव हो गई", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> new AlertDialog.Builder(this)
                        .setTitle("प्रोफ़ाइल सेव नहीं हुई")
                        .setMessage(e.getMessage())
                        .setPositiveButton("ठीक है", null).show());
    }

    // ---------- Profile Edit & Photo ----------
    private ImageView dlgPhoto;
    private TextView dlgPhotoHint;

    private Bitmap loadProfileBitmap() {
        File localFile = new File(getFilesDir(), "eng_profile_photo.jpg");
        if (localFile.exists()) {
            Bitmap b = BitmapFactory.decodeFile(localFile.getAbsolutePath());
            if (b != null) return b;
        }
        String b64 = sp.getString("photoB64", null);
        if (b64 != null && !b64.isEmpty()) {
            try {
                byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                return BitmapFactory.decodeByteArray(raw, 0, raw.length);
            } catch (Exception ignored) { }
        }
        return null;
    }

    private EditText profileField(LinearLayout box, String hint, int inputType, String value) {
        final EditText e = Ui.input(this, inputType);
        e.setHint(hint);
        e.setHintTextColor(0xFF8A8DA8);
        e.setText(value);
        e.setBackground(Ui.round(this, 0xFF1A1C30, 16));
        e.setPadding(dp(16), dp(13), dp(16), dp(13));
        box.addView(e, Ui.lp(this, -1, -2, 0, 0, 0, 10));
        return e;
    }

    private TextView profileButton(String t, int c1, int c2) {
        TextView v = Ui.button(this, t, c1);
        v.setBackground(bentoBg(c1, c2, 0x33FFFFFF, 18));
        return v;
    }

    private void editProfile() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(16));
        box.setBackground(bentoBg(0xFF0A0B10, 0xFF000000, 0x664A4F85, 28));
        sv.addView(box);

        FrameLayout photoWrap = new FrameLayout(this);
        int ps = dp(104);
        dlgPhoto = new ImageView(this);
        dlgPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(0xFF242650);
        oval.setStroke(dp(3), 0xFF7B6CFF);
        dlgPhoto.setBackground(oval);
        dlgPhoto.setClipToOutline(true);
        Bitmap cur = loadProfileBitmap();
        if (cur != null) dlgPhoto.setImageBitmap(cur);
        photoWrap.addView(dlgPhoto, new FrameLayout.LayoutParams(ps, ps, Gravity.CENTER));
        dlgPhotoHint = Ui.text(this, "📷", 30, Color.WHITE, false);
        dlgPhotoHint.setVisibility(cur == null ? View.VISIBLE : View.GONE);
        photoWrap.addView(dlgPhotoHint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        TextView badge = Ui.text(this, "📷", 13, Color.WHITE, false);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.round(this, 0xFF7B6CFF, 30));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER);
        bl.leftMargin = dp(38);
        bl.topMargin = dp(38);
        photoWrap.addView(badge, bl);
        photoWrap.setOnClickListener(v -> choosePhoto());
        box.addView(photoWrap, Ui.lp(this, -1, dp(110), 0, 0, 0, 4));
        TextView tapHint = Ui.text(this, "फ़ोटो बदलने के लिए फ़ोटो दबाइए", 12, Ui.MUTED, false);
        tapHint.setGravity(Gravity.CENTER);
        box.addView(tapHint, Ui.lp(this, -1, -2, 0, 0, 0, 14));

        final EditText eName = profileField(box, "Full Name (नाम)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, sp.getString("name", ""));
        final EditText eFather = profileField(box, "Father's Name (पिता का नाम)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, sp.getString("fatherName", ""));
        final EditText eMobile = profileField(box, "Mobile Number (मोबाइल)", InputType.TYPE_CLASS_NUMBER, sp.getString("mobile", ""));
        final EditText eVillage = profileField(box, "Village / Area (गाँव)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, sp.getString("village", ""));
        final EditText eAddress = profileField(box, "Full Address (पूरा पता - ID कार्ड के लिए)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, sp.getString("address", ""));

        final String curCardNo = sp.getString("cardNumber", "");
        final boolean isApproved = sp.getBoolean("approved", false);
        box.addView(Ui.text(this, "Card Number: " + (curCardNo.isEmpty() ? "एडमिन अप्रूवल के बाद अपने आप बनेगा" : curCardNo),
                13, curCardNo.isEmpty() ? 0xFFFFB74D : 0xFF2ECC71, true), Ui.lp(this, -2, -2, 2, 4, 0, 6));

        String emailVal = sp.getString("email", "");
        if (emailVal.isEmpty() && Cloud.auth().getCurrentUser() != null && Cloud.auth().getCurrentUser().getEmail() != null) {
            emailVal = Cloud.auth().getCurrentUser().getEmail();
        }
        if (!emailVal.isEmpty()) {
            box.addView(Ui.text(this, "Email: " + emailVal, 12, Ui.MUTED, false), Ui.lp(this, -2, -2, 2, 0, 0, 14));
        }

        TextView btnDownloadCard = null;
        if (isApproved && !curCardNo.isEmpty()) {
            btnDownloadCard = profileButton("🪪  Download ID Card", 0xFF22C55E, 0xFF15803D);
            box.addView(btnDownloadCard, Ui.lp(this, -1, -2, 0, 0, 0, 10));
        }

        TextView btnUpdate = profileButton("🔄  Check for Update", 0xFF8B5CF6, 0xFF6D28D9);
        box.addView(btnUpdate, Ui.lp(this, -1, -2, 0, 0, 0, 10));

        TextView btnLogout = profileButton("🚪  Logout Account", 0xFFEF4444, 0xFFB91C1C);
        box.addView(btnLogout, Ui.lp(this, -1, -2, 0, 0, 0, 14));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCancel = Ui.button(this, "Cancel", 0xFF23263F);
        TextView btnSave = profileButton("Save", 0xFF6C5CE7, 0xFF4F46E5);
        btns.addView(btnCancel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -2, 1f);
        slp.leftMargin = dp(10);
        btns.addView(btnSave, slp);
        box.addView(btns, Ui.lp(this, -1, -2, 0, 0, 0, 0));

        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setContentView(sv);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
            dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        dlg.setOnDismissListener(d -> { dlgPhoto = null; dlgPhotoHint = null; });

        btnCancel.setOnClickListener(v -> dlg.dismiss());
        btnSave.setOnClickListener(v -> {
            saveProfile(
                    eName.getText().toString().trim(),
                    eFather.getText().toString().trim(),
                    eMobile.getText().toString().trim(),
                    eVillage.getText().toString().trim(),
                    eAddress.getText().toString().trim());
            dlg.dismiss();
        });
        if (btnDownloadCard != null) {
            btnDownloadCard.setOnClickListener(v -> { dlg.dismiss(); downloadIdCard(); });
        }
        btnUpdate.setOnClickListener(v -> { dlg.dismiss(); AppUpdater.check(this, true); });
        btnLogout.setOnClickListener(v -> { dlg.dismiss(); confirmLogout(); });
        dlg.show();
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Logout?")
                .setMessage("Your local copy will be cleared from this phone. All cloud data stays safe.")
                .setPositiveButton("Logout", (d, w) -> {
                    RedSync.get(this).clear();
                    getSharedPreferences("eng_dev", MODE_PRIVATE).edit().clear().apply();
                    sp.edit().clear().apply();
                    Cloud.auth().signOut();
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void downloadIdCard() {
        String name = sp.getString("name", "");
        String father = sp.getString("fatherName", "");
        String mobile = sp.getString("mobile", "");
        String cardNo = sp.getString("cardNumber", "");
        String address = sp.getString("address", "");
        if (address.isEmpty()) address = sp.getString("village", "");
        String issueDate = sp.getString("issueDate", "");

        Bitmap photoBmp = loadProfileBitmap();
        try {
            String saved = EngineerIdCardGenerator.generateAndSave(
                    this, name, father, mobile, cardNo, address, issueDate, photoBmp);
            Toast.makeText(this, "✅ ID Card सेव हो गया:\n" + saved, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ID Card सेव नहीं हो सका: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void saveProfile(String name, String fatherName, String mobile, String village, String address) {
        if (name.isEmpty()) { Toast.makeText(this, "Name can't be empty", Toast.LENGTH_SHORT).show(); return; }
        String email = sp.getString("email", "");
        if (email.isEmpty() && Cloud.auth().getCurrentUser() != null && Cloud.auth().getCurrentUser().getEmail() != null) {
            email = Cloud.auth().getCurrentUser().getEmail();
        }
        sp.edit()
                .putString("name", name)
                .putString("fatherName", fatherName)
                .putString("mobile", mobile)
                .putString("village", village)
                .putString("address", address)
                .putString("email", email)
                .apply();
        hello.setText(name);
        where.setText(formatWhere(village));
        mobileLine.setText(formatMobile(mobile));
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("fatherName", fatherName);
        m.put("mobile", mobile);
        m.put("village", village);
        m.put("address", address);
        if (!email.isEmpty()) m.put("email", email);
        m.put("updatedAt", FieldValue.serverTimestamp());
        Cloud.col("engineers").document(Cloud.uid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener(x -> Toast.makeText(this, "Profile saved", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void choosePhoto() { PhotoCropDialog.showSourcePicker(this, this::openCamera, this::openGallery); }

    private void openCamera() {
        try {
            File f = File.createTempFile("eng_photo_", ".jpg", getCacheDir());
            cameraUri = FileProvider.getUriForFile(this, "com.mannatcommunication.engineer.fileprovider", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (i.resolveActivity(getPackageManager()) != null) startActivityForResult(i, REQ_CAMERA);
            else Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Camera did not open: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openGallery() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i, "Select Photo"), REQ_GALLERY);
    }

    @Override
    protected void onActivityResult(int reqCode, int resultCode, Intent data) {
        super.onActivityResult(reqCode, resultCode, data);
        if (resultCode != RESULT_OK) return;
        if (reqCode == REQ_ENG_IMPORT && data != null && data.getData() != null) {
            importDevicesFromUri(data.getData());
            return;
        }
        try {
            Bitmap bmp = null;
            if (reqCode == REQ_CAMERA && cameraUri != null) {
                try (InputStream in = getContentResolver().openInputStream(cameraUri)) { bmp = BitmapFactory.decodeStream(in); }
            } else if (reqCode == REQ_GALLERY && data != null && data.getData() != null) {
                try (InputStream in = getContentResolver().openInputStream(data.getData())) { bmp = BitmapFactory.decodeStream(in); }
            }
            if (bmp == null) return;
            PhotoCropDialog.showCrop(this, bmp, this::saveSquarePhoto);
        } catch (Exception e) {
            Toast.makeText(this, "Photo could not be loaded: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveSquarePhoto(Bitmap bmp) {
        try {
            File localFile = new File(getFilesDir(), "eng_profile_photo.jpg");
            try (FileOutputStream fos = new FileOutputStream(localFile)) { bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos); }
            String b64 = toBase64(bmp);
            sp.edit().putString("photoB64", b64).apply();
            photo.setImageBitmap(bmp);
            if (dlgPhoto != null) dlgPhoto.setImageBitmap(bmp);
            if (dlgPhotoHint != null) dlgPhotoHint.setVisibility(View.GONE);
            Map<String, Object> m = new HashMap<>();
            m.put("photoB64", b64);
            m.put("updatedAt", FieldValue.serverTimestamp());
            Cloud.col("engineers").document(Cloud.uid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                    .addOnSuccessListener(x -> Toast.makeText(this, "Profile photo updated", Toast.LENGTH_SHORT).show())
                    .addOnFailureListener(e -> Toast.makeText(this, "Photo sync failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
        } catch (Exception e) {
            Toast.makeText(this, "Photo save failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void loadLocalPhoto() {
        File localFile = new File(getFilesDir(), "eng_profile_photo.jpg");
        if (localFile.exists()) {
            Bitmap bmp = BitmapFactory.decodeFile(localFile.getAbsolutePath());
            if (bmp != null) { photo.setImageBitmap(bmp); return; }
        }
        String b64 = sp.getString("photoB64", null);
        if (b64 != null && !b64.isEmpty()) setPhotoFromBase64(b64);
    }

    private void setPhotoFromBase64(String b64) {
        try {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bmp != null) photo.setImageBitmap(bmp);
        } catch (Exception ignored) { }
    }

    private Bitmap defaultAvatar() {
        Bitmap bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF1E2235);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(120);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("TJ", 150, 192, p);
        return bmp;
    }

    private String toBase64(Bitmap bmp) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 72, bos);
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int minPull = dp(100);
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeStartY = ev.getY();
        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP && swipeStartY >= 0f) {
            float dy = ev.getY() - swipeStartY;
            swipeStartY = -1f;
            boolean atTop = (homeScroll == null) || !homeScroll.canScrollVertically(-1);
            if (atTop && dy > minPull) {
                long now = SystemClock.uptimeMillis();
                if (now - lastSwipeTime > 1400L) swipeCount = 0;
                lastSwipeTime = now;
                swipeCount++;
                if (swipeCount >= 2) {
                    swipeCount = 0;
                    swipeHandler.removeCallbacksAndMessages(null);
                    openBarcodeScanner();
                } else {
                    swipeHandler.removeCallbacksAndMessages(null);
                    swipeHandler.postDelayed(() -> swipeCount = 0, 1400L);
                    Toast.makeText(this, "स्कैनर खोलने के लिए एक बार और नीचे स्वाइप करें", Toast.LENGTH_SHORT).show();
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void openBarcodeScanner() {
        GmsBarcodeScannerOptions opts = new GmsBarcodeScannerOptions.Builder().enableAutoZoom().build();
        GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this, opts);
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    String raw = barcode == null ? "" : barcode.getRawValue();
                    String rsn = Kind.extractRsn(raw);
                    if (rsn.isEmpty()) rsn = DevStore.clean(raw);
                    showSerialOrWifiDialog(rsn);
                })
                .addOnFailureListener(e -> {
                    if (ScanErrors.isCancel(e)) return;
                    String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                    if (msg.contains("module") || msg.contains("download") || msg.contains("waiting")) {
                        ModuleInstallClient client = ModuleInstall.getClient(this);
                        client.installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build());
                        Toast.makeText(this, "स्कैनर मॉड्यूल डाउनलोड हो रहा है, कृपया थोड़ा इंतज़ार करें", Toast.LENGTH_LONG).show();
                    } else {
                        message("स्कैनर नहीं खुल सका: " + e.getMessage(), true);
                    }
                });
    }

    private void showSerialOrWifiDialog(String initialValue) {
        final String[] types = DevStore.TYPES;
        String detected = Kind.of(initialValue);
        int defaultIdx = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i].equalsIgnoreCase(detected)) { defaultIdx = i; break; }
        }
        final int[] selectedTypeIdx = {defaultIdx};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        final TextView typeBtn = Ui.text(this, "प्रकार: " + types[selectedTypeIdx[0]] + "  (बदलने के लिए दबाएँ)", 14, 0xFF60A5FA, true);
        typeBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        typeBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("प्रकार चुनें")
                .setItems(types, (d, which) -> {
                    selectedTypeIdx[0] = which;
                    typeBtn.setText("प्रकार: " + types[which] + "  (बदलने के लिए दबाएँ)");
                })
                .show());
        box.addView(typeBtn, Ui.lp(this, -1, -2, 0, 0, 0, 10));

        final EditText input = new EditText(this);
        input.setHint("सीरियल या वाई-फाई नंबर लिखें / जांचें");
        input.setText(initialValue == null ? "" : initialValue);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setSingleLine(true);
        box.addView(input, Ui.lp(this, -1, -2, 0, 0, 0, 0));

        new AlertDialog.Builder(this)
                .setTitle("डिवाइस / वाई-फाई सीरियल जोड़ें")
                .setView(box)
                .setPositiveButton("Save", (dialog, which) -> {
                    String val = DevStore.clean(input.getText().toString());
                    if (val.isEmpty()) { message("सीरियल या वाई-फाई नंबर खाली है", true); return; }
                    DevStore store = new DevStore(this);
                    String chosenType = types[selectedTypeIdx[0]];
                    int res = store.add(chosenType, val);
                    if (res > 0) {
                        DevSync.push(this);
                        message(chosenType + " #" + res + " सेव हो गया: " + val, false);
                    } else {
                        message("यह नंबर (" + val + ") पहले से सूची #" + Math.abs(res) + " में मौजूद है", true);
                    }
                })
                .setNeutralButton("दोबारा स्कैन करें", (dialog, which) -> openBarcodeScanner())
                .setNegativeButton("रद्द करें", null)
                .show();
    }

    private void openEngineerDeviceImport() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_ENG_IMPORT);
        } catch (Exception e) {
            Toast.makeText(this, "File picker did not open", Toast.LENGTH_SHORT).show();
        }
    }

    private void importDevicesFromUri(Uri uri) {
        new Thread(() -> {
            int added = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new Exception("Could not open file");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                byte[] rawBytes = bos.toByteArray();
                DevStore ds = new DevStore(this);
                java.util.List<String> tokens = new java.util.ArrayList<>();
                if (rawBytes.length > 3 && rawBytes[0] == 'P' && rawBytes[1] == 'K') {
                    try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(rawBytes))) {
                        java.util.zip.ZipEntry ze;
                        while ((ze = zis.getNextEntry()) != null) {
                            if (!ze.getName().endsWith(".xml")) continue;
                            ByteArrayOutputStream xb = new ByteArrayOutputStream();
                            while ((n = zis.read(buf)) != -1) xb.write(buf, 0, n);
                            String xmlTxt = xb.toString("UTF-8").replaceAll("<[^>]+>", " ");
                            for (String tok : xmlTxt.split("[^A-Za-z0-9]+")) {
                                String r = Kind.extractRsn(tok);
                                if (!r.isEmpty()) tokens.add(r);
                            }
                        }
                    }
                } else {
                    String txt = new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8);
                    for (String tok : txt.split("[^A-Za-z0-9]+")) {
                        String r = Kind.extractRsn(tok);
                        if (!r.isEmpty()) tokens.add(r);
                    }
                }
                for (String rsn : tokens) {
                    String k = Kind.detectLearned(this, rsn);
                    if (k.isEmpty()) k = "IDU";
                    if (ds.add(k, rsn) > 0) added++;
                }
                if (added > 0) DevSync.push(this);
            } catch (Exception ex) {
                final String em = ex.getMessage();
                runOnUiThread(() -> Toast.makeText(this, "Import failed: " + em, Toast.LENGTH_LONG).show());
                return;
            }
            final int finalAdded = added;
            runOnUiThread(() -> {
                Toast.makeText(this, finalAdded + " devices imported to My Devices", Toast.LENGTH_LONG).show();
                load();
            });
        }).start();
    }

    private static final class MiniBarChart extends View {
        private float[] values = {0.42f, 0.58f, 0.35f, 0.65f, 0.48f, 0.78f, 0.38f, 0.32f, 0.40f, 0.55f, 0.88f, 0.62f};
        MiniBarChart(Context c) { super(c); }
        void setValues(float[] v) { if (v != null && v.length == 12) { values = v; invalidate(); } }
        @Override
        protected void onDraw(Canvas c) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0x66FFE4E6);
            float w = getWidth(), h = getHeight();
            float step = w / values.length;
            float bw = Math.max(5f, step * 0.46f);
            for (int i = 0; i < values.length; i++) {
                float bh = Math.max(12f, h * values[i]);
                float left = i * step + (step - bw) / 2f;
                c.drawRoundRect(new RectF(left, h - bh, left + bw, h), bw / 2f, bw / 2f, p);
            }
        }
    }

    private static final class RingGauge extends View {
        private String big = "0", sub = "matched";
        private float pct = 0f;
        RingGauge(Context c) { super(c); }
        void setData(String big, String sub, float pct) {
            this.big = big; this.sub = sub; this.pct = Math.max(0f, Math.min(1f, pct)); invalidate();
        }
        @Override
        protected void onDraw(Canvas c) {
            int size = Math.min(getWidth(), getHeight());
            float stroke = size * 0.11f;
            RectF r = new RectF(stroke, stroke, size - stroke, size - stroke);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setStyle(Paint.Style.STROKE);
            bg.setStrokeWidth(stroke);
            bg.setColor(0x33FFFFFF);
            c.drawArc(r, 0, 360, false, bg);

            Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            fg.setStyle(Paint.Style.STROKE);
            fg.setStrokeWidth(stroke);
            fg.setStrokeCap(Paint.Cap.ROUND);
            fg.setShader(new LinearGradient(0, 0, size, size, Color.WHITE, 0xFFFDE68A, Shader.TileMode.CLAMP));
            c.drawArc(r, -90, 360 * pct, false, fg);

            Paint t1 = new Paint(Paint.ANTI_ALIAS_FLAG);
            t1.setColor(Color.WHITE);
            t1.setTextAlign(Paint.Align.CENTER);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setTextSize(size * 0.28f);
            c.drawText(big, size / 2f, size * 0.54f, t1);

            Paint t2 = new Paint(Paint.ANTI_ALIAS_FLAG);
            t2.setColor(0xFFFEF3C7);
            t2.setTextAlign(Paint.Align.CENTER);
            t2.setTextSize(size * 0.13f);
            c.drawText(sub, size / 2f, size * 0.72f, t2);
        }
        @Override
        protected void onMeasure(int w, int h) {
            int d = (int) (112 * getResources().getDisplayMetrics().density);
            setMeasuredDimension(d, d);
        }
    }
}
