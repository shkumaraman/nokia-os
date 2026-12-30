package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContactPage
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MessageEntity
import com.example.engine.FileStorageEngine
import com.example.engine.S40Settings
import com.example.engine.SmsMmsUtils
import com.example.engine.TextInputMode
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import com.example.viewmodel.S40ViewModel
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
        Triple("Sent items", "${messages.count { it.folder == "SENT" }}", Icons.AutoMirrored.Filled.Send) to S40Screen.MessageFolder("SENT"),
        Triple("Drafts", "${messages.count { it.folder == "DRAFTS" }}", Icons.Filled.Drafts) to S40Screen.MessageFolder("DRAFTS"),
        Triple("Outbox", "${messages.count { it.folder == "OUTBOX" }}", Icons.Filled.Outbox) to S40Screen.MessageFolder("OUTBOX"),
        Triple("Saved items", "${messages.count { it.folder == "SAVED" }}", Icons.Filled.Email) to S40Screen.MessageFolder("SAVED"),
        Triple("Create MMS", "", Icons.Filled.Image) to S40Screen.MessageCompose("MMS"),
        Triple("Audio message", "", Icons.Filled.AudioFile) to S40Screen.MessageCompose("AUDIO"),
        Triple("Mail", "${messages.count { it.folder == "EMAIL" }}", Icons.Filled.Email) to S40Screen.MailHome,
        Triple("Flash message", "", Icons.Filled.Email) to S40Screen.MessageCompose("FLASH"),
        Triple("Chat / IM", "", Icons.Filled.Forum) to S40Screen.InstantMessaging,
        Triple("Voice messages", "", Icons.Filled.Voicemail) to S40Screen.VoiceMailbox,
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
            .testTag("messaging_home_list")
    ) {
        itemsIndexed(items) { idx, (meta, screen) ->
            S40ListRow(
                title = meta.first,
                subtitle = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = meta.third,
                        contentDescription = null,
                        tint = if (idx == safeIdx) Color.White else settings.theme.accent,
                        modifier = Modifier.size(18.dp)
                    )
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
fun MailHomeScreen(
    settings: S40Settings,
    messages: List<MessageEntity>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onActivateItem: (Int) -> Unit
) {
    val emailCount = messages.count { it.folder == "EMAIL" }
    val draftCount = messages.count { it.folder == "DRAFTS" && it.type.equals("EMAIL", ignoreCase = true) }
    val smtpReady = com.example.engine.SmtpConfig.fromSettings(settings).isValid()
    val smtpSubtitle = when {
        smtpReady -> "${settings.smtpHost} (${settings.smtpSecurity})"
        else -> "Not configured"
    }
    val items = listOf(
        Triple("Write mail", if (smtpReady) "Send via SMTP" else "Save locally or set SMTP", Icons.Filled.Edit),
        Triple("Mailbox", "$emailCount saved", Icons.Filled.Inbox),
        Triple("Drafts", "$draftCount drafts", Icons.Filled.Email),
        Triple("SMTP settings", smtpSubtitle, Icons.Filled.Settings)
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .testTag("mail_home_list")
    ) {
        itemsIndexed(items) { idx, item ->
            S40ListRow(
                title = item.first,
                subtitle = item.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = item.third,
                        contentDescription = null,
                        tint = if (idx == safeIdx) Color.White else settings.theme.accent,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onSelect(idx)
                    onActivateItem(idx)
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
    filterType: String? = null,
    onSelect: (Int) -> Unit,
    onOpen: (MessageEntity) -> Unit
) {
    val list = messages.filter {
        it.folder == folder && (filterType == null || it.type.equals(filterType, ignoreCase = true))
    }
    val safeIdx = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, list.size) { if (list.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    if (list.isEmpty()) {
        val emptyText = if (filterType.equals("EMAIL", ignoreCase = true)) {
            if (folder == "DRAFTS") "No mail drafts" else "No mail messages"
        } else {
            "No messages in $folder"
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .testTag("msg_folder_empty"),
            contentAlignment = Alignment.Center
        ) {
            Text(emptyText, fontSize = 13.sp, color = settings.theme.textSecondary)
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .testTag("msg_folder_list")
        ) {
            itemsIndexed(list) { idx, msg ->
                val isSel = idx == safeIdx
                val hasAttachment = msg.attachmentName.isNotBlank() || msg.attachmentPath.isNotBlank()
                val preview = when {
                    folder == "OUTBOX" && msg.deliveryStatus.isNotBlank() ->
                        "${msg.deliveryStatus} • ${msg.body.ifBlank { msg.attachmentName }}"
                    msg.subject.isNotBlank() && msg.body.isNotBlank() ->
                        "${msg.subject}: ${msg.body}"
                    msg.body.isNotBlank() -> msg.body
                    msg.attachmentName.isNotBlank() -> "[${msg.attachmentName}]"
                    else -> "(${msg.type})"
                }
                val titlePrefix = buildString {
                    if (!msg.isRead) append("● ")
                    if (msg.type != "SMS") append("[${msg.type}] ")
                }
                S40ListRow(
                    title = titlePrefix + msg.senderOrRecipient.ifBlank { "(No recipient)" },
                    subtitle = preview,
                    trailing = settings.formatDateTime(msg.timestamp, includeYear = false),
                    selected = isSel,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    leading = if (hasAttachment || msg.type == "MMS" || msg.type == "AUDIO") {
                        {
                            val icon = when {
                                msg.type == "AUDIO" || msg.attachmentMime.startsWith("audio/") -> Icons.Filled.AudioFile
                                msg.attachmentMime.startsWith("image/") -> Icons.Filled.Image
                                msg.attachmentMime.startsWith("video/") -> Icons.Filled.Videocam
                                msg.attachmentMime.contains("vcard") -> Icons.Filled.ContactPage
                                else -> Icons.Filled.AttachFile
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = msg.type,
                                tint = if (isSel) Color.White else settings.theme.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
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
    onDelete: (MessageEntity) -> Unit,
    onPlayAudio: (MessageEntity) -> Unit = {},
    onSaveAttachment: (MessageEntity) -> Unit = {},
    onResend: (MessageEntity) -> Unit = {}
) {
    if (message == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg),
            contentAlignment = Alignment.Center
        ) {
            Text("Message not found", fontSize = 13.sp, color = settings.theme.textSecondary)
        }
        return
    }
    val hasAttachment = message.attachmentName.isNotBlank() || message.attachmentPath.isNotBlank()
    val isImage = message.attachmentMime.startsWith("image/") ||
        message.attachmentName.endsWith(".jpg", ignoreCase = true) ||
        message.attachmentName.endsWith(".jpeg", ignoreCase = true) ||
        message.attachmentName.endsWith(".png", ignoreCase = true) ||
        message.attachmentName.endsWith(".webp", ignoreCase = true)
    val isAudio = message.type == "AUDIO" ||
        message.attachmentMime.startsWith("audio/") ||
        message.attachmentName.endsWith(".amr", ignoreCase = true) ||
        message.attachmentName.endsWith(".mp3", ignoreCase = true)
    val isVideo = message.attachmentMime.startsWith("video/") ||
        message.attachmentName.endsWith(".3gp", ignoreCase = true) ||
        message.attachmentName.endsWith(".mp4", ignoreCase = true)
    val isVCard = message.attachmentMime.contains("vcard") ||
        message.attachmentName.endsWith(".vcf", ignoreCase = true)
    val previewBmp = if (hasAttachment && isImage) rememberRealThumbnail(message.attachmentPath, 360) else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
            .testTag("msg_read_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${message.type} • ${message.folder}",
                fontSize = 11.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                color = settings.theme.accent
            )
            if (message.simSlot.isNotBlank()) {
                Text(
                    text = message.simSlot,
                    fontSize = 11.sp,
                    fontFamily = S40Mono,
                    color = settings.theme.textSecondary
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = message.senderOrRecipient.ifBlank { "(No recipient)" },
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        Text(
            text = settings.formatDateTime(message.timestamp, includeYear = true) +
                if (message.deliveryStatus.isNotBlank()) " • ${message.deliveryStatus}" else "",
            fontSize = 10.5.sp,
            color = settings.theme.textSecondary
        )
        if (message.subject.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Subj: ${message.subject}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = settings.theme.textPrimary
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(settings.theme.dividerColor)
        )
        Spacer(Modifier.height(8.dp))

        if (hasAttachment) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(settings.theme.accent.copy(alpha = 0.08f))
                    .border(1.dp, settings.theme.dividerColor, RoundedCornerShape(8.dp))
                    .padding(8.dp)
                    .testTag("msg_read_attachment"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp,
                        contentDescription = message.attachmentName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val icon = when {
                        isAudio -> Icons.Filled.AudioFile
                        isImage -> Icons.Filled.Image
                        isVideo -> Icons.Filled.Videocam
                        isVCard -> Icons.Filled.ContactPage
                        else -> Icons.Filled.AttachFile
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = SmsMmsUtils.attachmentLabelForMime(message.attachmentMime, message.attachmentName),
                        tint = settings.theme.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = message.attachmentName.ifBlank { "Attachment" },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = settings.theme.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${SmsMmsUtils.attachmentLabelForMime(message.attachmentMime, message.attachmentName)} • ${FileStorageEngine.formatSize(message.attachmentSizeKb.coerceAtLeast(1))}",
                            fontSize = 11.sp,
                            color = settings.theme.textSecondary
                        )
                    }
                }
                val actionHint = when {
                    isAudio -> "Options → Play audio / Save media"
                    else -> "Options → Save media"
                }
                Text(
                    text = actionHint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.accent
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        if (message.folder == "OUTBOX") {
            Text(
                text = "Queued in Outbox • Options → Resend now",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = settings.theme.accent
            )
            Spacer(Modifier.height(8.dp))
        }

        if (message.body.isNotBlank()) {
            Text(
                text = message.body,
                fontSize = (13.5f * settings.fontScale).sp,
                lineHeight = (19f * settings.fontScale).sp,
                color = settings.theme.textPrimary
            )
        } else if (!hasAttachment) {
            Text(
                text = "(Empty message)",
                fontSize = 12.sp,
                color = settings.theme.textSecondary
            )
        }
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
    onSaveDraft: () -> Unit,
    recipientEditorState: com.example.texteditor.TextEditorState? = null,
    bodyEditorState: com.example.texteditor.TextEditorState? = null,
    subject: String = "",
    attachment: S40ViewModel.ComposeAttachment? = null,
    onEditSubject: () -> Unit = {},
    onRemoveAttachment: () -> Unit = {}
) {
    val effectiveType = if (type.equals("SMS", ignoreCase = true) && (attachment != null || subject.isNotBlank())) {
        "MMS"
    } else {
        type.uppercase(Locale.US)
    }
    val isEmail = effectiveType == "EMAIL"
    val isMultimedia = effectiveType == "MMS" || effectiveType == "AUDIO"
    val seg = SmsMmsUtils.calculateSmsSegments(body, settings.smsCharacterSupport)
    val mmsKb = SmsMmsUtils.estimateMmsSizeKb(subject, body, attachment?.sizeKb ?: 0)
    val counterText = when {
        isEmail -> "${body.length} chars"
        isMultimedia -> "$mmsKb / ${SmsMmsUtils.MMS_MAX_SIZE_KB} KB"
        else -> "${seg.remainingInPart} / ${seg.parts}"
    }
    val badgeText = when {
        recipientFocused && isEmail -> "${inputMode.badge} • To (Mail)"
        recipientFocused -> "123 • To"
        isEmail -> "${inputMode.badge} • EMAIL"
        isMultimedia -> "${inputMode.badge} • $effectiveType"
        seg.isUnicode -> "${inputMode.badge} • $effectiveType (UCS2)"
        else -> "${inputMode.badge} • $effectiveType"
    }
    val recState = recipientEditorState ?: com.example.texteditor.TextEditorState(
        text = recipient,
        caret = recipient.length,
        anchor = recipient.length
    )
    val bState = bodyEditorState ?: com.example.texteditor.TextEditorState(
        text = body,
        caret = body.length,
        anchor = body.length
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("msg_compose_screen")
    ) {
        // Classic Nokia S40 input mode & SMS char / MMS KB counter bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = badgeText,
                fontSize = 11.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                color = settings.theme.accent
            )
            Text(
                text = counterText,
                fontSize = 11.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.SemiBold,
                color = if (isMultimedia && mmsKb > 270) MaterialTheme.colorScheme.error else settings.theme.textSecondary,
                modifier = Modifier.testTag("msg_compose_counter")
            )
        }
        Spacer(Modifier.height(6.dp))
        com.example.ui.S40TextEditorField(
            state = recState,
            label = "To",
            placeholder = if (isEmail) "Enter e-mail..." else "Enter number...",
            theme = settings.theme,
            focused = recipientFocused,
            singleLine = true,
            mono = !isEmail,
            fontSize = (13.5f * settings.fontScale).sp,
            highContrastFocus = settings.a11yHighContrastFocus,
            highContrastSelection = settings.a11ySelectionHighlight
        )
        if (isMultimedia || isEmail) {
            Spacer(Modifier.height(5.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.dividerColor.copy(alpha = 0.25f))
                    .clickable { onEditSubject() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("msg_compose_subject_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (subject.isBlank()) "Subject: (Tap or Options)" else "Subj: $subject",
                    fontSize = 11.5.sp,
                    color = if (subject.isBlank()) settings.theme.textSecondary else settings.theme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Edit subject",
                    tint = settings.theme.accent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        if (attachment != null) {
            Spacer(Modifier.height(5.dp))
            val isImgAtt = attachment.mimeType.startsWith("image/") ||
                attachment.name.endsWith(".jpg", ignoreCase = true) ||
                attachment.name.endsWith(".png", ignoreCase = true)
            val attThumb = if (isImgAtt) rememberRealThumbnail(attachment.path, 120) else null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.accent.copy(alpha = 0.12f))
                    .border(1.dp, settings.theme.accent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 2.dp)
                    .testTag("msg_compose_attachment"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (attThumb != null) {
                    Image(
                        bitmap = attThumb,
                        contentDescription = attachment.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    val attIcon = when {
                        attachment.mimeType.startsWith("audio/") -> Icons.Filled.AudioFile
                        attachment.mimeType.contains("vcard") -> Icons.Filled.ContactPage
                        else -> Icons.Filled.AttachFile
                    }
                    Icon(
                        imageVector = attIcon,
                        contentDescription = attachment.name,
                        tint = settings.theme.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attachment.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${SmsMmsUtils.attachmentLabelForMime(attachment.mimeType, attachment.name)} • ${FileStorageEngine.formatSize(attachment.sizeKb)}",
                        fontSize = 11.sp,
                        color = settings.theme.textSecondary
                    )
                }
                IconButton(
                    onClick = onRemoveAttachment,
                    modifier = Modifier.testTag("msg_remove_attachment_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove attachment",
                        tint = settings.theme.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        com.example.ui.S40TextEditorField(
            state = bState,
            label = if (effectiveType == "AUDIO") "Caption" else "Message",
            placeholder = if (effectiveType == "AUDIO") "Optional note or Options → Record audio" else "Type message...",
            theme = settings.theme,
            focused = !recipientFocused,
            singleLine = false,
            fontSize = (14f * settings.fontScale).sp,
            highContrastFocus = settings.a11yHighContrastFocus,
            highContrastSelection = settings.a11ySelectionHighlight,
            modifier = Modifier.weight(1f)
        )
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
    selectedIndex: Int,
    type: String = "SMS"
) {
    val isEmail = type.equals("EMAIL", ignoreCase = true)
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
            .testTag("msg_send_to_list")
    ) {
        item {
            S40ListRow(
                title = if (isEmail) "Enter email address" else "Enter number",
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
                subtitle = if (isEmail) c.email.ifBlank { c.phone } else c.phone,
                selected = safeIdx == idx + 1,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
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
    currentCode: String = "*#06#"
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(10.dp)
            .testTag("service_commands_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "USSD Service Command",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        com.example.ui.S40TextEditorField(
            state = com.example.texteditor.TextEditorState(
                text = currentCode,
                caret = currentCode.length,
                anchor = currentCode.length
            ),
            label = "Service code",
            placeholder = "*#06#",
            theme = settings.theme,
            focused = true,
            singleLine = true,
            mono = true,
            fontSize = (15f * settings.fontScale).sp
        )
        Text(
            text = "Enter service code",
            fontSize = 11.sp,
            color = settings.theme.textSecondary
        )
    }
}

@Composable
fun MessageSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int = 0,
    onToggleReports: () -> Unit,
    onTogglePredictive: () -> Unit,
    onEditCenter: () -> Unit,
    onToggleCharSupport: () -> Unit = {},
    onCycleMmsRetrieval: () -> Unit = {},
    onToggleMmsReports: () -> Unit = {}
) {
    val safeIdx = selectedIndex.coerceIn(0, 5)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .testTag("msg_settings_list")
    ) {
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
                trailing = settings.smsCharacterSupport,
                selected = safeIdx == 3,
                theme = settings.theme,
                onClick = onToggleCharSupport
            )
        }
        item {
            S40ListRow(
                title = "MMS retrieval",
                subtitle = settings.mmsRetrievalMode,
                selected = safeIdx == 4,
                theme = settings.theme,
                onClick = onCycleMmsRetrieval
            )
        }
        item {
            S40ListRow(
                title = "MMS delivery reports",
                trailing = if (settings.mmsDeliveryReports) "On" else "Off",
                selected = safeIdx == 5,
                theme = settings.theme,
                onClick = onToggleMmsReports
            )
        }
    }
}

@Composable
fun InstantMessagingScreen(
    settings: S40Settings,
    messages: List<MessageEntity>,
    draftText: String = "",
    inputModeBadge: String = "Abc"
) {
    val chats = messages.filter { it.folder == "IM" }.reversed()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(10.dp)
            .testTag("instant_messaging_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (chats.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No IM messages yet",
                    fontSize = (12f * settings.fontScale).sp,
                    color = settings.theme.textSecondary
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(chats) { _, m ->
                    Text(
                        text = "${m.senderOrRecipient}: ${m.body}",
                        fontSize = (12f * settings.fontScale).sp,
                        color = settings.theme.textPrimary,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }
        com.example.ui.S40TextEditorField(
            state = com.example.texteditor.TextEditorState(
                text = draftText,
                caret = draftText.length,
                anchor = draftText.length
            ),
            label = "Chat ($inputModeBadge)",
            placeholder = "Write message...",
            theme = settings.theme,
            focused = true,
            singleLine = true,
            fontSize = (12.5f * settings.fontScale).sp
        )
    }
}
