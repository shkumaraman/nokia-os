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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MessageEntity
import com.example.engine.S40Settings
import com.example.engine.TextInputMode
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagingHomeScreen(
    settings: S40Settings,
    messages: List<MessageEntity>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onNavigate: (S40Screen) -> Unit
) {
    val inboxUnread = messages.count { it.folder == "INBOX" && !it.isRead }
    val items = listOf(
        Triple("Create message", "", Icons.Filled.Edit) to S40Screen.MessageCompose("SMS"),
        Triple("Inbox", if (inboxUnread > 0) "$inboxUnread unread" else "${messages.count { it.folder == "INBOX" }}", Icons.Filled.Inbox) to S40Screen.MessageFolder("INBOX"),
        Triple("Sent items", "${messages.count { it.folder == "SENT" }}", Icons.Filled.Send) to S40Screen.MessageFolder("SENT"),
        Triple("Drafts", "${messages.count { it.folder == "DRAFTS" }}", Icons.Filled.Drafts) to S40Screen.MessageFolder("DRAFTS"),
        Triple("Outbox", "${messages.count { it.folder == "OUTBOX" }}", Icons.Filled.Outbox) to S40Screen.MessageFolder("OUTBOX"),
        Triple("Saved items", "${messages.count { it.folder == "SAVED" }}", Icons.Filled.Email) to S40Screen.MessageFolder("SAVED"),
        Triple("Create MMS", "", Icons.Filled.Edit) to S40Screen.MessageCompose("MMS"),
        Triple("Audio message", "", Icons.Filled.AudioFile) to S40Screen.MessageFolder("AUDIO"),
        Triple("E-mail", "${messages.count { it.folder == "EMAIL" }}", Icons.Filled.Email) to S40Screen.MessageFolder("EMAIL"),
        Triple("Flash message", "", Icons.Filled.Email) to S40Screen.MessageCompose("FLASH"),
        Triple("Chat / IM", "", Icons.Filled.Forum) to S40Screen.InstantMessaging,
        Triple("Voice messages", "", Icons.Filled.Voicemail) to S40Screen.VoiceMailbox,
        Triple("SIM messages", "${messages.count { it.folder == "SIM" }}", Icons.Filled.SimCard) to S40Screen.MessageFolder("SIM"),
        Triple("Templates", "", Icons.Filled.Email) to S40Screen.MessageTemplates,
        Triple("Service commands", "", Icons.Filled.Settings) to S40Screen.ServiceCommands,
        Triple("Message settings", "", Icons.Filled.Settings) to S40Screen.MessageSettings
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        itemsIndexed(items) { idx, (meta, screen) ->
            S40ListRow(
                title = meta.first,
                subtitle = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(meta.third, contentDescription = null, tint = if (idx == safeIdx) Color.White else settings.theme.accent, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    onSelect(idx)
                    onNavigate(screen)
                }
            )
        }
    }
}

@Composable
fun MessageFolderScreen(
    folder: String,
    messages: List<MessageEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpen: (MessageEntity) -> Unit
) {
    val list = messages.filter { it.folder == folder }
    val safeIdx = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, list.size) { if (list.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    val df = SimpleDateFormat("dd/MM HH:mm", Locale.US)

    if (list.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().background(settings.theme.screenBg),
            contentAlignment = Alignment.Center
        ) {
            Text("No messages in $folder", fontSize = 13.sp, color = settings.theme.textSecondary)
        }
    } else {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
            itemsIndexed(list) { idx, msg ->
                S40ListRow(
                    title = (if (!msg.isRead) "● " else "") + msg.senderOrRecipient,
                    subtitle = msg.body,
                    trailing = df.format(Date(msg.timestamp)),
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = {
                        onSelect(idx)
                        onOpen(msg)
                    }
                )
            }
        }
    }
}

@Composable
fun MessageReadScreen(
    message: MessageEntity?,
    settings: S40Settings,
    onReply: (MessageEntity) -> Unit,
    onDelete: (MessageEntity) -> Unit
) {
    if (message == null) {
        Box(Modifier.fillMaxSize().background(settings.theme.screenBg), contentAlignment = Alignment.Center) {
            Text("Message not found", fontSize = 13.sp, color = settings.theme.textSecondary)
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text(
            text = "${message.type} • ${message.folder}",
            fontSize = 11.sp,
            fontFamily = S40Mono,
            color = settings.theme.accent
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = message.senderOrRecipient,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        if (message.subject.isNotEmpty()) {
            Text("Subj: ${message.subject}", fontSize = 12.sp, color = settings.theme.textSecondary)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(settings.theme.dividerColor)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message.body,
            fontSize = (13.5f * settings.fontScale).sp,
            lineHeight = (19f * settings.fontScale).sp,
            color = settings.theme.textPrimary
        )
    }
}

@Composable
fun MessageComposeScreen(
    type: String,
    recipient: String,
    body: String,
    inputMode: TextInputMode,
    t9Digits: String,
    t9Candidates: List<String>,
    t9Idx: Int,
    settings: S40Settings,
    recipientFocused: Boolean = false,
    onRecipientChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onPickT9: (String) -> Unit,
    onSend: () -> Unit,
    onSaveDraft: () -> Unit
) {
    val parts = (body.length / 160) + 1
    val remain = 160 - (body.length % 160)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        // Classic Nokia S40 input mode & SMS char counter bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (recipientFocused) "123 • To" else "${inputMode.badge} • $type",
                fontSize = 11.5.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                color = settings.theme.accent
            )
            Text(
                text = "$remain / $parts",
                fontSize = 11.5.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.SemiBold,
                color = settings.theme.textSecondary
            )
        }
        Spacer(Modifier.height(6.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (recipientFocused) settings.theme.accent.copy(alpha = 0.08f) else Color.Transparent)
                .border(
                    width = if (recipientFocused) 1.8.dp else 1.dp,
                    color = if (recipientFocused) settings.theme.accent else settings.theme.dividerColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(
                text = "To",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (recipientFocused) settings.theme.accent else settings.theme.textSecondary
            )
            Text(
                text = if (recipient.isEmpty()) (if (recipientFocused) "|" else "") else recipient + if (recipientFocused) "|" else "",
                fontSize = (13.5f * settings.fontScale).sp,
                fontFamily = S40Mono,
                color = settings.theme.textPrimary,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(if (!recipientFocused) settings.theme.accent.copy(alpha = 0.05f) else Color.Transparent)
                .border(
                    width = if (!recipientFocused) 1.8.dp else 1.dp,
                    color = if (!recipientFocused) settings.theme.accent else settings.theme.dividerColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Message",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (!recipientFocused) settings.theme.accent else settings.theme.textSecondary
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = body + if (!recipientFocused) "|" else "",
                fontSize = (14f * settings.fontScale).sp,
                lineHeight = (19f * settings.fontScale).sp,
                color = settings.theme.textPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            )
        }
        // T9 predictive bar (shown only while actively typing T9 digits)
        if (!recipientFocused && t9Digits.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                t9Candidates.take(4).forEachIndexed { idx, cand ->
                    Text(
                        text = cand,
                        fontSize = 12.sp,
                        fontWeight = if (idx == t9Idx) FontWeight.Bold else FontWeight.Normal,
                        color = if (idx == t9Idx) settings.theme.accent else settings.theme.textPrimary
                    )
                }
            }
        }
    }
}

/**
 * Authentic Nokia S40 "Send to" recipient chooser opened when pressing Send without a number:
 * Row 0: Enter number (keypad number entry)
 * Row 1+: Saved contacts from SQLite
 */
@Composable
fun MessageSendToScreen(
    contacts: List<com.example.data.ContactEntity>,
    settings: S40Settings,
    selectedIndex: Int
) {
    val totalCount = 1 + contacts.size
    val safeIdx = selectedIndex.coerceIn(0, (totalCount - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, totalCount) {
        listState.ensureVisibleItem(safeIdx)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        item {
            S40ListRow(
                title = "Enter number",
                selected = safeIdx == 0,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = if (safeIdx == 0) Color.White else settings.theme.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
        itemsIndexed(contacts) { idx, c ->
            S40ListRow(
                title = c.name,
                subtitle = c.phone,
                selected = safeIdx == idx + 1,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = Icons.Filled.Send,
                        contentDescription = null,
                        tint = if (safeIdx == idx + 1) Color.White else settings.theme.accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }
    }
}

@Composable
fun MessageTemplatesScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onUseTemplate: (String) -> Unit
) {
    val templates = listOf(
        "Please call me back.",
        "I am running 10 minutes late.",
        "I am in a meeting, will call later.",
        "Thank you!",
        "On my way!",
        "Where are you?",
        "Call you tonight."
    )
    val safeIdx = selectedIndex.coerceIn(0, templates.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        itemsIndexed(templates) { idx, t ->
            S40ListRow(
                title = t,
                selected = idx == safeIdx,
                theme = settings.theme,
                onClick = { onSelect(idx); onUseTemplate(t) }
            )
        }
    }
}

@Composable
fun ServiceCommandsScreen(
    settings: S40Settings,
    onRunUssd: (String) -> Unit
) {
    var code by remember { mutableStateOf("*#06#") }
    Column(
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("USSD Service Command", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = settings.theme.textPrimary)
        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = S40Mono, fontSize = 12.sp, color = settings.theme.textPrimary),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallChipButton("Send", settings.theme.accent, Color.White) { onRunUssd(code) }
            SmallChipButton("*#0000#", settings.theme.textSecondary, Color.White) { onRunUssd("*#0000#") }
        }
    }
}

@Composable
fun MessageSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int = 0,
    onToggleReports: () -> Unit,
    onTogglePredictive: () -> Unit,
    onEditCenter: () -> Unit
) {
    val safeIdx = selectedIndex.coerceIn(0, 3)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        item {
            S40ListRow(
                title = "Delivery reports",
                trailing = if (settings.smsDeliveryReports) "On" else "Off",
                selected = safeIdx == 0,
                theme = settings.theme,
                onClick = onToggleReports
            )
        }
        item {
            S40ListRow(
                title = "Predictive text (T9)",
                trailing = if (settings.predictiveText) "On" else "Off",
                selected = safeIdx == 1,
                theme = settings.theme,
                onClick = onTogglePredictive
            )
        }
        item {
            S40ListRow(
                title = "Message centre",
                subtitle = settings.smsCenter,
                selected = safeIdx == 2,
                theme = settings.theme,
                onClick = onEditCenter
            )
        }
        item {
            S40ListRow(
                title = "Character support",
                subtitle = "",
                selected = safeIdx == 3,
                theme = settings.theme,
                onClick = {}
            )
        }
    }
}

@Composable
fun InstantMessagingScreen(
    settings: S40Settings,
    messages: List<MessageEntity>,
    onSendChat: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val chats = messages.filter { it.folder == "IM" }.reversed()
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(6.dp)) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            itemsIndexed(chats) { _, m ->
                Text(
                    text = "${m.senderOrRecipient}: ${m.body}",
                    fontSize = 9.sp,
                    color = settings.theme.textPrimary,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("", fontSize = 9.sp) },
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 9.5.sp, color = settings.theme.textPrimary),
                modifier = Modifier.weight(1f)
            )
            SmallChipButton("Send", settings.theme.accent, Color.White) {
                if (text.isNotBlank()) { onSendChat(text); text = "" }
            }
        }
    }
}

@Composable
fun SmallChipButton(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}
