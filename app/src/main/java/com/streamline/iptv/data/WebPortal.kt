package com.streamline.iptv.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID

/** Adresa tvog Cloudflare Workera, bez kose crte na kraju. */
const val PORTAL_URL = "https://app.latv.workers.dev"

class PortalReply(val code: String, val blocked: Boolean, val playlists: List<Playlist>)

class WebPortal(private val context: Context) {
    private val prefs = context.getSharedPreferences("portal", Context.MODE_PRIVATE)
    private val client = OkHttpClient()
    val enabled get() = prefs.contains("token")

    fun sync(pair: Boolean, playing: String): PortalReply {
        val token = prefs.getString("token", null) ?: (UUID.randomUUID().toString() + UUID.randomUUID())
            .also { prefs.edit().putString("token", it).apply() }
        val body = JSONObject().put("name", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("tv", context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
            .put("version", context.packageManager.getPackageInfo(context.packageName, 0).versionName)
            .put("pair", pair).put("playing", playing)
        val request = Request.Builder().url("$PORTAL_URL/api/device").header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use {
            check(it.isSuccessful)
            val o = JSONObject(it.body!!.string())
            val a = o.getJSONArray("playlists")
            val lists = List(a.length()) { i ->
                val p = a.getJSONObject(i)
                val user = p.optString("user")
                Playlist(p.getString("id"), p.getString("name"), if (user.isEmpty()) SourceType.URL else SourceType.XTREAM,
                    p.getString("source"), user, p.optString("password"))
            }
            return PortalReply(o.optString("code"), o.optBoolean("blocked"), lists)
        }
    }
}
