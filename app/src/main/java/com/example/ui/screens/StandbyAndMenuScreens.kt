package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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

fun buildMainMenuItems(str: S40Strings): List<MainMenuItem> = listOf(
    MainMenuItem("messaging", str.messaging, Icons.Filled.Email, Color(0xFFF59E0B), S40Screen.MessagingHome),
    MainMenuItem("contacts", str.contacts, Icons.Filled.Contacts, Color(0xFF3B82F6), S40Screen.ContactsList),
    MainMenuItem("log", str.callRegister, Icons.Filled.Call, Color(0xFF22C55E), S40Screen.CallRegisterHome),
    MainMenuItem("gallery", str.gallery, Icons.Filled.PhotoLibrary, Color(0xFFEC4899), S40Screen.GalleryHome),
    MainMenuItem("files", str.files, Icons.Filled.Folder, Color(0xFF14B8A6), S40Screen.FileManagerHome),
    MainMenuItem("media", str.media, Icons.Filled.LibraryMusic, Color(0xFFEF4444), S40Screen.MediaHome),
    MainMenuItem("organiser", str.organiser, Icons.Filled.CalendarMonth, Color(0xFF8B5CF6), S40Screen.OrganiserHome),
    MainMenuItem("apps", str.applications, Icons.Filled.Apps, Color(0xFF0EA5E9), S40Screen.ApplicationsHome),
    MainMenuItem("alarms", "Alarm clock", Icons.Filled.Alarm, Color(0xFF6366F1), S40Screen.AlarmClock),
    MainMenuItem("camera", str.camera, Icons.Filled.CameraAlt, Color(0xFF64748B), S40Screen.CameraApp),
    MainMenuItem("web", str.web, Icons.Filled.Language, Color(0xFF06B6D4), S40Screen.WebHome),
    MainMenuItem("settings", str.settings, Icons.Filled.Settings, Color(0xFF78909C), S40Screen.SettingsHome)
)

@Composable
fun StandbyScreen(
    settings: S40Settings,
    nowMillis: Long,
    events: List<CalendarEventEntity>,
    isMusicPlaying: Boolean,
    isFmPlaying: Boolean,
    fmFreq: Float,
    unreadCount: Int,
    focusedShortcutIdx: Int = -1,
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
    val clockColor = when (settings.standbyFontColor) {
        "black" -> Color(0xFF101820)
        "cyan" -> Color(0xFF80F5FF)
        else -> Color.White
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = settings.wallpaper.drawableRes),
            contentDescription = "Wallpaper ${settings.wallpaper.displayName}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.28f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.50f)
                        )
                    )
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
                        settings.flightMode -> "Flight mode"
                        settings.dualSimMode == "Dual SIM" -> "${settings.sim1Name} • ${settings.sim2Name}"
                        settings.dualSimMode == "SIM 2 only" -> settings.sim2Name
                        else -> settings.operatorName
                    }
                    Text(
                        text = operatorHeader,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = clockColor,
                        letterSpacing = 0.5.sp
                    )
                    if (settings.activeProfile != com.example.model.S40ProfileId.GENERAL) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.34f))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = settings.activeProfile.displayName,
                                fontSize = 10.sp,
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
                        Triple(Icons.Filled.Radio, "FM Radio", Color(0xFFA5D6A7)),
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
                            StandbyQuickIcon(
                                icon = icon,
                                desc = desc,
                                tint = tint,
                                focused = idx == focusedShortcutIdx,
                                focusColor = settings.theme.accent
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
                                isMusicPlaying -> Text("♪ Playing: Nokia Track", fontSize = 12.sp, color = Color(0xFF80F5FF), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                isFmPlaying -> Text("FM Radio: $fmFreq MHz", fontSize = 12.sp, color = Color(0xFFA5D6A7), maxLines = 1)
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
                            fontSize = 9.5.sp,
                            fontFamily = S40Mono,
                            color = Color.White.copy(alpha = 0.72f)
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
    focusColor: Color = Color.White
) {
    Box(
        modifier = Modifier
            .size(if (focused) 38.dp else 34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (focused) focusColor.copy(alpha = 0.85f) else tint.copy(alpha = 0.16f))
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(9.dp)
            ),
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
    onSelectIndex: (Int) -> Unit,
    onOpenItem: (S40Screen) -> Unit
) {
    val items = buildMainMenuItems(strings)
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
                val labelSize = ((tileHeight.value * 0.142f).coerceIn(10f, 12.5f) * settings.fontScale).sp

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
        "radio" to "FM Radio",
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
        itemsIndexed(items) { idx, (_, label) ->
            S40ListRow(
                title = label,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale
            )
        }
    }
}

@Composable
fun DialerScreen(
    dialBuffer: String,
    settings: S40Settings,
    onCall: () -> Unit,
    onClear: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = dialBuffer,
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            fontSize = if (dialBuffer.length > 12) 28.sp else 38.sp,
            lineHeight = 44.sp,
            color = settings.theme.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
