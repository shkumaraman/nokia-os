package com.example

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.model.NokiaKey
import com.example.nativeos.NokiaNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.platform.NokiaHalHostAdapter
import com.example.platform.S40FilePicker
import com.example.platform.S40PickKind
import com.example.ui.NokiaPhoneShell
import com.example.ui.NokiaScreenHost
import com.example.ui.theme.MyApplicationTheme
import java.io.File

/**
 * Pure Thin Android Host Activity.
 * Owns only the edge-to-edge Window, Android lifecycle, HAL hardware adapter, hardware keypad chassis,
 * and framebuffer host view. 100% of OS UI, routing, input logic, and SQLite persistence live in C++.
 */
class MainActivity : ComponentActivity() {

    private lateinit var hostAdapter: NokiaHalHostAdapter
    private lateinit var photoPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>
    private lateinit var openDocLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var permLauncher: ActivityResultLauncher<String>
    private var telemetryRegistered = false

    private val telemetryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_BATTERY_CHANGED -> hostAdapter.pushBatteryFromIntent(intent)
                "android.hardware.usb.action.USB_STATE" -> {
                    val connected = intent.getBooleanExtra("connected", false)
                    val configured = intent.getBooleanExtra("configured", false)
                    val mode = when {
                        !connected -> NokiaNativeBridge.USB_MODE_NONE
                        configured -> NokiaNativeBridge.USB_MODE_MASS_STORAGE
                        else -> NokiaNativeBridge.USB_MODE_CHARGE_ONLY
                    }
                    NokiaNativeBridge.nativeHalSetUsbState(connected, configured, mode)
                }
                AudioManager.ACTION_HEADSET_PLUG -> {
                    val plugged = intent.getIntExtra("state", 0) == 1
                    NokiaNativeBridge.nativeHalSetHeadsetPlugged(plugged)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED,
                BluetoothAdapter.ACTION_DISCOVERY_STARTED,
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    hostAdapter.syncBtTelemetry()
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (-65).toShort()).toInt()
                    if (dev != null) hostAdapter.onBtDeviceDiscovered(dev, rssi)
                }
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (dev != null) {
                        hostAdapter.onBtDeviceDiscovered(
                            dev,
                            -58,
                            aclConn = (action == BluetoothDevice.ACTION_ACL_CONNECTED)
                        )
                    }
                }
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION,
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    hostAdapter.syncWifiTelemetry()
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    hostAdapter.pushSimTelemetry()
                }
                "android.provider.Telephony.SMS_RECEIVED" -> {
                    hostAdapter.onHostRequestAction(NokiaNativeBridge.HOST_ACT_PLAY_RINGTONE, "Message 1", "sms")
                    hostAdapter.onVibrate(180)
                    hostAdapter.pushSimTelemetry()
                }
                "android.provider.Telephony.SMS_CB_RECEIVED" -> {
                    hostAdapter.onHostRequestAction(NokiaNativeBridge.HOST_ACT_PLAY_RINGTONE, "Desk Phone", "alarm")
                    hostAdapter.onVibrate(450)
                    hostAdapter.pushSimTelemetry()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                suppressSystemIme()
            }
            ViewCompat.onApplyWindowInsets(view, insets)
        }
        suppressSystemIme()

        photoPickerLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) importPickedUri(uri)
        }
        openDocLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importPickedUri(uri)
        }
        permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            hostAdapter.syncBtTelemetry()
            hostAdapter.syncWifiTelemetry()
            hostAdapter.pushSimTelemetry()
        }

        hostAdapter = NokiaHalHostAdapter(
            context = this,
            onPickFileRequest = { mimeHint, _ -> runOnUiThread { launchSystemPicker(mimeHint) } },
            onPermissionRequest = { perm ->
                if (perm.isNotBlank()) runOnUiThread { runCatching { permLauncher.launch(perm) } }
            },
            onShutdownRequested = { runOnUiThread { finish() } }
        )
        hostAdapter.warmUpKeypadTones()

        val phoneRoot = File(filesDir, "nokia_fs").apply { mkdirs() }
        listOf("Images", "Videos", "Music", "Recordings", "Received", "Apps", "Docs").forEach {
            File(phoneRoot, it).mkdirs()
        }
        val dbFile = File(filesDir, "nokia_os.sqlite")
        val extDirs = getExternalFilesDirs(null)
        val sdDir = if (extDirs.size > 1) extDirs[1] else null
        val sdRootPath = sdDir?.let { File(it, "nokia_sd").apply { mkdirs() }.absolutePath }.orEmpty()

        NokiaNativeBridge.nativeHalSetDataDir(filesDir.absolutePath)
        NokiaNativeBridge.initFonts(assets)
        NokiaNativeBridge.registerHostAdapter(hostAdapter)
        NokiaNativeBridge.setDatabasePath(dbFile.absolutePath)
        NokiaNativeBridge.setStorageRoots(phoneRoot.absolutePath, sdRootPath, sdRootPath.isNotEmpty())
        NokiaNativeBridge.initialize(480, 600, resources.displayMetrics.densityDpi)

        registerTelemetryReceivers()
        hostAdapter.pushBatteryFromIntent()
        hostAdapter.pushSimTelemetry()
        hostAdapter.pushHeadsetTelemetry()
        hostAdapter.syncBtTelemetry()
        hostAdapter.syncWifiTelemetry()

        setContent {
            MyApplicationTheme {
                val surfaceState by hostAdapter.surfaceState.collectAsStateWithLifecycle()
                val torchOn by hostAdapter.torchOn.collectAsStateWithLifecycle()
                val brightnessPct by hostAdapter.brightnessPct.collectAsStateWithLifecycle()
                var lastPressedKey by remember { mutableStateOf<NokiaKey?>(null) }
                val focusRequester = remember { FocusRequester() }

                LaunchedEffect(brightnessPct) {
                    runCatching {
                        val lp = window.attributes
                        lp.screenBrightness = (brightnessPct / 100f).coerceIn(0.08f, 1.0f)
                        window.attributes = lp
                    }
                }

                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                    suppressSystemIme()
                }

                BackHandler(enabled = true) {
                    NokiaNativeBridge.onKey(NokiaKey.SOFT_RIGHT, isLongPress = false, repeatCount = 0, isRelease = false)
                }

                var endPowerLongPressTriggered by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0D1117))
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            val mapped = mapAndroidKey(event.nativeKeyEvent.keyCode) ?: return@onPreviewKeyEvent false
                            when (event.type) {
                                KeyEventType.KeyDown -> {
                                    lastPressedKey = mapped
                                    val repeat = event.nativeKeyEvent.repeatCount
                                    val isDirectional = mapped == NokiaKey.DPAD_UP ||
                                        mapped == NokiaKey.DPAD_DOWN ||
                                        mapped == NokiaKey.DPAD_LEFT ||
                                        mapped == NokiaKey.DPAD_RIGHT
                                    if (mapped == NokiaKey.END_POWER) {
                                        when {
                                            repeat == 0 -> endPowerLongPressTriggered = false
                                            !endPowerLongPressTriggered && (event.nativeKeyEvent.isLongPress || repeat >= 6) -> {
                                                NokiaNativeBridge.onKey(mapped, isLongPress = true, repeatCount = repeat, isRelease = false)
                                                endPowerLongPressTriggered = true
                                            }
                                        }
                                    } else {
                                        when {
                                            event.nativeKeyEvent.isLongPress ->
                                                NokiaNativeBridge.onKey(mapped, isLongPress = true, repeatCount = repeat, isRelease = false)
                                            isDirectional && repeat >= 4 && repeat % 2 == 0 ->
                                                NokiaNativeBridge.onKey(mapped, isLongPress = true, repeatCount = repeat, isRelease = false)
                                            repeat == 0 ->
                                                NokiaNativeBridge.onKey(mapped, isLongPress = false, repeatCount = 0, isRelease = false)
                                        }
                                    }
                                    true
                                }
                                KeyEventType.KeyUp -> {
                                    lastPressedKey = null
                                    if (mapped == NokiaKey.END_POWER && !endPowerLongPressTriggered) {
                                        NokiaNativeBridge.onKey(mapped, isLongPress = false, repeatCount = 0, isRelease = false)
                                    }
                                    endPowerLongPressTriggered = false
                                    NokiaNativeBridge.onKey(mapped, isLongPress = false, repeatCount = 0, isRelease = true)
                                    true
                                }
                                else -> false
                            }
                        }
                ) {
                    NokiaPhoneShell(
                        lastPressedKey = lastPressedKey,
                        onKeyPress = { key ->
                            lastPressedKey = key
                            NokiaNativeBridge.onKey(key, isLongPress = false, repeatCount = 0, isRelease = false)
                        },
                        onKeyLongPress = { key ->
                            lastPressedKey = key
                            NokiaNativeBridge.onKey(key, isLongPress = true, repeatCount = 1, isRelease = false)
                        },
                        onKeyLongPressRepeat = { key ->
                            NokiaNativeBridge.onKey(key, isLongPress = true, repeatCount = 2, isRelease = false)
                        },
                        onKeyRelease = { key ->
                            lastPressedKey = null
                            NokiaNativeBridge.onKey(key, isLongPress = false, repeatCount = 0, isRelease = true)
                        },
                        torchOn = torchOn,
                        allowDisplayTouch = surfaceState.mode == NokiaNativeBridge.SURFACE_BROWSER_WEBVIEW ||
                            surfaceState.mode == NokiaNativeBridge.SURFACE_VIDEO_PLAYER
                    ) {
                        NokiaScreenHost(
                            hostAdapter = hostAdapter,
                            surfaceState = surfaceState,
                            onRequestPermission = { perm ->
                                if (perm.isNotBlank()) runCatching { permLauncher.launch(perm) }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        suppressSystemIme()
        hostAdapter.pushSimTelemetry()
        hostAdapter.syncBtTelemetry()
        hostAdapter.syncWifiTelemetry()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) suppressSystemIme()
    }

    override fun onDestroy() {
        if (telemetryRegistered) {
            runCatching { unregisterReceiver(telemetryReceiver) }
            telemetryRegistered = false
        }
        hostAdapter.release()
        NokiaNativeBridge.registerHostAdapter(null)
        super.onDestroy()
    }

    private fun registerTelemetryReceivers() {
        if (telemetryRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction("android.hardware.usb.action.USB_STATE")
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            addAction("android.provider.Telephony.SMS_RECEIVED")
            addAction("android.provider.Telephony.SMS_CB_RECEIVED")
        }
        ContextCompat.registerReceiver(this, telemetryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        telemetryRegistered = true
    }

    private fun launchSystemPicker(mimeHint: String) {
        val kind = S40FilePicker.kindForMimeHint(mimeHint)
        when (kind) {
            S40PickKind.IMAGE -> photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
            S40PickKind.VIDEO -> photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
            S40PickKind.MEDIA -> photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
            else -> openDocLauncher.launch(S40FilePicker.mimeTypesFor(kind))
        }
    }

    private fun uniqueDestFile(dir: File, rawSafeName: String): File {
        val candidate = File(dir, rawSafeName)
        if (!candidate.exists()) return candidate
        val dotIdx = rawSafeName.lastIndexOf('.')
        val hasExt = dotIdx > 0
        val stem = if (hasExt) rawSafeName.substring(0, dotIdx) else rawSafeName
        val ext = if (hasExt) rawSafeName.substring(dotIdx) else ""
        for (i in 1..9999) {
            val next = File(dir, "${stem}_$i$ext")
            if (!next.exists()) return next
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}$ext")
    }

    private fun importPickedUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val cr = contentResolver
                var displayName = "imported_${System.currentTimeMillis()}"
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val n = c.getString(idx)
                            if (!n.isNullOrBlank()) displayName = n
                        }
                    }
                }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val mime = cr.getType(uri) ?: S40FilePicker.guessMimeFromName(safeName)
                val receivedDir = File(filesDir, "nokia_fs/Received").apply { mkdirs() }
                val dest = uniqueDestFile(receivedDir, safeName)
                val input = cr.openInputStream(uri) ?: return@runCatching null
                try {
                    input.use { stream ->
                        dest.outputStream().use { output -> stream.copyTo(output) }
                    }
                } catch (e: Throwable) {
                    runCatching { dest.delete() }
                    throw e
                }
                val sizeKb = (dest.length() / 1024L).toInt().coerceAtLeast(1)
                Triple(dest.absolutePath, dest.name, Pair(mime, sizeKb))
            }.getOrNull() ?: return@launch

            withContext(Dispatchers.Main) {
                NokiaNativeBridge.submitPickedFile(
                    result.first,
                    result.second,
                    result.third.first,
                    result.third.second
                )
            }
        }
    }

    private fun suppressSystemIme() {
        runCatching {
            val decor = window.decorView
            WindowCompat.getInsetsController(window, decor).hide(WindowInsetsCompat.Type.ime())
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(decor.windowToken, 0)
        }
    }

    @SuppressLint("GestureBackNavigation")
    private fun mapAndroidKey(code: Int): NokiaKey? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> NokiaKey.DPAD_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> NokiaKey.DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> NokiaKey.DPAD_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> NokiaKey.DPAD_RIGHT
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> NokiaKey.SELECT
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_F2, KeyEvent.KEYCODE_SOFT_RIGHT -> NokiaKey.SOFT_RIGHT
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_SOFT_LEFT -> NokiaKey.SOFT_LEFT
        KeyEvent.KEYCODE_CALL -> NokiaKey.CALL
        KeyEvent.KEYCODE_ENDCALL -> NokiaKey.END_POWER
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> NokiaKey.NUM_0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> NokiaKey.NUM_1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> NokiaKey.NUM_2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> NokiaKey.NUM_3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> NokiaKey.NUM_4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> NokiaKey.NUM_5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> NokiaKey.NUM_6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> NokiaKey.NUM_7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> NokiaKey.NUM_8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> NokiaKey.NUM_9
        KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> NokiaKey.STAR
        KeyEvent.KEYCODE_POUND -> NokiaKey.HASH
        else -> null
    }
}
