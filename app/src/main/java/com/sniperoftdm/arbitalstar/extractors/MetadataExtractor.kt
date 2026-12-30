// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

data class ExtractedMetadata(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val trackNumber: Int,
    val discNumber: Int,
    val year: Int,
    val durationMs: Long,
    val bitrateBps: Int,
    val embeddedArtworkBytes: ByteArray?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtractedMetadata) return false
        return title == other.title &&
            artist == other.artist &&
            album == other.album &&
            albumArtist == other.albumArtist &&
            genre == other.genre &&
            trackNumber == other.trackNumber &&
            discNumber == other.discNumber &&
            year == other.year &&
            durationMs == other.durationMs &&
            bitrateBps == other.bitrateBps &&
            embeddedArtworkBytes.contentEquals(other.embeddedArtworkBytes)
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (albumArtist?.hashCode() ?: 0)
        result = 31 * result + (genre?.hashCode() ?: 0)
        result = 31 * result + trackNumber
        result = 31 * result + discNumber
        result = 31 * result + year
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + bitrateBps
        result = 31 * result + (embeddedArtworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * Extracts audio tags, duration, and embedded/folder artwork without third-party UI dependencies.
 */
object MetadataExtractor {

    private val folderCoverCandidates = listOf(
        "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
        "folder.jpg", "folder.jpeg", "folder.png",
        "album.jpg", "album.jpeg", "album.png"
    )

    fun extractFromUri(
        context: Context,
        uri: Uri,
        includeArtwork: Boolean = false
    ): ExtractedMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            readMetadata(retriever, includeArtwork)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun extractFromFile(
        file: File,
        includeArtwork: Boolean = false
    ): ExtractedMetadata? {
        if (!file.isFile) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            readMetadata(retriever, includeArtwork)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun findFolderArtworkFile(audioFilePath: String): File? {
        val parent = File(audioFilePath).parentFile ?: return null
        if (!parent.isDirectory) return null
        for (name in folderCoverCandidates) {
            val candidate = File(parent, name)
            if (candidate.isFile) return candidate
        }
        return null
    }

    private fun readMetadata(
        retriever: MediaMetadataRetriever,
        includeArtwork: Boolean
    ): ExtractedMetadata {
        val trackRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
        val discRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
        val yearRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)

        return ExtractedMetadata(
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank),
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf(String::isNotBlank),
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf(String::isNotBlank),
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf(String::isNotBlank),
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf(String::isNotBlank),
            trackNumber = parseLeadingInt(trackRaw),
            discNumber = parseLeadingInt(discRaw).coerceAtLeast(1),
            year = parseYear(yearRaw),
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
            bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0,
            embeddedArtworkBytes = if (includeArtwork) retriever.embeddedPicture else null
        )
    }

    private fun parseLeadingInt(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        return raw.substringBefore('/').trim().toIntOrNull() ?: 0
    }

    private fun parseYear(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val digits = raw.trim().take(4)
        return digits.toIntOrNull() ?: 0
    }
}
