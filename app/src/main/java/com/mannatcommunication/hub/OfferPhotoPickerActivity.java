package com.mannatcommunication.hub;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Hub Settings से एक common WhatsApp JPG / PNG फ़ोटो चुनवाकर सेव करती है और तुरंत बंद हो जाती है */
public class OfferPhotoPickerActivity extends Activity {
    private static final int REQ = 8801;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        if (!OfferPhoto.has(this)) { pick(); return; }

        // फ़ोटो पहले से सेव है: दिखाओ और पूछो
        android.widget.ImageView img = new android.widget.ImageView(this);
        android.graphics.BitmapFactory.Options opt = new android.graphics.BitmapFactory.Options();
        opt.inSampleSize = 4;
        img.setImageBitmap(android.graphics.BitmapFactory.decodeFile(OfferPhoto.file(this).getPath(), opt));
        img.setAdjustViewBounds(true);
        img.setMaxHeight((int) (300 * getResources().getDisplayMetrics().density));
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("✅ फ़ोटो पहले से सेव है")
                .setView(img)
                .setPositiveButton("बदलें", (d, w) -> pick())
                .setNegativeButton("रहने दें", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg", "image/png"});
        try {
            startActivityForResult(Intent.createChooser(i, "WhatsApp Common Photo चुनिए"), REQ);
        } catch (Exception e) {
            Toast.makeText(this, "Gallery could not be opened", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                OfferPhoto.saveFrom(this, data.getData());
                Toast.makeText(this, "फ़ोटो सेव हो गई", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "फ़ोटो सेव नहीं हुई: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
        finish();
    }
}
