// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.net.ssl.SSLException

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

sealed interface LrcLibOutcome {
    data class Found(val result: LrcLibResult) : LrcLibOutcome
    data object NotFound : LrcLibOutcome
    data object Offline : LrcLibOutcome
    data object CaptivePortal : LrcLibOutcome
    data object Timeout : LrcLibOutcome
    data class RateLimited(val retryAfterSec: Int = 5) : LrcLibOutcome
    data class Error(val message: String) : LrcLibOutcome

    val isNetworkInterruption: Boolean
        get() = this is Offline || this is CaptivePortal || this is Timeout
}

/**
 * Zero-dependency HTTP client for LRCLib (https://lrclib.net) synced lyrics lookup.
 * Enforces strict timeouts, detects captive-portal redirects/HTML interception, and
 * fails fast on offline/rate-limited states so neither the UI nor batch jobs freeze.
 */
object LrcLibClient {

    private const val BASE_URL = "https://lrclib.net"
    private const val ALLOWED_HOST = "lrclib.net"
    private const val USER_AGENT = "ArbitalPlayer/1.4 (https://github.com/SniperOfTDM/ArbitalStar)"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 6_000
    private const val MAX_RESPONSE_BYTES = 512 * 1024

    private sealed interface HttpJsonResponse {
        data class Ok(val body: String) : HttpJsonResponse
        data object NotFound : HttpJsonResponse
        data object Offline : HttpJsonResponse
        data object CaptivePortal : HttpJsonResponse
        data object Timeout : HttpJsonResponse
        data class RateLimited(val retryAfterSec: Int) : HttpJsonResponse
        data class Failed(val message: String) : HttpJsonResponse
    }

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): LrcLibResult? = (fetchLyricsWithStatus(title, artist, album, durationMs) as? LrcLibOutcome.Found)?.result

    suspend fun fetchLyricsWithStatus(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): LrcLibOutcome = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQueryTerm(title)
        val cleanArtist = cleanQueryTerm(artist)
        if (cleanTitle.isBlank()) return@withContext LrcLibOutcome.NotFound

        fun abortIfTransportFailure(resp: HttpJsonResponse): LrcLibOutcome? = when (resp) {
            is HttpJsonResponse.Offline -> LrcLibOutcome.Offline
            is HttpJsonResponse.CaptivePortal -> LrcLibOutcome.CaptivePortal
            is HttpJsonResponse.Timeout -> LrcLibOutcome.Timeout
            is HttpJsonResponse.RateLimited -> LrcLibOutcome.RateLimited(resp.retryAfterSec)
            else -> null
        }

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
            val r1 = requestJson("$BASE_URL/api/get?$getParams")
            abortIfTransportFailure(r1)?.let { return@withContext it }
            if (r1 is HttpJsonResponse.Ok) {
                parseSingleObject(r1.body)?.takeIf { it.bestLyrics != null }?.let {
                    return@withContext LrcLibOutcome.Found(it)
                }
            }

            // 2. Structured search via /api/search?track_name=...&artist_name=...
            val searchParams = "track_name=${encode(cleanTitle)}&artist_name=${encode(cleanArtist)}"
            val r2 = requestJson("$BASE_URL/api/search?$searchParams")
            abortIfTransportFailure(r2)?.let { return@withContext it }
            if (r2 is HttpJsonResponse.Ok) {
                parseBestFromArray(r2.body)?.let { return@withContext LrcLibOutcome.Found(it) }
            }
        }

        // 3. Broad fallback search via /api/search?q=...
        val broadQuery = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .joinToString(" ")
        val r3 = requestJson("$BASE_URL/api/search?q=${encode(broadQuery)}")
        abortIfTransportFailure(r3)?.let { return@withContext it }
        if (r3 is HttpJsonResponse.Ok) {
            parseBestFromArray(r3.body)?.let { return@withContext LrcLibOutcome.Found(it) }
        }

        LrcLibOutcome.NotFound
    }

    fun buildBrowserSearchUrl(title: String, artist: String): String {
        val query = listOf(cleanQueryTerm(artist), cleanQueryTerm(title))
            .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .joinToString(" ")
        return "$BASE_URL/search?q=${encode(query)}"
    }

    private fun requestJson(urlStr: String): HttpJsonResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            when {
                code in 300..399 -> {
                    val loc = conn.getHeaderField("Location").orEmpty()
                    val redirectHost = runCatching { URL(URL(urlStr), loc).host }.getOrNull().orEmpty()
                    if (!redirectHost.equals(ALLOWED_HOST, ignoreCase = true)) {
                        HttpJsonResponse.CaptivePortal
                    } else {
                        HttpJsonResponse.NotFound
                    }
                }
                code == 404 -> HttpJsonResponse.NotFound
                code == 429 || code == 503 -> {
                    val retrySec = conn.getHeaderField("Retry-After")?.trim()?.toIntOrNull()?.coerceIn(2, 60) ?: 5
                    HttpJsonResponse.RateLimited(retrySec)
                }
                code in 200..299 -> {
                    val contentType = conn.contentType.orEmpty().lowercase()
                    if (contentType.contains("text/html")) {
                        return HttpJsonResponse.CaptivePortal
                    }
                    val body = readBoundedUtf8(conn)
                    val trimmed = body.trimStart()
                    if (trimmed.startsWith("<") || trimmed.startsWith("<!doctype", ignoreCase = true)) {
                        return HttpJsonResponse.CaptivePortal
                    }
                    HttpJsonResponse.Ok(body)
                }
                else -> HttpJsonResponse.Failed("HTTP $code")
            }
        } catch (_: SocketTimeoutException) {
            HttpJsonResponse.Timeout
        } catch (_: UnknownHostException) {
            HttpJsonResponse.Offline
        } catch (_: ConnectException) {
            HttpJsonResponse.Offline
        } catch (_: NoRouteToHostException) {
            HttpJsonResponse.Offline
        } catch (_: SSLException) {
            HttpJsonResponse.CaptivePortal
        } catch (e: Exception) {
            HttpJsonResponse.Failed(e.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBoundedUtf8(conn: HttpURLConnection): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        conn.inputStream.use { input ->
            while (total < MAX_RESPONSE_BYTES) {
                val n = input.read(buf, 0, minOf(buf.size, MAX_RESPONSE_BYTES - total))
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
        }
        return out.toString(Charsets.UTF_8.name())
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
