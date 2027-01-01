package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileItemEntity
import com.example.data.PlaylistEntity
import com.example.data.PlaylistTrackEntity
import com.example.engine.BootCrashManager
import com.example.engine.FileStorageEngine
import com.example.engine.MediaMetadataCache
import com.example.engine.MediaTrackMeta
import com.example.engine.S40Settings
import com.example.model.ContextOption
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.model.stringsFor
import com.example.ui.components.buildCppFbExtraPayload
import com.example.ui.screens.buildMainMenuItems
import com.example.viewmodel.ContactEditDraft
import com.example.viewmodel.FileSortMode
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.MusicSortMode
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun newReadyViewModel(): S40ViewModel {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        return vm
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
    fun videoPlayerSupportsPortraitLandscapeToggleAndBackExitsLandscapeFirst() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.VideoPlayer(901L))
        assertFalse(vm.mediaState.value.videoLandscape)

        // NUM_0 toggles Nokia OS LCD Portrait <-> Landscape cleanly
        vm.onKeyPress(S40Key.NUM_0)
        assertTrue(vm.mediaState.value.videoLandscape)

        // Next/previous video replacement preserves landscape orientation
        vm.replaceTopScreen(S40Screen.VideoPlayer(902L))
        assertTrue(vm.mediaState.value.videoLandscape)

        val videoFile = FileItemEntity(
            id = 902L,
            name = "trip_clip.mp4",
            folder = "Videos",
            mimeType = "video/mp4",
            sizeKb = 2048,
            resourceKey = "/tmp/trip_clip.mp4"
        )
        val vidPayload = buildCppFbExtraPayload(
            screen = S40Screen.VideoPlayer(902L),
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = listOf(videoFile),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = vm.mediaState.value.copy(videoPlaying = true, videoVolumePercent = 65, videoPositionMs = 15_000, videoDurationMs = 60_000),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            videoHudVisible = true,
            videoPrepared = true,
            videoErrorMsg = null
        )!!
        assertEquals("VIDEO_PLAYER", vidPayload.heroStatus)
        assertEquals("00:15/01:00", vidPayload.heroValue)
        assertEquals("PLAY=1;MUTED=0;VOL=65;LAND=1;HUD=1;PREP=1;ERR=0", vidPayload.bodyText)

        // First Back exits Landscape back to Portrait without closing VideoPlayer
        vm.navigateBack()
        assertFalse(vm.mediaState.value.videoLandscape)
        assertEquals(S40Screen.VideoPlayer(902L), vm.currentScreen.value)

        // Second Back leaves VideoPlayer
        vm.navigateBack()
        assertEquals(S40Screen.Standby, vm.currentScreen.value)
    }

    @Test
    fun mainMenuMusicOpensMusicSongsFirstAndThreeWayRepeatCyclesOffAllOne() {
        val mainItems = buildMainMenuItems(stringsFor(S40Language.EN), showSimServices = false)
        val musicItem = mainItems.first { it.id == "music" }
        assertEquals("Music", musicItem.label)
        assertEquals(S40Screen.MusicSongs, musicItem.screen)

        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.MusicPlayer)
        assertEquals(0, vm.mediaState.value.repeatMode)
        assertEquals("Off", vm.repeatModeLabel())

        vm.cycleRepeatMode()
        assertEquals(1, vm.mediaState.value.repeatMode)
        assertTrue(vm.mediaState.value.repeatOn)
        assertEquals("All", vm.repeatModeLabel())

        vm.cycleRepeatMode()
        assertEquals(2, vm.mediaState.value.repeatMode)
        assertTrue(vm.mediaState.value.repeatOn)
        assertEquals("One", vm.repeatModeLabel())

        vm.cycleRepeatMode()
        assertEquals(0, vm.mediaState.value.repeatMode)
        assertFalse(vm.mediaState.value.repeatOn)
        assertEquals("Off", vm.repeatModeLabel())
    }

    @Test
    fun playlistsCrudPersistsAndPlaysPlaylistQueue() {
        val vm = newReadyViewModel()
        val songs = listOf(
            FileItemEntity(
                id = 801L,
                name = "Zebra Song.mp3",
                folder = "Music",
                mimeType = "audio/mpeg",
                sizeKb = 3200,
                resourceKey = "/tmp/zebra.mp3",
                createdAt = 100L
            ),
            FileItemEntity(
                id = 802L,
                name = "Alpha Song.mp3",
                folder = "Music",
                mimeType = "audio/mpeg",
                sizeKb = 1800,
                resourceKey = "/tmp/alpha.mp3",
                createdAt = 200L
            )
        )
        MediaMetadataCache.putTestMeta(songs[0].resourceKey, MediaTrackMeta(artist = "Artist Z", durationMs = 225_000L))
        MediaMetadataCache.putTestMeta(songs[1].resourceKey, MediaTrackMeta(artist = "Artist A", durationMs = 178_000L))

        val songsPayload = buildCppFbExtraPayload(
            screen = S40Screen.MusicSongs,
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = songs,
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            musicSortMode = MusicSortMode.ARTIST
        )!!
        assertEquals("Music", songsPayload.headerTitle)
        assertEquals("Play", songsPayload.softCenter)
        assertEquals(listOf("Alpha Song.mp3", "Zebra Song.mp3"), songsPayload.rowLabels.toList())
        assertEquals("Artist A, 02:58", songsPayload.rowSubtitles[0])
        assertEquals("aud:/tmp/alpha.mp3", songsPayload.rowIconPaths[0])

        val nowPlayingPayload = buildCppFbExtraPayload(
            screen = S40Screen.MusicPlayer,
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = songs,
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(activeMusicFileId = 802L, repeatMode = 1, shuffleOn = true),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("Now playing", nowPlayingPayload.headerTitle)
        assertEquals("SHF=1;RPT=1;VOL=80;VBAR=0;ART=Artist A", nowPlayingPayload.bodyText)

        var createdId = 0L
        vm.createPlaylist("Roadtrip", initialFileId = null) { createdId = it }
        val waitCreate = System.currentTimeMillis() + 3000L
        while ((createdId == 0L || vm.playlists.value.none { it.id == createdId && it.name == "Roadtrip" }) &&
            System.currentTimeMillis() < waitCreate
        ) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue(createdId > 0L)
        assertTrue(vm.playlists.value.any { it.id == createdId && it.name == "Roadtrip" })

        val plEntity = vm.playlists.value.first { it.id == createdId }
        vm.renamePlaylist(plEntity, "Favorites")
        vm.addFileToPlaylist(createdId, 801L, "Favorites")
        val waitUpdate = System.currentTimeMillis() + 3000L
        while ((vm.playlists.value.none { it.id == createdId && it.name == "Favorites" } ||
                vm.playlistTracks.value.none { it.playlistId == createdId && it.fileId == 801L }) &&
            System.currentTimeMillis() < waitUpdate
        ) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue(vm.playlists.value.any { it.id == createdId && it.name == "Favorites" })
        assertTrue(vm.playlistTracks.value.any { it.playlistId == createdId && it.fileId == 801L })

        val plDetailPayload = buildCppFbExtraPayload(
            screen = S40Screen.PlaylistDetail(createdId, "Favorites"),
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = songs,
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            playlists = listOf(PlaylistEntity(id = createdId, name = "Favorites")),
            playlistTracks = listOf(PlaylistTrackEntity(playlistId = createdId, fileId = 801L, sortOrder = 0))
        )!!
        assertEquals("Favorites", plDetailPayload.headerTitle)
        assertEquals(listOf("Zebra Song.mp3"), plDetailPayload.rowLabels.toList())

        vm.playAudioFromPlaylist(createdId, songs[0])
        assertEquals(createdId, vm.mediaState.value.activePlaylistId)
        assertEquals(S40Screen.MusicPlayer, vm.currentScreen.value)

        vm.removeFileFromPlaylist(createdId, 801L)
        vm.deletePlaylist(PlaylistEntity(id = createdId, name = "Favorites"))
        val waitDelete = System.currentTimeMillis() + 3000L
        while (vm.playlists.value.any { it.id == createdId } && System.currentTimeMillis() < waitDelete) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertFalse(vm.playlists.value.any { it.id == createdId })
        assertNull(vm.mediaState.value.activePlaylistId)
    }

    @Test
    fun inSheetSortSubMenuRestoresParentOnBackAndAppliesSortModes() {
        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.MusicSongs)

        val parentOptions = listOf(
            ContextOption("play", "Play") {},
            ContextOption("sort", "Sort") {
                vm.setContextSubMenu(
                    options = MusicSortMode.entries.map { mode ->
                        ContextOption("ms_${mode.name}", mode.label) { vm.setMusicSortMode(mode) }
                    },
                    initialIdx = 3,
                    softkeys = Triple("Back", "Select", "Cancel")
                )
            }
        )
        vm.setContextMenu(parentOptions)
        assertEquals(2, vm.contextMenu.value.size)

        // Select "Sort" -> stays inside same bottom sheet with Back | Select | Cancel
        vm.executeContextOption(1)
        assertEquals(MusicSortMode.entries.size, vm.contextMenu.value.size)
        assertEquals(Triple("Back", "Select", "Cancel"), vm.contextSoftkeys.value)

        // Left softkey pops back to parent Options menu
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertEquals(listOf("Play", "Sort"), vm.contextMenu.value.map { it.label })
        assertNull(vm.contextSoftkeys.value)

        // Re-enter Sort sub-menu and apply Artist sort
        vm.executeContextOption(1)
        vm.executeContextOption(MusicSortMode.ARTIST.ordinal)
        assertEquals(MusicSortMode.ARTIST, vm.musicSortMode.value)
        assertTrue(vm.contextMenu.value.isEmpty())

        // File sort mode updates gallery & image ordering
        vm.setFileSortMode(FileSortMode.SIZE)
        assertEquals(FileSortMode.SIZE, vm.fileSortMode.value)
    }

    @Test
    fun videosListPayloadUsesThumbnailPathsAndGalleryGridMixesSortedMedia() {
        val vm = newReadyViewModel()
        val mediaItems = listOf(
            FileItemEntity(
                id = 701L,
                name = "Rain.mp4",
                folder = "Videos",
                mimeType = "video/mp4",
                sizeKb = 2048,
                resourceKey = "/tmp/rain.mp4",
                createdAt = 100L
            ),
            FileItemEntity(
                id = 702L,
                name = "Sunset.jpg",
                folder = "Images",
                mimeType = "image/jpeg",
                sizeKb = 512,
                resourceKey = "/tmp/sunset.jpg",
                createdAt = 300L
            )
        )
        MediaMetadataCache.putTestMeta("/tmp/rain.mp4", MediaTrackMeta(durationMs = 20_000L))

        val videosPayload = buildCppFbExtraPayload(
            screen = S40Screen.MediaHome,
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = mediaItems,
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("Videos", videosPayload.headerTitle)
        assertEquals("Play", videosPayload.softCenter)
        assertEquals(listOf("Rain.mp4"), videosPayload.rowLabels.toList())
        assertEquals("00:20, 2.0 MB", videosPayload.rowSubtitles[0])
        assertEquals("vid:/tmp/rain.mp4", videosPayload.rowIconPaths[0])

        // GalleryHome uses Compose 3-column grid (no C++ framebuffer payload)
        assertNull(
            buildCppFbExtraPayload(
                screen = S40Screen.GalleryHome,
                settings = S40Settings(),
                nowMillis = 0L,
                contacts = emptyList(),
                messages = emptyList(),
                events = emptyList(),
                notes = emptyList(),
                files = mediaItems,
                bookmarks = emptyList(),
                j2meApps = emptyList(),
                permRecords = emptyList(),
                dialBuffer = "",
                media = MediaUiState(),
                org = OrganizerUiState(),
                ussdCode = "",
                textBuf = "",
                composeRec = "",
                composeSubj = "",
                composeAttachmentName = "",
                composeFocusRec = false,
                inputModeBadge = "Abc",
                contactEditDraft = ContactEditDraft(),
                browserAddressText = "",
                fileSearchQuery = "",
                fileMgrHomeRows = emptyList(),
                fileMgrFolderEntries = emptyList(),
                activeFileStorage = "Phone"
            )
        )

        // Ensure galleryMediaFiles and sortedImageFiles respect fileSortMode
        vm.setFileSortMode(FileSortMode.NAME)
        val galleryNames = vm.galleryMediaFiles().map { it.name }
        assertEquals(galleryNames.sortedWith(String.CASE_INSENSITIVE_ORDER), galleryNames)
        val imgNames = vm.sortedImageFiles().map { it.name }
        assertEquals(imgNames.sortedWith(String.CASE_INSENSITIVE_ORDER), imgNames)
    }
}
