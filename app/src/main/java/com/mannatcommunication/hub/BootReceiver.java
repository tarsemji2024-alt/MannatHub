package com.mannatcommunication.hub;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** फ़ोन रीस्टार्ट होने के बाद अलार्म दोबारा लगाता है */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            AutoSendScheduler.schedule(ctx);
        }
    }
}
