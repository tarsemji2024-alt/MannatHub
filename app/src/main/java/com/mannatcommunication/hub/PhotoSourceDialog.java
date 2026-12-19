package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** "Choose photo from" वाला आधुनिक डायलॉग: Camera और Google Photos, दोनों आइकन के साथ */
public final class PhotoSourceDialog {

    private static final String PHOTOS_PKG = "com.google.android.apps.photos";

    private PhotoSourceDialog() { }

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static void show(final Activity a, final Runnable onCamera, final Runnable onPhotos) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(round(0xFF22233B, dp(a, 28)));
        root.setPadding(dp(a, 20), dp(a, 24), dp(a, 20), dp(a, 14));

        TextView title = new TextView(a);
        title.setText("Choose photo from");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(a, 18));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);

        // कैमरा: बैंगनी गोले में सफ़ेद कैमरा
        ImageView cam = new ImageView(a);
        cam.setImageResource(R.drawable.jio_ic_camera_modern);
        cam.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 20));
        cam.setBackground(oval(0xFF4B3FD6));
        View camCard = card(a, cam, "Camera", () -> { d.dismiss(); onCamera.run(); });

        // Google Photos: फ़ोन में असली ऐप हो तो उसका आइकन, नहीं तो बनाया हुआ चक्र
        View photosIcon = photosIcon(a);
        View photosCard = card(a, photosIcon, "Google Photos", () -> { d.dismiss(); onPhotos.run(); });

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp1.setMargins(0, 0, dp(a, 6), 0);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp2.setMargins(dp(a, 6), 0, 0, 0);
        row.addView(camCard, lp1);
        row.addView(photosCard, lp2);
        root.addView(row, new LinearLayout.LayoutParams(-1, -2));

        TextView cancel = new TextView(a);
        cancel.setText("Cancel");
        cancel.setTextColor(0xFF9A9AB8);
        cancel.setTextSize(17);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(a, 18), 0, dp(a, 6));
        cancel.setOnClickListener(v -> d.dismiss());
        root.addView(cancel, new LinearLayout.LayoutParams(-1, -2));

        d.setContentView(root);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private static View card(Context c, View icon, String label, final Runnable onClick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(round(0xFF2B2C4E, dp(c, 22)));
        card.setPadding(dp(c, 12), dp(c, 22), dp(c, 12), dp(c, 20));
        card.setClickable(true);
        card.setOnClickListener(v -> onClick.run());

        int size = dp(c, 76);
        card.addView(icon, new LinearLayout.LayoutParams(size, size));

        TextView t = new TextView(c);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(c, 14), 0, 0);
        card.addView(t, new LinearLayout.LayoutParams(-2, -2));
        return card;
    }

    private static View photosIcon(Context c) {
        FrameLayout holder = new FrameLayout(c);
        holder.setBackground(oval(Color.WHITE));
        holder.setClipToOutline(true);
        holder.setOutlineProvider(ViewOutlineProvider.BACKGROUND);

        Drawable real = null;
        try {
            real = c.getPackageManager().getApplicationIcon(PHOTOS_PKG);
        } catch (Exception ignored) { }
        if (real != null) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(real);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            holder.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            holder.addView(new PinwheelView(c), new FrameLayout.LayoutParams(-1, -1));
        }
        return holder;
    }

    /** Google Photos जैसा चार रंग का चक्र (जब असली ऐप फ़ोन में न मिले) */
    private static final class PinwheelView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] colors = {0xFFEA4335, 0xFFFBBC04, 0xFF34A853, 0xFF4285F4};

        PinwheelView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.30f;      // एक पंखुड़ी की भुजा
            float rad = r * 0.5f;
            for (int k = 0; k < 4; k++) {
                p.setColor(colors[k]);
                canvas.save();
                canvas.rotate(90f * k, cx, cy);
                canvas.drawRoundRect(new RectF(cx, cy - r, cx + r, cy), rad, rad, p);
                canvas.drawRect(cx, cy - rad, cx + rad, cy, p);   // बीच वाला कोना नुकीला
                canvas.restore();
            }
        }
    }
}
