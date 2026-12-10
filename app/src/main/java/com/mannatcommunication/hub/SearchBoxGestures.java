package com.mannatcommunication.hub;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/**
 * सर्च बॉक्स का व्यवहार (Hub, Red Data, Jio तीनों में एक जैसा):
 *   एक टैप = लिखने का मोड (कीबोर्ड) - नाम, नंबर या सीरियल टाइप करने के लिए
 *   (स्कैनर अब "2 बार स्वाइप डाउन" से खुलता है)
 * लिखने का मोड ख़त्म होता है: एक Back दबाने पर, खाली बॉक्स में 8 सेकंड कुछ न लिखने पर, या दूसरी स्क्रीन से लौटने पर।
 * दूसरा Back = स्क्रीन / ऐप बंद।
 */
final class SearchBoxGestures {
    private static final long IDLE_MS = 8000;

    private final EditText et;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean typing = false;
    private Runnable idleEnd;

    static SearchBoxGestures attach(EditText et) {
        return new SearchBoxGestures(et);
    }

    private SearchBoxGestures(EditText e) {
        et = e;
        et.setOnTouchListener((v, ev) -> {
            if (typing) return false;                          // लिखते समय सामान्य टैप (कर्सर हिलाना)
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) startTyping();     // एक टैप = कीबोर्ड
            return true;
        });
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (typing) scheduleIdle(); }
        });
        et.setOnFocusChangeListener((v, has) -> { if (!has) typing = false; });
        if (et instanceof SearchEditText) {
            ((SearchEditText) et).setBackListener(() -> { if (typing) exitTyping(); });
        }
    }

    private void startTyping() {
        typing = true;
        et.requestFocus();
        InputMethodManager imm = (InputMethodManager) et.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT);
        scheduleIdle();
    }

    private void scheduleIdle() {
        if (idleEnd != null) h.removeCallbacks(idleEnd);
        idleEnd = () -> { if (typing && et.getText().length() == 0) exitTyping(); };
        h.postDelayed(idleEnd, IDLE_MS);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) et.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(et.getWindowToken(), 0);
    }

    /** लिखने का मोड बंद: कीबोर्ड हटाओ */
    void exitTyping() {
        typing = false;
        if (idleEnd != null) h.removeCallbacks(idleEnd);
        hideKeyboard();
        et.clearFocus();
    }

    /** Back दबने पर बुलाओ: लिखने का मोड चल रहा था तो उसे बंद करके true लौटाता है (तब स्क्रीन बंद नहीं होनी चाहिए) */
    boolean exitIfTyping() {
        if (!typing) return false;
        exitTyping();
        return true;
    }

    /** दूसरी स्क्रीन से लौटने / छोड़ने पर */
    void reset() {
        exitTyping();
    }
}
