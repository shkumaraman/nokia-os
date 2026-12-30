package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.example.engine.FileStorageEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CalendarEventEntity
import com.example.engine.S40Settings
import com.example.model.S40Screen
import com.example.model.S40Strings
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleGridItem
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MainMenuItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val screen: S40Screen
)

fun buildMainMenuItems(
    str: S40Strings,
    showSimServices: Boolean = false
): List<MainMenuItem> = buildList {
    add(MainMenuItem("messaging", str.messaging, Icons.Filled.Email, Color(0xFFF59E0B), S40Screen.MessagingHome))
    add(MainMenuItem("email", "Mail", Icons.Filled.AlternateEmail, Color(0xFF0284C7), S40Screen.MailHome))
    add(MainMenuItem("contacts", str.contacts, Icons.Filled.Contacts, Color(0xFF3B82F6), S40Screen.ContactsList))
    add(MainMenuItem("log", str.callRegister, Icons.Filled.Call, Color(0xFF22C55E), S40Screen.CallRegisterHome))
    add(MainMenuItem("gallery", str.gallery, Icons.Filled.PhotoLibrary, Color(0xFFEC4899), S40Screen.GalleryHome))
    add(MainMenuItem("files", str.files, Icons.Filled.Folder, Color(0xFF14B8A6), S40Screen.FileManagerHome))
    add(MainMenuItem("media", str.media, Icons.Filled.LibraryMusic, Color(0xFFEF4444), S40Screen.MediaHome))
    add(MainMenuItem("organiser", str.organiser, Icons.AutoMirrored.Filled.EventNote, Color(0xFF8B5CF6), S40Screen.OrganiserHome))
    add(MainMenuItem("calendar", "Calendar", Icons.Filled.CalendarMonth, Color(0xFF0EA5E9), S40Screen.CalendarMonth))
    add(MainMenuItem("calculator", "Calculator", Icons.Filled.Calculate, Color(0xFFF97316), S40Screen.Calculator))
    add(MainMenuItem("apps", str.applications, Icons.Filled.Apps, Color(0xFF2563EB), S40Screen.ApplicationsHome))
    add(MainMenuItem("alarms", "Alarm clock", Icons.Filled.Alarm, Color(0xFF6366F1), S40Screen.AlarmClock))
    add(MainMenuItem("camera", str.camera, Icons.Filled.CameraAlt, Color(0xFF64748B), S40Screen.CameraApp))
    add(MainMenuItem("web", str.web, Icons.Filled.Language, Color(0xFF06B6D4), S40Screen.WebHome))
    add(MainMenuItem("settings", str.settings, Icons.Filled.Settings, Color(0xFF78909C), S40Screen.SettingsHome))
    if (showSimServices) {
        add(MainMenuItem("sim_services", "SIM services", Icons.Filled.SimCard, Color(0xFF10B981), S40Screen.SimServices))
    }
}

@Composable
fun StandbyScreen(
    settings: S40Settings,
    nowMillis: Long,
    events: List<CalendarEventEntity>,
    isMusicPlaying: Boolean,
    playingTrackName: String = "",
    isFmPlaying: Boolean,
    fmStationName: String = "",
    unreadCount: Int,
    focusedShortcutIdx: Int = -1,
    simInfo: com.example.engine.DeviceSimInfo = com.example.engine.DeviceSimInfo(com.example.engine.DeviceSimStatus.READY),
    onOpenShortcut: (String) -> Unit,
    onOpenMainMenu: () -> Unit,
    onOpenInbox: () -> Unit
) {
    val timePattern = if (settings.time24h) "HH:mm" else "h:mm"
    val tz = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
    val amPm = if (settings.time24h) "" else SimpleDateFormat("a", Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    val timeStr = SimpleDateFormat(timePattern, Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    val dateStr = try {
        SimpleDateFormat(settings.dateFormat, Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    } catch (_: Exception) {
        SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
    }
    val isLightScrim = com.example.nativeos.NokiaNativeBridge.themeIsStandbyScrimLight(settings.standbyFontColor)
    val clockColor = when (settings.standbyFontColor.trim().lowercase(Locale.US)) {
        "black" -> Color(0xFF101820)
        "cyan" -> Color(0xFF80F5FF)
        else -> Color.White
    }

    val customWallpaperBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = settings.customWallpaperPath
    ) {
        val path = settings.customWallpaperPath
        value = if (path.isNotBlank() && FileStorageEngine.isRealFilePath(path)) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.decodeSampledBitmap(path, 720, 960)?.asImageBitmap()
            }
        } else {
            null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val customBmp = customWallpaperBitmap
        if (customBmp != null) {
            Image(
                bitmap = customBmp,
                contentDescription = "Wallpaper ${settings.wallpaperDisplayLabel}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = settings.wallpaper.drawableRes),
                contentDescription = "Wallpaper ${settings.wallpaper.displayName}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isLightScrim) {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.56f),
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.48f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.28f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.50f)
                            )
                        )
                    }
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Operator + Large Clock Cluster
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val operatorHeader = when {
                        settings.flightMode || simInfo.isAirplaneMode -> "Flight mode"
                        settings.simPukBlocked || simInfo.status == com.example.engine.DeviceSimStatus.PUK_LOCKED -> "SIM PUK locked"
                        simInfo.status == com.example.engine.DeviceSimStatus.NO_SIM ||
                            simInfo.status == com.example.engine.DeviceSimStatus.NO_CELLULAR -> "Insert SIM"
                        simInfo.status == com.example.engine.DeviceSimStatus.PIN_LOCKED -> "SIM locked"
                        settings.dualSimMode == "SIM 1 only" ->
                            if (simInfo.sim1Ready) simInfo.sim1Label.ifBlank { settings.sim1Name } else "No SIM 1"
                        settings.dualSimMode == "SIM 2 only" ->
                            if (simInfo.sim2Ready) simInfo.sim2Label.ifBlank { settings.sim2Name } else "No SIM 2"
                        simInfo.sim1Ready && simInfo.sim2Ready -> {
                            val s1 = simInfo.sim1Label.ifBlank { settings.sim1Name }
                            val s2 = simInfo.sim2Label.ifBlank { settings.sim2Name }
                            "$s1 / $s2"
                        }
                        simInfo.operatorLabel.isNotBlank() -> simInfo.operatorLabel
                        else -> "No service"
                    }
                    val warningColor = if (isLightScrim) Color(0xFF92400E) else Color(0xFFFFD54F)
                    Text(
                        text = operatorHeader,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (!settings.flightMode && !simInfo.isAirplaneMode && (!simInfo.hasReadySim || settings.simPukBlocked)) warningColor else clockColor,
                        letterSpacing = 0.5.sp
                    )
                    if (settings.activeProfile != com.example.model.S40ProfileId.GENERAL) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (isLightScrim) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.34f))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = settings.activeProfile.displayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = clockColor.copy(alpha = 0.92f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = timeStr,
                        fontFamily = S40Mono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 44.sp,
                        color = clockColor
                    )
                    if (amPm.isNotEmpty()) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = amPm,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = clockColor.copy(alpha = 0.92f),
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                }
                Text(
                    text = dateStr,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = clockColor.copy(alpha = 0.92f)
                )
            }

            // Modern Active Standby Dock
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (unreadCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.50f))
                            .border(1.dp, Color(0xFFFFD54F).copy(alpha = 0.80f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenInbox)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Email, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$unreadCount unread message${if (unreadCount > 1) "s" else ""}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }

                if (settings.activeStandby) {
                    val dockItems = listOf(
                        Triple(Icons.Filled.Email, "Create message", Color(0xFFFFCA28)),
                        Triple(Icons.Filled.CameraAlt, "Camera", Color(0xFF90CAF9)),
                        Triple(Icons.Filled.LibraryMusic, "Music player", Color(0xFFEF9A9A)),
                        Triple(Icons.Filled.Radio, "Live Radio", Color(0xFFA5D6A7)),
                        Triple(Icons.Filled.Language, "Internet", Color(0xFF80DEEA))
                    )
                    if (focusedShortcutIdx in dockItems.indices) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color.Black.copy(alpha = 0.70f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                .align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = dockItems[focusedShortcutIdx].second,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                    val dockShortcutIds = listOf("create_sms", "camera", "music", "radio", "browser")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.44f))
                            .border(
                                width = if (focusedShortcutIdx in dockItems.indices) 1.2.dp else 0.8.dp,
                                color = if (focusedShortcutIdx in dockItems.indices) settings.theme.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.24f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        dockItems.forEachIndexed { idx, (icon, desc, tint) ->
                            val shortcutId = dockShortcutIds[idx]
                            StandbyQuickIcon(
                                icon = icon,
                                desc = desc,
                                tint = tint,
                                focused = idx == focusedShortcutIdx,
                                focusColor = settings.theme.accent,
                                onClick = { onOpenShortcut(shortcutId) }
                            )
                        }
                    }

                    val nextEvent = events.firstOrNull { !it.isDone }
                    if (isMusicPlaying || isFmPlaying || nextEvent != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.42f))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            when {
                                isMusicPlaying -> Text(
                                    text = "♪ ${playingTrackName.ifBlank { "Music" }}",
                                    fontSize = 12.sp,
                                    color = Color(0xFF80F5FF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                isFmPlaying -> Text(
                                    text = "LIVE • ${fmStationName.ifBlank { "Radio" }}",
                                    fontSize = 12.sp,
                                    color = Color(0xFFA5D6A7),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                nextEvent != null -> Text("• ${nextEvent.timeHm}  ${nextEvent.title}", fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                if (settings.showNavKeyIcons) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "▲${settings.upShortcut.take(3).uppercase()}  ◄${settings.leftShortcut.take(3).uppercase()}  ● MENU  ►${settings.rightShortcut.take(3).uppercase()}  ▼${settings.downShortcut.take(3).uppercase()}",
                            fontSize = 10.5.sp,
                            fontFamily = S40Mono,
                            color = clockColor.copy(alpha = if (isLightScrim) 0.85f else 0.72f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandbyQuickIcon(
    icon: ImageVector,
    desc: String,
    tint: Color,
    focused: Boolean = false,
    focusColor: Color = Color.White,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(if (focused) 38.dp else 34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (focused) focusColor.copy(alpha = 0.85f) else tint.copy(alpha = 0.16f))
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .testTag("standby_quick_${desc.lowercase(Locale.US).replace(" ", "_")}"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = if (focused) Color.White else tint,
            modifier = Modifier.size(if (focused) 21.dp else 19.dp)
        )
    }
}

@Composable
fun MainMenuScreen(
    settings: S40Settings,
    strings: S40Strings,
    selectedIndex: Int,
    showSimServices: Boolean = false,
    onSelectIndex: (Int) -> Unit,
    onOpenItem: (S40Screen) -> Unit
) {
    val items = buildMainMenuItems(strings, showSimServices)
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val theme = settings.theme
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    LaunchedEffect(safeIdx, settings.menuLayout) {
        if (settings.menuLayout == "list") {
            listState.ensureVisibleItem(safeIdx)
        } else {
            gridState.ensureVisibleGridItem(safeIdx, columns = 3)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.screenBg)
    ) {
        // Selected item title header (clean modern flat header)
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(theme.screenBg)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = items[safeIdx].label,
                    fontSize = (16f * settings.fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.textPrimary,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(theme.dividerColor)
            )
        }

        if (settings.menuLayout == "list") {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(vertical = 4.dp)
            ) {
                itemsIndexed(items) { idx, item ->
                    val isSel = idx == safeIdx
                    S40ListRow(
                        title = item.label,
                        selected = isSel,
                        theme = theme,
                        fontScale = settings.fontScale,
                        onClick = {
                            onSelectIndex(idx)
                            onOpenItem(item.screen)
                        },
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (isSel) Color.White.copy(alpha = 0.22f) else item.tint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(item.icon, contentDescription = null, tint = if (isSel) Color.White else item.tint, modifier = Modifier.size(20.dp))
                            }
                        }
                    )
                }
            }
        } else {
            // 3x3 Grid Menu: strictly 9 larger tiles fit at once; remaining items scroll vertically
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val edgePad = 6.dp
                val gap = 6.dp
                val tileHeight = ((maxHeight - edgePad * 2 - gap * 2) / 3f + 0.5.dp).coerceAtLeast(62.dp)
                val iconBoxSize = (tileHeight * 0.48f).coerceIn(32.dp, 48.dp)
                val iconSize = (iconBoxSize * 0.62f).coerceIn(20.dp, 30.dp)
                val labelSize = ((tileHeight.value * 0.145f).coerceIn(11f, 13f) * settings.fontScale).sp

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    contentPadding = PaddingValues(edgePad),
                    verticalArrangement = Arrangement.spacedBy(gap),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItemsIndexed(items, key = { _, item -> item.id }) { idx, item ->
                        val isSelected = idx == safeIdx
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(tileHeight)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) Brush.verticalGradient(listOf(theme.highlightTop, theme.highlightBottom))
                                    else Brush.verticalGradient(listOf(theme.dividerColor.copy(alpha = 0.25f), theme.dividerColor.copy(alpha = 0.10f)))
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.7.dp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.55f) else theme.dividerColor.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onSelectIndex(idx)
                                    onOpenItem(item.screen)
                                }
                                .testTag("menu_tile_${item.id}")
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(iconBoxSize)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) Color.White.copy(alpha = 0.20f)
                                        else item.tint.copy(alpha = 0.16f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = if (isSelected) Color.White else item.tint,
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                fontSize = labelSize,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isSelected) Color.White else theme.textPrimary,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GoToShortcutsScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpenShortcut: (String) -> Unit
) {
    val items = listOf(
        "create_sms" to "Create message",
        "contacts" to "Contacts",
        "alarms" to "Alarm clock",
        "calculator" to "Calculator",
        "camera" to "Camera",
        "music" to "Music player",
        "radio" to "Live Radio",
        "notes" to "Notes",
        "bluetooth" to "Bluetooth",
        "profiles" to "Profiles",
        "browser" to "Internet",
        "flashlight" to "Flashlight"
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        itemsIndexed(items) { idx, (id, label) ->
            S40ListRow(
                title = label,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = {
                    onSelect(idx)
                    onOpenShortcut(id)
                }
            )
        }
    }
}

@Composable
fun DialerScreen(
    dialBuffer: String,
    settings: S40Settings,
    matchedContactName: String? = null,
    onCall: () -> Unit,
    onClear: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 12.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        val singleLine12Sp = (maxWidth.value / 7.9f).coerceIn(15.5f, 27f)
        val computedSize = when {
            dialBuffer.length <= 12 -> singleLine12Sp
            dialBuffer.length <= 16 -> (singleLine12Sp * 0.85f).coerceAtLeast(15f)
            else -> (singleLine12Sp * 0.74f).coerceAtLeast(14f)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = dialBuffer,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                fontSize = computedSize.sp,
                lineHeight = (computedSize * 1.24f).sp,
                color = settings.theme.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = if (dialBuffer.length <= 12) 1 else 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dialer_number_text")
            )
            if (!matchedContactName.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(settings.theme.accent.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = matchedContactName,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (dialBuffer.isEmpty() || dialBuffer == "*") {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Tap * twice quickly or hold */0 for +",
                    fontSize = 10.5.sp,
                    color = settings.theme.textSecondary.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
