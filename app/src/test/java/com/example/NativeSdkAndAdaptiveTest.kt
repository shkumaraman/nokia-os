package com.example

import com.example.engine.J2meHostBridge
import com.example.engine.J2meRuntime
import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge
import com.example.sdk.NokiaDisplayProfile
import com.example.sdk.NokiaScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NativeSdkAndAdaptiveTest {

    @Test
    fun adaptiveViewportFillsPhysicalScreenWithDensityScaling() {
        val vp = NokiaNativeBridge.computeJvmFallback(
            physW = 512,
            physH = 640,
            dpi = 320,
            targetW = 128,
            targetH = 160,
            mode = NokiaScaleMode.ADAPTIVE
        )
        assertEquals(0, vp.vpX)
        assertEquals(0, vp.vpY)
        assertEquals(512, vp.vpW)
        assertEquals(640, vp.vpH)
        assertEquals(256, vp.logicalW)
        assertEquals(320, vp.logicalH)
        assertEquals(200, vp.scalePercent)
    }

    @Test
    fun integerScalingCentersPixelPerfectClassicCanvas() {
        val vp = NokiaNativeBridge.computeJvmFallback(
            physW = 540,
            physH = 700,
            dpi = 240,
            targetW = 128,
            targetH = 160,
            mode = NokiaScaleMode.INTEGER
        )
        // 4 * 128 = 512 <= 540 and 4 * 160 = 640 <= 700 -> 4x integer multiplier
        assertEquals(512, vp.vpW)
        assertEquals(640, vp.vpH)
        assertEquals(14, vp.vpX)
        assertEquals(30, vp.vpY)
        assertEquals(400, vp.scalePercent)
    }

    @Test
    fun aspectFitLetterboxesWideLandscapeDisplayCleanly() {
        val vp = NokiaNativeBridge.computeJvmFallback(
            physW = 800,
            physH = 400,
            dpi = 240,
            targetW = 128,
            targetH = 160,
            mode = NokiaScaleMode.ASPECT_FIT
        )
        assertEquals(400, vp.vpH)
        assertEquals(320, vp.vpW)
        assertEquals(240, vp.vpX)
        assertEquals(0, vp.vpY)
    }

    @Test
    fun j2meRuntimeAdaptsGridAndClampsOnLiveViewportChange() {
        val host = object : J2meHostBridge {
            override fun requestPermission(
                appId: String,
                appName: String,
                permission: com.example.engine.SandboxPermission,
                reason: String,
                onResult: (Boolean) -> Unit
            ) = onResult(true)
            override fun vibrate(ms: Long) = Unit
            override fun beep(freq: Double, ms: Int) = Unit
            override fun saveRms(appId: String, rmsJson: String) = Unit
            override fun showToast(text: String) = Unit
        }
        val rt = J2meRuntime(host)
        NokiaNativeBridge.initialize(physW = 720, physH = 900, dpi = 240)
        rt.startApp(
            appId = "snake",
            appName = "Snake EX",
            midletClass = "SnakeMidlet",
            initialRmsJson = "{}",
            displayProfile = NokiaDisplayProfile.AUTO_NATIVE,
            scaleMode = NokiaScaleMode.ADAPTIVE
        )
        val snap1 = rt.snapshot.value
        assertTrue(snap1.gridCols >= 16)
        assertTrue(snap1.gridRows >= 14)

        val smallVp = NokiaNativeBridge.computeJvmFallback(512, 640, 240, 128, 160, NokiaScaleMode.ASPECT_FIT)
        rt.onViewportChanged(smallVp)
        val snap2 = rt.snapshot.value
        assertEquals(16, snap2.gridCols)
        assertEquals(14, snap2.gridRows)
        assertTrue(snap2.snakeBody.all { (x, y) -> x in 0 until snap2.gridCols && y in 0 until snap2.gridRows })

        rt.handleKey(S40Key.DPAD_DOWN)
        rt.tick()
        assertEquals(2, rt.snapshot.value.snakeDir)

        rt.startApp(
            appId = "space",
            appName = "Space Impact",
            midletClass = "SpaceImpactMidlet",
            initialRmsJson = "{}",
            displayProfile = NokiaDisplayProfile.QVGA_240,
            scaleMode = NokiaScaleMode.ADAPTIVE
        )
        assertTrue(rt.snapshot.value.gridCols >= 17)
        rt.handleKey(S40Key.SELECT)
        assertTrue(rt.snapshot.value.bullets.isNotEmpty())
    }
}
