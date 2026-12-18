package com.mannatcommunication.hub;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

/** तय समय पर चलता है: अगले दिन का अलार्म लगाता है, और भेजने लायक कस्टमर हों तो ऐप खोलने वाली सूचना देता है */
public class AutoSendReceiver extends BroadcastReceiver {
    static final int NOTIF_ID = 4002;
    static final String ACTION_NO = "com.mannatcommunication.hub.AUTO_SEND_NO";

    // चुपचाप वाली सूचना (आवाज़ नहीं): सिर्फ़ यह बताने को कि अलार्म चला
    private void postInfo(Context ctx, String title, String text) {
        String ch = "auto_send_info";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel nc = new NotificationChannel(ch, "ऑटो-सेंड जानकारी", NotificationManager.IMPORTANCE_LOW);
            ctx.getSystemService(NotificationManager.class).createNotificationChannel(nc);
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, ch)
                .setSmallIcon(R.drawable.jio_ic_bell)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        try {
            NotificationManagerCompat nm = NotificationManagerCompat.from(ctx);
            if (nm.areNotificationsEnabled()) nm.notify(NOTIF_ID + 1, b.build());
        } catch (SecurityException ignored) { }
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent != null && ACTION_NO.equals(intent.getAction())) {   // "नहीं" बटन: सूचना हटा दो
            NotificationManagerCompat.from(ctx).cancel(NOTIF_ID);
            return;
        }
        boolean test = intent != null && intent.getBooleanExtra("test", false);
        if (!test) {
            AutoSendScheduler.schedule(ctx);             // कल का अलार्म
            if (!AutoSendScheduler.isEnabled(ctx)) return;
        }

        int count = 0;
        DBHelper db = new DBHelper(ctx);
        try (Cursor c = db.getAllCustomers()) {
            while (c.moveToNext()) {
                if (Reminder.stageDue(c.getString(9), c.getString(10), c.getString(12),
                        db.getPlanMonths(c.getLong(0))) != null
                        && Reminder.waNumber(c.getString(2)) != null) count++;
            }
        } catch (Exception ignored) {
        } finally {
            db.close();
        }
        if (count == 0) {                                // कोई बाक़ी नहीं: फिर भी बताओ कि अलार्म चला
            postInfo(ctx, test ? "टेस्ट: अलार्म ठीक चल रहा है ✅" : "ऑटो-सेंड: आज कोई मैसेज नहीं भेजना",
                    test ? "अभी कोई कस्टमर बाक़ी नहीं है, पर अलार्म और नोटिफ़िकेशन ठीक काम कर रहे हैं"
                            : "आज किसी कस्टमर का मैसेज बाक़ी नहीं है");
            return;
        }

        Intent open = new Intent(ctx, JioActivity.class);
        open.putExtra("auto_send", true);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent yes = new Intent(ctx, JioActivity.class);
        yes.putExtra("auto_send", true);
        yes.putExtra("auto_yes", true);
        yes.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent yesPi = PendingIntent.getActivity(ctx, 3, yes,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent no = new Intent(ctx, AutoSendReceiver.class).setAction(ACTION_NO);
        PendingIntent noPi = PendingIntent.getBroadcast(ctx, 4, no,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String ch = "auto_send";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel nc = new NotificationChannel(ch, "ऑटो-सेंड", NotificationManager.IMPORTANCE_HIGH);
            ctx.getSystemService(NotificationManager.class).createNotificationChannel(nc);
        }
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, ch)
                .setSmallIcon(R.drawable.jio_ic_bell)
                .setContentTitle(!WhatsAppSendService.isEnabled(ctx) ? "⚠ ऐक्सेसिबिलिटी बंद है"
                        : (test ? "टेस्ट: मैसेज भेजें?" : "मैसेज भेजें?"))
                .setContentText(!WhatsAppSendService.isEnabled(ctx)
                        ? count + " कस्टमर को मैसेज जाना है, पर ऐक्सेसिबिलिटी बंद है। दबाकर चालू करें"
                        : count + " कस्टमर को आज मैसेज जाना है")
                .addAction(0, "हाँ, भेजें", yesPi)
                .addAction(0, "नहीं", noPi)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)           // लॉक स्क्रीन पर स्क्रीन जलाकर ऐप खोलता है
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_MAX);
        try {
            NotificationManagerCompat nm = NotificationManagerCompat.from(ctx);
            if (nm.areNotificationsEnabled()) nm.notify(NOTIF_ID, b.build());
        } catch (SecurityException ignored) { }
        try {                                            // जहाँ अनुमति हो वहाँ सीधे भी खोलने की कोशिश
            ctx.startActivity(open);
        } catch (Exception ignored) { }
    }
}
