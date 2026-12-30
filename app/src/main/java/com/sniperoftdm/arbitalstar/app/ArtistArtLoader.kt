// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections

/**
 * Fetches and caches circular artist portraits automatically on demand with local disk caching
 * and an in-memory LRU cache so scrolling the Artists grid stays smooth and offline-friendly.
 */
class ArtistArtLoader(context: Context) {

    private val cacheDir = File(context.applicationContext.filesDir, "artist_portraits").apply {
        if (!exists()) mkdirs()
    }

    private val memoryCache = object : LruCache<String, ImageBitmap>(64) {}
    private val failedLookups: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun trimCache(aggressive: Boolean) {
        if (aggressive) {
            memoryCache.evictAll()
        } else {
            memoryCache.trimToSize(16)
        }
    }

    fun getCached(artistName: String): ImageBitmap? {
        val key = normalizeArtistQuery(artistName)
        if (key.isEmpty()) return null
        return memoryCache.get(key)
    }

    suspend fun loadPortrait(artistName: String): ImageBitmap? {
        val query = normalizeArtistQuery(artistName)
        if (query.isEmpty() || query.equals("unknown", ignoreCase = true) || query.equals("unknown artist", ignoreCase = true)) {
            return null
        }

        memoryCache.get(query)?.let { return it }

        return withContext(Dispatchers.IO) {
            val diskFile = File(cacheDir, "${hashKey(query)}.jpg")
            if (diskFile.isFile && diskFile.length() > 512L) {
                val bmp = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath)?.asImageBitmap() }.getOrNull()
                if (bmp != null) {
                    memoryCache.put(query, bmp)
                    return@withContext bmp
                }
            }

            if (failedLookups.contains(query)) return@withContext null

            val imageUrl = fetchArtistPortraitUrl(query)
            if (imageUrl.isNullOrBlank()) {
                failedLookups.add(query)
                return@withContext null
            }

            val bytes = downloadBytes(imageUrl)
            if (bytes == null || bytes.size < 512) {
                failedLookups.add(query)
                return@withContext null
            }

            runCatching { diskFile.writeBytes(bytes) }
            val bmp = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()

            if (bmp != null) {
                memoryCache.put(query, bmp)
            }
            bmp
        }
    }

    private fun normalizeArtistQuery(raw: String): String {
        val cleaned = raw.trim()
            .split(Regex("""(?i)\s*(?:,|&|feat\.?|ft\.?|•|/|;|\bwith\b)\s*"""))
            .firstOrNull()
            .orEmpty()
            .trim()
        return cleaned.takeIf { it.length >= 2 }.orEmpty()
    }

    private fun fetchArtistPortraitUrl(artistQuery: String): String? {
        val encoded = URLEncoder.encode(artistQuery, "UTF-8")
        val jsonText = downloadText("https://api.deezer.com/search/artist?q=$encoded&limit=1") ?: return null
        return runCatching {
            val data = JSONObject(jsonText).optJSONArray("data") ?: return null
            if (data.length() == 0) return null
            val first = data.getJSONObject(0)
            first.optString("picture_big").takeIf { it.startsWith("http") }
                ?: first.optString("picture_medium").takeIf { it.startsWith("http") }
                ?: first.optString("picture").takeIf { it.startsWith("http") }
        }.getOrNull()
    }

    private fun downloadText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun downloadBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { it.readBytes() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun hashKey(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.lowercase().toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
