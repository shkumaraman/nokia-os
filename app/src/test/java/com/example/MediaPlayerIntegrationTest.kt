package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileItemEntity
import com.example.engine.BootCrashManager
import com.example.engine.FileStorageEngine
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaPlayerIntegrationTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
    }

    @Test
    fun fileClassificationStrictlyIdentifiesVideoAndAudio() {
        assertTrue(FileStorageEngine.isVideoFile("CAM_20261229.mp4", "video/mp4", "Videos"))
        assertTrue(FileStorageEngine.isVideoFile("clip.3gp", null, "Others"))
        assertTrue(FileStorageEngine.isVideoFile("movie.mkv", "application/octet-stream", "Videos"))
        assertTrue(FileStorageEngine.isVideoFile("stream.webm", null, "Others"))
        assertFalse(FileStorageEngine.isVideoFile("notes.txt", "text/plain", "Videos"))
        assertFalse(FileStorageEngine.isVideoFile("game.jar", "application/java-archive", "Videos"))

        assertTrue(FileStorageEngine.isAudioFile("song.mp3", "audio/mpeg", "Music"))
        assertTrue(FileStorageEngine.isAudioFile("memo.amr", "audio/amr", "Recordings"))
        assertTrue(FileStorageEngine.isAudioFile("track.m4a", null, "Others"))
        assertTrue(FileStorageEngine.isAudioFile("voice.wav", "audio/wav", "Music"))
        assertFalse(FileStorageEngine.isAudioFile("lyrics.txt", "text/plain", "Music"))
        assertFalse(FileStorageEngine.isAudioFile("video.mp4", "video/mp4", "Music"))
    }

    @Test
    fun openMediaFileRoutesVideoAudioAndPhotoCorrectly() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val videoFile = FileItemEntity(
            id = 901L,
            name = "VID_test.mp4",
            folder = "Videos",
            mimeType = "video/mp4",
            sizeKb = 128,
            resourceKey = "file:///nonexistent/VID_test.mp4"
        )
        vm.openMediaFile(videoFile)
        assertEquals(S40Screen.VideoPlayer(901L), vm.currentScreen.value)

        val audioFile = FileItemEntity(
            id = 902L,
            name = "song_test.mp3",
            folder = "Music",
            mimeType = "audio/mpeg",
            sizeKb = 64,
            resourceKey = "file:///nonexistent/song_test.mp3"
        )
        vm.openMediaFile(audioFile)
        assertEquals(S40Screen.MusicPlayer, vm.currentScreen.value)
        // Missing audio file must report real error instead of fake synth playback
        assertFalse(vm.mediaState.value.isPlaying)
        assertTrue(vm.mediaState.value.musicError?.isNotBlank() == true)

        val photoFile = FileItemEntity(
            id = 903L,
            name = "photo.jpg",
            folder = "Images",
            mimeType = "image/jpeg",
            sizeKb = 32,
            resourceKey = ""
        )
        vm.openMediaFile(photoFile)
        assertEquals(S40Screen.FileDetail(903L), vm.currentScreen.value)
    }

    @Test
    fun musicAndVideoKeypadControlsClampVolumeAndToggleModes() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        // Music player controls & honest empty state
        vm.navigateTo(S40Screen.MusicPlayer)
        vm.toggleMusicPlay()
        assertFalse("Empty music library must not fake playback", vm.mediaState.value.isPlaying)

        repeat(4) { vm.onKeyPress(S40Key.DPAD_UP) }
        assertEquals(100, vm.mediaState.value.musicVolumePercent)
        repeat(15) { vm.onKeyPress(S40Key.DPAD_DOWN) }
        assertEquals(0, vm.mediaState.value.musicVolumePercent)

        assertFalse(vm.mediaState.value.repeatOn)
        vm.onKeyPress(S40Key.STAR)
        assertTrue(vm.mediaState.value.repeatOn)

        assertFalse(vm.mediaState.value.shuffleOn)
        vm.onKeyPress(S40Key.HASH)
        assertTrue(vm.mediaState.value.shuffleOn)

        // Video player volume clamping
        vm.navigateTo(S40Screen.VideoPlayer(777L))
        repeat(5) { vm.onKeyPress(S40Key.DPAD_UP) }
        assertEquals(100, vm.mediaState.value.videoVolumePercent)
        repeat(12) { vm.onKeyPress(S40Key.DPAD_DOWN) }
        assertEquals(0, vm.mediaState.value.videoVolumePercent)

        // Back exits cleanly
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals(S40Screen.MusicPlayer, vm.currentScreen.value)
    }

    @Test
    fun deletingActiveMusicTrackStopsPlaybackStateCleanly() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val track = FileItemEntity(
            id = 999L,
            name = "missing_song.mp3",
            folder = "Music",
            mimeType = "audio/mpeg",
            sizeKb = 20,
            resourceKey = "file:///nonexistent/missing_song.mp3"
        )
        vm.playSpecificAudioFile(track)
        assertEquals(999L, vm.mediaState.value.activeMusicFileId)

        vm.deleteFile(track)
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        assertFalse(vm.mediaState.value.isPlaying)
        assertFalse(vm.mediaState.value.musicPaused)
        assertEquals(0, vm.mediaState.value.musicPositionMs)
    }

    @Test
    fun galleryPhotoViewerSupportsOneThreeZoomAndFourWayPan() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.FileDetail(903L))
        assertEquals(1.0f, vm.mediaState.value.viewerZoom, 0.001f)

        // At 1.0x zoom, D-pad Up/Down do not zoom or pan
        vm.onKeyPress(S40Key.DPAD_UP)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(1.0f, vm.mediaState.value.viewerZoom, 0.001f)
        assertEquals(0f, vm.mediaState.value.viewerPanY, 0.001f)

        // 3 zooms in, 1 zooms out
        vm.onKeyPress(S40Key.NUM_3)
        assertEquals(1.5f, vm.mediaState.value.viewerZoom, 0.001f)
        vm.onKeyPress(S40Key.NUM_3)
        assertEquals(2.0f, vm.mediaState.value.viewerZoom, 0.001f)

        // When zoomed, Up/Down/Left/Right pan the photo on all 4 axes
        vm.onKeyPress(S40Key.DPAD_UP)
        assertTrue(vm.mediaState.value.viewerPanY > 0f)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(0f, vm.mediaState.value.viewerPanY, 0.001f)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertTrue(vm.mediaState.value.viewerPanY < 0f)

        vm.onKeyPress(S40Key.DPAD_LEFT)
        assertTrue(vm.mediaState.value.viewerPanX > 0f)
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        assertEquals(0f, vm.mediaState.value.viewerPanX, 0.001f)
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        assertTrue(vm.mediaState.value.viewerPanX < 0f)

        // Zooming back out to 1.0x resets pan cleanly
        vm.onKeyPress(S40Key.NUM_1)
        assertEquals(1.5f, vm.mediaState.value.viewerZoom, 0.001f)
        vm.onKeyPress(S40Key.NUM_1)
        assertEquals(1.0f, vm.mediaState.value.viewerZoom, 0.001f)
        assertEquals(0f, vm.mediaState.value.viewerPanX, 0.001f)
        assertEquals(0f, vm.mediaState.value.viewerPanY, 0.001f)
    }

    @Test
    fun holdLeftRightDispatchesSeekInVideoAndMusicPlayers() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val events = mutableListOf<Pair<S40Key, Boolean>>()
        vm.activeScreenLongPressAction = { key, isRepeat ->
            events += key to isRepeat
            true
        }

        vm.navigateTo(S40Screen.VideoPlayer(777L))
        vm.onKeyLongPress(S40Key.DPAD_RIGHT, isRepeat = false)
        vm.onKeyLongPress(S40Key.DPAD_RIGHT, isRepeat = true)
        vm.onKeyLongPress(S40Key.DPAD_LEFT, isRepeat = false)
        assertEquals(
            listOf(
                S40Key.DPAD_RIGHT to false,
                S40Key.DPAD_RIGHT to true,
                S40Key.DPAD_LEFT to false
            ),
            events
        )

        val beforeVol = vm.mediaState.value.videoVolumePercent
        vm.onKeyLongPress(S40Key.DPAD_DOWN, isRepeat = false)
        assertEquals((beforeVol - 5).coerceIn(0, 100), vm.mediaState.value.videoVolumePercent)

        vm.navigateTo(S40Screen.MusicPlayer)
        val beforeTrack = vm.mediaState.value.trackIdx
        vm.onKeyLongPress(S40Key.DPAD_RIGHT, isRepeat = false)
        vm.onKeyLongPress(S40Key.DPAD_LEFT, isRepeat = true)
        assertEquals(beforeTrack, vm.mediaState.value.trackIdx)
        val beforeMusicVol = vm.mediaState.value.musicVolumePercent
        vm.onKeyLongPress(S40Key.DPAD_DOWN, isRepeat = false)
        assertEquals((beforeMusicVol - 5).coerceIn(0, 100), vm.mediaState.value.musicVolumePercent)
    }

    @Test
    fun videoPlayerSupportsFullscreenRatioToggleAndBackExitsFullscreenFirst() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.VideoPlayer(901L))
        assertFalse(vm.mediaState.value.videoFullscreen)
        assertFalse(vm.mediaState.value.videoFillMode)

        // NUM_0 toggles cinema fullscreen; toggling fill mode changes FIT <-> FILL cleanly
        vm.onKeyPress(S40Key.NUM_0)
        assertTrue(vm.mediaState.value.videoFullscreen)
        vm.toggleVideoFillMode()
        assertTrue(vm.mediaState.value.videoFillMode)

        // Next/previous video replacement preserves fullscreen mode
        vm.replaceTopScreen(S40Screen.VideoPlayer(902L))
        assertTrue(vm.mediaState.value.videoFullscreen)

        // First Back exits fullscreen without closing VideoPlayer
        vm.navigateBack()
        assertFalse(vm.mediaState.value.videoFullscreen)
        assertEquals(S40Screen.VideoPlayer(902L), vm.currentScreen.value)

        // Second Back leaves VideoPlayer
        vm.navigateBack()
        assertEquals(S40Screen.Standby, vm.currentScreen.value)
    }
}
