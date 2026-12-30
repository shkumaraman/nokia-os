package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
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
    val operatorLabel: String = "",
    val isAirplaneMode: Boolean = false,
    val hasStkApp: Boolean = false,
    val sim1Ready: Boolean = (status == DeviceSimStatus.READY && !isAirplaneMode),
    val sim2Ready: Boolean = false,
    val sim1Label: String = operatorLabel,
    val sim2Label: String = ""
) {
    val hasReadySim: Boolean
        get() = !isAirplaneMode && (sim1Ready || sim2Ready || status == DeviceSimStatus.READY)
    val activeSimCount: Int
        get() = if (isAirplaneMode) 0 else (if (sim1Ready) 1 else 0) + (if (sim2Ready) 1 else 0)
}

data class DeviceRadioState(
    val isAirplaneMode: Boolean = false,
    val signalBars: Int = 0, // real OS signal level 0..4 (0 when no SIM / airplane / unavailable)
    val networkLabel: String = "", // real OS network type ("5G","4G","3G","E","G","Wi-Fi", or "" if unavailable)
    val hasCellularData: Boolean = false,
    val hasWifi: Boolean = false,
    val batteryPercent: Int = -1, // -1 if unavailable
    val batteryBars: Int = 0, // 0..4
    val isCharging: Boolean = false,
    val isOsPowerSaveMode: Boolean = false
)

data class DeviceUsbState(
    val isConnected: Boolean = false,
    val isDataCableConnected: Boolean = false,
    val isChargingViaUsb: Boolean = false,
    val isMtpActive: Boolean = false,
    val isPtpActive: Boolean = false,
    val isAdbActive: Boolean = false
) {
    val activeFunctionLabel: String
        get() = when {
            isMtpActive -> "File transfer (MTP)"
            isPtpActive -> "Photo transfer (PTP)"
            isDataCableConnected -> "Connected to PC"
            isChargingViaUsb -> "USB charging"
            else -> "Not connected"
        }
}

data class DeviceStorageStats(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DeviceStorageVolume(
    val id: String,
    val label: String,
    val rootDir: File,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Zero-permission real OS actions and storage/SIM/radio/battery telemetry helpers.
 * Never fabricates signal bars, 3G badges, battery level, or carrier labels.
 */
object S40SystemActions {

    @VisibleForTesting
    internal var testSimOverride: DeviceSimInfo? = null

    @VisibleForTesting
    internal var testUsbOverride: DeviceUsbState? = null

    const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"

    fun isDeviceAirplaneModeOn(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
    }

    fun hasCarrierStkApp(context: Context): Boolean {
        return runCatching {
            val pm = context.packageManager
            pm.getLaunchIntentForPackage("com.android.stk") != null ||
                pm.getLaunchIntentForPackage("com.android.stk2") != null
        }.getOrDefault(false)
    }

    fun openRealSimToolkit(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            val intent = pm.getLaunchIntentForPackage("com.android.stk")
                ?: pm.getLaunchIntentForPackage("com.android.stk2")
                ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun readDeviceSimInfo(context: Context): DeviceSimInfo {
        testSimOverride?.let { return it }
        val airplane = isDeviceAirplaneModeOn(context)
        val hasStk = hasCarrierStkApp(context)
        return try {
            val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (!hasTelephony || tm == null) {
                return DeviceSimInfo(DeviceSimStatus.NO_CELLULAR, "No SIM", isAirplaneMode = airplane, hasStkApp = false)
            }
            when (tm.simState) {
                TelephonyManager.SIM_STATE_READY -> {
                    val op = runCatching {
                        tm.networkOperatorName.ifBlank { tm.simOperatorName }
                    }.getOrDefault("").trim()
                    var s1Ready = !airplane
                    var s2Ready = false
                    var s1Label = op
                    var s2Label = ""
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val slot0Ready = runCatching { tm.getSimState(0) == TelephonyManager.SIM_STATE_READY }.getOrDefault(s1Ready)
                        val slot1Ready = runCatching { tm.getSimState(1) == TelephonyManager.SIM_STATE_READY }.getOrDefault(false)
                        if (slot0Ready || slot1Ready) {
                            s1Ready = !airplane && slot0Ready
                            s2Ready = !airplane && slot1Ready
                        }
                    }
                    val activeSubs = readActiveSubscriptionsSafely(context)
                    if (activeSubs.isNotEmpty()) {
                        val slot0 = activeSubs.find { it.simSlotIndex == 0 } ?: activeSubs.getOrNull(0)
                        val slot1 = activeSubs.find { it.simSlotIndex == 1 && it != slot0 }
                            ?: activeSubs.getOrNull(1)
                        s1Ready = !airplane && slot0 != null
                        s2Ready = !airplane && slot1 != null
                        s1Label = slot0?.let { sub ->
                            (sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                                ?: sub.carrierName?.toString().orEmpty()).trim()
                        }.orEmpty().ifBlank { op }
                        s2Label = slot1?.let { sub ->
                            (sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                                ?: sub.carrierName?.toString().orEmpty()).trim()
                        }.orEmpty()
                    }
                    DeviceSimInfo(
                        status = DeviceSimStatus.READY,
                        operatorLabel = s1Label.ifBlank { op },
                        isAirplaneMode = airplane,
                        hasStkApp = hasStk,
                        sim1Ready = s1Ready,
                        sim2Ready = s2Ready,
                        sim1Label = s1Label,
                        sim2Label = s2Label
                    )
                }
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> {
                    DeviceSimInfo(DeviceSimStatus.PUK_LOCKED, "PUK required", isAirplaneMode = airplane, hasStkApp = hasStk)
                }
                TelephonyManager.SIM_STATE_PIN_REQUIRED,
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> {
                    DeviceSimInfo(DeviceSimStatus.PIN_LOCKED, "SIM locked", isAirplaneMode = airplane, hasStkApp = hasStk)
                }
                else -> {
                    DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM", isAirplaneMode = airplane, hasStkApp = false)
                }
            }
        } catch (_: Exception) {
            DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM", isAirplaneMode = airplane, hasStkApp = false)
        }
    }

    fun readDeviceRadioState(context: Context, simInfo: DeviceSimInfo): DeviceRadioState {
        val airplane = simInfo.isAirplaneMode || isDeviceAirplaneModeOn(context)
        val osPowerSave = isOsBatterySaverOn(context)

        // Real OS battery level & charging state via sticky ACTION_BATTERY_CHANGED
        var batteryPct = -1
        var batteryBars = 0
        var charging = false
        runCatching {
            val bIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (bIntent != null) {
                val level = bIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = bIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) {
                    batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
                    batteryBars = when {
                        batteryPct >= 80 -> 4
                        batteryPct >= 55 -> 3
                        batteryPct >= 30 -> 2
                        batteryPct >= 10 -> 1
                        else -> 0
                    }
                }
                val status = bIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }

        // Real connectivity (Wi-Fi / Cellular) using ACCESS_NETWORK_STATE
        var hasWifi = false
        var hasCellData = false
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            val caps = if (net != null) cm.getNetworkCapabilities(net) else null
            if (caps != null) {
                hasWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                hasCellData = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            }
        }

        if (airplane || !simInfo.hasReadySim) {
            return DeviceRadioState(
                isAirplaneMode = airplane,
                signalBars = 0,
                networkLabel = if (hasWifi) "Wi-Fi" else "",
                hasCellularData = false,
                hasWifi = hasWifi,
                batteryPercent = batteryPct,
                batteryBars = batteryBars,
                isCharging = charging,
                isOsPowerSaveMode = osPowerSave
            )
        }

        // Real OS cellular signal level (API 28+). Never fabricate 4 bars if unavailable.
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val realBars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && tm != null) {
            runCatching { tm.signalStrength?.level?.coerceIn(0, 4) ?: 0 }.getOrDefault(0)
        } else {
            0
        }

        // Real OS data network generation — only read TelephonyManager.dataNetworkType when runtime permission is granted.
        val cellLabel = if (hasCellData && tm != null) {
            mapNetworkTypeLabel(readDataNetworkTypeSafely(context, tm))
        } else {
            ""
        }
        val netLabel = when {
            cellLabel.isNotEmpty() -> cellLabel
            hasWifi -> "Wi-Fi"
            else -> ""
        }

        return DeviceRadioState(
            isAirplaneMode = false,
            signalBars = realBars,
            networkLabel = netLabel,
            hasCellularData = hasCellData,
            hasWifi = hasWifi,
            batteryPercent = batteryPct,
            batteryBars = batteryBars,
            isCharging = charging,
            isOsPowerSaveMode = osPowerSave
        )
    }

    // READ_PHONE_STATE / READ_BASIC_PHONE_STATE are intentionally optional (not requested at runtime);
    // these helpers check permission dynamically and handle SecurityException cleanly.
    @SuppressLint("MissingPermission")
    private fun readActiveSubscriptionsSafely(context: Context): List<SubscriptionInfo> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return emptyList()
        return try {
            val subMgr = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            subMgr?.activeSubscriptionInfoList.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDataNetworkTypeSafely(context: Context, tm: TelephonyManager): Int {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasBasicPhoneState = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_BASIC_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState && !hasBasicPhoneState) return TelephonyManager.NETWORK_TYPE_UNKNOWN
        return try {
            tm.dataNetworkType
        } catch (_: SecurityException) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }
    }

    fun isOsBatterySaverOn(context: Context): Boolean {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        }.getOrDefault(false)
    }

    fun openBatterySaverSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    /**
     * Reads real OS-level USB connection state using sticky system broadcasts (no special permissions).
     * Distinguishes PC data cable (USB_STATE connected) vs USB power plug (BATTERY_PLUGGED_USB).
     */
    fun readDeviceUsbState(context: Context): DeviceUsbState {
        testUsbOverride?.let { return it }
        var dataConnected = false
        var mtp = false
        var ptp = false
        var adb = false
        runCatching {
            val usbIntent = context.registerReceiver(null, IntentFilter(ACTION_USB_STATE))
            if (usbIntent != null) {
                dataConnected = usbIntent.getBooleanExtra("connected", false) ||
                    usbIntent.getBooleanExtra("configured", false)
                mtp = usbIntent.getBooleanExtra("mtp", false)
                ptp = usbIntent.getBooleanExtra("ptp", false)
                adb = usbIntent.getBooleanExtra("adb", false)
            }
        }
        var usbPlugged = false
        runCatching {
            val bIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (bIntent != null) {
                val plugged = bIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                usbPlugged = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
            }
        }
        return DeviceUsbState(
            isConnected = dataConnected || usbPlugged,
            isDataCableConnected = dataConnected,
            isChargingViaUsb = usbPlugged,
            isMtpActive = mtp,
            isPtpActive = ptp,
            isAdbActive = adb
        )
    }

    /**
     * Opens the real Android OS USB Preferences / Transfer settings screen so the user
     * can switch the device's USB gadget mode to File transfer (MTP) / Charging only.
     * Non-system Android apps are prohibited from silently calling UsbManager.setCurrentFunctions.
     */
    fun openUsbTransferSettings(context: Context): Boolean {
        val usbDetails = Intent().apply {
            component = ComponentName("com.android.settings", "com.android.settings.Settings\$UsbDetailsActivity")
        }
        return launchFirstAvailable(
            context,
            usbDetails,
            Intent("android.settings.USB_SETTINGS"),
            Intent("android.settings.USB_DEFAULT_SETTINGS"),
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    @Suppress("DEPRECATION")
    private fun mapNetworkTypeLabel(type: Int): String = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_UMTS,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_TD_SCDMA -> "3G"
        TelephonyManager.NETWORK_TYPE_EDGE -> "E"
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT -> "G"
        else -> ""
    }

    fun isDeviceBluetoothOn(context: Context): Boolean? {
        return runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
            bm?.adapter?.isEnabled
        }.getOrNull()
    }

    fun isDeviceWifiEnabled(context: Context): Boolean? {
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            wm?.isWifiEnabled
        }.getOrNull() ?: runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) true else null
        }.getOrNull()
    }

    fun openBluetoothSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openWifiSettings(context: Context): Boolean {
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Intent(Settings.Panel.ACTION_WIFI))
                add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            }
            add(Intent(Settings.ACTION_WIFI_SETTINGS))
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            add(Intent(Settings.ACTION_SETTINGS))
        }
        return launchFirstAvailable(context, *intents.toTypedArray())
    }

    fun openAirplaneModeSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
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
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            }
            add(Intent(Settings.ACTION_DATA_USAGE_SETTINGS))
            add(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS))
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            add(Intent(Settings.ACTION_SETTINGS))
        }
        return launchFirstAvailable(context, *intents.toTypedArray())
    }

    fun openStorageSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun openLocationSettings(context: Context): Boolean {
        return launchFirstAvailable(
            context,
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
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

    /**
     * Detects a mounted removable SD card using zero-permission app-scoped storage APIs.
     * Returns null if no physical removable SD card is mounted.
     */
    fun readRemovableSdCard(context: Context): DeviceStorageVolume? {
        return try {
            val dirs = context.getExternalFilesDirs(null) ?: return null
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            for (dir in dirs) {
                if (dir == null) continue
                val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
                val mounted = runCatching {
                    Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
                }.getOrDefault(false)
                if (!removable || !mounted) continue
                val stat = StatFs(dir.path)
                val total = stat.totalBytes.coerceAtLeast(0L)
                val free = stat.availableBytes.coerceAtLeast(0L)
                val used = (total - free).coerceAtLeast(0L)
                val label = runCatching {
                    storageManager?.getStorageVolume(dir)?.getDescription(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Memory card"
                return DeviceStorageVolume(
                    id = "MemoryCard",
                    label = label,
                    rootDir = dir,
                    isRemovable = true,
                    totalBytes = total,
                    freeBytes = free,
                    usedBytes = used
                )
            }
            null
        } catch (_: Exception) {
            null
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
