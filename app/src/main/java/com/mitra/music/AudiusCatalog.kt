package com.mitra.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Public read-only Audius catalog integration for discovery and streaming.
 * Tracks remain hosted by their creators on Audius; this app does not download them.
 */
internal object AudiusCatalog {
    private const val BASE = "https://api.audius.co/v1"

    private fun request(path: String): JSONObject {
        val connection = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("User-Agent", "MitraMusic/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Audius request failed: HTTP ${connection.responseCode}")
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    suspend fun browse(): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val json = request("/tracks/trending?limit=50&time=week")
        parseTracks(json)
    }

    suspend fun search(term: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(term.trim().take(100), "UTF-8")
        val json = request("/tracks/search?query=$encoded&limit=50&sort_method=relevant")
        parseTracks(json)
    }

    private fun parseTracks(json: JSONObject): List<OnlineTrack> {
        val data = json.optJSONArray("data") ?: return emptyList()
        val results = mutableListOf<OnlineTrack>()
        val seen = mutableSetOf<String>()
        for (i in 0 until data.length()) {
            val track = data.optJSONObject(i) ?: continue
            val id = track.optString("id")
            val title = track.optString("title").trim()
            if (id.isBlank() || title.isBlank() || !seen.add(id)) continue
            if (track.has("is_streamable") && !track.optBoolean("is_streamable", false)) continue
            val user = track.optJSONObject("user")
            val artist = user?.optString("name")?.takeIf { !it.isNullOrBlank() }
                ?: user?.optString("handle")?.takeIf { !it.isNullOrBlank() }
                ?: "Audius creator"
            val permalink = track.optString("permalink")
                .takeIf { it.startsWith("/") }
                ?.let { "https://audius.co$it" }
                ?: "https://audius.co"
            results.add(
                OnlineTrack(
                    title = title,
                    artist = artist,
                    streamUrl = "$BASE/tracks/$id/stream",
                    license = "Audius • creator-uploaded",
                    landingPage = permalink
                )
            )
            if (results.size >= 30) break
        }
        return results
    }
}
