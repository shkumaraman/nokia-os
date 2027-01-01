package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContactEntity
import com.example.engine.BootCrashManager
import com.example.engine.S40Settings
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.platform.NokiaShare
import com.example.platform.ShareRequest
import com.example.platform.ShareTarget
import com.example.ui.S40ShareSheetOverlay
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SymbianShareSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
    }

    private fun awaitCondition(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue("Condition was not satisfied within ${timeoutMs}ms", predicate())
    }

    @Test
    fun nokiaShareOpensNativeSheetAndSupportsMessageContactAndNotes() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.saveContact(ContactEntity(name = "Asha", phone = "9811002233"))
        awaitCondition { vm.contacts.value.any { it.phone == "9811002233" } }

        // 1. shareUrl opens native sheet (not Android chooser)
        val urlRes = NokiaShare.shareUrl("https://nokia.example/page", title = "Nokia Page")
        assertTrue(urlRes.isSuccess)
        assertEquals("https://nokia.example/page", vm.shareSheetRequest.value?.url)

        // 2. Contact picker flow via ShareTarget.CONTACT_SMS
        vm.executeShareTarget(ShareTarget.CONTACT_SMS)
        assertTrue(vm.shareSheetPickingContact.value)

        // Back key returns to target list first, then closes sheet
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertFalse(vm.shareSheetPickingContact.value)
        assertEquals("Nokia Page", vm.shareSheetRequest.value?.title)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.shareSheetRequest.value)

        // 3. Pick contact -> opens MessageCompose(SMS) pre-filled with contact phone + text
        NokiaShare.shareText("Meet at 5pm", title = "Invite")
        vm.executeShareTarget(ShareTarget.CONTACT_SMS)
        val asha = vm.contacts.value.first { it.phone == "9811002233" }
        vm.shareToContact(asha)
        val compose = vm.currentScreen.value as S40Screen.MessageCompose
        assertEquals("SMS", compose.type)
        assertEquals("9811002233", compose.initialRecipient)
        assertEquals("Meet at 5pm", compose.initialBody)

        // 4. Save to Notes
        NokiaShare.shareText("Remember charger", title = "Reminder")
        vm.executeShareTarget(ShareTarget.NOTES)
        awaitCondition { vm.notes.value.any { it.body == "Remember charger" } }
    }

    @Test
    fun shareSheetOverlayShowsNativeTargets() {
        composeRule.setContent {
            S40ShareSheetOverlay(
                request = ShareRequest(title = "Share link", url = "https://nokia.example"),
                contacts = listOf(ContactEntity(name = "Asha", phone = "9811002233")),
                pickingContact = false,
                selectedIdx = 0,
                theme = S40Settings().theme,
                onSelectTarget = {},
                onPickContact = {},
                onBackToTargets = {},
                onDismiss = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_sheet_overlay").assertIsDisplayed()
        ShareTarget.entries.forEach { target ->
            composeRule.onNodeWithTag("share_target_list").performScrollToNode(hasText(target.label))
            composeRule.onNodeWithText(target.label).assertIsDisplayed()
        }
    }

    @Test
    fun fileManagerShareReadsTextFileAndRoutesThroughNativeSheet() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val tempFile = java.io.File.createTempFile("nokia_note_", ".txt", app.cacheDir)
        val tempPhoto = java.io.File.createTempFile("nokia_photo_", ".jpg", app.cacheDir)
        try {
            tempFile.writeText("Nokia OS File Manager share content", Charsets.UTF_8)
            val entity = com.example.data.FileItemEntity(
                name = tempFile.name,
                folder = "Others",
                mimeType = "text/plain",
                resourceKey = tempFile.absolutePath,
                contentText = ""
            )
            vm.shareFile(entity)
            val req = vm.shareSheetRequest.value
            assertEquals(tempFile.name, req?.title)
            assertEquals(tempFile.absolutePath, req?.filePath)
            assertEquals("Nokia OS File Manager share content", req?.text)

            vm.executeShareTarget(ShareTarget.NOTES)
            awaitCondition { vm.notes.value.any { it.body == "Nokia OS File Manager share content" } }

            // Non-text binary file copies display file name cleanly and opens MMS attachment in Message
            tempPhoto.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            val photoEntity = com.example.data.FileItemEntity(
                name = tempPhoto.name,
                folder = "Images",
                mimeType = "image/jpeg",
                resourceKey = tempPhoto.absolutePath,
                contentText = ""
            )
            vm.shareFile(photoEntity)
            vm.executeShareTarget(ShareTarget.COPY)
            assertEquals(tempPhoto.name, com.example.platform.NokiaClipboard.readText().text)

            vm.shareFile(photoEntity)
            vm.executeShareTarget(ShareTarget.MESSAGE_SMS)
            val mmsCompose = vm.currentScreen.value as S40Screen.MessageCompose
            assertEquals("MMS", mmsCompose.type)
            assertEquals(tempPhoto.absolutePath, mmsCompose.initialAttachmentPath)
        } finally {
            tempFile.delete()
            tempPhoto.delete()
        }
    }
}
