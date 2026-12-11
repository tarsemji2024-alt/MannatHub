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
import android.graphics.Paint;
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
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * HomeActivity:
 * - Fixed, perfectly aligned Profile Card matching Main App (Square rounded photo with glowing ring)
 * - Modern Camera / Gallery photo picker + interactive Square Crop + local storage + Firestore sync
 * - Editable Profile dialog (Name, Mobile, Village, Card No.) with graceful Logout inside Profile section
 * - Red Data + My Devices cards + "Updates" feed box below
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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Cloud.uid() == null) { startActivity(new Intent(this, LoginActivity.class)); finish(); return; }
        sp = getSharedPreferences("eng_profile", Context.MODE_PRIVATE);

        ScrollView sv = new ScrollView(this);
        homeScroll = sv;
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 38), Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(root);

        // ---------- Fixed Aligned Profile Card (Main App Style, Square Photo + Glowing Ring) ----------
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1A1C34, 0xFF13152A});
        cardBg.setCornerRadius(Ui.dp(this, 22));
        cardBg.setStroke(Ui.dp(this, 2), 0xFF7B6CFF);
        card.setBackground(cardBg);
        card.setOnClickListener(v -> editProfile());

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // Square rounded photo with glowing gradient ring
        FrameLayout ring = new FrameLayout(this);
        int ringSize = Ui.dp(this, 78), picSize = Ui.dp(this, 68);
        GradientDrawable ringBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{0xFF6EC6FF, 0xFF8B6CFF});
        ringBg.setCornerRadius(Ui.dp(this, 18));
        ring.setBackground(ringBg);

        photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable clipBg = Ui.round(this, 0xFF2A2D4A, 14);
        photo.setBackground(clipBg);
        photo.setClipToOutline(true);
        photo.setImageBitmap(defaultAvatar());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(picSize, picSize);
        plp.gravity = Gravity.CENTER;
        ring.addView(photo, plp);
        photo.setOnClickListener(v -> choosePhoto());
        top.addView(ring, Ui.lp(this, ringSize, ringSize, 0, 0, 14, 0));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView biz = Ui.text(this, "Mannat Communication", 18, 0xFF8B7CFF, true);
        biz.setSingleLine(true);
        biz.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(biz);

        where = Ui.text(this, formatWhere(sp.getString("village", "")), 13, Ui.MUTED, false);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(where, Ui.lp(this, -1, -2, 0, 3, 0, 0));

        TextView editHint = Ui.text(this, "Tap card to edit profile", 11, 0xFF60A5FA, false);
        brand.addView(editHint, Ui.lp(this, -2, -2, 0, 4, 0, 0));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        // Divider line inside card for clean alignment
        View div = new View(this);
        div.setBackgroundColor(0xFF2B2E4E);
        card.addView(div, Ui.lp(this, -1, 1, 0, 14, 0, 12));

        // Bottom row: Name (left aligned, singleLine) + Jio logo + Mobile (right aligned, singleLine)
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);

        hello = Ui.text(this, sp.getString("name", "Engineer"), 17, Color.WHITE, true);
        hello.setSingleLine(true);
        hello.setEllipsize(TextUtils.TruncateAt.END);
        bottom.addView(hello, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView jio = new ImageView(this);
        jio.setImageResource(R.drawable.eng_jio_logo);
        bottom.addView(jio, Ui.lp(this, Ui.dp(this, 28), Ui.dp(this, 28), 8, 0, 8, 0));

        mobileLine = Ui.text(this, formatMobile(sp.getString("mobile", "")), 15, 0xFFE2E8F0, true);
        mobileLine.setSingleLine(true);
        mobileLine.setGravity(Gravity.END);
        bottom.addView(mobileLine, new LinearLayout.LayoutParams(-2, -2));

        card.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        root.addView(card);

        loadLocalPhoto();

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, Ui.lp(this, -1, -2, 0, 16, 0, 0));

        // ---------- Updates Feed Box in empty space below ----------
        LinearLayout feedCard = new LinearLayout(this);
        feedCard.setOrientation(LinearLayout.VERTICAL);
        feedCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        feedCard.setBackground(Ui.card(this, 0xFF3B82F6));

        LinearLayout feedHead = new LinearLayout(this);
        feedHead.setGravity(Gravity.CENTER_VERTICAL);
        feedHead.addView(Ui.text(this, "📢  Updates", 17, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView refBtn = Ui.text(this, "↻ Refresh", 12, 0xFF60A5FA, true);
        refBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        refBtn.setOnClickListener(v -> loadUpdates());
        feedHead.addView(refBtn);

        TextView clrBtn = Ui.text(this, "🗑 Clear", 12, 0xFFFF6B6B, true);
        clrBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        clrBtn.setOnClickListener(v -> clearUpdates());
        feedHead.addView(clrBtn);
        feedCard.addView(feedHead);

        updatesContainer = new LinearLayout(this);
        updatesContainer.setOrientation(LinearLayout.VERTICAL);
        updatesContainer.addView(Ui.text(this, "Loading recent updates...", 13, Ui.MUTED, false),
                Ui.lp(this, -2, -2, 0, 8, 0, 0));
        feedCard.addView(updatesContainer, Ui.lp(this, -1, -2, 0, 8, 0, 0));

        root.addView(feedCard, Ui.lp(this, -1, -2, 0, 16, 0, 0));
        setContentView(sv);
        AppUpdater.check(this);
    }

    private String formatWhere(String village) {
        String v = (village == null || village.trim().isEmpty()) ? "Moonak" : village.trim();
        return v + "  •  HSP RSN Records";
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

    /** प्रोफ़ाइल लाइव: मालिक के अप्रूव / अनअप्रूव या किसी भी बदलाव पर स्क्रीन अपने-आप बदल जाती है */
    private void load() {
        if (Cloud.uid() == null) return;
        if (profileReg != null) { profileReg.remove(); profileReg = null; }
        profileReg = Cloud.col("engineers").document(Cloud.uid()).addSnapshotListener((snap, err) -> {
            if (err != null) { message("Could not check: " + err.getMessage(), true); return; }
            if (snap != null) show(snap);
        });
    }

    private void message(String m, boolean retry) {
        body.removeAllViews();
        TextView t = Ui.text(this, m, 15, 0xFFFFB74D, false);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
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
        if (!Boolean.TRUE.equals(d.getBoolean("approved"))) {
            RedSync.get(this).stopListening();
            message("⏳ Waiting for owner approval.\n\nRed Data and My Devices will open as soon as you are approved.", true);
            TextView reqBtn = Ui.button(this, "🔄  Request approval again", 0xFFE65100);
            reqBtn.setOnClickListener(v -> {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("reapprovalRequested", true);
                m.put("reapprovalRequestedAt", System.currentTimeMillis());
                Cloud.col("engineers").document(Cloud.uid()).set(m, com.google.firebase.firestore.SetOptions.merge())
                        .addOnSuccessListener(x -> Toast.makeText(this, "✅ Approval request sent to owner!", Toast.LENGTH_LONG).show())
                        .addOnFailureListener(e -> Toast.makeText(this, "Request failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            });
            body.addView(reqBtn, Ui.lp(this, -1, -2, 0, 14, 0, 0));
            return;
        }
        body.removeAllViews();
        RedSync.get(this).start();
        DevSync.pullIfEmpty(this);
        TextView[] redT = new TextView[2], devT = new TextView[2], woT = new TextView[2];
        body.addView(bigCard("📖", "Red Data", "customers", Ui.PALETTE[4], redT, RedListActivity.class));
        View myDevCard = bigCard("📟", "My Devices", "devices", Ui.PALETTE[2], devT, MyDevicesActivity.class);
        myDevCard.setOnLongClickListener(v -> {
            openEngineerDeviceImport();
            return true;
        });
        body.addView(myDevCard, Ui.lp(this, -1, -2, 0, 20, 0, 0));
        body.addView(bigCard("✅", "WO Matched", "matched", Ui.PALETTE[3], woT, MatchedWoActivity.class),
                Ui.lp(this, -1, -2, 0, 20, 0, 0));
        redSub = redT[0]; redBig = redT[1];
        devSub = devT[0]; devBig = devT[1];
        woSub = woT[0]; woBig = woT[1];
        woSub.setText("My Devices found in Red Data • Ready to close");
        redSub.setText("Village-wise • Status & Call");
        devSub.setText("Your IDU / STB / C6-ODU");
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
                    if (snap.isEmpty()) {
                        updatesContainer.addView(Ui.text(this, "No recent updates yet.", 13, Ui.MUTED, false));
                        return;
                    }
                    SimpleDateFormat f = new SimpleDateFormat("dd-MM HH:mm", Locale.US);
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String cname = nz(d.getString("cname"));
                        String st = nz(d.getString("status"));
                        String by = nz(d.getString("by"));
                        Timestamp ts = d.getTimestamp("ts");
                        String tStr = ts == null ? "" : f.format(ts.toDate());

                        LinearLayout row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
                        row.setBackground(Ui.round(this, 0xFF232542, 12));

                        LinearLayout top = new LinearLayout(this);
                        top.setGravity(Gravity.CENTER_VERTICAL);
                        top.addView(Ui.text(this, cname.isEmpty() ? "Customer" : cname, 14, Color.WHITE, true),
                                new LinearLayout.LayoutParams(0, -2, 1f));
                        int sc = st.toLowerCase(Locale.ROOT).startsWith("done") ? 0xFF2ECC71
                                : st.toLowerCase(Locale.ROOT).startsWith("pending") ? 0xFF3B82F6 : 0xFFFFA726;
                        TextView pill = Ui.text(this, st, 11, Color.WHITE, true);
                        pill.setPadding(Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2));
                        pill.setBackground(Ui.round(this, sc, 8));
                        top.addView(pill);
                        row.addView(top);

                        row.addView(Ui.text(this, (by.isEmpty() ? "Update" : by) + (tStr.isEmpty() ? "" : "  •  " + tStr),
                                11, Ui.MUTED, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
                        updatesContainer.addView(row, Ui.lp(this, -1, -2, 0, 0, 0, 6));
                    }
                })
                .addOnFailureListener(e -> {
                    updatesContainer.removeAllViews();
                    updatesContainer.addView(Ui.text(this, "Updates unavailable offline.", 13, Ui.MUTED, false));
                });
    }

    private static String nz(String s) { return s == null ? "" : s; }

    // ---------- कार्ड के बड़े आँकड़े ----------
    private TextView redBig, redSub, devBig, devSub, woBig, woSub;
    private boolean countsRegistered = false;
    private final Runnable countsCb = () -> runOnUiThread(this::refreshCounts);

    private static int tokens(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        int n = 0;
        for (String p : s.trim().split("[\\s,;]+")) if (!p.isEmpty()) n++;
        return n;
    }

    /** Red Data के कस्टमर और डिवाइस, My Devices की गिनती और WO Matched की संख्या (पीछे थ्रेड में गिनकर) */
    private void refreshCounts() {
        if (redBig == null) return;
        final DevStore ds = new DevStore(this);
        final int idu = ds.count("IDU"), stb = ds.count("STB"), odu = ds.count("ODU");
        devBig.setText(String.valueOf(idu + stb + odu));
        devSub.setText("IDU " + idu + "  •  STB " + stb + "  •  ODU " + odu);
        new Thread(() -> {
            int cust = 0, devs = 0;
            for (String[] pair : RedSync.get(this).snapshot()) {
                cust++;
                try {
                    org.json.JSONObject o = new org.json.JSONObject(pair[1]);
                    devs += tokens(o.optString("rsn", "")) + tokens(o.optString("stb", "")) + tokens(o.optString("odu", ""));
                } catch (Exception ignored) { }
            }
            final int fc = cust, fd = devs;
            final int matched = MatchedWoActivity.countMatches(HomeActivity.this);
            runOnUiThread(() -> {
                if (redBig == null) return;
                redBig.setText(String.valueOf(fc));
                redSub.setText(fd + " devices  •  Village-wise • Status & Call");
                woBig.setText(String.valueOf(matched));
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        if (countsRegistered) { RedSync.get(this).removeListener(countsCb); countsRegistered = false; }
        super.onDestroy();
    }

    /** रंगीन बड़ा कार्ड: बाईं तरफ़ आइकन + नाम, दाईं तरफ़ बड़ी संख्या. out[0] = नीचे की लाइन, out[1] = बड़ी संख्या */
    private View bigCard(String emoji, String title, String bigLabel, int[] pal, TextView[] out, final Class<?> target) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24));
        c.setBackground(Ui.gradCard(this, pal, 24));
        c.addView(Ui.text(this, emoji, 38, Color.WHITE, false), Ui.lp(this, -2, -2, 0, 0, 14, 0));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, title, 22, Color.WHITE, true));
        TextView sub = Ui.text(this, "", 12.5f, 0xDDFFFFFF, false);
        col.addView(sub, Ui.lp(this, -2, -2, 0, 4, 0, 0));
        c.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView big = Ui.text(this, "0", 36, Color.WHITE, true);
        big.setGravity(Gravity.CENTER);
        right.addView(big);
        right.addView(Ui.text(this, bigLabel, 12, 0xCCFFFFFF, false));
        c.addView(right, Ui.lp(this, -2, -2, 10, 0, 0, 0));

        out[0] = sub;
        out[1] = big;
        c.setOnClickListener(v -> startActivity(new Intent(this, target)));
        return c;
    }

    private View card(String emoji, String title, String sub, int color, final Class<?> target) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        c.setBackground(Ui.card(this, color));
        TextView e = Ui.text(this, emoji, 32, Color.WHITE, false);
        c.addView(e, Ui.lp(this, -2, -2, 0, 0, 14, 0));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, title, 20, Color.WHITE, true));
        col.addView(Ui.text(this, sub, 12, Ui.MUTED, false));
        c.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        c.setOnClickListener(v -> startActivity(new Intent(this, target)));
        return c;
    }

    // ---------- पूरी प्रोफ़ाइल अनिवार्य ----------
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

    /** जब तक फ़ोटो, नाम, पिता का नाम, मोबाइल, ईमेल और गाँव सब न भरें, इंजीनियर आगे नहीं जा सकता और मालिक तक अप्रूवल की रिक्वेस्ट नहीं पहुँचती */
    private void showMandatoryProfile(String name, String father, String mobile, String village, String address, String email, boolean hasPhoto) {
        if (!draftInit) { dName = name; dFather = father; dMobile = mobile; dVillage = village; dAddress = address; draftInit = true; }
        body.removeAllViews();
        body.addView(Ui.text(this, "👤 अपनी प्रोफ़ाइल पूरी कीजिए", 20, Color.WHITE, true));
        body.addView(Ui.text(this, "फ़ोटो, नाम, पिता का नाम, मोबाइल और गाँव भरे बिना आप आगे नहीं जा सकते। सब भरने के बाद ही मालिक के पास अप्रूवल की रिक्वेस्ट जाएगी।",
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
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("name", name);
        m.put("fatherName", father);
        m.put("mobile", mobile);
        m.put("village", village);
        m.put("address", address);
        m.put("email", email);
        m.put("photoB64", b64);                         // सब एक ही बार में: फ़ोटो + सारी जानकारी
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
                        .setMessage(e.getMessage() + "\n\nPERMISSION_DENIED लिखा हो तो मालिक को बताइए कि Firebase में नए Rules Publish करें। आपकी भरी जानकारी यहीं रहेगी, बाद में दोबारा Save दबाइए।")
                        .setPositiveButton("ठीक है", null).show());
    }

    // ---------- Edit Profile + Graceful Logout Inside Profile Section ----------
    // फ़ोटो पर क्लिक करने पर बदलने के लिए: कार्ड खुला हो तो उसकी फ़ोटो भी साथ-साथ बदलती है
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
        e.setHint(hint);                              // हिंट खाने के अंदर; लिखते ही अपने-आप मिट जाता है
        e.setHintTextColor(0xFF8A8DA8);
        e.setText(value);
        e.setBackground(Ui.round(this, 0xFF1A1C30, 16));
        e.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));
        box.addView(e, Ui.lp(this, -1, -2, 0, 0, 0, 10));
        return e;
    }

    private TextView profileButton(String t, int c1, int c2) {
        TextView v = Ui.button(this, t, c1);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(this, 18));
        v.setBackground(g);
        return v;
    }

    private void editProfile() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 16));
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF000000, 0xFF000000});
        cardBg.setCornerRadius(Ui.dp(this, 28));
        cardBg.setStroke(Ui.dp(this, 1), 0xFF4A4F85);
        box.setBackground(cardBg);
        sv.addView(box);

        // ---- सबसे ऊपर गोल फ़ोटो (क्लिक = कैमरा / गैलरी से बदलो) ----
        FrameLayout photoWrap = new FrameLayout(this);
        int ps = Ui.dp(this, 104);
        dlgPhoto = new ImageView(this);
        dlgPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(0xFF242650);
        oval.setStroke(Ui.dp(this, 3), 0xFF7B6CFF);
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
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32), Gravity.CENTER);
        bl.leftMargin = Ui.dp(this, 38);
        bl.topMargin = Ui.dp(this, 38);
        photoWrap.addView(badge, bl);
        photoWrap.setOnClickListener(v -> choosePhoto());
        box.addView(photoWrap, Ui.lp(this, -1, Ui.dp(this, 110), 0, 0, 0, 4));
        TextView tapHint = Ui.text(this, "फ़ोटो बदलने के लिए फ़ोटो दबाइए", 12, Ui.MUTED, false);
        tapHint.setGravity(Gravity.CENTER);
        box.addView(tapHint, Ui.lp(this, -1, -2, 0, 0, 0, 14));

        // ---- खाने: हिंट अंदर ही ----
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
        slp.leftMargin = Ui.dp(this, 10);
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
            btnDownloadCard.setOnClickListener(v -> {
                dlg.dismiss();
                downloadIdCard();
            });
        }
        btnUpdate.setOnClickListener(v -> {
            dlg.dismiss();
            AppUpdater.check(this, true);
        });
        btnLogout.setOnClickListener(v -> {
            dlg.dismiss();
            confirmLogout();
        });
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

        Bitmap photoBmp = null;
        File localFile = new File(getFilesDir(), "eng_profile_photo.jpg");
        if (localFile.exists()) {
            photoBmp = BitmapFactory.decodeFile(localFile.getAbsolutePath());
        } else {
            String b64 = sp.getString("photoB64", null);
            if (b64 != null && !b64.isEmpty()) {
                try {
                    byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                    photoBmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                } catch (Exception ignored) { }
            }
        }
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

    // ---------- Modern Square Photo Picker + Crop ----------
    private void choosePhoto() {
        PhotoCropDialog.showSourcePicker(this, this::openCamera, this::openGallery);
    }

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
                try (InputStream in = getContentResolver().openInputStream(cameraUri)) {
                    bmp = BitmapFactory.decodeStream(in);
                }
            } else if (reqCode == REQ_GALLERY && data != null && data.getData() != null) {
                try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                    bmp = BitmapFactory.decodeStream(in);
                }
            }
            if (bmp == null) return;
            PhotoCropDialog.showCrop(this, bmp, cropped -> {
                saveSquarePhoto(cropped);
            });
        } catch (Exception e) {
            Toast.makeText(this, "Photo could not be loaded: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveSquarePhoto(Bitmap bmp) {
        try {
            File localFile = new File(getFilesDir(), "eng_profile_photo.jpg");
            try (FileOutputStream fos = new FileOutputStream(localFile)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
            }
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
        c.drawColor(0xFF2D304D);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(130);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("👤", 150, 195, p);
        return bmp;
    }

    private String toBase64(Bitmap bmp) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 72, bos);
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
    }

    // ---- मेन स्क्रीन पर 2 बार नीचे स्वाइप = स्कैनर (सीरियल / वाई-फाई नंबर जोड़ने के विकल्प सहित) ----
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int minPull = Ui.dp(this, 100);
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeStartY = ev.getY();
        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP && swipeStartY >= 0f) {
            float dy = ev.getY() - swipeStartY;
            swipeStartY = -1f;
            boolean atTop = (homeScroll == null) || !homeScroll.canScrollVertically(-1);
            if (atTop && dy > minPull) {
                long now = SystemClock.uptimeMillis();
                if (now - lastSwipeTime > 1400L) {
                    swipeCount = 0;
                }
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
        GmsBarcodeScannerOptions opts = new GmsBarcodeScannerOptions.Builder()
                .enableAutoZoom()
                .build();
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
                        ModuleInstallRequest req = ModuleInstallRequest.newBuilder().addApi(scanner).build();
                        client.installModules(req);
                        Toast.makeText(this, "स्कैनर मॉड्यूल डाउनलोड हो रहा है, कृपया थोड़ा इंतज़ार करें", Toast.LENGTH_LONG).show();
                    } else {
                        message("स्कैनर नहीं खुल सका: " + e.getMessage(), true);
                    }
                });
    }

    private void showSerialOrWifiDialog(String initialValue) {
        final String[] types = DevStore.TYPES; // {"IDU", "STB", "ODU"}
        String detected = Kind.of(initialValue);
        int defaultIdx = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i].equalsIgnoreCase(detected)) {
                defaultIdx = i;
                break;
            }
        }
        final int[] selectedTypeIdx = {defaultIdx};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        TextView typeLbl = Ui.text(this, "डिवाइस प्रकार चुनें:", 13, Ui.MUTED, true);
        box.addView(typeLbl, Ui.lp(this, -2, -2, 0, 0, 0, 6));

        final TextView typeBtn = Ui.text(this, "प्रकार: " + types[selectedTypeIdx[0]] + "  (बदलने के लिए दबाएँ)", 14, 0xFF60A5FA, true);
        typeBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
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
                    if (val.isEmpty()) {
                        message("सीरियल या वाई-फाई नंबर खाली है", true);
                        return;
                    }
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
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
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
                            java.io.ByteArrayOutputStream xb = new java.io.ByteArrayOutputStream();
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
}
