// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Fetches high-resolution album artwork bytes via the public iTunes Search API
 * and builds web image search URLs for the Tag Editor cover picker.
 */
object CoverArtDownloader {

    private const val USER_AGENT = "ArbitalPlayer/1.0 (Android)"

    suspend fun downloadCoverBytes(
        title: String,
        artist: String,
        album: String = ""
    ): ByteArray? = withContext(Dispatchers.IO) {
        val term = listOf(artist, album.ifBlank { title })
            .map { it.trim() }
            .filter {
                it.isNotBlank() &&
                    !it.equals("Unknown Artist", ignoreCase = true) &&
                    !it.equals("Unknown Album", ignoreCase = true)
            }
            .joinToString(" ")
            .ifBlank { title.trim() }

        if (term.isBlank()) return@withContext null

        val searchUrl = "https://itunes.apple.com/search?term=${URLEncoder.encode(term, "UTF-8")}&entity=song&limit=3"
        val json = fetchText(searchUrl) ?: return@withContext null

        val artUrl = runCatching {
            val results = JSONObject(json).optJSONArray("results") ?: return@runCatching null
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val rawUrl = obj.optString("artworkUrl100", "").ifBlank { continue }
                return@runCatching rawUrl.replace("100x100bb", "600x600bb")
            }
            null
        }.getOrNull() ?: return@withContext null

        fetchBytes(artUrl)
    }

    fun buildWebImageSearchUrl(title: String, artist: String, album: String = ""): String {
        val q = listOf(artist, album.ifBlank { title }, "album cover")
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("Unknown ", ignoreCase = true) }
            .joinToString(" ")
        return "https://www.google.com/search?tbm=isch&q=${URLEncoder.encode(q, "UTF-8")}"
    }

    private fun fetchText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { it.readBytes() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
