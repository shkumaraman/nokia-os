package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.S40Key
import com.example.model.S40ModelProfile
import com.example.ui.theme.S40Sans

/**
 * Full-bleed edge-to-edge Nokia 112 front panel layout:
 * - Top earpiece bezel with metallic speaker grill and flat silver NOKIA wordmark.
 * - Centered exact Nokia 112 LCD framed to 128 x 160 px (4:5 aspect ratio, ~114 PPI proportions).
 * - Clean dark glass chin joining directly into the tactile hardware keypad (sole input surface).
 */
@Composable
fun NokiaPhoneShell(
    model: S40ModelProfile,
    lastPressedKey: S40Key?,
    onKeyPress: (S40Key) -> Unit,
    onKeyLongPress: (S40Key) -> Unit,
    modifier: Modifier = Modifier,
    onKeyLongPressRepeat: (S40Key) -> Unit = onKeyLongPress,
    onKeyRelease: (S40Key) -> Unit = {},
    torchOn: Boolean = false,
    hapticEnabled: Boolean = true,
    longPressMs: Long = 420L,
    keyRepeatMs: Long = 140L,
    allowDisplayTouch: Boolean = false,
    isFullscreen: Boolean = false,
    screenContent: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(if (isFullscreen) Color.Black else Color(0xFF0A0C10))
    ) {
        val hostDensity = LocalDensity.current
        val keypadAreaHeight = (maxHeight * 0.42f).coerceIn(236.dp, 372.dp)
        val navHeight = (keypadAreaHeight * 0.34f).coerceIn(92.dp, 130.dp)

        Column(modifier = Modifier.fillMaxSize()) {
            // Upper dark glossy glass bezel containing earpiece, NOKIA wordmark, and 4:5 (or edge-to-edge fullscreen) display
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(
                        if (isFullscreen) {
                            Brush.verticalGradient(listOf(Color.Black, Color.Black))
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF14181F),
                                    Color(0xFF0A0C10),
                                    Color(0xFF090B0E)
                                )
                            )
                        }
                    )
                    .then(if (isFullscreen) Modifier else Modifier.statusBarsPadding().padding(horizontal = 12.dp)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!isFullscreen) {
                    Spacer(Modifier.height(8.dp))
                    // Authentic Nokia 112 recessed earpiece speaker slot + top hardware torch LED
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(58.dp)
                                .height(7.5.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF040507))
                                .border(
                                    width = 0.9.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(Color(0xFF8C96A5).copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))
                                    ),
                                    shape = RoundedCornerShape(4.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(7) {
                                    Box(
                                        modifier = Modifier
                                            .size(2.2.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF39424E))
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .testTag("hardware_torch_led")
                                .semantics {
                                    contentDescription = if (torchOn) "Flashlight LED on" else "Flashlight LED off"
                                }
                                .clip(CircleShape)
                                .background(
                                    if (torchOn) Color(0xFFFFF59D) else Color(0xFF171B22)
                                )
                                .border(
                                    width = if (torchOn) 1.5.dp else 0.7.dp,
                                    color = if (torchOn) Color(0xFFFFEE58) else Color.White.copy(alpha = 0.16f),
                                    shape = CircleShape
                                )
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                    // Flat silver NOKIA wordmark above the LCD (matches Nokia 112 hardware)
                    Text(
                        text = "NOKIA",
                        fontFamily = S40Sans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 4.6.sp,
                        color = Color(0xFFDDE3EB).copy(alpha = 0.90f)
                    )
                    Spacer(Modifier.height(8.dp))
                }

                // Exact Nokia 112 128×160 (4:5 aspect ratio) TFT display window OR full-device cinema screen
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = if (isFullscreen) 0.dp else 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val widthFromHeight = maxHeight * (128f / 160f)
                    val lcdWidth = minOf(maxWidth, widthFromHeight)
                    val lcdHeight = lcdWidth * (160f / 128f)
                    val lcdScale = if (isFullscreen) 1f else (lcdWidth.value / 265f).coerceIn(0.80f, 1.24f)
                    val safeOsFontScale = hostDensity.fontScale.coerceIn(0.94f, 1.10f)
                    val screenFrameModifier = if (isFullscreen) {
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    } else {
                        Modifier
                            .width(lcdWidth)
                            .height(lcdHeight)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black)
                            .border(
                                width = 1.2.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFFB8C2D1).copy(alpha = 0.42f),
                                        Color.White.copy(alpha = 0.14f),
                                        Color(0xFF6B7787).copy(alpha = 0.34f)
                                    )
                                ),
                                shape = RoundedCornerShape(6.dp)
                            )
                    }
                    Box(modifier = screenFrameModifier) {
                        CompositionLocalProvider(
                            LocalDensity provides Density(
                                density = hostDensity.density * lcdScale,
                                fontScale = safeOsFontScale
                            )
                        ) {
                            screenContent()
                        }
                        // Hard touch shield on classic Nokia OS screens; disabled in Browser & Video Player
                        if (!allowDisplayTouch && !isFullscreen) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            )
                        }
                    }
                }
            }

            if (!isFullscreen) {
                // Brushed-silver metallic chamfer seam dividing glossy bezel and keypad deck
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF3E4652),
                                    Color(0xFFB4BECB),
                                    Color(0xFFE3E9F2),
                                    Color(0xFFB4BECB),
                                    Color(0xFF3E4652)
                                )
                            )
                        )
                )

                // Full edge-to-edge Hardware Keypad Deck
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = hostDensity.density,
                        fontScale = hostDensity.fontScale.coerceIn(0.92f, 1.10f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF161C26),
                                        Color(0xFF10141C),
                                        Color(0xFF0B0E14)
                                    )
                                )
                            )
                            .navigationBarsPadding()
                            .height(keypadAreaHeight)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    NavigationCluster(
                        model = model,
                        lastPressedKey = lastPressedKey,
                        hapticEnabled = hapticEnabled,
                        longPressMs = longPressMs,
                        keyRepeatMs = keyRepeatMs,
                        onKeyPress = onKeyPress,
                        onKeyLongPress = onKeyLongPress,
                        onKeyLongPressRepeat = onKeyLongPressRepeat,
                        onKeyRelease = onKeyRelease,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(navHeight)
                    )

                    NumericKeypad(
                        model = model,
                        lastPressedKey = lastPressedKey,
                        hapticEnabled = hapticEnabled,
                        onKeyPress = onKeyPress,
                        onKeyLongPress = onKeyLongPress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationCluster(
    model: S40ModelProfile,
    lastPressedKey: S40Key?,
    hapticEnabled: Boolean,
    longPressMs: Long,
    keyRepeatMs: Long,
    onKeyPress: (S40Key) -> Unit,
    onKeyLongPress: (S40Key) -> Unit,
    onKeyLongPressRepeat: (S40Key) -> Unit,
    onKeyRelease: (S40Key) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left side: Left Softkey pill + White Call handset pill (Nokia 112 style)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            HardwareButton(
                key = S40Key.SOFT_LEFT,
                contentDesc = "Left softkey",
                testTag = "key_soft_left",
                bgColor = Color(0xFF1A1E24),
                highlight = Color(0xFFD0DAE8),
                isActive = lastPressedKey == S40Key.SOFT_LEFT,
                hapticEnabled = hapticEnabled,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFEDF2F7))
                )
            }
            HardwareButton(
                key = S40Key.CALL,
                contentDesc = "Call button",
                testTag = "key_call",
                bgColor = Color(0xFF1A1E24),
                highlight = Color(0xFF9EE6B2),
                isActive = lastPressedKey == S40Key.CALL,
                hapticEnabled = hapticEnabled,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                NokiaHandsetGlyph(
                    isEndPower = false,
                    tint = Color(0xFF5CE686),
                    modifier = Modifier.size(width = 32.dp, height = 18.dp)
                )
            }
        }

        // Center: Iconic Nokia 112 brushed-silver true square (1:1) D-Pad ring + dark glossy OK button
        DPadCluster(
            model = model,
            lastPressedKey = lastPressedKey,
            hapticEnabled = hapticEnabled,
            longPressMs = longPressMs,
            keyRepeatMs = keyRepeatMs,
            onKeyPress = onKeyPress,
            onKeyLongPress = onKeyLongPress,
            onKeyLongPressRepeat = onKeyLongPressRepeat,
            onKeyRelease = onKeyRelease,
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
        )

        // Right side: Right Softkey pill + White End/Power handset pill (Nokia 112 style)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            HardwareButton(
                key = S40Key.SOFT_RIGHT,
                contentDesc = "Right softkey",
                testTag = "key_soft_right",
                bgColor = Color(0xFF1A1E24),
                highlight = Color(0xFFD0DAE8),
                isActive = lastPressedKey == S40Key.SOFT_RIGHT,
                hapticEnabled = hapticEnabled,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFEDF2F7))
                )
            }
            HardwareButton(
                key = S40Key.END_POWER,
                contentDesc = "End call and power button",
                testTag = "key_end_power",
                bgColor = Color(0xFF1A1E24),
                highlight = Color(0xFFFFA8A8),
                isActive = lastPressedKey == S40Key.END_POWER,
                hapticEnabled = hapticEnabled,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                longPressMs = longPressMs,
                onLongPressRepeat = onKeyLongPressRepeat,
                onRelease = onKeyRelease,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                NokiaHandsetGlyph(
                    isEndPower = true,
                    tint = Color(0xFFFF6B6B),
                    modifier = Modifier.size(width = 32.dp, height = 20.dp)
                )
            }
        }
    }
}

/**
 * Authentic Nokia 112 flat curved white handset glyph:
 * - Call key: clean upward-arcing curved handset outline
 * - End/Power key: downward-arcing curved handset with crisp power circle `⏻` beneath
 */
@Composable
private fun NokiaHandsetGlyph(
    isEndPower: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        if (!isEndPower) {
            drawArc(
                color = tint,
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.20f),
                size = Size(w * 0.84f, h * 1.45f),
                style = stroke
            )
            // Small downward receiver ends
            drawLine(tint, Offset(w * 0.11f, h * 0.62f), Offset(w * 0.11f, h * 0.84f), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.89f, h * 0.62f), Offset(w * 0.89f, h * 0.84f), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
        } else {
            // Downward arc handset
            drawArc(
                color = tint,
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.08f),
                size = Size(w * 0.84f, h * 1.35f),
                style = stroke
            )
            drawLine(tint, Offset(w * 0.11f, h * 0.45f), Offset(w * 0.11f, h * 0.66f), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.89f, h * 0.45f), Offset(w * 0.89f, h * 0.66f), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
            // Classic Nokia power symbol nestled beneath the arc
            val cx = w * 0.50f
            val cy = h * 0.68f
            val r = h * 0.22f
            drawArc(
                color = tint,
                startAngle = -55f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
            )
            drawLine(
                color = tint,
                start = Offset(cx, cy - r * 1.15f),
                end = Offset(cx, cy + r * 0.05f),
                strokeWidth = 1.9.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun DPadCluster(
    model: S40ModelProfile,
    lastPressedKey: S40Key?,
    hapticEnabled: Boolean,
    longPressMs: Long,
    keyRepeatMs: Long,
    onKeyPress: (S40Key) -> Unit,
    onKeyLongPress: (S40Key) -> Unit,
    onKeyLongPressRepeat: (S40Key) -> Unit,
    onKeyRelease: (S40Key) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    // Outer dark recessed well matching Nokia 112 body cutout
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF0A0D11))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(30.dp))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Iconic brushed-silver metallic squircle ring (Navi key)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFF1F4F8),
                            Color(0xFFBFC6CF),
                            Color(0xFF7D8590),
                            Color(0xFFDDE2E8)
                        )
                    )
                )
                .border(0.8.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(26.dp))
                .padding(1.dp)
        ) {
            // Up/Down/Left/Right directional hit zones on the silver chrome ring
            DPadDirectionZone(
                key = S40Key.DPAD_UP,
                desc = "D-Pad Up",
                testTag = "key_dpad_up",
                isActive = lastPressedKey == S40Key.DPAD_UP,
                glow = model.keyBacklightColor,
                hapticEnabled = hapticEnabled,
                longPressMs = longPressMs,
                keyRepeatMs = keyRepeatMs,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                onLongPressRepeat = onKeyLongPressRepeat,
                onRelease = onKeyRelease,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight(0.32f)
            )
            DPadDirectionZone(
                key = S40Key.DPAD_DOWN,
                desc = "D-Pad Down",
                testTag = "key_dpad_down",
                isActive = lastPressedKey == S40Key.DPAD_DOWN,
                glow = model.keyBacklightColor,
                hapticEnabled = hapticEnabled,
                longPressMs = longPressMs,
                keyRepeatMs = keyRepeatMs,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                onLongPressRepeat = onKeyLongPressRepeat,
                onRelease = onKeyRelease,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight(0.32f)
            )
            DPadDirectionZone(
                key = S40Key.DPAD_LEFT,
                desc = "D-Pad Left",
                testTag = "key_dpad_left",
                isActive = lastPressedKey == S40Key.DPAD_LEFT,
                glow = model.keyBacklightColor,
                hapticEnabled = hapticEnabled,
                longPressMs = longPressMs,
                keyRepeatMs = keyRepeatMs,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                onLongPressRepeat = onKeyLongPressRepeat,
                onRelease = onKeyRelease,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.32f)
                    .fillMaxHeight(0.72f)
            )
            DPadDirectionZone(
                key = S40Key.DPAD_RIGHT,
                desc = "D-Pad Right",
                testTag = "key_dpad_right",
                isActive = lastPressedKey == S40Key.DPAD_RIGHT,
                glow = model.keyBacklightColor,
                hapticEnabled = hapticEnabled,
                longPressMs = longPressMs,
                keyRepeatMs = keyRepeatMs,
                onPress = onKeyPress,
                onLongPress = onKeyLongPress,
                onLongPressRepeat = onKeyLongPressRepeat,
                onRelease = onKeyRelease,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.32f)
                    .fillMaxHeight(0.72f)
            )

            // Dark glossy rounded-square Center OK button inset inside the chrome ring
            var pressed by remember { mutableStateOf(false) }
            val active = pressed || lastPressedKey == S40Key.SELECT
            val scale by animateFloatAsState(
                targetValue = if (active) 0.93f else 1f,
                animationSpec = spring(stiffness = 780f),
                label = "dpad_center_scale"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.70f)
                    .scale(scale)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = if (active) listOf(Color(0xFF2B3544), Color(0xFF0E131A))
                            else listOf(Color(0xFF1F242B), Color(0xFF0A0C10))
                        )
                    )
                    .border(
                        width = if (active) 1.3.dp else 1.0.dp,
                        color = if (active) model.keyBacklightColor else Color.Black.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .testTag("key_select")
                    .semantics {
                        contentDescription = "Center select button"
                        role = Role.Button
                    }
                    .pointerInput(hapticEnabled) {
                        detectTapGestures(
                            onPress = {
                                pressed = true
                                if (hapticEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                tryAwaitRelease()
                                pressed = false
                            },
                            onTap = { onKeyPress(S40Key.SELECT) },
                            onLongPress = { onKeyLongPress(S40Key.SELECT) }
                        )
                    }
            )
        }
    }
}

@Composable
private fun DPadDirectionZone(
    key: S40Key,
    desc: String,
    testTag: String,
    isActive: Boolean,
    glow: Color,
    hapticEnabled: Boolean,
    longPressMs: Long,
    keyRepeatMs: Long,
    onPress: (S40Key) -> Unit,
    onLongPress: (S40Key) -> Unit,
    onLongPressRepeat: (S40Key) -> Unit,
    onRelease: (S40Key) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val active = pressed || isActive
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) glow.copy(alpha = 0.34f) else Color.Transparent)
            .testTag(testTag)
            .semantics {
                contentDescription = desc
                role = Role.Button
            }
            .pointerInput(key, hapticEnabled, longPressMs, keyRepeatMs) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        if (hapticEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        var longFired = false
                        val holdJob = scope.launch {
                            kotlinx.coroutines.delay(longPressMs.coerceIn(250L, 1000L))
                            longFired = true
                            onLongPress(key)
                            while (true) {
                                kotlinx.coroutines.delay(keyRepeatMs.coerceIn(60L, 300L))
                                onLongPressRepeat(key)
                            }
                        }
                        val released = try {
                            tryAwaitRelease()
                        } finally {
                            holdJob.cancel()
                            pressed = false
                            if (longFired) {
                                onRelease(key)
                            }
                        }
                        if (released && !longFired) {
                            onPress(key)
                        }
                    }
                )
            }
    )
}

@Composable
private fun NumericKeypad(
    model: S40ModelProfile,
    lastPressedKey: S40Key?,
    hapticEnabled: Boolean,
    onKeyPress: (S40Key) -> Unit,
    onKeyLongPress: (S40Key) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember {
        listOf(
            listOf(S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3),
            listOf(S40Key.NUM_4, S40Key.NUM_5, S40Key.NUM_6),
            listOf(S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9),
            listOf(S40Key.STAR, S40Key.NUM_0, S40Key.HASH)
        )
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        rows.forEachIndexed { rowIndex, rowKeys ->
            if (rowIndex > 0) {
                // Subtle authentic Nokia C2 horizontal brushed-silver keypad divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(0.8.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFF9EA9B8).copy(alpha = 0.42f),
                                    Color(0xFFD5DEE8).copy(alpha = 0.55f),
                                    Color(0xFF9EA9B8).copy(alpha = 0.42f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                rowKeys.forEach { key ->
                    val tag = "key_${key.name.lowercase()}"
                    val sub = when (key) {
                        S40Key.NUM_1 -> "∞"
                        S40Key.NUM_0 -> "⎵"
                        S40Key.HASH -> "♪⇧"
                        S40Key.STAR -> "+"
                        else -> key.subLabel
                    }
                    HardwareButton(
                        key = key,
                        contentDesc = "Key ${key.label} $sub",
                        testTag = tag,
                        bgColor = Color(0xFF171A1F),
                        highlight = model.keyBacklightColor,
                        isActive = lastPressedKey == key,
                        hapticEnabled = hapticEnabled,
                        onPress = onKeyPress,
                        onLongPress = onKeyLongPress,
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = key.label,
                                fontFamily = S40Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = if (key == S40Key.STAR || key == S40Key.HASH) 23.sp else 22.sp,
                                color = if (lastPressedKey == key) model.keyBacklightColor else Color(0xFFF3F6FA)
                            )
                            if (key == S40Key.NUM_5) {
                                Spacer(Modifier.width(4.dp))
                                // Authentic Nokia tactile locator pip bar on key 5
                                Box(
                                    modifier = Modifier
                                        .width(2.2.dp)
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0xFFB5BFCC))
                                )
                                Spacer(Modifier.width(4.dp))
                            } else {
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = sub,
                                fontFamily = S40Sans,
                                fontWeight = FontWeight.Normal,
                                fontSize = if (key == S40Key.NUM_1) 13.sp else 11.5.sp,
                                letterSpacing = 0.4.sp,
                                color = Color(0xFFD5DDE8).copy(alpha = 0.90f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareButton(
    key: S40Key,
    contentDesc: String,
    testTag: String,
    bgColor: Color,
    highlight: Color,
    isActive: Boolean,
    hapticEnabled: Boolean,
    onPress: (S40Key) -> Unit,
    onLongPress: (S40Key) -> Unit,
    longPressMs: Long = 420L,
    onLongPressRepeat: ((S40Key) -> Unit)? = null,
    onRelease: ((S40Key) -> Unit)? = null,
    holdRepeatMs: Long = 200L,
    cornerRadius: androidx.compose.ui.unit.Dp = 12.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val active = pressed || isActive
    val scale by animateFloatAsState(
        targetValue = if (active) 0.96f else 1f,
        animationSpec = spring(stiffness = 800f),
        label = "hw_key_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) highlight.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
        label = "hw_key_border"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.verticalGradient(
                    colors = if (active) {
                        listOf(Color(0xFF2D3542), bgColor)
                    } else {
                        listOf(Color(0xFF2B3038), bgColor, Color(0xFF101318))
                    }
                )
            )
            .border(
                width = if (active) 1.2.dp else 0.8.dp,
                color = borderColor,
                shape = RoundedCornerShape(cornerRadius)
            )
            .testTag(testTag)
            .semantics {
                contentDescription = contentDesc
                role = Role.Button
            }
            .pointerInput(key, hapticEnabled, longPressMs, onLongPressRepeat != null) {
                if (onLongPressRepeat != null) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            if (hapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            var longFired = false
                            val holdJob = scope.launch {
                                kotlinx.coroutines.delay(longPressMs.coerceIn(300L, 900L))
                                longFired = true
                                if (hapticEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                onLongPress(key)
                                while (true) {
                                    kotlinx.coroutines.delay(holdRepeatMs.coerceIn(100L, 300L))
                                    onLongPressRepeat(key)
                                }
                            }
                            val released = try {
                                tryAwaitRelease()
                            } finally {
                                holdJob.cancel()
                                pressed = false
                                if (longFired) {
                                    onRelease?.invoke(key)
                                }
                            }
                            if (released && !longFired) {
                                onPress(key)
                            }
                        }
                    )
                } else {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            if (hapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { onPress(key) },
                        onLongPress = { onLongPress(key) }
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
