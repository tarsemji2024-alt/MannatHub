package com.mannatcommunication.hub;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Phone Book: गाँव चुनो, रंगीन कार्ड, 📞 कॉल, 💬 WhatsApp (मैसेज / फ़ोटो / लिंक) */
public class PhoneBookActivity extends Activity {

    private static final int REQ_PICK_PHOTO = 7301;
    private static final int REQ_CALL = 7302;
    private static final String OFFER_PREF = "mannat_phone_book_offer";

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
    private ListView listView;
    private RowAdapter adapter;
    private TextView tvTotal, btnVillage, offerHeader, tvPhotoName, btnPhoto;
    private EditText etSearch, etMsg, etLink;
    private LinearLayout offerBody;
    private final TextView[] modeBtns = new TextView[3];
    private final String[] modeNames = {"✉ मैसेज", "🖼 फ़ोटो", "🔗 लिंक"};

    private final List<PhoneBookStore.Contact> master = new ArrayList<>();
    private final List<PhoneBookStore.Contact> shown = new ArrayList<>();

    private String selectedKey = null;          // null = All Villages, "" = बिना गाँव, बाकी = गाँव (छोटे अक्षरों में)
    private String selectedLabel = "All Villages";

    private int mode = 0;                       // 0 मैसेज, 1 फ़ोटो, 2 लिंक
    private String msg = "", link = "", photoPath = "";
    private boolean offerExpanded = false;
    private String pendingCall = "";
    private boolean syncing = false;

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
        mode = Math.max(0, Math.min(2, op.getInt("mode", 0)));
        msg = op.getString("msg", "");
        link = op.getString("link", "");
        photoPath = op.getString("photo", "");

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

        TextView btnQuickOffer = new TextView(this);
        btnQuickOffer.setText("✉/🖼");
        btnQuickOffer.setTextSize(13);
        btnQuickOffer.setTextColor(Color.WHITE);
        btnQuickOffer.setTypeface(null, android.graphics.Typeface.BOLD);
        btnQuickOffer.setPadding(dp(10), dp(8), dp(10), dp(8));
        btnQuickOffer.setBackground(box(0xFF2B2250, 14, 0xFF8B7FFF));
        btnQuickOffer.setOnClickListener(v -> openOfferDialog());
        top.addView(btnQuickOffer, new LinearLayout.LayoutParams(-2, -2));

        TextView btnAllMsg = new TextView(this);
        btnAllMsg.setText("All Message");
        btnAllMsg.setTextSize(12);
        btnAllMsg.setTextColor(Color.WHITE);
        btnAllMsg.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAllMsg.setPadding(dp(10), dp(8), dp(10), dp(8));
        btnAllMsg.setBackground(box(0xFF059669, 14, 0xFF6EE7B7));
        final android.view.GestureDetector allMsgGd = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(android.view.MotionEvent e) { return true; }
                    @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) { sendAllTimed(); return true; }
                    @Override public boolean onDoubleTap(android.view.MotionEvent e) { openOfferDialog(); return true; }
                });
        btnAllMsg.setOnTouchListener((v, ev) -> allMsgGd.onTouchEvent(ev));
        LinearLayout.LayoutParams amlp = new LinearLayout.LayoutParams(-2, -2);
        amlp.leftMargin = dp(6);
        top.addView(btnAllMsg, amlp);

        TextView btnAdd = new TextView(this);
        btnAdd.setText("+ Add");
        btnAdd.setTextSize(14);
        btnAdd.setTextColor(Color.WHITE);
        btnAdd.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAdd.setPadding(dp(12), dp(8), dp(12), dp(8));
        btnAdd.setBackground(box(0xFF6C5CE7, 16, 0));
        btnAdd.setOnClickListener(v -> openAddDialog());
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


        // ---- कस्टमर की सूची ----
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(android.R.color.transparent);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(8), 0, dp(8));
        adapter = new RowAdapter();
        listView.setAdapter(adapter);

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
        refreshOfferUi();
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        if (syncing) return;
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
        itemNames.add("All Villages");
        itemShown.add("All Villages  (" + master.size() + ")");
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

    private final class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            Holder h;
            if (cv == null) {
                h = new Holder();
                LinearLayout wrap = new LinearLayout(PhoneBookActivity.this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setPadding(0, 0, 0, dp(10));

                h.card = new LinearLayout(PhoneBookActivity.this);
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

                wrap.addView(h.card, new LinearLayout.LayoutParams(-1, -2));
                wrap.setTag(h);
                cv = wrap;
            } else {
                h = (Holder) cv.getTag();
            }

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

    // ---------------------------------------------------------------- WhatsApp: मैसेज / फ़ोटो / लिंक

    private void sendWhatsApp(PhoneBookStore.Contact c) {
        String d = tenDigits(c.mobile);
        if (d.length() < 10) { toast("इस कस्टमर का सही मोबाइल नंबर नहीं है"); return; }
        String num = "91" + d;
        String name = PhoneBookStore.safe(c.name);
        String text = msg.replace("{नाम}", name).replace("{name}", name).trim();
        if (mode == 2) {
            String lk = link.trim();
            if (lk.isEmpty()) { needOffer("पहले लिंक लिखिए"); return; }
            text = text.isEmpty() ? lk : text + "\n" + lk;
        }
        if (mode == 1) {
            File f = photoFile();
            if (f == null || !f.exists()) { needOffer("पहले फ़ोटो चुनिए"); return; }
            sharePhoto(num, f, text);
            return;
        }
        if (text.isEmpty()) { needOffer("पहले मैसेज लिखिए"); return; }
        try {
            String url = "https://wa.me/" + num + "?text=" + URLEncoder.encode(text, "UTF-8").replace("+", "%20");
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("WhatsApp नहीं खुला");
        }
    }

    private void needOffer(String m) {
        toast(m);
        offerExpanded = true;
        refreshOfferUi();
    }

    private void sharePhoto(String num, File f, String caption) {
        Uri uri;
        try {
            uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
        } catch (Exception e) {
            toast("फ़ोटो नहीं खुल पाई: " + e.getMessage());
            return;
        }
        String[] pkgs = {"com.whatsapp", "com.whatsapp.w4b"};
        for (String p : pkgs) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/*");
                i.putExtra(Intent.EXTRA_STREAM, uri);
                if (!caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
                i.putExtra("jid", num + "@s.whatsapp.net");
                i.setPackage(p);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
                return;
            } catch (Exception ignored) { }
        }
        toast("WhatsApp नहीं मिला");
    }

    // ---------------------------------------------------------------- भेजने वाला संदेश: सेव और स्क्रीन

    private File photoFile() {
        return photoPath.isEmpty() ? null : new File(photoPath);
    }

    private void saveOffer() {
        getSharedPreferences(OFFER_PREF, MODE_PRIVATE).edit()
                .putInt("mode", mode).putString("msg", msg)
                .putString("link", link).putString("photo", photoPath).apply();
    }

    private void refreshOfferUi() {
        for (int i = 0; i < 3; i++) {
            modeBtns[i].setBackground(box(i == mode ? 0xFF6C5CE7 : 0xFF23263F, 12, i == mode ? 0 : 0xFF3A3E63));
        }
        btnPhoto.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
        tvPhotoName.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
        etLink.setVisibility(mode == 2 ? View.VISIBLE : View.GONE);
        File f = photoFile();
        offerBody.setVisibility(offerExpanded ? View.VISIBLE : View.GONE);
    }

    private void pickPhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "ऑफ़र की फ़ोटो चुनिए"), REQ_PICK_PHOTO);
        } catch (Exception e) {
            toast("फ़ोटो चुनने वाली ऐप नहीं खुली");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            if (in == null) throw new Exception("फ़ोटो नहीं खुली");
            File dir = new File(getFilesDir(), "offer");
            dir.mkdirs();
            File out = new File(dir, "phonebook_offer_" + System.currentTimeMillis() + ".jpg");
            try (FileOutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
            }
            File old = photoFile();
            photoPath = out.getAbsolutePath();
            if (old != null && old.exists() && !old.equals(out)) old.delete();
            saveOffer();
            refreshOfferUi();
            toast("फ़ोटो चुन ली गई");
        } catch (Exception e) {
            toast("फ़ोटो सेव नहीं हुई: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- नया कस्टमर जोड़ना

    private void openAddDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(4));

        EditText etName = makeField("कस्टमर का नाम", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText etFather = makeField("पिता का नाम", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText etMobile = makeField("मोबाइल नंबर", InputType.TYPE_CLASS_PHONE);
        EditText etVillage = makeField("गाँव / लोकेशन", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText etAddress = makeField("पूरा पता", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        box.addView(etName);
        box.addView(etFather);
        box.addView(etMobile);
        box.addView(etVillage);
        box.addView(etAddress);

        new AlertDialog.Builder(this)
                .setTitle("Phone Book में कस्टमर जोड़ें")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    PhoneBookStore.Contact c = new PhoneBookStore.Contact();
                    c.name = etName.getText().toString().trim();
                    c.fatherName = etFather.getText().toString().trim();
                    c.mobile = etMobile.getText().toString().trim();
                    c.village = etVillage.getText().toString().trim();
                    c.address = etAddress.getText().toString().trim();
                    c.source = "Phone Book";
                    if (c.name.isEmpty() && PhoneBookStore.digitsOnly(c.mobile).isEmpty()) {
                        toast("कम से कम नाम या मोबाइल नंबर लिखें");
                        return;
                    }
                    store.upsert(c);
                    reload();
                    toast("Phone Book में सेव हो गया");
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
                        selectedLabel = "All Villages";
                        updateVillageButton();
                    }
                    reload();
                    toast("गाँव हट गया");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openOfferDialog() {
        offerExpanded = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(14));
        final EditText mBox = new EditText(this);
        mBox.setHint("मैसेज ({नाम} या लिंक के साथ)");
        mBox.setText(msg);
        mBox.setMinLines(3);
        box.addView(mBox);
        TextView pBtn = new TextView(this);
        pBtn.setText("🖼 फ़ोटो चुनें");
        pBtn.setTextSize(15);
        pBtn.setTextColor(Color.WHITE);
        pBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        pBtn.setBackground(box(0xFF6C5CE7, 12, 0));
        pBtn.setOnClickListener(v -> pickPhoto());
        box.addView(pBtn, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
                .setTitle("मैसेज व फ़ोटो")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    msg = mBox.getText().toString();
                    saveOffer();
                    toast("सेव हो गया");
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void sendAllTimed() {
        final List<PhoneBookStore.Contact> q = new ArrayList<>();
        for (PhoneBookStore.Contact c : shown) {
            if (tenDigits(c.mobile).length() >= 10) q.add(c);
        }
        if (q.isEmpty()) {
            toast("भेजने के लिए नंबर नहीं मिले");
            return;
        }
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final int[] idx = {0};
        final Runnable step = new Runnable() {
            @Override public void run() {
                if (idx[0] >= q.size()) {
                    toast("सब मैसेज पूरे");
                    return;
                }
                sendWhatsApp(q.get(idx[0]++));
                if (idx[0] < q.size()) h.postDelayed(this, 3500L);
            }
        };
        step.run();
    }
}
