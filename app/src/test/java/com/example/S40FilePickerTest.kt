package com.example

import com.example.platform.S40FilePicker
import com.example.platform.S40PickKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class S40FilePickerTest {

    @Test
    fun routesVisualMediaToPhotoPickerAndDocsToSaf() {
        assertEquals(S40PickKind.IMAGE, S40FilePicker.kindForMimeHint("image/*"))
        assertEquals(S40PickKind.VIDEO, S40FilePicker.kindForMimeHint("video/*"))
        assertEquals(S40PickKind.JAVA_APP, S40FilePicker.kindForMimeHint("application/java-archive"))
        assertTrue(S40FilePicker.shouldUsePhotoPicker(arrayOf("image/*", "video/mp4")))
        assertFalse(S40FilePicker.shouldUsePhotoPicker(arrayOf("application/pdf", "image/*")))
    }

    @Test
    fun resolvesBrowserAcceptExtensionsAndMimeTypes() {
        val resolved = S40FilePicker.resolveBrowserAcceptTypes(arrayOf(".jar,.jad,image/png"))
        assertArrayEquals(
            arrayOf("application/java-archive", "text/vnd.sun.j2me.app-descriptor", "image/png"),
            resolved
        )
    }
}
