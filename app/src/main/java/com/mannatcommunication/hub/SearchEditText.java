package com.mannatcommunication.hub;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.widget.EditText;

/** EditText जो Back दबने की ख़बर कीबोर्ड से पहले देता है (ताकि "एक Back = लिखना बंद, स्कैनर वापस" हो सके) */
public class SearchEditText extends EditText {
    public interface BackListener { void onBack(); }

    private BackListener backListener;

    public SearchEditText(Context c) { super(c); }
    public SearchEditText(Context c, AttributeSet a) { super(c, a); }
    public SearchEditText(Context c, AttributeSet a, int s) { super(c, a, s); }

    public void setBackListener(BackListener l) { backListener = l; }

    @Override
    public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && backListener != null) {
            backListener.onBack();
        }
        return super.onKeyPreIme(keyCode, event);
    }
}
