package com.mannatcommunication.hub;

import android.os.SystemClock;
import android.view.MotionEvent;

/**
 * "2 बार स्वाइप डाउन": सबसे ऊपर होने पर नीचे खींचना, और 2 सेकंड के अंदर फिर से नीचे खींचना = action (स्कैनर)।
 * पहली बार खींचने पर कुछ नहीं होता, सिर्फ़ याद रखा जाता है। हर touch event पर onTouch() बुलाओ।
 */
final class DoubleSwipe {
    private static final long WINDOW_MS = 2000;

    private final Runnable action;
    private float downX, downY;
    private boolean armed = false, fired = false;
    private long firstAt = 0;

    private final boolean single;          // true: एक ही बार नीचे खींचने पर action

    DoubleSwipe(Runnable action) { this(action, false); }

    DoubleSwipe(Runnable action, boolean single) { this.action = action; this.single = single; }

    /** startOk: यह touch स्वाइप वाली जगह से शुरू हुआ; atTop: सूची / पन्ना सबसे ऊपर है; thresholdPx: कितना खींचना गिना जाए */
    void onTouch(MotionEvent ev, boolean startOk, boolean atTop, float thresholdPx) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getRawX();
                downY = ev.getRawY();
                fired = false;
                armed = startOk;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!armed || fired || !atTop) break;
                float dy = ev.getRawY() - downY, dx = ev.getRawX() - downX;
                if (dy > thresholdPx && dy > Math.abs(dx) * 2f) {
                    fired = true;
                    long now = SystemClock.uptimeMillis();
                    if (single || (firstAt != 0 && now - firstAt <= WINDOW_MS)) {
                        firstAt = 0;
                        action.run();
                    } else {
                        firstAt = now;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                armed = false;
                break;
            default:
                break;
        }
    }
}
