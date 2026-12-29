package com.streamline.iptv.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

enum class SourceType { URL, FILE, XTREAM }

// Not a data class, so toString() can't leak the password.
class Playlist(val id: String, val name: String, val type: SourceType, val source: String, val user: String = "", val password: String = "")

enum class Kind { LIVE, MOVIE, SERIES }

class Channel(val name: String, val url: String, val group: String, val logo: String = "", val kind: Kind = Kind.LIVE, val id: String = "")

/** Playlists encrypted with an AES key held in the Android Keystore. */
class PlaylistStore(context: Context) {
    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("playlists", null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder("playlists", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun load(): List<Playlist> = runCatching {
        val bytes = Base64.decode(prefs.getString("data", null)!!, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        val array = JSONArray(String(cipher.doFinal(bytes, 12, bytes.size - 12)))
        List(array.length()) {
            val o = array.getJSONObject(it)
            Playlist(o.getString("id"), o.getString("name"), SourceType.valueOf(o.getString("type")),
                o.getString("source"), o.optString("user"), o.optString("password"))
        }
    }.getOrDefault(emptyList())

    fun save(list: List<Playlist>) {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("type", it.type.name)
                .put("source", it.source).put("user", it.user).put("password", it.password))
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(array.toString().toByteArray())
        prefs.edit().putString("data", Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
}
