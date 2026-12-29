package com.doomless.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Everything typed or saved stays on the phone. */
class Store(c: Context) {
    private val p = c.getSharedPreferences("doomless", Context.MODE_PRIVATE)

    fun text(key: String) = p.getString("text_$key", "") ?: ""
    fun setText(key: String, value: String) = p.edit().putString("text_$key", value).apply()

    /** Growth HQ: the address and the signed-in session. The password itself is never kept. */
    var hqUrl: String
        get() = p.getString("hq_url", null) ?: "https://goodlife-growth-production.up.railway.app"
        set(v) = p.edit().putString("hq_url", v).apply()
    var hqSession: String?
        get() = p.getString("hq_session", null)
        set(v) = p.edit().putString("hq_session", v).apply()
    var inbox: String
        get() = p.getString("inbox", null) ?: "[]"
        set(v) = p.edit().putString("inbox", v).apply()

    var updateUrl: String
        get() = p.getString("update_url", null) ?: Catalog.UPDATES
        set(v) = p.edit().putString("update_url", v).commit().let { }
    var relock: Boolean
        get() = p.getBoolean("relock", false)
        set(v) = p.edit().putBoolean("relock", v).commit().let { } // the app is about to be replaced, so write it now
    var updateProblem: String?
        get() = p.getString("update_problem", null)
        set(v) = p.edit().putString("update_problem", v).apply()
    var updateTold: Long
        get() = p.getLong("update_told", 0)
        set(v) = p.edit().putLong("update_told", v).apply()

    var signInUntil: Long
        get() = p.getLong("sign_in_until", 0)
        set(v) = p.edit().putLong("sign_in_until", v).apply()
    var signInSites: Set<String>
        get() = p.getStringSet("sign_in_sites", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("sign_in_sites", v).apply()
    var briefedOn: String
        get() = p.getString("briefed_on", null) ?: ""
        set(v) = p.edit().putString("briefed_on", v).apply()

    var savedAds: Set<String>
        get() = p.getStringSet("saved_ads", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("saved_ads", v).apply()

    /** Prasanna's Control Center, the same way. */
    var ccUrl: String
        get() = p.getString("cc_url", null) ?: "https://prasanna-control-center-production.up.railway.app"
        set(v) = p.edit().putString("cc_url", v).apply()
    var ccSession: String?
        get() = p.getString("cc_session", null)
        set(v) = p.edit().putString("cc_session", v).apply()
    var numbersCache: String?
        get() = p.getString("numbers", null)
        set(v) = p.edit().putString("numbers", v).apply()
    /** Habits, key results and reviews. */
    var focus: String
        get() = p.getString("focus", null) ?: "{}"
        set(v) = p.edit().putString("focus", v).apply()
    /** Packages of the extra apps on the Business tab, in the order they were added. */
    var pinned: List<String>
        get() = p.getString("pinned", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        set(v) = p.edit().putString("pinned", v.joinToString("\n")).apply()
}
