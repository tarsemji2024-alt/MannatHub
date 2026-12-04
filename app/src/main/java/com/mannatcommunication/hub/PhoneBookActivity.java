package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** स्थायी Phone Book सूची: पूरा बायोडाटा, गाँव/सर्च फ़िल्टर, और नया कस्टमर जोड़ने की सुविधा */
public class PhoneBookActivity extends Activity {

    private PhoneBookStore store;
    private LinearLayout listBox;
    private TextView tvTotal;
    private EditText etSearch;
    private final List<PhoneBookStore.Contact> masterList = new ArrayList<>();

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setBackgroundColor(0xFF0F0F14);
        store = new PhoneBookStore(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(28), dp(12), dp(12));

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

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        top.addView(titleCol, tlp);

        TextView btnAdd = new TextView(this);
        btnAdd.setText("+ Add");
        btnAdd.setTextSize(14);
        btnAdd.setTextColor(Color.WHITE);
        btnAdd.setTypeface(null, android.graphics.Typeface.BOLD);
        btnAdd.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable addBg = new GradientDrawable();
        addBg.setColor(0xFF6C5CE7);
        addBg.setCornerRadius(dp(16));
        btnAdd.setBackground(addBg);
        btnAdd.setOnClickListener(v -> openAddDialog());
        top.addView(btnAdd);
        root.addView(top);

        etSearch = new EditText(this);
        etSearch.setHint("नाम, मोबाइल या गाँव खोजें...");
        etSearch.setHintTextColor(0xFF9A9CB5);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(15);
        etSearch.setSingleLine(true);
        etSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setColor(0xFF1A1C2E);
        sBg.setCornerRadius(dp(16));
        sBg.setStroke(dp(1), 0xFF3A3E63);
        etSearch.setBackground(sBg);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderList(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(10);
        slp.bottomMargin = dp(8);
        root.addView(etSearch, slp);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);

        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        // Red Data + Jio के कस्टमर अपने-आप जुड़ें (पीछे थ्रेड में, ऐप अटकेगा नहीं)
        new Thread(() -> {
            final int added = store.syncFromRedAndJio();
            runOnUiThread(() -> {
                if (isFinishing()) return;
                reload();
                if (added > 0) {
                    Toast.makeText(this, added + " नए कस्टमर Phone Book में जुड़े", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    private void reload() {
        masterList.clear();
        masterList.addAll(store.all());
        renderList();
    }

    private void renderList() {
        listBox.removeAllViews();
        String q = etSearch == null ? "" : etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        int shown = 0;

        for (PhoneBookStore.Contact c : masterList) {
            String hay = (PhoneBookStore.safe(c.name) + " "
                    + PhoneBookStore.safe(c.fatherName) + " "
                    + PhoneBookStore.safe(c.mobile) + " "
                    + PhoneBookStore.safe(c.village) + " "
                    + PhoneBookStore.safe(c.address)).toLowerCase(Locale.ROOT);
            if (!q.isEmpty() && !hay.contains(q)) continue;
            shown++;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setColor(0xFF191B2C);
            cBg.setCornerRadius(dp(18));
            cBg.setStroke(dp(1), 0xFF34385A);
            card.setBackground(cBg);

            TextView nameTv = new TextView(this);
            nameTv.setText(PhoneBookStore.safe(c.name).isEmpty() ? "बिना नाम" : PhoneBookStore.safe(c.name));
            nameTv.setTextSize(17);
            nameTv.setTextColor(Color.WHITE);
            nameTv.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(nameTv);

            StringBuilder details = new StringBuilder();
            if (!PhoneBookStore.safe(c.fatherName).isEmpty()) {
                details.append("पिता: ").append(PhoneBookStore.safe(c.fatherName));
            }
            if (!PhoneBookStore.safe(c.mobile).isEmpty()) {
                if (details.length() > 0) details.append("  •  ");
                details.append("मोबाइल: ").append(PhoneBookStore.safe(c.mobile));
            }
            if (!PhoneBookStore.safe(c.village).isEmpty()) {
                if (details.length() > 0) details.append("\n");
                details.append("गाँव: ").append(PhoneBookStore.safe(c.village));
            }
            if (!PhoneBookStore.safe(c.address).isEmpty()) {
                if (details.length() > 0) details.append("\n");
                details.append("पता: ").append(PhoneBookStore.safe(c.address));
            }
            if (!PhoneBookStore.safe(c.source).isEmpty()) {
                if (details.length() > 0) details.append("\n");
                details.append("स्रोत: ").append(PhoneBookStore.safe(c.source));
            }

            TextView infoTv = new TextView(this);
            infoTv.setText(details.toString());
            infoTv.setTextSize(13);
            infoTv.setTextColor(0xFFD2D4EB);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
            ilp.topMargin = dp(4);
            card.addView(infoTv, ilp);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.bottomMargin = dp(8);
            listBox.addView(card, clp);
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Phone Book में अभी कोई रिकॉर्ड नहीं मिला");
            empty.setTextSize(15);
            empty.setTextColor(0xFF9A9CB5);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(32), 0, 0);
            listBox.addView(empty);
        }

        tvTotal.setText("कुल कस्टमर: " + masterList.size() + (q.isEmpty() ? "" : "  |  दिख रहे: " + shown));
    }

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
                        Toast.makeText(this, "कम से कम नाम या मोबाइल नंबर लिखें", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    store.upsert(c);
                    reload();
                    Toast.makeText(this, "Phone Book में सेव हो गया", Toast.LENGTH_SHORT).show();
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
}
