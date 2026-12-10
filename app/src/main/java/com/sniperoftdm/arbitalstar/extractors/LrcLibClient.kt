package com.sniperoftdm.arbitalstar.extractors

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LrcLibResult(
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val trackName: String?,
    val artistName: String?
) {
    val bestLyrics: String?
        get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics?.takeIf { it.isNotBlank() }

    val hasSynced: Boolean
        get() = !syncedLyrics.isNullOrBlank()
}

/**
 * Zero-dependency HTTP client for LRCLib (https://lrclib.net) synced lyrics lookup.
 * Checks exact `/api/get` first, then falls back to `/api/search` preferring time-synced LRC.
 */
object LrcLibClient {

    private const val BASE_URL = "https://lrclib.net"
    private const val USER_AGENT = "ArbitalPlayer/1.0 (https://github.com/SniperOfTDM/ArbitalStar)"

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): LrcLibResult? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQueryTerm(title)
        val cleanArtist = cleanQueryTerm(artist)
        if (cleanTitle.isBlank()) return@withContext null

        // 1. Exact lookup via /api/get when artist & duration are known
        if (cleanArtist.isNotBlank() && !cleanArtist.equals("Unknown Artist", ignoreCase = true)) {
            val getParams = buildString {
                append("track_name=").append(encode(cleanTitle))
                append("&artist_name=").append(encode(cleanArtist))
                val cleanAlbum = cleanQueryTerm(album)
                if (cleanAlbum.isNotBlank() && !cleanAlbum.equals("Unknown Album", ignoreCase = true)) {
                    append("&album_name=").append(encode(cleanAlbum))
                }
                if (durationMs > 0L) {
                    append("&duration=").append((durationMs / 1000L).coerceAtLeast(1L))
                }
            }
            requestJson("$BASE_URL/api/get?$getParams")?.let { body ->
                parseSingleObject(body)?.takeIf { it.bestLyrics != null }?.let { return@withContext it }
            }

            // 2. Structured search via /api/search?track_name=...&artist_name=...
            val searchParams = "track_name=${encode(cleanTitle)}&artist_name=${encode(cleanArtist)}"
            requestJson("$BASE_URL/api/search?$searchParams")?.let { body ->
                parseBestFromArray(body)?.let { return@withContext it }
            }
        }

        // 3. Broad fallback search via /api/search?q=...
        val broadQuery = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .joinToString(" ")
        requestJson("$BASE_URL/api/search?q=${encode(broadQuery)}")?.let { body ->
            parseBestFromArray(body)?.let { return@withContext it }
        }

        null
    }

    fun buildBrowserSearchUrl(title: String, artist: String): String {
        val query = listOf(cleanQueryTerm(artist), cleanQueryTerm(title))
            .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .joinToString(" ")
        return "$BASE_URL/search?q=${encode(query)}"
    }

    private fun requestJson(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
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

    private fun parseSingleObject(raw: String): LrcLibResult? {
        return runCatching {
            val obj = JSONObject(raw)
            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            LrcLibResult(
                syncedLyrics = synced,
                plainLyrics = plain,
                trackName = obj.optString("trackName", "").ifBlank { null },
                artistName = obj.optString("artistName", "").ifBlank { null }
            )
        }.getOrNull()
    }

    private fun parseBestFromArray(raw: String): LrcLibResult? {
        return runCatching {
            val arr = JSONArray(raw)
            var fallbackPlain: LrcLibResult? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val item = LrcLibResult(
                    syncedLyrics = synced,
                    plainLyrics = plain,
                    trackName = obj.optString("trackName", "").ifBlank { null },
                    artistName = obj.optString("artistName", "").ifBlank { null }
                )
                if (item.hasSynced) return@runCatching item
                if (fallbackPlain == null && item.bestLyrics != null) {
                    fallbackPlain = item
                }
            }
            fallbackPlain
        }.getOrNull()
    }

    private fun cleanQueryTerm(raw: String): String {
        return raw
            .replace(Regex("""\s*[\[(](?:official|audio|video|lyrics|hq|hd|remastered|8d demo|acoustic test)[^)\]]*[\])]""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
