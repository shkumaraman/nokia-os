package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CallLogEntity
import com.example.data.ContactEntity
import com.example.engine.S40Settings
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.s40CaretOverlay
import com.example.ui.theme.S40Mono
import com.example.viewmodel.ContactEditDraft
import com.example.viewmodel.S40ViewModel
import java.util.Date
import java.util.Locale

@Composable
fun ContactsListScreen(
    contacts: List<ContactEntity>,
    searchQuery: String,
    settings: S40Settings,
    selectedIndex: Int
) {
    val filtered = if (searchQuery.isBlank()) contacts else contacts.filter {
        it.name.contains(searchQuery, ignoreCase = true) || it.phone.contains(searchQuery)
    }
    val safeIdx = if (filtered.isEmpty()) 0 else selectedIndex.coerceIn(0, filtered.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, filtered.size) {
        if (filtered.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }

    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        // Classic Nokia 112 keypad Find bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.accent.copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Find",
                tint = settings.theme.accent,
                modifier = Modifier.size(16.dp)
            )
            var searchTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                text = if (searchQuery.isEmpty()) "Search" else searchQuery,
                fontSize = 12.sp,
                fontWeight = if (searchQuery.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                color = if (searchQuery.isEmpty()) settings.theme.textSecondary else settings.theme.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { searchTextLayout = it },
                modifier = Modifier
                    .weight(1f)
                    .s40CaretOverlay(
                        textLayout = searchTextLayout,
                        visible = searchQuery.isNotEmpty(),
                        caretOffset = searchQuery.length,
                        color = settings.theme.accent
                    )
            )
            Text(
                text = "${filtered.size}",
                fontFamily = S40Mono,
                fontSize = 11.sp,
                color = settings.theme.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = settings.theme.dividerColor)

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = settings.theme.textSecondary.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = if (searchQuery.isBlank()) "No contacts" else "No matches",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.textPrimary
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                itemsIndexed(filtered) { idx, c ->
                    val isSel = idx == safeIdx
                    S40ListRow(
                        title = c.name,
                        subtitle = c.phone,
                        trailing = if (c.speedDialKey != null) "#${c.speedDialKey}" else c.storage,
                        selected = isSel,
                        theme = settings.theme,
                        fontScale = settings.fontScale,
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSel) Color.White.copy(alpha = 0.22f)
                                        else settings.theme.accent.copy(alpha = 0.14f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = c.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) Color.White else settings.theme.accent
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ContactDetailScreen(
    contact: ContactEntity?,
    settings: S40Settings
) {
    if (contact == null) {
        Box(
            Modifier.fillMaxSize().background(settings.theme.screenBg),
            contentAlignment = Alignment.Center
        ) {
            Text("Contact not found", fontSize = 12.sp, color = settings.theme.textSecondary)
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(settings.theme.accent.copy(alpha = 0.10f))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(settings.theme.accent),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = settings.theme.textPrimary,
                    maxLines = 2
                )
                Text(
                    text = "${contact.groupName} • ${contact.storage}",
                    fontSize = 11.sp,
                    color = settings.theme.accent
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .border(0.5.dp, settings.theme.dividerColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ContactDetailRow("Mobile", contact.phone, settings, mono = true)
            if (contact.phone2.isNotEmpty()) ContactDetailRow("Home", contact.phone2, settings, mono = true)
            if (contact.email.isNotEmpty()) ContactDetailRow("Email", contact.email, settings)
            if (contact.speedDialKey != null) ContactDetailRow("Speed dial", "Key ${contact.speedDialKey}", settings)
        }
    }
}

@Composable
private fun ContactDetailRow(
    label: String,
    value: String,
    settings: S40Settings,
    mono: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, fontSize = 11.sp, color = settings.theme.textSecondary)
        Text(
            text = value,
            fontSize = 13.sp,
            fontFamily = if (mono) S40Mono else null,
            fontWeight = FontWeight.Medium,
            color = settings.theme.textPrimary
        )
    }
}

@Composable
fun ContactEditScreen(
    draft: ContactEditDraft,
    inputModeBadge: String,
    settings: S40Settings
) {
    val fields = listOf(
        Triple("Name", draft.name, ""),
        Triple("Number", draft.phone, ""),
        Triple("Email", draft.email, ""),
        Triple("Caller group", "◄  ${draft.group}  ►", ""),
        Triple("Save to memory", "◄  ${draft.storage}  ►", "")
    )
    val listState = rememberLazyListState()
    LaunchedEffect(draft.focusedField) {
        listState.ensureVisibleItem(draft.focusedField.coerceIn(0, fields.size))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        itemsIndexed(fields) { idx, (label, value, hint) ->
            val focused = draft.focusedField == idx
            val showCursor = focused && idx <= 2
            val fieldBadge = when {
                !showCursor -> ""
                idx == 1 -> "123"
                else -> inputModeBadge
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (focused) settings.theme.accent.copy(alpha = 0.12f)
                        else Color.Transparent
                    )
                    .border(
                        width = if (focused) 1.5.dp else 0.7.dp,
                        color = if (focused) settings.theme.accent else settings.theme.dividerColor,
                        shape = RoundedCornerShape(9.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                        color = if (focused) settings.theme.accent else settings.theme.textSecondary
                    )
                    if (fieldBadge.isNotEmpty()) {
                        Text(
                            text = fieldBadge,
                            fontFamily = S40Mono,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = settings.theme.accent
                        )
                    }
                }
                var fieldTextLayout by remember(idx) { mutableStateOf<TextLayoutResult?>(null) }
                Text(
                    text = when {
                        value.isNotEmpty() -> value
                        showCursor -> ""
                        else -> hint
                    },
                    fontSize = 13.sp,
                    fontFamily = if (idx == 1) S40Mono else null,
                    fontWeight = if (value.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (value.isNotEmpty() || showCursor) settings.theme.textPrimary
                    else settings.theme.textSecondary.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { fieldTextLayout = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .s40CaretOverlay(
                            textLayout = fieldTextLayout,
                            visible = showCursor,
                            caretOffset = value.length,
                            color = settings.theme.accent
                        )
                )
            }
        }

        item {
            Spacer(Modifier.height(2.dp))
            val saveFocused = draft.focusedField == 5
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (saveFocused) settings.theme.accent else settings.theme.accent.copy(alpha = 0.18f))
                    .border(
                        width = if (saveFocused) 0.dp else 1.dp,
                        color = settings.theme.accent.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Save contact",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (saveFocused) Color.White else settings.theme.accent
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
fun CallRegisterHomeScreen(
    settings: S40Settings,
    callLogs: List<CallLogEntity>,
    selectedIndex: Int
) {
    val items = buildList {
        add(Pair("Missed calls", "${callLogs.count { it.type == "MISSED" }}") to S40Screen.CallLogList("MISSED"))
        add(Pair("Received calls", "${callLogs.count { it.type == "RECEIVED" }}") to S40Screen.CallLogList("RECEIVED"))
        add(Pair("Dialled numbers", "${callLogs.count { it.type == "DIALLED" }}") to S40Screen.CallLogList("DIALLED"))
        add(Pair("Call timers", S40ViewModel.formatDuration(settings.totalDialledSec)) to S40Screen.CallTimers)
        add(Pair("Packet data", "${settings.packetDataKb} KB") to S40Screen.DataCounters)
        add(Pair("Message log", "") to S40Screen.MessageLog)
        if (settings.modelProfile.hasGpsPositioningLog) {
            add(Pair("Positioning log", "") to S40Screen.PositioningLog)
        }
    }
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)
    ) {
        itemsIndexed(items) { idx, (meta, _) ->
            S40ListRow(
                title = meta.first,
                trailing = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale
            )
        }
    }
}

@Composable
fun CallLogListScreen(
    filter: String,
    callLogs: List<CallLogEntity>,
    settings: S40Settings,
    selectedIndex: Int
) {
    val normalized = filter.uppercase()
    val list = callLogs.filter { it.type == normalized || (normalized == "ALL") }
    val safeIdx = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, list.size) {
        if (list.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    if (list.isEmpty()) {
        Box(
            Modifier.fillMaxSize().background(settings.theme.screenBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (normalized == "ALL") "No recent calls" else "No ${filter.lowercase()} calls",
                fontSize = 12.sp,
                color = settings.theme.textSecondary
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)
        ) {
            itemsIndexed(list) { idx, log ->
                S40ListRow(
                    title = log.name,
                    subtitle = "${log.number} • ${settings.formatDateTime(log.timestamp, includeYear = false)}",
                    trailing = if (log.durationSeconds > 0) S40ViewModel.formatDuration(log.durationSeconds) else "",
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    leading = {
                        Icon(
                            imageVector = when (log.type) {
                                "MISSED" -> Icons.AutoMirrored.Filled.CallMissed
                                "RECEIVED" -> Icons.AutoMirrored.Filled.CallReceived
                                else -> Icons.AutoMirrored.Filled.CallMade
                            },
                            contentDescription = null,
                            tint = if (idx == safeIdx) Color.White else if (log.type == "MISSED") Color(0xFFEF5350) else settings.theme.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }
        }
    }
}
