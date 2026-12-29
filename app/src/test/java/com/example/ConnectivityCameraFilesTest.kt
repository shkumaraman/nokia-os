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
@Config(sdk = [34])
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
}
