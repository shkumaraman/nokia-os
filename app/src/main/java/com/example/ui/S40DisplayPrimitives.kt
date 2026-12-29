package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.PendingPermissionRequest
import com.example.engine.PermissionDecision
import com.example.engine.S40Settings
import com.example.model.AlarmRingingState
import com.example.model.ContextOption
import com.example.model.InCallState
import com.example.model.S40BootStyle
import com.example.model.S40Dialog
import com.example.model.S40ProfileId
import com.example.model.S40ThemePreset
import com.example.ui.theme.KeyCallGreen
import com.example.ui.theme.KeyEndRed
import com.example.ui.theme.S40Mono
import com.example.ui.theme.S40Sans
import com.example.viewmodel.S40ViewModel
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
                if (settings.flightMode) {
                    Icon(Icons.Filled.Flight, contentDescription = "Flight mode", tint = Color.White, modifier = Modifier.size(15.dp))
                } else {
                    SignalBars(bars = settings.signalBars)
                    Text(
                        text = when {
                            !settings.mobileDataEnabled -> "GSM"
                            settings.modelProfile.hasGpsPositioningLog -> "3G"
                            else -> "E"
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.94f),
                        fontFamily = S40Mono
                    )
                    if (settings.dualSimMode == "Dual SIM") {
                        Text(
                            text = "1|2",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB3E5FC),
                            fontFamily = S40Mono
                        )
                    } else if (settings.dualSimMode == "SIM 2 only") {
                        Text(
                            text = "S2",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB3E5FC),
                            fontFamily = S40Mono
                        )
                    }
                    if (settings.callDivert) {
                        Text(
                            text = "↪",
                            fontSize = 10.sp,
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
                if (settings.batterySaver) {
                    Text("⚡", fontSize = 10.sp, color = Color(0xFFFFEB3B))
                }
                BatteryBars(bars = settings.batteryBars)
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
                .background(theme.screenBg)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontSize = (16f * fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = theme.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (rightBadge.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(theme.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = rightBadge,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = S40Mono,
                        color = theme.accent
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(theme.dividerColor)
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
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.62f)))
    } else {
        Brush.verticalGradient(listOf(theme.softkeyBgTop, theme.softkeyBgBottom))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!transparentOnStandby) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.18f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(bgBrush)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.softkeyText.copy(alpha = 0.94f),
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = centerLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = theme.softkeyText,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1.2f)
            )
            Text(
                text = rightLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.softkeyText.copy(alpha = 0.94f),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun S40ListRow(
    title: String,
    subtitle: String = "",
    trailing: String = "",
    selected: Boolean,
    theme: S40ThemePreset,
    fontScale: Float = 1f,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {}
) {
    val bg = if (selected) {
        Brush.verticalGradient(listOf(theme.highlightTop, theme.highlightBottom))
    } else {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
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
                .padding(horizontal = 10.dp, vertical = 9.dp),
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
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = subtitle,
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
                        fontSize = 10.5.sp,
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
    statusText: String = "Starting Nokia OS...",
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

    // Play classic 9-frame Nokia handshake sprite sequence on crisp white background
    if (!isShutdown && style == S40BootStyle.CLASSIC_HANDS) {
        val frames = remember {
            listOf(
                com.example.R.drawable.boot_handshake_01,
                com.example.R.drawable.boot_handshake_02,
                com.example.R.drawable.boot_handshake_03,
                com.example.R.drawable.boot_handshake_04,
                com.example.R.drawable.boot_handshake_05,
                com.example.R.drawable.boot_handshake_06,
                com.example.R.drawable.boot_handshake_07,
                com.example.R.drawable.boot_handshake_08,
                com.example.R.drawable.boot_handshake_09
            )
        }
        var frameIdx by remember { mutableStateOf(0) }
        LaunchedEffect(style, isShutdown, isFastBoot) {
            val delaysMs = longArrayOf(270L, 270L, 270L, 280L, 300L, 360L, 420L, 440L, 520L)
            for (i in frames.indices) {
                frameIdx = i
                kotlinx.coroutines.delay(delaysMs[i])
            }
            onVideoFinished()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("boot_handshake_overlay")
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = frames[frameIdx.coerceIn(0, frames.lastIndex)]),
                contentDescription = "Nokia Connecting People handshake animation",
                contentScale = ContentScale.FillWidth,
                alignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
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
                text = if (isShutdown) "Shutting down..." else "NOKIA",
                fontFamily = S40Sans,
                fontWeight = FontWeight.Bold,
                fontSize = if (isShutdown) 16.sp else 30.sp,
                letterSpacing = if (isShutdown) 0.6.sp else 8.sp,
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

    val headerColor = if (isCrashRecovery) Color(0xFFB71C1C) else Color(0xFF0D47A1)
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
                        fontSize = 9.5.sp,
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
                    fontSize = 11.sp,
                    color = Color(0xFF81D4FA)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = diagnosticText,
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFFE3F2FD)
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
                            color = if (isSel) Color.White else Color(0xFF7CC4FF)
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
                color = Color(0xFF81D4FA),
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
            .background(Color.Black.copy(alpha = 0.48f)),
        contentAlignment = Alignment.BottomStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .padding(start = 10.dp, bottom = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(theme.screenBg)
                .border(1.5.dp, theme.headerBgBottom, RoundedCornerShape(12.dp))
        ) {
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

@Composable
fun S40DialogOverlay(
    dialog: S40Dialog,
    inputText: String,
    onInputChange: (String) -> Unit,
    theme: S40ThemePreset,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(12.dp))
                .background(theme.screenBg)
                .border(1.5.dp, theme.headerBgBottom, RoundedCornerShape(12.dp))
        ) {
            S40HeaderBar(title = dialog.title, theme = theme)
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = dialog.message,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = if (dialog.isError) Color(0xFFD32F2F) else theme.textPrimary
                )
                if (dialog.isInput) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        singleLine = true,
                        label = { Text(dialog.inputLabel, fontSize = 11.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = theme.textPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.accent,
                            unfocusedBorderColor = theme.dividerColor
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(theme.accent)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("OK", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (dialog.isConfirm || dialog.isInput) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, theme.textSecondary, RoundedCornerShape(8.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Cancel", color = theme.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(22.dp))
                .background(theme.screenBg)
                .border(1.dp, theme.dividerColor, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(theme.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Security,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Allow ${request.appName} to access ${request.permission.label.lowercase(Locale.US)}?",
                fontSize = 14.5.sp,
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
            Spacer(Modifier.height(14.dp))
            val choices = listOf(
                PermissionDecision.WHILE_USING to "While using the app",
                PermissionDecision.ONLY_THIS_TIME to "Only this time",
                PermissionDecision.DONT_ALLOW to "Don't allow"
            )
            choices.forEachIndexed { idx, (dec, label) ->
                val isSelected = idx == selectedIdx.coerceIn(0, choices.lastIndex)
                val baseColor = if (dec == PermissionDecision.DONT_ALLOW) Color(0xFFD32F2F) else theme.accent
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.5.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isSelected) baseColor
                            else theme.dividerColor.copy(alpha = 0.35f)
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 0.dp,
                            color = if (isSelected) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(vertical = 10.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else if (dec == PermissionDecision.DONT_ALLOW) Color(0xFFD32F2F) else theme.accent
                    )
                }
            }
        }
    }
}

@Composable
fun S40ActiveCallOverlay(
    call: InCallState,
    theme: S40ThemePreset,
    onMute: () -> Unit,
    onSpeaker: () -> Unit,
    onEnd: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A2A52), Color(0xFF051326)))
            )
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (call.isConnected) "Active call • ${call.simSlot}" else "Calling via ${call.simSlot}...",
                    fontSize = 13.sp,
                    color = Color(0xFF81D4FA)
                )
                if (call.statusNote.isNotEmpty() || call.callerIdHidden) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = listOfNotNull(
                            if (call.callerIdHidden) "ID hidden" else null,
                            call.statusNote.takeIf { it.isNotEmpty() }
                        ).joinToString(" • "),
                        fontSize = 10.5.sp,
                        color = Color(0xFFB0BEC5)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(KeyCallGreen.copy(alpha = 0.25f))
                        .border(2.5.dp, KeyCallGreen, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Call, contentDescription = null, tint = KeyCallGreen, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(call.contactName, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
                Text(call.number, fontSize = 14.sp, fontFamily = S40Mono, color = Color.White.copy(alpha = 0.78f))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (call.isConnected) S40ViewModel.formatDuration(call.durationSeconds) else "Dialling...",
                    fontSize = 16.sp,
                    fontFamily = S40Mono,
                    color = Color(0xFF76FF03)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (call.isMuted) "Unmute" else "Mute",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (call.isMuted) Color(0xFFFFD54F) else Color.White
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(KeyEndRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.CallEnd, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Text(
                    text = if (call.isSpeaker) "Earpiece" else "Loudsp.",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (call.isSpeaker) Color(0xFF7EC8FF) else Color.White
                )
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
            Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(52.dp))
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(12.dp))
                .background(theme.screenBg)
                .border(1.5.dp, theme.headerBgBottom, RoundedCornerShape(12.dp))
        ) {
            S40HeaderBar(title = title, theme = theme)
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = theme.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = theme.accent,
                    trackColor = theme.dividerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${(progress * 100).toInt()}%",
                    fontSize = 11.sp,
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.textSecondary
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
