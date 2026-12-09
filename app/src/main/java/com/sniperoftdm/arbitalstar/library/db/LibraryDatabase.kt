package com.sniperoftdm.arbitalstar.library.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
            ).build()
        }
    }
}
