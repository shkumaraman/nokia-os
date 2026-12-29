package com.example.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import android.webkit.ValueCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileItemEntity
import com.example.platform.S40FilePicker
import com.example.platform.S40PickKind
import com.example.engine.FileStorageEngine
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlarmEntity
import com.example.data.CalendarEventEntity
import com.example.engine.S40Settings
import com.example.model.ContextOption
import com.example.model.S40BootState
import com.example.model.S40Dialog
import com.example.model.S40Key
import com.example.model.S40ProfileId
import com.example.model.S40Screen
import com.example.model.stringsFor
import com.example.ui.screens.AlarmClockScreen
import com.example.ui.screens.AppCategoryScreen
import com.example.ui.screens.AppPermissionDetailScreen
import com.example.ui.screens.ApplicationsHomeScreen
import com.example.ui.screens.BluetoothManagerScreen
import com.example.ui.screens.BookmarksListScreen
import com.example.ui.screens.BootSettingsScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.CalendarMonthScreen
import com.example.ui.screens.CallLogListScreen
import com.example.ui.screens.CallRegisterHomeScreen
import com.example.ui.screens.CameraViewfinderScreen
import com.example.ui.screens.CompatReportScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.screens.ContactEditScreen
import com.example.ui.screens.ContactsListScreen
import com.example.ui.screens.CountdownTimerScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.FileDetailScreen
import com.example.ui.screens.FileManagerFolderScreen
import com.example.ui.screens.FileManagerHomeScreen
import com.example.ui.screens.FmRadioScreen
import com.example.ui.screens.GalleryFolderScreen
import com.example.ui.screens.GalleryHomeScreen
import com.example.ui.screens.GoToShortcutsScreen
import com.example.ui.screens.InfoDocumentScreen
import com.example.ui.screens.InstantMessagingScreen
import com.example.ui.screens.J2meInstallerScreen
import com.example.ui.screens.J2meRunnerScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.screens.MediaHomeScreen
import com.example.ui.screens.MessageComposeScreen
import com.example.ui.screens.MessageFolderScreen
import com.example.ui.screens.MessageReadScreen
import com.example.ui.screens.MessageSettingsScreen
import com.example.ui.screens.MessageTemplatesScreen
import com.example.ui.screens.MessagingHomeScreen
import com.example.ui.screens.MusicPlayerScreen
import com.example.ui.screens.NoteEditScreen
import com.example.ui.screens.NotesListScreen
import com.example.ui.screens.OrganiserHomeScreen
import com.example.ui.screens.PermissionHistoryScreen
import com.example.ui.screens.PermissionManagerScreen
import com.example.ui.screens.ProfilesListScreen
import com.example.ui.screens.ServiceCommandsScreen
import com.example.ui.screens.SettingsHomeScreen
import com.example.ui.screens.SimpleSettingsListScreen
import com.example.ui.screens.StandbyScreen
import com.example.ui.screens.StopwatchScreen
import com.example.ui.screens.ThemePickerScreen
import com.example.ui.screens.ToDoListScreen
import com.example.ui.screens.VoiceRecorderScreen
import com.example.ui.screens.WallpaperPickerScreen
import com.example.ui.screens.WifiHotspotManagerScreen
import com.example.ui.screens.buildMainMenuItems
import com.example.ui.screens.installablePackagePresets
import com.example.ui.screens.nextBootStyle
import com.example.ui.screens.nextLanguage
import com.example.browser.NokiaBrowserFacade
import com.example.browser.ui.NokiaBrowserAddressBarScreen
import com.example.browser.ui.NokiaBrowserDownloadsScreen
import com.example.browser.ui.NokiaBrowserHomeScreen
import com.example.browser.ui.NokiaBrowserPageInfoScreen
import com.example.browser.ui.NokiaBrowserTabsScreen
import com.example.browser.ui.NokiaWebViewportScreen
import com.example.engine.SandboxPermission
import com.example.viewmodel.S40ViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun S40DisplayHost(vm: S40ViewModel) {
    val bootState by vm.bootState.collectAsStateWithLifecycle()
    val bootIsFast by vm.bootIsFast.collectAsStateWithLifecycle()
    val bootStatusText by vm.bootStatusText.collectAsStateWithLifecycle()
    val recoverySelectedIdx by vm.recoverySelectedIdx.collectAsStateWithLifecycle()
    val crashSummary by vm.crashSummary.collectAsStateWithLifecycle()
    val bootFailureCount by vm.bootFailureCount.collectAsStateWithLifecycle()
    val recoveryDiagnosticText by vm.recoveryDiagnosticText.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val screen by vm.currentScreen.collectAsStateWithLifecycle()
    val selectedIndex by vm.selectedIndex.collectAsStateWithLifecycle()
    val keyguardLocked by vm.keyguardLocked.collectAsStateWithLifecycle()
    val torchOn by vm.torchEnabled.collectAsStateWithLifecycle()
    val nowMillis by vm.nowMillis.collectAsStateWithLifecycle()
    val contextMenu by vm.contextMenu.collectAsStateWithLifecycle()
    val contextMenuIdx by vm.contextMenuIdx.collectAsStateWithLifecycle()
    val dialog by vm.dialog.collectAsStateWithLifecycle()
    val dialogInput by vm.dialogInput.collectAsStateWithLifecycle()
    val pendingPerm by vm.pendingPermission.collectAsStateWithLifecycle()
    val selectedPermIdx by vm.selectedPermissionIdx.collectAsStateWithLifecycle()
    val progressOverlay by vm.progressOverlay.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val inCall by vm.inCall.collectAsStateWithLifecycle()
    val ringingAlarm by vm.ringingAlarm.collectAsStateWithLifecycle()
    val dialBuffer by vm.dialBuffer.collectAsStateWithLifecycle()

    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val callLogs by vm.callLogs.collectAsStateWithLifecycle()
    val files by vm.files.collectAsStateWithLifecycle()
    val events by vm.calendarEvents.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val browserDownloads by vm.browserDownloads.collectAsStateWithLifecycle()
    val j2meApps by vm.j2meApps.collectAsStateWithLifecycle()
    val permRecords by vm.permissionRecords.collectAsStateWithLifecycle()
    val permLogs by vm.permissionLogs.collectAsStateWithLifecycle()
    val j2meSnap by vm.j2meSnapshot.collectAsStateWithLifecycle()
    val btDevices by vm.btDevices.collectAsStateWithLifecycle()
    val media by vm.mediaState.collectAsStateWithLifecycle()
    val org by vm.organizerState.collectAsStateWithLifecycle()
    val textBuf by vm.textBuffer.collectAsStateWithLifecycle()
    val composeRec by vm.composeRecipient.collectAsStateWithLifecycle()
    val composeFocusRec by vm.composeFocusRecipient.collectAsStateWithLifecycle()
    val inputMode by vm.inputMode.collectAsStateWithLifecycle()
    val t9Digits by vm.t9Digits.collectAsStateWithLifecycle()
    val t9Cands by vm.t9Candidates.collectAsStateWithLifecycle()
    val t9Idx by vm.t9CandidateIdx.collectAsStateWithLifecycle()
    val browserAddressEditor by vm.browserAddressEditor.collectAsStateWithLifecycle()
    val browserUrl by vm.browserUrl.collectAsStateWithLifecycle()
    val browserTabs by vm.browserTabs.collectAsStateWithLifecycle()
    val browserPageInfo by vm.browserPageInfo.collectAsStateWithLifecycle()
    val browserFocusHighlight by vm.browserFocusHighlight.collectAsStateWithLifecycle()
    val browserClickEvent by vm.browserClickEvent.collectAsStateWithLifecycle()
    val browserScrollDelta by vm.browserScrollDelta.collectAsStateWithLifecycle()
    val browserScrollEdgeEvent by vm.browserScrollEdgeEvent.collectAsStateWithLifecycle()
    val browserBackEvent by vm.browserBackEvent.collectAsStateWithLifecycle()
    val browserForwardEvent by vm.browserForwardEvent.collectAsStateWithLifecycle()
    val browserReloadEvent by vm.browserReloadEvent.collectAsStateWithLifecycle()
    val browserStopEvent by vm.browserStopEvent.collectAsStateWithLifecycle()
    val browserInjectTextEvent by vm.browserInjectTextEvent.collectAsStateWithLifecycle()
    val bodyEditorState by vm.bodyEditorState.collectAsStateWithLifecycle()
    val recipientEditorState by vm.recipientEditorState.collectAsStateWithLifecycle()
    val addressEditorState by vm.addressEditorState.collectAsStateWithLifecycle()
    val browserPointerState by vm.browserPointerState.collectAsStateWithLifecycle()
    val browserSelectionState by vm.browserSelectionState.collectAsStateWithLifecycle()
    val browserReadSelectionEvent by vm.browserReadSelectionEvent.collectAsStateWithLifecycle()
    val browserPastePageEvent by vm.browserPastePageEvent.collectAsStateWithLifecycle()
    val browserInspectPointerEvent by vm.browserInspectPointerEvent.collectAsStateWithLifecycle()
    val contactSearch by vm.contactSearch.collectAsStateWithLifecycle()
    val contactEditDraft by vm.contactEditDraft.collectAsStateWithLifecycle()
    val profileDraft by vm.profileDraft.collectAsStateWithLifecycle()
    val standbyFocusIdx by vm.standbyFocusIdx.collectAsStateWithLifecycle()
    val writingLanguage by vm.writingLanguage.collectAsStateWithLifecycle()
    val isScreenSaverActive by vm.isScreenSaverActive.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = stringsFor(settings.language)
    val activeWritingLang = if (settings.language == com.example.model.S40Language.EN) com.example.model.S40Language.EN else (writingLanguage ?: settings.language)
    val unreadCount = messages.count { it.folder == "INBOX" && !it.isRead }
    val hasAlarm = alarms.any { it.isEnabled }
    val isStandby = screen is S40Screen.Standby

    var pendingImport by remember { mutableStateOf<PendingImportRequest?>(null) }
    var pendingBrowserFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val handleImportedUri: (Uri?) -> Unit = { uri ->
        val req = pendingImport
        pendingImport = null
        if (uri != null) {
            vm.importFileFromUri(
                uri = uri,
                preferredFolder = req?.folder,
                autoInstallJar = req?.autoInstallJar == true,
                onImported = req?.onImported
            )
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handleImportedUri
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = handleImportedUri
    )

    val browserChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingBrowserFileCallback
        pendingBrowserFileCallback = null
        if (callback != null) {
            val uris = S40FilePicker.parseFileChooserResult(result.resultCode, result.data)
            callback.onReceiveValue(uris)
        }
    }

    val isInBrowser = screen is S40Screen.WebBrowserView
    DisposableEffect(isInBrowser) {
        onDispose {
            if (!isInBrowser) {
                pendingBrowserFileCallback?.onReceiveValue(null)
                pendingBrowserFileCallback = null
            }
        }
    }

    fun launchPicker(
        kind: S40PickKind,
        folder: String? = null,
        autoInstallJar: Boolean = false,
        onImported: ((FileItemEntity) -> Unit)? = null
    ) {
        pendingImport = PendingImportRequest(folder, autoInstallJar, onImported)
        try {
            when (kind) {
                S40PickKind.IMAGE -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
                S40PickKind.VIDEO -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
                S40PickKind.MEDIA -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
                S40PickKind.ALL, S40PickKind.AUDIO, S40PickKind.JAVA_APP, S40PickKind.DOCUMENT -> {
                    importFileLauncher.launch(S40FilePicker.mimeTypesFor(kind))
                }
            }
        } catch (_: ActivityNotFoundException) {
            try {
                importFileLauncher.launch(S40FilePicker.mimeTypesFor(kind))
            } catch (_: Exception) {
                pendingImport = null
                vm.showToast("No file picker available")
            }
        } catch (_: Exception) {
            pendingImport = null
            vm.showToast("Unable to open picker")
        }
    }

    // Exact item count per screen so D-pad Up/Down strictly stays in bounds and wraps cleanly
    vm.activeScreenItemCount = {
        when (val s = screen) {
            is S40Screen.MainMenu -> 12
            is S40Screen.GoToShortcuts -> 12
            is S40Screen.MessagingHome -> 16
            is S40Screen.MessageFolder -> messages.count { it.folder == s.folder }
            is S40Screen.ContactsList -> {
                if (contactSearch.isBlank()) contacts.size
                else contacts.count { it.name.contains(contactSearch, true) || it.phone.contains(contactSearch) }
            }
            is S40Screen.ContactGroups -> 3
            is S40Screen.SpeedDial -> 9
            is S40Screen.CallRegisterHome -> 7
            is S40Screen.CallLogList -> callLogs.count { s.filter == "ALL" || it.type == s.filter }
            is S40Screen.CallTimers -> 4
            is S40Screen.DataCounters -> 2
            is S40Screen.SettingsHome -> 20
            is S40Screen.ProfilesList -> S40ProfileId.entries.size
            is S40Screen.ProfileEdit -> 7
            is S40Screen.TonesSettings -> 8
            is S40Screen.DisplaySettings -> 15
            is S40Screen.DateTimeSettings -> 5
            is S40Screen.ShortcutsSettings -> 6
            is S40Screen.DualSimSettings -> 6
            is S40Screen.RestoreFactory -> 2
            is S40Screen.ThemePicker -> com.example.model.S40ThemePreset.entries.size
            is S40Screen.WallpaperPicker -> com.example.model.S40Wallpaper.entries.size
            is S40Screen.ConnectivitySettings -> 6
            is S40Screen.BluetoothManager -> if (settings.bluetoothOn) 3 + btDevices.size else 3
            is S40Screen.WifiHotspot -> 5
            is S40Screen.CallSettings -> 8
            is S40Screen.PhoneSettings -> 6
            is S40Screen.EnhancementsSettings -> 3
            is S40Screen.ConfigSettings -> 5
            is S40Screen.SecuritySettings -> 6
            is S40Screen.AccessibilitySettings -> 8
            is S40Screen.BootSettings -> 8
            is S40Screen.MemoryStatus -> 6
            is S40Screen.MessageTemplates -> 7
            is S40Screen.MessageSettings -> 4
            is S40Screen.MessageSendTo -> 1 + contacts.size
            is S40Screen.GalleryHome -> files.count { it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" }
            is S40Screen.GalleryFolder -> files.count { it.folder == s.folder }
            is S40Screen.FileManagerHome -> FileStorageEngine.FOLDERS.size
            is S40Screen.FileManagerFolder -> files.count { it.folder == s.folder }
            is S40Screen.MediaHome -> 6
            is S40Screen.EqualizerSettings -> 7
            is S40Screen.OrganiserHome -> 8
            is S40Screen.AlarmClock -> alarms.size
            is S40Screen.ToDoList -> events.size
            is S40Screen.NotesList -> notes.size
            is S40Screen.ApplicationsHome -> j2meApps.size
            is S40Screen.AppCategory -> j2meApps.size
            is S40Screen.J2meInstaller -> installablePackagePresets.size
            is S40Screen.PermissionManagerScreen -> j2meApps.size
            is S40Screen.AppPermissionDetail -> {
                val app = j2meApps.find { it.id == s.appId }
                com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty()).size
            }
            is S40Screen.WebHome -> 8
            is S40Screen.BrowserAddressBar -> {
                val q = browserAddressEditor.text.trim().lowercase(Locale.US)
                bookmarks.filter {
                    q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
                }.distinctBy { it.url }.take(6).size
            }
            is S40Screen.BookmarksList -> bookmarks.count { it.folder == s.folder }
            is S40Screen.BrowserDownloads -> browserDownloads.size
            is S40Screen.BrowserTabs -> browserTabs.size
            is S40Screen.BrowserSettings -> 10
            else -> 0
        }
    }

    // D-pad 3-column grid navigation for GalleryHome & Apps list, plus photo cycling inside FileDetail
    vm.activeScreenDirectionAction = { key ->
        val s = screen
        fun moveGrid3(curIdx: Int, size: Int, dir: S40Key): Int {
            if (size <= 0) return 0
            val cur = curIdx.coerceIn(0, size - 1)
            val cols = 3
            val lastRowStart = ((size - 1) / cols) * cols
            return when (dir) {
                S40Key.DPAD_LEFT -> if (cur > 0) cur - 1 else size - 1
                S40Key.DPAD_RIGHT -> if (cur < size - 1) cur + 1 else 0
                S40Key.DPAD_UP -> {
                    if (cur - cols >= 0) cur - cols
                    else {
                        val col = cur % cols
                        val target = lastRowStart + col
                        if (target < size) target else (lastRowStart - cols + col).coerceAtLeast(0)
                    }
                }
                S40Key.DPAD_DOWN -> {
                    if (cur + cols < size) cur + cols
                    else if (cur / cols < lastRowStart / cols) size - 1
                    else cur % cols
                }
                else -> cur
            }
        }
        when (s) {
            is S40Screen.GalleryHome -> {
                val mediaItems = files.filter { it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" }
                if (mediaItems.isEmpty()) true
                else {
                    vm.setSelectedIndex(moveGrid3(selectedIndex, mediaItems.size, key))
                    true
                }
            }
            is S40Screen.ApplicationsHome, is S40Screen.AppCategory -> {
                if (j2meApps.isEmpty()) true
                else {
                    vm.setSelectedIndex(moveGrid3(selectedIndex, j2meApps.size, key))
                    true
                }
            }
            is S40Screen.FileDetail -> {
                val imgs = files.filter { it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/") }
                val idx = imgs.indexOfFirst { it.id == s.fileId }
                if (idx >= 0 && imgs.size > 1) {
                    val nextIdx = when (key) {
                        S40Key.DPAD_LEFT -> (idx - 1 + imgs.size) % imgs.size
                        S40Key.DPAD_RIGHT -> (idx + 1) % imgs.size
                        else -> idx
                    }
                    if (nextIdx != idx) {
                        vm.replaceTopScreen(S40Screen.FileDetail(imgs[nextIdx].id))
                        true
                    } else false
                } else false
            }
            else -> false
        }
    }

    // Bind hardware Select / Left Softkey actions cleanly for EVERY screen
    vm.activeScreenPrimaryAction = { isLeftSoft ->
        when (val s = screen) {
            is S40Screen.MainMenu -> {
                val items = buildMainMenuItems(strings)
                val target = items.getOrNull(selectedIndex.coerceIn(0, items.lastIndex))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open ${target?.label ?: ""}") { target?.let { vm.navigateTo(it.screen) } },
                            ContextOption("layout", "View: ${if (settings.menuLayout == "grid") "List" else "Grid"}") {
                                vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                            },
                            ContextOption("theme", "Themes") { vm.navigateTo(S40Screen.ThemePicker) }
                        )
                    )
                } else {
                    target?.let { vm.navigateTo(it.screen) }
                }
            }
            is S40Screen.MessagingHome -> {
                val screens = listOf(
                    S40Screen.MessageCompose("SMS"), S40Screen.MessageFolder("INBOX"), S40Screen.MessageFolder("SENT"),
                    S40Screen.MessageFolder("DRAFTS"), S40Screen.MessageFolder("OUTBOX"), S40Screen.MessageFolder("SAVED"),
                    S40Screen.MessageCompose("MMS"), S40Screen.MessageFolder("AUDIO"), S40Screen.MessageFolder("EMAIL"),
                    S40Screen.MessageCompose("FLASH"), S40Screen.InstantMessaging, S40Screen.VoiceMailbox,
                    S40Screen.MessageFolder("SIM"), S40Screen.MessageTemplates, S40Screen.ServiceCommands, S40Screen.MessageSettings
                )
                screens.getOrNull(selectedIndex.coerceIn(0, screens.lastIndex))?.let { vm.navigateTo(it) }
            }
            is S40Screen.MessageFolder -> {
                val list = messages.filter { it.folder == s.folder }
                val msg = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                if (msg != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("open", "Open") { vm.markMessageRead(msg.id); vm.navigateTo(S40Screen.MessageRead(msg.id)) },
                                ContextOption("reply", "Reply") { vm.navigateTo(S40Screen.MessageCompose("SMS", msg.senderOrRecipient)) },
                                ContextOption("del", "Delete") { vm.deleteMessage(msg) },
                                ContextOption("clr", "Delete all") { vm.clearMessageFolder(s.folder) }
                            )
                        )
                    } else {
                        vm.markMessageRead(msg.id)
                        vm.navigateTo(S40Screen.MessageRead(msg.id))
                    }
                }
            }
            is S40Screen.ContactsList -> {
                val filtered = if (contactSearch.isBlank()) contacts else contacts.filter {
                    it.name.contains(contactSearch, true) || it.phone.contains(contactSearch)
                }
                val c = filtered.getOrNull(selectedIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (c != null) {
                                add(ContextOption("view", "View") { vm.navigateTo(S40Screen.ContactDetail(c.id)) })
                                add(ContextOption("call", "Call") { vm.placeCall(c.phone, c.name) })
                                add(ContextOption("sms", "Send message") { vm.navigateTo(S40Screen.MessageCompose("SMS", c.phone)) })
                            }
                            add(ContextOption("add", "Add new contact") { vm.navigateTo(S40Screen.ContactEdit()) })
                            if (c != null) {
                                add(ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) })
                                add(ContextOption("copy", "Copy to ${if (c.storage == "Phone") "SIM" else "Phone"}") { vm.copyContactToOtherStorage(c) })
                                add(ContextOption("del", "Delete") {
                                    vm.showDialog(S40Dialog("Delete contact", "Delete ${c.name}?", isConfirm = true, onConfirm = {
                                        vm.deleteContact(c)
                                    }))
                                })
                            }
                            if (contactSearch.isNotEmpty()) {
                                add(ContextOption("clr_search", "Clear search") { vm.setContactSearch("") })
                            }
                            add(ContextOption("groups", "Caller groups") { vm.navigateTo(S40Screen.ContactGroups) })
                            add(ContextOption("speed", "Speed dials") { vm.navigateTo(S40Screen.SpeedDial) })
                            add(ContextOption("mycard", "My business card") { vm.navigateTo(S40Screen.BusinessCard) })
                            add(ContextOption("mem", "Memory status") { vm.navigateTo(S40Screen.ContactMemory) })
                        }
                    )
                } else {
                    if (c != null) vm.navigateTo(S40Screen.ContactDetail(c.id))
                    else vm.navigateTo(S40Screen.ContactEdit())
                }
            }
            is S40Screen.ContactDetail -> {
                val c = contacts.find { it.id == s.contactId }
                if (c != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("call", "Call") { vm.placeCall(c.phone, c.name) },
                                ContextOption("sms", "Send message") { vm.navigateTo(S40Screen.MessageCompose("SMS", c.phone)) },
                                ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) },
                                ContextOption("copy", "Copy to ${if (c.storage == "Phone") "SIM" else "Phone"}") { vm.copyContactToOtherStorage(c) },
                                ContextOption("del", "Delete") {
                                    vm.showDialog(S40Dialog("Delete contact", "Delete ${c.name}?", isConfirm = true, onConfirm = {
                                        vm.deleteContact(c)
                                    }))
                                }
                            )
                        )
                    } else {
                        vm.placeCall(c.phone, c.name)
                    }
                }
            }
            is S40Screen.CallRegisterHome -> {
                val targets = listOf(
                    S40Screen.CallLogList("MISSED"), S40Screen.CallLogList("RECEIVED"), S40Screen.CallLogList("DIALLED"),
                    S40Screen.CallTimers, S40Screen.DataCounters, S40Screen.MessageLog, S40Screen.PositioningLog
                )
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open") { targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.let { vm.navigateTo(it) } },
                            ContextOption("clear", "Clear log lists") { vm.clearCallLogs(null) }
                        )
                    )
                } else {
                    targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.let { vm.navigateTo(it) }
                }
            }
            is S40Screen.SettingsHome -> {
                val targets = listOf<() -> Unit>(
                    { vm.navigateTo(S40Screen.ProfilesList) },
                    { vm.navigateTo(S40Screen.TonesSettings) },
                    { vm.navigateTo(S40Screen.DisplaySettings) },
                    { vm.navigateTo(S40Screen.DateTimeSettings) },
                    { vm.navigateTo(S40Screen.ShortcutsSettings) },
                    { vm.navigateTo(S40Screen.DualSimSettings) },
                    { vm.navigateTo(S40Screen.ConnectivitySettings) },
                    { vm.navigateTo(S40Screen.CallSettings) },
                    { vm.navigateTo(S40Screen.PhoneSettings) },
                    { vm.navigateTo(S40Screen.EnhancementsSettings) },
                    { vm.navigateTo(S40Screen.ConfigSettings) },
                    { vm.navigateTo(S40Screen.SecuritySettings) },
                    { vm.navigateTo(S40Screen.AccessibilitySettings) },
                    { vm.navigateTo(S40Screen.PermissionManagerScreen) },
                    { vm.navigateTo(S40Screen.BootSettings) },
                    { vm.navigateTo(S40Screen.SimServices) },
                    { vm.navigateTo(S40Screen.SoftwareUpdate) },
                    { vm.navigateTo(S40Screen.MemoryStatus) },
                    { vm.navigateTo(S40Screen.DeviceInfo) },
                    { vm.navigateTo(S40Screen.RestoreFactory) }
                )
                targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.invoke()
            }
            is S40Screen.ConnectivitySettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.navigateTo(S40Screen.BluetoothManager)
                    1 -> vm.navigateTo(S40Screen.WifiHotspot)
                    2 -> vm.setSetting("mobile_data_enabled", (!settings.mobileDataEnabled).toString())
                    3 -> vm.setSetting("packet_data_conn", if (settings.packetDataConn == "When needed") "Always online" else "When needed")
                    4 -> {
                        val modes = listOf("Ask on connection", "Nokia suite", "Mass storage")
                        vm.setSetting("usb_mode", modes[(modes.indexOf(settings.usbMode) + 1) % modes.size])
                    }
                    5 -> vm.setSetting("signal_bars", ((settings.signalBars + 1) % 5).toString())
                }
            }
            is S40Screen.WifiHotspot -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("toggle", if (settings.wifiHotspotOn) "Turn off" else "Turn on") { vm.toggleWifiHotspot() },
                            ContextOption("sec", "Security: ${settings.wifiHotspotSecurity}") { vm.cycleHotspotSecurity() },
                            ContextOption("ssid", "Edit network name") {
                                vm.showDialog(S40Dialog("Network name", "Hotspot SSID:", isInput = true, inputLabel = "SSID", inputInitial = settings.wifiHotspotSsid, onConfirmText = {
                                    vm.setSetting("wifi_hotspot_ssid", it)
                                }))
                            },
                            ContextOption("pw", "Edit password") {
                                vm.showDialog(S40Dialog("Password", "Min. 8 chars:", isInput = true, inputLabel = "Password", inputInitial = settings.wifiHotspotPassword, onConfirmText = {
                                    vm.setSetting("wifi_hotspot_password", it)
                                }))
                            }
                        )
                    )
                } else {
                    vm.toggleWifiHotspot()
                }
            }
            is S40Screen.CameraApp -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("cap", "Capture photo") { vm.triggerCameraCapture() },
                            ContextOption("video", "Switch to Video") { vm.replaceTopScreen(S40Screen.VideoRecorder) },
                            ContextOption("timer", "Self-timer: ${if (media.cameraTimerSec == 0) "Off" else "${media.cameraTimerSec}s"}") { vm.cycleCameraTimer() },
                            ContextOption("qual", "Quality: ${media.cameraQuality}") { vm.cycleCameraQuality() },
                            ContextOption("size", "Image size: ${media.cameraSize.substringBefore(" ")}") { vm.cycleCameraSize() },
                            ContextOption("eff", "Effect: ${media.cameraFilter}") { vm.cycleCameraFilter() },
                            ContextOption("wb", "White balance: ${media.cameraWhiteBalance}") { vm.cycleCameraWhiteBalance() },
                            ContextOption("night", "Night mode: ${if (media.cameraNightMode) "On" else "Off"}") { vm.toggleCameraNightMode() },
                            ContextOption("snd", "Camera sounds: ${if (media.cameraSounds) "On" else "Off"}") { vm.toggleCameraSounds() },
                            ContextOption("gal", "Go to Gallery") { vm.navigateTo(S40Screen.GalleryFolder("Images")) }
                        )
                    )
                } else {
                    vm.triggerCameraCapture()
                }
            }
            is S40Screen.VideoRecorder -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("rec", if (media.videoRecording) "Stop & save" else "Start recording") { vm.toggleVideoRecord() },
                            ContextOption("cam", "Switch to Camera") { vm.replaceTopScreen(S40Screen.CameraApp) },
                            ContextOption("night", "Night mode: ${if (media.cameraNightMode) "On" else "Off"}") { vm.toggleCameraNightMode() },
                            ContextOption("gal", "Go to Videos") { vm.navigateTo(S40Screen.GalleryFolder("Videos")) }
                        )
                    )
                } else {
                    vm.toggleVideoRecord()
                }
            }
            is S40Screen.MusicPlayer -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("play", if (media.isPlaying) "Pause" else "Play") { vm.toggleMusicPlay() },
                            ContextOption("next", "Next track") { vm.nextMusicTrack(+1) },
                            ContextOption("prev", "Previous track") { vm.nextMusicTrack(-1) },
                            ContextOption("imp", "Import audio") { launchPicker(S40PickKind.AUDIO, folder = "Music") },
                            ContextOption("eq", "Equalizer") { vm.navigateTo(S40Screen.EqualizerSettings) },
                            ContextOption("files", "Music folder") { vm.navigateTo(S40Screen.FileManagerFolder("Music")) }
                        )
                    )
                } else {
                    vm.toggleMusicPlay()
                }
            }
            is S40Screen.FmRadio -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("play", if (media.fmPlaying) "Turn off" else "Turn on") { vm.toggleFmRadio() },
                            ContextOption("fwd", "Seek forward (+0.5)") { vm.tuneFm(+0.5f) },
                            ContextOption("back", "Seek back (-0.5)") { vm.tuneFm(-0.5f) },
                            ContextOption("save", "Save station") { vm.saveFmPreset() },
                            ContextOption("spk", if (media.fmLoudspeaker) "Headset audio" else "Loudspeaker") { vm.toggleFmLoudspeaker() }
                        )
                    )
                } else {
                    vm.toggleFmRadio()
                }
            }
            is S40Screen.VoiceRecorder -> vm.toggleVoiceRecord()
            is S40Screen.Stopwatch -> if (isLeftSoft) vm.lapStopwatch() else vm.toggleStopwatch()
            is S40Screen.CountdownTimer -> vm.toggleTimer()
            is S40Screen.MessageRead -> {
                val msg = messages.find { it.id == s.messageId }
                if (msg != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("reply", "Reply") { vm.navigateTo(S40Screen.MessageCompose("SMS", msg.senderOrRecipient)) },
                                ContextOption("copy_msg", "Copy message") {
                                    val res = com.example.platform.NokiaClipboard.copyText(msg.body)
                                    vm.showToast(if (res.isSuccess) "Copied" else res.message, 900L)
                                },
                                ContextOption("share_msg", "Share message") {
                                    val res = com.example.platform.NokiaShare.shareText(msg.body, msg.senderOrRecipient)
                                    vm.showToast(res.message, 1000L)
                                },
                                ContextOption("del", "Delete") { vm.deleteMessage(msg); vm.navigateBack() }
                            )
                        )
                    } else {
                        vm.navigateTo(S40Screen.MessageCompose("SMS", msg.senderOrRecipient))
                    }
                }
            }
            is S40Screen.MessageCompose -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("send", "Send") { vm.sendComposedMessage(s) })
                            add(ContextOption("rcpt", "Add recipient") { vm.navigateTo(S40Screen.MessageSendTo(s.type)) })
                            add(ContextOption("att", "Attach file") {
                                launchPicker(S40PickKind.ALL) { imported ->
                                    val tag = "[${imported.name} (${FileStorageEngine.formatSize(imported.sizeKb)})]"
                                    val current = vm.bodyEditorState.value.text
                                    val updated = if (current.isBlank()) tag else "$current\n$tag"
                                    vm.setTextBuffer(updated)
                                    vm.showToast("Attached ${imported.name}")
                                }
                            })
                            add(ContextOption("att_img", "Attach photo / video") {
                                launchPicker(S40PickKind.MEDIA, folder = "Images") { imported ->
                                    val tag = "[${imported.name} (${FileStorageEngine.formatSize(imported.sizeKb)})]"
                                    val current = vm.bodyEditorState.value.text
                                    val updated = if (current.isBlank()) tag else "$current\n$tag"
                                    vm.setTextBuffer(updated)
                                    vm.showToast("Attached ${imported.name}")
                                }
                            })
                            add(ContextOption("save", "Save") { vm.saveMessageToSaved(s.type) })
                            add(ContextOption("draft", "Save to Drafts") { vm.saveMessageAsDraft(s.type) })
                            add(ContextOption("tpl", "Insert template") { vm.navigateTo(S40Screen.MessageTemplates) })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                        }
                    )
                } else vm.sendComposedMessage(s)
            }
            is S40Screen.MessageSendTo -> {
                val safeIdx = selectedIndex.coerceIn(0, contacts.size)
                val openNumberInput: () -> Unit = {
                    vm.showDialog(
                        S40Dialog(
                            title = "Enter number",
                            message = "Recipient phone number:",
                            isInput = true,
                            inputLabel = "Number",
                            inputInitial = composeRec,
                            onConfirmText = { entered ->
                                vm.sendMessageToRecipient(s.type, entered, popTwice = true)
                            }
                        )
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (safeIdx == 0) {
                                add(ContextOption("num", "Enter number", openNumberInput))
                            } else {
                                val c = contacts.getOrNull(safeIdx - 1)
                                if (c != null) {
                                    add(ContextOption("send", "Send to ${c.name}") {
                                        vm.sendMessageToRecipient(s.type, c.phone, popTwice = true)
                                    })
                                    add(ContextOption("pick", "Use number only") {
                                        vm.setComposeRecipient(c.phone)
                                        vm.navigateBack()
                                    })
                                }
                                add(ContextOption("num", "Enter number", openNumberInput))
                            }
                        }
                    )
                } else {
                    if (safeIdx == 0) {
                        openNumberInput()
                    } else {
                        contacts.getOrNull(safeIdx - 1)?.let { c ->
                            vm.sendMessageToRecipient(s.type, c.phone, popTwice = true)
                        }
                    }
                }
            }
            is S40Screen.NoteEdit -> {
                val ex = notes.find { it.id == s.noteId }
                val saveCurrentNote = {
                    val bodyText = bodyEditorState.text
                    vm.saveNote(
                        (ex ?: com.example.data.NoteEntity(title = "Note", body = bodyText))
                            .copy(body = bodyText, updatedAt = System.currentTimeMillis())
                    )
                    vm.navigateBack()
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("save", "Save") { saveCurrentNote() })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                            if (ex != null) {
                                add(ContextOption("del_note", "Delete note") {
                                    vm.deleteNote(ex)
                                    vm.navigateBack()
                                })
                            }
                        }
                    )
                } else {
                    saveCurrentNote()
                }
            }
            is S40Screen.GalleryHome -> {
                val mediaItems = files.filter { it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" }
                val f = mediaItems.getOrNull(selectedIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (f != null) {
                                add(ContextOption("open", "Open") { vm.navigateTo(S40Screen.FileDetail(f.id)) })
                            }
                            add(ContextOption("cam", "Camera") { vm.navigateTo(S40Screen.CameraApp) })
                            add(ContextOption("imp_img", "Import photo") { launchPicker(S40PickKind.IMAGE, folder = "Images") })
                            add(ContextOption("imp_vid", "Import video") { launchPicker(S40PickKind.VIDEO, folder = "Videos") })
                            add(ContextOption("imp_media", "Import photo/video") { launchPicker(S40PickKind.MEDIA) })
                            add(ContextOption("files", "Open Files") { vm.navigateTo(S40Screen.FileManagerHome) })
                            if (f != null) {
                                add(ContextOption("det", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            f.name,
                                            "Folder: ${f.folder}\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\n${f.contentText}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") { vm.deleteFile(f) })
                            }
                        }
                    )
                } else {
                    f?.let { vm.navigateTo(S40Screen.FileDetail(it.id)) }
                }
            }
            is S40Screen.FileManagerHome -> {
                val folder = FileStorageEngine.FOLDERS[selectedIndex.coerceIn(0, FileStorageEngine.FOLDERS.lastIndex)]
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open") { vm.navigateTo(S40Screen.FileManagerFolder(folder)) },
                            ContextOption("imp", "Import any file") { launchPicker(S40PickKind.ALL) },
                            ContextOption("imp_media", "Import photo/video") { launchPicker(S40PickKind.MEDIA) },
                            ContextOption("imp_aud", "Import audio") { launchPicker(S40PickKind.AUDIO, folder = "Music") },
                            ContextOption("imp_doc", "Import document") { launchPicker(S40PickKind.DOCUMENT, folder = "Others") },
                            ContextOption("impjar", "Install .jar / .jad") {
                                launchPicker(S40PickKind.JAVA_APP, folder = "Apps", autoInstallJar = true)
                            },
                            ContextOption("mem", "Memory status") {
                                val usedKb = (FileStorageEngine.totalUsedBytes(context) / 1024L).toInt()
                                vm.showDialog(
                                    S40Dialog(
                                        "Memory status",
                                        "Used: ${FileStorageEngine.formatSize(usedKb)}\nFiles: ${files.size}\nApps: ${j2meApps.size}"
                                    )
                                )
                            }
                        )
                    )
                } else {
                    vm.navigateTo(S40Screen.FileManagerFolder(folder))
                }
            }
            is S40Screen.FileManagerFolder, is S40Screen.GalleryFolder -> {
                val folderName = when (s) {
                    is S40Screen.FileManagerFolder -> s.folder
                    is S40Screen.GalleryFolder -> s.folder
                    else -> "Others"
                }
                val list = files.filter { it.folder == folderName }
                val f = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                val isJar = f?.name?.endsWith(".jar", ignoreCase = true) == true
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (f != null && isJar) {
                                add(ContextOption("inst", "Install app / game") { vm.installJarFile(f) })
                            }
                            if (f != null) {
                                add(ContextOption("open", if (isJar) "View manifest" else "Open") { vm.navigateTo(S40Screen.FileDetail(f.id)) })
                            }
                            when (folderName) {
                                "Apps" -> add(ContextOption("imp_jar", "Pick .jar / .jad") {
                                    launchPicker(S40PickKind.JAVA_APP, folder = "Apps", autoInstallJar = true)
                                })
                                "Images", "Graphics" -> add(ContextOption("imp_img", "Import photo") {
                                    launchPicker(S40PickKind.IMAGE, folder = folderName)
                                })
                                "Videos" -> add(ContextOption("imp_vid", "Import video") {
                                    launchPicker(S40PickKind.VIDEO, folder = "Videos")
                                })
                                "Music", "Tones" -> add(ContextOption("imp_aud", "Import audio") {
                                    launchPicker(S40PickKind.AUDIO, folder = folderName)
                                })
                                else -> add(ContextOption("imp", "Import file") {
                                    launchPicker(S40PickKind.ALL, folder = folderName)
                                })
                            }
                            if (folderName != "Others") {
                                add(ContextOption("imp_any", "Import any file") {
                                    launchPicker(S40PickKind.ALL, folder = folderName)
                                })
                            }
                            if (folderName == "Images") {
                                add(ContextOption("cam", "Camera") { vm.navigateTo(S40Screen.CameraApp) })
                            }
                            if (f != null) {
                                add(ContextOption("ren", "Rename") {
                                    vm.showDialog(
                                        S40Dialog("Rename", "", isInput = true, inputLabel = "Name", inputInitial = f.name, onConfirmText = {
                                            if (it.isNotBlank()) vm.renameFile(f, it.trim())
                                        })
                                    )
                                })
                                add(ContextOption("copy", "Copy") { vm.copyFile(f) })
                                add(ContextOption("det", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            f.name,
                                            "Folder: ${FileStorageEngine.folderDisplayName(f.folder)}\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\nType: ${f.mimeType}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") { vm.deleteFile(f) })
                            }
                        }
                    )
                } else {
                    if (f != null) {
                        if (isJar) vm.installJarFile(f) else vm.navigateTo(S40Screen.FileDetail(f.id))
                    }
                }
            }
            is S40Screen.FileDetail -> {
                val f = files.find { it.id == s.fileId }
                if (f != null && isLeftSoft) {
                    val isImage = f.folder == "Images" || f.folder == "Graphics" || f.folder == "Themes" || f.mimeType.startsWith("image/")
                    val isJar = f.name.endsWith(".jar", ignoreCase = true)
                    vm.setContextMenu(
                        buildList {
                            if (isJar) {
                                add(ContextOption("inst", "Install app / game") { vm.installJarFile(f) })
                            }
                            if (isImage) {
                                add(ContextOption("zi", "Zoom in") { vm.zoomViewerStep(true) })
                                add(ContextOption("zo", "Zoom out") { vm.zoomViewerStep(false) })
                                add(ContextOption("zr", "Reset zoom") { vm.resetViewer() })
                                add(ContextOption("rot", "Rotate 90°") { vm.rotateViewer() })
                                if (f.resourceKey.isNotEmpty() && f.resourceKey != "camera_vga_black" && !FileStorageEngine.isRealFilePath(f.resourceKey)) {
                                    add(ContextOption("wp", "Set as wallpaper") {
                                        vm.setSetting("wallpaper", f.resourceKey)
                                        vm.showToast("Wallpaper updated")
                                    })
                                }
                            }
                            add(ContextOption("copy", "Copy") { vm.copyFile(f) })
                            add(ContextOption("det", "Details") {
                                vm.showDialog(
                                    S40Dialog(
                                        f.name,
                                        "Folder: ${FileStorageEngine.folderDisplayName(f.folder)}\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\n${f.contentText}"
                                    )
                                )
                            })
                            add(ContextOption("del", "Delete") {
                                vm.deleteFile(f)
                                vm.navigateBack()
                            })
                        }
                    )
                }
            }
            is S40Screen.MediaHome -> {
                val targets = listOf(S40Screen.CameraApp, S40Screen.VideoRecorder, S40Screen.MusicPlayer, S40Screen.EqualizerSettings, S40Screen.FmRadio, S40Screen.VoiceRecorder)
                vm.navigateTo(targets[selectedIndex.coerceIn(0, targets.lastIndex)])
            }
            is S40Screen.OrganiserHome -> {
                val idx = selectedIndex.coerceIn(0, 7)
                if (idx == 7) {
                    vm.toggleFlashlight()
                } else {
                    val targets = listOf(S40Screen.AlarmClock, S40Screen.CalendarMonth, S40Screen.ToDoList, S40Screen.NotesList, S40Screen.Calculator, S40Screen.CountdownTimer, S40Screen.Stopwatch)
                    vm.navigateTo(targets[idx])
                }
            }
            is S40Screen.ApplicationsHome, is S40Screen.AppCategory -> {
                val app = j2meApps.getOrNull(selectedIndex.coerceIn(0, (j2meApps.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (app != null) {
                                val permsCount = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app.jadMeta).size
                                add(ContextOption("open", "Open") { vm.navigateTo(S40Screen.J2meRunner(app.id)) })
                                add(ContextOption("perms", "Permissions") { vm.navigateTo(S40Screen.AppPermissionDetail(app.id)) })
                                add(ContextOption("details", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            app.name,
                                            "Version: ${app.version}\nVendor: ${app.vendor}\nSize: ${app.sizeKb} KB\nFile: ${app.jarName}\nPermissions: $permsCount"
                                        )
                                    )
                                })
                                add(ContextOption("uninstall", "Uninstall") {
                                    vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                        vm.uninstallApp(app)
                                    }))
                                })
                            }
                            add(ContextOption("pick_jar", "Install .jar / .jad") {
                                launchPicker(S40PickKind.JAVA_APP, folder = "Apps", autoInstallJar = true)
                            })
                            add(ContextOption("files", "Install from Files") { vm.navigateTo(S40Screen.FileManagerFolder("Apps")) })
                        }
                    )
                } else {
                    app?.let { vm.navigateTo(S40Screen.J2meRunner(it.id)) }
                }
            }
            is S40Screen.PermissionManagerScreen -> {
                val app = j2meApps.getOrNull(selectedIndex.coerceIn(0, (j2meApps.size - 1).coerceAtLeast(0)))
                app?.let { vm.navigateTo(S40Screen.AppPermissionDetail(it.id)) }
            }
            is S40Screen.WebHome -> {
                val targets = listOf<() -> Unit>(
                    { vm.openBrowserAddressBar("") },
                    { vm.navigateTo(S40Screen.WebBrowserView(settings.browserHome)) },
                    { vm.navigateTo(S40Screen.BookmarksList("Bookmarks")) },
                    { vm.navigateTo(S40Screen.BookmarksList("History")) },
                    { vm.navigateTo(S40Screen.BrowserDownloads) },
                    { vm.navigateTo(S40Screen.BrowserTabs) },
                    { vm.navigateTo(S40Screen.BrowserSettings) },
                    { vm.clearBrowsingData() }
                )
                targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.invoke()
            }
            is S40Screen.BrowserAddressBar -> {
                val q = browserAddressEditor.text.trim().lowercase(Locale.US)
                val suggestions = bookmarks.filter {
                    q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
                }.distinctBy { it.url }.take(6)
                val pickedUrl = suggestions.getOrNull(selectedIndex.coerceIn(0, (suggestions.size - 1).coerceAtLeast(0)))?.url
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("go", "Go / Search") {
                                val typed = browserAddressEditor.text.trim()
                                val target = if (typed.isNotEmpty()) typed else (pickedUrl ?: settings.browserHome)
                                vm.submitBrowserAddress(target)
                            })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                            add(ContextOption("mode", "Mode: ${browserAddressEditor.inputMode.badge}") {
                                vm.setBrowserAddressInputMode(browserAddressEditor.inputMode.next())
                            })
                            add(ContextOption("home", "Open Home") { vm.submitBrowserAddress(settings.browserHome) })
                            add(ContextOption("clr", "Clear text") { vm.clearBrowserAddressEditor() })
                            add(ContextOption("back", "Cancel") { vm.navigateBack() })
                        }
                    )
                } else {
                    val typed = browserAddressEditor.text.trim()
                    val target = if (typed.isNotEmpty()) typed else (pickedUrl ?: settings.browserHome)
                    vm.submitBrowserAddress(target)
                }
            }
            is S40Screen.WebBrowserView -> {
                if (isLeftSoft) {
                    val activeLinkHref = browserPointerState.hoveredHref
                        .ifBlank { browserSelectionState.focusedLinkHref }
                        .ifBlank { browserFocusHighlight.href }
                    val activeLinkLabel = browserPointerState.hoveredLabel
                        .ifBlank { browserFocusHighlight.label }
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("go", "Go to address (0)") { vm.openBrowserAddressBar("") })
                            add(
                                ContextOption(
                                    "ptr_mode",
                                    if (browserPointerState.isVisible) "Pointer mode: On" else "Pointer mode: Off"
                                ) { vm.toggleBrowserPointerMode() }
                            )
                            if (activeLinkHref.isNotBlank()) {
                                add(ContextOption("copy_link", "Copy Link") { vm.requestBrowserCopyUrl(activeLinkHref) })
                                add(ContextOption("share_link", "Share Link") { vm.requestBrowserShareUrl(activeLinkHref, activeLinkLabel.ifBlank { "Link" }) })
                            }
                            add(ContextOption("copy_url", "Copy Page URL") { vm.requestBrowserCopyUrl(browserUrl) })
                            add(ContextOption("share_url", "Share Page URL") {
                                vm.requestBrowserShareUrl(browserUrl, browserPageInfo.title.ifBlank { "Webpage" })
                            })
                            add(ContextOption("copy_sel", "Copy Selected Text") { vm.requestBrowserCopySelectedText() })
                            add(ContextOption("share_sel", "Share Selected Text") { vm.requestBrowserShareSelectedText() })
                            if (com.example.platform.NokiaClipboard.hasText()) {
                                add(ContextOption("paste_page", "Paste") { vm.requestBrowserPasteIntoPage() })
                            }
                            if (browserPageInfo.isLoading) {
                                add(ContextOption("stop", "Stop loading") { vm.triggerBrowserStop() })
                            } else {
                                add(ContextOption("reload", "Reload page") { vm.triggerBrowserReload() })
                            }
                            add(ContextOption("back", "Back page") { vm.triggerBrowserBack() })
                            add(ContextOption("fwd", "Forward page") { vm.triggerBrowserForward() })
                            add(ContextOption("home", "Home (1)") { vm.setBrowserUrl(settings.browserHome) })
                            add(ContextOption("newtab", "New tab") { vm.openNewBrowserTab(settings.browserHome) })
                            add(ContextOption("tabs", "Tabs (${browserTabs.size})") { vm.navigateTo(S40Screen.BrowserTabs) })
                            add(ContextOption("bm", "Add bookmark") { vm.addBookmark(browserPageInfo.title.ifBlank { "Saved page" }, browserUrl) })
                            add(ContextOption("save", "Save page") { vm.savePageBookmark(browserUrl) })
                            add(ContextOption("bms", "Bookmarks (3)") { vm.navigateTo(S40Screen.BookmarksList("Bookmarks")) })
                            add(ContextOption("hist", "History") { vm.navigateTo(S40Screen.BookmarksList("History")) })
                            add(ContextOption("dl", "Downloads (${browserDownloads.size})") { vm.navigateTo(S40Screen.BrowserDownloads) })
                            add(ContextOption("info", "Page info & TLS") { vm.navigateTo(S40Screen.BrowserPageInfo) })
                            add(ContextOption("zin", "Zoom + (#)") { vm.adjustBrowserZoom(+15) })
                            add(ContextOption("zout", "Zoom - (*)") { vm.adjustBrowserZoom(-15) })
                            add(ContextOption("clr", "Clear history & cookies") { vm.clearBrowsingData() })
                            add(ContextOption("sett", "Browser settings") { vm.navigateTo(S40Screen.BrowserSettings) })
                            add(ContextOption("open_ext", "Open in ${com.example.engine.BrowserEnvironment.defaultBrowserLabel(context)}") {
                                if (!com.example.engine.BrowserEnvironment.openInSystemBrowser(context, browserUrl)) {
                                    vm.showToast("No external browser found")
                                }
                            })
                        }
                    )
                }
            }
            is S40Screen.BookmarksList -> {
                val list = bookmarks.filter { it.folder == s.folder }
                val b = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                if (isLeftSoft && b != null) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open page") { vm.navigateTo(S40Screen.WebBrowserView(b.url)) },
                            ContextOption("del", "Delete") { vm.deleteBookmark(b) }
                        )
                    )
                } else {
                    b?.let { vm.navigateTo(S40Screen.WebBrowserView(it.url)) }
                }
            }
            is S40Screen.BrowserDownloads -> {
                val dl = browserDownloads.getOrNull(selectedIndex.coerceIn(0, (browserDownloads.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (dl != null) {
                                add(ContextOption("open", "Open source URL") { vm.navigateTo(S40Screen.WebBrowserView(dl.url)) })
                                add(ContextOption("del", "Remove entry") { vm.deleteBrowserDownload(dl) })
                            }
                            if (browserDownloads.isNotEmpty()) {
                                add(ContextOption("clr", "Clear downloads") { vm.clearBrowserDownloads() })
                            }
                            add(ContextOption("addr", "Go to address") { vm.openBrowserAddressBar("") })
                        }
                    )
                } else {
                    dl?.let { vm.navigateTo(S40Screen.WebBrowserView(it.url)) }
                }
            }
            is S40Screen.BrowserTabs -> {
                val tab = browserTabs.getOrNull(selectedIndex.coerceIn(0, (browserTabs.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (tab != null) {
                                add(ContextOption("sw", "Switch to tab") { vm.switchBrowserTab(tab.tabId) })
                            }
                            add(ContextOption("new", "New tab") { vm.openNewBrowserTab(settings.browserHome) })
                            if (tab != null && browserTabs.size > 1) {
                                add(ContextOption("close", "Close tab") { vm.closeBrowserTab(tab.tabId) })
                            }
                            add(ContextOption("info", "Memory policy") { vm.showToast(NokiaBrowserFacade.memoryPolicySummary()) })
                        }
                    )
                } else {
                    tab?.let { vm.switchBrowserTab(it.tabId) }
                }
            }
            is S40Screen.GoToShortcuts -> {
                val ids = listOf("create_sms", "contacts", "alarms", "calculator", "camera", "music", "radio", "notes", "bluetooth", "profiles", "browser", "flashlight")
                ids.getOrNull(selectedIndex.coerceIn(0, ids.lastIndex))?.let { vm.openShortcut(it) }
            }
            is S40Screen.ProfilesList -> {
                val all = S40ProfileId.entries
                val prof = all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex))
                if (prof != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("activate", "Activate") {
                                    vm.setSetting("active_profile", prof.id)
                                    vm.showToast("${prof.displayName} activated")
                                },
                                ContextOption("personalise", "Personalise") {
                                    vm.navigateTo(S40Screen.ProfileEdit(prof.id))
                                },
                                ContextOption("reset", "Reset") {
                                    vm.showDialog(
                                        S40Dialog(
                                            "Reset profile",
                                            "Reset ${prof.displayName} to defaults?",
                                            isConfirm = true,
                                            onConfirm = { vm.resetProfileToDefaults(prof) }
                                        )
                                    )
                                }
                            )
                        )
                    } else {
                        vm.setSetting("active_profile", prof.id)
                        vm.showToast("${prof.displayName} activated")
                    }
                }
            }
            is S40Screen.ThemePicker -> {
                val all = com.example.model.S40ThemePreset.entries
                val t = all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex))
                if (t != null) {
                    vm.setSetting("theme", t.id)
                    vm.showToast("${t.displayName} applied")
                }
            }
            is S40Screen.WallpaperPicker -> {
                val all = com.example.model.S40Wallpaper.entries
                val w = all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (w != null) {
                                add(ContextOption("apply", "Apply ${w.displayName}") {
                                    vm.setSetting("wallpaper", w.id)
                                    vm.showToast("${w.displayName} applied")
                                })
                            }
                            add(ContextOption("imp_photo", "Import photo to Gallery") {
                                launchPicker(S40PickKind.IMAGE, folder = "Images")
                            })
                        }
                    )
                } else if (w != null) {
                    vm.setSetting("wallpaper", w.id)
                    vm.showToast("${w.displayName} applied")
                }
            }
            is S40Screen.BrowserSettings -> {
                when (selectedIndex.coerceIn(0, 9)) {
                    0 -> vm.setSetting("browser_js", (!settings.browserJs).toString())
                    1 -> vm.setSetting("browser_images", (!settings.browserImages).toString())
                    2 -> vm.setSetting("browser_cookies", (!settings.browserCookiesEnabled).toString())
                    3 -> vm.setSetting("browser_low_ram", (!settings.browserLowRamMode).toString())
                    4 -> {
                        val steps = listOf(85, 100, 115, 130, 150)
                        val next = steps[(steps.indexOf(settings.browserZoomPercent) + 1) % steps.size]
                        vm.setSetting("browser_zoom", next.toString())
                    }
                    5 -> {
                        val steps = listOf(85, 100, 115, 130)
                        val next = steps[(steps.indexOf(settings.browserTextScalePercent) + 1) % steps.size]
                        vm.setSetting("browser_text_scale", next.toString())
                    }
                    6 -> {
                        val engines = listOf("Google", "DuckDuckGo", "Wikipedia")
                        val next = engines[(engines.indexOf(settings.browserSearchEngine) + 1) % engines.size]
                        vm.setSetting("browser_search_engine", next)
                    }
                    7 -> vm.showDialog(S40Dialog("Home page", "Default HTTPS URL:", isInput = true, inputLabel = "URL", inputInitial = settings.browserHome, onConfirmText = {
                        vm.setSetting("browser_home", com.example.engine.BrowserEnvironment.normalizeHttpsUrl(it, settings.configTlsRequired))
                    }))
                    8 -> vm.showToast(NokiaBrowserFacade.engineDiagnosticSummary(context))
                    9 -> if (!com.example.engine.BrowserEnvironment.openInSystemBrowser(context, settings.browserHome)) {
                        vm.showToast("No external browser found")
                    }
                }
            }
            is S40Screen.J2meInstaller -> {
                val pkg = if (installablePackagePresets.isNotEmpty()) {
                    installablePackagePresets.getOrNull(selectedIndex.coerceIn(0, installablePackagePresets.lastIndex))
                } else null
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (pkg != null) {
                                add(ContextOption("inst_sel", "Install ${pkg.name}") {
                                    vm.installCustomJad(pkg.name, pkg.vendor, pkg.version, pkg.jad)
                                })
                            }
                            add(ContextOption("pick_file", "Pick .jar / .jad file") {
                                launchPicker(S40PickKind.JAVA_APP, folder = "Apps", autoInstallJar = true)
                            })
                            add(ContextOption("files_apps", "Open Files → Apps") {
                                vm.navigateTo(S40Screen.FileManagerFolder("Apps"))
                            })
                        }
                    )
                } else if (pkg != null) {
                    vm.installCustomJad(pkg.name, pkg.vendor, pkg.version, pkg.jad)
                }
            }
            is S40Screen.AppPermissionDetail -> {
                val app = j2meApps.find { it.id == s.appId }
                val perms = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
                val perm = if (perms.isNotEmpty()) perms.getOrNull(selectedIndex.coerceIn(0, perms.lastIndex)) else null
                if (perm != null) {
                    vm.cycleAppPermission(s.appId, app?.name ?: s.appId, perm)
                }
            }
            is S40Screen.TonesSettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> {
                        val list = com.example.engine.SoundEngine.RINGTONE_NAMES
                        val next = list[(list.indexOf(settings.effectiveRingtone).coerceAtLeast(0) + 1) % list.size]
                        vm.setSetting("ringtone", next)
                        vm.soundEngine.playRingtone(next, settings.effectiveRingVolume.coerceAtLeast(2), ringingType = settings.effectiveRingingType)
                    }
                    1 -> vm.setSetting("ring_volume", ((settings.effectiveRingVolume + 1) % 6).toString())
                    2 -> {
                        val types = com.example.engine.ProfileConfig.RINGING_TYPES
                        vm.setSetting("ringing_type", types[(types.indexOf(settings.effectiveRingingType).coerceAtLeast(0) + 1) % types.size])
                    }
                    3 -> vm.setSetting("vibrating_alert", (!settings.effectiveVibrate).toString())
                    4 -> {
                        val tones = com.example.engine.ProfileConfig.MESSAGE_TONES
                        val next = tones[(tones.indexOf(settings.effectiveMessageTone).coerceAtLeast(0) + 1) % tones.size]
                        vm.setSetting("message_tone", next)
                        if (next != "Silent") vm.soundEngine.playSmsAlert(false, settings.effectiveVibrate, next)
                    }
                    5 -> vm.setSetting("keypad_tone_level", ((settings.effectiveKeypadTone + 1) % 4).toString())
                    6 -> vm.setSetting("warning_tones", (!settings.effectiveWarningTones).toString())
                    7 -> vm.setSetting("haptic_feedback", (!settings.hapticFeedback).toString())
                }
            }
            is S40Screen.DisplaySettings -> {
                when (selectedIndex.coerceIn(0, 14)) {
                    0 -> vm.navigateTo(S40Screen.WallpaperPicker)
                    1 -> vm.navigateTo(S40Screen.ThemePicker)
                    2 -> vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                    3 -> vm.setSetting("active_standby", (!settings.activeStandby).toString())
                    4 -> {
                        val cols = listOf("white", "cyan", "black")
                        vm.setSetting("standby_font_color", cols[(cols.indexOf(settings.standbyFontColor) + 1) % cols.size])
                    }
                    5 -> {
                        val fs = listOf("Small", "Medium", "Large")
                        vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize) + 1) % fs.size])
                    }
                    6 -> vm.setSetting("show_nav_icons", (!settings.showNavKeyIcons).toString())
                    7 -> {
                        val nextBri = (settings.displayBrightness % 5) + 1
                        vm.setSetting("display_brightness", nextBri.toString())
                    }
                    8 -> {
                        val secs = listOf(15, 30, 60, 120)
                        val next = secs[(secs.indexOf(settings.backlightTimeoutSec).coerceAtLeast(0) + 1) % secs.size]
                        vm.setSetting("backlight_timeout_sec", next.toString())
                    }
                    9 -> {
                        val savers = listOf("Digital clock", "Analogue clock", "None")
                        vm.setSetting("screen_saver", savers[(savers.indexOf(settings.screenSaver).coerceAtLeast(0) + 1) % savers.size])
                    }
                    10 -> vm.setSetting("power_saver", (!settings.powerSaver).toString())
                    11 -> vm.setSetting("sleep_mode", (!settings.sleepMode).toString())
                    12 -> {
                        val curProf = com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile)
                        val nextProf = com.example.sdk.NokiaDisplayProfile.next(curProf)
                        vm.setSetting("display_res_profile", nextProf.id)
                    }
                    13 -> {
                        val curScale = com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode)
                        val nextScale = com.example.sdk.NokiaScaleMode.next(curScale)
                        vm.setSetting("game_scale_mode", nextScale.id)
                    }
                    14 -> vm.navigateTo(S40Screen.J2meRunner("native_sdk_preview"))
                }
            }
            is S40Screen.DateTimeSettings -> {
                when (selectedIndex.coerceIn(0, 4)) {
                    0 -> {
                        val curFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply {
                            timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                        }.format(java.util.Date(nowMillis))
                        vm.showDialog(S40Dialog("Set time", "Enter time (HH:mm):", isInput = true, inputLabel = "HH:mm", inputInitial = curFmt, onConfirmText = {
                            vm.setManualClockTime(it)
                        }))
                    }
                    1 -> vm.setSetting("time_24h", (!settings.time24h).toString())
                    2 -> {
                        val fmts = listOf("dd.MM.yyyy", "MM/dd/yyyy", "yyyy-MM-dd")
                        vm.setSetting("date_format", fmts[(fmts.indexOf(settings.dateFormat).coerceAtLeast(0) + 1) % fmts.size])
                    }
                    3 -> vm.setSetting("auto_time_update", (!settings.autoTimeUpdate).toString())
                    4 -> {
                        val next = timeZoneList[(timeZoneList.indexOf(settings.timeZone).coerceAtLeast(0) + 1) % timeZoneList.size]
                        vm.setSetting("time_zone", next)
                    }
                }
            }
            is S40Screen.ShortcutsSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.setSetting("left_soft_shortcut", leftSoftCycleIds[(leftSoftCycleIds.indexOf(settings.leftSoftShortcut).coerceAtLeast(0) + 1) % leftSoftCycleIds.size])
                    1 -> vm.setSetting("right_soft_shortcut", rightSoftCycleIds[(rightSoftCycleIds.indexOf(settings.rightSoftShortcut).coerceAtLeast(0) + 1) % rightSoftCycleIds.size])
                    2 -> vm.setSetting("up_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.upShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size])
                    3 -> vm.setSetting("down_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.downShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size])
                    4 -> vm.setSetting("left_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.leftShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size])
                    5 -> vm.setSetting("right_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.rightShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size])
                }
            }
            is S40Screen.DualSimSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> {
                        val modes = listOf("Dual SIM", "SIM 1 only", "SIM 2 only")
                        vm.setSetting("dual_sim_mode", modes[(modes.indexOf(settings.dualSimMode).coerceAtLeast(0) + 1) % modes.size])
                    }
                    1 -> vm.showDialog(S40Dialog("SIM 1 name", "Label for SIM 1:", isInput = true, inputLabel = "SIM 1", inputInitial = settings.sim1Name, onConfirmText = {
                        vm.setSetting("sim1_name", it.ifBlank { "SIM 1" })
                    }))
                    2 -> vm.showDialog(S40Dialog("SIM 2 name", "Label for SIM 2:", isInput = true, inputLabel = "SIM 2", inputInitial = settings.sim2Name, onConfirmText = {
                        vm.setSetting("sim2_name", it.ifBlank { "SIM 2" })
                    }))
                    3 -> {
                        val opts = listOf("Ask always", "SIM 1", "SIM 2")
                        vm.setSetting("default_call_sim", opts[(opts.indexOf(settings.defaultCallSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                    4 -> {
                        val opts = listOf("Ask always", "SIM 1", "SIM 2")
                        vm.setSetting("default_sms_sim", opts[(opts.indexOf(settings.defaultSmsSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                    5 -> {
                        val opts = listOf("SIM 1", "SIM 2")
                        vm.setSetting("default_data_sim", opts[(opts.indexOf(settings.defaultDataSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                }
            }
            is S40Screen.RestoreFactory -> {
                val resetAll = selectedIndex == 1
                vm.showDialog(S40Dialog("Security code", "Enter security code:", isInput = true, inputLabel = "Code (default 12345)", inputInitial = "", onConfirmText = { entered ->
                    if (entered == settings.securityCode) {
                        val msg = if (resetAll) "Erase all data and restore?" else "Restore settings only?"
                        vm.showDialog(S40Dialog("Restore factory sett.", msg, isConfirm = true, onConfirm = {
                            if (resetAll) vm.restoreFactoryAll() else vm.restoreFactorySettings()
                        }))
                    } else {
                                    vm.showToast("Wrong security code")
                                    vm.soundEngine.playWarningTone(settings.isSilent, settings.effectiveWarningTones)
                    }
                }))
            }
            is S40Screen.BluetoothManager -> {
                when (selectedIndex.coerceAtLeast(0)) {
                    0 -> vm.setSetting("bluetooth_on", (!settings.bluetoothOn).toString())
                    1 -> vm.setSetting("bluetooth_visible", (!settings.bluetoothVisible).toString())
                    2 -> vm.showDialog(S40Dialog("My phone's name", "Bluetooth device name:", isInput = true, inputLabel = "Name", inputInitial = settings.bluetoothName, onConfirmText = {
                        vm.setSetting("bluetooth_name", it.ifBlank { settings.modelProfile.displayName })
                    }))
                    else -> if (settings.bluetoothOn) {
                        btDevices.getOrNull(selectedIndex - 3)?.let { vm.toggleBluetoothDevicePair(it.name) }
                    }
                }
            }
            is S40Screen.CallSettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.setSetting("call_divert", (!settings.callDivert).toString())
                    1 -> vm.setSetting("call_waiting", (!settings.callWaiting).toString())
                    2 -> vm.setSetting("anykey_answer", (!settings.anykeyAnswer).toString())
                    3 -> vm.setSetting("auto_redial", (!settings.autoRedial).toString())
                    4 -> vm.setSetting("speed_dialing", (!settings.speedDialing).toString())
                    5 -> vm.setSetting("voice_clarity", (!settings.voiceClarity).toString())
                    6 -> vm.setSetting("summary_after_call", (!settings.summaryAfterCall).toString())
                    7 -> {
                        val opts = listOf("Network default", "Yes", "No")
                        vm.setSetting("caller_id", opts[(opts.indexOf(settings.callerId).coerceAtLeast(0) + 1) % opts.size])
                    }
                }
            }
            is S40Screen.PhoneSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.setSetting("language", nextLanguage(settings.language).code)
                    1 -> vm.setSetting("flight_mode", (!settings.flightMode).toString())
                    2 -> vm.setSetting("auto_keyguard", (!settings.autoKeyguard).toString())
                    3 -> vm.showDialog(S40Dialog("Welcome note", "Shown after boot:", isInput = true, inputLabel = "Note", inputInitial = settings.welcomeNote, onConfirmText = {
                        vm.setSetting("welcome_note", it)
                    }))
                    4 -> vm.showDialog(S40Dialog("Operator label", "Network label:", isInput = true, inputLabel = "Carrier", inputInitial = settings.operatorName, onConfirmText = {
                        vm.setSetting("operator_name", it)
                    }))
                    5 -> vm.setSetting("battery_saver", (!settings.batterySaver).toString())
                }
            }
            is S40Screen.EnhancementsSettings -> {
                when (selectedIndex.coerceIn(0, 2)) {
                    0 -> vm.setSetting("headset_auto_answer", (!settings.headsetAutoAnswer).toString())
                    1 -> vm.setSetting("charger_lights_on", (!settings.chargerLightsOn).toString())
                    2 -> vm.setSetting("loopset_connected", (!settings.loopsetConnected).toString())
                }
            }
            is S40Screen.ConfigSettings -> {
                when (selectedIndex.coerceIn(0, 4)) {
                    0 -> {
                        val cfgs = listOf("Nokia Personal", "Carrier Default", "Custom Profile")
                        vm.setSetting("config_default_name", cfgs[(cfgs.indexOf(settings.configDefaultName).coerceAtLeast(0) + 1) % cfgs.size])
                    }
                    1 -> vm.showDialog(S40Dialog("Access point", "Packet data APN:", isInput = true, inputLabel = "APN", inputInitial = settings.configApn, onConfirmText = {
                        vm.setSetting("config_apn", it.ifBlank { "internet" })
                    }))
                    2 -> {
                        val engines = listOf("Chromium WebView", "Nokia Proxy", "Lite Data")
                        vm.setSetting("config_preferred_browser", engines[(engines.indexOf(settings.configPreferredBrowser).coerceAtLeast(0) + 1) % engines.size])
                    }
                    3 -> vm.setSetting("config_tls_required", (!settings.configTlsRequired).toString())
                    4 -> vm.showToast("Configuration activated for all apps")
                }
            }
            is S40Screen.SecuritySettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.setSetting("pin_request", (!settings.pinRequest).toString())
                    1 -> vm.setSetting("call_barring", (!settings.callBarring).toString())
                    2 -> vm.setSetting("fixed_dialling", (!settings.fixedDialling).toString())
                    3 -> vm.setSetting("security_keyguard", (!settings.securityKeyguard).toString())
                    4 -> vm.showDialog(S40Dialog("SIM PIN code", "Enter new 4-digit SIM PIN:", isInput = true, inputLabel = "PIN", inputInitial = settings.simPinCode, onConfirmText = {
                        if (it.length in 4..8) {
                            vm.setSetting("sim_pin_code", it)
                            vm.showToast("SIM PIN updated")
                        } else {
                            vm.showToast("PIN must be 4-8 digits")
                        }
                    }))
                    5 -> vm.showDialog(S40Dialog("Security code", "Enter new code:", isInput = true, inputLabel = "Code", inputInitial = settings.securityCode, onConfirmText = {
                        if (it.length >= 4) {
                            vm.setSetting("security_code", it)
                            vm.showToast("Security code updated")
                        } else {
                            vm.showToast("Code too short")
                        }
                    }))
                }
            }
            is S40Screen.AccessibilitySettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.setSetting("a11y_high_contrast_focus", (!settings.a11yHighContrastFocus).toString())
                    1 -> vm.setSetting("a11y_selection_highlight", (!settings.a11ySelectionHighlight).toString())
                    2 -> {
                        val speeds = listOf(0.7f, 1.0f, 1.5f, 2.0f, 2.5f)
                        val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - settings.a11yPointerSpeed) < 0.08f }.coerceAtLeast(0)
                        vm.setSetting("a11y_pointer_speed", speeds[(curIdx + 1) % speeds.size].toString())
                    }
                    3 -> {
                        val fs = listOf("Small", "Medium", "Large")
                        vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize).coerceAtLeast(0) + 1) % fs.size])
                    }
                    4 -> {
                        val steps = listOf(300L, 420L, 600L, 800L)
                        val curIdx = steps.indexOf(settings.a11yLongPressMs).coerceAtLeast(0)
                        vm.setSetting("a11y_long_press_ms", steps[(curIdx + 1) % steps.size].toString())
                    }
                    5 -> {
                        val steps = listOf(80L, 140L, 200L, 260L)
                        val curIdx = steps.indexOf(settings.a11yKeyRepeatMs).coerceAtLeast(0)
                        vm.setSetting("a11y_key_repeat_ms", steps[(curIdx + 1) % steps.size].toString())
                    }
                    6 -> vm.setSetting("a11y_announcements", (!settings.a11yAnnouncements).toString())
                    7 -> vm.setSetting("a11y_tts_enabled", (!settings.a11yTtsEnabled).toString())
                }
            }
            is S40Screen.MessageSettings -> {
                when (selectedIndex.coerceIn(0, 3)) {
                    0 -> vm.setSetting("sms_delivery_reports", (!settings.smsDeliveryReports).toString())
                    1 -> vm.setSetting("predictive_text", (!settings.predictiveText).toString())
                    2 -> vm.showDialog(S40Dialog("SMS centre", "Enter service centre:", isInput = true, inputLabel = "SMSC", inputInitial = settings.smsCenter, onConfirmText = {
                        vm.setSetting("sms_center", it)
                    }))
                    else -> Unit
                }
            }
            is S40Screen.MessageTemplates -> {
                val templates = listOf(
                    "Please call me back.",
                    "I am running 10 minutes late.",
                    "I am in a meeting, will call later.",
                    "Thank you!",
                    "On my way!",
                    "Where are you?",
                    "Call you tonight."
                )
                templates.getOrNull(selectedIndex.coerceIn(0, templates.lastIndex))?.let {
                    vm.navigateTo(S40Screen.MessageCompose("SMS", initialBody = it))
                }
            }
            is S40Screen.BootSettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.setSetting("boot_style", nextBootStyle(settings.bootStyle).id)
                    1 -> vm.setSetting("fast_boot", (!settings.fastBootEnabled).toString())
                    2 -> vm.setSetting("crash_recovery", (!settings.crashRecoveryEnabled).toString())
                    3 -> vm.setSetting("boot_sound", (!settings.bootSoundEnabled).toString())
                    4 -> vm.setSetting("boot_skip", (!settings.bootSkipAllowed).toString())
                    5 -> vm.startBootSequence(forceRecovery = true)
                    6 -> vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
                    7 -> vm.startShutdownSequence()
                }
            }
            is S40Screen.CallTimers -> {
                if (selectedIndex == 3) vm.resetCallTimers()
            }
            is S40Screen.DataCounters -> {
                if (selectedIndex == 1) vm.resetPacketData()
            }
            is S40Screen.EqualizerSettings -> {
                val presets = listOf("Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost")
                if (selectedIndex in presets.indices) vm.setEqualizer(presets[selectedIndex])
                else if (selectedIndex == presets.size) vm.toggleStereoWidening()
            }
            is S40Screen.ProfileEdit -> {
                if (isLeftSoft) {
                    vm.saveProfileDraft()
                } else {
                    val prof = S40ProfileId.fromId(s.profileId)
                    val curCfg = profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)
                    when (selectedIndex.coerceIn(0, 6)) {
                        0 -> {
                            val list = com.example.engine.SoundEngine.RINGTONE_NAMES
                            val next = list[(list.indexOf(curCfg.ringtone).coerceAtLeast(0) + 1) % list.size]
                            vm.updateProfileDraft(prof) { it.copy(ringtone = next) }
                            vm.soundEngine.playRingtone(next, curCfg.ringVolume.coerceAtLeast(2))
                        }
                        1 -> {
                            val types = com.example.engine.ProfileConfig.RINGING_TYPES
                            val next = types[(types.indexOf(curCfg.ringingType).coerceAtLeast(0) + 1) % types.size]
                            vm.updateProfileDraft(prof) { it.copy(ringingType = next) }
                        }
                        2 -> {
                            val nextVol = (curCfg.ringVolume + 1) % 6
                            vm.updateProfileDraft(prof) { it.copy(ringVolume = nextVol) }
                            if (nextVol > 0) vm.soundEngine.playRingtone(curCfg.ringtone, nextVol)
                            else vm.soundEngine.stopMelody()
                        }
                        3 -> vm.updateProfileDraft(prof) { it.copy(vibratingAlert = !it.vibratingAlert) }
                        4 -> {
                            val tones = com.example.engine.ProfileConfig.MESSAGE_TONES
                            val next = tones[(tones.indexOf(curCfg.messageTone).coerceAtLeast(0) + 1) % tones.size]
                            vm.updateProfileDraft(prof) { it.copy(messageTone = next) }
                            if (next != "Silent") vm.soundEngine.playSmsAlert(false, curCfg.vibratingAlert, next)
                        }
                        5 -> vm.updateProfileDraft(prof) { it.copy(keypadToneLevel = (it.keypadToneLevel + 1) % 4) }
                        6 -> vm.updateProfileDraft(prof) { it.copy(warningTones = !it.warningTones) }
                    }
                }
            }
            is S40Screen.MemoryStatus -> {
                if (isLeftSoft || selectedIndex == 4) {
                    vm.clearBrowserCache()
                } else if (selectedIndex == 5) {
                    vm.resetPacketData()
                }
            }
            is S40Screen.DeviceInfo, is S40Screen.SoftwareUpdate, is S40Screen.J2meCompatReport -> {
                vm.navigateBack()
            }
            else -> Unit
        }
    }

    val densityDpi = context.resources.displayMetrics.densityDpi
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.height > 0) {
                    vm.updateDisplayViewport(sz.width, sz.height, densityDpi)
                }
            }
    ) {
        when (bootState) {
            S40BootState.OFF -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF050608))
                        .clickable { vm.startBootSequence() }
                )
            }
            S40BootState.BOOTING -> {
                S40BootOverlay(
                    isShutdown = false,
                    style = settings.bootStyle,
                    modelName = settings.modelProfile.displayName,
                    skipAllowed = settings.bootSkipAllowed,
                    soundEnabled = settings.bootSoundEnabled,
                    isFastBoot = bootIsFast,
                    statusText = bootStatusText,
                    onVideoFinished = { vm.finishBootFromVideo() },
                    onVideoFallback = { vm.playBootFallbackAudio() },
                    onSkip = { vm.skipBoot() }
                )
            }
            S40BootState.RECOVERY, S40BootState.CRASH_RECOVERY -> {
                val isCrashMode = bootState == S40BootState.CRASH_RECOVERY
                S40RecoveryScreen(
                    isCrashRecovery = isCrashMode,
                    crashSummary = crashSummary,
                    failureCount = bootFailureCount,
                    selectedIndex = recoverySelectedIdx,
                    diagnosticText = recoveryDiagnosticText,
                    theme = settings.theme,
                    onSelectIndex = { vm.selectRecoveryIndex(it) },
                    onActivateIndex = { vm.executeRecoveryOption(it) },
                    onCloseDiagnostics = { vm.closeRecoveryDiagnostics() },
                    onQuickReboot = {
                        com.example.engine.BootCrashManager.clearCrashState(context)
                        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = isCrashMode)
                    }
                )
            }
            S40BootState.SHUTTING_DOWN -> {
                S40BootOverlay(
                    isShutdown = true,
                    style = settings.bootStyle,
                    modelName = settings.modelProfile.displayName,
                    skipAllowed = false,
                    onSkip = {}
                )
            }
            S40BootState.STANDBY -> {
                val isFullScreenGame = screen is S40Screen.J2meRunner
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!isFullScreenGame) {
                        S40StatusBar(
                            settings = settings,
                            nowMillis = nowMillis,
                            unreadCount = unreadCount,
                            hasActiveAlarm = hasAlarm,
                            keyguardLocked = keyguardLocked,
                            torchOn = torchOn,
                            transparentOnStandby = isStandby
                        )
                    }

                    val hideHeader = isStandby ||
                        screen is S40Screen.MainMenu ||
                        screen is S40Screen.J2meRunner ||
                        screen is S40Screen.WebBrowserView ||
                        screen is S40Screen.CameraApp ||
                        screen is S40Screen.VideoRecorder ||
                        screen is S40Screen.GalleryHome ||
                        (screen is S40Screen.FileDetail && files.find { it.id == (screen as S40Screen.FileDetail).fileId }?.let {
                            it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")
                        } == true)

                    if (!hideHeader) {
                        S40HeaderBar(
                            title = screen.title,
                            theme = settings.theme,
                            rightBadge = if (
                                screen is S40Screen.MessageCompose ||
                                screen is S40Screen.NoteEdit ||
                                screen is S40Screen.ContactsList ||
                                screen is S40Screen.ContactEdit
                            ) com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang) else "",
                            fontScale = settings.fontScale
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "s40_screen_transition"
                        ) { cur ->
                            when (cur) {
                                is S40Screen.Standby -> StandbyScreen(
                                    settings = settings,
                                    nowMillis = nowMillis,
                                    events = events,
                                    isMusicPlaying = media.isPlaying,
                                    isFmPlaying = media.fmPlaying,
                                    fmFreq = media.fmFrequency,
                                    unreadCount = unreadCount,
                                    focusedShortcutIdx = standbyFocusIdx,
                                    onOpenShortcut = { vm.openShortcut(it) },
                                    onOpenMainMenu = { vm.navigateTo(S40Screen.MainMenu) },
                                    onOpenInbox = { vm.navigateTo(S40Screen.MessageFolder("INBOX")) }
                                )
                                is S40Screen.MainMenu -> MainMenuScreen(
                                    settings = settings,
                                    strings = strings,
                                    selectedIndex = selectedIndex,
                                    onSelectIndex = { vm.setSelectedIndex(it) },
                                    onOpenItem = { vm.navigateTo(it) }
                                )
                                is S40Screen.GoToShortcuts -> GoToShortcutsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenShortcut = { vm.openShortcut(it) }
                                )
                                is S40Screen.Dialer -> DialerScreen(
                                    dialBuffer = dialBuffer,
                                    settings = settings,
                                    onCall = { if (dialBuffer.isNotEmpty()) vm.placeCall(dialBuffer) },
                                    onClear = { vm.onKeyPress(S40Key.SOFT_RIGHT) }
                                )
                                is S40Screen.MessagingHome -> MessagingHomeScreen(
                                    settings = settings,
                                    messages = messages,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) }
                                )
                                is S40Screen.MessageFolder -> MessageFolderScreen(
                                    folder = cur.folder,
                                    messages = messages,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpen = {
                                        vm.markMessageRead(it.id)
                                        vm.navigateTo(S40Screen.MessageRead(it.id))
                                    }
                                )
                                is S40Screen.MessageRead -> MessageReadScreen(
                                    message = messages.find { it.id == cur.messageId },
                                    settings = settings,
                                    onReply = { vm.navigateTo(S40Screen.MessageCompose("SMS", it.senderOrRecipient)) },
                                    onDelete = { vm.deleteMessage(it); vm.navigateBack() }
                                )
                                is S40Screen.MessageCompose -> MessageComposeScreen(
                                    type = cur.type,
                                    recipient = composeRec,
                                    body = textBuf,
                                    inputMode = inputMode,
                                    t9Digits = t9Digits,
                                    t9Candidates = t9Cands,
                                    t9Idx = t9Idx,
                                    settings = settings,
                                    recipientFocused = composeFocusRec,
                                    onRecipientChange = { vm.setComposeRecipient(it) },
                                    onBodyChange = { vm.setTextBuffer(it) },
                                    onPickT9 = { chosen ->
                                        vm.setTextBuffer(textBuf + chosen + " ")
                                        vm.commitT9Word()
                                    },
                                    onSend = { vm.sendComposedMessage(cur) },
                                    onSaveDraft = { vm.saveMessageAsDraft(cur.type) },
                                    recipientEditorState = recipientEditorState,
                                    bodyEditorState = bodyEditorState
                                )
                                is S40Screen.MessageSendTo -> com.example.ui.screens.MessageSendToScreen(
                                    contacts = contacts,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.MessageTemplates -> MessageTemplatesScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onUseTemplate = { tpl -> vm.navigateTo(S40Screen.MessageCompose("SMS", initialBody = tpl)) }
                                )
                                is S40Screen.ServiceCommands -> ServiceCommandsScreen(settings) { code ->
                                    val msg = when (code) {
                                        "*#06#" -> "IMEI (simulated)\n356819014829104"
                                        "*#0000#" -> "${settings.modelProfile.displayName}\n${settings.modelProfile.firmware}\n${settings.modelProfile.rmCode}\n${settings.modelProfile.edition}"
                                        else -> "Network response: Simulated balance $12.50"
                                    }
                                    vm.showDialog(S40Dialog("Service result", msg))
                                }
                                is S40Screen.InstantMessaging -> InstantMessagingScreen(settings, messages) { chat ->
                                    vm.setComposeRecipient("Elena Lindqvist")
                                    vm.setTextBuffer(chat)
                                    vm.sendComposedMessage(S40Screen.MessageCompose("IM", "Elena Lindqvist", chat))
                                }
                                is S40Screen.VoiceMailbox -> InfoDocumentScreen(
                                    lines = listOf("Mailbox number" to "121", "Status" to "0 new voice messages", "Hint" to "Long-press 1 from Standby to dial"),
                                    settings = settings
                                )
                                is S40Screen.MessageSettings -> MessageSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onToggleReports = { vm.setSetting("sms_delivery_reports", (!settings.smsDeliveryReports).toString()) },
                                    onTogglePredictive = { vm.setSetting("predictive_text", (!settings.predictiveText).toString()) },
                                    onEditCenter = {
                                        vm.showDialog(S40Dialog("SMS centre", "Enter service centre:", isInput = true, inputLabel = "SMSC", inputInitial = settings.smsCenter, onConfirmText = {
                                            vm.setSetting("sms_center", it)
                                        }))
                                    }
                                )
                                is S40Screen.ContactsList -> ContactsListScreen(
                                    contacts = contacts,
                                    searchQuery = contactSearch,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.ContactDetail -> ContactDetailScreen(
                                    contact = contacts.find { it.id == cur.contactId },
                                    settings = settings
                                )
                                is S40Screen.ContactEdit -> ContactEditScreen(
                                    draft = contactEditDraft,
                                    inputModeBadge = inputMode.badge,
                                    settings = settings
                                )
                                is S40Screen.ContactGroups -> SimpleSettingsListScreen(
                                    rows = listOf("Family", "Friends", "Work").map { grp ->
                                        Triple(grp, "${contacts.count { it.groupName == grp }} members") {
                                            vm.showToast("$grp alert: ${settings.ringtone}")
                                        }
                                    },
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.SpeedDial -> SimpleSettingsListScreen(
                                    rows = (1..9).map { key ->
                                        val assigned = contacts.find { it.speedDialKey == key }
                                        Triple("Key $key", assigned?.name ?: "(empty)") {
                                            val fallback = contacts.getOrNull(key % contacts.size.coerceAtLeast(1))
                                            if (fallback != null && key > 1) vm.assignSpeedDial(key, fallback)
                                            else vm.showToast("Key 1 is Voicemail")
                                        }
                                    },
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.BusinessCard -> InfoDocumentScreen(
                                    lines = listOf("Owner" to "Nokia User", "Handset" to settings.modelProfile.displayName, "Platform" to settings.modelProfile.edition, "Bluetooth" to settings.bluetoothName),
                                    settings = settings
                                )
                                is S40Screen.ContactMemory -> InfoDocumentScreen(
                                    lines = listOf("Phone contacts" to "${contacts.count { it.storage == "Phone" }} / 1000", "SIM contacts" to "${contacts.count { it.storage == "SIM" }} / 250"),
                                    settings = settings
                                )
                                is S40Screen.CallRegisterHome -> CallRegisterHomeScreen(
                                    settings = settings,
                                    callLogs = callLogs,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.CallLogList -> CallLogListScreen(
                                    filter = cur.filter,
                                    callLogs = callLogs,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.CallTimers -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Last call", S40ViewModel.formatDuration(settings.lastCallDurationSec)) {},
                                        Triple("All dialled", S40ViewModel.formatDuration(settings.totalDialledSec)) {},
                                        Triple("All received", S40ViewModel.formatDuration(settings.totalReceivedSec)) {},
                                        Triple("Reset timers", "OK") { vm.resetCallTimers() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DataCounters -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Packet data sent/recv", "${settings.packetDataKb} KB") {},
                                        Triple("Reset counter", "OK") { vm.resetPacketData() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.MessageLog -> InfoDocumentScreen(
                                    lines = listOf(
                                        "SMS sent" to "${messages.count { it.folder == "SENT" }}",
                                        "SMS received" to "${messages.count { it.folder == "INBOX" }}",
                                        "Drafts" to "${messages.count { it.folder == "DRAFTS" }}",
                                        "Emails" to "${messages.count { it.folder == "EMAIL" }}"
                                    ),
                                    settings = settings
                                )
                                is S40Screen.PositioningLog -> InfoDocumentScreen(
                                    lines = listOf("S40 6th Ed. Positioning" to "Enabled (simulated)", "Last cell" to "MCC 244 / MNC 05"),
                                    settings = settings
                                )
                                is S40Screen.SettingsHome -> SettingsHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) },
                                    onRestoreFactory = { vm.navigateTo(S40Screen.RestoreFactory) }
                                )
                                is S40Screen.ProfilesList -> ProfilesListScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onActivateProfile = {
                                        vm.setSetting("active_profile", it.id)
                                        vm.showToast("${it.displayName} activated")
                                    },
                                    onPreviewTone = {
                                        vm.soundEngine.playRingtone(settings.effectiveRingtone, settings.effectiveRingVolume.coerceAtLeast(2), loop = false, vibrateOn = settings.effectiveVibrate)
                                    }
                                )
                                is S40Screen.ProfileEdit -> {
                                    val prof = S40ProfileId.fromId(cur.profileId)
                                    val cfg = profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Ringing tone", cfg.ringtone) {
                                                val list = com.example.engine.SoundEngine.RINGTONE_NAMES
                                                val next = list[(list.indexOf(cfg.ringtone).coerceAtLeast(0) + 1) % list.size]
                                                vm.updateProfileDraft(prof) { it.copy(ringtone = next) }
                                                vm.soundEngine.playRingtone(next, cfg.ringVolume.coerceAtLeast(2))
                                            },
                                            Triple("Ringing type", cfg.ringingType) {
                                                val types = com.example.engine.ProfileConfig.RINGING_TYPES
                                                val next = types[(types.indexOf(cfg.ringingType).coerceAtLeast(0) + 1) % types.size]
                                                vm.updateProfileDraft(prof) { it.copy(ringingType = next) }
                                            },
                                            Triple("Ringing volume", if (cfg.ringVolume == 0) "Off" else "${cfg.ringVolume}/5") {
                                                val nextVol = (cfg.ringVolume + 1) % 6
                                                vm.updateProfileDraft(prof) { it.copy(ringVolume = nextVol) }
                                                if (nextVol > 0) vm.soundEngine.playRingtone(cfg.ringtone, nextVol)
                                                else vm.soundEngine.stopMelody()
                                            },
                                            Triple("Vibrating alert", if (cfg.vibratingAlert) "On" else "Off") {
                                                vm.updateProfileDraft(prof) { it.copy(vibratingAlert = !it.vibratingAlert) }
                                            },
                                            Triple("Message alert tone", cfg.messageTone) {
                                                val tones = com.example.engine.ProfileConfig.MESSAGE_TONES
                                                val next = tones[(tones.indexOf(cfg.messageTone).coerceAtLeast(0) + 1) % tones.size]
                                                vm.updateProfileDraft(prof) { it.copy(messageTone = next) }
                                                if (next != "Silent") vm.soundEngine.playSmsAlert(false, cfg.vibratingAlert, next)
                                            },
                                            Triple("Keypad tones", if (cfg.keypadToneLevel == 0) "Off" else "Level ${cfg.keypadToneLevel}") {
                                                vm.updateProfileDraft(prof) { it.copy(keypadToneLevel = (it.keypadToneLevel + 1) % 4) }
                                            },
                                            Triple("Warning tones", if (cfg.warningTones) "On" else "Off") {
                                                vm.updateProfileDraft(prof) { it.copy(warningTones = !it.warningTones) }
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.TonesSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Ringtone", settings.effectiveRingtone) {
                                            val list = com.example.engine.SoundEngine.RINGTONE_NAMES
                                            val next = list[(list.indexOf(settings.effectiveRingtone).coerceAtLeast(0) + 1) % list.size]
                                            vm.setSetting("ringtone", next)
                                            vm.soundEngine.playRingtone(next, settings.effectiveRingVolume.coerceAtLeast(2), ringingType = settings.effectiveRingingType)
                                        },
                                        Triple("Ring volume", "${settings.effectiveRingVolume}/5") {
                                            vm.setSetting("ring_volume", ((settings.effectiveRingVolume + 1) % 6).toString())
                                        },
                                        Triple("Ringing type", settings.effectiveRingingType) {
                                            val types = com.example.engine.ProfileConfig.RINGING_TYPES
                                            vm.setSetting("ringing_type", types[(types.indexOf(settings.effectiveRingingType).coerceAtLeast(0) + 1) % types.size])
                                        },
                                        Triple("Vibrating alert", if (settings.effectiveVibrate) "On" else "Off") {
                                            vm.setSetting("vibrating_alert", (!settings.effectiveVibrate).toString())
                                        },
                                        Triple("Message alert tone", settings.effectiveMessageTone) {
                                            val tones = com.example.engine.ProfileConfig.MESSAGE_TONES
                                            val next = tones[(tones.indexOf(settings.effectiveMessageTone).coerceAtLeast(0) + 1) % tones.size]
                                            vm.setSetting("message_tone", next)
                                            if (next != "Silent") vm.soundEngine.playSmsAlert(false, settings.effectiveVibrate, next)
                                        },
                                        Triple("Keypad tones", if (settings.effectiveKeypadTone == 0) "Off" else "Level ${settings.effectiveKeypadTone}") {
                                            vm.setSetting("keypad_tone_level", ((settings.effectiveKeypadTone + 1) % 4).toString())
                                        },
                                        Triple("Warning tones", if (settings.effectiveWarningTones) "On" else "Off") {
                                            vm.setSetting("warning_tones", (!settings.effectiveWarningTones).toString())
                                        },
                                        Triple("Key vibration", if (settings.hapticFeedback) "On" else "Off") {
                                            vm.setSetting("haptic_feedback", (!settings.hapticFeedback).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DisplaySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Wallpaper", settings.wallpaper.displayName) { vm.navigateTo(S40Screen.WallpaperPicker) },
                                        Triple("Theme", settings.theme.displayName) { vm.navigateTo(S40Screen.ThemePicker) },
                                        Triple("Menu view", settings.menuLayout.replaceFirstChar { it.uppercase() }) {
                                            vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                                        },
                                        Triple("Active standby", if (settings.activeStandby) "On" else "Off") {
                                            vm.setSetting("active_standby", (!settings.activeStandby).toString())
                                        },
                                        Triple("Font colour", settings.standbyFontColor) {
                                            val cols = listOf("white", "cyan", "black")
                                            vm.setSetting("standby_font_color", cols[(cols.indexOf(settings.standbyFontColor) + 1) % cols.size])
                                        },
                                        Triple("Font size", settings.fontSize) {
                                            val fs = listOf("Small", "Medium", "Large")
                                            vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize) + 1) % fs.size])
                                        },
                                        Triple("Nav key icons", if (settings.showNavKeyIcons) "Shown" else "Hidden") {
                                            vm.setSetting("show_nav_icons", (!settings.showNavKeyIcons).toString())
                                        },
                                        Triple("Brightness", "${settings.displayBrightness}/5") {
                                            val nextBri = (settings.displayBrightness % 5) + 1
                                            vm.setSetting("display_brightness", nextBri.toString())
                                        },
                                        Triple("Light timeout", "${settings.backlightTimeoutSec}s") {
                                            val secs = listOf(15, 30, 60, 120)
                                            val next = secs[(secs.indexOf(settings.backlightTimeoutSec).coerceAtLeast(0) + 1) % secs.size]
                                            vm.setSetting("backlight_timeout_sec", next.toString())
                                        },
                                        Triple("Screen saver", settings.screenSaver) {
                                            val savers = listOf("Digital clock", "Analogue clock", "None")
                                            vm.setSetting("screen_saver", savers[(savers.indexOf(settings.screenSaver).coerceAtLeast(0) + 1) % savers.size])
                                        },
                                        Triple("Power saver", if (settings.powerSaver) "On" else "Off") {
                                            vm.setSetting("power_saver", (!settings.powerSaver).toString())
                                        },
                                        Triple("Sleep mode", if (settings.sleepMode) "On" else "Off") {
                                            vm.setSetting("sleep_mode", (!settings.sleepMode).toString())
                                        },
                                        Triple("App resolution", com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile).label) {
                                            val curProf = com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile)
                                            vm.setSetting("display_res_profile", com.example.sdk.NokiaDisplayProfile.next(curProf).id)
                                        },
                                        Triple("Game scaling", com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode).label) {
                                            val curScale = com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode)
                                            vm.setSetting("game_scale_mode", com.example.sdk.NokiaScaleMode.next(curScale).id)
                                        },
                                        Triple("Test Native SDK", "C++ Live") {
                                            vm.navigateTo(S40Screen.J2meRunner("native_sdk_preview"))
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DateTimeSettings -> {
                                    val curClockText = java.text.SimpleDateFormat(if (settings.time24h) "HH:mm" else "hh:mm a", java.util.Locale.US).apply {
                                        timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                                    }.format(java.util.Date(nowMillis))
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Set time", curClockText) {
                                                val curFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply {
                                                    timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                                                }.format(java.util.Date(nowMillis))
                                                vm.showDialog(S40Dialog("Set time", "Enter time (HH:mm):", isInput = true, inputLabel = "HH:mm", inputInitial = curFmt, onConfirmText = {
                                                    vm.setManualClockTime(it)
                                                }))
                                            },
                                            Triple("Time format", if (settings.time24h) "24-hour" else "12-hour") {
                                                vm.setSetting("time_24h", (!settings.time24h).toString())
                                            },
                                            Triple("Date format", settings.dateFormat) {
                                                val fmts = listOf("dd.MM.yyyy", "MM/dd/yyyy", "yyyy-MM-dd")
                                                vm.setSetting("date_format", fmts[(fmts.indexOf(settings.dateFormat).coerceAtLeast(0) + 1) % fmts.size])
                                            },
                                            Triple("Auto update", if (settings.autoTimeUpdate) "On" else "Off") {
                                                vm.setSetting("auto_time_update", (!settings.autoTimeUpdate).toString())
                                            },
                                            Triple("Time zone", settings.timeZone) {
                                                val next = timeZoneList[(timeZoneList.indexOf(settings.timeZone).coerceAtLeast(0) + 1) % timeZoneList.size]
                                                vm.setSetting("time_zone", next)
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.ShortcutsSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Left select key", shortcutLabel(settings.leftSoftShortcut)) { vm.setSetting("left_soft_shortcut", leftSoftCycleIds[(leftSoftCycleIds.indexOf(settings.leftSoftShortcut).coerceAtLeast(0) + 1) % leftSoftCycleIds.size]) },
                                        Triple("Right select key", shortcutLabel(settings.rightSoftShortcut)) { vm.setSetting("right_soft_shortcut", rightSoftCycleIds[(rightSoftCycleIds.indexOf(settings.rightSoftShortcut).coerceAtLeast(0) + 1) % rightSoftCycleIds.size]) },
                                        Triple("Up key", shortcutLabel(settings.upShortcut)) { vm.setSetting("up_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.upShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size]) },
                                        Triple("Down key", shortcutLabel(settings.downShortcut)) { vm.setSetting("down_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.downShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size]) },
                                        Triple("Left key", shortcutLabel(settings.leftShortcut)) { vm.setSetting("left_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.leftShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size]) },
                                        Triple("Right key", shortcutLabel(settings.rightShortcut)) { vm.setSetting("right_shortcut", shortcutCycleIds[(shortcutCycleIds.indexOf(settings.rightShortcut).coerceAtLeast(0) + 1) % shortcutCycleIds.size]) }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DualSimSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("SIM mode", settings.dualSimMode) {
                                            val modes = listOf("Dual SIM", "SIM 1 only", "SIM 2 only")
                                            vm.setSetting("dual_sim_mode", modes[(modes.indexOf(settings.dualSimMode).coerceAtLeast(0) + 1) % modes.size])
                                        },
                                        Triple("SIM 1 name", settings.sim1Name) {
                                            vm.showDialog(S40Dialog("SIM 1 name", "Label for SIM 1:", isInput = true, inputLabel = "SIM 1", inputInitial = settings.sim1Name, onConfirmText = {
                                                vm.setSetting("sim1_name", it.ifBlank { "SIM 1" })
                                            }))
                                        },
                                        Triple("SIM 2 name", settings.sim2Name) {
                                            vm.showDialog(S40Dialog("SIM 2 name", "Label for SIM 2:", isInput = true, inputLabel = "SIM 2", inputInitial = settings.sim2Name, onConfirmText = {
                                                vm.setSetting("sim2_name", it.ifBlank { "SIM 2" })
                                            }))
                                        },
                                        Triple("Voice calls", settings.defaultCallSim) {
                                            val opts = listOf("Ask always", "SIM 1", "SIM 2")
                                            vm.setSetting("default_call_sim", opts[(opts.indexOf(settings.defaultCallSim).coerceAtLeast(0) + 1) % opts.size])
                                        },
                                        Triple("Messages", settings.defaultSmsSim) {
                                            val opts = listOf("Ask always", "SIM 1", "SIM 2")
                                            vm.setSetting("default_sms_sim", opts[(opts.indexOf(settings.defaultSmsSim).coerceAtLeast(0) + 1) % opts.size])
                                        },
                                        Triple("Mobile data SIM", settings.defaultDataSim) {
                                            val opts = listOf("SIM 1", "SIM 2")
                                            vm.setSetting("default_data_sim", opts[(opts.indexOf(settings.defaultDataSim).coerceAtLeast(0) + 1) % opts.size])
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.RestoreFactory -> {
                                    fun promptReset(resetAll: Boolean) {
                                        vm.showDialog(S40Dialog("Security code", "Enter security code:", isInput = true, inputLabel = "Code (default 12345)", inputInitial = "", onConfirmText = { entered ->
                                            if (entered == settings.securityCode) {
                                                val msg = if (resetAll) "Erase all data and restore?" else "Restore settings only?"
                                                vm.showDialog(S40Dialog("Restore factory sett.", msg, isConfirm = true, onConfirm = {
                                                    if (resetAll) vm.restoreFactoryAll() else vm.restoreFactorySettings()
                                                }))
                                            } else {
                                                vm.showToast("Wrong security code")
                                            }
                                        }))
                                    }
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Settings only", "") { promptReset(false) },
                                            Triple("All", "") { promptReset(true) }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.ConnectivitySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Bluetooth", if (settings.bluetoothOn) "On" else "Off") { vm.navigateTo(S40Screen.BluetoothManager) },
                                        Triple("Wi-Fi hotspot", if (settings.wifiHotspotOn) "On (Virtual)" else "Off") { vm.navigateTo(S40Screen.WifiHotspot) },
                                        Triple("Mobile data", if (settings.mobileDataEnabled) "On" else "Off") {
                                            vm.setSetting("mobile_data_enabled", (!settings.mobileDataEnabled).toString())
                                        },
                                        Triple("Packet data", settings.packetDataConn) {
                                            vm.setSetting("packet_data_conn", if (settings.packetDataConn == "When needed") "Always online" else "When needed")
                                        },
                                        Triple("USB mode", settings.usbMode) {
                                            val modes = listOf("Ask on connection", "Nokia suite", "Mass storage")
                                            vm.setSetting("usb_mode", modes[(modes.indexOf(settings.usbMode) + 1) % modes.size])
                                        },
                                        Triple("Network signal", "${settings.signalBars}/4") {
                                            vm.setSetting("signal_bars", ((settings.signalBars + 1) % 5).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.BluetoothManager -> BluetoothManagerScreen(
                                    settings = settings,
                                    devices = btDevices,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleBt = { vm.setSetting("bluetooth_on", (!settings.bluetoothOn).toString()) },
                                    onToggleVisibility = { vm.setSetting("bluetooth_visible", (!settings.bluetoothVisible).toString()) },
                                    onEditName = {
                                        vm.showDialog(S40Dialog("My phone's name", "Bluetooth device name:", isInput = true, inputLabel = "Name", inputInitial = settings.bluetoothName, onConfirmText = {
                                            vm.setSetting("bluetooth_name", it.ifBlank { settings.modelProfile.displayName })
                                        }))
                                    },
                                    onTogglePair = { vm.toggleBluetoothDevicePair(it) }
                                )
                                is S40Screen.WifiHotspot -> WifiHotspotManagerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleHotspot = { vm.toggleWifiHotspot() },
                                    onEditSsid = {
                                        vm.showDialog(S40Dialog("Network name", "Hotspot SSID:", isInput = true, inputLabel = "SSID", inputInitial = settings.wifiHotspotSsid, onConfirmText = {
                                            vm.setSetting("wifi_hotspot_ssid", it)
                                        }))
                                    },
                                    onEditPassword = {
                                        vm.showDialog(S40Dialog("Password", "Min. 8 chars:", isInput = true, inputLabel = "Password", inputInitial = settings.wifiHotspotPassword, onConfirmText = {
                                            vm.setSetting("wifi_hotspot_password", it)
                                        }))
                                    },
                                    onCycleSecurity = { vm.cycleHotspotSecurity() }
                                )
                                is S40Screen.CallSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Call divert", if (settings.callDivert) "On" else "Off") { vm.setSetting("call_divert", (!settings.callDivert).toString()) },
                                        Triple("Call waiting", if (settings.callWaiting) "On" else "Off") { vm.setSetting("call_waiting", (!settings.callWaiting).toString()) },
                                        Triple("Anykey answer", if (settings.anykeyAnswer) "On" else "Off") { vm.setSetting("anykey_answer", (!settings.anykeyAnswer).toString()) },
                                        Triple("Auto redial", if (settings.autoRedial) "On" else "Off") { vm.setSetting("auto_redial", (!settings.autoRedial).toString()) },
                                        Triple("Speed dialling", if (settings.speedDialing) "On" else "Off") { vm.setSetting("speed_dialing", (!settings.speedDialing).toString()) },
                                        Triple("Voice clarity", if (settings.voiceClarity) "On" else "Off") { vm.setSetting("voice_clarity", (!settings.voiceClarity).toString()) },
                                        Triple("Call summary", if (settings.summaryAfterCall) "On" else "Off") { vm.setSetting("summary_after_call", (!settings.summaryAfterCall).toString()) },
                                        Triple("Send caller ID", settings.callerId) {
                                            val opts = listOf("Network default", "Yes", "No")
                                            vm.setSetting("caller_id", opts[(opts.indexOf(settings.callerId).coerceAtLeast(0) + 1) % opts.size])
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.PhoneSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Language", settings.language.label) { vm.setSetting("language", nextLanguage(settings.language).code) },
                                        Triple("Flight mode", if (settings.flightMode) "On" else "Off") { vm.setSetting("flight_mode", (!settings.flightMode).toString()) },
                                        Triple("Auto keyguard", if (settings.autoKeyguard) "On" else "Off") { vm.setSetting("auto_keyguard", (!settings.autoKeyguard).toString()) },
                                        Triple("Welcome note", settings.welcomeNote.ifBlank { "None" }.take(12)) {
                                            vm.showDialog(S40Dialog("Welcome note", "Shown after boot:", isInput = true, inputLabel = "Note", inputInitial = settings.welcomeNote, onConfirmText = {
                                                vm.setSetting("welcome_note", it)
                                            }))
                                        },
                                        Triple("Operator label", settings.operatorName) {
                                            vm.showDialog(S40Dialog("Operator label", "Simulated network:", isInput = true, inputLabel = "Carrier", inputInitial = settings.operatorName, onConfirmText = {
                                                vm.setSetting("operator_name", it)
                                            }))
                                        },
                                        Triple("Battery saver", if (settings.batterySaver) "On" else "Off") {
                                            vm.setSetting("battery_saver", (!settings.batterySaver).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.EnhancementsSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Headset auto-answer", if (settings.headsetAutoAnswer) "On" else "Off") {
                                            vm.setSetting("headset_auto_answer", (!settings.headsetAutoAnswer).toString())
                                        },
                                        Triple("Charger lights", if (settings.chargerLightsOn) "Always on" else "Normal") {
                                            vm.setSetting("charger_lights_on", (!settings.chargerLightsOn).toString())
                                        },
                                        Triple("Loopset", if (settings.loopsetConnected) "On" else "Off") {
                                            vm.setSetting("loopset_connected", (!settings.loopsetConnected).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.ConfigSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Default config", settings.configDefaultName) {
                                            val cfgs = listOf("Nokia Personal", "Carrier Default", "Custom Profile")
                                            vm.setSetting("config_default_name", cfgs[(cfgs.indexOf(settings.configDefaultName).coerceAtLeast(0) + 1) % cfgs.size])
                                        },
                                        Triple("Access point", settings.configApn) {
                                            vm.showDialog(S40Dialog("Access point", "Packet data APN:", isInput = true, inputLabel = "APN", inputInitial = settings.configApn, onConfirmText = {
                                                vm.setSetting("config_apn", it.ifBlank { "internet" })
                                            }))
                                        },
                                        Triple("Preferred browser", settings.configPreferredBrowser) {
                                            val engines = listOf("Chromium WebView", "Nokia Proxy", "Lite Data")
                                            vm.setSetting("config_preferred_browser", engines[(engines.indexOf(settings.configPreferredBrowser).coerceAtLeast(0) + 1) % engines.size])
                                        },
                                        Triple("HTTPS / TLS", if (settings.configTlsRequired) "Required" else "Optional") {
                                            vm.setSetting("config_tls_required", (!settings.configTlsRequired).toString())
                                        },
                                        Triple("Activate in all apps", "Apply") {
                                            vm.showToast("Configuration activated for all apps")
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.SecuritySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("PIN code request", if (settings.pinRequest) "On" else "Off") { vm.setSetting("pin_request", (!settings.pinRequest).toString()) },
                                        Triple("Call barring", if (settings.callBarring) "Active" else "Off") { vm.setSetting("call_barring", (!settings.callBarring).toString()) },
                                        Triple("Fixed dialling", if (settings.fixedDialling) "On" else "Off") { vm.setSetting("fixed_dialling", (!settings.fixedDialling).toString()) },
                                        Triple("Security keyguard", if (settings.securityKeyguard) "On" else "Off") { vm.setSetting("security_keyguard", (!settings.securityKeyguard).toString()) },
                                        Triple("SIM PIN code", "••••") {
                                            vm.showDialog(S40Dialog("SIM PIN code", "Enter new 4-digit SIM PIN:", isInput = true, inputLabel = "PIN", inputInitial = settings.simPinCode, onConfirmText = {
                                                if (it.length in 4..8) {
                                                    vm.setSetting("sim_pin_code", it)
                                                    vm.showToast("SIM PIN updated")
                                                } else {
                                                    vm.showToast("PIN must be 4-8 digits")
                                                }
                                            }))
                                        },
                                        Triple("Security code", "•••••") {
                                            vm.showDialog(S40Dialog("Security code", "Enter new code (default 12345):", isInput = true, inputLabel = "Code", inputInitial = settings.securityCode, onConfirmText = {
                                                if (it.length >= 4) {
                                                    vm.setSetting("security_code", it)
                                                    vm.showToast("Security code updated")
                                                } else {
                                                    vm.showToast("Code too short")
                                                }
                                            }))
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.AccessibilitySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("High-contrast focus", if (settings.a11yHighContrastFocus) "On" else "Off") {
                                            vm.setSetting("a11y_high_contrast_focus", (!settings.a11yHighContrastFocus).toString())
                                        },
                                        Triple("Selection highlight", if (settings.a11ySelectionHighlight) "High" else "Standard") {
                                            vm.setSetting("a11y_selection_highlight", (!settings.a11ySelectionHighlight).toString())
                                        },
                                        Triple("Pointer speed", String.format(Locale.US, "%.1fx", settings.a11yPointerSpeed)) {
                                            val speeds = listOf(0.7f, 1.0f, 1.5f, 2.0f, 2.5f)
                                            val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - settings.a11yPointerSpeed) < 0.08f }.coerceAtLeast(0)
                                            vm.setSetting("a11y_pointer_speed", speeds[(curIdx + 1) % speeds.size].toString())
                                        },
                                        Triple("Text size", settings.fontSize) {
                                            val fs = listOf("Small", "Medium", "Large")
                                            vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize).coerceAtLeast(0) + 1) % fs.size])
                                        },
                                        Triple("Long-press delay", "${settings.a11yLongPressMs} ms") {
                                            val steps = listOf(300L, 420L, 600L, 800L)
                                            val curIdx = steps.indexOf(settings.a11yLongPressMs).coerceAtLeast(0)
                                            vm.setSetting("a11y_long_press_ms", steps[(curIdx + 1) % steps.size].toString())
                                        },
                                        Triple("Key repeat delay", "${settings.a11yKeyRepeatMs} ms") {
                                            val steps = listOf(80L, 140L, 200L, 260L)
                                            val curIdx = steps.indexOf(settings.a11yKeyRepeatMs).coerceAtLeast(0)
                                            vm.setSetting("a11y_key_repeat_ms", steps[(curIdx + 1) % steps.size].toString())
                                        },
                                        Triple("Announcements", if (settings.a11yAnnouncements) "On" else "Off") {
                                            vm.setSetting("a11y_announcements", (!settings.a11yAnnouncements).toString())
                                        },
                                        Triple("Voice feedback (TTS)", if (settings.a11yTtsEnabled) "On" else "Off") {
                                            vm.setSetting("a11y_tts_enabled", (!settings.a11yTtsEnabled).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.BootSettings -> BootSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onCycleStyle = { vm.setSetting("boot_style", nextBootStyle(settings.bootStyle).id) },
                                    onToggleFastBoot = { vm.setSetting("fast_boot", (!settings.fastBootEnabled).toString()) },
                                    onToggleCrashRecovery = { vm.setSetting("crash_recovery", (!settings.crashRecoveryEnabled).toString()) },
                                    onToggleSound = { vm.setSetting("boot_sound", (!settings.bootSoundEnabled).toString()) },
                                    onToggleSkip = { vm.setSetting("boot_skip", (!settings.bootSkipAllowed).toString()) },
                                    onEnterRecovery = { vm.startBootSequence(forceRecovery = true) },
                                    onReplayBoot = { vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = false) },
                                    onShutdown = { vm.startShutdownSequence() }
                                )
                                is S40Screen.ThemePicker -> ThemePickerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onApply = { vm.setSetting("theme", it.id) }
                                )
                                is S40Screen.WallpaperPicker -> WallpaperPickerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onApply = { vm.setSetting("wallpaper", it.id) }
                                )
                                is S40Screen.DeviceInfo -> {
                                    val vp by com.example.nativeos.NokiaNativeBridge.viewportState.collectAsStateWithLifecycle()
                                    InfoDocumentScreen(
                                        lines = listOf(
                                            "Phone model" to settings.modelProfile.displayName,
                                            "Type" to settings.modelProfile.rmCode,
                                            "Software" to settings.modelProfile.firmware,
                                            "Platform" to settings.modelProfile.edition,
                                            "OS Core / HAL" to "C++20 Core + C17 HAL (${if (com.example.nativeos.NokiaNativeBridge.isNativeActive) "NDK Active" else "JVM"})",
                                            "Adaptive Display" to "${vp.physicalW}×${vp.physicalH} px → ${vp.logicalW}×${vp.logicalH} (${vp.mode.label})",
                                            "Resolution Profile" to com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile).label,
                                            "Native Telemetry" to com.example.nativeos.NokiaNativeBridge.getTelemetry(),
                                            "Language" to settings.language.label,
                                            "Network" to "${settings.sim1Name} • ${settings.sim2Name}"
                                        ),
                                        settings = settings
                                    )
                                }
                                is S40Screen.SoftwareUpdate -> InfoDocumentScreen(
                                    lines = listOf(
                                        "Current software" to settings.modelProfile.firmware,
                                        "Phone model" to settings.modelProfile.displayName,
                                        "Status" to "No updates found"
                                    ),
                                    settings = settings
                                )
                                is S40Screen.MemoryStatus -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Phone memory", "${files.filter { it.storage == "Phone" }.sumOf { it.sizeKb }} KB / 32 MB") {},
                                        Triple("Memory card", "${files.filter { it.storage == "MemoryCard" }.sumOf { it.sizeKb }} KB / 2 GB") {},
                                        Triple("Contacts & SMS", "${contacts.size}c / ${messages.size}m") {},
                                        Triple("Java apps", "${j2meApps.size} installed") {},
                                        Triple("Clear browser cache", "Tap") { vm.clearBrowserCache() },
                                        Triple("Browser data usage", "${settings.packetDataKb} KB") { vm.resetPacketData() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.SimServices -> InfoDocumentScreen(
                                    lines = listOf("Operator" to settings.operatorName, "SIM Toolkit" to "Simulated service menu", "Balance check" to "Dial *123# in Service Cmd"),
                                    settings = settings
                                )
                                is S40Screen.GalleryHome -> GalleryHomeScreen(
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.GalleryFolder -> GalleryFolderScreen(
                                    folder = cur.folder,
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.FileManagerHome -> FileManagerHomeScreen(
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.FileManagerFolder -> FileManagerFolderScreen(
                                    folder = cur.folder,
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.FileDetail -> {
                                    val imgs = files.filter { it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/") }
                                    val imgIdx = imgs.indexOfFirst { it.id == cur.fileId }
                                    val idxLabel = if (imgIdx >= 0) "${imgIdx + 1}/${imgs.size}" else ""
                                    FileDetailScreen(
                                        file = files.find { it.id == cur.fileId },
                                        settings = settings,
                                        viewerZoom = media.viewerZoom,
                                        viewerRotation = media.viewerRotation,
                                        viewerPanX = media.viewerPanX,
                                        viewerPanY = media.viewerPanY,
                                        photoIndexLabel = idxLabel
                                    )
                                }
                                is S40Screen.MediaHome -> MediaHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.CameraApp -> CameraViewfinderScreen(false, media)
                                is S40Screen.VideoRecorder -> CameraViewfinderScreen(true, media)
                                is S40Screen.MusicPlayer -> MusicPlayerScreen(
                                    media = media,
                                    musicFiles = files.filter { it.folder == "Music" },
                                    settings = settings
                                )
                                is S40Screen.EqualizerSettings -> SimpleSettingsListScreen(
                                    rows = listOf("Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost").map { p ->
                                        Triple(p, if (media.equalizerPreset == p) "Active" else "") { vm.setEqualizer(p) }
                                    } + listOf(
                                        Triple("Stereo widening", if (media.stereoWidening) "On" else "Off") { vm.toggleStereoWidening() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.FmRadio -> FmRadioScreen(
                                    media = media,
                                    settings = settings
                                )
                                is S40Screen.VoiceRecorder -> VoiceRecorderScreen(media, settings)
                                is S40Screen.OrganiserHome -> OrganiserHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    torchOn = torchOn,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) },
                                    onToggleTorch = { vm.toggleFlashlight() }
                                )
                                is S40Screen.AlarmClock -> AlarmClockScreen(
                                    alarms = alarms,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleAlarm = { vm.saveAlarm(it.copy(isEnabled = !it.isEnabled)) },
                                    onAddAlarm = {
                                        val nowHm = SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMillis + 60_000L))
                                        vm.showDialog(S40Dialog("New alarm", "Enter time (HH:mm):", isInput = true, inputLabel = "Time", inputInitial = nowHm, onConfirmText = { hm ->
                                            vm.saveAlarm(AlarmEntity(label = "Alarm", timeHm = hm.trim(), isEnabled = true))
                                        }))
                                    },
                                    onTestTrigger = {
                                        vm.saveAlarm(it.copy(isEnabled = true))
                                        vm.soundEngine.playRingtone(it.ringtone, settings.effectiveRingVolume.coerceAtLeast(3), loop = false, vibrateOn = true)
                                        vm.showToast("Alarm armed (${it.timeHm})")
                                    }
                                )
                                is S40Screen.CalendarMonth -> CalendarMonthScreen(
                                    events = events,
                                    selectedDay = org.selectedCalDay,
                                    settings = settings,
                                    onSelectDay = { vm.selectCalDay(it) },
                                    onAddEvent = {
                                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                        vm.showDialog(S40Dialog("New entry", "Enter meeting title:", isInput = true, inputLabel = "Title", inputInitial = "Reminder", onConfirmText = { t ->
                                            vm.saveCalendarEvent(CalendarEventEntity(title = t, dateIso = today, timeHm = "14:00", type = "Meeting"))
                                        }))
                                    }
                                )
                                is S40Screen.ToDoList -> ToDoListScreen(
                                    events = events,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleDone = { vm.saveCalendarEvent(it.copy(isDone = !it.isDone)) },
                                    onAddTask = {
                                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                        vm.showDialog(S40Dialog("New task", "Task title:", isInput = true, inputLabel = "Task", inputInitial = "", onConfirmText = { t ->
                                            if (t.isNotBlank()) vm.saveCalendarEvent(CalendarEventEntity(title = t, dateIso = today, type = "ToDo"))
                                        }))
                                    }
                                )
                                is S40Screen.NotesList -> NotesListScreen(
                                    notes = notes,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenNote = { vm.navigateTo(S40Screen.NoteEdit(it.id)) },
                                    onNewNote = { vm.navigateTo(S40Screen.NoteEdit()) }
                                )
                                is S40Screen.NoteEdit -> NoteEditScreen(
                                    existing = notes.find { it.id == cur.noteId },
                                    settings = settings,
                                    onSave = { vm.saveNote(it); vm.navigateBack() },
                                    onDelete = { vm.deleteNote(it); vm.navigateBack() },
                                    editorState = bodyEditorState,
                                    inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang)
                                )
                                is S40Screen.Calculator -> CalculatorScreen(
                                    org = org,
                                    settings = settings,
                                    onCalcKey = { vm.handleCalculatorKey(it) },
                                    onOp = { vm.setCalcOp(it) },
                                    onEval = { vm.evalCalc() }
                                )
                                is S40Screen.CountdownTimer -> CountdownTimerScreen(
                                    org = org,
                                    settings = settings,
                                    onToggle = { vm.toggleTimer() },
                                    onSetPreset = { vm.setTimerSeconds(it) }
                                )
                                is S40Screen.Stopwatch -> StopwatchScreen(
                                    org = org,
                                    settings = settings,
                                    onToggle = { vm.toggleStopwatch() },
                                    onLap = { vm.lapStopwatch() },
                                    onReset = { vm.resetStopwatch() }
                                )
                                is S40Screen.ApplicationsHome -> ApplicationsHomeScreen(
                                    settings = settings,
                                    apps = j2meApps,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onLaunchApp = { vm.navigateTo(S40Screen.J2meRunner(it.id)) },
                                    onNavigate = { vm.navigateTo(it) }
                                )
                                is S40Screen.AppCategory -> AppCategoryScreen(
                                    category = cur.category,
                                    apps = j2meApps,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onLaunch = { vm.navigateTo(S40Screen.J2meRunner(it.id)) },
                                    onDeleteRequest = { app ->
                                        vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                            vm.uninstallApp(app)
                                        }))
                                    }
                                )
                                is S40Screen.J2meRunner -> J2meRunnerScreen(
                                    snapshot = j2meSnap,
                                    settings = settings,
                                    onKey = { vm.j2meRuntime.handleKey(it) }
                                )
                                is S40Screen.J2meInstaller -> J2meInstallerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                ) { name, vendor, ver, jad ->
                                    vm.installCustomJad(name, vendor, ver, jad)
                                }
                                is S40Screen.J2meCompatReport -> CompatReportScreen(settings)
                                is S40Screen.PermissionManagerScreen -> PermissionManagerScreen(
                                    apps = j2meApps,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenAppPerms = { vm.navigateTo(S40Screen.AppPermissionDetail(it)) },
                                    onOpenHistory = { vm.navigateTo(S40Screen.PermissionHistory) },
                                    onResetAll = { vm.resetAllPermissions() }
                                )
                                is S40Screen.AppPermissionDetail -> {
                                    val app = j2meApps.find { it.id == cur.appId }
                                    val declared = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
                                    AppPermissionDetailScreen(
                                        appId = cur.appId,
                                        appName = app?.name ?: cur.appId,
                                        declaredPermissions = declared,
                                        records = permRecords,
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onCycle = { perm -> vm.cycleAppPermission(cur.appId, app?.name ?: cur.appId, perm) },
                                        onResetApp = { vm.resetAppPermissions(cur.appId) }
                                    )
                                }
                                is S40Screen.PermissionHistory -> PermissionHistoryScreen(permLogs, settings) { vm.clearPermissionLogs() }
                                is S40Screen.WebHome -> NokiaBrowserHomeScreen(
                                    settings = settings,
                                    tabs = browserTabs,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserAddressBar -> NokiaBrowserAddressBarScreen(
                                    editorState = browserAddressEditor,
                                    bookmarks = bookmarks,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    textEditorState = addressEditorState
                                )
                                is S40Screen.WebBrowserView -> {
                                    if (!settings.mobileDataEnabled || settings.flightMode) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(settings.theme.screenBg)
                                                .padding(16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = if (settings.flightMode) "Flight mode active" else "Mobile data is off",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = settings.theme.textPrimary
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = if (settings.flightMode) {
                                                    "Turn off Flight mode to browse the web."
                                                } else {
                                                    "Turn on Mobile data (APN: ${settings.configApn}) in Connectivity to load pages."
                                                },
                                                fontSize = 12.sp,
                                                color = settings.theme.textSecondary,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                            Spacer(Modifier.height(14.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(settings.theme.accent)
                                                    .clickable {
                                                        if (settings.flightMode) vm.setSetting("flight_mode", "false")
                                                        else vm.setSetting("mobile_data_enabled", "true")
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                                            ) {
                                                Text(
                                                    text = if (settings.flightMode) "Turn off Flight mode" else "Enable Mobile data",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    } else {
                                        NokiaWebViewportScreen(
                                            url = browserUrl,
                                            settings = settings,
                                            focusHighlight = browserFocusHighlight,
                                            pageInfo = browserPageInfo,
                                            tabs = browserTabs,
                                            scrollDelta = browserScrollDelta,
                                            scrollEdgeEvent = browserScrollEdgeEvent,
                                            activateEvent = browserClickEvent,
                                            backEvent = browserBackEvent,
                                            forwardEvent = browserForwardEvent,
                                            reloadEvent = browserReloadEvent,
                                            stopEvent = browserStopEvent,
                                            injectTextEvent = browserInjectTextEvent,
                                            pointerState = browserPointerState,
                                            selectionState = browserSelectionState,
                                            readSelectionEvent = browserReadSelectionEvent,
                                            pasteIntoPageEvent = browserPastePageEvent,
                                            inspectPointerEvent = browserInspectPointerEvent,
                                            onSelectionAndCaretUpdate = { hs, sel, ed, href ->
                                                vm.onBrowserSelectionAndCaretUpdate(hs, sel, ed, href)
                                            },
                                            onPointerHoverResult = { t, l, h, e ->
                                                vm.onBrowserPointerHoverResult(t, l, h, e)
                                            },
                                            onSelectionReadResult = { vm.onBrowserSelectionReadResult(it) },
                                            onUrlChanged = { vm.syncCurrentBrowserUrl(it) },
                                            onNavigationMeta = { u, title, prog, loading, sslWarn, errTxt, canBack, canFwd ->
                                                vm.updateBrowserNavigationMeta(u, title, prog, loading, sslWarn, errTxt, canBack, canFwd)
                                            },
                                            onFocusNodesScanned = { vm.onBrowserFocusNodesScanned(it) },
                                            onDownloadRequested = { fileName, dlUrl, mime, bytes ->
                                                vm.recordBrowserDownload(fileName, dlUrl, mime, bytes)
                                            },
                                            onShowFileChooser = { callback, params ->
                                                pendingBrowserFileCallback?.onReceiveValue(null)
                                                pendingBrowserFileCallback = callback
                                                val chooserIntent = S40FilePicker.buildBrowserChooserIntent(params)
                                                try {
                                                    browserChooserLauncher.launch(chooserIntent)
                                                    true
                                                } catch (_: Exception) {
                                                    pendingBrowserFileCallback = null
                                                    callback.onReceiveValue(null)
                                                    vm.showToast("No file picker available")
                                                    true
                                                }
                                            },
                                            onOpenConnectivity = { vm.navigateTo(S40Screen.ConnectivitySettings) }
                                        )
                                    }
                                }
                                is S40Screen.BookmarksList -> BookmarksListScreen(
                                    folder = cur.folder,
                                    bookmarks = bookmarks,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenUrl = { vm.navigateTo(S40Screen.WebBrowserView(it)) }
                                )
                                is S40Screen.BrowserDownloads -> NokiaBrowserDownloadsScreen(
                                    downloads = browserDownloads,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserTabs -> NokiaBrowserTabsScreen(
                                    tabs = browserTabs,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserPageInfo -> NokiaBrowserPageInfoScreen(
                                    pageInfo = browserPageInfo,
                                    settings = settings
                                )
                                is S40Screen.BrowserSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("JavaScript", if (settings.browserJs) "Enabled" else "Off") { vm.setSetting("browser_js", (!settings.browserJs).toString()) },
                                        Triple("Load images", if (settings.browserImages) "Yes" else "No") { vm.setSetting("browser_images", (!settings.browserImages).toString()) },
                                        Triple("Cookies", if (settings.browserCookiesEnabled) "Allowed" else "Blocked") { vm.setSetting("browser_cookies", (!settings.browserCookiesEnabled).toString()) },
                                        Triple("512MB Low-RAM", if (settings.browserLowRamMode) "On" else "Off") { vm.setSetting("browser_low_ram", (!settings.browserLowRamMode).toString()) },
                                        Triple("Page zoom", "${settings.browserZoomPercent}%") {
                                            val steps = listOf(85, 100, 115, 130, 150)
                                            val next = steps[(steps.indexOf(settings.browserZoomPercent) + 1) % steps.size]
                                            vm.setSetting("browser_zoom", next.toString())
                                        },
                                        Triple("Text scale", "${settings.browserTextScalePercent}%") {
                                            val steps = listOf(85, 100, 115, 130)
                                            val next = steps[(steps.indexOf(settings.browserTextScalePercent) + 1) % steps.size]
                                            vm.setSetting("browser_text_scale", next.toString())
                                        },
                                        Triple("Search engine", settings.browserSearchEngine) {
                                            val engines = listOf("Google", "DuckDuckGo", "Wikipedia")
                                            val next = engines[(engines.indexOf(settings.browserSearchEngine) + 1) % engines.size]
                                            vm.setSetting("browser_search_engine", next)
                                        },
                                        Triple("Home page", settings.browserHome.removePrefix("https://").take(14)) {
                                            vm.showDialog(S40Dialog("Home page", "Default HTTPS URL:", isInput = true, inputLabel = "URL", inputInitial = settings.browserHome, onConfirmText = {
                                                vm.setSetting("browser_home", com.example.engine.BrowserEnvironment.normalizeHttpsUrl(it, settings.configTlsRequired))
                                            }))
                                        },
                                        Triple("Engine", NokiaBrowserFacade.engineDiagnosticSummary(context).take(16)) {
                                            vm.showToast(NokiaBrowserFacade.engineDiagnosticSummary(context))
                                        },
                                        Triple("System browser", com.example.engine.BrowserEnvironment.defaultBrowserLabel(context).take(14)) {
                                            if (!com.example.engine.BrowserEnvironment.openInSystemBrowser(context, settings.browserHome)) {
                                                vm.showToast("No external browser found")
                                            }
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.ActiveCall -> Unit
                            }
                        }
                    }

                    // Bottom Softkey Bar (hidden during full-screen Java games/apps, just like Nokia S40)
                    if (!isFullScreenGame) {
                        val standbyLeftLabel = if (settings.leftSoftShortcut == "go_to") strings.goTo else shortcutLabel(settings.leftSoftShortcut)
                        val standbyRightLabel = if (settings.rightSoftShortcut == "contacts") strings.names else shortcutLabel(settings.rightSoftShortcut)
                        S40SoftkeyBar(
                            leftLabel = if (keyguardLocked) strings.unlock else if (isStandby) standbyLeftLabel else screen.leftSoftLabel,
                            centerLabel = if (keyguardLocked) "" else if (isStandby) {
                                if (standbyFocusIdx >= 0) "Open" else strings.menu
                            } else screen.centerSoftLabel,
                            rightLabel = if (keyguardLocked) "" else if (isStandby) {
                                if (standbyFocusIdx >= 0) strings.back else standbyRightLabel
                            } else if (screen.rightSoftLabel == "Back") strings.back else screen.rightSoftLabel,
                            theme = settings.theme,
                            transparentOnStandby = isStandby,
                            onLeftClick = { vm.onKeyPress(S40Key.SOFT_LEFT) },
                            onCenterClick = { vm.onKeyPress(S40Key.SELECT) },
                            onRightClick = { vm.onKeyPress(S40Key.SOFT_RIGHT) }
                        )
                    }
                }
            }
        }

        // Physical LCD Brightness / Battery Saver / Sleep Mode Dimming Scrim (non-blocking)
        val dimAlpha = ((5 - settings.displayBrightness).coerceIn(0, 4) * 0.11f +
            (if (settings.batterySaver) 0.12f else 0f) +
            (if (settings.sleepMode) 0.08f else 0f)).coerceIn(0f, 0.58f)
        if (bootState == S40BootState.STANDBY && dimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha))
            )
        }

        if (bootState == S40BootState.STANDBY && isScreenSaverActive) {
            S40ScreenSaverOverlay(
                settings = settings,
                nowMillis = nowMillis,
                keyguardLocked = keyguardLocked,
                onWake = { vm.wakeScreen() }
            )
        }

        // System Overlays
        if (contextMenu.isNotEmpty()) {
            S40ContextMenuOverlay(
                options = contextMenu,
                selectedIdx = contextMenuIdx,
                theme = settings.theme,
                onSelect = {
                    vm.closeContextMenu()
                    it.action()
                },
                onDismiss = { vm.closeContextMenu() }
            )
        }
        dialog?.let { d ->
            S40DialogOverlay(
                dialog = d,
                inputText = dialogInput,
                onInputChange = { vm.setDialogInput(it) },
                theme = settings.theme,
                onConfirm = { vm.confirmDialog() },
                onDismiss = { vm.dismissDialog() }
            )
        }
        pendingPerm?.let { req ->
            S40PermissionPromptOverlay(
                request = req,
                selectedIdx = selectedPermIdx,
                theme = settings.theme,
                onDecision = { vm.respondPermission(it) }
            )
        }
        progressOverlay?.let { prog ->
            S40ProgressOverlay(
                title = prog.title,
                subtitle = prog.subtitle,
                progress = prog.progress,
                theme = settings.theme
            )
        }
        inCall?.let { call ->
            S40ActiveCallOverlay(
                call = call,
                theme = settings.theme,
                onMute = { vm.onKeyPress(S40Key.SOFT_LEFT) },
                onSpeaker = { vm.onKeyPress(S40Key.SOFT_RIGHT) },
                onEnd = { vm.endCall() }
            )
        }
        ringingAlarm?.let { al ->
            S40AlarmRingingOverlay(alarm = al, onStop = { vm.stopRingingAlarm() })
        }
        toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xEE101824))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }
        }
    }
}

private val shortcutCycleIds = listOf(
    "camera", "contacts", "create_sms", "gallery", "files",
    "games", "apps", "music", "radio", "browser",
    "calendar", "alarms", "notes", "calculator", "bluetooth", "profiles", "dual_sim", "flashlight"
)

private val leftSoftCycleIds = listOf("go_to") + shortcutCycleIds
private val rightSoftCycleIds = listOf("contacts") + shortcutCycleIds.filter { it != "contacts" }

private val timeZoneList = listOf(
    "GMT+00:00", "GMT+01:00", "GMT+02:00", "GMT+03:00", "GMT+04:00",
    "GMT+05:30", "GMT+06:00", "GMT+08:00", "GMT+09:00", "GMT-05:00", "GMT-08:00"
)

private fun shortcutLabel(id: String): String = when (id) {
    "go_to" -> "Go to"
    "camera" -> "Camera"
    "contacts" -> "Contacts"
    "create_sms" -> "Create message"
    "gallery" -> "Gallery"
    "files" -> "Files"
    "games" -> "Games"
    "apps" -> "Apps"
    "music" -> "Music player"
    "radio" -> "FM Radio"
    "browser" -> "Internet"
    "calendar" -> "Calendar"
    "alarms" -> "Alarm clock"
    "notes" -> "Notes"
    "calculator" -> "Calculator"
    "bluetooth" -> "Bluetooth"
    "profiles" -> "Profiles"
    "dual_sim" -> "Dual SIM"
    "flashlight" -> "Flashlight"
    else -> id
}

private data class PendingImportRequest(
    val folder: String? = null,
    val autoInstallJar: Boolean = false,
    val onImported: ((FileItemEntity) -> Unit)? = null
)

