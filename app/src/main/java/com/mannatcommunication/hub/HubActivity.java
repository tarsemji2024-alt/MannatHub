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
 *  - ऊपर फ़ोटो + नाम (फ़ोटो पर 2 बार क्लिक = Account / Login; Jio लोगो देर तक दबाओ = पूरा बैकअप)
 *  - मुख्य स्क्रीन को 2 बार नीचे खींचो (swipe down) = स्कैनर
 *  - कार्ड को देर तक दबाओ = उसी डेटा का Backup / Restore मेनू (All Devices में Delete All भी)
 *  - सर्च बॉक्स: एक टैप = नंबर टाइप करो (कीबोर्ड का Search दबाओ), डबल टैप या 📷 = स्कैनर
 *    नंबर तीनों ऐप (Red Data, Jio Customers, All Devices) के डेटा में ढूँढकर कार्ड दिखता है
 *  - तीन कार्ड: Red Data / Jio Customers / All Devices
 *  - WhatsApp ऑटो-सेंड बंद हो तभी चेतावनी दिखती है, चालू होते ही गायब
 */
public class HubActivity extends Activity {

    private TextView tvAccess;
    private ScrollView hubScroll;
    private TextView tvReplies, tvEng;
    private Map<String, byte[]> pendingFiles;
    static final int REQ_FULL_SAVE = 7201, REQ_FULL_OPEN = 7202;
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
        getWindow().getDecorView().setBackgroundColor(0xFF0F0F14);
        getWindow().setNavigationBarColor(0xFF0F0F14);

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
        // फ़ोटो सिर्फ़ दिखावे की है: उस पर कोई फंक्शन नहीं
        final LinearLayout headerCard = new LinearLayout(this);
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setBackground(glass(0xFF8B7FFF, 24));
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.setPadding(dp(14), dp(10), dp(14), 0);
        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setClipToOutline(true);
        photo.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        photo.setImageResource(R.drawable.owner_photo);
        photo.setContentDescription("Profile photo");
        photo.setClickable(true);
        // फ़ोटो पर 2 बार क्लिक (डबल-टैप) = Account / Login (Firebase Sync का लॉगिन)
        final android.view.GestureDetector photoTaps = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent e) { return true; }
                    @Override public boolean onDoubleTap(MotionEvent e) { syncDialog(); return true; }
                });
        photo.setOnTouchListener((v, ev) -> photoTaps.onTouchEvent(ev));
        // फ़ोटो के चारों तरफ़ नीले-बैंगनी रंग का गोल घेरा और हल्की चमक
        android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
        GradientDrawable ringBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF5CC8FF, 0xFFC084FC});
        ringBg.setShape(GradientDrawable.OVAL);
        ring.setBackground(ringBg);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            ring.setElevation(dp(8));
            ring.setOutlineSpotShadowColor(0xFF7B6CFF);
            ring.setOutlineAmbientShadowColor(0xFF7B6CFF);
        }
        ring.addView(photo, new android.widget.FrameLayout.LayoutParams(dp(70), dp(70), Gravity.CENTER));
        row1.addView(ring, new LinearLayout.LayoutParams(dp(76), dp(76)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView brand = text("Mannat Communication", 24, 0xFFB7A9FF, true);
        brand.post(() -> {                                    // चमकदार रंगीन नाम (नीला -> बैंगनी -> गुलाबी)
            float w = Math.max(1f, brand.getPaint().measureText(brand.getText().toString()));
            brand.getPaint().setShader(new android.graphics.LinearGradient(0, 0, w, 0,
                    new int[]{0xFF5CC8FF, 0xFFB38CFF, 0xFFFF7ADF}, null, android.graphics.Shader.TileMode.CLAMP));
            brand.invalidate();
        });
        names.addView(brand);
        names.addView(text("Moonak  •  HSP RSN Records", 14, 0xFFD2D4E8, false), lp(-1, -2, 0, 1, 0, 0));
        LinearLayout.LayoutParams np = lp(0, -2, 16, 0, 0, 0);
        np.weight = 1f;
        row1.addView(names, np);
        headerCard.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(dp(16), dp(8), dp(16), dp(10));
        TextView who = text("Tarsem ji", 21, Color.WHITE, false);
        row2.addView(who, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView jio = new ImageView(this);
        jio.setImageResource(R.drawable.jio_logo);
        jio.setContentDescription("Jio");
        jio.setClickable(true);
        jio.setOnLongClickListener(v -> { fullBackupMenu(); return true; });     // Jio लोगो को देर तक दबाओ = पूरा बैकअप
        row2.addView(jio, new LinearLayout.LayoutParams(dp(36), dp(36)));
        row2.addView(text("M: 9988863580", 21, Color.WHITE, false), lp(-2, -2, 8, 0, 0, 0));
        headerCard.addView(row2);

        View line = new View(this);
        line.setBackgroundColor(0xFF2A2A33);
        headerCard.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hcp = new LinearLayout.LayoutParams(-1, 0, 1.05f);
        hcp.setMargins(dp(8), dp(6), dp(8), 0);
        outer.addView(headerCard, hcp);
        outer.addView(root, new LinearLayout.LayoutParams(-1, 0, 3.35f));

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
        // ---- तीन चमकदार कार्ड (गिनती के साथ) ----
        LinearLayout.LayoutParams lpRed = lp(-1, 0, 0, 7, 0, 0);
        lpRed.weight = 1f;
        root.addView(card("📖", "Red Data", 0xFFFF3B6B, RedDataActivity.class, 0,
                () -> openShare(RedDataActivity.class)), lpRed);

        LinearLayout.LayoutParams lpJio = lp(-1, 0, 0, 7, 0, 0);
        lpJio.weight = 1f;
        root.addView(card("📡", "Jio Customers", 0xFF3D7BFF, JioActivity.class, 1,
                () -> openShare(JioActivity.class)), lpJio);

        LinearLayout.LayoutParams lpDev = lp(-1, 0, 0, 7, 0, 0);
        lpDev.weight = 1f;
        root.addView(card("📟", "All Devices", 0xFF2ECC71, DevicesActivity.class, 2,
                this::devicesMenu), lpDev);
        LinearLayout.LayoutParams lpPhone = lp(-1, 0, 0, 7, 0, 0);
        lpPhone.weight = 1f;
        root.addView(card("📒", "Phone Book", 0xFF9B59B6, PhoneBookActivity.class, 3,
                () -> startActivity(new Intent(this, PhoneBookActivity.class))), lpPhone);

        // ---- छोटा बटन: किस-किस ग्राहक ने WhatsApp पर रिप्लाई किया ----
        tvReplies = text("💬  WhatsApp Replies", 16, Color.WHITE, true);
        tvReplies.setGravity(Gravity.CENTER);
        tvReplies.setPadding(dp(12), dp(7), dp(12), dp(7));
        tvReplies.setTextSize(17);
        GradientDrawable rb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3DE08C, 0xFF15A86B});
        rb.setCornerRadius(dp(24));
        rb.setStroke(dp(2), 0xFF8CFFC4);
        tvReplies.setBackground(rb);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            tvReplies.setElevation(dp(8));
            tvReplies.setOutlineSpotShadowColor(0xFF2ECC71);
            tvReplies.setOutlineAmbientShadowColor(0xFF2ECC71);
        }
        tvReplies.setOnClickListener(v -> startActivity(new Intent(this, RepliesActivity.class)));
        root.addView(tvReplies, lp(-1, -2, 0, 8, 0, 0));

        // ---- इंजीनियर: गाँव -> इंजीनियर -> उनकी All Devices; नए इंजीनियर की मंज़ूरी ----
        tvEng = text("👷  Engineers", 16, Color.WHITE, true);
        tvEng.setGravity(Gravity.CENTER);
        tvEng.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable eb = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF5A4300, 0xFF8A6500});
        eb.setCornerRadius(dp(24));
        eb.setStroke(dp(2), 0xFFFFD21F);
        tvEng.setBackground(eb);
        tvEng.setOnClickListener(v -> startActivity(new Intent(this, EngineersActivity.class)));
        root.addView(tvEng, lp(-1, -2, 0, 8, 0, 0));


        // ---- WhatsApp ऑटो-सेंड: बंद हो तभी दिखता है, चालू होते ही गायब ----
        tvAccess = text("⚠  WhatsApp ऑटो-सेंड बंद है - चालू करने के लिए यहाँ दबाइए", 14, 0xFFFFB74D, true);
        tvAccess.setGravity(Gravity.CENTER);
        tvAccess.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvAccess.setBackground(round(0xFF3A2A10, 18));
        tvAccess.setOnClickListener(v -> {
            Toast.makeText(this, "लिस्ट में \"Mannat - WhatsApp ऑटो-सेंड\" चुनकर चालू कीजिए", Toast.LENGTH_LONG).show();
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception ignored) { }
        });
        root.addView(tvAccess, lp(-1, -2, 0, 8, 0, 0));

        setContentView(sv);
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
        tvAccess.setVisibility(WhatsAppSendService.isEnabled(this) ? View.GONE : View.VISIBLE);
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

    /** Engineers बटन पर "N waiting": नए साइन-अप या दोबारा अप्रूवल माँगने वालों की गिनती, और नया आने पर संदेश */
    private void watchPendingEngineers() {
        if (engPendingReg != null || tvEng == null) return;
        final SyncManager sm = SyncManager.get(this);
        if (!sm.engineersReady()) return;
        engPendingReg = sm.workspaceCol("engineers").whereEqualTo("approved", false).addSnapshotListener((snap, err) -> {
            if (err != null || snap == null) return;
            int n = snap.size();
            tvEng.setText(n > 0 ? "👷  Engineers  •  🔔 " + n + " waiting for approval" : "👷  Engineers");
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
        box.addView(text(label, 12, 0xFF8A8DA3, false), lp(-2, -2, 2, 12, 0, 0));
        EditText e = new EditText(this);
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
            String curEmail = "";
            if (com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser() != null
                    && com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getEmail() != null) {
                curEmail = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getEmail();
            } else {
                curEmail = getSharedPreferences("mannat_sync", MODE_PRIVATE).getString("email", "");
            }
            String curWs = getSharedPreferences("mannat_sync", MODE_PRIVATE).getString("workspace", "");
            if (curEmail != null && !curEmail.trim().isEmpty()) {
                box.addView(text("Account: " + curEmail.trim(), 13, 0xFFB8BCC8, true), lp(-2, -2, 2, 0, 0, 4));
            }
            if (curWs != null && !curWs.trim().isEmpty()) {
                box.addView(text("Workspace: " + curWs.trim(), 12, 0xFF8A8DA3, false), lp(-2, -2, 2, 0, 0, 12));
            }

            TextView btnSync = text("🔁  Data Sync", 16, Color.WHITE, true);
            btnSync.setGravity(Gravity.CENTER);
            btnSync.setPadding(dp(16), dp(14), dp(16), dp(14));
            btnSync.setBackground(gradRound(0xFF3B82F6, 0xFF1D4ED8, 18));
            box.addView(btnSync, lp(-1, -2, 0, 0, 0, 12));

            TextView btnBackup = text("💾  Backup Data", 16, Color.WHITE, true);
            btnBackup.setGravity(Gravity.CENTER);
            btnBackup.setPadding(dp(16), dp(14), dp(16), dp(14));
            btnBackup.setBackground(gradRound(0xFF22C55E, 0xFF15803D, 18));
            box.addView(btnBackup, lp(-1, -2, 0, 0, 0, 12));

            TextView btnUpdate = text("🔄  Check for Update", 16, Color.WHITE, true);
            btnUpdate.setGravity(Gravity.CENTER);
            btnUpdate.setPadding(dp(16), dp(14), dp(16), dp(14));
            btnUpdate.setBackground(gradRound(0xFF8B5CF6, 0xFF6D28D9, 18));
            box.addView(btnUpdate, lp(-1, -2, 0, 0, 0, 12));

            TextView btnReset = text("🔑  Reset Password", 16, Color.WHITE, true);
            btnReset.setGravity(Gravity.CENTER);
            btnReset.setPadding(dp(16), dp(14), dp(16), dp(14));
            btnReset.setBackground(gradRound(0xFFFBBF24, 0xFFD97706, 18));
            box.addView(btnReset, lp(-1, -2, 0, 0, 0, 12));

            TextView btnLogout = text("🚪  Logout", 16, Color.WHITE, true);
            btnLogout.setGravity(Gravity.CENTER);
            btnLogout.setPadding(dp(16), dp(14), dp(16), dp(14));
            btnLogout.setBackground(gradRound(0xFFEF4444, 0xFFB91C1C, 18));
            box.addView(btnLogout, lp(-1, -2, 0, 0, 0, 0));

            LinearLayout cardWrap = new LinearLayout(this);
            cardWrap.setOrientation(LinearLayout.VERTICAL);
            cardWrap.setPadding(dp(18), dp(18), dp(18), dp(18));
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(0xFF0A0A10);
            pBg.setCornerRadius(dp(30));
            pBg.setStroke(dp(1), 0xFF4A4F85);
            cardWrap.setBackground(pBg);
            TextView pTitle = text("👤  Profile & Settings", 22, Color.WHITE, true);
            cardWrap.addView(pTitle, lp(-2, -2, 2, 0, 0, 6));
            cardWrap.addView(box, lp(-1, -2, 0, 0, 0, 0));
            final Dialog dlg = new Dialog(this);
            dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dlg.setContentView(cardWrap);
            if (dlg.getWindow() != null) {
                dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dlg.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.90f), WindowManager.LayoutParams.WRAP_CONTENT);
            }
            btnSync.setOnClickListener(v -> {
                dlg.dismiss();
                sm.syncNow();
                Toast.makeText(this, "Syncing data...", Toast.LENGTH_SHORT).show();
            });
            btnBackup.setOnClickListener(v -> {
                dlg.dismiss();
                fullBackupMenu();
            });
            btnUpdate.setOnClickListener(v -> {
                dlg.dismiss();
                AppUpdater.check(this, true);
            });
            final String resetTargetEmail = curEmail == null ? "" : curEmail.trim();
            btnReset.setOnClickListener(v -> {
                dlg.dismiss();
                if (resetTargetEmail.isEmpty()) {
                    Toast.makeText(this, "ईमेल नहीं मिला", Toast.LENGTH_SHORT).show();
                    return;
                }
                final AlertDialog w = waitDialog("पासवर्ड रीसेट लिंक भेजा जा रहा है...");
                sm.sendPasswordReset(resetTargetEmail, err -> {
                    w.dismiss();
                    if (err == null) {
                        new AlertDialog.Builder(this)
                                .setTitle("रीसेट लिंक भेजा गया")
                                .setMessage("लिंक इस ईमेल पर भेजा गया है:\n" + resetTargetEmail)
                                .setPositiveButton("OK", null).show();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("रीसेट नहीं हो सका")
                                .setMessage(err)
                                .setPositiveButton("OK", null).show();
                    }
                });
            });
            btnLogout.setOnClickListener(v -> {
                dlg.dismiss();
                sm.disconnect();
                Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show();
            });
            dlg.show();
            return;
        }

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
                .setTitle("Login")
                .setView(box)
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
        dlg.show();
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

    // ---------- तीनों का एक ही बैकअप फ़ाइल (ZIP) ----------
    private String fullName() {
        return "Mannat_Full_Backup_" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(new Date()) + ".mhb";
    }

    private AlertDialog waitDialog(String msg) {
        return new AlertDialog.Builder(this).setMessage(msg).setCancelable(false).show();
    }

    private void fullBackupMenu() {
        final String[] items = {"📤  Share backup file", "💾  Save in this phone", "📥  Import (Restore)"};
        new AlertDialog.Builder(this)
                .setTitle("Backup  •  Red Data + Jio + All Devices")
                .setItems(items, (d, w) -> {
                    if (w == 0) fullShare();
                    else if (w == 1) fullSave();
                    else fullPick();
                })
                .setNegativeButton("Close", null)
                .show();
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

    private final TextView[] cardSubs = new TextView[4];
    private volatile boolean pbSyncing = false;

    // गहरा काँच जैसा पैनल, रंगीन चमकती किनारी
    private GradientDrawable glass(int border, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1E1F2C, 0xFF14151D});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(2), border);
        return g;
    }

    private View card(String emoji, String title, int color, final Class<?> target, int idx, final Runnable onLong) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cbg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{tint(color, 0.78f), tint(color, 0.30f)});
        cbg.setCornerRadius(dp(26));
        cbg.setStroke(dp(2), color | 0xFF000000);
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

    // रंग को गहरे पीछे के रंग पर दिए अनुपात में मिलाकर कार्ड की ग्रेडिएंट का रंग बनाता है
    private int tint(int color, float a) {
        int bg = 0x14141C;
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
        if (cardSubs[0] != null) cardSubs[0].setText(big(UnifiedSearch.countRed(this) + " ENTRIES", "WhatsApp, Excel"));
        if (cardSubs[1] != null) {
            int[] st = UnifiedSearch.jioStats(this);          // सिर्फ़ असली आँकड़े: जितनी इंस्टॉलेशन हुई उतनी ही
            StringBuilder sb = new StringBuilder("•  Installed: " + st[0]);
            if (st[1] > 0) sb.append("\n•  This month: ").append(st[1]);
            if (st[2] > 0) sb.append("\n•  Reminders due: ").append(st[2]);
            cardSubs[1].setText(sb.toString());
        }
        if (cardSubs[2] != null) cardSubs[2].setText(big(UnifiedSearch.countDevices(this) + " devices", "IDU / STB / ODU, scanner, barcode"));
        if (cardSubs[3] != null) {
            final PhoneBookStore pbs = new PhoneBookStore(this);
            cardSubs[3].setText(big(pbs.count() + " contacts", "Red Data + Jio customers"));
            if (!pbSyncing) {
                pbSyncing = true;
                new Thread(() -> {
                    try { pbs.syncFromRedAndJio(); } catch (Exception ignored) { }
                    pbSyncing = false;
                    runOnUiThread(() -> {
                        if (isFinishing() || cardSubs[3] == null) return;
                        cardSubs[3].setText(big(pbs.count() + " contacts", "Red Data + Jio customers"));
                    });
                }).start();
            }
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
        for (final UnifiedSearch.Hit h : hits) {
            boolean customer = h.app.equals(UnifiedSearch.APP_RED) || h.app.equals(UnifiedSearch.APP_JIO);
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

            if (customer) {
                final String mob = mobile;
                // Call और WhatsApp: एक ही पंक्ति में दो बटन
                LinearLayout acts = new LinearLayout(this);
                acts.setOrientation(LinearLayout.HORIZONTAL);
                TextView call = text("📞  Call", 16, Color.WHITE, true);
                call.setGravity(Gravity.CENTER);
                call.setBackground(round(0xFF1E9E5A, 16));
                call.setPadding(dp(8), dp(12), dp(8), dp(12));
                call.setOnClickListener(v -> callFromResult(mob));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
                cp.rightMargin = dp(5);
                acts.addView(call, cp);
                TextView wa = text("💬  WhatsApp", 16, Color.WHITE, true);
                wa.setGravity(Gravity.CENTER);
                GradientDrawable wg = round(0xFF1A3340, 16);
                wg.setStroke(dp(1), 0xFF2ECC71);
                wa.setBackground(wg);
                wa.setPadding(dp(8), dp(12), dp(8), dp(12));
                wa.setOnClickListener(v -> whatsAppFromResult(mob));
                LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
                wp.leftMargin = dp(5);
                acts.addView(wa, wp);
                panel.addView(acts, lp(-1, -2, 0, 12, 0, 0));

                TextView edit = button("👁  VIEW & EDIT CUSTOMER", 0xFF1F7A4C, Color.WHITE);
                edit.setOnClickListener(v -> {
                    dlg.dismiss();
                    Intent i = new Intent(HubActivity.this, h.open);
                    if (h.app.equals(UnifiedSearch.APP_RED)) i.putExtra("edit_serial", serial);
                    else i.putExtra("edit_id", h.jioId);
                    startActivity(i);
                });
                panel.addView(edit, lp(-1, -2, 0, 10, 0, 0));
            } else {
                TextView open = button("OPEN ALL DEVICES LIST", 0xFF2A2C3A, Color.WHITE);
                open.setOnClickListener(v -> {
                    dlg.dismiss();
                    startActivity(new Intent(HubActivity.this, h.open));
                });
                panel.addView(open, lp(-1, -2, 0, 12, 0, 0));
            }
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
