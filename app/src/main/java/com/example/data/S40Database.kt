package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ContactEntity::class,
        MessageEntity::class,
        CallLogEntity::class,
        FileItemEntity::class,
        CalendarEventEntity::class,
        NoteEntity::class,
        AlarmEntity::class,
        BookmarkEntity::class,
        BrowserDownloadEntity::class,
        J2meAppEntity::class,
        PermissionRecordEntity::class,
        PermissionLogEntity::class,
        SettingsEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class S40Database : RoomDatabase() {
    abstract fun dao(): S40Dao

    companion object {
        @Volatile
        private var INSTANCE: S40Database? = null

        fun getInstance(context: Context): S40Database {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    S40Database::class.java,
                    "s40_revival.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { seedDatabase(it.dao()) }
                            }
                        }

                        override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                            super.onDestructiveMigration(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.let { seedDatabase(it.dao()) }
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }

        /**
         * Clean factory state — NO dummy contacts, messages, call logs, files, notes, alarms, or default games.
         * Only installed Java apps/games added by the user appear in Apps.
         */
        suspend fun seedDatabase(dao: S40Dao) {
            dao.insertBookmark(
                BookmarkEntity(
                    title = "Google",
                    url = "https://www.google.com",
                    folder = "Bookmarks"
                )
            )
        }
    }
}
