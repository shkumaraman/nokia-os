package com.example

import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40ProfileId
import com.example.model.stringsFor
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.screens.LanguagePickerScreen
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IndianEmergencyAndLanguagesAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        S40SystemActions.testSimOverride = DeviceSimInfo(
            status = DeviceSimStatus.NO_SIM,
            operatorLabel = "No SIM",
            sim1Ready = false,
            sim2Ready = false,
            sim1Label = "",
            sim2Label = ""
        )
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
        kotlinx.coroutines.runBlocking<Unit> {
            val dao = com.example.data.S40Database.getInstance(app).dao()
            dao.upsertSetting(com.example.data.SettingsEntity("flight_mode", "false"))
            dao.upsertSetting(com.example.data.SettingsEntity("active_profile", "general"))
        }
    }

    private fun awaitCondition(timeoutMs: Long = 2500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
            if (predicate()) return
            Thread.sleep(10)
        }
        assertTrue("Timed out waiting for condition", predicate())
    }

    @Test
    fun allIndianEmergencyNumbersBypassFlightModeNoSimPinPukBarringAndFdn() {
        val indianEmergencyNumbers = mapOf(
            "112" to "National Emergency",
            "100" to "Police",
            "101" to "Fire",
            "102" to "Ambulance",
            "108" to "Emergency Ambulance",
            "1098" to "Childline",
            "181" to "Women Helpline",
            "1091" to "Women Helpline",
            "1090" to "Women Powerline",
            "1930" to "Cyber Crime Helpline",
            "1070" to "State Disaster",
            "1077" to "District Disaster",
            "1078" to "NDMA Disaster",
            "1073" to "Road Accident",
            "1033" to "Highway Emergency",
            "104" to "Health Helpline",
            "1097" to "AIDS Helpline",
            "139" to "Railway Emergency",
            "1551" to "Kisan Call Centre",
            "14416" to "Tele-MANAS",
            "14567" to "Senior Citizen Helpline"
        )
        for ((num, expectedLabel) in indianEmergencyNumbers) {
            assertTrue("Expected $num to be emergency", NokiaNativeBridge.telIsEmergency(num))
            assertEquals(expectedLabel, NokiaNativeBridge.telEmergencyServiceLabel(num))
            assertEquals(
                "Emergency $num must bypass flightMode, absent SIM, PUK, barring, FDN",
                NokiaNativeBridge.CallAuthResult.ALLOW_EMERGENCY,
                NokiaNativeBridge.telEvaluateCall(
                    rawNumber = num,
                    flightMode = true,
                    simState = NokiaNativeBridge.SimStateId.ABSENT,
                    pukBlocked = true,
                    barOutgoing = true,
                    barInternational = true,
                    fixedDialling = true,
                    inContacts = false
                )
            )
        }

        // Normal numbers must remain blocked in Flight mode
        assertEquals(
            NokiaNativeBridge.CallAuthResult.ERR_FLIGHT_MODE,
            NokiaNativeBridge.telEvaluateCall(
                rawNumber = "9876543210",
                flightMode = true,
                simState = NokiaNativeBridge.SimStateId.READY,
                pukBlocked = false,
                barOutgoing = false,
                barInternational = false,
                fixedDialling = false,
                inContacts = true
            )
        )
    }

    @Test
    fun lockedKeypadAllowsIndianEmergencyDialingEvenInFlightModeAndNoSim() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.setSetting("flight_mode", "true")
        awaitCondition { vm.settings.value.flightMode }

        // Lock keypad via long-press * on Standby
        vm.onKeyLongPress(S40Key.STAR)
        assertTrue(vm.keyguardLocked.value)

        // Normal number blocked while locked
        vm.onKeyPress(S40Key.NUM_9)
        vm.onKeyPress(S40Key.NUM_8)
        vm.onKeyPress(S40Key.CALL)
        assertNull(vm.inCall.value)
        assertEquals("", vm.lockedEmergencyBuffer.value)

        // Type 112 and press CALL -> places emergency call immediately bypassing lock, flight mode & No SIM
        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_2)
        assertEquals("112", vm.lockedEmergencyBuffer.value)
        vm.onKeyPress(S40Key.CALL)

        val call = vm.inCall.value
        assertNotNull(call)
        assertEquals("112", call?.number)
        assertEquals("National Emergency", call?.contactName)
        assertEquals("Emergency", call?.simSlot)
        vm.endCall()
    }

    @Test
    fun all22IndianLanguagesAreSupportedWithNativeStringsAndRtlFlags() {
        val indian = S40Language.indianLanguages
        assertEquals(22, indian.size)
        assertEquals(26, S40Language.entries.size)

        val expectedCodes = setOf(
            "as", "bn", "brx", "doi", "gu", "hi", "kn", "ks", "kok", "mai", "ml",
            "mni", "mr", "ne", "or", "pa", "sa", "sat", "sd", "ta", "te", "ur"
        )
        assertEquals(expectedCodes, indian.map { it.code }.toSet())

        for (lang in S40Language.entries) {
            assertEquals(lang.code, NokiaNativeBridge.settingsNormalizeLanguageCode(lang.code))
            assertTrue(NokiaNativeBridge.settingsLanguageLabel(lang.code).isNotBlank())
            val s = stringsFor(lang)
            assertTrue("menu blank for ${lang.code}", s.menu.isNotBlank())
            assertTrue("settings blank for ${lang.code}", s.settings.isNotBlank())
            assertTrue("unlock blank for ${lang.code}", s.unlock.isNotBlank())
        }

        assertTrue(NokiaNativeBridge.settingsIsRtlLanguage("ur"))
        assertTrue(NokiaNativeBridge.settingsIsRtlLanguage("sd"))
        assertTrue(NokiaNativeBridge.settingsIsRtlLanguage("ks"))
        assertFalse(NokiaNativeBridge.settingsIsRtlLanguage("hi"))
        assertFalse(NokiaNativeBridge.settingsIsRtlLanguage("ta"))
    }

    @Test
    fun languagePickerScreenDisplaysAndSelectsIndianLanguages() {
        var picked: S40Language? = null
        composeRule.setContent {
            Box(modifier = Modifier.height(640.dp)) {
                LanguagePickerScreen(
                    settings = S40Settings(language = S40Language.EN),
                    selectedIndex = 0,
                    onSelect = {},
                    onApply = { picked = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("22 Indian languages + International (26)").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("language_item_ta"))
        composeRule.onNodeWithTag("language_item_ta").performClick()
        assertEquals(S40Language.TA, picked)
    }

    @Test
    fun emergencyAlertSilentOverrideAndVibrationPermissionVerified() {
        assertTrue(NokiaNativeBridge.alertIsMandatoryCategory(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY))
        assertFalse(NokiaNativeBridge.alertIsMandatoryCategory(NokiaNativeBridge.AlertCategory.EXTREME_THREAT))
        assertTrue(NokiaNativeBridge.alertShouldOverrideSilent(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY))
        assertTrue(NokiaNativeBridge.alertShouldOverrideSilent(NokiaNativeBridge.AlertCategory.EXTREME_THREAT))
        assertTrue(NokiaNativeBridge.alertShouldOverrideSilent(NokiaNativeBridge.AlertCategory.SEVERE_THREAT))
        assertFalse(NokiaNativeBridge.alertShouldOverrideSilent(NokiaNativeBridge.AlertCategory.AMBER_ALERT))
        assertFalse(NokiaNativeBridge.alertShouldOverrideSilent(NokiaNativeBridge.AlertCategory.TEST_ALERT))

        // Critical alert dispatch succeeds even while active profile is Silent
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.setSetting("active_profile", S40ProfileId.SILENT.id)
        awaitCondition { vm.settings.value.activeProfile == S40ProfileId.SILENT && vm.settings.value.isSilent }
        assertTrue(vm.dispatchEmergencyAlert(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY, "Alert", "Body"))
        assertNotNull(vm.activeEmergencyAlert.value)
        vm.dismissEmergencyAlert()

        // Verify VIBRATE permission is declared in AndroidManifest.xml
        val pkgInfo = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue("android.permission.VIBRATE missing", "android.permission.VIBRATE" in perms)
    }

    @Test
    fun all12BundledNotoSansFontAssetsExistAndAreValidTrueTypeBinaries() {
        val expectedFonts = listOf(
            "noto_sans.ttf",
            "noto_sans_devanagari.ttf",
            "noto_sans_bengali.ttf",
            "noto_sans_gurmukhi.ttf",
            "noto_sans_gujarati.ttf",
            "noto_sans_oriya.ttf",
            "noto_sans_tamil.ttf",
            "noto_sans_telugu.ttf",
            "noto_sans_kannada.ttf",
            "noto_sans_malayalam.ttf",
            "noto_sans_ol_chiki.ttf",
            "noto_sans_arabic.ttf"
        )
        val bundled = app.assets.list("fonts")?.toSet().orEmpty()
        for (fontName in expectedFonts) {
            assertTrue("Missing bundled font asset fonts/$fontName", fontName in bundled)
            app.assets.open("fonts/$fontName").use { stream ->
                val bytes = stream.readBytes()
                assertTrue("Font $fontName is too small (${bytes.size} bytes)", bytes.size > 10_000)
                // Standard TrueType sfnt signature: 0x00010000
                assertEquals("Invalid TTF header in $fontName", 0x00, bytes[0].toInt() and 0xFF)
                assertEquals("Invalid TTF header in $fontName", 0x01, bytes[1].toInt() and 0xFF)
                assertEquals("Invalid TTF header in $fontName", 0x00, bytes[2].toInt() and 0xFF)
                assertEquals("Invalid TTF header in $fontName", 0x00, bytes[3].toInt() and 0xFF)
            }
        }
        // Safe no-op when libnokia_os.so is absent in JVM unit tests
        assertEquals(0, NokiaNativeBridge.initFonts(app.assets))
    }
}
