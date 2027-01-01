package com.example.platform

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.engine.FileStorageEngine
import com.example.engine.S40SystemActions
import com.example.nativeos.NokiaNativeBridge
import com.example.nativeos.NokiaNativeBridge.BtDeviceClass
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class BtEnableOutcome {
    ENABLED,
    DISABLED,
    NEEDS_ENABLE_INTENT,
    NEEDS_SYSTEM_SETTINGS,
    PERMISSION_REQUIRED,
    UNAVAILABLE
}

enum class BtScanOutcome {
    STARTED,
    PERMISSION_REQUIRED,
    DISABLED,
    UNAVAILABLE,
    FAILED
}

/**
 * Host Bluetooth adapter controller that bridges real hardware Bluetooth events
 * (inquiry discovery, bonding/pairing, profile connections, and OBEX file sharing)
 * into Nokia OS C++20 `NokiaConnectivityService` via [NokiaNativeBridge].
 */
object NokiaBluetoothController {

    private val receiverRegistered = AtomicBoolean(false)
    private val aclConnected = ConcurrentHashMap.newKeySet<String>()
    private val profileConnected = ConcurrentHashMap.newKeySet<String>()
    private val a2dpProxy = AtomicReference<BluetoothA2dp?>(null)
    private val headsetProxy = AtomicReference<BluetoothHeadset?>(null)
    private var proxyInitialized = AtomicBoolean(false)
    private var onStateChangedCallback: (() -> Unit)? = null

    private fun adapter(context: Context): BluetoothAdapter? =
        runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter
        }.getOrNull()

    fun isAvailable(context: Context): Boolean = adapter(context) != null

    fun isEnabled(context: Context): Boolean =
        runCatching { adapter(context)?.isEnabled == true }.getOrDefault(false)

    fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun missingRuntimePermissions(context: Context): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) !=
                    PackageManager.PERMISSION_GRANTED
                ) add(Manifest.permission.BLUETOOTH_SCAN)
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
                    PackageManager.PERMISSION_GRANTED
                ) add(Manifest.permission.BLUETOOTH_CONNECT)
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) !=
                    PackageManager.PERMISSION_GRANTED
                ) add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }.toTypedArray()
        } else {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
            } else {
                emptyArray()
            }
        }
    }

    fun requestEnableIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

    fun requestDiscoverableIntent(durationSec: Int = 120): Intent =
        Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, durationSec.coerceIn(1, 300))
        }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun setEnabled(context: Context, enable: Boolean): BtEnableOutcome {
        val bt = adapter(context) ?: return BtEnableOutcome.UNAVAILABLE
        if (!hasConnectPermission(context)) return BtEnableOutcome.PERMISSION_REQUIRED
        val currentlyOn = runCatching { bt.isEnabled }.getOrDefault(false)
        if (enable == currentlyOn) {
            return if (enable) BtEnableOutcome.ENABLED else BtEnableOutcome.DISABLED
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return if (enable) BtEnableOutcome.NEEDS_ENABLE_INTENT else BtEnableOutcome.NEEDS_SYSTEM_SETTINGS
        }
        val ok = runCatching {
            if (enable) bt.enable() else bt.disable()
        }.getOrDefault(false)
        return when {
            ok && enable -> BtEnableOutcome.ENABLED
            ok && !enable -> BtEnableOutcome.DISABLED
            enable -> BtEnableOutcome.NEEDS_ENABLE_INTENT
            else -> BtEnableOutcome.NEEDS_SYSTEM_SETTINGS
        }
    }

    @SuppressLint("MissingPermission")
    fun setAdapterName(context: Context, name: String): Boolean {
        val bt = adapter(context) ?: return false
        if (!hasConnectPermission(context)) return false
        val clean = name.trim().take(32)
        if (clean.isEmpty()) return false
        return runCatching { bt.setName(clean) }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun adapterName(context: Context): String? {
        val bt = adapter(context) ?: return null
        if (!hasConnectPermission(context)) return null
        return runCatching { bt.name }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun mapDeviceClass(btClass: BluetoothClass?): BtDeviceClass {
        return when (btClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.PHONE -> BtDeviceClass.PHONE
            BluetoothClass.Device.Major.AUDIO_VIDEO -> BtDeviceClass.AUDIO
            BluetoothClass.Device.Major.COMPUTER -> BtDeviceClass.COMPUTER
            BluetoothClass.Device.Major.PERIPHERAL,
            BluetoothClass.Device.Major.WEARABLE,
            BluetoothClass.Device.Major.HEALTH,
            BluetoothClass.Device.Major.IMAGING -> BtDeviceClass.PERIPHERAL
            else -> BtDeviceClass.UNKNOWN
        }
    }

    private fun deviceFromParcelable(intent: Intent): BluetoothDevice? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) as? BluetoothDevice
            }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun ensureProfileProxies(context: Context, bt: BluetoothAdapter) {
        if (!proxyInitialized.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                when (profile) {
                    BluetoothProfile.A2DP -> a2dpProxy.set(proxy as? BluetoothA2dp)
                    BluetoothProfile.HEADSET -> headsetProxy.set(proxy as? BluetoothHeadset)
                }
                syncConnectedProfiles(appCtx)
                onStateChangedCallback?.invoke()
            }

            override fun onServiceDisconnected(profile: Int) {
                when (profile) {
                    BluetoothProfile.A2DP -> a2dpProxy.set(null)
                    BluetoothProfile.HEADSET -> headsetProxy.set(null)
                }
            }
        }
        runCatching { bt.getProfileProxy(appCtx, listener, BluetoothProfile.A2DP) }
        runCatching { bt.getProfileProxy(appCtx, listener, BluetoothProfile.HEADSET) }
    }

    @SuppressLint("MissingPermission")
    private fun syncConnectedProfiles(context: Context) {
        if (!hasConnectPermission(context)) return
        val connected = mutableSetOf<String>()
        runCatching {
            a2dpProxy.get()?.connectedDevices?.forEach { dev ->
                NokiaNativeBridge.btNormalizeAddress(dev.address ?: "").takeIf { it.isNotEmpty() }?.let(connected::add)
            }
        }
        runCatching {
            headsetProxy.get()?.connectedDevices?.forEach { dev ->
                NokiaNativeBridge.btNormalizeAddress(dev.address ?: "").takeIf { it.isNotEmpty() }?.let(connected::add)
            }
        }
        profileConnected.clear()
        profileConnected.addAll(connected)
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices(context: Context) {
        val bt = adapter(context) ?: return
        if (!bt.isEnabled) {
            NokiaNativeBridge.btSetScanning(false, "")
            aclConnected.clear()
            profileConnected.clear()
            NokiaNativeBridge.btAllDevices().forEach { rec ->
                if (rec.connected) NokiaNativeBridge.btMarkConnected(rec.address, false)
            }
            return
        }
        if (!hasConnectPermission(context)) return
        ensureProfileProxies(context, bt)
        syncConnectedProfiles(context)

        val bonded = runCatching { bt.bondedDevices }.getOrNull().orEmpty()
        val bondedAddresses = HashSet<String>(bonded.size)
        for (dev in bonded) {
            val norm = NokiaNativeBridge.btNormalizeAddress(dev.address ?: "")
            if (norm.isEmpty()) continue
            bondedAddresses.add(norm)
            val label = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: norm
            val cls = mapDeviceClass(runCatching { dev.bluetoothClass }.getOrNull())
            val isConn = norm in profileConnected || norm in aclConnected
            NokiaNativeBridge.btUpsertDevice(
                address = norm,
                name = label,
                rssi = -60,
                deviceClass = cls,
                paired = true,
                connected = isConn
            )
        }
        // Keep previously bonded OS entries in sync if unpaired externally via system settings
        for (rec in NokiaNativeBridge.btPairedDevices()) {
            if (rec.address !in bondedAddresses) {
                NokiaNativeBridge.btMarkPaired(rec.address, false)
            }
        }
        if (hasScanPermission(context)) {
            val discovering = runCatching { bt.isDiscovering }.getOrDefault(false)
            NokiaNativeBridge.btSetScanning(discovering, "")
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context ?: return
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                        NokiaNativeBridge.btSetScanning(false, "")
                        aclConnected.clear()
                        profileConnected.clear()
                    }
                    refreshDevices(ctx)
                    onStateChangedCallback?.invoke()
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    NokiaNativeBridge.btSetScanning(true, "")
                    onStateChangedCallback?.invoke()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    NokiaNativeBridge.btSetScanning(false, "")
                    onStateChangedCallback?.invoke()
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = deviceFromParcelable(intent) ?: return
                    val norm = NokiaNativeBridge.btNormalizeAddress(dev.address ?: "")
                    if (norm.isEmpty()) return
                    val label = if (hasConnectPermission(ctx)) {
                        runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: norm
                    } else {
                        norm
                    }
                    val bondState = if (hasConnectPermission(ctx)) {
                        runCatching { dev.bondState }.getOrDefault(BluetoothDevice.BOND_NONE)
                    } else {
                        BluetoothDevice.BOND_NONE
                    }
                    val cls = if (hasConnectPermission(ctx)) {
                        mapDeviceClass(runCatching { dev.bluetoothClass }.getOrNull())
                    } else {
                        BtDeviceClass.UNKNOWN
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (-70).toShort()).toInt()
                    val isPaired = bondState == BluetoothDevice.BOND_BONDED
                    val isConn = isPaired && (norm in profileConnected || norm in aclConnected)
                    NokiaNativeBridge.btUpsertDevice(
                        address = norm,
                        name = label,
                        rssi = rssi,
                        deviceClass = cls,
                        paired = isPaired,
                        connected = isConn
                    )
                    onStateChangedCallback?.invoke()
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val dev = deviceFromParcelable(intent) ?: return
                    val norm = NokiaNativeBridge.btNormalizeAddress(dev.address ?: "")
                    if (norm.isEmpty()) return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    when (bondState) {
                        BluetoothDevice.BOND_BONDED -> {
                            val label = if (hasConnectPermission(ctx)) {
                                runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: norm
                            } else norm
                            val cls = if (hasConnectPermission(ctx)) {
                                mapDeviceClass(runCatching { dev.bluetoothClass }.getOrNull())
                            } else BtDeviceClass.UNKNOWN
                            NokiaNativeBridge.btUpsertDevice(
                                address = norm,
                                name = label,
                                rssi = -60,
                                deviceClass = cls,
                                paired = true,
                                connected = norm in profileConnected || norm in aclConnected
                            )
                        }
                        BluetoothDevice.BOND_NONE -> {
                            aclConnected.remove(norm)
                            profileConnected.remove(norm)
                            NokiaNativeBridge.btMarkPaired(norm, false)
                        }
                    }
                    onStateChangedCallback?.invoke()
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val dev = deviceFromParcelable(intent) ?: return
                    val norm = NokiaNativeBridge.btNormalizeAddress(dev.address ?: "")
                    if (norm.isEmpty()) return
                    aclConnected.add(norm)
                    val label = if (hasConnectPermission(ctx)) {
                        runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: norm
                    } else norm
                    val cls = if (hasConnectPermission(ctx)) {
                        mapDeviceClass(runCatching { dev.bluetoothClass }.getOrNull())
                    } else BtDeviceClass.UNKNOWN
                    val paired = if (hasConnectPermission(ctx)) {
                        runCatching { dev.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(true)
                    } else true
                    NokiaNativeBridge.btUpsertDevice(
                        address = norm,
                        name = label,
                        rssi = -55,
                        deviceClass = cls,
                        paired = paired,
                        connected = true
                    )
                    onStateChangedCallback?.invoke()
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val dev = deviceFromParcelable(intent) ?: return
                    val norm = NokiaNativeBridge.btNormalizeAddress(dev.address ?: "")
                    if (norm.isEmpty()) return
                    aclConnected.remove(norm)
                    NokiaNativeBridge.btMarkConnected(norm, norm in profileConnected)
                    onStateChangedCallback?.invoke()
                }
            }
        }
    }

    fun registerReceiver(context: Context, onChanged: () -> Unit) {
        onStateChangedCallback = onChanged
        if (!receiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        val ok = runCatching {
            ContextCompat.registerReceiver(
                context.applicationContext,
                btReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            true
        }.getOrDefault(false)
        if (!ok) receiverRegistered.set(false)
    }

    fun unregisterReceiver(context: Context) {
        onStateChangedCallback = null
        if (!receiverRegistered.compareAndSet(true, false)) return
        runCatching { context.applicationContext.unregisterReceiver(btReceiver) }
        val bt = adapter(context)
        if (bt != null) {
            a2dpProxy.getAndSet(null)?.let { runCatching { bt.closeProfileProxy(BluetoothProfile.A2DP, it) } }
            headsetProxy.getAndSet(null)?.let { runCatching { bt.closeProfileProxy(BluetoothProfile.HEADSET, it) } }
        }
        proxyInitialized.set(false)
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context): BtScanOutcome {
        val bt = adapter(context) ?: return BtScanOutcome.UNAVAILABLE
        if (!bt.isEnabled) return BtScanOutcome.DISABLED
        if (!hasScanPermission(context)) return BtScanOutcome.PERMISSION_REQUIRED
        refreshDevices(context)
        NokiaNativeBridge.btClearScanResults()
        if (runCatching { bt.isDiscovering }.getOrDefault(false)) {
            runCatching { bt.cancelDiscovery() }
        }
        val started = runCatching { bt.startDiscovery() }.getOrDefault(false)
        NokiaNativeBridge.btSetScanning(started, if (started) "" else "Discovery failed")
        return if (started) BtScanOutcome.STARTED else BtScanOutcome.FAILED
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context) {
        val bt = adapter(context)
        if (bt != null && hasScanPermission(context)) {
            runCatching {
                if (bt.isDiscovering) bt.cancelDiscovery()
            }
        }
        NokiaNativeBridge.btSetScanning(false, "")
    }

    @SuppressLint("MissingPermission")
    fun pairDevice(context: Context, address: String): Boolean {
        val bt = adapter(context) ?: return false
        val norm = NokiaNativeBridge.btNormalizeAddress(address)
        if (norm.isEmpty() || !hasConnectPermission(context)) return false
        if (hasScanPermission(context)) {
            runCatching {
                if (bt.isDiscovering) bt.cancelDiscovery()
            }
            NokiaNativeBridge.btSetScanning(false, "")
        }
        return runCatching {
            val dev = bt.getRemoteDevice(norm)
            if (dev.bondState == BluetoothDevice.BOND_BONDED) {
                NokiaNativeBridge.btMarkPaired(norm, true)
                true
            } else {
                dev.createBond()
            }
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun unpairDevice(context: Context, address: String): Boolean {
        val bt = adapter(context) ?: return false
        val norm = NokiaNativeBridge.btNormalizeAddress(address)
        if (norm.isEmpty() || !hasConnectPermission(context)) return false
        val removed = runCatching {
            val dev = bt.getRemoteDevice(norm)
            val m = dev.javaClass.getMethod("removeBond")
            (m.invoke(dev) as? Boolean) == true
        }.getOrDefault(false)
        if (removed) {
            aclConnected.remove(norm)
            profileConnected.remove(norm)
            NokiaNativeBridge.btMarkPaired(norm, false)
        }
        return removed
    }

    @SuppressLint("MissingPermission")
    fun connectDevice(context: Context, address: String): Boolean {
        val bt = adapter(context) ?: return false
        val norm = NokiaNativeBridge.btNormalizeAddress(address)
        if (norm.isEmpty() || !hasConnectPermission(context)) return false
        ensureProfileProxies(context, bt)
        val dev = runCatching { bt.getRemoteDevice(norm) }.getOrNull() ?: return false
        var attempted = false
        a2dpProxy.get()?.let { proxy ->
            runCatching {
                val m = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                if ((m.invoke(proxy, dev) as? Boolean) == true) attempted = true
            }
        }
        headsetProxy.get()?.let { proxy ->
            runCatching {
                val m = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                if ((m.invoke(proxy, dev) as? Boolean) == true) attempted = true
            }
        }
        return attempted
    }

    @SuppressLint("MissingPermission")
    fun disconnectDevice(context: Context, address: String): Boolean {
        val bt = adapter(context) ?: return false
        val norm = NokiaNativeBridge.btNormalizeAddress(address)
        if (norm.isEmpty() || !hasConnectPermission(context)) return false
        ensureProfileProxies(context, bt)
        val dev = runCatching { bt.getRemoteDevice(norm) }.getOrNull() ?: return false
        var attempted = false
        a2dpProxy.get()?.let { proxy ->
            runCatching {
                val m = proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java)
                if ((m.invoke(proxy, dev) as? Boolean) == true) attempted = true
            }
        }
        headsetProxy.get()?.let { proxy ->
            runCatching {
                val m = proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java)
                if ((m.invoke(proxy, dev) as? Boolean) == true) attempted = true
            }
        }
        if (attempted) {
            aclConnected.remove(norm)
            profileConnected.remove(norm)
            NokiaNativeBridge.btMarkConnected(norm, false)
        }
        return attempted
    }

    fun sendViaBluetooth(context: Context, request: ShareRequest, targetName: String = ""): Boolean {
        val fileToSend: File? = when {
            request.filePath.isNotBlank() && FileStorageEngine.isRealFilePath(request.filePath) -> {
                File(request.filePath.removePrefix("file://")).takeIf { it.exists() && it.isFile }
            }
            else -> {
                val payload = request.toPlainPayload().trim()
                if (payload.isEmpty()) null else {
                    runCatching {
                        val dir = File(context.cacheDir, "bt_share").apply { mkdirs() }
                        val safeBase = (request.title.ifBlank { "Nokia_Share" })
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                            .take(28)
                            .ifBlank { "Nokia_Share" }
                        val isVCard = payload.startsWith("BEGIN:VCARD", ignoreCase = true)
                        val ext = if (isVCard) "vcf" else "txt"
                        val out = File(dir, "$safeBase.$ext")
                        out.writeText(payload)
                        out
                    }.getOrNull()
                }
            }
        }

        val mime = when {
            fileToSend != null && fileToSend.extension.lowercase(Locale.US) == "vcf" -> "text/x-vcard"
            fileToSend != null -> request.mimeType.ifBlank { "*/*" }
            else -> "text/plain"
        }

        val intent = if (fileToSend != null) {
            val uri = runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    fileToSend
                )
            }.getOrNull()
            if (uri != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    if (request.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, request.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setPackage("com.android.bluetooth")
                }
            } else {
                null
            }
        } else {
            val payload = request.toPlainPayload().trim()
            if (payload.isEmpty()) null else Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, payload)
                if (request.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, request.title)
                setPackage("com.android.bluetooth")
            }
        }

        if (intent != null) {
            val directOk = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (directOk) return true
        }

        if (fileToSend != null) {
            return S40SystemActions.shareLocalFile(context, fileToSend, mime)
        }
        val payload = request.toPlainPayload().trim()
        if (payload.isEmpty()) return false
        return runCatching {
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, payload)
                    if (request.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, request.title)
                },
                if (targetName.isNotBlank()) "Send to $targetName" else "Send via Bluetooth"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
