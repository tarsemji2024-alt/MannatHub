package com.mannatcommunication.hub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.core.graphics.PathParser;

/** कार्ड के बटन के लिए छोटे आइकन: फ़ोन (CALL) और WhatsApp (WA) - खुद बनाए हुए, रंग मनचाहा */
final class GlyphIcon extends View {
    static final int CALL = 0, WA = 1;

    // Material "call" आइकन (24x24)
    private static final String CALL_PATH = "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 "
            + "1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5"
            + "c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z";

    private final int type;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path call;
    private final Path tail = new Path();

    GlyphIcon(Context c, int type, int color) {
        super(c);
        this.type = type;
        fill.setColor(color);
        fill.setStyle(Paint.Style.FILL);
        ring.setColor(color);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.1f);
        Path p = PathParser.createPathFromPathData(CALL_PATH);
        call = p == null ? new Path() : p;
        tail.moveTo(2.6f, 21.6f);
        tail.lineTo(4.2f, 15.6f);
        tail.lineTo(8.4f, 19.8f);
        tail.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        canvas.save();
        canvas.translate((getWidth() - 24f * s) / 2f, (getHeight() - 24f * s) / 2f);
        canvas.scale(s, s);
        if (type == CALL) {
            canvas.drawPath(call, fill);
        } else {
            canvas.drawCircle(12f, 12f, 9.3f, ring);
            canvas.drawPath(tail, fill);
            canvas.save();
            canvas.translate(5.6f, 5.4f);
            canvas.scale(0.53f, 0.53f);
            canvas.drawPath(call, fill);
            canvas.restore();
        }
        canvas.restore();
    }
}
