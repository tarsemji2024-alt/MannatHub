package com.mannatcommunication.hub;

import android.database.Cursor;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Excel (.xlsx), HTML, CSV और JSON फ़ाइलें बनाना और पढ़ना, बिना किसी बाहरी लाइब्रेरी के।
 * हर कस्टमर की एक लाइन = 13 खाने:
 * नाम, पिता, मोबाइल, जगह, पता, ODU, IDU, STB, कनेक्शन तारीख़, मैसेज तारीख़, stages, lat, lng
 * (यही क्रम DBHelper.importCustomers() लेता है)
 */
public final class DataFiles {

    private DataFiles() { }

    private static final int N = 13;

    static final String[] HEADERS = {"Customer Name", "Father Name", "Mobile Number", "Location",
            "Address", "ODU Serial Number", "IDU Serial Number", "STB Serial Number",
            "Connection Date", "Message Sent Date", "Stages", "Lat", "Lng"};

    // DBHelper.getAllCustomers() के cursor में हर खाने का नंबर
    private static final int[] DB_COLS = {1, 8, 2, 3, 4, 5, 6, 7, 9, 10, 12, 13, 14};

    public static List<String[]> rowsFromDb(DBHelper db) {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = db.getAllCustomers()) {
            while (c.moveToNext()) {
                String[] r = new String[N];
                for (int i = 0; i < N; i++) {
                    String v = c.getString(DB_COLS[i]);
                    r[i] = v == null ? "" : v;
                }
                out.add(r);
            }
        }
        return out;
    }

    // ======================= Excel (.xlsx) बनाना =======================

    private static String xml(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                default:
                    if (ch >= 0x20 || ch == '\n' || ch == '\t') b.append(ch);
            }
        }
        return b.toString();
    }

    private static void put(ZipOutputStream z, String name, String data) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(data.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static void appendRow(StringBuilder s, int rowNo, String[] cells, int style) {
        s.append("<row r=\"").append(rowNo).append("\">");
        for (int i = 0; i < cells.length && i < N; i++) {
            String v = cells[i];
            if (v == null || v.isEmpty()) continue;
            s.append("<c r=\"").append((char) ('A' + i)).append(rowNo).append("\" t=\"inlineStr\"");
            if (style != 0) s.append(" s=\"").append(style).append("\"");
            s.append("><is><t xml:space=\"preserve\">").append(xml(v)).append("</t></is></c>");
        }
        s.append("</row>");
    }

    public static void writeXlsx(List<String[]> rows, OutputStream out) throws IOException {
        String xmlHead = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
        String ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        String rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        ZipOutputStream z = new ZipOutputStream(out);

        put(z, "[Content_Types].xml", xmlHead
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>");

        put(z, "_rels/.rels", xmlHead
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + rel + "/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>");

        put(z, "xl/workbook.xml", xmlHead
                + "<workbook xmlns=\"" + ns + "\" xmlns:r=\"" + rel + "\">"
                + "<sheets><sheet name=\"Customers\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");

        put(z, "xl/_rels/workbook.xml.rels", xmlHead
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + rel + "/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"" + rel + "/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>");

        put(z, "xl/styles.xml", xmlHead
                + "<styleSheet xmlns=\"" + ns + "\">"
                + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font></fonts>"
                + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF6658F5\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs>"
                + "</styleSheet>");

        StringBuilder s = new StringBuilder(rows.size() * 220 + 2000);
        s.append(xmlHead).append("<worksheet xmlns=\"").append(ns).append("\">");
        s.append("<sheetViews><sheetView workbookViewId=\"0\">"
                + "<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                + "</sheetView></sheetViews><cols>");
        int[] widths = {24, 22, 16, 18, 30, 18, 18, 18, 16, 16, 10, 12, 12};
        for (int i = 0; i < N; i++) {
            s.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                    .append("\" width=\"").append(widths[i]).append("\" customWidth=\"1\"/>");
        }
        s.append("</cols><sheetData>");
        appendRow(s, 1, HEADERS, 1);
        int r = 2;
        for (String[] row : rows) appendRow(s, r++, row, 0);
        s.append("</sheetData></worksheet>");
        put(z, "xl/worksheets/sheet1.xml", s.toString());

        z.finish();
        z.close();
    }

    // ======================= HTML बनाना =======================

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String buildHtml(List<String[]> rows, String dateText) {
        StringBuilder b = new StringBuilder(rows.size() * 350 + 3000);
        b.append("<!DOCTYPE html><html lang=\"hi\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>Mannat Communication - Jio AirFiber Customers</title><style>"
                + "body{font-family:system-ui,sans-serif;background:#0f0f14;color:#eee;margin:0;padding:16px}"
                + "h1{color:#8a7dff;margin:0}.sub{color:#aaa;margin:4px 0 0}"
                + "input{width:100%;box-sizing:border-box;padding:12px;border-radius:12px;border:1px solid #393c4b;"
                + "background:#1c1d26;color:#fff;margin:14px 0;font-size:16px}"
                + ".w{overflow-x:auto}table{border-collapse:collapse;width:100%;min-width:760px}"
                + "th{background:#6658f5;color:#fff;text-align:left}"
                + "th,td{padding:8px 10px;border-bottom:1px solid #2a2c3a;font-size:14px}"
                + "tbody tr:nth-child(even) td{background:#161720}.hid{display:none}"
                + "</style></head><body><h1>Mannat Communication</h1><p class=\"sub\">Jio AirFiber Customer Records &bull; ")
                .append(rows.size()).append(" customers &bull; ").append(esc(dateText))
                .append("</p><input id=\"q\" placeholder=\"Search...\" oninput=\"f()\">"
                        + "<div class=\"w\"><table id=\"t\"><thead><tr>");
        for (int i = 0; i < N; i++) {
            b.append(i >= 10 ? "<th class=\"hid\">" : "<th>").append(esc(HEADERS[i])).append("</th>");
        }
        b.append("</tr></thead><tbody>");
        for (String[] row : rows) {
            b.append("<tr>");
            for (int i = 0; i < N; i++) {
                String v = i < row.length ? row[i] : "";
                b.append(i >= 10 ? "<td class=\"hid\">" : "<td>").append(esc(v)).append("</td>");
            }
            b.append("</tr>");
        }
        b.append("</tbody></table></div><script>function f(){var q=document.getElementById('q').value.toLowerCase();"
                + "var r=document.querySelectorAll('#t tbody tr');for(var i=0;i<r.length;i++){"
                + "r[i].style.display=r[i].textContent.toLowerCase().indexOf(q)>-1?'':'none';}}"
                + "</script></body></html>");
        return b.toString();
    }

    // ======================= फ़ाइल पढ़ना (अपने-आप पहचान) =======================

    /** JSON backup, .xlsx, HTML या CSV: फ़ाइल देखकर पहचानता है और कस्टमर की लाइनें (13 खाने) लौटाता है */
    public static List<String[]> parseAny(byte[] data) throws Exception {
        if (data.length > 4 && data[0] == 'P' && data[1] == 'K') {
            return nonEmpty(toCustomerRows(readXlsx(new ByteArrayInputStream(data))));
        }
        if (data.length > 4 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF) {
            throw new IOException("यह पुरानी .xls फ़ाइल है। Excel में खोलकर \"Save as .xlsx\" करें, फिर इंपोर्ट करें");
        }
        String t = new String(data, StandardCharsets.UTF_8);
        if (t.startsWith("\uFEFF")) t = t.substring(1);
        String head = t.trim();
        if (head.startsWith("{")) return nonEmpty(fromJson(new JSONObject(head)));
        if (head.toLowerCase(Locale.ROOT).contains("<table")) return nonEmpty(toCustomerRows(parseHtml(t)));
        return nonEmpty(toCustomerRows(parseCsv(t)));
    }

    private static List<String[]> nonEmpty(List<String[]> rows) throws IOException {
        if (rows.isEmpty()) throw new IOException("फ़ाइल में कोई कस्टमर नहीं मिला");
        return rows;
    }

    private static List<String[]> fromJson(JSONObject root) throws Exception {
        if (!"airfiber_customers".equals(root.optString("app"))) {
            throw new IOException("यह AirFiber का बैकअप फ़ाइल नहीं है");
        }
        JSONArray list = root.getJSONArray("customers");
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.getJSONObject(i);
            rows.add(new String[]{
                    it.optString("name", "").trim(),
                    it.optString("father_name", "").trim(),
                    it.optString("mobile", "").trim(),
                    it.optString("location", "").trim(),
                    it.optString("address", "").trim(),
                    it.optString("odu_serial", "").trim(),
                    it.optString("idu_serial", "").trim(),
                    it.optString("stb_serial", "").trim(),
                    it.optString("start_date", "").trim(),
                    it.optString("reminded", "").trim(),
                    it.optString("stages", "").trim(),
                    it.optString("lat", "").trim(),
                    it.optString("lng", "").trim(),
                    it.optString("photo", "")});
        }
        return rows;
    }

    // ---------- CSV ----------
    static List<String[]> parseCsv(String t) {
        List<String[]> rows = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        StringBuilder f = new StringBuilder();
        boolean quoted = false;
        int n = t.length();
        for (int i = 0; i < n; i++) {
            char ch = t.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < n && t.charAt(i + 1) == '"') { f.append('"'); i++; }
                    else quoted = false;
                } else {
                    f.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                cur.add(f.toString());
                f.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < n && t.charAt(i + 1) == '\n') i++;
                cur.add(f.toString());
                f.setLength(0);
                rows.add(cur.toArray(new String[0]));
                cur = new ArrayList<>();
            } else {
                f.append(ch);
            }
        }
        if (f.length() > 0 || !cur.isEmpty()) {
            cur.add(f.toString());
            rows.add(cur.toArray(new String[0]));
        }
        return rows;
    }

    // ---------- HTML ----------
    private static String unescape(String s) {
        s = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String rep = "";
            try {
                int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                rep = new String(Character.toChars(cp));
            } catch (Exception ignored) { }
            m.appendReplacement(out, Matcher.quoteReplacement(rep));
        }
        m.appendTail(out);
        return out.toString().replace("&amp;", "&");
    }

    static List<String[]> parseHtml(String html) {
        List<String[]> rows = new ArrayList<>();
        Matcher tr = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(html);
        Pattern cell = Pattern.compile("<t[hd][^>]*>(.*?)</t[hd]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        while (tr.find()) {
            Matcher m = cell.matcher(tr.group(1));
            List<String> cs = new ArrayList<>();
            while (m.find()) {
                String c = m.group(1).replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]+>", "");
                cs.add(unescape(c).replaceAll("\\s+", " ").trim());
            }
            if (!cs.isEmpty()) rows.add(cs.toArray(new String[0]));
        }
        return rows;
    }

    // ---------- Excel (.xlsx) ----------
    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static int colIndex(String ref) {
        if (ref == null) return -1;
        int c = 0;
        boolean any = false;
        for (int i = 0; i < ref.length(); i++) {
            char ch = ref.charAt(i);
            if (ch >= 'A' && ch <= 'Z') { c = c * 26 + (ch - 'A' + 1); any = true; }
            else if (ch >= 'a' && ch <= 'z') { c = c * 26 + (ch - 'a' + 1); any = true; }
            else break;
        }
        return any ? c - 1 : -1;
    }

    /** 9.87E9 जैसी लिखी संख्या को पूरे अंकों में बदलता है, और 123.0 को 123 */
    private static String plainNumber(String s) {
        String t = s.trim();
        if (t.isEmpty()) return t;
        try {
            if (t.matches("[-+]?[0-9]*\\.?[0-9]+([eE][-+]?[0-9]+)?")) {
                String p = new BigDecimal(t).toPlainString();
                if (p.contains(".")) p = p.replaceAll("0+$", "").replaceAll("\\.$", "");
                return p;
            }
        } catch (Exception ignored) { }
        return t;
    }

    static List<String[]> readXlsx(InputStream in) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                if (n.equals("xl/sharedStrings.xml") || (n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml"))) {
                    files.put(n, readAll(z));
                }
            }
        }
        List<String> shared = new ArrayList<>();
        byte[] ss = files.get("xl/sharedStrings.xml");
        if (ss != null) {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(new ByteArrayInputStream(ss), "UTF-8");
            StringBuilder cur = null;
            int phonetic = 0;
            int ev = p.getEventType();
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if (n.equals("si")) cur = new StringBuilder();
                    else if (n.equals("rPh")) phonetic++;
                    else if (n.equals("t") && cur != null) {
                        String tx = p.nextText();
                        if (phonetic == 0) cur.append(tx);
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String n = p.getName();
                    if (n.equals("rPh")) phonetic--;
                    else if (n.equals("si") && cur != null) { shared.add(cur.toString()); cur = null; }
                }
                ev = p.next();
            }
        }

        String sheetName = files.containsKey("xl/worksheets/sheet1.xml") ? "xl/worksheets/sheet1.xml" : null;
        if (sheetName == null) {
            TreeSet<String> names = new TreeSet<>();
            for (String k : files.keySet()) if (k.startsWith("xl/worksheets/")) names.add(k);
            if (names.isEmpty()) throw new IOException("Excel फ़ाइल में कोई शीट नहीं मिली");
            sheetName = names.first();
        }
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new ByteArrayInputStream(files.get(sheetName)), "UTF-8");
        List<String[]> rows = new ArrayList<>();
        ArrayList<String> cur = null;
        String type = null;
        int col = 0;
        StringBuilder val = new StringBuilder();
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = p.getName();
                if (n.equals("row")) {
                    cur = new ArrayList<>();
                } else if (n.equals("c")) {
                    type = p.getAttributeValue(null, "t");
                    col = colIndex(p.getAttributeValue(null, "r"));
                    if (col < 0 && cur != null) col = cur.size();
                    val.setLength(0);
                } else if (n.equals("v") || n.equals("t")) {
                    val.append(p.nextText());
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String n = p.getName();
                if (n.equals("c") && cur != null) {
                    String s = val.toString();
                    if ("s".equals(type)) {
                        try { s = shared.get(Integer.parseInt(s.trim())); } catch (Exception ex) { s = ""; }
                    } else if (type == null || "n".equals(type)) {
                        s = plainNumber(s);
                    }
                    while (cur.size() <= col) cur.add("");
                    cur.set(col, s.trim());
                } else if (n.equals("row") && cur != null) {
                    rows.add(cur.toArray(new String[0]));
                    cur = null;
                }
            }
            ev = p.next();
        }
        return rows;
    }

    // ======================= टेबल -> कस्टमर की लाइनें =======================

    /** हैडर की लाइन से पहचानता है कि कौन-सा खाना किस कॉलम में है (नहीं मिला = -1) */
    private static int[] mapHeader(String[] h) {
        int[] t = new int[N];
        Arrays.fill(t, -1);
        for (int c = 0; c < h.length; c++) {
            String s = h[c] == null ? "" : h[c].toLowerCase(Locale.ROOT).trim();
            if (s.isEmpty()) continue;
            int f = -1;
            if (s.contains("odu")) f = 5;
            else if (s.contains("idu")) f = 6;
            else if (s.contains("stb")) f = 7;
            else if (s.contains("father") || s.contains("पिता")) f = 1;
            else if (s.contains("mobile") || s.contains("phone") || s.contains("मोबाइल")) f = 2;
            else if (s.contains("location") || s.contains("village") || s.contains("गाँव")
                    || s.contains("गांव")) f = 3;
            else if (s.contains("address") || s.contains("पता")) f = 4;
            else if (s.contains("sent") || s.contains("remind") || s.contains("message")) f = 9;
            else if (s.contains("date") || s.contains("connection") || s.contains("start")
                    || s.contains("तारीख")) f = 8;
            else if (s.contains("stage")) f = 10;
            else if (s.equals("lat") || s.contains("latitude")) f = 11;
            else if (s.equals("lng") || s.equals("lon") || s.contains("longitude")) f = 12;
            else if (s.contains("name") || s.contains("नाम")) f = 0;
            if (f >= 0 && t[f] < 0) t[f] = c;
        }
        return t;
    }

    private static String normDate(String s, boolean keepIfUnknown) {
        if (s == null) return "";
        s = s.trim();
        if (s.isEmpty() || s.equals("NO-WA")) return s;
        try {
            if (s.matches("\\d{5}(\\.\\d+)?")) {                 // Excel की तारीख़ वाली संख्या
                double d = Double.parseDouble(s);
                Calendar c = Calendar.getInstance();
                c.clear();
                c.set(1899, Calendar.DECEMBER, 30);
                c.add(Calendar.DAY_OF_YEAR, (int) Math.floor(d));
                return Reminder.format(c.getTime());
            }
        } catch (Exception ignored) { }
        java.util.Date d0 = Reminder.parseDate(s);
        if (d0 != null) return Reminder.format(d0);
        String[] fmts = {"yyyy-MM-dd", "dd/MM/yyyy", "dd.MM.yyyy", "d-M-yyyy", "d/M/yyyy"};
        for (String fm : fmts) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(fm, Locale.US);
                f.setLenient(false);
                return Reminder.format(f.parse(s));
            } catch (Exception ignored) { }
        }
        return keepIfUnknown ? s : "";
    }

    static List<String[]> toCustomerRows(List<String[]> table) {
        int[] idx = new int[N];
        Arrays.fill(idx, -1);
        int headerRow = -1;
        for (int r = 0; r < Math.min(table.size(), 6); r++) {
            int[] t = mapHeader(table.get(r));
            if (t[0] >= 0) {
                idx = t;
                headerRow = r;
                break;
            }
        }
        if (headerRow < 0) {                       // हैडर नहीं पहचाना: हमारा अपना क्रम मान लो
            for (int i = 0; i < N; i++) idx[i] = i;
            headerRow = 0;
        }
        List<String[]> out = new ArrayList<>();
        for (int r = headerRow + 1; r < table.size(); r++) {
            String[] src = table.get(r);
            String[] o = new String[N];
            boolean any = false;
            for (int i = 0; i < N; i++) {
                String v = "";
                if (idx[i] >= 0 && idx[i] < src.length && src[idx[i]] != null) v = src[idx[i]].trim();
                o[i] = v;
                if (!v.isEmpty()) any = true;
            }
            if (!any) continue;
            o[2] = o[2].replaceAll("\\s+", "").replaceAll("\\.0$", "");
            o[8] = normDate(o[8], false);
            o[9] = normDate(o[9], true);
            out.add(o);
        }
        return out;
    }
}
