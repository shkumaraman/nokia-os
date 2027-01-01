package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.model.NokiaKey
import com.example.platform.NokiaHalHostAdapter
import com.example.ui.NokiaPhoneShell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThinHostContractTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun nokiaKeyCodesMatchHalEnumContiguously() {
        val codes = NokiaKey.entries.map { it.nativeCode }
        assertEquals((1..21).toList(), codes)
        assertEquals(NokiaKey.DPAD_UP, NokiaKey.fromNativeCode(1))
        assertEquals(NokiaKey.HASH, NokiaKey.fromNativeCode(21))
    }

    @Test
    fun hostAdapterExposesAllJniCallbacks() {
        val expectedMethods = listOf(
            "onHostSetSurfaceMode" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java, Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!),
            "onHostRequestAction" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java, String::class.java),
            "onSetBrightness" to arrayOf(Int::class.javaPrimitiveType!!),
            "onBeep" to arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
            "onAudioVolume" to arrayOf(Int::class.javaPrimitiveType!!),
            "onAudioStop" to emptyArray(),
            "onAudioRecStart" to arrayOf(String::class.java),
            "onAudioRecPause" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onAudioRecStop" to emptyArray(),
            "onAudioRecAmplitude" to emptyArray(),
            "onAudioSetEqPreset" to arrayOf(Int::class.javaPrimitiveType!!),
            "onVibrate" to arrayOf(Int::class.javaPrimitiveType!!),
            "onSetTorch" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onShutdown" to emptyArray(),
            "onUsbSetMode" to arrayOf(Int::class.javaPrimitiveType!!),
            "onMediaOpen" to arrayOf(String::class.java, Int::class.javaPrimitiveType!!),
            "onMediaPlay" to emptyArray(),
            "onMediaPause" to emptyArray(),
            "onMediaStop" to emptyArray(),
            "onMediaSeek" to arrayOf(Long::class.javaPrimitiveType!!),
            "onMediaSetVolume" to arrayOf(Int::class.javaPrimitiveType!!),
            "onMediaSetMuted" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onCamAvailable" to emptyArray(),
            "onCamOpen" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onCamClose" to emptyArray(),
            "onCamCapturePhoto" to arrayOf(String::class.java),
            "onCamStartRec" to arrayOf(String::class.java),
            "onCamStopRec" to emptyArray(),
            "onCamPauseRec" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onCamZoom" to arrayOf(Float::class.javaPrimitiveType!!),
            "onCamSwitchLens" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onCamFilter" to arrayOf(Int::class.javaPrimitiveType!!),
            "onCamWb" to arrayOf(Int::class.javaPrimitiveType!!),
            "onCamNight" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onCamFlash" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onRadioPlayStream" to arrayOf(String::class.java),
            "onRadioStopStream" to emptyArray(),
            "onRadioFetchDirectory" to arrayOf(String::class.java, String::class.java),
            "onBtAvailable" to emptyArray(),
            "onBtSetEnabled" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onBtSetDiscoverable" to arrayOf(Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
            "onBtSetName" to arrayOf(String::class.java),
            "onBtStartScan" to emptyArray(),
            "onBtStopScan" to emptyArray(),
            "onBtPair" to arrayOf(String::class.java),
            "onBtUnpair" to arrayOf(String::class.java),
            "onBtConnect" to arrayOf(String::class.java),
            "onBtDisconnect" to arrayOf(String::class.java),
            "onBtSendFile" to arrayOf(String::class.java, String::class.java),
            "onWifiAvailable" to emptyArray(),
            "onWifiSetEnabled" to arrayOf(Boolean::class.javaPrimitiveType!!),
            "onWifiStartScan" to emptyArray(),
            "onWifiConnect" to arrayOf(String::class.java, String::class.java, Int::class.javaPrimitiveType!!),
            "onWifiDisconnect" to emptyArray(),
            "onWifiForget" to arrayOf(String::class.java),
            "onHotspotAvailable" to emptyArray(),
            "onHotspotSetEnabled" to arrayOf(Boolean::class.javaPrimitiveType!!, String::class.java, String::class.java, String::class.java),
            "onTelGetImei" to emptyArray(),
            "onTelPlaceCall" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java),
            "onTelEndCall" to emptyArray(),
            "onTelSendDtmf" to arrayOf(Char::class.javaPrimitiveType!!),
            "onTelSendSms" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java, String::class.java),
            "onTelSendUssd" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java),
            "onTelSendMms" to arrayOf(Int::class.javaPrimitiveType!!, String::class.java, String::class.java, String::class.java, String::class.java),
            "onTelSetCallDivert" to arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, String::class.java),
            "onTelSetCallBarring" to arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, String::class.java),
            "onMailSendSmtp" to arrayOf(String::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, String::class.java, String::class.java, String::class.java, String::class.java, String::class.java),
            "onMailSyncImap" to arrayOf(String::class.java, Int::class.javaPrimitiveType!!, String::class.java, String::class.java, Int::class.javaPrimitiveType!!),
            "onLocAvailable" to emptyArray(),
            "onLocGetFix" to emptyArray(),
            "onClipboardWrite" to arrayOf(String::class.java, Boolean::class.javaPrimitiveType!!),
            "onClipboardRead" to emptyArray(),
            "onClipboardHasText" to emptyArray(),
            "onClipboardClear" to emptyArray(),
            "onShareText" to arrayOf(String::class.java, String::class.java),
            "onShareUrl" to arrayOf(String::class.java, String::class.java),
            "onA11yAnnounce" to arrayOf(String::class.java, Int::class.javaPrimitiveType!!),
            "onA11ySpeak" to arrayOf(String::class.java, Boolean::class.javaPrimitiveType!!),
            "onA11yStopSpeaking" to emptyArray()
        )
        val cls = NokiaHalHostAdapter::class.java
        for ((name, params) in expectedMethods) {
            assertNotNull("Missing JNI callback method: $name", cls.getMethod(name, *params))
        }
    }

    @Test
    fun phoneShellRendersAllHardwareKeypadTestTags() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val pressed = mutableListOf<NokiaKey>()
        composeRule.setContent {
            NokiaPhoneShell(
                lastPressedKey = null,
                onKeyPress = { pressed.add(it) },
                onKeyLongPress = {},
                torchOn = false
            ) {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
        val expectedTags = listOf(
            "hardware_torch_led",
            "key_soft_left",
            "key_soft_right",
            "key_call",
            "key_end_power",
            "key_select",
            "key_dpad_up",
            "key_dpad_down",
            "key_dpad_left",
            "key_dpad_right",
            "key_num_1",
            "key_num_5",
            "key_num_0",
            "key_star",
            "key_hash"
        )
        for (tag in expectedTags) {
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
        assertNotNull(ctx)
    }
}
