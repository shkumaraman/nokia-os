package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class S40Repository(private val dao: S40Dao) {
    val contacts: Flow<List<ContactEntity>> = dao.getContacts()
    val messages: Flow<List<MessageEntity>> = dao.getAllMessages()
    val callLogs: Flow<List<CallLogEntity>> = dao.getCallLogs()
    val files: Flow<List<FileItemEntity>> = dao.getFiles()
    val calendarEvents: Flow<List<CalendarEventEntity>> = dao.getCalendarEvents()
    val notes: Flow<List<NoteEntity>> = dao.getNotes()
    val alarms: Flow<List<AlarmEntity>> = dao.getAlarms()
    val bookmarks: Flow<List<BookmarkEntity>> = dao.getBookmarks()
    val browserDownloads: Flow<List<BrowserDownloadEntity>> = dao.getBrowserDownloads()
    val j2meApps: Flow<List<J2meAppEntity>> = dao.getJ2meApps()
    val permissionRecords: Flow<List<PermissionRecordEntity>> = dao.getPermissionRecords()
    val permissionLogs: Flow<List<PermissionLogEntity>> = dao.getPermissionLogs()
    val settingsMap: Flow<Map<String, String>> = dao.getAllSettings().map { list ->
        list.associate { it.key to it.value }
    }
    val playlists: Flow<List<PlaylistEntity>> = dao.getPlaylists()
    val playlistTracks: Flow<List<PlaylistTrackEntity>> = dao.getAllPlaylistTracks()

    suspend fun saveContact(contact: ContactEntity) =
        if (contact.id == 0L) dao.insertContact(contact) else { dao.updateContact(contact); contact.id }
    suspend fun deleteContact(contact: ContactEntity) = dao.deleteContact(contact)

    suspend fun sendMessage(message: MessageEntity) = dao.insertMessage(message)
    suspend fun updateMessage(message: MessageEntity) = dao.updateMessage(message)
    suspend fun deleteMessage(message: MessageEntity) = dao.deleteMessage(message)
    suspend fun clearMessageFolder(folder: String) = dao.clearMessageFolder(folder)
    suspend fun markMessageRead(id: Long) = dao.markMessageRead(id)

    suspend fun addCallLog(log: CallLogEntity) = dao.insertCallLog(log)
    suspend fun deleteCallLog(log: CallLogEntity) = dao.deleteCallLog(log)
    suspend fun clearCallLogs(type: String? = null) =
        if (type == null) dao.clearAllCallLogs() else dao.clearCallLogsByType(type)

    suspend fun addFile(file: FileItemEntity) = dao.insertFile(file)
    suspend fun updateFile(file: FileItemEntity) = dao.updateFile(file)
    suspend fun deleteFile(file: FileItemEntity) {
        dao.deletePlaylistEntriesForFile(file.id)
        dao.deleteFile(file)
    }

    suspend fun createPlaylist(name: String): Long =
        dao.insertPlaylist(PlaylistEntity(name = name.trim().ifBlank { "Playlist" }))

    suspend fun renamePlaylist(playlist: PlaylistEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            dao.updatePlaylist(playlist.copy(name = clean))
        }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deleteTracksForPlaylist(playlistId)
        dao.deletePlaylistById(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, fileId: Long, sortOrder: Int) {
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                fileId = fileId,
                sortOrder = sortOrder
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, fileId: Long) {
        dao.removeTrackFromPlaylist(playlistId, fileId)
    }

    suspend fun saveCalendarEvent(event: CalendarEventEntity) =
        if (event.id == 0L) dao.insertCalendarEvent(event) else { dao.updateCalendarEvent(event); event.id }
    suspend fun deleteCalendarEvent(event: CalendarEventEntity) = dao.deleteCalendarEvent(event)

    suspend fun saveNote(note: NoteEntity) =
        if (note.id == 0L) dao.insertNote(note) else { dao.updateNote(note); note.id }
    suspend fun deleteNote(note: NoteEntity) = dao.deleteNote(note)

    suspend fun saveAlarm(alarm: AlarmEntity) =
        if (alarm.id == 0L) dao.insertAlarm(alarm) else { dao.updateAlarm(alarm); alarm.id }
    suspend fun deleteAlarm(alarm: AlarmEntity) = dao.deleteAlarm(alarm)

    suspend fun addBookmark(bookmark: BookmarkEntity) = dao.insertBookmark(bookmark)
    suspend fun deleteBookmark(bookmark: BookmarkEntity) = dao.deleteBookmark(bookmark)
    suspend fun clearBookmarksFolder(folder: String) = dao.clearBookmarksFolder(folder)

    suspend fun insertBrowserDownload(download: BrowserDownloadEntity) = dao.insertBrowserDownload(download)
    suspend fun updateBrowserDownload(download: BrowserDownloadEntity) = dao.updateBrowserDownload(download)
    suspend fun deleteBrowserDownload(download: BrowserDownloadEntity) = dao.deleteBrowserDownload(download)
    suspend fun clearAllBrowserDownloads() = dao.clearAllBrowserDownloads()

    suspend fun installJ2meApp(app: J2meAppEntity) = dao.insertJ2meApp(app)
    suspend fun updateJ2meApp(app: J2meAppEntity) = dao.updateJ2meApp(app)
    suspend fun uninstallCustomJ2meApp(id: String) = dao.deleteCustomJ2meApp(id)
    suspend fun cleanupLegacyBuiltInApps() = dao.deleteLegacyBuiltInApps()
    suspend fun updateJ2meRms(id: String, rmsJson: String) = dao.updateJ2meRms(id, rmsJson)

    suspend fun setPermissionDecision(record: PermissionRecordEntity) = dao.upsertPermissionRecord(record)
    suspend fun resetPermissionsForApp(appId: String) = dao.resetPermissionsForApp(appId)
    suspend fun resetAllPermissions() = dao.resetAllPermissions()
    suspend fun logPermissionEvent(log: PermissionLogEntity) = dao.insertPermissionLog(log)
    suspend fun clearPermissionLogs() = dao.clearPermissionLogs()

    suspend fun setSetting(key: String, value: String) = dao.upsertSetting(SettingsEntity(key, value))
    suspend fun resetFactorySettings() {
        dao.clearSettings()
        dao.resetAllPermissions()
        dao.clearPermissionLogs()
    }

    suspend fun resetFactoryAll() {
        dao.clearSettings()
        dao.resetAllPermissions()
        dao.clearPermissionLogs()
        dao.clearContacts()
        dao.clearAllMessages()
        dao.clearAllCallLogs()
        dao.clearAllFiles()
        dao.clearAllCalendarEvents()
        dao.clearAllNotes()
        dao.clearAllAlarms()
        dao.clearAllBookmarks()
        dao.clearAllBrowserDownloads()
        dao.clearAllJ2meApps()
        dao.clearAllPlaylistTracks()
        dao.clearAllPlaylists()
        S40Database.seedDatabase(dao)
    }
}
