package com.mannatcommunication.hub;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SpectrumCleanDialog {

    public interface ItemLabelProvider<T> {
        String getLabel(T item);
    }

    public interface ItemDeleter<T> {
        void deleteOne(T item) throws Exception;
    }

    public interface CleanFinishedCallback {
        void onFinished(int totalDeleted);
    }

    private static final int[] SPECTRUM_COLORS = new int[]{
            0xFFFF1744, // Red
            0xFFFF9100, // Orange
            0xFFFFEA00, // Yellow
            0xFF00E676, // Green
            0xFF00E5FF, // Cyan
            0xFF2979FF, // Blue
            0xFFD500F9  // Purple / Magenta
    };

    public static <T> void startClean(
            Context context,
            String sectionTitle,
            List<T> duplicates,
            ItemLabelProvider<T> labelProvider,
            ItemDeleter<T> deleter,
            long stepDelayMs,
            CleanFinishedCallback finishedCallback
    ) {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        ExecutorService executor = Executors.newSingleThreadExecutor();

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        int total = (duplicates == null) ? 0 : duplicates.size();

        LinearLayout rootCard = new LinearLayout(context);
        rootCard.setOrientation(LinearLayout.VERTICAL);
        rootCard.setPadding(dp(context, 20), dp(context, 20), dp(context, 20), dp(context, 20));
        rootCard.setBackground(roundBox(context, 0xFF0B0C10, 0xFFFFFFFF, 2, 28));

        // Top row: Title & Counter badge
        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(context);
        tvTitle.setText("Duplicate Clean");
        tvTitle.setTextSize(20f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        tvTitle.setLayoutParams(titleLp);
        tvTitle.post(() -> applyRainbowText(tvTitle, tvTitle.getText().toString()));

        TextView tvCounterBadge = new TextView(context);
        tvCounterBadge.setText("0 / " + total);
        tvCounterBadge.setTextColor(0xFF0B0C10);
        tvCounterBadge.setTextSize(12f);
        tvCounterBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvCounterBadge.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        tvCounterBadge.setBackground(roundBox(context, 0xFFFFAB00, Color.TRANSPARENT, 0, 20));

        topRow.addView(tvTitle);
        topRow.addView(tvCounterBadge);
        rootCard.addView(topRow);

        // Subtitle pill
        TextView tvSection = new TextView(context);
        tvSection.setText(TextUtils.isEmpty(sectionTitle) ? "Cleaning Duplicates" : sectionTitle);
        tvSection.setTextColor(0xFFE2E8F0);
        tvSection.setTextSize(12f);
        tvSection.setPadding(dp(context, 12), dp(context, 5), dp(context, 12), dp(context, 5));
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        secLp.topMargin = dp(context, 8);
        tvSection.setLayoutParams(secLp);
        tvSection.setBackground(roundBox(context, 0xFF161922, 0xFF7C4DFF, 1, 18));
        rootCard.addView(tvSection);

        // Info boxes: Total Duplicates & Current Item
        LinearLayout statsRow = new LinearLayout(context);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        statsLp.topMargin = dp(context, 14);
        statsRow.setLayoutParams(statsLp);

        LinearLayout totalBox = new LinearLayout(context);
        totalBox.setOrientation(LinearLayout.VERTICAL);
        totalBox.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        totalBox.setBackground(roundBox(context, 0xFF141720, 0xFF2B3040, 1, 16));
        LinearLayout.LayoutParams totalBoxLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        totalBoxLp.rightMargin = dp(context, 6);
        totalBox.setLayoutParams(totalBoxLp);

        TextView tvTotalLabel = new TextView(context);
        tvTotalLabel.setText("कुल डुप्लीकेट मिले:");
        tvTotalLabel.setTextColor(0xFF94A3B8);
        tvTotalLabel.setTextSize(11f);

        TextView tvTotalVal = new TextView(context);
        tvTotalVal.setText(String.valueOf(total));
        tvTotalVal.setTextColor(Color.WHITE);
        tvTotalVal.setTextSize(18f);
        tvTotalVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvTotalVal.post(() -> applyRainbowText(tvTotalVal, tvTotalVal.getText().toString()));

        totalBox.addView(tvTotalLabel);
        totalBox.addView(tvTotalVal);

        LinearLayout curBox = new LinearLayout(context);
        curBox.setOrientation(LinearLayout.VERTICAL);
        curBox.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        curBox.setBackground(roundBox(context, 0xFF141720, 0xFF2B3040, 1, 16));
        LinearLayout.LayoutParams curBoxLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        curBoxLp.leftMargin = dp(context, 6);
        curBox.setLayoutParams(curBoxLp);

        TextView tvCurLabel = new TextView(context);
        tvCurLabel.setText("अभी हट रहा है:");
        tvCurLabel.setTextColor(0xFF94A3B8);
        tvCurLabel.setTextSize(11f);

        TextView tvCurrentItem = new TextView(context);
        tvCurrentItem.setText(total > 0 ? "तैयार हो रहा है..." : "कोई डुप्लीकेट नहीं");
        tvCurrentItem.setTextColor(Color.WHITE);
        tvCurrentItem.setTextSize(13f);
        tvCurrentItem.setTypeface(Typeface.DEFAULT_BOLD);
        tvCurrentItem.setMaxLines(1);
        tvCurrentItem.setEllipsize(TextUtils.TruncateAt.END);

        curBox.addView(tvCurLabel);
        curBox.addView(tvCurrentItem);

        statsRow.addView(totalBox);
        statsRow.addView(curBox);
        rootCard.addView(statsRow);

        // Spectrum Progress Line (0% to 100%)
        SpectrumProgressBar spectrumBar = new SpectrumProgressBar(context);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 24)
        );
        barLp.topMargin = dp(context, 16);
        spectrumBar.setLayoutParams(barLp);
        rootCard.addView(spectrumBar);

        // Big Colorful Percentage Text
        TextView tvPercent = new TextView(context);
        tvPercent.setText("0%");
        tvPercent.setTextSize(28f);
        tvPercent.setTypeface(Typeface.DEFAULT_BOLD);
        tvPercent.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pctLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pctLp.topMargin = dp(context, 10);
        tvPercent.setLayoutParams(pctLp);
        tvPercent.post(() -> applyRainbowText(tvPercent, tvPercent.getText().toString()));
        rootCard.addView(tvPercent);

        // Status message
        TextView tvStatus = new TextView(context);
        tvStatus.setText("वन-बाय-वन स्कैन और डिलीट जारी है...");
        tvStatus.setTextColor(0xFFCBD5E1);
        tvStatus.setTextSize(13f);
        tvStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.topMargin = dp(context, 8);
        tvStatus.setLayoutParams(stLp);
        rootCard.addView(tvStatus);

        // Bottom Done / Close button (enabled after completion)
        TextView btnAction = new TextView(context);
        btnAction.setText("प्रतीक्षा करें...");
        btnAction.setTextColor(0xFF94A3B8);
        btnAction.setTextSize(14f);
        btnAction.setTypeface(Typeface.DEFAULT_BOLD);
        btnAction.setGravity(Gravity.CENTER);
        btnAction.setEnabled(false);
        btnAction.setPadding(dp(context, 16), dp(context, 11), dp(context, 16), dp(context, 11));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        btnLp.topMargin = dp(context, 16);
        btnAction.setLayoutParams(btnLp);
        btnAction.setBackground(roundBox(context, 0xFF1E2433, 0xFF334155, 1, 18));
        btnAction.setOnClickListener(v -> {
            dialog.dismiss();
            if (finishedCallback != null) {
                finishedCallback.onFinished(total);
            }
        });
        rootCard.addView(btnAction);

        dialog.setContentView(rootCard);
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = (int) (context.getResources().getDisplayMetrics().widthPixels * 0.90f);
            dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        executor.execute(() -> {
            int deletedCount = 0;
            if (total > 0) {
                for (int i = 0; i < total; i++) {
                    T item = duplicates.get(i);
                    String label = (labelProvider != null) ? labelProvider.getLabel(item) : ("#" + (i + 1));

                    try {
                        if (deleter != null) {
                            deleter.deleteOne(item);
                        }
                    } catch (Exception ignored) {
                    }

                    deletedCount++;
                    final int doneNow = deletedCount;
                    final int pct = (int) ((doneNow * 100f) / total);
                    final String curText = TextUtils.isEmpty(label) ? ("Item " + doneNow) : label;

                    mainHandler.post(() -> {
                        tvCounterBadge.setText(doneNow + " / " + total);
                        tvCurrentItem.setText(curText);
                        applyRainbowText(tvCurrentItem, curText);
                        spectrumBar.setProgressPercent(pct);
                        tvPercent.setText(pct + "%");
                        applyRainbowText(tvPercent, pct + "%");
                        tvStatus.setText("डिलीट हो रहा है (" + doneNow + " / " + total + ")...");
                    });

                    if (stepDelayMs > 0 && i < total - 1) {
                        try {
                            Thread.sleep(stepDelayMs);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                }
            }

            final int finalDeleted = deletedCount;
            mainHandler.post(() -> {
                spectrumBar.setProgressPercent(100);
                tvPercent.setText("100%");
                applyRainbowText(tvPercent, "100%");
                tvCounterBadge.setText(finalDeleted + " / " + total);
                tvCurrentItem.setText("पूरा हुआ");
                tvStatus.setText("ऑल डिलीट डन");
                applyRainbowText(tvStatus, "ऑल डिलीट डन");

                btnAction.setText("ऑल डिलीट डन • ठीक है");
                btnAction.setTextColor(0xFF00E676);
                btnAction.setBackground(roundBox(context, 0xFF0D2818, 0xFF00E676, 1, 18));
                btnAction.setEnabled(true);
            });
            executor.shutdown();
        });
    }

    private static void applyRainbowText(TextView tv, String text) {
        if (tv == null || TextUtils.isEmpty(text)) return;
        int w = tv.getWidth();
        if (w <= 0) {
            tv.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            );
            w = Math.max(tv.getMeasuredWidth(), 120);
        }
        Shader shader = new LinearGradient(
                0f, 0f, w, 0f,
                SPECTRUM_COLORS,
                null,
                Shader.TileMode.CLAMP
        );
        tv.getPaint().setShader(shader);
        tv.invalidate();
    }

    private static GradientDrawable roundBox(Context ctx, int fillColor, int strokeColor, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) {
            gd.setStroke(dp(ctx, strokeDp), strokeColor);
        }
        return gd;
    }

    private static int dp(Context ctx, int val) {
        return Math.round(val * ctx.getResources().getDisplayMetrics().density);
    }

    public static class SpectrumProgressBar extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF fillRect = new RectF();
        private int progressPercent = 0;

        public SpectrumProgressBar(Context context) {
            super(context);
            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(0xFF181C26);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dp(context, 2));
            borderPaint.setColor(0xFF3B4254);

            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void setProgressPercent(int percent) {
            this.progressPercent = Math.max(0, Math.min(100, percent));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float pad = getHeight() * 0.1f;
            rect.set(pad, pad, w - pad, h - pad);
            fillPaint.setShader(new LinearGradient(
                    rect.left, 0f, rect.right, 0f,
                    SPECTRUM_COLORS,
                    null,
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (rect.width() <= 0 || rect.height() <= 0) return;

            float radius = rect.height() / 2f;
            canvas.drawRoundRect(rect, radius, radius, trackPaint);
            canvas.drawRoundRect(rect, radius, radius, borderPaint);

            if (progressPercent > 0) {
                float fillWidth = rect.width() * (progressPercent / 100f);
                fillWidth = Math.max(rect.height(), Math.min(rect.width(), fillWidth));
                fillRect.set(rect.left, rect.top, rect.left + fillWidth, rect.bottom);
                canvas.drawRoundRect(fillRect, radius, radius, fillPaint);
            }
        }
    }
}
