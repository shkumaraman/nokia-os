package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.engine.PendingPermissionRequest
import com.example.engine.PermissionDecision
import com.example.engine.PermissionManager
import com.example.engine.SandboxPermission
import com.example.j2me.JarClassLoader
import com.example.j2me.MidpRuntimeBridge
import com.example.model.S40ThemePreset
import com.example.ui.S40PermissionPromptOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionFlowAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun promptChoicesFor_usesTwoOptionsForStandardAndThreeForHardwareSensitive() {
        val cameraChoices = PermissionManager.promptChoicesFor(SandboxPermission.CAMERA)
        assertEquals(3, cameraChoices.size)
        assertEquals("While using the app", cameraChoices[0].second)
        assertEquals("Only this time", cameraChoices[1].second)
        assertEquals("Don't allow", cameraChoices[2].second)

        val micChoices = PermissionManager.promptChoicesFor(SandboxPermission.MICROPHONE)
        assertEquals(3, micChoices.size)

        val locChoices = PermissionManager.promptChoicesFor(SandboxPermission.LOCATION)
        assertEquals(3, locChoices.size)

        val netChoices = PermissionManager.promptChoicesFor(SandboxPermission.INTERNET)
        assertEquals(2, netChoices.size)
        assertEquals(PermissionDecision.WHILE_USING to "Allow", netChoices[0])
        assertEquals(PermissionDecision.DONT_ALLOW to "Don't allow", netChoices[1])

        val vibChoices = PermissionManager.promptChoicesFor(SandboxPermission.VIBRATION)
        assertEquals(2, vibChoices.size)
        assertEquals("Allow", vibChoices[0].second)
        assertEquals("Don't allow", vibChoices[1].second)
    }

    @Test
    fun mapMidpPermissionToken_mapsKnownTokensAndRejectsUnknown() {
        assertEquals(SandboxPermission.INTERNET, PermissionManager.mapMidpPermissionToken("javax.microedition.io.Connector.https"))
        assertEquals(SandboxPermission.FILE_ACCESS, PermissionManager.mapMidpPermissionToken("javax.microedition.io.Connector.file.read"))
        assertEquals(SandboxPermission.CAMERA, PermissionManager.mapMidpPermissionToken("javax.microedition.media.control.VideoControl.getSnapshot"))
        assertEquals(SandboxPermission.CAMERA, PermissionManager.mapMidpPermissionToken("capture://image"))
        assertEquals(SandboxPermission.CALL_LOGS, PermissionManager.mapMidpPermissionToken("javax.microedition.pim.call_log.read"))
        assertEquals(SandboxPermission.PHONE, PermissionManager.mapMidpPermissionToken("javax.microedition.telephony.call"))
        assertEquals(SandboxPermission.SMS, PermissionManager.mapMidpPermissionToken("javax.microedition.io.Connector.sms"))
        assertEquals(SandboxPermission.CALENDAR, PermissionManager.mapMidpPermissionToken("javax.microedition.pim.EventList.read"))
        assertEquals(SandboxPermission.SENSORS, PermissionManager.mapMidpPermissionToken("javax.microedition.sensor.accelerometer"))
        assertEquals(SandboxPermission.VIBRATION, PermissionManager.mapMidpPermissionToken("vibration"))
        assertEquals(SandboxPermission.APP_STORAGE, PermissionManager.mapMidpPermissionToken("rms"))
        assertNull(PermissionManager.mapMidpPermissionToken("com.unknown.secret_api"))
        assertNull(PermissionManager.mapMidpPermissionToken("   "))
    }

    @Test
    fun supportsOneTime_onlyTrueForHardwareSensitivePermissions() {
        assertEquals(true, PermissionManager.supportsOneTime(SandboxPermission.CAMERA))
        assertEquals(true, PermissionManager.supportsOneTime(SandboxPermission.MICROPHONE))
        assertEquals(true, PermissionManager.supportsOneTime(SandboxPermission.LOCATION))
        assertEquals(false, PermissionManager.supportsOneTime(SandboxPermission.INTERNET))
        assertEquals(false, PermissionManager.supportsOneTime(SandboxPermission.CALL_LOGS))
        assertEquals(false, PermissionManager.supportsOneTime(SandboxPermission.SMS))
    }

    @Test
    fun midpRuntimeBridge_enforcesStrictNoFallbackPermissions() {
        val jar = File.createTempFile("perm_test_", ".jar")
        try {
            JarOutputStream(jar.outputStream()).use { jos ->
                jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
                jos.write("Manifest-Version: 1.0\r\nMIDlet-Name: Test\r\n".toByteArray())
                jos.closeEntry()
            }
            val loader = JarClassLoader(jar)
            val denyBridge = MidpRuntimeBridge(
                loader = loader,
                screenWidth = { 128 },
                screenHeight = { 160 },
                keyStatesProvider = { 0 },
                onSetCurrent = {},
                onRepaint = {},
                onFlushGraphics = {},
                onVibrate = {},
                onBeep = { _, _ -> },
                onLoadRms = { mutableMapOf() },
                onSaveRms = { _, _ -> },
                onDestroyRequested = {},
                onLog = {}
            )
            val defaultResult = denyBridge.invokeHostMethod(
                owner = "javax/microedition/midlet/MIDlet",
                name = "checkPermission",
                descriptor = "(Ljava/lang/String;)I",
                receiver = null,
                args = arrayOf("javax.microedition.io.Connector.http"),
                isStatic = false,
                isSpecial = false
            )
            assertEquals(com.example.j2me.HostCallResult.Handled(0), defaultResult)

            val deniedPlatformReq = denyBridge.invokeHostMethod(
                owner = "javax/microedition/midlet/MIDlet",
                name = "platformRequest",
                descriptor = "(Ljava/lang/String;)Z",
                receiver = null,
                args = arrayOf("https://example.com"),
                isStatic = false,
                isSpecial = false
            )
            assertEquals(com.example.j2me.HostCallResult.Handled(0), deniedPlatformReq)

            var createPlayerThrewSecurity = false
            try {
                denyBridge.invokeHostMethod(
                    owner = "javax/microedition/media/Manager",
                    name = "createPlayer",
                    descriptor = "(Ljava/lang/String;)Ljavax/microedition/media/Player;",
                    receiver = null,
                    args = arrayOf("capture://video"),
                    isStatic = true,
                    isSpecial = false
                )
            } catch (t: com.example.j2me.JvmThrowable) {
                createPlayerThrewSecurity = t.obj.className == "java/lang/SecurityException"
            }
            org.junit.Assert.assertTrue("Expected SecurityException for denied createPlayer", createPlayerThrewSecurity)

            var promptedToken: String? = null
            var beepCount = 0
            val dynamicBridge = MidpRuntimeBridge(
                loader = loader,
                screenWidth = { 128 },
                screenHeight = { 160 },
                keyStatesProvider = { 0 },
                onSetCurrent = {},
                onRepaint = {},
                onFlushGraphics = {},
                onVibrate = {},
                onBeep = { _, _ -> beepCount++ },
                onLoadRms = { mutableMapOf() },
                onSaveRms = { _, _ -> },
                onDestroyRequested = {},
                onLog = {},
                onCheckPermission = { token ->
                    when {
                        token.contains("http") -> 1
                        token.contains("media") -> -1
                        else -> -1
                    }
                },
                onRequestPermission = { token, cb ->
                    promptedToken = token
                    cb(false)
                }
            )
            val allowed = dynamicBridge.invokeHostMethod(
                "javax/microedition/midlet/MIDlet",
                "checkPermission",
                "(Ljava/lang/String;)I",
                null,
                arrayOf("javax.microedition.io.Connector.http"),
                false,
                false
            )
            val ask = dynamicBridge.invokeHostMethod(
                "javax/microedition/midlet/MIDlet",
                "checkPermission",
                "(Ljava/lang/String;)I",
                null,
                arrayOf("javax.microedition.location.LocationProvider"),
                false,
                false
            )
            assertEquals(com.example.j2me.HostCallResult.Handled(1), allowed)
            assertEquals(com.example.j2me.HostCallResult.Handled(-1), ask)

            dynamicBridge.invokeHostMethod(
                "javax/microedition/media/Manager",
                "playTone",
                "(III)V",
                null,
                arrayOf(69, 200, 80),
                true,
                false
            )
            assertEquals("media", promptedToken)
            assertEquals(0, beepCount)
        } finally {
            jar.delete()
        }
    }

    @Test
    fun permissionOverlay_rendersSoftkeyBadgesForNetworkAndCamera() {
        composeRule.setContent {
            S40PermissionPromptOverlay(
                request = PendingPermissionRequest(
                    appId = "net_app",
                    appName = "Mini Web",
                    permission = SandboxPermission.INTERNET,
                    reason = "Open HTTPS pages",
                    onResult = {}
                ),
                selectedIdx = 0,
                theme = S40ThemePreset.NOKIA_BLUE,
                onDecision = {}
            )
        }
        composeRule.onNodeWithText("Allow").assertIsDisplayed()
        composeRule.onNodeWithText("Don't allow").assertIsDisplayed()
        composeRule.onNodeWithText("L").assertIsDisplayed()
        composeRule.onNodeWithText("R").assertIsDisplayed()
        composeRule.onNodeWithText("Only this time").assertDoesNotExist()
    }

    @Test
    fun timeHelpers_convertBetween12hAmPmAnd24h() {
        assertEquals("19:30", com.example.viewmodel.S40ViewModel.normalizeTimeInputTo24h("07:30", is24h = false, amPm = "PM"))
        assertEquals("00:00", com.example.viewmodel.S40ViewModel.normalizeTimeInputTo24h("12:00", is24h = false, amPm = "AM"))
        assertEquals("12:15", com.example.viewmodel.S40ViewModel.normalizeTimeInputTo24h("1215", is24h = false, amPm = "PM"))
        assertEquals("07:05", com.example.viewmodel.S40ViewModel.normalizeTimeInputTo24h("0705", is24h = true, amPm = "AM"))
        assertNull(com.example.viewmodel.S40ViewModel.normalizeTimeInputTo24h("13:00", is24h = false, amPm = "PM"))
        assertEquals("07:30 PM", com.example.viewmodel.S40ViewModel.formatTimeForDisplay("19:30", time24h = false))
        assertEquals("19:30", com.example.viewmodel.S40ViewModel.formatTimeForDisplay("19:30", time24h = true))
        assertEquals("07:30" to "PM", com.example.viewmodel.S40ViewModel.split24hToDialogTime("19:30", is24h = false))
    }

    @Test
    fun undeclaredJar_blocksAllNetworkAndFileApisWithSecurityExceptionAndZeroPopups() {
        val jar = File.createTempFile("undeclared_net_file_", ".jar")
        try {
            JarOutputStream(jar.outputStream()).use { jos ->
                jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
                jos.write("Manifest-Version: 1.0\r\nMIDlet-Name: Untrusted\r\nMIDlet-1: Untrusted, , com.test.NoPerm\r\n".toByteArray())
                jos.closeEntry()
            }
            val loader = JarClassLoader(jar)
            val declared = PermissionManager.declaredPermissionsFromManifest(loader.manifestProps.entries.joinToString("\n") { "${it.key}: ${it.value}" })
            assertEquals(emptyList<SandboxPermission>(), declared)

            var popupRequests = 0
            val strictBridge = MidpRuntimeBridge(
                loader = loader,
                screenWidth = { 128 },
                screenHeight = { 160 },
                keyStatesProvider = { 0 },
                onSetCurrent = {},
                onRepaint = {},
                onFlushGraphics = {},
                onVibrate = {},
                onBeep = { _, _ -> },
                onLoadRms = { mutableMapOf() },
                onSaveRms = { _, _ -> },
                onDestroyRequested = {},
                onLog = {},
                onCheckPermission = { raw ->
                    val p = PermissionManager.mapMidpPermissionToken(raw)
                    if (p != null && p in declared) 1 else 0
                },
                onRequestPermission = { _, cb ->
                    popupRequests++
                    cb(false)
                }
            )

            val blockedUrls = listOf(
                "https://example.com",
                "http://example.com/secret",
                "socket://127.0.0.1:8080",
                "file:///etc/passwd"
            )
            blockedUrls.forEach { target ->
                var threwSecurity = false
                try {
                    strictBridge.invokeHostMethod(
                        owner = "javax/microedition/io/Connector",
                        name = "open",
                        descriptor = "(Ljava/lang/String;)Ljavax/microedition/io/Connection;",
                        receiver = null,
                        args = arrayOf(target),
                        isStatic = true,
                        isSpecial = false
                    )
                } catch (t: com.example.j2me.JvmThrowable) {
                    threwSecurity = t.obj.className == "java/lang/SecurityException"
                }
                org.junit.Assert.assertTrue("Expected SecurityException for undeclared $target", threwSecurity)
            }

            var fcBlocked = false
            try {
                strictBridge.invokeHostMethod(
                    owner = "javax/microedition/io/file/FileConnection",
                    name = "openInputStream",
                    descriptor = "()Ljava/io/InputStream;",
                    receiver = null,
                    args = emptyArray(),
                    isStatic = false,
                    isSpecial = false
                )
            } catch (t: com.example.j2me.JvmThrowable) {
                fcBlocked = t.obj.className == "java/lang/SecurityException"
            }
            org.junit.Assert.assertTrue("Expected SecurityException for undeclared FileConnection", fcBlocked)

            val platHttp = strictBridge.invokeHostMethod(
                "javax/microedition/midlet/MIDlet",
                "platformRequest",
                "(Ljava/lang/String;)Z",
                null,
                arrayOf("https://example.com"),
                false,
                false
            )
            val platFile = strictBridge.invokeHostMethod(
                "javax/microedition/midlet/MIDlet",
                "platformRequest",
                "(Ljava/lang/String;)Z",
                null,
                arrayOf("file:///etc/passwd"),
                false,
                false
            )
            assertEquals(com.example.j2me.HostCallResult.Handled(0), platHttp)
            assertEquals(com.example.j2me.HostCallResult.Handled(0), platFile)
            assertEquals("Undeclared permissions must never show permission popups", 0, popupRequests)
        } finally {
            jar.delete()
        }
    }
}
