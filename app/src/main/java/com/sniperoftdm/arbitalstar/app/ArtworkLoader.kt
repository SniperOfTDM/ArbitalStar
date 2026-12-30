// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import com.sniperoftdm.arbitalstar.extractors.MetadataExtractor
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.ui.theme.TrackArtworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

@Immutable
data class ArtworkResult(
    val imageBitmap: ImageBitmap? = null,
    val palette: TrackArtworkPalette = TrackArtworkPalette.Default
)

/**
 * Reliable Android 10–16 track artwork loader with multi-stage fallbacks and Palette extraction:
 * 1) Track.artworkUri via ContentResolver
 * 2) ContentResolver.loadThumbnail(contentUri, 512x512) on API 29+
 * 3) MetadataExtractor embedded artwork bytes
 * 4) MetadataExtractor folder cover image
 * Falls back to a deterministic title-hash gradient palette if no cover image exists.
 */
class ArtworkLoader(
    private val context: Context,
    private val overridesStore: TrackOverridesStore? = null
) {

    private val cache = object : LruCache<Long, ArtworkResult>(48) {}

    fun invalidate(trackId: Long) {
        cache.remove(trackId)
    }

    fun trimCache(aggressive: Boolean) {
        if (aggressive) {
            cache.evictAll()
        } else {
            cache.trimToSize(12)
        }
    }

    fun getCached(track: Track?): ArtworkResult {
        if (track == null) return ArtworkResult()
        return cache.get(track.id) ?: ArtworkResult(
            imageBitmap = null,
            palette = TrackArtworkPalette.fromTitleHash(track.title)
        )
    }

    suspend fun load(track: Track, forceReload: Boolean = false): ArtworkResult {
        if (forceReload) {
            cache.remove(track.id)
        } else {
            cache.get(track.id)?.let { return it }
        }

        val result = withContext(Dispatchers.IO) {
            val coverOverride = overridesStore?.getCoverOverride(track.id)
            val bitmap = when (coverOverride?.mode) {
                CoverOverrideMode.REMOVED -> null
                CoverOverrideMode.CUSTOM_FILE -> coverOverride.filePath?.let { decodeFromFile(File(it)) }
                else -> decodeTrackBitmap(track)
            }
            val palette = if (bitmap != null) {
                extractPalette(bitmap, track.title)
            } else {
                TrackArtworkPalette.fromTitleHash(track.title)
            }
            ArtworkResult(
                imageBitmap = bitmap?.asImageBitmap(),
                palette = palette
            )
        }
        cache.put(track.id, result)
        return result
    }

    private fun decodeTrackBitmap(track: Track): Bitmap? {
        // 1. Track.artworkUri (classic MediaStore albumart URI)
        if (!track.artworkUri.isNullOrBlank()) {
            decodeFromContentUri(Uri.parse(track.artworkUri))?.let { return it }
        }

        // 2. ContentResolver.loadThumbnail on Android 10+ (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && track.contentUri.isNotBlank()) {
            runCatching {
                context.contentResolver.loadThumbnail(
                    Uri.parse(track.contentUri),
                    Size(MAX_DIM_PX, MAX_DIM_PX),
                    null
                )
            }.getOrNull()?.let { return it }
        }

        // 3. Embedded artwork bytes via MetadataExtractor
        if (track.contentUri.isNotBlank()) {
            val bytes = runCatching {
                MetadataExtractor.extractFromUri(
                    context = context,
                    uri = Uri.parse(track.contentUri),
                    includeArtwork = true
                )?.embeddedArtworkBytes
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                decodeFromBytes(bytes)?.let { return it }
            }
        }

        // 4. Folder cover file via MetadataExtractor
        if (track.filePath.isNotBlank()) {
            val folderFile = runCatching {
                MetadataExtractor.findFolderArtworkFile(track.filePath)
            }.getOrNull()
            if (folderFile != null) {
                decodeFromFile(folderFile)?.let { return it }
            }
        }

        return null
    }

    private fun decodeFromContentUri(uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight)
            decodeUriWithSample(uri, sample, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            trimCache(aggressive = true)
            runCatching { decodeUriWithSample(uri, 16, Bitmap.Config.RGB_565) }.getOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeUriWithSample(uri: Uri, sample: Int, config: Bitmap.Config): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = config
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    private fun decodeFromBytes(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > MAX_RAW_ART_BYTES) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: OutOfMemoryError) {
            trimCache(aggressive = true)
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 16
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeFromFile(file: File): Bitmap? {
        if (!file.isFile || file.length() <= 0L || file.length() > MAX_RAW_ART_BYTES) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: OutOfMemoryError) {
            trimCache(aggressive = true)
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 16
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeSampleSize(width: Int, height: Int): Int {
        var sample = 1
        var w = width
        var h = height
        // Ensure even 8000x8000 px album art downsamples cleanly to <= 512 px (~1 MB RAM)
        while (max(w, h) > MAX_DIM_PX) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }

    private fun extractPalette(bitmap: Bitmap, titleSeed: String): TrackArtworkPalette {
        val fallback = TrackArtworkPalette.fromTitleHash(titleSeed)
        val palette = runCatching { Palette.from(bitmap).maximumColorCount(12).generate() }.getOrNull()
            ?: return fallback

        val rawAccent = palette.lightVibrantSwatch?.rgb
            ?: palette.vibrantSwatch?.rgb
            ?: palette.dominantSwatch?.rgb

        val accentColor = rawAccent?.let { ensureBrightAccent(Color(it)) } ?: fallback.accent
        val orb1 = (palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb)?.let { Color(it) } ?: fallback.orb1
        val orb2 = (palette.darkVibrantSwatch?.rgb ?: palette.mutedSwatch?.rgb)?.let { Color(it) } ?: fallback.orb2
        val orb3 = (palette.darkMutedSwatch?.rgb ?: palette.lightMutedSwatch?.rgb)?.let { Color(it) } ?: fallback.orb3

        return TrackArtworkPalette(
            accent = accentColor,
            orb1 = orb1,
            orb2 = orb2,
            orb3 = orb3,
            coverStart = orb2,
            coverMid = orb1,
            coverEnd = orb3
        )
    }

    private fun ensureBrightAccent(color: Color): Color {
        val luminance = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
        val maxC = maxOf(color.red, color.green, color.blue)
        val minC = minOf(color.red, color.green, color.blue)
        val chroma = maxC - minC
        return when {
            // Pure black / ultra-dark covers: lift toward crisp cyan-silver so labels & glows stay visible on dark glass
            luminance < 0.36f -> Color(
                red = (color.red * 0.45f + 0.30f).coerceIn(0f, 1f),
                green = (color.green * 0.45f + 0.48f).coerceIn(0f, 1f),
                blue = (color.blue * 0.45f + 0.54f).coerceIn(0f, 1f),
                alpha = 1f
            )
            // Pure white / near-white covers: soften slightly to cool pearl-silver so white thumbs/borders never vanish
            luminance > 0.86f && chroma < 0.14f -> Color(
                red = 0.78f,
                green = 0.84f,
                blue = 0.90f,
                alpha = 1f
            )
            else -> color
        }
    }

    fun artworkRevisionFlow() = overridesStore?.revision

    companion object {
        private const val MAX_DIM_PX = 512
        private const val MAX_RAW_ART_BYTES = 32 * 1024 * 1024
    }
}

@Composable
fun rememberTrackArtwork(
    track: Track?,
    artworkLoader: ArtworkLoader
): ArtworkResult {
    val revState = artworkLoader.artworkRevisionFlow()?.collectAsStateWithLifecycle(initialValue = 0L)?.value ?: 0L

    var result by remember(track?.id, revState) {
        mutableStateOf(artworkLoader.getCached(track))
    }
    LaunchedEffect(track?.id, revState) {
        if (track != null) {
            result = artworkLoader.load(track)
        } else {
            result = ArtworkResult()
        }
    }
    return result
}
