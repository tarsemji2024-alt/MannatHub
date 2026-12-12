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
    private static final int CAPTION_MAX = 4096; // FIX: WhatsApp caption ab lamba allow karta hai, 1000 bahut kam tha

    private static final long BEFORE_BACK_MS = 1500;  // मैसेज जाने का इंतज़ार
    private static final long BETWEEN_BACK_MS = 900;  // दो Back के बीच का अंतर

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int backTries = 0;
    private boolean photoArmed = false;                 // फ़ोटो वाली स्क्रीन पर "भेजें" का इंतज़ार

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
        armedCaption = false;
        twoPartText = null;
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
        // FIX: Caption ko kabhi khali MAT karo, chahe kitna bhi lamba ho.
        // Pehle yahan CAPTION_MAX (1000) se lamba caption hone par cap = "" kar diya jata tha,
        // isliye pehle photo akeli jati thi, phir poora message alag se jata tha (2 message).
        // Ab caption jaisa hai waisa hi photo ke saath ek hi bubble me jayega.
        // twoPartText ko hamesha null rakho - doosra message kabhi mat bhejo.
        twoPartText = null;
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
        if (!armed || result != 0) return;
        if (System.currentTimeMillis() < ignoreUntil) return;
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!p.equals("com.whatsapp") && !p.equals("com.whatsapp.w4b")) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        if (handleNotOnWhatsApp(root)) return;       // "यह नंबर WhatsApp पर नहीं है" वाला डायलॉग
        AccessibilityNodeInfo send = findSend(root, p);
        if (send == null) return;

        if (click(send)) {
            // FIX: twoPartText wala doosra message ab kabhi mat bhejo. Pehle yahan photo ke baad
            // poora text alag se wa.me se bheja jata tha, isliye 2 message bante the.
            final boolean captionSent = armedCaption;
            long id = armedId;
            String stage = armedStage;
            armed = false;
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
            Toast.makeText(getApplicationContext(), "मैसेज भेज दिया गया", Toast.LENGTH_SHORT).show();
            final String num = armedNum;
            // FIX: Message ke baad alag se photo MAT bhejo. Pehle yahan !captionSent hone par photo alag se bheji jati thi,
            // isliye 'pehle message, phir photo' wale 2 message bante the. Ab photo sirf caption ke saath ek hi baar jayegi.
            if (false && !captionSent && OfferPhoto.has(getApplicationContext()) && num != null && !num.isEmpty()) {
                // मैसेज जाने दो, फिर उसी चैट में ऑफ़र फ़ोटो भेजो
                final String wp = p;
                handler.postDelayed(() -> startPhotoSend(num, wp), 1800);
            } else {
                // मैसेज जाने दो, फिर 2 बार Back दबाकर WhatsApp बंद करो, फिर ऐप पर वापस
                handler.postDelayed(this::closeWhatsApp, BEFORE_BACK_MS);
            }
        }
    }

    private void openTextChat(String num, String text, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)));
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            armed = false;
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
                if (photoArmed) { photoArmed = false; closeWhatsApp(); }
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
            handler.postDelayed(this::closeWhatsApp, 2500);   // फ़ोटो अपलोड होने का थोड़ा समय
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
