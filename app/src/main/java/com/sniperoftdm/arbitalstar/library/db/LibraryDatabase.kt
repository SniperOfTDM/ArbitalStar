// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.library.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistRecord::class,
        PlaylistTrackRecord::class,
        QueueEntryRecord::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueEntryDao(): QueueEntryDao

    companion object {
        const val DATABASE_NAME = "arbiter_player.db"

        fun create(context: Context): LibraryDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LibraryDatabase::class.java,
                DATABASE_NAME
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                // Never wipe user playlists/queue on upgrade; only recover cleanly on an intentional downgrade
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        runCatching { db.execSQL("PRAGMA foreign_keys = ON") }
                    }
                })
                .build()
        }
    }
}
