package com.tinyasr.studio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ContextProfile(
    val name: String,
    val title: String,
    val desc: String,
    val caption: String,
    val score: Float,
)

data class DictionaryRule(
    val from: String,
    val to: String,
)

/**
 * Persists all user settings, context biasing profiles, saved history,
 * and auto-saved draft cleanly in SharedPreferences.
 */
class StudioPrefs(context: Context) {
    private val sp = context.getSharedPreferences("tinyasr_studio_v2_prefs", Context.MODE_PRIVATE)

    var isDark: Boolean
        get() = sp.getBoolean("isDark", true)
        set(v) = sp.edit().putBoolean("isDark", v).apply()

    var themePreset: String
        get() = sp.getString("themePreset", "emerald") ?: "emerald"
        set(v) = sp.edit().putString("themePreset", v).apply()

    var langMode: String
        get() = sp.getString("langMode", "auto") ?: "auto"
        set(v) = sp.edit().putString("langMode", v).apply()

    var autoHiScript: String
        get() = sp.getString("autoHiScript", "hi") ?: "hi"
        set(v) = sp.edit().putString("autoHiScript", v).apply()

    var beam: Int
        get() = sp.getInt("beam", 1) // Default B1 Fast for mobile speed!
        set(v) = sp.edit().putInt("beam", v).apply()

    var threads: Int
        get() {
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val smartDefault = (cores / 2).coerceIn(2, 4).coerceAtMost(cores)
            return sp.getInt("threads", smartDefault).coerceIn(1, cores.coerceIn(2, 32))
        }
        set(v) = sp.edit().putInt("threads", v.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceIn(2, 32))).apply()

    var lowCpu: Boolean
        get() = sp.getBoolean("lowCpu", true) // Smooth & cool live recording by default!
        set(v) = sp.edit().putBoolean("lowCpu", v).apply()

    var tinypar: Boolean
        get() = sp.getBoolean("tinypar", true)
        set(v) = sp.edit().putBoolean("tinypar", v).apply()

    var srtChars: Int
        get() = sp.getInt("srtChars", 42)
        set(v) = sp.edit().putInt("srtChars", v).apply()

    var srtDur: Float
        get() = sp.getFloat("srtDur", 5f)
        set(v) = sp.edit().putFloat("srtDur", v).apply()

    var fontSize: Float
        get() = sp.getFloat("fontSize", 16f)
        set(v) = sp.edit().putFloat("fontSize", v).apply()

    var glassAlpha: Float
        get() = sp.getFloat("glassAlpha", 0.12f)
        set(v) = sp.edit().putFloat("glassAlpha", v).apply()

    var animateWaves: Boolean
        get() = sp.getBoolean("animateWaves", false) // Static silk waves = ~0% idle GPU & battery!
        set(v) = sp.edit().putBoolean("animateWaves", v).apply()

    var autoDraft: Boolean
        get() = sp.getBoolean("autoDraft", true)
        set(v) = sp.edit().putBoolean("autoDraft", v).apply()

    var silencePause: Boolean
        get() = sp.getBoolean("silencePause", false)
        set(v) = sp.edit().putBoolean("silencePause", v).apply()

    var copyFormat: String
        get() = sp.getString("copyFormat", "plain") ?: "plain"
        set(v) = sp.edit().putString("copyFormat", v).apply()

    var ctxTitle: String
        get() = sp.getString("ctxTitle", "") ?: ""
        set(v) = sp.edit().putString("ctxTitle", v).apply()

    var ctxDesc: String
        get() = sp.getString("ctxDesc", "") ?: ""
        set(v) = sp.edit().putString("ctxDesc", v).apply()

    var ctxCaption: String
        get() = sp.getString("ctxCaption", "") ?: ""
        set(v) = sp.edit().putString("ctxCaption", v).apply()

    var ctxScore: Float
        get() = sp.getFloat("ctxScore", 1.5f)
        set(v) = sp.edit().putFloat("ctxScore", v).apply()

    var draftText: String
        get() = sp.getString("draftText", "") ?: ""
        set(v) = sp.edit().putString("draftText", v).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepScreenOn", true)
        set(v) = sp.edit().putBoolean("keepScreenOn", v).apply()

    var autoScroll: Boolean
        get() = sp.getBoolean("autoScroll", true)
        set(v) = sp.edit().putBoolean("autoScroll", v).apply()

    var autoCleanCache: Boolean
        get() = sp.getBoolean("autoCleanCache", true)
        set(v) = sp.edit().putBoolean("autoCleanCache", v).apply()

    var autoCheckUpdates: Boolean
        get() = sp.getBoolean("autoCheckUpdates", true)
        set(v) = sp.edit().putBoolean("autoCheckUpdates", v).apply()

    var autoStopMinutes: Int
        get() = sp.getInt("autoStopMinutes", 0) // 0=Off, 5/15/30/60
        set(v) = sp.edit().putInt("autoStopMinutes", v).apply()

    var customFillers: String
        get() = sp.getString("customFillers", "") ?: ""
        set(v) = sp.edit().putString("customFillers", v).apply()

    // 🧠 SMART Features individual ON/OFF toggles (all safe defaults!)
    var smAutoDetect: Boolean
        get() = sp.getBoolean("smAutoDetect", false)
        set(v) = sp.edit().putBoolean("smAutoDetect", v).apply()

    var smVoiceCmd: Boolean
        get() = sp.getBoolean("smVoiceCmd", false)
        set(v) = sp.edit().putBoolean("smVoiceCmd", v).apply()

    var smAutoSummary: Boolean
        get() = sp.getBoolean("smAutoSummary", true)
        set(v) = sp.edit().putBoolean("smAutoSummary", v).apply()

    var smAutoName: Boolean
        get() = sp.getBoolean("smAutoName", false)
        set(v) = sp.edit().putBoolean("smAutoName", v).apply()

    var smNumFormat: Boolean
        get() = sp.getBoolean("smNumFormat", false)
        set(v) = sp.edit().putBoolean("smNumFormat", v).apply()

    var smBilingualSrt: Boolean
        get() = sp.getBoolean("smBilingualSrt", false)
        set(v) = sp.edit().putBoolean("smBilingualSrt", v).apply()

    var smAppLock: Boolean
        get() = sp.getBoolean("smAppLock", false)
        set(v) = sp.edit().putBoolean("smAppLock", v).apply()

    var smWifiSync: Boolean
        get() = sp.getBoolean("smWifiSync", false)
        set(v) = sp.edit().putBoolean("smWifiSync", v).apply()

    var smPcUrl: String
        get() = sp.getString("smPcUrl", "") ?: ""
        set(v) = sp.edit().putString("smPcUrl", v).apply()

    var smBannedWords: String
        get() = sp.getString("smBannedWords", "") ?: ""
        set(v) = sp.edit().putString("smBannedWords", v).apply()

    var showTelemetry: Boolean
        get() = sp.getBoolean("showTelemetry", true)
        set(v) = sp.edit().putBoolean("showTelemetry", v).apply()

    // #11–#20 individual SMART feature toggles (all default ON to match existing buttons)
    var smChapters: Boolean
        get() = sp.getBoolean("smChapters", true)
        set(v) = sp.edit().putBoolean("smChapters", v).apply()

    var smDialogue: Boolean
        get() = sp.getBoolean("smDialogue", true)
        set(v) = sp.edit().putBoolean("smDialogue", v).apply()

    var smHashtags: Boolean
        get() = sp.getBoolean("smHashtags", true)
        set(v) = sp.edit().putBoolean("smHashtags", v).apply()

    var smTts: Boolean
        get() = sp.getBoolean("smTts", true)
        set(v) = sp.edit().putBoolean("smTts", v).apply()

    var smPii: Boolean
        get() = sp.getBoolean("smPii", true)
        set(v) = sp.edit().putBoolean("smPii", v).apply()

    var smProfanity: Boolean
        get() = sp.getBoolean("smProfanity", true)
        set(v) = sp.edit().putBoolean("smProfanity", v).apply()

    var smHeatmap: Boolean
        get() = sp.getBoolean("smHeatmap", true)
        set(v) = sp.edit().putBoolean("smHeatmap", v).apply()

    var smBackup: Boolean
        get() = sp.getBoolean("smBackup", true)
        set(v) = sp.edit().putBoolean("smBackup", v).apply()

    var smQuoteCard: Boolean
        get() = sp.getBoolean("smQuoteCard", true)
        set(v) = sp.edit().putBoolean("smQuoteCard", v).apply()

    var smGlobalSearch: Boolean
        get() = sp.getBoolean("smGlobalSearch", true)
        set(v) = sp.edit().putBoolean("smGlobalSearch", v).apply()

    fun getSmartExtraMap(): Map<String, Boolean> = mapOf(
        "chapters" to smChapters,
        "dialogue" to smDialogue,
        "hashtags" to smHashtags,
        "tts" to smTts,
        "pii" to smPii,
        "profanity" to smProfanity,
        "heatmap" to smHeatmap,
        "backup" to smBackup,
        "quoteCard" to smQuoteCard,
        "globalSearch" to smGlobalSearch,
    )

    fun setSmartExtraFlag(key: String, v: Boolean) {
        when (key) {
            "chapters" -> smChapters = v
            "dialogue" -> smDialogue = v
            "hashtags" -> smHashtags = v
            "tts" -> smTts = v
            "pii" -> smPii = v
            "profanity" -> smProfanity = v
            "heatmap" -> smHeatmap = v
            "backup" -> smBackup = v
            "quoteCard" -> smQuoteCard = v
            "globalSearch" -> smGlobalSearch = v
        }
    }

    var lastUpdateCheckMs: Long
        get() = sp.getLong("lastUpdateCheckMs", 0L)
        set(v) = sp.edit().putLong("lastUpdateCheckMs", v).apply()

    fun saveDictionary(list: List<DictionaryRule>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("from", it.from).put("to", it.to)) }
        sp.edit().putString("dictionaryRules", arr.toString()).apply()
    }

    fun loadDictionary(): MutableList<DictionaryRule> {
        val out = mutableListOf<DictionaryRule>()
        val raw = sp.getString("dictionaryRules", null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val f = o.optString("from")
                if (f.isNotBlank()) out.add(DictionaryRule(f, o.optString("to")))
            }
        } catch (_: Exception) {}
        return out
    }

    fun saveHistory(items: List<String>) {
        val arr = JSONArray()
        items.take(40).forEach { arr.put(it) }
        sp.edit().putString("history", arr.toString()).apply()
    }

    fun loadHistory(): MutableList<String> {
        val out = mutableListOf<String>()
        val raw = sp.getString("history", null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (_: Exception) {}
        return out
    }

    fun saveProfiles(list: List<ContextProfile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("title", it.title)
                    .put("desc", it.desc)
                    .put("caption", it.caption)
                    .put("score", it.score.toDouble())
            )
        }
        sp.edit().putString("ctxProfiles", arr.toString()).apply()
    }

    fun loadProfiles(): MutableList<ContextProfile> {
        val out = mutableListOf<ContextProfile>()
        val raw = sp.getString("ctxProfiles", null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    ContextProfile(
                        name = o.optString("name"),
                        title = o.optString("title"),
                        desc = o.optString("desc"),
                        caption = o.optString("caption"),
                        score = o.optDouble("score", 1.5).toFloat(),
                    )
                )
            }
        } catch (_: Exception) {}
        return out
    }

    fun resetDefaults() {
        sp.edit()
            .remove("themePreset").remove("langMode").remove("autoHiScript")
            .remove("beam").remove("threads").remove("lowCpu").remove("tinypar")
            .remove("srtChars").remove("srtDur").remove("fontSize").remove("glassAlpha")
            .remove("animateWaves").remove("autoDraft").remove("silencePause").remove("copyFormat")
            .remove("keepScreenOn").remove("autoScroll").remove("autoCleanCache").remove("autoCheckUpdates")
            .remove("autoStopMinutes").remove("customFillers")
            .remove("smAutoDetect").remove("smVoiceCmd").remove("smAutoSummary")
            .remove("smAutoName").remove("smNumFormat").remove("smBilingualSrt")
            .remove("smAppLock").remove("smWifiSync").remove("showTelemetry")
            .remove("smChapters").remove("smDialogue").remove("smHashtags").remove("smTts")
            .remove("smPii").remove("smProfanity").remove("smHeatmap").remove("smBackup")
            .remove("smQuoteCard").remove("smGlobalSearch")
            .apply()
    }
}
