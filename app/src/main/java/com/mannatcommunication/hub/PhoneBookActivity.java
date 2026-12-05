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
 * - कार्ड पर डबल क्लिक = एडिट; एडिट खुला हो तो नीचे खींचो = नया कस्टमर
 * - "+ Add" एक क्लिक = मैसेज + फ़ोटो जोड़ो; डबल क्लिक = सबको टाइमिंग के साथ मैसेज (Send all)
 */
public class PhoneBookActivity extends Activity {

    private static final int REQ_PICK_PHOTO = 7301;
    private static final int REQ_CALL = 7302;
    private static final String OFFER_PREF = "mannat_phone_book_offer";
    private static final String ALL_VILLAGES = "All गाँव";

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

    private String selectedKey = null;          // null = All गाँव, "" = बिना गाँव, बाकी = गाँव (छोटे अक्षरों में)
    private String selectedLabel = ALL_VILLAGES;

    private String msg = "";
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
        getWindow().getDecorView().setBackgroundColor(0xFF0F0F14);
        store = new PhoneBookStore(this);

        SharedPreferences op = getSharedPreferences(OFFER_PREF, MODE_PRIVATE);
        msg = op.getString("msg", "");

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
        titleCol.addView(tvTotal);
        top.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        // "+ Add": एक क्लिक = मैसेज + फ़ोटो जोड़ना, डबल क्लिक = सबको भेजना (Send all)
        TextView btnAdd = new TextView(this);
        btnAdd.setText("+ Add");
        btnAdd.setTextSize(14);
        btnAdd.setTextColor(Color.WHITE);
        btnAdd.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAdd.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnAdd.setBackground(box(0xFF6C5CE7, 16, 0));
        final GestureDetector addGd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent e) { return true; }
                    @Override public boolean onSingleTapConfirmed(MotionEvent e) { openOfferDialog(); return true; }
                    @Override public boolean onDoubleTap(MotionEvent e) { startQueue(); return true; }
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
        btnVillage.setPadding(dp(14), dp(10), dp(14), dp(10));
        btnVillage.setBackground(box(0xFF23263F, 16, 0xFF4A4F85));
        btnVillage.setOnClickListener(v -> pickVillage());
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
        vlp.topMargin = dp(10);
        root.addView(btnVillage, vlp);

        // ---- खोज ----
        etSearch = new EditText(this);
        etSearch.setHint("नाम, मोबाइल या गाँव खोजें...");
        etSearch.setHintTextColor(0xFF9A9CB5);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(15);
        etSearch.setSingleLine(true);
        etSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        etSearch.setBackground(box(0xFF1A1C2E, 16, 0xFF3A3E63));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(8);
        root.addView(etSearch, slp);

        // ---- कस्टमर की सूची (स्वाइप = डिलीट, डबल क्लिक = एडिट) ----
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
            long now = SystemClock.uptimeMillis();
            if (pos == lastTapPos && now - lastTapAt <= 450) {
                lastTapPos = -1;
                openEditDialog(shown.get(pos), false);
            } else {
                lastTapPos = pos;
                lastTapAt = now;
            }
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
        if (waActive && waOpened) {
            waOpened = false;
            if (waAuto) autoNext();
            else { markSent(waQueue.get(waIndex - 1)); showNext(); }
            return;
        }
        if (syncing || waActive) return;
        syncing = true;
        // Red Data + Jio के कस्टमर अपने-आप जुड़ें (पीछे थ्रेड में, ऐप अटकेगा नहीं)
        new Thread(() -> {
            int added = 0;
            try { added = store.syncFromRedAndJio(); } catch (Exception ignored) { }
            final int n = added;
            syncing = false;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                reload();
                if (n > 0) toast(n + " नए कस्टमर Phone Book में जुड़े");
            });
        }).start();
    }

    @Override
    protected void onPause() {
        WhatsAppSendService.appVisible = false;
        super.onPause();
    }

    // ---------------------------------------------------------------- 2 बार नीचे खींचो (double swipe) = नया कस्टमर

    private boolean swipeStartOk = false;
    private final DoubleSwipe doubleSwipe = new DoubleSwipe(() -> {
        listView.closeOpenRow();
        openEditDialog(new PhoneBookStore.Contact(), true);
    });

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && etSearch != null) {
            int[] loc = new int[2];
            etSearch.getLocationOnScreen(loc);
            swipeStartOk = ev.getRawY() > loc[1];                 // सिर्फ़ सर्च बॉक्स और सूची वाले हिस्से से
        }
        boolean atTop = listView == null || !listView.canScrollVertically(-1);
        if (listView != null && !listView.isSwipingRow()) doubleSwipe.onTouch(ev, swipeStartOk, atTop, dp(110));
        return super.dispatchTouchEvent(ev);
    }

    // ---------------------------------------------------------------- सूची और फ़िल्टर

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
        tvTotal.setText("कुल कस्टमर: " + master.size() + "  |  दिख रहे: " + shown.size());
        adapter.notifyDataSetChanged();
    }

    private void updateVillageButton() {
        btnVillage.setText("📍  गाँव: " + selectedLabel + "  ▾");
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
        final List<String> itemShown = new ArrayList<>();
        itemKeys.add(null);
        itemNames.add("All गाँव");
        itemShown.add("All गाँव  (" + master.size() + ")");
        for (String k : keys) {
            itemKeys.add(k);
            itemNames.add(display.get(k));
            itemShown.add(display.get(k) + "  (" + counts.get(k) + ")");
        }
        if (none > 0) {
            itemKeys.add("");
            itemNames.add("बिना गाँव");
            itemShown.add("बिना गाँव  (" + none + ")");
        }
        final android.app.Dialog vDlg = new android.app.Dialog(this);
        vDlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout vRoot = new LinearLayout(this);
        vRoot.setOrientation(LinearLayout.VERTICAL);
        vRoot.setBackgroundColor(0xFF11121B);
        vRoot.setPadding(dp(14), dp(16), dp(14), dp(14));
        vRoot.addView(makeVillageTitle("गाँव चुनिए"));
        android.widget.ScrollView vSv = new android.widget.ScrollView(this);
        LinearLayout vList = new LinearLayout(this);
        vList.setOrientation(LinearLayout.VERTICAL);
        vSv.addView(vList);
        for (int idx = 0; idx < itemShown.size(); idx++) {
            final int wIdx = idx;
            int[] pal = PALETTE[idx % PALETTE.length];
            GradientDrawable vcBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[0], pal[1]});
            vcBg.setCornerRadius(dp(16));
            vcBg.setStroke(dp(1), 0xB3FFFFFF);
            TextView vc = new TextView(this);
            vc.setText(itemShown.get(idx));
            vc.setTextSize(16);
            vc.setTextColor(Color.WHITE);
            vc.setTypeface(null, android.graphics.Typeface.BOLD);
            vc.setPadding(dp(14), dp(12), dp(14), dp(12));
            vc.setBackground(vcBg);
            final android.view.GestureDetector vGd = new android.view.GestureDetector(this,
                    new android.view.GestureDetector.SimpleOnGestureListener() {
                        @Override public boolean onDown(android.view.MotionEvent e) { return true; }
                        @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) {
                            selectedKey = itemKeys.get(wIdx);
                            selectedLabel = itemNames.get(wIdx);
                            updateVillageButton();
                            applyFilter();
                            listView.setSelection(0);
                            vDlg.dismiss();
                            return true;
                        }
                        @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                            String k = itemKeys.get(wIdx);
                            if (k != null && !k.isEmpty()) { vDlg.dismiss(); renameVillageBatch(k, itemNames.get(wIdx)); }
                            return true;
                        }
                        @Override public void onLongPress(android.view.MotionEvent e) {
                            String k = itemKeys.get(wIdx);
                            if (k != null && !k.isEmpty()) { vDlg.dismiss(); deleteVillageBatch(k, itemNames.get(wIdx)); }
                        }
                    });
            vc.setOnTouchListener((v, ev) -> vGd.onTouchEvent(ev));
            LinearLayout.LayoutParams vclp = new LinearLayout.LayoutParams(-1, -2);
            vclp.bottomMargin = dp(8);
            vList.addView(vc, vclp);
        }
        vRoot.addView(vSv, new LinearLayout.LayoutParams(-1, dp(420)));
        vDlg.setContentView(vRoot);
        vDlg.show();
        if (vDlg.getWindow() != null) {
            vDlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            vDlg.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.92f), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // ---------------------------------------------------------------- कार्ड की सूची (रंगीन)

    private static final class Holder {
        FrameLayout bin;
        LinearLayout card;
        TextView name, info, call, wa;
    }

    private TextView cardButton(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(10), dp(8), dp(10));
        b.setBackground(box(0x55000000, 14, 0x99FFFFFF));
        return b;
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
                // wrap = पीछे लाल डिलीट परत + आगे कार्ड (SwipeListView यही R.id.card / R.id.binLayer ढूँढता है)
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
                h.card.setOrientation(LinearLayout.VERTICAL);
                h.card.setPadding(dp(14), dp(12), dp(14), dp(12));

                h.name = new TextView(PhoneBookActivity.this);
                h.name.setTextSize(18);
                h.name.setTextColor(Color.WHITE);
                h.name.setTypeface(null, android.graphics.Typeface.BOLD);
                h.card.addView(h.name);

                h.info = new TextView(PhoneBookActivity.this);
                h.info.setTextSize(13);
                h.info.setTextColor(0xFFF1F2FF);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
                ilp.topMargin = dp(4);
                h.card.addView(h.info, ilp);

                LinearLayout btns = new LinearLayout(PhoneBookActivity.this);
                btns.setOrientation(LinearLayout.HORIZONTAL);
                h.call = cardButton("📞  कॉल");
                h.wa = cardButton("💬  WhatsApp");
                btns.addView(h.call, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, -2, 1f);
                wlp.leftMargin = dp(8);
                btns.addView(h.wa, wlp);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
                blp.topMargin = dp(10);
                h.card.addView(btns, blp);

                wrap.addView(h.card, new FrameLayout.LayoutParams(-1, -2));
                wrap.setTag(h);
                cv = wrap;
            } else {
                h = (Holder) cv.getTag();
            }

            // दोबारा इस्तेमाल हो रही पंक्ति: स्वाइप की हालत साफ़ करो
            h.card.animate().cancel();
            h.card.setTranslationX(0f);
            h.bin.setVisibility(View.INVISIBLE);

            final PhoneBookStore.Contact c = shown.get(pos);
            int[] pal = PALETTE[pos % PALETTE.length];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{pal[0], pal[1]});
            g.setCornerRadius(dp(18));
            h.card.setBackground(g);

            String nm = PhoneBookStore.safe(c.name);
            h.name.setText(nm.isEmpty() ? "बिना नाम" : nm);

            StringBuilder d = new StringBuilder();
            if (!PhoneBookStore.safe(c.fatherName).isEmpty()) d.append("पिता: ").append(PhoneBookStore.safe(c.fatherName));
            if (!PhoneBookStore.safe(c.mobile).isEmpty()) {
                if (d.length() > 0) d.append("  •  ");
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
        if (code == REQ_CALL && !pendingCall.isEmpty()) {
            String d = pendingCall;
            pendingCall = "";
            dial(d, res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED);
        }
    }

    // ---------------------------------------------------------------- WhatsApp (एक कस्टमर): मैसेज + फ़ोटो

    private String fillMsg(PhoneBookStore.Contact c) {
        String name = PhoneBookStore.safe(c.name);
        return msg.replace("{नाम}", name).replace("{name}", name).trim();
    }

    private void sendWhatsApp(PhoneBookStore.Contact c) {
        String d = tenDigits(c.mobile);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return; }
        openChat(c, false);
    }

    /** auto = true: सिर्फ़ मैसेज वाला लिंक खुलेगा (फ़ोटो सर्विस अपने-आप भेजेगी). false: फ़ोटो हो तो फ़ोटो + मैसेज साथ */
    private boolean openChat(PhoneBookStore.Contact c, boolean auto) {
        String d = tenDigits(c.mobile);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return false; }
        String num = "91" + d;
        String text = fillMsg(c);
        File f = OfferPhoto.file(this);
        if (!auto && f != null) return sharePhoto(num, f, text);
        if (text.isEmpty()) {
            toast("पहले मैसेज लिखिए (+ Add दबाएँ)");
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
        Uri uri;
        try {
            uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
        } catch (Exception e) {
            toast("फ़ोटो नहीं खुल पाई: " + e.getMessage());
            return false;
        }
        String[] pkgs = {"com.whatsapp", "com.whatsapp.w4b"};
        for (String p : pkgs) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(OfferPhoto.mime(f));
                i.putExtra(Intent.EXTRA_STREAM, uri);
                if (!caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
                i.putExtra("jid", num + "@s.whatsapp.net");
                i.setPackage(p);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                grantUriPermission(p, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
                return true;
            } catch (Exception ignored) { }
        }
        toast("WhatsApp नहीं मिला");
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
        hint.setText("मैसेज के साथ यही फ़ोटो जाएगी।\n\"+ Add\" पर डबल क्लिक = सब कस्टमर को भेजना शुरू।");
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
        String photoNote = OfferPhoto.has(this) ? "हर कस्टमर को मैसेज के बाद फ़ोटो भी जाएगी।\n\n" : "";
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
                .setTitle(q.size() + " कस्टमर को WhatsApp भेजें?")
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
        if (!openChat(c, waAuto)) {              // WhatsApp खुला ही नहीं: onResume नहीं आएगा, इसलिए यहीं रोको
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

    // manual मोड: अगला चैट खोलने से पहले पूछो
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

    // auto मोड: Send की कोशिश के बाद ऐप में वापस
    private void autoNext() {
        PhoneBookStore.Contact c = waQueue.get(waIndex - 1);
        int r = WhatsAppSendService.result;
        if (r == 1) {                                    // भेजें दब गया
            markSent(c);
        } else if (r == 3) {                             // नंबर WhatsApp पर नहीं है
            c.waSent = "Not on WhatsApp";
            store.setSent(c, "Not on WhatsApp");
            reload();
            toast(PhoneBookStore.safe(c.name) + ": WhatsApp पर नहीं, छोड़ा");
        } else {                                         // Send नहीं मिला: अगला (इसे अगली बार फिर मौका मिलेगा)
            toast(PhoneBookStore.safe(c.name) + ": Send नहीं मिला, छोड़ा");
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
        if (waEndMs > 0 && now + gap > waEndMs) {                // तय समय पूरा: बाक़ी अगली बार वहीं से
            int rest = waQueue.size() - waIndex;
            finishQueue();
            new AlertDialog.Builder(this)
                    .setTitle("समय पूरा")
                    .setMessage(rest + " कस्टमर बाक़ी हैं। बाद में \"+ Add\" पर फिर डबल क्लिक करें - यह अगले कस्टमर से आगे चलेगा।")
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

    /** रंगीन कार्ड का एक खाना: ऊपर चमकीला नाम, अंदर हिंट, मोटे सफ़ेद अक्षर */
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

    /** एडिट / नया कस्टमर: एडिट खुला हो तो नीचे खींचने पर यह सेव होकर नया कस्टमर खुलता है */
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
        hint.setText("⬇ नीचे खींचो = सेव करके नया कस्टमर");
        hint.setTextSize(12);
        hint.setTextColor(0xFFFDE68A);
        hint.setPadding(0, dp(2), 0, dp(14));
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

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = cardButton("Cancel");
        cancel.setBackground(box(0x55000000, 16, 0x88FFFFFF));
        cancel.setOnClickListener(v -> dlg.dismiss());
        TextView save = cardButton("Save");
        save.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF22C55E, 0xFF15803D}));
        ((GradientDrawable) save.getBackground()).setCornerRadius(dp(16));
        save.setOnClickListener(v -> {
            if (commitContact(c, isNew, eName.getText().toString(), eFather.getText().toString(),
                    eMobile.getText().toString(), eVillage.getText().toString(), eAddress.getText().toString(), true)) {
                toast(isNew ? "Phone Book में सेव हो गया" : "बदलाव सेव हो गए");
                dlg.dismiss();
            }
        });
        btns.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -2, 1f);
        slp.leftMargin = dp(8);
        btns.addView(save, slp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(6);
        col.addView(btns, blp);

        sv.onPullDown = () -> {
            commitContact(c, isNew, eName.getText().toString(), eFather.getText().toString(),
                    eMobile.getText().toString(), eVillage.getText().toString(), eAddress.getText().toString(), false);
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

    private void renameVillageBatch(final String oldKey, final String oldName) {
        final EditText et = new EditText(this);
        et.setText(oldName);
        et.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("गाँव का नाम सुधारें")
                .setView(et)
                .setPositiveButton("Save", (d, w) -> {
                    String nv = et.getText().toString().trim();
                    if (nv.isEmpty()) return;
                    List<PhoneBookStore.Contact> allList = store.all();
                    for (PhoneBookStore.Contact c : allList) {
                        if (villageKey(c).equals(oldKey)) c.village = nv;
                    }
                    store.saveAll(allList);
                    if (oldKey.equals(selectedKey)) {
                        selectedKey = nv.toLowerCase(Locale.ROOT);
                        selectedLabel = nv;
                        updateVillageButton();
                    }
                    reload();
                    toast("गाँव अपडेट हो गया");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteVillageBatch(final String targetKey, final String vName) {
        new AlertDialog.Builder(this)
                .setTitle("गाँव डिलीट करें?")
                .setMessage(vName + " के रिकॉर्ड डिलीट करें?")
                .setPositiveButton("Delete", (d, w) -> {
                    List<PhoneBookStore.Contact> allList = store.all();
                    List<PhoneBookStore.Contact> kept = new ArrayList<>();
                    for (PhoneBookStore.Contact c : allList) {
                        if (!villageKey(c).equals(targetKey)) kept.add(c);
                    }
                    store.saveAll(kept);
                    if (targetKey.equals(selectedKey)) {
                        selectedKey = null;
                        selectedLabel = "All गाँव";
                        updateVillageButton();
                    }
                    reload();
                    toast("गाँव हट गया");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText makeField(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(8);
        et.setLayoutParams(p);
        return et;
    }

    private TextView makeVillageTitle(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(20);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(dp(4), 0, dp(4), dp(12));
        return tv;
    }

}
