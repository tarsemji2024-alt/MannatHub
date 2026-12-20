package com.mannatcommunication.hub;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/** Persistent per-attempt WhatsApp diagnostics shared by Jio, Red Data and Phone Book. */
final class SendDiagnostics {
    static final String EXTRA_REPORT_ID = "diagnostic_report_id";
    private static final String PREF = "wa_diagnostics_v1";
    private static final String KEY_IDS = "ids";
    private static final String CHANNEL = "wa_send_diagnostics";
    private static volatile String currentId = "";
    private SendDiagnostics() {}

    static synchronized String start(Context context, String source, String number) {
        String id = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date()) + "_" + UUID.randomUUID().toString().substring(0, 6);
        JSONObject report = new JSONObject();
        try {
            report.put("id", id);
            report.put("source", source == null ? "Unknown" : source);
            report.put("number", number == null ? "" : number);
            report.put("started", System.currentTimeMillis());
            report.put("status", "IN_PROGRESS");
            report.put("events", new JSONArray());
        } catch (Exception ignored) {}
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("report_" + id, report.toString()).apply();
        String old = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_IDS, "");
        String ids = id + (TextUtils.isEmpty(old) ? "" : "\n" + old);
        String[] all = ids.split("\\n");
        StringBuilder keep = new StringBuilder();
        for (int i = 0; i < all.length && i < 100; i++) {
            if (all[i].trim().isEmpty()) continue;
            if (keep.length() > 0) keep.append('\n');
            keep.append(all[i]);
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_IDS, keep.toString()).apply();
        currentId = id;
        step(context, "Attempt started", "Started", "Source=" + source + ", number=" + mask(number));
        return id;
    }

    static String currentId() { return currentId; }

    static synchronized void step(Context context, String name, String status, String detail) {
        if (context == null || TextUtils.isEmpty(currentId)) return;
        append(context, currentId, name, status, detail);
    }

    static synchronized void step(Context context, String id, String name, String status, String detail) {
        if (context == null || TextUtils.isEmpty(id)) return;
        append(context, id, name, status, detail);
    }

    private static void append(Context c, String id, String name, String status, String detail) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONObject r = new JSONObject(p.getString("report_" + id, "{}"));
            JSONArray events = r.optJSONArray("events");
            if (events == null) events = new JSONArray();
            JSONObject e = new JSONObject();
            e.put("time", System.currentTimeMillis());
            e.put("step", name == null ? "Unknown" : name);
            e.put("status", status == null ? "INFO" : status);
            e.put("detail", detail == null ? "" : detail);
            events.put(e);
            r.put("events", events);
            if ("FAIL".equals(status)) r.put("status", "FAILED");
            else if ("SUCCESS".equals(status)) r.put("status", "SUCCESS");
            p.edit().putString("report_" + id, r.toString()).apply();
        } catch (Exception ignored) {}
    }

    static void success(Context c, String step, String detail) {
        step(c, step, "SUCCESS", detail);
        finish(c, "SUCCESS");
    }

    static void fail(Context c, String step, String reason) {
        step(c, step, "FAIL", reason);
        finish(c, "FAILED");
        notifyFailure(c, currentId, step, reason);
    }

    static synchronized void finish(Context c, String status) {
        if (c == null || TextUtils.isEmpty(currentId)) return;
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONObject r = new JSONObject(p.getString("report_" + currentId, "{}"));
            r.put("status", status);
            r.put("finished", System.currentTimeMillis());
            p.edit().putString("report_" + currentId, r.toString()).apply();
        } catch (Exception ignored) {}
    }

    static String report(Context c, String id) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("report_" + id, "");
    }

    static String[] ids(Context c) {
        String raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_IDS, "");
        return TextUtils.isEmpty(raw) ? new String[0] : raw.split("\\n");
    }

    static String title(Context c, String id) {
        try {
            JSONObject r = new JSONObject(report(c, id));
            return r.optString("source", "WhatsApp") + " • " + r.optString("number", "") + " • " + r.optString("status", "");
        } catch (Exception e) { return id; }
    }

    private static void notifyFailure(Context c, String id, String step, String reason) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "WhatsApp Send Diagnostics", NotificationManager.IMPORTANCE_HIGH));
            }
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
            Intent intent = new Intent(c, SendDiagnosticsActivity.class).putExtra(EXTRA_REPORT_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("WhatsApp भेजने में समस्या")
                    .setContentText(step + ": " + reason)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(step + "\n" + reason + "\nपूरी डायग्नोस्टिक रिपोर्ट खोलने के लिए दबाएँ।"))
                    .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(pi);
            NotificationManagerCompat.from(c).notify(id.hashCode(), b.build());
        } catch (Exception ignored) {}
    }

    private static String mask(String n) {
        if (n == null) return "";
        String d = n.replaceAll("[^0-9]", "");
        return d.length() <= 4 ? d : "••••••" + d.substring(d.length() - 4);
    }
}
