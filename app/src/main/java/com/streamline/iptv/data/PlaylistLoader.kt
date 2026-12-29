package com.streamline.iptv.data

import android.util.Xml
import java.io.BufferedInputStream
import java.util.zip.GZIPInputStream
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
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

private val tvgRegex = Regex("tvg-id=\"([^\"]*)\"")
private val guideRegex = Regex("(?:url-tvg|x-tvg-url)=\"([^\",]*)")

/** An Xtream M3U link (get.php) is read through the Xtream API, which also provides the guide. */
fun asXtream(p: Playlist): Playlist? {
    if (p.type == SourceType.XTREAM) return p
    if (p.type != SourceType.URL) return null
    val url = p.source.toHttpUrlOrNull() ?: return null
    if (url.pathSegments.last() != "get.php") return null
    val user = url.queryParameter("username") ?: return null
    val password = url.queryParameter("password") ?: return null
    val server = url.newBuilder().query(null).removePathSegment(url.pathSize - 1).build().toString()
    return Playlist(p.id, p.name, SourceType.XTREAM, server, user, password)
}

fun parseM3u(lines: Sequence<String>, onGuide: (String) -> Unit = {}): List<Channel> {
    var tvg = ""
    val result = mutableListOf<Channel>()
    var name: String? = null
    var group = ""
    var logo = ""
    for (raw in lines) {
        val line = raw.trim()
        when {
            line.startsWith("#EXTM3U") -> guideRegex.find(line)?.let { onGuide(it.groupValues[1]) }
            line.startsWith("#EXTINF") -> {
                tvg = tvgRegex.find(line)?.groupValues?.get(1).orEmpty()
                group = groupRegex.find(line)?.groupValues?.get(1).orEmpty()
                logo = logoRegex.find(line)?.groupValues?.get(1).orEmpty()
                name = line.replace(attributeRegex, "").substringAfter(',').trim()
            }
            line.startsWith("#EXTGRP:") -> group = line.substringAfter(':').trim()
            line.isNotEmpty() && !line.startsWith("#") && name != null -> {
                result += Channel(name.ifEmpty { "Channel ${result.size + 1}" }, line, group.ifEmpty { "Other" }, logo, kindOf(name, line), tvg)
                name = null
                group = ""
            }
        }
    }
    return result
}

class PlaylistLoader(private val context: Context) {
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    private var guideUrl = ""
    private var guide: Map<String, List<Pair<Long, String>>>? = null

    /** Blocking; call on Dispatchers.IO. */
    fun load(p: Playlist): List<Channel> {
        guideUrl = ""
        guide = null
        val read = { lines: Sequence<String> -> parseM3u(lines) { guideUrl = it } }
        if (p.type == SourceType.FILE) {
            return context.contentResolver.openInputStream(Uri.parse(p.source))!!.bufferedReader().useLines(read)
        }
        val login = asXtream(p)
        if (login != null) {
            val result = runCatching { xtream(login) }
            // A get.php link still works as a plain list if the API is blocked.
            if (p.type == SourceType.XTREAM || result.isSuccess) return result.getOrThrow()
        }
        return fetch(p.source.toHttpUrl()) { body -> body.charStream().buffered().useLines(read) }
    }

    /** Programmes that haven’t ended, from the XMLTV file named in the M3U header. */
    @Synchronized
    fun xmltv(channel: Channel): List<Pair<Long, String>> {
        if (guideUrl.isEmpty() || channel.id.isEmpty()) return emptyList()
        val all = guide ?: fetch(guideUrl.toHttpUrl()) { body ->
            val input = BufferedInputStream(body.byteStream())
            input.mark(2)
            val zipped = input.read() == 0x1f && input.read() == 0x8b
            input.reset()
            val xml = Xml.newPullParser()
            xml.setInput(if (zipped) GZIPInputStream(input) else input, null)
            val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
            val now = System.currentTimeMillis()
            val result = HashMap<String, MutableList<Pair<Long, String>>>()
            var id = ""
            var start = 0L
            var wanted = false
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                if (xml.name == "programme") {
                    id = xml.getAttributeValue(null, "channel").orEmpty()
                    start = runCatching { format.parse(xml.getAttributeValue(null, "start"))!!.time }.getOrDefault(0L)
                    val stop = runCatching { format.parse(xml.getAttributeValue(null, "stop"))!!.time }.getOrDefault(0L)
                    wanted = stop > now
                } else if (xml.name == "title" && wanted) {
                    result.getOrPut(id) { mutableListOf() }.add(start / 1000 to xml.nextText())
                    wanted = false
                }
            }
            result
        }.also { guide = it }
        return all[channel.id].orEmpty().sortedBy { it.first }.take(30)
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

    fun episodes(playlist: Playlist, series: Channel): List<Channel> {
        val p = asXtream(playlist) ?: playlist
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
