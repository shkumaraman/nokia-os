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
}
