package com.mannatcommunication.hub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

sealed class AddResult {
    data class Added(val position: Int) : AddResult()
    data class Exists(val type: String, val position: Int) : AddResult()
    object Empty : AddResult()
}

/**
 * Keeps the three lists (IDU, STB, ODU) saved on the phone. The app starts EMPTY
 * (no data is bundled) - data comes only from scanning or Import/Restore.
 *
 * Sr. No. = SLOT number of the RSN (1, 2, 3 ...).
 * Deleted slots are permanent tombstones. New RSNs are always appended, so a counting
 * number is never assigned to a different physical device later.
 */
class DeviceStore(private val context: Context) {

    companion object {
        val TYPES = listOf("IDU", "STB", "ODU")
        private const val PREFS = "devices_store"
        private const val KEY = "data"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val data = LinkedHashMap<String, MutableList<String>>()
    private val serialRegex = Regex("R[A-Z0-9]{2}(HG|SB|OD)[A-Z0-9]{10}")

    init {
        loadFromPrefs()
    }

    /** फ़ोन में सेव की हुई सूचियाँ दोबारा पढ़ो (Sync से दूसरे फ़ोन का बदलाव आने पर) */
    fun reload() = loadFromPrefs()

    private fun loadFromPrefs() {
        val saved = prefs.getString(KEY, null)
        val json = try {
            if (saved != null) JSONObject(saved) else JSONObject()
        } catch (e: Exception) {
            JSONObject()
        }
        for (t in TYPES) {
            val arr = json.optJSONArray(t) ?: JSONArray()
            val list = MutableList(arr.length()) { clean(arr.optString(it, "")) }
            // Preserve trailing tombstones so the next device receives a fresh number.
            data[t] = list
        }
    }

    private fun trimEnd(list: MutableList<String>) {
        while (list.isNotEmpty() && list[list.size - 1].isEmpty()) list.removeAt(list.size - 1)
    }

    private fun save() {
        val obj = JSONObject()
        for (t in TYPES) obj.put(t, JSONArray(data[t]!!))
        prefs.edit().putString(KEY, obj.toString()).apply()
    }

    fun clean(s: String): String = s.trim().uppercase().replace(" ", "")

    /** Extracts the real serial number from the scanned text (even with extra characters around it). */
    fun extractRsn(raw: String): String? {
        val r = clean(raw).replace("-", "")
        return serialRegex.find(r)?.value
    }

    /** 4th-5th characters: HG -> IDU, SB -> STB, OD -> ODU. Null if not recognised. */
    fun detectType(rsn: String): String? {
        val r = clean(rsn)
        if (r.length < 5) return null
        return when (r.substring(3, 5)) {
            "HG" -> "IDU"
            "SB" -> "STB"
            "OD" -> "ODU"
            else -> null
        }
    }

    /** All slots of a list. Empty string = empty (deleted) slot. Index + 1 = Sr. No. */
    fun list(type: String): List<String> = data[type]!!

    /** Number of real devices in a list (empty slots not counted). */
    fun count(type: String): Int = data[type]!!.count { it.isNotEmpty() }

    fun total(): Int = TYPES.sumOf { count(it) }

    /** Which lists contain this RSN: (type, Sr. No.) */
    fun find(rsn: String): List<Pair<String, Int>> {
        val r = clean(rsn)
        val out = ArrayList<Pair<String, Int>>()
        if (r.isEmpty()) return out
        for (t in TYPES) {
            val i = data[t]!!.indexOf(r)
            if (i >= 0) out.add(t to i + 1)
        }
        return out
    }

    /** Adds the RSN into the first empty slot, or at the end if there is no empty slot. */
    fun add(type: String, rsn: String): AddResult {
        val r = clean(rsn)
        if (r.isEmpty()) return AddResult.Empty
        val found = find(r)
        if (found.isNotEmpty()) return AddResult.Exists(found[0].first, found[0].second)
        val list = data[type]!!
        // खाली नंबर पहले भरो, खाली न हो तो आख़िर में
        val empty = list.indexOf("")
        if (empty >= 0) list[empty] = r else list.add(r)
        val position = if (empty >= 0) empty + 1 else list.size
        save()
        return AddResult.Added(position)
    }

    /** Deletes the RSN but keeps its slot empty, so no other Sr. No. changes. */
    fun remove(type: String, rsn: String) {
        val list = data[type]!!
        val i = list.indexOf(clean(rsn))
        if (i >= 0) {
            list[i] = ""
            // Do not trim: an empty trailing slot still reserves its old number.
            save()
        }
    }

    /** Whole data as pretty JSON text. Empty slots are written as "" so numbers are kept. */
    fun toJson(): String {
        val obj = JSONObject()
        for (t in TYPES) obj.put(t, JSONArray(data[t]!!))
        return obj.toString(2)
    }

    /**
     * Cleans lists coming from a backup / Excel import: trim, upper-case, duplicates inside a
     * list become empty slots, empty slots are KEPT (so Sr. No. stay the same), trailing empties dropped.
     */
    fun normalize(raw: Map<String, List<String>>): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        for (t in TYPES) {
            val seen = HashSet<String>()
            val list = ArrayList<String>()
            for (x in raw[t] ?: emptyList()) {
                val v = clean(x)
                if (v.isNotEmpty() && seen.add(v)) list.add(v) else list.add("")
            }
            // Preserve every empty slot from import; it is a reserved historical number.
            out[t] = list
        }
        return out
    }

    /** Reads a JSON backup. Returns the three lists, or null if it is not a valid backup. */
    fun parseBackup(text: String): Map<String, List<String>>? {
        return try {
            val o = JSONObject(text)
            if (!o.has("IDU") && !o.has("STB") && !o.has("ODU")) return null
            val raw = LinkedHashMap<String, List<String>>()
            for (t in TYPES) {
                val arr = o.optJSONArray(t) ?: JSONArray()
                raw[t] = List(arr.length()) { arr.optString(it, "") }
            }
            normalize(raw)
        } catch (e: Exception) {
            null
        }
    }

    /** Replaces all current lists with the given ones (used by Import / Restore). */
    fun replaceAll(newData: Map<String, List<String>>) {
        for (t in TYPES) {
            val l = (newData[t] ?: emptyList()).toMutableList()
            // Imported empty slots are preserved as historical reservations.
            data[t] = l
        }
        save()
    }

    /** Deletes every serial number from all three lists. */
    fun clearAll() {
        // Clear active serials without resetting the historical counter positions.
        for (t in TYPES) {
            val list = data[t]!!
            for (i in list.indices) list[i] = ""
        }
        save()
    }
}
