package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

data class ContactPhoneEntry(
    val type: String = "Mobile", // Mobile, Work, Home
    val number: String = ""
)

object ContactPhoneUtils {
    val NUMBER_TYPES = listOf("Mobile", "Work", "Home")
    val GROUP_OPTIONS = listOf("None", "Family", "Friends", "Work")
    const val MAX_PHONE_NUMBERS = 5
    const val MAX_SIM_NUMBERS = 1

    fun maxNumbersForStorage(storage: String): Int =
        if (storage.equals("SIM", ignoreCase = true)) MAX_SIM_NUMBERS else MAX_PHONE_NUMBERS

    fun nextType(cur: String): String {
        val idx = NUMBER_TYPES.indexOfFirst { it.equals(cur, ignoreCase = true) }
        return if (idx < 0) NUMBER_TYPES[0] else NUMBER_TYPES[(idx + 1) % NUMBER_TYPES.size]
    }

    fun nextUnusedType(existing: List<ContactPhoneEntry>): String {
        val used = existing.map { it.type }.toSet()
        return NUMBER_TYPES.firstOrNull { it !in used } ?: "Mobile"
    }

    fun encode(entries: List<ContactPhoneEntry>): String {
        val cleaned = entries.map {
            ContactPhoneEntry(
                type = NUMBER_TYPES.firstOrNull { t -> t.equals(it.type, ignoreCase = true) } ?: "Mobile",
                number = it.number.trim()
            )
        }.filter { it.number.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        val arr = org.json.JSONArray()
        for (e in cleaned) {
            val obj = org.json.JSONObject()
            obj.put("t", e.type)
            obj.put("n", e.number)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(json: String, fallbackPhone: String = "", fallbackPhone2: String = ""): List<ContactPhoneEntry> {
        if (json.isNotBlank()) {
            val parsed = runCatching {
                val arr = org.json.JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val num = obj.optString("n").trim()
                        if (num.isNotEmpty()) {
                            val rawType = obj.optString("t", "Mobile")
                            val t = NUMBER_TYPES.firstOrNull { it.equals(rawType, ignoreCase = true) } ?: "Mobile"
                            add(ContactPhoneEntry(type = t, number = num))
                        }
                    }
                }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        return buildList {
            if (fallbackPhone.isNotBlank()) add(ContactPhoneEntry("Mobile", fallbackPhone.trim()))
            if (fallbackPhone2.isNotBlank()) add(ContactPhoneEntry("Work", fallbackPhone2.trim()))
        }
    }
}

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val phone2: String = "",
    val email: String = "",
    val groupName: String = "None",
    val speedDialKey: Int? = null,
    val storage: String = "Phone", // Phone or SIM
    val extraPhonesJson: String = ""
) {
    fun allNumbers(): List<ContactPhoneEntry> =
        ContactPhoneUtils.decode(extraPhonesJson, phone, phone2)

    fun matchesQuery(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return name.contains(q, ignoreCase = true) || allNumbers().any { it.number.contains(q) }
    }
}

data class MessageAttachmentEntry(
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeKb: Int,
    val compressed: Boolean = false
)

data class RecipientDeliveryStatus(
    val number: String,
    val displayName: String = "",
    val status: String = "Pending", // Pending, Sent, Delivered, Failed
    val errorReason: String = ""
) {
    val label: String get() = displayName.ifBlank { number }
}

data class ParsedRecipient(
    val number: String,
    val displayName: String = ""
) {
    val displayText: String get() = displayName.ifBlank { number }
}

object MessageMetaUtils {
    const val MAX_RECIPIENTS = 10

    fun normalizeNumber(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        return if (digits.isNotEmpty()) (if (hasPlus) "+$digits" else digits) else trimmed.lowercase()
    }

    /**
     * Parses comma-separated recipients (names or numbers), resolves matching contacts,
     * removes duplicates by normalized number/email, and caps at [MAX_RECIPIENTS].
     */
    fun parseUniqueRecipients(
        raw: String,
        contacts: List<ContactEntity> = emptyList(),
        maxCount: Int = MAX_RECIPIENTS
    ): List<ParsedRecipient> {
        if (raw.isBlank()) return emptyList()
        val tokens = raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val seen = LinkedHashSet<String>()
        val result = ArrayList<ParsedRecipient>()
        for (token in tokens) {
            if (result.size >= maxCount) break
            // Support "Name (number)" format if present
            val parenMatch = Regex("^(.+?)\\s*\\(([^)]+)\\)$").matchEntire(token)
            val candidateName = parenMatch?.groupValues?.get(1)?.trim().orEmpty()
            val candidateVal = parenMatch?.groupValues?.get(2)?.trim().orEmpty().ifBlank { token }

            val matched = contacts.firstOrNull { c ->
                c.name.equals(token, ignoreCase = true) ||
                    c.allNumbers().any { normalizeNumber(it.number) == normalizeNumber(candidateVal) } ||
                    (c.email.isNotBlank() && c.email.equals(candidateVal, ignoreCase = true))
            }
            val number = when {
                matched != null && token.equals(matched.name, ignoreCase = true) ->
                    matched.allNumbers().firstOrNull()?.number.orEmpty().ifBlank { token }
                else -> candidateVal
            }
            val displayName = when {
                candidateName.isNotBlank() -> candidateName
                matched != null -> matched.name
                else -> ""
            }
            val key = if (number.contains("@")) number.lowercase() else normalizeNumber(number)
            if (key.isEmpty() || !seen.add(key)) continue
            result.add(ParsedRecipient(number = number, displayName = displayName))
        }
        return result
    }

    fun formatRecipientCount(count: Int): String = when {
        count <= 0 -> ""
        count == 1 -> "1 recipient"
        else -> "$count recipients"
    }

    fun encodeAttachments(list: List<MessageAttachmentEntry>): String {
        if (list.isEmpty()) return ""
        return try {
            val arr = org.json.JSONArray()
            list.forEach { item ->
                val obj = org.json.JSONObject()
                obj.put("path", item.path)
                obj.put("name", item.name)
                obj.put("mime", item.mimeType)
                obj.put("sizeKb", item.sizeKb.coerceAtLeast(1))
                obj.put("compressed", item.compressed)
                arr.put(obj)
            }
            arr.toString()
        } catch (_: Throwable) {
            ""
        }
    }

    fun decodeAttachments(
        json: String,
        fallbackPath: String = "",
        fallbackName: String = "",
        fallbackMime: String = "",
        fallbackSizeKb: Int = 0
    ): List<MessageAttachmentEntry> {
        if (json.isNotBlank()) {
            try {
                val arr = org.json.JSONArray(json)
                val out = ArrayList<MessageAttachmentEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    val path = obj.optString("path", "").trim()
                    if (name.isEmpty() && path.isEmpty()) continue
                    out.add(
                        MessageAttachmentEntry(
                            path = path,
                            name = name.ifBlank { "attachment" },
                            mimeType = obj.optString("mime", "application/octet-stream"),
                            sizeKb = obj.optInt("sizeKb", 1).coerceAtLeast(1),
                            compressed = obj.optBoolean("compressed", false)
                        )
                    )
                }
                if (out.isNotEmpty()) return out
            } catch (_: Throwable) {
                // Fall through to legacy single attachment fields
            }
        }
        return if (fallbackName.isNotBlank() || fallbackPath.isNotBlank()) {
            listOf(
                MessageAttachmentEntry(
                    path = fallbackPath,
                    name = fallbackName.ifBlank { "attachment" },
                    mimeType = fallbackMime.ifBlank { "application/octet-stream" },
                    sizeKb = fallbackSizeKb.coerceAtLeast(1),
                    compressed = false
                )
            )
        } else {
            emptyList()
        }
    }

    fun encodeRecipientStatuses(list: List<RecipientDeliveryStatus>): String {
        if (list.isEmpty()) return ""
        return try {
            val arr = org.json.JSONArray()
            list.forEach { item ->
                val obj = org.json.JSONObject()
                obj.put("number", item.number)
                obj.put("name", item.displayName)
                obj.put("status", item.status)
                obj.put("error", item.errorReason)
                arr.put(obj)
            }
            arr.toString()
        } catch (_: Throwable) {
            ""
        }
    }

    fun decodeRecipientStatuses(json: String): List<RecipientDeliveryStatus> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(json)
            val out = ArrayList<RecipientDeliveryStatus>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val number = obj.optString("number", "").trim()
                if (number.isEmpty()) continue
                out.add(
                    RecipientDeliveryStatus(
                        number = number,
                        displayName = obj.optString("name", ""),
                        status = obj.optString("status", "Pending"),
                        errorReason = obj.optString("error", "")
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }
}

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
    val simSlot: String = "",
    val attachmentsJson: String = "",
    val recipientStatusesJson: String = ""
) {
    fun allAttachments(): List<MessageAttachmentEntry> =
        MessageMetaUtils.decodeAttachments(attachmentsJson, attachmentPath, attachmentName, attachmentMime, attachmentSizeKb)

    fun allRecipientStatuses(): List<RecipientDeliveryStatus> =
        MessageMetaUtils.decodeRecipientStatuses(recipientStatusesJson)

    fun failedRecipientStatuses(): List<RecipientDeliveryStatus> =
        allRecipientStatuses().filter { it.status.startsWith("Failed", ignoreCase = true) }
}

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
    val ringtone: String = "Nokia Tune",
    val repeatDaysMask: Int = 0,
    val vibrate: Boolean = true
) {
    companion object {
        const val MASK_NONE = 0
        const val MASK_WEEKDAYS = 0x1F // Mon..Fri (bits 0..4)
        const val MASK_WEEKENDS = 0x60 // Sat..Sun (bits 5..6)
        const val MASK_DAILY = 0x7F    // All 7 days (bits 0..6)

        val DAY_NAMES = listOf(
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
        )
        val DAY_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

        fun dayIndexFromCalendar(calDayOfWeek: Int): Int = when (calDayOfWeek) {
            java.util.Calendar.MONDAY -> 0
            java.util.Calendar.TUESDAY -> 1
            java.util.Calendar.WEDNESDAY -> 2
            java.util.Calendar.THURSDAY -> 3
            java.util.Calendar.FRIDAY -> 4
            java.util.Calendar.SATURDAY -> 5
            else -> 6
        }
    }

    fun effectiveRepeatMask(): Int {
        val clean = repeatDaysMask and MASK_DAILY
        return if (clean != 0) clean else if (repeatDaily) MASK_DAILY else MASK_NONE
    }

    fun isOnce(): Boolean = effectiveRepeatMask() == MASK_NONE

    fun hasDay(dayIndexMon0: Int): Boolean {
        if (dayIndexMon0 !in 0..6) return false
        return (effectiveRepeatMask() and (1 shl dayIndexMon0)) != 0
    }

    fun matchesCalendarDay(calDayOfWeek: Int): Boolean {
        val mask = effectiveRepeatMask()
        return mask == MASK_NONE || (mask and (1 shl dayIndexFromCalendar(calDayOfWeek))) != 0
    }

    fun withRepeatMask(mask: Int): AlarmEntity {
        val clean = mask and MASK_DAILY
        return copy(repeatDaily = clean != 0, repeatDaysMask = clean)
    }

    fun toggleRepeatDay(dayIndexMon0: Int): AlarmEntity {
        if (dayIndexMon0 !in 0..6) return this
        val next = effectiveRepeatMask() xor (1 shl dayIndexMon0)
        return withRepeatMask(next)
    }

    fun repeatSummary(): String = when (val mask = effectiveRepeatMask()) {
        MASK_NONE -> "Once"
        MASK_DAILY -> "Daily"
        MASK_WEEKDAYS -> "Mon-Fri"
        MASK_WEEKENDS -> "Sat-Sun"
        else -> {
            val days = (0..6).filter { (mask and (1 shl it)) != 0 }.map { DAY_SHORT[it] }
            if (days.size <= 3) days.joinToString(",") else "${days.size} days"
        }
    }
}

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

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "fileId"])
data class PlaylistTrackEntity(
    val playlistId: Long,
    val fileId: Long,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)
