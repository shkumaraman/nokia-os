#include "NokiaOsRuntime.hpp"

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <sys/stat.h>
#include <vector>

#include "NokiaFbIcons.hpp"
#include "NokiaImageCodec.hpp"
#include "NokiaOsCore.hpp"

namespace nokia {

namespace {

std::string toLowerAscii(std::string s) {
    for (char& ch : s) {
        ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    }
    return s;
}

bool endsWithCI(const std::string& str, const char* suffix) {
    const std::string low = toLowerAscii(str);
    const std::string suf(suffix);
    return low.size() >= suf.size() && low.compare(low.size() - suf.size(), suf.size(), suf) == 0;
}

bool isImageName(const std::string& name) {
    return endsWithCI(name, ".jpg") || endsWithCI(name, ".jpeg") ||
           endsWithCI(name, ".png") || endsWithCI(name, ".bmp") || endsWithCI(name, ".gif");
}

std::string formatMmSs(uint64_t ms) {
    const uint64_t sec = ms / 1000ULL;
    const uint64_t m = sec / 60ULL;
    const uint64_t s = sec % 60ULL;
    char buf[16]{};
    std::snprintf(buf, sizeof(buf), "%02llu:%02llu",
                  static_cast<unsigned long long>(m),
                  static_cast<unsigned long long>(s));
    return std::string(buf);
}

NokiaRowIcon rowIconForFsEntry(const NokiaFsEntry& e) {
    if (e.isDirectory) {
        const std::string low = toLowerAscii(e.name);
        if (low == "images" || low == "photos") return NokiaRowIcon::FOLDER_IMAGES;
        if (low == "videos") return NokiaRowIcon::FOLDER_VIDEOS;
        if (low == "music" || low == "tones") return NokiaRowIcon::FOLDER_MUSIC;
        if (low == "recordings") return NokiaRowIcon::FOLDER_RECORDINGS;
        if (low == "apps" || low == "games") return NokiaRowIcon::FOLDER_APPS;
        return NokiaRowIcon::FOLDER;
    }
    if (isImageName(e.name)) return NokiaRowIcon::FILE_IMAGE;
    if (NokiaOsCore::mediaIsAudioFile(e.name, "", "")) return NokiaRowIcon::FILE_AUDIO;
    if (NokiaOsCore::mediaIsVideoFile(e.name, "", "")) return NokiaRowIcon::FILE_VIDEO;
    if (endsWithCI(e.name, ".jar") || endsWithCI(e.name, ".jad")) return NokiaRowIcon::FILE_JAVA_CUP;
    if (endsWithCI(e.name, ".txt") || endsWithCI(e.name, ".md")) return NokiaRowIcon::FILE_DOC;
    if (endsWithCI(e.name, ".zip")) return NokiaRowIcon::FILE_ARCHIVE;
    return NokiaRowIcon::FILE_OTHER;
}

std::string resolveAbsForEntry(const NokiaOsCore& core, NokiaStorageVolume vol, const std::string& relPath) {
    std::string root = core.fsStorageRoot(vol);
    if (root.empty()) return "";
    while (root.size() > 1u && root.back() == '/') root.pop_back();
    const std::string norm = NokiaFileManagerService::normalizeRelPath(relPath);
    return norm.empty() ? root : (root + "/" + norm);
}

const std::vector<std::string>& eqPresetNames() {
    static const std::vector<std::string> kEq = {"Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost"};
    return kEq;
}

std::string sanitizeStem(std::string raw) {
    std::string out;
    for (char c : raw) {
        if (std::isalnum(static_cast<unsigned char>(c)) || c == '_' || c == '-') out.push_back(c);
    }
    return out.empty() ? "photo" : out;
}

} // namespace

void NokiaOsRuntime::loadGalleryOrFmEntryDetail(
    const std::string& name,
    const std::string& relPath,
    const std::string& absPath,
    bool isDir,
    uint64_t sizeBytes,
    int64_t dbId
) {
    mf_.selectedEntryName = name;
    mf_.selectedEntryRelPath = relPath;
    mf_.selectedAbsPath = absPath;
    mf_.selectedEntryIsDir = isDir;
    mf_.selectedEntrySize = sizeBytes;
    mf_.selectedDbFileId = dbId;
    mf_.viewerPixels.clear();
    mf_.viewerW = 0;
    mf_.viewerH = 0;
    mf_.viewerZoomPct = 100;
    mf_.viewerRotationDeg = 0;
    mf_.viewerError.clear();

    if (!isDir && isImageName(name) && !absPath.empty()) {
        NokiaDecodedImage img;
        std::string err;
        if (NokiaImageCodec::decodeFile(absPath, 480, img, &err)) {
            mf_.viewerPixels = std::move(img.rgbaPixels);
            mf_.viewerW = img.width;
            mf_.viewerH = img.height;
        } else {
            mf_.viewerError = err.empty() ? "Cannot decode image" : err;
        }
    }
}

void NokiaOsRuntime::finalizeStoppedVideoClip(uint64_t nowMs) {
    if (mf_.cameraRecActivePath.empty()) return;
    DbFileItem item;
    item.name = mf_.cameraRecActiveName.empty()
        ? ("VID_" + std::to_string(nowMs) + ".mp4")
        : mf_.cameraRecActiveName;
    item.folder = "Videos";
    item.storage = "Phone";
    item.mimeType = "video/mp4";
    item.sizeKb = 128;
    struct stat st{};
    if (stat(mf_.cameraRecActivePath.c_str(), &st) == 0 && st.st_size > 0) {
        item.sizeKb = std::max<int32_t>(1, static_cast<int32_t>((st.st_size + 1023) / 1024));
    }
    item.resourceKey = mf_.cameraRecActivePath;
    item.createdAt = static_cast<int64_t>(nowMs);
    core_.db_.insertFile(item);
    mf_.cameraRecActivePath.clear();
    mf_.cameraRecActiveName.clear();
}

void NokiaOsRuntime::tickMediaFiles(uint64_t nowMs) {
    const auto sid = core_.uiEngine_.currentScreenId();

    // Camera countdown self-timer (still mode only)
    if (sid == NokiaUiScreenId::CAMERA_APP &&
        mf_.cameraCountdownSec > 0 && nowMs >= mf_.cameraNextBeepMs) {
        mf_.cameraNextBeepMs = nowMs + 1000ULL;
        mf_.cameraCountdownSec -= 1;
        if (mf_.cameraCountdownSec > 0) {
            core_.playBeep(1100u, 70u);
        } else {
            // Shutter fires!
            const std::string root = core_.fsStorageRoot(NokiaStorageVolume::PHONE);
            const std::string fname = "IMG_" + std::to_string(nowMs) + ".jpg";
            const std::string path = root.empty() ? fname : (root + "/Images/" + fname);
            if (core_.cameraCapturePhoto(path.c_str())) {
                DbFileItem item;
                item.name = fname;
                item.folder = "Images";
                item.storage = "Phone";
                item.mimeType = "image/jpeg";
                item.sizeKb = 24;
                item.resourceKey = path;
                item.createdAt = static_cast<int64_t>(nowMs);
                core_.db_.insertFile(item);
                core_.playBeep(1560u, 90u);
                showToast("Saved " + fname, nowMs);
            }
        }
    }

    // Slideshow auto-advance every 3s
    if (sid == NokiaUiScreenId::SLIDESHOW && mf_.slideshowActive && !mf_.slideshowItems.empty() &&
        nowMs >= mf_.slideshowNextMs) {
        mf_.slideshowNextMs = nowMs + 3000ULL;
        mf_.slideshowIndex = (mf_.slideshowIndex + 1) % static_cast<int32_t>(mf_.slideshowItems.size());
        const auto& pair = mf_.slideshowItems[static_cast<size_t>(mf_.slideshowIndex)];
        loadGalleryOrFmEntryDetail(pair.first, "", pair.second, false, 0, 0);
    }

    // Video player HUD auto-hide after 3.2s while playing
    if (sid == NokiaUiScreenId::VIDEO_PLAYER && mf_.videoHudVisible &&
        core_.mediaService_.videoState().playState == NOKIA_MEDIA_PLAYING &&
        mf_.videoHudHideAtMs > 0 && nowMs >= mf_.videoHudHideAtMs) {
        mf_.videoHudVisible = false;
    }

    if (sid == NokiaUiScreenId::VOICE_RECORDER && mf_.voiceRecState == 1) {
        int32_t amp = 0;
        if (core_.hal_.audio.rec_get_amplitude != nullptr) {
            amp = core_.hal_.audio.rec_get_amplitude(core_.hal_.user_ctx);
        }
        mf_.voiceRecBars = std::clamp((amp + 10) / 20, 0, 5);
    } else if (mf_.voiceRecState != 1) {
        mf_.voiceRecBars = 0;
    }
}

bool NokiaOsRuntime::handleMediaFilesRoute(const std::string& route) {
    if (route == "gallery_home") {
        core_.uiEngine_.pushScreen("gallery_home", "Gallery", "Options", "Open", "Back", 5, 0);
        return true;
    }
    if (route == "gallery_folder") {
        const auto all = core_.db_.listFiles();
        int32_t cnt = 0;
        for (const auto& f : all) {
            if (f.folder == mf_.galleryCategory) ++cnt;
        }
        core_.uiEngine_.pushScreen("gallery_folder", mf_.galleryCategory, "Options", "Open", "Back", cnt, 0);
        return true;
    }
    if (route == "file_manager" || route == "file_manager_home") {
        core_.uiEngine_.pushScreen("file_manager_home", "Files", "Options", "Open", "Back", 2, 0);
        return true;
    }
    if (route == "file_manager_folder") {
        const auto vol = (mf_.selectedVolume == 1) ? NokiaStorageVolume::MEMORY_CARD : NokiaStorageVolume::PHONE;
        const auto entries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
        core_.uiEngine_.pushScreen("file_manager_folder", mf_.currentRelPath.empty() ? (mf_.selectedVolume == 1 ? "Memory card" : "Phone") : mf_.currentRelPath,
                                   "Options", "Open", "Back", static_cast<int32_t>(entries.size()), 0);
        return true;
    }
    if (route == "file_detail") {
        core_.uiEngine_.pushScreen("file_detail", mf_.selectedEntryName, "Options", "Zoom", "Back", 0, 0);
        return true;
    }
    if (route == "slideshow") {
        mf_.slideshowItems.clear();
        for (const auto& f : core_.db_.listFiles()) {
            if (f.folder == "Images" && !f.resourceKey.empty()) {
                mf_.slideshowItems.emplace_back(f.name, f.resourceKey);
            }
        }
        if (mf_.slideshowItems.empty() && !mf_.selectedAbsPath.empty()) {
            mf_.slideshowItems.emplace_back(mf_.selectedEntryName, mf_.selectedAbsPath);
        }
        mf_.slideshowIndex = 0;
        mf_.slideshowActive = true;
        mf_.slideshowNextMs = lastTickMs_ + 3000ULL;
        if (!mf_.slideshowItems.empty()) {
            loadGalleryOrFmEntryDetail(mf_.slideshowItems[0].first, "", mf_.slideshowItems[0].second, false, 0, 0);
        }
        core_.uiEngine_.pushScreen("slideshow", "Slideshow", "Pause", "Next", "Back", 0, 0);
        return true;
    }
    if (route == "image_editor") {
        core_.editorOpen(mf_.selectedDbFileId > 0 ? mf_.selectedDbFileId : 1);
        if (!mf_.selectedAbsPath.empty()) {
            std::string err;
            (void)core_.editorLoadFile(mf_.selectedAbsPath, 480, &err, mf_.selectedDbFileId);
        } else if (!mf_.viewerPixels.empty()) {
            core_.editorSetSourcePixels(mf_.viewerPixels.data(), mf_.viewerW, mf_.viewerW, mf_.viewerH);
        }
        core_.uiEngine_.pushScreen("image_editor", "Edit photo", "Options", "Select", "Back", 0, 0);
        return true;
    }
    if (route == "camera_app") {
        mf_.cameraVideoMode = false;
        mf_.cameraCountdownSec = 0;
        (void)core_.cameraOpen(false, NOKIA_CAMERA_STILL);
        core_.uiEngine_.pushScreen("camera_app", "Camera", "Options", "Capture", "Back", 0, 0);
        return true;
    }
    if (route == "video_recorder") {
        mf_.cameraVideoMode = true;
        mf_.cameraCountdownSec = 0;
        (void)core_.cameraOpen(false, NOKIA_CAMERA_VIDEO);
        core_.uiEngine_.pushScreen("video_recorder", "Video rec.", "Options", "Record", "Back", 0, 0);
        return true;
    }
    if (route == "video_player") {
        std::vector<NokiaMediaTrack> tracks;
        for (const auto& f : core_.db_.listFiles()) {
            if (NokiaOsCore::mediaIsVideoFile(f.name, f.mimeType, f.folder)) {
                tracks.push_back(NokiaMediaTrack{f.id, f.name, f.resourceKey, f.mimeType, f.sizeKb, NOKIA_MEDIA_VIDEO});
            }
        }
        int32_t targetIdx = 0;
        const bool hasExplicitSelection = !mf_.selectedAbsPath.empty() || mf_.selectedDbFileId > 0;
        if (hasExplicitSelection) {
            bool found = false;
            for (size_t i = 0; i < tracks.size(); ++i) {
                if ((mf_.selectedDbFileId > 0 && tracks[i].id == mf_.selectedDbFileId) ||
                    (!mf_.selectedAbsPath.empty() && tracks[i].path == mf_.selectedAbsPath)) {
                    targetIdx = static_cast<int32_t>(i);
                    found = true;
                    break;
                }
            }
            if (!found && !mf_.selectedAbsPath.empty()) {
                tracks.push_back(NokiaMediaTrack{mf_.selectedDbFileId, mf_.selectedEntryName, mf_.selectedAbsPath, "video/mp4", 100, NOKIA_MEDIA_VIDEO});
                targetIdx = static_cast<int32_t>(tracks.size()) - 1;
            }
        }
        core_.videoSetPlaylist(tracks);
        if (!tracks.empty()) {
            const auto& t = tracks[static_cast<size_t>(targetIdx)];
            mf_.videoPreparing = true;
            mf_.videoError.clear();
            (void)core_.videoOpen(t.id, t.path, t.name, targetIdx);
            (void)core_.videoPlay();
        }
        mf_.selectedAbsPath.clear();
        mf_.selectedDbFileId = 0;
        mf_.videoHudVisible = true;
        mf_.videoHudHideAtMs = lastTickMs_ + 3200ULL;
        core_.uiEngine_.pushScreen("video_player", "Video", "Options", "Play", "Back", 0, 0);
        return true;
    }
    if (route == "music_player") {
        std::vector<NokiaMediaTrack> tracks;
        for (const auto& f : core_.db_.listFiles()) {
            if (NokiaOsCore::mediaIsAudioFile(f.name, f.mimeType, f.folder)) {
                tracks.push_back(NokiaMediaTrack{f.id, f.name, f.resourceKey, f.mimeType, f.sizeKb, NOKIA_MEDIA_AUDIO});
            }
        }
        int32_t targetIdx = 0;
        const bool hasExplicitSelection = !mf_.selectedAbsPath.empty() || mf_.selectedDbFileId > 0;
        if (hasExplicitSelection) {
            bool found = false;
            for (size_t i = 0; i < tracks.size(); ++i) {
                if ((mf_.selectedDbFileId > 0 && tracks[i].id == mf_.selectedDbFileId) ||
                    (!mf_.selectedAbsPath.empty() && tracks[i].path == mf_.selectedAbsPath)) {
                    targetIdx = static_cast<int32_t>(i);
                    found = true;
                    break;
                }
            }
            if (!found && !mf_.selectedAbsPath.empty()) {
                tracks.push_back(NokiaMediaTrack{mf_.selectedDbFileId, mf_.selectedEntryName, mf_.selectedAbsPath, "audio/mpeg", 64, NOKIA_MEDIA_AUDIO});
                targetIdx = static_cast<int32_t>(tracks.size()) - 1;
            }
        }
        core_.musicSetPlaylist(tracks);
        if (!tracks.empty()) {
            const auto msNow = core_.mediaService_.musicState();
            const bool needOpen = hasExplicitSelection ||
                                  msNow.playState == NOKIA_MEDIA_IDLE ||
                                  msNow.playState == NOKIA_MEDIA_ERROR ||
                                  core_.mediaService_.activeKind() != NOKIA_MEDIA_AUDIO;
            if (needOpen) {
                const int32_t openIdx = hasExplicitSelection
                    ? targetIdx
                    : std::clamp(msNow.currentIndex, 0, static_cast<int32_t>(tracks.size()) - 1);
                const uint64_t resumePosMs = (!hasExplicitSelection && msNow.playState == NOKIA_MEDIA_PAUSED)
                    ? msNow.positionMs
                    : 0ULL;
                const auto& t = tracks[static_cast<size_t>(openIdx)];
                if (core_.musicOpen(t.id, t.path, t.name, openIdx) && resumePosMs > 0ULL) {
                    (void)core_.musicSeekTo(resumePosMs);
                }
                if (hasExplicitSelection) {
                    (void)core_.musicPlay();
                }
            }
        }
        mf_.selectedAbsPath.clear();
        mf_.selectedDbFileId = 0;
        core_.uiEngine_.pushScreen("music_player", "Music player", "Options", "Play", "Back", 0, 0);
        return true;
    }
    if (route == "equalizer_settings") {
        core_.uiEngine_.pushScreen("equalizer_settings", "Equalizer", "Select", "Apply", "Back", static_cast<int32_t>(eqPresetNames().size()), mf_.eqPresetIndex);
        return true;
    }
    if (route == "fm_radio") {
        if (core_.radioPlayState() == RadioPlayState::STOPPED) {
            core_.radioSetTunerMode(RadioTunerMode::OFFLINE_HW);
        }
        if (core_.radioStationCount() == 0) {
            std::vector<NokiaRadioStation> stations;
            for (const auto& p : core_.db_.listFmPresets()) {
                stations.push_back(NokiaRadioStation{
                    std::to_string(p.freqKhz),
                    p.name,
                    "IN",
                    "MP3",
                    p.streamUrl,
                    128
                });
            }
            if (stations.empty()) {
                stations.push_back({"98300", "Radio Mirchi 98.3", "IN", "MP3", "", 128});
                stations.push_back({"93500", "Red FM 93.5", "IN", "MP3", "", 128});
                stations.push_back({"91100", "Radio City 91.1", "IN", "MP3", "", 128});
            }
            core_.radioSetStations(stations);
        }
        core_.uiEngine_.pushScreen("fm_radio", "Live Radio", "Options", "Play", "Back", 0, 0);
        return true;
    }
    if (route == "voice_recorder") {
        core_.uiEngine_.pushScreen("voice_recorder", "Recorder", "Options", "Record", "Back", 0, 0);
        return true;
    }
    return false;
}

bool NokiaOsRuntime::handleMediaFilesKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    auto moveSel = [&](int32_t count) {
        core_.uiEngine_.setItemCount(count);
        if (code == NOKIA_KEY_UP) (void)core_.uiEngine_.moveSelection(-1, count, true);
        if (code == NOKIA_KEY_DOWN) (void)core_.uiEngine_.moveSelection(1, count, true);
    };

    if (sid == NokiaUiScreenId::GALLERY_HOME) {
        static constexpr const char* kFolders[5] = {"Images", "Videos", "Music", "Recordings", "Others"};
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(5); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, 4);
            mf_.galleryCategory = kFolders[idx];
            navigateToRoute("gallery_folder");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::GALLERY_FOLDER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        std::vector<DbFileItem> items;
        for (const auto& f : core_.db_.listFiles()) {
            if (f.folder == mf_.galleryCategory) items.push_back(f);
        }
        const int32_t count = static_cast<int32_t>(items.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& f = items[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            std::string absPath = f.resourceKey;
            if (absPath.empty()) {
                absPath = resolveAbsForEntry(core_, f.storage == "MemoryCard" ? NokiaStorageVolume::MEMORY_CARD : NokiaStorageVolume::PHONE,
                                             f.folder + "/" + f.name);
            }
            if (NokiaOsCore::mediaIsAudioFile(f.name, f.mimeType, f.folder)) {
                mf_.selectedAbsPath = absPath;
                mf_.selectedEntryName = f.name;
                mf_.selectedDbFileId = f.id;
                navigateToRoute("music_player");
            } else if (NokiaOsCore::mediaIsVideoFile(f.name, f.mimeType, f.folder)) {
                mf_.selectedAbsPath = absPath;
                mf_.selectedEntryName = f.name;
                mf_.selectedDbFileId = f.id;
                navigateToRoute("video_player");
            } else {
                loadGalleryOrFmEntryDetail(f.name, f.folder + "/" + f.name, absPath, false, static_cast<uint64_t>(f.sizeKb) * 1024ULL, f.id);
                navigateToRoute("file_detail");
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_MANAGER_HOME) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(2); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT) {
            mf_.selectedVolume = core_.uiEngine_.currentSelectedIndex();
            mf_.currentRelPath.clear();
            navigateToRoute("file_manager_folder");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_MANAGER_FOLDER) {
        const auto vol = (mf_.selectedVolume == 1) ? NokiaStorageVolume::MEMORY_CARD : NokiaStorageVolume::PHONE;
        const auto entries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
        const int32_t count = static_cast<int32_t>(entries.size());
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            if (!mf_.currentRelPath.empty()) {
                const size_t slash = mf_.currentRelPath.rfind('/');
                mf_.currentRelPath = (slash == std::string::npos) ? "" : mf_.currentRelPath.substr(0, slash);
                const auto upEntries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
                core_.uiEngine_.setItemCount(static_cast<int32_t>(upEntries.size()));
                core_.uiEngine_.setSelectedIndex(0);
            } else {
                popBackAndSync();
            }
            return true;
        }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& e = entries[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            const std::string absPath = resolveAbsForEntry(core_, vol, e.relPath);
            if (e.isDirectory) {
                mf_.currentRelPath = e.relPath;
                const auto subEntries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
                core_.uiEngine_.setItemCount(static_cast<int32_t>(subEntries.size()));
                core_.uiEngine_.setSelectedIndex(0);
            } else if (NokiaOsCore::mediaIsAudioFile(e.name, "", "")) {
                mf_.selectedAbsPath = absPath;
                mf_.selectedEntryName = e.name;
                navigateToRoute("music_player");
            } else if (NokiaOsCore::mediaIsVideoFile(e.name, "", "")) {
                mf_.selectedAbsPath = absPath;
                mf_.selectedEntryName = e.name;
                navigateToRoute("video_player");
            } else if (endsWithCI(e.name, ".jar")) {
                pendingPickTarget_ = PendingPickTarget::J2ME_JAR_IMPORT;
                submitPickedFile(absPath, e.name, "application/java-archive", static_cast<int32_t>(e.sizeBytes / 1024ULL));
            } else {
                loadGalleryOrFmEntryDetail(e.name, e.relPath, absPath, false, e.sizeBytes, 0);
                navigateToRoute("file_detail");
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_DETAIL) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_UP) {
            mf_.viewerZoomPct = (mf_.viewerZoomPct >= 400) ? 100 : (mf_.viewerZoomPct + 50);
            return true;
        }
        if (code == NOKIA_KEY_DOWN) {
            mf_.viewerZoomPct = std::max(100, mf_.viewerZoomPct - 50);
            return true;
        }
        if (code == NOKIA_KEY_RIGHT || code == NOKIA_KEY_STAR) {
            mf_.viewerRotationDeg = (mf_.viewerRotationDeg + 90) % 360;
            return true;
        }
        if (code == NOKIA_KEY_LEFT) {
            mf_.viewerRotationDeg = (mf_.viewerRotationDeg + 270) % 360;
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::SLIDESHOW) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            mf_.slideshowActive = !mf_.slideshowActive;
            return true;
        }
        if ((code == NOKIA_KEY_SELECT || code == NOKIA_KEY_RIGHT || code == NOKIA_KEY_LEFT) && !mf_.slideshowItems.empty()) {
            const int32_t n = static_cast<int32_t>(mf_.slideshowItems.size());
            mf_.slideshowIndex = (mf_.slideshowIndex + (code == NOKIA_KEY_LEFT ? n - 1 : 1)) % n;
            const auto& p = mf_.slideshowItems[static_cast<size_t>(mf_.slideshowIndex)];
            loadGalleryOrFmEntryDetail(p.first, "", p.second, false, 0, 0);
            mf_.slideshowNextMs = nowMs + 3000ULL;
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::IMAGE_EDITOR) {
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        const auto res = core_.editorHandleKey(code, isLongPress, 0);
        if (res == PhotoEditorKeyResult::OPEN_TEXT_DIALOG) {
            openTextInput(TextInputConfig{"Photo text", core_.photoEditorService_.state().overlayText, "Enter caption", NokiaInputService::kTypeText, 48, false, false, ""}, [this](const std::string& txt) {
                if (txt.empty()) core_.editorClearText();
                else core_.editorSetOverlayTextAndMove(txt);
            });
        } else if (res == PhotoEditorKeyResult::OPEN_OPTIONS) {
            openScreenOptions();
        } else if (res == PhotoEditorKeyResult::CONFIRM_DISCARD_EXIT) {
            openConfirmDialog("Discard edits?", "Exit without saving photo edits?", [this]() {
                popBackAndSync();
            });
        } else if (res == PhotoEditorKeyResult::EXIT_CLEAN) {
            popBackAndSync();
        } else if (res == PhotoEditorKeyResult::TOAST_APPLIED) {
            showToast("Edit applied", nowMs);
        } else if (res == PhotoEditorKeyResult::TOAST_DISCARDED) {
            showToast("Changes discarded", nowMs);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CAMERA_APP || sid == NokiaUiScreenId::VIDEO_RECORDER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            popBackAndSync();
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            const auto cam = core_.cameraService_.state();
            if (cam.recording) {
                const bool wantPause = !cam.recordingPaused;
                if (core_.cameraPauseRecording(wantPause)) {
                    if (wantPause) {
                        mf_.cameraRecAccumMs += (nowMs >= mf_.cameraRecStartMs) ? (nowMs - mf_.cameraRecStartMs) : 0ULL;
                    } else {
                        mf_.cameraRecStartMs = nowMs;
                    }
                } else {
                    showToast("Pause unavailable", nowMs);
                }
            } else {
                openScreenOptions();
            }
            return true;
        }
        if (code == NOKIA_KEY_HASH) {
            if (core_.cameraService_.state().recording) {
                showToast("Stop recording first", nowMs);
                return true;
            }
            const bool nextFront = !core_.cameraService_.state().frontLens;
            (void)core_.cameraSwitchLens(nextFront);
            syncSurfaceModeForCurrentScreen();
            showToast(nextFront ? "Front lens" : "Rear lens", nowMs);
            return true;
        }
        const auto act = core_.handleCameraKey(code);
        if (act == CameraKeyAction::TRIGGER_SHUTTER) {
            const int32_t timerSec = core_.cameraService_.state().timerSec;
            if (timerSec > 0 && mf_.cameraCountdownSec == 0) {
                mf_.cameraCountdownSec = timerSec;
                mf_.cameraNextBeepMs = nowMs + 1000ULL;
                core_.playBeep(980u, 70u);
            } else {
                const std::string root = core_.fsStorageRoot(NokiaStorageVolume::PHONE);
                const std::string fname = "IMG_" + std::to_string(nowMs) + ".jpg";
                const std::string path = root.empty() ? fname : (root + "/Images/" + fname);
                if (core_.cameraCapturePhoto(path.c_str())) {
                    DbFileItem item;
                    item.name = fname;
                    item.folder = "Images";
                    item.storage = "Phone";
                    item.mimeType = "image/jpeg";
                    item.sizeKb = 24;
                    item.resourceKey = path;
                    item.createdAt = static_cast<int64_t>(nowMs);
                    core_.db_.insertFile(item);
                    core_.playBeep(1560u, 90u);
                    showToast("Captured " + fname, nowMs);
                }
            }
        } else if (act == CameraKeyAction::TRIGGER_VIDEO_TOGGLE) {
            if (core_.cameraService_.state().recording) {
                if (core_.cameraStopRecording()) {
                    finalizeStoppedVideoClip(nowMs);
                    showToast("Video saved", nowMs);
                } else {
                    showToast("Stop failed", nowMs);
                }
                mf_.cameraRecStartMs = 0;
                mf_.cameraRecAccumMs = 0;
            } else {
                const std::string root = core_.fsStorageRoot(NokiaStorageVolume::PHONE);
                const std::string fname = "VID_" + std::to_string(nowMs) + ".mp4";
                const std::string path = root.empty() ? fname : (root + "/Videos/" + fname);
                if (core_.cameraStartRecording(path.c_str())) {
                    mf_.cameraRecStartMs = nowMs;
                    mf_.cameraRecAccumMs = 0;
                    mf_.cameraRecActivePath = path;
                    mf_.cameraRecActiveName = fname;
                } else {
                    showToast("Recording failed", nowMs);
                }
            }
        } else if (act == CameraKeyAction::LENS_SWITCHED) {
            syncSurfaceModeForCurrentScreen();
        }
        return true;
    }

    if (sid == NokiaUiScreenId::VIDEO_PLAYER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        mf_.videoHudVisible = true;
        mf_.videoHudHideAtMs = nowMs + 3200ULL;
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        const auto act = NokiaOsCore::mediaHandleVideoKey(code, isLongPress, false);
        switch (act) {
            case MediaKeyAction::TOGGLE_PLAY_PAUSE:
                if (core_.mediaService_.videoState().playState == NOKIA_MEDIA_PLAYING) {
                    (void)core_.videoPause();
                } else {
                    (void)core_.videoPlay();
                }
                break;
            case MediaKeyAction::SEEK_BACK:
                (void)core_.videoSeekBy(-static_cast<int64_t>(NokiaOsCore::mediaSeekDeltaForKey(false, false)));
                break;
            case MediaKeyAction::SEEK_FORWARD:
                (void)core_.videoSeekBy(static_cast<int64_t>(NokiaOsCore::mediaSeekDeltaForKey(true, false)));
                break;
            case MediaKeyAction::VOLUME_UP:
                (void)core_.videoAdjustVolume(10);
                break;
            case MediaKeyAction::VOLUME_DOWN:
                (void)core_.videoAdjustVolume(-10);
                break;
            case MediaKeyAction::TOGGLE_MUTE:
                (void)core_.videoToggleMute();
                break;
            case MediaKeyAction::NEXT_ITEM:
            case MediaKeyAction::PREV_ITEM: {
                const int32_t next = core_.videoStep(act == MediaKeyAction::NEXT_ITEM ? 1 : -1);
                if (next >= 0) {
                    const auto tr = core_.mediaService_.currentVideoTrack();
                    (void)core_.videoOpen(tr.id, tr.path, tr.name, next);
                    (void)core_.videoPlay();
                    syncSurfaceModeForCurrentScreen();
                }
                break;
            }
            default:
                break;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::MUSIC_PLAYER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_SOFT_LEFT) { openScreenOptions(); return true; }
        const auto act = NokiaOsCore::mediaHandleMusicKey(code, isLongPress, false);
        switch (act) {
            case MediaKeyAction::TOGGLE_PLAY_PAUSE: {
                const auto ms = core_.mediaService_.musicState();
                if (ms.playState == NOKIA_MEDIA_PLAYING) {
                    (void)core_.musicPause();
                } else {
                    const auto tr = core_.mediaService_.currentAudioTrack();
                    const uint64_t resumePosMs = (ms.playState == NOKIA_MEDIA_PAUSED) ? ms.positionMs : 0ULL;
                    if (!tr.path.empty() &&
                        (ms.playState == NOKIA_MEDIA_IDLE ||
                         ms.playState == NOKIA_MEDIA_ERROR ||
                         core_.mediaService_.activeKind() != NOKIA_MEDIA_AUDIO)) {
                        if (core_.musicOpen(tr.id, tr.path, tr.name, ms.currentIndex) && resumePosMs > 0ULL) {
                            (void)core_.musicSeekTo(resumePosMs);
                        }
                    }
                    bool played = core_.musicPlay();
                    if (!played && !tr.path.empty()) {
                        if (core_.musicOpen(tr.id, tr.path, tr.name, ms.currentIndex)) {
                            if (resumePosMs > 0ULL) {
                                (void)core_.musicSeekTo(resumePosMs);
                            }
                            played = core_.musicPlay();
                        }
                    }
                    if (!played) {
                        showToast(tr.path.empty() ? "No audio tracks" : "Playback failed", nowMs);
                    }
                }
                break;
            }
            case MediaKeyAction::NEXT_ITEM:
            case MediaKeyAction::PREV_ITEM: {
                const int32_t next = core_.musicStepTrack(act == MediaKeyAction::NEXT_ITEM ? 1 : -1);
                if (next >= 0) {
                    const auto tr = core_.mediaService_.currentAudioTrack();
                    (void)core_.musicOpen(tr.id, tr.path, tr.name, next);
                    (void)core_.musicPlay();
                }
                break;
            }
            case MediaKeyAction::SEEK_BACK:
                (void)core_.musicSeekBy(-static_cast<int64_t>(NokiaOsCore::mediaSeekDeltaForKey(false, false)));
                break;
            case MediaKeyAction::SEEK_FORWARD:
                (void)core_.musicSeekBy(static_cast<int64_t>(NokiaOsCore::mediaSeekDeltaForKey(true, false)));
                break;
            case MediaKeyAction::VOLUME_UP:
                (void)core_.musicAdjustVolume(10);
                mf_.musicVolBarUntilMs = nowMs + 1800ULL;
                break;
            case MediaKeyAction::VOLUME_DOWN:
                (void)core_.musicAdjustVolume(-10);
                mf_.musicVolBarUntilMs = nowMs + 1800ULL;
                break;
            case MediaKeyAction::TOGGLE_REPEAT:
                (void)core_.musicCycleRepeatMode();
                break;
            case MediaKeyAction::TOGGLE_SHUFFLE:
                (void)core_.musicToggleShuffle();
                break;
            default:
                break;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::EQUALIZER_SETTINGS) {
        const int32_t count = static_cast<int32_t>(eqPresetNames().size());
        if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) { moveSel(count); return true; }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            mf_.eqPresetIndex = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            core_.db_.setSetting("eq_preset", std::to_string(mf_.eqPresetIndex));
            if (core_.hal_.audio.set_eq_preset != nullptr) {
                (void)core_.hal_.audio.set_eq_preset(core_.hal_.user_ctx, mf_.eqPresetIndex);
            }
            showToast("EQ: " + eqPresetNames()[static_cast<size_t>(mf_.eqPresetIndex)], nowMs);
            popBackAndSync();
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FM_RADIO) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            popBackAndSync();
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            if (core_.radioTunerMode() == RadioTunerMode::OFFLINE_HW) {
                if (core_.radioService_.isHwPlaying()) {
                    core_.radioHwClose();
                    core_.radioService_.setHwPlaying(false);
                    core_.radioSetPlayState(RadioPlayState::STOPPED);
                } else {
                    if (core_.mediaService_.musicState().playState == NOKIA_MEDIA_PLAYING) {
                        (void)core_.musicPause();
                    }
                    (void)core_.radioHwOpen();
                    core_.radioService_.setHwPlaying(true);
                    core_.radioSetPlayState(RadioPlayState::PLAYING);
                }
            } else {
                const bool playing = (core_.radioPlayState() == RadioPlayState::PLAYING);
                if (playing) {
                    if (core_.hal_.radio.stop_stream != nullptr) {
                        core_.hal_.radio.stop_stream(core_.hal_.user_ctx);
                    }
                    core_.radioSetPlayState(RadioPlayState::STOPPED);
                } else {
                    if (core_.mediaService_.musicState().playState == NOKIA_MEDIA_PLAYING) {
                        (void)core_.musicPause();
                    }
                    const auto st = core_.radioCurrentStation();
                    bool started = true;
                    if (!st.streamUrl.empty() && core_.hal_.radio.play_stream != nullptr) {
                        started = core_.hal_.radio.play_stream(core_.hal_.user_ctx, st.streamUrl.c_str());
                    } else if (st.streamUrl.empty() && core_.radioStationCount() > 0 && core_.hal_.radio.play_stream != nullptr) {
                        showToast("No stream URL (sync directory)", nowMs);
                        started = false;
                    }
                    if (started) {
                        core_.radioSetPlayState(RadioPlayState::PLAYING);
                    } else {
                        core_.radioSetPlayState(RadioPlayState::ERROR);
                    }
                }
            }
            return true;
        }
        if (code == NOKIA_KEY_LEFT || code == NOKIA_KEY_RIGHT) {
            const int32_t delta = (code == NOKIA_KEY_RIGHT) ? 1 : -1;
            if (core_.radioTunerMode() == RadioTunerMode::OFFLINE_HW) {
                if (isLongPress) {
                    (void)core_.radioHwSeek(delta > 0);
                } else {
                    (void)core_.radioStepHwFreq(delta);
                }
            } else {
                (void)core_.radioStepStation(delta);
                if (core_.radioPlayState() == RadioPlayState::PLAYING) {
                    const auto st = core_.radioCurrentStation();
                    if (!st.streamUrl.empty() && core_.hal_.radio.play_stream != nullptr) {
                        if (!core_.hal_.radio.play_stream(core_.hal_.user_ctx, st.streamUrl.c_str())) {
                            core_.radioSetPlayState(RadioPlayState::ERROR);
                        }
                    } else if (core_.hal_.radio.stop_stream != nullptr && st.streamUrl.empty()) {
                        core_.hal_.radio.stop_stream(core_.hal_.user_ctx);
                        core_.radioSetPlayState(RadioPlayState::STOPPED);
                    }
                }
            }
            return true;
        }
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            mf_.radioVolBarUntilMs = nowMs + 1800ULL;
            (void)core_.musicAdjustVolume(code == NOKIA_KEY_UP ? 10 : -10);
            return true;
        }
        if (code == NOKIA_KEY_STAR) {
            core_.radioSetLoudspeaker(!core_.radioIsLoudspeaker());
            showToast(core_.radioIsLoudspeaker() ? "Loudspeaker on" : "Headset mode", nowMs);
            return true;
        }
        if (code == NOKIA_KEY_HASH) {
            if (core_.radioTunerMode() == RadioTunerMode::OFFLINE_HW && core_.radioService_.isHwPlaying()) {
                core_.radioHwClose();
                core_.radioService_.setHwPlaying(false);
            } else if (core_.radioTunerMode() == RadioTunerMode::ONLINE && core_.hal_.radio.stop_stream != nullptr) {
                core_.hal_.radio.stop_stream(core_.hal_.user_ctx);
            }
            core_.radioSetPlayState(RadioPlayState::STOPPED);
            const auto nextMode = (core_.radioTunerMode() == RadioTunerMode::OFFLINE_HW) ? RadioTunerMode::ONLINE : RadioTunerMode::OFFLINE_HW;
            core_.radioSetTunerMode(nextMode);
            showToast(nextMode == RadioTunerMode::OFFLINE_HW ? "Hardware FM" : "Internet Radio", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::VOICE_RECORDER) {
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            if (mf_.voiceRecState == 1 || mf_.voiceRecState == 2) {
                if (core_.hal_.audio.rec_stop != nullptr) {
                    (void)core_.hal_.audio.rec_stop(core_.hal_.user_ctx);
                }
                if (!mf_.voiceActivePath.empty()) {
                    std::remove(mf_.voiceActivePath.c_str());
                }
                mf_.voiceActivePath.clear();
                mf_.voiceRecState = 0;
                mf_.voiceRecStartMs = 0;
                mf_.voiceRecAccumMs = 0;
                mf_.voiceRecBars = 0;
                showToast("Recording discarded", nowMs);
            } else {
                popBackAndSync();
            }
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            if (mf_.voiceRecState == 1 || mf_.voiceRecState == 2) {
                const bool wantPause = (mf_.voiceRecState == 1);
                if (core_.hal_.audio.rec_pause != nullptr &&
                    core_.hal_.audio.rec_pause(core_.hal_.user_ctx, wantPause)) {
                    if (wantPause) {
                        mf_.voiceRecAccumMs += (nowMs >= mf_.voiceRecStartMs) ? (nowMs - mf_.voiceRecStartMs) : 0ULL;
                        mf_.voiceRecState = 2;
                        mf_.voiceRecBars = 0;
                    } else {
                        mf_.voiceRecStartMs = nowMs;
                        mf_.voiceRecState = 1;
                    }
                } else {
                    showToast("Pause unavailable", nowMs);
                }
            } else {
                openScreenOptions();
            }
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            if (mf_.voiceRecState == 0) {
                if (core_.hal_.audio.rec_start == nullptr) {
                    showToast("Mic recorder unavailable", nowMs);
                    return true;
                }
                const std::string root = core_.fsStorageRoot(NokiaStorageVolume::PHONE);
                const std::string recDir = root.empty() ? "Recordings" : (root + "/Recordings");
                mkdir(recDir.c_str(), 0755);
                const std::string fname = "REC_" + std::to_string(nowMs) + ".wav";
                const std::string outPath = recDir + "/" + fname;
                if (!core_.hal_.audio.rec_start(core_.hal_.user_ctx, outPath.c_str())) {
                    showToast("Mic capture failed", nowMs);
                    return true;
                }
                mf_.voiceActivePath = outPath;
                mf_.voiceLastClipName = fname;
                mf_.voiceRecState = 1;
                mf_.voiceRecStartMs = nowMs;
                mf_.voiceRecAccumMs = 0;
                core_.playBeep(1020u, 60u);
            } else if (mf_.voiceRecState == 1 || mf_.voiceRecState == 2) {
                if (mf_.voiceRecState == 1) {
                    mf_.voiceRecAccumMs += (nowMs >= mf_.voiceRecStartMs) ? (nowMs - mf_.voiceRecStartMs) : 0ULL;
                }
                const bool stopped = (core_.hal_.audio.rec_stop != nullptr) &&
                                     core_.hal_.audio.rec_stop(core_.hal_.user_ctx);
                mf_.voiceRecState = 0;
                mf_.voiceRecStartMs = 0;
                mf_.voiceRecBars = 0;
                struct stat st{};
                if (stopped && !mf_.voiceActivePath.empty() && stat(mf_.voiceActivePath.c_str(), &st) == 0 && st.st_size > 44) {
                    DbFileItem item;
                    item.name = mf_.voiceLastClipName.empty() ? ("REC_" + std::to_string(nowMs) + ".wav") : mf_.voiceLastClipName;
                    item.folder = "Recordings";
                    item.storage = "Phone";
                    item.mimeType = endsWithCI(item.name, ".m4a") ? "audio/mp4" : "audio/wav";
                    item.sizeKb = std::max<int32_t>(1, static_cast<int32_t>((st.st_size + 1023) / 1024));
                    item.resourceKey = mf_.voiceActivePath;
                    item.createdAt = static_cast<int64_t>(nowMs);
                    core_.db_.insertFile(item);
                    showToast("Saved " + item.name, nowMs);
                } else {
                    if (!mf_.voiceActivePath.empty()) {
                        std::remove(mf_.voiceActivePath.c_str());
                    }
                    showToast("Recording save failed", nowMs);
                }
                mf_.voiceActivePath.clear();
                mf_.voiceRecAccumMs = 0;
            }
            return true;
        }
        return true;
    }

    return false;
}

bool NokiaOsRuntime::openMediaFilesOptions(NokiaUiScreenId sid) {
    if (sid == NokiaUiScreenId::GALLERY_HOME) {
        openContextOptions({"Open folder", "Start slideshow"}, [this](int32_t opt) {
            if (opt == 0) {
                handleMediaFilesKey(NokiaUiScreenId::GALLERY_HOME, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else {
                navigateToRoute("slideshow");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::GALLERY_FOLDER) {
        openContextOptions({"Open", "Slideshow", "Delete"}, [this](int32_t opt) {
            std::vector<DbFileItem> items;
            for (const auto& f : core_.db_.listFiles()) {
                if (f.folder == mf_.galleryCategory) items.push_back(f);
            }
            if (items.empty()) return;
            const auto& f = items[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(items.size()) - 1))];
            if (opt == 0) {
                handleMediaFilesKey(NokiaUiScreenId::GALLERY_FOLDER, NOKIA_KEY_SELECT, false, lastTickMs_);
            } else if (opt == 1) {
                navigateToRoute("slideshow");
            } else {
                core_.db_.deleteFile(f.id);
                const int32_t rem = std::max<int32_t>(0, static_cast<int32_t>(items.size()) - 1);
                core_.uiEngine_.setItemCount(rem);
                core_.uiEngine_.setSelectedIndex(rem == 0 ? 0 : std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, rem - 1));
                showToast("Deleted");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::FILE_MANAGER_FOLDER) {
        const auto vol = (mf_.selectedVolume == 1) ? NokiaStorageVolume::MEMORY_CARD : NokiaStorageVolume::PHONE;
        const auto entries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
        const bool hasClip = core_.fsClipboard().hasItem();
        std::vector<std::string> opts = {"Open", "New folder", "Sort order"};
        if (!entries.empty()) {
            opts.push_back("Copy");
            opts.push_back("Move");
            opts.push_back("Rename");
            opts.push_back("Delete");
        }
        if (hasClip) opts.push_back("Paste here");
        openContextOptions(std::move(opts), [this, vol, entries, hasClip](int32_t opt) {
            auto refreshFmCounts = [this, vol]() {
                const int32_t n = static_cast<int32_t>(core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder()).size());
                core_.uiEngine_.setItemCount(n);
                if (n <= 0) {
                    core_.uiEngine_.setSelectedIndex(0);
                } else if (core_.uiEngine_.currentSelectedIndex() >= n) {
                    core_.uiEngine_.setSelectedIndex(n - 1);
                }
            };
            if (opt == 0 && !entries.empty()) {
                handleMediaFilesKey(NokiaUiScreenId::FILE_MANAGER_FOLDER, NOKIA_KEY_SELECT, false, lastTickMs_);
                return;
            }
            if (opt == 1) {
                openTextInput(TextInputConfig{"New folder", "", "Folder name", NokiaInputService::kTypeText, 32, false, false, ""}, [this, vol, refreshFmCounts](const std::string& name) {
                    if (name.empty()) return;
                    std::string outRel;
                    if (core_.fsCreateFolder(vol, mf_.currentRelPath, name, outRel)) {
                        refreshFmCounts();
                        showToast("Folder created");
                    }
                });
                return;
            }
            if (opt == 2) {
                core_.fsCycleSortOrder();
                showToast("Sort order updated");
                return;
            }
            if (!entries.empty()) {
                const auto& e = entries[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(entries.size()) - 1))];
                if (opt == 3) {
                    core_.fsSetClipboard(FileClipboardOp::COPY, vol, e.relPath, e.name, e.isDirectory);
                    showToast("Copied " + e.name);
                    return;
                }
                if (opt == 4) {
                    core_.fsSetClipboard(FileClipboardOp::MOVE, vol, e.relPath, e.name, e.isDirectory);
                    showToast("Ready to move " + e.name);
                    return;
                }
                if (opt == 5) {
                    openTextInput(TextInputConfig{"Rename", e.name, "New name", NokiaInputService::kTypeText, 48, false, false, ""}, [this, vol, e](const std::string& nn) {
                        std::string outRel;
                        if (!nn.empty() && core_.fsRenameEntry(vol, e.relPath, nn, outRel)) {
                            showToast("Renamed");
                        }
                    });
                    return;
                }
                if (opt == 6) {
                    if (!e.isBuiltIn && core_.fsDeleteEntry(vol, e.relPath)) {
                        refreshFmCounts();
                        showToast("Deleted");
                    } else {
                        showToast("Cannot delete built-in folder");
                    }
                    return;
                }
            }
            if (hasClip) {
                std::string outDest;
                if (core_.fsPasteClipboard(vol, mf_.currentRelPath, outDest)) {
                    refreshFmCounts();
                    showToast("Pasted");
                }
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::FILE_DETAIL) {
        std::vector<std::string> opts = {"Zoom in", "Rotate 90 deg", "Slideshow", "Set as wallpaper"};
        if (isImageName(mf_.selectedEntryName) && (!mf_.viewerPixels.empty() || !mf_.selectedAbsPath.empty())) {
            opts.insert(opts.begin(), "Edit photo");
        }
        openContextOptions(opts, [this](int32_t opt) {
            const bool hasEdit = isImageName(mf_.selectedEntryName) && (!mf_.viewerPixels.empty() || !mf_.selectedAbsPath.empty());
            const int32_t adj = hasEdit ? opt : (opt + 1);
            if (adj == 0) {
                navigateToRoute("image_editor");
            } else if (adj == 1) {
                mf_.viewerZoomPct = (mf_.viewerZoomPct >= 400) ? 100 : (mf_.viewerZoomPct + 50);
            } else if (adj == 2) {
                mf_.viewerRotationDeg = (mf_.viewerRotationDeg + 90) % 360;
            } else if (adj == 3) {
                navigateToRoute("slideshow");
            } else if (adj == 4 && !mf_.selectedAbsPath.empty()) {
                core_.themeService_.setActiveWallpaper(mf_.selectedAbsPath);
                core_.db_.setSetting("wallpaper_id", mf_.selectedAbsPath);
                showToast("Wallpaper set");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::IMAGE_EDITOR) {
        openContextOptions({"Save copy", "Undo", "Reset all", "Discard"}, [this](int32_t opt) {
            if (opt == 0) {
                const std::string root = core_.fsStorageRoot(NokiaStorageVolume::PHONE);
                const std::string outName = sanitizeStem(mf_.selectedEntryName) + "_edit.jpg";
                const std::string outPath = root.empty() ? outName : (root + "/Images/" + outName);
                std::string err;
                if (core_.editorSaveEditedJpeg(mf_.selectedAbsPath, outPath, 1280, 90, &err)) {
                    DbFileItem item;
                    item.name = outName;
                    item.folder = "Images";
                    item.storage = "Phone";
                    item.mimeType = "image/jpeg";
                    item.sizeKb = 32;
                    item.resourceKey = outPath;
                    item.createdAt = static_cast<int64_t>(lastTickMs_);
                    core_.db_.insertFile(item);
                    showToast("Saved " + outName);
                    popBackAndSync();
                } else {
                    showToast(err.empty() ? "Save failed" : err);
                }
            } else if (opt == 1) {
                core_.editorUndo();
            } else if (opt == 2) {
                core_.editorResetAll();
            } else {
                popBackAndSync();
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::CAMERA_APP || sid == NokiaUiScreenId::VIDEO_RECORDER) {
        openContextOptions({
            sid == NokiaUiScreenId::CAMERA_APP ? "Switch to Video" : "Switch to Photo",
            "Switch lens",
            "Cycle filter",
            "Self-timer",
            "Grid overlay",
            "Night mode",
            "Go to Gallery"
        }, [this, sid](int32_t opt) {
            switch (opt) {
                case 0:
                    core_.cameraClose();
                    popBackAndSync();
                    navigateToRoute(sid == NokiaUiScreenId::CAMERA_APP ? "video_recorder" : "camera_app");
                    break;
                case 1:
                    handleMediaFilesKey(sid, NOKIA_KEY_HASH, false, lastTickMs_);
                    break;
                case 2:
                    core_.cameraCycleFilter();
                    break;
                case 3: {
                    const int32_t t = core_.cameraCycleTimer();
                    showToast(t > 0 ? ("Timer: " + std::to_string(t) + "s") : "Timer: Off");
                    break;
                }
                case 4:
                    core_.cameraToggleGrid();
                    break;
                case 5:
                    core_.cameraToggleNightMode();
                    break;
                case 6:
                    popBackAndSync();
                    navigateToRoute("gallery_home");
                    break;
                default:
                    break;
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::VIDEO_PLAYER) {
        openContextOptions({"Toggle Landscape", "Mute / Unmute", "Volume +", "Volume -", "Stop"}, [this](int32_t opt) {
            switch (opt) {
                case 0:
                    mf_.videoLandscape = !mf_.videoLandscape;
                    syncSurfaceModeForCurrentScreen();
                    break;
                case 1:
                    (void)core_.videoToggleMute();
                    break;
                case 2:
                    (void)core_.videoAdjustVolume(15);
                    break;
                case 3:
                    (void)core_.videoAdjustVolume(-15);
                    break;
                case 4:
                    core_.videoStop();
                    popBackAndSync();
                    break;
                default: break;
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::MUSIC_PLAYER) {
        openContextOptions({"Play / Pause", "Next track", "Shuffle", "Repeat mode", "Equalizer"}, [this](int32_t opt) {
            if (opt == 0) handleMediaFilesKey(NokiaUiScreenId::MUSIC_PLAYER, NOKIA_KEY_SELECT, false, lastTickMs_);
            else if (opt == 1) handleMediaFilesKey(NokiaUiScreenId::MUSIC_PLAYER, NOKIA_KEY_RIGHT, false, lastTickMs_);
            else if (opt == 2) (void)core_.musicToggleShuffle();
            else if (opt == 3) (void)core_.musicCycleRepeatMode();
            else navigateToRoute("equalizer_settings");
        });
        return true;
    }
    if (sid == NokiaUiScreenId::FM_RADIO) {
        openContextOptions({"Save preset", "Refresh Online Directory", "Loudspeaker / Headset", "Switch Hardware / Online", "Seek forward"}, [this](int32_t opt) {
            if (opt == 0) {
                DbFmPreset p;
                p.freqKhz = core_.radioHwFreqKhz();
                p.name = "FM " + NokiaOsCore::radioFormatFreqMhz(p.freqKhz);
                p.updatedAt = static_cast<int64_t>(lastTickMs_);
                core_.db_.upsertFmPreset(p);
                showToast("Preset saved");
            } else if (opt == 1) {
                char jsonBuf[16384]{};
                if (core_.hal_.radio.fetch_directory != nullptr) {
                    if (!core_.hal_.radio.fetch_directory(core_.hal_.user_ctx, "", "", jsonBuf, sizeof(jsonBuf))) {
                        showToast("Offline: using saved presets");
                        return;
                    }
                    std::string body(jsonBuf);
                    int32_t added = 0;
                    size_t pos = 0;
                    int32_t freq = 88100;
                    while (added < 10) {
                        const size_t objStart = body.find('{', pos);
                        if (objStart == std::string::npos) break;
                        const size_t objEnd = body.find('}', objStart + 1);
                        if (objEnd == std::string::npos) break;
                        const std::string obj = body.substr(objStart, objEnd - objStart + 1);
                        std::string stName;
                        std::string stUrl;
                        const size_t nKey = obj.find("\"name\":\"");
                        if (nKey != std::string::npos) {
                            const size_t nEnd = obj.find('"', nKey + 8);
                            if (nEnd != std::string::npos) stName = obj.substr(nKey + 8, nEnd - (nKey + 8));
                        }
                        const size_t uKey = obj.find("\"url_resolved\":\"");
                        if (uKey != std::string::npos) {
                            const size_t uEnd = obj.find('"', uKey + 16);
                            if (uEnd != std::string::npos) stUrl = obj.substr(uKey + 16, uEnd - (uKey + 16));
                        }
                        if (!stName.empty() && !stUrl.empty()) {
                            DbFmPreset p;
                            p.freqKhz = freq;
                            freq += 200;
                            p.name = stName.substr(0, 32);
                            p.streamUrl = stUrl;
                            p.updatedAt = static_cast<int64_t>(lastTickMs_);
                            core_.db_.upsertFmPreset(p);
                            ++added;
                        }
                        pos = objEnd + 1;
                    }
                    if (added > 0) {
                        std::vector<NokiaRadioStation> updated;
                        for (const auto& pr : core_.db_.listFmPresets()) {
                            updated.push_back(NokiaRadioStation{
                                std::to_string(pr.freqKhz),
                                pr.name,
                                "IN",
                                "MP3",
                                pr.streamUrl,
                                128
                            });
                        }
                        if (!updated.empty()) {
                            core_.radioSetStations(updated);
                        }
                    }
                    showToast(added > 0 ? ("Synced " + std::to_string(added) + " stations") : "Using saved stations");
                } else if (core_.hal_.host.request_action != nullptr) {
                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_FETCH_RADIO_DIR, "", "");
                    showToast("Fetching radio directory...");
                } else {
                    showToast("Offline: using saved presets");
                }
            } else if (opt == 2) {
                handleMediaFilesKey(NokiaUiScreenId::FM_RADIO, NOKIA_KEY_STAR, false, lastTickMs_);
            } else if (opt == 3) {
                handleMediaFilesKey(NokiaUiScreenId::FM_RADIO, NOKIA_KEY_HASH, false, lastTickMs_);
            } else {
                (void)core_.radioHwSeek(true);
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::VOICE_RECORDER) {
        if (mf_.voiceRecState == 1 || mf_.voiceRecState == 2) {
            const char* toggleLbl = (mf_.voiceRecState == 1) ? "Pause" : "Resume";
            openContextOptions({"Stop & save", toggleLbl, "Discard", "Recordings list"}, [this](int32_t opt) {
                if (opt == 0) {
                    handleMediaFilesKey(NokiaUiScreenId::VOICE_RECORDER, NOKIA_KEY_SELECT, false, lastTickMs_);
                } else if (opt == 1) {
                    const bool wantPause = (mf_.voiceRecState == 1);
                    if (core_.hal_.audio.rec_pause != nullptr && core_.hal_.audio.rec_pause(core_.hal_.user_ctx, wantPause)) {
                        if (wantPause) {
                            mf_.voiceRecAccumMs += (lastTickMs_ >= mf_.voiceRecStartMs) ? (lastTickMs_ - mf_.voiceRecStartMs) : 0ULL;
                            mf_.voiceRecState = 2;
                            mf_.voiceRecBars = 0;
                        } else {
                            mf_.voiceRecStartMs = lastTickMs_;
                            mf_.voiceRecState = 1;
                        }
                    } else {
                        showToast("Pause unavailable");
                    }
                } else if (opt == 2) {
                    handleMediaFilesKey(NokiaUiScreenId::VOICE_RECORDER, NOKIA_KEY_SOFT_RIGHT, false, lastTickMs_);
                } else {
                    mf_.galleryCategory = "Recordings";
                    navigateToRoute("gallery_folder");
                }
            });
        } else {
            openContextOptions({"Start recording", "Recordings list"}, [this](int32_t opt) {
                if (opt == 0) {
                    handleMediaFilesKey(NokiaUiScreenId::VOICE_RECORDER, NOKIA_KEY_SELECT, false, lastTickMs_);
                } else {
                    mf_.galleryCategory = "Recordings";
                    navigateToRoute("gallery_folder");
                }
            });
        }
        return true;
    }
    return false;
}

bool NokiaOsRuntime::renderMediaFilesScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const {
    if (sid == NokiaUiScreenId::MEDIA_HOME) {
        return false; // Static mode 0 in NokiaFramebufferRenderer
    }

    if (sid == NokiaUiScreenId::GALLERY_HOME) {
        static constexpr const char* kLabels[5] = {"Images", "Videos", "Music", "Recordings", "Others"};
        static constexpr NokiaRowIcon kIcons[5] = {
            NokiaRowIcon::FOLDER_IMAGES, NokiaRowIcon::FOLDER_VIDEOS, NokiaRowIcon::FOLDER_MUSIC,
            NokiaRowIcon::FOLDER_RECORDINGS, NokiaRowIcon::FOLDER_OTHERS
        };
        const auto files = core_.db_.listFiles();
        out.mode = 1;
        out.headerTitle = "Gallery";
        out.showChevrons = true;
        for (int i = 0; i < 5; ++i) {
            int cnt = 0;
            for (const auto& f : files) if (f.folder == kLabels[i]) ++cnt;
            out.rowLabels.push_back(kLabels[i]);
            out.rowValues.push_back(std::to_string(cnt));
            out.rowIcons.push_back(static_cast<int32_t>(kIcons[i]));
        }
        return true;
    }

    if (sid == NokiaUiScreenId::GALLERY_FOLDER) {
        out.headerTitle = mf_.galleryCategory;
        std::vector<DbFileItem> items;
        for (const auto& f : core_.db_.listFiles()) {
            if (f.folder == mf_.galleryCategory) items.push_back(f);
        }
        if (items.empty()) {
            out.mode = 2;
            out.bodyText = "Folder is empty.";
        } else {
            out.mode = 1;
            for (const auto& f : items) {
                out.rowLabels.push_back(f.name);
                out.rowValues.push_back(std::to_string(std::max(1, f.sizeKb)) + " KB");
                NokiaRowIcon ic = NokiaRowIcon::FILE_OTHER;
                if (isImageName(f.name)) ic = NokiaRowIcon::FILE_IMAGE;
                else if (NokiaOsCore::mediaIsAudioFile(f.name, f.mimeType, f.folder)) ic = NokiaRowIcon::FILE_AUDIO;
                else if (NokiaOsCore::mediaIsVideoFile(f.name, f.mimeType, f.folder)) ic = NokiaRowIcon::FILE_VIDEO;
                out.rowIcons.push_back(static_cast<int32_t>(ic));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_MANAGER_HOME) {
        const auto ph = core_.fsVolumeStats(NokiaStorageVolume::PHONE);
        const auto sd = core_.fsVolumeStats(NokiaStorageVolume::MEMORY_CARD);
        out.mode = 1;
        out.headerTitle = "Files";
        out.showChevrons = true;
        out.rowLabels = {"Phone memory", "Memory card"};
        out.rowValues = {
            std::to_string(ph.freeBytes / (1024ULL * 1024ULL)) + " MB free",
            sd.mounted ? (std::to_string(sd.freeBytes / (1024ULL * 1024ULL)) + " MB free") : "Not inserted"
        };
        out.rowIcons = {static_cast<int32_t>(NokiaRowIcon::DRIVE_PHONE), static_cast<int32_t>(NokiaRowIcon::DRIVE_SD)};
        const int32_t pPct = (ph.totalBytes > 0) ? static_cast<int32_t>(100ULL - (ph.freeBytes * 100ULL) / ph.totalBytes) : 20;
        const int32_t sPct = (sd.mounted && sd.totalBytes > 0) ? static_cast<int32_t>(100ULL - (sd.freeBytes * 100ULL) / sd.totalBytes) : 0;
        out.rowBarPercents = {std::clamp(pPct, 0, 100), std::clamp(sPct, 0, 100)};
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_MANAGER_FOLDER) {
        const auto vol = (mf_.selectedVolume == 1) ? NokiaStorageVolume::MEMORY_CARD : NokiaStorageVolume::PHONE;
        const auto entries = core_.fsListEntries(vol, mf_.currentRelPath, core_.fsSortOrder());
        out.headerTitle = mf_.currentRelPath.empty() ? (mf_.selectedVolume == 1 ? "Memory card" : "Phone") : mf_.currentRelPath;
        if (entries.empty()) {
            out.mode = 2;
            out.bodyText = "No files in this folder.";
        } else {
            out.mode = 1;
            for (const auto& e : entries) {
                out.rowLabels.push_back(e.name);
                out.rowValues.push_back(e.isDirectory ? (std::to_string(e.childCount) + " items") : (std::to_string(std::max<uint64_t>(1, e.sizeBytes / 1024ULL)) + " KB"));
                out.rowIcons.push_back(static_cast<int32_t>(rowIconForFsEntry(e)));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::FILE_DETAIL || sid == NokiaUiScreenId::SLIDESHOW) {
        if (!mf_.viewerPixels.empty() || isImageName(mf_.selectedEntryName) || sid == NokiaUiScreenId::SLIDESHOW) {
            out.mode = 3;
            out.headerTitle = (sid == NokiaUiScreenId::SLIDESHOW) ? "Slideshow" : mf_.selectedEntryName;
            out.heroStatus = "PHOTO_VIEWER";
            out.editorPixels = mf_.viewerPixels.empty() ? nullptr : mf_.viewerPixels.data();
            out.editorStridePx = mf_.viewerW;
            out.editorWidth = mf_.viewerW;
            out.editorHeight = mf_.viewerH;
            out.heroProgress = mf_.viewerZoomPct;
            out.calYear = (mf_.viewerRotationDeg != 0) ? mf_.viewerRotationDeg : 2026;
            out.heroValue = mf_.viewerError.empty() ? mf_.selectedEntryName : mf_.viewerError;
            out.heroSub = mf_.selectedEntryName;
            out.bodyText = std::to_string(mf_.viewerZoomPct) + "%";
        } else {
            out.mode = 2;
            out.headerTitle = mf_.selectedEntryName;
            out.bodyText = "File: " + mf_.selectedEntryName + "\nSize: " + std::to_string(mf_.selectedEntrySize / 1024ULL) + " KB\nPath: " + mf_.selectedEntryRelPath;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::IMAGE_EDITOR) {
        out.mode = 3;
        out.heroStatus = "IMAGE_EDITOR";
        out.headerTitle = core_.photoEditorService_.headerTitle();
        out.headerBadge = core_.photoEditorService_.headerBadge();
        out.softLeft = core_.photoEditorService_.softLeftLabel();
        out.softCenter = core_.photoEditorService_.softCenterLabel();
        out.softRight = core_.photoEditorService_.softRightLabel();
        out.editorPixels = core_.photoEditorService_.sourcePixels();
        out.editorStridePx = core_.photoEditorService_.sourceWidth();
        out.editorWidth = core_.photoEditorService_.sourceWidth();
        out.editorHeight = core_.photoEditorService_.sourceHeight();
        out.editorState = &core_.photoEditorService_.state();
        return true;
    }

    if (sid == NokiaUiScreenId::CAMERA_APP || sid == NokiaUiScreenId::VIDEO_RECORDER) {
        const auto cam = core_.cameraService_.state();
        out.mode = 3;
        out.heroStatus = "CAMERA_HUD";
        out.headerTitle = (sid == NokiaUiScreenId::VIDEO_RECORDER) ? "Video rec." : "Camera";
        char zbuf[16]{};
        std::snprintf(zbuf, sizeof(zbuf), "%.1fx", static_cast<double>(cam.zoomRatio));
        out.heroSub = zbuf;
        out.heroProgress = mf_.cameraCountdownSec;
        if (cam.recording) {
            const uint64_t el = mf_.cameraRecAccumMs +
                ((!cam.recordingPaused && lastTickMs_ >= mf_.cameraRecStartMs) ? (lastTickMs_ - mf_.cameraRecStartMs) : 0ULL);
            out.heroValue = formatMmSs(el);
        }
        out.bodyText = std::string("REC=") + (cam.recording ? "1" : "0") +
                       ";PAUSED=" + (cam.recordingPaused ? "1" : "0") +
                       ";GRID=" + (cam.gridEnabled ? "1" : "0") +
                       ";LENS=" + (cam.frontLens ? "Front" : "Rear");
        out.softLeft = cam.recording ? (cam.recordingPaused ? "Resume" : "Pause") : "Options";
        out.softCenter = cam.recording ? "Stop" : (sid == NokiaUiScreenId::VIDEO_RECORDER ? "Record" : "Capture");
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::VIDEO_PLAYER) {
        const auto vs = core_.mediaService_.videoState();
        const auto tr = core_.mediaService_.currentVideoTrack();
        out.mode = 3;
        out.heroStatus = "VIDEO_PLAYER";
        out.headerTitle = tr.name.empty() ? "Video" : tr.name;
        out.heroSub = mf_.videoError;
        out.heroValue = formatMmSs(vs.positionMs) + "/" + (vs.durationMs > 0 ? formatMmSs(vs.durationMs) : "--:--");
        out.heroProgress = (vs.durationMs > 0) ? static_cast<int32_t>(std::clamp<uint64_t>((vs.positionMs * 100ULL) / vs.durationMs, 0ULL, 100ULL)) : 0;
        out.bodyText = std::string("PLAY=") + (vs.playState == NOKIA_MEDIA_PLAYING ? "1" : "0") +
                       ";MUTED=" + (vs.muted ? "1" : "0") +
                       ";ERR=" + (mf_.videoError.empty() ? "0" : "1") +
                       ";PREP=" + (mf_.videoPreparing ? "0" : "1") +
                       ";HUD=" + (mf_.videoHudVisible ? "1" : "0") +
                       ";LAND=" + (mf_.videoLandscape ? "1" : "0") +
                       ";VOL=" + std::to_string(vs.volumePercent);
        out.softLeft = "Options";
        out.softCenter = (vs.playState == NOKIA_MEDIA_PLAYING) ? "Pause" : "Play";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::MUSIC_PLAYER) {
        const auto ms = core_.mediaService_.musicState();
        const auto tr = core_.mediaService_.currentAudioTrack();
        out.mode = 3;
        out.headerTitle = "Music player";
        out.heroStatus = (ms.playState == NOKIA_MEDIA_PLAYING) ? "PLAYING" : "PAUSED";
        out.heroSub = tr.name.empty() ? "No audio tracks" : tr.name;
        out.heroValue = formatMmSs(ms.positionMs) + "/" + (ms.durationMs > 0 ? formatMmSs(ms.durationMs) : "--:--");
        out.heroProgress = (ms.durationMs > 0) ? static_cast<int32_t>(std::clamp<uint64_t>((ms.positionMs * 100ULL) / ms.durationMs, 0ULL, 100ULL)) : 0;
        out.bodyText = std::string("SHF=") + (ms.shuffleOn ? "1" : "0") +
                       ";RPT=" + std::to_string(ms.repeatMode) +
                       ";ART=Nokia Audio" +
                       ((lastTickMs_ < mf_.musicVolBarUntilMs) ? (";VBAR=1;VOL=" + std::to_string(ms.volumePercent)) : "");
        out.softLeft = "Options";
        out.softCenter = (ms.playState == NOKIA_MEDIA_PLAYING) ? "Pause" : "Play";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::EQUALIZER_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Equalizer";
        out.showRadioDots = true;
        out.activeRowIndex = mf_.eqPresetIndex;
        out.rowLabels = eqPresetNames();
        return true;
    }

    if (sid == NokiaUiScreenId::FM_RADIO) {
        const bool isHw = (core_.radioTunerMode() == RadioTunerMode::OFFLINE_HW);
        const auto st = core_.radioCurrentStation();
        const auto ms = core_.mediaService_.musicState();
        out.mode = 3;
        out.headerTitle = "Live Radio";
        out.heroStatus = (core_.radioPlayState() == RadioPlayState::PLAYING) ? "PLAYING" : "STOPPED";
        if (isHw) {
            out.heroValue = NokiaOsCore::radioFormatFreqMhz(core_.radioHwFreqKhz());
            out.heroSub = "MHz, Hardware FM";
        } else {
            out.heroValue = st.name.empty() ? "Internet Radio" : st.name;
            out.heroSub = st.country.empty() ? "Stream" : st.country;
        }
        if (lastTickMs_ < mf_.radioVolBarUntilMs) {
            out.bodyText = "VBAR=1;VOL=" + std::to_string(ms.volumePercent);
        }
        out.softLeft = "Options";
        out.softCenter = (core_.radioPlayState() == RadioPlayState::PLAYING) ? "Mute" : "Listen";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::VOICE_RECORDER) {
        const uint64_t totalMs = mf_.voiceRecAccumMs +
            ((mf_.voiceRecState == 1 && lastTickMs_ >= mf_.voiceRecStartMs) ? (lastTickMs_ - mf_.voiceRecStartMs) : 0ULL);
        const bool activeOrPaused = (mf_.voiceRecState == 1 || mf_.voiceRecState == 2);
        out.mode = 3;
        out.headerTitle = "Recorder";
        out.heroStatus = (mf_.voiceRecState == 1) ? "REC" : ((mf_.voiceRecState == 2) ? "PAUSED" : "READY");
        out.heroValue = formatMmSs(totalMs);
        out.heroBars = mf_.voiceRecBars;
        out.heroSub = mf_.voiceLastClipName.empty() ? "Recordings/Voice.wav" : mf_.voiceLastClipName;
        out.softLeft = (mf_.voiceRecState == 1) ? "Pause" : ((mf_.voiceRecState == 2) ? "Resume" : "Options");
        out.softCenter = activeOrPaused ? "Stop" : "Record";
        out.softRight = activeOrPaused ? "Discard" : "Back";
        return true;
    }

    return false;
}

} // namespace nokia
