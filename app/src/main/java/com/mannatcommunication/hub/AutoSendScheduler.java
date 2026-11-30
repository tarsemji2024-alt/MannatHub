package com.mannatcommunication.hub;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Calendar;

/** रोज़ तय समय (शुरू में 8:00) पर ऑटो-सेंड का अलार्म लगाता है */
public final class AutoSendScheduler {
    static final String PREFS = "auto_send";

    private AutoSendScheduler() { }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    public static int hour(Context c) { return prefs(c).getInt("hour", 8); }
    public static int minute(Context c) { return prefs(c).getInt("minute", 0); }
    public static int gapSeconds(Context c) { return prefs(c).getInt("gap", 10); }
    public static int limitMinutes(Context c) { return prefs(c).getInt("minutes", 30); }

    /** जाँच के लिए: कुछ सेकंड बाद एक बार अलार्म (रोज़ वाले अलार्म को नहीं छेड़ता) */
    public static void testIn(Context ctx, int seconds) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(ctx, AutoSendReceiver.class);
            i.putExtra("test", true);
            PendingIntent fire = PendingIntent.getBroadcast(ctx, 79, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent show = PendingIntent.getActivity(ctx, 78,
                    new Intent(ctx, JioActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(System.currentTimeMillis() + seconds * 1000L, show), fire);
        } catch (Exception ignored) { }
    }

    /** अलार्म फिर से लगाओ (या बंद हो तो हटाओ): ऐप खुलने, फ़ोन रीस्टार्ट और हर अलार्म के बाद बुलाओ */
    public static void schedule(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            PendingIntent fire = PendingIntent.getBroadcast(ctx, 77,
                    new Intent(ctx, AutoSendReceiver.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (am == null) return;
            if (!isEnabled(ctx)) {
                am.cancel(fire);
                return;
            }
            Calendar now = Calendar.getInstance();
            Calendar next = Calendar.getInstance();
            next.set(Calendar.HOUR_OF_DAY, hour(ctx));
            next.set(Calendar.MINUTE, minute(ctx));
            next.set(Calendar.SECOND, 0);
            next.set(Calendar.MILLISECOND, 0);
            if (!next.after(now)) next.add(Calendar.DAY_OF_YEAR, 1);
            PendingIntent show = PendingIntent.getActivity(ctx, 78,
                    new Intent(ctx, JioActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            // setAlarmClock: ठीक समय पर चलता है, Doze में भी, और अलग अनुमति नहीं माँगता
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(next.getTimeInMillis(), show), fire);
        } catch (Exception ignored) { }
    }
}
