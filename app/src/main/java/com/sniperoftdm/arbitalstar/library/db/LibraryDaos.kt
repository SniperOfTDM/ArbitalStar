// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Transaction
    @Query("SELECT * FROM playlists ORDER BY updated_at_ms DESC")
    fun observePlaylistsWithTracks(): Flow<List<PlaylistWithTrackRecords>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistWithTracks(playlistId: Long): Flow<PlaylistWithTrackRecords?>

    @Transaction
    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylistWithTracks(playlistId: Long): PlaylistWithTrackRecords?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaylist(playlist: PlaylistRecord): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistRecord)

    @Query("UPDATE playlists SET name = :newName, updated_at_ms = :updatedAtMs WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun maxTrackPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(records: List<PlaylistTrackRecord>)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId AND track_id = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Transaction
    suspend fun replacePlaylistTracks(playlistId: Long, trackIds: List<Long>) {
        clearPlaylistTracks(playlistId)
        val records = trackIds.mapIndexed { index, trackId ->
            PlaylistTrackRecord(
                playlistId = playlistId,
                trackId = trackId,
                position = index
            )
        }
        if (records.isNotEmpty()) {
            insertPlaylistTracks(records)
        }
        touchPlaylist(playlistId)
    }

    @Query("UPDATE playlists SET updated_at_ms = :updatedAtMs WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAtMs: Long = System.currentTimeMillis())
}

@Dao
interface QueueEntryDao {

    @Query("SELECT * FROM queue_entries ORDER BY position ASC")
    suspend fun getQueueEntries(): List<QueueEntryRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<QueueEntryRecord>)

    @Query("DELETE FROM queue_entries")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceQueue(entries: List<QueueEntryRecord>) {
        clearAll()
        if (entries.isNotEmpty()) {
            insertAll(entries)
        }
    }
}
