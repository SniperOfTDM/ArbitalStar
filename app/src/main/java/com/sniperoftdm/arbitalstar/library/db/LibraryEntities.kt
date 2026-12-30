// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "playlists")
data class PlaylistRecord(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "custom_artwork_uri")
    val customArtworkUri: String? = null,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistRecord::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlist_id", "position"]),
        Index(value = ["playlist_id", "track_id"])
    ]
)
data class PlaylistTrackRecord(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "entry_id")
    val entryId: Long = 0L,
    @ColumnInfo(name = "playlist_id")
    val playlistId: Long,
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "position")
    val position: Int
)

data class PlaylistWithTrackRecords(
    @Embedded
    val playlist: PlaylistRecord,
    @Relation(
        parentColumn = "id",
        entityColumn = "playlist_id"
    )
    val trackRecords: List<PlaylistTrackRecord>
)

@Entity(tableName = "queue_entries")
data class QueueEntryRecord(
    @PrimaryKey
    @ColumnInfo(name = "position")
    val position: Int,
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "queue_item_uid")
    val queueItemUid: String
)
