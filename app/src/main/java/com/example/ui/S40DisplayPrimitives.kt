package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.example.engine.PendingPermissionRequest
import com.example.engine.PermissionDecision
import com.example.engine.PermissionManager
import com.example.engine.S40Settings
import com.example.model.AlarmRingingState
import com.example.model.ContextOption
import com.example.model.InCallState
import com.example.model.S40BootStyle
import com.example.model.S40Dialog
import com.example.model.S40ProfileId
import com.example.model.S40ThemePreset
import com.example.model.SymbolPickerState
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.theme.KeyCallGreen
import com.example.ui.theme.KeyEndRed
import com.example.ui.theme.S40Mono
import com.example.ui.theme.S40Sans
import com.example.viewmodel.S40ViewModel
import com.example.viewmodel.SimPickerState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun S40StatusBar(
    settings: S40Settings,
    nowMillis: Long,
    unreadCount: Int,
    hasActiveAlarm: Boolean,
    keyguardLocked: Boolean,
    torchOn: Boolean = false,
    transparentOnStandby: Boolean,
    simStatus: com.example.engine.DeviceSimStatus = com.example.engine.DeviceSimStatus.NO_SIM,
    radioState: com.example.engine.DeviceRadioState? = null,
    usbConnected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val theme = settings.theme
    val bg = if (transparentOnStandby) Color.Black.copy(alpha = 0.34f) else theme.statusBarBg
    val timePattern = if (settings.time24h) "HH:mm" else "h:mm a"
    val timeStr = remember(nowMillis, settings.time24h, settings.timeZone) {
        val sdf = SimpleDateFormat(timePattern, Locale.US)
        runCatching { sdf.timeZone = java.util.TimeZone.getTimeZone(settings.timeZone) }
        sdf.format(Date(nowMillis))
    }
    val effectiveAirplane = settings.flightMode || (radioState?.isAirplaneMode == true)
    val effectiveSignalBars = radioState?.signalBars ?: 0
    val effectiveNetLabel = radioState?.networkLabel.orEmpty()
    val effectiveBatteryBars = radioState?.batteryBars ?: 0
    val effectiveCharging = radioState?.isCharging == true

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (effectiveAirplane) {
                    Icon(Icons.Filled.Flight, contentDescription = "Flight mode", tint = Color.White, modifier = Modifier.size(15.dp))
                    if (effectiveNetLabel == "Wi-Fi") {
                        Text(
                            text = "Wi-Fi",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.90f),
                            fontFamily = S40Mono
                        )
                    }
                } else if (settings.simPukBlocked || simStatus != com.example.engine.DeviceSimStatus.READY) {
                    SignalBars(bars = 0)
                    Text(
                        text = when {
                            settings.simPukBlocked || simStatus == com.example.engine.DeviceSimStatus.PUK_LOCKED -> "PUK"
                            simStatus == com.example.engine.DeviceSimStatus.PIN_LOCKED -> "PIN"
                            else -> "No SIM"
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFD54F),
                        fontFamily = S40Mono
                    )
                    if (effectiveNetLabel == "Wi-Fi") {
                        Text(
                            text = "Wi-Fi",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.85f),
                            fontFamily = S40Mono
                        )
                    }
                } else {
                    SignalBars(bars = effectiveSignalBars)
                    if (effectiveNetLabel.isNotEmpty()) {
                        Text(
                            text = effectiveNetLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.94f),
                            fontFamily = S40Mono
                        )
                    }
                    if (settings.hasAnyCallDivert) {
                        Text(
                            text = "↪",
                            fontSize = 11.sp,
                            color = Color(0xFFFFD54F)
                        )
                    }
                }
                if (settings.bluetoothOn) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = "Bluetooth on", tint = Color(0xFF7EC8FF), modifier = Modifier.size(14.dp))
                }
                if (settings.wifiHotspotOn) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = "Hotspot on", tint = Color(0xFF80FFBA), modifier = Modifier.size(15.dp))
                }
                if (unreadCount > 0) {
                    Icon(Icons.Filled.Mail, contentDescription = "Unread message", tint = Color(0xFFFFD54F), modifier = Modifier.size(14.dp))
                }
                if (hasActiveAlarm) {
                    Icon(Icons.Filled.Alarm, contentDescription = "Alarm active", tint = Color.White, modifier = Modifier.size(14.dp))
                }
                if (settings.isSilent) {
                    Icon(Icons.Filled.NotificationsOff, contentDescription = "Silent profile", tint = Color(0xFFFF8A80), modifier = Modifier.size(14.dp))
                }
                if (keyguardLocked) {
                    Icon(Icons.Filled.Lock, contentDescription = "Keyguard locked", tint = Color(0xFFFFD54F), modifier = Modifier.size(14.dp))
                }
                if (torchOn) {
                    Icon(Icons.Filled.FlashlightOn, contentDescription = "Flashlight on", tint = Color(0xFFFFF176), modifier = Modifier.size(14.dp))
                }
                if (usbConnected) {
                    Icon(Icons.Filled.Usb, contentDescription = "USB connected", tint = Color(0xFF80D8FF), modifier = Modifier.size(14.dp))
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (!transparentOnStandby) {
                    Text(
                        text = timeStr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        fontFamily = S40Mono
                    )
                }
                if (effectiveCharging || settings.batterySaver || radioState?.isOsPowerSaveMode == true) {
                    Text("⚡", fontSize = 10.sp, color = Color(0xFFFFEB3B))
                }
                BatteryBars(bars = effectiveBatteryBars)
            }
        }
    }
}

@Composable
private fun SignalBars(bars: Int) {
    Canvas(modifier = Modifier.size(width = 18.dp, height = 12.dp)) {
        val barW = size.width / 5.6f
        val gap = (size.width - barW * 4f) / 3f
        for (i in 0 until 4) {
            val h = size.height * (0.28f + i * 0.24f)
            val color = if (i < bars) Color.White else Color.White.copy(alpha = 0.28f)
            drawRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h)
            )
        }
    }
}

@Composable
private fun BatteryBars(bars: Int) {
    Canvas(modifier = Modifier.size(width = 22.dp, height = 11.dp)) {
        val bodyW = size.width - 3.5f
        drawRect(
            color = Color.White,
            topLeft = Offset(0f, 1f),
            size = Size(bodyW, size.height - 2f),
            style = Stroke(width = 1.6f)
        )
        drawRect(
            color = Color.White,
            topLeft = Offset(bodyW, size.height * 0.28f),
            size = Size(3.5f, size.height * 0.44f)
        )
        val innerPad = 3.2f
        val gap = 1.4f
        val innerW = (bodyW - innerPad * 2f - gap * 3f) / 4f
        val fill = if (bars == 1) Color(0xFFFF5252) else Color(0xFF76FF03)
        for (i in 0 until bars.coerceIn(0, 4)) {
            drawRect(
                color = fill,
                topLeft = Offset(innerPad + i * (innerW + gap), innerPad),
                size = Size(innerW.coerceAtLeast(1f), size.height - innerPad * 2f)
            )
        }
    }
}

@Composable
fun S40HeaderBar(
    title: String,
    theme: S40ThemePreset,
    rightBadge: String = "",
    fontScale: Float = 1f
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(Brush.verticalGradient(listOf(theme.headerBgTop, theme.headerBgBottom)))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontSize = (16f * fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (rightBadge.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = rightBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = S40Mono,
                        color = Color.White
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(theme.statusBarBg.copy(alpha = 0.55f))
        )
    }
}

@Composable
fun S40SoftkeyBar(
    leftLabel: String,
    centerLabel: String,
    rightLabel: String,
    theme: S40ThemePreset,
    transparentOnStandby: Boolean = false,
    onLeftClick: () -> Unit,
    onCenterClick: () -> Unit,
    onRightClick: () -> Unit
) {
    val bgBrush = if (transparentOnStandby) {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.12f), Color.Black.copy(alpha = 0.68f)))
    } else {
        Brush.verticalGradient(listOf(theme.softkeyBgTop, theme.softkeyBgBottom))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!transparentOnStandby) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.22f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(bgBrush)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = leftLabel.isNotBlank()) { onLeftClick() }
                    .padding(horizontal = 8.dp)
                    .testTag("softkey_left"),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = leftLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.softkeyText.copy(alpha = 0.96f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = centerLabel.isNotBlank()) { onCenterClick() }
                    .padding(horizontal = 6.dp)
                    .testTag("softkey_center"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = centerLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.softkeyText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = rightLabel.isNotBlank()) { onRightClick() }
                    .padding(horizontal = 8.dp)
                    .testTag("softkey_right"),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = rightLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.softkeyText.copy(alpha = 0.96f),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun S40ListRow(
    title: String,
    subtitle: String? = "",
    trailing: String = "",
    selected: Boolean,
    theme: S40ThemePreset,
    fontScale: Float = 1f,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {}
) {
    val bg = if (selected) {
        Brush.verticalGradient(listOf(theme.highlightTop, theme.highlightBottom))
    } else {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Column(modifier = Modifier.fillMaxWidth().then(modifier)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg)
                .border(
                    width = if (selected) 1.dp else 0.dp,
                    color = if (selected) Color.White.copy(alpha = 0.28f) else Color.Transparent,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable { onClick() }
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = (14.5f * fontScale).sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) theme.highlightText else theme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = subtitle
                if (!sub.isNullOrEmpty()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = sub,
                        fontSize = (11.5f * fontScale).sp,
                        color = if (selected) theme.highlightText.copy(alpha = 0.88f) else theme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (selected) Color.White.copy(alpha = 0.20f)
                            else theme.accent.copy(alpha = 0.10f)
                        )
                        .padding(horizontal = 7.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = trailing,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = S40Mono,
                        color = if (selected) theme.highlightText else theme.accent,
                        maxLines = 1
                    )
                }
            }
        }
        if (!selected) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(0.6.dp)
                    .background(theme.dividerColor.copy(alpha = 0.65f))
            )
        }
    }
}

@Composable
fun S40BootOverlay(
    isShutdown: Boolean,
    style: S40BootStyle,
    modelName: String,
    skipAllowed: Boolean,
    soundEnabled: Boolean = true,
    isFastBoot: Boolean = false,
    statusText: String = "STARTING NOKIA OS",
    onVideoFinished: () -> Unit = {},
    onVideoFallback: () -> Unit = {},
    onSkip: () -> Unit
) {
    var videoFailed by remember(isShutdown, style, isFastBoot) { mutableStateOf(false) }

    if (!isShutdown && isFastBoot) {
        val progressAnim = remember { androidx.compose.animation.core.Animatable(0.15f) }
        LaunchedEffect(Unit) {
            progressAnim.animateTo(1f, animationSpec = tween(durationMillis = 380, easing = LinearEasing))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("fast_boot_overlay")
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0A2D66), Color(0xFF041432), Color(0xFF020714))
                    )
                )
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "NOKIA",
                    fontFamily = S40Sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = 6.sp,
                    color = Color.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusText,
                    fontFamily = S40Mono,
                    fontSize = 10.5.sp,
                    color = Color(0xFF7CC4FF)
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressAnim.value)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF4FC3F7))
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "$modelName • * Recovery",
                    fontSize = 9.5.sp,
                    color = Color(0xFFB5C7E0)
                )
            }
        }
        return
    }

    // Play compressed Nokia handshake MP4 (512×640, exact 4:5 S40 ratio) with embedded audio;
    // falls back seamlessly to the matching 9-frame PNG sequence if MediaPlayer fails.
    if (!isShutdown && style == S40BootStyle.CLASSIC_HANDS) {
        val context = androidx.compose.ui.platform.LocalContext.current
        if (!videoFailed) {
            var activePlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
            var activeSurface by remember { mutableStateOf<android.view.Surface?>(null) }
            val currentOnFinished by androidx.compose.runtime.rememberUpdatedState(onVideoFinished)
            val currentOnFallback by androidx.compose.runtime.rememberUpdatedState(onVideoFallback)
            val currentSoundEnabled by androidx.compose.runtime.rememberUpdatedState(soundEnabled)

            LaunchedEffect(soundEnabled, activePlayer) {
                val vol = if (soundEnabled) 0.90f else 0f
                runCatching { activePlayer?.setVolume(vol, vol) }
            }

            DisposableEffect(Unit) {
                onDispose {
                    runCatching { activePlayer?.stop() }
                    runCatching { activePlayer?.release() }
                    activePlayer = null
                    runCatching { activeSurface?.release() }
                    activeSurface = null
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("boot_handshake_overlay")
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        android.view.TextureView(ctx).apply {
                            isOpaque = true
                            surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(
                                    surfaceTexture: android.graphics.SurfaceTexture,
                                    width: Int,
                                    height: Int
                                ) {
                                    var mp: android.media.MediaPlayer? = null
                                    var surface: android.view.Surface? = null
                                    try {
                                        surface = android.view.Surface(surfaceTexture)
                                        activeSurface = surface
                                        mp = android.media.MediaPlayer()
                                        context.resources.openRawResourceFd(com.example.R.raw.nokia_boot).use { afd ->
                                            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                        }
                                        mp.setSurface(surface)
                                        mp.isLooping = false
                                        val vol = if (currentSoundEnabled) 0.90f else 0f
                                        mp.setVolume(vol, vol)
                                        mp.setOnPreparedListener { prepared ->
                                            runCatching { prepared.start() }
                                        }
                                        mp.setOnCompletionListener {
                                            currentOnFinished()
                                        }
                                        mp.setOnErrorListener { _, _, _ ->
                                            runCatching { mp.release() }
                                            activePlayer = null
                                            if (!videoFailed) {
                                                videoFailed = true
                                                currentOnFallback()
                                            }
                                            true
                                        }
                                        activePlayer = mp
                                        mp.prepareAsync()
                                    } catch (_: Throwable) {
                                        runCatching { mp?.release() }
                                        activePlayer = null
                                        runCatching { surface?.release() }
                                        activeSurface = null
                                        if (!videoFailed) {
                                            videoFailed = true
                                            currentOnFallback()
                                        }
                                    }
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surface: android.graphics.SurfaceTexture,
                                    width: Int,
                                    height: Int
                                ) = Unit

                                override fun onSurfaceTextureDestroyed(
                                    surface: android.graphics.SurfaceTexture
                                ): Boolean {
                                    runCatching { activePlayer?.stop() }
                                    runCatching { activePlayer?.release() }
                                    activePlayer = null
                                    runCatching { activeSurface?.release() }
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(
                                    surface: android.graphics.SurfaceTexture
                                ) = Unit
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            return
        }

        LaunchedEffect(style, isShutdown, isFastBoot, videoFailed) {
            kotlinx.coroutines.delay(2200L)
            onVideoFinished()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("boot_handshake_overlay")
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "NOKIA",
                fontFamily = S40Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                letterSpacing = 6.sp,
                color = Color.White
            )
        }
        return
    }

    val infinite = rememberInfiniteTransition(label = "boot")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    // One-shot handshake timeline (0f -> 1f over ~3.1s) for fallback/alternate styles
    val timeline = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(isShutdown, style) {
        if (!isShutdown) {
            timeline.snapTo(0f)
            timeline.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 3100, easing = LinearEasing)
            )
        }
    }
    val t = timeline.value
    val accent = when (style) {
        S40BootStyle.XPRESS_WAVE -> Color(0xFFE63946)
        S40BootStyle.PULSE_RINGS -> Color(0xFF00D4FF)
        else -> Color(0xFF56B4FF)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isShutdown) Brush.verticalGradient(listOf(Color(0xFF04060A), Color(0xFF000000)))
                else Brush.radialGradient(
                    colors = listOf(Color(0xFF0F4C9E), Color(0xFF062559), Color(0xFF020C1F)),
                    radius = 900f
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(210.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            if (isShutdown) {
                drawCircle(
                    color = Color.White.copy(alpha = (1f - pulse) * 0.45f),
                    radius = size.minDimension * 0.35f * (1f - pulse),
                    center = c
                )
            } else {
                when (style) {
                    S40BootStyle.CLASSIC_HANDS -> {
                        // Phase 1 (0..0.42): arms glide in from left & right
                        // Phase 2 (0.42..0.78): clasp + gentle handshake bounce
                        // Phase 3 (0.78..1.0): glow settles as NOKIA shines
                        val approach = (t / 0.42f).coerceIn(0f, 1f)
                        val eased = 1f - (1f - approach) * (1f - approach) * (1f - approach)
                        val shakePhase = ((t - 0.42f) / 0.36f).coerceIn(0f, 1f)
                        val shakeY = if (t in 0.42f..0.78f) {
                            kotlin.math.sin(shakePhase * kotlin.math.PI * 3.0).toFloat() * 14f * (1f - shakePhase * 0.35f)
                        } else 0f

                        // Soft radial aura behind handshake
                        val glowAlpha = if (t > 0.38f) ((t - 0.38f) * 0.9f).coerceAtMost(0.45f) else 0.08f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = glowAlpha), Color.Transparent),
                                center = Offset(c.x, c.y + shakeY * 0.5f),
                                radius = size.minDimension * 0.62f
                            ),
                            radius = size.minDimension * 0.62f,
                            center = Offset(c.x, c.y + shakeY * 0.5f)
                        )

                        // Expanding ring on clasp
                        if (t > 0.40f) {
                            val rProg = ((t - 0.40f) / 0.45f).coerceIn(0f, 1f)
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - rProg) * 0.55f),
                                radius = 26f + rProg * 115f,
                                center = Offset(c.x, c.y + shakeY * 0.4f),
                                style = Stroke(width = 3f)
                            )
                        }

                        val gap = (1f - eased) * (size.width * 0.36f)
                        val leftWristX = c.x - gap - 22f
                        val rightWristX = c.x + gap + 22f
                        val handY = c.y + shakeY

                        // Left adult arm & sleeve (warm ivory hand, dark navy cuff)
                        drawLine(
                            color = Color(0xFF1A3A6E),
                            start = Offset(0f, c.y + 52f),
                            end = Offset(leftWristX - 48f, handY + 22f),
                            strokeWidth = 54f,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                        drawLine(
                            color = Color(0xFFECEFF4),
                            start = Offset(leftWristX - 46f, handY + 20f),
                            end = Offset(leftWristX + 20f, handY + 2f),
                            strokeWidth = 34f,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                        // Right smaller arm & hand (warm ivory reaching down-left)
                        drawLine(
                            color = Color(0xFF285EA8),
                            start = Offset(size.width, c.y - 54f),
                            end = Offset(rightWristX + 48f, handY - 22f),
                            strokeWidth = 42f,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                        drawLine(
                            color = Color(0xFFDDE7F5),
                            start = Offset(rightWristX + 44f, handY - 20f),
                            end = Offset(rightWristX - 20f, handY - 2f),
                            strokeWidth = 28f,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                        // Clasped palms & fingers detail
                        drawOval(
                            color = Color.White,
                            topLeft = Offset(c.x - gap - 34f, handY - 18f),
                            size = Size(48f, 34f)
                        )
                        drawOval(
                            color = Color(0xFFE3EEFF),
                            topLeft = Offset(c.x + gap - 14f, handY - 16f),
                            size = Size(44f, 30f)
                        )
                        // Subtle finger clasp strokes once joined
                        if (eased > 0.85f) {
                            for (i in -1..1) {
                                drawLine(
                                    color = Color(0xFF90B8E8).copy(alpha = 0.7f),
                                    start = Offset(c.x - 10f, handY + i * 8f),
                                    end = Offset(c.x + 12f, handY + i * 8f + 3f),
                                    strokeWidth = 3.2f,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            }
                        }
                    }
                    S40BootStyle.PULSE_RINGS, S40BootStyle.XPRESS_WAVE -> {
                        for (i in 0..2) {
                            val r = ((pulse + i * 0.33f) % 1f) * 86f
                            val a = 1f - (r / 86f)
                            drawCircle(color = accent.copy(alpha = a), radius = r, center = c, style = Stroke(3.5f))
                        }
                    }
                    S40BootStyle.MINIMAL_LOGO -> {
                        drawCircle(color = accent.copy(alpha = 0.35f), radius = 56f, center = c, style = Stroke(3f))
                    }
                }
            }
        }
        val logoAlpha = if (isShutdown) 1f else ((t - 0.50f) / 0.32f).coerceIn(0f, 1f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(170.dp))
            Text(
                text = if (isShutdown) "SHUTTING DOWN" else "NOKIA",
                fontFamily = S40Sans,
                fontWeight = FontWeight.Bold,
                fontSize = if (isShutdown) 16.sp else 30.sp,
                letterSpacing = if (isShutdown) 1.8.sp else 8.sp,
                color = Color.White.copy(alpha = logoAlpha)
            )
            if (!isShutdown) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Connecting People",
                    fontSize = 12.sp,
                    color = accent.copy(alpha = logoAlpha * 0.9f),
                    letterSpacing = 1.4.sp
                )
            }
        }
    }
}

@Composable
fun S40RecoveryScreen(
    isCrashRecovery: Boolean,
    crashSummary: String?,
    failureCount: Int,
    selectedIndex: Int,
    diagnosticText: String?,
    theme: S40ThemePreset,
    onSelectIndex: (Int) -> Unit,
    onActivateIndex: (Int) -> Unit,
    onCloseDiagnostics: () -> Unit,
    onQuickReboot: () -> Unit
) {
    val options = remember(isCrashRecovery) {
        if (isCrashRecovery) {
            listOf(
                "Safe Boot (Clear cache & tabs)",
                "Continue Boot (Fast Boot)",
                "Enter Recovery Mode",
                "Restore factory settings"
            )
        } else {
            listOf(
                "Reboot system (Normal)",
                "Fast boot now",
                "Safe boot (Reset tabs & cache)",
                "OS & HAL diagnostics",
                "Wipe browser cache & cookies",
                "Restore factory settings",
                "Factory reset (Erase all)"
            )
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, diagnosticText) {
        if (diagnosticText == null && options.isNotEmpty()) {
            listState.ensureVisibleItem(selectedIndex.coerceIn(0, options.lastIndex))
        }
    }

    val headerColor = if (isCrashRecovery) Color(0xFFB71C1C) else theme.headerBgBottom
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("recovery_screen")
            .background(Color(0xFF090D14))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerColor)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isCrashRecovery) "NOKIA CRASH RECOVERY" else "NOKIA OS RECOVERY",
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = Color.White
            )
            if (failureCount > 0) {
                Text(
                    text = "ERR:$failureCount",
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = Color(0xFFFFE082)
                )
            }
        }

        if (isCrashRecovery || !crashSummary.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F1215))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isCrashRecovery) "Unclean boot or OS fault detected." else "Last fault recorded:",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFFFAB91)
                )
                if (!crashSummary.isNullOrBlank()) {
                    Text(
                        text = crashSummary,
                        fontFamily = S40Mono,
                        fontSize = 11.sp,
                        color = Color(0xFFFFCDD2),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (diagnosticText != null) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF101824))
                    .padding(10.dp)
                    .testTag("recovery_diagnostics")
            ) {
                Text(
                    text = "OS & HAL Telemetry",
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = theme.highlightTop
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = diagnosticText,
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = Color.White.copy(alpha = 0.92f)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                itemsIndexed(options) { idx, label ->
                    val isSel = idx == selectedIndex.coerceIn(0, options.lastIndex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSel) theme.accent else Color(0xFF121A26))
                            .clickable {
                                onSelectIndex(idx)
                                onActivateIndex(idx)
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                            .testTag("recovery_option_$idx"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            fontFamily = S40Mono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (isSel) Color.White else theme.highlightTop
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            fontFamily = S40Sans,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E1520))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (diagnosticText != null) "Close" else "Select",
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = theme.highlightTop,
                modifier = Modifier
                    .clickable {
                        if (diagnosticText != null) onCloseDiagnostics()
                        else onActivateIndex(selectedIndex.coerceIn(0, options.lastIndex))
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
            Text(
                text = if (diagnosticText != null) "Diag" else "1-${options.size} Key",
                fontFamily = S40Mono,
                fontSize = 9.5.sp,
                color = Color(0xFF90A4AE)
            )
            Text(
                text = if (diagnosticText != null) "Back" else "Reboot",
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = Color(0xFFFFAB91),
                modifier = Modifier
                    .clickable {
                        if (diagnosticText != null) onCloseDiagnostics()
                        else onQuickReboot()
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

suspend fun LazyListState.ensureVisibleItem(index: Int) {
    if (index < 0) return
    val layout = layoutInfo.let { info ->
        if (info.visibleItemsInfo.isEmpty() && info.totalItemsCount > 0) {
            snapshotFlow { layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() || it.totalItemsCount == 0 }
        } else info
    }
    val visible = layout.visibleItemsInfo
    if (visible.isEmpty()) return

    val safeTop = layout.viewportStartOffset + layout.beforeContentPadding
    val safeBottom = layout.viewportEndOffset - layout.afterContentPadding
    val existing = visible.firstOrNull { it.index == index }

    if (existing != null) {
        val top = existing.offset
        val bottom = existing.offset + existing.size
        when {
            top >= safeTop && bottom <= safeBottom -> return
            bottom > safeBottom -> animateScrollBy((bottom - safeBottom).toFloat())
            top < safeTop -> animateScrollBy((top - safeTop).toFloat())
        }
        return
    }

    val firstVisible = visible.first().index
    val lastVisible = visible.last().index
    if (index < firstVisible) {
        animateScrollToItem(index)
        return
    }

    val spacing = layout.mainAxisItemSpacing
    val avgSize = (visible.sumOf { it.size } / visible.size).coerceAtLeast(1)
    val step = (avgSize + spacing).coerceAtLeast(1)
    if (index == lastVisible + 1) {
        val last = visible.last()
        val delta = ((last.offset + last.size + spacing - safeBottom) + avgSize).coerceAtLeast(avgSize)
        animateScrollBy(delta.toFloat())
    } else {
        val viewportH = (safeBottom - safeTop).coerceAtLeast(avgSize)
        val fitCount = ((viewportH + spacing) / step).coerceAtLeast(1)
        val targetTop = (index - (fitCount - 1)).coerceAtLeast(0)
        animateScrollToItem(targetTop)
    }

    // Clamp bottom if the newly revealed item has larger height than average
    val updatedLayout = layoutInfo
    val updatedBottomLimit = updatedLayout.viewportEndOffset - updatedLayout.afterContentPadding
    val updatedItem = updatedLayout.visibleItemsInfo.firstOrNull { it.index == index }
    if (updatedItem != null && (updatedItem.offset + updatedItem.size) > updatedBottomLimit) {
        animateScrollBy(((updatedItem.offset + updatedItem.size) - updatedBottomLimit).toFloat())
    }
}

suspend fun LazyGridState.ensureVisibleGridItem(index: Int, columns: Int = 3) {
    if (index < 0) return
    val layout = layoutInfo.let { info ->
        if (info.visibleItemsInfo.isEmpty() && info.totalItemsCount > 0) {
            snapshotFlow { layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() || it.totalItemsCount == 0 }
        } else info
    }
    val visible = layout.visibleItemsInfo
    if (visible.isEmpty()) return

    val safeTop = layout.viewportStartOffset + layout.beforeContentPadding
    val safeBottom = layout.viewportEndOffset - layout.afterContentPadding
    val existing = visible.firstOrNull { it.index == index }

    if (existing != null) {
        val top = existing.offset.y
        val bottom = existing.offset.y + existing.size.height
        when {
            top >= safeTop && bottom <= safeBottom -> return
            bottom > safeBottom -> animateScrollBy((bottom - safeBottom).toFloat())
            top < safeTop -> animateScrollBy((top - safeTop).toFloat())
        }
        return
    }

    val firstVisible = visible.first().index
    val lastVisible = visible.last().index
    if (index < firstVisible) {
        animateScrollToItem((index / columns) * columns)
        return
    }

    val spacing = layout.mainAxisItemSpacing
    val rowYs = visible.map { it.offset.y }.distinct().sorted()
    val avgH = (visible.sumOf { it.size.height } / visible.size).coerceAtLeast(1)
    val rowStep = if (rowYs.size >= 2) (rowYs[1] - rowYs[0]).coerceAtLeast(1) else (avgH + spacing).coerceAtLeast(1)
    if (index <= lastVisible + columns) {
        val last = visible.last()
        val delta = ((last.offset.y + last.size.height + spacing - safeBottom) + avgH).coerceAtLeast(avgH)
        animateScrollBy(delta.toFloat())
    } else {
        val viewportH = (safeBottom - safeTop).coerceAtLeast(avgH)
        val visibleRows = ((viewportH + spacing) / rowStep).coerceAtLeast(1)
        val targetRow = ((index / columns) - (visibleRows - 1)).coerceAtLeast(0)
        animateScrollToItem(targetRow * columns)
    }

    val updatedLayout = layoutInfo
    val updatedBottomLimit = updatedLayout.viewportEndOffset - updatedLayout.afterContentPadding
    val updatedItem = updatedLayout.visibleItemsInfo.firstOrNull { it.index == index }
    if (updatedItem != null && (updatedItem.offset.y + updatedItem.size.height) > updatedBottomLimit) {
        animateScrollBy(((updatedItem.offset.y + updatedItem.size.height) - updatedBottomLimit).toFloat())
    }
}

@Composable
fun S40ContextMenuOverlay(
    options: List<ContextOption>,
    selectedIdx: Int,
    theme: S40ThemePreset,
    onSelect: (ContextOption) -> Unit,
    onDismiss: () -> Unit
) {
    if (options.isEmpty()) return
    val safeIdx = selectedIdx.coerceIn(0, options.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, options.size) {
        listState.ensureVisibleItem(safeIdx)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.BottomStart
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .padding(start = 6.dp, end = 6.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(theme.screenBg)
                .border(
                    width = 1.dp,
                    color = theme.dividerColor.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.dividerColor.copy(alpha = 0.22f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Options",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.textPrimary
                )
                Text(
                    text = "${safeIdx + 1}/${options.size}",
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = theme.textSecondary
                )
            }
            Box(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 264.dp)
                        .padding(vertical = 4.dp)
                ) {
                    itemsIndexed(options) { idx, opt ->
                        S40ListRow(
                            title = opt.label,
                            selected = idx == safeIdx,
                            theme = theme,
                            onClick = { onSelect(opt) }
                        )
                    }
                }
                if (options.size > 6) {
                    val frac = safeIdx.toFloat() / (options.size - 1).coerceAtLeast(1)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 3.dp, top = 8.dp, bottom = 8.dp)
                            .width(3.dp)
                            .height(180.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(theme.dividerColor.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = (frac * 144f).dp)
                                .width(3.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(theme.accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun S40SymbolPickerOverlay(
    state: SymbolPickerState,
    emojis: List<String>,
    symbols: List<String>,
    theme: S40ThemePreset,
    columns: Int = 5,
    onSelectTab: (Int) -> Unit,
    onPickCell: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val activeItems = if (state.activeTab == 1) symbols else emojis
    val safeCols = columns.coerceAtLeast(1)
    val safeIdx = if (activeItems.isNotEmpty()) state.selectedIndex.coerceIn(0, activeItems.lastIndex) else 0
    val selectedRow = safeIdx / safeCols
    val totalRows = if (activeItems.isEmpty()) 0 else ((activeItems.size - 1) / safeCols) + 1
    val scrollState = rememberScrollState()

    LaunchedEffect(state.activeTab, state.inTabBar, safeIdx, totalRows) {
        if (state.inTabBar || selectedRow <= 0 || totalRows <= 3) {
            scrollState.animateScrollTo(0)
        } else {
            val maxPx = scrollState.maxValue
            if (maxPx > 0) {
                val targetPx = ((selectedRow.toFloat() / (totalRows - 1).coerceAtLeast(1)) * maxPx).toInt()
                scrollState.animateScrollTo(targetPx.coerceIn(0, maxPx))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("symbol_picker_overlay"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(theme.screenBg)
                .border(
                    width = 1.dp,
                    color = theme.dividerColor.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                )
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            // [Emoji] [Symbol] 2-Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.dividerColor.copy(alpha = 0.24f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabs = listOf(0 to "Emoji", 1 to "Symbol")
                tabs.forEach { (tabIdx, label) ->
                    val isActiveTab = state.activeTab == tabIdx
                    val isFocusedOnTab = state.inTabBar && isActiveTab
                    val tabBg = when {
                        isFocusedOnTab -> theme.accent
                        isActiveTab -> theme.accent.copy(alpha = 0.16f)
                        else -> Color.Transparent
                    }
                    val tabText = when {
                        isFocusedOnTab -> Color.White
                        isActiveTab -> theme.accent
                        else -> theme.textSecondary
                    }
                    val tabBorder = when {
                        isFocusedOnTab -> theme.accent
                        isActiveTab -> theme.accent.copy(alpha = 0.65f)
                        else -> theme.dividerColor.copy(alpha = 0.6f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(tabBg)
                            .border(if (isFocusedOnTab) 1.5.dp else 1.dp, tabBorder, RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(tabIdx) }
                            .testTag(if (tabIdx == 0) "symbol_picker_tab_emoji" else "symbol_picker_tab_symbol"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (tabIdx == 0) "😀 $label" else "# $label",
                            fontSize = 12.sp,
                            fontWeight = if (isActiveTab) FontWeight.Bold else FontWeight.Medium,
                            color = tabText,
                            maxLines = 1
                        )
                    }
                }
            }

            // 5-column Symbol / Emoji Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 196.dp)
                    .testTag("symbol_picker_grid")
                    .verticalScroll(scrollState)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (rowStart in activeItems.indices step safeCols) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0 until safeCols) {
                            val idx = rowStart + col
                            if (idx < activeItems.size) {
                                val item = activeItems[idx]
                                val isCellFocused = !state.inTabBar && idx == safeIdx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isCellFocused) theme.accent
                                            else theme.dividerColor.copy(alpha = 0.22f)
                                        )
                                        .border(
                                            width = if (isCellFocused) 1.5.dp else 0.75.dp,
                                            color = if (isCellFocused) theme.accent else theme.dividerColor.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onPickCell(idx) }
                                        .testTag("symbol_picker_cell_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item,
                                        fontSize = if (state.activeTab == 0) 18.sp else 15.sp,
                                        fontWeight = if (state.activeTab == 1 && isCellFocused) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCellFocused && state.activeTab == 1) Color.White else theme.textPrimary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Hint footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.dividerColor.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.inTabBar) "◄ ► Tab • ▼ Enter" else "▲▼◄► Move • OK Insert",
                    fontSize = 10.sp,
                    color = theme.textSecondary,
                    maxLines = 1
                )
                Text(
                    text = if (!state.inTabBar && activeItems.isNotEmpty()) {
                        "${safeIdx + 1}/${activeItems.size}  *:Close"
                    } else {
                        "*:Close"
                    },
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = theme.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun S40DualSimPickerOverlay(
    picker: SimPickerState,
    theme: S40ThemePreset,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (picker.options.isEmpty()) return
    val safeIdx = picker.selectedIndex.coerceIn(0, picker.options.lastIndex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .testTag("dual_sim_picker"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(14.dp))
                .background(theme.screenBg)
                .border(
                    width = 1.dp,
                    color = theme.dividerColor.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.dividerColor.copy(alpha = 0.24f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = picker.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (picker.subtitle.isNotBlank()) {
                    Text(
                        text = picker.subtitle,
                        fontSize = 11.sp,
                        fontFamily = S40Mono,
                        color = theme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                picker.options.forEachIndexed { idx, opt ->
                    val isSelected = idx == safeIdx
                    val rowBg = if (isSelected) theme.accent else Color.Transparent
                    val titleColor = if (isSelected) Color.White else theme.textPrimary
                    val subColor = if (isSelected) Color.White.copy(alpha = 0.85f) else theme.textSecondary
                    val badgeBg = if (isSelected) Color.White.copy(alpha = 0.22f) else theme.dividerColor.copy(alpha = 0.45f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(rowBg)
                            .clickable { onSelect(idx) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("dual_sim_option_${opt.slotNumber}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = opt.slotNumber.toString(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = titleColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.label,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = titleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (opt.subtitle.isNotBlank()) {
                                Text(
                                    text = opt.subtitle,
                                    fontSize = 10.sp,
                                    color = subColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun S40DialogOverlay(
    dialog: S40Dialog?,
    inputText: String,
    onInputChange: (String) -> Unit,
    theme: S40ThemePreset,
    inputModeBadge: String = "Abc",
    timeAmPm: String = "AM",
    onToggleAmPm: () -> Unit = {},
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var lastDialog by remember { mutableStateOf(dialog) }
    if (dialog != null) {
        lastDialog = dialog
    }
    val visible = dialog != null

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 180)),
        exit = fadeOut(animationSpec = tween(durationMillis = 150))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                initialOffsetY = { it }
            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
                targetOffsetY = { it }
            ) + fadeOut(animationSpec = tween(durationMillis = 140))
        ) {
            val d = dialog ?: lastDialog ?: return@AnimatedVisibility

            val lowerTitle = d.title.lowercase(Locale.US)
            val isSecurityOrPassword = d.isPassword ||
                lowerTitle.contains("security") ||
                lowerTitle.contains("pin") ||
                lowerTitle.contains("password")
            val isResetOrDanger = d.isError ||
                lowerTitle.contains("reset") ||
                lowerTitle.contains("restore") ||
                lowerTitle.contains("erase") ||
                lowerTitle.contains("delete") ||
                lowerTitle.contains("uninstall")

            val badgeIcon = when {
                isSecurityOrPassword -> Icons.Filled.Lock
                d.isError -> Icons.Filled.ErrorOutline
                isResetOrDanger -> Icons.Filled.RestartAlt
                d.isInput -> Icons.Filled.Edit
                else -> Icons.Filled.Info
            }
            val badgeTint = when {
                d.isError || lowerTitle.contains("delete") || lowerTitle.contains("uninstall") || lowerTitle.contains("exit") -> Color(0xFFD32F2F)
                isResetOrDanger -> Color(0xFFD97706)
                else -> theme.accent
            }

            val sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .background(theme.screenBg)
                    .border(1.dp, theme.dividerColor.copy(alpha = 0.85f), sheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("s40_bottom_sheet_dialog")
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(theme.dividerColor.copy(alpha = 0.85f))
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(badgeTint.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = badgeTint,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = d.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (d.message.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = d.message,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = if (d.isError) Color(0xFFD32F2F) else theme.textSecondary
                    )
                }

                if (d.isInput) {
                    Spacer(Modifier.height(10.dp))
                    val resolvedType = d.resolvedInputType()
                    val isDateMode = resolvedType == com.example.engine.NokiaInputType.DATE
                    val isNumericMode = d.isTimeInput || resolvedType.isNumericOnly
                    val modeTag = when {
                        d.isTimeInput && d.is24hTime -> "24H"
                        d.isTimeInput -> "12H"
                        isNumericMode -> "123"
                        else -> inputModeBadge
                    }
                    val displayValue = if (d.isPassword || resolvedType.isPassword) "*".repeat(inputText.length) else inputText

                    if (d.isTimeInput) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(theme.dividerColor.copy(alpha = 0.22f))
                                    .border(1.5.dp, theme.accent, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("dialog_input_field")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (d.is24hTime) "HH:MM" else "hh:mm",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = theme.accent
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                var timeTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                                Text(
                                    text = if (displayValue.isEmpty()) "--:--" else displayValue,
                                    fontFamily = S40Mono,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                    color = if (displayValue.isEmpty()) theme.textSecondary else theme.textPrimary,
                                    maxLines = 1,
                                    onTextLayout = { timeTextLayout = it },
                                    modifier = Modifier.s40CaretOverlay(
                                        textLayout = timeTextLayout,
                                        visible = true,
                                        caretOffset = if (displayValue.isEmpty()) 0 else displayValue.length,
                                        color = theme.accent
                                    )
                                )
                            }
                            if (!d.is24hTime) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.testTag("dialog_ampm_toggle")
                                ) {
                                    listOf("AM", "PM").forEach { period ->
                                        val active = timeAmPm.equals(period, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (active) theme.accent else theme.dividerColor.copy(alpha = 0.3f))
                                                .border(
                                                    1.dp,
                                                    if (active) theme.accent else theme.dividerColor,
                                                    RoundedCornerShape(8.dp)
                                                )
                                                .testTag("dialog_ampm_${period.lowercase(Locale.US)}")
                                                .clickable { if (!active) onToggleAmPm() }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = period,
                                                fontFamily = S40Mono,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (active) Color.White else theme.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (d.is24hTime) "Enter time digits (00:00–23:59)" else "Enter time digits • Up/Down or */# for AM/PM",
                            fontSize = 10.5.sp,
                            color = theme.textSecondary
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(theme.dividerColor.copy(alpha = 0.22f))
                                .border(1.5.dp, theme.accent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag("dialog_input_field")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = d.inputLabel.ifBlank { if (d.isPassword) "Security code" else "Text" },
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = theme.accent
                                )
                                Text(
                                    text = modeTag,
                                    fontFamily = S40Mono,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = theme.textSecondary
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            var inputTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                            Text(
                                text = displayValue,
                                fontFamily = if (isNumericMode) S40Mono else S40Sans,
                                fontSize = if (d.isPassword) 18.sp else 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = if (d.isPassword) 3.sp else 0.sp,
                                color = theme.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { inputTextLayout = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .s40CaretOverlay(
                                        textLayout = inputTextLayout,
                                        visible = true,
                                        caretOffset = displayValue.length,
                                        color = theme.accent
                                    )
                            )
                        }
                        if (isNumericMode) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = when {
                                    isDateMode -> "Enter digits (DD/MM/YYYY)"
                                    resolvedType == com.example.engine.NokiaInputType.PHONE -> "Enter digits (* for +, # for #)"
                                    else -> "Enter digits"
                                },
                                fontSize = 10.5.sp,
                                color = theme.textSecondary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
fun S40PermissionPromptOverlay(
    request: PendingPermissionRequest,
    selectedIdx: Int = 0,
    theme: S40ThemePreset,
    onDecision: (PermissionDecision) -> Unit
) {
    val supportsOneTime = PermissionManager.supportsOneTime(request.permission)
    var visible by remember(request.appId, request.permission) { mutableStateOf(false) }
    LaunchedEffect(request.appId, request.permission) { visible = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.60f))
            .testTag("permission_prompt_overlay"),
        contentAlignment = Alignment.BottomCenter
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = androidx.compose.animation.slideInVertically(initialOffsetY = { it }) + androidx.compose.animation.fadeIn()
        ) {
            val sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .background(theme.screenBg)
                    .border(1.dp, theme.dividerColor.copy(alpha = 0.85f), sheetShape)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("permission_bottom_sheet"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(theme.dividerColor.copy(alpha = 0.85f))
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(theme.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Security,
                        contentDescription = null,
                        tint = theme.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Allow ${request.appName} to access ${request.permission.label.lowercase(Locale.US)}?",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.textPrimary,
                    textAlign = TextAlign.Center
                )
                if (request.reason.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = request.reason,
                        fontSize = 11.5.sp,
                        color = theme.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(12.dp))
                val choices = PermissionManager.promptChoicesFor(request.permission)
                choices.forEach { (dec, label) ->
                    val badge = when (dec) {
                        PermissionDecision.WHILE_USING -> "L"
                        PermissionDecision.ONLY_THIS_TIME -> "OK"
                        PermissionDecision.DONT_ALLOW -> "R"
                        PermissionDecision.ASK_EVERY_TIME -> ""
                    }
                    val isDeny = dec == PermissionDecision.DONT_ALLOW
                    val isAllow = dec == PermissionDecision.WHILE_USING
                    val baseColor = if (isDeny) Color(0xFFD32F2F) else theme.accent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isAllow) baseColor else theme.dividerColor.copy(alpha = 0.35f))
                            .border(
                                width = 1.dp,
                                color = if (isAllow) Color.White.copy(alpha = 0.35f) else baseColor.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .testTag("permission_choice_${dec.id.lowercase(Locale.US)}")
                            .clickable { onDecision(dec) }
                            .padding(vertical = 11.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (badge.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isAllow) Color.White.copy(alpha = 0.22f) else baseColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = badge,
                                    fontFamily = S40Mono,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isAllow) Color.White else baseColor
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (isAllow) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isAllow) Color.White else baseColor
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (supportsOneTime) {
                        "Left key: Allow  •  OK: Once  •  Right key: Deny"
                    } else {
                        "Left key: Allow  •  Right key: Deny"
                    },
                    fontSize = 9.5.sp,
                    color = theme.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun S40UsbPromptOverlay(
    usbState: com.example.engine.DeviceUsbState,
    theme: S40ThemePreset,
    onSelectFileStorage: () -> Unit,
    onSelectChargeOnly: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.60f))
            .testTag("usb_prompt_overlay"),
        contentAlignment = Alignment.BottomCenter
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = androidx.compose.animation.slideInVertically(initialOffsetY = { it }) + androidx.compose.animation.fadeIn()
        ) {
            val sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .background(theme.screenBg)
                    .border(1.dp, theme.dividerColor.copy(alpha = 0.85f), sheetShape)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("usb_bottom_sheet"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(theme.dividerColor.copy(alpha = 0.85f))
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(theme.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Usb,
                        contentDescription = "USB data cable",
                        tint = theme.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "USB cable connected",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        usbState.isDataCableConnected -> "Computer detected • Choose USB mode"
                        usbState.isChargingViaUsb -> "USB power detected • Choose USB mode"
                        else -> "Choose how to use this USB connection"
                    },
                    fontSize = 11.5.sp,
                    color = theme.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))

                // Left softkey (L): File storage / Data transfer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.accent)
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .testTag("usb_choice_file_storage")
                        .clickable { onSelectFileStorage() }
                        .padding(vertical = 11.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.White.copy(alpha = 0.22f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "L",
                            fontFamily = S40Mono,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "File storage (Transfer)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                // Right softkey (R): Charge only
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.dividerColor.copy(alpha = 0.35f))
                        .border(1.dp, theme.textSecondary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .testTag("usb_choice_charge_only")
                        .clickable { onSelectChargeOnly() }
                        .padding(vertical = 11.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(theme.textSecondary.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "R",
                            fontFamily = S40Mono,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = theme.textPrimary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Charge only",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.textPrimary
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Left key: File storage  •  Right key: Charge only",
                    fontSize = 9.5.sp,
                    color = theme.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun S40ShareSheetOverlay(
    request: com.example.platform.ShareRequest,
    contacts: List<com.example.data.ContactEntity>,
    pickingContact: Boolean,
    selectedIdx: Int,
    theme: S40ThemePreset,
    onSelectTarget: (com.example.platform.ShareTarget) -> Unit,
    onPickContact: (com.example.data.ContactEntity) -> Unit,
    onBackToTargets: () -> Unit,
    onDismiss: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val targets = com.example.platform.ShareTarget.entries
    val previewLine = when {
        request.fileName.isNotBlank() && request.fileSizeKb > 0 -> "${request.fileName} (${request.fileSizeKb} KB)"
        request.fileName.isNotBlank() -> request.fileName
        request.url.isNotBlank() -> request.url
        else -> request.text.replace('\n', ' ').trim()
    }.take(80)

    val listState = rememberLazyListState()
    val maxIdx = if (pickingContact) (contacts.size - 1).coerceAtLeast(0) else targets.lastIndex
    val safeIdx = selectedIdx.coerceIn(0, maxIdx)
    LaunchedEffect(safeIdx, pickingContact, contacts.size) {
        if (!pickingContact || contacts.isNotEmpty()) {
            listState.ensureVisibleItem(safeIdx)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.60f))
            .pointerInput(pickingContact) {
                detectTapGestures {
                    if (pickingContact) onBackToTargets() else onDismiss()
                }
            }
            .testTag("share_sheet_overlay"),
        contentAlignment = Alignment.BottomCenter
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = androidx.compose.animation.slideInVertically(initialOffsetY = { it }) + androidx.compose.animation.fadeIn()
        ) {
            val sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .clip(sheetShape)
                    .background(theme.screenBg)
                    .border(1.dp, theme.dividerColor.copy(alpha = 0.85f), sheetShape)
                    .pointerInput(Unit) {
                        detectTapGestures {}
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("share_bottom_sheet"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(theme.dividerColor.copy(alpha = 0.85f))
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(theme.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (pickingContact) Icons.Filled.Person else Icons.Filled.Share,
                            contentDescription = "Share",
                            tint = theme.accent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (pickingContact) "Send to contact" else (request.title.ifBlank { "Share" }),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = theme.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (previewLine.isNotBlank()) {
                            Text(
                                text = previewLine,
                                fontSize = 10.5.sp,
                                color = theme.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (pickingContact) {
                    if (contacts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No contacts saved",
                                fontSize = 12.sp,
                                color = theme.textSecondary
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .testTag("share_contact_list")
                        ) {
                            itemsIndexed(contacts) { idx, c ->
                                val selected = idx == safeIdx
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) theme.accent else Color.Transparent)
                                        .clickable { onPickContact(c) }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = if (selected) Color.White else theme.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = c.name,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) Color.White else theme.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = c.phone,
                                            fontSize = 10.5.sp,
                                            fontFamily = S40Mono,
                                            color = if (selected) Color.White.copy(alpha = 0.85f) else theme.textSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .testTag("share_target_list")
                    ) {
                        itemsIndexed(targets) { idx, target ->
                            val selected = idx == safeIdx
                            val icon = when (target) {
                                com.example.platform.ShareTarget.MESSAGE_SMS -> Icons.Filled.Mail
                                com.example.platform.ShareTarget.CONTACT_SMS -> Icons.Filled.Person
                                com.example.platform.ShareTarget.EMAIL -> Icons.Filled.Mail
                                com.example.platform.ShareTarget.NOTES -> Icons.Filled.Description
                                com.example.platform.ShareTarget.COPY -> Icons.Filled.ContentCopy
                                com.example.platform.ShareTarget.BLUETOOTH -> Icons.Filled.Bluetooth
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) theme.accent else Color.Transparent)
                                    .testTag("share_target_${target.name.lowercase(Locale.US)}")
                                    .clickable { onSelectTarget(target) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = target.label,
                                    tint = if (selected) Color.White else theme.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = target.label,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) Color.White else theme.textPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = target.subtitle,
                                        fontSize = 10.sp,
                                        color = if (selected) Color.White.copy(alpha = 0.84f) else theme.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun S40ActiveCallOverlay(
    call: InCallState,
    theme: S40ThemePreset
) {
    val participants = call.participants
    val headerStatus = when {
        call.isConference && call.conferenceHeld -> "Conference on hold"
        call.isConference -> "Conference call (${participants.size})"
        participants.size > 1 -> "2 calls (${if (call.isHeld) "On hold" else "Active / Held"})"
        call.isHeld -> "Call on hold"
        call.isConnected -> "Active call"
        else -> call.statusNote.ifBlank { "Calling..." }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.screenBg)
            .testTag("nokia_active_call_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Classic Nokia S40 top call banner (no icons)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(theme.headerBgTop.copy(alpha = 0.14f))
                    .border(1.dp, theme.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = headerStatus,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (call.isHeld) Color(0xFFD97706) else theme.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildList {
                        add(call.simSlot)
                        if (call.callerIdHidden) add("ID hidden")
                        if (call.statusNote.isNotBlank() && call.isConnected) add(call.statusNote)
                    }.joinToString(" • "),
                    fontSize = 10.5.sp,
                    color = theme.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Classic Nokia S40: when user dials DTMF digits mid-call (e.g. IVR menu), display digits prominently;
            // clearing back to empty restores normal Calling / Active call view cleanly.
            if (call.dtmfBuffer.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (call.contactName != call.number) "${call.contactName} • ${call.number}" else call.number,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            call.isHeld -> "On hold • ${S40ViewModel.formatDuration(call.durationSeconds)}"
                            call.isConnected -> S40ViewModel.formatDuration(call.durationSeconds)
                            else -> "Calling..."
                        },
                        fontSize = 12.sp,
                        fontFamily = S40Mono,
                        fontWeight = FontWeight.Bold,
                        color = if (call.isHeld) Color(0xFFD97706) else theme.accent
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(theme.screenBg)
                            .border(1.5.dp, theme.accent, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("in_call_dtmf_display"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val dtmfText = call.dtmfBuffer
                        val dtmfFontSize = when {
                            dtmfText.length <= 10 -> 24.sp
                            dtmfText.length <= 16 -> 19.sp
                            else -> 15.sp
                        }
                        var dtmfTextLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                        Text(
                            text = dtmfText,
                            fontFamily = S40Mono,
                            fontWeight = FontWeight.Bold,
                            fontSize = dtmfFontSize,
                            color = theme.textPrimary,
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            onTextLayout = { dtmfTextLayout = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .s40CaretOverlay(
                                    textLayout = dtmfTextLayout,
                                    visible = true,
                                    caretOffset = dtmfText.length,
                                    color = theme.accent
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Keypad tone input • Right key: Clear",
                            fontSize = 10.5.sp,
                            color = theme.textSecondary
                        )
                    }
                }
            } else if (participants.size <= 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = call.contactName,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (call.contactName != call.number) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = call.number,
                            fontSize = 13.sp,
                            fontFamily = S40Mono,
                            color = theme.textSecondary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            call.isHeld -> "On hold • ${S40ViewModel.formatDuration(call.durationSeconds)}"
                            call.isConnected -> S40ViewModel.formatDuration(call.durationSeconds)
                            else -> "Calling..."
                        },
                        fontSize = 16.sp,
                        fontFamily = S40Mono,
                        fontWeight = FontWeight.Bold,
                        color = if (call.isHeld) Color(0xFFD97706) else theme.accent
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    itemsIndexed(participants) { _, member ->
                        val legStatus = when {
                            !member.isConnected -> "Calling..."
                            call.isConference && member.isInConference ->
                                if (call.conferenceHeld) "Conf. hold" else "Conference"
                            member.isHeld -> "On hold"
                            else -> "Active"
                        }
                        val isLegActive = member.isConnected && !member.isHeld && !(call.isConference && call.conferenceHeld)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (isLegActive) theme.accent.copy(alpha = 0.12f)
                                    else theme.dividerColor.copy(alpha = 0.25f)
                                )
                                .border(
                                    width = if (isLegActive) 1.dp else 0.7.dp,
                                    color = if (isLegActive) theme.accent else theme.dividerColor,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = member.contactName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = theme.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = member.number,
                                    fontSize = 10.5.sp,
                                    fontFamily = S40Mono,
                                    color = theme.textSecondary,
                                    maxLines = 1
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = legStatus,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLegActive) theme.accent else Color(0xFFD97706)
                                )
                                Text(
                                    text = S40ViewModel.formatDuration(member.durationSeconds),
                                    fontSize = 11.sp,
                                    fontFamily = S40Mono,
                                    color = theme.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Bottom audio/mode indicators + hardware red-key hint (zero icons)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (call.isMuted || call.isSpeaker) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (call.isMuted) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFD97706).copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("Muted", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                            }
                        }
                        if (call.isSpeaker) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(theme.accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("Loudspeaker", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = theme.accent)
                            }
                        }
                    }
                }
                Text(
                    text = if (call.dtmfBuffer.isNotEmpty()) {
                        "Right key: Clear digit • Hold: Clear all"
                    } else {
                        "End call: Press red key"
                    },
                    fontSize = 11.sp,
                    color = theme.textSecondary.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
fun S40EmergencyAlertOverlay(
    alert: NokiaNativeBridge.EmergencyAlertRecord,
    theme: S40ThemePreset,
    settings: S40Settings,
    onDismiss: () -> Unit
) {
    val headerBg = when (alert.category) {
        NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY -> Color(0xFFB71C1C)
        NokiaNativeBridge.AlertCategory.EXTREME_THREAT -> Color(0xFFC62828)
        NokiaNativeBridge.AlertCategory.SEVERE_THREAT -> Color(0xFFD97706)
        NokiaNativeBridge.AlertCategory.AMBER_ALERT -> Color(0xFFB45309)
        NokiaNativeBridge.AlertCategory.TEST_ALERT -> Color(0xFF1D4ED8)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(14.dp)
            .testTag("emergency_alert_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(theme.screenBg)
                .border(2.dp, headerBg, RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Emergency Alert",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alert.categoryLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Cell Broadcast • CH ${alert.channelId}",
                        fontSize = 10.sp,
                        fontFamily = S40Mono,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = alert.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.textPrimary
                )
                Text(
                    text = alert.body,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = theme.textPrimary
                )
                if (alert.timestampMs > 0L) {
                    Text(
                        text = settings.formatShortDateTime(alert.timestampMs, withYear = true),
                        fontSize = 11.sp,
                        fontFamily = S40Mono,
                        color = theme.textSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = headerBg,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_alert_ok_button")
                ) {
                    Text("OK", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun S40AlarmRingingOverlay(
    alarm: AlarmRingingState,
    onStop: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF2B0E0E)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(18.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(10.dp))
            Text("ALARM!", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F))
            Text(alarm.timeHm, fontSize = 36.sp, fontFamily = S40Mono, color = Color.White)
            Text(alarm.label, fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFD32F2F))
                    .padding(horizontal = 20.dp, vertical = 9.dp)
            ) {
                Text("Press any key to stop", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun S40ProgressOverlay(
    title: String,
    subtitle: String,
    progress: Float,
    theme: S40ThemePreset
) {
    val smoothProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 320,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "genericProgress"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(14.dp))
                .background(theme.screenBg)
                .border(1.5.dp, theme.headerBgBottom.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
        ) {
            S40HeaderBar(title = title, theme = theme)
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = theme.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(theme.dividerColor.copy(alpha = 0.85f))
                        .border(0.6.dp, theme.headerBgBottom.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(smoothProgress.coerceAtLeast(0.04f))
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                Brush.horizontalGradient(listOf(theme.highlightTop, theme.accent))
                            )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${(smoothProgress * 100).toInt()}%",
                    fontSize = 11.sp,
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    color = theme.accent
                )
            }
        }
    }
}

@Composable
fun S40ScreenSaverOverlay(
    settings: S40Settings,
    nowMillis: Long,
    keyguardLocked: Boolean,
    onWake: () -> Unit
) {
    val tz = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
    val timePattern = if (settings.time24h) "HH:mm" else "h:mm a"
    val timeStr = SimpleDateFormat(timePattern, Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    val dateStr = try {
        SimpleDateFormat(settings.dateFormat, Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    } catch (_: Exception) {
        SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    }
    val tintColor = if (settings.sleepMode || settings.powerSaver) Color(0xFFB0BEC5) else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040609))
            .clickable { onWake() },
        contentAlignment = Alignment.Center
    ) {
        if (!settings.sleepMode && settings.screenSaver != "None") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (settings.screenSaver == "Analogue clock") {
                    val cal = java.util.Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
                    val hr = cal.get(java.util.Calendar.HOUR)
                    val min = cal.get(java.util.Calendar.MINUTE)
                    Canvas(modifier = Modifier.size(116.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.minDimension / 2f - 4f
                        drawCircle(color = tintColor.copy(alpha = 0.7f), radius = r, center = c, style = Stroke(width = 3f))
                        val hAngle = Math.toRadians(((hr + min / 60.0) * 30.0) - 90.0)
                        val mAngle = Math.toRadians((min * 6.0) - 90.0)
                        drawLine(
                            color = tintColor,
                            start = c,
                            end = Offset(
                                (c.x + r * 0.52f * kotlin.math.cos(hAngle)).toFloat(),
                                (c.y + r * 0.52f * kotlin.math.sin(hAngle)).toFloat()
                            ),
                            strokeWidth = 5f
                        )
                        drawLine(
                            color = tintColor.copy(alpha = 0.9f),
                            start = c,
                            end = Offset(
                                (c.x + r * 0.78f * kotlin.math.cos(mAngle)).toFloat(),
                                (c.y + r * 0.78f * kotlin.math.sin(mAngle)).toFloat()
                            ),
                            strokeWidth = 3f
                        )
                        drawCircle(color = tintColor, radius = 4f, center = c)
                    }
                } else {
                    Text(
                        text = timeStr,
                        fontSize = 42.sp,
                        fontFamily = S40Mono,
                        fontWeight = FontWeight.Bold,
                        color = tintColor
                    )
                }
                Text(
                    text = dateStr,
                    fontSize = 13.sp,
                    color = tintColor.copy(alpha = 0.72f)
                )
                if (keyguardLocked) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Color(0xFFFFD54F), modifier = Modifier.size(14.dp))
                        Text("Locked", fontSize = 11.sp, color = Color(0xFFFFD54F))
                    }
                }
            }
        }
    }
}
