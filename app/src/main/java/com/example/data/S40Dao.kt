package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface S40Dao {
    // Contacts
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE ASC")
    fun getContacts(): Flow<List<ContactEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: ContactEntity): Long
    @Update
    suspend fun updateContact(contact: ContactEntity)
    @Delete
    suspend fun deleteContact(contact: ContactEntity)
    @Query("DELETE FROM contacts")
    suspend fun clearContacts()

    // Messages
    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    fun getAllMessages(): Flow<List<MessageEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long
    @Update
    suspend fun updateMessage(message: MessageEntity)
    @Delete
    suspend fun deleteMessage(message: MessageEntity)
    @Query("DELETE FROM messages WHERE folder = :folder")
    suspend fun clearMessageFolder(folder: String)
    @Query("UPDATE messages SET isRead = 1 WHERE id = :id")
    suspend fun markMessageRead(id: Long)

    // Call logs
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC")
    fun getCallLogs(): Flow<List<CallLogEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: CallLogEntity): Long
    @Delete
    suspend fun deleteCallLog(log: CallLogEntity)
    @Query("DELETE FROM call_logs WHERE type = :type")
    suspend fun clearCallLogsByType(type: String)
    @Query("DELETE FROM call_logs")
    suspend fun clearAllCallLogs()

    // Files / Gallery
    @Query("SELECT * FROM files ORDER BY createdAt DESC")
    fun getFiles(): Flow<List<FileItemEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: FileItemEntity): Long
    @Update
    suspend fun updateFile(file: FileItemEntity)
    @Delete
    suspend fun deleteFile(file: FileItemEntity)

    // Calendar & To-do
    @Query("SELECT * FROM calendar_events ORDER BY dateIso ASC, timeHm ASC")
    fun getCalendarEvents(): Flow<List<CalendarEventEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCalendarEvent(event: CalendarEventEntity): Long
    @Update
    suspend fun updateCalendarEvent(event: CalendarEventEntity)
    @Delete
    suspend fun deleteCalendarEvent(event: CalendarEventEntity)

    // Notes
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun getNotes(): Flow<List<NoteEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long
    @Update
    suspend fun updateNote(note: NoteEntity)
    @Delete
    suspend fun deleteNote(note: NoteEntity)

    // Alarms
    @Query("SELECT * FROM alarms ORDER BY id ASC")
    fun getAlarms(): Flow<List<AlarmEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlarm(alarm: AlarmEntity): Long
    @Update
    suspend fun updateAlarm(alarm: AlarmEntity)
    @Delete
    suspend fun deleteAlarm(alarm: AlarmEntity)

    // Bookmarks & Browser History
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun getBookmarks(): Flow<List<BookmarkEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long
    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)
    @Query("DELETE FROM bookmarks WHERE folder = :folder")
    suspend fun clearBookmarksFolder(folder: String)

    // Browser Downloads
    @Query("SELECT * FROM browser_downloads ORDER BY createdAt DESC")
    fun getBrowserDownloads(): Flow<List<BrowserDownloadEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBrowserDownload(download: BrowserDownloadEntity): Long
    @Update
    suspend fun updateBrowserDownload(download: BrowserDownloadEntity)
    @Delete
    suspend fun deleteBrowserDownload(download: BrowserDownloadEntity)
    @Query("DELETE FROM browser_downloads")
    suspend fun clearAllBrowserDownloads()

    // J2ME Apps
    @Query("SELECT * FROM j2me_apps ORDER BY name ASC")
    fun getJ2meApps(): Flow<List<J2meAppEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJ2meApp(app: J2meAppEntity)
    @Update
    suspend fun updateJ2meApp(app: J2meAppEntity)
    @Query("DELETE FROM j2me_apps WHERE id = :id")
    suspend fun deleteCustomJ2meApp(id: String)
    @Query("UPDATE j2me_apps SET rmsJson = :rmsJson WHERE id = :id")
    suspend fun updateJ2meRms(id: String, rmsJson: String)

    // Permissions
    @Query("SELECT * FROM permission_records")
    fun getPermissionRecords(): Flow<List<PermissionRecordEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPermissionRecord(record: PermissionRecordEntity)
    @Query("DELETE FROM permission_records WHERE appId = :appId")
    suspend fun resetPermissionsForApp(appId: String)
    @Query("DELETE FROM permission_records")
    suspend fun resetAllPermissions()

    @Query("SELECT * FROM permission_logs ORDER BY timestamp DESC LIMIT 100")
    fun getPermissionLogs(): Flow<List<PermissionLogEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPermissionLog(log: PermissionLogEntity)
    @Query("DELETE FROM permission_logs")
    suspend fun clearPermissionLogs()

    // Settings
    @Query("SELECT * FROM settings")
    fun getAllSettings(): Flow<List<SettingsEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetting(setting: SettingsEntity)
    @Query("DELETE FROM settings")
    suspend fun clearSettings()

    @Query("DELETE FROM messages")
    suspend fun clearAllMessages()

    @Query("DELETE FROM files")
    suspend fun clearAllFiles()

    @Query("DELETE FROM calendar_events")
    suspend fun clearAllCalendarEvents()

    @Query("DELETE FROM notes")
    suspend fun clearAllNotes()

    @Query("DELETE FROM alarms")
    suspend fun clearAllAlarms()

    @Query("DELETE FROM bookmarks")
    suspend fun clearAllBookmarks()

    @Query("DELETE FROM j2me_apps")
    suspend fun clearAllJ2meApps()

    @Query("DELETE FROM j2me_apps WHERE isBuiltIn = 1 OR id IN ('snake_xenzia', 'space_impact', 'unit_converter', 'sensor_world')")
    suspend fun deleteLegacyBuiltInApps()

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAt ASC, id ASC")
    fun getPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_tracks ORDER BY sortOrder ASC, addedAt ASC")
    fun getAllPlaylistTracks(): Flow<List<PlaylistTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteTracksForPlaylist(playlistId: Long)

    @Query("DELETE FROM playlist_tracks WHERE fileId = :fileId")
    suspend fun deletePlaylistEntriesForFile(fileId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity): Long

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND fileId = :fileId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, fileId: Long)

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()
}
