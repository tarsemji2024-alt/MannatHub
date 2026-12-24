package com.mannatcommunication.hub;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Truecaller के लिए सुरक्षित, user-controlled handoff.
 * यह class Truecaller की private screen/data को Accessibility से scrape नहीं करती.
 * उपयोगकर्ता Truecaller में नाम स्वयं जाँचता है; पुष्टि किया हुआ नाम saveConfirmedName() को दिया जा सकता है.
 */
final class NameSearch {
    private NameSearch() { }

    interface Listener {
        void onProgress(int done, int total, String number, String name, int found);
        void onFinished(boolean ok, String message, int found, int total);
    }

    static final String TC = "com.truecaller";
    static volatile String lastDump = "";
    static final List<String[]> foundList = new ArrayList<>();
    private static volatile boolean running;
    private static Listener listener;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean isRunning() { return running; }
    static void setListener(Listener l) { listener = l; }

    /** Truecaller को foreground में खोलता है; कोई स्वतः स्क्रीन-पढ़ाई या bulk extraction नहीं करता. */
    static boolean start(Context ctx, Class<?> back, List<String> numbers, Listener l) {
        if (running) return false;
        Set<String> valid = new HashSet<>();
        for (String n : numbers) {
            String d = PhoneBookStore.normMobile(n);
            if (d.length() == 10) valid.add(d);
        }
        if (valid.isEmpty()) return false;
        foundList.clear();
        listener = l;
        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(TC);
        if (launch == null) return false;
        try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launch);
        } catch (Exception e) {
            lastDump = "Truecaller नहीं खुल पाया: " + e.getClass().getSimpleName();
            return false;
        }
        lastDump = "Truecaller में नाम उपयोगकर्ता स्वयं जाँचे और पुष्टि करे. ऐप Truecaller की स्क्रीन से निजी जानकारी स्वतः नहीं पढ़ता.";
        final Listener target = listener;
        MAIN.post(() -> {
            if (target != null) target.onFinished(false,
                    "Truecaller खुल गया है। नाम स्वयं जाँचें; पुष्टि किया हुआ नाम MannatHub में जोड़ें।",
                    0, valid.size());
        });
        return true;
    }

    static void cancel() {
        running = false;
        Listener l = listener;
        if (l != null) l.onFinished(false, "रोक दिया गया", 0, 0);
    }

    /**
     * उपयोगकर्ता द्वारा पुष्टि किए गए नाम/नंबर को marked temporary contact बनाकर
     * PhoneBook में verify करता है और फिर केवल उसी marked raw contact को हटाता है.
     */
    static boolean saveConfirmedName(Context ctx, String number, String confirmedName) {
        String name = PhoneBookStore.safe(confirmedName);
        String mobile = PhoneBookStore.safe(number);
        if (name.isEmpty() || PhoneBookStore.normMobile(mobile).length() != 10) return false;
        PhoneBookStore store = new PhoneBookStore(ctx);
        if (!store.createTemporaryAndroidContact(name, mobile)) return false;
        store.syncAndDeleteMarkedTemporaryContacts();
        for (PhoneBookStore.Contact c : store.all()) {
            if (PhoneBookStore.normMobile(c.mobile).equals(PhoneBookStore.normMobile(mobile))
                    && PhoneBookStore.safe(c.name).equalsIgnoreCase(name)) return true;
        }
        return false;
    }
}
