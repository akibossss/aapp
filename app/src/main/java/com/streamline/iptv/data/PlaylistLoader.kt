package com.streamline.iptv.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONArray

private val groupRegex = Regex("group-title=\"([^\"]*)\"")
private val attributeRegex = Regex("[\\w-]+=\"[^\"]*\"")

private val logoRegex = Regex("tvg-logo=\"([^\"]*)\"")
private val episodeRegex = Regex("S\\d{1,2}\\s*E\\d{1,3}", RegexOption.IGNORE_CASE)

private fun kindOf(name: String, url: String): Kind {
    val path = url.substringBefore('?').lowercase()
    val video = listOf(".mp4", ".mkv", ".avi").any(path::endsWith)
    return when {
        "/series/" in path || (video && episodeRegex.containsMatchIn(name)) -> Kind.SERIES
        "/movie/" in path || video -> Kind.MOVIE
        else -> Kind.LIVE
    }
}

fun parseM3u(lines: Sequence<String>): List<Channel> {
    val result = mutableListOf<Channel>()
    var name: String? = null
    var group = ""
    var logo = ""
    for (raw in lines) {
        val line = raw.trim()
        when {
            line.startsWith("#EXTINF") -> {
                group = groupRegex.find(line)?.groupValues?.get(1).orEmpty()
                logo = logoRegex.find(line)?.groupValues?.get(1).orEmpty()
                name = line.replace(attributeRegex, "").substringAfter(',').trim()
            }
            line.startsWith("#EXTGRP:") -> group = line.substringAfter(':').trim()
            line.isNotEmpty() && !line.startsWith("#") && name != null -> {
                result += Channel(name.ifEmpty { "Channel ${result.size + 1}" }, line, group.ifEmpty { "Other" }, logo, kindOf(name, line))
                name = null
                group = ""
            }
        }
    }
    return result
}

class PlaylistLoader(private val context: Context) {
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    /** Blocking; call on Dispatchers.IO. */
    fun load(p: Playlist): List<Channel> = when (p.type) {
        SourceType.FILE -> context.contentResolver.openInputStream(Uri.parse(p.source))!!
            .bufferedReader().useLines(::parseM3u)
        SourceType.URL -> fetch(p.source.toHttpUrl()) { body -> body.charStream().buffered().useLines(::parseM3u) }
        SourceType.XTREAM -> xtream(p)
    }

    private fun <T> fetch(url: HttpUrl, read: (ResponseBody) -> T): T =
        client.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            read(it.body!!)
        }

    private fun api(p: Playlist, action: String, extra: Pair<String, String>? = null): String {
        val url = p.source.toHttpUrl().newBuilder().addPathSegment("player_api.php")
            .addQueryParameter("username", p.user)
            .addQueryParameter("password", p.password)
            .addQueryParameter("action", action)
        extra?.let { url.addQueryParameter(it.first, it.second) }
        return fetch(url.build()) { it.string() }
    }

    private fun streamUrl(p: Playlist, type: String, file: String) = p.source.toHttpUrl().newBuilder()
        .addPathSegment(type).addPathSegment(p.user).addPathSegment(p.password).addPathSegment(file).build().toString()

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun section(p: Playlist, kind: Kind, categoryAction: String, listAction: String): List<Channel> {
        val names = JSONArray(api(p, categoryAction)).objects()
            .associate { it.optString("category_id") to it.optString("category_name") }
        return JSONArray(api(p, listAction)).objects().map {
            val id = it.optString(if (kind == Kind.SERIES) "series_id" else "stream_id")
            val url = when (kind) {
                Kind.LIVE -> streamUrl(p, "live", "$id.ts")
                Kind.MOVIE -> streamUrl(p, "movie", "$id.${it.optString("container_extension", "mp4")}")
                Kind.SERIES -> ""
            }
            val logo = it.optString(if (kind == Kind.SERIES) "cover" else "stream_icon")
            Channel(it.optString("name"), url, names[it.optString("category_id")] ?: "Other", logo, kind, id)
        }
    }

    private fun xtream(p: Playlist): List<Channel> =
        section(p, Kind.LIVE, "get_live_categories", "get_live_streams") +
            // A provider without movies or series must not break live TV.
            runCatching { section(p, Kind.MOVIE, "get_vod_categories", "get_vod_streams") }.getOrDefault(emptyList()) +
            runCatching { section(p, Kind.SERIES, "get_series_categories", "get_series") }.getOrDefault(emptyList())

    fun episodes(p: Playlist, series: Channel): List<Channel> {
        val seasons = JSONObject(api(p, "get_series_info", "series_id" to series.id)).getJSONObject("episodes")
        return seasons.keys().asSequence().sortedBy { it.toIntOrNull() ?: 0 }.flatMap { season ->
            seasons.getJSONArray(season).objects().map {
                val file = "${it.optString("id")}.${it.optString("container_extension", "mp4")}"
                Channel(it.optString("title"), streamUrl(p, "series", file), "Season $season", series.logo, Kind.SERIES)
            }
        }.toList()
    }

    /** Programme list as (start in Unix seconds, title); Xtream only. */
    fun schedule(p: Playlist, channel: Channel): List<Pair<Long, String>> {
        val url = p.source.toHttpUrl().newBuilder().addPathSegment("player_api.php")
            .addQueryParameter("username", p.user).addQueryParameter("password", p.password)
            .addQueryParameter("action", "get_short_epg").addQueryParameter("stream_id", channel.id)
            .addQueryParameter("limit", "30").build()
        return JSONObject(fetch(url) { it.string() }).getJSONArray("epg_listings").objects().map {
            it.optLong("start_timestamp") to String(Base64.decode(it.optString("title"), Base64.DEFAULT))
        }
    }

    /** Current and next programme; Xtream only. */
    fun epg(p: Playlist, channel: Channel): String {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault())
        val json = JSONObject(api(p, "get_short_epg", "stream_id" to channel.id))
        return json.getJSONArray("epg_listings").objects().take(2).joinToString("\n") {
            val title = String(Base64.decode(it.optString("title"), Base64.DEFAULT))
            "${time.format(Date(it.optLong("start_timestamp") * 1000))}  $title"
        }
    }
}
