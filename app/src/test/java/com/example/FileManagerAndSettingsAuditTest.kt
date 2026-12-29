package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.browser.BrowserAddressEditorState
import com.example.browser.ui.NokiaBrowserAddressBarScreen
import com.example.data.PermissionRecordEntity
import com.example.engine.FileStorageEngine
import com.example.engine.PermissionDecision
import com.example.engine.S40Settings
import com.example.engine.SandboxPermission
import com.example.ui.S40DialogOverlay
import com.example.ui.screens.AppPermissionDetailScreen
import com.example.model.S40Dialog
import com.example.model.S40ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileManagerAndSettingsAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun folderDisplayName_usesAppsAndGamesWithoutJarJargon() {
        assertEquals("Apps & games", FileStorageEngine.folderDisplayName("Apps"))
        assertEquals("Music files", FileStorageEngine.folderDisplayName("Music"))
        assertEquals("MyDocs", FileStorageEngine.folderDisplayName("MyDocs"))
        assertEquals("MyDocs", FileStorageEngine.sanitizeFolderName("../MyDocs/"))
    }

    @Test
    fun customFolderCrud_worksOnDiskAndProtectsBuiltInFolders() {
        val ctx = RuntimeEnvironment.getApplication()
        assertTrue(FileStorageEngine.isBuiltInFolder("Apps"))
        assertFalse(FileStorageEngine.isBuiltInFolder("Projects"))
        assertNull(FileStorageEngine.renameFolderOnDisk(ctx, "Apps", "RenamedApps"))
        assertFalse(FileStorageEngine.deleteFolderOnDisk(ctx, "Apps"))

        val created = FileStorageEngine.createFolderOnDisk(ctx, "Projects")
        assertNotNull(created)
        assertTrue(FileStorageEngine.listCustomFolders(ctx).contains("Projects"))

        val renamed = FileStorageEngine.renameFolderOnDisk(ctx, "Projects", "WorkDocs")
        assertNotNull(renamed)
        assertFalse(FileStorageEngine.listCustomFolders(ctx).contains("Projects"))
        assertTrue(FileStorageEngine.listCustomFolders(ctx).contains("WorkDocs"))

        assertTrue(FileStorageEngine.deleteFolderOnDisk(ctx, "WorkDocs"))
        assertFalse(FileStorageEngine.listCustomFolders(ctx).contains("WorkDocs"))
    }

    @Test
    fun browserAddressBar_showsCleanBadgeWithoutHashModeHint() {
        composeRule.setContent {
            NokiaBrowserAddressBarScreen(
                editorState = BrowserAddressEditorState(),
                bookmarks = emptyList(),
                settings = S40Settings(),
                selectedIndex = 0,
                inputModeBadge = "हि"
            )
        }
        composeRule.onNodeWithText("हि").assertIsDisplayed()
        composeRule.onNodeWithText("# mode", substring = true).assertDoesNotExist()
    }

    @Test
    fun dialogOverlay_doesNotShowHashSwitchHint() {
        composeRule.setContent {
            S40DialogOverlay(
                dialog = S40Dialog("Rename", "File name:", isInput = true, inputLabel = "Name"),
                inputText = "photo.jpg",
                onInputChange = {},
                theme = S40ThemePreset.NOKIA_BLUE,
                inputModeBadge = "Abc",
                onConfirm = {},
                onDismiss = {}
            )
        }
        composeRule.onNodeWithText("Abc").assertIsDisplayed()
        composeRule.onNodeWithText("#", substring = true).assertDoesNotExist()
    }

    @Test
    fun appPermissionDetail_showsDeniedStatusResetAndUninstallControls() {
        composeRule.setContent {
            AppPermissionDetailScreen(
                appId = "demo_app",
                appName = "Demo App",
                declaredPermissions = listOf(SandboxPermission.LOCATION, SandboxPermission.CAMERA),
                records = listOf(
                    PermissionRecordEntity("demo_app", SandboxPermission.LOCATION.id, PermissionDecision.DONT_ALLOW.id),
                    PermissionRecordEntity("demo_app", SandboxPermission.CAMERA.id, PermissionDecision.WHILE_USING.id)
                ),
                settings = S40Settings(),
                appMetaSubtitle = "v1.2 • Demo Vendor • 42 KB",
                onCycle = {},
                onResetApp = {},
                onUninstallApp = {}
            )
        }
        composeRule.onNodeWithText("Denied").assertIsDisplayed()
        composeRule.onNodeWithText("Allowed").assertIsDisplayed()
        composeRule.onNodeWithTag("app_detail_reset_perms_button").assertIsDisplayed()
        composeRule.onNodeWithTag("app_detail_uninstall_button").assertIsDisplayed()
    }

    @Test
    fun fileManagerHome_startsWithSelectableStorageDriveAndListsCustomFolders() {
        val ctx = RuntimeEnvironment.getApplication()
        val created = FileStorageEngine.createFolderOnDisk(ctx, "UserDocs")
        assertNotNull(created)
        try {
            val rows = com.example.ui.screens.buildFileManagerHomeRows(ctx, "Phone", null)
            assertTrue(rows.isNotEmpty())
            val first = rows.first()
            assertTrue(first is com.example.ui.screens.FileManagerHomeRow.StorageDrive)
            assertEquals("Phone", (first as com.example.ui.screens.FileManagerHomeRow.StorageDrive).storageId)
            assertTrue(
                rows.any {
                    it is com.example.ui.screens.FileManagerHomeRow.FolderRow && it.folderKey == "UserDocs"
                }
            )
        } finally {
            FileStorageEngine.deleteFolderOnDisk(ctx, "UserDocs")
        }
    }

    @Test
    fun fileManagerRootAndClipboard_supportCopyMoveRenamePasteDelete() {
        val ctx = RuntimeEnvironment.getApplication()
        FileStorageEngine.syncNativeStorageRoots(ctx)
        val srcDir = FileStorageEngine.createFolderOnDisk(ctx, "AlphaDir", "Phone", "")
        val dstDir = FileStorageEngine.createFolderOnDisk(ctx, "BetaDir", "Phone", "")
        assertNotNull(srcDir)
        assertNotNull(dstDir)
        try {
            val saved = FileStorageEngine.writeTextFile(ctx, "AlphaDir", "hello.txt", "nokia os", "Phone")
            assertTrue(saved.exists())

            // Root index exposes both custom folders alongside built-in folders
            val rootEntries = FileStorageEngine.listDirectoryEntries(
                context = ctx,
                relPath = "",
                storage = "Phone",
                dbFiles = emptyList(),
                sortMode = com.example.viewmodel.FileSortMode.NAME,
                includeDirectories = true
            )
            assertTrue(rootEntries.any { it is com.example.engine.FileBrowserEntry.Directory && it.relPath == "AlphaDir" })
            assertTrue(rootEntries.any { it is com.example.engine.FileBrowserEntry.Directory && it.relPath == "BetaDir" })

            // Rename via context-aware OS bridge overload
            val renamed = FileStorageEngine.renameFileOnDisk(ctx, saved.absolutePath, "renamed.txt")
            assertNotNull(renamed)
            assertEquals("renamed.txt", renamed!!.name)

            // Copy -> Paste preserves source and clipboard
            com.example.nativeos.NokiaNativeBridge.fsSetClipboard(
                com.example.nativeos.NokiaNativeBridge.FileClipboardOp.COPY,
                "Phone",
                "AlphaDir/renamed.txt",
                "renamed.txt",
                false
            )
            val copiedRel = com.example.nativeos.NokiaNativeBridge.fsPasteClipboard("Phone", "BetaDir")
            assertEquals("BetaDir/renamed.txt", copiedRel)
            assertTrue(com.example.nativeos.NokiaNativeBridge.fsClipboard().hasItem)

            // Move (Cut) -> Paste removes source and clears clipboard
            com.example.nativeos.NokiaNativeBridge.fsSetClipboard(
                com.example.nativeos.NokiaNativeBridge.FileClipboardOp.MOVE,
                "Phone",
                "AlphaDir/renamed.txt",
                "renamed.txt",
                false
            )
            val movedRel = com.example.nativeos.NokiaNativeBridge.fsPasteClipboard("Phone", "Others")
            assertEquals("Others/renamed.txt", movedRel)
            assertFalse(com.example.nativeos.NokiaNativeBridge.fsClipboard().hasItem)
            assertFalse(renamed.exists())
            assertTrue(FileStorageEngine.deleteFileOnDisk(ctx, java.io.File(FileStorageEngine.rootDir(ctx), "Others/renamed.txt").absolutePath))
        } finally {
            com.example.nativeos.NokiaNativeBridge.fsClearClipboard()
            FileStorageEngine.deleteFolderOnDisk(ctx, "AlphaDir", "Phone")
            FileStorageEngine.deleteFolderOnDisk(ctx, "BetaDir", "Phone")
        }
    }

    @Test
    fun nokiaOsJarValidation_enforces32MbCap() {
        val cap = com.example.nativeos.NokiaNativeBridge.MAX_JAR_FILE_BYTES
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.MISSING_OR_EMPTY,
            com.example.nativeos.NokiaNativeBridge.fsValidateJarSize(0L)
        )
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.OK,
            com.example.nativeos.NokiaNativeBridge.fsValidateJarSize(cap)
        )
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.TOO_LARGE,
            com.example.nativeos.NokiaNativeBridge.fsValidateJarSize(cap + 1L)
        )
    }

    @Test
    fun nokiaOsTelephonyAndPermissions_enforcePolicyAndMmiParsing() {
        val bridge = com.example.nativeos.NokiaNativeBridge
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.CallAuthResult.ALLOW_EMERGENCY,
            bridge.telEvaluateCall(
                "112",
                false,
                com.example.nativeos.NokiaNativeBridge.SimStateId.ABSENT,
                true,
                true,
                true,
                true,
                false
            )
        )
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.CallAuthResult.ERR_BARRED_INTERNATIONAL,
            bridge.telEvaluateCall(
                "+441234",
                false,
                com.example.nativeos.NokiaNativeBridge.SimStateId.READY,
                false,
                false,
                true,
                false,
                true
            )
        )
        assertEquals(
            com.example.nativeos.NokiaNativeBridge.CallAuthResult.ERR_MMI_COMMAND,
            bridge.telEvaluateCall(
                "*#06#",
                false,
                com.example.nativeos.NokiaNativeBridge.SimStateId.READY,
                false,
                false,
                false,
                false,
                true
            )
        )
        val divert = bridge.telParseMmi("**21*9876543210#")
        assertEquals(com.example.nativeos.NokiaNativeBridge.MmiCommandType.ACTIVATE_DIVERT_ALL, divert.type)
        assertEquals("9876543210", divert.arg1)

        val sms = bridge.telSmsSegments("Hello €")
        assertFalse(sms.isUnicode)
        assertEquals(1, sms.parts)
        assertEquals(8, sms.unitCount)

        val uni = bridge.telSmsSegments("नमस्ते")
        assertTrue(uni.isUnicode)
        assertEquals(70, uni.singlePartLimit)

        val declared = com.example.engine.PermissionManager.declaredPermissionsFromManifest(
            "MIDlet-Permissions: javax.microedition.io.Connector.http, javax.wireless.messaging.sms.send"
        )
        assertEquals(listOf(SandboxPermission.INTERNET, SandboxPermission.SMS), declared)
        bridge.permSetSessionGrant("test_app", SandboxPermission.CAMERA.ordinal, true)
        assertTrue(bridge.permHasSessionGrant("test_app", SandboxPermission.CAMERA.ordinal))
        bridge.permClearSessionForApp("test_app")
        assertFalse(bridge.permHasSessionGrant("test_app", SandboxPermission.CAMERA.ordinal))
    }
}
