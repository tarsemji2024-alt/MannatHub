package com.mannatcommunication.engineer;
import com.mannatcommunication.engineer.R;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Generates Engineer ID Card (Front & Back) using eng_id_card_front and eng_id_card_back drawables
 * and saves them to the device Gallery (Pictures/MannatEngineer).
 */
final class EngineerIdCardGenerator {
    private EngineerIdCardGenerator() { }

    static String generateAndSave(Context ctx,
                                  String name,
                                  String fatherName,
                                  String mobile,
                                  String cardNo,
                                  String address,
                                  String issueDate,
                                  Bitmap photoBmp) throws Exception {
        if (issueDate == null || issueDate.trim().isEmpty()) {
            issueDate = new SimpleDateFormat("dd-MM-yyyy", Locale.ROOT).format(new Date());
        }
        String safeCard = (cardNo == null || cardNo.trim().isEmpty()) ? "JIO-ENG" : cardNo.trim().replaceAll("[^A-Za-z0-9_-]", "");

        // --- FRONT ---
        Bitmap frontRaw = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.eng_id_card_front);
        if (frontRaw == null) throw new Exception("Card front template missing (eng_id_card_front.png)");
        Bitmap front = frontRaw.copy(Bitmap.Config.ARGB_8888, true);
        Canvas cf = new Canvas(front);
        int fw = front.getWidth();
        int fh = front.getHeight();

        // Header subtitle: इंजीनियर पहचान पत्र • Engineer ID Card
        Paint pSub = new Paint(Paint.ANTI_ALIAS_FLAG);
        pSub.setColor(0xFFE0E7FF);
        pSub.setTextSize(fw * 0.030f);
        pSub.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        cf.drawText("इंजीनियर पहचान पत्र • Engineer ID Card", fw * 0.225f, fh * 0.100f, pSub);

        // Draw Engineer Photo inside the rounded photo box
        if (photoBmp != null) {
            RectF box = new RectF(fw * 0.320f, fh * 0.193f, fw * 0.680f, fh * 0.461f);
            float radius = fw * 0.036f;
            cf.save();
            Path clip = new Path();
            clip.addRoundRect(box, radius, radius, Path.Direction.CW);
            cf.clipPath(clip);

            // Center-crop photo into box
            float bw = photoBmp.getWidth(), bh = photoBmp.getHeight();
            float scale = Math.max(box.width() / bw, box.height() / bh);
            float dw = bw * scale, dh = bh * scale;
            float left = box.centerX() - dw / 2f;
            float top = box.centerY() - dh / 2f;
            cf.drawBitmap(photoBmp, null, new RectF(left, top, left + dw, top + dh), new Paint(Paint.FILTER_BITMAP_FLAG));
            cf.restore();
        }

        // Dynamic fields on Front
        Paint pVal = new Paint(Paint.ANTI_ALIAS_FLAG);
        pVal.setColor(0xFF0A1D56);
        pVal.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pVal.setTextSize(fw * 0.044f);

        cf.drawText(nz(name, "-").toUpperCase(Locale.ROOT), fw * 0.072f, fh * 0.576f, pVal);
        cf.drawText(nz(fatherName, "-").toUpperCase(Locale.ROOT), fw * 0.072f, fh * 0.648f, pVal);
        cf.drawText(nz(mobile, "-"), fw * 0.072f, fh * 0.718f, pVal);
        cf.drawText(nz(cardNo, "JIO-0000").toUpperCase(Locale.ROOT), fw * 0.415f, fh * 0.718f, pVal);

        // --- BACK ---
        Bitmap backRaw = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.eng_id_card_back);
        if (backRaw == null) throw new Exception("Card back template missing (eng_id_card_back.png)");
        Bitmap back = backRaw.copy(Bitmap.Config.ARGB_8888, true);
        Canvas cb = new Canvas(back);
        int bw = back.getWidth();
        int bh = back.getHeight();

        Paint pBack = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBack.setColor(0xFF0A1D56);
        pBack.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pBack.setTextSize(bw * 0.036f);

        cb.drawText(nz(address, "-").toUpperCase(Locale.ROOT), bw * 0.062f, bh * 0.178f, pBack);
        cb.drawText(issueDate, bw * 0.062f, bh * 0.266f, pBack);

        // Save both Front and Back PNGs
        savePng(ctx, front, "Engineer_ID_" + safeCard + "_Front.png");
        savePng(ctx, back, "Engineer_ID_" + safeCard + "_Back.png");

        front.recycle();
        back.recycle();
        return "Pictures/MannatEngineer/Engineer_ID_" + safeCard + " (Front & Back)";
    }

    private static void savePng(Context ctx, Bitmap bmp, String fileName) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MannatEngineer");
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("MediaStore insert failed");
            try (OutputStream os = cr.openOutputStream(uri)) {
                if (os == null) throw new Exception("Stream open failed");
                bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
            }
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MannatEngineer");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
    }

    private static String nz(String s, String def) {
        return (s == null || s.trim().isEmpty()) ? def : s.trim();
    }
}
