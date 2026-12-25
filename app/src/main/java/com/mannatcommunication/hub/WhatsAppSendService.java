package com.mannatcommunication.hub;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import java.io.File;
import java.util.List;
import java.util.Locale;

public class WhatsAppSendService extends AccessibilityService {
    private static final long BEFORE_BACK_MS = 1500L;
    private static final long BETWEEN_BACK_MS = 900L;
    private static final long CHAT_WAIT_MS = 15000L;
    private static final long WAIT_MS = 45000L;

    private static volatile WhatsAppSendService instance;
    public static volatile int result = 0;
    public static volatile String notOnWa = null;
    private static volatile String lastNum = "";
    public static volatile boolean appVisible = false;
    public static volatile boolean manualMode = false;
    public static volatile Class<?> returnTo = null;

    private static volatile boolean armed = false;
    private static volatile long armedId = -1L;
    private static volatile String armedStage = "4";
    private static volatile String armedNum = "";
    private static volatile boolean armedCaption = false;
    private static volatile String twoPartText = null;
    private static volatile long ignoreUntil = 0L;
    public static volatile String failReason = "";
    private static volatile boolean preparing = false;
    private static volatile boolean needPreview = false;
    private static volatile String captionText = "";
    private static volatile boolean photoSent = false;
    private static volatile int attempt = 0;
    private static volatile File sendImage = null;
    private static volatile String fullText = "";
    private static volatile String triedModes = "";
    private static volatile int modeNow = 0;
    private static final String[] MODE_NAME = {
        "चैट में फ़ोटो paste",
        "फ़ोटो+कैप्शन शेयर",
        "पहले फ़ोटो फिर मैसेज"
    };
    private static long lastWarnAt = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int backTries = 0;
    private int[] order = {0, 1, 2};
    private int orderIdx = 0;

    private final Runnable watchRunnable = new Runnable() {
        @Override
        public void run() {
            if (armed && !manualMode && result == 0) {
                fail(needPreview ? "WhatsApp ने फ़ोटो सीधे चैट में नहीं खोली" : "Send बटन नहीं मिला");
            }
        }
    };

    private final Runnable closeStep2Runnable = new Runnable() {
        @Override
        public void run() {
            pressBackIfWhatsApp();
            handler.postDelayed(returnToAppRunnable, BETWEEN_BACK_MS);
        }
    };

    private final Runnable returnToAppRunnable = new Runnable() {
        @Override
        public void run() {
            returnToApp();
        }
    };

    public static void enterManualMode() {
        manualMode = true;
        disarm();
    }

    public static void exitManualMode() {
        manualMode = false;
    }

    public static void arm(long customerId) {
        arm(customerId, "4");
    }

    public static void arm(long customerId, String stage) {
        arm(customerId, stage, "");
    }

    public static void arm(long customerId, String stage, String num) {
        manualMode = false;
        armedNum = num == null ? "" : num;
        lastNum = armedNum;
        notOnWa = null;
        needPreview = false;
        photoSent = false;
        attempt = 0;
        captionText = "";
        armedCaption = false;
        twoPartText = null;
        preparing = false;
        failReason = "";
        armedStage = stage == null ? "4" : stage;
        armedId = customerId;
        armed = true;
        result = 0;
        final WhatsAppSendService s = instance;
        if (s != null) {
            s.handler.post(new Runnable() {
                @Override
                public void run() {
                    s.startWatch();
                }
            });
        }
    }

    public static boolean send(long id, String stage, String num, String text) {
        sendImage = null;
        return sendInternal(id, stage, num, text);
    }

    public static boolean sendCard(long id, String stage, String num, File card) {
        sendImage = card;
        boolean ok = sendInternal(id, stage, num, "");
        if (!ok) {
            deleteCard();
        }
        return ok;
    }

    public static boolean launchCard(Context ctx, String num, File card) {
        manualMode = true;
        disarm();
        sendImage = card;
        return launchPhoto(ctx, num, "");
    }

    private static File imageFor(Context c) {
        File f = sendImage;
        return (f == null || !f.exists()) ? OfferPhoto.file(c) : f;
    }

    private static void deleteCard() {
        File f = sendImage;
        sendImage = null;
        if (f != null) {
            try {
                if (f.getName().startsWith("card_")) {
                    f.delete();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean sendInternal(long id, String stage, final String num, String text) {
        final WhatsAppSendService s = instance;
        if (s == null || imageFor(s) == null) {
            return false;
        }
        arm(id, stage, num);
        captionText = text == null ? "" : text.trim();
        needPreview = true;
        preparing = true;
        final String pkg = s.openChatScreen(num);
        if (pkg == null) {
            disarm();
            return false;
        }
        s.handler.post(new Runnable() {
            @Override
            public void run() {
                s.startWatch();
                s.handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        s.waitForChat(num, pkg, System.currentTimeMillis() + CHAT_WAIT_MS);
                    }
                }, BEFORE_BACK_MS);
            }
        });
        return true;
    }

    private String openChatScreen(String num) {
        String[] pkgs = {"com.whatsapp", "com.whatsapp.w4b"};
        for (String p : pkgs) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num));
                i.setPackage(p);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return p;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private void waitForChat(final String num, final String pkg, final long until) {
        if (manualMode || !preparing || !armed) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null && pkg.contentEquals(root.getPackageName())) {
            List<AccessibilityNodeInfo> entry = root.findAccessibilityNodeInfosByViewId(pkg + ":id/entry");
            boolean late = System.currentTimeMillis() > (until - CHAT_WAIT_MS) + 3500L;
            if ((entry != null && !entry.isEmpty()) || (late && findEditable(root, 0) != null)) {
                sharePhotoToChat(num, pkg);
                return;
            }
            if (handleNotOnWhatsApp(root)) {
                preparing = false;
                return;
            }
        }
        if (System.currentTimeMillis() > until) {
            fail("चैट नहीं खुली");
        } else {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    waitForChat(num, pkg, until);
                }
            }, 500L);
        }
    }

    private void sharePhotoToChat(String num, String pkg) {
        preparing = false;
        fullText = captionText;
        triedModes = "";
        int first = getSharedPreferences("wa_send", 0).getInt("mode3", 0);
        this.order = new int[]{first, (first + 1) % 3, (first + 2) % 3};
        this.orderIdx = 0;
        nextMode(num, pkg);
    }

    private void nextMode(final String num, final String pkg) {
        if (manualMode || !armed) {
            return;
        }
        if (this.orderIdx >= this.order.length) {
            fail("फ़ोटो चैट में नहीं जा सकी (तीनों तरीके आज़माए: " + triedModes + ")");
            return;
        }
        int mode = this.order[this.orderIdx++];
        modeNow = mode;
        triedModes += (triedModes.isEmpty() ? "" : ", ") + MODE_NAME[mode];
        captionText = fullText;
        twoPartText = null;
        ignoreUntil = System.currentTimeMillis() + 1200L;
        startWatch();

        boolean ok;
        if (mode == 0) {
            ok = pasteImageIntoChat(pkg);
        } else if (mode == 1) {
            ok = launch(this, num, fullText, pkg);
        } else {
            twoPartText = fullText;
            captionText = "";
            ok = launch(this, num, "", pkg);
        }
        if (!ok) {
            nextMode(num, pkg);
            return;
        }
        poll();
        final int mine = this.orderIdx;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!manualMode && armed && result == 0 && needPreview && !photoSent && orderIdx == mine) {
                    nextMode(num, pkg);
                }
            }
        }, mode == 0 ? 5000L : 9000L);
    }

    private boolean pasteImageIntoChat(String pkg) {
        try {
            File f = imageFor(this);
            if (f == null) {
                return false;
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                return false;
            }
            ClipData clip = ClipData.newUri(getContentResolver(), "photo", uri);
            cm.setPrimaryClip(clip);
            grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) {
                return false;
            }
            List<AccessibilityNodeInfo> entry = root.findAccessibilityNodeInfosByViewId(pkg + ":id/entry");
            AccessibilityNodeInfo box = (entry == null || entry.isEmpty()) ? findEditable(root, 0) : entry.get(0);
            if (box == null) {
                return false;
            }
            box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            box.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            return box.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        } catch (Exception e) {
            return false;
        }
    }

    private void poll() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (manualMode || !armed || result != 0) {
                    return;
                }
                scan();
                if (manualMode || !armed || result != 0) {
                    return;
                }
                poll();
            }
        }, 800L);
    }

    private void fail(String why) {
        boolean half = photoSent;
        resetQueueState();
        failReason = half ? "फ़ोटो गई, मैसेज नहीं गया" : why;
        result = half ? 4 : 2;
        SendNotes.set(this, lastNum, failReason);
        copyReport(why);
        deleteCard();
        closeWhatsApp();
    }

    private void copyReport(String why) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            String screen = root == null ? "(स्क्रीन नहीं मिली)" : TcHistory.dump(root);
            String rep = "SEND FAIL: " + why
                + "\nmode tried: " + triedModes
                + "\nnum: " + lastNum
                + "\ncaptionLen: " + fullText.length()
                + "\nandroid: " + Build.VERSION.SDK_INT + " " + Build.MANUFACTURER
                + "\n---screen---\n" + screen;
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("send-debug", rep));
            }
            Toast.makeText(getApplicationContext(), "नहीं गया: " + why + "\n(डिटेल कॉपी हो गई)", Toast.LENGTH_LONG).show();
        } catch (Exception ignored) {
        }
    }

    public static boolean launchPhoto(Context ctx, String num, String caption) {
        return launch(ctx, num, caption, "com.whatsapp") || launch(ctx, num, caption, "com.whatsapp.w4b");
    }

    private static boolean launch(Context ctx, String num, String caption, String pkg) {
        File f = imageFor(ctx);
        if (f == null || !f.exists()) {
            return false;
        }
        try {
            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(OfferPhoto.mime(f));
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.setClipData(ClipData.newRawUri("photo", uri));
            if (caption != null && !caption.isEmpty()) {
                i.putExtra(Intent.EXTRA_TEXT, caption);
            }
            i.putExtra("jid", num + "@s.whatsapp.net");
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean needPhoto(final Activity a) {
        if (true) return false;   // कार्ड खुद फ़ोटो है, अलग फ़ोटो नहीं चाहिए
        if (OfferPhoto.has(a)) {
            return false;
        }
        new AlertDialog.Builder(a)
            .setTitle("पहले फ़ोटो लगाओ")
            .setMessage("फ़ोटो चुनने के बाद दोबारा Send दबाइए।")
            .setPositiveButton("फ़ोटो चुनें", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    a.startActivity(new Intent(a, OfferPhotoPickerActivity.class));
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
        return true;
    }

    private static void resetQueueState() {
        armed = false;
        armedCaption = false;
        twoPartText = null;
        preparing = false;
        needPreview = false;
        photoSent = false;
        armedId = -1L;
    }

    public static void disarm() {
        resetQueueState();
        final WhatsAppSendService s = instance;
        if (s != null) {
            s.handler.post(new Runnable() {
                @Override
                public void run() {
                    s.handler.removeCallbacks(s.watchRunnable);
                }
            });
        }
    }

    public static void begin() {
        arm(-1L, "4", "");
    }

    public static void begin(String num) {
        arm(-1L, "4", num);
    }

    public static void cancel() {
        disarm();
        result = 0;
    }

    public static boolean isEnabled() {
        return instance != null;
    }

    public static void warnIfOff(Context ctx) {
        if (ctx == null || isEnabled()) {
            return;
        }
        final Context app = ctx.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!isEnabled() && isEnabled(app)) {
                        long now = System.currentTimeMillis();
                        if (now - lastWarnAt < 600000L) {
                            return;
                        }
                        lastWarnAt = now;
                        Toast.makeText(app, "ऑटो-सेंड सेवा जुड़ी नहीं है: Settings > Accessibility में बंद करके फिर चालू करें", Toast.LENGTH_LONG).show();
                    }
                } catch (Exception ignored) {
                }
            }
        }, 2500L);
    }

    static WhatsAppSendService live() {
        return instance;
    }

    public static boolean isEnabled(Context ctx) {
        if (instance != null) {
            return true;
        }
        String enabled = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        ComponentName cn = new ComponentName(ctx, WhatsAppSendService.class);
        String full = cn.flattenToString();
        String shortName = cn.flattenToShortString();
        TextUtils.SimpleStringSplitter sp = new TextUtils.SimpleStringSplitter(':');
        sp.setString(enabled);
        while (sp.hasNext()) {
            String s = sp.next();
            if (s.equalsIgnoreCase(full) || s.equalsIgnoreCase(shortName)) {
                return true;
            }
        }
        return false;
    }

    private void startWatch() {
        handler.removeCallbacks(watchRunnable);
        this.backTries = 0;
        handler.postDelayed(watchRunnable, WAIT_MS);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        resetQueueState();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        resetQueueState();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (manualMode || preparing || !armed || result != 0) {
            return;
        }
        CharSequence pkg = e.getPackageName();
        if (pkg == null) {
            return;
        }
        String p = pkg.toString();
        if (p.equals("com.whatsapp") || p.equals("com.whatsapp.w4b")) {
            scan();
        }
    }

    private void scan() {
        if (manualMode || preparing || !armed || result != 0 || System.currentTimeMillis() < ignoreUntil) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) {
            return;
        }
        final String p = root.getPackageName().toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) {
            return;
        }
        if (!needPreview && handleNotOnWhatsApp(root)) {
            return;
        }
        AccessibilityNodeInfo send = findSend(root, p);
        if (send == null) {
            return;
        }
        if (needPreview) {
            List<AccessibilityNodeInfo> head = root.findAccessibilityNodeInfosByViewId(p + ":id/conversation_contact_name");
            if (head != null && !head.isEmpty()) {
                return;
            }
            if (!captionText.isEmpty()) {
                AccessibilityNodeInfo box = findEditable(root, 0);
                if (box == null) {
                    return;
                }
                String have = box.getText() == null ? "" : box.getText().toString();
                String want = plain(captionText);
                String got = plain(have);
                if (!got.startsWith(want.substring(0, Math.min(12, want.length())))) {
                    setText(box, captionText);
                    ignoreUntil = System.currentTimeMillis() + 700L;
                    return;
                } else if (got.length() < (want.length() * 9) / 10) {
                    setText(box, "");
                    twoPartText = captionText;
                    captionText = "";
                    ignoreUntil = System.currentTimeMillis() + 700L;
                    return;
                }
            }
        }
        if (!click(send)) {
            return;
        }
        if (needPreview) {
            getSharedPreferences("wa_send", 0).edit().putInt("mode3", modeNow).apply();
        }
        if (needPreview && twoPartText != null) {
            final String text = twoPartText;
            twoPartText = null;
            photoSent = true;
            needPreview = false;
            handler.removeCallbacks(watchRunnable);
            ignoreUntil = System.currentTimeMillis() + 3500L;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    startWatch();
                    openTextChat(lastNum, text, p);
                    poll();
                }
            }, 1800L);
            return;
        }
        long id = armedId;
        String stage = armedStage;
        resetQueueState();
        result = 1;
        handler.removeCallbacks(watchRunnable);
        SendNotes.set(this, lastNum, "");
        deleteCard();
        if (id >= 0) {
            DBHelper db = new DBHelper(getApplicationContext());
            try {
                if ("4".equals(stage) || stage.startsWith("P")) {
                    db.markReminded(id);
                } else {
                    db.markStageSent(id, stage);
                }
            } finally {
                db.close();
            }
        }
        Toast.makeText(getApplicationContext(), "मैसेज भेज दिया गया", Toast.LENGTH_SHORT).show();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                closeWhatsApp();
            }
        }, BEFORE_BACK_MS);
    }

    private static String plain(String t) {
        return t.replaceAll("\\s+", "");
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) {
            return null;
        }
        if (n.isEditable()) {
            return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findEditable(n.getChild(i), depth + 1);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private void setText(AccessibilityNodeInfo n, String text) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfoCompat.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    private void openTextChat(String num, String text, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)));
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            fail("WhatsApp नहीं खुला");
        }
    }

    private boolean handleNotOnWhatsApp(AccessibilityNodeInfo root) {
        if (!hasNotOnWhatsAppText(root, 0)) {
            return false;
        }
        AccessibilityNodeInfo cancel = null;
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId("android:id/button2");
        if (l != null && !l.isEmpty()) {
            cancel = l.get(0);
        }
        if (cancel == null) {
            List<AccessibilityNodeInfo> t = root.findAccessibilityNodeInfosByText("Cancel");
            if (t != null && !t.isEmpty()) {
                cancel = t.get(0);
            }
        }
        if (cancel != null) {
            click(cancel);
        }
        long id = armedId;
        resetQueueState();
        result = 3;
        notOnWa = lastNum;
        SendNotes.set(this, lastNum, "यह नंबर WhatsApp पर नहीं है");
        handler.removeCallbacks(watchRunnable);
        if (id >= 0) {
            DBHelper db = new DBHelper(getApplicationContext());
            try {
                db.markNotOnWhatsApp(id);
            } finally {
                db.close();
            }
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                closeWhatsApp();
            }
        }, 800L);
        return true;
    }

    private boolean hasNotOnWhatsAppText(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) {
            return false;
        }
        CharSequence t = n.getText();
        if (t != null && !n.isEditable()) {
            String s = t.toString().toLowerCase(Locale.ROOT);
            if (s.contains("invite to whatsapp")
                || ((s.contains("on whatsapp") && (s.contains("isn") || s.contains("not")))
                || s.contains("whatsapp पर नहीं")
                || s.contains("व्हाट्सएप पर नहीं")
                || s.contains("व्हाट्सऐप पर नहीं"))) {
                return true;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            if (hasNotOnWhatsAppText(n.getChild(i), depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private AccessibilityNodeInfo findSend(AccessibilityNodeInfo root, String pkg) {
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(pkg + ":id/send");
        if (l != null && !l.isEmpty()) {
            return l.get(0);
        }
        return findByDesc(root, 0);
    }

    private AccessibilityNodeInfo findByDesc(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) {
            return null;
        }
        CharSequence d = n.getContentDescription();
        if (d != null) {
            String s = d.toString().trim();
            if (s.equalsIgnoreCase("Send") || s.equals("भेजें")) {
                return n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findByDesc(n.getChild(i), depth + 1);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; i < 4 && x != null; i++) {
            if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
            x = x.getParent();
        }
        return false;
    }

    private void closeWhatsApp() {
        handler.removeCallbacks(watchRunnable);
        handler.removeCallbacks(closeStep2Runnable);
        handler.removeCallbacks(returnToAppRunnable);
        pressBackIfWhatsApp();
        handler.postDelayed(closeStep2Runnable, BETWEEN_BACK_MS);
    }

    private void pressBackIfWhatsApp() {
        if (!appVisible) {
            performGlobalAction(GLOBAL_ACTION_BACK);
        }
    }

    private void returnToApp() {
        this.backTries = 0;
        tryReturn();
    }

    private void tryReturn() {
        if (appVisible) {
            return;
        }
        try {
            Class<?> target = returnTo;
            Intent i = target != null
                ? new Intent(this, target)
                : getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            }
        } catch (Exception ignored) {
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!appVisible && backTries < 3) {
                    backTries++;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            tryReturn();
                        }
                    }, BETWEEN_BACK_MS);
                }
            }
        }, 1200L);
    }

    @Override
    public void onInterrupt() {
        resetQueueState();
    }
}
