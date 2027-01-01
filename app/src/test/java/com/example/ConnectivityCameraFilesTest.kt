package com.example

import com.example.engine.JarIconExtractor
import com.example.engine.S40SystemActions
import com.example.viewmodel.FileSortMode
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConnectivityCameraFilesTest {

    @Test
    fun jarIconExtractor_parsesManifestIconAndFallsBackSafely() {
        val explicitManifest = """
            MIDlet-Name: Bounce
            MIDlet-Icon: /res/bounce_icon.png
            MIDlet-1: Bounce, /other.png, com.nokia.Bounce
        """.trimIndent()
        assertEquals("res/bounce_icon.png", JarIconExtractor.extractManifestIconPath(explicitManifest))

        val midlet1Manifest = """
            MIDlet-Name: Snake
            MIDlet-1: Snake, /icons/snake.png, com.nokia.Snake
        """.trimIndent()
        assertEquals("icons/snake.png", JarIconExtractor.extractManifestIconPath(midlet1Manifest))

        assertNull(JarIconExtractor.extractManifestIconPath("MIDlet-Name: NoIcon"))
        assertNull(JarIconExtractor.getIcon("/nonexistent/path/game.jar"))
    }

    @Test
    fun systemActions_formatsBytesCleanly() {
        assertEquals("512 B", S40SystemActions.formatBytes(512L))
        assertEquals("2 KB", S40SystemActions.formatBytes(2048L))
        assertEquals("1.5 MB", S40SystemActions.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.0 GB", S40SystemActions.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun settingsAndViewModel_handleCameraGridAndFileSortAndFilter() {
        val defaultSettings = com.example.engine.S40Settings.fromMap(emptyMap())
        assertEquals(false, defaultSettings.cameraGridEnabled)
        val gridOnSettings = com.example.engine.S40Settings.fromMap(mapOf("camera_grid_enabled" to "true"))
        assertEquals(true, gridOnSettings.cameraGridEnabled)

        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)

        assertEquals(FileSortMode.DATE, vm.fileSortMode.value)
        vm.cycleFileSortMode()
        assertEquals(FileSortMode.NAME, vm.fileSortMode.value)
        vm.cycleFileSortMode()
        assertEquals(FileSortMode.SIZE, vm.fileSortMode.value)
        vm.cycleFileSortMode()
        assertEquals(FileSortMode.DATE, vm.fileSortMode.value)

        vm.setFileSearchQuery("  bounce  ")
        assertEquals("bounce", vm.fileSearchQuery.value)
        vm.clearFileSearch()
        assertEquals("", vm.fileSearchQuery.value)
    }

    @Test
    fun installFlow_startsInstallingDirectlyAndDismissesCleanly() {
        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)

        vm.installCustomJad(
            name = "Bounce Classic",
            vendor = "Nokia",
            version = "1.2",
            jadText = "MIDlet-Name: Bounce Classic\nMIDlet-Vendor: Nokia\nMIDlet-Version: 1.2\nMicroEdition-Profile: MIDP-2.0\nMIDlet-Permissions: javax.microedition.io.Connector.http"
        )
        // Allow launched coroutine on main looper to start installing
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val state = vm.installOverlay.value
        assertEquals(com.example.viewmodel.InstallStage.INSTALLING, state?.stage)
        assertEquals("Bounce Classic", state?.name)
        assertEquals("Games", state?.category)
        assertEquals(1, state?.declaredPermissions?.size)

        vm.dismissInstallOverlay()
        assertNull(vm.installOverlay.value)
    }

    @Test
    fun nokiaS40OsCamera_drivesLensZoomFiltersVideoAndKeypadCleanly() {
        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)

        vm.navigateTo(com.example.model.S40Screen.CameraApp)
        vm.openCameraSession(isVideo = false)
        assertEquals(true, com.example.nativeos.NokiaNativeBridge.cameraState().isOpen)
        assertEquals(false, vm.mediaState.value.cameraFrontLens)

        // Keypad zoom, lens switch, night mode, filter, grid
        vm.onKeyPress(com.example.model.S40Key.DPAD_UP)
        assertEquals(1.5f, vm.mediaState.value.cameraZoom, 0.01f)
        vm.onKeyPress(com.example.model.S40Key.NUM_0)
        assertEquals(true, vm.mediaState.value.cameraFrontLens)
        assertEquals(true, com.example.nativeos.NokiaNativeBridge.cameraState().frontLens)
        vm.onKeyPress(com.example.model.S40Key.NUM_1)
        assertEquals(true, vm.mediaState.value.cameraNightMode)
        vm.onKeyPress(com.example.model.S40Key.NUM_2)
        assertEquals("Greyscale", vm.mediaState.value.cameraFilter)

        // Shutter action delegation
        var shutterFired = false
        vm.activeScreenPrimaryAction = { isOpt -> if (!isOpt) shutterFired = true }
        vm.onKeyPress(com.example.model.S40Key.SELECT)
        assertEquals(true, shutterFired)

        // Video mode + recording lifecycle
        vm.openCameraSession(isVideo = true)
        vm.setCameraRecordingState(true, "/tmp/test_vid.mp4")
        assertEquals(true, vm.mediaState.value.videoRecording)
        assertEquals(true, com.example.nativeos.NokiaNativeBridge.cameraState().recording)
        vm.setCameraRecordingState(false)
        assertEquals(false, vm.mediaState.value.videoRecording)

        vm.closeCameraSession()
        assertEquals(false, com.example.nativeos.NokiaNativeBridge.cameraState().isOpen)
    }

    @Test
    fun nokiaBluetooth_registryAndScreensRouteCleanly() {
        assertEquals(true, com.example.nativeos.NokiaNativeBridge.btIsValidAddress("aa:bb:cc:11:22:33"))
        assertEquals(false, com.example.nativeos.NokiaNativeBridge.btIsValidAddress("not-a-mac"))
        assertEquals("AA:BB:CC:11:22:33", com.example.nativeos.NokiaNativeBridge.btNormalizeAddress(" aa:bb:cc:11:22:33 "))

        com.example.nativeos.NokiaNativeBridge.btClearScanResults()
        com.example.nativeos.NokiaNativeBridge.btUpsertDevice(
            address = "AA:00:00:00:00:01",
            name = "Nokia Headset",
            rssi = -55,
            deviceClass = com.example.nativeos.NokiaNativeBridge.BtDeviceClass.AUDIO,
            paired = true,
            connected = true
        )
        com.example.nativeos.NokiaNativeBridge.btUpsertDevice(
            address = "AA:00:00:00:00:02",
            name = "Nearby Phone",
            rssi = -64,
            deviceClass = com.example.nativeos.NokiaNativeBridge.BtDeviceClass.PHONE,
            paired = false,
            connected = false
        )

        val paired = com.example.nativeos.NokiaNativeBridge.btPairedDevices()
        assertEquals(1, paired.size)
        assertEquals("Nokia Headset", paired[0].name)
        assertEquals(true, paired[0].connected)

        val discovered = com.example.nativeos.NokiaNativeBridge.btDiscoveredDevices()
        assertEquals(1, discovered.size)
        assertEquals("Nearby Phone", discovered[0].name)

        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)

        vm.navigateTo(com.example.model.S40Screen.BluetoothManager)
        assertEquals(com.example.model.S40Screen.BluetoothManager, vm.currentScreen.value)

        vm.openBluetoothPairedDevices()
        assertEquals(com.example.model.S40Screen.BluetoothPaired, vm.currentScreen.value)

        // Sharing via Bluetooth routes to BluetoothManager when Bluetooth is off
        vm.setSetting("bluetooth_on", "false")
        vm.openShareSheet(com.example.platform.ShareRequest(title = "Test Photo", text = "photo"))
        vm.executeShareTarget(com.example.platform.ShareTarget.BLUETOOTH)
        assertEquals(com.example.model.S40Screen.BluetoothManager, vm.currentScreen.value)
        assertEquals("Test Photo", vm.pendingBluetoothShare.value?.title)
        vm.clearPendingBluetoothShare()
        assertNull(vm.pendingBluetoothShare.value)
    }

    @Test
    fun nokiaWifi_andHotspotRegistryAndRoutesWorkCleanly() {
        assertEquals(true, com.example.nativeos.NokiaNativeBridge.wifiIsValidSsid("Nokia-AP"))
        assertEquals(false, com.example.nativeos.NokiaNativeBridge.wifiIsValidSsid("   "))
        assertEquals("Home-5G", com.example.nativeos.NokiaNativeBridge.wifiNormalizeSsid(" Home-5G "))

        com.example.nativeos.NokiaNativeBridge.wifiClearScanResults()
        com.example.nativeos.NokiaNativeBridge.wifiUpsertNetwork(
            ssid = "CoffeeSpot",
            rssi = -70,
            freqMhz = 2412,
            security = com.example.nativeos.NokiaNativeBridge.WifiSecurity.OPEN,
            saved = false,
            connected = false
        )
        com.example.nativeos.NokiaNativeBridge.wifiUpsertNetwork(
            ssid = "Office-5G",
            rssi = -52,
            freqMhz = 5180,
            security = com.example.nativeos.NokiaNativeBridge.WifiSecurity.WPA2_PSK,
            saved = true,
            connected = true
        )
        val sorted = com.example.nativeos.NokiaNativeBridge.wifiAllNetworks()
        assertEquals(true, sorted.firstOrNull()?.ssid == "Office-5G")
        assertEquals(true, sorted.firstOrNull()?.connected == true)
        assertEquals("5 GHz", sorted.firstOrNull()?.bandLabel)

        com.example.nativeos.NokiaNativeBridge.hotspotSyncTelemetry(3, "192.168.43.1", "")
        assertEquals(3, com.example.nativeos.NokiaNativeBridge.hotspotClientCount())
        assertEquals("192.168.43.1", com.example.nativeos.NokiaNativeBridge.hotspotGatewayIp())

        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)

        vm.openWifiManager()
        assertEquals(com.example.model.S40Screen.WifiManager, vm.currentScreen.value)
        vm.openWifiNetworks()
        assertEquals(com.example.model.S40Screen.WifiNetworks, vm.currentScreen.value)

        // Clean up static bridge state
        com.example.nativeos.NokiaNativeBridge.wifiForgetNetwork("Office-5G")
        com.example.nativeos.NokiaNativeBridge.wifiForgetNetwork("CoffeeSpot")
        com.example.nativeos.NokiaNativeBridge.hotspotSyncTelemetry(0, "", "")
    }
}
