package com.example.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.JarIconExtractor
import com.example.model.S40ThemePreset
import com.example.ui.theme.S40Mono
import com.example.viewmodel.InstallOverlayState
import com.example.viewmodel.InstallStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Classic Nokia Series 40 direct Java package installer overlay:
 * 1) INSTALLING: Smooth animated progress bar + icon + percentage immediately on Install click.
 * 2) DONE: Checkmark badge + Open / Close actions (or ERROR with OK button).
 */
@Composable
fun S40InstallOverlay(
    state: InstallOverlayState,
    theme: S40ThemePreset,
    onOpenInstalled: () -> Unit,
    onDismiss: () -> Unit
) {
    val jarIcon by produceState<ImageBitmap?>(initialValue = null, state.jarPath) {
        value = if (state.jarPath.isNotBlank() && state.jarPath.endsWith(".jar", ignoreCase = true)) {
            withContext(Dispatchers.IO) { JarIconExtractor.getIcon(state.jarPath)?.asImageBitmap() }
        } else null
    }
    val smoothProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "installProgress"
    )
    val isGame = state.category == "Games"
    val sheetShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(enabled = state.stage != InstallStage.INSTALLING) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
                .background(theme.screenBg)
                .border(1.dp, theme.dividerColor.copy(alpha = 0.85f), sheetShape)
                .clickable(enabled = false) {}
                .padding(horizontal = 16.dp, vertical = 14.dp),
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

            Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (jarIcon != null) Color.Black.copy(alpha = 0.06f)
                            else if (isGame) Color(0xFF6366F1).copy(alpha = 0.16f)
                            else Color(0xFFD97706).copy(alpha = 0.16f)
                        )
                        .border(
                            width = 1.dp,
                            color = theme.dividerColor.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(13.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val safeIcon = jarIcon
                    when {
                        safeIcon != null -> Image(
                            bitmap = safeIcon,
                            contentDescription = state.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                        state.stage == InstallStage.ERROR -> Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Error",
                            tint = Color(0xFFD32F2F),
                            modifier = Modifier.size(28.dp)
                        )
                        isGame -> Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = state.name,
                            tint = Color(0xFF4F46E5),
                            modifier = Modifier.size(28.dp)
                        )
                        else -> com.example.ui.components.JavaCupIcon(
                            showCardBackground = true,
                            contentDescriptionText = state.name,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (state.stage == InstallStage.DONE) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A))
                            .border(2.dp, theme.screenBg, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Installed",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = state.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = theme.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val subtitleMeta = buildString {
                if (state.vendor.isNotBlank()) append(state.vendor)
                if (state.version.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append("v${state.version}")
                }
            }
            if (subtitleMeta.isNotEmpty()) {
                Text(
                    text = subtitleMeta,
                    fontSize = 11.sp,
                    color = theme.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            when (state.stage) {
                InstallStage.INSTALLING -> {
                    Text(
                        text = state.statusText.ifBlank { "Installing..." },
                        fontSize = 12.sp,
                        color = theme.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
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
                        fontFamily = S40Mono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.accent
                    )
                }

                InstallStage.DONE -> {
                    Text(
                        text = state.statusText.ifBlank { "Installed" },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF15803D),
                        textAlign = TextAlign.Center
                    )
                }

                InstallStage.ERROR -> {
                    Text(
                        text = state.statusText.ifBlank { "Unable to read package" },
                        fontSize = 12.sp,
                        color = Color(0xFFD32F2F),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
