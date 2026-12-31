package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.ArrayList;

/**
 * होम स्क्रीन:
 *  - ऊपर फ़ोटो + नाम (फ़ोटो पर एक क्लिक = Profile; Profile के कोने में ⚙ = Data Sync / Backup / Update; फ़ोटो देर तक दबाओ = पूरा बैकअप)
 *  - मुख्य स्क्रीन को 2 बार नीचे खींचो (swipe down) = स्कैनर
 *  - कार्ड को देर तक दबाओ = उसी डेटा का Backup / Restore मेनू (All Devices में Delete All भी)
 *  - सर्च बॉक्स: एक टैप = नंबर टाइप करो (कीबोर्ड का Search दबाओ), डबल टैप या 📷 = स्कैनर
 *    नंबर तीनों ऐप (Red Data, Jio Customers, All Devices) के डेटा में ढूँढकर कार्ड दिखता है
 *  - तीन कार्ड: Red Data / Jio Customers / All Devices
 *  - WhatsApp Replies बटन: क्लिक = RepliesActivity, लॉन्ग प्रेस = EngineersActivity
 *  - WhatsApp ऑटो-सेंड बंद हो तभी चेतावनी दिखती है, चालू होते ही गायब
 */
public class HubActivity extends Activity {
    private TextView deviceBreakText;

    private ScrollView hubScroll;
    private TextView tvReplies, tvEng;
    private Map<String, byte[]> pendingFiles;
    static final int REQ_FULL_SAVE = 7201, REQ_FULL_OPEN = 7202;
    static final int REQ_PROFILE_CAM = 7211, REQ_PROFILE_GAL = 7212;
    private ImageView headerPhoto;
    private TextView headerWho;
    private ImageView profileDlgPhoto;
    private File pendingProfileCapture;
    private EditText etSearch;
    private boolean typing = false;
    private SearchBoxGestures searchGestures;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable round(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** हल्का ग्रेडिएंट + गोल कोने वाला मॉडर्न बटन-बैकग्राउंड */
    private GradientDrawable gradRound(int c1, int c2, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    // हेडर पर दिखने वाला नाम
    private String hubName() {
        String n = profilePrefs().getString("name", "").trim();
        return n.isEmpty() || n.equals("Tarsem ji") ? "Tarsem Jakhad" : n;
    }

    // अक्षर का साइज़ इतना रखो कि पूरी लाइन चौड़ाई में आ जाए
    private float fitText(TextView v, int width, float maxPx) {
        android.graphics.Paint p = new android.graphics.Paint(v.getPaint());
        p.setTextSize(100f);
        float size = Math.min(maxPx, 100f * width * 0.97f / Math.max(1f, p.measureText(v.getText().toString())));
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        return size;
    }

    // नीला -> बैंगनी -> गुलाबी रंग
    private void gradientText(TextView v, float width) {
        v.getPaint().setShader(new android.graphics.LinearGradient(0, 0, Math.max(1f, width), 0,
                new int[]{0xFF5CC8FF, 0xFFB38CFF, 0xFFFF7ADF}, null, android.graphics.Shader.TileMode.CLAMP));
        v.invalidate();
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, android.graphics.Typeface.BOLD);
        return v;
    }

    // margins in dp; w/h: pixels or MATCH_PARENT(-1) / WRAP_CONTENT(-2)
    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setBackgroundColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        hubScroll = sv;
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(outer);
        LinearLayout root = new LinearLayout(this);          // हेडर के नीचे का सारा हिस्सा
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), 0, dp(8), dp(8));

        // ---- सबसे ऊपर का हेडर (All Devices जैसा): फ़ोटो, नाम, Tarsem ji, Jio लोगो + मोबाइल, रेखा ----
        final LinearLayout headerCard = new LinearLayout(this);
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setBackground(glass(0xFF8B7FFF, 24));
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(dp(9), dp(9), dp(9), dp(9));         // बाईं, ऊपर, नीचे एक बराबर दूरी
        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setClipToOutline(true);
        photo.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12)); }
        });
        headerPhoto = photo;
        loadHeaderProfile();
        photo.setContentDescription("Profile photo");
        photo.setClickable(true);
        photo.setOnClickListener(v -> showProfile());          // फ़ोटो पर एक क्लिक = Profile
        photo.setOnLongClickListener(v -> { fullBackupMenu(); return true; });   // फ़ोटो देर तक दबाओ = पूरा बैकअप
        // फ़ोटो के चारों तरफ़ नीले-बैंगनी रंग की गोल किनारी
        android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
        GradientDrawable ringBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF5CC8FF, 0xFFC084FC});
        ringBg.setCornerRadius(dp(15));
        ring.setBackground(ringBg);
        android.widget.FrameLayout.LayoutParams photoLp = new android.widget.FrameLayout.LayoutParams(-1, -1);
        photoLp.setMargins(dp(3), dp(3), dp(3), dp(3));
        ring.addView(photo, photoLp);
        row1.addView(ring, new LinearLayout.LayoutParams(dp(132), -1));

        final LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setGravity(Gravity.CENTER_VERTICAL);
        final TextView brand1 = text("Mannat", 26, 0xFFB7A9FF, true);
        final TextView brand2 = text("Communication", 26, 0xFFB7A9FF, true);
        View divider = new View(this);
        divider.setBackgroundColor(0xFF3A3A52);
        final TextView who = text(hubName(), 22, Color.WHITE, true);
        headerWho = who;
        final TextView mobile = text("M: 9988863580", 20, 0xFFFFD97A, true);
        for (TextView t : new TextView[]{brand1, brand2, who, mobile}) {
            t.setMaxLines(1);
            t.setIncludeFontPadding(false);
        }
        names.addView(brand1, lp(-1, -2, 0, 0, 0, 0));
        names.addView(brand2, lp(-1, -2, 0, 4, 0, 0));
        names.addView(divider, lp(-1, dp(1), 0, 10, 0, 10));
        names.addView(who, lp(-1, -2, 0, 0, 0, 0));
        names.addView(mobile, lp(-1, -2, 0, 8, 0, 0));
        // कार्ड की चौड़ाई के हिसाब से अक्षर जितने बड़े आ सकें, उतने बड़े
        names.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            final int w = r - l;
            if (w <= 0 || w == or - ol) return;
            v.post(() -> {
                float big = fitText(brand2, w, dp(32));
                brand1.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, big);
                gradientText(brand1, brand2.getPaint().measureText("Communication"));
                gradientText(brand2, brand2.getPaint().measureText("Communication"));
                fitText(who, w, dp(24));
                fitText(mobile, w, dp(22));
            });
        });
        LinearLayout.LayoutParams np = lp(0, -1, 13, 0, 0, 0);
        np.weight = 1f;
        row1.addView(names, np);
        headerCard.addView(row1, new LinearLayout.LayoutParams(-1, -1));


        View line = new View(this);
        line.setBackgroundColor(0xFF2A2A33);
        headerCard.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hcp = new LinearLayout.LayoutParams(-1, 0, 1.12f);
        hcp.setMargins(dp(8), dp(6), dp(8), 0);
        outer.addView(headerCard, hcp);
        outer.addView(root, new LinearLayout.LayoutParams(-1, 0, 3.28f));

        // ---- सर्च / स्कैन बॉक्स ----
        LinearLayout sr = new LinearLayout(this);
        sr.setOrientation(LinearLayout.HORIZONTAL);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable srBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF2B2E7A, 0xFF5B3FD6});
        srBg.setCornerRadius(dp(24));
        srBg.setStroke(dp(2), 0xFFB7A9FF);
        sr.setBackground(srBg);
        // 🔍 बाईं तरफ़ (दबाने पर खोज); कैमरा आइकन और हिंट हटा दिए
        TextView go = text("🔍", 22, Color.WHITE, false);
        go.setPadding(dp(16), dp(6), dp(4), dp(6));
        go.setOnClickListener(v -> runSearch(etSearch.getText().toString()));
        sr.addView(go);
        etSearch = new SearchEditText(this);
        etSearch.setHint("Search records...");
        etSearch.setHintTextColor(0xFF9A9CB5);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(16);
        etSearch.setSingleLine(true);
        etSearch.setBackground(null);
        etSearch.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        etSearch.setPadding(dp(10), dp(7), dp(16), dp(7));
        etSearch.setOnEditorActionListener((tv, action, ev) -> {
            runSearch(etSearch.getText().toString());
            return true;
        });
        // एक टैप = स्कैनर; दो टैप = लिखो (नाम, मोबाइल, सीरियल, कुछ भी) और 🔎 दबाओ; एक Back = लिखना बंद
        searchGestures = SearchBoxGestures.attach(etSearch);
        sr.addView(etSearch, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(sr, lp(-1, -2, 0, 8, 0, 0));

        // ---- Red Data: contacts बटन धारियों के बीच ----
        LinearLayout.LayoutParams redParams = lp(-1, 0, 0, 8, 0, 0);
        redParams.weight = 1.15f;
        root.addView(makeRedDashboardCard(), redParams);

        // ---- Jio Customers और My Devices: दो लंबे बराबर कार्ड ----
        LinearLayout metricsRow = new LinearLayout(this);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setGravity(Gravity.FILL);
        LinearLayout.LayoutParams metricsParams = lp(-1, 0, 0, 8, 0, 0);
        metricsParams.weight = 1.75f;

        View jioCard = makeJioDashboardCard();
        LinearLayout.LayoutParams jcp = new LinearLayout.LayoutParams(0, -1, 1f);
        jcp.setMargins(0, 0, dp(5), 0);
        metricsRow.addView(jioCard, jcp);

        View devicesCard = makeDevicesDashboardCard();
        LinearLayout.LayoutParams dcp = new LinearLayout.LayoutParams(0, -1, 1f);
        dcp.setMargins(dp(5), 0, 0, 0);
        metricsRow.addView(devicesCard, dcp);
        root.addView(metricsRow, metricsParams);

        // ---- WhatsApp Replies: पूरी चौड़ाई, पतली ऊँचाई ----
        tvReplies = text("💬  WhatsApp Replies", 17, Color.WHITE, true);
        tvReplies.setGravity(Gravity.CENTER);
        tvReplies.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable rb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF20E58B, 0xFF009B59});
        rb.setCornerRadius(dp(26));
        rb.setStroke(dp(2), 0xFF8CFFC4);
        tvReplies.setBackground(rb);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            tvReplies.setElevation(dp(8));
            tvReplies.setOutlineSpotShadowColor(0xFF2ECC71);
            tvReplies.setOutlineAmbientShadowColor(0xFF2ECC71);
        }
        tvReplies.setOnClickListener(v -> startActivity(new Intent(this, RepliesActivity.class)));
        tvReplies.setOnLongClickListener(v -> {
            startActivity(new Intent(this, EngineersActivity.class));
            return true;
        });
        root.addView(tvReplies, lp(-1, dp(46), 0, 8, 0, 0));

        setContentView(sv);
        updateDashboardCounts();
        DiagnosticsShortcut.attach(this);
        SyncManager.get(this).addUiListener(syncRefresh);
        SyncManager.get(this).startIfConfigured();          // पहले से जुड़ा हो तो चुपचाप चालू
        handleLaunchIntent(getIntent());
        AppUpdater.check(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    // दूसरी स्क्रीन (Jio / All Devices) से नीचे swipe करने पर यहाँ आकर सीधे स्कैनर खुलता है
    private void handleLaunchIntent(Intent in) {
        if (in != null && in.getBooleanExtra("scan_now", false)) {
            in.removeExtra("scan_now");
            getWindow().getDecorView().post(this::scan);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppUpdater.onResume(this);
        WhatsAppSendService.appVisible = false;
        if (searchGestures != null) searchGestures.reset();       // दूसरी स्क्रीन से लौटे: फिर एक टैप = स्कैनर
        refreshCounts();
        watchPendingEngineers();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (searchGestures != null) searchGestures.reset();
        if (engPendingReg != null) { engPendingReg.remove(); engPendingReg = null; }
    }

    private com.google.firebase.firestore.ListenerRegistration engPendingReg;
    private int lastPending = -1;

    /** नए साइन-अप या दोबारा अप्रूवल माँगने वालों पर संदेश (Engineers अब WhatsApp Replies लॉन्ग-प्रेस से खुलता है) */
    private void watchPendingEngineers() {
        if (engPendingReg != null) return;
        final SyncManager sm = SyncManager.get(this);
        if (!sm.engineersReady()) return;
        engPendingReg = sm.workspaceCol("engineers").whereEqualTo("approved", false).addSnapshotListener((snap, err) -> {
            if (err != null || snap == null) return;
            int n = snap.size();
            if (tvEng != null) {
                tvEng.setText(n > 0 ? "👷  Engineers  •  🔔 " + n + " waiting for approval" : "👷  Engineers");
            }
            if (lastPending >= 0 && n > lastPending) {
                Toast.makeText(this, "🔔 नया इंजीनियर अप्रूवल माँग रहा है", Toast.LENGTH_LONG).show();
            }
            lastPending = n;
        });
    }

    // एक Back: लिखने का मोड बंद (ऐप बंद नहीं होता); दूसरा Back: ऐप बंद
    @Override
    public void onBackPressed() {
        if (searchGestures != null && searchGestures.exitIfTyping()) return;
        super.onBackPressed();
    }

    // ---------- मुख्य स्क्रीन को 2 बार नीचे खींचो (swipe down) = स्कैनर ----------
    private final DoubleSwipe doubleSwipe = new DoubleSwipe(() -> { hideKeyboard(); scan(); });

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (hubScroll != null) doubleSwipe.onTouch(ev, true, !hubScroll.canScrollVertically(-1), dp(110));
        return super.dispatchTouchEvent(ev);
    }

    // ---------- कार्ड को देर तक दबाओ: Backup / Restore मेनू ----------
    // कार्ड को देर तक दबाओ: सिर्फ़ दो बटन (Share Excel, Import), एक ही लाइन में
    private void excelSheet(final String title, final Class<?> target) {
        final String scope = target == RedDataActivity.class ? "RED" : target == JioActivity.class ? "JIO" : "DEV";
        ExcelPairSheet.show(this, title, "Excel", () -> openExcel(target, "share"), () -> openExcel(target, "import"),
                () -> CleanEntry.tools(this, scope));
    }

    private void phoneBookSheet() {
        ExcelPairSheet.show(this, "Phone Book", "Contacts", null, null, () -> CleanEntry.tools(this, "BOOK"));
    }

    private void openExcel(Class<?> target, String action) {
        Intent i = new Intent(this, target);
        i.putExtra("excel_action", action);
        startActivity(i);
    }

    private void openShare(Class<?> target) {
        Intent i = new Intent(this, target);
        i.putExtra("open_share", true);              // उसी डेटा की Backup / Import शीट सीधे खुलती है
        startActivity(i);
    }

    // ---------- All Devices कार्ड पर देर तक दबाओ: Export / Import / Delete All की सुंदर शीट ----------
    private void devicesMenu() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(10), dp(20), dp(24));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF161728);
        bg.setCornerRadius(dp(34));
        bg.setStroke(dp(1), 0xFF3A3D5C);
        sheet.setBackground(bg);

        View handle = new View(this);
        handle.setBackground(round(0xFF5A5C78, 4));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(44), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle, hp);

        sheet.addView(text("All Devices", 30, Color.WHITE, true), lp(-2, -2, 2, 22, 0, 0));
        sheet.addView(text(UnifiedSearch.countDevices(this) + " devices", 16, 0xFF9A9CB5, false), lp(-2, -2, 2, 4, 0, 12));

        sheet.addView(devAction("⬆", "Export (Backup)", "Save all devices to a file",
                0xFF7B6CFF, 0xFF00C0FF, 0xFF4B5CFF, () -> { dlg.dismiss(); openDevices("backup"); }), lp(-1, dp(92), 0, 12, 0, 0));
        sheet.addView(devAction("⬇", "Import (Restore)", "Load devices from a file",
                0xFF00C98D, 0xFF3DE07B, 0xFF00A870, () -> { dlg.dismiss(); openDevices("restore"); }), lp(-1, dp(92), 0, 12, 0, 0));
        sheet.addView(devAction("🗑", "Delete All", "Remove every device",
                0xFFFF3D5A, 0xFFFF8A2B, 0xFFE0243F, () -> { dlg.dismiss(); openDevices("delete_all"); }), lp(-1, dp(92), 0, 12, 0, 0));

        TextView close = text("Close", 19, Color.WHITE, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(round(0xFF2F3150, 22));
        close.setOnClickListener(v -> dlg.dismiss());
        sheet.addView(close, lp(-1, dp(56), 0, 16, 0, 0));

        dlg.setContentView(sheet);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void openDevices(String action) {
        Intent i = new Intent(this, DevicesActivity.class);
        i.putExtra("dev_action", action);
        startActivity(i);
    }

    // रंगीन ग्रेडिएंट पट्टी: सफ़ेद गोल आइकन + मोटा नाम + छोटा विवरण + ›
    private View devAction(String icon, String title, String sub, int c1, int c2, int iconColor, final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(28));
        row.setBackground(g);

        TextView ic = new TextView(this);
        ic.setText(icon);
        ic.setTextSize(24);
        ic.setTextColor(iconColor);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(round(Color.WHITE, 40));
        row.addView(ic, new LinearLayout.LayoutParams(dp(58), dp(58)));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(title, 22, Color.WHITE, true));
        tx.addView(text(sub, 15, 0xFFEAF6FF, false), lp(-2, -2, 0, 2, 0, 0));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = dp(16);
        row.addView(tx, tp);

        row.addView(text("›", 34, Color.WHITE, true));
        row.setClickable(true);
        row.setOnClickListener(v -> onTap.run());
        return row;
    }

    // ---------- सब फ़ोन में एक जैसा डेटा (Sync) ----------
    private final Runnable syncRefresh = this::refreshCounts;

    @Override
    protected void onDestroy() {
        SyncManager.get(this).removeUiListener(syncRefresh);
        super.onDestroy();
    }

    private EditText syncField(LinearLayout box, String label, boolean password) {
        int color = label.equals("Email") ? 0xFF38BDF8 : password ? 0xFFF472B6 : 0xFFFACC15;
        box.addView(text(label, 13, color, true), lp(-2, -2, 4, 12, 0, 4));
        EditText e = new EditText(this);
        e.setTextColor(color);
        GradientDrawable fieldBg = round(0xFF000000, 14);
        fieldBg.setStroke(dp(1), color);
        e.setBackground(fieldBg);
        e.setPadding(dp(14), dp(11), dp(14), dp(11));
        e.setSingleLine(true);
        e.setInputType(password
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        box.addView(e, lp(-1, -2, 0, 2, 0, 0));
        return e;
    }

    private void syncDialog() {
        final SyncManager sm = SyncManager.get(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(14));

        if (sm.isConfigured()) {
            sm.syncNow();
            Toast.makeText(this, "Syncing data...", Toast.LENGTH_SHORT).show();
            return;
        }

        box.addView(text("🔐  Login", 22, 0xFFF472B6, true), lp(-2, -2, 2, 0, 0, 0));
        final EditText email = syncField(box, "Email", false);
        final EditText pass = syncField(box, "Password", true);
        final EditText ws = syncField(box, "Workspace ID", false);
        ws.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        ws.setText("MANNAT_MUNAK_SHARED");

        TextView btnLogin = text("Login", 16, Color.WHITE, true);
        btnLogin.setGravity(Gravity.CENTER);
        btnLogin.setPadding(dp(16), dp(14), dp(16), dp(14));
        btnLogin.setBackground(round(0xFF2ECC71, 14));
        box.addView(btnLogin, lp(-1, -2, 0, 16, 0, 10));

        TextView btnSyncPull = text("Data Sync", 16, Color.WHITE, true);
        btnSyncPull.setGravity(Gravity.CENTER);
        btnSyncPull.setPadding(dp(16), dp(14), dp(16), dp(14));
        btnSyncPull.setBackground(round(0xFF3B82F6, 14));
        box.addView(btnSyncPull, lp(-1, -2, 0, 0, 0, 0));
        TextView btnForgot = text("Forgot Password", 15, Color.WHITE, true);
        btnForgot.setGravity(Gravity.CENTER);
        btnForgot.setPadding(dp(16), dp(12), dp(16), dp(12));
        btnForgot.setBackground(round(0xFFF59E0B, 14));
        box.addView(btnForgot, lp(-1, -2, 0, 10, 0, 0));

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .create();
        final View.OnClickListener go = v -> {
            final boolean upload = (v == btnLogin);
            final String em = email.getText().toString().trim();
            final String pw = pass.getText().toString();
            final String wsId = ws.getText().toString().trim();
            if (em.isEmpty() || pw.isEmpty()) {
                Toast.makeText(this, "Enter email and password", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!wsId.isEmpty() && !SyncManager.validWorkspace(wsId)) {
                Toast.makeText(this, "Invalid Workspace ID", Toast.LENGTH_LONG).show();
                return;
            }
            startSync(dlg, em, pw, wsId, upload);
        };
        ScrollView loginScroll = new ScrollView(this);
        loginScroll.addView(box);
        dlg.setView(loginScroll);
        GradientDrawable loginBg = round(0xFF000000, 26);
        loginBg.setStroke(dp(2), Color.WHITE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(loginBg);
        dlg.show();
        btnLogin.setOnClickListener(go);
        btnSyncPull.setOnClickListener(go);
        btnForgot.setOnClickListener(v -> {
            final String em = email.getText().toString().trim();
            if (em.isEmpty()) {
                Toast.makeText(this, "पहले Email लिखें", Toast.LENGTH_SHORT).show();
                return;
            }
            final AlertDialog w = waitDialog("पासवर्ड रीसेट लिंक भेजा जा रहा है...");
            sm.sendPasswordReset(em, err -> {
                w.dismiss();
                if (err == null) {
                    new AlertDialog.Builder(this)
                            .setTitle("रीसेट लिंक भेजा गया")
                            .setMessage("लिंक इस ईमेल पर भेजा गया है:\n" + em)
                            .setPositiveButton("OK", null).show();
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle("रीसेट नहीं हो सका")
                            .setMessage(err)
                            .setPositiveButton("OK", null).show();
                }
            });
        });
    }

    private void startSync(final AlertDialog form, String em, String pw, String wsId, boolean upload) {
        final AlertDialog wait = waitDialog(upload ? "डेटा क्लाउड में भेजा जा रहा है...\n(पहली बार में कुछ मिनट लग सकते हैं)" : "क्लाउड से डेटा लाया जा रहा है...");
        SyncManager.get(this).connect(em, pw, wsId, upload, error -> {
            wait.dismiss();
            if (error == null) {
                form.dismiss();
                refreshCounts();
                new AlertDialog.Builder(this).setTitle("Sync चालू").setMessage("अब इस फ़ोन का बदलाव बाक़ी फ़ोन में और उनका बदलाव यहाँ अपने-आप आएगा।")
                        .setPositiveButton("OK", null).show();
            } else {
                new AlertDialog.Builder(this).setTitle("Sync नहीं जुड़ा").setMessage(error).setPositiveButton("OK", null).show();
            }
        });
    }

    // ================= Profile (फ़ोटो पर एक क्लिक) =================
    private android.content.SharedPreferences profilePrefs() {
        return getSharedPreferences("hub_profile", MODE_PRIVATE);
    }

    private File profilePhotoFile() { return new File(getFilesDir(), "profile_photo.jpg"); }

    /** हेडर की गोल फ़ोटो: सेव की हुई प्रोफ़ाइल फ़ोटो (चेहरे वाला ऊपरी हिस्सा) या पुरानी फ़ोटो */
    private void loadHeaderProfile() {
        if (headerPhoto == null) return;
        File f = profilePhotoFile();
        if (f.exists() && f.length() > 0) {
            try {
                Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) {
                    int w = bm.getWidth(), h = bm.getHeight();
                    // फ़ोटो को पहले चौकोर नहीं काटते; CENTER_CROP खुद फ़्रेम के हिसाब से लगाएगा
                    headerPhoto.setImageBitmap(bm);
                    return;
                }
            } catch (Throwable ignored) { }
        }
        headerPhoto.setImageResource(R.drawable.owner_photo);
    }

    private void loadDialogPhoto(ImageView iv) {
        File f = profilePhotoFile();
        if (f.exists() && f.length() > 0) {
            try {
                Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) { iv.setImageBitmap(bm); return; }
            } catch (Throwable ignored) { }
        }
        iv.setImageResource(R.drawable.owner_photo);
    }

    private EditText profileField(LinearLayout box, String label, String value, int inputType) {
        box.addView(text(label, 12, 0xFF8A8DA3, true), lp(-2, -2, 6, 12, 0, 0));
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        e.setInputType(inputType);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF6B6E85);
        e.setTextSize(16);
        e.setPadding(dp(14), dp(11), dp(14), dp(11));
        GradientDrawable bg = round(0xFF11121C, 16);
        bg.setStroke(dp(1), 0xFF4A4F85);
        e.setBackground(bg);
        box.addView(e, lp(-1, -2, 0, 4, 0, 0));
        return e;
    }

    private void showProfile() {
        final SyncManager sm = SyncManager.get(this);
        final android.content.SharedPreferences pp = profilePrefs();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(18));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(0xFF0A0A10);
        cBg.setCornerRadius(dp(30));
        cBg.setStroke(dp(1), 0xFF4A4F85);
        card.setBackground(cBg);

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        // ऊपर: नाम-पट्टी और दाएँ कोने में सेटिंग (⚙)
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text("👤  Profile", 22, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView gear = text("⚙", 26, Color.WHITE, false);
        gear.setGravity(Gravity.CENTER);
        gear.setBackground(round(0xFF1B1D33, 20));
        gear.setOnClickListener(v -> showSettings(dlg));
        top.addView(gear, new LinearLayout.LayoutParams(dp(42), dp(42)));
        card.addView(top, lp(-1, -2, 0, 0, 0, 8));

        // फ़ोटो (पूरी चुनी हुई तस्वीर दिखती है) - छूने पर बदलो
        ImageView pv = new ImageView(this);
        pv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pv.setClipToOutline(true);
        pv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(22)); }
        });
        loadDialogPhoto(pv);
        profileDlgPhoto = pv;
        pv.setOnClickListener(v -> PhotoSourceDialog.show(this, this::profileCamera, this::profileGallery));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(120), dp(160));
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(pv, plp);
        TextView ph = text("फ़ोटो बदलने के लिए फ़ोटो पर टैप करें", 12, 0xFF8A8DA3, false);
        ph.setGravity(Gravity.CENTER);
        card.addView(ph, lp(-1, -2, 0, 6, 0, 2));

        final EditText eName = profileField(card, "नाम", hubName(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eFather = profileField(card, "पिता का नाम", pp.getString("father", ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText eVillage = profileField(card, "गाँव", pp.getString("village", ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        eName.setHint("नाम"); eFather.setHint("पिता का नाम"); eVillage.setHint("गाँव");
        // लिखते ही सेव, ताकि ऐप बंद होने पर भी न मिटे
        final EditText[] who = {eName, eFather, eVillage};
        final String[] keys = {"name", "father", "village"};
        for (int i = 0; i < who.length; i++) {
            final String key = keys[i];
            who[i].addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    pp.edit().putString(key, s.toString().trim()).apply();
                }
            });
        }

        TextView btnReset = text("🔑  Reset Password", 16, Color.WHITE, true);
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setPadding(dp(16), dp(14), dp(16), dp(14));
        btnReset.setBackground(gradRound(0xFFFBBF24, 0xFFD97706, 18));
        card.addView(btnReset, lp(-1, -2, 0, 18, 0, 0));

        final boolean connected = sm.isConfigured();
        TextView btnLogout = text(connected ? "🚪  Logout" : "🔐  Login", 16, Color.WHITE, true);
        btnLogout.setGravity(Gravity.CENTER);
        btnLogout.setPadding(dp(16), dp(14), dp(16), dp(14));
        btnLogout.setBackground(connected ? gradRound(0xFFEF4444, 0xFFB91C1C, 18) : gradRound(0xFF22C55E, 0xFF15803D, 18));
        card.addView(btnLogout, lp(-1, -2, 0, 10, 0, 0));

        TextView note = text("बदलाव अपने-आप सेव होते हैं", 11, 0xFF6B6E85, false);
        note.setGravity(Gravity.CENTER);
        card.addView(note, lp(-1, -2, 0, 10, 0, 0));

        btnReset.setOnClickListener(v -> {
            String em = sm.email();
            if (em == null || em.trim().isEmpty()) {
                com.google.firebase.auth.FirebaseUser u = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
                em = (u != null && u.getEmail() != null) ? u.getEmail() : "";
            }
            final String target = em.trim();
            if (target.isEmpty()) {
                Toast.makeText(this, "पहले Login करें", Toast.LENGTH_SHORT).show();
                return;
            }
            final AlertDialog w = waitDialog("पासवर्ड रीसेट लिंक भेजा जा रहा है...");
            sm.sendPasswordReset(target, err -> {
                w.dismiss();
                new AlertDialog.Builder(this)
                        .setTitle(err == null ? "रीसेट लिंक भेजा गया" : "रीसेट नहीं हो सका")
                        .setMessage(err == null ? "लिंक इस ईमेल पर भेजा गया है:\n" + target : err)
                        .setPositiveButton("OK", null).show();
            });
        });
        btnLogout.setOnClickListener(v -> {
            dlg.dismiss();
            if (connected) {
                sm.disconnect();
                Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show();
            } else {
                syncDialog();
            }
        });

        dlg.setOnDismissListener(d -> {                       // बंद होते ही नाम / पिता / गाँव सेव
            pp.edit().putString("name", eName.getText().toString().trim())
                    .putString("father", eFather.getText().toString().trim())
                    .putString("village", eVillage.getText().toString().trim()).apply();
            if (headerWho != null) {
                String n = eName.getText().toString().trim();
                headerWho.setText(hubName());
                fitText(headerWho, headerWho.getWidth(), dp(24));
            }
            profileDlgPhoto = null;
        });

        ScrollView psv = new ScrollView(this);
        psv.setVerticalScrollBarEnabled(false);
        psv.addView(card);
        dlg.setContentView(psv);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), WindowManager.LayoutParams.WRAP_CONTENT);
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        dlg.show();
    }

    /** ⚙ सेटिंग: Data Sync, Backup / Restore (Import - Export), Check for Update */
    private void showSettings(final Dialog profileDlg) {
        final SyncManager sm = SyncManager.get(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0A0A10);
        bg.setCornerRadius(dp(28));
        bg.setStroke(dp(1), 0xFF4A4F85);
        box.setBackground(bg);
        box.addView(text("⚙  Settings", 21, Color.WHITE, true), lp(-2, -2, 2, 0, 0, 10));
        if (sm.isConfigured()) {
            String em = sm.email();
            if (em != null && !em.trim().isEmpty()) box.addView(text("Account: " + em.trim(), 12, 0xFF8A8DA3, false), lp(-2, -2, 2, 0, 0, 8));
        }

        TextView bSync = text("🔁  Data Sync", 16, Color.WHITE, true);
        bSync.setGravity(Gravity.CENTER);
        bSync.setPadding(dp(16), dp(14), dp(16), dp(14));
        bSync.setBackground(gradRound(0xFF3B82F6, 0xFF1D4ED8, 18));
        box.addView(bSync, lp(-1, -2, 0, 4, 0, 10));
        TextView bBackup = text("💾  Import / Export", 16, Color.WHITE, true);
        bBackup.setGravity(Gravity.CENTER);
        bBackup.setPadding(dp(16), dp(14), dp(16), dp(14));
        bBackup.setBackground(gradRound(0xFF22C55E, 0xFF15803D, 18));
        box.addView(bBackup, lp(-1, -2, 0, 0, 0, 10));
        TextView bUpd = text("🔄  Check for Update", 16, Color.WHITE, true);
        bUpd.setGravity(Gravity.CENTER);
        bUpd.setPadding(dp(16), dp(14), dp(16), dp(14));
        bUpd.setBackground(gradRound(0xFF8B5CF6, 0xFF6D28D9, 18));
        box.addView(bUpd, lp(-1, -2, 0, 0, 0, 0));

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.88f), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        bSync.setOnClickListener(v -> { d.dismiss(); profileDlg.dismiss(); syncDialog(); });
        bBackup.setOnClickListener(v -> { d.dismiss(); profileDlg.dismiss(); fullBackupMenu(); });
        bUpd.setOnClickListener(v -> { d.dismiss(); profileDlg.dismiss(); AppUpdater.check(this, true); });
        d.show();
    }

    // ---- प्रोफ़ाइल फ़ोटो: कैमरा / गैलरी -> क्रॉप (3:4) -> सेव ----
    private void profileGallery() {
        try {
            Intent photos = new Intent(Intent.ACTION_GET_CONTENT);
            photos.setType("image/*");
            photos.setPackage("com.google.android.apps.photos");
            try { startActivityForResult(photos, REQ_PROFILE_GAL); return; } catch (Exception ignored) { }
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "फ़ोटो चुनिए"), REQ_PROFILE_GAL);
        } catch (Exception e) {
            Toast.makeText(this, "गैलरी नहीं खुल पाई", Toast.LENGTH_SHORT).show();
        }
    }

    private void profileCamera() {
        try {
            File dir = new File(getCacheDir(), "photo_tmp");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "profile_capture_" + System.currentTimeMillis() + ".jpg");
            pendingProfileCapture = f;
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, REQ_PROFILE_CAM);
        } catch (Exception e) {
            Toast.makeText(this, "कैमरा नहीं खुल पाया", Toast.LENGTH_SHORT).show();
        }
    }

    private void profileFromGallery(Uri uri) {
        try {
            File dir = new File(getCacheDir(), "photo_tmp");
            if (!dir.exists()) dir.mkdirs();
            File tmp = new File(dir, "profile_pick_" + System.currentTimeMillis() + ".jpg");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new java.io.IOException("फ़ोटो नहीं खुल पाई");
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            cropProfile(tmp);
        } catch (Exception e) {
            Toast.makeText(this, "फ़ोटो नहीं खुल पाई: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void cropProfile(final File src) {
        PhotoCropDialog.show(this, src, bmp -> {
            try (FileOutputStream out = new FileOutputStream(profilePhotoFile())) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
            } catch (Exception e) {
                Toast.makeText(this, "फ़ोटो सेव नहीं हुई: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            src.delete();
            loadHeaderProfile();
            if (profileDlgPhoto != null) loadDialogPhoto(profileDlgPhoto);
            Toast.makeText(this, "प्रोफ़ाइल फ़ोटो बदल गई", Toast.LENGTH_SHORT).show();
        });
    }

    // ---------- तीनों का एक ही बैकअप फ़ाइल (ZIP) ----------
    private String fullName() {
        return "Mannat_Full_Backup_" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(new Date()) + ".mhb";
    }

    private AlertDialog waitDialog(String msg) {
        return new AlertDialog.Builder(this).setMessage(msg).setCancelable(false).show();
    }

    private void fullBackupMenu() {
        ExcelPairSheet.show(this, "Backup  •  Red Data + Jio + All Devices + Phone Book", "Photos included",
                "📤", "Share", "Backup file", "📥", "Import", "Restore",
                this::fullShare, this::fullPick);
    }

    private void fullShare() {
        final AlertDialog wait = waitDialog("Backup बन रहा है...");
        new Thread(() -> {
            try {
                byte[] zip = FullBackup.buildEncrypted(this);
                File dir = new File(getCacheDir(), "share");
                if (!dir.exists()) dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File o : old) if (o.getName().endsWith(".zip") || o.getName().endsWith(".mhb")) o.delete();
                File f = new File(dir, fullName());
                try (FileOutputStream out = new FileOutputStream(f)) { out.write(zip); }
                runOnUiThread(() -> {
                    wait.dismiss();
                    Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("application/octet-stream");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.setClipData(android.content.ClipData.newRawUri("backup", uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "Share backup file"));
                });
            } catch (Exception e) {
                runOnUiThread(() -> { wait.dismiss(); Toast.makeText(this, "Backup नहीं बना: " + e.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    private void fullSave() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, fullName());
        try { startActivityForResult(i, REQ_FULL_SAVE); }
        catch (Exception e) { Toast.makeText(this, "Save window नहीं खुली", Toast.LENGTH_SHORT).show(); }
    }

    private void fullPick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_FULL_OPEN); }
        catch (Exception e) { Toast.makeText(this, "File picker नहीं खुला", Toast.LENGTH_SHORT).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PROFILE_CAM) {
            File f = pendingProfileCapture;
            pendingProfileCapture = null;
            if (res == RESULT_OK && f != null && f.exists()) cropProfile(f);
            else if (f != null) f.delete();
            return;
        }
        if (req == REQ_PROFILE_GAL) {
            if (res == RESULT_OK && data != null && data.getData() != null) profileFromGallery(data.getData());
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (req == REQ_FULL_SAVE) {
            final AlertDialog wait = waitDialog("Backup बन रहा है...");
            new Thread(() -> {
                try {
                    byte[] zip = FullBackup.buildEncrypted(this);
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new Exception("फ़ाइल खुली नहीं");
                        out.write(zip);
                    }
                    runOnUiThread(() -> { wait.dismiss(); Toast.makeText(this, "Backup सेव हो गया", Toast.LENGTH_LONG).show(); });
                } catch (Exception e) {
                    runOnUiThread(() -> { wait.dismiss(); Toast.makeText(this, "Backup नहीं बना: " + e.getMessage(), Toast.LENGTH_LONG).show(); });
                }
            }).start();
        } else if (req == REQ_FULL_OPEN) {
            final AlertDialog wait = waitDialog("फ़ाइल पढ़ी जा रही है...");
            new Thread(() -> {
                try {
                    byte[] zip;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new Exception("फ़ाइल खुली नहीं");
                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                        zip = b.toByteArray();
                    }
                    final Map<String, byte[]> files = FullBackup.readAny(zip);
                    runOnUiThread(() -> { wait.dismiss(); pendingFiles = files; askRestoreMode(); });
                } catch (Exception e) {
                    runOnUiThread(() -> { wait.dismiss(); Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show(); });
                }
            }).start();
        }
    }

    private void askRestoreMode() {
        if (pendingFiles == null) return;
        new AlertDialog.Builder(this)
                .setTitle("इस बैकअप में है")
                .setMessage(FullBackup.describe(pendingFiles)
                        + "\n\nनए फ़ोन के लिए \"सब बदलो\" चुनिए: इस फ़ोन का Red Data, Jio और All Devices मिटकर इसी बैकअप जैसा हो जाएगा।"
                        + "\n\"सिर्फ़ नया जोड़ो\": आपका मौजूदा डेटा वैसा ही रहेगा, बैकअप से सिर्फ़ जो नहीं हैं वो जुड़ेंगे।")
                .setPositiveButton("सिर्फ़ नया जोड़ो", (d, w) -> runRestore(false))
                .setNeutralButton("सब बदलो", (d, w) -> runRestore(true))
                .setNegativeButton("Cancel", (d, w) -> pendingFiles = null)
                .show();
    }

    private void runRestore(final boolean replace) {
        final Map<String, byte[]> files = pendingFiles;
        pendingFiles = null;
        if (files == null) return;
        final AlertDialog wait = waitDialog("डेटा वापस लाया जा रहा है...");
        new Thread(() -> {
            try {
                final String summary = FullBackup.restore(this, files, replace);
                runOnUiThread(() -> {
                    wait.dismiss();
                    refreshCounts();
                    new AlertDialog.Builder(this).setTitle("Restore पूरा").setMessage(summary)
                            .setPositiveButton("OK", null).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> { wait.dismiss(); Toast.makeText(this, "Restore नहीं हुआ: " + e.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    private void hideKeyboard() {
        if (searchGestures != null) {
            searchGestures.exitTyping();
        } else {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private final TextView[] cardSubs = new TextView[4]; // पुराने डायलॉग/काउंट कोड के साथ संगत
    private TextView redCountText, redTotalText, jioCountText, jioReminderText;
    private TextView deviceTotalText, iduValueText, stbValueText, oduValueText;
    private android.widget.ProgressBar iduProgress, stbProgress, oduProgress;
    private RingProgressView jioRing;
    private volatile boolean pbSyncing = false;

    // गहरा काँच जैसा पैनल, रंगीन चमकती किनारी
    private GradientDrawable glass(int border, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1E1F2C, 0xFF14151D});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(2), border);
        return g;
    }


    // Dashboard कार्ड का साझा चमकदार बैकग्राउंड
    private GradientDrawable dashboardBg(int start, int end, int stroke) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{start, end});
        d.setCornerRadius(dp(25));
        d.setStroke(dp(2), stroke);
        return d;
    }

    private View makeRedDashboardCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(10), dp(12), dp(10));
        card.setBackground(dashboardBg(0xFFFF174D, 0xFF97002F, 0xFFFF6B9B));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            card.setElevation(dp(8));
            card.setOutlineSpotShadowColor(0xFFFF315F);
        }

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, -1, 1.08f);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView book = text("▤", 23, Color.WHITE, true);
        heading.addView(book, lp(-2, -2, 0, 0, 8, 0));
        heading.addView(text("Red Data", 22, Color.WHITE, true));
        left.addView(heading, lp(-1, -2, 0, 0, 0, 0));

        redCountText = text("0", 54, Color.WHITE, true);
        redCountText.setIncludeFontPadding(false);
        left.addView(redCountText, lp(-1, -2, 0, 4, 0, 0));
        TextView customers = text("customers", 18, Color.WHITE, true);
        left.addView(customers, lp(-1, -2, 0, 0, 0, 0));

        View divider = new View(this);
        divider.setBackgroundColor(0x99FFFFFF);
        left.addView(divider, lp(-1, dp(1), 0, 8, 0, 5));
        redTotalText = text("All Devices 10,158", 16, Color.WHITE, true);
        redTotalText.setSingleLine(true);
        redTotalText.setIncludeFontPadding(false);
        left.addView(redTotalText, lp(-1, -2, 0, 0, 0, 0));

        card.addView(left, leftParams);

        android.widget.FrameLayout stripeArea = new android.widget.FrameLayout(this);
        LinearLayout stripes = new LinearLayout(this);
        stripes.setOrientation(LinearLayout.HORIZONTAL);
        stripes.setGravity(Gravity.CENTER);
        for (int i = 0; i < 9; i++) {
            View stripe = new View(this);
            GradientDrawable sd = new GradientDrawable();
            sd.setColor(0x66FFD1DE);
            sd.setCornerRadius(dp(5));
            stripe.setBackground(sd);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(6), dp(142));
            sp.setMargins(dp(2), 0, dp(2), 0);
            stripes.addView(stripe, sp);
        }
        android.widget.FrameLayout.LayoutParams stripesParams =
                new android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        stripeArea.addView(stripes, stripesParams);

        TextView contacts = text("Contacts", 17, Color.WHITE, true);
        contacts.setGravity(Gravity.CENTER);
        contacts.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable contactBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF8B32FF, 0xFF3B00B8});
        contactBg.setCornerRadius(dp(24));
        contactBg.setStroke(dp(2), 0xFFC49AFF);
        contacts.setBackground(contactBg);
        android.widget.FrameLayout.LayoutParams contactParams =
                new android.widget.FrameLayout.LayoutParams(dp(112), dp(40), Gravity.CENTER);
        stripeArea.addView(contacts, contactParams);
        contacts.setOnClickListener(v -> startActivity(new Intent(this, PhoneBookActivity.class)));
        LinearLayout.LayoutParams stripeLp = new LinearLayout.LayoutParams(0, -1, 0.92f);
        stripeLp.setMargins(dp(4), 0, 0, 0);
        card.addView(stripeArea, stripeLp);

        card.setOnClickListener(v -> startActivity(new Intent(this, RedDataActivity.class)));
        card.setOnLongClickListener(v -> {
            excelSheet("Red Data", RedDataActivity.class);
            return true;
        });
        return card;
    }

    private View makeJioDashboardCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(8), dp(12), dp(8), dp(10));
        card.setBackground(dashboardBg(0xFFD97706, 0xFF7C350F, 0xFFFFD98A));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            card.setElevation(dp(8));
            card.setOutlineSpotShadowColor(0xFFFFB84D);
            card.setOutlineAmbientShadowColor(0xFFFFB84D);
        }

        TextView title = text("✓  Jio Customers", 19, Color.WHITE, true);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        card.addView(title, lp(-1, -2, 0, 0, 0, 2));

        android.widget.FrameLayout ringFrame = new android.widget.FrameLayout(this);
        jioRing = new RingProgressView(this);
        ringFrame.addView(jioRing, new android.widget.FrameLayout.LayoutParams(-1, -1));
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        jioCountText = text("0", 38, Color.WHITE, true);
        jioCountText.setGravity(Gravity.CENTER);
        jioCountText.setIncludeFontPadding(false);
        center.addView(jioCountText, lp(-1, -2, 0, 0, 0, 0));
        TextView customerLabel = text("customers", 11, Color.WHITE, true);
        customerLabel.setGravity(Gravity.CENTER);
        center.addView(customerLabel, lp(-1, -2, 0, 0, 0, 0));
        ringFrame.addView(center, new android.widget.FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams ringLp = new LinearLayout.LayoutParams(dp(142), 0, 1f);
        ringLp.gravity = Gravity.CENTER;
        ringLp.setMargins(0, dp(3), 0, dp(3));
        card.addView(ringFrame, ringLp);

        View divider = new View(this);
        divider.setBackgroundColor(0xAAFFFFFF);
        card.addView(divider, lp(-1, dp(1), 0, 2, 0, 5));
        jioReminderText = text("Jio New Customer", 17, 0xFFFFE27A, true);
        jioReminderText.setGravity(Gravity.CENTER);
        jioReminderText.setSingleLine(true);
        card.addView(jioReminderText, lp(-1, -2, 0, 0, 0, 0));

        card.setOnClickListener(v -> startActivity(new Intent(this, JioActivity.class)));
        card.setOnLongClickListener(v -> {
            excelSheet("Jio Customers", JioActivity.class);
            return true;
        });
        return card;
    }

    private View makeDevicesDashboardCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(9), dp(12), dp(9), dp(10));
        card.setBackground(dashboardBg(0xFF059669, 0xFF064E3B, 0xFF8CFFD0));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            card.setElevation(dp(8));
            card.setOutlineSpotShadowColor(0xFF34FFB0);
            card.setOutlineAmbientShadowColor(0xFF34FFB0);
        }

        TextView title = text("▤  My Devices", 20, Color.WHITE, true);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        card.addView(title, lp(-1, -2, 0, 0, 0, 2));

        deviceTotalText = text("0", 42, Color.WHITE, true);
        deviceTotalText.setGravity(Gravity.START);
        deviceTotalText.setIncludeFontPadding(false);
        card.addView(deviceTotalText, lp(-1, -2, 0, 2, 0, 0));
        TextView devices = text("devices", 17, Color.WHITE, false);
        devices.setGravity(Gravity.START);
        card.addView(devices, lp(-1, -2, 0, 0, 0, 2));
        deviceBreakText = text("", 12, 0xFFA7F3D0, false);
        card.addView(deviceBreakText, lp(-1, -2, 0, 0, 0, 0));

        View divider = new View(this);
        divider.setBackgroundColor(0x88FFFFFF);
        card.addView(divider, lp(-1, dp(1), 0, 3, 0, 5));

        iduProgress = makeDeviceProgress(0xFF66F4C0);
        stbProgress = makeDeviceProgress(0xFF8AF5D1);
        oduProgress = makeDeviceProgress(0xFF18E6A0);
        iduValueText = addDeviceProgressRow(card, "IDU", iduProgress);
        stbValueText = addDeviceProgressRow(card, "STB", stbProgress);
        oduValueText = addDeviceProgressRow(card, "ODU", oduProgress);

        card.setOnClickListener(v -> startActivity(new Intent(this, DevicesActivity.class)));
        card.setOnLongClickListener(v -> {
            excelSheet("All Devices", DevicesActivity.class);
            return true;
        });
        return card;
    }

    private android.widget.ProgressBar makeDeviceProgress(int fillColor) {
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        GradientDrawable track = new GradientDrawable();
        track.setColor(0x99002F24);
        track.setCornerRadius(dp(10));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(fillColor);
        fill.setCornerRadius(dp(10));
        android.graphics.drawable.ClipDrawable clipped =
                new android.graphics.drawable.ClipDrawable(fill, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.Drawable[] layers = new android.graphics.drawable.Drawable[]{track, clipped};
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(layers);
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        bar.setProgressDrawable(ld);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setIndeterminate(false);
        return bar;
    }

    private TextView addDeviceProgressRow(LinearLayout parent, String label,
                                          android.widget.ProgressBar bar) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(label, 16, Color.WHITE, true);
        row.addView(name, new LinearLayout.LayoutParams(dp(42), -2));
        row.addView(bar, new LinearLayout.LayoutParams(0, dp(12), 1f));
        TextView value = text("0", 16, Color.WHITE, true);
        value.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        row.addView(value, new LinearLayout.LayoutParams(dp(34), -2));
        parent.addView(row, lp(-1, dp(28), 0, 2, 0, 2));
        return value;
    }

    private void updateDashboardCounts() {
        int red = UnifiedSearch.countRed(this);
        int[] jio = UnifiedSearch.jioStats(this);
        DeviceStore ds = new DeviceStore(this);
        int idu = ds.count("IDU"), stb = ds.count("STB"), odu = ds.count("ODU");
        int total = idu + stb + odu;

        if (redCountText != null) redCountText.setText(String.valueOf(red));
        if (jioCountText != null) jioCountText.setText(String.valueOf(jio[0]));
        if (jioReminderText != null) jioReminderText.setText("Jio New Customer");
        if (deviceTotalText != null) deviceTotalText.setText(String.valueOf(total));
        if (iduValueText != null) iduValueText.setText(String.valueOf(idu));
        if (stbValueText != null) stbValueText.setText(String.valueOf(stb));
        if (oduValueText != null) oduValueText.setText(String.valueOf(odu));
        if (deviceBreakText != null) deviceBreakText.setText("IDU " + idu + "  •  STB " + stb + "  •  ODU " + odu);
        int max = Math.max(1, total);
        if (iduProgress != null) { iduProgress.setMax(max); iduProgress.setProgress(idu); }
        if (stbProgress != null) { stbProgress.setMax(max); stbProgress.setProgress(stb); }
        if (oduProgress != null) { oduProgress.setMax(max); oduProgress.setProgress(odu); }
        if (redTotalText != null) redTotalText.setText("All Devices " + String.format(Locale.US, "%,d", redDeviceCount()));
    }

    // Red Data के रिकॉर्ड में मौजूद सभी अलग serial numbers की कुल गिनती
    private int redDeviceCount() {
        try {
            org.json.JSONArray arr = new org.json.JSONArray(
                    getSharedPreferences("customer_list", MODE_PRIVATE).getString("data", "[]"));
            java.util.HashSet<String> serials = new java.util.HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                for (String key : new String[]{"rsn", "stb", "odu"}) {
                    String value = o.optString(key, "").trim().toUpperCase(Locale.ROOT);
                    if (!value.isEmpty()) serials.add(value.replaceAll("\\s+", ""));
                }
            }
            return serials.size();
        } catch (Exception e) { return 0; }
    }

    private static final class RingProgressView extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        RingProgressView(Context context) { super(context); }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            float stroke = Math.max(8f, getResources().getDisplayMetrics().density * 11f);
            float pad = stroke / 2f + getResources().getDisplayMetrics().density * 4f;
            float size = Math.min(getWidth(), getHeight());
            android.graphics.RectF r = new android.graphics.RectF(
                    (getWidth() - size) / 2f + pad, (getHeight() - size) / 2f + pad,
                    (getWidth() + size) / 2f - pad, (getHeight() + size) / 2f - pad);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setColor(0x66FFD68A);
            canvas.drawArc(r, -90, 360, false, paint);
            paint.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0xFFFFB13B, 0xFFFFE66D}, null, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawArc(r, -90, 285, false, paint);
            paint.setShader(null);
        }
    }

    private View card(String emoji, String title, int color, final Class<?> target, int idx, final Runnable onLong) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{tint(color, 0.78f), tint(color, 0.30f)});
        cbg.setCornerRadius(dp(26));
        cbg.setStroke(dp(2), lighten(color, 0.35f));
        c.setBackground(cbg);
        c.setMinimumHeight(dp(86));
        c.setPadding(dp(16), dp(8), dp(16), dp(8));
        if (android.os.Build.VERSION.SDK_INT >= 28) {            // रंगीन चमक (छाया)
            c.setElevation(dp(10));
            c.setOutlineSpotShadowColor(color);
            c.setOutlineAmbientShadowColor(color);
        }
        TextView e = text(emoji, 28, Color.WHITE, false);
        e.setGravity(Gravity.CENTER);
        e.setBackground(round((color & 0x00FFFFFF) | 0x66000000, 16));
        c.addView(e, new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 20, Color.WHITE, true));
        TextView sub = text("", 14, 0xFFEEF0FF, false);
        cardSubs[idx] = sub;
        t.addView(sub, lp(-2, -2, 0, 2, 0, 0));
        LinearLayout.LayoutParams tp = lp(0, -2, 14, 0, 0, 0);
        tp.weight = 1f;
        c.addView(t, tp);
        c.addView(text("›", 28, Color.WHITE, true));
        c.setOnClickListener(v -> startActivity(new Intent(HubActivity.this, target)));
        c.setOnLongClickListener(v -> { onLong.run(); return true; });     // देर तक दबाओ = Backup / Restore मेनू
        return c;
    }

    // रंग को सफ़ेद की तरफ़ हल्का करता है (चमकदार किनारी के लिए)
    private int lighten(int color, float a) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        r += (int) ((255 - r) * a); g += (int) ((255 - g) * a); b += (int) ((255 - b) * a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // रंग को गहरे पीछे के रंग पर दिए अनुपात में मिलाकर कार्ड की ग्रेडिएंट का रंग बनाता है
    private int tint(int color, float a) {
        int bg = 0x000000;
        int r = (int) (((bg >> 16) & 0xFF) + (((color >> 16) & 0xFF) - ((bg >> 16) & 0xFF)) * a);
        int g = (int) (((bg >> 8) & 0xFF) + (((color >> 8) & 0xFF) - ((bg >> 8) & 0xFF)) * a);
        int b = (int) ((bg & 0xFF) + ((color & 0xFF) - (bg & 0xFF)) * a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // दो पंक्तियाँ: ऊपर मोटी सफ़ेद (गिनती), नीचे हल्की (विवरण)
    private CharSequence big(String first, String second) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(first + "\n" + second);
        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, first.length(), 0);
        sb.setSpan(new android.text.style.ForegroundColorSpan(Color.WHITE), 0, first.length(), 0);
        sb.setSpan(new android.text.style.AbsoluteSizeSpan(20, true), 0, first.length(), 0);
        return sb;
    }

    private void refreshCounts() {
        if (tvEng != null) {
            int n = SyncManager.get(this).engNew();
            tvEng.setText("👷  Engineers" + (n > 0 ? "   •   " + n + " नए स्टेटस" : ""));
        }
        if (tvReplies != null) {
            int n = ReplyStore.unread(this);
            tvReplies.setText("💬  WhatsApp Replies" + (n > 0 ? "   •   " + n + " नए" : ""));
        }
        updateDashboardCounts();
        if (!pbSyncing) {
            pbSyncing = true;
            PhoneBookStore pbs = new PhoneBookStore(this);
            new Thread(() -> {
                try { pbs.syncFromRedAndJio(); } catch (Exception ignored) { }
                pbSyncing = false;
            }).start();
        }
    }

    // ---------- स्कैन + खोज ----------
    private void scan() {
        final GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this,
                new GmsBarcodeScannerOptions.Builder().enableAutoZoom().build());
        // पहले पक्का करो कि Google का स्कैनर-मॉड्यूल फ़ोन में डाउनलोड हो चुका है (नए ऐप पर पहली बार ज़रूरी)
        final ModuleInstallClient client = ModuleInstall.getClient(this);
        client.areModulesAvailable(scanner)
                .addOnSuccessListener(resp -> {
                    if (resp.areModulesAvailable()) {
                        startScanner(scanner);
                    } else {
                        Toast.makeText(this, "Scanner is being downloaded by Google Play services - please wait a moment...",
                                Toast.LENGTH_LONG).show();
                        client.installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build())
                                .addOnSuccessListener(r -> startScanner(scanner))
                                .addOnFailureListener(this::showScanError);
                    }
                })
                .addOnFailureListener(e -> startScanner(scanner));    // जाँच न हो सकी: सीधे स्कैन करके देखो
    }

    private void startScanner(GmsBarcodeScanner scanner) {
        scanner.startScan()
                .addOnSuccessListener(barcode -> handleScan(barcode.getRawValue()))
                .addOnFailureListener(this::showScanError);
    }

    // असली कारण दिखाने के लिए: error का कोड और नाम भी बताओ
    private void showScanError(Exception e) {
        if (ScanErrors.isCancel(e)) return;               // बिना स्कैन किए बैक दबाया: कोई संदेश नहीं
        String code = "";
        try {
            Object c = e.getClass().getMethod("getErrorCode").invoke(e);
            code = " [code " + c + "]";
        } catch (Exception ignored) { }
        new AlertDialog.Builder(this)
                .setTitle("Scanner could not open")
                .setMessage(e.getClass().getSimpleName() + code + "\n" + e.getMessage()
                        + "\n\nTry: Play Store > Google Play services > Update, then open the scanner again "
                        + "(the first time it needs internet to download the scanner).")
                .setPositiveButton("OK", null)
                .show();
    }

    // लिखकर खोजना (नाम, मोबाइल, गाँव, सीरियल, कुछ भी): तीनों डेटा में ढूँढता है, कुछ सेव नहीं करता
    private void runSearch(String q) {
        String text = q == null ? "" : q.trim();
        if (text.isEmpty()) return;
        hideKeyboard();
        String serial = UnifiedSearch.norm(RedDataActivity.extractSerial(text));
        if (serial.length() >= 10) {
            ArrayList<UnifiedSearch.Hit> exact = UnifiedSearch.search(this, serial);
            if (!exact.isEmpty()) {
                showResult(serial, exact, null, null);
                return;
            }
        }
        ArrayList<UnifiedSearch.Hit> list = UnifiedSearch.searchText(this, text);
        if (!list.isEmpty()) {
            showMatches(text, list);
        } else if (serial.length() >= 10) {
            showResult(serial, new ArrayList<UnifiedSearch.Hit>(), null, null);
        } else {
            Toast.makeText(this, "Nothing found for \"" + text + "\"", Toast.LENGTH_SHORT).show();
        }
    }

    // कई मेल: हर पंक्ति पर ऐप का नाम; दबाने पर कस्टमर खुलता है (Red Data / Jio) या डिवाइस का कार्ड (All Devices)
    private void showMatches(String q, ArrayList<UnifiedSearch.Hit> hits) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        GradientDrawable frame = round(0xFF1C1D27, 26);
        frame.setStroke(dp(1), 0xFF34364A);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(frame);
        sv.setClipToOutline(true);
        sv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(14));
        sv.addView(root);
        root.addView(text(hits.size() + " found for \"" + q + "\"", 18, Color.WHITE, true));
        for (final UnifiedSearch.Hit h : hits) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(round(0xFF242636, 16));
            row.setPadding(dp(14), dp(10), dp(14), dp(12));
            TextView app = text(h.app.toUpperCase(), 11, Color.WHITE, true);
            app.setBackground(round(h.color, 10));
            app.setPadding(dp(10), dp(3), dp(10), dp(3));
            row.addView(app, lp(-2, -2, 0, 0, 0, 0));
            row.addView(text(h.title, 17, Color.WHITE, true), lp(-2, -2, 0, 6, 0, 0));
            if (!h.summary.isEmpty()) row.addView(text(h.summary, 13, 0xFFB9BCD0, false), lp(-2, -2, 0, 2, 0, 0));
            row.setOnClickListener(v -> {
                dlg.dismiss();
                if (h.app.equals(UnifiedSearch.APP_RED)) {
                    Intent i = new Intent(HubActivity.this, RedDataActivity.class);
                    i.putExtra("edit_index", h.redIndex);
                    startActivity(i);
                } else if (h.app.equals(UnifiedSearch.APP_JIO)) {
                    Intent i = new Intent(HubActivity.this, JioActivity.class);
                    i.putExtra("edit_id", h.jioId);
                    startActivity(i);
                } else {
                    String sn = UnifiedSearch.norm(h.devices.get(0)[1]);
                    showResult(sn, UnifiedSearch.search(HubActivity.this, sn), null, null);
                }
            });
            root.addView(row, lp(-1, -2, 0, 10, 0, 0));
        }
        TextView close = text("Close", 17, 0xFFB9BCD0, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dp(14), 0, dp(4));
        close.setOnClickListener(v -> dlg.dismiss());
        root.addView(close, lp(-1, -2, 0, 6, 0, 0));
        dlg.setContentView(sv);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
        }
    }

    // स्कैन: पहचानो (IDU / STB / ODU) -> All Devices में नहीं है तो वहीं सेव -> तीनों डेटा में ढूँढकर कार्ड दिखाओ
    private void handleScan(String raw) {
        DeviceStore ds = new DeviceStore(this);
        String rsn = raw == null ? null : ds.extractRsn(raw);
        String type = rsn == null ? null : ds.detectType(rsn);
        if (rsn == null || type == null) {
            String serial = UnifiedSearch.norm(RedDataActivity.extractSerial(raw == null ? "" : raw));
            if (serial.isEmpty()) {
                Toast.makeText(this, "No serial number found - scan again", Toast.LENGTH_SHORT).show();
                return;
            }
            showResult(serial, UnifiedSearch.search(this, serial),
                    "⚠ Device type not recognised, so it was not saved in All Devices", null);
            return;
        }
        String banner = null, addedType = null;
        String linked = ds.find(rsn).isEmpty() ? UnifiedSearch.redNumberFor(this, rsn, type) : null;
        if (linked != null && !linked.isEmpty()) {
            // Red Data में इसका सीरियल और काउंटिंग नंबर आ चुका है: All Devices में दोबारा नहीं जुड़ेगा
            banner = "ℹ Already in Red Data as " + type + " " + linked + " - not added to All Devices again";
        } else if (ds.find(rsn).isEmpty()) {
            Object r = ds.add(type, rsn);
            if (r instanceof AddResult.Added) {
                banner = "🆕 New " + type + " saved in All Devices (Sr. No. " + ((AddResult.Added) r).getPosition() + ")";
                addedType = type;
            }
        }
        showResult(rsn, UnifiedSearch.search(this, rsn), banner, addedType);
    }

    private TextView button(String t, int bg, int fg) {
        TextView b = text(t, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(0.06f);
        b.setBackground(round(bg, 18));
        b.setPadding(dp(12), dp(15), dp(12), dp(15));
        return b;
    }

    // छोटा लेबल (11sp) + उसके नीचे मान (17sp, मोटा)
    private void compactRow(LinearLayout parent, String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        parent.addView(text(label, 11, 0xFF8A8DA3, false), lp(-2, -2, 0, 8, 0, 0));
        TextView v = text(value, 17, Color.WHITE, true);
        v.setTextIsSelectable(true);
        parent.addView(v, lp(-2, -2, 0, 0, 0, 0));
    }

    private int kindColor(String k) {
        if (k == null) return 0xFF45C4D6;
        switch (k.toUpperCase(Locale.ROOT)) {
            case "IDU": return 0xFF8B7CFF;
            case "STB": return 0xFFF59E5B;
            case "C6": return 0xFFF58AB5;
            default: return 0xFF45C4D6;
        }
    }

    // सीरियल नंबर का QR कोड (काले-सफ़ेद बिटमैप)
    private Bitmap qrBitmap(String text, int px) {
        try {
            java.util.Map<com.google.zxing.EncodeHintType, Object> hints = new java.util.HashMap<>();
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 0);
            com.google.zxing.common.BitMatrix m = new com.google.zxing.MultiFormatWriter()
                    .encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 300, 300, hints);
            int w = m.getWidth(), h = m.getHeight();
            int[] pix = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) pix[y * w + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pix, 0, w, 0, 0, w, h);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    // Red Data का स्कैन कार्ड: टैप = वहीं एडिट, दबाकर रखना = कॉपी / पेस्ट (बंद होते ही सेव)
    private void showRedCard(UnifiedSearch.Hit h) {
        final org.json.JSONObject o;
        try {
            o = new org.json.JSONArray(getSharedPreferences("customer_list", MODE_PRIVATE)
                    .getString("data", "[]")).getJSONObject(h.redIndex);
        } catch (Exception e) {
            Toast.makeText(this, "Customer not found", Toast.LENGTH_SHORT).show();
            return;
        }
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        PullScrollView sv = new PullScrollView(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusableInTouchMode(true);              // खुलते ही कीबोर्ड न आए
        card.setPadding(dp(10), dp(14), dp(10), dp(14));
        GradientDrawable bg = round(0xFF0F5C3E, 18);
        bg.setStroke(dp(2), 0xFF34D399);
        card.setBackground(bg);
        sv.addView(card);
        final java.util.Map<String, android.widget.EditText> boxes = new java.util.LinkedHashMap<>();

        LinearLayout wo = new LinearLayout(this);
        wo.setGravity(Gravity.CENTER_VERTICAL);
        wo.addView(text("Work Order: ", 15, 0xFFFDE047, true));
        wo.addView(box(boxes, o, "id", 16, 0xFFFDE047), new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(wo);

        LinearLayout who = new LinearLayout(this);
        who.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(box(boxes, o, "name", 23, 0xFFD1FAE5));
        left.addView(box(boxes, o, "mobile", 19, 0xFF93DBFF));
        who.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView call = text("📞 Call", 17, 0xFF04240F, true);
        call.setPadding(dp(16), dp(14), dp(16), dp(14));
        call.setBackground(round(0xFF22C55E, 14));
        call.setOnClickListener(v -> callFromResult(boxes.get("mobile").getText().toString()));
        who.addView(call);
        card.addView(who);

        for (String[] d : h.devices) {
            String key = UnifiedSearch.norm(o.optString("stb")).equals(UnifiedSearch.norm(d[1])) ? "stb"
                    : UnifiedSearch.norm(o.optString("odu")).equals(UnifiedSearch.norm(d[1])) ? "odu" : "rsn";
            int color = d[0].equals("STB") ? 0xFFA78BFA : d[0].equals("IDU") ? 0xFFFBA92C : 0xFF5EEAD4;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(10), dp(6), dp(10));
            row.setBackground(round(0xFF07291B, 12));
            row.addView(text(d[0], 14, color, true));
            android.widget.EditText serial = box(boxes, o, key, 21, Color.WHITE);
            serial.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 21);
            serial.setPadding(dp(5), dp(4), dp(2), dp(4));
            row.addView(serial, new LinearLayout.LayoutParams(0, -2, 1f));
            if (!d[2].isEmpty()) {
                TextView no = text(d[2], 15, 0xFF1C1D27, true);
                no.setGravity(Gravity.CENTER);
                no.setMinWidth(dp(30));
                no.setPadding(dp(4), dp(4), dp(4), dp(4));
                no.setBackground(round(color, 8));
                row.addView(no);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(8);
            card.addView(row, p);
        }
        sv.onPullDown = () -> { dlg.dismiss(); scan(); };
        dlg.setContentView(sv);
        dlg.setOnDismissListener(d -> saveRedCard(h.redIndex, o, boxes));
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.96), -2);
        }
        card.requestFocus();
    }

    private android.widget.EditText box(java.util.Map<String, android.widget.EditText> boxes,
                                        org.json.JSONObject o, String key, float sp, int color) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setText(o.optString(key));
        e.setTextSize(sp);
        e.setTextColor(color);
        e.setTypeface(null, android.graphics.Typeface.BOLD);
        e.setBackground(null);
        e.setSingleLine(true);
        e.setPadding(0, dp(3), 0, dp(3));
        if (key.equals("mobile") || key.equals("id")) e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        boxes.put(key, e);
        return e;
    }

    private void saveRedCard(int index, org.json.JSONObject before,
                             java.util.Map<String, android.widget.EditText> boxes) {
        try {
            android.content.SharedPreferences p = getSharedPreferences("customer_list", MODE_PRIVATE);
            org.json.JSONArray a = new org.json.JSONArray(p.getString("data", "[]"));
            org.json.JSONObject now = a.getJSONObject(index);
            // बीच में सूची बदल गई हो तो गलत ग्राहक पर न लिखें
            boolean same = now.optString("rsn").equals(before.optString("rsn"))
                    && now.optString("id").equals(before.optString("id"))
                    && now.optString("mobile").equals(before.optString("mobile"));
            boolean changed = false;
            for (java.util.Map.Entry<String, android.widget.EditText> e : boxes.entrySet()) {
                String v = e.getValue().getText().toString().trim();
                if (v.equals(before.optString(e.getKey()).trim())) continue;
                if (!same) { Toast.makeText(this, "सूची बदल गई, सेव नहीं हुआ", Toast.LENGTH_LONG).show(); return; }
                now.put(e.getKey(), v);
                changed = true;
            }
            if (!changed) return;
            p.edit().putString("data", a.toString()).apply();
            SyncManager.get(this).syncNow();
            Toast.makeText(this, "सेव हो गया", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "सेव नहीं हुआ: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void callFromResult(String raw) {
        String d = raw == null ? "" : raw.replaceAll("\\D", "");
        if (d.length() > 10) d = d.substring(d.length() - 10);
        if (d.length() != 10) { Toast.makeText(this, "Invalid mobile number", Toast.LENGTH_SHORT).show(); return; }
        boolean ok = checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        startActivity(new Intent(ok ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.parse("tel:+91" + d)));
    }

    private void whatsAppFromResult(String raw) {
        String n = RedDataActivity.waNumber(raw);
        if (n == null) { Toast.makeText(this, "Invalid mobile number", Toast.LENGTH_SHORT).show(); return; }
        android.net.Uri u = android.net.Uri.parse("https://wa.me/" + n);
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, u);
                i.setPackage(pkg);
                startActivity(i);
                return;
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "WhatsApp not found", Toast.LENGTH_SHORT).show();
    }

    private void showResult(final String serial, ArrayList<UnifiedSearch.Hit> hits,
                            String banner, final String addedType) {
        for (UnifiedSearch.Hit h : hits) {
            if (h.open == RedDataActivity.class) { showRedCard(h); return; }
        }
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        GradientDrawable frame = round(0xFF1C1D27, 26);
        frame.setStroke(dp(1), 0xFF34364A);
        final PullScrollView sv = new PullScrollView(this);
        sv.setBackground(frame);
        sv.setClipToOutline(true);
        sv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(14));
        sv.addView(root);

        boolean found = !hits.isEmpty();

        // ---- सबसे ऊपर: सीरियल (RSN) नंबर; दाईं तरफ़ छोटा निशान ✔ (लिस्ट में है) / ✖ (नहीं है) ----
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final TextView sn = text(serial, 21, Color.WHITE, true);
        sn.setTextIsSelectable(true);
        top.addView(sn, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tick = text(found ? "✔" : "✖", 22, found ? 0xFF2ECC71 : 0xFFFF4D4D, true);
        top.addView(tick);
        root.addView(top, lp(-1, -2, 0, 0, 0, 0));
        if (!found) {
            root.addView(text("Not in any of your lists", 14, 0xFFFF4D4D, false), lp(-2, -2, 0, 4, 0, 0));
        }

        if (banner != null) {
            boolean good = addedType != null || banner.startsWith("✅") || banner.startsWith("🆕");
            TextView bn = text(banner, 14, good ? 0xFF2ECC71 : 0xFFFFB74D, true);
            bn.setGravity(Gravity.CENTER);
            bn.setBackground(round(good ? 0xFF16301F : 0xFF3A2A10, 14));
            bn.setPadding(dp(12), dp(8), dp(12), dp(8));
            root.addView(bn, lp(-1, -2, 0, 10, 0, 0));
        }

        // ---- हर मिले हुए ऐप का कार्ड: बाईं तरफ़ ब्योरा, दाईं तरफ़ डिवाइस का प्रकार (टैप = बदलो) और उसका QR ----
        final java.util.List<String> shownLabels = java.util.Arrays.asList(
                "Work Order No.", "Village / Location", "Location", "Mobile Number", "Status",
                "Calls / Messages", "Counting No. (on device)", "Start date (4-month plan)");
        boolean anyCustomer = false;
        for (UnifiedSearch.Hit x : hits)
            if (x.app.equals(UnifiedSearch.APP_RED) || x.app.equals(UnifiedSearch.APP_JIO)) anyCustomer = true;
        if (anyCustomer) top.setVisibility(View.GONE);
        for (final UnifiedSearch.Hit h : hits) {
            boolean customer = h.app.equals(UnifiedSearch.APP_RED) || h.app.equals(UnifiedSearch.APP_JIO);
            if (anyCustomer && !customer) continue;     // ग्राहक कार्ड में सीरियल पहले से हैं
            if (customer) {
                addGreenCard(root, dlg, h, serial);
                continue;
            }
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(round(0xFF242636, 18));
            panel.setPadding(dp(14), dp(6), dp(14), dp(14));

            if (hits.size() > 1) {            // एक से ज़्यादा जगह मिले तो ही ऐप का नाम दिखाओ
                TextView app = text(h.app.toUpperCase(), 11, Color.WHITE, true);
                app.setLetterSpacing(0.08f);
                app.setGravity(Gravity.CENTER);
                app.setBackground(round(h.color, 10));
                app.setPadding(dp(10), dp(3), dp(10), dp(3));
                panel.addView(app, lp(-2, -2, 0, 6, 0, 0));
            }

            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.HORIZONTAL);

            // --- बाईं तरफ़: लेबल + मान ---
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            compactRow(left, customer ? "Customer Name" : h.app, h.title);
            String mobile = "";
            for (String[] r : h.rows) {
                if (r[0].startsWith("Mobile")) mobile = r[1];
                if (!shownLabels.contains(r[0])) continue;
                String label = r[0].startsWith("Village") || r[0].equals("Location") ? "Village" : r[0];
                compactRow(left, label, r[1]);
            }
            body.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));

            // --- दाईं तरफ़: डिवाइस का प्रकार (टैप = अगला डिवाइस) + QR + "Scan Result (प्रकार)" ---
            final java.util.ArrayList<String[]> devs = new java.util.ArrayList<>();
            for (String[] d : h.devices) devs.add(new String[]{d[0], d[1]});
            if (devs.isEmpty()) devs.add(new String[]{h.kind.isEmpty() ? "RSN" : h.kind, serial});
            final int[] cur = {0};
            for (int i = 0; i < devs.size(); i++) {
                if (UnifiedSearch.norm(devs.get(i)[1]).equals(UnifiedSearch.norm(serial))) { cur[0] = i; break; }
            }
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.CENTER_HORIZONTAL);
            final TextView chip = text("", 15, Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(18), dp(5), dp(18), dp(5));
            right.addView(chip, lp(-2, -2, 0, 6, 0, 0));
            final TextView switchHint = text("Tap to switch", 11, 0xFF8A8DA3, false);
            switchHint.setVisibility(devs.size() > 1 ? View.VISIBLE : View.GONE);
            right.addView(switchHint, lp(-2, -2, 0, 2, 0, 0));
            final ImageView qr = new ImageView(this);
            qr.setPadding(dp(5), dp(5), dp(5), dp(5));
            GradientDrawable qbg = round(Color.WHITE, 10);
            qbg.setStroke(dp(3), 0xFFF5B800);
            qr.setBackground(qbg);
            right.addView(qr, lp(dp(112), dp(112), 0, 8, 0, 0));
            final TextView qrLabel = text("", 11, 0xFF8A8DA3, false);
            right.addView(qrLabel, lp(-2, -2, 0, 4, 0, 0));
            body.addView(right, lp(-2, -2, 10, 0, 0, 0));

            final Runnable draw = () -> {
                String[] d = devs.get(cur[0]);
                int kc = kindColor(d[0]);
                chip.setText(d[0]);
                chip.setTextColor(kc);
                GradientDrawable cg = round(0xFF2A2C3A, 14);
                cg.setStroke(dp(2), kc);
                chip.setBackground(cg);
                qr.setImageBitmap(qrBitmap(d[1], dp(112)));
                qrLabel.setText("Scan Result (" + d[0] + ")");
                sn.setText(d[1]);
            };
            draw.run();
            chip.setOnClickListener(v -> {
                if (devs.size() > 1) { cur[0] = (cur[0] + 1) % devs.size(); draw.run(); }
            });
            panel.addView(body);

                TextView open = button("OPEN ALL DEVICES LIST", 0xFF2A2C3A, Color.WHITE);
                open.setOnClickListener(v -> {
                    dlg.dismiss();
                    startActivity(new Intent(HubActivity.this, h.open));
                });
                panel.addView(open, lp(-1, -2, 0, 12, 0, 0));
            root.addView(panel, lp(-1, -2, 0, 12, 0, 0));
        }

        if (addedType != null) {
            TextView undo = button("↩  UNDO (remove from All Devices)", 0xFF3A1F24, 0xFFFF8A8A);
            undo.setOnClickListener(v -> {
                new DeviceStore(this).remove(addedType, serial);
                Toast.makeText(this, "Removed from All Devices", Toast.LENGTH_SHORT).show();
                dlg.dismiss();
            });
            root.addView(undo, lp(-1, -2, 0, 10, 0, 0));
        }
        // नया डिवाइस सेव हुआ तो कार्ड 3 सेकंड दिखकर अगला स्कैनर अपने-आप खुलेगा (UNDO दबाने या स्वाइप करने पर रुक जाता है)
        final Runnable next = () -> { dlg.setOnDismissListener(null); dlg.dismiss(); scan(); };
        if (addedType != null) {
            handler.postDelayed(next, 3000);
            dlg.setOnDismissListener(d -> handler.removeCallbacks(next));
        }
        // कार्ड को नीचे खींचो (swipe down) = अगला स्कैन; Back = बंद
        sv.onPullDown = () -> {
            handler.removeCallbacksAndMessages(null);
            dlg.setOnDismissListener(null);
            dlg.dismiss();
            scan();
        };
        dlg.setContentView(sv);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // हरा कार्ड: Work Order, नाम, मोबाइल और दोनों डिवाइस के RSN + गिनती नंबर (RSN दबाओ = कॉपी)
    private void addGreenCard(LinearLayout root, final Dialog dlg, final UnifiedSearch.Hit h, final String serial) {
        String wo = "", mobile = "";
        for (String[] r : h.rows) {
            if (r[0].startsWith("Work Order")) wo = r[1];
            if (r[0].startsWith("Mobile")) mobile = r[1];
        }
        final String mob = mobile;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(18), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF12704A, 0xFF063322});
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(3), 0xFF2FBF85);
        card.setBackground(bg);

        TextView woTv = text("Work Order: " + (wo.isEmpty() ? "-" : wo), 16, 0xFFFFE04A, true);
        woTv.setBackground(round(0xFF07301F, 22));
        woTv.setPadding(dp(16), dp(8), dp(16), dp(8));
        card.addView(woTv, lp(-2, -2, 0, 0, 0, 0));
        card.addView(text(h.title, 27, 0xFFD6FFE8, true), lp(-1, -2, 0, 10, 0, 0));
        card.addView(text("Mobile: " + (mob.isEmpty() ? "-" : mob), 20, 0xFF9BE0FF, true), lp(-1, -2, 0, 4, 0, 10));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(4), dp(14), dp(10));
        GradientDrawable bb = round(0xFF06291B, 18);
        bb.setStroke(dp(1), 0xFF23704F);
        box.setBackground(bb);

        int i = 0;
        for (final String[] d : h.devices) {
            if (d[1] == null || d[1].trim().isEmpty()) continue;
            if (i++ > 0) {
                View line = new View(this);
                line.setBackgroundColor(0xFF23704F);
                box.addView(line, lp(-1, dp(1), 0, 8, 0, 0));
            }
            String no = d.length > 2 && d[2] != null ? d[2] : "";          // Red Data में सेव नंबर
            DeviceStore store = new DeviceStore(this);
            String sr = UnifiedSearch.norm(d[1]);
            for (String t : new String[]{"IDU", "STB", "ODU"}) {          // All Devices का अभी का नंबर
                int at = store.list(t).indexOf(sr);
                if (at >= 0) no = String.valueOf(at + 1);
            }

            int color = "STB".equalsIgnoreCase(d[0]) ? 0xFFA78BFA : "ODU".equalsIgnoreCase(d[0]) ? 0xFF34D399 : 0xFFFBA92C;
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(text("●  " + d[0] + " RSN", 14, color, false), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView chip = text("No. [ " + no + " ]", 14, 0xFF10131A, true);
            chip.setBackground(round(color, 14));
            chip.setPadding(dp(12), dp(4), dp(12), dp(4));
            head.addView(chip);
            box.addView(head, lp(-1, -2, 0, 8, 0, 0));

            TextView rsn = text(d[1], 21, Color.WHITE, true);
            rsn.setOnClickListener(v -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("RSN", d[1]));
                Toast.makeText(this, "Serial कॉपी हो गया", Toast.LENGTH_SHORT).show();
            });
            box.addView(rsn, lp(-1, -2, 0, 4, 0, 0));
        }
        card.addView(box, lp(-1, -2, 0, 0, 0, 0));
        root.addView(card, lp(-1, -2, 0, 12, 0, 0));

        LinearLayout acts = new LinearLayout(this);
        TextView call = button("📞 Call", 0xFF1E9E5A, Color.WHITE);
        call.setOnClickListener(v -> callFromResult(mob));
        TextView wa = button("💬 WhatsApp", 0xFF1A3340, Color.WHITE);
        wa.setOnClickListener(v -> whatsAppFromResult(mob));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.rightMargin = dp(8);
        acts.addView(call, cp);
        acts.addView(wa, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(acts, lp(-1, -2, 0, 10, 0, 0));

        TextView edit = button("👁  VIEW & EDIT CUSTOMER", 0xFF1F7A4C, Color.WHITE);
        edit.setOnClickListener(v -> {
            dlg.dismiss();
            Intent in = new Intent(this, h.open);
            if (h.app.equals(UnifiedSearch.APP_RED)) in.putExtra("edit_serial", serial);
            else in.putExtra("edit_id", h.jioId);
            startActivity(in);
        });
        root.addView(edit, lp(-1, -2, 0, 8, 0, 0));
    }

    private android.graphics.drawable.GradientDrawable pureBlackWhiteBorderCard(int radiusDp, int strokeDp) {
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFF000000);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), 0xFFFFFFFF);
        return gd;
    }

    private android.graphics.drawable.GradientDrawable profileBlackWhiteCard(int radiusDp, int strokeDp) {
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFF000000);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), 0xFFFFFFFF);
        return gd;
    }
}
