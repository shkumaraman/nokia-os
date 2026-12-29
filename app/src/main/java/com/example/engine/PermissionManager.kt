package com.example.engine

import com.example.data.PermissionLogEntity
import com.example.data.PermissionRecordEntity
import com.example.data.S40Repository
import java.util.Locale

enum class SandboxPermission(val id: String, val label: String, val description: String) {
    INTERNET("internet", "Network", "Connect to the internet"),
    FILE_ACCESS("file_access", "Files & media", "Read or write files on storage"),
    CAMERA("camera", "Camera", "Take photos or video"),
    MICROPHONE("microphone", "Microphone", "Record audio"),
    LOCATION("location", "Location", "Access device location"),
    CONTACTS("contacts", "Contacts", "Read contacts"),
    CALL_LOGS("call_logs", "Call logs", "Read call history"),
    PHONE("phone", "Phone", "Make and manage calls"),
    SMS("sms", "SMS & messages", "Send or read SMS messages"),
    CALENDAR("calendar", "Calendar", "Read or add calendar events"),
    BLUETOOTH("bluetooth", "Nearby devices", "Connect via Bluetooth"),
    SENSORS("sensors", "Sensors", "Access motion & device sensors"),
    VIBRATION("vibration", "Vibration", "Trigger handset vibration"),
    NOTIFICATIONS("notifications", "Notifications", "Show alerts and notifications"),
    MEDIA("media", "Media playback", "Play audio and media"),
    APP_STORAGE("app_storage", "App storage", "Save app data locally");

    companion object {
        fun fromId(id: String): SandboxPermission = entries.find { it.id == id } ?: APP_STORAGE
    }
}

/**
 * Nokia OS (S40) sandbox permission decisions:
 * - WHILE_USING: persistent allow while the app is open
 * - ONLY_THIS_TIME: session-only allow (expires when app closes)
 * - ASK_EVERY_TIME: prompt when the app requests a declared permission
 * - DONT_ALLOW: persistent deny
 */
enum class PermissionDecision(val id: String, val label: String) {
    ASK_EVERY_TIME("ASK_EVERY_TIME", "Ask every time"),
    ONLY_THIS_TIME("ONLY_THIS_TIME", "Only this time"),
    WHILE_USING("WHILE_USING", "Allow"),
    DONT_ALLOW("DONT_ALLOW", "Don't allow");

    fun nextCycle(): PermissionDecision = when (this) {
        ASK_EVERY_TIME -> WHILE_USING
        WHILE_USING -> DONT_ALLOW
        DONT_ALLOW -> ASK_EVERY_TIME
        ONLY_THIS_TIME -> ASK_EVERY_TIME
    }

    companion object {
        fun fromId(id: String): PermissionDecision = when (id) {
            "WHILE_USING", "ALWAYS_ALLOW", "ALLOW_RUNNING" -> WHILE_USING
            "ONLY_THIS_TIME", "ALLOW_ONCE" -> ONLY_THIS_TIME
            "DONT_ALLOW", "DENY" -> DONT_ALLOW
            else -> ASK_EVERY_TIME
        }
    }
}

data class PendingPermissionRequest(
    val appId: String,
    val appName: String,
    val permission: SandboxPermission,
    val reason: String,
    val onResult: (Boolean) -> Unit
)

class PermissionManager(private val repository: S40Repository) {
    private val sessionAllowed = mutableSetOf<Pair<String, String>>()

    fun clearSessionForApp(appId: String) {
        sessionAllowed.removeAll { it.first == appId }
    }

    fun clearAllSessions() {
        sessionAllowed.clear()
    }

    fun checkCurrentDecision(
        appId: String,
        permission: SandboxPermission,
        records: List<PermissionRecordEntity>
    ): PermissionDecision {
        val key = appId to permission.id
        if (key in sessionAllowed) return PermissionDecision.ONLY_THIS_TIME
        val rec = records.find { it.appId == appId && it.permission == permission.id }
        return PermissionDecision.fromId(rec?.decision ?: PermissionDecision.ASK_EVERY_TIME.id)
    }

    suspend fun recordDecision(
        appId: String,
        appName: String,
        permission: SandboxPermission,
        decision: PermissionDecision
    ) {
        val key = appId to permission.id
        when (decision) {
            PermissionDecision.ONLY_THIS_TIME -> {
                // Session-only grant: stays in memory until app closes; DB stays ASK_EVERY_TIME
                sessionAllowed.add(key)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.ASK_EVERY_TIME.id)
                )
            }
            PermissionDecision.WHILE_USING -> {
                sessionAllowed.remove(key)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.WHILE_USING.id)
                )
            }
            PermissionDecision.DONT_ALLOW -> {
                sessionAllowed.remove(key)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.DONT_ALLOW.id)
                )
            }
            PermissionDecision.ASK_EVERY_TIME -> {
                sessionAllowed.remove(key)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.ASK_EVERY_TIME.id)
                )
            }
        }
        repository.logPermissionEvent(
            PermissionLogEntity(
                appId = appId,
                appName = appName,
                permission = permission.label,
                decision = decision.label
            )
        )
    }

    companion object {
        /**
         * Returns true for sensitive hardware permissions that offer a one-time grant ("Only this time").
         */
        fun supportsOneTime(permission: SandboxPermission): Boolean =
            permission == SandboxPermission.CAMERA ||
                permission == SandboxPermission.MICROPHONE ||
                permission == SandboxPermission.LOCATION

        /**
         * Nokia OS (S40) permission prompt options:
         * - Ongoing sensitive hardware permissions (Camera, Microphone, Location) show 3 options:
         *   While using the app / Only this time / Don't allow.
         * - Other permissions show 2 clean options: Allow / Don't allow.
         */
        fun promptChoicesFor(permission: SandboxPermission): List<Pair<PermissionDecision, String>> =
            if (supportsOneTime(permission)) {
                listOf(
                    PermissionDecision.WHILE_USING to "While using the app",
                    PermissionDecision.ONLY_THIS_TIME to "Only this time",
                    PermissionDecision.DONT_ALLOW to "Don't allow"
                )
            } else {
                listOf(
                    PermissionDecision.WHILE_USING to "Allow",
                    PermissionDecision.DONT_ALLOW to "Don't allow"
                )
            }

        /**
         * Maps a single J2ME/MIDP permission token (e.g. `javax.microedition.io.Connector.http`)
         * to a [SandboxPermission], or null if unrecognized.
         */
        fun mapMidpPermissionToken(rawToken: String): SandboxPermission? {
            val t = rawToken.trim().lowercase(Locale.US)
            if (t.isEmpty()) return null
            return when {
                t.contains("http") || t.contains("https") || t.contains("socket") ||
                    t.contains("ssl") || t.contains("datagram") ||
                    t.contains("internet") || t.contains("network") ->
                    SandboxPermission.INTERNET
                t.contains("connector.file") || t.contains("file.read") ||
                    t.contains("file.write") || t.contains("file_access") ||
                    t.contains("fileconnection") || t.contains("filesystemregistry") ->
                    SandboxPermission.FILE_ACCESS
                t.contains("videocontrol") || t.contains("getsnapshot") ||
                    t.contains("capture://video") || t.contains("capture://image") || t.contains("camera") ->
                    SandboxPermission.CAMERA
                t.contains("recordcontrol") || t.contains("capture://audio") ||
                    t.contains("microphone") || t.contains("audio_record") ->
                    SandboxPermission.MICROPHONE
                t.contains("location") || t.contains("lbs") ->
                    SandboxPermission.LOCATION
                t.contains("calllog") || t.contains("call_log") ||
                    t.contains("call.history") || t.contains("callhistory") ->
                    SandboxPermission.CALL_LOGS
                t.contains("pim.event") || t.contains("pim.todo") || t.contains("calendar") ->
                    SandboxPermission.CALENDAR
                t.contains("pim.contact") || t.contains("contacts") ->
                    SandboxPermission.CONTACTS
                t.contains("sms") || t.contains("mms") || t.contains("messaging") ->
                    SandboxPermission.SMS
                t.contains("telephony") || t.contains("phone") || t.contains("dial") ||
                    t == "call" || t.endsWith(".call") ->
                    SandboxPermission.PHONE
                t.contains("bluetooth") || t.contains("btspp") || t.contains("btl2cap") ->
                    SandboxPermission.BLUETOOTH
                t.contains("sensor") || t.contains("accelerometer") || t.contains("gyro") ->
                    SandboxPermission.SENSORS
                t.contains("vibrat") ->
                    SandboxPermission.VIBRATION
                t.contains("pushregistry") || t.contains("notification") ->
                    SandboxPermission.NOTIFICATIONS
                t.contains("media") || t.contains("player") ->
                    SandboxPermission.MEDIA
                t.contains("rms") || t.contains("app_storage") || t.contains("recordstore") ->
                    SandboxPermission.APP_STORAGE
                else -> null
            }
        }

        /**
         * Strictly parse ONLY permissions declared by the app in its JAD / MANIFEST.MF
         * (`MIDlet-Permissions` and `MIDlet-Permissions-Opt`).
         * Apps that declare none return an empty list — undeclared capabilities are strictly blocked.
         */
        fun declaredPermissionsFromManifest(rawManifest: String): List<SandboxPermission> {
            if (rawManifest.isBlank()) return emptyList()
            val unfolded = rawManifest
                .replace("\r\n ", "")
                .replace("\n ", "")
            val tokens = mutableListOf<String>()
            unfolded.lines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) return@forEach
                val key = line.substring(0, idx).trim()
                if (
                    key.equals("MIDlet-Permissions", ignoreCase = true) ||
                    key.equals("MIDlet-Permissions-Opt", ignoreCase = true)
                ) {
                    val value = line.substring(idx + 1).trim()
                    if (value.isNotEmpty()) {
                        value.split(',').forEach { part ->
                            val clean = part.trim().lowercase(Locale.US)
                            if (clean.isNotEmpty()) tokens.add(clean)
                        }
                    }
                }
            }
            if (tokens.isEmpty()) return emptyList()

            val mapped = linkedSetOf<SandboxPermission>()
            tokens.forEach { t ->
                mapMidpPermissionToken(t)?.let { mapped.add(it) }
            }
            return mapped.toList()
        }
    }
}
