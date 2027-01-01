package com.example.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.nativeos.NokiaNativeBridge
import com.example.nativeos.NokiaNativeBridge.WifiSecurity
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class WifiEnableOutcome {
    ENABLED,
    DISABLED,
    NEEDS_SYSTEM_PANEL,
    UNAVAILABLE
}

enum class WifiScanOutcome {
    STARTED,
    PERMISSION_REQUIRED,
    DISABLED,
    UNAVAILABLE,
    FAILED
}

enum class WifiConnectOutcome {
    CONNECTED_OR_REQUESTED,
    SUGGESTED,
    NEEDS_SYSTEM_PANEL,
    INVALID_INPUT,
    UNAVAILABLE
}

data class HotspotLiveInfo(
    val active: Boolean = false,
    val liveSsid: String = "",
    val livePassword: String = "",
    val clientCount: Int = 0,
    val gatewayIp: String = ""
)

/**
 * Host Wi-Fi (WLAN) & LocalOnlyHotspot controller bridging hardware WLAN scans,
 * association state, and SoftAP status into C++20 [NokiaNativeBridge].
 */
object NokiaWifiController {

    private val receiverRegistered = AtomicBoolean(false)
    private val activeNetworkCallback = AtomicReference<ConnectivityManager.NetworkCallback?>(null)
    private val hotspotReservation = AtomicReference<WifiManager.LocalOnlyHotspotReservation?>(null)
    private var onStateChangedCallback: (() -> Unit)? = null
    private var onHotspotChangedCallback: ((HotspotLiveInfo) -> Unit)? = null

    private fun wifiManager(context: Context): WifiManager? =
        runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()

    private fun connectivityManager(context: Context): ConnectivityManager? =
        runCatching {
            context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()

    fun isAvailable(context: Context): Boolean = wifiManager(context) != null

    fun isEnabled(context: Context): Boolean =
        runCatching { wifiManager(context)?.isWifiEnabled == true }.getOrDefault(false)

    fun isWifiTransportConnected(context: Context): Boolean = runCatching {
        val cm = connectivityManager(context) ?: return@runCatching false
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    fun hasWifiPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun missingRuntimePermissions(context: Context): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                emptyArray()
            }
        } else {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            } else {
                emptyArray()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun setEnabled(context: Context, enable: Boolean): WifiEnableOutcome {
        val wm = wifiManager(context) ?: return WifiEnableOutcome.UNAVAILABLE
        val cur = runCatching { wm.isWifiEnabled }.getOrDefault(false)
        if (cur == enable) {
            return if (enable) WifiEnableOutcome.ENABLED else WifiEnableOutcome.DISABLED
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return WifiEnableOutcome.NEEDS_SYSTEM_PANEL
        }
        val ok = runCatching { wm.setWifiEnabled(enable) }.getOrDefault(false)
        return when {
            ok && enable -> WifiEnableOutcome.ENABLED
            ok && !enable -> WifiEnableOutcome.DISABLED
            else -> WifiEnableOutcome.NEEDS_SYSTEM_PANEL
        }
    }

    fun openSystemWifiPanel(context: Context): Boolean {
        val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        val candidates = listOf(
            panelIntent,
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        )
        for (i in candidates) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(i)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun extractSsidText(res: ScanResult): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            res.wifiSsid?.toString()?.trim()?.trim('"') ?: ""
        } else {
            (res.SSID ?: "").trim().trim('"')
        }
    }

    private fun parseSecurity(caps: String?): WifiSecurity {
        val upper = (caps ?: "").uppercase(java.util.Locale.US)
        return when {
            upper.contains("EAP") -> WifiSecurity.EAP
            upper.contains("SAE") || upper.contains("WPA3") -> WifiSecurity.WPA3_SAE
            upper.contains("WPA2") || upper.contains("RSN") -> WifiSecurity.WPA2_PSK
            upper.contains("WPA") -> WifiSecurity.WPA_PSK
            upper.contains("WEP") -> WifiSecurity.WEP
            else -> WifiSecurity.OPEN
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun currentConnectedSsid(context: Context): String {
        val wm = wifiManager(context) ?: return ""
        if (!runCatching { wm.isWifiEnabled }.getOrDefault(false)) return ""
        val raw = runCatching {
            val info = wm.connectionInfo
            val ssid = info?.ssid?.trim()?.trim('"') ?: ""
            if (ssid == "<unknown ssid>") "" else ssid
        }.getOrDefault("")
        return NokiaNativeBridge.wifiNormalizeSsid(raw)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun refreshNetworks(context: Context) {
        val wm = wifiManager(context) ?: return
        if (!runCatching { wm.isWifiEnabled }.getOrDefault(false)) {
            NokiaNativeBridge.wifiSetScanning(false, "")
            NokiaNativeBridge.wifiClearScanResults()
            return
        }
        val activeSsid = currentConnectedSsid(context)
        if (activeSsid.isNotEmpty()) {
            val info = runCatching { wm.connectionInfo }.getOrNull()
            NokiaNativeBridge.wifiUpsertNetwork(
                ssid = activeSsid,
                bssid = info?.bssid ?: "",
                rssi = info?.rssi ?: -55,
                freqMhz = info?.frequency ?: 2412,
                security = WifiSecurity.WPA2_PSK,
                saved = true,
                connected = true
            )
        } else {
            val prevConnected = NokiaNativeBridge.wifiConnectedSsid()
            if (prevConnected.isNotEmpty() && !isWifiTransportConnected(context)) {
                NokiaNativeBridge.wifiMarkConnected(prevConnected, false)
            }
        }
        val results = runCatching { wm.scanResults }.getOrNull().orEmpty()
        for (sr in results) {
            val ssid = NokiaNativeBridge.wifiNormalizeSsid(extractSsidText(sr))
            if (ssid.isEmpty()) continue
            val isConn = activeSsid.isNotEmpty() && activeSsid == ssid
            NokiaNativeBridge.wifiUpsertNetwork(
                ssid = ssid,
                bssid = sr.BSSID ?: "",
                rssi = sr.level,
                freqMhz = sr.frequency,
                security = parseSecurity(sr.capabilities),
                saved = isConn,
                connected = isConn
            )
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun startScan(context: Context): WifiScanOutcome {
        val wm = wifiManager(context) ?: return WifiScanOutcome.UNAVAILABLE
        if (!runCatching { wm.isWifiEnabled }.getOrDefault(false)) {
            return WifiScanOutcome.DISABLED
        }
        if (!hasWifiPermission(context)) {
            return WifiScanOutcome.PERMISSION_REQUIRED
        }
        refreshNetworks(context)
        NokiaNativeBridge.wifiSetScanning(true, "")
        val started = runCatching { wm.startScan() }.getOrDefault(false)
        if (!started) {
            // Even when throttled by Android OS, cached scan results were refreshed above.
            NokiaNativeBridge.wifiSetScanning(false, "")
            return WifiScanOutcome.FAILED
        }
        return WifiScanOutcome.STARTED
    }

    @Suppress("DEPRECATION")
    fun connectToNetwork(
        context: Context,
        ssid: String,
        password: String,
        security: WifiSecurity
    ): WifiConnectOutcome {
        val cleanSsid = NokiaNativeBridge.wifiNormalizeSsid(ssid)
        if (cleanSsid.isEmpty()) return WifiConnectOutcome.INVALID_INPUT
        if (security.requiresPassword && security != WifiSecurity.WEP && password.length < 8) {
            return WifiConnectOutcome.INVALID_INPUT
        }
        val wm = wifiManager(context) ?: return WifiConnectOutcome.UNAVAILABLE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sugBuilder = WifiNetworkSuggestion.Builder().setSsid(cleanSsid)
            when (security) {
                WifiSecurity.WPA3_SAE -> sugBuilder.setWpa3Passphrase(password)
                WifiSecurity.WPA_PSK, WifiSecurity.WPA2_PSK -> sugBuilder.setWpa2Passphrase(password)
                WifiSecurity.OPEN -> Unit
                else -> if (password.isNotEmpty()) sugBuilder.setWpa2Passphrase(password)
            }
            val suggestion = sugBuilder.build()
            runCatching { wm.addNetworkSuggestions(listOf(suggestion)) }

            val cm = connectivityManager(context) ?: return WifiConnectOutcome.SUGGESTED
            val specBuilder = WifiNetworkSpecifier.Builder().setSsid(cleanSsid)
            when (security) {
                WifiSecurity.WPA3_SAE -> specBuilder.setWpa3Passphrase(password)
                WifiSecurity.WPA_PSK, WifiSecurity.WPA2_PSK -> specBuilder.setWpa2Passphrase(password)
                WifiSecurity.OPEN -> Unit
                else -> if (password.isNotEmpty()) specBuilder.setWpa2Passphrase(password)
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(specBuilder.build())
                .build()

            activeNetworkCallback.getAndSet(null)?.let { oldCb ->
                runCatching { cm.unregisterNetworkCallback(oldCb) }
            }
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    NokiaNativeBridge.wifiMarkConnected(cleanSsid, true)
                    onStateChangedCallback?.invoke()
                }

                override fun onLost(network: Network) {
                    NokiaNativeBridge.wifiMarkConnected(cleanSsid, false)
                    onStateChangedCallback?.invoke()
                }

                override fun onUnavailable() {
                    onStateChangedCallback?.invoke()
                }
            }
            activeNetworkCallback.set(callback)
            val requested = runCatching {
                cm.requestNetwork(request, callback)
                true
            }.getOrDefault(false)
            return if (requested) WifiConnectOutcome.CONNECTED_OR_REQUESTED else WifiConnectOutcome.NEEDS_SYSTEM_PANEL
        }

        // Legacy Android <= 9 fallback
        val cfg = android.net.wifi.WifiConfiguration().apply {
            SSID = "\"$cleanSsid\""
            if (security == WifiSecurity.OPEN) {
                allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE)
            } else {
                preSharedKey = "\"$password\""
            }
        }
        val netId = runCatching { wm.addNetwork(cfg) }.getOrDefault(-1)
        if (netId != -1) {
            runCatching {
                wm.disconnect()
                wm.enableNetwork(netId, true)
                wm.reconnect()
            }
            NokiaNativeBridge.wifiMarkConnected(cleanSsid, true)
            return WifiConnectOutcome.CONNECTED_OR_REQUESTED
        }
        return WifiConnectOutcome.NEEDS_SYSTEM_PANEL
    }

    @Suppress("DEPRECATION")
    fun disconnect(context: Context): Boolean {
        val cm = connectivityManager(context)
        var did = false
        activeNetworkCallback.getAndSet(null)?.let { cb ->
            runCatching { cm?.unregisterNetworkCallback(cb) }
            did = true
        }
        val curSsid = NokiaNativeBridge.wifiConnectedSsid()
        if (curSsid.isNotEmpty()) {
            NokiaNativeBridge.wifiMarkConnected(curSsid, false)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val ok = runCatching { wifiManager(context)?.disconnect() == true }.getOrDefault(false)
            return ok || did
        }
        return did
    }

    fun forgetNetwork(context: Context, ssid: String): Boolean {
        val cleanSsid = NokiaNativeBridge.wifiNormalizeSsid(ssid)
        if (cleanSsid.isEmpty()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val wm = wifiManager(context)
            if (wm != null) {
                val target = WifiNetworkSuggestion.Builder().setSsid(cleanSsid).build()
                runCatching { wm.removeNetworkSuggestions(listOf(target)) }
            }
        }
        return NokiaNativeBridge.wifiForgetNetwork(cleanSsid)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun startLocalHotspot(
        context: Context,
        onResult: (ok: Boolean, info: HotspotLiveInfo, errMsg: String) -> Unit
    ) {
        val wm = wifiManager(context)
        if (wm == null) {
            onResult(false, HotspotLiveInfo(), "Wi-Fi hardware unavailable")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onResult(false, HotspotLiveInfo(), "Hotspot requires system settings")
            return
        }
        if (!hasWifiPermission(context)) {
            onResult(false, HotspotLiveInfo(), "Permission required")
            return
        }
        hotspotReservation.getAndSet(null)?.let { prev ->
            runCatching { prev.close() }
        }
        val started = runCatching {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    hotspotReservation.set(reservation)
                    val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        reservation?.softApConfiguration?.ssid ?: "Nokia-AP"
                    } else {
                        reservation?.wifiConfiguration?.SSID?.trim('"') ?: "Nokia-AP"
                    }
                    val pw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        reservation?.softApConfiguration?.passphrase ?: ""
                    } else {
                        reservation?.wifiConfiguration?.preSharedKey?.trim('"') ?: ""
                    }
                    val info = HotspotLiveInfo(
                        active = true,
                        liveSsid = ssid,
                        livePassword = pw,
                        clientCount = 0,
                        gatewayIp = "192.168.43.1"
                    )
                    NokiaNativeBridge.hotspotSyncTelemetry(0, info.gatewayIp, "")
                    onHotspotChangedCallback?.invoke(info)
                    onResult(true, info, "")
                }

                override fun onStopped() {
                    hotspotReservation.set(null)
                    val info = HotspotLiveInfo(active = false)
                    NokiaNativeBridge.hotspotSyncTelemetry(0, "", "")
                    onHotspotChangedCallback?.invoke(info)
                }

                override fun onFailed(reason: Int) {
                    hotspotReservation.set(null)
                    val err = when (reason) {
                        ERROR_INCOMPATIBLE_MODE -> "Turn off Wi-Fi or existing hotspot first"
                        ERROR_NO_CHANNEL -> "No Wi-Fi channel available"
                        ERROR_TETHERING_DISALLOWED -> "Hotspot disabled by policy"
                        else -> "Open system Hotspot settings"
                    }
                    NokiaNativeBridge.hotspotSyncTelemetry(0, "", err)
                    onResult(false, HotspotLiveInfo(active = false), err)
                }
            }, Handler(Looper.getMainLooper()))
            true
        }.getOrDefault(false)
        if (!started) {
            onResult(false, HotspotLiveInfo(active = false), "Hotspot start failed")
        }
    }

    fun stopLocalHotspot(): Boolean {
        val prev = hotspotReservation.getAndSet(null)
        if (prev != null) {
            runCatching { prev.close() }
        }
        val stopped = HotspotLiveInfo(active = false)
        NokiaNativeBridge.hotspotSyncTelemetry(0, "", "")
        onHotspotChangedCallback?.invoke(stopped)
        return prev != null
    }

    fun isLocalHotspotActive(): Boolean = hotspotReservation.get() != null

    @Suppress("DEPRECATION")
    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context ?: return
            when (intent?.action) {
                WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                    if (state == WifiManager.WIFI_STATE_DISABLED || state == WifiManager.WIFI_STATE_DISABLING) {
                        NokiaNativeBridge.wifiSetScanning(false, "")
                        NokiaNativeBridge.wifiClearScanResults()
                    } else if (state == WifiManager.WIFI_STATE_ENABLED) {
                        refreshNetworks(ctx)
                    }
                    onStateChangedCallback?.invoke()
                }
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                    NokiaNativeBridge.wifiSetScanning(false, "")
                    refreshNetworks(ctx)
                    onStateChangedCallback?.invoke()
                }
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    refreshNetworks(ctx)
                    onStateChangedCallback?.invoke()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun registerReceiver(
        context: Context,
        onStateChanged: () -> Unit,
        onHotspotChanged: (HotspotLiveInfo) -> Unit
    ) {
        onStateChangedCallback = onStateChanged
        onHotspotChangedCallback = onHotspotChanged
        if (!receiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        val ok = runCatching {
            ContextCompat.registerReceiver(
                context.applicationContext,
                wifiReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            true
        }.getOrDefault(false)
        if (!ok) receiverRegistered.set(false)
    }

    fun unregisterReceiver(context: Context) {
        onStateChangedCallback = null
        onHotspotChangedCallback = null
        stopLocalHotspot()
        activeNetworkCallback.getAndSet(null)?.let { cb ->
            runCatching { connectivityManager(context)?.unregisterNetworkCallback(cb) }
        }
        if (!receiverRegistered.compareAndSet(true, false)) return
        runCatching { context.applicationContext.unregisterReceiver(wifiReceiver) }
    }
}
