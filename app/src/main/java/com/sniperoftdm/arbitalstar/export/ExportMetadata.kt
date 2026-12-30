// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.export

/**
 * Canonical attribution and encoder metadata stamped onto every offline export
 * (WAV RIFF INFO chunks, FLAC Vorbis comments, MP3 ID3v2 / M4A MP4 atoms, and sidecar .json).
 */
data class ExportMetadata(
    val software: String,
    val comment: String,
    val description: String,
    val encoder: String,
    val author: String,
    val version: String
) {
    fun toTagMap(): Map<String, String> = linkedMapOf(
        "SOFTWARE" to software,
        "COMMENT" to comment,
        "DESCRIPTION" to description,
        "ENCODER" to encoder
    )

    companion object {
        const val DEFAULT_AUTHOR = "SniperOfTDM"
        const val ENGINE_NAME = "ArbitalStar spatial engine"
        const val DEFAULT_VERSION = "1.7.0-export"

        fun create(
            version: String = DEFAULT_VERSION,
            author: String = DEFAULT_AUTHOR
        ): ExportMetadata {
            val cleanVersion = version.ifBlank { DEFAULT_VERSION }
            val cleanAuthor = author.ifBlank { DEFAULT_AUTHOR }
            val renderedLine = "Rendered with ArbitalStar — $cleanVersion — $cleanAuthor"
            return ExportMetadata(
                software = "ArbitalStar $cleanVersion",
                comment = renderedLine,
                description = renderedLine,
                encoder = ENGINE_NAME,
                author = cleanAuthor,
                version = cleanVersion
            )
        }
    }
}
