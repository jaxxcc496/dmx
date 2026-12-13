package com.jaxxcc496.dmx

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small local JSON store; user presets, patches and scenes survive app restarts. */
class DmxPresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("dmx_studio_data", Context.MODE_PRIVATE)

    fun saveLooks(items: List<SavedLook>) = prefs.edit().putString("looks", JSONArray().apply {
        items.forEach { look ->
            put(JSONObject().apply {
                put("id", look.id); put("name", look.name)
                put("r", look.red); put("g", look.green); put("b", look.blue)
                put("a", look.amber); put("w", look.white); put("u", look.uv)
                put("opal", look.opal); put("intensity", look.intensity)
                put("softness", look.softness); put("shimmer", look.shimmer)
            })
        }
    }.toString()).apply()

    fun loadLooks(): List<SavedLook> = runCatching {
        val array = JSONArray(prefs.getString("looks", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            SavedLook(o.optString("id"), o.optString("name"), o.optInt("r"), o.optInt("g"), o.optInt("b"),
                o.optInt("a"), o.optInt("w"), o.optInt("u"), o.optBoolean("opal"),
                o.optDouble("intensity", .72).toFloat(), o.optDouble("softness", .68).toFloat(),
                o.optDouble("shimmer", .12).toFloat())
        }
    }.getOrDefault(emptyList())

    fun saveFixtures(items: List<FixturePatch>) = prefs.edit().putString("fixtures", JSONArray().apply {
        items.forEach { f -> put(JSONObject().apply {
            put("id", f.id); put("name", f.name); put("start", f.startChannel); put("mode", f.mode.name)
        }) }
    }.toString()).apply()

    fun loadFixtures(): List<FixturePatch> = runCatching {
        val a = JSONArray(prefs.getString("fixtures", "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            FixturePatch(o.optString("id"), o.optString("name"), o.optInt("start", 1),
                FixtureMode.valueOf(o.optString("mode", "RGB")))
        } }
    }.getOrDefault(emptyList())

    fun saveScenes(items: List<DmxScene>) = prefs.edit().putString("scenes", JSONArray().apply {
        items.forEach { s -> put(JSONObject().apply {
            put("id", s.id); put("name", s.name); put("values", JSONArray(s.values))
        }) }
    }.toString()).apply()

    fun loadScenes(): List<DmxScene> = runCatching {
        val a = JSONArray(prefs.getString("scenes", "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            val values = o.getJSONArray("values")
            DmxScene(o.optString("id"), o.optString("name"), (0 until values.length()).map { values.optInt(it) })
        } }
    }.getOrDefault(emptyList())
}
