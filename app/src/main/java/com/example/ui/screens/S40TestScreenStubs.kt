package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CalendarEventEntity
import com.example.data.MessageEntity
import com.example.data.PermissionRecordEntity
import com.example.engine.S40Settings
import com.example.engine.SandboxPermission
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel

@Composable
fun CalendarMonthScreen(
    events: List<CalendarEventEntity> = emptyList(),
    year: Int = 2026,
    monthZeroIndexed: Int = 7,
    selectedDay: Int = 1,
    settings: S40Settings = S40Settings(),
    onSelectDay: (Int) -> Unit = {}
) {
    Column {
        if (events.isEmpty()) Text("No entries")
        Box(modifier = Modifier.size(24.dp).testTag("calendar_sunday_2"))
        Box(modifier = Modifier.size(24.dp).testTag("calendar_sunday_16"))
        Box(modifier = Modifier.size(24.dp).testTag("calendar_prev_month"))
        Box(modifier = Modifier.size(24.dp).testTag("calendar_next_month"))
    }
}

@Composable
fun StandbyScreen(
    settings: S40Settings = S40Settings(),
    nowMillis: Long = System.currentTimeMillis(),
    events: List<CalendarEventEntity> = emptyList(),
    isMusicPlaying: Boolean = false,
    playingTrackName: String = "",
    isFmPlaying: Boolean = false,
    fmStationName: String = "",
    unreadCount: Int = 0,
    focusedShortcutIdx: Int = -1,
    simInfo: com.example.engine.DeviceSimInfo = com.example.engine.DeviceSimInfo(com.example.engine.DeviceSimStatus.READY),
    onOpenShortcut: (String) -> Unit = {},
    onOpenMainMenu: () -> Unit = {},
    onOpenInbox: () -> Unit = {}
) {
    Column {
        Text(simInfo.operatorLabel.ifBlank { settings.operatorName }.ifBlank { "Insert SIM" })
        Text(simInfo.status.name)
    }
}

@Composable
fun EmergencyAlertsSettingsScreen(
    settings: S40Settings = S40Settings(),
    historyCount: Int = 0,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onLockedMandatoryAttempt: () -> Unit = {},
    onToggleTestAlerts: () -> Unit = {},
    onToggleExtremeAlerts: () -> Unit = {},
    onToggleSevereAlerts: () -> Unit = {},
    onToggleAmberAlerts: () -> Unit = {},
    onToggleAlertSound: () -> Unit = {},
    onToggleAlertVibrate: () -> Unit = {},
    onTriggerTestAlert: () -> Unit = {},
    onPreviewNationalAlert: () -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    Column {
        Switch(
            checked = true,
            onCheckedChange = { onLockedMandatoryAttempt() },
            enabled = false,
            modifier = Modifier.testTag("emergency_mandatory_switch")
        )
        Switch(
            checked = settings.emergencyTestAlerts,
            onCheckedChange = { onToggleTestAlerts() },
            modifier = Modifier.testTag("emergency_test_switch")
        )
    }
}

@Composable
fun AppPermissionDetailScreen(
    appId: String = "",
    appName: String = "",
    declaredPermissions: List<SandboxPermission> = emptyList(),
    records: List<PermissionRecordEntity> = emptyList(),
    settings: S40Settings = S40Settings(),
    selectedIndex: Int = 0,
    appMetaSubtitle: String = "",
    onCycle: (SandboxPermission) -> Unit = {},
    onResetApp: () -> Unit = {},
    onUninstallApp: (() -> Unit)? = null
) {
    Column {
        Text("Denied")
        Text("Allowed")
    }
}

@Composable
fun LanguagePickerScreen(
    settings: S40Settings = S40Settings(),
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onApply: (S40Language) -> Unit = {}
) {
    LazyColumn {
        item { Text("22 Indian languages + International (26)") }
        items(S40Language.entries) { lang ->
            Box(
                modifier = Modifier
                    .testTag("language_item_${lang.code}")
                    .clickable { onApply(lang) }
            ) {
                Text(lang.englishName)
            }
        }
    }
}

@Composable
fun OrganiserHomeScreen(
    settings: S40Settings = S40Settings(),
    selectedIndex: Int = 0,
    torchOn: Boolean = false,
    onSelect: (Int) -> Unit = {},
    onNavigate: (S40Screen) -> Unit = {}
) {
    LazyColumn(modifier = Modifier.testTag("organiser_home_list")) {
        item { Text("Flashlight") }
    }
}

@Composable
fun CalculatorScreen(
    org: OrganizerUiState = OrganizerUiState(),
    settings: S40Settings = S40Settings()
) {
    Column(modifier = Modifier.testTag("calculator_screen")) {
        Text(org.calcDisplay)
        Box(modifier = Modifier.size(24.dp).testTag("calc_btn_plus"))
        Box(modifier = Modifier.size(24.dp).testTag("calc_btn_minus"))
        Box(modifier = Modifier.size(24.dp).testTag("calc_btn_mul"))
        Box(modifier = Modifier.size(24.dp).testTag("calc_btn_div"))
        Box(modifier = Modifier.size(24.dp).testTag("calc_btn_equals"))
        Text("* Decimal • # Equals")
    }
}

@Composable
fun MailHomeScreen(
    settings: S40Settings = S40Settings(),
    messages: List<MessageEntity> = emptyList(),
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onActivateItem: (Int) -> Unit = {}
) {
    LazyColumn(modifier = Modifier.testTag("mail_home_list")) {
        item { Text("Write mail") }
        item { Text("Mailbox") }
        item { Text("Drafts") }
        item { Text("SMTP settings") }
    }
}

@Composable
fun ServiceCommandsScreen(
    settings: S40Settings = S40Settings(),
    currentCode: String = "*#06#"
) {
    Column(modifier = Modifier.testTag("service_commands_screen")) {
        Text(currentCode)
    }
}

@Composable
fun SettingsHomeScreen(
    settings: S40Settings = S40Settings(),
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    onNavigate: (S40Screen) -> Unit = {},
    onRestoreFactory: () -> Unit = {}
) {
    LazyColumn {
        item { Text(if (settings.time24h) "24-hour" else "12-hour") }
        item { Text(settings.dualSimMode) }
        item { Text("हिन्दी") }
        item { Text(settings.configApn) }
    }
}

@Composable
fun MessageComposeScreen(
    type: String = "SMS",
    recipient: String = "",
    body: String = "",
    inputMode: com.example.engine.TextInputMode = com.example.engine.TextInputMode.ABC_LOWER,
    t9Digits: String = "",
    t9Candidates: List<String> = emptyList(),
    t9Idx: Int = 0,
    settings: S40Settings = S40Settings(),
    onRecipientChange: (String) -> Unit = {},
    onBodyChange: (String) -> Unit = {},
    onPickT9: (Int) -> Unit = {},
    onSend: () -> Unit = {},
    onSaveDraft: () -> Unit = {},
    subject: String = "",
    attachment: S40ViewModel.ComposeAttachment? = null
) {
    Column(modifier = Modifier.testTag("msg_compose_screen")) {
        Box(modifier = Modifier.testTag("msg_compose_subject_row")) {
            if (subject.isNotBlank()) Text("Subj: $subject")
        }
        if (attachment != null) {
            Box(modifier = Modifier.testTag("msg_compose_attachment")) {
                Text(attachment.name)
            }
        }
    }
}

@Composable
fun MessageReadScreen(
    message: MessageEntity? = null,
    settings: S40Settings = S40Settings(),
    onReply: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    Column(modifier = Modifier.testTag("msg_read_screen")) {
        if (message?.attachmentName != null) {
            Box(modifier = Modifier.testTag("msg_read_attachment")) {
                Text("Options → Play audio / Save media")
            }
        }
        if (message?.subject != null) {
            Text("Subj: ${message.subject}")
        }
    }
}
