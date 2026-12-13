package com.mannatcommunication.hub;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.inputmethod.InputMethodManager;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import java.util.Calendar;
import java.util.concurrent.TimeUnit;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class JioActivity extends Activity {
    private static final int REQUEST_CREATE_BACKUP = 743;
    // Accessibility OFF - sirf 1 baar wala Notification, permanent nahi
    private static final String ACCESS_OFF_CHANNEL = "accessibility_off";
    private static final int ACCESS_OFF_NOTIF_ID = 901;
    private boolean accessOffNotifiedOnce = false; // Jio kholne par sirf 1 baar
    private static final int REQUEST_OPEN_BACKUP = 744;

    // Time allowed between taps when counting multi-taps (Save button / photo).
    private static final long TAP_WINDOW_MS = 400;
    private static final String[] DEVICE_TYPES = {"ODU", "IDU", "STB"};

    private interface TapHandler {
        void onTaps(int taps);
    }

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private String listFilter = "ALL"; // ALL, ODU, IDU or STB (View / Edit screen)

    private DBHelper dbHelper;
    private EditText etCustomerName;
    private EditText etFatherName;
    private EditText etMobileNumber;
    private EditText etLocation;
    private EditText etAddress;
    private EditText etOduSerial;
    private EditText etIduSerial;
    private EditText etStbSerial;
    private EditText etStartDate;
    private Runnable refreshList;
    private long editingCustomerId = -1;
    private TextView customerCountView;
    private TextView tvSendAll;

    // होम स्क्रीन / फ़ॉर्म स्क्रीन
    private View homeScroll;
    private View formScroll;
    private EditText etSearch;
    private SearchBoxGestures searchGestures;
    private LinearLayout homeRows;
    private ImageView imgCustomerPhoto;
    private TextView tvPhotoHint;
    private TextView tvFormTitle;
    private final ArrayList<CustomerItem> homeCustomers = new ArrayList<>();
    private File pendingNewPhoto; // नए कस्टमर की फ़ोटो, जो सेव दबाने पर कस्टमर से जुड़ेगी

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SyncManager.get(this).addUiListener(syncReload);
        setContentView(R.layout.jio_activity_main);

        dbHelper = new DBHelper(this);
        etCustomerName = findViewById(R.id.etCustomerName);
        etFatherName = findViewById(R.id.etFatherName);
        etMobileNumber = findViewById(R.id.etMobileNumber);
        etLocation = findViewById(R.id.etLocation);
        etAddress = findViewById(R.id.etAddress);
        etOduSerial = findViewById(R.id.etOduSerial);
        etIduSerial = findViewById(R.id.etIduSerial);
        etStbSerial = findViewById(R.id.etStbSerial);
        etStartDate = findViewById(R.id.etStartDate);
        etStartDate.setText(Reminder.today());

        homeScroll = findViewById(R.id.homeScroll);
        formScroll = findViewById(R.id.formScroll);
        etSearch = findViewById(R.id.etSearch);
        homeRows = findViewById(R.id.homeRows);
        buildVillageButton();
        imgCustomerPhoto = findViewById(R.id.imgCustomerPhoto);
        tvPhotoHint = findViewById(R.id.tvPhotoHint);
        tvFormTitle = findViewById(R.id.tvFormTitle);
        customerCountView = findViewById(R.id.tvCount);
        findViewById(R.id.tvMsgEdit).setOnClickListener(v -> showMessageList());   // ✏ Message: लिखो / एडिट करो, बाक़ी काम भी इसी में
        tvSendAll = findViewById(R.id.tvSendAll);
        tvSendAll.setOnClickListener(v -> startAutoSend(false, false));          // 📨 Send all

        // गिनती पर टैप = फ़िल्टर हटाकर सारे कस्टमर
        customerCountView.setOnClickListener(v -> {
            if (!listFilter.equals("ALL")) { listFilter = "ALL"; renderHome(); }
        });
        // गिनती वाली लाइन को देर तक दबाओ = CSV फ़ाइल शेयर (पहले Save बटन पर होता था)
        customerCountView.setOnLongClickListener(v -> {
            shareCsv();
            return true;
        });

        // फ़ॉर्म के आइकन: 🗺 नक्शा, 📅 तारीख़, 📷 स्कैनर, ✕ डिवाइस हटाना
        findViewById(R.id.btnPickLocation).setOnClickListener(v -> onLocationIcon());
        findViewById(R.id.btnPickDate).setOnClickListener(v -> pickStartDate());
        // पट्टी = सीधे लिखने का खाना: एक क्लिक = टाइप / पेस्ट (कोई पॉपअप नहीं), डबल क्लिक = सीधे स्कैनर
        final EditText etScan = findViewById(R.id.btnScanDevice);
        final GestureDetector scanGd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                etScan.setText("");
                etScan.clearFocus();
                hideKeyboard(etScan);
                scanDevice();
                return true;
            }
        });
        etScan.setOnTouchListener((v, ev) -> {
            scanGd.onTouchEvent(ev);
            return false;                                  // लिखना / चुनना / पेस्ट सामान्य चलता रहे
        });
        etScan.setOnEditorActionListener((v, actionId, ev) -> {
            commitScanText(etScan);
            hideKeyboard(etScan);
            return true;
        });
        etScan.setOnFocusChangeListener((v, hasFocus) -> { if (!hasFocus) commitScanText(etScan); });
        findViewById(R.id.clrOdu).setOnClickListener(v -> { etOduSerial.setText(""); refreshDeviceRows(); });
        findViewById(R.id.clrIdu).setOnClickListener(v -> { etIduSerial.setText(""); refreshDeviceRows(); });
        findViewById(R.id.clrStb).setOnClickListener(v -> { etStbSerial.setText(""); refreshDeviceRows(); });

        // ऊपर की प्रोफ़ाइल फ़ोटो दबाओ = "Share & Import" शीट (Excel, HTML, Backup, Import सब इसी में)
        findViewById(R.id.imgOwner).setOnClickListener(v -> showShareImportSheet());
        TextView accessWarn = findViewById(R.id.tvAccessWarn);
        accessWarn.setBackground(rounded(0xFF4A1F24, 0xFFFF6B6B, 12));
        accessWarn.setVisibility(View.GONE); // patti kabhi nahi dikhani
        accessWarn.setOnClickListener(v -> showAccessibilityOffDialog());

        // न्यू कस्टमर बटन, ← बैक, और कस्टमर की फ़ोटो (दबाओ = कैमरा/गैलरी)
        findViewById(R.id.btnBack).setOnClickListener(v -> saveAndLeave());   // बैक = अपने-आप सेव
        View photoBox = findViewById(R.id.photoBox);
        photoBox.setBackground(rounded(0xFF6658F5, 0, 18));   // चौरस, गोल कोने
        photoBox.setClipToOutline(true);
        photoBox.setOnClickListener(v -> showPhotoSourceDialog(editingCustomerId));

        setupHomeList();
        // सर्च बॉक्स: एक टैप = स्कैनर (कस्टमर की जानकारी), दो टैप = नाम / मोबाइल लिखो, एक Back = लिखना बंद
        searchGestures = SearchBoxGestures.attach(etSearch);

        // ODU / IDU / STB खानों में लिखा हुआ सीधे एडिट होता है; देर तक दबाने पर Copy / Paste मिलता है
        attachRowEdit(etOduSerial);
        attachRowEdit(etIduSerial);
        attachRowEdit(etStbSerial);

        // रोज़ सुबह 4 महीने वाले कस्टमर की जाँच + नोटिफ़िकेशन की अनुमति
        scheduleReminder();
        AutoSendScheduler.schedule(this);            // रोज़ का ऑटो-सेंड अलार्म (चालू हो तभी लगता है)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        }
        handleIntent(getIntent());
    }

    private static final int REQ_CALL = 745;
    private static final int REQ_NOTIF = 746;
    private static final int REQ_LOC = 749;
    private static final int REQ_PHOTO_CAPTURE = 747;
    private static final int REQ_GALLERY_PICK = 748;
    private String pendingCall = "";
    private long pendingCallCustomerId = -1;
    private long pendingPhotoCustomerId = -1;
    private File pendingPhotoCaptureFile;

    private SharedPreferences actionCountPrefs() {
        return getSharedPreferences("jio_action_counts", MODE_PRIVATE);
    }

    private int getCallCount(long customerId) {
        return actionCountPrefs().getInt("call_" + customerId, 0);
    }

    private void incrementCallCount(long customerId) {
        if (customerId <= 0) return;
        SharedPreferences p = actionCountPrefs();
        p.edit().putInt("call_" + customerId, p.getInt("call_" + customerId, 0) + 1).apply();
    }

    private int getWaCount(CustomerItem c) {
        int stored = actionCountPrefs().getInt("wa_" + c.id, 0);
        int fromStages = 0;
        for (String s : MSG_STAGES) {
            if (Reminder.hasStage(c.stages, s)) fromStages++;
        }
        if (c.reminded != null && !c.reminded.trim().isEmpty() && !"NO-WA".equals(c.reminded.trim())) {
            fromStages = Math.max(fromStages, 1);
        }
        return Math.max(stored, fromStages);
    }

    private void incrementWaCount(long customerId) {
        if (customerId <= 0) return;
        SharedPreferences p = actionCountPrefs();
        p.edit().putInt("wa_" + customerId, p.getInt("wa_" + customerId, 0) + 1).apply();
    }

    // ================= फ़ॉर्म के नए हिस्से: 🗺 नक्शा, 📅 तारीख़, 📷 डिवाइस खाने =================
    private String formLat = "", formLng = "";

    private void updateMapIcon() {
        android.widget.ImageView t = findViewById(R.id.btnPickLocation);
        if (t != null) t.setImageResource(formLat.isEmpty() ? R.drawable.ic_gmaps_pin : R.drawable.ic_gmaps_pin_saved);
    }

    private void refreshDeviceRows() {
        findViewById(R.id.rowOdu).setVisibility(text(etOduSerial).isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.rowIdu).setVisibility(text(etIduSerial).isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.rowStb).setVisibility(text(etStbSerial).isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void pickStartDate() {
        hideKeyboard(etStartDate);
        java.util.Calendar c = java.util.Calendar.getInstance();
        java.util.Date cur = Reminder.parseDate(text(etStartDate));
        if (cur != null) c.setTime(cur);
        new android.app.DatePickerDialog(this, (view, y, m, day) -> {
            java.util.Calendar s = java.util.Calendar.getInstance();
            s.set(y, m, day, 0, 0, 0);
            etStartDate.setText(Reminder.format(s.getTime()));
            etStartDate.setError(null);
        }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show();
    }

    private void onLocationIcon() {
        hideKeyboard(etLocation);
        final boolean has = !formLat.isEmpty();
        ArrayList<CharSequence> items = new ArrayList<>();
        if (has) items.add("🗺 Google Maps में देखें");
        items.add("🗺 Google Maps खोलकर जगह चुनें");
        items.add("📍 मेरी मौजूदा जगह सेव करें");
        items.add("📋 कॉपी की हुई लोकेशन लें");
        if (has) items.add("🗑 जगह हटाएँ");
        new AlertDialog.Builder(this)
                .setTitle("कस्टमर की लोकेशन")
                .setItems(items.toArray(new CharSequence[0]), (d, w) -> {
                    int i = w;
                    if (has) {
                        if (i == 0) { openInMaps(); return; }
                        i--;
                    }
                    if (i == 0) launchGoogleMapsPicker();
                    else if (i == 1) saveCurrentGpsLocation();
                    else if (i == 2) pasteLocationFromClipboard();
                    else removeLocation();
                })
                .setNegativeButton("बंद करें", null)
                .show();
    }

    private void removeLocation() {
        formLat = "";
        formLng = "";
        updateMapIcon();
        if (editingCustomerId != -1) dbHelper.setLatLng(editingCustomerId, "", "");
    }

    private void applyLocation(double lat, double lng) {
        formLat = String.format(Locale.US, "%.6f", lat);
        formLng = String.format(Locale.US, "%.6f", lng);
        updateMapIcon();
        if (editingCustomerId != -1) dbHelper.setLatLng(editingCustomerId, formLat, formLng);
        Toast.makeText(this, "लोकेशन सेव हो गई ✅", Toast.LENGTH_LONG).show();
    }

    private void openInMaps() {
        String q = formLat + "," + formLng;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("geo:" + q + "?q=" + q + "(" + Uri.encode(text(etCustomerName)) + ")")));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=" + q)));
            } catch (Exception e2) {
                Toast.makeText(this, "नक्शे का ऐप नहीं मिला", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void launchGoogleMapsPicker() {
        silentSave();
        getSharedPreferences("loc_share", MODE_PRIVATE).edit().putLong("id", editingCustomerId).apply();
        new AlertDialog.Builder(this)
                .setTitle("Google Maps में जगह चुनें")
                .setMessage("1. नक्शे में कस्टमर के घर की जगह पर देर तक दबाइए (लाल पिन लगेगा)।\n"
                        + "2. नीचे दिखे पिन के कार्ड में Share दबाइए।\n"
                        + "3. शेयर की सूची में इस ऐप का नाम चुनिए।\n\n"
                        + "जगह अपने-आप इस फ़ॉर्म में सेव हो जाएगी।")
                .setPositiveButton("Google Maps खोलें", (d, w) -> {
                    Uri u = formLat.isEmpty() ? Uri.parse("geo:0,0?z=16")
                            : Uri.parse("geo:" + formLat + "," + formLng + "?z=17");
                    Intent i = new Intent(Intent.ACTION_VIEW, u);
                    i.setPackage("com.google.android.apps.maps");
                    try {
                        startActivity(i);
                    } catch (Exception e) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, u));
                        } catch (Exception e2) {
                            Toast.makeText(this, "नक्शे का ऐप नहीं मिला", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void onLocationShared(String shared) {
        boolean formOpen = formScroll != null && formScroll.getVisibility() == View.VISIBLE;
        if (!formOpen) {
            long id = getSharedPreferences("loc_share", MODE_PRIVATE).getLong("id", -1);
            getSharedPreferences("loc_share", MODE_PRIVATE).edit().putLong("id", -1).apply();
            if (id == -1) {
                startNewCustomer();
                Toast.makeText(this, "नया कस्टमर खुला है - जगह इसी में जुड़ेगी", Toast.LENGTH_SHORT).show();
            } else {
                loadCustomer(id);
            }
        }
        handleSharedLocation(shared);
    }

    private void handleSharedLocation(String shared) {
        if (shared == null) return;
        double[] ll = parseLatLng(shared);
        if (ll != null) {
            applyLocation(ll[0], ll[1]);
            return;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+").matcher(shared);
        if (!m.find()) {
            Toast.makeText(this, "इसमें से लोकेशन नहीं निकली", Toast.LENGTH_LONG).show();
            return;
        }
        final String url = m.group();
        Toast.makeText(this, "लोकेशन पढ़ रहे हैं...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final double[] r = resolveLatLng(url);
            runOnUiThread(() -> {
                if (r != null) applyLocation(r[0], r[1]);
                else Toast.makeText(this, "लिंक से लोकेशन नहीं निकली (इंटरनेट चालू है?)। Maps में पिन छोड़कर फिर Share करें, या कोऑर्डिनेट कॉपी करके 📋 दबाइए।",
                        Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private static double[] parseLatLng(String raw) {
        if (raw == null) return null;
        String s = Uri.decode(raw);
        String[] pats = {
                "!3d(-?\\d{1,3}\\.\\d+)!4d(-?\\d{1,3}\\.\\d+)",
                "[?&](?:q|ll|query|center|destination|daddr|saddr)=(-?\\d{1,3}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)",
                "/place/(-?\\d{1,3}\\.\\d+),(-?\\d{1,3}\\.\\d+)",
                "@(-?\\d{1,3}\\.\\d+),(-?\\d{1,3}\\.\\d+)",
                "(-?\\d{1,3}\\.\\d{3,})\\s*[,\\s]\\s*(-?\\d{1,3}\\.\\d{3,})"};
        for (String p : pats) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(p).matcher(s);
            while (m.find()) {
                try {
                    double la = Double.parseDouble(m.group(1)), lo = Double.parseDouble(m.group(2));
                    if (Math.abs(la) <= 90 && Math.abs(lo) <= 180) return new double[]{la, lo};
                } catch (Exception ignored) { }
            }
        }
        return null;
    }

    private static double[] resolveLatLng(String start) {
        String cur = start;
        for (int hop = 0; hop < 8; hop++) {
            double[] ll = parseLatLng(cur);
            if (ll != null) return ll;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(cur).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) {
                    String next = new java.net.URL(new java.net.URL(cur), loc).toString();
                    int ci = next.indexOf("continue=");
                    if (next.contains("consent.google") && ci >= 0) {
                        String cont = next.substring(ci + 9);
                        int amp = cont.indexOf('&');
                        if (amp >= 0) cont = cont.substring(0, amp);
                        next = Uri.decode(cont);
                    }
                    cur = next;
                    continue;
                }
                java.io.InputStream in = c.getInputStream();
                byte[] buf = new byte[200000];
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                in.close();
                return parseLatLng(new String(buf, 0, n, "UTF-8"));
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private void pasteLocationFromClipboard() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        String t = null;
        try {
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (cs != null) t = cs.toString();
            }
        } catch (Exception ignored) { }
        if (t == null || t.trim().isEmpty()) {
            Toast.makeText(this, "कुछ कॉपी नहीं है। Maps में पिन दबाकर कोऑर्डिनेट कॉपी कीजिए।", Toast.LENGTH_LONG).show();
            return;
        }
        handleSharedLocation(t);
    }

    private void saveCurrentGpsLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            return;
        }
        android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
        android.location.Location best = null;
        try {
            for (String p : lm.getProviders(true)) {
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getAccuracy() < best.getAccuracy())) best = l;
            }
        } catch (SecurityException ignored) { }
        if (best != null) {
            applyLocation(best.getLatitude(), best.getLongitude());
            return;
        }
        try {
            String provider = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
                    ? android.location.LocationManager.GPS_PROVIDER : android.location.LocationManager.NETWORK_PROVIDER;
            Toast.makeText(this, "लोकेशन खोज रहे हैं... GPS चालू रखें", Toast.LENGTH_LONG).show();
            lm.requestSingleUpdate(provider, new android.location.LocationListener() {
                @Override public void onLocationChanged(android.location.Location l) {
                    applyLocation(l.getLatitude(), l.getLongitude());
                }
                @Override public void onStatusChanged(String p, int s, Bundle e) { }
                @Override public void onProviderEnabled(String p) { }
                @Override public void onProviderDisabled(String p) { }
            }, Looper.getMainLooper());
        } catch (Exception e) {
            Toast.makeText(this, "लोकेशन नहीं मिली। GPS चालू करके दोबारा कोशिश कीजिए।", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showSerialMenu(final EditText field) {
        final String cur = field.getText().toString().trim();
        final ArrayList<String> items = new ArrayList<>();
        if (!cur.isEmpty()) items.add("📋  Copy");
        items.add("📥  Paste");
        items.add("✏️  Edit / Type");
        new AlertDialog.Builder(this)
                .setTitle(cur.isEmpty() ? "Serial" : cur)
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    String it = items.get(w);
                    if (it.contains("Copy")) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Serial", cur));
                        Toast.makeText(this, "कॉपी हो गया: " + cur, Toast.LENGTH_SHORT).show();
                    } else if (it.contains("Paste")) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        CharSequence clip = null;
                        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                            clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                        }
                        if (clip == null || clip.toString().trim().isEmpty()) {
                            Toast.makeText(this, "कॉपी किया हुआ कुछ नहीं मिला", Toast.LENGTH_SHORT).show();
                        } else {
                            field.setText(clip.toString().trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", ""));
                            refreshDeviceRows();
                        }
                    } else {
                        field.requestFocus();
                        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                        if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
                    }
                })
                .show();
    }

    private void attachRowEdit(final EditText field) {
        field.setFocusable(true);
        field.setFocusableInTouchMode(true);
        field.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                String t = field.getText().toString().trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
                if (!t.equals(field.getText().toString())) field.setText(t);
                refreshDeviceRows();
            }
        });
        field.setOnEditorActionListener((v, actionId, ev) -> {
            field.clearFocus();
            hideKeyboard(field);
            return true;
        });
    }

    private void commitScanText(EditText et) {
        String raw = et.getText().toString().trim();
        if (raw.isEmpty()) return;
        et.setText("");
        String rsn = extractRsn(raw);
        if (rsn.isEmpty()) rsn = raw.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        String type = detectDeviceType(raw, rsn);
        if (type == null) askDeviceType(rsn);
        else applyScan(type, rsn);
    }

    private void attachTapScan(final EditText field) {
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                hideKeyboard(field);
                scanDevice();
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                showSerialMenu(field);
            }
        });
        field.setOnTouchListener((v, ev) -> gd.onTouchEvent(ev));
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ---------- कॉल ----------
    private void callNumber(String mobile) {
        callNumber(mobile, -1);
    }

    private void callNumber(String mobile, long customerId) {
        String num = mobile == null ? "" : mobile.replaceAll("[^0-9+]", "");
        if (num.isEmpty()) {
            Toast.makeText(this, "मोबाइल नंबर नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingCall = num;
            pendingCallCustomerId = customerId;
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        startCall(num, true, customerId);
    }

    private void startCall(String num, boolean direct) {
        startCall(num, direct, -1);
    }

    private void startCall(String num, boolean direct, long customerId) {
        try {
            incrementCallCount(customerId);
            startActivity(new Intent(direct ? Intent.ACTION_CALL : Intent.ACTION_DIAL,
                    Uri.parse("tel:" + num)));
            if (refreshList != null) refreshList.run();
        } catch (Exception e) {
            Toast.makeText(this, "कॉल नहीं लग पाई", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_LOC) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) saveCurrentGpsLocation();
            else Toast.makeText(this, "लोकेशन की अनुमति नहीं मिली, नक्शे पर ख़ुद जगह दबाइए", Toast.LENGTH_LONG).show();
            return;
        }
        if (code == REQ_CALL && !pendingCall.isEmpty()) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            startCall(pendingCall, ok, pendingCallCustomerId);
            pendingCall = "";
            pendingCallCustomerId = -1;
        }
    }

    // ---------- कस्टमर की फ़ोटो ----------
    private void showPhotoSourceDialog(final long customerId) {
        PhotoSourceDialog.show(this, () -> openCameraForPhoto(customerId), () -> openGalleryForPhoto(customerId));
    }

    private void openGalleryForPhoto(long customerId) {
        try {
            pendingPhotoCustomerId = customerId;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            Intent photos = new Intent(Intent.ACTION_GET_CONTENT);
            photos.setType("image/*");
            photos.setPackage("com.google.android.apps.photos");
            try {
                startActivityForResult(photos, REQ_GALLERY_PICK);
                return;
            } catch (Exception ignored) { }
            startActivityForResult(Intent.createChooser(i, "फ़ोटो चुनिए"), REQ_GALLERY_PICK);
        } catch (Exception e) {
            Toast.makeText(this, "गैलरी नहीं खुल पाई", Toast.LENGTH_SHORT).show();
        }
    }

    private void openCameraForPhoto(long customerId) {
        try {
            File dir = new File(getCacheDir(), "photo_tmp");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "capture_" + System.currentTimeMillis() + ".jpg");
            pendingPhotoCustomerId = customerId;
            pendingPhotoCaptureFile = f;
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(i, REQ_PHOTO_CAPTURE);
        } catch (Exception e) {
            Toast.makeText(this, "कैमरा नहीं खुल पाया", Toast.LENGTH_SHORT).show();
        }
    }

    private void savePhotoForCustomer(long customerId, File captureFile) {
        processAndSavePhoto(customerId, captureFile);
        //noinspection ResultOfMethodCallIgnored
        captureFile.delete();
    }

    private void savePhotoFromGallery(long customerId, Uri uri) {
        File tmp = null;
        try {
            File dir = new File(getCacheDir(), "photo_tmp");
            if (!dir.exists()) dir.mkdirs();
            tmp = new File(dir, "pick_" + System.currentTimeMillis() + ".jpg");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new IOException("फ़ोटो नहीं खुल पाई");
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            processAndSavePhoto(customerId, tmp);
        } catch (Exception e) {
            Toast.makeText(this, "फ़ोटो सेव नहीं हो पाई: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        } finally {
            if (tmp != null) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
    }

    private void processAndSavePhoto(long customerId, File srcFile) {
        PhotoCropDialog.show(this, srcFile, bmp -> finishSavePhoto(customerId, bmp));
    }

    private void finishSavePhoto(long customerId, Bitmap bmp) {
        try {
            File outDir = new File(getFilesDir(), "photos");
            if (!outDir.exists()) outDir.mkdirs();
            File outFile = new File(outDir, customerId < 0
                    ? "pending_new.jpg" : "customer_" + customerId + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 75, fos);
            }
            bmp.recycle();
            if (customerId < 0) {
                pendingNewPhoto = outFile;
                showPhotoPreview(outFile.getAbsolutePath());
                Toast.makeText(this, "फ़ोटो सेव हो गई", Toast.LENGTH_SHORT).show();
                return;
            }
            dbHelper.setPhotoPath(customerId, outFile.getAbsolutePath());
            if (customerId == editingCustomerId) showPhotoPreview(outFile.getAbsolutePath());
            Toast.makeText(this, "फ़ोटो सेव हो गई", Toast.LENGTH_SHORT).show();
            if (refreshList != null) refreshList.run();
        } catch (Exception e) {
            Toast.makeText(this, "फ़ोटो सेव नहीं हो पाई: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap loadSampled(String path, int reqW, int reqH) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sm = 1;
            while (o.outWidth / (sm * 2) >= reqW && o.outHeight / (sm * 2) >= reqH) sm *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sm;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Throwable t) {
            return null;
        }
    }

    private Bitmap loadSquareThumb(String path, int sizePx) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        try {
            Bitmap bmp = BitmapFactory.decodeFile(path);
            if (bmp == null) return null;
            int side = Math.min(bmp.getWidth(), bmp.getHeight());
            int x = (bmp.getWidth() - side) / 2, y = (bmp.getHeight() - side) / 2;
            Bitmap cropped = Bitmap.createBitmap(bmp, x, y, side, side);
            if (cropped != bmp) bmp.recycle();
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true);
            if (scaled != cropped) cropped.recycle();
            return scaled;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- कार्ड को लेफ़्ट/राइट स्लाइड करके डिलीट ----------
    private SwipeRow openRow;

    private class SwipeRow extends FrameLayout {
        private final View card;
        private final FrameLayout bg;
        private final Runnable onDelete;
        private final int slop = ViewConfiguration.get(JioActivity.this).getScaledTouchSlop();
        private final int openPx = dp(96);
        private float downX, startTx;
        private boolean dragging, open;

        SwipeRow(View cardView, Runnable onDelete) {
            super(JioActivity.this);
            this.card = cardView;
            this.onDelete = onDelete;
            bg = new FrameLayout(JioActivity.this);
            bg.setBackground(rounded(0xFFD63031, 0, 16));
            bg.setVisibility(View.INVISIBLE);
            bg.addView(makeDeleteButton(Gravity.START));
            bg.addView(makeDeleteButton(Gravity.END));
            addView(bg, new FrameLayout.LayoutParams(-1, -1));
            addView(card, new FrameLayout.LayoutParams(-1, -2));
        }

        private TextView makeDeleteButton(int gravity) {
            TextView t = new TextView(JioActivity.this);
            t.setText("🗑\nDelete");
            t.setTextColor(Color.WHITE);
            t.setTextSize(13);
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);
            t.setLayoutParams(new FrameLayout.LayoutParams(openPx, -1, gravity));
            t.setOnClickListener(v -> {
                close();
                onDelete.run();
            });
            return t;
        }

        private void updateBg() {
            float tx = card.getTranslationX();
            bg.setVisibility(tx == 0 ? View.INVISIBLE : View.VISIBLE);
            bg.getChildAt(0).setVisibility(tx > 0 ? View.VISIBLE : View.INVISIBLE);
            bg.getChildAt(1).setVisibility(tx < 0 ? View.VISIBLE : View.INVISIBLE);
        }

        private void settle(float target) {
            card.animate().translationX(target).setDuration(160)
                    .setUpdateListener(a -> updateBg())
                    .withEndAction(this::updateBg).start();
        }

        void close() {
            open = false;
            if (openRow == this) openRow = null;
            settle(0);
        }

        private void openTo(float target) {
            if (openRow != null && openRow != this) openRow.close();
            openRow = this;
            open = true;
            settle(target);
        }

        private void finishDrag() {
            dragging = false;
            float tx = card.getTranslationX();
            float abs = Math.abs(tx);
            if (abs > getWidth() * 0.55f) {
                close();
                onDelete.run();
            } else if (abs > openPx * 0.5f) {
                openTo(tx > 0 ? openPx : -openPx);
            } else {
                close();
            }
        }

        private void startDrag() {
            dragging = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    startTx = card.getTranslationX();
                    dragging = false;
                    if (open) {
                        float x = ev.getX();
                        return x >= card.getTranslationX()
                                && x <= card.getTranslationX() + card.getWidth();
                    }
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        float dx = ev.getX() - downX;
                        if (Math.abs(dx) > slop) {
                            startDrag();
                            return true;
                        }
                    }
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getX() - downX;
                    if (!dragging && Math.abs(dx) > slop) startDrag();
                    if (dragging) {
                        float tx = Math.max(-getWidth(), Math.min(getWidth(), startTx + dx));
                        card.setTranslationX(tx);
                        updateBg();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (dragging) finishDrag();
                    else if (open) close();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) finishDrag();
                    return true;
                default:
                    return true;
            }
        }
    }

    // ---------- मोबाइल नंबर से WhatsApp ----------
    private void sendWhatsAppFromList(CustomerItem c) {
        if (Reminder.waNumber(c.mobile) == null) {
            Toast.makeText(this, "सही मोबाइल नंबर नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        String stage = Reminder.stageDue(c.startDate, c.reminded, c.stages);
        if (stage != null) {
            askAndSendWhatsApp(c, stage);
            return;
        }
        final String last = lastSentStage(c);
        if (last == null) {
            incrementWaCount(c.id);
            openWhatsAppPlain(Reminder.waNumber(c.mobile));
            if (refreshList != null) refreshList.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("मैसेज पहले भेजा जा चुका है")
                .setMessage(c.name + " को " + Reminder.stageShort(last) + " वाला मैसेज पहले भेजा गया है।\n\nवही मैसेज फिर से भेजना है?")
                .setPositiveButton("फिर से भेजें", (d, w) -> askAndSendWhatsApp(c, last))
                .setNeutralButton("खाली चैट खोलें", (d, w) -> {
                    incrementWaCount(c.id);
                    openWhatsAppPlain(Reminder.waNumber(c.mobile));
                    if (refreshList != null) refreshList.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String lastSentStage(CustomerItem c) {
        String rem = c.reminded == null ? "" : c.reminded.trim();
        if (rem.equals("NO-WA")) return null;
        if (!rem.isEmpty()) return "4";
        for (int k = 3; k >= 1; k--) {
            if (Reminder.hasStage(c.stages, String.valueOf(k))) return String.valueOf(k);
        }
        return null;
    }

    private void openWhatsAppPlain(String num) {
        Uri u = Uri.parse("https://wa.me/" + num);
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, u);
                i.setPackage(pkg);
                startActivity(i);
                return;
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "WhatsApp नहीं मिला", Toast.LENGTH_SHORT).show();
    }

    private void askAndSendWhatsApp(CustomerItem c, String stage) {
        String num = Reminder.waNumber(c.mobile);
        if (num == null) {
            Toast.makeText(this, "सही मोबाइल नंबर नहीं है", Toast.LENGTH_SHORT).show();
            return;
        }
        if (WhatsAppSendService.isEnabled(this)) {
            openWhatsApp(c, num, true, stage);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("ऑटो-सेंड चालू नहीं है")
                .setMessage("WhatsApp में \"भेजें\" बटन अपने-आप दबाने के लिए फ़ोन की ऐक्सेसिबिलिटी "
                        + "सेटिंग में \"Jio AirFiber\" चालू करें।\n\nचाहें तो अभी बिना ऑटो-सेंड के भी "
                        + "भेज सकते हैं (भेजें बटन खुद दबाना होगा)।")
                .setPositiveButton("सेटिंग खोलें",
                        (d, w) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNeutralButton("खुद भेजूँगा", (d, w) -> openWhatsApp(c, num, false, stage))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void markStageDone(long id, String stage) {
        if ("4".equals(stage)) dbHelper.markReminded(id);
        else dbHelper.markStageSent(id, stage);
    }

    private void openWhatsApp(CustomerItem c, String num, boolean auto, String stage) {
        String msg = Reminder.message(this, stage, c.name, c.mobile, c.location, c.fatherName, c.startDate);
        Uri u = Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(msg));
        if (OfferPhoto.has(this)) {              // पहले फ़ोटो, उसके नीचे मैसेज: एक ही WhatsApp मैसेज में
            if (auto) WhatsAppSendService.armCaption(c.id, stage, num);
            if (WhatsAppSendService.launchPhoto(this, num, msg)) {
                incrementWaCount(c.id);
                if (!auto) markStageDone(c.id, stage);
                if (refreshList != null) refreshList.run();
                return;
            }
            if (auto) WhatsAppSendService.disarm();
        }
        if (auto) WhatsAppSendService.arm(c.id, stage, num);
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, u);
                i.setPackage(pkg);
                startActivity(i);
                incrementWaCount(c.id);
                if (!auto) markStageDone(c.id, stage);
                if (refreshList != null) refreshList.run();
                return;
            } catch (Exception ignored) { }
        }
        WhatsAppSendService.disarm();
        Toast.makeText(this, "WhatsApp नहीं मिला", Toast.LENGTH_SHORT).show();
    }

    // ---------- रोज़ सुबह 9 बजे 4 महीने वाले कस्टमर की जाँच ----------
    private void scheduleReminder() {
        try {
            Calendar now = Calendar.getInstance();
            Calendar next = Calendar.getInstance();
            next.set(Calendar.HOUR_OF_DAY, 9);
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 0);
            if (!next.after(now)) next.add(Calendar.DAY_OF_YEAR, 1);
            long delay = next.getTimeInMillis() - now.getTimeInMillis();

            PeriodicWorkRequest daily = new PeriodicWorkRequest.Builder(
                    ReminderWorker.class, 24, TimeUnit.HOURS)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS).build();
            WorkManager wm = WorkManager.getInstance(this);
            wm.enqueueUniquePeriodicWork("due_reminder", ExistingPeriodicWorkPolicy.KEEP, daily);
            wm.enqueue(new OneTimeWorkRequest.Builder(ReminderWorker.class).build());
        } catch (Exception ignored) { }
    }

    private void handleIntent(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null
                && intent.getType().startsWith("text/")) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            intent.setAction(Intent.ACTION_MAIN);
            intent.removeExtra(Intent.EXTRA_TEXT);
            if (shared != null) onLocationShared(shared);
            return;
        }
        if (intent != null && intent.getBooleanExtra("auto_send", false)) {
            boolean yes = intent.getBooleanExtra("auto_yes", false);
            intent.removeExtra("auto_send");
            intent.removeExtra("auto_yes");
            androidx.core.app.NotificationManagerCompat.from(this).cancel(AutoSendReceiver.NOTIF_ID);
            showCustomers("DUE");
            startAutoSend(true, yes);
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_due", false)) {
            intent.removeExtra("open_due");
            showCustomers("DUE");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_share", false)) {
            intent.removeExtra("open_share");
            getWindow().getDecorView().post(() -> showShareImportSheet());
        }
        if (intent != null && intent.getLongExtra("edit_id", -1) != -1) {
            final long eid = intent.getLongExtra("edit_id", -1);
            intent.removeExtra("edit_id");
            editOnlyMode = true;
            getWindow().getDecorView().post(() -> loadCustomer(eid));
        }
        handleIntent(intent);
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        final String exAct = getIntent() == null ? null : getIntent().getStringExtra("excel_action");
        if (exAct != null) {
            getIntent().removeExtra("excel_action");
            getWindow().getDecorView().post(() -> { if (exAct.equals("share")) shareExcelFile(); else requestRestore(); });
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_share", false)) {
            getIntent().removeExtra("open_share");
            getWindow().getDecorView().post(() -> showShareImportSheet());
        } else if (getIntent() != null && getIntent().getLongExtra("edit_id", -1) != -1) {
            final long eid = getIntent().getLongExtra("edit_id", -1);
            getIntent().removeExtra("edit_id");
            editOnlyMode = true;
            getWindow().getDecorView().post(() -> loadCustomer(eid));
        }
    }

    private boolean editOnlyMode = false;

    @Override
    protected void onResume() {
        super.onResume();
        WhatsAppSendService.appVisible = true;
        OfferPhoto.screen = "jio";
        WhatsAppSendService.returnTo = JioActivity.class;
        if (searchGestures != null) searchGestures.reset();
        updateAccessBanner();
        checkAccessibilityAndNotify(); // Jio kholne par 1 baar Notification, phir chala jayega
        if (refreshList != null) refreshList.run();
        if (waActive && waOpened) {
            waOpened = false;
            waAfterSend();
        }
    }

    @Override
    protected void onPause() {
        WhatsAppSendService.appVisible = false;
        silentSave();
        super.onPause();
    }

    private String normalizedDate() {
        java.util.Date d = Reminder.parseDate(text(etStartDate));
        return d == null ? "" : Reminder.format(d);
    }

    private void setupMultiTap(View view, int maxTaps, TapHandler handler) {
        final int[] count = {0};
        final Runnable fire = () -> {
            int taps = count[0];
            count[0] = 0;
            if (taps > 0) handler.onTaps(taps);
        };
        view.setOnClickListener(v -> {
            count[0]++;
            uiHandler.removeCallbacks(fire);
            if (count[0] >= maxTaps) {
                fire.run();
            } else {
                uiHandler.postDelayed(fire, TAP_WINDOW_MS);
            }
        });
    }

    private boolean formHasData() {
        return !(text(etFatherName).isEmpty() && text(etMobileNumber).isEmpty() && text(etLocation).isEmpty()
                && text(etAddress).isEmpty() && text(etOduSerial).isEmpty() && text(etIduSerial).isEmpty()
                && text(etStbSerial).isEmpty() && formLat.isEmpty());
    }

    private void saveAndLeave() {
        final String name = text(etCustomerName);
        if (name.isEmpty()) {
            if (editingCustomerId == -1 && formHasData()) {
                Toast.makeText(this, "नाम नहीं लिखा, इसलिए सेव नहीं हुआ", Toast.LENGTH_SHORT).show();
            }
            leaveEditMode();
            return;
        }
        final String father = text(etFatherName);
        final String mobile = text(etMobileNumber);
        final String location = text(etLocation);
        final String address = text(etAddress);
        final String odu = text(etOduSerial);
        final String idu = text(etIduSerial);
        final String stb = text(etStbSerial);
        String duplicates = dbHelper.findDuplicates(editingCustomerId, mobile, odu, idu, stb);
        if (duplicates != null) {
            showDuplicateCard(duplicates,
                    () -> persistCustomer(name, father, mobile, location, address, odu, idu, stb, true),
                    this::leaveEditMode);
            return;
        }
        persistCustomer(name, father, mobile, location, address, odu, idu, stb, true);
    }

    private void silentSave() {
        if (formScroll == null || formScroll.getVisibility() != View.VISIBLE) return;
        String name = text(etCustomerName);
        if (name.isEmpty()) return;
        persistCustomer(name, text(etFatherName), text(etMobileNumber), text(etLocation), text(etAddress),
                text(etOduSerial), text(etIduSerial), text(etStbSerial), false);
    }

    private void attachPendingPhoto(long id) {
        if (pendingNewPhoto == null) return;
        try {
            File dest = new File(pendingNewPhoto.getParentFile(), "customer_" + id + ".jpg");
            if (dest.exists()) //noinspection ResultOfMethodCallIgnored
                dest.delete();
            if (pendingNewPhoto.renameTo(dest)) {
                dbHelper.setPhotoPath(id, dest.getAbsolutePath());
            }
        } catch (Exception ignored) { }
        pendingNewPhoto = null;
    }

    private void persistCustomer(String name, String father, String mobile, String location,
                                 String address, String odu, String idu, String stb, boolean leave) {
        long id = editingCustomerId;
        if (id == -1) {
            id = dbHelper.addCustomer(name, father, mobile, location, address, odu, idu, stb);
            if (id == -1) {
                if (leave) Toast.makeText(this, "Could not save customer", Toast.LENGTH_LONG).show();
                return;
            }
            editingCustomerId = id;
            String d0 = normalizedDate();
            dbHelper.setStartDate(id, d0.isEmpty() ? Reminder.today() : d0);
            attachPendingPhoto(id);
            if (leave) Toast.makeText(this, "Customer saved", Toast.LENGTH_SHORT).show();
        } else {
            int rows = dbHelper.updateCustomer(id, name, father, mobile, location, address, odu, idu, stb);
            if (rows == 0) {
                if (leave) Toast.makeText(this, "Customer could not be updated", Toast.LENGTH_LONG).show();
                return;
            }
            String d1 = normalizedDate();
            if (!d1.isEmpty()) dbHelper.setStartDate(id, d1);
            if (leave) Toast.makeText(this, "Customer saved", Toast.LENGTH_SHORT).show();
        }
        dbHelper.setLatLng(id, formLat, formLng);
        if (leave) leaveEditMode();
    }

    private void loadCustomers(ArrayList<CustomerItem> out) {
        out.clear();
        try (Cursor cursor = dbHelper.getAllCustomers()) {
            while (cursor.moveToNext()) {
                out.add(new CustomerItem(cursor.getLong(0), cursor.getString(1),
                        cursor.getString(2), cursor.getString(3), cursor.getString(4),
                        cursor.getString(5), cursor.getString(6), cursor.getString(7),
                        cursor.getString(8), cursor.getString(9), cursor.getString(10),
                        cursor.getString(11), cursor.getString(12),
                        cursor.getString(13), cursor.getString(14)));
            }
        }
    }

    // ---------- होम स्क्रीन: सर्च + फ़िल्टर + सारे कस्टमर ----------
    private TextView[] homeChipViews;
    private final String[] chipKeys = {"ALL", "ODU", "IDU", "STB", "DUE"};

    private void setupHomeList() {
        listFilter = "ALL";

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderHome();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        refreshList = () -> {
            loadCustomers(homeCustomers);
            renderHome();
        };
        refreshList.run();
    }

    // ---------- गाँव चुनो = उस गाँव के सारे कस्टमर ----------
    private int cardColorIdx = 0;
    private String villageFilter = "";
    private TextView villageBtn;

    private static String vKey(String v) {
        return v == null ? "" : v.trim().replaceAll("[,;.\\s]+$", "").toLowerCase(Locale.ROOT);
    }

    private void buildVillageButton() {
        villageBtn = new TextView(this);
        villageBtn.setTextSize(15);
        villageBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        villageBtn.setTextColor(Color.WHITE);
        villageBtn.setGravity(Gravity.CENTER);
        villageBtn.setPadding(dp(14), dp(11), dp(14), dp(11));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF7C3AED, 0xFF2563EB});
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), 0xB3FFFFFF);
        villageBtn.setBackground(g);
        villageBtn.setOnClickListener(v -> showVillagePicker());
        android.view.ViewGroup parent = (android.view.ViewGroup) homeRows.getParent();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(villageBtn, Math.max(0, parent.indexOfChild(homeRows) - 1), lp);
    }

    private ArrayList<String[]> villageRows() {
        java.util.LinkedHashMap<String, String[]> map = new java.util.LinkedHashMap<>();
        for (CustomerItem c : homeCustomers) {
            String k = vKey(c.location);
            if (k.isEmpty()) continue;
            String[] r = map.get(k);
            if (r == null) { r = new String[]{k, c.location.trim(), "0"}; map.put(k, r); }
            r[2] = String.valueOf(Integer.parseInt(r[2]) + 1);
        }
        ArrayList<String[]> rows = new ArrayList<>(map.values());
        Collections.sort(rows, (a, b) -> a[1].compareToIgnoreCase(b[1]));
        return rows;
    }

    private void refreshVillageButton() {
        if (villageBtn == null) return;
        ArrayList<String[]> rows = villageRows();
        String label = "📍 All Village (" + rows.size() + ")   ▾";
        if (!villageFilter.isEmpty()) {
            label = null;
            for (String[] r : rows) if (r[0].equals(villageFilter)) label = "📍 " + r[1] + " (" + r[2] + ")   ▾";
            if (label == null) { villageFilter = ""; label = "📍 All Village (" + rows.size() + ")   ▾"; }
        }
        villageBtn.setText(label);
    }

    /** उस गाँव के सारे कस्टमर का गाँव नए नाम से बदल दो (बाक़ी सब जानकारी जैसी की तैसी) */
    private void renameVillage(String key, String newName) {
        String nv = newName == null ? "" : newName.trim();
        if (nv.isEmpty()) {
            Toast.makeText(this, "गाँव का नाम खाली नहीं हो सकता", Toast.LENGTH_SHORT).show();
            return;
        }
        int updated = 0;
        for (CustomerItem c : new ArrayList<>(homeCustomers)) {
            if (!vKey(c.location).equals(key)) continue;
            dbHelper.updateCustomer(c.id, c.name, c.fatherName, c.mobile, nv, c.address,
                    c.oduSerial, c.iduSerial, c.stbSerial);
            dbHelper.setLatLng(c.id, c.lat, c.lng);          // लोकेशन वही रहे
            updated++;
        }
        if (key.equals(villageFilter)) villageFilter = vKey(nv);
        loadCustomers(homeCustomers);
        renderHome();
        Toast.makeText(this, updated + " कस्टमर का गाँव \"" + nv + "\" हो गया ✅", Toast.LENGTH_SHORT).show();
    }

    private void showVillagePicker() {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(VillageUi.panelBg(this, 0));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(16), dp(18), dp(10), dp(10));
        ArrayList<String[]> rows = villageRows();
        TextView title = new TextView(this);
        title.setText("Villages (" + rows.size() + ")");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(24);
        close.setPadding(dp(12), dp(2), dp(12), dp(2));
        close.setOnClickListener(v -> dlg.dismiss());
        head.addView(close);
        root.addView(head);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(6), dp(14), dp(16));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        final VillageMulti multi = new VillageMulti(this, new VillageMulti.Actions() {
            @Override public void onTap(String key, String name) {
                villageFilter = key;
                renderHome();
                dlg.dismiss();
            }

            @Override public void onDouble(String key, String name, int count, int colorIdx) {   // डबल टैप = नाम सुधारो
                dlg.dismiss();
                VillageUi.editName(JioActivity.this, name, count, colorIdx,
                        nv -> renameVillage(key, nv), JioActivity.this::showVillagePicker);
            }

            @Override public void onDelete(java.util.List<String> keys) {                       // स्वाइप / चुनकर डिलीट
                java.util.HashSet<String> ks = new java.util.HashSet<>(keys);
                int n = 0;
                for (CustomerItem c : new ArrayList<>(homeCustomers)) {
                    if (ks.contains(vKey(c.location)) && dbHelper.deleteCustomer(c.id) > 0) n++;
                }
                if (ks.contains(villageFilter)) villageFilter = "";
                loadCustomers(homeCustomers);
                renderHome();
                Toast.makeText(JioActivity.this, n + " कस्टमर डिलीट हो गए", Toast.LENGTH_SHORT).show();
                dlg.dismiss();
                showVillagePicker();
            }
        });
        multi.attachBar(root);

        LinearLayout allRow = VillageUi.card(this, 0, "All Village", String.valueOf(homeCustomers.size()));
        VillageUi.attach(allRow, this, () -> { villageFilter = ""; renderHome(); dlg.dismiss(); }, null, null);
        list.addView(allRow, VillageUi.cardLp(this));
        int idx = 0;
        for (final String[] r : rows) {
            idx++;
            LinearLayout row = VillageUi.card(this, idx, r[1], r[2]);
            list.addView(multi.row(row, r[0], r[1], Integer.parseInt(r[2]), idx), VillageUi.cardLp(this));
        }
        dlg.setContentView(root);
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF022C22));
            dlg.getWindow().setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    private void renderHome() {
        refreshVillageButton();
        renderCustomerCards(homeCustomers, etSearch.getText().toString(), homeRows, null);
    }

    private void showHome() {
        hideKeyboard(formScroll);
        formScroll.setVisibility(View.GONE);
        homeScroll.setVisibility(View.VISIBLE);
        if (refreshList != null) refreshList.run();
    }

    private void showForm(String title) {
        tvFormTitle.setText(title);
        homeScroll.setVisibility(View.GONE);
        formScroll.setVisibility(View.VISIBLE);
        formScroll.scrollTo(0, 0);
    }

    private void showCustomers() {
        showCustomers("ALL");
    }

    private void showCustomers(String initialFilter) {
        listFilter = initialFilter;
        if (homeChipViews != null) styleChips(homeChipViews, chipKeys);
        showHome();
    }

    // ---------- होम लिस्ट को नीचे खींचो (pull down) = स्कैनर ----------
    private float pdX, pdY;
    private boolean pdArmed = false, pdFired = false;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                pdX = ev.getRawX();
                pdY = ev.getRawY();
                pdFired = false;
                pdArmed = true;
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                if (pdArmed && !pdFired && formScroll != null && formScroll.getVisibility() == View.VISIBLE) {
                    float dy = ev.getRawY() - pdY, dx = ev.getRawX() - pdX;
                    if (!formScroll.canScrollVertically(-1) && dy > dp(110) && dy > Math.abs(dx) * 2f) {
                        pdFired = true;
                        saveAndLeave();
                        if (formScroll.getVisibility() != View.VISIBLE) startNewCustomer();
                    }
                } else if (pdArmed && !pdFired && homeScroll != null && homeScroll.getVisibility() == View.VISIBLE) {
                    float dy = ev.getRawY() - pdY, dx = ev.getRawX() - pdX;
                    if (!homeScroll.canScrollVertically(-1) && dy > dp(110) && dy > Math.abs(dx) * 2f) {
                        pdFired = true;
                        hideKeyboard(homeScroll);
                        scanForLookup();
                    }
                }
                break;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                pdArmed = false;
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void startNewCustomer() {
        clearForm();
        showForm("New Customer");
        etCustomerName.requestFocus();
    }

    private void showPhotoPreview(String path) {
        Bitmap thumb = loadSampled(path, dp(120), dp(160));
        if (thumb != null) {
            imgCustomerPhoto.setImageBitmap(thumb);
            tvPhotoHint.setVisibility(View.GONE);
        } else {
            imgCustomerPhoto.setImageDrawable(null);
            tvPhotoHint.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onBackPressed() {
        if (searchGestures != null && searchGestures.exitIfTyping()) return;
        if (formScroll != null && formScroll.getVisibility() == View.VISIBLE) {
            saveAndLeave();
        } else {
            super.onBackPressed();
        }
    }

    private void styleChips(TextView[] chips, String[] keys) {
        for (int i = 0; i < chips.length; i++) {
            boolean selected = keys[i].equals(listFilter);
            chips[i].setTextColor(selected ? Color.WHITE : 0xFFB9B1FF);
            chips[i].setBackground(selected
                    ? rounded(0xFF6658F5, 0, 12)
                    : rounded(0xFF242630, 0xFF414454, 12));
        }
    }

    private static String serialOf(CustomerItem customer, String type) {
        switch (type) {
            case "ODU": return customer.oduSerial.trim();
            case "IDU": return customer.iduSerial.trim();
            case "STB": return customer.stbSerial.trim();
            default: return "";
        }
    }

    private void renderCustomerCards(ArrayList<CustomerItem> customers, String query,
                                     LinearLayout rows, Dialog dialog) {
        rows.removeAllViews();
        openRow = null;
        String needle = query.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        ArrayList<CustomerItem> visible = new ArrayList<>(customers);
        if (listFilter.equals("DUE")) {
            visible.clear();
            for (CustomerItem c : customers) {
                if (Reminder.stageDue(c.startDate, c.reminded, c.stages) != null) visible.add(c);
            }
            Collections.sort(visible, (a, b) -> {
                java.util.Date da = Reminder.parseDate(a.startDate);
                java.util.Date db2 = Reminder.parseDate(b.startDate);
                if (da == null || db2 == null) return 0;
                return da.compareTo(db2);
            });
        } else if (!listFilter.equals("ALL")) {
            visible.clear();
            for (CustomerItem c : customers) {
                if (!serialOf(c, listFilter).isEmpty()) visible.add(c);
            }
            final String type = listFilter;
            Collections.sort(visible, (a, b) ->
                    serialOf(a, type).compareToIgnoreCase(serialOf(b, type)));
        }
        cardColorIdx = 0;
        for (CustomerItem customer : visible) {
            if (!villageFilter.isEmpty() && !vKey(customer.location).equals(villageFilter)) continue;
            String searchable = (customer.name + " " + customer.fatherName + " " + customer.mobile + " "
                    + customer.location + " " + customer.address + " "
                    + customer.oduSerial + " " + customer.iduSerial + " "
                    + customer.stbSerial).toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !searchable.contains(needle)) continue;
            rows.addView(makeCustomerCard(customer, dialog, () -> {
                customers.remove(customer);
                updateCustomerCount(customers.size());
                renderCustomerCards(customers, query, rows, dialog);
            }));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(!needle.isEmpty()
                    ? "No matching customers found."
                    : listFilter.equals("ALL")
                    ? "No customers saved yet.\nPull down on the list to add a new customer."
                    : listFilter.equals("DUE")
                    ? "4 महीने पूरे हुए कोई कस्टमर नहीं है\n(या सबको मैसेज भेजा जा चुका है)।"
                    : "No " + listFilter + " saved yet.\nScan a device and save the customer.");
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(0xFFB8B9C5);
            empty.setTextSize(15);
            empty.setPadding(dp(20), dp(40), dp(20), dp(40));
            rows.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        }
        updateCustomerCount(shown);
    }

    private View makeActionPillButton(String label, int count, int c1, int c2, int strokeColor, View.OnClickListener onClick) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{c1, c2});
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), strokeColor);
        pill.setBackground(bg);
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setOnClickListener(onClick);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(label);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(12);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setMaxLines(1);
        pill.addView(tvTitle);

        TextView tvCount = new TextView(this);
        tvCount.setText(String.valueOf(count));
        tvCount.setTextColor(0xFFFDE68A);
        tvCount.setTextSize(9);
        tvCount.setTypeface(null, android.graphics.Typeface.BOLD);
        tvCount.setGravity(Gravity.CENTER);
        tvCount.setMaxLines(1);
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(-2, -2);
        cntLp.topMargin = dp(1);
        pill.addView(tvCount, cntLp);

        return pill;
    }

    // ===== Screenshot वाला Card Design - GA / Jio Activity दोनों में यही लगेगा =====
    // Card: रंग-बिरंगा Gradient (VillageUi.PALETTE से), लेफ्ट Photo/A, बीच में Name -> Line -> Father -> Mobile -> Village -> Call/Message -> Pill, राइट में 1 Pill में 2 बटन (Call ऊपर Blue, WA नीचे Green)
    private View makeCustomerCard(CustomerItem customer, Dialog dialog, Runnable onDeleted) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(5), dp(5), dp(5), dp(5));
        card.setMinimumHeight(dp(110));
        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{VillageUi.PALETTE[cardColorIdx % VillageUi.PALETTE.length][0],
                          VillageUi.PALETTE[cardColorIdx % VillageUi.PALETTE.length][1]});
        cardColorIdx++;
        cardBg.setCornerRadius(dp(22));
        cardBg.setStroke(dp(2), 0xCCFFFFFF);
        card.setBackground(cardBg);

        // ---- LEFT: Photo / A ----
        int avatarSize = dp(72);
        FrameLayout avatarBox = new FrameLayout(this);
        {
            GradientDrawable avBg = new GradientDrawable();
            avBg.setColor(0xFF6658F5);
            avBg.setCornerRadius(dp(16));
            avBg.setStroke(dp(2), 0xFFFFFFFF); // सफेद किनारी - screenshot जैसा
            avatarBox.setBackground(avBg);
        }
        avatarBox.setClipToOutline(true);

        String name = customer.name == null ? "" : customer.name.trim();
        String badge = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        TextView initials = new TextView(this);
        initials.setText(badge);
        initials.setTextColor(Color.WHITE);
        initials.setTextSize(25);
        initials.setTypeface(null, android.graphics.Typeface.BOLD);
        initials.setGravity(Gravity.CENTER);
        avatarBox.addView(initials, new FrameLayout.LayoutParams(-1, -1));

        Bitmap thumb = loadSampled(customer.photoPath, avatarSize, dp(120));
        if (thumb != null) {
            ImageView photoView = new ImageView(this);
            photoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photoView.setImageBitmap(thumb);
            avatarBox.addView(photoView, new FrameLayout.LayoutParams(-1, -1));
        }
        avatarBox.setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
            loadCustomer(customer.id);
        });
        avatarBox.setOnLongClickListener(v -> {
            callNumber(customer.mobile, customer.id);
            return true;
        });
        avatarBox.setContentDescription("Open " + name);
        card.addView(avatarBox, new LinearLayout.LayoutParams(avatarSize, -1));

        // ---- MIDDLE: Details ----
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(0, dp(3), 0, dp(3));
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(0, -2, 1);
        detailsParams.leftMargin = dp(12);

        // 1. Name - बड़ा, Cream color, screenshot जैसा
        TextView customerName = new TextView(this);
        customerName.setText(name.isEmpty() ? "Unnamed customer" : name);
        customerName.setTextColor(0xFFFFE9C4);
        customerName.setTextSize(23);
        customerName.setTypeface(null, android.graphics.Typeface.BOLD);
        customerName.setMaxLines(1);
        customerName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(customerName);

        // 2. Golden Divider Line + Diamond - Name के नीचे वाली designing line
        details.addView(makeGoldenDividerLine());

        // Device line (जब ODU/IDU/STB filter हो, तब ही)
        if (!listFilter.equals("ALL") && !listFilter.equals("DUE")) {
            TextView deviceLine = new TextView(this);
            deviceLine.setText(listFilter + ": " + serialOf(customer, listFilter));
            deviceLine.setTextColor(0xFF4FD1AD);
            deviceLine.setTextSize(15);
            deviceLine.setTypeface(null, android.graphics.Typeface.BOLD);
            deviceLine.setMaxLines(1);
            LinearLayout.LayoutParams deviceParams = new LinearLayout.LayoutParams(-1, -2);
            deviceParams.topMargin = dp(3);
            details.addView(deviceLine, deviceParams);
        }

        // 3. Father - Golden, बड़ा
        TextView father = new TextView(this);
        String fName = customer.fatherName == null ? "" : customer.fatherName.trim();
        father.setText("Father: " + (fName.isEmpty() ? "—" : fName));
        father.setTextColor(0xFFFFD93B);
        father.setTextSize(15);
        father.setTypeface(null, android.graphics.Typeface.BOLD);
        father.setMaxLines(1);
        father.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams fatherParams = new LinearLayout.LayoutParams(-1, -2);
        fatherParams.topMargin = dp(3);
        details.addView(father, fatherParams);

        // 4. Mobile - हल्का Blue, बड़ा
        TextView mobile = new TextView(this);
        mobile.setText(customer.mobile == null || customer.mobile.trim().isEmpty()
                ? "Mobile not added" : customer.mobile);
        mobile.setTextColor(0xFF8ECDF0);
        mobile.setTextSize(20);
        mobile.setTypeface(null, android.graphics.Typeface.BOLD);
        mobile.setMaxLines(1);
        mobile.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mobileParams = new LinearLayout.LayoutParams(-2, -2);
        mobileParams.topMargin = dp(3);
        if (customer.mobile != null && !customer.mobile.trim().isEmpty()) {
            setupMultiTap(mobile, 2, taps -> {
                if (taps == 1) {
                    if (dialog != null) dialog.dismiss();
                    loadCustomer(customer.id);
                } else {
                    sendWhatsAppFromList(customer);
                }
            });
            mobile.setOnLongClickListener(v -> {
                callNumber(customer.mobile, customer.id);
                return true;
            });
        }
        details.addView(mobile, mobileParams);

        // 5. Village / Location - White
        TextView location = new TextView(this);
        location.setText(customer.location == null || customer.location.trim().isEmpty()
                ? "Location not added" : customer.location);
        location.setTextColor(0xFFFFFFFF);
        location.setTextSize(16);
        location.setTypeface(null, android.graphics.Typeface.BOLD);
        location.setMaxLines(1);
        location.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams locationParams = new LinearLayout.LayoutParams(-1, -2);
        locationParams.topMargin = dp(3);
        details.addView(location, locationParams);

        // 6. कॉल • मैसेज - Screenshot में "कॉल 0 • मैसेज 3" जैसा
        int callCnt = getCallCount(customer.id);
        int waCnt = getWaCount(customer);
        TextView counts = new TextView(this);
        counts.setText("कॉल " + callCnt + " • मैसेज " + waCnt);
        counts.setTextColor(0xFFFFFFFF);
        counts.setTextSize(13);
        counts.setTypeface(null, android.graphics.Typeface.BOLD);
        counts.setMaxLines(1);
        LinearLayout.LayoutParams countsParams = new LinearLayout.LayoutParams(-1, -2);
        countsParams.topMargin = dp(3);
        details.addView(counts, countsParams);

        // 7. सबसे नीचे Pill - "3 महीना पूरा" / "पहला महीना चल रहा है" जैसा
        String monthLine = Reminder.statusText(customer.startDate, customer.reminded, customer.stages);
        if (!monthLine.isEmpty()) {
            TextView monthView = new TextView(this);
            monthView.setText(monthLine);
            boolean dueNow = Reminder.stageDue(customer.startDate, customer.reminded, customer.stages) != null;
            monthView.setTextColor(dueNow ? 0xFFFDE68A : 0xFFA7F3D0);
            monthView.setBackground(rounded(0x66000000, 0, 12));
            monthView.setPadding(dp(12), dp(5), dp(12), dp(5));
            monthView.setTextSize(11);
            monthView.setMaxLines(1);
            monthView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            monthView.setTypeface(null, android.graphics.Typeface.BOLD);
            monthView.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams monthParams = new LinearLayout.LayoutParams(-1, -2);
            monthParams.topMargin = dp(6);
            details.addView(monthView, monthParams);
        }
        card.addView(details, detailsParams);

        // ---- RIGHT: 1 Pill में 2 बटन - ऊपर Call Blue, नीचे WA Green ----
        // Golden Line से नीचे शुरू होगा, इसलिए Top Margin दिया है - Name कभी बटन के नीचे नहीं दबेगा
        if (customer.mobile != null && !customer.mobile.trim().isEmpty()) {
            LinearLayout actionStack = new LinearLayout(this);
            actionStack.setOrientation(LinearLayout.VERTICAL);
            // बाहर की पतली सफेद किनारी + गोल कोने
            GradientDrawable stackBg = new GradientDrawable();
            stackBg.setColor(Color.TRANSPARENT);
            stackBg.setCornerRadius(dp(16));
            stackBg.setStroke(dp(1), 0xFFFFFFFF);
            actionStack.setBackground(stackBg);
            actionStack.setClipToOutline(true);

            // ऊपर - Call Blue (सफेद फ़ोन आइकन के साथ)
            FrameLayout callBox = new FrameLayout(this);
            GradientDrawable callBg = new GradientDrawable();
            callBg.setColor(0xFF1E6FB8);
            float r = dp(16);
            callBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); // ऊपर गोल, नीचे चौरस
            callBox.setBackground(callBg);
            ImageView callIcon = new ImageView(this);
            callIcon.setImageResource(android.R.drawable.sym_action_call);
            callIcon.setColorFilter(Color.WHITE);
            callBox.addView(callIcon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            callBox.setClickable(true);
            callBox.setFocusable(true);
            callBox.setOnClickListener(v -> callNumber(customer.mobile, customer.id));
            callBox.setContentDescription("Call " + customer.name);
            actionStack.addView(callBox, new LinearLayout.LayoutParams(-1, dp(42)));

            // बीच में पतली Golden Line
            View midLine = new View(this);
            midLine.setBackgroundColor(0xFFD4AF37);
            actionStack.addView(midLine, new LinearLayout.LayoutParams(-1, dp(1)));

            // नीचे - WA Green
            FrameLayout waBox = new FrameLayout(this);
            GradientDrawable waBg = new GradientDrawable();
            waBg.setColor(0xFF22C55E);
            waBg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r}); // ऊपर चौरस, नीचे गोल
            waBox.setBackground(waBg);
            TextView waText = new TextView(this);
            waText.setText("WA");
            waText.setTextColor(Color.WHITE);
            waText.setTextSize(18);
            waText.setTypeface(null, android.graphics.Typeface.BOLD);
            waText.setGravity(Gravity.CENTER);
            waBox.addView(waText, new FrameLayout.LayoutParams(-1, -1));
            waBox.setClickable(true);
            waBox.setFocusable(true);
            waBox.setOnClickListener(v -> sendWhatsAppFromList(customer));
            waBox.setContentDescription("WhatsApp " + customer.name);
            actionStack.addView(waBox, new LinearLayout.LayoutParams(-1, 0, 1f));

            LinearLayout.LayoutParams stackLp = new LinearLayout.LayoutParams(dp(68), -1);
            stackLp.leftMargin = dp(8);
            stackLp.topMargin = dp(28); // Golden Line से नीचे - Line बटन के टॉप से हल्की ऊपर रहेगी
            stackLp.bottomMargin = dp(2);
            card.addView(actionStack, stackLp);
        }

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(10);
        card.setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
            loadCustomer(customer.id);
        });
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription("Edit " + customer.name);
        card.setElevation(dp(2));
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        SwipeRow row = new SwipeRow(card, () -> confirmDelete(customer, onDeleted));
        wrapper.addView(row, cardParams);
        return wrapper;
    }

    // Name के नीचे वाली Golden Line + बीच में Diamond
    private View makeGoldenDividerLine() {
        LinearLayout lineRow = new LinearLayout(this);
        lineRow.setOrientation(LinearLayout.HORIZONTAL);
        lineRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, dp(12));
        rowLp.topMargin = dp(4);
        rowLp.bottomMargin = dp(2);
        lineRow.setLayoutParams(rowLp);

        View left = new View(this);
        left.setBackgroundColor(0xFFD4AF37);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, dp(2), 1f);
        lineRow.addView(left, leftLp);

        View diamond = new View(this);
        diamond.setBackgroundColor(0xFFD4AF37);
        diamond.setRotation(45);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dLp.leftMargin = dp(6);
        dLp.rightMargin = dp(6);
        lineRow.addView(diamond, dLp);

        View right = new View(this);
        right.setBackgroundColor(0xFFD4AF37);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, dp(2), 1f);
        lineRow.addView(right, rightLp);
        return lineRow;
    }

    private GradientDrawable rounded(int color, int strokeColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static class CustomerItem {
        final long id;
        final String name;
        final String mobile;
        final String location;
        final String address;
        final String oduSerial;
        final String iduSerial;
        final String stbSerial;
        final String fatherName;
        final String startDate;
        final String reminded;
        final String photoPath;
        final String stages;
        final String lat;
        final String lng;

        CustomerItem(long id, String name, String mobile, String location, String address,
                     String oduSerial, String iduSerial, String stbSerial, String fatherName,
                     String startDate, String reminded, String photoPath, String stages,
                     String lat, String lng) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.mobile = mobile == null ? "" : mobile;
            this.location = location == null ? "" : location;
            this.address = address == null ? "" : address;
            this.oduSerial = oduSerial == null ? "" : oduSerial;
            this.iduSerial = iduSerial == null ? "" : iduSerial;
            this.stbSerial = stbSerial == null ? "" : stbSerial;
            this.fatherName = fatherName == null ? "" : fatherName;
            this.startDate = startDate == null ? "" : startDate;
            this.reminded = reminded == null ? "" : reminded;
            this.photoPath = photoPath == null ? "" : photoPath;
            this.stages = stages == null ? "" : stages;
            this.lat = lat == null ? "" : lat;
            this.lng = lng == null ? "" : lng;
        }
    }

    private void updateCustomerCount(int count) {
        if (customerCountView != null) {
            String unit = listFilter.equals("ALL") || listFilter.equals("DUE") ? "customer" : listFilter + " serial";
            String label = listFilter.equals("ALL") ? "" : listFilter.equals("DUE") ? "  •  ⏰ Messages (tap = all)" : "  •  " + listFilter + " list (tap = all)";
            customerCountView.setText(count + " " + unit + (count == 1 ? "" : "s") + label);
        }
        if (tvSendAll != null) {
            int n = 0;
            for (CustomerItem c : homeCustomers) {
                if (Reminder.stageDue(c.startDate, c.reminded, c.stages) != null && Reminder.waNumber(c.mobile) != null) n++;
            }
            tvSendAll.setText("📨 Send all (" + n + ")");
        }
    }

    // ================= ऑटो-सेंड: 4 महीने वाले सब कस्टमर को एक-एक करके =================
    private final Handler waHandler = new Handler(Looper.getMainLooper());
    private ArrayList<CustomerItem> waQueue = new ArrayList<>();
    private ArrayList<String> waStageList = new ArrayList<>();
    private int waIndex = 0;
    private boolean waActive = false;
    private boolean waOpened = false;
    private long waEndMs = 0;
    private int waGapSec = 10;
    private AlertDialog waDialog;

    private TextView waLabel(String s) {
        TextView t = new TextView(this);
        t.setTextSize(13);
        t.setText(s);
        t.setPadding(0, 18, 0, 0);
        return t;
    }

    private static String waFmt(long s) {
        long h = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sc) : String.format(Locale.US, "%d:%02d", m, sc);
    }

    private static final String[] MSG_STAGES = {"1", "2", "3", "4"};

    private void showMessageList() {
        editMessage();
    }

    private void editMessage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        TextView hint = new TextView(this);
        hint.setTextSize(12);
        hint.setText("Back दबाते ही मैसेज अपने-आप सेव हो जाता है। मैसेज-एजेंट हर कस्टमर के लिए यही मैसेज बनाता है और नीचे वाली जगहें अपने-आप भर देता है:\n"
                + "{name} नाम  •  {mobile} मोबाइल  •  {village} जगह  •  {father} पिता का नाम  •  {start} शुरू की तारीख़\n"
                + "{today} आज की तारीख़ और वार  •  {month} पहला/दूसरा/तीसरा/चौथा महीना\n"
                + "{status} महीना कब पूरा होगा/हो चुका  •  {recharge} (चौथे महीने में रिचार्ज की सूचना)");
        box.addView(hint);
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(9);
        et.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        final String original = Reminder.template(this);
        et.setText(original);
        box.addView(et);
        TextView preview = new TextView(this);
        preview.setText("👁 नमूना देखें");
        preview.setTextSize(15);
        preview.setPadding(0, 24, 0, 12);
        preview.setOnClickListener(v -> showMessageSample(et.getText().toString()));
        box.addView(preview);
        box.addView(new OfferPhotoRow(this));

        TextView fl = new TextView(this);
        fl.setText("लिस्ट में दिखाएँ:");
        fl.setTextSize(13);
        fl.setPadding(0, dp(8), 0, dp(6));
        box.addView(fl);
        final String[] keys = {"ALL", "ODU", "IDU", "STB", "DUE"};
        final String[] labels = {"ALL", "ODU LIST", "IDU LIST", "STB LIST", "⏰ MESSAGES"};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        final AlertDialog[] dlgRef = new AlertDialog[1];
        final boolean[] skipSave = {false};
        final Runnable[] after = {null};
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            TextView chip = new TextView(this);
            chip.setText(labels[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setTextSize(12);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            boolean sel = key.equals(listFilter);
            chip.setTextColor(sel ? Color.WHITE : 0xFFB9B1FF);
            chip.setBackground(sel ? rounded(0xFF6658F5, 0, 12) : rounded(0xFF242630, 0xFF414454, 12));
            chip.setPadding(dp(12), 0, dp(12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
            if (i > 0) lp.leftMargin = dp(6);
            chips.addView(chip, lp);
            chip.setOnClickListener(v -> {
                after[0] = () -> { listFilter = key; renderHome(); };
                dlgRef[0].dismiss();
            });
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        box.addView(hs);

        TextView auto = new TextView(this);
        auto.setText("⏰ ऑटो-सेंड (अभी भेजें, रोज़ का समय, अंतर)");
        auto.setTextSize(15);
        auto.setTextColor(0xFF8B7FFF);
        auto.setPadding(0, dp(18), 0, dp(10));
        auto.setOnClickListener(v -> {
            after[0] = this::showAutoMenu;
            dlgRef[0].dismiss();
        });
        box.addView(auto);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("✏ Message")
                .setView(sv)
                .create();
        dlgRef[0] = dlg;
        dlg.setOnDismissListener(d -> {
            if (!skipSave[0]) {
                String t = et.getText().toString().trim();
                if (!t.isEmpty() && !t.equals(original.trim())) {
                    Reminder.saveTemplate(this, t);
                    Toast.makeText(this, "मैसेज सेव हो गया ✅", Toast.LENGTH_SHORT).show();
                }
            }
            if (after[0] != null) after[0].run();
        });
        dlg.show();
    }

    private void showMessageSample(String template) {
        String stage = "1", name = "राजेश कुमार", mobile = "98765 43210", village = "मूनक", father = "", start;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.MONTH, -1);
        c.add(java.util.Calendar.DAY_OF_YEAR, 3);
        start = Reminder.format(c.getTime());
        for (CustomerItem it : homeCustomers) {
            if (Reminder.parseDate(it.startDate) == null) continue;
            String s = Reminder.stageDue(it.startDate, it.reminded, it.stages);
            if (s != null) {
                stage = s; name = it.name; mobile = it.mobile; village = it.location;
                father = it.fatherName; start = it.startDate;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("नमूना")
                .setMessage(Reminder.fill(template, stage, name, mobile, village, father, start))
                .setPositiveButton("ठीक है", null)
                .show();
    }

    private void showAutoMenu() {
        boolean on = AutoSendScheduler.isEnabled(this);
        String time = String.format(Locale.US, "%d:%02d", AutoSendScheduler.hour(this), AutoSendScheduler.minute(this));
        String[] items = {
                "📨 अभी सभी को भेजें",
                on ? "⏰ रोज़ " + time + " का ऑटो-सेंड: चालू (बंद करें)" : "⏰ रोज़ " + time + " का ऑटो-सेंड: बंद (चालू करें)",
                "🕗 समय बदलें (" + time + ")",
                "⚙ अंतर और अवधि (" + AutoSendScheduler.gapSeconds(this) + " सेकंड, "
                        + AutoSendScheduler.limitMinutes(this) + " मिनट)",
                "🔔 टेस्ट: 1 मिनट बाद अलार्म"};
        new AlertDialog.Builder(this)
                .setTitle("ऑटो-सेंड")
                .setItems(items, (d, w) -> {
                    if (w == 0) startAutoSend(false, false);
                    else if (w == 1) toggleAutoSchedule();
                    else if (w == 2) pickAutoTime();
                    else if (w == 3) showAutoSettings();
                    else testAutoAlarm();
                })
                .setNegativeButton("बंद करें", null)
                .show();
    }

    private void toggleAutoSchedule() {
        final boolean on = !AutoSendScheduler.isEnabled(this);
        AutoSendScheduler.prefs(this).edit().putBoolean("enabled", on).apply();
        AutoSendScheduler.schedule(this);
        if (!on) {
            Toast.makeText(this, "रोज़ का ऑटो-सेंड बंद", Toast.LENGTH_SHORT).show();
            return;
        }
        String time = String.format(Locale.US, "%d:%02d", AutoSendScheduler.hour(this), AutoSendScheduler.minute(this));
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("रोज़ " + time + " का ऑटो-सेंड चालू")
                .setMessage("तय समय पर अलार्म बजेगा और ऐप खुलकर पूछेगा \"मैसेज भेजें?\"। "
                        + "\"हाँ\" दबाते ही मैसेज अपने-आप भेजना शुरू हो जाएगा, \"नहीं\" दबाने पर कुछ नहीं जाएगा "
                        + "(नोटिफ़िकेशन में भी हाँ / नहीं के बटन होंगे)।\n\n"
                        + "ज़रूरी बातें:\n"
                        + "• फ़ोन में PIN / पैटर्न लॉक हो तो WhatsApp खुलते समय अनलॉक माँगेगा। बेहतर है कि उस समय फ़ोन अनलॉक या बिना लॉक का हो।\n"
                        + "• ऐक्सेसिबिलिटी में \"Jio AirFiber\" चालू रहे और नोटिफ़िकेशन की अनुमति दी हो।\n"
                        + "• फ़ोन बंद न हो और बैटरी सेवर ऐप को न रोके।");
        if (Build.VERSION.SDK_INT >= 34) {
            b.setNeutralButton("फ़ुल-स्क्रीन अनुमति", (d, w) -> {
                try {
                    startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT",
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    Toast.makeText(this, "सेटिंग नहीं खुल पाई", Toast.LENGTH_SHORT).show();
                }
            });
        }
        b.setPositiveButton("ठीक है", null).show();
        if (!WhatsAppSendService.isEnabled(this)) showAccessibilityOffDialog();
    }

    private void pickAutoTime() {
        new android.app.TimePickerDialog(this, (view, h, m) -> {
            AutoSendScheduler.prefs(this).edit().putInt("hour", h).putInt("minute", m).putBoolean("enabled", true).apply();
            AutoSendScheduler.schedule(this);
            java.util.Calendar now = java.util.Calendar.getInstance();
            java.util.Calendar at = java.util.Calendar.getInstance();
            at.set(java.util.Calendar.HOUR_OF_DAY, h);
            at.set(java.util.Calendar.MINUTE, m);
            at.set(java.util.Calendar.SECOND, 0);
            boolean today = at.after(now);
            Toast.makeText(this, "रोज़ का ऑटो-सेंड चालू। अगला अलार्म: " + (today ? "आज " : "कल ")
                    + String.format(Locale.US, "%d:%02d", h, m), Toast.LENGTH_LONG).show();
        }, AutoSendScheduler.hour(this), AutoSendScheduler.minute(this), true).show();
    }

    private void testAutoAlarm() {
        if (!androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            new AlertDialog.Builder(this)
                    .setTitle("नोटिफ़िकेशन बंद हैं")
                    .setMessage("इस ऐप के नोटिफ़िकेशन बंद हैं, इसलिए अलार्म की सूचना नहीं दिखेगी। उन्हें चालू करें।")
                    .setPositiveButton("सेटिंग खोलें", (d, w) -> {
                        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                        startActivity(i);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        AutoSendScheduler.testIn(this, 60);
        Toast.makeText(this, "1 मिनट बाद अलार्म की सूचना आएगी। ऐप बंद करके और स्क्रीन बंद करके देखिए।", Toast.LENGTH_LONG).show();
    }

    private void showAutoSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(50, 20, 50, 0);
        final EditText gap = new EditText(this), mins = new EditText(this);
        gap.setInputType(InputType.TYPE_CLASS_NUMBER);
        mins.setInputType(InputType.TYPE_CLASS_NUMBER);
        gap.setText(String.valueOf(AutoSendScheduler.gapSeconds(this)));
        mins.setText(String.valueOf(AutoSendScheduler.limitMinutes(this)));
        box.addView(waLabel("दो मैसेज के बीच कितने सेकंड (10 - 600):"));
        box.addView(gap);
        box.addView(waLabel("कितने मिनट तक भेजना है (0 = जब तक सब पूरे न हों):"));
        box.addView(mins);
        new AlertDialog.Builder(this)
                .setTitle("अंतर और अवधि")
                .setView(box)
                .setPositiveButton("सेव", (d, w) -> {
                    int g = 10, m = 30;
                    try { g = Integer.parseInt(gap.getText().toString().trim()); } catch (Exception ignored) { }
                    try { m = Integer.parseInt(mins.getText().toString().trim()); } catch (Exception ignored) { }
                    g = Math.max(10, Math.min(600, g));
                    m = Math.max(0, Math.min(600, m));
                    AutoSendScheduler.prefs(this).edit().putInt("gap", g).putInt("minutes", m).apply();
                    Toast.makeText(this, "सेव: " + g + " सेकंड, " + m + " मिनट", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startAutoSend(final boolean fromAlarm, final boolean autoYes) {
        if (waActive) {
            Toast.makeText(this, "ऑटो-सेंड पहले से चल रहा है", Toast.LENGTH_SHORT).show();
            return;
        }
        loadCustomers(homeCustomers);
        final ArrayList<CustomerItem> q = new ArrayList<>();
        final ArrayList<String> st = new ArrayList<>();
        final java.util.LinkedHashMap<String, Integer> perStage = new java.util.LinkedHashMap<>();
        for (String s : MSG_STAGES) perStage.put(s, 0);
        for (CustomerItem c : homeCustomers) {
            String s = Reminder.stageDue(c.startDate, c.reminded, c.stages);
            if (s != null && Reminder.waNumber(c.mobile) != null) {
                q.add(c);
                st.add(s);
                perStage.put(s, perStage.get(s) + 1);
            }
        }
        StringBuilder split = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : perStage.entrySet()) {
            if (e.getValue() > 0) split.append("• ").append(Reminder.stageShort(e.getKey())).append(": ").append(e.getValue()).append("\n");
        }
        if (q.isEmpty()) {
            if (!fromAlarm) Toast.makeText(this, "भेजने के लिए कोई कस्टमर बाक़ी नहीं है", Toast.LENGTH_LONG).show();
            return;
        }
        if (!WhatsAppSendService.isEnabled(this)) {
            showAccessibilityOffDialog();
            return;
        }
        final int gap = AutoSendScheduler.gapSeconds(this);
        final int mins = AutoSendScheduler.limitMinutes(this);
        if (fromAlarm && autoYes) {
            beginQueue(q, st, gap, mins, 0);
            return;
        }
        if (fromAlarm) {
            new AlertDialog.Builder(this)
                    .setTitle("मैसेज भेजें?")
                    .setMessage(q.size() + " कस्टमर को आज मैसेज जाना है:\n\n" + split)
                    .setCancelable(false)
                    .setPositiveButton("हाँ, भेजें", (d, w) -> beginQueue(q, st, gap, mins, 0))
                    .setNegativeButton("नहीं", null)
                    .show();
            return;
        }
        showSendConfirmCard(q.size(), perStage, gap, mins, () -> beginQueue(q, st, gap, mins, 0));
    }

    private void showSendConfirmCard(int count, java.util.LinkedHashMap<String, Integer> perStage,
                                     int gap, int mins, final Runnable onStart) {
        LinearLayout[] sh = FancyUi.shell(this, true, 0xFF181A30, 28);
        LinearLayout body = sh[1];
        final Dialog[] ref = new Dialog[1];

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(FancyUi.iconRing(this, "💬", 62, false));
        TextView title = FancyUi.text(this, count + " कस्टमर को मैसेज भेजें?", 21, Color.WHITE, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(14);
        tl.rightMargin = dp(8);
        head.addView(title, tl);
        TextView gear = FancyUi.circleButton(this, "⚙", 46);
        gear.setOnClickListener(v -> { if (ref[0] != null) ref[0].dismiss(); showAutoSettings(); });
        head.addView(gear);
        body.addView(head);

        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (java.util.Map.Entry<String, Integer> e : perStage.entrySet()) {
            if (e.getValue() <= 0) continue;
            TextView c = FancyUi.chip(this, "● " + Reminder.stageShort(e.getKey()) + ": " + e.getValue(),
                    FancyUi.CYAN_AMBER, 0xFF101117, 15);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            cl.rightMargin = dp(8);
            chips.addView(c, cl);
        }
        hs.addView(chips);
        body.addView(hs, FancyUi.lp(this, 14));

        body.addView(FancyUi.banner(this, "⏱", "हर मैसेज के बीच " + gap + " सेकंड, ज़्यादा से ज़्यादा "
                + (mins == 0 ? "जब तक सब पूरे हों" : mins + " मिनट") + " (बदलने के लिए ⚙ अंतर और अवधि)।",
                0x33B45309, 0xAAD97706), FancyUi.lp(this, 14));
        body.addView(FancyUi.banner(this, "📱", "चलते समय स्क्रीन चालू रखें और फ़ोन न छुएँ।",
                0x336D5BD0, 0xAA6D5BD0), FancyUi.lp(this, 10));
        body.addView(FancyUi.banner(this, "ℹ️", "जिसका नंबर WhatsApp पर नहीं होगा, उसे छोड़ दिया जाएगा।",
                0x333B82F6, 0xAA3B82F6), FancyUi.lp(this, 10));
        body.addView(FancyUi.banner(this, "⚠️", "ध्यान: WhatsApp ऑटोमैटिक बल्क मैसेज पसंद नहीं करता, नंबर पर रोक लग सकती है।",
                0x44B45309, 0xFFF59E0B), FancyUi.lp(this, 10));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = FancyUi.button(this, "⊗  CANCEL", 0xFF2A2F4D, 0xFF1F2340, 0xFFEF4444);
        cancel.setTextColor(0xFFFF6B7A);
        TextView start = FancyUi.button(this, "▷  शुरू करें", 0xFF22C55E, 0xFF16A34A, 0x66FFFFFF);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, -2, 1f);
        b2.leftMargin = dp(12);
        btns.addView(cancel, b1);
        btns.addView(start, b2);
        body.addView(btns, FancyUi.lp(this, 20));

        ref[0] = FancyUi.show(this, sh[0], true);
        cancel.setOnClickListener(v -> ref[0].dismiss());
        start.setOnClickListener(v -> { ref[0].dismiss(); onStart.run(); });
    }

    private void showDuplicateCard(String duplicates, final Runnable onSave, final Runnable onSkip) {
        LinearLayout[] sh = FancyUi.shell(this, true, 0xFF181A30, 28);
        LinearLayout body = sh[1];
        final Dialog[] ref = new Dialog[1];

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView shield = new TextView(this);
        shield.setText("🛡️");
        shield.setTextSize(30);
        head.addView(shield);
        TextView title = FancyUi.text(this, "Duplicate found", 26, Color.WHITE, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(12);
        head.addView(title, tl);
        head.addView(FancyUi.circleButton(this, "!", 46));
        body.addView(head);

        for (String line : duplicates.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView ic = new TextView(this);
            ic.setText("⚠️");
            ic.setTextSize(20);
            row.addView(ic, new LinearLayout.LayoutParams(dp(34), -2));
            TextView tv = FancyUi.text(this, t, 17, Color.WHITE, false);
            row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
            body.addView(row, FancyUi.lp(this, 12));
        }

        LinearLayout q = new LinearLayout(this);
        q.setOrientation(LinearLayout.HORIZONTAL);
        q.setGravity(Gravity.CENTER_VERTICAL);
        TextView qi = FancyUi.text(this, "❓", 18, Color.WHITE, false);
        q.addView(qi);
        TextView qt = FancyUi.text(this, "फिर भी सेव करें?", 22, 0xFFFBBF24, true);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, -2);
        ql.leftMargin = dp(10);
        q.addView(qt, ql);
        body.addView(q, FancyUi.lp(this, 22));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView back = FancyUi.button(this, "↩ वापस जाएँ", 0xFF0EA5E9, 0xFF1D4ED8, 0x88FFFFFF);
        TextView skip = FancyUi.button(this, "✕ छोड़ दें", 0xFFF59E0B, 0xFFC2410C, 0x88FFFFFF);
        TextView yes = FancyUi.button(this, "✔ हाँ, सेव करें", 0xFF22C55E, 0xFF15803D, 0x88FFFFFF);
        back.setTextSize(13.5f); skip.setTextSize(13.5f); yes.setTextSize(13.5f);
        for (TextView b : new TextView[]{back, skip, yes}) b.setPadding(dp(4), dp(13), dp(4), dp(13));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(0, -2, 1.1f);
        l2.leftMargin = dp(8);
        l3.leftMargin = dp(8);
        btns.addView(back, l1);
        btns.addView(skip, l2);
        btns.addView(yes, l3);
        body.addView(btns, FancyUi.lp(this, 18));

        ref[0] = FancyUi.show(this, sh[0], true);
        back.setOnClickListener(v -> ref[0].dismiss());
        skip.setOnClickListener(v -> { ref[0].dismiss(); onSkip.run(); });
        yes.setOnClickListener(v -> { ref[0].dismiss(); onSave.run(); });
    }

    private void beginQueue(ArrayList<CustomerItem> q, ArrayList<String> st, int gap, int mins, int preDelaySec) {
        waQueue = q;
        waStageList = st;
        waIndex = 0;
        waActive = true;
        waOpened = false;
        waGapSec = gap;
        long now = System.currentTimeMillis();
        waEndMs = mins > 0 ? now + preDelaySec * 1000L + mins * 60000L : 0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (preDelaySec > 0) {
            waCountdownTo("ऑटो-सेंड शुरू होने वाला है", q.size() + " कस्टमर", now + preDelaySec * 1000L, this::waOpenNext);
        } else {
            waOpenNext();
        }
    }

    private boolean waOpenWhatsApp(CustomerItem c, String stage) {
        String num = Reminder.waNumber(c.mobile);
        if (num == null) return false;
        String msg = Reminder.message(this, stage, c.name, c.mobile, c.location, c.fatherName, c.startDate);
        Uri u = Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(msg));
        if (OfferPhoto.has(this)) {              // पहले फ़ोटो, उसके नीचे मैसेज: एक ही WhatsApp मैसेज में
            WhatsAppSendService.armCaption(c.id, stage, num);
            if (WhatsAppSendService.launchPhoto(this, num, msg)) {
                incrementWaCount(c.id);
                return true;
            }
            WhatsAppSendService.disarm();
        }
        WhatsAppSendService.arm(c.id, stage, num);
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, u);
                i.setPackage(pkg);
                startActivity(i);
                incrementWaCount(c.id);
                return true;
            } catch (Exception ignored) { }
        }
        WhatsAppSendService.disarm();
        return false;
    }

    private void waOpenNext() {
        if (!waActive) return;
        if (waIndex >= waQueue.size()) {
            waFinish("सभी मैसेज पूरे ✅");
            return;
        }
        CustomerItem c = waQueue.get(waIndex++);
        waOpened = true;
        if (!waOpenWhatsApp(c, waStageList.get(waIndex - 1))) {
            waOpened = false;
            waFinish("WhatsApp नहीं खुला — भेजना रोक दिया");
        }
    }

    private void waAfterSend() {
        CustomerItem c = waQueue.get(waIndex - 1);
        int r = WhatsAppSendService.result;
        if (r == 3) {
            Toast.makeText(this, c.name + ": नंबर WhatsApp पर नहीं है, छोड़ दिया", Toast.LENGTH_SHORT).show();
        } else if (r != 1) {
            Toast.makeText(this, c.name + ": भेजें बटन नहीं मिला, छोड़ दिया", Toast.LENGTH_SHORT).show();
        }
        if (refreshList != null) refreshList.run();
        waNextCountdown();
    }

    private void waNextCountdown() {
        if (waIndex >= waQueue.size()) {
            waFinish("सभी मैसेज पूरे ✅");
            return;
        }
        long now = System.currentTimeMillis();
        long gap = waGapSec * 1000L;
        if (waEndMs > 0 && now + gap > waEndMs) {
            int rest = waQueue.size() - waIndex;
            waFinish("समय पूरा। " + rest + " कस्टमर बाक़ी हैं, अगली बार वहीं से शुरू होंगे");
            return;
        }
        waCountdownTo("पूरे " + waIndex + " / " + waQueue.size(), "अगला: " + waQueue.get(waIndex).name,
                now + gap, this::waOpenNext);
    }

    private void waCountdownTo(String title, final String what, final long targetMs, final Runnable then) {
        if (waDialog != null && waDialog.isShowing()) waDialog.dismiss();
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(" ")
                .setCancelable(false)
                .setNegativeButton("रोकें", (x, w) -> waFinish("ऑटो-सेंड रोक दिया गया"))
                .create();
        waDialog = d;
        d.show();
        waHandler.post(new Runnable() {
            @Override public void run() {
                long left = targetMs - System.currentTimeMillis();
                if (left <= 0) {
                    d.dismiss();
                    then.run();
                    return;
                }
                d.setMessage(what + "\n" + waFmt((left + 999) / 1000) + " में\nस्क्रीन चालू रखें।");
                waHandler.postDelayed(this, 1000);
            }
        });
    }

    private void waFinish(String msg) {
        waActive = false;
        waOpened = false;
        waEndMs = 0;
        waHandler.removeCallbacksAndMessages(null);
        if (waDialog != null && waDialog.isShowing()) waDialog.dismiss();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WhatsAppSendService.disarm();
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        if (refreshList != null) refreshList.run();
    }

    private void confirmDelete(CustomerItem customer, Runnable onDeleted) {
        String label = customer.name.isEmpty() ? "this customer" : customer.name;
        new AlertDialog.Builder(this)
                .setTitle("Delete customer?")
                .setMessage("\"" + label + "\" will be permanently deleted. "
                        + "This cannot be undone.")
                .setPositiveButton("Delete", (d, w) -> {
                    if (dbHelper.deleteCustomer(customer.id) > 0) {
                        actionCountPrefs().edit()
                                .remove("call_" + customer.id)
                                .remove("wa_" + customer.id).apply();
                        if (editingCustomerId == customer.id) {
                            leaveEditMode();
                        }
                        Toast.makeText(this, "Customer deleted", Toast.LENGTH_SHORT).show();
                        onDeleted.run();
                    } else {
                        Toast.makeText(this, "Could not delete customer",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadCustomer(long id) {
        try (Cursor cursor = dbHelper.getCustomer(id)) {
            if (cursor == null || !cursor.moveToFirst()) {
                Toast.makeText(this, "Customer not found", Toast.LENGTH_SHORT).show();
                return;
            }
            editingCustomerId = id;
            etCustomerName.setText(cursor.getString(1));
            etFatherName.setText(cursor.getString(8));
            etMobileNumber.setText(cursor.getString(2));
            etLocation.setText(cursor.getString(3));
            etAddress.setText(cursor.getString(4));
            etOduSerial.setText(cursor.getString(5));
            etIduSerial.setText(cursor.getString(6));
            etStbSerial.setText(cursor.getString(7));
            etStartDate.setText(cursor.getString(9));
            pendingNewPhoto = null;
            showPhotoPreview(cursor.getString(11));
            formLat = cursor.getString(13) == null ? "" : cursor.getString(13);
            formLng = cursor.getString(14) == null ? "" : cursor.getString(14);
        }
        updateMapIcon();
        refreshDeviceRows();

        showForm("Edit Customer");
        etCustomerName.requestFocus();
    }

    private void clearForm() {
        editingCustomerId = -1;
        pendingNewPhoto = null;
        etCustomerName.setText("");
        etFatherName.setText("");
        etMobileNumber.setText("");
        etLocation.setText("");
        etAddress.setText("");
        etOduSerial.setText("");
        etIduSerial.setText("");
        etStbSerial.setText("");
        etStartDate.setText(Reminder.today());
        etStartDate.setError(null);
        etCustomerName.setError(null);
        formLat = "";
        formLng = "";
        updateMapIcon();
        refreshDeviceRows();
        showPhotoPreview(null);
    }

    private void leaveEditMode() {
        clearForm();
        if (editOnlyMode) {
            editOnlyMode = false;
            finish();
            return;
        }
        showHome();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PHOTO_CAPTURE) {
            if (resultCode == RESULT_OK && pendingPhotoCaptureFile != null && pendingPhotoCaptureFile.exists()) {
                savePhotoForCustomer(pendingPhotoCustomerId, pendingPhotoCaptureFile);
            } else if (pendingPhotoCaptureFile != null) {
                pendingPhotoCaptureFile.delete();
            }
            pendingPhotoCaptureFile = null;
            pendingPhotoCustomerId = -1;
            return;
        }
        if (requestCode == REQ_GALLERY_PICK) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                savePhotoFromGallery(pendingPhotoCustomerId, data.getData());
            }
            pendingPhotoCustomerId = -1;
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == REQUEST_CREATE_BACKUP) {
            writeBackup(data.getData());
        } else if (requestCode == REQUEST_OPEN_BACKUP) {
            readBackup(data.getData());
        }
    }

    private void writeCsvTo(OutputStream output) throws IOException {
        try (Cursor cursor = dbHelper.getAllCustomers();
             OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            writer.write("\uFEFF");
            writer.write("ID,Customer Name,Father Name,Mobile Number,Location,Address,ODU Serial Number,IDU Serial Number,STB Serial Number,Connection Date,Message Sent Date\r\n");
            while (cursor.moveToNext()) {
                int[] order = {0, 1, 8, 2, 3, 4, 5, 6, 7, 9, 10};
                for (int k = 0; k < order.length; k++) {
                    if (k > 0) {
                        writer.write(",");
                    }
                    writer.write(csv(cursor.getString(order[k])));
                }
                writer.write("\r\n");
            }
        }
    }

    private void shareCsv() {
        try {
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
                    .format(new java.util.Date());
            File file = new File(freshShareDir(), "AirFiber_Customers_" + stamp + ".csv");
            writeCsvTo(new FileOutputStream(file));
            shareFile(file, "text/csv", "AirFiber customers " + stamp,
                    "Customers CSV file", "Share CSV file");
        } catch (Exception e) {
            Toast.makeText(this, "CSV share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File freshShareDir() throws IOException {
        File dir = new File(getCacheDir(), "backups");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create share folder");
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                f.delete();
            }
        }
        return dir;
    }

    private void shareFile(File file, String mime, String subject, String text, String chooserTitle) {
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(mime);
        send.putExtra(Intent.EXTRA_SUBJECT, subject);
        send.putExtra(Intent.EXTRA_TEXT, text);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.setClipData(ClipData.newRawUri("share", uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, chooserTitle));
    }

    private void scanDevice() {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .enableAutoZoom()
                .build();
        GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this, options);
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    String raw = barcode.getRawValue();
                    String rsn = extractRsn(raw);
                    if (rsn.isEmpty()) {
                        Toast.makeText(this, "R से शुरू होने वाला RSN नहीं मिला"
                                + (raw == null ? "" : " (" + raw + ")")
                                + " - दोबारा स्कैन करें", Toast.LENGTH_SHORT).show();
                        scanDevice();
                        return;
                    }
                    String type = detectDeviceType(raw, rsn);
                    if (type == null) {
                        askDeviceType(rsn);
                    } else {
                        applyScan(type, rsn);
                    }
                })
                .addOnFailureListener(e -> {
                    if (ScanErrors.isCancel(e)) return;
                    Toast.makeText(this, "स्कैनर नहीं खुल सका: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private String detectDeviceType(String raw, String rsn) {
        if (rsn != null && rsn.length() >= 5) {
            String k = rsn.substring(3, 5).toUpperCase(Locale.ROOT);
            if (k.equals("HG")) return "IDU";
            if (k.equals("OD") || k.equals("C6")) return "ODU";
            if (k.equals("SB")) return "STB";
        }
        if (raw != null) {
            Set<String> labels = new HashSet<>();
            for (String token : raw.toUpperCase(Locale.ROOT).split("[^A-Z0-9]+")) {
                if (token.equals("ODU") || token.equals("OUTDOOR")) labels.add("ODU");
                else if (token.equals("IDU") || token.equals("INDOOR")) labels.add("IDU");
                else if (token.equals("STB") || token.equals("SETTOP")) labels.add("STB");
            }
            if (labels.size() == 1) return labels.iterator().next();
        }

        String[] columns = {"odu_serial", "idu_serial", "stb_serial"};
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        List<List<String>> known = new ArrayList<>();
        for (int i = 0; i < DEVICE_TYPES.length; i++) {
            List<String> serials = dbHelper.getSerials(columns[i]);
            serials.addAll(prefs.getStringSet("rsn_" + DEVICE_TYPES[i], new HashSet<String>()));
            known.add(serials);
        }

        for (int i = 0; i < DEVICE_TYPES.length; i++) {
            if (known.get(i).contains(rsn)) return DEVICE_TYPES[i];
        }

        for (int len = Math.min(rsn.length() - 1, 12); len >= 4; len--) {
            String prefix = rsn.substring(0, len);
            String found = null;
            for (int i = 0; i < DEVICE_TYPES.length; i++) {
                for (String serial : known.get(i)) {
                    if (serial.startsWith(prefix)) {
                        if (found != null && !found.equals(DEVICE_TYPES[i])) return null;
                        found = DEVICE_TYPES[i];
                        break;
                    }
                }
            }
            if (found != null) return found;
        }
        return null;
    }

    private void askDeviceType(String rsn) {
        new AlertDialog.Builder(this)
                .setTitle(rsn + " — यह कौन सा डिवाइस है?")
                .setItems(DEVICE_TYPES, (d, which) -> applyScan(DEVICE_TYPES[which], rsn))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyScan(String type, String rsn) {
        EditText target = type.equals("ODU") ? etOduSerial
                : type.equals("IDU") ? etIduSerial : etStbSerial;
        target.setText(rsn);
        target.setSelection(target.getText().length());
        refreshDeviceRows();
        target.setError(null);
        rememberRsn(type, rsn);
        Toast.makeText(this, type + " में जुड़ गया: " + rsn, Toast.LENGTH_SHORT).show();
    }

    private void rememberRsn(String type, String rsn) {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        String key = "rsn_" + type;
        Set<String> set = new HashSet<>(prefs.getStringSet(key, new HashSet<String>()));
        set.add(rsn);
        prefs.edit().putStringSet(key, set).apply();
    }

    private static String extractRsn(String text) {
        if (text == null) return "";
        String[] parts = text.toUpperCase(Locale.ROOT).split("[^A-Z0-9]+");
        for (String part : parts) {
            if (part.startsWith("R") && part.matches(".*\\d.*")) {
                return part;
            }
        }
        return "";
    }

    // ---------- Backup / Restore (JSON file) ----------

    private void requestBackup() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
                .format(new java.util.Date());
        intent.putExtra(Intent.EXTRA_TITLE, "AirFiber_Backup_" + stamp + ".json");
        try {
            startActivityForResult(intent, REQUEST_CREATE_BACKUP);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open the save dialog: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private JSONObject buildBackupJson() throws Exception {
        return FullBackup.jioJson(dbHelper);
    }

    private void writeBackup(Uri uri) {
        try {
            JSONObject root = buildBackupJson();
            OutputStream output = getContentResolver().openOutputStream(uri, "wt");
            if (output == null) {
                throw new IOException("Could not open the selected file");
            }
            try (OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
                writer.write(root.toString(2));
            }
            Toast.makeText(this, "Backup saved (" + root.getInt("count") + " customers)",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void shareBackup() {
        try {
            JSONObject root = buildBackupJson();
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
                    .format(new java.util.Date());
            File file = new File(freshShareDir(), "AirFiber_Backup_" + stamp + ".json");
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(file), StandardCharsets.UTF_8)) {
                writer.write(root.toString(2));
            }
            shareFile(file, "application/json", "AirFiber customers backup " + stamp,
                    "Customers in backup: " + root.getInt("count")
                            + "\nTo restore, save this file on the phone, then tap the "
                            + "profile photo > Import.", "Share backup file");
        } catch (Exception e) {
            Toast.makeText(this, "Backup share failed: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void confirmRestore() {
        new AlertDialog.Builder(this)
                .setTitle("Restore from backup?")
                .setMessage("Customers already saved in this app will stay as they are. "
                        + "Only the customers missing from the app will be added from the backup file.")
                .setPositiveButton("Choose backup file", (d, w) -> requestRestore())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void requestRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_OPEN_BACKUP);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open the file picker: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void readBackup(Uri uri) {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IOException("Could not open the selected file");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            List<String[]> rows = DataFiles.parseAny(buffer.toByteArray());
            int[] result = dbHelper.importCustomers(rows);
            Toast.makeText(this, "इंपोर्ट हुए: " + result[0] + " कस्टमर, पहले से मौजूद/छोड़े गए: "
                    + result[1], Toast.LENGTH_LONG).show();
            if (refreshList != null) refreshList.run();
        } catch (Exception e) {
            Toast.makeText(this, "इंपोर्ट नहीं हो पाया: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ================= Share & Import शीट (प्रोफ़ाइल फ़ोटो दबाने पर) =================
    private String stampNow() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(new java.util.Date());
    }

    private void showShareImportSheet() {
        int total = 0, idu = 0, stb = 0, odu = 0;
        try (Cursor c = dbHelper.getAllCustomers()) {
            while (c.moveToNext()) {
                total++;
                if (!nz(c.getString(5)).trim().isEmpty()) odu++;
                if (!nz(c.getString(6)).trim().isEmpty()) idu++;
                if (!nz(c.getString(7)).trim().isEmpty()) stb++;
            }
        }
        ShareImportSheet.show(this, total, idu, stb, odu, Reminder.today(), new ShareImportSheet.Actions() {
            @Override public void shareExcel() { shareExcelFile(); }
            @Override public void shareHtml() { shareHtmlFile(); }
            @Override public void shareCsv() { JioActivity.this.shareCsv(); }
            @Override public void backupShare() { shareBackup(); }
            @Override public void backupSave() { requestBackup(); }
            @Override public void importFile() { requestRestore(); }
        });
    }

    private void shareExcelFile() {
        try {
            String stamp = stampNow();
            File file = new File(freshShareDir(), "Mannat_Customers_" + stamp + ".xlsx");
            try (FileOutputStream o = new FileOutputStream(file)) {
                DataFiles.writeXlsx(DataFiles.rowsFromDb(dbHelper), o);
            }
            shareFile(file, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "Mannat customers " + stamp, "Customers Excel file", "Share Excel file");
        } catch (Exception e) {
            Toast.makeText(this, "Excel share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void shareHtmlFile() {
        try {
            String stamp = stampNow();
            File file = new File(freshShareDir(), "Mannat_Customers_" + stamp + ".html");
            try (FileOutputStream o = new FileOutputStream(file)) {
                o.write(DataFiles.buildHtml(DataFiles.rowsFromDb(dbHelper), Reminder.today())
                        .getBytes(StandardCharsets.UTF_8));
            }
            shareFile(file, "text/html", "Mannat customers " + stamp, "Customers HTML file", "Share HTML file");
        } catch (Exception e) {
            Toast.makeText(this, "HTML share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ================= ऐक्सेसिबिलिटी बंद होने की चेतावनी =================
    private void updateAccessBanner() {
        // Patti kabhi nahi dikhani - hamesha chhupao, sirf 1 baar Notification aayega
        View t = findViewById(R.id.tvAccessWarn);
        if (t != null) t.setVisibility(View.GONE);
    }

    // Jio Customer kholne par sirf 1 baar - normal message jaisa Notification, permanent nahi
    private void checkAccessibilityAndNotify() {
        if (WhatsAppSendService.isEnabled(this)) {
            cancelAccessibilityOffNotification();
            return;
        }
        if (accessOffNotifiedOnce) return; // is baar kholne par pehle hi 1 baar aa chuka
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return;
        accessOffNotifiedOnce = true;
        showAccessibilityOffNotification();
    }

    private void showAccessibilityOffNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(ACCESS_OFF_CHANNEL,
                        "ऐक्सेसिबिलिटी बंद है", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("ऑटो-सेंड के लिए ऐक्सेसिबिलिटी चालू करें");
                nm.createNotificationChannel(ch);
            }
            Intent si = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            si.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(this, 0, si, flags);
            NotificationCompat.Builder b = new NotificationCompat.Builder(this, ACCESS_OFF_CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle("⚠ ऐक्सेसिबिलिटी बंद है")
                    .setContentText("ऑटो-सेंड के लिए Jio AirFiber को ON करें")
                    .setStyle(new NotificationCompat.BigTextStyle().bigText("ऑटो-सेंड तभी चलेगा जब फ़ोन की ऐक्सेसिबिलिटी में Jio AirFiber चालू हो। दबाएँ, Setting खुलेगी, वहाँ इसे ON करें।"))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(pi)
                    .setAutoCancel(true) // dabate hi gayab, swipe par bhi gayab - normal message jaisa
                    .setOngoing(false) // PERMANENT NAHI - upar chipka nahi rahega
                    .setTimeoutAfter(10000) // 10 second baad apne-aap chala jayega
                    .setOnlyAlertOnce(true)
                    .addAction(0, "सेटिंग खोलें", pi);
            nm.notify(ACCESS_OFF_NOTIF_ID, b.build());
        } catch (Exception ignored) { }
    }

    private void cancelAccessibilityOffNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ACCESS_OFF_NOTIF_ID);
        } catch (Exception ignored) { }
    }

    private void showAccessibilityOffDialog() {
        new AlertDialog.Builder(this)
                .setTitle("⚠ ऐक्सेसिबिलिटी बंद है")
                .setMessage("ऑटो-सेंड तभी चलेगा जब फ़ोन की ऐक्सेसिबिलिटी में \"Jio AirFiber - WhatsApp ऑटो-सेंड\" चालू हो। "
                        + "अभी वह बंद है, इसलिए मैसेज अपने-आप नहीं जाएँगे।\n\n"
                        + "चालू करने का तरीका:\n"
                        + "1. नीचे \"सेटिंग खोलें\" दबाएँ\n"
                        + "2. Installed / Downloaded apps में \"Jio AirFiber\" चुनें\n"
                        + "3. उसे ON करें और Allow दबाएँ\n\n"
                        + "अगर बटन ग्रे हो या \"Restricted setting\" लिखा आए: फ़ोन की Settings → Apps → Jio AirFiber → "
                        + "ऊपर दाएँ तीन बिंदु (⋮) → \"Allow restricted settings\" चुनें, फिर दोबारा ऐक्सेसिबिलिटी में चालू करें।")
                .setPositiveButton("सेटिंग खोलें", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(this, "सेटिंग नहीं खुल पाई", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("बाद में", null)
                .show();
    }

    // ================= मोबाइल नंबर बटन जैसा =================
    private void styleMobileButton(TextView t) {
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(dp(20), dp(10), dp(20), dp(10));
        if (!t.getText().toString().startsWith("📞")) t.setText("📞  " + t.getText());
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF3D5AFE, 0xFF6B4DFF});
        pill.setCornerRadius(dp(30));
        pill.setStroke(dp(2), 0xFF8FA8FF);
        t.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x55FFFFFF), pill, rounded(Color.WHITE, 0, 30)));
    }

    // ================= सर्च बार में दो बार दबाओ: डिवाइस स्कैन -> कस्टमर की जानकारी =================
    private void attachDoubleTapLookup(EditText field) {
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                hideKeyboard(field);
                scanForLookup();
                return true;
            }
        });
        field.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            return false;
        });
    }

    private void scanForLookup() {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder().enableAutoZoom().build();
        GmsBarcodeScanning.getClient(this, options).startScan()
                .addOnSuccessListener(barcode -> {
                    String raw = barcode.getRawValue();
                    String rsn = extractRsn(raw);
                    if (rsn.isEmpty()) {
                        Toast.makeText(this, "R से शुरू होने वाला RSN नहीं मिला"
                                + (raw == null ? "" : " (" + raw + ")"), Toast.LENGTH_LONG).show();
                        return;
                    }
                    showDeviceLookup(rsn, raw);
                })
                .addOnFailureListener(e -> {
                    if (ScanErrors.isCancel(e)) return;
                    Toast.makeText(this, "स्कैनर नहीं खुल सका: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private TextView lookupText(String s, int color, float sp, boolean bold, int gravity) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setGravity(gravity);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private void addDetailLine(LinearLayout box, String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        TextView t = lookupText(label + ": " + value.trim(), 0xFFC4C5D0, 13, false, Gravity.START);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(3);
        box.addView(t, lp);
    }

    private void showDeviceLookup(String rsn, String raw) {
        loadCustomers(homeCustomers);
        CustomerItem found = null;
        String type = null;
        for (CustomerItem c : homeCustomers) {
            if (rsn.equalsIgnoreCase(c.oduSerial.trim())) { found = c; type = "ODU"; break; }
            if (rsn.equalsIgnoreCase(c.iduSerial.trim())) { found = c; type = "IDU"; break; }
            if (rsn.equalsIgnoreCase(c.stbSerial.trim())) { found = c; type = "STB"; break; }
        }
        if (type == null) type = detectDeviceType(raw, rsn);
        final CustomerItem cust = found;

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(rounded(0xFF1B1C28, 0xFF34364F, 28));
        root.setPadding(dp(20), dp(22), dp(20), dp(14));

        root.addView(lookupText(cust != null ? "✅" : "❌", Color.WHITE, 44, false, Gravity.CENTER));
        TextView status = lookupText(cust != null ? "This device is in your list"
                : "यह डिवाइस किसी कस्टमर को नहीं दिया गया", cust != null ? 0xFF22C55E : 0xFFFF6B6B,
                19, true, Gravity.CENTER);
        status.setPadding(0, dp(8), 0, dp(10));
        root.addView(status);

        if (type != null) {
            TextView pill = lookupText(type, 0xFFE2DEFF, 16, true, Gravity.CENTER);
            pill.setBackground(rounded(0xFF35307A, 0, 18));
            pill.setPadding(dp(22), dp(7), dp(22), dp(7));
            root.addView(pill, new LinearLayout.LayoutParams(-2, -2));
        }
        TextView lbl = lookupText("Serial number (RSN)", 0xFF9A9AB8, 13, false, Gravity.CENTER);
        lbl.setPadding(0, dp(14), 0, dp(2));
        root.addView(lbl);
        root.addView(lookupText(rsn, Color.WHITE, 21, true, Gravity.CENTER));

        if (cust != null) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackground(rounded(0xFF22233A, 0xFF34364F, 18));
            card.setPadding(dp(12), dp(12), dp(12), dp(12));

            FrameLayout pbox = new FrameLayout(this);
            pbox.setBackground(rounded(0xFF6658F5, 0, 14));
            pbox.setClipToOutline(true);
            String nm = cust.name.trim();
            pbox.addView(lookupText(nm.isEmpty() ? "?" : nm.substring(0, 1).toUpperCase(Locale.ROOT),
                    Color.WHITE, 26, true, Gravity.CENTER), new FrameLayout.LayoutParams(-1, -1));
            Bitmap pb = loadSampled(cust.photoPath, dp(80), dp(106));
            if (pb != null) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(pb);
                pbox.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            }
            card.addView(pbox, new LinearLayout.LayoutParams(dp(80), dp(106)));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1f);
            ip.leftMargin = dp(12);
            info.addView(lookupText(nm.isEmpty() ? "Unnamed customer" : nm, Color.WHITE, 18, true, Gravity.START));
            addDetailLine(info, "Father", cust.fatherName);
            if (!cust.mobile.trim().isEmpty()) {
                TextView mob = lookupText(cust.mobile.trim(), Color.WHITE, 15, true, Gravity.CENTER);
                styleMobileButton(mob);
                mob.setOnClickListener(v -> callNumber(cust.mobile, cust.id));
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2);
                mp.topMargin = dp(6);
                info.addView(mob, mp);
            }
            addDetailLine(info, "Location", cust.location);
            card.addView(info, ip);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(16);
            root.addView(card, cp);

            LinearLayout more = new LinearLayout(this);
            more.setOrientation(LinearLayout.VERTICAL);
            more.setBackground(rounded(0xFF22233A, 0xFF34364F, 18));
            more.setPadding(dp(14), dp(10), dp(14), dp(12));
            addDetailLine(more, "Address", cust.address);
            addDetailLine(more, "ODU", cust.oduSerial);
            addDetailLine(more, "IDU", cust.iduSerial);
            addDetailLine(more, "STB", cust.stbSerial);
            addDetailLine(more, "Connection date", cust.startDate);
            addDetailLine(more, "Status", Reminder.statusText(cust.startDate, cust.reminded, cust.stages));
            if (more.getChildCount() > 0) {
                LinearLayout.LayoutParams mp2 = new LinearLayout.LayoutParams(-1, -2);
                mp2.topMargin = dp(10);
                root.addView(more, mp2);
            }
        }

        TextView again = lookupText("📷  SCAN AGAIN", Color.WHITE, 16, true, Gravity.CENTER);
        again.setBackground(rounded(0xFF6658F5, 0, 16));
        again.setPadding(0, dp(15), 0, dp(15));
        again.setOnClickListener(v -> { d.dismiss(); scanForLookup(); });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(18);
        root.addView(again, ap);

        if (cust != null) {
            TextView open = lookupText("👤  पूरी प्रोफ़ाइल खोलें", 0xFFE2DEFF, 15, true, Gravity.CENTER);
            open.setBackground(rounded(0xFF2B2C4E, 0xFF4A4C78, 16));
            open.setPadding(0, dp(13), 0, dp(13));
            open.setOnClickListener(v -> { d.dismiss(); loadCustomer(cust.id); });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.topMargin = dp(10);
            root.addView(open, op);
        }
        TextView close = lookupText("Close", 0xFF9A9AB8, 17, false, Gravity.CENTER);
        close.setPadding(0, dp(16), 0, dp(4));
        close.setOnClickListener(v -> d.dismiss());
        root.addView(close, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.addView(root, new FrameLayout.LayoutParams(-1, -2));
        d.setContentView(sv);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }


    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private String csv(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private String text(EditText field) {
        return field.getText().toString().trim();
    }

    private final Runnable syncReload = () -> {
        if (formScroll != null && formScroll.getVisibility() == View.VISIBLE) return;
        if (refreshList != null) refreshList.run();
    };

    @Override
    protected void onDestroy() {
        SyncManager.get(this).removeUiListener(syncReload);
        waHandler.removeCallbacksAndMessages(null);
        WhatsAppSendService.appVisible = false;
        if (dbHelper != null) {
            dbHelper.close();
        }
        super.onDestroy();
    }
}
