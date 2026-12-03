package com.james.wishtap

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * AutoTextManager — user-defined text shortcuts (Auto-Text).
 *
 * Stored locally in SharedPreferences "wishtap_autotext" as a single
 * JSON string under key "entries". Unlimited entries.
 */
object AutoTextManager {

    private const val FILE = "wishtap_autotext"
    private const val KEY_ENTRIES = "entries"

    val DEFAULTS: Map<String, String> = mapOf(
        ";sm" to "Assalamu'alaikum warahmatullahi wabarakatuh ",
        ";ws" to "Wa'alaikumsalam warahmatullahi wabarakatuh ",
        ";hai" to "Halo! Apa kabar? ",
        ";mksh" to "Terima kasih banyak ya ",
        ";ok" to "Siap, oke! ",
        ";siap" to "Siap, saya laksanakan ",
        ";info" to "Siap, informasinya sudah saya terima ",
        ";brb" to "Sebentar ya, saya kembali lagi ",
        ";otw" to "Saya sudah di jalan, sebentar lagi sampai ",
        ";gas" to "Gaskeun, langsung berangkat! "
    )

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext
                .getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
    }

    private fun prefs(): SharedPreferences {
        check(::prefs.isInitialized) { "AutoTextManager.init(context) must be called first" }
        return prefs
    }

    private fun readEntries(): MutableMap<String, String> {
        val raw = prefs().getString(KEY_ENTRIES, null)
        if (raw == null) {
            // First run: seed the defaults.
            val seeded = DEFAULTS.toMutableMap()
            writeEntries(seeded)
            return seeded
        }
        val out = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[normalize(k)] = obj.optString(k, "")
            }
        } catch (_: Exception) {
            // Corrupt stored JSON: fall back to defaults.
            val seeded = DEFAULTS.toMutableMap()
            writeEntries(seeded)
            return seeded
        }
        return out
    }

    private fun writeEntries(entries: Map<String, String>) {
        val obj = JSONObject()
        for ((k, v) in entries) obj.put(k, v)
        prefs().edit().putString(KEY_ENTRIES, obj.toString()).apply()
    }

    fun all(): Map<String, String> = readEntries()

    fun put(shortcut: String, text: String) {
        val key = normalize(shortcut)
        if (key.isEmpty() || key == ";") return
        val entries = readEntries()
        entries[key] = text
        writeEntries(entries)
    }

    fun remove(shortcut: String) {
        val key = normalize(shortcut)
        val entries = readEntries()
        if (entries.remove(key) != null) writeEntries(entries)
    }

    /** Trim, lowercase, ensure a leading ";". */
    fun normalize(shortcut: String): String {
        var s = shortcut.trim().lowercase()
        if (s.isEmpty()) return s
        if (!s.startsWith(";")) s = ";$s"
        return s
    }

    /**
     * Looks up [word] as-is, then as ";"+word, then with a leading ";"
     * stripped off. Returns null when nothing matches.
     */
    fun lookup(word: String): String? {
        if (word.isEmpty()) return null
        val entries = readEntries()
        val candidates = listOf(
            word,
            if (word.startsWith(";")) word else ";$word",
            word.removePrefix(";")
        )
        for (c in candidates) {
            entries[c]?.let { return it }
            entries[c.lowercase()]?.let { return it }
        }
        return null
    }

    fun resetDefaults() {
        writeEntries(DEFAULTS.toMutableMap())
    }

    fun toJson(): JSONObject {
        val obj = JSONObject()
        for ((k, v) in readEntries()) obj.put(k, v)
        return obj
    }

    fun fromJson(obj: JSONObject) {
        val entries = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val key = normalize(k)
            if (key.isNotEmpty() && key != ";") {
                entries[key] = obj.optString(k, "")
            }
        }
        writeEntries(entries)
    }
}
