package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.viewmodel.BtDevice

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
        ("Dual SIM" to settings.dualSimMode) to { onNavigate(S40Screen.DualSimSettings) },
        ("Connectivity" to if (settings.wifiHotspotOn) "Hotspot On" else if (settings.bluetoothOn) "BT On" else "") to { onNavigate(S40Screen.ConnectivitySettings) },
        ("Call settings" to "") to { onNavigate(S40Screen.CallSettings) },
        ("Phone settings" to settings.language.label) to { onNavigate(S40Screen.PhoneSettings) },
        ("Enhancements" to "") to { onNavigate(S40Screen.EnhancementsSettings) },
        ("Configuration" to settings.configApn) to { onNavigate(S40Screen.ConfigSettings) },
        ("Security" to if (settings.pinRequest) "PIN On" else "") to { onNavigate(S40Screen.SecuritySettings) },
        ("Accessibility" to if (settings.a11yHighContrastFocus) "High Contrast" else "Standard") to { onNavigate(S40Screen.AccessibilitySettings) },
        ("App permissions" to "") to { onNavigate(S40Screen.PermissionManagerScreen) },
        ("Start-up" to settings.bootStyle.label) to { onNavigate(S40Screen.BootSettings) },
        ("Operator menu" to settings.operatorName) to { onNavigate(S40Screen.SimServices) },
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
    devices: List<BtDevice>,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onToggleBt: () -> Unit,
    onToggleVisibility: () -> Unit,
    onEditName: () -> Unit = {},
    onTogglePair: (String) -> Unit
) {
    val total = if (settings.bluetoothOn) 3 + devices.size else 3
    val safeIdx = selectedIndex.coerceIn(0, (total - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, total) {
        listState.ensureVisibleItem(if (safeIdx >= 3) safeIdx + 1 else safeIdx)
    }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(vertical = 4.dp)) {
            item {
                S40ListRow(
                    title = "Bluetooth",
                    trailing = if (settings.bluetoothOn) "On" else "Off",
                    selected = safeIdx == 0,
                    theme = settings.theme,
                    onClick = { onSelect(0); onToggleBt() }
                )
            }
            item {
                S40ListRow(
                    title = "My visibility",
                    trailing = if (settings.bluetoothVisible) "Shown" else "Hidden",
                    selected = safeIdx == 1,
                    theme = settings.theme,
                    onClick = { onSelect(1); onToggleVisibility() }
                )
            }
            item {
                S40ListRow(
                    title = "My phone's name",
                    subtitle = settings.bluetoothName,
                    selected = safeIdx == 2,
                    theme = settings.theme,
                    onClick = { onSelect(2); onEditName() }
                )
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(settings.theme.dividerColor.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (settings.bluetoothOn) "Paired & nearby devices" else "Bluetooth is off",
                        fontSize = 10.sp,
                        color = settings.theme.textSecondary
                    )
                }
            }
            if (settings.bluetoothOn) {
                itemsIndexed(devices) { idx, dev ->
                    S40ListRow(
                        title = dev.name,
                        subtitle = dev.type,
                        trailing = if (dev.paired) "Paired" else "Pair",
                        selected = safeIdx == 3 + idx,
                        theme = settings.theme,
                        onClick = { onTogglePair(dev.name) }
                    )
                }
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
        Triple("Password", if (settings.wifiHotspotSecurity == "Open") "None" else settings.wifiHotspotPassword, onEditPassword),
        Triple("Security", settings.wifiHotspotSecurity, onCycleSecurity),
        Triple("Connected", if (settings.wifiHotspotOn) "${settings.wifiHotspotClients} device" else "0 devices") {}
    )
    val safeIdx = selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (settings.wifiHotspotOn) Color(0xFF1B5E20).copy(alpha = 0.16f)
                    else settings.theme.dividerColor.copy(alpha = 0.6f)
                )
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = if (settings.wifiHotspotOn) "● Active (virtual)" else "○ Off",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (settings.wifiHotspotOn) Color(0xFF2E7D32) else settings.theme.textSecondary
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
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(vertical = 4.dp)) {
        itemsIndexed(themes) { idx, t ->
            S40ListRow(
                title = t.displayName,
                trailing = if (t == settings.theme) "Active" else "",
                selected = idx == safeIdx,
                theme = settings.theme,
                leading = {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(t.headerBgTop)
                            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    )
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
    onApply: (S40Wallpaper) -> Unit
) {
    val walls = S40Wallpaper.entries
    val safeIdx = selectedIndex.coerceIn(0, walls.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(vertical = 4.dp)) {
        itemsIndexed(walls) { idx, w ->
            S40ListRow(
                title = w.displayName,
                trailing = if (w == settings.wallpaper) "Active" else "",
                selected = idx == safeIdx,
                theme = settings.theme,
                onClick = { onSelect(idx); onApply(w) }
            )
        }
    }
}

@Composable
fun InfoDocumentScreen(
    lines: List<Pair<String, String>>,
    settings: S40Settings
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        lines.forEach { (label, value) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(settings.theme.dividerColor.copy(alpha = 0.25f))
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
    onShutdown: () -> Unit
) {
    val rows = listOf(
        Triple("Startup style", settings.bootStyle.label, onCycleStyle),
        Triple("Fast boot", if (settings.fastBootEnabled) "On" else "Off", onToggleFastBoot),
        Triple("Crash recovery", if (settings.crashRecoveryEnabled) "On" else "Off", onToggleCrashRecovery),
        Triple("Startup sound", if (settings.bootSoundEnabled) "On" else "Off", onToggleSound),
        Triple("Allow skip", if (settings.bootSkipAllowed) "Yes" else "No", onToggleSkip),
        Triple("Recovery mode", "Reboot now", onEnterRecovery),
        Triple("Preview boot", "Play now", onReplayBoot),
        Triple("Power off phone", "Shutdown", onShutdown)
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
