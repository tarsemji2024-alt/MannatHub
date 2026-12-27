package com.mannatcommunication.engineer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * लगातार चलने वाला स्कैनर (Back दबाने तक नहीं रुकता)।
 * save=true  : My Devices का ऑटो स्कैन, हर नया डिवाइस अपने-आप सेव
 * save=false : मेन स्क्रीन की खोज, कुछ सेव नहीं होता जब तक "सेव करें" न दबाएँ
 */
@SuppressWarnings("deprecation")
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    static final String EXTRA_SAVE = "save";
    private static final long SAME_CODE_MS = 4000;
    private static final int REQ_CAMERA = 71;

    private boolean saveMode, surfaceReady, busy, paused, closed;
    private Camera camera;
    private int previewW, previewH, rotation;
    private SurfaceView surface;
    private LinearLayout resultCard;
    private TextView topLine;
    private BarcodeScanner scanner;
    private ToneGenerator tone;
    private final Map<String, Long> seen = new HashMap<>();
    private int added = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        saveMode = getIntent().getBooleanExtra(EXTRA_SAVE, false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        scanner = BarcodeScanning.getClient();
        RedSync.get(this).start();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        topLine = Ui.text(this, saveMode ? "ऑटो स्कैन चालू" : "डिवाइस खोजें", 18, Color.WHITE, true);
        topLine.setGravity(Gravity.CENTER);
        topLine.setPadding(Ui.dp(this, 12), Ui.dp(this, 36), Ui.dp(this, 12), Ui.dp(this, 12));
        topLine.setBackgroundColor(0xAA000000);
        root.addView(topLine, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setPadding(Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22));
        resultCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        rp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 24));
        root.addView(resultCard, rp);
        setContentView(root);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code != REQ_CAMERA) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) openCamera();
        else { android.widget.Toast.makeText(this, "कैमरा की अनुमति ज़रूरी है", android.widget.Toast.LENGTH_LONG).show(); finish(); }
    }

    @Override protected void onResume() { super.onResume(); openCamera(); }
    @Override protected void onPause() { closeCamera(); super.onPause(); }
    @Override public void surfaceCreated(SurfaceHolder h) { surfaceReady = true; openCamera(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { surfaceReady = false; closeCamera(); }

    private void openCamera() {
        if (camera != null || !surfaceReady
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            camera = Camera.open(0);
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(0, info);
            rotation = info.orientation;               // स्क्रीन हमेशा खड़ी (portrait)
            Camera.Parameters p = camera.getParameters();
            Camera.Size best = p.getPreviewSize();
            for (Camera.Size s : p.getSupportedPreviewSizes())
                if (s.width <= 1920 && s.width * s.height > best.width * best.height) best = s;
            previewW = best.width;
            previewH = best.height;
            p.setPreviewSize(previewW, previewH);
            p.setPreviewFormat(ImageFormat.NV21);
            List<String> focus = p.getSupportedFocusModes();
            if (focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            camera.setDisplayOrientation(rotation);
            // तस्वीर खिंची हुई न दिखे
            int sw = getResources().getDisplayMetrics().widthPixels;
            surface.setLayoutParams(new FrameLayout.LayoutParams(sw, sw * previewW / previewH, Gravity.CENTER));
            camera.setPreviewDisplay(surface.getHolder());
            camera.addCallbackBuffer(new byte[previewW * previewH * 3 / 2]);
            camera.setPreviewCallbackWithBuffer(this);
            camera.startPreview();
            busy = false;
        } catch (Exception e) {
            closeCamera();
            topLine.setText("कैमरा नहीं खुला: " + e.getMessage());
        }
    }

    private void closeCamera() {
        if (camera == null) return;
        try {
            camera.setPreviewCallbackWithBuffer(null);
            camera.stopPreview();
            camera.release();
        } catch (Exception ignored) { }
        camera = null;
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera cam) {
        if (busy || paused || closed) { cam.addCallbackBuffer(data); return; }
        busy = true;
        InputImage img = InputImage.fromByteArray(data, previewW, previewH, rotation, InputImage.IMAGE_FORMAT_NV21);
        scanner.process(img)
                .addOnSuccessListener(codes -> {
                    if (closed) return;
                    for (Barcode c : codes) {
                        if (paused) break;
                        onCode(c.getRawValue());
                    }
                })
                .addOnCompleteListener(t -> {
                    busy = false;
                    if (camera == cam) cam.addCallbackBuffer(data);
                });
    }

    private void onCode(String raw) {
        String rsn = Kind.extractRsn(raw);
        if (rsn.isEmpty() && !saveMode) rsn = DevStore.clean(raw);   // खोज में वाई-फ़ाई जैसे दूसरे नंबर भी
        if (rsn.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        Long last = seen.put(rsn, now);
        if (last != null && now - last < SAME_CODE_MS) return;       // कैमरे के सामने वही कोड पड़ा है
        if (saveMode) autoSave(raw, rsn); else search(raw, rsn);
    }

    // ---------- ऑटो सेव ----------
    private void autoSave(String raw, String rsn) {
        DevStore store = new DevStore(this);
        String[] have = store.find(rsn);
        if (have != null) {
            beep(false);
            card(new int[]{0xFFF59E0B, 0xFFB45309}, "पहले से सेव है",
                    Kind.shortLabel(rsn, have[0]) + " #" + have[1], rsn, null);
            return;
        }
        String kind = Kind.detectLearned(this, raw);
        if (kind.isEmpty()) { askType(raw, rsn, t -> save(t, rsn)); return; }
        save(kind, rsn);
    }

    private void save(String type, String rsn) {
        DevStore store = new DevStore(this);
        int pos = store.add(type, rsn);
        if (pos < 0) return;
        DevSync.push(this);
        added++;
        beep(true);
        topLine.setText((saveMode ? "ऑटो स्कैन चालू" : "डिवाइस खोजें") + "  •  " + added + " सेव");
        String[] hit = findInRed(rsn);
        String note = null;
        if (hit != null) {
            saveScan(hit[0], type, rsn, pos);
            note = "⚠ वर्क ऑर्डर आ चुका है\n" + hit[1] + (hit[2].isEmpty() ? "" : " • " + hit[2]);
        }
        card(new int[]{0xFF16A34A, 0xFF166534}, "✓ सेव हो गया", Kind.shortLabel(rsn, type) + " #" + pos, rsn, note);
    }

    // ---------- सिर्फ़ खोज ----------
    private void search(String raw, String rsn) {
        String[] have = new DevStore(this).find(rsn);
        String[] hit = findInRed(rsn);
        if (have != null || hit != null) {
            beep(true);
            String where = (have != null ? "All Devices में है (#" + have[1] + ")" : "All Devices में नहीं है")
                    + "\n" + (hit != null ? "Red Data में है: " + hit[1] + (hit[2].isEmpty() ? "" : " • " + hit[2])
                    : "Red Data में नहीं है");
            String type = have != null ? have[0] : Kind.detectLearned(this, raw);
            card(new int[]{0xFF2563EB, 0xFF1E3A8A}, "डिवाइस मिल गया", Kind.shortLabel(rsn, type), rsn, where);
            return;
        }
        beep(false);
        final String kind = Kind.detectLearned(this, raw);
        String label = kind.isEmpty() ? "डिवाइस" : Kind.shortLabel(rsn, kind);
        card(new int[]{0xFFC026D3, 0xFF4C1D95}, "यह नया " + label + " है", "This is a new " + (kind.isEmpty() ? "device" : label),
                rsn, "Red Data और All Devices, दोनों में नहीं है");
        TextView btn = Ui.button(this, "💾  सेव करें", 0xFF16A34A);
        btn.setOnClickListener(v -> {
            if (kind.isEmpty()) askType(raw, rsn, t -> save(t, rsn)); else save(kind, rsn);
        });
        LinearLayout.LayoutParams p = Ui.lp(this, Ui.dp(this, 200), -2, 0, 16, 0, 0);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        resultCard.addView(btn, p);
    }

    private interface Picked { void on(String type); }

    private void askType(String raw, String rsn, Picked then) {
        paused = true;
        new AlertDialog.Builder(this)
                .setTitle(rsn + " कौन-सा डिवाइस है?")
                .setItems(DevStore.TYPES, (d, w) -> {
                    Kind.learnType(this, raw, DevStore.TYPES[w]);
                    then.on(DevStore.TYPES[w]);
                })
                .setOnDismissListener(d -> paused = false)
                .show();
    }

    private void card(int[] colors, String title, String sub, String rsn, String note) {
        resultCard.removeAllViews();
        resultCard.setBackground(Ui.gradCard(this, colors, 28));
        add(title, 24, Color.WHITE, 0);
        add(sub, 18, 0xFFFDE68A, 4);
        add(rsn, 26, Color.WHITE, 10);
        if (note != null) add(note, 16, Color.WHITE, 10);
        resultCard.setVisibility(View.VISIBLE);
    }

    private void add(String s, float sp, int color, int top) {
        TextView t = Ui.text(this, s, sp, color, true);
        t.setGravity(Gravity.CENTER);
        resultCard.addView(t, Ui.lp(this, -1, -2, 0, top, 0, 0));
    }

    /** {uid, नाम, गाँव} या null */
    private String[] findInRed(String rsn) {
        String target = DevStore.clean(rsn);
        for (String[] pair : RedSync.get(this).snapshot()) {
            try {
                JSONObject o = new JSONObject(pair[1]);
                for (String key : new String[]{"rsn", "stb", "odu"})
                    for (String part : o.optString(key, "").trim().split("[\\s,;]+"))
                        if (DevStore.clean(part).equals(target))
                            return new String[]{pair[0], o.optString("name", ""), o.optString("village", "")};
            } catch (Exception ignored) { }
        }
        return null;
    }

    /** मालिक के पैनल के लिए स्कैन का सबूत */
    private void saveScan(String redUid, String type, String rsn, int count) {
        Map<String, Object> m = new HashMap<>();
        m.put("cuid", redUid);
        m.put("matchedRsn", DevStore.clean(rsn));
        m.put("kind", type);
        m.put("scanCount", count);
        m.put("by", getSharedPreferences("eng_profile", MODE_PRIVATE).getString("name", ""));
        m.put("byUid", Cloud.uid());
        m.put("ts", com.google.firebase.firestore.FieldValue.serverTimestamp());
        Cloud.col("device_scans").add(m);
    }

    private void beep(boolean ok) {
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tone.startTone(ok ? ToneGenerator.TONE_PROP_BEEP : ToneGenerator.TONE_PROP_NACK, 150);
        } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        closed = true;
        scanner.close();
        if (tone != null) tone.release();
        super.onDestroy();
    }
}
