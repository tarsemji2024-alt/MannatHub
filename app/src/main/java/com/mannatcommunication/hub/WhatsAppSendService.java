package com.mannatcommunication.hub;

import android.accessibilityservice.AccessibilityService;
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
 * WhatsApp का "भेजें" बटन दबाता है, लेकिन सिर्फ़ तब जब मैसेज इसी ऐप से शुरू किया गया हो
 * (arm() के बाद 25 सेकंड तक)। बाक़ी समय यह कुछ नहीं करता।
 *
 * मैसेज जाने के बाद: 2 बार Back दबाकर WhatsApp बंद करता है, फिर ऐप को सामने ले आता है।
 * अगर नंबर WhatsApp पर नहीं है तो वह डायलॉग Cancel करके यही करता है।
 *
 * Jio और Red Data दोनों इसे इस्तेमाल करते हैं: arm()/disarm() (Jio), begin()/cancel() (Red Data), isEnabled(), result, appVisible
 */
public class WhatsAppSendService extends AccessibilityService {

    /** 0 = इंतज़ार, 1 = भेजें दब गया, 2 = भेजें बटन नहीं मिला (समय पूरा), 3 = नंबर WhatsApp पर नहीं है */
    public static volatile int result = 0;
    /** WhatsApp पर न मिला नंबर (स्क्रीन इसे पढ़कर मैसेज दिखाती है) */
    public static volatile String notOnWa = null;
    private static volatile String lastNum = "";
    /** MainActivity onResume/onPause में सेट करती है: ऐप अभी स्क्रीन पर है या नहीं */
    public static volatile boolean appVisible = false;
    /** जो स्क्रीन (Red Data / Jio) अभी चल रही है: मैसेज जाने के बाद WhatsApp से वापस इसी पर आना है */
    public static volatile Class<?> returnTo = null;

    private static volatile WhatsAppSendService instance;
    private static volatile boolean armed = false;
    private static volatile long armedId = -1;
    private static volatile String armedStage = "4";
    private static volatile String armedNum = "";      // इसी नंबर पर मैसेज के बाद ऑफ़र फ़ोटो जाएगी
    private static final long WAIT_MS = 25000;
    /** true = फ़ोटो और मैसेज एक ही WhatsApp मैसेज (फ़ोटो ऊपर, कैप्शन नीचे) में जा रहे हैं, अलग से फ़ोटो नहीं जाएगी */
    private static volatile boolean armedCaption = false;
    /** कैप्शन बहुत लंबा हो तो: पहले फ़ोटो जाती है, फिर यह पूरा मैसेज अलग से */
    private static volatile String twoPartText = null;
    private static volatile long ignoreUntil = 0;
    private static final int CAPTION_MAX = 4096;

    /** फ़ेल होने का कारण (result = 2 होने पर) */
    public static volatile String failReason = "";
    private static volatile String fallbackText = null;   // फ़ोटो+कैप्शन न जा सके तो पहले यह मैसेज, फिर फ़ोटो
    private static volatile boolean preparing = false;    // बिना सेव नंबर की चैट खुलने का इंतज़ार
    private static volatile boolean reportPhotoFail = false;
    private static final long CHAT_WAIT_MS = 10000;
    private static final long PHOTO_WAIT_MS = 10000;

    private static final long BEFORE_BACK_MS = 3000;  // मैसेज जाने का इंतज़ार
    private static final long BETWEEN_BACK_MS = 1000;  // दो Back के बीच का अंतर

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int backTries = 0;
    private boolean photoArmed = false;                 // फ़ोटो वाली स्क्रीन पर "भेजें" का इंतज़ार
    private static volatile String followUpTextAfterPhoto = null;
    private static volatile String followUpNumAfterPhoto = "";
    private static volatile String followUpWaPkg = "com.whatsapp";

    /** हर कस्टमर का WhatsApp खोलने से ठीक पहले बुलाओ */
    public static void arm(long customerId) {
        arm(customerId, "4");
    }

    /** stage: "1", "2", "3", "P4" या "4" - कौन-सा मैसेज भेजा जा रहा है */
    public static void arm(long customerId, String stage) {
        arm(customerId, stage, "");
    }

    /** num: ग्राहक का WhatsApp नंबर (91 के साथ) - ऑफ़र फ़ोटो मैसेज के बाद इसी चैट में जाएगी */
    public static void arm(long customerId, String stage, String num) {
        armedNum = num == null ? "" : num;
        lastNum = armedNum;
        notOnWa = null;
        armedCaption = false;
        twoPartText = null;
        fallbackText = null;
        preparing = false;
        reportPhotoFail = false;
        failReason = "";
        followUpTextAfterPhoto = null;
        followUpNumAfterPhoto = "";
        if (instance != null) instance.photoArmed = false;
        armedStage = stage == null ? "4" : stage;
        armedId = customerId;
        armed = true;
        result = 0;
        final WhatsAppSendService s = instance;
        if (s != null) s.handler.post(s::startWatch);
    }

    /** फ़ोटो + कैप्शन वाले मैसेज के लिए arm (भेजें दबते ही कस्टमर का स्टेटस भी दर्ज होगा) */
    public static void armCaption(long customerId, String stage, String num) {
        arm(customerId, stage, num);
        armedCaption = true;
    }

    /** Red Data / Phone Book: begin() के बाद बताओ कि इस बार फ़ोटो कैप्शन के साथ जा रही है */
    public static void useCaption() { armedCaption = true; }

    /**
     * बिना सेव नंबर के लिए: पहले wa.me से चैट खोलो, चैट खुलने पर उसी में फ़ोटो + कैप्शन भेजो।
     * auto = true हो तो पहले begin() बुलाया होना चाहिए। false लौटे तो WhatsApp नहीं खुला।
     */
    public static boolean startPhoto(String num, String caption, boolean auto) {
        final WhatsAppSendService s = instance;
        if (s == null || !s.openChatScreen(num)) return false;
        lastNum = num;
        notOnWa = null;
        preparing = true;
        reportPhotoFail = auto;
        if (auto) armedCaption = true;
        s.handler.post(() -> {
            s.handler.removeCallbacksAndMessages(null);
            s.waitForChat(num, caption, auto, System.currentTimeMillis() + CHAT_WAIT_MS, true);
        });
        return true;
    }

    /** Manual भेजना (बिना फ़ोटो): चैट खोलो और देखो कि नंबर WhatsApp पर है या नहीं; Send आप खुद दबाएँगे */
    public static boolean watchText(String num, String text) {
        final WhatsAppSendService s = instance;
        if (s == null) return false;
        disarm();
        lastNum = num;
        notOnWa = null;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            s.startActivity(i);
        } catch (Exception e) {
            return false;
        }
        s.handler.post(() -> {
            preparing = true;
            s.waitForChat(num, text, false, System.currentTimeMillis() + CHAT_WAIT_MS, false);
        });
        return true;
    }

    private boolean openChatScreen(String num) {
        for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num));
                i.setPackage(p);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ignored) { }
        }
        return false;
    }

    private void waitForChat(String num, String caption, boolean auto, long until, boolean photo) {
        if (!preparing) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null) {
            String p = root.getPackageName().toString();
            if (p.equals("com.whatsapp") || p.equals("com.whatsapp.w4b")) {
                if (handleNotOnWhatsApp(root)) { preparing = false; return; }
                List<AccessibilityNodeInfo> entry = root.findAccessibilityNodeInfosByViewId(p + ":id/entry");
                if (entry != null && !entry.isEmpty()) {
                    preparing = false;
                    if (photo) sharePhotoToChat(num, caption, auto);
                    return;
                }
            }
        }
        if (System.currentTimeMillis() > until) {
            preparing = false;
            if (auto) fail("चैट नहीं खुली");
            return;
        }
        handler.postDelayed(() -> waitForChat(num, caption, auto, until, photo), 500);
    }

    private void sharePhotoToChat(String num, String caption, boolean auto) {
        ignoreUntil = System.currentTimeMillis() + 1500;   // पुरानी स्क्रीन का बटन न दबे
        if (auto) startWatch();
        if (!launchPhoto(this, num, caption)) {
            if (auto) fail("फ़ोटो नहीं खुली");
            return;
        }
        if (!auto) return;
        fallbackText = caption;
        handler.postDelayed(this::scan, 1600);
        handler.postDelayed(this::scan, 3500);
        // Send बटन न मिले (WhatsApp ने चैट की जगह सूची खोल दी): पहले मैसेज, फिर फ़ोटो
        handler.postDelayed(() -> {
            final String text = fallbackText;
            if (!armed || result != 0 || text == null) return;
            fallbackText = null;
            twoPartText = null;
            armedCaption = false;
            ignoreUntil = System.currentTimeMillis() + 1500;
            startWatch();
            openTextChat(num, text, "com.whatsapp");
            if (!armed) return;
            handler.postDelayed(this::scan, 2000);
        }, PHOTO_WAIT_MS);
    }

    private void fail(String why) {
        armed = false;
        armedId = -1;
        preparing = false;
        fallbackText = null;
        twoPartText = null;
        failReason = why;
        result = 2;
        handler.removeCallbacksAndMessages(null);
        closeWhatsApp();
    }

    /** उसी ग्राहक की चैट में फ़ोटो खोलो और कैप्शन में मैसेज रखो. लंबा कैप्शन (armed होने पर) दो हिस्सों में जाता है */
    public static boolean launchPhoto(Context ctx, String num, String caption) {
        File f = OfferPhoto.file(ctx);
        if (f == null || !f.exists()) return false;
        Uri uri;
        try {
            uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
        } catch (Exception e) {
            return false;
        }
        String cap = caption == null ? "" : caption;
        if (armed && armedCaption && cap.length() > CAPTION_MAX) {
            twoPartText = cap;
            cap = "";
        }
        for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(OfferPhoto.mime(f));
                i.putExtra(Intent.EXTRA_STREAM, uri);
                if (!cap.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, cap);
                i.putExtra("jid", num + "@s.whatsapp.net");     // सीधे इसी ग्राहक की चैट में
                i.setPackage(p);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ctx.grantUriPermission(p, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ctx.startActivity(i);
                return true;
            } catch (Exception ignored) { }
        }
        twoPartText = null;
        return false;
    }

    public static void disarm() {
        armed = false;
        armedCaption = false;
        twoPartText = null;
        fallbackText = null;
        preparing = false;
        armedId = -1;
        final WhatsAppSendService s = instance;
        if (s != null) s.handler.post(() -> s.handler.removeCallbacksAndMessages(null));
    }

    /** Red Data स्क्रीन के पुराने नाम: begin() / cancel() / isEnabled() */
    public static void begin() { arm(-1, "4", ""); }

    public static void begin(String num) { arm(-1, "4", num); }

    public static void cancel() {
        disarm();
        result = 0;
    }

    public static boolean isEnabled() { return instance != null; }

/** Accessibility सेवा बंद या रुकी हो तो सूचना दिखाने के लिए */
    public static void warnIfOff(Context ctx) {
        if (ctx == null || isEnabled()) return;
        try {
            if (isEnabled(ctx)) {
                Toast.makeText(ctx, "WhatsApp ऑटो-सेंड सर्विस रुकी हुई है: Settings > Accessibility में बंद करके फिर चालू करें", Toast.LENGTH_LONG).show();
            }
        } catch (Exception ignored) { }
    }


    /** चालू सर्विस (नाम-सर्च इसी से Truecaller की स्क्रीन पढ़ता है); बंद हो तो null */
    static WhatsAppSendService live() { return instance; }

    public static boolean isEnabled(Context ctx) {
        if (instance != null) return true;
        String enabled = Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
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
            if (armed && result == 0) {      // भेजें बटन नहीं मिला: ऐप पर लौट जाओ
                armed = false;
                armedId = -1;
                preparing = false;
                failReason = "Send बटन नहीं मिला";
                result = 2;
                returnToApp();
            }
        }, WAIT_MS);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (photoArmed) { handlePhotoEvent(e); return; }
        if (preparing || !armed || result != 0) return;
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;
        scan();
    }

    private void scan() {
        if (preparing || photoArmed || !armed || result != 0) return;
        if (System.currentTimeMillis() < ignoreUntil) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return;
        final String p = root.getPackageName().toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;
        if (handleNotOnWhatsApp(root)) return;       // "यह नंबर WhatsApp पर नहीं है" वाला डायलॉग
        AccessibilityNodeInfo send = findSend(root, p);
        if (send == null) return;

        if (click(send)) {
            fallbackText = null;
            twoPartText = null;
            final boolean captionSent = armedCaption;
            long id = armedId;
            String stage = armedStage;
            armed = false;
            armedCaption = false;
            armedId = -1;
            result = 1;
            handler.removeCallbacksAndMessages(null);
            if (id >= 0) {
                DBHelper db = new DBHelper(getApplicationContext());
                try {
                    if ("4".equals(stage)) db.markReminded(id);
                    else db.markStageSent(id, stage);
                } finally { db.close(); }
            }
            Toast.makeText(getApplicationContext(),
                    captionSent ? "फ़ोटो व मैसेज भेज दिया गया" : "मैसेज भेज दिया गया",
                    Toast.LENGTH_SHORT).show();
            if (followUpTextAfterPhoto != null && !followUpTextAfterPhoto.isEmpty() && !followUpNumAfterPhoto.isEmpty()) {
                final String nextTxt = followUpTextAfterPhoto;
                final String nextNum = followUpNumAfterPhoto;
                final String nextPkg = followUpWaPkg;
                followUpTextAfterPhoto = null;
                followUpNumAfterPhoto = "";
                handler.postDelayed(() -> sendFollowUpText(nextNum, nextTxt, nextPkg), 1200);
            } else {
                handler.postDelayed(this::closeWhatsApp, BEFORE_BACK_MS);
            }
        }
    }

    /** पहले फ़ोटो भेजने के बाद उसी नंबर पर मैसेज अलग से भेजने के लिए सेट करें */
    public static void armPhotoThenText(long customerId, String stage, String num, String text) {
        arm(customerId, stage, num);
        followUpTextAfterPhoto = text == null ? "" : text;
        followUpNumAfterPhoto = num == null ? "" : num;
        followUpWaPkg = "com.whatsapp";
    }

    private void sendFollowUpText(String num, String text, String pkg) {
        armed = true;
        result = 0;
        ignoreUntil = System.currentTimeMillis() + 900;
        openTextChat(num, text, pkg);
        handler.postDelayed(this::scan, 1400);
        handler.postDelayed(this::scan, 2800);
    }

    private void openTextChat(String num, String text, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)));
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
            } catch (Exception first) {
                i.setPackage("com.whatsapp.w4b");
                startActivity(i);
            }
        } catch (Exception ex) {
            armed = false;
            failReason = "WhatsApp नहीं खुला";
            result = 2;
            returnToApp();
        }
    }

    // ---------- मैसेज के बाद ऑफ़र फ़ोटो: उसी चैट में खुलवाकर "भेजें" दबाना ----------
    private void startPhotoSend(String num, String waPkg) {
        try {
            File f = OfferPhoto.file(getApplicationContext());
            if (f == null) { closeWhatsApp(); return; }
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    getApplicationContext(), getPackageName() + ".fileprovider", f);
            grantUriPermission(waPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(OfferPhoto.mime(f));
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra("jid", num + "@s.whatsapp.net");        // सीधे इसी ग्राहक की चैट में
            i.setPackage(waPkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            photoArmed = true;
            startActivity(i);
            // 20 सेकंड में "भेजें" न मिला तो बाहर निकल आओ
            handler.postDelayed(() -> {
                if (photoArmed) {
                    photoArmed = false;
                    if (reportPhotoFail) result = 4;      // मैसेज गया, फ़ोटो नहीं
                    closeWhatsApp();
                }
            }, 20000);
        } catch (Exception ex) {
            photoArmed = false;
            closeWhatsApp();
        }
    }

    private void handlePhotoEvent(AccessibilityEvent e) {
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        AccessibilityNodeInfo send = findSend(root, p);
        if (send == null) return;
        if (click(send)) {
            photoArmed = false;
            handler.removeCallbacksAndMessages(null);
            Toast.makeText(getApplicationContext(), "फ़ोटो भेज दी गई", Toast.LENGTH_SHORT).show();
            if (followUpTextAfterPhoto != null && !followUpTextAfterPhoto.isEmpty() && !followUpNumAfterPhoto.isEmpty()) {
                final String nextTxt = followUpTextAfterPhoto;
                final String nextNum = followUpNumAfterPhoto;
                final String nextPkg = followUpWaPkg;
                followUpTextAfterPhoto = null;
                followUpNumAfterPhoto = "";
                handler.postDelayed(() -> sendFollowUpText(nextNum, nextTxt, nextPkg), 1500);
            } else {
                handler.postDelayed(this::closeWhatsApp, 2500);
            }
        }
    }

    // "The phone number ... isn't on WhatsApp" डायलॉग: Cancel दबाओ, फिर Back से बाहर निकलकर ऐप पर लौटो
    private boolean handleNotOnWhatsApp(AccessibilityNodeInfo root) {
        if (!hasNotOnWhatsAppText(root, 0)) return false;
        AccessibilityNodeInfo cancel = null;
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId("android:id/button2");
        if (l != null && !l.isEmpty()) cancel = l.get(0);
        if (cancel == null) {
            List<AccessibilityNodeInfo> t = root.findAccessibilityNodeInfosByText("Cancel");
            if (t != null && !t.isEmpty()) cancel = t.get(0);
        }
        if (cancel != null) click(cancel);            // न दबे तो भी नीचे के Back डायलॉग हटा देंगे
        long id = armedId;
        armed = false;
        armedId = -1;
        result = 3;
        notOnWa = lastNum;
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
        if (t != null) {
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

    // ---------- भेजने के बाद: 2 बार Back, फिर ऐप ----------
    private void closeWhatsApp() {
        pressBackIfWhatsApp();                       // पहला Back (कीबोर्ड / चैट)
        handler.postDelayed(() -> {
            pressBackIfWhatsApp();                   // दूसरा Back (WhatsApp बंद)
            handler.postDelayed(this::returnToApp, BETWEEN_BACK_MS);   // अब ऐप सामने लाओ
        }, BETWEEN_BACK_MS);
    }

    /** Back सिर्फ़ तब दबाओ जब हमारा ऐप सामने न हो, ताकि अपने ऐप में Back न लगे */
    private void pressBackIfWhatsApp() {
        if (!appVisible) performGlobalAction(GLOBAL_ACTION_BACK);
    }

    // ---------- WhatsApp से वापस ऐप पर ----------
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
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            }
        } catch (Exception ignored) { }
        // ऐप फिर भी सामने नहीं आया तो बैक दबाओ (ऐप स्क्रीन पर हो तो कभी बैक नहीं दबता)
        handler.postDelayed(() -> {
            if (!appVisible && backTries < 3) {
                backTries++;
                performGlobalAction(GLOBAL_ACTION_BACK);
                handler.postDelayed(this::tryReturn, 900);
            }
        }, 1200);
    }

    @Override
    public void onInterrupt() { }
}
