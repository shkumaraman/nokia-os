package com.example.accessibility

import android.content.Context
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.example.engine.S40Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AnnouncementPriority {
    POLITE,
    ASSERTIVE
}

data class AccessibilityConfig(
    val highContrastFocus: Boolean = false,
    val selectionHighlightHighContrast: Boolean = false,
    val pointerSpeed: Float = 1.0f,
    val textScale: Float = 1.0f,
    val longPressMs: Long = 420L,
    val keyRepeatMs: Long = 140L,
    val announcementsEnabled: Boolean = true,
    val ttsEnabled: Boolean = false
) {
    companion object {
        fun fromSettings(settings: S40Settings): AccessibilityConfig = AccessibilityConfig(
            highContrastFocus = settings.a11yHighContrastFocus,
            selectionHighlightHighContrast = settings.a11ySelectionHighlight,
            pointerSpeed = settings.a11yPointerSpeed.coerceIn(0.5f, 3.0f),
            textScale = settings.fontScale.coerceIn(0.85f, 1.6f),
            longPressMs = settings.a11yLongPressMs.coerceIn(250L, 1000L),
            keyRepeatMs = settings.a11yKeyRepeatMs.coerceIn(60L, 300L),
            announcementsEnabled = settings.a11yAnnouncements,
            ttsEnabled = settings.a11yTtsEnabled
        )
    }
}

/**
 * Platform-independent accessibility provider contract (Android or Linux backend).
 * Implementations must remain strictly non-blocking when assistive services are absent.
 */
interface AccessibilityProvider {
    fun isScreenReaderActive(): Boolean
    fun announce(message: String, priority: AnnouncementPriority): Boolean
    fun speak(message: String, interruptPrevious: Boolean): Boolean
    fun stopSpeaking()
    fun release() {}
}

class NoOpAccessibilityProvider : AccessibilityProvider {
    val recordedAnnouncements = mutableListOf<String>()
    override fun isScreenReaderActive(): Boolean = false
    override fun announce(message: String, priority: AnnouncementPriority): Boolean {
        recordedAnnouncements.add(message)
        return false
    }
    override fun speak(message: String, interruptPrevious: Boolean): Boolean = false
    override fun stopSpeaking() {}
}

class AndroidAccessibilityProvider(
    private val context: Context
) : AccessibilityProvider {

    private val a11yManager: AccessibilityManager?
        get() = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady: Boolean = false
    private var ttsAttempted: Boolean = false

    override fun isScreenReaderActive(): Boolean {
        return try {
            val mgr = a11yManager ?: return false
            mgr.isEnabled && mgr.isTouchExplorationEnabled
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun announce(message: String, priority: AnnouncementPriority): Boolean {
        if (message.isBlank()) return false
        return try {
            val mgr = a11yManager ?: return false
            if (!mgr.isEnabled) return false
            @Suppress("DEPRECATION")
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT).apply {
                className = context.javaClass.name
                packageName = context.packageName
                text.add(message)
            }
            mgr.sendAccessibilityEvent(event)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun speak(message: String, interruptPrevious: Boolean): Boolean {
        if (message.isBlank()) return false
        ensureTtsInitialized()
        val engine = tts ?: return false
        if (!ttsReady) return false
        return try {
            val queueMode = if (interruptPrevious) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(message, queueMode, null, "nokia_a11y_${System.nanoTime()}") == TextToSpeech.SUCCESS
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: RuntimeException) {
            // Non-blocking fallback
        }
    }

    override fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: RuntimeException) {
            // Ignore shutdown issues
        } finally {
            tts = null
            ttsReady = false
            ttsAttempted = false
        }
    }

    private fun ensureTtsInitialized() {
        if (ttsAttempted) return
        ttsAttempted = true
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    runCatching { tts?.language = Locale.getDefault() }
                }
            }
        } catch (_: RuntimeException) {
            tts = null
            ttsReady = false
        }
    }
}

/**
 * Shared Nokia OS accessibility coordinator exposed to Compose & ViewModel.
 */
object NokiaAccessibility {
    private val _config = MutableStateFlow(AccessibilityConfig())
    val config: StateFlow<AccessibilityConfig> = _config.asStateFlow()

    private val _lastAnnouncement = MutableStateFlow("")
    val lastAnnouncement: StateFlow<String> = _lastAnnouncement.asStateFlow()

    @Volatile
    private var provider: AccessibilityProvider = NoOpAccessibilityProvider()

    fun installAndroidProvider(context: Context) {
        provider.release()
        provider = AndroidAccessibilityProvider(context.applicationContext)
    }

    fun setProvider(newProvider: AccessibilityProvider) {
        provider.release()
        provider = newProvider
    }

    fun updateConfig(newConfig: AccessibilityConfig) {
        val clamped = newConfig.copy(
            pointerSpeed = newConfig.pointerSpeed.coerceIn(0.5f, 3.0f),
            textScale = newConfig.textScale.coerceIn(0.85f, 1.6f),
            longPressMs = newConfig.longPressMs.coerceIn(250L, 1000L),
            keyRepeatMs = newConfig.keyRepeatMs.coerceIn(60L, 300L)
        )
        _config.value = clamped
        if (!clamped.ttsEnabled) {
            provider.stopSpeaking()
        }
    }

    fun isScreenReaderActive(): Boolean = provider.isScreenReaderActive()

    fun announce(message: String, priority: AnnouncementPriority = AnnouncementPriority.POLITE) {
        if (message.isBlank()) return
        val cfg = _config.value
        _lastAnnouncement.value = message
        if (cfg.announcementsEnabled) {
            provider.announce(message, priority)
        }
        if (cfg.ttsEnabled) {
            provider.speak(message, interruptPrevious = priority == AnnouncementPriority.ASSERTIVE)
        }
    }

    fun announceFocus(label: String, roleHint: String = "") {
        val text = if (roleHint.isNotBlank()) "$label, $roleHint" else label
        announce(text, AnnouncementPriority.POLITE)
    }

    fun announceClipboardAction(message: String) {
        announce(message, AnnouncementPriority.ASSERTIVE)
    }

    fun stopSpeaking() {
        provider.stopSpeaking()
    }
}
