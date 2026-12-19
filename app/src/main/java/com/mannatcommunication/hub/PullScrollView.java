package com.mannatcommunication.hub;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.ScrollView;

/** ScrollView जिस पर (सबसे ऊपर होने पर) नीचे खींचने (swipe down) से onPullDown चलता है - बटन / टेक्स्ट पर से खींचो तब भी */
public class PullScrollView extends ScrollView {
    public Runnable onPullDown;
    private float downX, downY;
    private boolean fired = false;

    public PullScrollView(Context c) { super(c); }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        float dp = getResources().getDisplayMetrics().density;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getRawX();
                downY = ev.getRawY();
                fired = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getRawY() - downY, dx = ev.getRawX() - downX;
                if (!fired && onPullDown != null && !canScrollVertically(-1) && dy > 110 * dp && dy > Math.abs(dx) * 2f) {
                    fired = true;
                    onPullDown.run();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }
}
