package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileItemEntity
import com.example.engine.EditorFilter
import com.example.engine.EditorTextColor
import com.example.engine.EditorTextPosition
import com.example.engine.ImageEditState
import com.example.engine.NokiaImageEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageEditorTest {

    @Test
    fun editOperationsUndoAndResetWorkCleanly() {
        var state = ImageEditState(fileId = 42L)
        assertFalse(state.hasChanges)

        state = NokiaImageEditor.rotateRight(state)
        assertEquals(90, state.rotationDeg)
        assertTrue(state.hasChanges)

        state = NokiaImageEditor.rotateLeft(state)
        assertEquals(0, state.rotationDeg)

        state = NokiaImageEditor.rotateLeft(state)
        assertEquals(270, state.rotationDeg)

        state = NokiaImageEditor.rotate180(state)
        assertEquals(90, state.rotationDeg)

        state = NokiaImageEditor.rotateBy(state, -15)
        assertEquals(75, state.rotationDeg)

        state = NokiaImageEditor.rotateBy(state, 15)
        assertEquals(90, state.rotationDeg)

        state = NokiaImageEditor.resetRotation(state)
        assertEquals(0, state.rotationDeg)

        state = NokiaImageEditor.undo(state)
        assertEquals(90, state.rotationDeg)

        state = NokiaImageEditor.toggleFlipH(state)
        assertTrue(state.flipH)

        state = NokiaImageEditor.toggleFlipV(state)
        assertTrue(state.flipV)

        state = NokiaImageEditor.setOverlayText(state, "  Hello Nokia  ")
        assertEquals("Hello Nokia", state.overlayText)

        state = NokiaImageEditor.cycleTextColor(state)
        assertEquals(EditorTextColor.BLACK, state.textColor)

        state = NokiaImageEditor.cycleTextPosition(state)
        assertEquals(EditorTextPosition.TOP, state.textPosition)

        // Undo reverts position then color then text
        state = NokiaImageEditor.undo(state)
        assertEquals(EditorTextPosition.BOTTOM, state.textPosition)

        state = NokiaImageEditor.undo(state)
        assertEquals(EditorTextColor.WHITE, state.textColor)

        state = NokiaImageEditor.clearText(state)
        assertEquals("", state.overlayText)

        // Reset restores defaults while keeping undo entry
        state = NokiaImageEditor.resetAll(state)
        assertEquals(0, state.rotationDeg)
        assertFalse(state.flipH)
        assertFalse(state.flipV)
        assertFalse(state.hasChanges)

        state = NokiaImageEditor.undo(state)
        assertEquals(90, state.rotationDeg)
        assertTrue(state.flipH)
        assertTrue(state.flipV)
    }

    @Test
    fun renderEditedBitmapSwapsDimensionsOn90RotateAndPreservesFlip() {
        val src = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val state = ImageEditState(
            fileId = 1L,
            rotationDeg = 90,
            flipH = true,
            overlayText = "NOKIA",
            textColor = EditorTextColor.YELLOW,
            textPosition = EditorTextPosition.CENTER
        )
        val out = NokiaImageEditor.renderEditedBitmap(src, state)
        assertEquals(60, out.width)
        assertEquals(120, out.height)
        src.recycle()
        out.recycle()
    }

    @Test
    fun saveEditedImageWritesValidJpegCopy() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tempSrc = java.io.File(app.cacheDir, "sample_src.png")
        val srcBmp = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.DKGRAY)
        }
        FileOutputStream(tempSrc).use { srcBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        srcBmp.recycle()

        val sourceEntity = FileItemEntity(
            id = 99L,
            name = "sample_src.png",
            folder = "Images",
            storage = "Phone",
            mimeType = "image/png",
            sizeKb = 2,
            resourceKey = tempSrc.absolutePath
        )
        val editState = ImageEditState(
            fileId = 99L,
            rotationDeg = 90,
            flipV = true,
            overlayText = "Classic OS",
            textColor = EditorTextColor.WHITE,
            textPosition = EditorTextPosition.BOTTOM
        )
        val saved = NokiaImageEditor.saveEditedImage(app, sourceEntity, editState)
        assertNotNull("Edited JPEG file should be saved", saved)
        assertTrue(saved!!.exists() && saved.length() > 0L)
        assertTrue(saved.name.endsWith(".jpg"))
        assertTrue(saved.name.contains("_edit_"))

        saved.delete()
        tempSrc.delete()
    }

    @Test
    fun slideshowControlsWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = com.example.viewmodel.S40ViewModel(app)
        assertFalse("Empty list must not open slideshow", vm.openSlideshow(null, emptyList()))

        val imgs = listOf(
            FileItemEntity(id = 1L, name = "a.jpg", folder = "Images", storage = "Phone", mimeType = "image/jpeg", sizeKb = 10, resourceKey = "nokia_blue"),
            FileItemEntity(id = 2L, name = "b.jpg", folder = "Images", storage = "Phone", mimeType = "image/jpeg", sizeKb = 10, resourceKey = "xpress_red"),
            FileItemEntity(id = 3L, name = "c.jpg", folder = "Images", storage = "Phone", mimeType = "image/jpeg", sizeKb = 10, resourceKey = "emerald_silk")
        )
        assertTrue(vm.openSlideshow(startFileId = 2L, imageFiles = imgs))
        assertEquals(1, vm.slideshowState.value.currentIndex)
        assertTrue(vm.slideshowState.value.isPlaying)

        vm.stepSlideshow(+1, imgs.size)
        assertEquals(2, vm.slideshowState.value.currentIndex)
        vm.stepSlideshow(+1, imgs.size)
        assertEquals(0, vm.slideshowState.value.currentIndex)
        vm.stepSlideshow(-1, imgs.size)
        assertEquals(2, vm.slideshowState.value.currentIndex)

        vm.toggleSlideshowPlay()
        assertFalse(vm.slideshowState.value.isPlaying)

        assertEquals(3, vm.slideshowState.value.intervalSec)
        vm.cycleSlideshowSpeed()
        assertEquals(5, vm.slideshowState.value.intervalSec)
        vm.cycleSlideshowSpeed()
        assertEquals(2, vm.slideshowState.value.intervalSec)
        vm.cycleSlideshowSpeed()
        assertEquals(3, vm.slideshowState.value.intervalSec)

        assertFalse(vm.slideshowState.value.shuffle)
        vm.toggleSlideshowShuffle()
        assertTrue(vm.slideshowState.value.shuffle)
    }

    @Test
    fun filterAndBrightnessAdjustmentsRenderAndUndoCleanly() {
        var state = ImageEditState(fileId = 77L)
        assertEquals(null, NokiaImageEditor.colorMatrixArrayFor(state.filter, state.brightness))

        state = NokiaImageEditor.cycleFilter(state)
        assertEquals(EditorFilter.BW, state.filter)
        assertTrue(state.hasChanges)
        assertNotNull(NokiaImageEditor.colorMatrixArrayFor(state.filter, state.brightness))

        state = NokiaImageEditor.cycleBrightness(state)
        assertEquals(20, state.brightness)

        state = NokiaImageEditor.cycleBrightness(state)
        assertEquals(40, state.brightness)

        state = NokiaImageEditor.cycleBrightness(state)
        assertEquals(-40, state.brightness)

        // Verify ColorMatrix arrays for B&W (identical RGB rows) and brightness offset (+30f for +20 step)
        val bwMatrix = NokiaImageEditor.colorMatrixArrayFor(EditorFilter.BW, 0)!!
        assertEquals(bwMatrix[0], bwMatrix[5], 0.001f)
        assertEquals(bwMatrix[1], bwMatrix[6], 0.001f)
        assertEquals(bwMatrix[2], bwMatrix[7], 0.001f)
        assertEquals(1.0f, bwMatrix[0] + bwMatrix[1] + bwMatrix[2], 0.001f)

        val briMatrix = NokiaImageEditor.colorMatrixArrayFor(EditorFilter.SEPIA, 20)!!
        assertEquals(30f, briMatrix[4], 0.001f)
        assertEquals(30f, briMatrix[9], 0.001f)
        assertEquals(30f, briMatrix[14], 0.001f)

        val src = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val bwBmp = NokiaImageEditor.renderEditedBitmap(
            src,
            ImageEditState(fileId = 77L, filter = EditorFilter.BW, brightness = 20)
        )
        assertEquals(32, bwBmp.width)
        assertEquals(32, bwBmp.height)
        src.recycle()
        bwBmp.recycle()

        // Undo & resetAll restore Normal filter and 0 brightness
        state = NokiaImageEditor.undo(state)
        assertEquals(40, state.brightness)
        state = NokiaImageEditor.resetAll(state)
        assertEquals(EditorFilter.NORMAL, state.filter)
        assertEquals(0, state.brightness)
        assertFalse(state.hasChanges)
    }
}
