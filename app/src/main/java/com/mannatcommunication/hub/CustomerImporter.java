package com.mannatcommunication.hub;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/**
 * कोई भी फ़ाइल पढ़ता है: Excel (.xlsx), ऐप का सेव किया HTML, या CSV। फ़ाइल का प्रकार नाम से नहीं, अंदर से पहचानता है।
 *
 * हर कस्टमर एक Map है, इन्हीं चाबियों के साथ (सब String, खाली हो तो ""):
 *   id (Work Order), name, father, village, near, mobile, idu, stb, odu, status
 *
 * इस्तेमाल:
 *   CustomerImporter.Result r = CustomerImporter.read(getContentResolver().openInputStream(uri));
 *   for (Map<String,String> c : r.customers) { ... अपने डेटाबेस में जोड़ो ... }
 *
 * बाहरी लाइब्रेरी की ज़रूरत नहीं (Apache POI नहीं), सिर्फ़ Java/Android के अपने क्लास।
 */
public final class CustomerImporter {
    private CustomerImporter() { }

    public static final class Result {
        public final List<Map<String, String>> customers = new ArrayList<>();
        /** सिर्फ़ डिवाइस नंबर वाली (बिना नाम/मोबाइल की) पंक्तियाँ, जो छोड़ दी गईं */
        public int skippedRows;
        /** "xlsx", "html" या "csv" */
        public String source = "";
    }

    private static final long MAX_BYTES = 40L * 1024 * 1024;
    private static final Pattern RSN = Pattern.compile("(?<![A-Z0-9])R[A-Z0-9]{14}(?![A-Z0-9])");
    private static final String[] KEYS = {"id", "name", "father", "village", "near", "mobile", "idu", "stb", "odu", "status"};

    // ======================= मुख्य दरवाज़ा =======================

    public static Result read(InputStream in) throws Exception {
        byte[] b = readAll(in);
        Result r = new Result();
        if (b.length > 3 && b[0] == 'P' && b[1] == 'K') {                  // xlsx असल में zip होती है
            r.source = "xlsx";
            fromSheets(parseXlsx(b), r);
        } else {
            String t = new String(b, StandardCharsets.UTF_8);
            if (t.startsWith("\uFEFF")) t = t.substring(1);               // Excel वाला BOM हटाओ
            if (t.contains("const SEED=")) {
                r.source = "html";
                fromHtml(t, r);
            } else {
                r.source = "csv";
                fromSheets(Collections.singletonList(parseCsv(t)), r);
            }
        }
        return r;
    }

    /** डुप्लिकेट जाँच के लिए: Work Order हो तो वही, वरना मोबाइल + नाम */
    public static String dedupeKey(Map<String, String> c) {
        String id = c.get("id") == null ? "" : c.get("id").trim().toLowerCase(Locale.ROOT);
        if (!id.isEmpty()) return "wo:" + id;
        String m = c.get("mobile") == null ? "" : c.get("mobile");
        String n = c.get("name") == null ? "" : c.get("name").trim().toLowerCase(Locale.ROOT);
        return "mn:" + m + "|" + n;
    }

    // ======================= RSN पहचान =======================

    /** RSN के 4-5 अक्षर: HG = IDU, SB = STB, OD = ODU (C6 भी ODU) */
    public static String rsnType(String rsn) {
        if (rsn == null || rsn.length() != 15) return "";
        switch (rsn.substring(3, 5)) {
            case "HG": return "idu";
            case "SB": return "stb";
            case "OD": return "odu";
            default: return "";
        }
    }

    /** text में जितने RSN हैं, हर एक को उसके सही खाने (idu/stb/odu) में डालता है। fallback: पहचान न हो तो इस खाने में */
    private static void addDevices(Map<String, String> m, String text, String fallback) {
        if (text == null) return;
        String up = text.toUpperCase(Locale.ROOT);
        Matcher mt = RSN.matcher(up);
        boolean any = false;
        while (mt.find()) {
            any = true;
            String r = mt.group();
            String k = rsnType(r);
            if (k.isEmpty()) k = fallback == null ? "" : fallback;
            if (!k.isEmpty()) append(m, k, r);
        }
        if (!any && fallback != null && !text.trim().isEmpty()) append(m, fallback, text.trim());
    }

    private static void append(Map<String, String> m, String k, String v) {
        String cur = m.get(k);
        if (cur == null || cur.isEmpty()) { m.put(k, v); return; }
        for (String p : cur.split(" ")) if (p.equals(v)) return;
        m.put(k, cur + " " + v);
    }

    // ======================= HTML =======================

    private static void fromHtml(String t, Result r) {
        int s = t.indexOf("const SEED=") + "const SEED=".length();
        int e = t.indexOf(";/*END*/", s);
        if (e < 0) throw new IllegalArgumentException("HTML में कस्टमर का डेटा नहीं मिला");
        Object root = new Json(t.substring(s, e)).parse();
        if (!(root instanceof List)) throw new IllegalArgumentException("HTML का डेटा ग़लत है");
        for (Object o : (List<?>) root) {
            if (!(o instanceof Map)) continue;
            Map<?, ?> src = (Map<?, ?>) o;
            Map<String, String> m = blank();
            for (String k : new String[]{"id", "name", "father", "village", "near", "status"}) m.put(k, str(src.get(k)));
            m.put("mobile", mobile(str(src.get("mobile"))));
            if (src.containsKey("idu") || src.containsKey("odu")) {              // नया फ़ॉर्मेट
                addDevices(m, str(src.get("idu")), "idu");
                addDevices(m, str(src.get("stb")), "stb");
                addDevices(m, str(src.get("odu")), "odu");
            } else {                                                              // पुराना फ़ॉर्मेट: type + rsn + stb
                String type = str(src.get("type")).toUpperCase(Locale.ROOT);
                String fb = (type.contains("ODU") || type.contains("C6")) ? "odu" : type.contains("STB") ? "stb" : "idu";
                addDevices(m, str(src.get("rsn")), fb);
                addDevices(m, str(src.get("stb")), "stb");
            }
            if (m.get("name").isEmpty() && m.get("mobile").isEmpty()) { r.skippedRows++; continue; }
            r.customers.add(m);
        }
    }

    // ======================= Excel / CSV की पंक्तियों से कस्टमर =======================

    private static void fromSheets(List<List<List<String>>> sheets, Result r) {
        for (List<List<String>> rows : sheets) {
            if (rows.isEmpty()) continue;
            Map<Integer, String> colField = new HashMap<>();
            int dataStart = 0;
            int hdr = findHeader(rows, colField);
            if (hdr >= 0) {
                dataStart = hdr + 1;
            } else if (maxCols(rows) <= 3) {                                    // सिर्फ़ नंबरों की सूची (जैसे Ran_odu.xlsx)
                for (List<String> row : rows) if (hasRsn(row)) r.skippedRows++;
                continue;
            } else {                                                              // हेडिंग नहीं: आपके डायलॉग वाला क्रम मानो
                String[] order = {"id", "name", "father", "village", "near", "mobile"};
                for (int i = 0; i < order.length; i++) colField.put(i, order[i]);
            }
            for (int i = dataStart; i < rows.size(); i++) {
                Map<String, String> m = rowToMap(rows.get(i), colField);
                if (m == null) continue;
                if (m.get("name").isEmpty() && m.get("mobile").isEmpty()) {
                    if (!m.get("idu").isEmpty() || !m.get("stb").isEmpty() || !m.get("odu").isEmpty()) r.skippedRows++;
                    continue;
                }
                r.customers.add(m);
            }
        }
    }

    private static int maxCols(List<List<String>> rows) {
        int n = 0;
        for (List<String> r : rows) n = Math.max(n, r.size());
        return n;
    }

    private static boolean hasRsn(List<String> row) {
        for (String c : row) if (RSN.matcher(c.toUpperCase(Locale.ROOT)).find()) return true;
        return false;
    }

    /** पहली 15 पंक्तियों में वह पंक्ति ढूँढो जिसमें कम से कम 2 जानी-पहचानी हेडिंग हों */
    private static int findHeader(List<List<String>> rows, Map<Integer, String> colField) {
        for (int i = 0; i < Math.min(15, rows.size()); i++) {
            Map<Integer, String> f = new HashMap<>();
            java.util.Set<String> distinct = new java.util.HashSet<>();
            List<String> row = rows.get(i);
            for (int c = 0; c < row.size(); c++) {
                String k = headerField(row.get(c));
                if (!k.isEmpty()) {
                    f.put(c, k);
                    if (!k.equals("rsn") && !k.equals("idu") && !k.equals("stb") && !k.equals("odu")) distinct.add(k);
                }
            }
            if (distinct.size() >= 2) { colField.putAll(f); return i; }
        }
        return -1;
    }

    private static String headerField(String h) {
        String s = h == null ? "" : h.toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return "";
        if (s.contains("father") || s.contains("s/o") || s.contains("पिता")) return "father";
        if ((s.contains("work") && s.contains("order")) || s.equals("wo") || s.startsWith("wo ")
                || s.contains("wo no") || s.contains("order no")) return "id";
        if (s.contains("near") || s.contains("landmark") || s.contains("नियर")) return "near";
        if (s.contains("village") || s.contains("location") || s.contains("address")
                || s.contains("गाँव") || s.contains("गांव") || s.contains("पता")) return "village";
        if (s.contains("mobile") || s.contains("phone") || s.contains("contact") || s.contains("मोबाइल")) return "mobile";
        if (s.contains("status") || s.contains("remark")) return "status";
        if (s.contains("idu")) return "idu";
        if (s.contains("stb") || s.contains("set top") || s.contains("settop")) return "stb";
        if (s.contains("odu") || s.contains("c6")) return "odu";
        if (s.contains("rsn") || s.contains("serial") || s.contains("device")) return "rsn";
        if (s.contains("name") || s.contains("customer") || s.contains("नाम")) return "name";
        return "";
    }

    private static Map<String, String> rowToMap(List<String> cells, Map<Integer, String> colField) {
        Map<String, String> m = blank();
        boolean any = false;
        for (int c = 0; c < cells.size(); c++) {
            String v = clean(cells.get(c));
            if (v.isEmpty()) continue;
            any = true;
            String f = colField.get(c);
            if (f == null) {                                                      // बिना हेडिंग वाला कॉलम: नंबर हो तो पहचानो
                addDevices(m, v, null);
                continue;
            }
            switch (f) {
                case "mobile": m.put("mobile", mobile(v)); break;
                case "idu": case "stb": case "odu": addDevices(m, v, f); break;
                case "rsn": addDevices(m, v, null); break;
                default: m.put(f, v);
            }
        }
        if (!any) return null;
        if (m.get("mobile").isEmpty()) {                                          // मोबाइल का कॉलम न मिला: किसी भी सेल में 10 अंक का नंबर
            for (String v : cells) {
                String d = v == null ? "" : v.replaceAll("\\D", "");
                if (d.length() >= 10 && d.matches("(91|0)?[6-9]\\d{9}")) { m.put("mobile", mobile(d)); break; }
            }
        }
        return m;
    }

    private static Map<String, String> blank() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : KEYS) m.put(k, "");
        return m;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\u00A0', ' ').trim();
    }

    private static String str(Object o) {
        return o == null ? "" : clean(String.valueOf(o));
    }

    private static String mobile(String v) {
        String d = v == null ? "" : v.replaceAll("\\D", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    // ======================= CSV =======================

    private static List<List<String>> parseCsv(String t) {
        int first = t.indexOf('\n');
        String head = first < 0 ? t : t.substring(0, first);
        char sep = ',';
        int bc = count(head, ','), bt = count(head, '\t'), bs = count(head, ';');
        if (bt > bc && bt >= bs) sep = '\t'; else if (bs > bc) sep = ';';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (q) {
                if (c == '"') {
                    if (i + 1 < t.length() && t.charAt(i + 1) == '"') { cell.append('"'); i++; }
                    else q = false;
                } else cell.append(c);
            } else if (c == '"') q = true;
            else if (c == sep) { row.add(cell.toString()); cell.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < t.length() && t.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).trim().isEmpty())) rows.add(row);
                row = new ArrayList<>();
            } else cell.append(c);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    // ======================= XLSX (zip + XML) =======================

    private static List<List<List<String>>> parseXlsx(byte[] data) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                if (n.equals("xl/workbook.xml") || n.equals("xl/_rels/workbook.xml.rels")
                        || n.equals("xl/sharedStrings.xml") || (n.startsWith("xl/worksheets/") && n.endsWith(".xml"))) {
                    files.put(n, readAll(z));
                }
            }
        }
        List<String> sst = new ArrayList<>();
        if (files.containsKey("xl/sharedStrings.xml")) {
            SstHandler h = new SstHandler();
            sax(files.get("xl/sharedStrings.xml"), h);
            sst = h.list;
        }
        // शीट का क्रम: workbook.xml + rels से
        List<String> paths = new ArrayList<>();
        if (files.containsKey("xl/workbook.xml") && files.containsKey("xl/_rels/workbook.xml.rels")) {
            RelsHandler rh = new RelsHandler();
            sax(files.get("xl/_rels/workbook.xml.rels"), rh);
            WbHandler wh = new WbHandler();
            sax(files.get("xl/workbook.xml"), wh);
            for (String rid : wh.rids) {
                String t = rh.map.get(rid);
                if (t == null) continue;
                paths.add(t.startsWith("/") ? t.substring(1) : "xl/" + t);
            }
        }
        if (paths.isEmpty()) {
            for (String k : files.keySet()) if (k.startsWith("xl/worksheets/sheet")) paths.add(k);
            Collections.sort(paths);
        }
        List<List<List<String>>> sheets = new ArrayList<>();
        for (String p : paths) {
            byte[] x = files.get(p);
            if (x == null) continue;
            SheetHandler sh = new SheetHandler(sst);
            sax(x, sh);
            sheets.add(sh.rows);
        }
        return sheets;
    }

    private static void sax(byte[] xml, DefaultHandler h) throws Exception {
        SAXParserFactory f = SAXParserFactory.newInstance();
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        SAXParser p = f.newSAXParser();
        p.parse(new InputSource(new ByteArrayInputStream(xml)), h);
    }

    private static final class SstHandler extends DefaultHandler {
        final List<String> list = new ArrayList<>();
        private StringBuilder cur;
        private boolean inT;
        private int phonetic;

        @Override public void startElement(String u, String l, String q, Attributes a) {
            if (q.equals("si")) cur = new StringBuilder();
            else if (q.equals("rPh")) phonetic++;
            else if (q.equals("t")) inT = true;
        }
        @Override public void characters(char[] ch, int s, int n) {
            if (inT && phonetic == 0 && cur != null) cur.append(ch, s, n);
        }
        @Override public void endElement(String u, String l, String q) {
            if (q.equals("t")) inT = false;
            else if (q.equals("rPh")) phonetic--;
            else if (q.equals("si")) { list.add(cur == null ? "" : cur.toString()); cur = null; }
        }
    }

    private static final class RelsHandler extends DefaultHandler {
        final Map<String, String> map = new HashMap<>();
        @Override public void startElement(String u, String l, String q, Attributes a) {
            if (q.equals("Relationship")) map.put(a.getValue("Id"), a.getValue("Target"));
        }
    }

    private static final class WbHandler extends DefaultHandler {
        final List<String> rids = new ArrayList<>();
        @Override public void startElement(String u, String l, String q, Attributes a) {
            if (q.equals("sheet")) rids.add(a.getValue("r:id"));
        }
    }

    private static final class SheetHandler extends DefaultHandler {
        final List<List<String>> rows = new ArrayList<>();
        private final List<String> sst;
        private TreeMap<Integer, String> cur;
        private String ref, type;
        private final StringBuilder txt = new StringBuilder();
        private boolean inV, inT;

        SheetHandler(List<String> sst) { this.sst = sst; }

        @Override public void startElement(String u, String l, String q, Attributes a) {
            if (q.equals("row")) cur = new TreeMap<>();
            else if (q.equals("c")) { ref = a.getValue("r"); type = a.getValue("t"); txt.setLength(0); }
            else if (q.equals("v")) inV = true;
            else if (q.equals("t")) inT = true;
        }
        @Override public void characters(char[] ch, int s, int n) {
            if (inV || inT) txt.append(ch, s, n);
        }
        @Override public void endElement(String u, String l, String q) {
            if (q.equals("v")) inV = false;
            else if (q.equals("t")) inT = false;
            else if (q.equals("c")) {
                if (cur != null && ref != null) cur.put(colIndex(ref), resolve());
            } else if (q.equals("row")) {
                if (cur != null && !cur.isEmpty()) {
                    int max = cur.lastKey();
                    List<String> r = new ArrayList<>(Collections.nCopies(max + 1, ""));
                    for (Map.Entry<Integer, String> e : cur.entrySet()) r.set(e.getKey(), e.getValue());
                    rows.add(r);
                }
                cur = null;
            }
        }

        private String resolve() {
            String s = txt.toString();
            if ("s".equals(type)) {
                try {
                    int k = Integer.parseInt(s.trim());
                    return k >= 0 && k < sst.size() ? sst.get(k) : "";
                } catch (Exception e) { return ""; }
            }
            if ("inlineStr".equals(type) || "str".equals(type)) return s;
            if ("e".equals(type)) return "";
            if ("b".equals(type)) return "1".equals(s.trim()) ? "TRUE" : "FALSE";
            return plainNumber(s);
        }
    }

    private static int colIndex(String ref) {
        int n = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c < 'A' || c > 'Z') break;
            n = n * 26 + (c - 'A' + 1);
        }
        return Math.max(0, n - 1);
    }

    /** 9.87654321E9 जैसा लिखा हो तो 9876543210 बनाओ */
    private static String plainNumber(String s) {
        String t = s == null ? "" : s.trim();
        if (t.isEmpty()) return "";
        if (t.matches("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?")) {
            try { return new BigDecimal(t).stripTrailingZeros().toPlainString(); } catch (Exception ignored) { }
        }
        return t;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BYTES) throw new IOException("फ़ाइल बहुत बड़ी है");
        }
        return out.toByteArray();
    }

    // ======================= छोटा JSON पार्सर (HTML के SEED के लिए) =======================

    private static final class Json {
        private final String s;
        private int i;
        Json(String s) { this.s = s; }

        Object parse() { return value(); }

        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        private Object value() {
            ws();
            if (i >= s.length()) throw err();
            char c = s.charAt(i);
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(value());
                    ws();
                    char d = s.charAt(i++);
                    if (d == ']') break;
                    if (d != ',') throw err();
                }
                return l;
            }
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws();
                    String k = str();
                    ws();
                    if (s.charAt(i++) != ':') throw err();
                    m.put(k, value());
                    ws();
                    char d = s.charAt(i++);
                    if (d == '}') break;
                    if (d != ',') throw err();
                }
                return m;
            }
            if (c == '"') return str();
            int j = i;
            while (i < s.length() && ",]} \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String lit = s.substring(j, i);
            return lit.equals("null") ? null : lit;
        }

        private String str() {
            if (s.charAt(i) != '"') throw err();
            i++;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') break;
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 't': b.append('\t'); break;
                        case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
            return b.toString();
        }

        private IllegalArgumentException err() {
            return new IllegalArgumentException("HTML का डेटा पढ़ नहीं पाया (स्थान " + i + ")");
        }
    }
}
