package com.mannatcommunication.engineer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Modern Photo Picker Card (Camera / Gallery & Google Photos) + Interactive Square Crop Dialog */
final class PhotoCropDialog {

    interface OnCropped {
        void onDone(Bitmap squareBmp);
    }

    private PhotoCropDialog() { }

    static void showSourcePicker(Activity a, Runnable onCamera, Runnable onGallery) {
        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 18));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1A1C34, 0xFF131426});
        bg.setCornerRadius(Ui.dp(a, 24));
        bg.setStroke(Ui.dp(a, 2), 0xFF7B6CFF);
        root.setBackground(bg);

        root.addView(Ui.text(a, "Profile Photo", 20, Color.WHITE, true));
        root.addView(Ui.text(a, "Choose photo from Camera or Gallery / Google Photos", 13, Ui.MUTED, false),
                Ui.lp(a, -2, -2, 0, 4, 0, 16));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout camCard = optionCard(a, "📷", "Camera", "Take photo", 0xFF15382B, 0xFF2ECC71, () -> {
            dlg.dismiss();
            onCamera.run();
        });
        LinearLayout galCard = optionCard(a, "🖼️", "Gallery", "Photos / Files", 0xFF162845, 0xFF3B82F6, () -> {
            dlg.dismiss();
            onGallery.run();
        });

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp1.rightMargin = Ui.dp(a, 6);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp2.leftMargin = Ui.dp(a, 6);
        row.addView(camCard, lp1);
        row.addView(galCard, lp2);
        root.addView(row);

        dlg.setContentView(root);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static LinearLayout optionCard(Context c, String icon, String title, String sub,
                                           int fill, int stroke, Runnable onClick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 16));
        GradientDrawable g = Ui.round(c, fill, 18);
        g.setStroke(Ui.dp(c, 2), stroke);
        card.setBackground(g);
        card.addView(Ui.text(c, icon, 32, Color.WHITE, false));
        card.addView(Ui.text(c, title, 16, Color.WHITE, true), Ui.lp(c, -2, -2, 0, 6, 0, 0));
        card.addView(Ui.text(c, sub, 12, Ui.MUTED, false), Ui.lp(c, -2, -2, 0, 2, 0, 0));
        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    static void showCrop(Activity a, Bitmap source, OnCropped cb) {
        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        GradientDrawable bg = Ui.round(a, 0xFF141526, 22);
        bg.setStroke(Ui.dp(a, 2), 0xFF7B6CFF);
        root.setBackground(bg);

        root.addView(Ui.text(a, "Crop Profile Photo", 19, Color.WHITE, true));
        root.addView(Ui.text(a, "Drag & pinch to fit inside the square frame", 12, Ui.MUTED, false),
                Ui.lp(a, -2, -2, 0, 2, 0, 12));

        final CropView cropView = new CropView(a, source);
        int boxPx = Math.min(a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 72), Ui.dp(a, 320));
        LinearLayout.LayoutParams cvLp = new LinearLayout.LayoutParams(boxPx, boxPx);
        cvLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(cropView, cvLp);

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = Ui.button(a, "Cancel", 0xFF2B2D42);
        cancel.setOnClickListener(v -> dlg.dismiss());
        TextView save = Ui.button(a, "Save Photo", 0xFF2ECC71);
        save.setOnClickListener(v -> {
            Bitmap out = cropView.cropSquare(360);
            dlg.dismiss();
            if (out != null && cb != null) cb.onDone(out);
        });
        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, -2, 1f);
        bp1.rightMargin = Ui.dp(a, 6);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        bp2.leftMargin = Ui.dp(a, 6);
        btns.addView(cancel, bp1);
        btns.addView(save, bp2);
        root.addView(btns, Ui.lp(a, -1, -2, 0, 14, 0, 0));

        dlg.setContentView(root);
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static final class CropView extends View {
        private final Bitmap bmp;
        private final Matrix matrix = new Matrix();
        private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadePaint = new Paint();
        private final ScaleGestureDetector scaleDet;
        private float lastX, lastY;
        private float minScale = 1f, curScale = 1f;
        private boolean initialized = false;
        private final RectF frame = new RectF();

        CropView(Context c, Bitmap bmp) {
            super(c);
            this.bmp = bmp;
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setColor(0xFF6EC6FF);
            framePaint.setStrokeWidth(Ui.dp(c, 3));
            shadePaint.setColor(0x88000000);
            scaleDet = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float f = d.getScaleFactor();
                    float next = curScale * f;
                    if (next < minScale) f = minScale / curScale;
                    if (next > minScale * 5f) f = (minScale * 5f) / curScale;
                    curScale *= f;
                    matrix.postScale(f, f, d.getFocusX(), d.getFocusY());
                    clamp();
                    invalidate();
                    return true;
                }
            });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float pad = Ui.dp(getContext(), 14);
            float side = Math.min(w, h) - pad * 2;
            float left = (w - side) / 2f, top = (h - side) / 2f;
            frame.set(left, top, left + side, top + side);
            if (!initialized && bmp != null && w > 0 && h > 0) {
                initialized = true;
                float sx = frame.width() / bmp.getWidth();
                float sy = frame.height() / bmp.getHeight();
                minScale = Math.max(sx, sy);
                curScale = minScale;
                matrix.reset();
                matrix.postScale(curScale, curScale);
                float dx = frame.centerX() - (bmp.getWidth() * curScale) / 2f;
                float dy = frame.centerY() - (bmp.getHeight() * curScale) / 2f;
                matrix.postTranslate(dx, dy);
            }
        }

        private void clamp() {
            RectF r = new RectF(0, 0, bmp.getWidth(), bmp.getHeight());
            matrix.mapRect(r);
            float dx = 0, dy = 0;
            if (r.left > frame.left) dx = frame.left - r.left;
            else if (r.right < frame.right) dx = frame.right - r.right;
            if (r.top > frame.top) dy = frame.top - r.top;
            else if (r.bottom < frame.bottom) dy = frame.bottom - r.bottom;
            matrix.postTranslate(dx, dy);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            scaleDet.onTouchEvent(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = ev.getX();
                    lastY = ev.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!scaleDet.isInProgress() && ev.getPointerCount() == 1) {
                        matrix.postTranslate(ev.getX() - lastX, ev.getY() - lastY);
                        clamp();
                        invalidate();
                    }
                    lastX = ev.getX();
                    lastY = ev.getY();
                    break;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xFF0C0D18);
            if (bmp != null) canvas.drawBitmap(bmp, matrix, null);
            canvas.drawRect(0, 0, getWidth(), frame.top, shadePaint);
            canvas.drawRect(0, frame.bottom, getWidth(), getHeight(), shadePaint);
            canvas.drawRect(0, frame.top, frame.left, frame.bottom, shadePaint);
            canvas.drawRect(frame.right, frame.top, getWidth(), frame.bottom, shadePaint);
            canvas.drawRoundRect(frame, Ui.dp(getContext(), 12), Ui.dp(getContext(), 12), framePaint);
        }

        Bitmap cropSquare(int outSize) {
            if (bmp == null || frame.width() <= 0) return null;
            Bitmap out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            float scale = outSize / frame.width();
            Matrix m = new Matrix(matrix);
            m.postTranslate(-frame.left, -frame.top);
            m.postScale(scale, scale);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(bmp, m, p);
            return out;
        }
    }
}
