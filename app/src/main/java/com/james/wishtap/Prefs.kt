package com.james.wishtap

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Prefs — single access point for Wishtap settings.
 *
 * All settings are stored locally in SharedPreferences "wishtap_settings".
 * No server, no account. AutoText entries live separately in
 * AutoTextManager ("wishtap_autotext"), but exportJson/importJson
 * read/write them through AutoTextManager.
 */
object Prefs {

    private const val FILE = "wishtap_settings"

    private const val KEY_THEME = "theme"
    private const val KEY_DYN_ENABLED = "dyn_enabled"
    private const val KEY_DYN_ACCENT = "dyn_accent"
    private const val KEY_DYN_MODE = "dyn_mode"
    private const val KEY_CORNER = "corner"
    private const val KEY_NUM_MODE = "num_mode"
    private const val KEY_LANG = "lang"
    private const val KEY_SOUND = "sound"
    private const val KEY_VIBRATE = "vibrate"
    private const val KEY_PREDICT = "predict"
    private const val KEY_AUTOTEXT_ENABLED = "autotext_enabled"
    private const val KEY_BOTTOM_PAD = "bottom_pad"
    private const val KEY_FAV = "fav_emojis"
    private const val KEY_RECENT = "recent_emojis"

    // Legacy keys (written by older SettingsActivity versions).
    private const val KEY_LEGACY_NUMBER_ROW = "number_row"
    private const val KEY_LEGACY_SWIPE_NUM = "swipe_num"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext
                .getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
    }

    private fun prefs(): SharedPreferences {
        check(::prefs.isInitialized) { "Prefs.init(context) must be called first" }
        return prefs
    }

    private fun getString(key: String, default: String): String =
        prefs().getString(key, default) ?: default

    private fun putString(key: String, value: String) {
        prefs().edit().putString(key, value).apply()
    }

    private fun getBoolean(key: String, default: Boolean): Boolean =
        prefs().getBoolean(key, default)

    private fun putBoolean(key: String, value: Boolean) {
        prefs().edit().putBoolean(key, value).apply()
    }

    var themeId: String
        get() = getString(KEY_THEME, "mochi")
        set(value) = putString(KEY_THEME, value)

    var dynEnabled: Boolean
        get() = getBoolean(KEY_DYN_ENABLED, false)
        set(value) = putBoolean(KEY_DYN_ENABLED, value)

    var dynAccent: String
        get() = getString(KEY_DYN_ACCENT, "#2f80ed")
        set(value) = putString(KEY_DYN_ACCENT, value)

    var dynMode: String
        get() = getString(KEY_DYN_MODE, "auto")
        set(value) = putString(KEY_DYN_MODE, value)

    var corner: String
        get() = getString(KEY_CORNER, "rounded")
        set(value) = putString(KEY_CORNER, value)

    /**
     * "none" | "numrow" | "swipenum". The two number modes are mutually
     * exclusive: only one can ever be active. Legacy boolean keys
     * "number_row" / "swipe_num" are honoured on read when "num_mode"
     * has never been written.
     */
    var numMode: String
        get() {
            val p = prefs()
            if (p.contains(KEY_NUM_MODE)) {
                return p.getString(KEY_NUM_MODE, "none") ?: "none"
            }
            // Legacy fallback.
            if (p.getBoolean(KEY_LEGACY_NUMBER_ROW, false)) return "numrow"
            if (p.getBoolean(KEY_LEGACY_SWIPE_NUM, false)) return "swipenum"
            return "none"
        }
        set(value) {
            val clean = when (value) {
                "numrow", "swipenum", "none" -> value
                else -> "none"
            }
            prefs().edit()
                .putString(KEY_NUM_MODE, clean)
                // Keep the legacy booleans in sync so older readers agree.
                .putBoolean(KEY_LEGACY_NUMBER_ROW, clean == "numrow")
                .putBoolean(KEY_LEGACY_SWIPE_NUM, clean == "swipenum")
                .apply()
        }

    var lang: String
        get() = getString(KEY_LANG, "id")
        set(value) = putString(KEY_LANG, value)

    var sound: Boolean
        get() = getBoolean(KEY_SOUND, true)
        set(value) = putBoolean(KEY_SOUND, value)

    var vibrate: Boolean
        get() = getBoolean(KEY_VIBRATE, false)
        set(value) = putBoolean(KEY_VIBRATE, value)

    var predict: Boolean
        get() = getBoolean(KEY_PREDICT, true)
        set(value) = putBoolean(KEY_PREDICT, value)

    var autotextEnabled: Boolean
        get() = getBoolean(KEY_AUTOTEXT_ENABLED, true)
        set(value) = putBoolean(KEY_AUTOTEXT_ENABLED, value)

    var bottomPad: String
        get() = getString(KEY_BOTTOM_PAD, "m")
        set(value) = putString(KEY_BOTTOM_PAD, value)

    // ---- Favourite / recent emoji (JSON arrays) ----

    private fun readStringList(key: String): MutableList<String> {
        val raw = prefs().getString(key, null) ?: return mutableListOf()
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "")
                if (s.isNotEmpty()) out.add(s)
            }
        } catch (_: Exception) {
            // Corrupt stored array: treat as empty.
        }
        return out
    }

    private fun writeStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        for (item in list) arr.put(item)
        prefs().edit().putString(key, arr.toString()).apply()
    }

    fun favEmojis(): MutableList<String> = readStringList(KEY_FAV)

    fun saveFav(list: List<String>) = writeStringList(KEY_FAV, list)

    fun recentEmojis(): MutableList<String> = readStringList(KEY_RECENT)

    fun saveRecent(list: List<String>) = writeStringList(KEY_RECENT, list)

    /** Newest first, deduplicated, capped at 24 entries. */
    fun addRecent(emoji: String) {
        val e = emoji.trim()
        if (e.isEmpty()) return
        val list = recentEmojis()
        list.remove(e)
        list.add(0, e)
        while (list.size > 24) list.removeAt(list.lastIndex)
        saveRecent(list)
    }

    // ---- Export / import ----

    fun exportJson(): String {
        val obj = JSONObject()
        obj.put("autotext", AutoTextManager.toJson())
        obj.put("theme", themeId)
        obj.put("dynEnabled", dynEnabled)
        obj.put("dynAccent", dynAccent)
        obj.put("dynMode", dynMode)
        obj.put("corner", corner)
        obj.put("numMode", numMode)
        obj.put("lang", lang)
        obj.put("sound", sound)
        obj.put("vibrate", vibrate)
        obj.put("predict", predict)
        obj.put("bottomPad", bottomPad)
        val fav = JSONArray()
        for (e in favEmojis()) fav.put(e)
        obj.put("fav", fav)
        val recent = JSONArray()
        for (e in recentEmojis()) recent.put(e)
        obj.put("recent", recent)
        return obj.toString()
    }

    /**
     * Applies the keys produced by [exportJson]. Missing keys are left
     * untouched. Returns false on malformed JSON.
     */
    fun importJson(json: String): Boolean {
        val obj: JSONObject
        try {
            obj = JSONObject(json)
        } catch (_: Exception) {
            return false
        }
        try {
            if (obj.has("autotext")) {
                val at = obj.optJSONObject("autotext")
                if (at != null) AutoTextManager.fromJson(at)
            }
            if (obj.has("theme")) themeId = obj.optString("theme", themeId)
            if (obj.has("dynEnabled")) dynEnabled = obj.optBoolean("dynEnabled", dynEnabled)
            if (obj.has("dynAccent")) dynAccent = obj.optString("dynAccent", dynAccent)
            if (obj.has("dynMode")) dynMode = obj.optString("dynMode", dynMode)
            if (obj.has("corner")) corner = obj.optString("corner", corner)
            if (obj.has("numMode")) {
                // Enforce exclusivity: only one of numrow / swipenum ever active.
                numMode = when (obj.optString("numMode", "none")) {
                    "numrow" -> "numrow"
                    "swipenum" -> "swipenum"
                    else -> "none"
                }
            } else if (obj.has("number_row") || obj.has("swipe_num")) {
                // Legacy booleans in an export: prefer numrow if both are set.
                numMode = when {
                    obj.optBoolean("number_row", false) -> "numrow"
                    obj.optBoolean("swipe_num", false) -> "swipenum"
                    else -> "none"
                }
            }
            if (obj.has("lang")) lang = obj.optString("lang", lang)
            if (obj.has("sound")) sound = obj.optBoolean("sound", sound)
            if (obj.has("vibrate")) vibrate = obj.optBoolean("vibrate", vibrate)
            if (obj.has("predict")) predict = obj.optBoolean("predict", predict)
            if (obj.has("bottomPad")) bottomPad = obj.optString("bottomPad", bottomPad)
            if (obj.has("fav")) {
                val arr = obj.optJSONArray("fav")
                if (arr != null) {
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "")
                        if (s.isNotEmpty()) list.add(s)
                    }
                    saveFav(list)
                }
            }
            if (obj.has("recent")) {
                val arr = obj.optJSONArray("recent")
                if (arr != null) {
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "")
                        if (s.isNotEmpty()) list.add(s)
                    }
                    saveRecent(list.take(24))
                }
            }
        } catch (_: Exception) {
            return false
        }
        return true
    }
}
