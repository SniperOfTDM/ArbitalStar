// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.library.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class AudioQualityInfo(
    val formatLabel: String,
    val detailLabel: String,
    val isHiRes: Boolean,
    val isLossless: Boolean
) {
    val badgeText: String
        get() = if (detailLabel.isNotBlank()) "$formatLabel | $detailLabel" else formatLabel
}

/**
 * Inspects real audio stream format, sample rate, bit depth, and bitrate using [MediaExtractor]
 * for the optional Red/Hi-Res Audio quality badge on PlayerScreen.
 */
class AudioQualityExtractor(private val context: Context) {

    private val cache = object : LruCache<Long, AudioQualityInfo>(64) {}

    suspend fun inspect(track: Track): AudioQualityInfo = withContext(Dispatchers.IO) {
        cache.get(track.id)?.let { return@withContext it }

        val info = runCatching { extractInternal(track) }.getOrNull() ?: AudioQualityInfo(
            formatLabel = guessFormatFromPath(track.filePath),
            detailLabel = "Stereo",
            isHiRes = false,
            isLossless = false
        )
        cache.put(track.id, info)
        info
    }

    private fun extractInternal(track: Track): AudioQualityInfo {
        val extractor = MediaExtractor()
        try {
            val uriStr = track.contentUri
            when {
                uriStr.startsWith("content://") ->
                    extractor.setDataSource(context, Uri.parse(uriStr), null)
                uriStr.startsWith("file://") ->
                    extractor.setDataSource(Uri.parse(uriStr).path ?: uriStr.removePrefix("file://"))
                else ->
                    extractor.setDataSource(uriStr)
            }

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/")) continue

                val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    0
                }
                val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    format.getInteger(MediaFormat.KEY_BIT_RATE)
                } else {
                    0
                }
                val pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ) {
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    -1
                }

                val ext = track.filePath.substringAfterLast('.', "").uppercase()
                val (codecName, lossless) = when {
                    mime.contains("flac", ignoreCase = true) || ext == "FLAC" -> "FLAC" to true
                    mime.contains("alac", ignoreCase = true) -> "ALAC" to true
                    mime.contains("raw", ignoreCase = true) || ext == "WAV" -> "WAV" to true
                    mime.contains("opus", ignoreCase = true) || ext == "OPUS" -> "OPUS" to false
                    mime.contains("vorbis", ignoreCase = true) || ext == "OGG" -> "OGG" to false
                    mime.contains("mp4a", ignoreCase = true) || ext == "M4A" || ext == "AAC" -> "AAC" to false
                    mime.contains("mpeg", ignoreCase = true) || ext == "MP3" -> "MP3" to false
                    else -> (ext.ifBlank { "AUDIO" }) to false
                }

                val bitDepth = when (pcmEncoding) {
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                    AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                    AudioFormat.ENCODING_PCM_16BIT -> 16
                    else -> if (lossless && sampleRate > 48_000) 24 else if (lossless) 16 else 0
                }

                val isHiRes = (lossless && (sampleRate >= 48_000 || bitDepth >= 24)) || sampleRate > 48_000
                val srText = when {
                    sampleRate <= 0 -> ""
                    sampleRate % 1000 == 0 -> "${sampleRate / 1000}kHz"
                    else -> "%.1fkHz".format(sampleRate / 1000.0)
                }

                val detail = buildString {
                    if (bitDepth > 0 && lossless) {
                        append("${bitDepth}-bit")
                        if (srText.isNotEmpty()) append("/$srText")
                    } else if (bitrate > 0) {
                        append("${bitrate / 1000}kbps")
                        if (srText.isNotEmpty()) append(" · $srText")
                    } else if (srText.isNotEmpty()) {
                        append(srText)
                    }
                }

                val label = when {
                    isHiRes -> "RED AUDIO · $codecName"
                    lossless -> "LOSSLESS · $codecName"
                    else -> codecName
                }

                return AudioQualityInfo(
                    formatLabel = label,
                    detailLabel = detail,
                    isHiRes = isHiRes,
                    isLossless = lossless
                )
            }
        } finally {
            runCatching { extractor.release() }
        }

        val fallbackFmt = guessFormatFromPath(track.filePath)
        return AudioQualityInfo(fallbackFmt, "Stereo", isHiRes = false, isLossless = fallbackFmt == "WAV" || fallbackFmt == "FLAC")
    }

    private fun guessFormatFromPath(path: String): String {
        val ext = File(path).extension.uppercase()
        return ext.ifBlank { "AUDIO" }
    }
}
