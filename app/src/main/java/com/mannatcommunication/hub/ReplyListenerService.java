package com.mannatcommunication.hub;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;

/**
 * WhatsApp की नोटिफ़िकेशन पढ़ता है। भेजने वाला अगर Red Data / Jio का ग्राहक निकले तो उसका रिप्लाई सेव करता है
 * और "फलाने का रिप्लाई आया" की सूचना देता है। बाक़ी सब (घर-परिवार, ग्रुप, अनजान) चुपचाप छोड़ देता है।
 */
public class ReplyListenerService extends NotificationListenerService {

    private static final String CHANNEL = "wa_replies";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Exception ignored) { }
    }

    private void handle(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!"com.whatsapp".equals(pkg) && !"com.whatsapp.w4b".equals(pkg)) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Bundle ex = n.extras;
        if (ex == null) return;
        CharSequence tt = ex.getCharSequence(Notification.EXTRA_TITLE);
        String title = tt == null ? "" : tt.toString().trim();
        if (title.isEmpty() || title.equalsIgnoreCase("WhatsApp") || title.equalsIgnoreCase("WhatsApp Business")) return;

        // इस नोटिफ़िकेशन के (मैसेज, समय)
        ArrayList<Object[]> msgs = new ArrayList<>();
        Parcelable[] ms = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (ms != null) {
            for (Parcelable p : ms) {
                if (!(p instanceof Bundle)) continue;
                Bundle b = (Bundle) p;
                CharSequence tx = b.getCharSequence("text");
                if (tx != null) msgs.add(new Object[]{tx.toString(), b.getLong("time", sbn.getPostTime())});
            }
        }
        if (msgs.isEmpty()) {
            CharSequence tx = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (tx != null) msgs.add(new Object[]{tx.toString(), sbn.getPostTime()});
        }
        if (msgs.isEmpty()) return;

        String[] who = ReplyStore.resolve(getApplicationContext(), title);
        if (who == null) return;                                       // हमारा ग्राहक नहीं
        for (Object[] m : msgs) {
            String text = ((String) m[0]).trim();
            if (text.isEmpty() || text.matches("\\d+ (new )?messages?.*") || text.startsWith("Checking for new messages")) continue;
            long time = (Long) m[1];
            if (ReplyStore.add(getApplicationContext(), who[0], who[1], who[2], text, time)) notifyReply(who[0], text);
        }
    }

    // "फलाने का रिप्लाई आया" - हमारी अपनी सूचना (दबाने पर रिप्लाई की सूची खुलती है)
    private void notifyReply(String name, String text) {
        Context c = getApplicationContext();
        if (android.os.Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "ग्राहकों के रिप्लाई", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(c, RepliesActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 7, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder nb = android.os.Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        nb.setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("💬 " + name + " का रिप्लाई आया")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true);
        nm.notify((int) (System.currentTimeMillis() % 100000) + 1000, nb.build());
    }
}
