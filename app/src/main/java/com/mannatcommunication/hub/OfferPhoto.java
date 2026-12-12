package com.mannatcommunication.hub;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** हर स्क्रीन (jio / reddata / phonebook) की अपनी अलग ऑफ़र फ़ोटो (JPG / PNG). स्क्रीन onResume में OfferPhoto.screen सेट करती है */
public final class OfferPhoto {
    private OfferPhoto() { }

    /** अभी कौन-सी स्क्रीन चल रही है: उसी की फ़ोटो पढ़ी / सेव / हटाई जाएगी */
    public static volatile String screen = "jio";

    private static String base() { return "offer_photo_" + screen; }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "offer");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** सेव की हुई फ़ोटो, न हो तो null */
    public static File file(Context c) {
        for (String ext : new String[]{"jpg", "png"}) {
            File f = new File(dir(c), base() + "." + ext);
            if (f.exists() && f.length() > 0) return f;
        }
        return null;
    }

    public static boolean has(Context c) { return file(c) != null; }

    public static String mime(File f) {
        return f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png") ? "image/png" : "image/jpeg";
    }

    public static void remove(Context c) {
        for (String ext : new String[]{"jpg", "png"}) new File(dir(c), base() + "." + ext).delete();
    }

    /** बैकअप से लौटी फ़ोटो के bytes सीधे सेव (ext: "jpg" या "png") */
    public static void saveBytes(Context c, byte[] data, String ext) throws Exception {
        remove(c);
        try (FileOutputStream out = new FileOutputStream(new File(dir(c), base() + "." + ext))) {
            out.write(data);
        }
    }

    /** चुनी हुई फ़ोटो को जैसी है वैसी (PNG या JPG) ऐप में सेव करता है; पुरानी फ़ोटो हट जाती है */
    public static void saveFrom(Context c, Uri uri) throws Exception {
        String type = c.getContentResolver().getType(uri);
        String name = uri.toString().toLowerCase(java.util.Locale.ROOT);
        String ext = ((type != null && type.contains("png")) || name.endsWith(".png")) ? "png" : "jpg";
        File tmp = new File(dir(c), "tmp_upload");
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new Exception("फ़ोटो पढ़ी नहीं जा सकी");
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (tmp.length() == 0) { tmp.delete(); throw new Exception("फ़ोटो खाली है"); }
        remove(c);
        if (!tmp.renameTo(new File(dir(c), base() + "." + ext))) throw new Exception("फ़ोटो सेव नहीं हुई");
    }
}
