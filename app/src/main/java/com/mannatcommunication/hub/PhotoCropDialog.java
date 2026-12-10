package com.mannatcommunication.hub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * कस्टमर की फ़ोटो खींचने / गैलरी से चुनने के तुरंत बाद खुलता है।
 * उँगली से फ़ोटो खिसकाओ, दो उँगलियों से बड़ा-छोटा करो, चेहरा फ़्रेम के अंदर ठीक जगह लाओ, फिर "सेव करें"।
 * फ़्रेम कार्ड वाली फ़ोटो की तरह खड़ा (चौड़ाई : ऊँचाई = 3 : 4) है।
 */
public final class PhotoCropDialog {

    public interface Listener {
        void onCropped(Bitmap result);
    }

    static final int OUT_W = 300;
    static final int OUT_H = 400;
    private static final float ASPECT = 3f / 4f;   // चौड़ाई / ऊँचाई

    private PhotoCropDialog() { }

    private static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** फ़ाइल से फ़ोटो खोलता है: सही दिशा में घुमाकर, ज़्यादा बड़ी हो तो छोटी करके (अधिकतम 1600 px) */
    private static Bitmap decode(File f) {
        try {
            String path = f.getAbsolutePath();
            int rotation = 0;
            try {
                ExifInterface exif = new ExifInterface(path);
                int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
            } catch (Exception ignored) { }
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, b);
            int sample = 1;
            while ((b.outWidth / sample) > 1600 || (b.outHeight / sample) > 1600) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(path, o);
            if (bmp == null) return null;
            if (rotation != 0) {
                Matrix m = new Matrix();
                m.postRotate(rotation);
                Bitmap r = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (r != bmp) bmp.recycle();
                bmp = r;
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private static TextView button(Context c, String label, int bg, int fg) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextColor(fg);
        t.setTextSize(16);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(c, 14));
        t.setBackground(g);
        t.setPadding(dp(c, 8), dp(c, 14), dp(c, 8), dp(c, 14));
        t.setClickable(true);
        return t;
    }

    /** src की फ़ोटो को क्रॉप करने वाली फ़ुल-स्क्रीन विंडो खोलता है; "सेव करें" दबाने पर listener को क्रॉप की हुई फ़ोटो मिलती है */
    public static void show(final Activity a, File src, final Listener listener) {
        Bitmap bmp = decode(src);
        if (bmp == null) {
            Toast.makeText(a, "फ़ोटो खुल नहीं पाई", Toast.LENGTH_SHORT).show();
            return;
        }
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);

        TextView title = new TextView(a);
        title.setText("फ़ोटो सही करें");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(a, 16), dp(a, 28), dp(a, 16), dp(a, 2));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub = new TextView(a);
        sub.setText("उँगली से खिसकाएँ  •  दो उँगलियों से बड़ा-छोटा करें");
        sub.setTextColor(0xFF9A9AB8);
        sub.setTextSize(13);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(dp(a, 16), 0, dp(a, 16), dp(a, 8));
        root.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        final CropView cv = new CropView(a, bmp);
        root.addView(cv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 22));
        TextView rot = button(a, "↻ घुमाएँ", 0xFF2B2C4E, Color.WHITE);
        TextView cancel = button(a, "रद्द करें", 0xFF2B2C4E, 0xFFFF8A8A);
        TextView save = button(a, "✔ सेव करें", 0xFF6658F5, Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        bar.addView(rot, lp);
        bar.addView(cancel, new LinearLayout.LayoutParams(lp));
        bar.addView(save, new LinearLayout.LayoutParams(lp));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        rot.setOnClickListener(v -> cv.rotate());
        cancel.setOnClickListener(v -> d.dismiss());
        save.setOnClickListener(v -> {
            Bitmap out = cv.crop();
            d.dismiss();
            if (out != null && listener != null) listener.onCropped(out);
        });

        d.setContentView(root);
        d.show();
    }

    /** फ़ोटो दिखाने, खिसकाने और ज़ूम करने वाला व्यू; बीच में खड़ा फ़्रेम ही सेव होगा */
    private static final class CropView extends View {
        private Bitmap bmp;
        private final Matrix m = new Matrix();
        private final float[] vals = new float[9];
        private final RectF frame = new RectF();
        private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint shade = new Paint();
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScaleGestureDetector scaler;
        private float minScale = 1f;
        private float lastX, lastY;
        private boolean dragging;

        CropView(Context c, Bitmap b) {
            super(c);
            bmp = b;
            shade.setColor(0xB3000000);
            border.setColor(Color.WHITE);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(dp(c, 2));
            grid.setColor(0x66FFFFFF);
            grid.setStyle(Paint.Style.STROKE);
            grid.setStrokeWidth(dp(c, 1));
            scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float cur = currentScale();
                    float target = cur * d.getScaleFactor();
                    target = Math.max(minScale, Math.min(minScale * 6f, target));
                    float f = target / cur;
                    m.postScale(f, f, d.getFocusX(), d.getFocusY());
                    clamp();
                    invalidate();
                    return true;
                }
            });
        }

        private float currentScale() {
            m.getValues(vals);
            return vals[Matrix.MSCALE_X];
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float maxW = w * 0.9f, maxH = h * 0.92f;
            float fw = Math.min(maxW, maxH * ASPECT);
            float fh = fw / ASPECT;
            frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f);
            fitInitial();
        }

        private void fitInitial() {
            if (bmp == null || frame.width() <= 0) return;
            float s = Math.max(frame.width() / bmp.getWidth(), frame.height() / bmp.getHeight());
            minScale = s;
            m.reset();
            m.postScale(s, s);
            m.postTranslate(frame.centerX() - bmp.getWidth() * s / 2f,
                    frame.centerY() - bmp.getHeight() * s / 2f);
            clamp();
            invalidate();
        }

        /** फ़ोटो कभी फ़्रेम से छोटी या खिसककर बाहर न हो: फ़्रेम हमेशा फ़ोटो के अंदर रहे */
        private void clamp() {
            RectF r = new RectF(0, 0, bmp.getWidth(), bmp.getHeight());
            m.mapRect(r);
            float dx = 0, dy = 0;
            if (r.width() <= frame.width()) dx = frame.centerX() - r.centerX();
            else if (r.left > frame.left) dx = frame.left - r.left;
            else if (r.right < frame.right) dx = frame.right - r.right;
            if (r.height() <= frame.height()) dy = frame.centerY() - r.centerY();
            else if (r.top > frame.top) dy = frame.top - r.top;
            else if (r.bottom < frame.bottom) dy = frame.bottom - r.bottom;
            m.postTranslate(dx, dy);
        }

        void rotate() {
            Matrix r = new Matrix();
            r.postRotate(90);
            try {
                Bitmap nb = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), r, true);
                if (nb != bmp) bmp.recycle();
                bmp = nb;
                fitInitial();
            } catch (Throwable ignored) { }
        }

        /** फ़्रेम के अंदर जो दिख रहा है, वही 300x400 की फ़ोटो बनाकर देता है */
        Bitmap crop() {
            try {
                Bitmap out = Bitmap.createBitmap(OUT_W, OUT_H, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(out);
                Matrix mm = new Matrix(m);
                mm.postTranslate(-frame.left, -frame.top);
                mm.postScale(OUT_W / frame.width(), OUT_H / frame.height());
                c.drawBitmap(bmp, mm, bitmapPaint);
                return out;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF000000);
            if (bmp == null) return;
            canvas.drawBitmap(bmp, m, bitmapPaint);
            int w = getWidth(), h = getHeight();
            canvas.drawRect(0, 0, w, frame.top, shade);
            canvas.drawRect(0, frame.bottom, w, h, shade);
            canvas.drawRect(0, frame.top, frame.left, frame.bottom, shade);
            canvas.drawRect(frame.right, frame.top, w, frame.bottom, shade);
            float tw = frame.width() / 3f, th = frame.height() / 3f;
            for (int i = 1; i < 3; i++) {
                canvas.drawLine(frame.left + tw * i, frame.top, frame.left + tw * i, frame.bottom, grid);
                canvas.drawLine(frame.left, frame.top + th * i, frame.right, frame.top + th * i, grid);
            }
            canvas.drawRect(frame, border);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            scaler.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX();
                    lastY = e.getY();
                    dragging = true;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    dragging = false;
                    break;
                case MotionEvent.ACTION_POINTER_UP: {
                    int idx = e.getActionIndex() == 0 ? 1 : 0;
                    lastX = e.getX(idx);
                    lastY = e.getY(idx);
                    dragging = true;
                    break;
                }
                case MotionEvent.ACTION_MOVE:
                    if (dragging && e.getPointerCount() == 1 && !scaler.isInProgress()) {
                        m.postTranslate(e.getX() - lastX, e.getY() - lastY);
                        lastX = e.getX();
                        lastY = e.getY();
                        clamp();
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
                default:
                    break;
            }
            return true;
        }
    }
}
