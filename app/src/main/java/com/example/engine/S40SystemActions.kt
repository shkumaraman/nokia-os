package com.example.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

enum class DeviceSimStatus {
    READY,
    NO_SIM,
    PIN_LOCKED,
    PUK_LOCKED,
    NO_CELLULAR
}

data class DeviceSimInfo(
    val status: DeviceSimStatus,
    val operatorLabel: String = ""
) {
    val hasReadySim: Boolean
        get() = status == DeviceSimStatus.READY
}

data class DeviceStorageStats(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Zero-permission real OS actions and storage/SIM telemetry helpers.
 * Never fabricates toggles or hardware numbers; delegates protected system controls
 * directly to the device settings screen.
 */
object S40SystemActions {

    @VisibleForTesting
    internal var testSimOverride: DeviceSimInfo? = null

    fun readDeviceSimInfo(context: Context): DeviceSimInfo {
        testSimOverride?.let { return it }
        return try {
            val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (!hasTelephony || tm == null) {
                return DeviceSimInfo(DeviceSimStatus.NO_CELLULAR, "No SIM")
            }
            when (tm.simState) {
                TelephonyManager.SIM_STATE_READY -> {
                    val op = runCatching {
                        tm.networkOperatorName.ifBlank { tm.simOperatorName }
                    }.getOrDefault("").trim()
                    DeviceSimInfo(DeviceSimStatus.READY, op)
                }
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> {
                    DeviceSimInfo(DeviceSimStatus.PUK_LOCKED, "PUK required")
                }
                TelephonyManager.SIM_STATE_PIN_REQUIRED,
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> {
                    DeviceSimInfo(DeviceSimStatus.PIN_LOCKED, "SIM locked")
                }
                else -> {
                    DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
                }
            }
        } catch (_: Exception) {
            DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
        }
    }

    fun openBluetoothSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openTetherOrHotspotSettings(context: Context): Boolean {
        val tetherComponent = Intent().apply {
            component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
        }
        return launchFirstAvailable(
            context,
            tetherComponent,
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openMobileDataSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_DATA_USAGE_SETTINGS),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openWirelessSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openStorageSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun shareLocalFile(context: Context, file: File, mimeType: String): Boolean {
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun readDeviceStorageStats(): DeviceStorageStats {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(0L)
            val free = stat.availableBytes.coerceAtLeast(0L)
            val used = (total - free).coerceAtLeast(0L)
            DeviceStorageStats(totalBytes = total, freeBytes = free, usedBytes = used)
        } catch (_: Exception) {
            DeviceStorageStats(0L, 0L, 0L)
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L ->
                String.format(Locale.US, "%.1f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L ->
                String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L ->
                "${safe / 1024L} KB"
            else -> "$safe B"
        }
    }

    private fun launchFirstAvailable(context: Context, vararg intents: Intent): Boolean {
        for (raw in intents) {
            val intent = Intent(raw).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            val resolved = runCatching { intent.resolveActivity(context.packageManager) }.getOrNull()
            if (resolved != null) {
                if (runCatching { context.startActivity(intent) }.isSuccess) {
                    return true
                }
            }
        }
        return false
    }
}
