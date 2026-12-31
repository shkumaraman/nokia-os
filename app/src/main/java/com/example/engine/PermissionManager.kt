package com.example.engine

import com.example.data.PermissionLogEntity
import com.example.data.PermissionRecordEntity
import com.example.data.S40Repository
import com.example.nativeos.NokiaNativeBridge

enum class SandboxPermission(val id: String, val label: String, val description: String) {
    INTERNET("internet", "Network", "Connect to the internet"),
    FILE_ACCESS("file_access", "Files", "Read or write general files and folders"),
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
    MEDIA("media", "Media", "Access images, videos and audio"),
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

    fun nextCycle(): PermissionDecision {
        val nextId = NokiaNativeBridge.permNextDecision(ordinal)
        return entries.getOrElse(nextId) { ASK_EVERY_TIME }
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

    fun clearSessionForApp(appId: String) {
        NokiaNativeBridge.permClearSessionForApp(appId)
    }

    fun clearAllSessions() {
        NokiaNativeBridge.permClearAllSessions()
    }

    fun checkCurrentDecision(
        appId: String,
        permission: SandboxPermission,
        records: List<PermissionRecordEntity>
    ): PermissionDecision {
        if (NokiaNativeBridge.permHasSessionGrant(appId, permission.ordinal)) {
            return PermissionDecision.ONLY_THIS_TIME
        }
        val rec = records.find { it.appId == appId && it.permission == permission.id }
        return PermissionDecision.fromId(rec?.decision ?: PermissionDecision.ASK_EVERY_TIME.id)
    }

    suspend fun recordDecision(
        appId: String,
        appName: String,
        permission: SandboxPermission,
        decision: PermissionDecision
    ) {
        when (decision) {
            PermissionDecision.ONLY_THIS_TIME -> {
                // Session-only grant: stays in Nokia OS core memory until app closes; DB stays ASK_EVERY_TIME
                NokiaNativeBridge.permSetSessionGrant(appId, permission.ordinal, true)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.ASK_EVERY_TIME.id)
                )
            }
            PermissionDecision.WHILE_USING -> {
                NokiaNativeBridge.permSetSessionGrant(appId, permission.ordinal, false)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.WHILE_USING.id)
                )
            }
            PermissionDecision.DONT_ALLOW -> {
                NokiaNativeBridge.permSetSessionGrant(appId, permission.ordinal, false)
                repository.setPermissionDecision(
                    PermissionRecordEntity(appId, permission.id, PermissionDecision.DONT_ALLOW.id)
                )
            }
            PermissionDecision.ASK_EVERY_TIME -> {
                NokiaNativeBridge.permSetSessionGrant(appId, permission.ordinal, false)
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
            NokiaNativeBridge.permSupportsOneTime(permission.ordinal)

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
            val id = NokiaNativeBridge.permMapToken(rawToken)
            return if (id in SandboxPermission.entries.indices) SandboxPermission.entries[id] else null
        }

        /**
         * Strictly parse ONLY permissions declared by the app in its JAD / MANIFEST.MF
         * (`MIDlet-Permissions` and `MIDlet-Permissions-Opt`).
         * Apps that declare none return an empty list — undeclared capabilities are strictly blocked.
         */
        fun declaredPermissionsFromManifest(rawManifest: String): List<SandboxPermission> {
            val ids = NokiaNativeBridge.permDeclaredFromManifest(rawManifest)
            if (ids.isEmpty()) return emptyList()
            return buildList(ids.size) {
                for (id in ids) {
                    if (id in SandboxPermission.entries.indices) add(SandboxPermission.entries[id])
                }
            }
        }
    }
}
