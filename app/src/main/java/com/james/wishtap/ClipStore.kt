package com.james.wishtap

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * ClipStore — clipboard history (max 30 clips, pinned clips survive
 * trimming and [clearUnpinned]).
 *
 * Stored locally in SharedPreferences "wishtap_clips" as a JSON array
 * of objects { "t": text, "p": pinned }.
 */
object ClipStore {

    private const val FILE = "wishtap_clips"
    private const val KEY_CLIPS = "clips"
    private const val MAX_CLIPS = 30

    data class Clip(val text: String, val pinned: Boolean)

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext
                .getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
    }

    private fun prefs(): SharedPreferences {
        check(::prefs.isInitialized) { "ClipStore.init(context) must be called first" }
        return prefs
    }

    private fun readClips(): MutableList<Clip> {
        val raw = prefs().getString(KEY_CLIPS, null) ?: return mutableListOf()
        val out = mutableListOf<Clip>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("t", "")
                if (text.isEmpty()) continue
                out.add(Clip(text, obj.optBoolean("p", false)))
            }
        } catch (_: Exception) {
            // Corrupt stored array: treat as empty.
        }
        return out
    }

    private fun writeClips(clips: List<Clip>) {
        val arr = JSONArray()
        for (clip in clips) {
            val obj = JSONObject()
            obj.put("t", clip.text)
            obj.put("p", clip.pinned)
            arr.put(obj)
        }
        prefs().edit().putString(KEY_CLIPS, arr.toString()).apply()
    }

    fun all(): List<Clip> = readClips()

    /**
     * Adds a clip to the front. Blank text is ignored; an existing clip
     * with the same text is moved to the front (keeping its pinned flag).
     * The list is capped at 30 — pinned clips are never evicted by
     * trimming; unpinned clips at the end are dropped first.
     */
    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val clips = readClips()
        val existing = clips.firstOrNull { it.text == t }
        clips.removeAll { it.text == t }
        clips.add(0, Clip(t, existing?.pinned ?: false))
        while (clips.size > MAX_CLIPS) {
            val dropIndex = clips.indexOfLast { !it.pinned }
            if (dropIndex < 0) break // everything is pinned; keep the overrun
            clips.removeAt(dropIndex)
        }
        writeClips(clips)
    }

    fun removeAt(index: Int) {
        val clips = readClips()
        if (index !in clips.indices) return
        clips.removeAt(index)
        writeClips(clips)
    }

    fun togglePin(index: Int) {
        val clips = readClips()
        if (index !in clips.indices) return
        val clip = clips[index]
        clips[index] = clip.copy(pinned = !clip.pinned)
        writeClips(clips)
    }

    fun clearUnpinned() {
        writeClips(readClips().filter { it.pinned })
    }
}
