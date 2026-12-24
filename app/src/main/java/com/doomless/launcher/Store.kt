package com.doomless.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Draft(val style: String, val brief: String, val clips: List<String>)

/** Everything typed or saved stays on the phone. */
class Store(c: Context) {
    private val p = c.getSharedPreferences("doomless", Context.MODE_PRIVATE)

    fun text(key: String) = p.getString("text_$key", "") ?: ""
    fun setText(key: String, value: String) = p.edit().putString("text_$key", value).apply()

    var savedAds: Set<String>
        get() = p.getStringSet("saved_ads", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("saved_ads", v).apply()

    var drafts: List<Draft>
        get() {
            val a = JSONArray(p.getString("drafts", "[]"))
            return List(a.length()) { i ->
                val o = a.getJSONObject(i)
                val clips = o.getJSONArray("clips")
                Draft(o.getString("style"), o.getString("brief"), List(clips.length()) { clips.getString(it) })
            }
        }
        set(v) {
            val a = JSONArray()
            v.forEach {
                a.put(JSONObject().put("style", it.style).put("brief", it.brief).put("clips", JSONArray(it.clips)))
            }
            p.edit().putString("drafts", a.toString()).apply()
        }
}
