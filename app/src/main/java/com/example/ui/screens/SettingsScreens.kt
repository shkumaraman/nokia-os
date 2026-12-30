package com.example.ui.screens

import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.example.nativeos.NokiaNativeBridge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.FileStorageEngine
import com.example.engine.S40Settings
import com.example.model.S40BootStyle
import com.example.model.S40Language
import com.example.model.S40ModelProfile
import com.example.model.S40ProfileId
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsHomeScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onNavigate: (S40Screen) -> Unit,
    onRestoreFactory: () -> Unit
) {
    val items: List<Pair<Pair<String, String>, () -> Unit>> = listOf(
        ("Profiles" to settings.activeProfile.displayName) to { onNavigate(S40Screen.ProfilesList) },
        ("Tones" to settings.effectiveRingtone) to { onNavigate(S40Screen.TonesSettings) },
        ("Display" to settings.theme.displayName) to { onNavigate(S40Screen.DisplaySettings) },
        ("Date and time" to if (settings.time24h) "24-hour" else "12-hour") to { onNavigate(S40Screen.DateTimeSettings) },
        ("My shortcuts" to "") to { onNavigate(S40Screen.ShortcutsSettings) },
        ("Connectivity" to com.example.nativeos.NokiaNativeBridge.connStatusSummary()) to { onNavigate(S40Screen.ConnectivitySettings) },
        ("Location" to if (settings.locationEnabled && !settings.flightMode) settings.locationMode else "Off") to { onNavigate(S40Screen.LocationSettings) },
        ("Call settings" to "") to { onNavigate(S40Screen.CallSettings) },
        ("Dual SIM" to settings.dualSimMode) to { onNavigate(S40Screen.DualSimSettings) },
        ("Phone settings" to settings.language.label) to { onNavigate(S40Screen.PhoneSettings) },
        ("Enhancements" to "") to { onNavigate(S40Screen.EnhancementsSettings) },
        ("Configuration" to settings.configApn) to { onNavigate(S40Screen.ConfigSettings) },
        ("Security" to if (settings.pinRequest) "PIN On" else "") to { onNavigate(S40Screen.SecuritySettings) },
        ("Accessibility" to if (settings.a11yHighContrastFocus) "High Contrast" else "Standard") to { onNavigate(S40Screen.AccessibilitySettings) },
        ("Emergency alerts" to if (settings.emergencyTestAlerts) "Test On" else "Active") to { onNavigate(S40Screen.EmergencyAlertsSettings) },
        ("Apps" to "Manage") to { onNavigate(S40Screen.PermissionManagerScreen) },
        ("Phone updates" to settings.modelProfile.firmware) to { onNavigate(S40Screen.SoftwareUpdate) },
        ("Memory & storage" to "") to { onNavigate(S40Screen.MemoryStatus) },
        ("Device details" to settings.modelProfile.displayName) to { onNavigate(S40Screen.DeviceInfo) },
        ("Restore factory sett." to "") to onRestoreFactory
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(vertical = 4.dp)) {
        itemsIndexed(items) { idx, (meta, action) ->
            S40ListRow(
                title = meta.first,
                trailing = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = { onSelect(idx); action() }
            )
        }
    }
}

@Composable
fun SimpleSettingsListScreen(
    rows: List<Triple<String, String, () -> Unit>>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val safeIdx = if (rows.isEmpty()) 0 else selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, rows.size) { if (rows.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(vertical = 4.dp)) {
        itemsIndexed(rows) { idx, (title, value, action) ->
            S40ListRow(
                title = title,
                trailing = value,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = { onSelect(idx); action() }
            )
        }
    }
}

@Composable
fun TonePickerScreen(
    tones: List<String>,
    currentTone: String,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onPreview: (String) -> Unit,
    onStopPreview: () -> Unit,
    onChoose: (String) -> Unit
) {
    val safeIdx = if (tones.isEmpty()) 0 else selectedIndex.coerceIn(0, tones.lastIndex)
    val listState = rememberLazyListState()

    LaunchedEffect(safeIdx, tones) {
        if (tones.isNotEmpty()) {
            listState.ensureVisibleItem(safeIdx)
            // Small debounce so rapid D-Pad scrolling doesn't spam MediaPlayer
            kotlinx.coroutines.delay(90L)
            onPreview(tones[safeIdx])
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopPreview() }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        itemsIndexed(tones) { idx, tone ->
            val isSel = idx == safeIdx
            val isCurrent = tone.equals(currentTone, ignoreCase = true)
            val isSilent = tone.equals("Silent", ignoreCase = true)
            S40ListRow(
                title = tone,
                trailing = if (isCurrent) "Active" else "",
                selected = isSel,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isSel) Color.White.copy(alpha = 0.22f)
                                else settings.theme.accent.copy(alpha = 0.12f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isCurrent && isSel -> Icons.Filled.Check
                                isSilent -> Icons.AutoMirrored.Filled.VolumeOff
                                else -> Icons.Filled.MusicNote
                            },
                            contentDescription = tone,
                            tint = if (isSel) Color.White else settings.theme.accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                onClick = {
                    if (isSel) onChoose(tone)
                    else onSelect(idx)
                }
            )
        }
    }
}

@Composable
fun ProfilesListScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onActivateProfile: (S40ProfileId) -> Unit,
    onPreviewTone: () -> Unit
) {
    val profiles = S40ProfileId.entries
    val safeIdx = selectedIndex.coerceIn(0, profiles.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(vertical = 4.dp)
    ) {
        itemsIndexed(profiles) { idx, prof ->
            val isActive = prof == settings.activeProfile
            S40ListRow(
                title = prof.displayName,
                trailing = if (isActive) "Active" else "",
                selected = idx == safeIdx,
                theme = settings.theme,
                onClick = { onSelect(idx); onActivateProfile(prof) }
            )
        }
    }
}

@Composable
fun BluetoothManagerScreen(
    settings: S40Settings,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onToggleBluetooth: () -> Unit,
    onToggleVisibility: () -> Unit = {},
    onEditName: () -> Unit = {}
) {
    val rows = listOf(
        Triple("Bluetooth", if (settings.bluetoothOn) "On" else "Off", onToggleBluetooth),
        Triple("Phone's visibility", if (settings.bluetoothVisible) "Shown to all" else "Hidden", onToggleVisibility),
        Triple("Device label", settings.bluetoothName, onEditName)
    )
    val safeIdx = selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.dividerColor.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = if (settings.bluetoothOn) "Bluetooth active • ${settings.bluetoothName} (System)" else "Tap Bluetooth to open system panel",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = settings.theme.textSecondary
            )
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            itemsIndexed(rows) { idx, (title, value, action) ->
                S40ListRow(
                    title = title,
                    subtitle = if (idx == 2) value else "",
                    trailing = if (idx != 2) value else "",
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = { onSelect(idx); action() }
                )
            }
        }
    }
}

@Composable
fun WifiHotspotManagerScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onToggleHotspot: () -> Unit,
    onEditSsid: () -> Unit,
    onEditPassword: () -> Unit,
    onCycleSecurity: () -> Unit
) {
    val rows = listOf(
        Triple("Wi-Fi hotspot", if (settings.wifiHotspotOn) "On" else "Off", onToggleHotspot),
        Triple("Network name", settings.wifiHotspotSsid, onEditSsid),
        Triple("Password", if (settings.wifiHotspotSecurity == "Open") "None" else "*".repeat(settings.wifiHotspotPassword.length.coerceAtLeast(4)), onEditPassword),
        Triple("Security", settings.wifiHotspotSecurity, onCycleSecurity)
    )
    val safeIdx = selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.dividerColor.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = if (settings.wifiHotspotOn) "Hotspot: ${settings.wifiHotspotSsid} (System)" else "Tap Hotspot to open system panel",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = settings.theme.textSecondary
            )
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            itemsIndexed(rows) { idx, (title, value, action) ->
                S40ListRow(
                    title = title,
                    trailing = value,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = { onSelect(idx); action() }
                )
            }
        }
    }
}

@Composable
fun ThemePickerScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onApply: (S40ThemePreset) -> Unit
) {
    val themes = S40ThemePreset.entries
    val safeIdx = selectedIndex.coerceIn(0, themes.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        itemsIndexed(themes) { idx, t ->
            val wp = t.matchingWallpaper
            val isSelected = idx == safeIdx
            val isActive = t == settings.theme
            S40ListRow(
                title = t.displayName,
                subtitle = "With ${wp.displayName}",
                trailing = if (isActive) "Active" else "",
                selected = isSelected,
                theme = settings.theme,
                leading = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = wp.drawableRes),
                            contentDescription = "Wallpaper preview for ${t.displayName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    1.dp,
                                    if (isSelected) Color.White else settings.theme.dividerColor,
                                    RoundedCornerShape(6.dp)
                                )
                        )
                        Column(
                            modifier = Modifier
                                .size(width = 10.dp, height = 28.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .border(0.75.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                        ) {
                            Box(Modifier.weight(1f).fillMaxWidth().background(t.headerBgTop))
                            Box(Modifier.weight(1f).fillMaxWidth().background(t.highlightTop))
                            Box(Modifier.weight(1f).fillMaxWidth().background(t.screenBg))
                        }
                    }
                },
                onClick = { onSelect(idx); onApply(t) }
            )
        }
    }
}

@Composable
fun WallpaperPickerScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onApply: (S40Wallpaper) -> Unit,
    onPickCustom: () -> Unit = {}
) {
    val walls = S40Wallpaper.entries
    val totalCount = walls.size + 1
    val safeIdx = selectedIndex.coerceIn(0, totalCount - 1)
    val hasCustom = settings.customWallpaperPath.isNotBlank()
    val customWallpaperBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = settings.customWallpaperPath
    ) {
        val path = settings.customWallpaperPath
        value = if (path.isNotBlank() && FileStorageEngine.isRealFilePath(path)) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.decodeSampledBitmap(path, 720, 960)?.asImageBitmap()
            }
        } else null
    }

    val isCustomHighlighted = safeIdx == walls.size
    val highlightedPreset = if (!isCustomHighlighted) walls[safeIdx] else settings.wallpaper
    val showCustomBackground = isCustomHighlighted && customWallpaperBitmap != null
    val previewKey = if (showCustomBackground) "custom:${settings.customWallpaperPath}" else "preset:${highlightedPreset.id}"
    val previewLabel = if (isCustomHighlighted) {
        if (hasCustom) settings.wallpaperDisplayLabel else "Custom photo"
    } else {
        highlightedPreset.displayName
    }

    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = previewKey,
            animationSpec = tween(durationMillis = 240),
            label = "wallpaperLivePreview"
        ) { key ->
            val customBmp = customWallpaperBitmap
            if (key.startsWith("custom:") && customBmp != null) {
                Image(
                    bitmap = customBmp,
                    contentDescription = "Wallpaper preview $previewLabel",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val wpId = key.removePrefix("preset:")
                val wp = S40Wallpaper.fromId(wpId)
                Image(
                    painter = painterResource(id = wp.drawableRes),
                    contentDescription = "Wallpaper preview ${wp.displayName}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.24f),
                            Color.Black.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.62f)
                        )
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                itemsIndexed(walls) { idx, w ->
                    val isSelected = idx == safeIdx
                    val isActive = !hasCustom && w == settings.wallpaper
                    WallpaperOverlayRow(
                        title = w.displayName,
                        subtitle = if (isActive) "Active wallpaper" else "",
                        badge = if (isActive) "Active" else "",
                        selected = isSelected,
                        theme = settings.theme,
                        leading = {
                            Image(
                                painter = painterResource(id = w.drawableRes),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .border(
                                        1.dp,
                                        if (isSelected) Color.White else Color.White.copy(alpha = 0.45f),
                                        RoundedCornerShape(7.dp)
                                    )
                            )
                        },
                        onClick = { onSelect(idx); onApply(w) }
                    )
                }
                item(key = "custom_wallpaper_picker") {
                    val customIdx = walls.size
                    val isSelected = safeIdx == customIdx
                    WallpaperOverlayRow(
                        title = "Pick custom photo...",
                        subtitle = if (hasCustom) settings.wallpaperDisplayLabel else "From Device Gallery",
                        badge = if (hasCustom) "Active" else "",
                        selected = isSelected,
                        theme = settings.theme,
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(7.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                val customBmp = customWallpaperBitmap
                                if (customBmp != null) {
                                    Image(
                                        bitmap = customBmp,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoLibrary,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            onSelect(customIdx)
                            onPickCustom()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WallpaperOverlayRow(
    title: String,
    subtitle: String,
    badge: String,
    selected: Boolean,
    theme: S40ThemePreset,
    leading: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val bgBrush = if (selected) {
        Brush.verticalGradient(listOf(theme.highlightTop.copy(alpha = 0.94f), theme.highlightBottom.copy(alpha = 0.94f)))
    } else {
        Brush.verticalGradient(listOf(Color(0x88101824), Color(0x88101824)))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgBrush)
            .border(
                width = if (selected) 1.2.dp else 0.7.dp,
                color = if (selected) Color.White.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.18f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (badge.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.22f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun InfoDocumentScreen(
    lines: List<Pair<String, String>>,
    settings: S40Settings,
    selectedIndex: Int = 0
) {
    val safeIdx = if (lines.isEmpty()) 0 else selectedIndex.coerceIn(0, lines.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, lines.size) {
        if (lines.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(lines) { idx, (label, value) ->
            val focused = idx == safeIdx
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (focused) settings.theme.accent.copy(alpha = 0.14f)
                        else settings.theme.dividerColor.copy(alpha = 0.25f)
                    )
                    .border(
                        width = if (focused) 1.2.dp else 0.dp,
                        color = if (focused) settings.theme.accent else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(label, fontSize = 11.sp, color = settings.theme.accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(value, fontSize = 13.sp, fontFamily = S40Mono, color = settings.theme.textPrimary)
            }
        }
    }
}

@Composable
fun BootSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onCycleStyle: () -> Unit,
    onToggleFastBoot: () -> Unit,
    onToggleCrashRecovery: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleSkip: () -> Unit,
    onEnterRecovery: () -> Unit,
    onReplayBoot: () -> Unit,
    onShutdown: () -> Unit,
    lastBootLabel: String = "Healthy",
    onShowBootStatus: () -> Unit = {}
) {
    val rows = listOf(
        Triple("Startup style", settings.bootStyle.label, onCycleStyle),
        Triple("Fast boot", if (settings.fastBootEnabled) "On" else "Off", onToggleFastBoot),
        Triple("Crash recovery", if (settings.crashRecoveryEnabled) "On" else "Off", onToggleCrashRecovery),
        Triple("Startup sound", if (settings.bootSoundEnabled) "On" else "Off", onToggleSound),
        Triple("Allow skip", if (settings.bootSkipAllowed) "Yes" else "No", onToggleSkip),
        Triple("Recovery mode", "Reboot now", onEnterRecovery),
        Triple("Preview boot", "Play now", onReplayBoot),
        Triple("Power off phone", "Shutdown", onShutdown),
        Triple("Last boot status", lastBootLabel, onShowBootStatus)
    )
    SimpleSettingsListScreen(rows, settings, selectedIndex, onSelect)
}

fun nextLanguage(cur: S40Language): S40Language {
    val all = S40Language.entries
    return all[(all.indexOf(cur) + 1) % all.size]
}

fun nextBootStyle(cur: S40BootStyle): S40BootStyle {
    val all = S40BootStyle.entries
    return all[(all.indexOf(cur) + 1) % all.size]
}

private data class EmergencyAlertRowSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val checked: Boolean?,
    val lockedOn: Boolean = false,
    val trailingText: String = "",
    val testTag: String,
    val switchTag: String = "",
    val onActivate: () -> Unit
)

@Composable
fun EmergencyAlertsSettingsScreen(
    settings: S40Settings,
    historyCount: Int,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onLockedMandatoryAttempt: () -> Unit,
    onToggleTestAlerts: () -> Unit,
    onToggleExtremeAlerts: () -> Unit,
    onToggleSevereAlerts: () -> Unit,
    onToggleAmberAlerts: () -> Unit,
    onToggleAlertSound: () -> Unit,
    onToggleAlertVibrate: () -> Unit,
    onTriggerTestAlert: () -> Unit,
    onPreviewNationalAlert: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val rows = listOf(
        EmergencyAlertRowSpec(
            id = "national_mandatory",
            title = "National alerts (Mandatory)",
            subtitle = "Always ON • Required (cannot disable)",
            checked = true,
            lockedOn = true,
            testTag = "emergency_mandatory_row",
            switchTag = "emergency_mandatory_switch",
            onActivate = onLockedMandatoryAttempt
        ),
        EmergencyAlertRowSpec(
            id = "test_alerts",
            title = "Test alerts",
            subtitle = if (settings.emergencyTestAlerts) "Carrier & Nokia OS test alerts ON" else "Test alerts ignored when OFF",
            checked = settings.emergencyTestAlerts,
            testTag = "emergency_test_switch_row",
            switchTag = "emergency_test_switch",
            onActivate = onToggleTestAlerts
        ),
        EmergencyAlertRowSpec(
            id = "extreme",
            title = "Extreme threats",
            subtitle = "Extreme threats to life and property",
            checked = settings.emergencyExtremeAlerts,
            testTag = "emergency_extreme_row",
            switchTag = "emergency_extreme_switch",
            onActivate = onToggleExtremeAlerts
        ),
        EmergencyAlertRowSpec(
            id = "severe",
            title = "Severe threats",
            subtitle = "Severe weather and civil emergencies",
            checked = settings.emergencySevereAlerts,
            testTag = "emergency_severe_row",
            switchTag = "emergency_severe_switch",
            onActivate = onToggleSevereAlerts
        ),
        EmergencyAlertRowSpec(
            id = "amber",
            title = "AMBER alerts",
            subtitle = "Child abduction emergency bulletins",
            checked = settings.emergencyAmberAlerts,
            testTag = "emergency_amber_row",
            switchTag = "emergency_amber_switch",
            onActivate = onToggleAmberAlerts
        ),
        EmergencyAlertRowSpec(
            id = "sound",
            title = "Alert sound",
            subtitle = "Play WEA attention tone on alert",
            checked = settings.emergencyAlertSound,
            testTag = "emergency_sound_row",
            onActivate = onToggleAlertSound
        ),
        EmergencyAlertRowSpec(
            id = "vibrate",
            title = "Alert vibration",
            subtitle = "Vibrate when alert arrives",
            checked = settings.emergencyAlertVibrate,
            testTag = "emergency_vibrate_row",
            onActivate = onToggleAlertVibrate
        ),
        EmergencyAlertRowSpec(
            id = "send_test",
            title = "Send test emergency alert",
            subtitle = if (settings.emergencyTestAlerts) "Simulate CH 4380 broadcast now" else "Turn ON Test alerts first",
            checked = null,
            trailingText = "Send",
            testTag = "emergency_send_test_row",
            onActivate = onTriggerTestAlert
        ),
        EmergencyAlertRowSpec(
            id = "preview_national",
            title = "Preview national alert",
            subtitle = "Mandatory CH 4370 broadcast demo",
            checked = null,
            trailingText = "Demo",
            testTag = "emergency_preview_national_row",
            onActivate = onPreviewNationalAlert
        ),
        EmergencyAlertRowSpec(
            id = "history",
            title = "Emergency alert history",
            subtitle = "Past wireless emergency broadcasts",
            checked = null,
            trailingText = "$historyCount",
            testTag = "emergency_history_row",
            onActivate = onOpenHistory
        )
    )
    val safeIdx = selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
            .testTag("emergency_alerts_list")
    ) {
        itemsIndexed(rows, key = { _, it -> it.id }) { idx, row ->
            val isSel = idx == safeIdx
            val rowBg = if (isSel) {
                Brush.verticalGradient(listOf(settings.theme.highlightTop, settings.theme.highlightBottom))
            } else {
                Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(rowBg)
                    .then(
                        if (row.lockedOn && !isSel) {
                            Modifier.background(settings.theme.dividerColor.copy(alpha = 0.25f))
                        } else {
                            Modifier
                        }
                    )
                    .clickable {
                        onSelect(idx)
                        row.onActivate()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag(row.testTag),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (row.lockedOn) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Mandatory alert locked on",
                        tint = if (isSel) Color.White.copy(alpha = 0.85f) else settings.theme.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .alpha(if (isSel) 0.9f else 0.65f)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (row.lockedOn && !isSel) 0.62f else 1f)
                ) {
                    Text(
                        text = row.title,
                        fontSize = 13.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSel) Color.White else settings.theme.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = row.subtitle,
                        fontSize = 10.5.sp,
                        color = if (isSel) Color.White.copy(alpha = 0.88f) else settings.theme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                if (row.checked != null) {
                    Switch(
                        checked = row.checked,
                        onCheckedChange = if (row.lockedOn) ({}) else { { onSelect(idx); row.onActivate() } },
                        enabled = !row.lockedOn,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = if (isSel) Color.White.copy(alpha = 0.35f) else settings.theme.accent,
                            disabledCheckedThumbColor = Color(0xFFE5E7EB),
                            disabledCheckedTrackColor = Color(0xFF9CA3AF).copy(alpha = 0.65f)
                        ),
                        modifier = if (row.switchTag.isNotEmpty()) Modifier.testTag(row.switchTag) else Modifier
                    )
                } else if (row.trailingText.isNotBlank()) {
                    Text(
                        text = row.trailingText,
                        fontFamily = S40Mono,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSel) Color.White else settings.theme.accent
                    )
                }
            }
        }
    }
}

@Composable
fun EmergencyAlertsHistoryScreen(
    history: List<com.example.nativeos.NokiaNativeBridge.EmergencyAlertRecord>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onInspect: (com.example.nativeos.NokiaNativeBridge.EmergencyAlertRecord) -> Unit
) {
    if (history.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = settings.theme.textSecondary.copy(alpha = 0.6f),
                modifier = Modifier.size(34.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "No emergency alerts received",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = settings.theme.textPrimary
            )
            Text(
                text = "Enable Test alerts in Emergency alerts settings to test.",
                fontSize = 11.sp,
                color = settings.theme.textSecondary
            )
        }
        return
    }
    val safeIdx = selectedIndex.coerceIn(0, history.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, history.size) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
            .testTag("emergency_history_list")
    ) {
        itemsIndexed(history, key = { _, rec -> rec.id }) { idx, rec ->
            S40ListRow(
                title = rec.title,
                subtitle = "${rec.categoryLabel} • CH ${rec.channelId}",
                trailing = if (rec.acknowledged) "Read" else "New",
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = { onSelect(idx); onInspect(rec) }
            )
        }
    }
}

@Composable
fun LanguagePickerScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onApply: (S40Language) -> Unit
) {
    val languages = S40Language.entries
    val safeIdx = selectedIndex.coerceIn(0, languages.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        Text(
            text = "22 Indian languages + International (${languages.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = settings.theme.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("language_picker_list")
        ) {
            itemsIndexed(languages, key = { _, it -> it.code }) { idx, lang ->
                val isSel = idx == safeIdx
                val isCurrent = lang == settings.language
                val rowBg = if (isSel) {
                    Brush.verticalGradient(listOf(settings.theme.highlightTop, settings.theme.highlightBottom))
                } else {
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(rowBg)
                        .clickable {
                            onSelect(idx)
                            onApply(lang)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("language_item_${lang.code}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lang.label,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSel || isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) Color.White else settings.theme.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(lang.englishName)
                                if (lang.isIndian) append(" • India")
                                if (lang.isRtl) append(" • RTL")
                            },
                            fontSize = 10.5.sp,
                            color = if (isSel) Color.White.copy(alpha = 0.85f) else settings.theme.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isCurrent) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected language",
                            tint = if (isSel) Color.White else settings.theme.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun S40RenderSettingsScreen(
    screen: S40Screen,
    settings: S40Settings,
    selectedIndex: Int,
    emergencyAlertHistory: List<NokiaNativeBridge.EmergencyAlertRecord>,
    vm: com.example.viewmodel.S40ViewModel
) {
    when (screen) {
        is S40Screen.LanguagePicker -> LanguagePickerScreen(
            settings = settings,
            selectedIndex = selectedIndex,
            onSelect = { vm.setSelectedIndex(it) },
            onApply = { lang ->
                vm.setSetting("language", lang.code)
                vm.showToast("${lang.englishName}: ${lang.label}", 1000L)
                vm.navigateBack()
            }
        )
        is S40Screen.EmergencyAlertsSettings -> EmergencyAlertsSettingsScreen(
            settings = settings,
            historyCount = emergencyAlertHistory.size,
            selectedIndex = selectedIndex,
            onSelect = { vm.setSelectedIndex(it) },
            onLockedMandatoryAttempt = { vm.showToast("National mandatory alerts cannot be turned off", 1200L) },
            onToggleTestAlerts = { vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.TEST_ALERT) },
            onToggleExtremeAlerts = { vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.EXTREME_THREAT) },
            onToggleSevereAlerts = { vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.SEVERE_THREAT) },
            onToggleAmberAlerts = { vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.AMBER_ALERT) },
            onToggleAlertSound = { vm.setSetting("emergency_alert_sound", (!settings.emergencyAlertSound).toString()) },
            onToggleAlertVibrate = { vm.setSetting("emergency_alert_vibrate", (!settings.emergencyAlertVibrate).toString()) },
            onTriggerTestAlert = { vm.triggerTestEmergencyAlert() },
            onPreviewNationalAlert = { vm.triggerNationalEmergencyAlertPreview() },
            onOpenHistory = { vm.navigateTo(S40Screen.EmergencyAlertsHistory) }
        )
        is S40Screen.EmergencyAlertsHistory -> EmergencyAlertsHistoryScreen(
            history = emergencyAlertHistory,
            settings = settings,
            selectedIndex = selectedIndex,
            onSelect = { vm.setSelectedIndex(it) },
            onInspect = { vm.inspectEmergencyAlert(it) }
        )
        else -> Unit
    }
}
