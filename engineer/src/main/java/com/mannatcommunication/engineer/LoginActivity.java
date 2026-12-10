package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.firebase.firestore.FieldValue;

import java.util.HashMap;
import java.util.Map;

/** लॉगिन / नई प्रोफ़ाइल: नाम, गाँव या शहर, ईमेल, पासवर्ड। ईमेल सिर्फ़ लॉगिन के काम आता है, मालिक को नहीं दिखता */
public class LoginActivity extends Activity {

    private boolean signUp = false;
    private EditText eName, eVillage, eEmail, ePass;
    private LinearLayout profileBox;
    private TextView title, action, toggle, forgot;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Cloud.auth().getCurrentUser() != null) { goHome(); return; }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 22), Ui.dp(this, 60), Ui.dp(this, 22), Ui.dp(this, 30));
        sv.addView(root);

        TextView logo = Ui.text(this, "Mannat Engineer", 28, 0xFF8B7CFF, true);
        logo.setGravity(Gravity.CENTER);
        root.addView(logo);
        title = Ui.text(this, "", 16, Ui.MUTED, false);
        title.setGravity(Gravity.CENTER);
        root.addView(title, Ui.lp(this, -1, -2, 0, 6, 0, 24));

        profileBox = new LinearLayout(this);
        profileBox.setOrientation(LinearLayout.VERTICAL);
        profileBox.addView(label("आपका नाम"));
        eName = Ui.input(this, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        profileBox.addView(eName, Ui.lp(this, -1, -2, 0, 4, 0, 0));
        profileBox.addView(label("गाँव / शहर (आप कहाँ से हैं)"));
        eVillage = Ui.input(this, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        profileBox.addView(eVillage, Ui.lp(this, -1, -2, 0, 4, 0, 0));
        root.addView(profileBox);

        root.addView(label("ईमेल"));
        eEmail = Ui.input(this, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        root.addView(eEmail, Ui.lp(this, -1, -2, 0, 4, 0, 0));
        root.addView(label("पासवर्ड (कम से कम 6 अक्षर)"));
        ePass = Ui.input(this, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(ePass, Ui.lp(this, -1, -2, 0, 4, 0, 0));

        action = Ui.button(this, "", 0xFF6B5CE7);
        action.setOnClickListener(v -> submit());
        root.addView(action, Ui.lp(this, -1, -2, 0, 22, 0, 0));
        forgot = Ui.text(this, "पासवर्ड भूल गए? Reset करें", 14, 0xFFF59E0B, true);
        forgot.setGravity(Gravity.CENTER);
        forgot.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
        forgot.setOnClickListener(v -> resetPassword());
        root.addView(forgot);

        toggle = Ui.text(this, "", 15, 0xFF8B7CFF, true);
        toggle.setGravity(Gravity.CENTER);
        toggle.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 10));
        toggle.setOnClickListener(v -> { signUp = !signUp; render(); });
        root.addView(toggle);

        setContentView(sv);
        render();
    }

    private TextView label(String t) {
        TextView v = Ui.text(this, t, 12, Ui.MUTED, false);
        v.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, 0);
        return v;
    }

    private void render() {
        profileBox.setVisibility(signUp ? View.VISIBLE : View.GONE);
        title.setText(signUp ? "नई प्रोफ़ाइल बनाइए" : "लॉगिन कीजिए");
        action.setText(signUp ? "PROFILE बनाओ" : "LOGIN");
        forgot.setVisibility(signUp ? View.GONE : View.VISIBLE);
        toggle.setText(signUp ? "पहले से प्रोफ़ाइल है? Login करें" : "नए हैं? नई प्रोफ़ाइल बनाएँ");
    }

    private void fail(String msg) {
        action.setEnabled(true);
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("OK", null).show();
    }

    private void submit() {
        final String email = eEmail.getText().toString().trim();
        final String pass = ePass.getText().toString();
        final String name = eName.getText().toString().trim();
        final String village = eVillage.getText().toString().trim();
        if (email.isEmpty() || pass.length() < 6) { fail("ईमेल और कम से कम 6 अक्षर का पासवर्ड भरिए"); return; }
        if (signUp && (name.isEmpty() || village.isEmpty())) { fail("अपना नाम और गाँव / शहर भरिए"); return; }
        action.setEnabled(false);
        if (signUp) {
            Cloud.auth().createUserWithEmailAndPassword(email, pass)
                    .addOnSuccessListener(r -> {
                        String uid = Cloud.uid();
                        Map<String, Object> m = new HashMap<>();
                        m.put("name", name);
                        m.put("village", village);
                        m.put("email", email);
                        m.put("approved", false);                         // मालिक के मंज़ूर करने के बाद ही डेटा खुलेगा
                        m.put("createdAt", FieldValue.serverTimestamp());
                        Cloud.col("engineers").document(uid).set(m)
                                .addOnSuccessListener(x -> goHome())
                                .addOnFailureListener(e -> fail("प्रोफ़ाइल नहीं बनी: " + e.getMessage()));
                    })
                    .addOnFailureListener(e -> fail(e.getMessage()));
        } else {
            Cloud.auth().signInWithEmailAndPassword(email, pass)
                    .addOnSuccessListener(r -> goHome())
                    .addOnFailureListener(e -> fail(e.getMessage()));
        }
    }


    private void resetPassword() {
        String email = eEmail.getText().toString().trim();
        if (email.isEmpty()) {
            fail("पासवर्ड रीसेट करने के लिए पहले ऊपर अपनी ईमेल आईडी लिखिए।");
            return;
        }
        Cloud.auth().sendPasswordResetEmail(email)
                .addOnSuccessListener(x -> new AlertDialog.Builder(this)
                        .setTitle("रीसेट लिंक भेज दिया गया")
                        .setMessage("आपकी ईमेल (" + email + ") पर पासवर्ड बदलने का लिंक भेज दिया गया है। अपना Inbox या Spam फ़ोल्डर चेक करें।")
                        .setPositiveButton("OK", null)
                        .show())
                .addOnFailureListener(e -> fail("लिंक नहीं भेजा जा सका: " + e.getMessage()));
    }

    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }
}
