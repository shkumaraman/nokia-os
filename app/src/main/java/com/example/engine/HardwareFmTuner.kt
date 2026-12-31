package com.example.engine

import android.content.Context
import android.content.pm.PackageManager
import com.example.nativeos.NokiaNativeBridge
import java.io.File

/**
 * Hardware FM Tuner controller / capability probe.
 * Probes real device FM tuner hardware without any synthetic/mock audio fallback:
 *  1. Native C17 HAL (/dev/radio0 V4L2 or /dev/fm node via NokiaNativeBridge)
 *  2. Android BroadcastRadio system service / feature (API 28+)
 *  3. Known Android OEM FM receiver vendor services (Qualcomm / MediaTek / AOSP)
 */
object HardwareFmTuner {

    data class Capability(
        val available: Boolean,
        val driverLabel: String
    )

    private var activeTunerSession: Any? = null

    fun probe(context: Context): Capability {
        if (NokiaNativeBridge.radioHwAvailable()) {
            return Capability(available = true, driverLabel = "V4L2 FM (/dev/radio0)")
        }
        val devRadio = File("/dev/radio0")
        if (devRadio.exists()) {
            return Capability(available = true, driverLabel = "/dev/radio0")
        }
        val devFm = File("/dev/fm")
        if (devFm.exists()) {
            return Capability(available = true, driverLabel = "/dev/fm")
        }

        val pm = context.packageManager
        val hasBroadcastRadioFeature = runCatching {
            pm.hasSystemFeature("android.hardware.broadcastradio")
        }.getOrDefault(false)

        if (hasBroadcastRadioFeature) {
            val moduleCount = runCatching {
                val mgr = context.getSystemService("broadcastradio")
                if (mgr != null) {
                    val modules = ArrayList<Any>()
                    val listMethod = mgr.javaClass.getMethod("listModules", MutableList::class.java)
                    listMethod.invoke(mgr, modules)
                    modules.size
                } else 0
            }.getOrDefault(0)
            if (moduleCount > 0) {
                return Capability(available = true, driverLabel = "BroadcastRadio ($moduleCount)")
            }
        }

        val hasVendorFm = listOf(
            "com.qualcomm.qti.fmradio.FmReceiver",
            "qcom.fmradio.FmReceiver",
            "android.hardware.fmradio.FmReceiver",
            "com.mediatek.fmradio.FmRadioNative"
        ).any { cls ->
            runCatching { Class.forName(cls) }.isSuccess
        }
        if (hasVendorFm) {
            return Capability(available = true, driverLabel = "Vendor FM Tuner")
        }

        return Capability(available = false, driverLabel = "No FM chip")
    }

    fun openAndTune(context: Context, freqKhz: Int): Boolean {
        val cap = probe(context)
        if (!cap.available) return false

        if (NokiaNativeBridge.radioHwAvailable()) {
            if (NokiaNativeBridge.radioHwOpen()) {
                NokiaNativeBridge.radioSetHwFreqKhz(freqKhz)
                return true
            }
        }
        // Try BroadcastRadio RadioManager if available on Android 9+
        val opened = runCatching {
            val mgr = context.getSystemService("broadcastradio") ?: return@runCatching false
            val modules = ArrayList<Any>()
            mgr.javaClass.getMethod("listModules", MutableList::class.java).invoke(mgr, modules)
            val first = modules.firstOrNull() ?: return@runCatching false
            val id = first.javaClass.getMethod("getId").invoke(first) as? Int ?: return@runCatching false
            val cfgCls = Class.forName("android.hardware.radio.RadioManager\$BandConfig")
            val cbCls = Class.forName("android.hardware.radio.RadioTuner\$Callback")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(
                cbCls.classLoader,
                arrayOf(cbCls)
            ) { _, _, _ -> null }
            val openMethod = mgr.javaClass.getMethod(
                "openTuner",
                Int::class.javaPrimitiveType,
                cfgCls,
                Boolean::class.javaPrimitiveType,
                cbCls,
                android.os.Handler::class.java
            )
            val tuner = openMethod.invoke(mgr, id, null, true, proxy, null)
            activeTunerSession = tuner
            tuner != null
        }.getOrDefault(false)
        return opened
    }

    fun tuneFrequency(freqKhz: Int): Boolean {
        if (NokiaNativeBridge.radioHwAvailable()) {
            NokiaNativeBridge.radioSetHwFreqKhz(freqKhz)
            return true
        }
        val tuner = activeTunerSession ?: return false
        return runCatching {
            val selCls = Class.forName("android.hardware.radio.ProgramSelector")
            val createFm = selCls.getMethod(
                "createAmFmProgram",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            // BAND_FM = 1 in RadioManager
            val selector = createFm.invoke(null, 1, freqKhz)
            tuner.javaClass.getMethod("tune", selCls).invoke(tuner, selector)
            true
        }.getOrDefault(false)
    }

    fun seek(upward: Boolean): Int {
        if (NokiaNativeBridge.radioHwAvailable()) {
            return NokiaNativeBridge.radioHwSeek(upward)
        }
        val tuner = activeTunerSession
        if (tuner != null) {
            val ok = runCatching {
                // DIRECTION_UP = 0, DIRECTION_DOWN = 1
                val dir = if (upward) 0 else 1
                tuner.javaClass.getMethod(
                    "scan",
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType
                ).invoke(tuner, dir, true)
                true
            }.getOrDefault(false)
            if (ok) return NokiaNativeBridge.radioHwFreqKhz()
        }
        return NokiaNativeBridge.radioStepHwFreq(if (upward) 1 else -1)
    }

    fun close() {
        if (NokiaNativeBridge.radioHwAvailable()) {
            NokiaNativeBridge.radioHwClose()
        }
        runCatching {
            val tuner = activeTunerSession
            if (tuner != null) {
                tuner.javaClass.getMethod("close").invoke(tuner)
            }
        }
        activeTunerSession = null
    }
}
