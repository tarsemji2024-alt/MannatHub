package com.mannatcommunication.hub;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** WhatsApp Replies: एक लाइन में हेडर + Clear, बिना हिंट, और नीचे तक गोल कोनों वाले डिब्बे में सभी रिप्लाई */
public class RepliesActivity extends Activity {

    private LinearLayout list;
    private LinearLayout banners;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable round(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundBorder(int fill, int strokeColor, int strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        return v;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(0xFF0F1020);
        screen.setPadding(dp(16), dp(28), dp(16), dp(20));

        // एक ही लाइन में: WhatsApp Replies + Clear (बिना तीर और आइकन के)
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = text("WhatsApp Replies", 22, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView clear = text("Clear", 14, 0xFFFF6B81, true);
        clear.setSingleLine(true);
        clear.setPadding(dp(12), dp(6), dp(4), dp(6));
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("सारे रिप्लाई मिटाएँ?")
                .setPositiveButton("मिटाओ", (d, w) -> { ReplyStore.clear(this); render(); })
                .setNegativeButton("Cancel", null).show());
        head.addView(clear);
        screen.addView(head);

        // ऊपर से नीचे तक गोल कोनों वाली लाइनिंग वाला पूरा डिब्बा
        ScrollView boxScroll = new ScrollView(this);
        boxScroll.setFillViewport(true);
        boxScroll.setBackground(roundBorder(0xFF141629, 0xFF6C5CE7, 2, 22));
        boxScroll.setClipToOutline(true);
        boxScroll.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);

        LinearLayout boxInner = new LinearLayout(this);
        boxInner.setOrientation(LinearLayout.VERTICAL);
        boxInner.setPadding(dp(12), dp(12), dp(12), dp(16));
        boxScroll.addView(boxInner);

        banners = new LinearLayout(this);
        banners.setOrientation(LinearLayout.VERTICAL);
        boxInner.addView(banners);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        boxInner.addView(list);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        boxLp.topMargin = dp(12);
        screen.addView(boxScroll, boxLp);

        setContentView(screen);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        ReplyStore.markAllRead(this);
    }

    private boolean listenerEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (flat == null) return false;
        ComponentName me = new ComponentName(this, ReplyListenerService.class);
        for (String s : flat.split(":")) {
            ComponentName c = ComponentName.unflattenFromString(s);
            if (c != null && c.equals(me)) return true;
        }
        return false;
    }

    private TextView banner(String msg, final Runnable onTap) {
        TextView t = text(msg, 13, 0xFFFFB74D, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(12), dp(12), dp(12));
        t.setBackground(round(0xFF3A2A10, 16));
        t.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        banners.addView(t, lp);
        return t;
    }

    private void render() {
        banners.removeAllViews();
        if (!listenerEnabled()) {
            banner("⚠ Notification Access बंद है — रिप्लाई पकड़ने के लिए यहाँ दबाकर \"Mannat - WhatsApp Replies\" चालू कीजिए", () -> {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Exception e) { Toast.makeText(this, "Settings नहीं खुली", Toast.LENGTH_SHORT).show(); }
            });
        }
        boolean needContacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED;
        boolean needNotif = android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
        if (needContacts || needNotif) {
            banner("⚠ अनुमति दें: Contacts और Notifications", () -> {
                ArrayList<String> p = new ArrayList<>();
                if (needContacts) p.add(Manifest.permission.READ_CONTACTS);
                if (needNotif) p.add(Manifest.permission.POST_NOTIFICATIONS);
                requestPermissions(p.toArray(new String[0]), 31);
            });
        }

        list.removeAllViews();
        JSONArray a = ReplyStore.all(this);
        if (a.length() == 0) {
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) list.addView(card(o), cardLp());
        }
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        return lp;
    }

    private View card(final JSONObject o) {
        final long id = o.optLong("id");
        final String mark = o.optString("mark");
        final String number = o.optString("number");
        boolean red = "Red Data".equals(o.optString("source"));
        int accent = red ? 0xFFFF3B6B : 0xFF3D7BFF;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = roundBorder(0xFF1B1C30, (accent & 0x00FFFFFF) | 0x99000000, 2, 22);
        card.setBackground(g);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(o.optString("name"), 20, Color.WHITE, true);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        if (o.optBoolean("unread")) {
            TextView nw = text("NEW", 11, Color.WHITE, true);
            nw.setPadding(dp(8), dp(2), dp(8), dp(2));
            nw.setBackground(round(0xFF2ECC71, 10));
            top.addView(nw);
        }
        card.addView(top);

        TextView meta = text(o.optString("source") + "  •  "
                + new SimpleDateFormat("dd-MM  HH:mm", Locale.US).format(new Date(o.optLong("time"))), 12, accent, true);
        card.addView(meta);

        TextView msg = text(o.optString("text"), 16, 0xFFE6E8FF, false);
        msg.setPadding(dp(12), dp(10), dp(12), dp(10));
        msg.setBackground(round(0xFF242640, 14));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = dp(10);
        card.addView(msg, mp);

        LinearLayout marks = new LinearLayout(this);
        marks.setOrientation(LinearLayout.HORIZONTAL);
        marks.addView(markBtn("✅ लगवाना है", "yes", mark, 0xFF2ECC71, id), mbp());
        marks.addView(markBtn("❌ नहीं", "no", mark, 0xFFFF4D6D, id), mbp());
        marks.addView(markBtn("⏳ बाद में", "later", mark, 0xFFFFB020, id), mbp());
        LinearLayout.LayoutParams mk = new LinearLayout.LayoutParams(-1, -2);
        mk.topMargin = dp(10);
        card.addView(marks, mk);

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        TextView chat = text("💬 चैट खोलें", 14, 0xFF6BE3A0, true);
        chat.setPadding(0, dp(10), dp(22), 0);
        chat.setOnClickListener(v -> openChat(number));
        acts.addView(chat);
        TextView del = text("🗑 हटाएँ", 14, 0xFFFF6B81, true);
        del.setPadding(0, dp(10), 0, 0);
        del.setOnClickListener(v -> { ReplyStore.delete(this, id); render(); });
        acts.addView(del);
        card.addView(acts);
        return card;
    }

    private LinearLayout.LayoutParams mbp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.rightMargin = dp(6);
        return lp;
    }

    private TextView markBtn(String label, final String value, String current, int color, final long id) {
        final boolean on = value.equals(current);
        TextView t = text(label, 12, on ? Color.WHITE : color, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), dp(9), dp(4), dp(9));
        GradientDrawable g = roundBorder(on ? color : ((color & 0x00FFFFFF) | 0x22000000), color, 1, 14);
        t.setBackground(g);
        t.setOnClickListener(v -> { ReplyStore.setMark(this, id, on ? "" : value); render(); });
        return t;
    }

    private void openChat(String number) {
        if (TextUtils.isEmpty(number)) {
            Toast.makeText(this, "इस ग्राहक का सही नंबर नहीं मिला", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri u = Uri.parse("https://wa.me/" + number);
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, u);
                i.setPackage(pkg);
                startActivity(i);
                return;
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "WhatsApp नहीं मिला", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        render();
    }
}
