package com.streamline.iptv.ui.playlists

import com.streamline.iptv.ui.t
import android.app.Application
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.streamline.iptv.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.streamline.iptv.ui.serbian
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaylistViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PlaylistStore(app)
    private val loader = PlaylistLoader(app)
    private var job: Job? = null

    var playlists by mutableStateOf(store.load()); private set
    var selected by mutableStateOf<Playlist?>(null); private set
    var channels by mutableStateOf(emptyList<Channel>()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    val groups = mutableStateMapOf<Kind?, String>()
    val listStates = (Kind.entries + null).associateWith { LazyListState() }
    var series by mutableStateOf<Channel?>(null); private set
    var episodes by mutableStateOf<List<Channel>?>(null); private set
    private var queue = emptyList<Channel>()
    var playing by mutableStateOf<Channel?>(null); private set

    private val prefs = app.getSharedPreferences("settings", 0)
    var dataSaver by mutableStateOf(prefs.getBoolean("saver", false)); private set
    fun updateDataSaver(on: Boolean) {
        dataSaver = on
        prefs.edit().putBoolean("saver", on).apply()
    }

    var buffer by mutableStateOf(prefs.getInt("buffer", 1)); private set
    fun updateBuffer(level: Int) {
        buffer = level
        prefs.edit().putInt("buffer", level).apply()
    }
    var query by mutableStateOf("")
    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet())!!.toSet()); private set
    private fun favoriteKey(c: Channel) = "${selected?.id}|${c.url.hashCode()}|${c.name}"
    fun isFavorite(c: Channel) = favoriteKey(c) in favorites
    fun toggleFavorite(c: Channel) {
        val key = favoriteKey(c)
        favorites = if (key in favorites) favorites - key else favorites + key
        prefs.edit().putStringSet("favorites", favorites).apply()
    }
    fun updateLanguage(on: Boolean) {
        serbian.value = on
        prefs.edit().putBoolean("serbian", on).apply()
    }

    private val guide = HashMap<String, Pair<Long, String>>()
    suspend fun nowPlaying(c: Channel): String {
        if (c.kind != Kind.LIVE || selected?.let(::asXtream) == null) return ""
        val key = "${selected?.id}|${c.id}"
        guide[key]?.let { if (System.currentTimeMillis() - it.first < 300_000) return it.second }
        delay(300) // Skips rows that only scroll past.
        return epg(c).substringBefore('\n').also { guide[key] = System.currentTimeMillis() to it }
    }

    fun play(list: List<Channel>, channel: Channel) { queue = list; playing = channel }
    fun stop() { playing = null }
    fun step(delta: Int) {
        if (queue.isNotEmpty()) playing = queue[(queue.indexOf(playing) + delta).mod(queue.size)]
    }

    fun openSeries(channel: Channel?) {
        series = channel
        episodes = null
        val p = selected ?: return
        if (channel == null) return
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { loader.episodes(p, channel) } }
            if (series === channel) episodes = result.getOrDefault(emptyList())
        }
    }

    suspend fun schedule(channel: Channel): List<Pair<Long, String>> {
        val p = selected ?: return emptyList()
        if (channel.kind != Kind.LIVE) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val login = asXtream(p)
                // M3U channel ids are tvg-ids; Xtream ids are stream numbers.
                val rows = if (login != null) runCatching { loader.schedule(login, channel) }.getOrDefault(emptyList()) else emptyList()
                rows.ifEmpty { loader.xmltv(channel) }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun epg(channel: Channel): String {
        val p = selected ?: return ""
        val login = asXtream(p) ?: return ""
        if (channel.kind != Kind.LIVE) return ""
        return withContext(Dispatchers.IO) { runCatching { loader.epg(login, channel) }.getOrDefault("") }
    }

    init { serbian.value = prefs.getBoolean("serbian", false) }
    init { (playlists.find { it.id == prefs.getString("selected", null) } ?: playlists.firstOrNull())?.let(::select) }

    fun add(p: Playlist) {
        playlists = playlists + p
        store.save(playlists)
        select(p)
    }

    fun remove(p: Playlist) {
        playlists = playlists.filterNot { it.id == p.id }
        store.save(playlists)
        if (selected?.id == p.id) {
            job?.cancel()
            selected = null
            channels = emptyList()
            loading = false
            error = null
        }
    }

    fun select(p: Playlist) {
        job?.cancel()
        selected = p
        prefs.edit().putString("selected", p.id).apply()
        channels = emptyList()
        groups.clear()
        series = null
        error = null
        loading = true
        job = viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { loader.load(p) } }
            ensureActive()
            result.onSuccess {
                channels = it
                if (it.isEmpty()) error = t("No channels found in this playlist.", "Nema kanala u ovoj listi.")
            }.onFailure {
                // Exception messages can contain URLs with passwords, so only the type is shown.
                error = t("Couldn’t load the playlist (${it.javaClass.simpleName}). Check the address and login.", "Lista nije učitana (${it.javaClass.simpleName}). Proverite adresu i prijavu.")
            }
            loading = false
        }
    }
}
