package com.mannatcommunication.hub;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/** मैसेज एडिटर में जुड़ने वाली पट्टी: ऑफ़र फ़ोटो चुनो / हटाओ */
public class OfferPhotoRow extends LinearLayout {
    private final TextView status;
    private final TextView remove;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    public OfferPhotoRow(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setPadding(0, dp(14), 0, dp(6));

        TextView title = new TextView(c);
        title.setText("🖼  मैसेज के साथ फ़ोटो (JPG / PNG)");
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        addView(title);

        status = new TextView(c);
        status.setTextSize(13);
        addView(status);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(HORIZONTAL);
        actions.setPadding(0, dp(6), 0, 0);
        TextView pick = new TextView(c);
        pick.setText("📂 फ़ोटो चुनें");
        pick.setTextSize(15);
        pick.setTextColor(0xFF6B5CE7);
        pick.setPadding(0, dp(6), dp(24), dp(6));
        pick.setOnClickListener(v -> getContext().startActivity(new Intent(getContext(), OfferPhotoPickerActivity.class)));
        actions.addView(pick);
        remove = new TextView(c);
        remove.setText("🗑 हटाएँ");
        remove.setTextSize(15);
        remove.setTextColor(0xFFE0425A);
        remove.setPadding(0, dp(6), 0, dp(6));
        remove.setOnClickListener(v -> { OfferPhoto.remove(getContext()); refresh(); });
        actions.addView(remove);
        addView(actions);
        refresh();
    }

    private void refresh() {
        File f = OfferPhoto.file(getContext());
        if (f == null) {
            status.setText("कोई फ़ोटो नहीं है — सिर्फ़ मैसेज जाएगा");
            remove.setVisibility(GONE);
        } else {
            status.setText("✔ फ़ोटो लगी है (" + Math.max(1, f.length() / 1024) + " KB) — हर मैसेज के बाद अपने-आप जाएगी "
                    + "(ऑटो-सेंड चालू हो तब)");
            remove.setVisibility(VISIBLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refresh();          // गैलरी से लौटने पर नई फ़ोटो की स्थिति दिखे
    }
}
