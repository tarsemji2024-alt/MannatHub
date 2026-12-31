package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Premium Jio customer card.
 * The JPG is a reusable master background. Customer data and photo are drawn
 * on top of it, so a separate JPG is never created for each customer.
 */
final class CustomerCard {

    interface Actions {
        void edit();
        void call();
        void whatsApp();
    }

    /* Add future theme drawable resources here. Customer theme is selected by
       database ID, so sorting/searching/reopening the list will not reshuffle it. */
    private static final int[] THEME_BACKGROUNDS = {
            R.drawable.th1
    };

    private static final int DESIGN_W = 1536;
    private static final int DESIGN_H = 1024;

    // Inner area of the printed photo frame in th1.png (design pixels).
    private static final int PHOTO_X = 51;
    private static final int PHOTO_Y = 79;
    private static final int PHOTO_W = 422;
    private static final int PHOTO_H = 648;

    private final Context ctx;

    private CustomerCard(Context context) {
        ctx = context;
    }

    static View build(Context context, JioActivity.CustomerItem customer, int ignoredColorIndex,
                      Bitmap photo, String deviceLine, int callCount, int waCount, Actions actions) {
        return new CustomerCard(context).make(customer, photo, deviceLine, callCount, waCount, actions);
    }

    private View make(JioActivity.CustomerItem c, Bitmap photo, String deviceLine,
                      int callCount, int waCount, Actions actions) {
        CardCanvas card = new CardCanvas(ctx);
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setBackgroundColor(Color.rgb(0, 25, 13));
        card.setElevation(dp(3));
        card.setContentDescription("Customer card: " + c.name);

        int themeIndex = (int) ((c.id - 1L) % THEME_BACKGROUNDS.length);
        if (themeIndex < 0) themeIndex += THEME_BACKGROUNDS.length;
        ImageView background = new ImageView(ctx);
        background.setImageResource(THEME_BACKGROUNDS[themeIndex]);
        background.setScaleType(ImageView.ScaleType.FIT_XY);
        background.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addAt(background, 0, 0, DESIGN_W, DESIGN_H);

        // The transparent photo view leaves the default silhouette visible when
        // the customer has no photo. A real photo covers the silhouette only.
        PhotoOverlay customerPhoto = new PhotoOverlay(ctx, photo);
        customerPhoto.setContentDescription("Edit customer photo");
        customerPhoto.setOnClickListener(v -> actions.edit());
        card.addAt(customerPhoto, PHOTO_X, PHOTO_Y, PHOTO_W, PHOTO_H);

        // Dynamic name (the background deliberately has no sample customer name).
        TextView name = text(c.name.trim().isEmpty() ? "Unnamed customer" : c.name.trim(),
                62, Color.WHITE, true, Gravity.CENTER_VERTICAL | Gravity.START);
        card.addAt(name, 520, 55, 690, 125);

        // Father label and icon are part of the master JPG; only the value is dynamic.
        TextView father = text(c.fatherName.trim(), 46, Color.WHITE, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
        card.addAt(father, 850, 278, 395, 80);
        if (c.fatherName.trim().isEmpty()) father.setVisibility(View.GONE);

        // Mobile number sits inside the blue outlined phone row.
        TextView mobile = text(c.mobile.trim(), 58, Color.WHITE, true,
                Gravity.CENTER_VERTICAL | Gravity.CENTER);
        card.addAt(mobile, 650, 394, 575, 94);
        if (c.mobile.trim().isEmpty()) mobile.setVisibility(View.GONE);

        // Village/location value.
        TextView village = text(c.location.trim(), 52, Color.WHITE, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
        card.addAt(village, 650, 540, 590, 95);
        if (c.location.trim().isEmpty()) village.setVisibility(View.GONE);

        // Existing counters remain live and are not stored in the JPG.
        TextView counts = text("कॉल " + callCount + "  •  मैसेज " + waCount,
                40, Color.WHITE, true, Gravity.CENTER_VERTICAL | Gravity.START);
        card.addAt(counts, 650, 640, 590, 60);

        if (deviceLine != null && !deviceLine.trim().isEmpty()) {
            TextView device = text(deviceLine.trim(), 30, 0xFFFFE98A, true,
                    Gravity.CENTER_VERTICAL | Gravity.START);
            card.addAt(device, 650, 702, 570, 42);
        }

        String planText = Reminder.statusText(c.startDate, c.reminded, c.stages, c.planMonths);
        if (planText == null || planText.trim().isEmpty()) {
            planText = c.planMonths + "M Plan";
        }
        TextView plan = text(planText, 42, Color.WHITE, true, Gravity.CENTER);
        card.addAt(plan, 460, 764, 810, 92);

        String note = SendNotes.get(ctx, c.mobile);
        String statusText = note == null || note.trim().isEmpty()
                ? "" : note.trim();
        TextView status = text(statusText, 40, 0xFF8D160D, true, Gravity.CENTER);
        card.addAt(status, 610, 885, 630, 90);
        if (statusText.isEmpty()) status.setVisibility(View.GONE);

        // Clickable transparent hit areas sit exactly over the printed buttons.
        View callHit = new View(ctx);
        callHit.setContentDescription("Call " + c.name);
        callHit.setClickable(!c.mobile.trim().isEmpty());
        if (!c.mobile.trim().isEmpty()) callHit.setOnClickListener(v -> actions.call());
        card.addAt(callHit, 1260, 295, 255, 225);

        View waHit = new View(ctx);
        waHit.setContentDescription("WhatsApp " + c.name);
        waHit.setClickable(!c.mobile.trim().isEmpty());
        if (!c.mobile.trim().isEmpty()) waHit.setOnClickListener(v -> actions.whatsApp());
        card.addAt(waHit, 1260, 535, 255, 225);

        return card;
    }

    private TextView text(String value, float designPx, int color, boolean bold, int gravity) {
        TextView view = new TextView(ctx);
        view.setText(value);
        view.setTextColor(color);
        view.setTag(designPx);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        view.setGravity(gravity);
        view.setPadding(dp(5), 0, dp(5), 0);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        view.setShadowLayer(dp(2), 0, dp(1), 0x99000000);
        return view;
    }

    private int dp(float value) {
        return (int) (value * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Maintains the artwork's 3:2 aspect ratio and lays out children by artwork coordinates. */
    private static final class CardCanvas extends FrameLayout {
        CardCanvas(Context context) { super(context); }

        void addAt(View child, float x, float y, float width, float height) {
            addView(child, new CardLayoutParams(x / DESIGN_W, y / DESIGN_H,
                    width / DESIGN_W, height / DESIGN_H));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                width = dpFallback();
            }
            int height = Math.round(width * (DESIGN_H / (float) DESIGN_W));
            setMeasuredDimension(width, height);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                CardLayoutParams lp = (CardLayoutParams) child.getLayoutParams();
                if (child instanceof TextView && child.getTag() instanceof Float) {
                    ((TextView) child).setTextSize(TypedValue.COMPLEX_UNIT_PX,
                            (Float) child.getTag() * width / DESIGN_W);
                }
                int childWidth = Math.max(0, Math.round(width * lp.w));
                int childHeight = Math.max(0, Math.round(height * lp.h));
                child.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
            }
        }

        private int dpFallback() {
            return (int) (320 * getResources().getDisplayMetrics().density + 0.5f);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            int height = bottom - top;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                CardLayoutParams lp = (CardLayoutParams) child.getLayoutParams();
                int x = Math.round(width * lp.x);
                int y = Math.round(height * lp.y);
                int childWidth = Math.round(width * lp.w);
                int childHeight = Math.round(height * lp.h);
                child.layout(x, y, x + childWidth, y + childHeight);
            }
        }

        @Override
        protected FrameLayout.LayoutParams generateDefaultLayoutParams() {
            return new CardLayoutParams(0, 0, 1, 1);
        }

        @Override
        protected boolean checkLayoutParams(android.view.ViewGroup.LayoutParams params) {
            return params instanceof CardLayoutParams;
        }
    }

    private static final class CardLayoutParams extends FrameLayout.LayoutParams {
        final float x, y, w, h;
        CardLayoutParams(float x, float y, float w, float h) {
            super(0, 0);
            this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    /** Draws only a real customer photo; null keeps the JPG's default silhouette visible. */
    private static final class PhotoOverlay extends View {
        private final Bitmap bitmap;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        PhotoOverlay(Context context, Bitmap bitmap) {
            super(context);
            this.bitmap = bitmap;
            setClickable(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bitmap == null || bitmap.isRecycled()) return;
            RectF rect = new RectF(0, 0, getWidth(), getHeight());
            Path clip = new Path();
            float k = getWidth() / (float) PHOTO_W;
            clip.addRoundRect(rect, 40 * k, 40 * k, Path.Direction.CW);

            // Keep the gold ribbon of the artwork visible over the photo.
            float sy = getHeight() / (float) PHOTO_H;
            Path ribbon = new Path();
            ribbon.moveTo(0, (585 - PHOTO_Y) * sy);
            ribbon.lineTo((80 - PHOTO_X) * k, (613 - PHOTO_Y) * sy);
            ribbon.lineTo((120 - PHOTO_X) * k, (635 - PHOTO_Y) * sy);
            ribbon.lineTo((160 - PHOTO_X) * k, (659 - PHOTO_Y) * sy);
            ribbon.lineTo((188 - PHOTO_X) * k, (687 - PHOTO_Y) * sy);
            ribbon.lineTo((220 - PHOTO_X) * k, getHeight());
            ribbon.lineTo(0, getHeight());
            ribbon.close();
            clip.op(ribbon, Path.Op.DIFFERENCE);
            canvas.save();
            canvas.clipPath(clip);
            BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(rect.width() / bitmap.getWidth(), rect.height() / bitmap.getHeight());
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate(rect.centerX() - bitmap.getWidth() * scale / 2f,
                    rect.centerY() - bitmap.getHeight() * scale / 2f);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
            canvas.drawRect(rect, paint);
            paint.setShader(null);
            canvas.restore();
        }
    }
}
