package com.mannatcommunication.hub

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a real .xlsx (Excel) file without any extra library.
 * One sheet per list (IDU, STB, ODU) with columns: Sr. No. | Serial Number (RSN). Empty slots are skipped, Sr. No. stays the slot number.
 */
object ExcelExporter {

    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun sheetXml(items: List<String>): String {
        val sb = StringBuilder()
        sb.append(HEAD)
        sb.append("<worksheet xmlns=\"").append(NS_MAIN).append("\">")
        sb.append("<cols>")
        sb.append("<col min=\"1\" max=\"1\" width=\"10\" customWidth=\"1\"/>")
        sb.append("<col min=\"2\" max=\"2\" width=\"26\" customWidth=\"1\"/>")
        sb.append("</cols><sheetData>")
        sb.append("<row r=\"1\">")
        sb.append("<c r=\"A1\" t=\"inlineStr\" s=\"1\"><is><t>Sr. No.</t></is></c>")
        sb.append("<c r=\"B1\" t=\"inlineStr\" s=\"1\"><is><t>Serial Number (RSN)</t></is></c>")
        sb.append("</row>")
        var r = 1
        items.forEachIndexed { i, rsn ->
            if (rsn.isEmpty()) return@forEachIndexed   // empty slot: keep the Sr. No. gap
            r++
            sb.append("<row r=\"").append(r).append("\">")
            sb.append("<c r=\"A").append(r).append("\"><v>").append(i + 1).append("</v></c>")
            sb.append("<c r=\"B").append(r).append("\" t=\"inlineStr\"><is><t>")
                .append(esc(rsn)).append("</t></is></c>")
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun write(out: OutputStream, sheets: List<Pair<String, List<String>>>) {
        ZipOutputStream(out).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            // [Content_Types].xml
            val ct = StringBuilder(HEAD)
            ct.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            ct.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            ct.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            ct.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
            ct.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
            sheets.indices.forEach { i ->
                ct.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
            }
            ct.append("</Types>")
            put("[Content_Types].xml", ct.toString())

            // _rels/.rels
            put(
                "_rels/.rels",
                HEAD + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"" + NS_REL + "/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                    "</Relationships>"
            )

            // xl/workbook.xml
            val wb = StringBuilder(HEAD)
            wb.append("<workbook xmlns=\"").append(NS_MAIN).append("\" xmlns:r=\"").append(NS_REL).append("\"><sheets>")
            sheets.forEachIndexed { i, s ->
                wb.append("<sheet name=\"").append(esc(s.first)).append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>")
            }
            wb.append("</sheets></workbook>")
            put("xl/workbook.xml", wb.toString())

            // xl/_rels/workbook.xml.rels
            val rels = StringBuilder(HEAD)
            rels.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            sheets.indices.forEach { i ->
                rels.append("<Relationship Id=\"rId").append(i + 1).append("\" Type=\"").append(NS_REL)
                    .append("/worksheet\" Target=\"worksheets/sheet").append(i + 1).append(".xml\"/>")
            }
            rels.append("<Relationship Id=\"rId").append(sheets.size + 1).append("\" Type=\"").append(NS_REL)
                .append("/styles\" Target=\"styles.xml\"/>")
            rels.append("</Relationships>")
            put("xl/_rels/workbook.xml.rels", rels.toString())

            // xl/styles.xml (style 1 = bold header)
            put(
                "xl/styles.xml",
                HEAD + "<styleSheet xmlns=\"" + NS_MAIN + "\">" +
                    "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
                    "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                    "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill>" +
                    "<fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                    "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
                    "<cellXfs count=\"2\">" +
                    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
                    "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +
                    "</cellXfs>" +
                    "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
                    "</styleSheet>"
            )

            // sheets
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(s.second)) }
        }
    }
}
