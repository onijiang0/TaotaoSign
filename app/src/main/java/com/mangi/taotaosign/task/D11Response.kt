package com.mangi.taotaosign.task

import org.json.JSONObject
import org.json.JSONArray

/** Only successful gateway responses can provide executable task snapshots. */
internal object D11Response {
    fun confirmedModel(response: String): JSONArray? {
        val root = try { JSONObject(response) } catch (_: org.json.JSONException) { return null }
        val ret = root.optJSONArray("ret") ?: return null
        if (ret.length() == 0 || (0 until ret.length()).any {
                val code = ret.optString(it).substringBefore("::")
                code != "SUCCESS"
            }) return null
        return root.optJSONObject("data")?.optJSONArray("model")
    }

}
