package com.mannatcommunication.hub;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.List;

/** रोज़ सुबह बैकग्राउंड में चलकर देखता है किन कस्टमर को आज कोई महीने वाला मैसेज भेजना है */
public class ReminderWorker extends Worker {

    public ReminderWorker(@NonNull Context ctx, @NonNull WorkerParameters p) {
        super(ctx, p);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        DBHelper db = new DBHelper(ctx);
        List<String> lines = new ArrayList<>();
        int count = 0;
        try (Cursor c = db.getAllCustomers()) {
            // cursor order: id, name, mobile, location, address, odu, idu, stb, father, start_date, reminded, photo, stages
            while (c.moveToNext()) {
                String start = c.getString(9);
                String stage = Reminder.stageDue(start, c.getString(10), c.getString(12),
                        db.getPlanMonths(c.getLong(0)));
                if (stage != null) {
                    count++;
                    if (lines.size() < 8) {
                        String name = c.getString(1) == null ? "" : c.getString(1);
                        lines.add(name + " (" + Reminder.stageShort(stage) + ")");
                    }
                }
            }
        } finally {
            db.close();
        }
        if (count > 0) notifyDue(ctx, count, lines);
        return Result.success();
    }

    private void notifyDue(Context ctx, int count, List<String> lines) {
        String ch = "due_reminder";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(ch, "मैसेज रिमाइंडर",
                    NotificationManager.IMPORTANCE_HIGH);
            ctx.getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
        Intent i = new Intent(ctx, JioActivity.class);
        i.putExtra("open_due", true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append("\n");
        if (count > lines.size()) sb.append("…");

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, ch)
                .setSmallIcon(R.drawable.jio_ic_bell)
                .setContentTitle("मैसेज भेजने हैं: " + count + " कस्टमर")
                .setContentText("मैसेज भेजने के लिए दबाएँ")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(sb.toString().trim()))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH);
        try {
            NotificationManagerCompat nm = NotificationManagerCompat.from(ctx);
            if (nm.areNotificationsEnabled()) nm.notify(4001, b.build());
        } catch (SecurityException ignored) { }
    }
}
