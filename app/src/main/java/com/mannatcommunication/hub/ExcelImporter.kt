package com.mannatcommunication.hub

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Reads an .xlsx file (our own export, or one re-saved by Excel) without any library.
 * Sheets named IDU / STB / ODU are read: column A = Sr. No., column B = serial number (RSN).
 * Sr. No. in column A is kept, so empty slots stay empty.
 */
object ExcelImporter {

    fun read(input: InputStream): Map<String, List<String>>? {
        return try {
            val files = HashMap<String, ByteArray>()
            ZipInputStream(input).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    if (!e.isDirectory) files[e.name] = zip.readBytes()
                    e = zip.nextEntry
                }
            }
            val shared = parseShared(files["xl/sharedStrings.xml"])
            val sheetNames = parseWorkbook(files["xl/workbook.xml"])          // name -> rId
            val rels = parseRels(files["xl/_rels/workbook.xml.rels"])         // rId -> target
            val out = LinkedHashMap<String, List<String>>()
            var any = false
            for ((name, rid) in sheetNames) {
                val type = DeviceStore.TYPES.firstOrNull { it.equals(name.trim(), ignoreCase = true) } ?: continue
                var target = rels[rid] ?: continue
                target = target.trimStart('/')
                if (!target.startsWith("xl/")) target = "xl/$target"
                val bytes = files[target] ?: continue
                out[type] = parseSheet(bytes, shared)
                any = true
            }
            if (any) out else null
        } catch (e: Exception) {
            null
        }
    }

    private fun parser(bytes: ByteArray): XmlPullParser {
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(bytes), "UTF-8")
        return p
    }

    private fun parseShared(bytes: ByteArray?): List<String> {
        val list = ArrayList<String>()
        if (bytes == null) return list
        val p = parser(bytes)
        var sb = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                if (p.name == "si") sb = StringBuilder()
                else if (p.name == "t") sb.append(p.nextText())
            } else if (ev == XmlPullParser.END_TAG && p.name == "si") {
                list.add(sb.toString())
            }
            ev = p.next()
        }
        return list
    }

    private fun idAttr(p: XmlPullParser): String? {
        for (i in 0 until p.attributeCount) {
            val n = p.getAttributeName(i)
            if (n == "r:id" || (n.endsWith(":id") && n != "sheetId")) return p.getAttributeValue(i)
        }
        return null
    }

    private fun parseWorkbook(bytes: ByteArray?): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        if (bytes == null) return map
        val p = parser(bytes)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "sheet") {
                val name = p.getAttributeValue(null, "name")
                val id = idAttr(p)
                if (name != null && id != null) map[name] = id
            }
            ev = p.next()
        }
        return map
    }

    private fun parseRels(bytes: ByteArray?): Map<String, String> {
        val map = HashMap<String, String>()
        if (bytes == null) return map
        val p = parser(bytes)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id")
                val target = p.getAttributeValue(null, "Target")
                if (id != null && target != null) map[id] = target
            }
            ev = p.next()
        }
        return map
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<String> {
        // row number -> (A text, B text)
        val colA = HashMap<Int, String>()
        val colB = HashMap<Int, String>()
        val p = parser(bytes)
        var ref = ""
        var t: String? = null
        var v: String? = null
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "c" -> { ref = p.getAttributeValue(null, "r") ?: ""; t = p.getAttributeValue(null, "t"); v = null }
                    "v" -> v = p.nextText()
                    "t" -> v = (v ?: "") + p.nextText()
                }
            } else if (ev == XmlPullParser.END_TAG && p.name == "c") {
                var text = v ?: ""
                if (t == "s") text = shared.getOrNull(text.trim().toIntOrNull() ?: -1) ?: ""
                val col = ref.takeWhile { it.isLetter() }
                val row = ref.dropWhile { it.isLetter() }.toIntOrNull()
                if (row != null) {
                    if (col == "A") colA[row] = text
                    if (col == "B") colB[row] = text
                }
            }
            ev = p.next()
        }

        val list = ArrayList<String>()
        for (row in colB.keys.sorted()) {
            val rsn = colB[row]!!.trim()
            if (rsn.isEmpty() || rsn.startsWith("Serial", ignoreCase = true)) continue
            val n = colA[row]?.trim()?.toDoubleOrNull()?.toInt() ?: 0
            if (n in 1..200000 && (n > list.size || list[n - 1].isEmpty())) {
                while (list.size < n) list.add("")
                list[n - 1] = rsn
            } else {
                list.add(rsn)
            }
        }
        return list
    }
}
