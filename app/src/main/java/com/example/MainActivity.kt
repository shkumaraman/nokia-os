package com.example

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.BootCrashManager
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.ui.NokiaPhoneShell
import com.example.ui.S40DisplayHost
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.S40ViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: S40ViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BootCrashManager.installUncaughtHandler(applicationContext)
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
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            MyApplicationTheme(activeTheme = settings.theme) {
                val lastKey by viewModel.lastPressedKey.collectAsStateWithLifecycle()
                val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
                val torchOn by viewModel.torchEnabled.collectAsStateWithLifecycle()
                val simPicker by viewModel.simPickerPrompt.collectAsStateWithLifecycle()
                val activeDialog by viewModel.dialog.collectAsStateWithLifecycle()
                val contextMenu by viewModel.contextMenu.collectAsStateWithLifecycle()
                val pendingPerm by viewModel.pendingPermission.collectAsStateWithLifecycle()
                val usbPrompt by viewModel.usbPromptVisible.collectAsStateWithLifecycle()
                val shareReq by viewModel.shareSheetRequest.collectAsStateWithLifecycle()
                val installOverlay by viewModel.installOverlay.collectAsStateWithLifecycle()
                val standbyFocus by viewModel.standbyFocusIdx.collectAsStateWithLifecycle()
                val media by viewModel.mediaState.collectAsStateWithLifecycle()
                val isVideoFullscreen = media.videoFullscreen && currentScreen is S40Screen.VideoPlayer
                val focusRequester = remember { FocusRequester() }
                val canNavigateBack = currentScreen !is S40Screen.Standby ||
                    simPicker != null ||
                    activeDialog != null ||
                    contextMenu.isNotEmpty() ||
                    pendingPerm != null ||
                    usbPrompt ||
                    shareReq != null ||
                    installOverlay != null ||
                    standbyFocus >= 0

                BackHandler(enabled = canNavigateBack) {
                    viewModel.navigateBack()
                }

                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                    suppressSystemIme()
                }

                LaunchedEffect(currentScreen) {
                    suppressSystemIme()
                }

                LaunchedEffect(isVideoFullscreen) {
                    runCatching {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        if (isVideoFullscreen) {
                            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            controller.hide(WindowInsetsCompat.Type.systemBars())
                        } else {
                            controller.show(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                }

                var endPowerLongPressTriggered by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0D1117))
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            val mapped = mapAndroidKey(event.nativeKeyEvent.keyCode)
                            if (mapped != null) {
                                when (event.type) {
                                    KeyEventType.KeyDown -> {
                                        val repeat = event.nativeKeyEvent.repeatCount
                                        val isDirectional = mapped == S40Key.DPAD_UP ||
                                            mapped == S40Key.DPAD_DOWN ||
                                            mapped == S40Key.DPAD_LEFT ||
                                            mapped == S40Key.DPAD_RIGHT
                                        if (mapped == S40Key.END_POWER) {
                                            when {
                                                repeat == 0 -> endPowerLongPressTriggered = false
                                                event.nativeKeyEvent.isLongPress || repeat >= 6 || endPowerLongPressTriggered -> {
                                                    viewModel.onKeyLongPress(mapped, isRepeat = endPowerLongPressTriggered)
                                                    endPowerLongPressTriggered = true
                                                }
                                            }
                                        } else {
                                            when {
                                                event.nativeKeyEvent.isLongPress -> viewModel.onKeyLongPress(mapped, isRepeat = repeat > 1)
                                                isDirectional && repeat >= 4 && repeat % 2 == 0 -> viewModel.onKeyLongPress(mapped, isRepeat = true)
                                                repeat == 0 -> viewModel.onKeyPress(mapped)
                                            }
                                        }
                                        true
                                    }
                                    KeyEventType.KeyUp -> {
                                        if (mapped == S40Key.END_POWER) {
                                            if (!endPowerLongPressTriggered) {
                                                viewModel.onKeyPress(mapped)
                                            }
                                            endPowerLongPressTriggered = false
                                        }
                                        viewModel.onKeyRelease(mapped)
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                ) {
                    NokiaPhoneShell(
                        model = settings.modelProfile,
                        lastPressedKey = lastKey,
                        onKeyPress = { viewModel.onKeyPress(it) },
                        onKeyLongPress = { viewModel.onKeyLongPress(it, isRepeat = false) },
                        onKeyLongPressRepeat = { viewModel.onKeyLongPress(it, isRepeat = true) },
                        onKeyRelease = { viewModel.onKeyRelease(it) },
                        torchOn = torchOn,
                        hapticEnabled = settings.hapticFeedback && !settings.batterySaver,
                        longPressMs = settings.a11yLongPressMs,
                        keyRepeatMs = settings.a11yKeyRepeatMs,
                        allowDisplayTouch = currentScreen is S40Screen.WebBrowserView || currentScreen is S40Screen.VideoPlayer,
                        isFullscreen = isVideoFullscreen
                    ) {
                        S40DisplayHost(vm = viewModel)
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        suppressSystemIme()
        viewModel.refreshSimState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            suppressSystemIme()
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

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= TRIM_MEMORY_BACKGROUND -> viewModel.notifyBrowserMemoryPressure(2)
            level >= TRIM_MEMORY_UI_HIDDEN -> viewModel.notifyBrowserMemoryPressure(1)
        }
    }

    // System/gesture back is handled by Compose BackHandler above; this only maps hardware/emulator key events to S40 Soft Right.
    @SuppressLint("GestureBackNavigation")
    private fun mapAndroidKey(code: Int): S40Key? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> S40Key.DPAD_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> S40Key.DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> S40Key.DPAD_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> S40Key.DPAD_RIGHT
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> S40Key.SELECT
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_F2, KeyEvent.KEYCODE_SOFT_RIGHT -> S40Key.SOFT_RIGHT
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_SOFT_LEFT -> S40Key.SOFT_LEFT
        KeyEvent.KEYCODE_CALL -> S40Key.CALL
        KeyEvent.KEYCODE_ENDCALL -> S40Key.END_POWER
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> S40Key.NUM_0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> S40Key.NUM_1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> S40Key.NUM_2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> S40Key.NUM_3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> S40Key.NUM_4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> S40Key.NUM_5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> S40Key.NUM_6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> S40Key.NUM_7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> S40Key.NUM_8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> S40Key.NUM_9
        KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> S40Key.STAR
        KeyEvent.KEYCODE_POUND -> S40Key.HASH
        else -> null
    }
}
