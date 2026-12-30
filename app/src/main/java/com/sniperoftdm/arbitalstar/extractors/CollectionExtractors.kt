// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.extractors

import com.sniperoftdm.arbitalstar.library.model.Album
import com.sniperoftdm.arbitalstar.library.model.AlbumSort
import com.sniperoftdm.arbitalstar.library.model.Artist
import com.sniperoftdm.arbitalstar.library.model.ArtistSort
import com.sniperoftdm.arbitalstar.library.model.SortDirection
import com.sniperoftdm.arbitalstar.library.model.Track
import com.sniperoftdm.arbitalstar.library.model.TrackSort

/**
 * Pure functions transforming flat [Track] lists into sorted/grouped albums, artists, and search hits.
 */
object CollectionExtractors {

    private val leadingArticles = listOf("the ", "a ", "an ")

    fun normalizeSortKey(text: String, ignoreLeadingArticles: Boolean = true): String {
        val trimmed = text.trim().lowercase()
        if (!ignoreLeadingArticles) return trimmed
        for (article in leadingArticles) {
            if (trimmed.startsWith(article) && trimmed.length > article.length) {
                return trimmed.removePrefix(article)
            }
        }
        return trimmed
    }

    fun sortTracks(
        tracks: List<Track>,
        sort: TrackSort = TrackSort.TITLE,
        direction: SortDirection = SortDirection.ASCENDING,
        ignoreLeadingArticles: Boolean = true
    ): List<Track> {
        val baseComparator = when (sort) {
            TrackSort.TITLE -> compareBy<Track> { normalizeSortKey(it.title, ignoreLeadingArticles) }
            TrackSort.ARTIST -> compareBy<Track> { normalizeSortKey(it.artistName, ignoreLeadingArticles) }
                .thenBy { normalizeSortKey(it.albumName, ignoreLeadingArticles) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
            TrackSort.ALBUM -> compareBy<Track> { normalizeSortKey(it.albumName, ignoreLeadingArticles) }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
            TrackSort.DURATION -> compareBy<Track> { it.durationMs }
            TrackSort.YEAR -> compareBy<Track> { it.year }
            TrackSort.DATE_ADDED -> compareBy<Track> { it.dateAddedSec }
            TrackSort.TRACK_NUMBER -> compareBy<Track> { it.discNumber }
                .thenBy { it.trackNumber }
                .thenBy { normalizeSortKey(it.title, ignoreLeadingArticles) }
        }
        // Deterministic tie-breakers keep same-title/same-artist files in different folders distinct and stable
        val comparator = baseComparator
            .thenBy { it.filePath.lowercase() }
            .thenBy { it.id }
        return if (direction == SortDirection.ASCENDING) {
            tracks.sortedWith(comparator)
        } else {
            tracks.sortedWith(comparator.reversed())
        }
    }

    fun extractAlbums(
        tracks: List<Track>,
        sort: AlbumSort = AlbumSort.NAME,
        direction: SortDirection = SortDirection.ASCENDING,
        ignoreLeadingArticles: Boolean = true
    ): List<Album> {
        val albums = tracks
            .groupBy { it.albumId }
            .map { (albumId, albumTracks) ->
                val ordered = sortTracks(albumTracks, TrackSort.TRACK_NUMBER, SortDirection.ASCENDING, ignoreLeadingArticles)
                val first = ordered.first()
                val earliestYear = ordered.mapNotNull { it.year.takeIf { y -> y > 0 } }.minOrNull() ?: 0
                val albumArtist = ordered.firstNotNullOfOrNull { it.albumArtistName?.takeIf(String::isNotBlank) }
                val artwork = ordered.firstNotNullOfOrNull { it.artworkUri }

                Album(
                    id = albumId,
                    name = first.albumName,
                    artistId = first.artistId,
                    artistName = first.artistName,
                    albumArtistName = albumArtist,
                    year = earliestYear,
                    artworkUri = artwork,
                    tracks = ordered
                )
            }

        val comparator = when (sort) {
            AlbumSort.NAME -> compareBy<Album> { normalizeSortKey(it.name, ignoreLeadingArticles) }
            AlbumSort.ARTIST -> compareBy<Album> { normalizeSortKey(it.albumArtistName ?: it.artistName, ignoreLeadingArticles) }
                .thenBy { normalizeSortKey(it.name, ignoreLeadingArticles) }
            AlbumSort.YEAR -> compareBy<Album> { it.year }
                .thenBy { normalizeSortKey(it.name, ignoreLeadingArticles) }
            AlbumSort.TRACK_COUNT -> compareBy<Album> { it.trackCount }
                .thenBy { normalizeSortKey(it.name, ignoreLeadingArticles) }
            AlbumSort.DATE_ADDED -> compareBy<Album> { it.dateAddedSec }
        }

        return if (direction == SortDirection.ASCENDING) {
            albums.sortedWith(comparator)
        } else {
            albums.sortedWith(comparator.reversed())
        }
    }

    /**
     * Normalizes artist tags for display grouping without touching audio file metadata.
     * Collapses minor duplicates like "2Pac, Outlawz" vs "2Pac, The Outlawz" or differing case/spaces.
     */
    fun normalizeArtistGroupKey(name: String): String {
        val cleaned = name.trim().lowercase()
        if (cleaned.isEmpty()) return cleaned
        return cleaned
            .split(Regex("\\s*(?:,|&|feat\\.?|ft\\.?)\\s*"))
            .filter { it.isNotBlank() }
            .joinToString(", ") { part ->
                val p = part.trim()
                if (p.startsWith("the ") && p.length > 4) p.removePrefix("the ") else p
            }
    }

    fun extractArtists(
        tracks: List<Track>,
        byAlbumArtist: Boolean = false,
        sort: ArtistSort = ArtistSort.NAME,
        direction: SortDirection = SortDirection.ASCENDING,
        ignoreLeadingArticles: Boolean = true
    ): List<Artist> {
        val grouped: List<Artist> = if (byAlbumArtist) {
            tracks
                .groupBy { normalizeArtistGroupKey(it.effectiveAlbumArtist) }
                .values
                .map { artistTracks ->
                    val displayName = artistTracks
                        .groupingBy { it.effectiveAlbumArtist.trim() }
                        .eachCount()
                        .maxByOrNull { it.value }?.key ?: artistTracks.first().effectiveAlbumArtist.trim()
                    val artistAlbums = extractAlbums(artistTracks, AlbumSort.YEAR, SortDirection.DESCENDING, ignoreLeadingArticles)
                    Artist(
                        id = displayName.lowercase().hashCode().toLong(),
                        name = displayName,
                        isAlbumArtist = true,
                        albums = artistAlbums,
                        tracks = artistTracks
                    )
                }
        } else {
            tracks
                .groupBy { normalizeArtistGroupKey(it.artistName).ifEmpty { it.artistId.toString() } }
                .values
                .map { artistTracks ->
                    val primary = artistTracks.first()
                    val displayName = artistTracks
                        .groupingBy { it.artistName.trim() }
                        .eachCount()
                        .maxByOrNull { it.value }?.key ?: primary.artistName
                    val artistAlbums = extractAlbums(artistTracks, AlbumSort.YEAR, SortDirection.DESCENDING, ignoreLeadingArticles)
                    Artist(
                        id = primary.artistId,
                        name = displayName,
                        isAlbumArtist = false,
                        albums = artistAlbums,
                        tracks = artistTracks
                    )
                }
        }

        val comparator = when (sort) {
            ArtistSort.NAME -> compareBy<Artist> { normalizeSortKey(it.name, ignoreLeadingArticles) }
            ArtistSort.ALBUM_COUNT -> compareBy<Artist> { it.albumCount }
                .thenBy { normalizeSortKey(it.name, ignoreLeadingArticles) }
            ArtistSort.TRACK_COUNT -> compareBy<Artist> { it.trackCount }
                .thenBy { normalizeSortKey(it.name, ignoreLeadingArticles) }
        }

        return if (direction == SortDirection.ASCENDING) {
            grouped.sortedWith(comparator)
        } else {
            grouped.sortedWith(comparator.reversed())
        }
    }

    fun filterTracks(tracks: List<Track>, query: String): List<Track> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return tracks
        return tracks.filter { track ->
            track.title.contains(trimmed, ignoreCase = true) ||
                track.artistName.contains(trimmed, ignoreCase = true) ||
                track.albumName.contains(trimmed, ignoreCase = true) ||
                (track.albumArtistName?.contains(trimmed, ignoreCase = true) == true) ||
                (track.genre?.contains(trimmed, ignoreCase = true) == true)
        }
    }
}
