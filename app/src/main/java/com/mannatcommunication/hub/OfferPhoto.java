package com.mannatcommunication.hub;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** एक ही Common WhatsApp फ़ोटो: Jio, Red Data और Phone Book सभी इसी फ़ाइल का उपयोग करते हैं. */
public final class OfferPhoto {
    private OfferPhoto() { }

    /** पुराने callers के लिए रखा गया; अब फ़ोटो screen-specific नहीं है. */
    @Deprecated public static volatile String screen = "common";

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "offer");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File common(Context c, String ext) {
        return new File(dir(c), "offer_photo." + ext);
    }

    /** सेव की हुई common फ़ोटो, न हो तो पुराने किसी screen-specific फोटो से migration fallback. */
    public static File file(Context c) {
        for (String ext : new String[]{"jpg", "png"}) {
            File f = common(c, ext);
            if (f.exists() && f.length() > 0) return f;
        }
        // पुराने versions की फ़ोटो अगली बार बची रहे; saveFrom() इसे common नाम में बदल देगा.
        for (String legacy : new String[]{"jio", "reddata", "phonebook"}) {
            for (String ext : new String[]{"jpg", "png"}) {
                File f = new File(dir(c), "offer_photo_" + legacy + "." + ext);
                if (f.exists() && f.length() > 0) return f;
            }
        }
        return null;
    }

    public static boolean has(Context c) { return file(c) != null; }

    public static String mime(File f) {
        return f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png") ? "image/png" : "image/jpeg";
    }

    public static void remove(Context c) {
        for (String ext : new String[]{"jpg", "png"}) common(c, ext).delete();
        for (String legacy : new String[]{"jio", "reddata", "phonebook"}) {
            for (String ext : new String[]{"jpg", "png"})
                new File(dir(c), "offer_photo_" + legacy + "." + ext).delete();
        }
    }

    /** बैकअप से लौटी common फ़ोटो के bytes सीधे सेव. */
    public static void saveBytes(Context c, byte[] data, String ext) throws Exception {
        remove(c);
        try (FileOutputStream out = new FileOutputStream(common(c, "png".equalsIgnoreCase(ext) ? "png" : "jpg"))) {
            out.write(data);
        }
    }

    /** चुनी हुई फ़ोटो को common फ़ाइल में सेव करता है; पुरानी फ़ोटो हट जाती है. */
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
        if (!tmp.renameTo(common(c, ext))) throw new Exception("फ़ोटो सेव नहीं हुई");
    }
}
