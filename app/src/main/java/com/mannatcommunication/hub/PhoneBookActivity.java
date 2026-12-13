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
import android.graphics.BitmapFactory;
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

import androidx.core.content.FileProvider;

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
 * - "Message" एक क्लिक = सबको टाइमिंग के साथ मैसेज (Send all); डबल क्लिक = मैसेज + फ़ोटो बदलना
 */
public class PhoneBookActivity extends Activity {

    private static final int REQ_PICK_PHOTO = 7301;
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
    private String copiedVillageName = "";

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
    private TextView dlgPhotoStatus;
    private ImageView dlgPhotoThumb;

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
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(26);
        back.setTextColor(Color.WHITE);
        back.setPadding(dp(6), dp(4), dp(12), dp(4));
        back.setOnClickListener(v -> finish());
        top.addView(back);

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
        top.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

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
                    @Override public boolean onDoubleTap(MotionEvent e) { openOfferDialog(); return true; }
                });
        btnAdd.setOnTouchListener((v, ev) -> addGd.onTouchEvent(ev));
        LinearLayout.LayoutParams addlp = new LinearLayout.LayoutParams(-2, -2);
        addlp.leftMargin = dp(6);
        top.addView(btnAdd, addlp);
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
        updateVillageButton();
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        WhatsAppSendService.appVisible = true;
        WhatsAppSendService.returnTo = PhoneBookActivity.class;
        reload();
        final String bad = WhatsAppSendService.notOnWa;
        if (bad != null && !(waActive && waAuto)) {     // Manual भेजते समय: नंबर WhatsApp पर नहीं
            WhatsAppSendService.notOnWa = null;
            String who = bad;
            for (PhoneBookStore.Contact x : master) {
                if (!bad.endsWith(tenDigits(x.mobile)) || tenDigits(x.mobile).length() < 10) continue;
                who = PhoneBookStore.safe(x.name) + "\n" + x.mobile;
                x.waSent = "Not on WhatsApp";
                store.setSent(x, x.waSent);
                break;
            }
            final boolean queue = waActive && waOpened;
            waOpened = false;
            new AlertDialog.Builder(this)
                    .setTitle("यह नंबर WhatsApp पर नहीं है")
                    .setMessage(who)
                    .setCancelable(false)
                    .setPositiveButton(queue ? "अगला" : "OK", (d, w) -> { if (queue) showNext(); })
                    .show();
            return;
        }
        WhatsAppSendService.notOnWa = null;
        if (waActive && waOpened) {
            waOpened = false;
            if (waAuto) autoNext();
            else { markSent(waQueue.get(waIndex - 1)); showNext(); }
            return;
        }
        if (syncing || waActive) return;
        if (!askedPhonePerm && !hasPhonePerm()) {            // पहली बार: Contacts और Call History की अनुमति माँगो
            askedPhonePerm = true;
            requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS,
                    android.Manifest.permission.READ_CALL_LOG}, REQ_PHONE_PERM);
            return;
        }
        runSync();
    }

    private static final int REQ_PHONE_PERM = 4711;
    private boolean askedPhonePerm = false;

    private boolean hasPhonePerm() {
        return checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) == android.content.pm.PackageManager.PERMISSION_GRANTED;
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
        if (!PhoneBookStore.safe(c.source).toLowerCase(Locale.ROOT).contains("call history")) return false;
        String n = PhoneBookStore.safe(c.name);
        return n.isEmpty() || !n.matches("(?s).*\\p{L}.*");
    }

    private void showNameSearchCard() {
        final List<String> numbers = new ArrayList<>();
        for (PhoneBookStore.Contact c : master) if (namelessHistory(c)) numbers.add(c.mobile);
        final int n = numbers.size();
        if (!NameSearch.isRunning()) { nsFound.clear(); nsNumbers.clear(); nsNumbers.addAll(numbers); }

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
        b1.addView(FancyUi.text(this, String.valueOf(n), 30, Color.WHITE, true));
        LinearLayout b2 = nsBox();
        b2.addView(FancyUi.text(this, "नाम मिले", 13, 0xFFB6B9C9, false));
        final TextView foundTv = FancyUi.text(this, "0", 30, 0xFF4ADE80, true);
        b2.addView(foundTv);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -1, 1f);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -1, 1f);
        p2.leftMargin = dp(10);
        stats.addView(b1, p1);
        stats.addView(b2, p2);
        body.addView(stats, FancyUi.lp(this, 14));
        foundTv.setText(String.valueOf(nsFound.size()));
        b1.setOnClickListener(v -> nsShowList("बिना नाम वाले नंबर", new ArrayList<>(nsNumbers)));
        b2.setOnClickListener(v -> {
            List<String> rows = new ArrayList<>();
            for (java.util.Map.Entry<String, String> e : nsFound.entrySet()) rows.add(e.getValue() + "\n" + e.getKey());
            nsShowList("मिले हुए नाम", rows);
        });

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        TextView manual = FancyUi.button(this, "✍  Manual Scan", 0xFF0EA5E9, 0xFF1D4ED8, 0x88FFFFFF);
        final TextView save = FancyUi.button(this, "💾  Save", 0xFFF59E0B, 0xFFB45309, 0x88FFFFFF);
        tools.addView(manual, new LinearLayout.LayoutParams(0, -2, 1.4f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1f);
        sp.leftMargin = dp(10);
        tools.addView(save, sp);
        body.addView(tools, FancyUi.lp(this, 10));
        save.setOnClickListener(v -> nsSave());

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

        final android.widget.TextView[] stTv = {statusTv};
        final Runnable[] restart = new Runnable[1];
        final Runnable showClose = () -> {
            btnRow.removeAllViews();
            TextView again = FancyUi.button(this, "↻  Restart", 0xFF8B5CF6, 0xFF6D28D9, 0x88FFFFFF);
            TextView close = FancyUi.button(this, "✕  Close", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
            again.setOnClickListener(v -> restart[0].run());
            close.setOnClickListener(v -> dlg.dismiss());
            btnRow.addView(again, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.leftMargin = dp(10);
            btnRow.addView(close, cp);
        };
        dlg.setCancelable(true);                       // Back दबाने पर बंद
        dlg.setCanceledOnTouchOutside(false);
        dlg.setOnDismissListener(d -> { NameSearch.setListener(null); NameSearch.cancel(); reload(); });

        final NameSearch.Listener l = new NameSearch.Listener() {
            @Override public void onProgress(int done, int total, String number, String name, int f) {
                int p = total == 0 ? 0 : Math.round(100f * done / total);
                bar.setProgress(total == 0 ? 0f : (float) done / total);
                pct.setText(p + "%");
                FancyUi.gradient(pct, FancyUi.RAINBOW);
                if (!name.isEmpty()) nsFound.put(number, name);
                foundTv.setText(String.valueOf(nsFound.size()));
                StringBuilder t = new StringBuilder(done + " / " + total + "  •  " + number);
                List<String> names = new ArrayList<>(nsFound.values());
                for (int i = names.size() - 1; i >= 0 && i >= names.size() - 3; i--) t.append("\n✔ ").append(names.get(i));
                curTv.setText(t.toString());
                stTv[0].setText("सर्च चल रही है...");
            }

            @Override public void onFinished(boolean okRun, String message, int f, int total) {
                stTv[0].setText((okRun ? "डन ✔  " : "रुक गया: " + message + "  •  ")
                        + nsFound.size() + " नाम मिले। Save दबाएँ।");
                if (okRun) { bar.setProgress(1f); pct.setText("100%"); FancyUi.gradient(pct, FancyUi.RAINBOW); }
                debug.setVisibility(NameSearch.lastDump.isEmpty() ? View.GONE : View.VISIBLE);
                showClose.run();
                reload();
            }
        };

        final java.util.function.Consumer<List<String>> startScan = list -> {
            if (NameSearch.isRunning()) { toast("पहले चल रही सर्च रोकें"); return; }
            if (getPackageManager().getLaunchIntentForPackage(NameSearch.TC) == null) {
                stTv[0].setText("इस फ़ोन में Truecaller नहीं मिला। पहले उसे इंस्टॉल करके लॉगिन करें।");
                return;
            }
            if (!WhatsAppSendService.isEnabled(this)) {
                toast("Accessibility में \"Mannat - WhatsApp ऑटो-सेंड\" चालू करें");
                try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
                return;
            }
            stTv[0].setText("सर्च चल रही है... Truecaller खुल रहा है");
            if (!NameSearch.start(PhoneBookActivity.this, PhoneBookActivity.class, list, l)) {
                stTv[0].setText("कोई सही 10 अंक का नंबर नहीं मिला");
                showClose.run();
                return;
            }
            btnRow.removeAllViews();
            btnRow.addView(nsStopButton(dlg), new LinearLayout.LayoutParams(-1, -2));
        };
        restart[0] = () -> {                           // जिनके नाम नहीं मिले, उन्हीं से दोबारा
            List<String> left = new ArrayList<>(nsNumbers);
            left.removeAll(nsFound.keySet());
            if (left.isEmpty()) toast("कोई नंबर बाकी नहीं");
            else startScan.accept(left);
        };

        manual.setOnClickListener(v -> {               // नए कस्टमर वाला scan दोबारा चलाओ
            if (NameSearch.isRunning() || syncing) { toast("अभी scan चल रहा है, थोड़ा रुकें"); return; }
            syncing = true;
            stTv[0].setText("Manual scan चल रहा है... Red Data, Jio, Contacts, Call History");
            new Thread(() -> {
                final java.util.Set<String> old = new java.util.HashSet<>();
                for (PhoneBookStore.Contact x : store.all()) old.add(nsKey(x.mobile));
                try { store.syncFromRedAndJio(); } catch (Exception ignored) { }
                try { store.syncFromPhone(); } catch (Exception ignored) { }
                final List<PhoneBookStore.Contact> all = store.all();
                runOnUiThread(() -> {
                    syncing = false;
                    java.util.Map<String, Integer> from = new java.util.LinkedHashMap<>();
                    List<String> rows = new ArrayList<>();
                    for (PhoneBookStore.Contact x : all) {
                        if (old.contains(nsKey(x.mobile))) continue;
                        String src = PhoneBookStore.safe(x.source);
                        Integer k = from.get(src);
                        from.put(src, k == null ? 1 : k + 1);
                        rows.add(PhoneBookStore.safe(x.name) + "\n" + x.mobile + "  •  " + src);
                    }
                    reload();
                    nsNumbers.clear();
                    for (PhoneBookStore.Contact x : master) if (namelessHistory(x)) nsNumbers.add(x.mobile);
                    StringBuilder t = new StringBuilder("Manual scan पूरा ✔  नए कस्टमर: " + rows.size());
                    for (java.util.Map.Entry<String, Integer> e : from.entrySet()) t.append("\n").append(e.getKey()).append(" : ").append(e.getValue());
                    t.append("\nबिना नाम वाले: ").append(nsNumbers.size()).append(" (नाम खोजने के लिए OK)");
                    stTv[0].setText(t.toString());
                    if (dlg.isShowing() && !rows.isEmpty()) nsShowList("नए कस्टमर", rows);
                });
            }).start();
        });

        debug.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("debug", NameSearch.lastDump));
            toast("Debug कॉपी हो गया, चैट में पेस्ट कर दीजिए");
        });

        if (NameSearch.isRunning()) {
            statusTv.setText("सर्च चल रही है...");
            NameSearch.setListener(l);
            btnRow.addView(nsStopButton(dlg), new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        statusTv.setText(n + " नंबर बिना नाम के हैं। OK या Manual Scan दबाएँ। सर्च के बीच फ़ोन न छुएँ।");
        TextView cancel = FancyUi.button(this, "✕  Cancel", 0xFF23263A, 0xFF1B1D2E, 0xFFEF4444);
        TextView ok = FancyUi.button(this, "▶  OK, शुरू करें", 0xFF22C55E, 0xFF15803D, 0x66FFFFFF);
        cancel.setOnClickListener(v -> dlg.dismiss());
        ok.setOnClickListener(v -> {
            if (nsNumbers.isEmpty()) toast("कोई बिना नाम वाला नंबर नहीं");
            else startScan.accept(new ArrayList<>(nsNumbers));
        });
        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.5f);
        c2.leftMargin = dp(10);
        btnRow.addView(ok, c2);
    }

    private static final java.util.LinkedHashMap<String, String> nsFound = new java.util.LinkedHashMap<>();
    private static final List<String> nsNumbers = new ArrayList<>();

    private static String nsKey(String number) {
        String d = number == null ? "" : number.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private void nsShowList(String title, List<String> rows) {
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title + " (" + rows.size() + ")")
                .setPositiveButton("Close", null);
        if (rows.isEmpty()) b.setMessage("अभी कोई नहीं");
        else b.setItems(rows.toArray(new String[0]), null);
        b.show();
    }

    /** सिर्फ़ नाम वाले नंबर सेव होते हैं, बिना नाम वाले छोड़ दिए जाते हैं। */
    private void nsSave() {
        if (nsFound.isEmpty()) { toast("सेव करने के लिए कोई नाम नहीं"); return; }
        List<PhoneBookStore.Contact> all = store.all();
        for (java.util.Map.Entry<String, String> e : nsFound.entrySet()) {
            String key = nsKey(e.getKey());
            boolean exists = false;
            for (PhoneBookStore.Contact x : all) {
                if (!nsKey(x.mobile).equals(key)) continue;
                exists = true;
                if (!PhoneBookStore.safe(x.name).matches("(?s).*\\p{L}.*")) x.name = e.getValue();
            }
            if (!exists) {
                PhoneBookStore.Contact x = new PhoneBookStore.Contact();
                x.name = e.getValue();
                x.mobile = key;
                x.source = "Truecaller";
                all.add(x);
            }
        }
        store.saveAll(all);
        reload();
        toast(nsFound.size() + " नाम Phone Book में सेव ✔");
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
            shown.add(c);
        }
        tvTotal.setText("कुल कस्टमर: " + master.size() + "  |  दिख रहे: " + shown.size()
                + (srcFilter.isEmpty() ? "" : "  |  " + srcFilterLabel));
        adapter.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------- स्रोत वाला कार्ड (All / Red Data / Jio / Call History)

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
        vClose.setOnClickListener(v -> vDlg.dismiss());
        vHead.addView(vClose);
        vRoot.addView(vHead);

        android.widget.ScrollView vSv = new android.widget.ScrollView(this);
        LinearLayout vList = new LinearLayout(this);
        vList.setOrientation(LinearLayout.VERTICAL);
        vList.setPadding(dp(14), dp(6), dp(14), dp(16));
        vSv.addView(vList);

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
                vc.setOnClickListener(v -> onSelect.run());
                vList.addView(vc, VillageUi.cardLp(this));
            } else {
                vc.setOnClickListener(v -> onSelect.run());
                vc.setOnLongClickListener(v -> {
                    vDlg.dismiss();
                    openVillageEditCopyPasteDialog(k, vName);
                    return true;
                });
                final int cardIdx = idx;
                View swipeCard = wrapVillageSwipeDelete(vc, () -> {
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
        vDlg.setContentView(vRoot);
        vDlg.show();
        if (vDlg.getWindow() != null) {
            vDlg.getWindow().setBackgroundDrawable(new ColorDrawable(0xFF022C22));
            vDlg.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    /** लेफ़्ट या राइट स्लाइड करने पर गाँव डिलीट करने वाला रैपर */
    private View wrapVillageSwipeDelete(final View cardView, final Runnable onDelete, final Runnable onDouble) {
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
                            if (!swiped[0]) cardView.callOnClick();
                            return true;
                        }

                        @Override
                        public boolean onDoubleTap(MotionEvent e) {            // डबल क्लिक = गाँव का नाम सुधारने वाला रंगीन कार्ड
                            if (!swiped[0] && onDouble != null) onDouble.run();
                            return true;
                        }

                        @Override
                        public void onLongPress(MotionEvent e) {
                            if (!swiped[0]) cardView.performLongClick();
                        }
                    });

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                gd.onTouchEvent(ev);
                if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getRawX() - downX[0];
                    if (Math.abs(dx) > dp(24)) {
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

    /** गाँव को दबाए रखने पर: Edit + Copy + Paste */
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

    private void openVillageEditCopyPasteDialog(final String targetKey, final String currentName) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(8));

        final EditText etName = new EditText(this);
        etName.setText(currentName);
        etName.setSelection(etName.getText().length());
        etName.setSingleLine(true);
        etName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(etName, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = dp(12);
        box.addView(actionRow, alp);

        TextView btnCopy = new TextView(this);
        btnCopy.setText("📋 Copy");
        btnCopy.setTextColor(Color.WHITE);
        btnCopy.setTypeface(null, android.graphics.Typeface.BOLD);
        btnCopy.setGravity(Gravity.CENTER);
        btnCopy.setPadding(dp(10), dp(10), dp(10), dp(10));
        btnCopy.setBackground(box(0xFF2563EB, 12, 0));
        btnCopy.setOnClickListener(v -> {
            String txt = etName.getText().toString().trim();
            if (txt.isEmpty()) txt = currentName;
            copiedVillageName = txt;
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Village", txt));
            }
            toast("कॉपी हो गया: " + txt);
        });

        TextView btnPaste = new TextView(this);
        btnPaste.setText("📥 Paste");
        btnPaste.setTextColor(Color.WHITE);
        btnPaste.setTypeface(null, android.graphics.Typeface.BOLD);
        btnPaste.setGravity(Gravity.CENTER);
        btnPaste.setPadding(dp(10), dp(10), dp(10), dp(10));
        btnPaste.setBackground(box(0xFF059669, 12, 0));
        btnPaste.setOnClickListener(v -> {
            String pasted = copiedVillageName;
            if (pasted == null || pasted.trim().isEmpty()) {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                    if (cs != null) pasted = cs.toString().trim();
                }
            }
            if (pasted == null || pasted.trim().isEmpty()) {
                toast("पेस्ट करने के लिए पहले कोई गाँव कॉपी करें");
                return;
            }
            etName.setText(pasted.trim());
            etName.setSelection(etName.getText().length());
            toast("पेस्ट हो गया: " + pasted.trim());
        });

        LinearLayout.LayoutParams pCopy = new LinearLayout.LayoutParams(0, -2, 1f);
        pCopy.rightMargin = dp(6);
        LinearLayout.LayoutParams pPaste = new LinearLayout.LayoutParams(0, -2, 1f);
        pPaste.leftMargin = dp(6);
        actionRow.addView(btnCopy, pCopy);
        actionRow.addView(btnPaste, pPaste);

        new AlertDialog.Builder(this)
                .setTitle("गाँव एडिट / Copy / Paste")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String newName = etName.getText().toString().trim();
                    if (newName.isEmpty()) {
                        toast("गाँव का नाम खाली नहीं हो सकता");
                        pickVillage();
                        return;
                    }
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
                    pickVillage();
                })
                .setNegativeButton("Cancel", (d, w) -> pickVillage())
                .show();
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
                else if (c.waSent.startsWith("फ़ेल:")) d.append("WhatsApp ").append(c.waSent);
                else d.append("WhatsApp: भेजा ").append(c.waSent);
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
        if (d.length() > 10) d = d.substring(0, 10);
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
        String d = tenDigits(c.mobile);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return; }
        openChat(c, false);
    }

    /** फ़ोटो हो तो फ़ोटो ऊपर + मैसेज नीचे; फ़ोटो न हो तो सिर्फ़ मैसेज */
    private boolean openChat(PhoneBookStore.Contact c, boolean auto) {
        String d = tenDigits(c.mobile);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return false; }
        String num = "91" + d;
        String text = fillMsg(c);
        File f = OfferPhoto.file(this);
        if (f != null && f.exists()) {
            // Accessibility चालू हो तो पहले चैट खोलकर फ़ोटो भेजो (बिना सेव नंबर के लिए)
            if (WhatsAppSendService.isEnabled() && WhatsAppSendService.startPhoto(num, text, auto)) return true;
            return sharePhoto(num, f, text);
        }
        if (!auto && !text.isEmpty() && WhatsAppSendService.isEnabled() && WhatsAppSendService.watchText(num, text)) return true;
        if (text.isEmpty()) {
            toast("पहले मैसेज लिखिए (Message पर डबल क्लिक करें)");
            return false;
        }
        try {
            String url = "https://wa.me/" + num + "?text=" + URLEncoder.encode(text, "UTF-8").replace("+", "%20");
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            return true;
        } catch (Exception e) {
            toast("WhatsApp नहीं खुला");
            return false;
        }
    }

    private boolean sharePhoto(String num, File f, String caption) {
        if (WhatsAppSendService.launchPhoto(this, num, caption)) return true;
        toast("WhatsApp या फ़ोटो नहीं मिली");
        return false;
    }

    // ---------------------------------------------------------------- "+ Add" एक क्लिक: मैसेज और फ़ोटो जोड़ना

    private void saveMsg() {
        getSharedPreferences(OFFER_PREF, MODE_PRIVATE).edit().putString("msg", msg).apply();
    }

    private void refreshPhotoStatus() {
        if (dlgPhotoStatus == null || dlgPhotoThumb == null) return;
        File f = OfferPhoto.file(this);
        if (f == null) {
            dlgPhotoStatus.setText("कोई फ़ोटो नहीं चुनी");
            dlgPhotoThumb.setVisibility(View.GONE);
            return;
        }
        dlgPhotoStatus.setText("✅ फ़ोटो चुनी हुई है (हटाने के लिए नीचे दबाएँ)");
        try {
            BitmapFactory.Options op = new BitmapFactory.Options();
            op.inSampleSize = 4;
            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), op);
            if (bm != null) {
                dlgPhotoThumb.setImageBitmap(bm);
                dlgPhotoThumb.setVisibility(View.VISIBLE);
                return;
            }
        } catch (Throwable ignored) { }
        dlgPhotoThumb.setVisibility(View.GONE);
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

        TextView pBtn = new TextView(this);
        pBtn.setText("🖼 फ़ोटो चुनें");
        pBtn.setTextSize(15);
        pBtn.setTextColor(Color.WHITE);
        pBtn.setGravity(Gravity.CENTER);
        pBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        pBtn.setBackground(box(0xFF6C5CE7, 12, 0));
        pBtn.setOnClickListener(v -> pickPhoto());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = dp(12);
        col.addView(pBtn, plp);

        dlgPhotoThumb = new ImageView(this);
        dlgPhotoThumb.setAdjustViewBounds(true);
        dlgPhotoThumb.setMaxHeight(dp(140));
        dlgPhotoThumb.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = dp(10);
        col.addView(dlgPhotoThumb, tlp);

        dlgPhotoStatus = new TextView(this);
        dlgPhotoStatus.setTextSize(13);
        dlgPhotoStatus.setOnClickListener(v -> {
            if (OfferPhoto.has(this)) {
                OfferPhoto.remove(this);
                refreshPhotoStatus();
                toast("फ़ोटो हटा दी");
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.topMargin = dp(6);
        col.addView(dlgPhotoStatus, slp);
        refreshPhotoStatus();

        TextView hint = new TextView(this);
        hint.setText("मैसेज के साथ यही फ़ोटो जाएगी।\n\"Message\" बटन पर एक क्लिक = सब कस्टमर को भेजना (टाइमिंग चुनकर)।");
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
                .setOnDismissListener(d -> { dlgPhotoStatus = null; dlgPhotoThumb = null; })
                .show();
    }

    private void pickPhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "फ़ोटो चुनिए"), REQ_PICK_PHOTO);
        } catch (Exception e) {
            toast("फ़ोटो चुनने वाली ऐप नहीं खुली");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            OfferPhoto.saveFrom(this, data.getData());
            refreshPhotoStatus();
            toast("फ़ोटो चुन ली गई");
        } catch (Exception e) {
            toast("फ़ोटो सेव नहीं हुई: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- "+ Add" डबल क्लिक: सबको मैसेज (टाइमिंग के साथ)

    private ArrayList<PhoneBookStore.Contact> eligible() {
        ArrayList<PhoneBookStore.Contact> out = new ArrayList<>();
        for (PhoneBookStore.Contact c : shown)
            if (tenDigits(c.mobile).length() >= 10 && (PhoneBookStore.safe(c.waSent).isEmpty()
                    || c.waSent.startsWith("फ़ेल:"))) out.add(c);   // फ़ेल वाले दोबारा कोशिश में
        return out;
    }

    private ArrayList<PhoneBookStore.Contact> sentOnes() {
        ArrayList<PhoneBookStore.Contact> out = new ArrayList<>();
        for (PhoneBookStore.Contact c : shown)
            if (tenDigits(c.mobile).length() >= 10 && !PhoneBookStore.safe(c.waSent).isEmpty()
                    && !c.waSent.startsWith("फ़ेल:")) out.add(c);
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
                        for (PhoneBookStore.Contact c : sent) store.setSent(c, "");
                        reload();
                        startQueue();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        if (msg.trim().isEmpty()) {
            toast("पहले मैसेज लिखिए (फ़ोटो भी चाहिए तो वह भी चुनें)");
            openOfferDialog();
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
        String photoNote = OfferPhoto.has(this) ? "फ़ोटो ऊपर और मैसेज उसके नीचे, एक ही WhatsApp मैसेज में जाएगा।\n\n" : "";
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
                    + "अपने-आप भेजने के लिए फ़ोन की Accessibility सेटिंग में \"Red Data - WhatsApp Auto Send\" चालू करें।");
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

    private void finishQueue() {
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
        if (waAuto) WhatsAppSendService.begin("91" + tenDigits(c.mobile));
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
            reload();
            toast(PhoneBookStore.safe(c.name) + ": WhatsApp पर नहीं, छोड़ा");
        } else if (r == 4) {
            markSent(c);
            c.waSent = c.waSent + " (फ़ोटो नहीं गई)";
            store.setSent(c, c.waSent);
            reload();
        } else {
            String why = r == 2 ? WhatsAppSendService.failReason : "बीच में रुक गया";
            c.waSent = "फ़ेल: " + why;
            store.setSent(c, c.waSent);
            reload();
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
