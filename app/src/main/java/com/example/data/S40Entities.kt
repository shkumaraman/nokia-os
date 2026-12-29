package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val phone2: String = "",
    val email: String = "",
    val groupName: String = "Family",
    val speedDialKey: Int? = null,
    val storage: String = "Phone" // Phone or SIM
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folder: String, // INBOX, SENT, DRAFTS, OUTBOX, SAVED, SIM, AUDIO, EMAIL, FLASH, IM
    val senderOrRecipient: String,
    val subject: String = "",
    val body: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val type: String = "SMS", // SMS, MMS, EMAIL, AUDIO, FLASH, IM
    val attachmentPath: String = "",
    val attachmentName: String = "",
    val attachmentMime: String = "",
    val attachmentSizeKb: Int = 0,
    val deliveryStatus: String = "Delivered", // Sent, Delivered, Pending, Failed: ..., Draft, Saved, Received
    val simSlot: String = ""
)

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val number: String,
    val type: String, // MISSED, RECEIVED, DIALLED
    val timestamp: Long = System.currentTimeMillis(),
    val durationSeconds: Int = 0
)

@Entity(tableName = "files")
data class FileItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val folder: String, // Images, Videos, Music, Recordings, Themes, Graphics, Tones
    val storage: String = "Phone", // Phone or MemoryCard
    val mimeType: String = "image/jpeg",
    val sizeKb: Int = 42,
    val resourceKey: String = "",
    val contentText: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "calendar_events")
data class CalendarEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val dateIso: String, // yyyy-MM-dd
    val timeHm: String = "09:00",
    val type: String = "Reminder", // Reminder, Meeting, Birthday, Call, ToDo
    val isDone: Boolean = false
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "Alarm",
    val timeHm: String = "07:00",
    val isEnabled: Boolean = false,
    val repeatDaily: Boolean = true,
    val ringtone: String = "Nokia Tune"
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val folder: String = "Bookmarks", // Bookmarks, History, SavedPages
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_downloads")
data class BrowserDownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val url: String,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val progressPercent: Int = 0,
    val status: String = "DOWNLOADING", // DOWNLOADING, COMPLETED, FAILED
    val localPath: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "j2me_apps")
data class J2meAppEntity(
    @PrimaryKey val id: String,
    val name: String,
    val vendor: String,
    val version: String,
    val jarName: String,
    val jadMeta: String,
    val sizeKb: Int,
    val description: String,
    val midletClass: String,
    val category: String = "Games", // Games, Collection, Java
    val isBuiltIn: Boolean = true,
    val isInstalled: Boolean = true,
    val rmsJson: String = "{}"
)

@Entity(tableName = "permission_records", primaryKeys = ["appId", "permission"])
data class PermissionRecordEntity(
    val appId: String,
    val permission: String,
    val decision: String, // PROMPT, ALLOW_ONCE, ALLOW_RUNNING, ALWAYS_ALLOW, DENY
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "permission_logs")
data class PermissionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appId: String,
    val appName: String,
    val permission: String,
    val decision: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val key: String,
    val value: String
)
