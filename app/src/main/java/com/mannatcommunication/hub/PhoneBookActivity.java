package com.mannatcommunication.hub;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Phone Book: गाँव चुनो, रंगीन कार्ड, 📞 कॉल, 💬 WhatsApp.
 * - कार्ड को बाएँ/दाएँ स्वाइप = डिलीट (Red Data जैसा)
 * - कार्ड पर एक क्लिक = एडिट (Back दबाओ तो अपने-आप सेव, Save बटन नहीं); सूची को नीचे खींचो = नया कस्टमर
 * - "Message" एक क्लिक = सबको टाइमिंग के साथ मैसेज (Send all); Common Photo Hub Settings से बदलती है
 */
public class PhoneBookActivity extends Activity {

    private static final int REQ_CALL = 7302;
    private static final String OFFER_PREF = "mannat_phone_book_offer";
    private static final String ALL_VILLAGES = "All Village";

    // हर कार्ड के दो रंग (ऊपर-बाएँ से नीचे-दाएँ ग्रेडिएंट); सफ़ेद अक्षर साफ़ दिखें इसलिए गहरे
    private static final int[][] PALETTE = {
            {0xFF7C3AED, 0xFF3B1D80},
            {0xFF2563EB, 0xFF173C8C},
            {0xFF059669, 0xFF064E3B},
            {0xFFD97706, 0xFF7A3E06},
            {0xFFE11D48, 0xFF7F1233},
            {0xFF0891B2, 0xFF0B4F63},
            {0xFFC026D3, 0xFF6B1478},
            {0xFF65A30D, 0xFF3A5A08}
    };

    private PhoneBookStore store;
    private SwipeListView listView;
    private RowAdapter adapter;
    private TextView tvTotal, btnVillage;
    private EditText etSearch;

    private final List<PhoneBookStore.Contact> master = new ArrayList<>();
    private final List<PhoneBookStore.Contact> shown = new ArrayList<>();

    private String selectedKey = null;          // null = All Village, "" = बिना गाँव, बाकी = गाँव (छोटे अक्षरों में)
    private String selectedLabel = ALL_VILLAGES;

    private String msg = "";

    // स्रोत फ़िल्टर: "" = All, वरना "Red Data" / "Jio" / "Call History"
    private String srcFilter = "";
    private String srcFilterLabel = "All";

    private static final String DEFAULT_OFFER =
            "✨ ऑफर ही ऑफर! ✨\n\nमन्नत कम्युनिकेशन, मूनक\n\n"
            + "मन्नत कम्युनिकेशन, मूनक की ओर से हम आपके लिए लेकर आए हैं सबसे बेहतरीन Jio Wi-Fi और Set-Top Box के नए प्लान्स:\n\n"
            + "🔥 प्लान 1 (कॉम्बो ऑफर):\nसिर्फ ₹2200 में पाएं 4 महीने के लिए Wi-Fi + Set-Top Box (टीवी और इंटरनेट दोनों का मज़ा)।\n\n"
            + "🔥 प्लान 2 (ओनली इंटरनेट):\nसिर्फ ₹2200 में पाएं पूरे 5 महीने के लिए Jio Wi-Fi की सुपरफास्ट स्पीड।\n\n"
            + "👉 यदि आप अपना कनेक्शन बुक करना चाहते हैं, तो नीचे दिए गए लिंक पर क्लिक करें:\n"
            + "https://mannathub-ed88b-35547.web.app\n\n"
            + "👤  तरसेम जी,\n\n"
            + "📍 पता: मन्नत कम्युनिकेशन, पुराने बस स्टैंड के सामने, वाटरवर्क्स वाली गली, मूनक\n\n"
            + "📞 संपर्क करें: 9988863580";
    private String pendingCall = "";
    private boolean syncing = false;

    // डबल क्लिक से एडिट
    private int lastTapPos = -1;
    private long lastTapAt = 0;

    // मैसेज/फ़ोटो वाले डायलॉग की फ़ोटो झलक

    // Send all (कतार)
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private ArrayList<PhoneBookStore.Contact> waQueue = new ArrayList<>();
    private int waIndex = 0;
    private boolean waActive = false, waAuto = false, waOpened = false;
    private long waEndMs = 0;                   // 0 = जब तक सब न हो जाएँ; वरना इस समय पर रुक जाओ

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private GradientDrawable box(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private TextView tvNew;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setBackgroundColor(0xFF000000);
        store = new PhoneBookStore(this);

        SharedPreferences op = getSharedPreferences(OFFER_PREF, MODE_PRIVATE);
        msg = op.getString("msg", "");
        if (msg.trim().isEmpty()) msg = DEFAULT_OFFER;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(28), dp(12), dp(8));

        // ---- ऊपर की पट्टी ----
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Phone Book");
        title.setTextSize(21);
        title.setTextColor(Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        titleCol.addView(title);
        tvTotal = new TextView(this);
        tvTotal.setTextSize(13);
        tvTotal.setTextColor(0xFFB7B9D4);
        tvTotal.setOnClickListener(v -> openSourceCard());
        titleCol.addView(tvTotal);
        tvNew = new TextView(this);
        tvNew.setTextSize(12);
        tvNew.setTextColor(0xFF4ADE80);
        titleCol.addView(tvNew);
        top.addView(titleCol, new LinearLayout.LayoutParams(-1, -2));

        // "Message": एक क्लिक = सबको भेजना (Send all, टाइमिंग चुनकर), डबल क्लिक = मैसेज + फ़ोटो बदलना
        TextView btnAdd = new TextView(this);
        btnAdd.setText("💬  Message");
        btnAdd.setTextSize(14);
        btnAdd.setTextColor(Color.WHITE);
        btnAdd.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAdd.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnAdd.setBackground(box(0xFF6C5CE7, 16, 0));
        final GestureDetector addGd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent e) { return true; }
                    @Override public boolean onSingleTapConfirmed(MotionEvent e) { startQueue(); return true; }
                });
        btnAdd.setOnTouchListener((v, ev) -> addGd.onTouchEvent(ev));
        LinearLayout.LayoutParams addlp = new LinearLayout.LayoutParams(-2, -2);
        addlp.leftMargin = dp(6);
        TextView btnFind = new TextView(this);
        btnFind.setText("🔍 Find");
        btnFind.setTextSize(14);
        btnFind.setTextColor(Color.WHITE);
        btnFind.setTypeface(null, android.graphics.Typeface.BOLD);
        btnFind.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnFind.setBackground(box(0xFF0EA5E9, 16, 0));
        btnFind.setOnClickListener(v -> showFindChoice());
        btnFind.setGravity(Gravity.CENTER);
        btnAdd.setGravity(Gravity.CENTER);
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.addView(btnFind, new LinearLayout.LayoutParams(0, -2, 1f));
        addlp.width = 0;
        addlp.weight = 1f;
        addlp.leftMargin = dp(10);
        btnRow.addView(btnAdd, addlp);
        LinearLayout.LayoutParams rowlp = new LinearLayout.LayoutParams(-1, -2);
        rowlp.topMargin = dp(8);
        top.addView(btnRow, rowlp);
        root.addView(top);

        // ---- गाँव चुनने का बटन ----
        btnVillage = new TextView(this);
        btnVillage.setTextSize(15);
        btnVillage.setTextColor(Color.WHITE);
        btnVillage.setTypeface(null, android.graphics.Typeface.BOLD);
        btnVillage.setGravity(Gravity.CENTER);
        btnVillage.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable vbtnBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF7C3AED, 0xFF2563EB});
        vbtnBg.setCornerRadius(dp(16));
        vbtnBg.setStroke(dp(1), 0xB3FFFFFF);
        btnVillage.setBackground(vbtnBg);
        btnVillage.setOnClickListener(v -> pickVillage());
        btnVillage.setOnLongClickListener(v -> { showNameSearchCard(); return true; });   // दबाए रखो = Truecaller नाम-सर्च
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
        vlp.topMargin = dp(10);
        root.addView(btnVillage, vlp);

        // ---- खोज ----
        etSearch = new EditText(this);
        etSearch.setHint("नाम, मोबाइल, गाँव खोजें...");
        etSearch.setHintTextColor(0xFF9A9CB5);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(15);
        etSearch.setSingleLine(true);
        etSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        etSearch.setBackground(box(0xFF000000, 16, 0xFF8B7CFF));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(8);
        root.addView(etSearch, slp);

        // ---- कस्टमर की सूची (स्वाइप = डिलीट, एक क्लिक = एडिट) ----
        listView = new SwipeListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(android.R.color.transparent);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(8), 0, dp(8));
        adapter = new RowAdapter();
        listView.setAdapter(adapter);
        listView.setOnDeleteListener(pos -> {
            if (pos >= 0 && pos < shown.size()) deleteContact(shown.get(pos));
        });
        listView.setOnItemClickListener((p, v, pos, id) -> {
            if (listView.closeOpenRow()) return;
            if (pos < 0 || pos >= shown.size()) return;
            openEditDialog(shown.get(pos), false);          // एक क्लिक = एडिट
        });

        TextView empty = new TextView(this);
        empty.setText("Phone Book में कोई रिकॉर्ड नहीं मिला");
        empty.setTextSize(15);
        empty.setTextColor(0xFF9A9CB5);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(32), 0, 0);
        empty.setVisibility(View.GONE);

        LinearLayout listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1f));
        listWrap.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        listView.setEmptyView(empty);
        root.addView(listWrap, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
        DiagnosticsShortcut.attach(this);
        updateVillageButton();
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        WhatsAppSendService.appVisible = true;
        WhatsAppSendService.returnTo = PhoneBookActivity.class;
        OfferPhoto.screen = "phone";                 // Phone Book की अपनी मैसेज वाली फ़ोटो
        if (singleSend != null) {
            if (WhatsAppSendService.result == 1) markSent(singleSend);
            else if (WhatsAppSendService.result == 3) {
                store.setSent(singleSend, "Not on WhatsApp");
                singleSend.waSent = "Not on WhatsApp";
                reload();
            }
            singleSend = null;
        }
        WhatsAppSendService.warnIfOff(this);
        reload();
        if (waActive && waOpened) {
            waOpened = false;
            if (waAuto) autoNext();
            else { markSent(waQueue.get(waIndex - 1)); showNext(); }
            return;
        }
        if (syncing || waActive) return;
        if (!askedPhonePerm && !missingPerms().isEmpty()) {            // पहली बार: Contacts और Call History की अनुमति माँगो
            askedPhonePerm = true;
            requestPermissions(missingPerms().toArray(new String[0]), REQ_PHONE_PERM);
            return;
        }
        runSync();
    }

    private static final int REQ_PHONE_PERM = 4711;
    private boolean askedPhonePerm = false;

    private List<String> missingPerms() {
        List<String> out = new ArrayList<>();
        for (String p : new String[]{android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS,
                android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_PHONE_STATE})
            if (checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) out.add(p);
        return out;
    }

    /** Red Data + Jio + फ़ोन के Contacts और Call History के नंबर अपने-आप जुड़ें (पीछे थ्रेड में, ऐप अटकेगा नहीं) */
    private void runSync() {
        syncing = true;
        new Thread(() -> {
            int added = 0;
            try { added = store.syncFromRedAndJio(); } catch (Exception ignored) { }
            try { added += store.syncFromPhone(); } catch (Exception ignored) { }
            final int n = added;
            syncing = false;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                reload();
                tvNew.setText(n > 0 ? n + " new customer" : "No new customer");
                if (n > 0) toast(n + " नए नंबर Phone Book में जुड़े");
            });
        }).start();
    }

    @Override
    protected void onPause() {
        WhatsAppSendService.appVisible = false;
        super.onPause();
    }

    // ---------------------------------------------------------------- सूची को नीचे खींचो (swipe down) = नया कस्टमर

    private boolean swipeStartOk = false;
    private boolean headerSwipeOk = false;
    private final DoubleSwipe headerSwipe = new DoubleSwipe(this::openSourceCard, true);   // ऊपर की पट्टी से नीचे खींचो = स्रोत वाला कार्ड
    private final DoubleSwipe doubleSwipe = new DoubleSwipe(() -> {
        listView.closeOpenRow();
        openEditDialog(new PhoneBookStore.Contact(), true);
    }, true);

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && etSearch != null) {
            int[] loc = new int[2];
            etSearch.getLocationOnScreen(loc);
            swipeStartOk = ev.getRawY() > loc[1];                 // सिर्फ़ सर्च बॉक्स और सूची वाले हिस्से से
            headerSwipeOk = ev.getRawY() <= loc[1];               // सर्च बॉक्स से ऊपर का हिस्सा (टाइटल + गाँव बटन)
        }
        boolean atTop = listView == null || !listView.canScrollVertically(-1);
        if (listView != null && !listView.isSwipingRow()) doubleSwipe.onTouch(ev, swipeStartOk, atTop, dp(110));
        headerSwipe.onTouch(ev, headerSwipeOk, true, dp(70));
        return super.dispatchTouchEvent(ev);
    }

    // ---------------------------------------------------------------- सूची और फ़िल्टर
    // ---------------------------------------------------------------- Call History के नाम (Truecaller सर्च)

    private static boolean namelessHistory(PhoneBookStore.Contact c) {
        if (!PhoneBookStore.safe(c.source).toLowerCase(Locale.ROOT).contains("call history")
                && !"JIO_FSM".equals(c.sourceApp)) return false;
        String n = PhoneBookStore.safe(c.name);
        return n.isEmpty() || !n.matches("(?s).*\\p{L}.*");
    }

    private void showNameSearchCard() {
        final List<String> numbers = new ArrayList<>();
        for (PhoneBookStore.Contact c : master) if (namelessHistory(c)) numbers.add(c.mobile);
        final int n = numbers.size();

        LinearLayout[] sh = FancyUi.shell(this, true, 0xFF101117, 28);
        LinearLayout body = sh[1];
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(FancyUi.iconRing(this, "🔎", 56, true));
        TextView title = FancyUi.gradientText(this, "नाम सर्च", 24, FancyUi.RAINBOW);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(12);
        head.addView(title, tl);
        body.addView(head);
        TextView chip = FancyUi.outlineChip(this, "Call History  •  Truecaller", 12, 0xFFF59E0B);
        LinearLayout.LayoutParams cl = FancyUi.lp(this, 10);
        cl.width = -2;
        body.addView(chip, cl);

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout b1 = nsBox();
        b1.addView(FancyUi.text(this, "बिना नाम वाले कस्टमर", 13, 0xFFB6B9C9, false));
        final TextView namelessTv = FancyUi.text(this, String.valueOf(n), 30, Color.WHITE, true);
        b1.addView(namelessTv);
        LinearLayout b2 = nsBox();
        b2.addView(FancyUi.text(this, "नाम मिले", 13, 0xFFB6B9C9, false));
        final TextView foundTv = FancyUi.text(this, String.valueOf(NameSearch.foundList.size()), 30, 0xFF4ADE80, true);
        b2.addView(foundTv);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -1, 1f);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -1, 1f);
        p2.leftMargin = dp(10);
        stats.addView(b1, p1);
        stats.addView(b2, p2);
        final Runnable refreshStats = () -> {
            int c = 0;
            for (PhoneBookStore.Contact x : master) if (namelessHistory(x)) c++;
            namelessTv.setText(String.valueOf(c));
            foundTv.setText(String.valueOf(NameSearch.foundList.size()));
        };
        b1.setOnClickListener(v -> openSelectList(false, refreshStats));     // बिना नाम वालों की सूची
        b2.setOnClickListener(v -> openSelectList(true, refreshStats));      // नाम मिले हुओं की सूची
        body.addView(stats, FancyUi.lp(this, 14));

        final TextView statusTv = FancyUi.text(this, "", 15, Color.WHITE, false);
        LinearLayout sb = nsBox();
        sb.addView(statusTv);
        body.addView(sb, FancyUi.lp(this, 10));

        LinearLayout barRing = new LinearLayout(this);
        GradientDrawable rg = new GradientDrawable();
        rg.setColor(0xFF15171F);
        rg.setCornerRadius(dp(30));
        rg.setStroke(dp(3), 0xFF3A3D4A);
        barRing.setBackground(rg);
        barRing.setPadding(dp(8), dp(8), dp(8), dp(8));
        final FancyUi.RainbowBar bar = new FancyUi.RainbowBar(this);
        barRing.addView(bar, new LinearLayout.LayoutParams(-1, dp(26)));
        body.addView(barRing, FancyUi.lp(this, 16));

        final TextView pct = FancyUi.gradientText(this, "100%", 50, FancyUi.RAINBOW);
        pct.setGravity(Gravity.CENTER);
        pct.setText("0%");
        FancyUi.gradient(pct, FancyUi.RAINBOW);
        body.addView(pct, FancyUi.lp(this, 4));
        final TextView curTv = FancyUi.text(this, "", 14, 0xFF9FA3B5, false);
        curTv.setGravity(Gravity.CENTER);
        body.addView(curTv, FancyUi.lp(this, 2));

        final TextView debug = FancyUi.text(this, "🐞 Debug कॉपी करें", 12, 0xFF7C8099, false);
        debug.setGravity(Gravity.CENTER);
        debug.setVisibility(View.GONE);
        body.addView(debug, FancyUi.lp(this, 10));

        final LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(btnRow, FancyUi.lp(this, 14));

        final android.app.Dialog dlg = FancyUi.show(this, sh[0], false);

        final Runnable showClose = () -> {
            btnRow.removeAllViews();
            TextView close = FancyUi.button(this, "✔  Close", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
            close.setOnClickListener(v -> { NameSearch.setListener(null); dlg.dismiss(); reload(); });
            btnRow.addView(close, new LinearLayout.LayoutParams(-1, -2));
        };

        debug.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("debug", NameSearch.lastDump));
            toast("Debug कॉपी हो गया, चैट में पेस्ट कर दीजिए");
        });

        if (NameSearch.isRunning()) {
            statusTv.setText("सर्च चल रही है...");
            btnRow.addView(nsStopButton(dlg), new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (n == 0) {
            statusTv.setText("Call History में बिना नाम वाला कोई कस्टमर नहीं है ✔");
            showClose.run();
            return;
        }
        if (getPackageManager().getLaunchIntentForPackage(NameSearch.TC) == null) {
            statusTv.setText("इस फ़ोन में Truecaller नहीं मिला। पहले उसे इंस्टॉल करके लॉगिन करें।");
            showClose.run();
            return;
        }
        if (!WhatsAppSendService.isEnabled(this)) {
            statusTv.setText("पहले फ़ोन की Accessibility में \"Mannat - WhatsApp ऑटो-सेंड\" चालू करें, फिर यहाँ लौटें।");
            btnRow.removeAllViews();
            TextView cancel = FancyUi.button(this, "✕  बंद", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
            TextView open = FancyUi.button(this, "⚙  Accessibility खोलें", 0xFF0EA5E9, 0xFF1D4ED8, 0x88FFFFFF);
            cancel.setOnClickListener(v -> dlg.dismiss());
            open.setOnClickListener(v -> {
                dlg.dismiss();
                try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
            });
            LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f);
            LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.5f);
            c2.leftMargin = dp(10);
            btnRow.addView(cancel, c1);
            btnRow.addView(open, c2);
            return;
        }

        statusTv.setText(n + " नंबर Truecaller में खोजे जाएँगे। OK दबाने पर Truecaller खुलेगा और नाम अपने-आप सेव होते जाएँगे। बीच में फ़ोन न छुएँ।");
        TextView cancel = FancyUi.button(this, "✕  Cancel", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
        TextView ok = FancyUi.button(this, "▶  OK, शुरू करें", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.5f);
        c2.leftMargin = dp(10);
        btnRow.addView(cancel, c1);
        btnRow.addView(ok, c2);

        ok.setOnClickListener(v -> {
            btnRow.removeAllViews();
            statusTv.setText("सर्च चल रही है... Truecaller खुल रहा है");
            NameSearch.Listener l = new NameSearch.Listener() {
                @Override public void onProgress(int done, int total, String number, String name, int f) {
                    int p = total == 0 ? 0 : Math.round(100f * done / total);
                    bar.setProgress(total == 0 ? 0f : (float) done / total);
                    pct.setText(p + "%");
                    FancyUi.gradient(pct, FancyUi.RAINBOW);
                    foundTv.setText(String.valueOf(f));
                    curTv.setText(done + " / " + total + "  •  " + number + (name.isEmpty() ? "  (नाम नहीं मिला)" : "  →  " + name));
                    statusTv.setText("सर्च चल रही है...");
                }

                @Override public void onFinished(boolean okRun, String message, int f, int total) {
                    foundTv.setText(String.valueOf(f));
                    statusTv.setText(okRun
                            ? "डन ✔  " + total + " में से " + f + " के नाम मिले"
                            : "रुक गया: " + message + "  (" + f + " के नाम मिले)");
                    if (okRun) { bar.setProgress(1f); pct.setText("100%"); FancyUi.gradient(pct, FancyUi.RAINBOW); }
                    debug.setVisibility(NameSearch.lastDump.isEmpty() ? View.GONE : View.VISIBLE);
                    showClose.run();
                    reload();
                }
            };
            boolean started = NameSearch.start(PhoneBookActivity.this, PhoneBookActivity.class, numbers, l);
            if (!started) {
                statusTv.setText("कोई सही 10 अंक का नंबर नहीं मिला");
                showClose.run();
                return;
            }
            btnRow.addView(nsStopButton(dlg), new LinearLayout.LayoutParams(-1, -2));
        });
    }

    // ---------------------------------------------------------------- चुनकर डिलीट / सेव वाली सूची

    private PhoneBookStore.Contact byMobile(String mobile) {
        String d = PhoneBookStore.normMobile(mobile);
        for (PhoneBookStore.Contact c : master) if (PhoneBookStore.normMobile(c.mobile).equals(d)) return c;
        return null;
    }

    /** foundMode=false: बिना नाम वाले (सिर्फ़ Delete). true: जिनके नाम मिले (Save + Delete). दबाए रखो = चुनना शुरू, फिर टैप से चुनते जाओ */
    private void openSelectList(final boolean foundMode, final Runnable onChange) {
        final List<PhoneBookStore.Contact> items = new ArrayList<>();
        final java.util.Set<Integer> sel = new java.util.HashSet<>();
        final boolean[] selecting = {false};

        LinearLayout[] sh = FancyUi.shell(this, true, 0xFF101117, 28);
        LinearLayout body = sh[1];
        final TextView title = FancyUi.text(this, "", 20, Color.WHITE, true);
        body.addView(title);
        body.addView(FancyUi.text(this, "दबाए रखो = पहला चुनो, फिर बाक़ी पर टैप करो", 12, 0xFF9FA3B5, false), FancyUi.lp(this, 4));
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(listBox);
        body.addView(sv, new LinearLayout.LayoutParams(-1, dp(380)));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(btns, FancyUi.lp(this, 12));
        final Dialog dlg = FancyUi.show(this, sh[0], true);
        dlg.setOnDismissListener(d -> onChange.run());

        final Runnable[] render = new Runnable[1];
        final Runnable reloadItems = () -> {
            items.clear();
            if (foundMode) {
                for (String[] f : NameSearch.foundList) {
                    PhoneBookStore.Contact c = byMobile(f[0]);
                    if (c != null) items.add(c);
                }
            } else {
                for (PhoneBookStore.Contact c : master) if (namelessHistory(c)) items.add(c);
            }
            sel.clear();
            selecting[0] = false;
        };
        render[0] = () -> {
            title.setText((foundMode ? "नाम मिले: " : "बिना नाम वाले: ") + items.size()
                    + (sel.isEmpty() ? "" : "   ✔ " + sel.size() + " चुने"));
            listBox.removeAllViews();
            for (int i = 0; i < items.size(); i++) {
                final int pos = i;
                PhoneBookStore.Contact c = items.get(i);
                TextView row = new TextView(this);
                String nm = PhoneBookStore.safe(c.name).trim();
                row.setText((nm.isEmpty() ? "(नाम नहीं)" : nm) + "\n" + PhoneBookStore.safe(c.mobile));
                row.setTextSize(15);
                row.setTextColor(Color.WHITE);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                boolean on = sel.contains(pos);
                row.setBackground(box(on ? 0xFF7C3AED : 0xFF1B1D27, 12, on ? 0xFFFFFFFF : 0xFF34374A));
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.topMargin = dp(6);
                row.setOnLongClickListener(v -> {
                    selecting[0] = true;
                    sel.add(pos);
                    render[0].run();
                    return true;
                });
                row.setOnClickListener(v -> {
                    if (!selecting[0]) return;
                    if (!sel.remove(pos)) sel.add(pos);
                    if (sel.isEmpty()) selecting[0] = false;
                    render[0].run();
                });
                listBox.addView(row, rl);
            }
        };
        reloadItems.run();
        render[0].run();

        TextView del = FancyUi.button(this, "🗑  Delete", 0xFFEF4444, 0xFFB91C1C, 0x88FFFFFF);
        TextView close = FancyUi.button(this, "✕  Close", 0xFF23263A, 0xFF1B1D2E, 0xFF9FA3B5);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, -2, 1f);
        b2.leftMargin = dp(8);
        if (foundMode) {
            TextView save = FancyUi.button(this, "✔  Save", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
            save.setOnClickListener(v -> {
                List<PhoneBookStore.Contact> keep = new ArrayList<>();
                if (sel.isEmpty()) keep.addAll(items);
                else for (int p : sel) keep.add(items.get(p));
                for (PhoneBookStore.Contact c : keep) {                 // सेव = ये नाम रखे, समीक्षा वाली सूची से हटे
                    String d = PhoneBookStore.normMobile(c.mobile);
                    for (int i = NameSearch.foundList.size() - 1; i >= 0; i--)
                        if (PhoneBookStore.normMobile(NameSearch.foundList.get(i)[0]).equals(d)) NameSearch.foundList.remove(i);
                }
                toast(keep.size() + " सेव");
                reloadItems.run();
                render[0].run();
            });
            btns.addView(save, b1);
            btns.addView(del, b2);
            LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, -2, 1f);
            b3.leftMargin = dp(8);
            btns.addView(close, b3);
        } else {
            btns.addView(del, b1);
            btns.addView(close, b2);
        }
        close.setOnClickListener(v -> dlg.dismiss());
        del.setOnClickListener(v -> {
            if (sel.isEmpty()) { toast("पहले दबाकर रखो और जिन्हें हटाना है उन्हें चुनो"); return; }
            new AlertDialog.Builder(this)
                    .setMessage(sel.size() + " कस्टमर डिलीट करें?")
                    .setPositiveButton("डिलीट", (d, w) -> {
                        for (int p : sel) {
                            PhoneBookStore.Contact c = items.get(p);
                            store.delete(c);
                            String dd = PhoneBookStore.normMobile(c.mobile);
                            for (int i = NameSearch.foundList.size() - 1; i >= 0; i--)
                                if (PhoneBookStore.normMobile(NameSearch.foundList.get(i)[0]).equals(dd)) NameSearch.foundList.remove(i);
                        }
                        reload();
                        reloadItems.run();
                        render[0].run();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    // ---------------------------------------------------------------- Find: नए कस्टमर ढूँढो

    private void showFindDialog() {
        final String[] opts = {"Red Data से नए कस्टमर", "Jio कस्टमर से नए कस्टमर", "Call History से (Truecaller)"};
        new AlertDialog.Builder(this)
                .setTitle("नए कस्टमर ढूँढो")
                .setItems(opts, (d, which) -> {
                    if (which == 2) showHistoryScan();
                    else runFind(which == 0 ? "Red Data" : "Jio");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runFind(final String what) {
        if (syncing) { toast("खोज पहले से चल रही है"); return; }
        syncing = true;
        toast(what + " में खोज रहा हूँ...");
        new Thread(() -> {
            int added = 0;
            try { added = store.syncFromRedAndJio(); } catch (Exception ignored) { }
            final int n = added;
            syncing = false;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                reload();
                toast(n > 0 ? n + " नए नंबर Phone Book में जुड़े" : "कोई नया नंबर नहीं मिला");
            });
        }).start();
    }

    private void showFindChoice() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("कहाँ से खोजें?")
                .setItems(new String[]{"Truecaller", "Jio FSM"}, (d, which) -> {
                    if (which == 0) showHistoryScan(); else openFsm();
                })
                .show();
    }

    private void openFsm() {
        if (!WhatsAppSendService.isEnabled(this)) {
            toast("पहले Accessibility में \\"Mannat - WhatsApp ऑटो-सेंड\\" चालू करें");
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
            return;
        }
        Intent i = NumberCapture.fsmIntent(this);
        if (i == null) { toast("इस फ़ोन में Jio FSM नहीं मिला"); return; }
        toast("कार्ड खोलें, वह अपने-आप सेव होगा");
        startActivity(i);
    }

    private void showHistoryScan() {
        if (getPackageManager().getLaunchIntentForPackage(NameSearch.TC) == null) {
            toast("इस फ़ोन में Truecaller नहीं मिला");
            return;
        }
        if (!WhatsAppSendService.isEnabled(this)) {
            toast("पहले Accessibility में \"Mannat - WhatsApp ऑटो-सेंड\" चालू करें");
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
            return;
        }
        LinearLayout[] sh = FancyUi.shell(this, true, 0xFF101117, 28);
        LinearLayout body = sh[1];
        body.addView(FancyUi.text(this, "📞 Call History से नाम", 20, Color.WHITE, true));
        final TextView status = FancyUi.text(this, "OK दबाने पर Truecaller खुलेगा और एक-एक नंबर खोलकर नाम + नंबर सेव होगा। बीच में फ़ोन न छुएँ।", 14, 0xFFB6B9C9, false);
        body.addView(status, FancyUi.lp(this, 10));
        final TextView counts = FancyUi.text(this, "", 16, Color.WHITE, true);
        body.addView(counts, FancyUi.lp(this, 10));
        final TextView cur = FancyUi.text(this, "", 13, 0xFF9FA3B5, false);
        body.addView(cur, FancyUi.lp(this, 4));
        final TextView debug = FancyUi.text(this, "🐞 Debug कॉपी करें", 12, 0xFF7C8099, false);
        debug.setVisibility(View.GONE);
        body.addView(debug, FancyUi.lp(this, 8));
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(row, FancyUi.lp(this, 14));
        final Dialog dlg = FancyUi.show(this, sh[0], false);

        debug.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("debug", TcHistory.lastDump));
            toast("Debug कॉपी हो गया");
        });
        final Runnable showClose = () -> {
            row.removeAllViews();
            TextView close = FancyUi.button(this, "✔  Close", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
            close.setOnClickListener(v -> { TcHistory.setListener(null); dlg.dismiss(); reload(); });
            row.addView(close, new LinearLayout.LayoutParams(-1, -2));
        };
        TextView cancel = FancyUi.button(this, "✕  Cancel", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
        TextView ok = FancyUi.button(this, "▶  OK, शुरू करें", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.5f);
        c2.leftMargin = dp(10);
        row.addView(cancel, c1);
        row.addView(ok, c2);
        ok.setOnClickListener(v -> {
            row.removeAllViews();
            status.setText("चल रहा है... Truecaller खुल रहा है");
            TcHistory.Listener l = new TcHistory.Listener() {
                @Override public void onProgress(int seen, int saved, String number, String name) {
                    counts.setText("देखे: " + seen + "   सेव हुए: " + saved);
                    cur.setText(number + (name.isEmpty() ? "  (नाम नहीं मिला)" : "  →  " + name));
                    status.setText("चल रहा है...");
                }

                @Override public void onFinished(boolean okRun, String message, int seen, int saved) {
                    counts.setText("देखे: " + seen + "   सेव हुए: " + saved);
                    status.setText(okRun ? "डन ✔  " + message : "रुक गया: " + message);
                    debug.setVisibility(TcHistory.lastDump.isEmpty() ? View.GONE : View.VISIBLE);
                    showClose.run();
                    reload();
                }
            };
            if (!TcHistory.start(PhoneBookActivity.this, PhoneBookActivity.class, l)) {
                status.setText("पहले से चल रहा है");
                showClose.run();
                return;
            }
            TextView stop = FancyUi.button(this, "■  रोकें", 0xFFEF4444, 0xFFB91C1C, 0x88FFFFFF);
            stop.setOnClickListener(x -> TcHistory.cancel());
            row.addView(stop, new LinearLayout.LayoutParams(-1, -2));
        });
        ok.performClick();                             // सीधे Truecaller खोलो
    }

    private TextView nsStopButton(final android.app.Dialog dlg) {
        TextView stop = FancyUi.button(this, "■  रोकें", 0xFFEF4444, 0xFFB91C1C, 0x88FFFFFF);
        stop.setOnClickListener(v -> NameSearch.cancel());
        return stop;
    }

    private LinearLayout nsBox() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF1B1D27);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(2), 0xFF34374A);
        b.setBackground(g);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        return b;
    }

    private void reload() {
        master.clear();
        master.addAll(store.all());
        applyFilter();
    }

    private static String villageKey(PhoneBookStore.Contact c) {
        return PhoneBookStore.safe(c.village).toLowerCase(Locale.ROOT);
    }

    private void applyFilter() {
        String q = etSearch == null ? "" : etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (PhoneBookStore.Contact c : master) {
            if (selectedKey != null && !villageKey(c).equals(selectedKey)) continue;
            if (!srcFilter.isEmpty() && !sourceHas(c, srcFilter)) continue;
            if (!q.isEmpty()) {
                String hay = (PhoneBookStore.safe(c.name) + " "
                        + PhoneBookStore.safe(c.fatherName) + " "
                        + PhoneBookStore.safe(c.mobile) + " "
                        + PhoneBookStore.safe(c.village) + " "
                        + PhoneBookStore.safe(c.address)).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            if (!hasName(c)) continue;                 // बिना नाम वाले नंबर नहीं दिखाने
            shown.add(c);
        }
        int named = 0;
        for (PhoneBookStore.Contact c : master) if (hasName(c)) named++;
        tvTotal.setText("Contacts = " + named + (shown.size() == named ? "" : "  |  दिख रहे: " + shown.size())
                + (srcFilter.isEmpty() ? "" : "  |  " + srcFilterLabel));
        adapter.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------- स्रोत वाला कार्ड (All / Red Data / Jio / Call History)

    private static boolean hasName(PhoneBookStore.Contact c) {
        String n = PhoneBookStore.safe(c.name);
        return n.matches("(?s).*\\p{L}.*");
    }

    private static boolean sourceHas(PhoneBookStore.Contact c, String key) {
        return PhoneBookStore.safe(c.source).toLowerCase(Locale.ROOT).contains(key.toLowerCase(Locale.ROOT));
    }

    private int sourceCount(String key) {
        if (key.isEmpty()) return master.size();
        int n = 0;
        for (PhoneBookStore.Contact c : master) if (sourceHas(c, key)) n++;
        return n;
    }

    private void openSourceCard() {
        final String[] keys = {"", "Red Data", "Jio", "Call History"};
        final String[] names = {"All", "Red Data", "Jio Customers", "Call History"};
        final int[][] cols = {PALETTE[0], PALETTE[4], PALETTE[1], PALETTE[2]};
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(this);                 // रंगीन किनारी
        GradientDrawable ob = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF7C3AED, 0xFF2563EB, 0xFF059669, 0xFFD97706, 0xFFE11D48});
        ob.setCornerRadius(dp(26));
        outer.setBackground(ob);
        outer.setPadding(dp(3), dp(3), dp(3), dp(3));

        LinearLayout inner = new LinearLayout(this);                 // प्योर ब्लैक कार्ड
        inner.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0xFF000000);
        ib.setCornerRadius(dp(23));
        inner.setBackground(ib);
        inner.setPadding(dp(16), dp(16), dp(16), dp(10));

        TextView t = new TextView(this);
        t.setText("किसके कस्टमर देखने हैं?");
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(12));
        inner.addView(t);

        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i], nm = names[i];
            boolean on = key.equals(srcFilter);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cols[i][0], cols[i][1]});
            bg.setCornerRadius(dp(16));
            bg.setStroke(dp(on ? 3 : 1), on ? 0xFFFFFFFF : 0xB3FFFFFF);
            TextView b = new TextView(this);
            b.setText((on ? "✔  " : "") + nm + "   (" + sourceCount(key) + ")");
            b.setTextColor(Color.WHITE);
            b.setTextSize(17);
            b.setTypeface(null, android.graphics.Typeface.BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(14), dp(14), dp(14), dp(14));
            b.setBackground(bg);
            b.setOnClickListener(v -> {
                srcFilter = key;
                srcFilterLabel = nm;
                applyFilter();
                listView.setSelection(0);
                dlg.dismiss();
                if (!key.isEmpty()) toast(nm + " के कस्टमर दिख रहे हैं। Message दबाने पर इन्हीं को जाएगा।");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(10);
            inner.addView(b, lp);
        }
        outer.addView(inner, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(outer);
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.86f), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void updateVillageButton() {
        btnVillage.setText(selectedLabel);
    }

    private void pickVillage() {
        final HashMap<String, String> display = new HashMap<>();
        HashMap<String, Integer> counts = new HashMap<>();
        int none = 0;
        for (PhoneBookStore.Contact c : master) {
            String k = villageKey(c);
            if (k.isEmpty()) { none++; continue; }
            if (!display.containsKey(k)) display.put(k, PhoneBookStore.safe(c.village));
            Integer old = counts.get(k);
            counts.put(k, old == null ? 1 : old + 1);
        }
        List<String> keys = new ArrayList<>(display.keySet());
        Collections.sort(keys, (a, b) -> display.get(a).compareToIgnoreCase(display.get(b)));

        final List<String> itemKeys = new ArrayList<>();
        final List<String> itemNames = new ArrayList<>();
        final List<Integer> itemCounts = new ArrayList<>();
        itemKeys.add(null);
        itemNames.add("All Village");
        itemCounts.add(master.size());
        for (String k : keys) {
            itemKeys.add(k);
            itemNames.add(display.get(k));
            itemCounts.add(counts.get(k));
        }
        if (none > 0) {
            itemKeys.add("");
            itemNames.add("बिना गाँव");
            itemCounts.add(none);
        }

        final android.app.Dialog vDlg = new android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout vRoot = new LinearLayout(this);
        vRoot.setOrientation(LinearLayout.VERTICAL);
        vRoot.setBackground(VillageUi.panelBg(this, 0));

        LinearLayout vHead = new LinearLayout(this);
        vHead.setOrientation(LinearLayout.HORIZONTAL);
        vHead.setGravity(Gravity.CENTER_VERTICAL);
        vHead.setPadding(dp(16), dp(18), dp(10), dp(10));

        TextView vTitle = new TextView(this);
        vTitle.setText("Villages (" + keys.size() + ")");
        vTitle.setTextColor(Color.WHITE);
        vTitle.setTextSize(19);
        vTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        vHead.addView(vTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView vClose = new TextView(this);
        vClose.setText("✕");
        vClose.setTextColor(Color.WHITE);
        vClose.setTextSize(24);
        vClose.setPadding(dp(12), dp(2), dp(12), dp(2));
        vHead.addView(vClose);
        vRoot.addView(vHead);

        android.widget.ScrollView vSv = new android.widget.ScrollView(this);
        LinearLayout vList = new LinearLayout(this);
        vList.setOrientation(LinearLayout.VERTICAL);
        vList.setPadding(dp(14), dp(6), dp(14), dp(16));
        vSv.addView(vList);

        // ---------- दबाकर रखो = कई गाँव चुनो, फिर एक साथ डिलीट ----------
        final boolean[] selecting = {false};
        final java.util.LinkedHashMap<String, Integer> picked = new java.util.LinkedHashMap<>();   // गाँव key -> कस्टमर गिनती
        final List<Runnable> unmark = new ArrayList<>();
        final TextView vDelete = new TextView(this);
        vDelete.setTextColor(Color.WHITE);
        vDelete.setTextSize(17);
        vDelete.setTypeface(null, android.graphics.Typeface.BOLD);
        vDelete.setGravity(Gravity.CENTER);
        vDelete.setPadding(dp(12), dp(14), dp(12), dp(14));
        vDelete.setBackground(box(0xFFDC2626, 16, 0));
        vDelete.setVisibility(View.GONE);

        final Runnable refresh = () -> {
            selecting[0] = !picked.isEmpty();
            int total = 0;
            for (int n : picked.values()) total += n;
            vTitle.setText(selecting[0] ? picked.size() + " गाँव चुने" : "Villages (" + keys.size() + ")");
            vDelete.setText("🗑 डिलीट (" + picked.size() + " गाँव, " + total + " कस्टमर)");
            vDelete.setVisibility(selecting[0] ? View.VISIBLE : View.GONE);
        };

        // चुनाव चालू हो तो Back / ✕ पहले सिर्फ़ चुनाव हटाए
        final Runnable clearPicked = () -> {
            picked.clear();
            for (Runnable r : unmark) r.run();
            refresh.run();
        };
        vClose.setOnClickListener(v -> {
            if (selecting[0]) clearPicked.run();
            else vDlg.dismiss();
        });
        vDlg.setOnKeyListener((d, keyCode, ev) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && selecting[0]) {
                if (ev.getAction() == android.view.KeyEvent.ACTION_UP) clearPicked.run();
                return true;
            }
            return false;
        });

        vDelete.setOnClickListener(v -> {
            final java.util.Set<String> chosen = new java.util.HashSet<>(picked.keySet());
            int total = 0;
            for (int n : picked.values()) total += n;
            VillageUi.confirmDelete(this, "चुने हुए " + chosen.size() + " गाँव", total, 4, () -> {
                vDlg.dismiss();
                deleteVillagesByKeys(chosen);
            }, null);
        });

        for (int idx = 0; idx < itemNames.size(); idx++) {
            final int wIdx = idx;
            final String k = itemKeys.get(wIdx);
            final String vName = itemNames.get(wIdx);
            final int cnt = itemCounts.get(wIdx);

            LinearLayout vc = VillageUi.card(this, idx, vName, String.valueOf(cnt));
            final Runnable onSelect = () -> {
                selectedKey = k;
                selectedLabel = vName;
                updateVillageButton();
                applyFilter();
                listView.setSelection(0);
                vDlg.dismiss();
            };

            if (k == null || k.isEmpty()) {
                vc.setOnClickListener(v -> { if (!selecting[0]) onSelect.run(); });
                vList.addView(vc, VillageUi.cardLp(this));
            } else {
                final TextView nameView = (TextView) vc.getChildAt(0);
                final android.graphics.drawable.GradientDrawable cardBg =
                        (android.graphics.drawable.GradientDrawable) vc.getBackground();
                final Runnable clearMark = () -> {
                    nameView.setText(vName);
                    cardBg.setStroke(dp(1), 0xB3FFFFFF);
                };
                unmark.add(clearMark);
                final Runnable toggle = () -> {
                    if (picked.remove(k) != null) {
                        clearMark.run();
                    } else {
                        picked.put(k, cnt);
                        nameView.setText("✅ " + vName);
                        cardBg.setStroke(dp(4), 0xFFFFE234);
                    }
                    refresh.run();
                };
                vc.setOnClickListener(v -> {
                    if (selecting[0]) toggle.run();
                    else onSelect.run();
                });
                final int cardIdx = idx;
                View swipeCard = wrapVillageSwipeDelete(vc, selecting, () -> {
                    vc.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    if (!picked.containsKey(k)) toggle.run();
                }, () -> {
                    vDlg.dismiss();
                    deleteVillageByKey(k, vName, cnt);
                }, () -> {
                    vDlg.dismiss();
                    editVillageNameCard(k, vName, cnt, cardIdx);
                });
                vList.addView(swipeCard, VillageUi.cardLp(this));
            }
        }

        vRoot.addView(vSv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(-1, -2);
        delLp.setMargins(dp(14), dp(4), dp(14), dp(14));
        vRoot.addView(vDelete, delLp);
        vDlg.setContentView(vRoot);
        vDlg.show();
        if (vDlg.getWindow() != null) {
            vDlg.getWindow().setBackgroundDrawable(new ColorDrawable(0xFF022C22));
            vDlg.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    /** लेफ़्ट या राइट स्लाइड करने पर गाँव डिलीट करने वाला रैपर */
    private View wrapVillageSwipeDelete(final View cardView, final boolean[] selecting, final Runnable onLong,
                                        final Runnable onDelete, final Runnable onDouble) {
        final FrameLayout wrap = new FrameLayout(this);
        final FrameLayout bg = new FrameLayout(this);
        bg.setBackground(box(0xFFDC2626, 16, 0));
        bg.setVisibility(View.INVISIBLE);

        TextView leftLbl = new TextView(this);
        leftLbl.setText("🗑 Delete");
        leftLbl.setTextColor(Color.WHITE);
        leftLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        leftLbl.setPadding(dp(16), 0, dp(16), 0);
        bg.addView(leftLbl, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));

        TextView rightLbl = new TextView(this);
        rightLbl.setText("🗑 Delete");
        rightLbl.setTextColor(Color.WHITE);
        rightLbl.setTypeface(null, android.graphics.Typeface.BOLD);
        rightLbl.setPadding(dp(16), 0, dp(16), 0);
        bg.addView(rightLbl, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));

        wrap.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        wrap.addView(cardView, new FrameLayout.LayoutParams(-1, -2));

        final float[] downX = {0f};
        final boolean[] swiped = {false};
        cardView.setOnTouchListener(new View.OnTouchListener() {
            final GestureDetector gd = new GestureDetector(PhoneBookActivity.this,
                    new GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onDown(MotionEvent e) {
                            downX[0] = e.getRawX();
                            swiped[0] = false;
                            return true;
                        }

                        @Override
                        public boolean onSingleTapConfirmed(MotionEvent e) {   // डबल-टैप का इंतज़ार करके तब एक टैप माना जाए
                            if (!swiped[0] && !selecting[0]) cardView.callOnClick();
                            return true;
                        }

                        @Override
                        public boolean onSingleTapUp(MotionEvent e) {          // चुनाव के समय टैप तुरंत गिना जाए
                            if (!swiped[0] && selecting[0]) cardView.callOnClick();
                            return true;
                        }

                        @Override
                        public boolean onDoubleTapEvent(MotionEvent e) {
                            if (selecting[0] && !swiped[0] && e.getActionMasked() == MotionEvent.ACTION_UP) {
                                cardView.callOnClick();
                            }
                            return true;
                        }

                        @Override
                        public void onLongPress(MotionEvent e) {
                            if (!swiped[0] && !selecting[0]) onLong.run();
                        }

                        @Override
                        public boolean onDoubleTap(MotionEvent e) {            // डबल क्लिक = गाँव का नाम सुधारने वाला रंगीन कार्ड
                            if (!swiped[0] && !selecting[0] && onDouble != null) onDouble.run();
                            return true;
                        }
                    });

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                gd.onTouchEvent(ev);
                if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getRawX() - downX[0];
                    if (!selecting[0] && Math.abs(dx) > dp(24)) {
                        swiped[0] = true;
                        if (wrap.getParent() != null) {
                            wrap.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        cardView.setTranslationX(dx);
                        bg.setVisibility(View.VISIBLE);
                    }
                } else if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    float tx = cardView.getTranslationX();
                    if (Math.abs(tx) > dp(110)) {
                        cardView.setTranslationX(0f);
                        bg.setVisibility(View.INVISIBLE);
                        if (onDelete != null) onDelete.run();
                        return true;
                    }
                    cardView.animate().translationX(0f).setDuration(150)
                            .withEndAction(() -> bg.setVisibility(View.INVISIBLE)).start();
                }
                return true;
            }
        });
        return wrap;
    }

    /** डबल क्लिक: Red Data जैसा रंगीन "गाँव का नाम सुधारें" कार्ड. Back दबाते ही नाम सेव */
    private void editVillageNameCard(final String targetKey, final String curName, int count, int idx) {
        VillageUi.editName(this, curName, count, idx, newName -> {
            List<PhoneBookStore.Contact> allList = store.all();
            int updated = 0;
            for (PhoneBookStore.Contact c : allList) {
                if (villageKey(c).equals(targetKey)) {
                    c.village = newName;
                    updated++;
                }
            }
            store.saveAll(allList);
            if (targetKey.equals(selectedKey)) {
                selectedKey = newName.toLowerCase(Locale.ROOT);
                selectedLabel = newName;
                updateVillageButton();
            }
            reload();
            toast(updated + " कस्टमर का गाँव \"" + newName + "\" हो गया ✅");
        }, this::pickVillage);
    }

    private void deleteVillageByKey(final String targetKey, final String vName, int count) {
        List<PhoneBookStore.Contact> allList = store.all();
        List<PhoneBookStore.Contact> kept = new ArrayList<>();
        for (PhoneBookStore.Contact c : allList) {
            if (!villageKey(c).equals(targetKey)) kept.add(c);
        }
        store.saveAll(kept);
        if (targetKey.equals(selectedKey)) {
            selectedKey = null;
            selectedLabel = ALL_VILLAGES;
            updateVillageButton();
        }
        reload();
        toast("\"" + vName + "\" (" + count + ") डिलीट हो गया");
        pickVillage();
    }

    /** चुने हुए सभी गाँवों के कस्टमर एक साथ डिलीट */
    private void deleteVillagesByKeys(final java.util.Set<String> targets) {
        List<PhoneBookStore.Contact> allList = store.all();
        List<PhoneBookStore.Contact> kept = new ArrayList<>();
        for (PhoneBookStore.Contact c : allList) {
            if (!targets.contains(villageKey(c))) kept.add(c);
        }
        store.saveAll(kept);
        if (selectedKey != null && targets.contains(selectedKey)) {
            selectedKey = null;
            selectedLabel = ALL_VILLAGES;
            updateVillageButton();
        }
        reload();
        toast(targets.size() + " गाँव (" + (allList.size() - kept.size()) + " कस्टमर) डिलीट हो गए");
        pickVillage();
    }

    // ---------------------------------------------------------------- कार्ड की सूची (रंगीन)

    private static final class Holder {
        FrameLayout bin;
        LinearLayout card;
        TextView name, info;
        View call, wa;
    }

    private int lightenColor(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r += (255 - r) * 4 / 10; g += (255 - g) * 4 / 10; b += (255 - b) * 4 / 10;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private TextView cardButton(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(Color.WHITE);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(10), dp(8), dp(10));
        b.setBackground(box(0x55000000, 14, 0x99FFFFFF));
        return b;
    }

    /** चौरस, गोल कोनों वाला छोटा बटन: बीच में रंगीन आइकन */
    private View iconTile(int type, int bgColor, int iconColor) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(box(bgColor, 14, 0xCCFFFFFF));
        f.setClickable(true);
        GlyphIcon g = new GlyphIcon(this, type, iconColor);
        f.addView(g, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        return f;
    }

    private ImageView binIcon(int gravity) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.rd_ic_delete);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(84), -1, gravity));
        return iv;
    }

    private final class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            Holder h;
            if (cv == null) {
                h = new Holder();
                FrameLayout wrap = new FrameLayout(PhoneBookActivity.this);
                wrap.setPadding(0, 0, 0, dp(10));

                h.bin = new FrameLayout(PhoneBookActivity.this);
                h.bin.setId(R.id.binLayer);
                h.bin.setBackground(box(0xFFDC2626, 18, 0));
                h.bin.setVisibility(View.INVISIBLE);
                h.bin.addView(binIcon(Gravity.LEFT));
                h.bin.addView(binIcon(Gravity.RIGHT));
                wrap.addView(h.bin, new FrameLayout.LayoutParams(-1, -1));

                h.card = new LinearLayout(PhoneBookActivity.this);
                h.card.setId(R.id.card);
                h.card.setOrientation(LinearLayout.HORIZONTAL);
                h.card.setGravity(Gravity.CENTER_VERTICAL);
                h.card.setPadding(dp(14), dp(9), dp(12), dp(9));
                LinearLayout left = new LinearLayout(PhoneBookActivity.this);
                left.setOrientation(LinearLayout.VERTICAL);

                h.name = new TextView(PhoneBookActivity.this);
                h.name.setTextSize(26);                         // मुख्य नाम सबसे बड़ा
                h.name.setTextColor(Color.WHITE);
                h.name.setTypeface(null, android.graphics.Typeface.BOLD);
                h.name.setMaxLines(1);
                h.name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                h.name.setIncludeFontPadding(false);
                left.addView(h.name);

                h.info = new TextView(PhoneBookActivity.this);
                h.info.setTextSize(12.5f);                      // बाक़ी जानकारी नाम से छोटी
                h.info.setTextColor(0xFFF1F2FF);
                h.info.setIncludeFontPadding(false);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
                ilp.topMargin = dp(5);
                left.addView(h.info, ilp);
                h.card.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));

                LinearLayout btns = new LinearLayout(PhoneBookActivity.this);
                btns.setOrientation(LinearLayout.VERTICAL);
                h.call = iconTile(GlyphIcon.CALL, 0xFF1D4ED8, 0xFF4ADE80);
                h.wa = iconTile(GlyphIcon.WA, 0xFF0A1A12, 0xFF22C55E);
                btns.addView(h.call, new LinearLayout.LayoutParams(dp(46), dp(46)));
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(dp(46), dp(46));
                wlp.topMargin = dp(8);
                btns.addView(h.wa, wlp);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
                blp.leftMargin = dp(10);
                h.card.addView(btns, blp);

                wrap.addView(h.card, new FrameLayout.LayoutParams(-1, -2));
                wrap.setTag(h);
                cv = wrap;
            } else {
                h = (Holder) cv.getTag();
            }

            h.card.animate().cancel();
            h.card.setTranslationX(0f);
            h.bin.setVisibility(View.INVISIBLE);

            final PhoneBookStore.Contact c = shown.get(pos);
            int[] pal = PALETTE[pos % PALETTE.length];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[0], pal[1]});
            g.setCornerRadius(dp(18));
            g.setStroke(dp(2), lightenColor(pal[0]));
            h.card.setBackground(g);
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                h.card.setElevation(dp(6));
                h.card.setOutlineSpotShadowColor(pal[0]);
                h.card.setOutlineAmbientShadowColor(pal[0]);
            }

            String nm = PhoneBookStore.safe(c.name);
            h.name.setText(nm.isEmpty() ? "बिना नाम" : nm);

            StringBuilder d = new StringBuilder();
            if (!PhoneBookStore.safe(c.fatherName).isEmpty()) d.append("पिता: ").append(PhoneBookStore.safe(c.fatherName));
            if (!PhoneBookStore.safe(c.mobile).isEmpty()) {
                if (d.length() > 0) d.append("\n");
                d.append("मोबाइल: ").append(PhoneBookStore.safe(c.mobile));
            }
            if (!PhoneBookStore.safe(c.village).isEmpty()) {
                if (d.length() > 0) d.append("\n");
                d.append("गाँव: ").append(PhoneBookStore.safe(c.village));
            }
            if (!PhoneBookStore.safe(c.address).isEmpty()) {
                if (d.length() > 0) d.append("\n");
                d.append("पता: ").append(PhoneBookStore.safe(c.address));
            }
            if (!PhoneBookStore.safe(c.source).isEmpty()) {
                if (d.length() > 0) d.append("\n");
                d.append("स्रोत: ").append(PhoneBookStore.safe(c.source));
            }
            if (!PhoneBookStore.safe(c.waSent).isEmpty()) {
                if (d.length() > 0) d.append("\n");
                if (c.waSent.equals("Not on WhatsApp")) d.append("WhatsApp: नंबर WhatsApp पर नहीं");
                else d.append("WhatsApp: भेजा ").append(c.waSent);
            }
            String note = SendNotes.get(PhoneBookActivity.this, c.mobile);
            if (!note.isEmpty() && !"Not on WhatsApp".equals(c.waSent)) {
                if (d.length() > 0) d.append("\n");
                d.append("⚠ ").append(note);
            }
            h.info.setText(d.toString());

            h.call.setOnClickListener(v -> callNumber(c.mobile));
            h.wa.setOnClickListener(v -> sendWhatsApp(c));
            return cv;
        }
    }

    // ---------------------------------------------------------------- कॉल

    private String tenDigits(String raw) {
        String d = PhoneBookStore.normMobile(raw);
        if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);   // +91 हटाओ
        else if (d.length() == 11 && d.startsWith("0")) d = d.substring(1); // शुरू का 0 हटाओ
        else if (d.length() > 10) d = d.substring(0, 10);
        return d;
    }

    private void callNumber(String raw) {
        String d = tenDigits(raw);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return; }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCall = d;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        dial(d, true);
    }

    private void dial(String d, boolean direct) {
        try {
            startActivity(new Intent(direct ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + d)));
        } catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + d))); }
            catch (Exception ignored) { toast("कॉल नहीं लग पाई"); }
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_PHONE_PERM && !syncing && !waActive) runSync();
        if (code == REQ_CALL && !pendingCall.isEmpty()) {
            String d = pendingCall;
            pendingCall = "";
            dial(d, res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED);
        }
    }

    // ---------------------------------------------------------------- WhatsApp (एक कस्टमर): फ़ोटो ऊपर + मैसेज नीचे

    private String fillMsg(PhoneBookStore.Contact c) {
        String name = PhoneBookStore.safe(c.name).trim();
        String village = PhoneBookStore.safe(c.village).trim();
        String mobile = PhoneBookStore.safe(c.mobile).trim();
        boolean hasTokens = msg.contains("{नाम}") || msg.contains("{name}");
        String body = msg.replace("{नाम}", name).replace("{name}", name)
                .replace("{गाँव}", village).replace("{मोबाइल}", mobile);
        if (hasTokens) return body.trim();
        StringBuilder h = new StringBuilder("🙏 नमस्ते");
        if (!name.isEmpty()) h.append(' ').append(name).append(" जी");
        h.append(",\n");
        if (!village.isEmpty()) h.append("\nगाँव  :  ").append(village).append(",");
        if (!mobile.isEmpty()) h.append("\nMo  :  ").append(mobile);
        return (h.toString().trim() + "\n\n" + body).trim();
    }

    private void sendWhatsApp(PhoneBookStore.Contact c) {
        if (WhatsAppSendService.needPhoto(this)) return;
        String d = tenDigits(c.mobile);
        if (d.length() < 10) {
            SendDiagnostics.start(this, "Phone Book Activity", c.mobile);
            SendDiagnostics.fail(this, "Validate number", "Mobile number must contain 10 digits");
            store.setSent(c, "No mobile number");
            c.waSent = "No mobile number";
            reload();
            toast("इस कस्टमर का सही मोबाइल नंबर नहीं है");
            return;
        }
        final boolean auto = WhatsAppSendService.isEnabled();
        waActive = false;
        waAuto = false;
        waOpened = false;
        if (auto) {
            singleSend = c;
        } else {
            WhatsAppSendService.warnIfOff(this);
        }
        if (!openChat(c, auto) && auto) {
            WhatsAppSendService.cancel();
            singleSend = null;
        }
    }

    private PhoneBookStore.Contact singleSend;   // अकेले बटन से भेजा गया, नतीजे का इंतज़ार

    /** फ़ोटो हो तो फ़ोटो ऊपर + मैसेज नीचे; फ़ोटो न हो तो सिर्फ़ मैसेज */
    private boolean openChat(PhoneBookStore.Contact c, boolean auto) {
        String d = tenDigits(c.mobile);
        SendDiagnostics.start(this, "Phone Book Activity", c.mobile);
        if (d.length() < 10) {
            SendDiagnostics.fail(this, "Validate number", "Mobile number must contain 10 digits");
            store.setSent(c, "No mobile number");
            c.waSent = "No mobile number";
            reload();
            toast("इस कस्टमर का सही मोबाइल नंबर नहीं है");
            return false;
        }
        String num = "91" + d;
        CardMaker.Data cd = new CardMaker.Data();
        cd.type = CardMaker.PHONE;
        cd.name = PhoneBookStore.safe(c.name); cd.father = PhoneBookStore.safe(c.fatherName);
        cd.mobile = PhoneBookStore.safe(c.mobile); cd.village = PhoneBookStore.safe(c.village);
        cd.address = PhoneBookStore.safe(c.address);
        StringBuilder keep = new StringBuilder();
        for (String line : msg.split("\n", -1)) {
            if (line.contains("{नाम}") || line.contains("{name}") || line.contains("{गाँव}") || line.contains("{मोबाइल}")) continue;
            keep.append(line).append('\n');
        }
        File card = CardMaker.make(this, cd, keep.toString().trim());
        if (card == null) { SendDiagnostics.fail(this, "Build card", "CardMaker returned null; check offer photo and card data"); toast("कार्ड नहीं बन पाया (फ़ोटो जाँचें)"); return false; }
        boolean ok = auto ? WhatsAppSendService.sendCard(-1, "PB", num, card)
                : WhatsAppSendService.launchCard(this, num, card);
        if (!ok) { SendDiagnostics.fail(this, "Start WhatsApp send", "sendCard/launchCard returned false"); toast("WhatsApp नहीं खुला"); }
        return ok;
    }

    // ---------------------------------------------------------------- "+ Add" एक क्लिक: मैसेज और फ़ोटो जोड़ना

    private void saveMsg() {
        getSharedPreferences(OFFER_PREF, MODE_PRIVATE).edit().putString("msg", msg).apply();
    }

    private void openOfferDialog() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(14), dp(18), dp(14));

        final EditText mBox = new EditText(this);
        mBox.setHint("मैसेज लिखिए ({नाम} लिखने पर कस्टमर का नाम आएगा)");
        mBox.setText(msg);
        mBox.setMinLines(4);
        mBox.setGravity(Gravity.TOP);
        mBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        col.addView(mBox, new LinearLayout.LayoutParams(-1, -2));

        // Jio स्क्रीन जैसा: यहीं से फ़ोटो जोड़ो / बदलो; भेजते समय फ़ोटो + नीचे कैप्शन में मैसेज
        OfferPhoto.screen = "phone";
        col.addView(new OfferPhotoRow(this));

        TextView hint = new TextView(this);
        hint.setText("ऊपर चुनी हुई फ़ोटो जाएगी और यह मैसेज उसके नीचे कैप्शन में।\n\"Message\" बटन पर एक क्लिक = सब कस्टमर को भेजना (टाइमिंग चुनकर)।");
        hint.setTextSize(12);
        hint.setTextColor(0xFF777777);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = dp(10);
        col.addView(hint, hlp);

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        new AlertDialog.Builder(this)
                .setTitle("मैसेज व फ़ोटो")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    msg = mBox.getText().toString();
                    saveMsg();
                    toast("सेव हो गया");
                })
                .setNegativeButton("Close", null)
                .show();
    }

    // ---------------------------------------------------------------- "+ Add" डबल क्लिक: सबको मैसेज (टाइमिंग के साथ)

    private ArrayList<PhoneBookStore.Contact> eligible() {
        ArrayList<PhoneBookStore.Contact> out = new ArrayList<>();
        for (PhoneBookStore.Contact c : shown)
            if (tenDigits(c.mobile).length() >= 10 && PhoneBookStore.safe(c.waSent).isEmpty()) out.add(c);
        return out;
    }

    private ArrayList<PhoneBookStore.Contact> sentOnes() {
        ArrayList<PhoneBookStore.Contact> out = new ArrayList<>();
        for (PhoneBookStore.Contact c : shown)
            if (tenDigits(c.mobile).length() >= 10 && !PhoneBookStore.safe(c.waSent).isEmpty()) out.add(c);
        return out;
    }

    private int waDelay() {
        int d = getSharedPreferences(OFFER_PREF, MODE_PRIVATE).getInt("wa_delay", 3);
        return Math.max(1, Math.min(600, d));
    }

    private static int num(EditText e, int def) {
        try { return Integer.parseInt(e.getText().toString().trim()); } catch (Exception x) { return def; }
    }

    private static String fmt(long s) {
        long h = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sc) : String.format(Locale.US, "%d:%02d", m, sc);
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setTextSize(13);
        t.setText(s);
        t.setPadding(0, dp(10), 0, 0);
        return t;
    }

    private void startQueue() {
        if (waActive) { toast("भेजना पहले से चल रहा है"); return; }
        if (WhatsAppSendService.needPhoto(this)) return;
        final ArrayList<PhoneBookStore.Contact> q = eligible();
        final ArrayList<PhoneBookStore.Contact> sent = sentOnes();
        if (q.isEmpty()) {
            if (sent.isEmpty()) {
                toast("भेजने के लिए नंबर नहीं मिले");
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("सबको मैसेज जा चुका है")
                    .setMessage(sent.size() + " कस्टमर को पहले ही मैसेज जा चुका है (या नंबर WhatsApp पर नहीं है).\n\n"
                            + "नया राउंड शुरू करें? इससे निशान हट जाएँगे और मैसेज सबको दोबारा जा सकेगा (जैसे 2-4 दिन बाद).")
                    .setPositiveButton("नया राउंड", (d, w) -> {
                        for (PhoneBookStore.Contact c : sent) if (!"Not on WhatsApp".equals(c.waSent)) store.setSent(c, "");
                        reload();
                        startQueue();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        final boolean auto = WhatsAppSendService.isEnabled();
        final SharedPreferences sp = getSharedPreferences(OFFER_PREF, MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), 0);
        TextView info = new TextView(this);
        info.setTextSize(14);
        final EditText sec = new EditText(this);
        sec.setInputType(InputType.TYPE_CLASS_NUMBER);
        sec.setText(String.valueOf(waDelay()));
        final EditText mins = new EditText(this);
        mins.setInputType(InputType.TYPE_CLASS_NUMBER);
        mins.setText(String.valueOf(sp.getInt("wa_minutes", 30)));
        String skipNote = sent.isEmpty() ? "" : sent.size() + " कस्टमर को पहले मैसेज जा चुका है, उन्हें छोड़ देंगे।\n\n";
        String photoNote = "";
        if (auto) {
            info.setText(skipNote + photoNote
                    + "Auto मोड: ऐप हर कस्टमर के लिए WhatsApp खोलकर Send दबाएगा, वापस आएगा और अगले से पहले रुकेगा। "
                    + "जिनका नंबर WhatsApp पर नहीं है उन्हें छोड़ देगा। स्क्रीन चालू रखें और बीच में फ़ोन इस्तेमाल न करें।\n\n"
                    + "ध्यान: WhatsApp बहुत ज़्यादा ऑटो-मैसेज पर नंबर रोक सकता है। पहले थोड़े कस्टमर से शुरू करें।");
            box.addView(info);
            box.addView(label("हर मैसेज के बीच कितने सेकंड रुकें (1 - 600):"));
            box.addView(sec);
            box.addView(label("कितने मिनट बाद रुक जाएँ (0 = सब पूरे होने तक):"));
            box.addView(mins);
        } else {
            info.setText(skipNote
                    + "Manual मोड: हर कस्टमर के लिए WhatsApp मैसेज तैयार करके खुलेगा। Send दबाइए और वापस आइए।\n\n"
                    + "अपने-आप भेजने के लिए फ़ोन की Accessibility सेटिंग में \"Mannat - WhatsApp ऑटो-सेंड\" चालू करें।");
            box.addView(info);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle((srcFilter.isEmpty() ? "" : srcFilterLabel + " के ") + q.size() + " कस्टमर को WhatsApp भेजें?")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    waEndMs = 0;
                    if (auto) {
                        int v = Math.max(1, Math.min(600, num(sec, 3)));
                        int m = Math.max(0, Math.min(600, num(mins, 30)));
                        sp.edit().putInt("wa_delay", v).putInt("wa_minutes", m).apply();
                        if (m > 0) waEndMs = System.currentTimeMillis() + m * 60000L;
                    }
                    waFailed.clear();
                    waQueue = q;
                    waIndex = 0;
                    waActive = true;
                    waAuto = auto;
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    openQueued();
                })
                .setNegativeButton("Cancel", null);
        if (!auto) {
            b.setNeutralButton("Auto चालू करें", (d, w) -> startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }
        b.show();
    }

    /** इस बार जिन कस्टमर को नहीं गया: नाम, नंबर और कारण */
    private final ArrayList<String> waFailed = new ArrayList<>();

    private void showFailed() {
        if (waFailed.isEmpty() || isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(waFailed.size() + " को नहीं गया")
                .setMessage(android.text.TextUtils.join("\n\n", waFailed))
                .setPositiveButton("OK", null)
                .show();
        waFailed.clear();
    }

    private void finishQueue() {
        showFailed();
        waActive = false;
        waAuto = false;
        waOpened = false;
        waEndMs = 0;
        uiHandler.removeCallbacksAndMessages(null);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void openQueued() {
        PhoneBookStore.Contact c = waQueue.get(waIndex);
        waIndex++;
        waOpened = true;
        if (!openChat(c, waAuto)) {
            if (waAuto) WhatsAppSendService.cancel();
            finishQueue();
            toast("WhatsApp नहीं खुला - भेजना रोक दिया");
        }
    }

    private void markSent(PhoneBookStore.Contact c) {
        String now = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date());
        c.waSent = now;
        store.setSent(c, now);
        reload();
    }

    private void showNext() {
        if (waIndex >= waQueue.size()) {
            finishQueue();
            Toast.makeText(this, "सब मैसेज पूरे ✅", Toast.LENGTH_LONG).show();
            return;
        }
        PhoneBookStore.Contact c = waQueue.get(waIndex);
        new AlertDialog.Builder(this)
                .setTitle("अगला: " + (waIndex + 1) + " / " + waQueue.size())
                .setMessage(PhoneBookStore.safe(c.name) + "\n" + PhoneBookStore.safe(c.mobile))
                .setCancelable(false)
                .setPositiveButton("WhatsApp खोलो", (d, w) -> openQueued())
                .setNeutralButton("Skip", (d, w) -> { waIndex++; showNext(); })
                .setNegativeButton("Stop", (d, w) -> finishQueue())
                .show();
    }

    private void autoNext() {
        PhoneBookStore.Contact c = waQueue.get(waIndex - 1);
        int r = WhatsAppSendService.result;
        if (r == 1) {
            markSent(c);
        } else if (r == 3) {
            c.waSent = "Not on WhatsApp";
            store.setSent(c, "Not on WhatsApp");
            waFailed.add(PhoneBookStore.safe(c.name) + " (" + c.mobile + "): यह नंबर WhatsApp पर नहीं है");
            reload();
            toast(PhoneBookStore.safe(c.name) + " (" + c.mobile + "): यह नंबर WhatsApp पर नहीं है");
        } else if (r == 4) {
            markSent(c);
            waFailed.add(PhoneBookStore.safe(c.name) + " (" + c.mobile + "): मैसेज गया, फ़ोटो नहीं");
        } else {
            String why = WhatsAppSendService.failReason;
            if (why == null || why.isEmpty()) why = "Send दबने की पुष्टि नहीं हुई";
            waFailed.add(PhoneBookStore.safe(c.name) + " (" + c.mobile + "): " + why);
            toast(PhoneBookStore.safe(c.name) + ": " + why);
        }
        showCountdown();
    }

    private void showCountdown() {
        if (waIndex >= waQueue.size()) {
            finishQueue();
            Toast.makeText(this, "सब मैसेज पूरे ✅", Toast.LENGTH_LONG).show();
            return;
        }
        final PhoneBookStore.Contact next = waQueue.get(waIndex);
        long now = System.currentTimeMillis();
        long gap = waDelay() * 1000L;
        if (waEndMs > 0 && now + gap > waEndMs) {
            int rest = waQueue.size() - waIndex;
            finishQueue();
            new AlertDialog.Builder(this)
                    .setTitle("समय पूरा")
                    .setMessage(rest + " कस्टमर बाक़ी हैं। बाद में \"Message\" पर फिर एक क्लिक करें - यह अगले कस्टमर से आगे चलेगा।")
                    .setPositiveButton("OK", null).show();
            return;
        }
        countdown("पूरे " + waIndex + " / " + waQueue.size(), "अगला: " + PhoneBookStore.safe(next.name), now + gap, this::openQueued);
    }

    private void countdown(String title, final String what, final long targetMs, final Runnable then) {
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(" ")
                .setCancelable(false)
                .setNegativeButton("Stop", (x, w) -> finishQueue())
                .create();
        d.show();
        uiHandler.post(new Runnable() {
            @Override public void run() {
                long left = targetMs - System.currentTimeMillis();
                if (left <= 0) {
                    d.dismiss();
                    then.run();
                    return;
                }
                d.setMessage(what + " - " + fmt((left + 999) / 1000) + " में\nस्क्रीन चालू रखें।");
                uiHandler.postDelayed(this, 1000);
            }
        });
    }

    // ---------------------------------------------------------------- डिलीट और एडिट

    private void deleteContact(PhoneBookStore.Contact c) {
        store.delete(c);
        listView.resetOpen();
        reload();
        String nm = PhoneBookStore.safe(c.name);
        toast("डिलीट हो गया" + (nm.isEmpty() ? "" : ": " + nm));
    }

    private EditText colorField(LinearLayout col, String label, String hint, String value, int inputType, int labelColor) {
        TextView lb = new TextView(this);
        lb.setText(label);
        lb.setTextSize(12);
        lb.setTextColor(labelColor);
        lb.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
        llp.leftMargin = dp(6);
        col.addView(lb, llp);
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0x99FFFFFF);
        et.setTextColor(Color.WHITE);
        et.setTextSize(16);
        et.setTypeface(null, android.graphics.Typeface.BOLD);
        et.setText(value);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setPadding(dp(14), dp(11), dp(14), dp(11));
        et.setBackground(box(0x55000000, 16, 0x66FFFFFF));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(3);
        p.bottomMargin = dp(10);
        col.addView(et, p);
        return et;
    }

    private boolean commitContact(PhoneBookStore.Contact c, boolean isNew, String name, String father,
                                  String mobile, String village, String address, boolean showErr) {
        name = name.trim(); father = father.trim(); mobile = mobile.trim();
        village = village.trim(); address = address.trim();
        if (name.isEmpty() && PhoneBookStore.digitsOnly(mobile).isEmpty()) {
            if (showErr) toast("कम से कम नाम या मोबाइल नंबर लिखें");
            return false;
        }
        if (isNew) {
            PhoneBookStore.Contact n = new PhoneBookStore.Contact();
            n.name = name; n.fatherName = father; n.mobile = mobile; n.village = village; n.address = address;
            n.source = "Phone Book";
            store.addManual(n);
        } else {
            PhoneBookStore.Contact e = c.copy();
            e.name = name; e.fatherName = father; e.mobile = mobile; e.village = village; e.address = address;
            if (!PhoneBookStore.normMobile(mobile).equals(PhoneBookStore.normMobile(c.mobile))) e.lookupStatus = "";
            store.update(e, c);
        }
        reload();
        return true;
    }

    private void openEditDialog(final PhoneBookStore.Contact c, final boolean isNew) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        PullScrollView sv = new PullScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(18), dp(18), dp(16));
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF7C3AED, 0xFF4338CA, 0xFF1E1B4B});
        cardBg.setCornerRadius(dp(28));
        cardBg.setStroke(dp(1), 0x88FFFFFF);
        col.setBackground(cardBg);

        TextView t = new TextView(this);
        t.setText(isNew ? "➕  नया कस्टमर" : "✏️  कस्टमर एडिट करें");
        t.setTextSize(22);
        t.setTextColor(Color.WHITE);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(t);
        TextView hint = new TextView(this);
        hint.setText("Back दबाओ = अपने-आप सेव   •   ⬇ नीचे खींचो = सेव करके नया कस्टमर");
        hint.setTextSize(12);
        hint.setTextColor(0xFFFDE68A);
        hint.setPadding(0, dp(2), 0, dp(14));
        hint.setLineSpacing(0, 1.1f);
        col.addView(hint);

        final EditText eName = colorField(col, "👤 कस्टमर का नाम", "नाम लिखें", PhoneBookStore.safe(c.name),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 0xFFFDE68A);
        final EditText eFather = colorField(col, "👨 पिता का नाम", "पिता का नाम लिखें", PhoneBookStore.safe(c.fatherName),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 0xFF86EFAC);
        final EditText eMobile = colorField(col, "📱 मोबाइल नंबर", "10 अंकों का मोबाइल", PhoneBookStore.safe(c.mobile),
                InputType.TYPE_CLASS_PHONE, 0xFF7DD3FC);
        final EditText eVillage = colorField(col, "📍 गाँव / लोकेशन", "गाँव का नाम", PhoneBookStore.safe(c.village),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 0xFFF9A8D4);
        final EditText eAddress = colorField(col, "🏠 पूरा पता", "पता लिखें", PhoneBookStore.safe(c.address),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0xFFFCA5A5);

        final boolean[] done = {false};
        final Runnable saveNow = () -> {
            if (done[0]) return;
            done[0] = true;
            String n1 = eName.getText().toString().trim(), f1 = eFather.getText().toString().trim(),
                    m1 = eMobile.getText().toString().trim(), v1 = eVillage.getText().toString().trim(),
                    a1 = eAddress.getText().toString().trim();
            if (!isNew && n1.equals(PhoneBookStore.safe(c.name)) && f1.equals(PhoneBookStore.safe(c.fatherName))
                    && m1.equals(PhoneBookStore.safe(c.mobile)) && v1.equals(PhoneBookStore.safe(c.village))
                    && a1.equals(PhoneBookStore.safe(c.address))) return;
            if (commitContact(c, isNew, n1, f1, m1, v1, a1, false)) toast("सेव हो गया ✅");
        };
        dlg.setOnDismissListener(d -> saveNow.run());

        sv.onPullDown = () -> {
            saveNow.run();
            dlg.dismiss();
            openEditDialog(new PhoneBookStore.Contact(), true);
        };
        sv.addView(col);
        dlg.setContentView(sv);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (isNew ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        }
        dlg.show();
        if (isNew) eName.requestFocus();
    }
}
