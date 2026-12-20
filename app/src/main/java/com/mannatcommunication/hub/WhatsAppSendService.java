package com.mannatcommunication.hub;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * WhatsApp ऑटो-सेंड सर्विस (सिंगल, क्लीन वर्ज़न):
 * - ClipData + FLAG_GRANT_READ_URI_PERMISSION के साथ ACTION_SEND
 * - 'jid' हटाया गया ताकि WhatsApp सीधे प्रीव्यू में न अटके
 * - mode 0 (pasteImageIntoChat) को डिफ़ॉल्ट से हटाकर सीधे {1, 2} मोड
 */
public class WhatsAppSendService extends AccessibilityService {

    public static volatile int result = 0; // 0=wait, 1=sent, 2=fail, 3=not on WA, 4=photo sent text pending
    public static volatile String notOnWa = null;
    private static volatile String lastNum = "";
    public static volatile boolean appVisible = false;
    public static volatile Class<?> returnTo = null;

    private static volatile WhatsAppSendService instance;
    private static volatile boolean armed = false;
    private static volatile long armedId = -1;
    private static volatile String armedStage = "4";
    private static volatile String armedNum = "";
    private static final long WAIT_MS = 45000;
    private static volatile boolean armedCaption = false;
    private static volatile String twoPartText = null;
    private static volatile long ignoreUntil = 0;

    public static volatile String failReason = "";
    private static volatile boolean preparing = false;
    private static final long CHAT_WAIT_MS = 15000;
    private static volatile boolean needPreview = false;
    private static volatile String captionText = "";
    private static volatile boolean photoSent = false;
    private static volatile boolean sendWaitLogged = false;
    private static volatile int attempt = 0;

    private static final long BEFORE_BACK_MS = 1500;
    private static final long BETWEEN_BACK_MS = 900;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int backTries = 0;

    public static void arm(long customerId) { arm(customerId, "4"); }
    public static void arm(long customerId, String stage) { arm(customerId, stage, ""); }

    public static void arm(long customerId, String stage, String num) {
        armedNum = num == null ? "" : num;
        lastNum = armedNum;
        notOnWa = null;
        needPreview = false;
        photoSent = false;
        sendWaitLogged = false;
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
        if (s != null) s.handler.post(s::startWatch);
    }

    public static boolean send(long id, String stage, String num, String text) {
        sendImage = null;
        return sendInternal(id, stage, num, text);
    }

    public static boolean sendCard(long id, String stage, String num, File card) {
        sendImage = card;
        boolean ok = sendInternal(id, stage, num, "");
        if (!ok) deleteCard();
        return ok;
    }

    public static boolean launchCard(Context ctx, String num, File card) {
        sendImage = card;
        return launchPhoto(ctx, num, "");
    }

    private static volatile File sendImage = null;

    private static File imageFor(Context c) {
        File f = sendImage;
        return (f != null && f.exists()) ? f : OfferPhoto.file(c);
    }

    private static void deleteCard() {
        File f = sendImage;
        sendImage = null;
        try { if (f != null && f.getName().startsWith("card_")) f.delete(); } catch (Exception ignored) { }
    }

    private static boolean sendInternal(long id, String stage, String num, String text) {
        final WhatsAppSendService s = instance;
        if (TextUtils.isEmpty(SendDiagnostics.currentId()) && s != null) SendDiagnostics.start(s, "WhatsApp", num);
        if (s == null) { SendDiagnostics.fail(null, "Accessibility service", "WhatsApp Accessibility Service is not connected"); return false; }
        if (imageFor(s) == null) { SendDiagnostics.fail(s, "Card image", "Card image file is missing"); return false; }
        SendDiagnostics.step(s, "Accessibility service", "SUCCESS", "Service connected");
        SendDiagnostics.step(s, "Open WhatsApp chat", "RUNNING", "Opening chat for " + num);
        arm(id, stage, num);
        captionText = text == null ? "" : text.trim();
        needPreview = true;
        preparing = true;
        final String pkg = s.openChatScreen(num);
        if (pkg == null) { SendDiagnostics.fail(s, "Open WhatsApp chat", "WhatsApp and WhatsApp Business could not be opened"); disarm(); return false; }
        SendDiagnostics.step(s, "Open WhatsApp chat", "SUCCESS", "Opened package " + pkg);
        s.handler.post(() -> {
            s.startWatch();
            s.handler.postDelayed(() -> s.waitForChat(num, pkg, System.currentTimeMillis() + CHAT_WAIT_MS), 1500);
        });
        return true;
    }

    private String openChatScreen(String num) {
        for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num));
                i.setPackage(p);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return p;
            } catch (Exception ignored) { }
        }
        return null;
    }

    private void waitForChat(String num, String pkg, long until) {
        if (!preparing || !armed) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null && pkg.contentEquals(root.getPackageName())) {
            List<AccessibilityNodeInfo> entry = root.findAccessibilityNodeInfosByViewId(pkg + ":id/entry");
            boolean late = System.currentTimeMillis() > until - CHAT_WAIT_MS + 3500;
            if ((entry != null && !entry.isEmpty()) || (late && findEditable(root, 0) != null)) {
                SendDiagnostics.step(this, "Find customer chat", "SUCCESS", "WhatsApp chat input detected");
                sharePhotoToChat(num, pkg);
                return;
            }
            if (handleNotOnWhatsApp(root)) { preparing = false; return; }
        }
        if (System.currentTimeMillis() > until) {
            SendDiagnostics.step(this, "Find customer chat", "FAIL", "Chat input not detected within " + CHAT_WAIT_MS + " ms");
            fail("चैट नहीं खुली");
            return;
        }
        handler.postDelayed(() -> waitForChat(num, pkg, until), 500);
    }

    private static volatile String fullText = "";
    private static volatile String triedModes = "";
    private static volatile int modeNow = 1;
    private int[] order = {1, 2};
    private int orderIdx = 0;
    private static final String[] MODE_NAME = {"चैट में फ़ोटो paste", "फ़ोटो+कैप्शन शेयर", "पहले फ़ोटो फिर मैसेज"};

    private void sharePhotoToChat(final String num, final String pkg) {
        preparing = false;
        SendDiagnostics.step(this, "Prepare card for chat", "SUCCESS", "WhatsApp chat is ready; preparing image share");
        fullText = captionText;
        triedModes = "";
        order = new int[]{1, 2}; // mode 0 (pasteImageIntoChat) skipped
        orderIdx = 0;
        nextMode(num, pkg);
    }

    private void nextMode(final String num, final String pkg) {
        if (orderIdx >= order.length) {
            fail("फ़ोटो चैट में नहीं जा सकी (आज़माए गए तरीके: " + triedModes + ")");
            return;
        }
        final int mode = order[orderIdx++];
        SendDiagnostics.step(this, "Attach card", "RUNNING", "Trying " + MODE_NAME[mode]);
        modeNow = mode;
        triedModes += (triedModes.isEmpty() ? "" : ", ") + MODE_NAME[mode];
        captionText = fullText;
        twoPartText = null;
        ignoreUntil = System.currentTimeMillis() + 1200;
        startWatch();
        boolean ok;
        if (mode == 1) {
            ok = launch(this, num, fullText, pkg);
        } else {
            twoPartText = fullText;
            captionText = "";
            ok = launch(this, num, "", pkg);
        }
        if (!ok) {
            SendDiagnostics.step(this, "Attach card", "FAIL", MODE_NAME[mode] + " could not start");
            nextMode(num, pkg);
            return;
        }
        SendDiagnostics.step(this, "Attach card", "SUCCESS", MODE_NAME[mode] + " started; waiting for preview");
        poll();
        final int mine = orderIdx;
        handler.postDelayed(() -> {
            if (!armed || result != 0 || !needPreview || photoSent || orderIdx != mine) return;
            nextMode(num, pkg);
        }, 9000);
    }

    private void poll() {
        handler.postDelayed(() -> {
            if (!armed || result != 0) return;
            scan();
            if (armed && result == 0) poll();
        }, 800);
    }

    private void fail(String why) {
        boolean half = photoSent;
        armed = false;
        armedId = -1;
        preparing = false;
        failReason = half ? "फ़ोटो गई, मैसेज नहीं गया" : why;
        if (sendWaitLogged) SendDiagnostics.step(this, "Find Send button", "FAIL", "Timed out before WhatsApp exposed a usable Send button");
        SendDiagnostics.fail(this, half ? "Send message" : "WhatsApp send pipeline", failReason);
        result = half ? 4 : 2;
        SendNotes.set(this, lastNum, failReason);
        copyReport(why);
        handler.removeCallbacksAndMessages(null);
        closeWhatsApp();
    }

    private void copyReport(String why) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            String screen = root == null ? "(स्क्रीन नहीं मिली)" : TcHistory.dump(root);
            String rep = "SEND FAIL: " + why + "\nmode tried: " + triedModes + "\nnum: " + lastNum
                    + "\ncaptionLen: " + fullText.length() + "\nandroid: " + android.os.Build.VERSION.SDK_INT
                    + " " + android.os.Build.MANUFACTURER + "\n---screen---\n" + screen;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("send-debug", rep));
            Toast.makeText(getApplicationContext(), "नहीं गया: " + why + "\n(डिटेल कॉपी हो गई, चैट में पेस्ट करके भेज दें)",
                    Toast.LENGTH_LONG).show();
        } catch (Exception ignored) { }
    }

    public static boolean launchPhoto(Context ctx, String num, String caption) {
        boolean ok = launch(ctx, num, caption, "com.whatsapp");
        if (!ok) ok = launch(ctx, num, caption, "com.whatsapp.w4b");
        if (!ok) SendDiagnostics.fail(ctx, "Open manual WhatsApp share", "Neither WhatsApp nor WhatsApp Business could open the share intent");
        else SendDiagnostics.finish(ctx, "AWAITING_MANUAL_SEND");
        return ok;
    }

    private static boolean launch(Context ctx, String num, String caption, String pkg) {
        File f = imageFor(ctx);
        if (f == null || !f.exists()) { SendDiagnostics.fail(ctx, "Attach card", "Card image file is missing"); return false; }
        SendDiagnostics.step(ctx, "Open manual WhatsApp share", "RUNNING", "Target package=" + pkg);
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(OfferPhoto.mime(f));
            i.setClipData(ClipData.newUri(ctx.getContentResolver(), "card", uri));
            i.putExtra(Intent.EXTRA_STREAM, uri);
            if (caption != null && !caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(i);
            SendDiagnostics.step(ctx, "Open WhatsApp share", "SUCCESS", "Share intent opened for " + pkg + "; waiting for WhatsApp preview");
            return true;
        } catch (Exception e) {
            SendDiagnostics.step(ctx, "Open manual WhatsApp share", "INFO", pkg + " failed: " + e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()));
            return false;
        }
    }

    public static boolean needPhoto(android.app.Activity a) {
        if (OfferPhoto.has(a)) return false;
        new android.app.AlertDialog.Builder(a)
                .setTitle("पहले फ़ोटो लगाओ")
                .setMessage("फ़ोटो चुनने के बाद दोबारा Send दबाइए।")
                .setPositiveButton("फ़ोटो चुनें", (d, w) -> a.startActivity(new Intent(a, OfferPhotoPickerActivity.class)))
                .setNegativeButton("Cancel", null)
                .show();
        return true;
    }

    public static void disarm() {
        armed = false;
        armedCaption = false;
        twoPartText = null;
        preparing = false;
        armedId = -1;
        final WhatsAppSendService s = instance;
        if (s != null) s.handler.post(() -> s.handler.removeCallbacksAndMessages(null));
    }

    public static void begin() { arm(-1, "4", ""); }
    public static void begin(String num) { arm(-1, "4", num); }
    public static void cancel() { disarm(); result = 0; }
    public static boolean isEnabled() { return instance != null; }

    private static long lastWarnAt = 0;

    public static void warnIfOff(final Context ctx) {
        if (ctx == null || isEnabled()) return;
        final Context app = ctx.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (isEnabled() || !isEnabled(app)) return;
                long now = System.currentTimeMillis();
                if (now - lastWarnAt < 10 * 60 * 1000L) return;
                lastWarnAt = now;
                Toast.makeText(app, "ऑटो-सेंड सेवा जुड़ी नहीं है: ऐप को Recent से हटाकर दोबारा खोलें, या Settings > Accessibility में बंद करके फिर चालू करें", Toast.LENGTH_LONG).show();
            } catch (Exception ignored) { }
        }, 2500);
    }

    static WhatsAppSendService live() { return instance; }

    public static boolean isEnabled(Context ctx) {
        if (instance != null) return true;
        String enabled = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName cn = new ComponentName(ctx, WhatsAppSendService.class);
        String full = cn.flattenToString();
        String shortName = cn.flattenToShortString();
        TextUtils.SimpleStringSplitter sp = new TextUtils.SimpleStringSplitter(':');
        sp.setString(enabled);
        while (sp.hasNext()) {
            String s = sp.next();
            if (s.equalsIgnoreCase(full) || s.equalsIgnoreCase(shortName)) return true;
        }
        return false;
    }

    private void startWatch() {
        handler.removeCallbacksAndMessages(null);
        backTries = 0;
        handler.postDelayed(() -> {
            if (armed && result == 0) fail(needPreview ? "WhatsApp ने फ़ोटो सीधे चैट में नहीं खोली" : "Send बटन नहीं मिला");
        }, WAIT_MS);
    }

    @Override protected void onServiceConnected() { super.onServiceConnected(); instance = this; }
    @Override public boolean onUnbind(Intent intent) { instance = null; return super.onUnbind(intent); }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (preparing || !armed || result != 0) return;
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;
        scan();
    }

    private void scan() {
        if (preparing || !armed || result != 0) return;
        if (System.currentTimeMillis() < ignoreUntil) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return;
        final String p = root.getPackageName().toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;
        if (!needPreview && handleNotOnWhatsApp(root)) return;
        AccessibilityNodeInfo send = findSend(root, p);
        if (send == null) {
            if (!sendWaitLogged) {
                sendWaitLogged = true;
                SendDiagnostics.step(this, "Find Send button", "RUNNING", "WhatsApp screen detected; waiting for Send control");
            }
            return;
        }

        if (needPreview) {
            List<AccessibilityNodeInfo> head = root.findAccessibilityNodeInfosByViewId(p + ":id/conversation_contact_name");
            if (head != null && !head.isEmpty()) return;
            if (!captionText.isEmpty()) {
                AccessibilityNodeInfo box = findEditable(root, 0);
                if (box == null) return;
                String have = box.getText() == null ? "" : box.getText().toString();
                String want = plain(captionText), got = plain(have);
                if (!got.startsWith(want.substring(0, Math.min(12, want.length())))) {
                    setText(box, captionText);
                    ignoreUntil = System.currentTimeMillis() + 700;
                    return;
                }
                if (got.length() < want.length() * 9 / 10) {
                    setText(box, "");
                    twoPartText = captionText;
                    captionText = "";
                    ignoreUntil = System.currentTimeMillis() + 700;
                    return;
                }
            }
        }

        SendDiagnostics.step(this, "Find Send button", "SUCCESS", "Send control located");
        if (!click(send)) { SendDiagnostics.step(this, "Press Send", "FAIL", "Accessibility click action was rejected"); return; }
        SendDiagnostics.step(this, "Press Send", "SUCCESS", "WhatsApp Send button was clicked");
        if (needPreview) getSharedPreferences("wa_send", MODE_PRIVATE).edit().putInt("mode3", modeNow).apply();
        if (needPreview && twoPartText != null) {
            final String text = twoPartText;
            twoPartText = null;
            photoSent = true;
            needPreview = false;
            handler.removeCallbacksAndMessages(null);
            ignoreUntil = System.currentTimeMillis() + 3500;
            handler.postDelayed(() -> {
                startWatch();
                openTextChat(lastNum, text, p);
                poll();
            }, 1800);
            return;
        }
        long id = armedId;
        String stage = armedStage;
        armed = false;
        armedId = -1;
        result = 1;
        SendDiagnostics.success(this, "Send result", "WhatsApp Send button clicked; accessibility flow completed");
        handler.removeCallbacksAndMessages(null);
        SendNotes.set(this, lastNum, "");
        deleteCard();
        if (id >= 0) {
            DBHelper db = new DBHelper(getApplicationContext());
            try {
                if ("4".equals(stage) || stage.startsWith("P")) db.markReminded(id);
                else db.markStageSent(id, stage);
            } finally { db.close(); }
        }
        Toast.makeText(getApplicationContext(), "मैसेज भेज दिया गया", Toast.LENGTH_SHORT).show();
        handler.postDelayed(this::closeWhatsApp, BEFORE_BACK_MS);
    }

    private static String plain(String t) { return t.replaceAll("\\s+", ""); }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) return null;
        if (n.isEditable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findEditable(n.getChild(i), depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private void setText(AccessibilityNodeInfo n, String text) {
        android.os.Bundle b = new android.os.Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    private void openTextChat(String num, String text, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)));
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            fail("WhatsApp नहीं खुला");
        }
    }

    private boolean handleNotOnWhatsApp(AccessibilityNodeInfo root) {
        if (!hasNotOnWhatsAppText(root, 0)) return false;
        AccessibilityNodeInfo cancel = null;
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId("android:id/button2");
        if (l != null && !l.isEmpty()) cancel = l.get(0);
        if (cancel == null) {
            List<AccessibilityNodeInfo> t = root.findAccessibilityNodeInfosByText("Cancel");
            if (t != null && !t.isEmpty()) cancel = t.get(0);
        }
        if (cancel != null) click(cancel);
        long id = armedId;
        armed = false;
        armedId = -1;
        result = 3;
        SendDiagnostics.fail(this, "Check WhatsApp number", SendNotes.NOT_ON_WA);
        notOnWa = lastNum;
        SendNotes.set(this, lastNum, SendNotes.NOT_ON_WA);
        handler.removeCallbacksAndMessages(null);
        if (id >= 0) {
            DBHelper db = new DBHelper(getApplicationContext());
            try { db.markNotOnWhatsApp(id); } finally { db.close(); }
        }
        handler.postDelayed(this::closeWhatsApp, 800);
        return true;
    }

    private boolean hasNotOnWhatsAppText(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) return false;
        CharSequence t = n.getText();
        if (t != null && !n.isEditable()) {
            String s = t.toString().toLowerCase(Locale.ROOT);
            if (s.contains("invite to whatsapp")) return true;
            if (s.contains("on whatsapp") && (s.contains("isn") || s.contains("not"))) return true;
            if (s.contains("whatsapp पर नहीं") || s.contains("व्हाट्सएप पर नहीं") || s.contains("व्हाट्सऐप पर नहीं")) return true;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            if (hasNotOnWhatsAppText(n.getChild(i), depth + 1)) return true;
        }
        return false;
    }

    private AccessibilityNodeInfo findSend(AccessibilityNodeInfo root, String pkg) {
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(pkg + ":id/send");
        if (l != null && !l.isEmpty()) return l.get(0);
        return findByDesc(root, 0);
    }

    private AccessibilityNodeInfo findByDesc(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 25) return null;
        CharSequence d = n.getContentDescription();
        if (d != null) {
            String s = d.toString().trim();
            if (s.equalsIgnoreCase("Send") || s.equals("भेजें")) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findByDesc(n.getChild(i), depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        for (int i = 0; i < 4 && x != null; i++) {
            if (x.isClickable() && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            x = x.getParent();
        }
        return false;
    }

    private void closeWhatsApp() {
        pressBackIfWhatsApp();
        handler.postDelayed(() -> {
            pressBackIfWhatsApp();
            handler.postDelayed(this::returnToApp, BETWEEN_BACK_MS);
        }, BETWEEN_BACK_MS);
    }

    private void pressBackIfWhatsApp() {
        if (!appVisible) performGlobalAction(GLOBAL_ACTION_BACK);
    }

    private void returnToApp() {
        backTries = 0;
        tryReturn();
    }

    private void tryReturn() {
        if (appVisible) return;
        try {
            Class<?> target = returnTo;
            Intent i = target != null ? new Intent(this, target)
                    : getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            }
        } catch (Exception ignored) { }
        handler.postDelayed(() -> {
            if (!appVisible && backTries < 3) {
                backTries++;
                performGlobalAction(GLOBAL_ACTION_BACK);
                handler.postDelayed(this::tryReturn, 900);
            }
        }, 1200);
    }

    @Override public void onInterrupt() { }
}
