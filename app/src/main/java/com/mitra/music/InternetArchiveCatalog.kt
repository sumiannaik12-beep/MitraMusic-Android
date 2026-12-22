package com.mitra.music

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Uses Internet Archive's public search and metadata APIs. Only Creative Commons
 * BY/BY-SA, CC0, and Public Domain Mark items are offered for playback.
 */
internal object InternetArchiveCatalog {
    private fun request(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("User-Agent", "MitraMusic/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Catalog request failed: HTTP ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun isAllowedLicense(value: String): Boolean {
        val license = value.lowercase()
        return license.contains("creativecommons.org/licenses/by/") ||
            license.contains("creativecommons.org/licenses/by-sa/") ||
            license.contains("creativecommons.org/publicdomain/zero/") ||
            license.contains("creativecommons.org/publicdomain/mark/")
    }

    private fun licenseLabel(value: String): String = when {
        value.contains("/licenses/by-sa/", true) -> "CC BY-SA"
        value.contains("/licenses/by/", true) -> "CC BY"
        value.contains("/publicdomain/zero/", true) -> "CC0"
        value.contains("/publicdomain/mark/", true) -> "Public Domain"
        else -> "License not verified"
    }

    suspend fun browse(): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val query = "mediatype:audio"
        loadTracks(query, 100)
    }

    suspend fun search(term: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val safeTerm = term.trim().take(80)
        val escapedTerm = safeTerm.map { ch ->
            if (ch.isLetterOrDigit() || ch.isWhitespace()) ch else ' '
        }.joinToString("").replace(Regex("\\s+"), " ").trim()
        if (escapedTerm.isBlank()) return@withContext emptyList()
        // Unicode is kept intact, so searches work with Hindi, Odia, Tamil,
        // Telugu, Bengali, Punjabi, English and other scripts/languages.
        val query = "mediatype:audio AND (title:\"$escapedTerm\" OR creator:\"$escapedTerm\")"
        loadTracks(query, 100)
    }


    private suspend fun loadTracks(query: String, rows: Int): List<OnlineTrack> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val searchUrl = "https://archive.org/advancedsearch.php?q=$encodedQuery" +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl" +
            "&sort%5B%5D=downloads+desc&rows=$rows&page=1&output=json"
        val docs = JSONObject(request(searchUrl))
            .optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()

        // Verify a small batch concurrently instead of waiting on each item serially.
        val foundTracks = mutableListOf<OnlineTrack>()
        val indexes = (0 until docs.length().coerceAtMost(rows)).toList()
        for (batch in indexes.chunked(20)) {
            val batchTracks = kotlinx.coroutines.coroutineScope {
                batch.map { index ->
                    async(Dispatchers.IO) {
                        val doc = docs.optJSONObject(index) ?: return@async null
                        val indexedLicense = doc.optString("licenseurl").orEmpty()
                        if (indexedLicense.isNotBlank() && !isAllowedLicense(indexedLicense)) return@async null
                        val identifier = doc.optString("identifier")
                        if (identifier.isBlank()) return@async null
                        try {
                            val metadata = JSONObject(request("https://archive.org/metadata/${Uri.encode(identifier)}"))
                            val metadataLicense = metadata.optJSONObject("metadata")?.optString("licenseurl").orEmpty()
                            if (!isAllowedLicense(metadataLicense)) return@async null
                            val files = metadata.optJSONArray("files") ?: return@async null
                            var chosenName: String? = null
                            var chosenScore = -1
                            for (fileIndex in 0 until files.length()) {
                                val file = files.optJSONObject(fileIndex) ?: continue
                                val name = file.optString("name")
                                val format = file.optString("format")
                                val size = file.optString("size").toLongOrNull() ?: 0L
                                val privateFile = file.optString("private") == "true"
                                if (privateFile || !name.endsWith(".mp3", true) || size <= 0L || size > 150_000_000L) continue
                                val score = when {
                                    format.contains("VBR MP3", true) -> 3
                                    format.contains("MP3", true) -> 2
                                    else -> 1
                                }
                                if (score > chosenScore) { chosenName = name; chosenScore = score }
                            }
                            val fileName = chosenName ?: return@async null
                            OnlineTrack(
                                title = doc.optString("title").ifBlank { "Untitled audio" },
                                artist = doc.optString("creator").ifBlank { "Unknown creator" },
                                streamUrl = "https://archive.org/download/${Uri.encode(identifier)}/${Uri.encode(fileName)}",
                                license = licenseLabel(metadataLicense),
                                landingPage = "https://archive.org/details/${Uri.encode(identifier)}"
                            )
                        } catch (_: Exception) { null }
                    }
                }.awaitAll().filterNotNull()
            }
            foundTracks.addAll(batchTracks)
            if (foundTracks.size >= 15) break
        }
        return foundTracks.take(15)
    }
}
