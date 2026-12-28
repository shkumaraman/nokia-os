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
    CONTACTS("contacts", "Contacts", "Read contacts"),
    LOCATION("location", "Location", "Access device location"),
    BLUETOOTH("bluetooth", "Nearby devices", "Connect via Bluetooth"),
    VIBRATION("vibration", "Vibration", "Trigger handset vibration"),
    NOTIFICATIONS("notifications", "Notifications", "Show alerts and notifications"),
    MEDIA("media", "Media playback", "Play audio and media"),
    APP_STORAGE("app_storage", "App storage", "Save app data locally");

    companion object {
        fun fromId(id: String): SandboxPermission = entries.find { it.id == id } ?: APP_STORAGE
    }
}

/**
 * Android 16-aligned permission decisions:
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
                when {
                    t.contains("http") || t.contains("https") || t.contains("socket") ||
                        t.contains("ssl") || t.contains("internet") || t.contains("network") ->
                        mapped.add(SandboxPermission.INTERNET)
                    t.contains("connector.file") || t.contains("file.read") ||
                        t.contains("file.write") || t.contains("file_access") ->
                        mapped.add(SandboxPermission.FILE_ACCESS)
                    t.contains("videocontrol") || t.contains("getsnapshot") ||
                        t.contains("capture://video") || t.contains("camera") ->
                        mapped.add(SandboxPermission.CAMERA)
                    t.contains("recordcontrol") || t.contains("capture://audio") ||
                        t.contains("microphone") || t.contains("audio_record") ->
                        mapped.add(SandboxPermission.MICROPHONE)
                    t.contains("pim.contact") || t.contains("contacts") ->
                        mapped.add(SandboxPermission.CONTACTS)
                    t.contains("location") || t.contains("lbs") ->
                        mapped.add(SandboxPermission.LOCATION)
                    t.contains("bluetooth") || t.contains("btspp") || t.contains("btl2cap") ->
                        mapped.add(SandboxPermission.BLUETOOTH)
                    t.contains("vibrat") ->
                        mapped.add(SandboxPermission.VIBRATION)
                    t.contains("pushregistry") || t.contains("notification") || t.contains("sms") ->
                        mapped.add(SandboxPermission.NOTIFICATIONS)
                    t.contains("media") || t.contains("player") ->
                        mapped.add(SandboxPermission.MEDIA)
                    t.contains("rms") || t.contains("app_storage") || t.contains("recordstore") ->
                        mapped.add(SandboxPermission.APP_STORAGE)
                }
            }
            return mapped.toList()
        }
    }
}
