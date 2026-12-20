package com.mannatcommunication.hub;

import android.content.Context;
import android.widget.Toast;
import java.io.File;

final class JioActivitySenderPatch {
    private JioActivitySenderPatch() {
    }

    static boolean dispatchCard(Context ctx, long id, String stage, String num, File card, boolean auto) {
        if (card == null || !card.exists()) {
            Toast.makeText(ctx, "कार्ड नहीं बन पाया (फ़ोटो जाँचें)", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (auto) {
            WhatsAppSendService.exitManualMode();
            boolean ok = WhatsAppSendService.sendCard(id, stage, num, card);
            if (!ok) {
                Toast.makeText(ctx, "WhatsApp नहीं खुला", Toast.LENGTH_SHORT).show();
            }
            return ok;
        }
        WhatsAppSendService.enterManualMode();
        boolean ok = WhatsAppSendService.launchCard(ctx, num, card);
        if (!ok) {
            WhatsAppSendService.exitManualMode();
            Toast.makeText(ctx, "WhatsApp नहीं खुला", Toast.LENGTH_SHORT).show();
        }
        return ok;
    }
}
