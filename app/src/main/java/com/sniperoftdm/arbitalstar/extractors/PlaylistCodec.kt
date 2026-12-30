// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import com.sniperoftdm.arbitalstar.library.model.Track

data class M3uEntry(
    val location: String,
    val displayTitle: String? = null,
    val durationSec: Long? = null
)

/**
 * Pure M3U / M3U8 playlist parser, serializer, and track matcher.
 */
object PlaylistCodec {

    private const val HEADER = "#EXTM3U"
    private const val EXTINF_PREFIX = "#EXTINF:"

    fun parseM3u(content: String): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        var pendingTitle: String? = null
        var pendingDurationSec: Long? = null

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith(EXTINF_PREFIX, ignoreCase = true)) {
                val payload = line.substring(EXTINF_PREFIX.length)
                val commaIdx = payload.indexOf(',')
                if (commaIdx >= 0) {
                    pendingDurationSec = payload.substring(0, commaIdx).trim().toLongOrNull()
                    pendingTitle = payload.substring(commaIdx + 1).trim().ifEmpty { null }
                }
            } else if (!line.startsWith("#")) {
                entries.add(
                    M3uEntry(
                        location = line,
                        displayTitle = pendingTitle,
                        durationSec = pendingDurationSec
                    )
                )
                pendingTitle = null
                pendingDurationSec = null
            }
        }
        return entries
    }

    fun matchEntriesToTracks(entries: List<M3uEntry>, libraryTracks: List<Track>): List<Track> {
        if (entries.isEmpty() || libraryTracks.isEmpty()) return emptyList()

        val byPath = libraryTracks.associateBy { it.filePath.lowercase() }
        val byUri = libraryTracks.associateBy { it.contentUri.lowercase() }
        val byFileName = libraryTracks.groupBy { it.filePath.substringAfterLast('/').lowercase() }

        return entries.mapNotNull { entry ->
            val normalizedLoc = entry.location.replace('\\', '/').lowercase()
            byPath[normalizedLoc]
                ?: byUri[normalizedLoc]
                ?: byFileName[normalizedLoc.substringAfterLast('/')]?.firstOrNull()
                ?: entry.displayTitle?.let { extTitle ->
                    libraryTracks.firstOrNull { track ->
                        "${track.artistName} - ${track.title}".equals(extTitle, ignoreCase = true) ||
                            track.title.equals(extTitle, ignoreCase = true)
                    }
                }
        }
    }

    fun formatM3u(tracks: List<Track>): String {
        return buildString {
            appendLine(HEADER)
            for (track in tracks) {
                val durationSec = track.durationMs / 1000L
                appendLine("$EXTINF_PREFIX$durationSec,${track.artistName} - ${track.title}")
                appendLine(track.filePath.ifBlank { track.contentUri })
            }
        }
    }
}
